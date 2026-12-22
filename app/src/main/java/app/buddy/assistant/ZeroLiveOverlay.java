package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Floating Zero Live Mode overlay drawn over other apps when Zero automatically minimizes
 * to watch the screen & execute phone actions:
 * - Animated full-screen purple-to-sky-blue glowing border
 * - Translucent floating mini chip: "✓ Read screen • 1 FPS"
 * - Frosted white bottom pill: Zero logo, animated mini waveform, "Zero Live • Watching",
 *   screen-share toggle, and soft-pink "■ Stop" button.
 */
final class ZeroLiveOverlay {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static WindowManager wm;
    private static LiveEdgeView glowView;
    private static LinearLayout rootPill;
    private static TextView chipView;
    private static TextView subView;
    private static ValueAnimator spinAnim;
    private static boolean showing;
    private static Runnable stopCallback;
    private static Runnable toggleShareCallback;

    static void show(BuddyService svc, String chipText, String subtitle, Runnable onStop, Runnable onToggleShare) {
        if (svc == null) return;
        main.post(() -> {
            stopCallback = onStop;
            toggleShareCallback = onToggleShare;
            if (showing) {
                updateStep(chipText, subtitle);
                return;
            }
            showing = true;
            wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
            // Border glow removed per user request (clean bottom pill only)
            addPill(svc, chipText, subtitle);
        });
    }

    static void updateStep(String chipText, String subtitle) {
        main.post(() -> {
            if (chipView != null && chipText != null && !chipText.isEmpty()) {
                chipView.setText(chipText);
            }
            if (subView != null && subtitle != null && !subtitle.isEmpty()) {
                subView.setText(subtitle);
            }
        });
    }


    /** Dynamically extract the real installed app icon (WhatsApp, YouTube, etc.) into the chip. */
    static void setAppIcon(Context c, String appName) {
        if (c == null || appName == null || appName.trim().isEmpty()) return;
        main.post(() -> {
            if (chipView == null) return;
            try {
                android.content.pm.PackageManager pm = c.getPackageManager();
                String low = appName.trim().toLowerCase(java.util.Locale.ROOT);
                for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
                    CharSequence lbl = pm.getApplicationLabel(ai);
                    if (lbl != null && lbl.toString().toLowerCase(java.util.Locale.ROOT).contains(low)) {
                        android.graphics.drawable.Drawable ic = pm.getApplicationIcon(ai);
                        int sz = dp(c, 18);
                        ic.setBounds(0, 0, sz, sz);
                        chipView.setCompoundDrawables(ic, null, null, null);
                        chipView.setCompoundDrawablePadding(dp(c, 7));
                        return;
                    }
                }
            } catch (Throwable ignored) {}
        });
    }

    static void hide() {
        main.post(() -> {
            showing = false;
            if (spinAnim != null) {
                spinAnim.cancel();
                spinAnim = null;
            }
            removeSafely(glowView);
            removeSafely(rootPill);
            glowView = null;
            rootPill = null;
            chipView = null;
            subView = null;
        });
    }

    private static void removeSafely(View v) {
        if (v != null && wm != null) {
            try { wm.removeViewImmediate(v); } catch (Throwable ignored) {}
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static void addGlow(Context c) {
        try {
            glowView = new LiveEdgeView(c);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            wm.addView(glowView, lp);

            spinAnim = ValueAnimator.ofFloat(0f, 360f);
            spinAnim.setDuration(4200);
            spinAnim.setRepeatCount(ValueAnimator.INFINITE);
            spinAnim.addUpdateListener(a -> {
                if (glowView != null) glowView.setAngle((float) a.getAnimatedValue());
            });
            spinAnim.start();
        } catch (Throwable ignored) {}
    }

    private static void addPill(Context c, String chipText, String subtitle) {
        try {
            rootPill = new LinearLayout(c);
            rootPill.setOrientation(LinearLayout.VERTICAL);
            rootPill.setGravity(Gravity.CENTER_HORIZONTAL);
            rootPill.setAlpha(0f);
            rootPill.setTranslationY(dp(c, 36));

            // Mini chip: "✓ Read screen • 1 FPS"
            chipView = new TextView(c);
            chipView.setText(chipText == null || chipText.isEmpty() ? "Listening…" : chipText);
            chipView.setTextSize(12);
            chipView.setTextColor(Color.parseColor("#0B1636"));
            chipView.setTypeface(Ui.sans(c, 500));
            chipView.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setColor(Color.parseColor("#EAF2FF"));
            chipBg.setCornerRadius(dp(c, 99));
            chipBg.setStroke(dp(c, 1), Color.parseColor("#C7D9FF"));
            chipView.setBackground(chipBg);
            chipView.setElevation(dp(c, 4));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.bottomMargin = dp(c, 8);
            rootPill.addView(chipView, cp);

            // Frosted bottom bar: Zero icon | Waveform | Title + Subtitle | Screen toggle | Stop pill
            LinearLayout bar = new LinearLayout(c);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
            GradientDrawable barBg = new GradientDrawable();
            barBg.setColor(Color.parseColor("#F5FFFFFF"));
            barBg.setCornerRadius(dp(c, 30));
            barBg.setStroke(dp(c, 1), Color.parseColor("#DCE6FF"));
            bar.setBackground(barBg);
            bar.setElevation(dp(c, 12));

            ImageView face = new ImageView(c);
            face.setImageResource(R.drawable.zero_logo_head);
            face.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(dp(c, 36), dp(c, 36));
            fp.setMarginEnd(dp(c, 8));
            face.setOnClickListener(v -> {
                Intent i = new Intent(c, ZeroLiveActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                c.startActivity(i);
            });
            bar.addView(face, fp);

            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(c);
            title.setText("Zero Live • Watching");
            title.setTextSize(13.5f);
            title.setTextColor(Color.parseColor("#0B1636"));
            title.setTypeface(Ui.sans(c, 700));
            texts.addView(title);

            subView = new TextView(c);
            subView.setText(subtitle == null || subtitle.isEmpty() ? "Listening • 1 FPS" : subtitle);
            subView.setTextSize(11.5f);
            subView.setTextColor(Color.parseColor("#546489"));
            subView.setSingleLine(true);
            texts.addView(subView);

            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tp.setMarginEnd(dp(c, 8));
            bar.addView(texts, tp);

            // Screen share toggle button
            TextView shareBtn = new TextView(c);
            shareBtn.setText("▣");
            shareBtn.setTextSize(14);
            shareBtn.setGravity(Gravity.CENTER);
            shareBtn.setTextColor(Color.parseColor("#2A5BFF"));
            GradientDrawable sBg = new GradientDrawable();
            sBg.setShape(GradientDrawable.OVAL);
            sBg.setColor(Color.parseColor("#E9F1FF"));
            shareBtn.setBackground(sBg);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(c, 34), dp(c, 34));
            sp.setMarginEnd(dp(c, 8));
            shareBtn.setOnClickListener(v -> {
                if (toggleShareCallback != null) toggleShareCallback.run();
            });
            bar.addView(shareBtn, sp);

            // Soft-pink Stop button
            TextView stopBtn = new TextView(c);
            stopBtn.setText("■  Stop");
            stopBtn.setTextSize(13);
            stopBtn.setTextColor(Color.parseColor("#E11D48"));
            stopBtn.setTypeface(Ui.sans(c, 600));
            stopBtn.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
            GradientDrawable stBg = new GradientDrawable();
            stBg.setColor(Color.parseColor("#FFF0F2"));
            stBg.setCornerRadius(dp(c, 22));
            stopBtn.setBackground(stBg);
            stopBtn.setOnClickListener(v -> {
                hide();
                if (stopCallback != null) stopCallback.run();
            });
            bar.addView(stopBtn);

            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    c.getResources().getDisplayMetrics().widthPixels - dp(c, 28),
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rootPill.addView(bar, bp);

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.y = dp(c, 22);
            wm.addView(rootPill, lp);

            rootPill.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(300)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        } catch (Throwable ignored) {}
    }

    private static final class LiveEdgeView extends View {
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Matrix matrix = new Matrix();
        private SweepGradient gradient;
        private float angle;

        LiveEdgeView(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(4.5f * d);
            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeWidth(16f * d);
            glowPaint.setAlpha(95);
        }

        void setAngle(float deg) {
            angle = deg;
            if (gradient != null) {
                matrix.setRotate(angle, getWidth() / 2f, getHeight() / 2f);
                gradient.setLocalMatrix(matrix);
                invalidate();
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            int[] colors = {
                    Color.parseColor("#3B82F6"),
                    Color.parseColor("#8B5CF6"),
                    Color.parseColor("#6366F1"),
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#A855F7"),
                    Color.parseColor("#3B82F6")
            };
            gradient = new SweepGradient(w / 2f, h / 2f, colors, null);
            edgePaint.setShader(gradient);
            glowPaint.setShader(gradient);
            float inset = 3f * getResources().getDisplayMetrics().density;
            rect.set(inset, inset, w - inset, h - inset);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float rad = 28f * getResources().getDisplayMetrics().density;
            canvas.drawRoundRect(rect, rad, rad, glowPaint);
            canvas.drawRoundRect(rect, rad, rad, edgePaint);
        }
    }
}
