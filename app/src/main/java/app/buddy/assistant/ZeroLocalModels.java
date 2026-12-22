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
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Local Offline .gguf Model Manager for Zero (inside LM Studio / Offline Models):
 * - Import / drop a .gguf file directly from device storage
 * - Built-in Hugging Face downloader with live file name, size (MB/GB), progress bar,
 *   live download speed (MB/s or KB/s), and Cancel button
 * - Ready-to-run llama-server command bridge for Zero Linux / Termux (port 8080, OpenAI-compatible)
 */
final class ZeroLocalModels {
    static final int REQ_GGUF = 25;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean downloading = new AtomicBoolean(false);
    private static final AtomicBoolean cancelReq = new AtomicBoolean(false);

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
        hint.setText("Paste a direct Hugging Face .gguf link (blob or resolve URL):");
        hint.setTextSize(12.5f);
        hint.setTextColor(Color.parseColor("#546489"));
        hint.setPadding(0, dp(a, 4), 0, dp(a, 10));
        box.addView(hint);

        final EditText input = new EditText(a);
        input.setHint("https://huggingface.co/.../model-Q4_K_M.gguf");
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
        cancelBtn.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
        cancelBtn.setOnClickListener(v -> {
            cancelReq.set(true);
            d.dismiss();
        });
        btnRow.addView(cancelBtn);

        final TextView dlBtn = new TextView(a);
        dlBtn.setText("Download");
        dlBtn.setTextSize(14);
        dlBtn.setTextColor(Color.WHITE);
        dlBtn.setTypeface(Ui.sans(a, 700));
        dlBtn.setPadding(dp(a, 20), dp(a, 10), dp(a, 20), dp(a, 10));
        GradientDrawable db = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#2563EB"), Color.parseColor("#7C3AED")});
        db.setCornerRadius(dp(a, 99));
        dlBtn.setBackground(db);
        btnRow.addView(dlBtn);

        dlBtn.setOnClickListener(v -> {
            if (downloading.get()) return;
            String urlStr = normalizeHfUrl(input.getText().toString());
            if (!urlStr.startsWith("http")) {
                Toast.makeText(a, "Enter a valid https:// Hugging Face link.", Toast.LENGTH_SHORT).show();
                return;
            }
            String fname = extractFileName(urlStr);
            if (!fname.toLowerCase(Locale.ROOT).endsWith(".gguf")) fname = fname + ".gguf";
            final String finalName = fname.replaceAll("[^a-zA-Z0-9._-]", "_");

            fileLabel.setText(finalName);
            fileLabel.setVisibility(View.VISIBLE);
            bar.setProgress(0);
            bar.setVisibility(View.VISIBLE);
            statsLabel.setText("Connecting…");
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
                    String currentUrl = urlStr;
                    for (int hops = 0; hops < 6; hops++) {
                        conn = (HttpURLConnection) new URL(currentUrl).openConnection();
                        conn.setInstanceFollowRedirects(true);
                        conn.setConnectTimeout(15000);
                        conn.setReadTimeout(30000);
                        conn.setRequestProperty("User-Agent", "Zero-Android/1.0");
                        int code = conn.getResponseCode();
                        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                            String loc = conn.getHeaderField("Location");
                            conn.disconnect();
                            if (loc == null) throw new IllegalStateException("Redirect missing location");
                            currentUrl = loc;
                            continue;
                        }
                        if (code >= 400) throw new IllegalStateException("HTTP " + code);
                        break;
                    }
                    long total = conn.getContentLengthLong();
                    long got = 0;
                    long startMs = System.currentTimeMillis();
                    long lastUiMs = 0;
                    try (InputStream in = conn.getInputStream();
                         FileOutputStream fos = new FileOutputStream(part)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) >= 0) {
                            if (cancelReq.get()) throw new InterruptedException("Cancelled");
                            fos.write(buf, 0, n);
                            got += n;
                            long now = System.currentTimeMillis();
                            if (now - lastUiMs > 220) {
                                lastUiMs = now;
                                double secs = Math.max(0.25, (now - startMs) / 1000.0);
                                double speed = got / secs;
                                final int pct = total > 0 ? (int) Math.min(100, (got * 100L) / total) : 0;
                                final String st = total > 0
                                        ? String.format(Locale.ROOT, "%s / %s  •  %d%%  •  %s/s",
                                        formatBytes(got), formatBytes(total), pct, formatBytes((long) speed))
                                        : String.format(Locale.ROOT, "%s  •  %s/s",
                                        formatBytes(got), formatBytes((long) speed));
                                main.post(() -> {
                                    bar.setIndeterminate(total <= 0);
                                    bar.setProgress(pct);
                                    statsLabel.setText(st);
                                });
                            }
                        }
                    }
                    if (target.exists()) target.delete();
                    part.renameTo(target);
                    final long finalSize = target.length();
                    main.post(() -> {
                        downloading.set(false);
                        bar.setIndeterminate(false);
                        bar.setProgress(100);
                        statsLabel.setText("Complete • " + formatBytes(finalSize));
                        Toast.makeText(a, "Downloaded " + finalName, Toast.LENGTH_LONG).show();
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
                        dlBtn.setEnabled(true);
                        dlBtn.setAlpha(1f);
                        statsLabel.setText("Error: " + e.getMessage());
                        Toast.makeText(a, "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }, "zero-hf-download").start();
        });

        box.addView(btnRow, rp);
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            d.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        d.show();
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
