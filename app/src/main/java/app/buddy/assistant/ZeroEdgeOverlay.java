package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Full-screen animated purple-blue glowing edge border + smooth bottom "Operating the phone"
 * floating pill shown whenever Zero is actively operating the Android screen.
 * Also provides smart contextual Allow/Deny labels for confirmation cards.
 */
final class ZeroEdgeOverlay {
    private final BuddyService svc;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());

    private EdgeGlowView glowView;
    private LinearLayout pillWrap;
    private ImageView pillMascot;
    private TextView pillSub;
    private ValueAnimator spinAnim;
    private boolean showing;

    ZeroEdgeOverlay(BuddyService svc) {
        this.svc = svc;
        this.wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
    }

    /** Show animated purple-blue border glow + bottom floating control pill. */
    void show(String stepText) {
        main.post(() -> {
            if (!showing) {
                showing = true;
                // Border glow removed per user preference (keep sleek bottom pill only)
                addPillWindow();
            }
            if (pillSub != null && stepText != null && !stepText.trim().isEmpty()) {
                pillSub.setText(stepText.trim());
            }
        });
    }

    /** Update the live action subtitle inside the bottom floating pill (e.g., "Tap: Turn on now"). */
    void updateStep(String stepText) {
        if (!showing) return;
        main.post(() -> {
            if (pillSub != null && stepText != null && !stepText.trim().isEmpty()) {
                pillSub.setText(stepText.trim());
            }
            if (pillWrap != null && pillWrap.isAttachedToWindow() && wm != null) {
                try {
                    WindowManager.LayoutParams lp = (WindowManager.LayoutParams) pillWrap.getLayoutParams();
                    int wantY = ZeroLiveOverlay.isShowing() ? Ui.dp(svc, 108) : Ui.dp(svc, 24);
                    if (lp != null && lp.y != wantY) {
                        lp.y = wantY;
                        wm.updateViewLayout(pillWrap, lp);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    /** Smoothly fade out and remove both overlay windows. */
    void hide() {
        main.post(() -> {
            if (!showing) return;
            showing = false;
            if (spinAnim != null) {
                spinAnim.cancel();
                spinAnim = null;
            }
            if (pillMascot != null) ZeroAnim.stop(pillMascot);
            removeSafely(glowView, true);
            removeSafely(pillWrap, false);
            glowView = null;
            pillWrap = null;
            pillMascot = null;
            pillSub = null;
        });
    }

    private void removeSafely(View v, boolean isGlow) {
        if (v == null) return;
        try {
            v.animate().cancel();
            v.animate().alpha(0f).setDuration(160).withEndAction(() -> {
                try {
                    if (wm != null && v.isAttachedToWindow()) wm.removeViewImmediate(v);
                } catch (Throwable ignored) {}
            }).start();
        } catch (Throwable ignored) {
            try {
                if (wm != null && v.isAttachedToWindow()) wm.removeViewImmediate(v);
            } catch (Throwable ignored2) {}
        }
    }

    private void addGlowWindow() {
        try {
            glowView = new EdgeGlowView(svc);
            glowView.setAlpha(0f);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            wm.addView(glowView, lp);
            glowView.animate().alpha(1f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();

            spinAnim = ValueAnimator.ofFloat(0f, 360f);
            spinAnim.setDuration(4200);
            spinAnim.setRepeatCount(ValueAnimator.INFINITE);
            spinAnim.setInterpolator(new android.view.animation.LinearInterpolator());
            spinAnim.addUpdateListener(a -> {
                if (glowView != null) glowView.setAngle((float) a.getAnimatedValue());
            });
            spinAnim.start();
        } catch (Exception ignored) {
            glowView = null;
        }
    }

    private void addPillWindow() {
        try {
            pillWrap = new LinearLayout(svc);
            pillWrap.setOrientation(LinearLayout.HORIZONTAL);
            pillWrap.setGravity(Gravity.CENTER_VERTICAL);
            pillWrap.setPadding(Ui.dp(svc, 10), Ui.dp(svc, 8), Ui.dp(svc, 10), Ui.dp(svc, 8));
            pillWrap.setBackground(ZeroGlass.glassSurface(svc, 30));
            pillWrap.setElevation(Ui.dp(svc, 10));

            pillMascot = ZeroAnim.mascotView(svc, 40, ZeroAnim.WORKING);
            pillWrap.addView(pillMascot);

            LinearLayout tx = new LinearLayout(svc);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(svc, 10), 0, Ui.dp(svc, 10), 0);

            TextView title = new TextView(svc);
            title.setText("Operating the phone");
            title.setTextSize(14);
            title.setTextColor(Ui.DARK ? 0xFFFFFFFF : ZeroGlass.NAVY_TEXT);
            title.setTypeface(Ui.sans(svc, 700));
            title.setSingleLine(true);
            tx.addView(title);

            pillSub = new TextView(svc);
            pillSub.setText("Zero is working…");
            pillSub.setTextSize(12);
            pillSub.setTextColor(Ui.DARK ? 0xFFC5D5F5 : ZeroGlass.NAVY_MUTED);
            pillSub.setTypeface(Ui.sans(svc, 500));
            pillSub.setSingleLine(true);
            pillSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tx.addView(pillSub);

            pillWrap.addView(tx, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            // Soft-pink rounded Stop pill matching the reference design
            LinearLayout stopBtn = new LinearLayout(svc);
            stopBtn.setOrientation(LinearLayout.HORIZONTAL);
            stopBtn.setGravity(Gravity.CENTER);
            stopBtn.setPadding(Ui.dp(svc, 14), Ui.dp(svc, 8), Ui.dp(svc, 14), Ui.dp(svc, 8));
            GradientDrawable stopBg = new GradientDrawable();
            stopBg.setColor(0xFFFFEAEA);
            stopBg.setCornerRadius(Ui.dp(svc, 20));
            stopBg.setStroke(Math.max(1, Ui.dp(svc, 1)), 0x40EF4444);
            stopBtn.setBackground(stopBg);
            ZeroMotion.pressBounce(stopBtn);

            View sq = new View(svc);
            GradientDrawable sqBg = new GradientDrawable();
            sqBg.setColor(0xFFE53935);
            sqBg.setCornerRadius(Ui.dp(svc, 2));
            sq.setBackground(sqBg);
            stopBtn.addView(sq, new LinearLayout.LayoutParams(Ui.dp(svc, 9), Ui.dp(svc, 9)));

            TextView stopLabel = new TextView(svc);
            stopLabel.setText("Stop");
            stopLabel.setTextSize(13);
            stopLabel.setTextColor(0xFFD32F2F);
            stopLabel.setTypeface(Ui.sans(svc, 700));
            stopLabel.setPadding(Ui.dp(svc, 6), 0, 0, 0);
            stopBtn.addView(stopLabel);

            stopBtn.setOnClickListener(v -> {
                ChatHub.get(svc).stopAll();
                hide();
            });
            pillWrap.addView(stopBtn);

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    Math.min(svc.getResources().getDisplayMetrics().widthPixels - Ui.dp(svc, 24), Ui.dp(svc, 420)),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.y = ZeroLiveOverlay.isShowing() ? Ui.dp(svc, 108) : Ui.dp(svc, 24);

            pillWrap.setAlpha(0f);
            pillWrap.setTranslationY(Ui.dp(svc, 36));
            wm.addView(pillWrap, lp);
            pillWrap.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(280)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        } catch (Throwable ignored) {
            pillWrap = null;
        }
    }

    /** Generates smart contextual Allow button text (e.g. "Allow payment", "Allow send", "Allow delete"). */
    static String smartAllowLabel(String question) {
        if (question == null) return "Allow";
        String q = question.toLowerCase(Locale.ROOT);
        if (q.contains("pay") || q.contains("buy") || q.contains("purchase") || q.contains("checkout")
                || q.contains("order") || q.contains("upi") || q.contains("transfer") || q.contains("$") || q.contains("₹")) {
            return "Allow payment";
        }
        if (q.contains("send") || q.contains("message") || q.contains("whatsapp") || q.contains("sms")
                || q.contains("email") || q.contains("mail") || q.contains("reply") || q.contains("post")
                || q.contains("comment") || q.contains("tweet") || q.contains("share")) {
            return "Allow send";
        }
        if (q.contains("delete") || q.contains("remove") || q.contains("clear") || q.contains("erase")
                || q.contains("uninstall") || q.contains("trash")) {
            return "Allow delete";
        }
        if (q.contains("install") || q.contains("download") || q.contains("update") || q.contains("apk")) {
            return "Allow install";
        }
        if (q.contains("call") || q.contains("dial") || q.contains("phone")) {
            return "Allow call";
        }
        if (q.contains("turn on") || q.contains("turn off") || q.contains("enable") || q.contains("disable")
                || q.contains("setting") || q.contains("permission") || q.contains("allow")) {
            return "Allow change";
        }
        return "Allow";
    }

    /** Hardware-accelerated glowing animated iridescent purple-blue border around the whole screen. */
    private static final class EdgeGlowView extends View {
        private final Paint outerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Matrix matrix = new Matrix();
        private SweepGradient gradient;
        private float angle = 0f;

        private static final int[] COLORS = new int[]{
                0xFF4C7BFF, // electric royal blue
                0xFF8C52FF, // vivid violet purple
                0xFF38BDF8, // luminous cyan sky
                0xFFC084FC, // soft neon lilac
                0xFF60A5FA, // glowing blue
                0xFF4C7BFF  // wrap cleanly
        };

        EdgeGlowView(Context c) {
            super(c);
            outerPaint.setStyle(Paint.Style.STROKE);
            outerPaint.setStrokeWidth(Ui.dp(c, 18));
            outerPaint.setAlpha(95);

            innerPaint.setStyle(Paint.Style.STROKE);
            innerPaint.setStrokeWidth(Ui.dp(c, 9));
            innerPaint.setAlpha(155);

            corePaint.setStyle(Paint.Style.STROKE);
            corePaint.setStrokeWidth(Ui.dp(c, 3));
            corePaint.setAlpha(240);
        }

        void setAngle(float deg) {
            this.angle = deg;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && h > 0) {
                gradient = new SweepGradient(w / 2f, h / 2f, COLORS, null);
                outerPaint.setShader(gradient);
                innerPaint.setShader(gradient);
                corePaint.setShader(gradient);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || gradient == null) return;

            matrix.setRotate(angle, w / 2f, h / 2f);
            gradient.setLocalMatrix(matrix);

            float corner = Ui.dp(getContext(), 28);
            // Soft outer halo
            rect.set(0, 0, w, h);
            canvas.drawRoundRect(rect, corner, corner, outerPaint);
            // Mid vivid glow
            float inset1 = Ui.dp(getContext(), 2);
            rect.set(inset1, inset1, w - inset1, h - inset1);
            canvas.drawRoundRect(rect, corner, corner, innerPaint);
            // Crisp bright rim line
            float inset2 = Ui.dp(getContext(), 1);
            rect.set(inset2, inset2, w - inset2, h - inset2);
            canvas.drawRoundRect(rect, corner, corner, corePaint);
        }
    }
}
