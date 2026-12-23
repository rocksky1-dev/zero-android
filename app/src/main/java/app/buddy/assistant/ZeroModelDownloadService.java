package app.buddy.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Foreground background downloader for GGUF local models.
 * - Survives minimizing Zero, closing the dialog, locking the screen, or chatting with AI
 * - Supports HTTP Range resume on .part files across Hugging Face CDN redirects
 * - Rejects HTML/JSON/text responses & validates GGUF magic header before atomic rename
 * - Live progress notification with Cancel action & completion alert
 */
public class ZeroModelDownloadService extends Service {
    static final String CH_PROGRESS = "zero_model_dl_progress";
    static final String CH_DONE = "zero_model_dl_done";
    static final String ACTION_START = "app.buddy.assistant.ACTION_MODEL_DL_START";
    static final String ACTION_CANCEL = "app.buddy.assistant.ACTION_MODEL_DL_CANCEL";
    static final int NOTIF_ID = 9402;
    static final int NOTIF_DONE_ID = 9403;

    interface Listener {
        void onProgress(String fileName, int pct, String stats, boolean indeterminate);
        void onFinished(String fileName, long finalSize);
        void onError(String fileName, String message);
        void onCancelled(String fileName);
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean running = new AtomicBoolean(false);
    private static final AtomicBoolean cancelReq = new AtomicBoolean(false);
    private static volatile String activeFile = "";
    private static volatile int activePct = 0;
    private static volatile String activeStats = "";
    private static volatile boolean activeIndeterminate = true;
    private static volatile Listener listener;

    private PowerManager.WakeLock wakeLock;

    static boolean isRunning() {
        return running.get();
    }

    static String activeFile() {
        return activeFile;
    }

    static int activePct() {
        return activePct;
    }

    static String activeStats() {
        return activeStats;
    }

    static void setListener(Listener l) {
        listener = l;
    }

    static void start(Context c, String url, String fileName, long knownTotal) {
        Intent i = new Intent(c, ZeroModelDownloadService.class);
        i.setAction(ACTION_START);
        i.putExtra("url", url);
        i.putExtra("file", fileName);
        i.putExtra("total", knownTotal);
        if (Build.VERSION.SDK_INT >= 26) {
            c.startForegroundService(i);
        } else {
            c.startService(i);
        }
    }

    static void cancel(Context c) {
        cancelReq.set(true);
        Intent i = new Intent(c, ZeroModelDownloadService.class);
        i.setAction(ACTION_CANCEL);
        try {
            c.startService(i);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_CANCEL.equals(action)) {
            cancelReq.set(true);
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action)) {
            if (running.get()) {
                Toast.makeText(this, "A model download is already running in background", Toast.LENGTH_SHORT).show();
                return START_NOT_STICKY;
            }
            String url = intent.getStringExtra("url");
            String fileName = intent.getStringExtra("file");
            long knownTotal = intent.getLongExtra("total", -1L);
            if (url == null || fileName == null || url.isEmpty() || fileName.isEmpty()) {
                stopSelf();
                return START_NOT_STICKY;
            }
            cancelReq.set(false);
            running.set(true);
            activeFile = fileName;
            activePct = 0;
            activeStats = "Connecting…";
            activeIndeterminate = true;
            startForeground(NOTIF_ID, buildProgressNotif(fileName, 0, "Connecting…", true));
            acquireWake();
            new Thread(() -> runDownload(url, fileName, knownTotal), "zero-model-bg-dl").start();
        }
        return START_NOT_STICKY;
    }

    private void runDownload(String urlStr, String finalName, long knownTotal) {
        File dir = ZeroLocalModels.modelsDir(this);
        File part = new File(dir, finalName + ".part");
        File target = new File(dir, finalName);
        HttpURLConnection conn = null;
        long lastNotifMs = 0L;
        try {
            long resumeFrom = part.exists() && part.length() > 4 ? part.length() : 0L;
            conn = openWithRedirects(urlStr, "application/octet-stream,*/*", resumeFrom);
            int code = conn.getResponseCode();
            boolean appending = (code == 206 && resumeFrom > 0);
            if (!appending) {
                resumeFrom = 0L;
            }
            String ctype = conn.getContentType();
            String lowType = ctype == null ? "" : ctype.toLowerCase(Locale.ROOT);
            if (lowType.contains("text/html") || lowType.contains("text/plain") || lowType.contains("application/json")) {
                throw new IllegalStateException("Server returned " + ctype + " instead of a .gguf binary.");
            }
            long bodyLen = conn.getContentLengthLong();
            long total = bodyLen > 0 ? (bodyLen + resumeFrom) : (knownTotal > 0 ? knownTotal : -1L);
            final long finalTotal = total;

            long got = resumeFrom;
            long lastBytes = got;
            long lastMs = System.currentTimeMillis();
            double emaSpeed = 0.0;
            byte[] magic = new byte[4];
            int magicRead = appending ? 4 : 0;

            try (InputStream in = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(part, appending)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    if (cancelReq.get()) throw new InterruptedException("Cancelled");
                    if (magicRead < 4) {
                        int need = Math.min(4 - magicRead, n);
                        System.arraycopy(buf, 0, magic, magicRead, need);
                        magicRead += need;
                        if (magicRead == 4) {
                            if (magic[0] != 'G' || magic[1] != 'G' || magic[2] != 'U' || magic[3] != 'F') {
                                throw new IllegalStateException("Not a valid GGUF file (bad header).");
                            }
                        }
                    }
                    fos.write(buf, 0, n);
                    got += n;
                    long now = System.currentTimeMillis();
                    long dt = now - lastMs;
                    if (dt >= 300) {
                        double instant = (got - lastBytes) * 1000.0 / Math.max(1L, dt);
                        emaSpeed = emaSpeed <= 0 ? instant : (emaSpeed * 0.65 + instant * 0.35);
                        lastBytes = got;
                        lastMs = now;
                        final int pct = finalTotal > 0 ? (int) Math.min(100, (got * 100L) / finalTotal) : 0;
                        final boolean indet = finalTotal <= 0;
                        final String st = finalTotal > 0
                                ? String.format(Locale.ROOT, "%s / %s  •  %d%%  •  %s/s",
                                ZeroLocalModels.formatBytes(got),
                                ZeroLocalModels.formatBytes(finalTotal),
                                pct,
                                ZeroLocalModels.formatBytes((long) emaSpeed))
                                : String.format(Locale.ROOT, "%s  •  %s/s",
                                ZeroLocalModels.formatBytes(got),
                                ZeroLocalModels.formatBytes((long) emaSpeed));
                        activePct = pct;
                        activeStats = st;
                        activeIndeterminate = indet;
                        Listener l = listener;
                        if (l != null) main.post(() -> l.onProgress(finalName, pct, st, indet));
                        if (now - lastNotifMs >= 800) {
                            lastNotifMs = now;
                            updateProgressNotif(finalName, pct, st, indet);
                        }
                    }
                }
            }
            if (got < 1024) throw new IllegalStateException("Downloaded file too small (" + got + " B).");
            // Final magic check for resumed files
            if (part.exists()) {
                try (java.io.FileInputStream fis = new java.io.FileInputStream(part)) {
                    byte[] hdr = new byte[4];
                    if (fis.read(hdr) != 4 || hdr[0] != 'G' || hdr[1] != 'G' || hdr[2] != 'U' || hdr[3] != 'F') {
                        throw new IllegalStateException("Corrupt GGUF header — deleted.");
                    }
                }
            }
            if (target.exists()) target.delete();
            if (!part.renameTo(target)) throw new IllegalStateException("Could not save downloaded file.");
            final long finalSize = target.length();
            running.set(false);
            activePct = 100;
            activeStats = "Complete • " + ZeroLocalModels.formatBytes(finalSize);
            postDoneNotif(finalName, "Downloaded " + ZeroLocalModels.formatBytes(finalSize) + " — ready to use offline!", false);
            Listener l = listener;
            if (l != null) main.post(() -> l.onFinished(finalName, finalSize));
        } catch (InterruptedException ce) {
            if (part.exists()) part.delete();
            running.set(false);
            activeStats = "Cancelled";
            Listener l = listener;
            if (l != null) main.post(() -> l.onCancelled(finalName));
        } catch (Throwable e) {
            running.set(false);
            String msg = e.getMessage() == null ? "Download failed" : e.getMessage();
            // Keep .part on transient network errors so user can resume; delete on bad header/HTML
            if (msg.contains("GGUF") || msg.contains("Server returned") || msg.contains("too small")) {
                if (part.exists()) part.delete();
            }
            activeStats = "Error: " + msg;
            postDoneNotif(finalName, "Failed: " + msg, true);
            Listener l = listener;
            if (l != null) main.post(() -> l.onError(finalName, msg));
        } finally {
            if (conn != null) conn.disconnect();
            releaseWake();
            stopForeground(true);
            stopSelf();
        }
    }

    private static HttpURLConnection openWithRedirects(String startUrl, String accept, long rangeStart) throws Exception {
        String currentUrl = startUrl;
        for (int hops = 0; hops < 10; hops++) {
            URL u = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "Zero-Android/1.0");
            if (accept != null) conn.setRequestProperty("Accept", accept);
            if (rangeStart > 0) conn.setRequestProperty("Range", "bytes=" + rangeStart + "-");
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.trim().isEmpty()) throw new IllegalStateException("Redirect missing Location");
                currentUrl = new URL(u, loc.trim()).toString();
                continue;
            }
            if (code == 416 && rangeStart > 0) {
                conn.disconnect();
                return openWithRedirects(startUrl, accept, 0L);
            }
            if (code >= 400) {
                conn.disconnect();
                if (code == 401 || code == 403) throw new IllegalStateException("HTTP " + code + " — model may be private/gated.");
                if (code == 404) throw new IllegalStateException("HTTP 404 — file or repo not found.");
                throw new IllegalStateException("HTTP " + code);
            }
            return conn;
        }
        throw new IllegalStateException("Too many redirects");
    }

    private void ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel p = new NotificationChannel(CH_PROGRESS, "Model downloads", NotificationManager.IMPORTANCE_LOW);
        p.setDescription("Background progress for offline GGUF model downloads");
        p.setSound(null, null);
        nm.createNotificationChannel(p);
        NotificationChannel d = new NotificationChannel(CH_DONE, "Model download complete", NotificationManager.IMPORTANCE_HIGH);
        d.setDescription("Alerts when an offline model finishes downloading or fails");
        nm.createNotificationChannel(d);
    }

    private Notification buildProgressNotif(String fileName, int pct, String stats, boolean indet) {
        Intent cancelI = new Intent(this, ZeroModelDownloadService.class).setAction(ACTION_CANCEL);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent cancelPi = PendingIntent.getService(this, 1, cancelI, piFlags);

        Intent openI = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 2, openI, piFlags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CH_PROGRESS)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ms_download)
                .setContentTitle("Downloading " + fileName)
                .setContentText(stats)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(100, pct, indet)
                .setContentIntent(openPi)
                .addAction(0, "Cancel", cancelPi);
        return b.build();
    }

    private void updateProgressNotif(String fileName, int pct, String stats, boolean indet) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildProgressNotif(fileName, pct, stats, indet));
    }

    private void postDoneNotif(String fileName, String msg, boolean err) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CH_DONE)
                : new Notification.Builder(this);
        b.setSmallIcon(err ? R.drawable.ms_close : R.drawable.ic_zero_check_circle)
                .setContentTitle(err ? "Download failed: " + fileName : "Model ready: " + fileName)
                .setContentText(msg)
                .setAutoCancel(true);
        nm.notify(NOTIF_DONE_ID, b.build());
    }

    private void acquireWake() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Zero::ModelDownload");
                wakeLock.acquire(3 * 60 * 60 * 1000L);
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseWake() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {
        }
        wakeLock = null;
    }

    @Override
    public void onDestroy() {
        releaseWake();
        super.onDestroy();
    }
}
