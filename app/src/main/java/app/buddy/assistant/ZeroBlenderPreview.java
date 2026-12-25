package app.buddy.assistant;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import static app.buddy.assistant.Ui.*;

/**
 * Live 1:1 Preview Monitor sheet for CLI-Anything Blender builds.
 * Watches /tmp/zero-blender-preview/ (with fallback scan of recent files in
 * /root/.buddy/work/) for:
 *  - hero.png / render.png / preview.png / final.png / *.png|jpg
 *  - workbench.png / wireframe.png / clay.png
 *  - prev_hero.png / prev.png
 *  - model.glb / model.gltf / model.obj / newest *.glb|gltf|obj
 *  - status.txt (live build stage label)
 */
final class ZeroBlenderPreview {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long POLL_MS = 1500L;

    private ZeroBlenderPreview() {
    }

    static File previewDir(Activity a) {
        return new File(Linux.root(a), "tmp/zero-blender-preview");
    }

    /** Square 1:1 container matching the CLI-Anything Preview Monitor aesthetic. */
    private static final class SquareFrame extends FrameLayout {
        SquareFrame(Activity a) {
            super(a);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, widthMeasureSpec);
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    static void show(Activity a) {
        LinearLayout root = column(a);
        final Dialog[] sheet = new Dialog[1];

        // Header with custom untinted Blender logo + pulsing LIVE pill
        LinearLayout header = row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(0, 0, 0, dp(a, 10));

        FrameLayout logoTile = new FrameLayout(a);
        logoTile.setBackground(rounded(a, DARK ? 0x33F97316 : 0xFFFFEDD5, 14));
        ImageView logoIv = new ImageView(a);
        logoIv.setImageResource(R.drawable.ic_skill_blender);
        logoIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logoTile.addView(logoIv, new FrameLayout.LayoutParams(dp(a, 28), dp(a, 28), Gravity.CENTER));
        header.addView(logoTile, new LinearLayout.LayoutParams(dp(a, 42), dp(a, 42)));

        LinearLayout hText = column(a);
        hText.setPaddingRelative(dp(a, 10), 0, dp(a, 8), 0);
        hText.addView(title(a, "Preview Monitor", 18));
        hText.addView(text(a, "Live 1:1 render & offline 3D viewer", 12, MUTED));
        header.addView(hText, weight1());

        TextView livePill = text(a, "● LIVE", 11, DARK ? 0xFF6EE7B7 : 0xFF047857);
        livePill.setTypeface(sans(a, 700));
        livePill.setPaddingRelative(dp(a, 9), dp(a, 4), dp(a, 9), dp(a, 4));
        livePill.setBackground(rounded(a, DARK ? 0x2E10B981 : 0xFFDCFCE7, 12));
        LinearLayout.LayoutParams lp = wrap();
        lp.setMarginEnd(dp(a, 8));
        header.addView(livePill, lp);

        ObjectAnimator pulse = ObjectAnimator.ofFloat(livePill, "alpha", 1f, 0.45f, 1f);
        pulse.setDuration(1400);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.start();

        ImageButton close = new ImageButton(a);
        close.setImageResource(R.drawable.ms_close);
        close.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        close.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));
        GradientDrawable cBg = new GradientDrawable();
        cBg.setShape(GradientDrawable.OVAL);
        cBg.setColor(DARK ? 0x22FFFFFF : 0xFFEFF4FF);
        close.setBackground(cBg);
        close.setColorFilter(TEXT);
        close.setOnClickListener(v -> {
            if (sheet[0] != null) sheet[0].dismiss();
        });
        header.addView(close, new LinearLayout.LayoutParams(dp(a, 36), dp(a, 36)));
        root.addView(header, full());

        // Mode Toggle Pill: HERO (PNG) vs 3D GLB/OBJ (Interactive Orbit)
        LinearLayout toggleRow = row(a);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(dp(a, 4), dp(a, 4), dp(a, 4), dp(a, 4));
        toggleRow.setBackground(rounded(a, DARK ? 0x22FFFFFF : 0xFFEFF4FF, 14));

        final TextView heroTab = text(a, "HERO PNG", 11, 0xFFFFFFFF);
        heroTab.setTypeface(sans(a, 700));
        heroTab.setGravity(Gravity.CENTER);
        heroTab.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6));
        toggleRow.addView(heroTab, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final TextView glbTab = text(a, "3D GLB (Drag & Orbit)", 11, MUTED);
        glbTab.setTypeface(sans(a, 700));
        glbTab.setGravity(Gravity.CENTER);
        glbTab.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6));
        toggleRow.addView(glbTab, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams trp = full();
        trp.bottomMargin = dp(a, 8);
        root.addView(toggleRow, trp);

        // Main 1:1 Stage (PNG ImageView + offline WebGL WebView for .glb/.gltf/.obj)
        SquareFrame heroBox = new SquareFrame(a);
        GradientDrawable hBg = new GradientDrawable();
        hBg.setCornerRadius(dp(a, 18));
        hBg.setColor(DARK ? 0xFF0F172A : 0xFFE2E8F0);
        hBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x44FFFFFF : 0xFFCBD5E1);
        heroBox.setBackground(hBg);
        heroBox.setClipToOutline(true);

        ImageView heroImg = new ImageView(a);
        heroImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        heroImg.setBackgroundColor(DARK ? 0xFF0F172A : 0xFFF1F5F9);
        heroBox.addView(heroImg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        final WebView glbWeb = new WebView(a);
        glbWeb.setVisibility(View.GONE);
        glbWeb.setBackgroundColor(0xFF0F172A);
        heroBox.addView(glbWeb, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView emptyHint = text(a,
                "Waiting for Blender 1:1 render…\nRun a Blender (3D) prompt and each stage appears live here.",
                12, DARK ? 0xFFCBD5E1 : 0xFF475569);
        emptyHint.setGravity(Gravity.CENTER);
        emptyHint.setPadding(dp(a, 24), dp(a, 24), dp(a, 24), dp(a, 24));
        heroBox.addView(emptyHint, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView heroBadge = text(a, "HERO", 10, 0xFF1D4ED8);
        heroBadge.setTypeface(sans(a, 800));
        heroBadge.setPaddingRelative(dp(a, 8), dp(a, 3), dp(a, 8), dp(a, 3));
        heroBadge.setBackground(rounded(a, 0xEEFFFFFF, 8));
        FrameLayout.LayoutParams hbp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        hbp.setMargins(dp(a, 10), dp(a, 10), 0, 0);
        heroBox.addView(heroBadge, hbp);

        LinearLayout.LayoutParams boxP = full();
        boxP.bottomMargin = dp(a, 10);
        root.addView(heroBox, boxP);

        // Mini-thumbnails row: WORKBENCH & PREV HERO
        LinearLayout thumbs = row(a);
        final String[] selectedSlot = {"hero"};
        final boolean[] glbMode = {false};

        FrameLayout wbCard = buildMiniCard(a, "WORKBENCH");
        ImageView wbImg = (ImageView) wbCard.getTag();
        LinearLayout.LayoutParams wbP = new LinearLayout.LayoutParams(0, dp(a, 80), 1f);
        wbP.setMarginEnd(dp(a, 6));
        thumbs.addView(wbCard, wbP);

        FrameLayout phCard = buildMiniCard(a, "PREV HERO");
        ImageView phImg = (ImageView) phCard.getTag();
        LinearLayout.LayoutParams phP = new LinearLayout.LayoutParams(0, dp(a, 80), 1f);
        phP.setMarginStart(dp(a, 6));
        thumbs.addView(phCard, phP);

        LinearLayout.LayoutParams tp = full();
        tp.bottomMargin = dp(a, 10);
        root.addView(thumbs, tp);

        // Active detected files (used by both viewer & Save buttons)
        final File[] activeFiles = new File[4]; // hero, workbench, prev_hero, model3d

        // Status + Action buttons row
        LinearLayout foot = row(a);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView statusTv = text(a, "Idle · /tmp/zero-blender-preview/", 11, MUTED);
        foot.addView(statusTv, weight1());

        TextView glbSaveBtn = text(a, "Save GLB", 11, DARK ? 0xFFFDE68A : 0xFF9A3412);
        glbSaveBtn.setTypeface(sans(a, 700));
        glbSaveBtn.setPaddingRelative(dp(a, 10), dp(a, 7), dp(a, 10), dp(a, 7));
        glbSaveBtn.setBackground(rounded(a, DARK ? 0x33F97316 : 0xFFFFEDD5, 11));
        LinearLayout.LayoutParams gsp = wrap();
        gsp.setMarginEnd(dp(a, 6));
        glbSaveBtn.setOnClickListener(v -> {
            File src = activeFiles[3] != null ? activeFiles[3] : new File(previewDir(a), "model.glb");
            copyOutput(a, src, "zero_model_", "." + ZeroGlbViewer.extOf(src));
        });
        foot.addView(glbSaveBtn, gsp);

        TextView saveBtn = text(a, "Save HERO", 11, 0xFFFFFFFF);
        saveBtn.setTypeface(sans(a, 700));
        saveBtn.setPaddingRelative(dp(a, 12), dp(a, 7), dp(a, 12), dp(a, 7));
        saveBtn.setBackground(rounded(a, 0xFFEA580C, 11));
        saveBtn.setOnClickListener(v -> {
            File src = activeFiles[0] != null ? activeFiles[0] : new File(previewDir(a), "hero.png");
            copyOutput(a, src, "zero_blender_", extWithDot(src, ".png"));
        });
        foot.addView(saveBtn, wrap());
        root.addView(foot, full());

        // Cached bitmaps & timestamps/sizes
        final long[] mtimes = new long[5]; // hero, workbench, prev_hero, status, glb
        final long[] sizes = new long[5];
        final String[] loadedGlbPath = {null};
        final Bitmap[] bms = new Bitmap[3];
        final boolean[] alive = {true};
        final boolean[] glbLoaded = {false};

        Runnable styleTabs = () -> {
            String modelLabel = activeFiles[3] != null ? "3D " + ZeroGlbViewer.extOf(activeFiles[3]).toUpperCase(Locale.ROOT) + " ✓" : "3D GLB (Drag & Orbit)";
            glbTab.setText(modelLabel);
            if (glbMode[0]) {
                glbTab.setBackground(rounded(a, 0xFFEA580C, 11));
                glbTab.setTextColor(0xFFFFFFFF);
                heroTab.setBackground(null);
                heroTab.setTextColor(MUTED);
            } else {
                heroTab.setBackground(rounded(a, 0xFF2563EB, 11));
                heroTab.setTextColor(0xFFFFFFFF);
                glbTab.setBackground(null);
                glbTab.setTextColor(MUTED);
            }
        };

        Runnable applyMain = () -> {
            styleTabs.run();
            if (glbMode[0]) {
                heroImg.setVisibility(View.GONE);
                heroBadge.setText(activeFiles[3] != null ? "3D " + ZeroGlbViewer.extOf(activeFiles[3]).toUpperCase(Locale.ROOT) : "3D GLB");
                if (glbLoaded[0]) {
                    glbWeb.setVisibility(View.VISIBLE);
                    emptyHint.setVisibility(View.GONE);
                } else {
                    glbWeb.setVisibility(View.GONE);
                    emptyHint.setText("No .glb / .obj model found yet.\nFinish a Blender (3D) build or export /tmp/zero-blender-preview/model.glb.");
                    emptyHint.setVisibility(View.VISIBLE);
                }
                return;
            }
            glbWeb.setVisibility(View.GONE);
            heroImg.setVisibility(View.VISIBLE);
            int idx = "workbench".equals(selectedSlot[0]) ? 1 : ("prev_hero".equals(selectedSlot[0]) ? 2 : 0);
            String label = idx == 1 ? "WORKBENCH" : (idx == 2 ? "PREV HERO" : "HERO");
            heroBadge.setText(label);
            Bitmap active = bms[idx] != null ? bms[idx] : bms[0];
            if (active != null) {
                heroImg.setImageBitmap(active);
                emptyHint.setVisibility(View.GONE);
            } else {
                heroImg.setImageDrawable(null);
                emptyHint.setText("Waiting for Blender 1:1 render…\nRun a Blender (3D) prompt and each stage appears live here.");
                emptyHint.setVisibility(View.VISIBLE);
            }
            wbImg.setImageBitmap(bms[1]);
            phImg.setImageBitmap(bms[2]);
        };

        File dir = previewDir(a);
        File workDir = new File(Linux.root(a), "root/.buddy/work");

        Runnable loadGlbNow = () -> {
            File gf = activeFiles[3];
            if (gf == null || !gf.isFile() || gf.length() < 32) {
                glbLoaded[0] = false;
                applyMain.run();
                return;
            }
            String p = gf.getAbsolutePath();
            if (glbLoaded[0] && p.equals(loadedGlbPath[0])
                    && gf.lastModified() == mtimes[4] && gf.length() == sizes[4]) {
                applyMain.run();
                return;
            }
            mtimes[4] = gf.lastModified();
            sizes[4] = gf.length();
            loadedGlbPath[0] = p;
            glbLoaded[0] = true;
            ZeroGlbViewer.loadModel(a, glbWeb, gf);
            applyMain.run();
        };

        heroTab.setOnClickListener(v -> {
            glbMode[0] = false;
            applyMain.run();
        });
        glbTab.setOnClickListener(v -> {
            glbMode[0] = true;
            applyMain.run();
            loadGlbNow.run();
        });
        wbCard.setOnClickListener(v -> {
            glbMode[0] = false;
            selectedSlot[0] = "workbench".equals(selectedSlot[0]) ? "hero" : "workbench";
            applyMain.run();
        });
        phCard.setOnClickListener(v -> {
            glbMode[0] = false;
            selectedSlot[0] = "prev_hero".equals(selectedSlot[0]) ? "hero" : "prev_hero";
            applyMain.run();
        });
        heroBox.setOnClickListener(v -> {
            if (!glbMode[0]) {
                selectedSlot[0] = "hero";
                applyMain.run();
            }
        });

        Runnable[] poll = new Runnable[1];
        poll[0] = () -> {
            if (!alive[0]) return;
            new Thread(() -> {
                boolean changed = false;

                File heroFile = findPreferred(dir, new String[]{"hero.png", "hero.jpg", "hero.jpeg", "hero.webp", "final.png", "render.png", "preview.png"}, true);
                File wbFile = findPreferred(dir, new String[]{"workbench.png", "wireframe.png", "clay.png", "workbench.jpg"}, false);
                File phFile = findPreferred(dir, new String[]{"prev_hero.png", "prev.png", "prev_hero.jpg"}, false);
                File glbFile = findPreferredModel(dir);

                // Fallback: if /tmp/zero-blender-preview/ has no hero or model yet, check recent files in active workspace
                if (heroFile == null) heroFile = findNewest(workDir, false, 2);
                if (glbFile == null) glbFile = findNewest(workDir, true, 2);

                File[] foundImgs = {heroFile, wbFile, phFile};
                for (int i = 0; i < 3; i++) {
                    File f = foundImgs[i];
                    activeFiles[i] = f;
                    if (f != null && f.isFile() && f.length() > 100
                            && (f.lastModified() != mtimes[i] || f.length() != sizes[i])) {
                        Bitmap bm = decodeSafe(f, 1024);
                        if (bm != null) {
                            bms[i] = bm;
                            mtimes[i] = f.lastModified();
                            sizes[i] = f.length();
                            changed = true;
                        }
                    }
                }

                boolean modelChanged = false;
                activeFiles[3] = glbFile;
                if (glbFile != null && glbFile.isFile() && glbFile.length() > 32) {
                    if (!glbFile.getAbsolutePath().equals(loadedGlbPath[0])
                            || glbFile.lastModified() != mtimes[4]
                            || glbFile.length() != sizes[4]) {
                        modelChanged = true;
                    }
                }

                File sf = new File(dir, "status.txt");
                String statusLine = null;
                if (sf.isFile() && (sf.lastModified() != mtimes[3] || sf.length() != sizes[3])) {
                    mtimes[3] = sf.lastModified();
                    sizes[3] = sf.length();
                    try (FileInputStream in = new FileInputStream(sf)) {
                        byte[] buf = new byte[512];
                        int n = in.read(buf);
                        if (n > 0) statusLine = new String(buf, 0, n, StandardCharsets.UTF_8).trim();
                    } catch (Throwable ignored) {}
                }

                final boolean doRedraw = changed;
                final boolean doModel = modelChanged;
                final String newStatus = statusLine;
                MAIN.post(() -> {
                    if (!alive[0]) return;
                    if (doRedraw) applyMain.run();
                    if (newStatus != null && !newStatus.isEmpty()) statusTv.setText(newStatus);
                    if (doModel) {
                        styleTabs.run();
                        if (glbMode[0]) loadGlbNow.run();
                    }
                    MAIN.postDelayed(poll[0], POLL_MS);
                });
            }, "zero-blender-poll").start();
        };

        styleTabs.run();
        sheet[0] = bottomSheet(a, root);
        sheet[0].setOnDismissListener(d -> {
            alive[0] = false;
            pulse.cancel();
            try { glbWeb.destroy(); } catch (Throwable ignored) {}
        });
        sheet[0].show();
        poll[0].run();
    }

    private static File findPreferred(File dir, String[] names, boolean fallbackNewestImg) {
        if (dir == null || !dir.isDirectory()) return null;
        for (String name : names) {
            File f = new File(dir, name);
            if (f.isFile() && f.length() > 100) return f;
        }
        if (fallbackNewestImg) return findNewest(dir, false, 1);
        return null;
    }

    private static File findPreferredModel(File dir) {
        if (dir == null || !dir.isDirectory()) return null;
        for (String name : new String[]{"model.glb", "model.gltf", "model.obj"}) {
            File f = new File(dir, name);
            if (f.isFile() && f.length() > 32) return f;
        }
        return findNewest(dir, true, 1);
    }

    private static File findNewest(File root, boolean wantModel, int maxDepth) {
        if (root == null || !root.isDirectory()) return null;
        File[] best = {null};
        int[] visited = {0};
        scanNewest(root, wantModel, 0, maxDepth, best, visited);
        return best[0];
    }

    private static void scanNewest(File dir, boolean wantModel, int depth, int maxDepth, File[] best, int[] visited) {
        if (depth > maxDepth || visited[0] > 120) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (++visited[0] > 400) return;
            if (f.isDirectory()) {
                String dn = f.getName();
                if (!dn.startsWith(".") && !"node_modules".equals(dn)) {
                    scanNewest(f, wantModel, depth + 1, maxDepth, best, visited);
                }
            } else if (f.isFile()) {
                String low = f.getName().toLowerCase(Locale.ROOT);
                boolean ok;
                if (wantModel) {
                    ok = (low.endsWith(".glb") || low.endsWith(".gltf") || low.endsWith(".obj")) && f.length() > 32;
                } else {
                    ok = (low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".webp"))
                            && !low.startsWith("wb") && !low.startsWith("workbench") && !low.startsWith("prev")
                            && f.length() > 2048;
                }
                if (ok && (best[0] == null || f.lastModified() > best[0].lastModified())) {
                    best[0] = f;
                }
            }
        }
    }

    private static Bitmap decodeSafe(File f, int maxPx) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            int sample = 1;
            int maxDim = Math.max(opts.outWidth, opts.outHeight);
            while (maxDim / sample > maxPx) sample *= 2;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String extWithDot(File f, String fallback) {
        if (f == null) return fallback;
        String n = f.getName();
        int idx = n.lastIndexOf('.');
        return idx > 0 ? n.substring(idx).toLowerCase(Locale.ROOT) : fallback;
    }

    private static void copyOutput(Activity a, File src, String prefix, String ext) {
        if (src == null || !src.isFile()) {
            Toast.makeText(a, "No file ready yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            File outDir = new File(a.getExternalFilesDir(null), "blender-renders");
            if (!outDir.exists()) outDir.mkdirs();
            File dst = new File(outDir, prefix + System.currentTimeMillis() + ext);
            try (FileInputStream in = new FileInputStream(src);
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
            Toast.makeText(a, "Saved: " + dst.getName(), Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            Toast.makeText(a, "Save failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static FrameLayout buildMiniCard(Activity a, String label) {
        FrameLayout card = new FrameLayout(a);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(a, 12));
        bg.setColor(DARK ? 0xFF1E293B : 0xFFE2E8F0);
        bg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x33FFFFFF : 0xFFCBD5E1);
        card.setBackground(bg);
        card.setClipToOutline(true);

        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(img, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView badge = text(a, label, 9, DARK ? 0xFFE2E8F0 : 0xFF334155);
        badge.setTypeface(sans(a, 800));
        badge.setPaddingRelative(dp(a, 6), dp(a, 2), dp(a, 6), dp(a, 2));
        badge.setBackground(rounded(a, DARK ? 0xCC0F172A : 0xDDFFFFFF, 6));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        bp.setMargins(dp(a, 6), dp(a, 6), 0, 0);
        card.addView(badge, bp);

        card.setTag(img);
        return card;
    }
}
