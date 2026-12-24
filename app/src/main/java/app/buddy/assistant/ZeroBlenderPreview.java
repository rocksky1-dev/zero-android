package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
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

import static app.buddy.assistant.Ui.*;

/**
 * Live 1:1 Preview Monitor sheet for CLI-Anything Blender builds.
 * Watches /tmp/zero-blender-preview/ inside Zero Linux for:
 *  - hero.png      (main 1:1 square HERO render)
 *  - workbench.png (WORKBENCH / wireframe mini-thumb)
 *  - prev_hero.png (previous stage HERO mini-thumb)
 *  - status.txt    (live build stage label)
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

    static void show(Activity a) {
        LinearLayout root = column(a);
        final Dialog[] sheet = new Dialog[1];

        // Header
        LinearLayout header = row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(0, 0, 0, dp(a, 12));

        FrameLayout cubeTile = new FrameLayout(a);
        cubeTile.setBackground(rounded(a, DARK ? 0x33F97316 : 0xFFFFEDD5, 14));
        cubeTile.addView(icon(a, R.drawable.bd_cube, 0xFFEA580C, 22),
                new FrameLayout.LayoutParams(dp(a, 22), dp(a, 22), Gravity.CENTER));
        header.addView(cubeTile, new LinearLayout.LayoutParams(dp(a, 42), dp(a, 42)));

        LinearLayout hText = column(a);
        hText.setPaddingRelative(dp(a, 10), 0, dp(a, 8), 0);
        hText.addView(title(a, "Preview Monitor", 18));
        hText.addView(text(a, "Live 1:1 Blender build preview", 12, MUTED));
        header.addView(hText, weight1());

        TextView livePill = text(a, "● LIVE", 11, DARK ? 0xFF6EE7B7 : 0xFF047857);
        livePill.setTypeface(sans(a, 700));
        livePill.setPaddingRelative(dp(a, 8), dp(a, 4), dp(a, 8), dp(a, 4));
        livePill.setBackground(rounded(a, DARK ? 0x2E10B981 : 0xFFDCFCE7, 12));
        LinearLayout.LayoutParams lp = wrap();
        lp.setMarginEnd(dp(a, 8));
        header.addView(livePill, lp);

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

        // Main 1:1 HERO stage
        SquareFrame heroBox = new SquareFrame(a);
        GradientDrawable hBg = new GradientDrawable();
        hBg.setCornerRadius(dp(a, 18));
        hBg.setColor(DARK ? 0xFF1E293B : 0xFFE2E8F0);
        hBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x44FFFFFF : 0xFFCBD5E1);
        heroBox.setBackground(hBg);
        heroBox.setClipToOutline(true);

        ImageView heroImg = new ImageView(a);
        heroImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroBox.addView(heroImg, new FrameLayout.LayoutParams(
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

        FrameLayout wbCard = buildMiniCard(a, "WORKBENCH", out -> {});
        ImageView wbImg = (ImageView) wbCard.getTag();
        LinearLayout.LayoutParams wbP = new LinearLayout.LayoutParams(0, dp(a, 84), 1f);
        wbP.setMarginEnd(dp(a, 6));
        thumbs.addView(wbCard, wbP);

        FrameLayout phCard = buildMiniCard(a, "PREV HERO", out -> {});
        ImageView phImg = (ImageView) phCard.getTag();
        LinearLayout.LayoutParams phP = new LinearLayout.LayoutParams(0, dp(a, 84), 1f);
        phP.setMarginStart(dp(a, 6));
        thumbs.addView(phCard, phP);

        LinearLayout.LayoutParams tp = full();
        tp.bottomMargin = dp(a, 10);
        root.addView(thumbs, tp);

        // Status + Save row
        LinearLayout foot = row(a);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView statusTv = text(a, "Idle · /tmp/zero-blender-preview/", 11, MUTED);
        foot.addView(statusTv, weight1());

        TextView saveBtn = text(a, "Save HERO", 12, 0xFFFFFFFF);
        saveBtn.setTypeface(sans(a, 700));
        saveBtn.setPaddingRelative(dp(a, 12), dp(a, 7), dp(a, 12), dp(a, 7));
        saveBtn.setBackground(rounded(a, 0xFFEA580C, 12));
        saveBtn.setOnClickListener(v -> {
            File src = new File(previewDir(a), "hero.png");
            if (!src.isFile()) {
                Toast.makeText(a, "No HERO render yet.", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                File outDir = new File(a.getExternalFilesDir(null), "blender-renders");
                if (!outDir.exists()) outDir.mkdirs();
                File dst = new File(outDir, "zero_blender_" + System.currentTimeMillis() + ".png");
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
        });
        foot.addView(saveBtn, wrap());
        root.addView(foot, full());

        // Cached bitmaps & timestamps so polling only decodes changed files
        final long[] mtimes = new long[4]; // hero, workbench, prev_hero, status
        final Bitmap[] bms = new Bitmap[3];
        final boolean[] alive = {true};

        Runnable applyMain = () -> {
            int idx = "workbench".equals(selectedSlot[0]) ? 1 : ("prev_hero".equals(selectedSlot[0]) ? 2 : 0);
            String label = idx == 1 ? "WORKBENCH" : (idx == 2 ? "PREV HERO" : "HERO");
            heroBadge.setText(label);
            Bitmap active = bms[idx] != null ? bms[idx] : bms[0];
            if (active != null) {
                heroImg.setImageBitmap(active);
                emptyHint.setVisibility(View.GONE);
            } else {
                heroImg.setImageDrawable(null);
                emptyHint.setVisibility(View.VISIBLE);
            }
            wbImg.setImageBitmap(bms[1]);
            phImg.setImageBitmap(bms[2]);
        };

        wbCard.setOnClickListener(v -> {
            selectedSlot[0] = "workbench".equals(selectedSlot[0]) ? "hero" : "workbench";
            applyMain.run();
        });
        phCard.setOnClickListener(v -> {
            selectedSlot[0] = "prev_hero".equals(selectedSlot[0]) ? "hero" : "prev_hero";
            applyMain.run();
        });
        heroBox.setOnClickListener(v -> {
            selectedSlot[0] = "hero";
            applyMain.run();
        });

        File dir = previewDir(a);
        Runnable[] poll = new Runnable[1];
        poll[0] = () -> {
            if (!alive[0]) return;
            new Thread(() -> {
                boolean changed = false;
                String[] names = {"hero.png", "workbench.png", "prev_hero.png"};
                for (int i = 0; i < 3; i++) {
                    File f = new File(dir, names[i]);
                    if (f.isFile() && f.length() > 100 && f.lastModified() != mtimes[i]) {
                        Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
                        if (bm != null) {
                            bms[i] = bm;
                            mtimes[i] = f.lastModified();
                            changed = true;
                        }
                    }
                }
                File sf = new File(dir, "status.txt");
                String statusLine = null;
                if (sf.isFile() && sf.lastModified() != mtimes[3]) {
                    mtimes[3] = sf.lastModified();
                    try (FileInputStream in = new FileInputStream(sf)) {
                        byte[] buf = new byte[512];
                        int n = in.read(buf);
                        if (n > 0) statusLine = new String(buf, 0, n, StandardCharsets.UTF_8).trim();
                    } catch (Throwable ignored) {}
                }
                final boolean doRedraw = changed;
                final String newStatus = statusLine;
                MAIN.post(() -> {
                    if (!alive[0]) return;
                    if (doRedraw) applyMain.run();
                    if (newStatus != null && !newStatus.isEmpty()) statusTv.setText(newStatus);
                    MAIN.postDelayed(poll[0], POLL_MS);
                });
            }, "zero-blender-poll").start();
        };

        sheet[0] = bottomSheet(a, root);
        sheet[0].setOnDismissListener(d -> alive[0] = false);
        sheet[0].show();
        poll[0].run();
    }

    private static FrameLayout buildMiniCard(Activity a, String label, View.OnClickListener ignored) {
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
