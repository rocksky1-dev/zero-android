package app.buddy.assistant;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.OvershootInterpolator;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Professional inline chat file & media card renderer for Zero:
 *  - Color-coded icons & clean labels for .txt, .md, .zip, .html, .css, .js/.ts, .py,
 *    .java/.kt, .json/.xml, .apk, .glb/.gltf/.obj/.blend, .pdf, images, videos & audio.
 *  - Strips random hex attachment prefixes (e.g. "9e519113_SKILL.md" -> "SKILL.md").
 *  - Built-in "Preview" button for .html/.htm websites (full-screen WebView browser)
 *    and .glb/.gltf 3D models (interactive drag-to-orbit viewer).
 *  - Animated Save button (bounce -> "Saving…" -> emerald spring "✓ Saved").
 */
final class ZeroMediaCard {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static MediaPlayer activePlayer;
    private static TextView activePlayBtn;

    static View build(Context c, File file, Runnable onOpen) {
        if (file == null || !file.exists()) return null;
        String name = file.getName();
        String low = name.toLowerCase(Locale.ROOT);
        if (isImage(low)) return buildImageCard(c, file, name, onOpen);
        if (isVideo(low)) return buildVideoCard(c, file, name, onOpen);
        if (isAudio(low)) {
            View v = buildAudioCard(c, file, name);
            v.setOnClickListener(x -> { if (onOpen != null) onOpen.run(); });
            return v;
        }
        return buildGenericCard(c, file, name, onOpen);
    }

    static boolean isMedia(File f) {
        if (f == null || !f.exists()) return false;
        String low = f.getName().toLowerCase(Locale.ROOT);
        return isImage(low) || isVideo(low) || isAudio(low);
    }

    private static boolean isImage(String low) {
        return low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
                || low.endsWith(".webp") || low.endsWith(".gif");
    }

    private static boolean isVideo(String low) {
        return low.endsWith(".mp4") || low.endsWith(".mov") || low.endsWith(".webm")
                || low.endsWith(".mkv") || low.endsWith(".3gp");
    }

    private static boolean isAudio(String low) {
        return low.endsWith(".mp3") || low.endsWith(".wav") || low.endsWith(".ogg")
                || low.endsWith(".m4a") || low.endsWith(".aac");
    }

    private static boolean isHtml(String low) {
        return low.endsWith(".html") || low.endsWith(".htm") || low.endsWith(".svg");
    }

    private static boolean is3dGlb(String low) {
        return low.endsWith(".glb") || low.endsWith(".gltf");
    }

    static boolean isTextFile(String name) {
        if (name == null) return false;
        String low = name.toLowerCase(Locale.ROOT);
        String[] exts = {
                ".txt", ".md", ".markdown", ".log", ".csv", ".tsv",
                ".json", ".xml", ".yaml", ".yml", ".toml", ".ini", ".conf", ".env", ".properties",
                ".py", ".java", ".kt", ".kts", ".js", ".mjs", ".cjs", ".ts", ".tsx", ".jsx",
                ".css", ".scss", ".less", ".sql", ".sh", ".bash", ".zsh",
                ".c", ".h", ".cpp", ".hpp", ".rs", ".go", ".php", ".rb", ".swift", ".dart", ".gradle", ".gitignore"
        };
        for (String e : exts) if (low.endsWith(e)) return true;
        return false;
    }

    /** Strips internal random hex prefixes like "9e519113_SKILL.md" -> "SKILL.md". */
    private static String cleanName(String raw) {
        if (raw == null) return "";
        if (raw.matches("^[0-9a-f]{7,12}_.+")) {
            return raw.substring(raw.indexOf('_') + 1);
        }
        return raw;
    }

    private static final class FileBadge {
        final String tag;
        final String typeLabel;
        final int bg;
        final int fg;
        final int drawableRes;

        FileBadge(String tag, String typeLabel, int bg, int fg, int drawableRes) {
            this.tag = tag;
            this.typeLabel = typeLabel;
            this.bg = bg;
            this.fg = fg;
            this.drawableRes = drawableRes;
        }
    }

    private static FileBadge badgeFor(String low) {
        if (low.endsWith(".html") || low.endsWith(".htm")) return new FileBadge("HTML", "HTML WEBSITE", 0xFFFFEDD5, 0xFFEA580C, 0);
        if (low.endsWith(".css")) return new FileBadge("CSS", "STYLESHEET", 0xFFE0F2FE, 0xFF0284C7, 0);
        if (low.endsWith(".js") || low.endsWith(".mjs")) return new FileBadge("JS", "JAVASCRIPT", 0xFFFEF9C3, 0xFFA16207, 0);
        if (low.endsWith(".ts") || low.endsWith(".tsx")) return new FileBadge("TS", "TYPESCRIPT", 0xFFDBEAFE, 0xFF1D4ED8, 0);
        if (low.endsWith(".py")) return new FileBadge("PY", "PYTHON", 0xFFDBEAFE, 0xFF2563EB, 0);
        if (low.endsWith(".java")) return new FileBadge("JAVA", "JAVA CODE", 0xFFFEE2E2, 0xFFDC2626, 0);
        if (low.endsWith(".kt")) return new FileBadge("KT", "KOTLIN", 0xFFEDE9FE, 0xFF7C3AED, 0);
        if (low.endsWith(".md")) return new FileBadge("MD", "MARKDOWN", 0xFFEDE9FE, 0xFF6D28D9, 0);
        if (low.endsWith(".txt") || low.endsWith(".log")) return new FileBadge("TXT", "TEXT FILE", 0xFFE2E8F0, 0xFF334155, 0);
        if (low.endsWith(".json") || low.endsWith(".xml") || low.endsWith(".yaml") || low.endsWith(".yml"))
            return new FileBadge("DATA", "CONFIG / DATA", 0xFFCCFBF1, 0xFF0F766E, 0);
        if (low.endsWith(".zip") || low.endsWith(".tar") || low.endsWith(".gz") || low.endsWith(".rar") || low.endsWith(".7z"))
            return new FileBadge("ZIP", "ARCHIVE", 0xFFFEF3C7, 0xFFB45309, 0);
        if (low.endsWith(".apk")) return new FileBadge("APK", "ANDROID APP", 0xFFDCFCE7, 0xFF15803D, 0);
        if (low.endsWith(".glb") || low.endsWith(".gltf") || low.endsWith(".obj") || low.endsWith(".blend"))
            return new FileBadge("3D", "3D MODEL", 0xFFFFEDD5, 0xFFEA580C, R.drawable.ic_skill_blender);
        if (low.endsWith(".pdf")) return new FileBadge("PDF", "PDF DOCUMENT", 0xFFFEE2E2, 0xFFB91C1C, 0);
        if (low.endsWith(".csv") || low.endsWith(".xlsx")) return new FileBadge("CSV", "SPREADSHEET", 0xFFDCFCE7, 0xFF047857, 0);
        if (low.endsWith(".svg")) return new FileBadge("SVG", "VECTOR IMAGE", 0xFFFFEDD5, 0xFFC2410C, 0);
        return new FileBadge("FILE", "DOCUMENT", 0xFFEFF6FF, 0xFF1D4ED8, 0);
    }

    private static View buildFileIconTile(Context c, String low) {
        FileBadge b = badgeFor(low);
        FrameLayout tile = new FrameLayout(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(c, 12));
        bg.setColor(b.bg);
        tile.setBackground(bg);

        if (b.drawableRes != 0) {
            ImageView iv = new ImageView(c);
            iv.setImageResource(b.drawableRes);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(iv, new FrameLayout.LayoutParams(dp(c, 26), dp(c, 26), Gravity.CENTER));
        } else {
            TextView tv = new TextView(c);
            tv.setText(b.tag);
            tv.setTextColor(b.fg);
            tv.setTextSize(b.tag.length() >= 4 ? 9.5f : 11f);
            tv.setTypeface(Ui.sans(c, 800));
            tv.setGravity(Gravity.CENTER);
            tile.addView(tv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }
        return tile;
    }

    private static View buildImageCard(Context c, File file, String name, Runnable onOpen) {
        LinearLayout card = cardWrap(c);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setAdjustViewBounds(true);
        Bitmap bmp = decodeSampled(file, 900);
        if (bmp != null) iv.setImageBitmap(bmp);
        iv.setOnClickListener(v -> { if (onOpen != null) onOpen.run(); });
        FrameLayout frame = new FrameLayout(c);
        frame.addView(iv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(c, 220)));
        card.addView(frame);
        card.addView(footerRow(c, file, name, false));
        return card;
    }

    private static View buildVideoCard(Context c, File file, String name, Runnable onOpen) {
        LinearLayout card = cardWrap(c);
        FrameLayout frame = new FrameLayout(c);
        ImageView thumb = new ImageView(c);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundColor(Color.parseColor("#0F172A"));
        Bitmap bmp = extractVideoFrame(file);
        if (bmp != null) thumb.setImageBitmap(bmp);
        frame.addView(thumb, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(c, 210)));

        TextView play = new TextView(c);
        play.setText("▶");
        play.setTextSize(26);
        play.setTextColor(Color.WHITE);
        play.setGravity(Gravity.CENTER);
        GradientDrawable pb = new GradientDrawable();
        pb.setShape(GradientDrawable.OVAL);
        pb.setColor(0xBB0B1636);
        pb.setStroke(dp(c, 2), 0xDDFFFFFF);
        play.setBackground(pb);
        frame.addView(play, new FrameLayout.LayoutParams(dp(c, 58), dp(c, 58), Gravity.CENTER));
        frame.setOnClickListener(v -> { if (onOpen != null) onOpen.run(); });

        card.addView(frame);
        card.addView(footerRow(c, file, name, false));
        return card;
    }

    private static View buildAudioCard(Context c, File file, String name) {
        LinearLayout card = cardWrap(c);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));

        final TextView playBtn = new TextView(c);
        playBtn.setText("▶");
        playBtn.setTextSize(16);
        playBtn.setTextColor(Color.WHITE);
        playBtn.setGravity(Gravity.CENTER);
        GradientDrawable pb = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF2563EB, 0xFF7C3AED});
        pb.setShape(GradientDrawable.OVAL);
        playBtn.setBackground(pb);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(c, 42), dp(c, 42));
        pp.setMarginEnd(dp(c, 12));
        row.addView(playBtn, pp);

        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView tvName = new TextView(c);
        tvName.setText(cleanName(name));
        tvName.setTextSize(13.5f);
        tvName.setTextColor(Ui.DARK ? 0xFFF1F5F9 : Color.parseColor("#0B1636"));
        tvName.setTypeface(Ui.sans(c, 600));
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        info.addView(tvName);

        TextView tvSize = new TextView(c);
        tvSize.setText(ZeroLocalModels.formatBytes(file.length()) + " · AUDIO");
        tvSize.setTextSize(11);
        tvSize.setTextColor(Ui.DARK ? 0xFF94A3B8 : Color.parseColor("#546489"));
        info.addView(tvSize);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ip.setMarginEnd(dp(c, 10));
        row.addView(info, ip);

        row.addView(makeAnimatedSaveBtn(c, file));

        playBtn.setOnClickListener(v -> toggleAudio(c, file, playBtn));
        card.addView(row);
        return card;
    }

    private static View buildGenericCard(Context c, File file, String name, Runnable onOpen) {
        LinearLayout card = cardWrap(c);
        card.addView(footerRow(c, file, name, true));
        card.setOnClickListener(v -> {
            String low = name.toLowerCase(Locale.ROOT);
            if (isHtml(low) && c instanceof Activity) {
                openHtmlPreview((Activity) c, file);
            } else if (is3dGlb(low) && c instanceof Activity) {
                openGlbPreview((Activity) c, file);
            } else if (isTextFile(low) && c instanceof Activity) {
                openTextViewer((Activity) c, file);
            } else if (onOpen != null) {
                onOpen.run();
            }
        });
        return card;
    }

    private static LinearLayout cardWrap(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.DARK ? 0xFF111C2E : Color.parseColor("#F8FAFF"));
        bg.setCornerRadius(dp(c, 18));
        bg.setStroke(dp(c, 1), Ui.DARK ? 0x33FFFFFF : Color.parseColor("#D6E4FF"));
        card.setBackground(bg);
        card.setElevation(dp(c, 2));
        card.setClipToOutline(true);
        return card;
    }

    private static LinearLayout footerRow(Context c, File file, String name, boolean showFileIcon) {
        String low = name.toLowerCase(Locale.ROOT);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 11), dp(c, 10), dp(c, 11), dp(c, 10));

        if (showFileIcon) {
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(dp(c, 42), dp(c, 42));
            tp.setMarginEnd(dp(c, 11));
            row.addView(buildFileIconTile(c, low), tp);
        }

        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView fn = new TextView(c);
        fn.setText(cleanName(name));
        fn.setTextSize(13.2f);
        fn.setTextColor(Ui.DARK ? 0xFFF1F5F9 : Color.parseColor("#0B1636"));
        fn.setTypeface(Ui.sans(c, 700));
        fn.setSingleLine(true);
        fn.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        info.addView(fn);

        FileBadge b = badgeFor(low);
        TextView sz = new TextView(c);
        sz.setText(ZeroLocalModels.formatBytes(file.length()) + (showFileIcon ? (" · " + b.typeLabel) : ""));
        sz.setTextSize(11);
        sz.setTextColor(Ui.DARK ? 0xFF94A3B8 : Color.parseColor("#546489"));
        sz.setSingleLine(true);
        info.addView(sz);

        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ip.setMarginEnd(dp(c, 10));
        row.addView(info, ip);

        if ((isHtml(low) || is3dGlb(low)) && c instanceof Activity) {
            TextView pv = new TextView(c);
            pv.setText(is3dGlb(low) ? "3D View" : "Preview");
            pv.setTextSize(11.5f);
            pv.setTextColor(Ui.DARK ? 0xFFBFDBFE : 0xFF1D4ED8);
            pv.setTypeface(Ui.sans(c, 700));
            pv.setPadding(dp(c, 10), dp(c, 7), dp(c, 10), dp(c, 7));
            GradientDrawable pbg = new GradientDrawable();
            pbg.setCornerRadius(dp(c, 99));
            pbg.setColor(Ui.DARK ? 0x332563EB : 0xFFDBEAFE);
            pv.setBackground(pbg);
            LinearLayout.LayoutParams pvp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pvp.setMarginEnd(dp(c, 6));
            pv.setOnClickListener(v -> {
                v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).withEndAction(() ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()).start();
                if (is3dGlb(low)) openGlbPreview((Activity) c, file);
                else openHtmlPreview((Activity) c, file);
            });
            row.addView(pv, pvp);
        }

        row.addView(makeAnimatedSaveBtn(c, file));
        return row;
    }

    /** Sleek animated Save pill: bounce press -> Saving… -> emerald spring "✓ Saved". */
    private static TextView makeAnimatedSaveBtn(Context c, File file) {
        final TextView dl = new TextView(c);
        dl.setText("↓ Save");
        dl.setTextSize(12);
        dl.setTextColor(Color.WHITE);
        dl.setTypeface(Ui.sans(c, 700));
        dl.setPadding(dp(c, 13), dp(c, 7), dp(c, 13), dp(c, 7));
        final GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF2563EB, 0xFF1A7CFF});
        bg.setCornerRadius(dp(c, 99));
        dl.setBackground(bg);

        dl.setOnClickListener(v -> {
            v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).withEndAction(() -> {
                v.animate().scaleX(1f).scaleY(1f).setInterpolator(new OvershootInterpolator(2.2f)).setDuration(180).start();
                dl.setEnabled(false);
                dl.setText("Saving…");
                saveToDownloads(c, file, ok -> {
                    dl.setEnabled(true);
                    if (ok) {
                        GradientDrawable okBg = new GradientDrawable(
                                GradientDrawable.Orientation.LEFT_RIGHT,
                                new int[]{0xFF059669, 0xFF10B981});
                        okBg.setCornerRadius(dp(c, 99));
                        dl.setBackground(okBg);
                        dl.setText("✓ Saved");
                        dl.setScaleX(0.86f);
                        dl.setScaleY(0.86f);
                        dl.animate().scaleX(1f).scaleY(1f).setInterpolator(new OvershootInterpolator(2.5f)).setDuration(220).start();
                    } else {
                        dl.setText("↓ Save");
                    }
                });
            }).start();
        });
        return dl;
    }

    /** Full-screen built-in WebView browser preview for .html / .htm / .svg websites. */
    @SuppressLint("SetJavaScriptEnabled")
    static void openHtmlPreview(Activity a, File file) {
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0xFF0F172A));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFFFFFFF);

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(a, 8), dp(a, 12), dp(a, 8), dp(a, 10));
        top.setBackgroundColor(0xFF0F172A);

        ImageButton closeBtn = new ImageButton(a);
        closeBtn.setImageResource(R.drawable.ms_close);
        closeBtn.setColorFilter(Color.WHITE);
        closeBtn.setBackgroundColor(Color.TRANSPARENT);
        closeBtn.setOnClickListener(v -> d.dismiss());
        top.addView(closeBtn, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)));

        TextView titleTv = new TextView(a);
        titleTv.setText(cleanName(file.getName()) + " · Live Preview");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(13.5f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleTv.setPadding(dp(a, 6), 0, dp(a, 6), 0);
        top.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final WebView web = new WebView(a);
        TextView reloadBtn = new TextView(a);
        reloadBtn.setText("↻ Reload");
        reloadBtn.setTextColor(0xFF93C5FD);
        reloadBtn.setTextSize(12);
        reloadBtn.setTypeface(null, Typeface.BOLD);
        reloadBtn.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6));
        reloadBtn.setOnClickListener(v -> web.reload());
        top.addView(reloadBtn);

        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        web.setWebViewClient(new WebViewClient());
        web.loadUrl(Uri.fromFile(file).toString());

        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        d.setOnDismissListener(x -> { try { web.destroy(); } catch (Throwable ignored) {} });
        d.setContentView(root);
        d.show();
    }

    /** Full-screen interactive touch-orbit 3D GLB/GLTF viewer. */
    @SuppressLint("SetJavaScriptEnabled")
    static void openGlbPreview(Activity a, File file) {
        if (file.length() > 12L * 1024L * 1024L) {
            Toast.makeText(a, "3D file is larger than 12 MB — tap Save to open externally.", Toast.LENGTH_LONG).show();
            return;
        }
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B1120);

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(a, 8), dp(a, 12), dp(a, 8), dp(a, 10));
        top.setBackgroundColor(0xFF0F172A);

        ImageButton closeBtn = new ImageButton(a);
        closeBtn.setImageResource(R.drawable.ms_close);
        closeBtn.setColorFilter(Color.WHITE);
        closeBtn.setBackgroundColor(Color.TRANSPARENT);
        closeBtn.setOnClickListener(v -> d.dismiss());
        top.addView(closeBtn, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)));

        TextView titleTv = new TextView(a);
        titleTv.setText(cleanName(file.getName()) + " · 3D Orbit");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(13.5f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        top.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(top);

        final WebView web = new WebView(a);
        web.setBackgroundColor(0xFF0B1120);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        d.setOnDismissListener(x -> { try { web.destroy(); } catch (Throwable ignored) {} });
        d.setContentView(root);
        d.show();

        new Thread(() -> {
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream((int) file.length());
                try (FileInputStream in = new FileInputStream(file)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                }
                String b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
                String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                        + "<style>html,body{margin:0;height:100%;background:#0b1120;overflow:hidden;}"
                        + "model-viewer{width:100%;height:100%;}</style>"
                        + "<script type='module' src='https://unpkg.com/@google/model-viewer/dist/model-viewer.min.js'></script></head>"
                        + "<body><model-viewer src='data:model/gltf-binary;base64," + b64
                        + "' camera-controls auto-rotate shadow-intensity='1' environment-image='neutral'></model-viewer></body></html>";
                MAIN.post(() -> web.loadDataWithBaseURL("https://zero.local/", html, "text/html", "utf-8", null));
            } catch (Throwable e) {
                MAIN.post(() -> Toast.makeText(a, "3D preview failed.", Toast.LENGTH_SHORT).show());
            }
        }, "zero-card-glb").start();
    }

    /** Full-screen built-in instant Text/Code/Markdown viewer inside Zero. */
    static void openTextViewer(Activity a, File file) {
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0xFF0B1120));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B1120);

        // Toolbar
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(a, 8), dp(a, 12), dp(a, 10), dp(a, 10));
        top.setBackgroundColor(0xFF0F172A);

        ImageButton closeBtn = new ImageButton(a);
        closeBtn.setImageResource(R.drawable.ms_close);
        closeBtn.setColorFilter(Color.WHITE);
        closeBtn.setBackgroundColor(Color.TRANSPARENT);
        closeBtn.setOnClickListener(v -> d.dismiss());
        top.addView(closeBtn, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)));

        LinearLayout tCol = new LinearLayout(a);
        tCol.setOrientation(LinearLayout.VERTICAL);
        tCol.setPadding(dp(a, 6), 0, dp(a, 8), 0);
        TextView titleTv = new TextView(a);
        titleTv.setText(cleanName(file.getName()));
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(14);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        tCol.addView(titleTv);

        final TextView subTv = new TextView(a);
        subTv.setText(ZeroLocalModels.formatBytes(file.length()) + " · Loading…");
        subTv.setTextColor(0xFF94A3B8);
        subTv.setTextSize(11);
        tCol.addView(subTv);
        top.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView copyBtn = new TextView(a);
        copyBtn.setText("Copy");
        copyBtn.setTextColor(0xFFE2E8F0);
        copyBtn.setTextSize(12);
        copyBtn.setTypeface(Ui.sans(a, 700));
        copyBtn.setPadding(dp(a, 11), dp(a, 6), dp(a, 11), dp(a, 6));
        GradientDrawable cb = new GradientDrawable();
        cb.setCornerRadius(dp(a, 99));
        cb.setColor(0x28FFFFFF);
        copyBtn.setBackground(cb);
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbp.setMarginEnd(dp(a, 6));
        top.addView(copyBtn, cbp);

        top.addView(makeAnimatedSaveBtn(a, file));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Scrollable monospace viewer
        android.widget.ScrollView vScroll = new android.widget.ScrollView(a);
        vScroll.setFillViewport(true);
        android.widget.HorizontalScrollView hScroll = new android.widget.HorizontalScrollView(a);
        hScroll.setFillViewport(true);

        final TextView codeTv = new TextView(a);
        codeTv.setText("Loading file…");
        codeTv.setTextColor(0xFFE2E8F0);
        codeTv.setTextSize(12.5f);
        codeTv.setTypeface(Typeface.MONOSPACE);
        codeTv.setTextIsSelectable(true);
        codeTv.setLineSpacing(dp(a, 2), 1.12f);
        codeTv.setPadding(dp(a, 14), dp(a, 12), dp(a, 18), dp(a, 28));
        hScroll.addView(codeTv, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        vScroll.addView(hScroll, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(vScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        d.setContentView(root);
        d.show();

        final String[] loaded = {""};
        copyBtn.setOnClickListener(v -> {
            if (loaded[0].isEmpty()) return;
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText(cleanName(file.getName()), loaded[0]));
                Toast.makeText(a, "Copied to clipboard", Toast.LENGTH_SHORT).show();
            }
        });

        new Thread(() -> {
            try {
                int maxBytes = 512 * 1024;
                boolean truncated = file.length() > maxBytes;
                ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(file.length(), maxBytes));
                try (FileInputStream in = new FileInputStream(file)) {
                    byte[] buf = new byte[8192];
                    int left = maxBytes;
                    int n;
                    while (left > 0 && (n = in.read(buf, 0, Math.min(buf.length, left))) != -1) {
                        out.write(buf, 0, n);
                        left -= n;
                    }
                }
                String txt = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
                if (truncated) txt += "\n\n… (Preview capped at first 512 KB — tap Save for full file)";
                final String finalTxt = txt;
                int lines = 1;
                for (int i = 0; i < finalTxt.length(); i++) if (finalTxt.charAt(i) == '\n') lines++;
                final int lineCount = lines;
                MAIN.post(() -> {
                    loaded[0] = finalTxt;
                    codeTv.setText(finalTxt.isEmpty() ? "(Empty file)" : finalTxt);
                    subTv.setText(ZeroLocalModels.formatBytes(file.length()) + " · " + lineCount + " lines"
                            + (truncated ? " · Preview" : ""));
                });
            } catch (Throwable e) {
                MAIN.post(() -> {
                    codeTv.setText("Could not read file: " + e.getMessage());
                    subTv.setText("Read error");
                });
            }
        }, "zero-text-view").start();
    }

    private static void toggleAudio(Context c, File file, TextView btn) {
        try {
            if (activePlayer != null && activePlayBtn == btn && activePlayer.isPlaying()) {
                activePlayer.pause();
                btn.setText("▶");
                return;
            }
            if (activePlayer != null) {
                try { activePlayer.stop(); activePlayer.release(); } catch (Throwable ignored) {}
                if (activePlayBtn != null) activePlayBtn.setText("▶");
                activePlayer = null;
            }
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(file.getAbsolutePath());
            mp.setOnCompletionListener(m -> {
                btn.setText("▶");
                m.release();
                if (activePlayer == m) activePlayer = null;
            });
            mp.prepare();
            mp.start();
            activePlayer = mp;
            activePlayBtn = btn;
            btn.setText("⏸");
        } catch (Throwable e) {
            Toast.makeText(c, "Cannot play audio: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private interface SaveCb { void onDone(boolean ok); }

    static void saveToDownloads(Context c, File file) {
        saveToDownloads(c, file, null);
    }

    private static void saveToDownloads(Context c, File file, SaveCb cb) {
        new Thread(() -> {
            try {
                String outName = cleanName(file.getName());
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, outName);
                cv.put(MediaStore.Downloads.MIME_TYPE, guessMime(outName));
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Zero");
                Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IllegalStateException("MediaStore unavailable");
                try (FileInputStream in = new FileInputStream(file);
                     OutputStream out = c.getContentResolver().openOutputStream(uri)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                    out.flush();
                }
                MAIN.post(() -> {
                    Toast.makeText(c, "Saved to Downloads/Zero/" + outName, Toast.LENGTH_LONG).show();
                    if (cb != null) cb.onDone(true);
                });
            } catch (Throwable e) {
                MAIN.post(() -> {
                    Toast.makeText(c, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    if (cb != null) cb.onDone(false);
                });
            }
        }, "zero-media-save").start();
    }

    private static String guessMime(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        if (low.endsWith(".png")) return "image/png";
        if (low.endsWith(".jpg") || low.endsWith(".jpeg")) return "image/jpeg";
        if (low.endsWith(".webp")) return "image/webp";
        if (low.endsWith(".gif")) return "image/gif";
        if (low.endsWith(".mp4")) return "video/mp4";
        if (low.endsWith(".webm")) return "video/webm";
        if (low.endsWith(".mp3")) return "audio/mpeg";
        if (low.endsWith(".wav")) return "audio/wav";
        if (low.endsWith(".ogg")) return "audio/ogg";
        if (low.endsWith(".m4a")) return "audio/mp4";
        if (low.endsWith(".html") || low.endsWith(".htm")) return "text/html";
        if (low.endsWith(".css")) return "text/css";
        if (low.endsWith(".js")) return "application/javascript";
        if (low.endsWith(".py")) return "text/x-python";
        if (low.endsWith(".md")) return "text/markdown";
        if (low.endsWith(".txt")) return "text/plain";
        if (low.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (low.endsWith(".zip")) return "application/zip";
        return "application/octet-stream";
    }

    private static Bitmap decodeSampled(File f, int maxPx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int s = 1;
            while (Math.max(o.outWidth / s, o.outHeight / s) > maxPx) s *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap extractVideoFrame(File f) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            return r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try { r.release(); } catch (Throwable ignored) {}
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
