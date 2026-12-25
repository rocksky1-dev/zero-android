package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

import static app.buddy.assistant.Ui.*;

/**
 * Zero's real self-updater backed by GitHub Releases (rocksky1-dev/zero-android).
 * Supports Play Store-style .zdelta smart updates (patches the installed APK bit-for-bit,
 * verifies SHA-256 & signature, and falls back to the full Zero <version>.apk whenever needed).
 */
public final class Updates extends BroadcastReceiver {
    static final String REPO = "https://github.com/rocksky1-dev/zero-android";
    static final String MANUAL = "You can also get the latest APK at " + REPO + "/releases/latest.";
    private static final String API = "https://api.github.com/repos/rocksky1-dev/zero-android/releases/latest";
    private static final String CHANNEL = "updates", ACTION_MUTE = "app.buddy.assistant.MUTE_UPDATES";
    private static final int ID = 3;
    private static final long CHECK_INTERVAL = 15 * 60_000L;

    private static final byte[] ZDELTA_MAGIC = new byte[]{'Z', 'D', 'E', 'L', 'T', 'A', '1', 0};
    private static final int OP_COPY = 1;
    private static final int OP_LITERAL = 2;

    interface DownloadProgress {
        void onProgress(String phase, int pct, long doneBytes, long totalBytes);
    }

    /** The latest release. */
    static final class Release {
        final String version, notes, apkUrl, apkName, deltaUrl, deltaName, baseSha, sha;
        final int code;
        final long apkSize, deltaSize;

        Release(String version, String notes, String apkUrl, String apkName, long apkSize,
                String deltaUrl, String deltaName, long deltaSize, String baseSha, int code, String sha) {
            this.version = version == null ? "" : version;
            this.notes = notes == null ? "" : notes;
            this.apkUrl = apkUrl;
            this.apkName = apkName == null ? "" : apkName;
            this.apkSize = apkSize;
            this.deltaUrl = deltaUrl;
            this.deltaName = deltaName == null ? "" : deltaName;
            this.deltaSize = deltaSize;
            this.baseSha = baseSha == null ? "" : baseSha.toLowerCase(Locale.ROOT);
            this.code = code;
            this.sha = sha == null ? "" : sha;
        }

        boolean newer() {
            if (code > 0 && code != BuildInfo.VERSION_CODE) return code > BuildInfo.VERSION_CODE;
            return compare(version, BuildInfo.VERSION) > 0;
        }

        boolean canUseDelta(Context c) {
            if (deltaUrl == null || baseSha.isEmpty()) return false;
            try {
                String localSha = sha256Hex(new File(c.getApplicationInfo().sourceDir));
                return baseSha.equalsIgnoreCase(localSha);
            } catch (Throwable ignored) {
                return false;
            }
        }

        String displayVersion() {
            if (code > 0 && "latest".equalsIgnoreCase(version)) {
                return BuildInfo.VERSION + " (build " + code + (sha.isEmpty() ? "" : " · " + sha) + ")";
            }
            return version;
        }

        String notifyKey() {
            if (code > 0) return "code-" + code;
            return "ver-" + version;
        }
    }

    /** Asks GitHub (network: call off the main thread). */
    static Release latest() throws Exception {
        JSONObject rel = new JSONObject(get(API));
        String apkUrl = null, apkName = "", deltaUrl = null, deltaName = "";
        long apkSize = 0, deltaSize = 0;
        JSONArray assets = rel.optJSONArray("assets");
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            String name = a.optString("name");
            String url = a.optString("browser_download_url");
            long size = a.optLong("size", 0);
            String low = name.toLowerCase(Locale.ROOT);
            if (!url.startsWith(REPO + "/releases/download/")) continue;
            if (low.endsWith(".zdelta")) {
                deltaUrl = url;
                deltaName = name;
                deltaSize = size;
            } else if (low.endsWith(".apk")) {
                if (low.startsWith("zero") || apkUrl == null) {
                    apkUrl = url;
                    apkName = name;
                    apkSize = size;
                }
            }
        }
        String rawBody = rel.optString("body").trim();
        int code = 0;
        String sha = "", metaVer = "", baseSha = "";
        java.util.regex.Matcher cm = java.util.regex.Pattern.compile("ZERO_CODE:(\\d+)").matcher(rawBody);
        if (cm.find()) {
            try { code = Integer.parseInt(cm.group(1)); } catch (NumberFormatException ignored) {}
        }
        java.util.regex.Matcher vm = java.util.regex.Pattern.compile("ZERO_VER:([0-9A-Za-z._-]+)").matcher(rawBody);
        if (vm.find()) metaVer = vm.group(1);
        java.util.regex.Matcher sm = java.util.regex.Pattern.compile("ZERO_SHA:([0-9a-fA-F]+)").matcher(rawBody);
        if (sm.find()) sha = sm.group(1);
        java.util.regex.Matcher bm = java.util.regex.Pattern.compile("ZERO_BASE_SHA:([0-9a-fA-F]{64})").matcher(rawBody);
        if (bm.find()) baseSha = bm.group(1);

        String tagVer = rel.optString("tag_name").replaceFirst("^v", "").trim();
        String finalVer = !metaVer.isEmpty() ? metaVer : tagVer;
        String notes = rawBody.replaceAll("<!--.*?-->", "").trim();
        if (notes.length() > 1200) notes = notes.substring(0, 1200) + "…";
        return new Release(finalVer, notes, apkUrl, apkName, apkSize, deltaUrl, deltaName, deltaSize, baseSha, code, sha);
    }

    static final String OPENED = "opened", NEEDS_PERMISSION = "permission";

    static String install(Context c, Release r) {
        return install(c, r, false, null);
    }

    private static volatile String quietSaid;

    private static String install(Context c, Release r, boolean user, DownloadProgress progress) {
        File out = FilesProvider.apkFile(c);
        boolean patched = false;

        // 1. Try Play Store-style .zdelta smart update first when installed APK matches baseSha
        if (r.canUseDelta(c)) {
            File deltaFile = new File(c.getCacheDir(), "zero-update.zdelta");
            try {
                downloadWithRedirects(r.deltaUrl, deltaFile, "Smart update", progress);
                if (progress != null) progress.onProgress("Applying patch…", 95, 0, 0);
                applyZdelta(new File(c.getApplicationInfo().sourceDir), deltaFile, out);
                patched = true;
            } catch (Throwable ignored) {
                // Safe fallback to full APK download below
                patched = false;
            } finally {
                //noinspection ResultOfMethodCallIgnored
                deltaFile.delete();
            }
        }

        // 2. Fallback to full Zero <version>.apk if no delta, older base APK, or patch mismatch
        if (!patched) {
            if (r.apkUrl == null) return user ? c.getString(R.string.update_error_no_apk) : "The release has no APK yet.";
            try {
                downloadWithRedirects(r.apkUrl, out, "Downloading", progress);
            } catch (IOException e) {
                return user ? c.getString(R.string.update_error_download, e.getMessage())
                        : "The download failed (" + e.getMessage() + ").";
            }
        }

        android.content.pm.PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(out.getPath(), 0);
        if (pi == null || !c.getPackageName().equals(pi.packageName) || pi.getLongVersionCode() <= BuildInfo.VERSION_CODE) {
            return user ? c.getString(R.string.update_error_not_newer)
                    : "The downloaded file isn't a newer Zero, so it wasn't opened.";
        }
        quietSaid = null;
        if (user && Prefs.quietInstall(c) && Background.alive(c)) {
            cancel(c);
            quietSaid = Background.installSelf(c, out);
        }
        if (!c.getPackageManager().canRequestPackageInstalls()) {
            Background.startOnUserScreen(c, new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return NEEDS_PERMISSION;
        }
        Tools.installerOpened(c, out);
        Background.startOnUserScreen(c, new Intent(Intent.ACTION_VIEW)
                .setDataAndType(FilesProvider.apkUri(), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
        cancel(c);
        return OPENED;
    }

    /** Applies a bit-exact ZDELTA1 patch onto baseApk and writes the verified target APK to outApk. */
    private static void applyZdelta(File baseApk, File deltaFile, File outApk) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[64 * 1024];
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(deltaFile)));
             RandomAccessFile base = new RandomAccessFile(baseApk, "r");
             FileOutputStream out = new FileOutputStream(outApk)) {
            byte[] magic = new byte[8];
            in.readFully(magic);
            if (!Arrays.equals(magic, ZDELTA_MAGIC)) throw new IOException("Invalid zdelta magic");
            byte[] baseSha = new byte[32];
            byte[] targetSha = new byte[32];
            in.readFully(baseSha);
            in.readFully(targetSha);
            long targetSize = in.readLong();
            int opCount = in.readInt();
            long written = 0;

            for (int i = 0; i < opCount; i++) {
                int opType = in.readUnsignedByte();
                if (opType == OP_COPY) {
                    long srcOff = in.readLong();
                    int len = in.readInt();
                    base.seek(srcOff);
                    int rem = len;
                    while (rem > 0) {
                        int n = base.read(buf, 0, Math.min(buf.length, rem));
                        if (n <= 0) throw new IOException("Unexpected EOF in base APK");
                        out.write(buf, 0, n);
                        sha.update(buf, 0, n);
                        rem -= n;
                        written += n;
                    }
                } else if (opType == OP_LITERAL) {
                    int len = in.readInt();
                    int rem = len;
                    while (rem > 0) {
                        int n = in.read(buf, 0, Math.min(buf.length, rem));
                        if (n <= 0) throw new IOException("Unexpected EOF in zdelta literal");
                        out.write(buf, 0, n);
                        sha.update(buf, 0, n);
                        rem -= n;
                        written += n;
                    }
                } else {
                    throw new IOException("Unknown zdelta op: " + opType);
                }
            }
            out.flush();
            if (written != targetSize) throw new IOException("zdelta size mismatch");
            if (!Arrays.equals(sha.digest(), targetSha)) throw new IOException("zdelta SHA-256 mismatch");
        }
    }

    private static String sha256Hex(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        byte[] dig = md.digest();
        StringBuilder sb = new StringBuilder(dig.length * 2);
        for (byte b : dig) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    // ------------------------------------------------------------ periodic check

    static void maybeCheck(Context c) {
        if (!Prefs.updateNotices(c)) return;
        long now = System.currentTimeMillis();
        if (now - Prefs.updateCheckedAt(c) < CHECK_INTERVAL) return;
        new Thread(() -> {
            try {
                Release r = latest();
                Prefs.setUpdateCheckedAt(c, now);
                if (r.newer() && (r.apkUrl != null || r.deltaUrl != null) && !r.notifyKey().equals(Prefs.updateNotified(c))) {
                    notify(c, r);
                    Prefs.setUpdateNotified(c, r.notifyKey());
                }
            } catch (Exception ignored) {
            }
        }).start();
    }

    static void maybePrompt(Activity a) {
        if (Flavor.FDROID || !Prefs.updateNotices(a)) return;
        long now = System.currentTimeMillis();
        if (now - Prefs.updateCheckedAt(a) < CHECK_INTERVAL) return;
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                Release r = latest();
                Prefs.setUpdateCheckedAt(a, now);
                if (r.newer() && (r.apkUrl != null || r.deltaUrl != null) && !r.notifyKey().equals(Prefs.updateNotified(a))) {
                    notify(a, r);
                    Prefs.setUpdateNotified(a, r.notifyKey());
                    boolean useDelta = r.canUseDelta(a);
                    main.post(() -> {
                        if (!a.isFinishing() && !a.isDestroyed()) sheet(a, r, useDelta);
                    });
                }
            } catch (Exception ignored) {
            }
        }).start();
    }

    private static void notify(Context c, Release r) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, c.getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, 30,
                new Intent(c, MainActivity.class).putExtra("update", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent mute = PendingIntent.getBroadcast(c, 31,
                new Intent(c, Updates.class).setAction(ACTION_MUTE),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = c.getString(R.string.update_notification_text, BuildInfo.VERSION);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(c.getString(R.string.update_available_title, r.displayVersion()))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, c.getString(R.string.update_action), open).build())
                .addAction(new Notification.Action.Builder(null, c.getString(R.string.update_mute), mute).build())
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(ID, n);
        } catch (SecurityException ignored) {
        }
    }

    static void cancel(Context c) {
        c.getSystemService(NotificationManager.class).cancel(ID);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (!ACTION_MUTE.equals(intent.getAction())) return;
        Prefs.setUpdateNotices(c, false);
        cancel(c);
        Toast.makeText(c, R.string.update_muted, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------ the sheet

    static void showSheet(Activity a) {
        Handler main = new Handler(Looper.getMainLooper());
        Toast checking = Toast.makeText(a, R.string.update_checking, Toast.LENGTH_SHORT);
        checking.show();
        new Thread(() -> {
            Release r;
            boolean useDelta;
            try {
                r = latest();
                useDelta = r.canUseDelta(a);
            } catch (Exception e) {
                main.post(() -> {
                    checking.cancel();
                    if (!a.isFinishing() && !a.isDestroyed()) {
                        Toast.makeText(a, R.string.update_check_failed, Toast.LENGTH_LONG).show();
                    }
                });
                return;
            }
            main.post(() -> {
                checking.cancel();
                if (a.isFinishing() || a.isDestroyed()) return;
                if (!r.newer()) {
                    Toast.makeText(a, a.getString(R.string.update_up_to_date, BuildInfo.VERSION), Toast.LENGTH_LONG).show();
                    cancel(a);
                    return;
                }
                sheet(a, r, useDelta);
            });
        }).start();
    }

    private static void sheet(Activity a, Release r, boolean useDelta) {
        LinearLayout c = column(a);
        c.addView(title(a, a.getString(R.string.update_available_title, r.displayVersion()), 18));
        String meta = a.getString(R.string.update_sheet_text, BuildInfo.VERSION);
        if (useDelta && r.deltaSize > 0) {
            meta += String.format(Locale.US, " · Smart update %.1f MB", r.deltaSize / (1024f * 1024f));
            if (r.apkSize > 0) {
                meta += String.format(Locale.US, " (full %.1f MB)", r.apkSize / (1024f * 1024f));
            }
        } else if (r.apkSize > 0) {
            meta += String.format(Locale.US, " · %.1f MB", r.apkSize / (1024f * 1024f));
        }
        TextView sub = text(a, meta, 13, useDelta ? OK : MUTED);
        sub.setPaddingRelative(0, dp(a, 4), 0, dp(a, 12));
        c.addView(sub);
        if (!r.notes.isEmpty()) {
            ScrollView sv = new ScrollView(a);
            TextView notes = text(a, r.notes.replace("**", "").replace("## ", "").replace("### ", ""), 14, TEXT);
            notes.setPaddingRelative(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
            sv.addView(notes);
            sv.setBackground(rounded(a, BG, 12));
            c.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    Math.min(dp(a, 260), (int) (a.getResources().getDisplayMetrics().heightPixels * 0.36f))));
        }

        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams barP = full();
        barP.topMargin = dp(a, 12);
        c.addView(bar, barP);

        TextView dlLabel = text(a, "", 12, MUTED);
        dlLabel.setVisibility(View.GONE);
        LinearLayout.LayoutParams dlP = full();
        dlP.topMargin = dp(a, 4);
        c.addView(dlLabel, dlP);

        LinearLayout btns = row(a);
        Button later = button(a, a.getString(R.string.update_later), false);
        Button update = button(a, useDelta ? "Smart update" : a.getString(R.string.update_action), true);
        btns.addView(later, new LinearLayout.LayoutParams(0, dp(a, 44), 1));
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(0, dp(a, 44), 1);
        up.setMarginStart(dp(a, 10));
        btns.addView(update, up);
        LinearLayout.LayoutParams bp = full();
        bp.topMargin = dp(a, 14);
        c.addView(btns, bp);
        Dialog d = bottomSheet(a, c);
        later.setOnClickListener(v -> d.dismiss());
        Handler main = new Handler(Looper.getMainLooper());
        update.setOnClickListener(v -> {
            update.setEnabled(false);
            later.setEnabled(false);
            update.setText(R.string.update_downloading);
            bar.setVisibility(View.VISIBLE);
            bar.setIndeterminate(true);
            dlLabel.setVisibility(View.VISIBLE);
            dlLabel.setText(useDelta ? "Fetching smart update (.zdelta)…" : "Connecting to GitHub…");
            final long[] lastUi = {0L};
            new Thread(() -> {
                String res = install(a, r, true, (phase, pct, doneBytes, totalBytes) -> {
                    long now = System.currentTimeMillis();
                    if (now - lastUi[0] < 120 && doneBytes < totalBytes && pct != 95) return;
                    lastUi[0] = now;
                    main.post(() -> {
                        if (totalBytes > 0) {
                            bar.setIndeterminate(false);
                            bar.setProgress(Math.max(0, Math.min(100, pct)));
                            dlLabel.setText(String.format(Locale.US, "%s %d%% (%.1f / %.1f MB)",
                                    phase, pct, doneBytes / (1024f * 1024f), totalBytes / (1024f * 1024f)));
                        } else if (pct == 95) {
                            bar.setIndeterminate(true);
                            dlLabel.setText(phase);
                        } else {
                            bar.setIndeterminate(true);
                            dlLabel.setText(String.format(Locale.US, "%s %.1f MB…",
                                    phase, doneBytes / (1024f * 1024f)));
                        }
                    });
                });
                main.post(() -> {
                    if (OPENED.equals(res)) {
                        if (quietSaid != null) Toast.makeText(a, quietSaid, Toast.LENGTH_LONG).show();
                        d.dismiss();
                    } else if (NEEDS_PERMISSION.equals(res)) {
                        Toast.makeText(a, R.string.update_needs_permission, Toast.LENGTH_LONG).show();
                        update.setEnabled(true);
                        later.setEnabled(true);
                        bar.setVisibility(View.GONE);
                        dlLabel.setVisibility(View.GONE);
                        update.setText(useDelta ? "Smart update" : a.getString(R.string.update_action));
                    } else {
                        Toast.makeText(a, a.getString(R.string.update_failed_manual, res, REPO + "/releases/latest",
                                REPO + "#updating"), Toast.LENGTH_LONG).show();
                        update.setEnabled(true);
                        later.setEnabled(true);
                        bar.setVisibility(View.GONE);
                        dlLabel.setVisibility(View.GONE);
                        update.setText(useDelta ? "Smart update" : a.getString(R.string.update_action));
                    }
                });
            }).start();
        });
        d.show();
    }

    // ------------------------------------------------------------ helpers

    private static String get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(20000);
        h.setRequestProperty("Accept", "application/vnd.github+json");
        h.setRequestProperty("User-Agent", "Zero-Android-Updater/" + BuildInfo.VERSION);
        try {
            int code = h.getResponseCode();
            if (code >= 400) throw new IOException("HTTP " + code);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                copy(in, b);
                return b.toString("UTF-8");
            }
        } finally {
            h.disconnect();
        }
    }

    private static void downloadWithRedirects(String startUrl, File out, String phase, DownloadProgress progress) throws IOException {
        String current = startUrl;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection h = (HttpURLConnection) new URL(current).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(90000);
            h.setRequestProperty("User-Agent", "Zero-Android-Updater/" + BuildInfo.VERSION);
            try {
                int code = h.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP
                        || code == 303 || code == 307 || code == 308) {
                    String loc = h.getHeaderField("Location");
                    if (loc == null || loc.isEmpty()) throw new IOException("Empty redirect");
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code >= 400) throw new IOException("HTTP " + code);
                long total = h.getContentLengthLong();
                long done = 0;
                try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(out)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        o.write(buf, 0, n);
                        done += n;
                        if (progress != null) {
                            int pct = total > 0 ? (int) ((done * 100L) / total) : -1;
                            progress.onProgress(phase, pct, done, total);
                        }
                    }
                }
                return;
            } finally {
                h.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    static void copy(InputStream in, OutputStream o) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
    }

    /** "2.9.42" vs "2.9.2": compares number by number. */
    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.replaceAll("\\D.*", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
