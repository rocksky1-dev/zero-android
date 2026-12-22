package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Real-time Local Offline .gguf Model Manager for Zero:
 * - Import / drop a .gguf file directly from device storage
 * - Live Hugging Face repo fetcher (paste ANY repo URL or owner/repo to list real .gguf files + sizes!)
 * - Direct binary downloader with proper cross-host redirect handling, Content-Type & GGUF magic-byte
 *   verification (never saves HTML/text garbage as .gguf!), live MB/GB size, speed, progress bar & Cancel.
 */
final class ZeroLocalModels {
    static final int REQ_GGUF = 25;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean downloading = new AtomicBoolean(false);
    private static final AtomicBoolean cancelReq = new AtomicBoolean(false);
    private static final Pattern HF_REPO_PAT = Pattern.compile(
            "^(?:https?://(?:www\\.)?huggingface\\.co/)?([A-Za-z0-9._-]+/[A-Za-z0-9._-]+)(?:/tree/([^/?#]+))?/?(?:\\?.*)?$");

    private static final class HfFile {
        final String path;
        final String branch;
        final String repo;
        final long size;

        HfFile(String repo, String branch, String path, long size) {
            this.repo = repo;
            this.branch = branch;
            this.path = path;
            this.size = size;
        }

        String resolveUrl() {
            return "https://huggingface.co/" + repo + "/resolve/" + branch + "/" + path + "?download=true";
        }

        String fileName() {
            int i = path.lastIndexOf('/');
            return i >= 0 ? path.substring(i + 1) : path;
        }
    }

    static File modelsDir(Context c) {
        File ext = c.getExternalFilesDir("models");
        File dir = ext != null ? ext : new File(c.getFilesDir(), "models");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    static List<File> listModels(Context c) {
        List<File> out = new ArrayList<>();
        File[] files = modelsDir(c).listFiles();
        if (files == null) return out;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".gguf")) {
                out.add(f);
            }
        }
        return out;
    }

    static void openFilePicker(Activity a) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        a.startActivityForResult(i, REQ_GGUF);
    }

    static void handlePickedFile(Activity a, Uri uri, Runnable onDone) {
        if (uri == null) return;
        String name = queryDisplayName(a, uri);
        if (name == null || name.trim().isEmpty()) name = "model.gguf";
        if (!name.toLowerCase(Locale.ROOT).endsWith(".gguf")) {
            Toast.makeText(a, "Please select a .gguf model file.", Toast.LENGTH_LONG).show();
            return;
        }
        final String safeName = name.replaceAll("[^a-zA-Z0-9._-]", "_");
        Toast.makeText(a, "Importing " + safeName + "…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            File out = new File(modelsDir(a), safeName);
            try (InputStream in = a.getContentResolver().openInputStream(uri);
                 FileOutputStream fos = new FileOutputStream(out)) {
                if (in == null) throw new IllegalStateException("Cannot read selected file");
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    fos.write(buf, 0, n);
                }
                fos.flush();
                main.post(() -> {
                    Toast.makeText(a, "Added " + safeName + " (" + formatBytes(out.length()) + ")", Toast.LENGTH_LONG).show();
                    if (onDone != null) onDone.run();
                });
            } catch (Throwable e) {
                main.post(() -> Toast.makeText(a, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "zero-gguf-import").start();
    }

    /** Convert Hugging Face blob URLs to direct download resolve URLs. */
    static String normalizeHfUrl(String raw) {
        String u = raw == null ? "" : raw.trim();
        if (u.contains("huggingface.co/") && u.contains("/blob/")) {
            u = u.replace("/blob/", "/resolve/");
        }
        if (u.contains("huggingface.co/") && u.contains("/resolve/") && !u.contains("download=")) {
            u = u + (u.contains("?") ? "&" : "?") + "download=true";
        }
        return u;
    }

    /** Returns [repo, branch] if raw looks like a Hugging Face repo page or owner/repo shorthand. */
    private static String[] parseHfRepo(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (t.contains("/resolve/") || t.contains("/blob/") || t.toLowerCase(Locale.ROOT).endsWith(".gguf")) {
            return null;
        }
        Matcher m = HF_REPO_PAT.matcher(t);
        if (!m.matches()) return null;
        String repo = m.group(1);
        String branch = m.group(2);
        if (repo == null || !repo.contains("/")) return null;
        return new String[]{repo, (branch == null || branch.isEmpty()) ? "main" : branch};
    }

    private static List<HfFile> fetchGgufFiles(String repo, String branch) throws Exception {
        String apiUrl = "https://huggingface.co/api/models/" + repo + "/tree/" + branch;
        HttpURLConnection conn = openWithRedirects(apiUrl, "application/json");
        try {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONArray arr = new JSONArray(sb.toString());
            List<HfFile> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String path = o.optString("path", "");
                if (!path.toLowerCase(Locale.ROOT).endsWith(".gguf")) continue;
                long sz = o.optLong("size", 0);
                JSONObject lfs = o.optJSONObject("lfs");
                if (lfs != null && lfs.optLong("size", 0) > 0) sz = lfs.optLong("size", 0);
                out.add(new HfFile(repo, branch, path, sz));
            }
            return out;
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection openWithRedirects(String startUrl, String accept) throws Exception {
        String currentUrl = startUrl;
        for (int hops = 0; hops < 10; hops++) {
            URL u = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "Zero-Android/1.0");
            if (accept != null) conn.setRequestProperty("Accept", accept);
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.trim().isEmpty()) {
                    throw new IllegalStateException("Redirect missing Location header");
                }
                currentUrl = new URL(u, loc.trim()).toString();
                continue;
            }
            if (code >= 400) {
                conn.disconnect();
                if (code == 401 || code == 403) {
                    throw new IllegalStateException("HTTP " + code + " — this model may be private or gated.");
                }
                if (code == 404) {
                    throw new IllegalStateException("HTTP 404 — file or repo not found on Hugging Face.");
                }
                throw new IllegalStateException("HTTP " + code);
            }
            return conn;
        }
        throw new IllegalStateException("Too many redirects");
    }

    /** One-tap preset model download dialog (uses the exact same GGUF-verified live downloader). */
    static void showPresetDownloadDialog(Activity a, String displayTitle, String resolveUrl,
                                         String fileName, long knownSize, Runnable onDone) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 20), dp(a, 18), dp(a, 20), dp(a, 18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#FAFCFF"));
        bg.setCornerRadius(dp(a, 22));
        box.setBackground(bg);

        TextView title = new TextView(a);
        title.setText(displayTitle);
        title.setTextSize(17);
        title.setTextColor(Color.parseColor("#0B1636"));
        title.setTypeface(Ui.sans(a, 700));
        box.addView(title);

        final TextView fileLabel = new TextView(a);
        fileLabel.setText(fileName + (knownSize > 0 ? "  (" + formatBytes(knownSize) + ")" : ""));
        fileLabel.setTextSize(12.5f);
        fileLabel.setTextColor(Color.parseColor("#546489"));
        fileLabel.setPadding(0, dp(a, 4), 0, dp(a, 10));
        box.addView(fileLabel);

        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        box.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 8)));

        final TextView statsLabel = new TextView(a);
        statsLabel.setText("Starting download…");
        statsLabel.setTextSize(12);
        statsLabel.setTextColor(Color.parseColor("#546489"));
        statsLabel.setPadding(0, dp(a, 6), 0, 0);
        box.addView(statsLabel);

        LinearLayout btnRow = new LinearLayout(a);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(a, 14);

        final TextView cancelBtn = new TextView(a);
        cancelBtn.setText("Cancel");
        cancelBtn.setTextSize(14);
        cancelBtn.setTextColor(Color.parseColor("#64748B"));
        cancelBtn.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
        cancelBtn.setOnClickListener(v -> {
            cancelReq.set(true);
            d.dismiss();
        });
        btnRow.addView(cancelBtn);

        final TextView dlBtn = new TextView(a);
        dlBtn.setText("Retry");
        dlBtn.setVisibility(View.GONE);
        dlBtn.setTextSize(14);
        dlBtn.setTextColor(Color.WHITE);
        dlBtn.setTypeface(Ui.sans(a, 700));
        dlBtn.setPadding(dp(a, 18), dp(a, 10), dp(a, 18), dp(a, 10));
        GradientDrawable db = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#2563EB"), Color.parseColor("#7C3AED")});
        db.setCornerRadius(dp(a, 99));
        dlBtn.setBackground(db);
        dlBtn.setOnClickListener(v -> {
            dlBtn.setVisibility(View.GONE);
            startBinaryDownload(a, resolveUrl, fileName, knownSize, fileLabel, bar, statsLabel, dlBtn, d, onDone);
        });
        btnRow.addView(dlBtn);

        box.addView(btnRow, rp);
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            d.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        d.show();
        startBinaryDownload(a, resolveUrl, fileName, knownSize, fileLabel, bar, statsLabel, dlBtn, d, onDone);
    }

    static void showHfDownloadDialog(Activity a, Runnable onDone) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 20), dp(a, 18), dp(a, 20), dp(a, 18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#FAFCFF"));
        bg.setCornerRadius(dp(a, 22));
        box.setBackground(bg);

        TextView title = new TextView(a);
        title.setText("Download from Hugging Face");
        title.setTextSize(17);
        title.setTextColor(Color.parseColor("#0B1636"));
        title.setTypeface(Ui.sans(a, 700));
        box.addView(title);

        TextView hint = new TextView(a);
        hint.setText("Paste ANY Hugging Face repo URL (e.g. Qwen/Qwen2.5-1.5B-Instruct-GGUF) or direct .gguf link:");
        hint.setTextSize(12.5f);
        hint.setTextColor(Color.parseColor("#546489"));
        hint.setPadding(0, dp(a, 4), 0, dp(a, 10));
        box.addView(hint);

        final EditText input = new EditText(a);
        input.setHint("https://huggingface.co/owner/repo-GGUF");
        input.setTextSize(13);
        input.setTextColor(Color.parseColor("#0B1636"));
        input.setSingleLine(false);
        input.setMaxLines(3);
        input.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(Color.WHITE);
        ib.setCornerRadius(dp(a, 12));
        ib.setStroke(dp(a, 1), Color.parseColor("#CBD5E1"));
        input.setBackground(ib);
        box.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Scrollable fetched .gguf list container
        final ScrollView listScroll = new ScrollView(a);
        final LinearLayout fileList = new LinearLayout(a);
        fileList.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(fileList);
        listScroll.setVisibility(View.GONE);
        LinearLayout.LayoutParams lsp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 200));
        lsp.topMargin = dp(a, 10);
        box.addView(listScroll, lsp);

        final TextView fileLabel = new TextView(a);
        fileLabel.setTextSize(13);
        fileLabel.setTextColor(Color.parseColor("#0B1636"));
        fileLabel.setTypeface(Ui.sans(a, 600));
        fileLabel.setPadding(0, dp(a, 12), 0, dp(a, 4));
        fileLabel.setVisibility(View.GONE);
        box.addView(fileLabel);

        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        box.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 8)));

        final TextView statsLabel = new TextView(a);
        statsLabel.setTextSize(12);
        statsLabel.setTextColor(Color.parseColor("#546489"));
        statsLabel.setPadding(0, dp(a, 6), 0, 0);
        statsLabel.setVisibility(View.GONE);
        box.addView(statsLabel);

        LinearLayout btnRow = new LinearLayout(a);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(a, 14);

        final TextView cancelBtn = new TextView(a);
        cancelBtn.setText("Cancel");
        cancelBtn.setTextSize(14);
        cancelBtn.setTextColor(Color.parseColor("#64748B"));
        cancelBtn.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        cancelBtn.setOnClickListener(v -> {
            cancelReq.set(true);
            d.dismiss();
        });
        btnRow.addView(cancelBtn);

        final TextView dlBtn = new TextView(a);
        dlBtn.setText("Fetch / Download");
        dlBtn.setTextSize(14);
        dlBtn.setTextColor(Color.WHITE);
        dlBtn.setTypeface(Ui.sans(a, 700));
        dlBtn.setPadding(dp(a, 18), dp(a, 10), dp(a, 18), dp(a, 10));
        GradientDrawable db = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#2563EB"), Color.parseColor("#7C3AED")});
        db.setCornerRadius(dp(a, 99));
        dlBtn.setBackground(db);
        btnRow.addView(dlBtn);

        final Runnable[] startDirectRef = new Runnable[1];
        startDirectRef[0] = () -> {
            if (downloading.get()) return;
            String raw = input.getText().toString().trim();
            if (raw.isEmpty()) {
                Toast.makeText(a, "Paste a Hugging Face repo or .gguf link.", Toast.LENGTH_SHORT).show();
                return;
            }
            // If user pasted a repo page URL or owner/repo, fetch the real .gguf files first!
            String[] repoInfo = parseHfRepo(raw);
            if (repoInfo != null) {
                fileList.removeAllViews();
                listScroll.setVisibility(View.GONE);
                statsLabel.setText("Fetching .gguf files from " + repoInfo[0] + "…");
                statsLabel.setVisibility(View.VISIBLE);
                dlBtn.setEnabled(false);
                dlBtn.setAlpha(0.6f);
                new Thread(() -> {
                    try {
                        List<HfFile> files = fetchGgufFiles(repoInfo[0], repoInfo[1]);
                        main.post(() -> {
                            dlBtn.setEnabled(true);
                            dlBtn.setAlpha(1f);
                            if (files.isEmpty()) {
                                statsLabel.setText("No .gguf files found in " + repoInfo[0] + ". Paste a direct .gguf link.");
                                return;
                            }
                            statsLabel.setText("Found " + files.size() + " .gguf file(s) — tap one to download:");
                            fileList.removeAllViews();
                            for (HfFile f : files) {
                                LinearLayout row = new LinearLayout(a);
                                row.setOrientation(LinearLayout.VERTICAL);
                                row.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
                                GradientDrawable rbg = new GradientDrawable();
                                rbg.setColor(Color.WHITE);
                                rbg.setCornerRadius(dp(a, 12));
                                rbg.setStroke(dp(a, 1), Color.parseColor("#CBD5E1"));
                                row.setBackground(rbg);

                                TextView fn = new TextView(a);
                                fn.setText(f.fileName());
                                fn.setTextSize(13);
                                fn.setTextColor(Color.parseColor("#0B1636"));
                                fn.setTypeface(Ui.sans(a, 600));
                                row.addView(fn);

                                TextView fs = new TextView(a);
                                fs.setText(f.size > 0 ? formatBytes(f.size) : "Unknown size");
                                fs.setTextSize(11.5f);
                                fs.setTextColor(Color.parseColor("#2563EB"));
                                row.addView(fs);

                                row.setOnClickListener(cv -> {
                                    input.setText(f.resolveUrl());
                                    listScroll.setVisibility(View.GONE);
                                    startBinaryDownload(a, f.resolveUrl(), f.fileName(), f.size,
                                            fileLabel, bar, statsLabel, dlBtn, d, onDone);
                                });
                                LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                itemLp.bottomMargin = dp(a, 8);
                                fileList.addView(row, itemLp);
                            }
                            listScroll.setVisibility(View.VISIBLE);
                        });
                    } catch (Throwable e) {
                        main.post(() -> {
                            dlBtn.setEnabled(true);
                            dlBtn.setAlpha(1f);
                            statsLabel.setText("Fetch failed: " + e.getMessage());
                        });
                    }
                }, "zero-hf-fetch").start();
                return;
            }

            String urlStr = normalizeHfUrl(raw);
            if (!urlStr.startsWith("http")) {
                Toast.makeText(a, "Enter a valid https:// Hugging Face link or owner/repo.", Toast.LENGTH_SHORT).show();
                return;
            }
            String fname = extractFileName(urlStr);
            if (!fname.toLowerCase(Locale.ROOT).endsWith(".gguf")) {
                statsLabel.setText("Link does not end with .gguf! Paste a repo URL (owner/repo) to browse files.");
                statsLabel.setVisibility(View.VISIBLE);
                return;
            }
            startBinaryDownload(a, urlStr, fname, 0, fileLabel, bar, statsLabel, dlBtn, d, onDone);
        };

        dlBtn.setOnClickListener(v -> startDirectRef[0].run());

        box.addView(btnRow, rp);
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            d.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    private static void startBinaryDownload(Activity a, String urlStr, String rawFileName, long knownTotal,
                                            TextView fileLabel, ProgressBar bar, TextView statsLabel,
                                            TextView dlBtn, Dialog d, Runnable onDone) {
        final String finalName = rawFileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        fileLabel.setText(finalName);
        fileLabel.setVisibility(View.VISIBLE);
        bar.setIndeterminate(true);
        bar.setProgress(0);
        bar.setVisibility(View.VISIBLE);
        statsLabel.setText("Connecting to Hugging Face CDN…");
        statsLabel.setVisibility(View.VISIBLE);
        dlBtn.setEnabled(false);
        dlBtn.setAlpha(0.6f);
        cancelReq.set(false);
        downloading.set(true);

        new Thread(() -> {
            File part = new File(modelsDir(a), finalName + ".part");
            File target = new File(modelsDir(a), finalName);
            HttpURLConnection conn = null;
            try {
                conn = openWithRedirects(urlStr, "application/octet-stream,*/*");
                String ctype = conn.getContentType();
                String lowType = ctype == null ? "" : ctype.toLowerCase(Locale.ROOT);
                // Reject HTML/JSON/text error pages immediately — NEVER save them as .gguf!
                if (lowType.contains("text/html") || lowType.contains("text/plain") || lowType.contains("application/json")) {
                    throw new IllegalStateException("Server returned " + ctype + " instead of a binary .gguf file. Check the link or repo permissions.");
                }
                long total = conn.getContentLengthLong();
                if (total <= 0 && knownTotal > 0) total = knownTotal;
                final long finalTotal = total;

                long got = 0;
                long lastBytes = 0;
                long lastMs = System.currentTimeMillis();
                double speed = 0;
                byte[] magic = new byte[4];
                int magicRead = 0;

                try (InputStream in = conn.getInputStream();
                     FileOutputStream fos = new FileOutputStream(part)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        if (cancelReq.get()) throw new InterruptedException("Cancelled");
                        if (magicRead < 4) {
                            int need = Math.min(4 - magicRead, n);
                            System.arraycopy(buf, 0, magic, magicRead, need);
                            magicRead += need;
                            if (magicRead == 4) {
                                // Validate real GGUF magic header ('G','G','U','F')
                                if (magic[0] != 'G' || magic[1] != 'G' || magic[2] != 'U' || magic[3] != 'F') {
                                    throw new IllegalStateException("Downloaded data is not a valid GGUF binary (bad header). Check your link!");
                                }
                            }
                        }
                        fos.write(buf, 0, n);
                        got += n;
                        long now = System.currentTimeMillis();
                        if (now - lastMs >= 250) {
                            speed = (got - lastBytes) * 1000.0 / Math.max(1L, now - lastMs);
                            lastBytes = got;
                            lastMs = now;
                            final int pct = finalTotal > 0 ? (int) Math.min(100, (got * 100L) / finalTotal) : 0;
                            final String st = finalTotal > 0
                                    ? String.format(Locale.ROOT, "%s / %s  •  %d%%  •  %s/s",
                                    formatBytes(got), formatBytes(finalTotal), pct, formatBytes((long) speed))
                                    : String.format(Locale.ROOT, "%s  •  %s/s",
                                    formatBytes(got), formatBytes((long) speed));
                            main.post(() -> {
                                bar.setIndeterminate(finalTotal <= 0);
                                bar.setProgress(pct);
                                statsLabel.setText(st);
                            });
                        }
                    }
                }
                if (got < 1024) {
                    throw new IllegalStateException("File too small (" + got + " B) — download failed.");
                }
                if (target.exists()) target.delete();
                if (!part.renameTo(target)) {
                    throw new IllegalStateException("Could not save downloaded file.");
                }
                final long finalSize = target.length();
                main.post(() -> {
                    downloading.set(false);
                    bar.setIndeterminate(false);
                    bar.setProgress(100);
                    statsLabel.setText("Complete • " + formatBytes(finalSize));
                    Toast.makeText(a, "Downloaded " + finalName + " (" + formatBytes(finalSize) + ")", Toast.LENGTH_LONG).show();
                    d.dismiss();
                    if (onDone != null) onDone.run();
                });
            } catch (InterruptedException ce) {
                if (part.exists()) part.delete();
                main.post(() -> {
                    downloading.set(false);
                    Toast.makeText(a, "Download cancelled", Toast.LENGTH_SHORT).show();
                });
            } catch (Throwable e) {
                if (part.exists()) part.delete();
                main.post(() -> {
                    downloading.set(false);
                    bar.setIndeterminate(false);
                    bar.setVisibility(View.GONE);
                    dlBtn.setEnabled(true);
                    dlBtn.setAlpha(1f);
                    statsLabel.setText("Error: " + e.getMessage());
                    Toast.makeText(a, "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "zero-hf-download").start();
    }

    static void copyRunCommand(Context c, File modelFile) {
        String cmd = "llama-server -m \"" + modelFile.getAbsolutePath() + "\" --host 127.0.0.1 --port 8080 -c 4096";
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("llama-server", cmd));
        Toast.makeText(c, "Command copied! Run in Termux/Zero Linux, then select llama.cpp (127.0.0.1:8080).", Toast.LENGTH_LONG).show();
    }

    static String formatBytes(long b) {
        if (b >= 1024L * 1024L * 1024L) return String.format(Locale.ROOT, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0));
        if (b >= 1024L * 1024L) return String.format(Locale.ROOT, "%.1f MB", b / (1024.0 * 1024.0));
        if (b >= 1024L) return String.format(Locale.ROOT, "%.0f KB", b / 1024.0);
        return b + " B";
    }

    private static String extractFileName(String url) {
        String clean = url.split("\\?")[0];
        int idx = clean.lastIndexOf('/');
        return idx >= 0 && idx < clean.length() - 1 ? clean.substring(idx + 1) : "model.gguf";
    }

    private static String queryDisplayName(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Throwable ignored) {}
        return null;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
