package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.List;

/**
 * Smooth 60fps human-like AI cursor overlay using the user's glossy blue-purple zero_cursor.png.
 * - Glides smoothly along curved ease-out paths with subtle motion-blur ghost trail
 * - Plays a tactile click ripple & scale bounce on taps
 * - Tracks swipes/scrolls smoothly across the screen
 * - Auto-fades away after 1.8s idle so it never clutters the user's screen
 */
final class ZeroCursor {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final PathInterpolator EASE = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);

    private static WindowManager wm;
    private static FrameLayout root;
    private static ImageView cursor;
    private static ImageView trail1;
    private static ImageView trail2;
    private static RippleView ripple;
    private static ValueAnimator moveAnim;
    private static ValueAnimator clickAnim;
    private static float curX = -1, curY = -1;
    private static int sizePx;
    private static boolean attached;
    private static BuddyService lastSvc;

    private static final Runnable hideTask = () -> {
        try {
            if (root != null) {
                root.animate().alpha(0f).setDuration(260).withEndAction(() -> {
                    try {
                        if (root != null) root.setVisibility(View.GONE);
                    } catch (Throwable ignored) {}
                }).start();
            }
        } catch (Throwable ignored) {}
    };

    /** Safely remove overlay when BuddyService stops/restarts so we never hold a dead window token. */
    static void detach() {
        main.post(() -> {
            try {
                main.removeCallbacks(hideTask);
                if (moveAnim != null) { moveAnim.cancel(); moveAnim = null; }
                if (clickAnim != null) { clickAnim.cancel(); clickAnim = null; }
                if (root != null && wm != null) {
                    try { wm.removeViewImmediate(root); } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
            root = null;
            cursor = null;
            trail1 = null;
            trail2 = null;
            ripple = null;
            wm = null;
            lastSvc = null;
            attached = false;
        });
    }

    private static void ensure(BuddyService svc) {
        if (attached && root != null && lastSvc == svc) return;
        if (root != null && wm != null) {
            try { wm.removeViewImmediate(root); } catch (Throwable ignored) {}
            root = null;
            attached = false;
        }
        lastSvc = svc;
        try {
            wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
            float d = svc.getResources().getDisplayMetrics().density;
            sizePx = Math.round(32 * d);

            root = new FrameLayout(svc);
            root.setAlpha(0f);
            root.setVisibility(View.GONE);

            ripple = new RippleView(svc);
            root.addView(ripple, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            trail2 = makeCursorImg(svc, 0.16f);
            trail1 = makeCursorImg(svc, 0.30f);
            cursor = makeCursorImg(svc, 1.0f);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sizePx, sizePx);
            root.addView(trail2, lp);
            root.addView(trail1, new FrameLayout.LayoutParams(sizePx, sizePx));
            root.addView(cursor, new FrameLayout.LayoutParams(sizePx, sizePx));

            WindowManager.LayoutParams wlp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            wlp.gravity = Gravity.TOP | Gravity.START;
            wm.addView(root, wlp);
            attached = true;
        } catch (Throwable ignored) {}
    }

    private static ImageView makeCursorImg(Context c, float alpha) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(R.drawable.zero_cursor);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAlpha(alpha);
        iv.setPivotX(0f);
        iv.setPivotY(0f);
        return iv;
    }

    /** Animate cursor smoothly along a tap or swipe gesture path (safe from any thread). */
    static void animate(BuddyService svc, List<float[]> points, long durationMs) {
        if (svc == null || points == null || points.isEmpty()) return;
        final float[] start;
        final float[] end;
        try {
            start = points.get(0);
            end = points.get(points.size() - 1);
            if (start == null || end == null || start.length < 2 || end.length < 2) return;
        } catch (Throwable ignored) {
            return;
        }
        final boolean isTap = points.size() <= 2
                && Math.hypot(end[0] - start[0], end[1] - start[1]) < 28f;

        main.post(() -> {
          try {
            ensure(svc);
            if (!attached || root == null) return;
            main.removeCallbacks(hideTask);
            root.setVisibility(View.VISIBLE);
            root.animate().alpha(1f).setDuration(140).start();

            if (curX < 0 || curY < 0) {
                curX = Math.max(0, end[0] - 80);
                curY = Math.max(0, end[1] + 120);
                place(curX, curY, curX, curY, curX, curY);
            }

            if (moveAnim != null) moveAnim.cancel();
            final float sx = curX, sy = curY;
            final float tx = isTap ? end[0] : start[0];
            final float ty = isTap ? end[1] : start[1];
            final float fx = end[0], fy = end[1];
            final long glideMs = isTap ? 240L : Math.max(240L, Math.min(520L, durationMs));

            final boolean[] clicked = {false};
            moveAnim = ValueAnimator.ofFloat(0f, 1f);
            moveAnim.setDuration(glideMs);
            moveAnim.setInterpolator(EASE);
            moveAnim.addUpdateListener(a -> {
                try {
                    float p = (float) a.getAnimatedValue();
                    float nx, ny;
                    if (isTap) {
                        nx = lerp(sx, fx, p);
                        ny = lerp(sy, fy, p);
                    } else {
                        if (p < 0.35f) {
                            float q = p / 0.35f;
                            nx = lerp(sx, tx, q);
                            ny = lerp(sy, ty, q);
                        } else {
                            float q = (p - 0.35f) / 0.65f;
                            nx = lerp(tx, fx, q);
                            ny = lerp(ty, fy, q);
                        }
                    }
                    // Motion-blur ghost trail lagging smoothly behind
                    float t1x = lerp(curX, nx, 0.45f), t1y = lerp(curY, ny, 0.45f);
                    float t2x = lerp(curX, nx, 0.20f), t2y = lerp(curY, ny, 0.20f);
                    place(nx, ny, t1x, t1y, t2x, t2y);
                    curX = nx;
                    curY = ny;
                    if (p >= 0.99f && isTap && !clicked[0]) {
                        clicked[0] = true;
                        triggerClick(fx, fy);
                    }
                } catch (Throwable ignored) {}
            });
            moveAnim.start();
            main.postDelayed(hideTask, 1800);
          } catch (Throwable ignored) {}
        });
    }

    private static void place(float x, float y, float t1x, float t1y, float t2x, float t2y) {
        if (cursor == null) return;
        cursor.setTranslationX(x);
        cursor.setTranslationY(y);
        if (trail1 != null) {
            trail1.setTranslationX(t1x);
            trail1.setTranslationY(t1y);
        }
        if (trail2 != null) {
            trail2.setTranslationX(t2x);
            trail2.setTranslationY(t2y);
        }
    }

    private static void triggerClick(float x, float y) {
        try {
            if (cursor != null) {
                cursor.animate().scaleX(0.78f).scaleY(0.78f).setDuration(90)
                        .withEndAction(() -> {
                            try {
                                if (cursor != null) cursor.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                            } catch (Throwable ignored) {}
                        })
                        .start();
            }
            if (ripple != null) ripple.pulse(x, y);
            if (clickAnim != null) clickAnim.cancel();
        } catch (Throwable ignored) {}
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static final class RippleView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float rx, ry, rad, alpha;
        private ValueAnimator anim;

        RippleView(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.5f * c.getResources().getDisplayMetrics().density);
            paint.setColor(Color.parseColor("#6366F1"));
        }

        void pulse(float x, float y) {
            rx = x;
            ry = y;
            if (anim != null) anim.cancel();
            final float maxR = 28f * getResources().getDisplayMetrics().density;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(360);
            anim.setInterpolator(EASE);
            anim.addUpdateListener(a -> {
                float p = (float) a.getAnimatedValue();
                rad = p * maxR;
                alpha = (1f - p) * 210f;
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (alpha <= 1f) return;
            paint.setAlpha((int) alpha);
            canvas.drawCircle(rx, ry, rad, paint);
        }
    }
}
