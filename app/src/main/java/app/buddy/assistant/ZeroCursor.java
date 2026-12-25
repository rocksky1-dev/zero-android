package app.buddy.assistant;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.List;

/**
 * Smooth 60fps human-like AI cursor overlay using the glossy zero_cursor.png.
 * - Glides along subtle quadratic Bezier ease-out paths with real exponentially smoothed trail
 * - Guaranteed click ripple (double-ring + soft fill) and tactile scale bounce on every tap
 * - Smoothly tracks swipes and scrolls along the exact gesture path
 * - Auto-fades cleanly after idle so it never clutters the user's screen
 * - Fully crash-proofed across Android OEM ROMs (no dead window tokens, no NaN/negative bounds)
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
    private static float curX = -1, curY = -1;
    private static float t1X = -1, t1Y = -1;
    private static float t2X = -1, t2Y = -1;
    private static int sizePx;
    private static boolean attached;
    private static BuddyService lastSvc;
    private static int attachFailures;
    private static int animGen;

    private static final Runnable hideTask = () -> {
        final int gen = animGen;
        try {
            if (root != null && attached) {
                root.animate().cancel();
                root.animate().alpha(0f).setDuration(240).withEndAction(() -> {
                    try {
                        if (gen == animGen && root != null) {
                            root.setVisibility(View.GONE);
                        }
                    } catch (Throwable ignored) {}
                }).start();
            }
        } catch (Throwable ignored) {}
    };

    /** Safely remove overlay when BuddyService stops/unbinds/restarts so we never hold a dead window token. */
    static void detach() {
        Runnable r = ZeroCursor::detachNow;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            main.post(r);
        }
    }

    private static void detachNow() {
        animGen++;
        try {
            main.removeCallbacks(hideTask);
            if (moveAnim != null) {
                moveAnim.cancel();
                moveAnim = null;
            }
            if (ripple != null) ripple.cancel();
            if (cursor != null) cursor.animate().cancel();
            if (root != null) {
                root.animate().cancel();
                if (wm != null) {
                    try {
                        if (root.isAttachedToWindow()) wm.removeViewImmediate(root);
                    } catch (Throwable ignored) {}
                }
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
        attachFailures = 0;
        curX = curY = t1X = t1Y = t2X = t2Y = -1;
    }

    private static boolean isServiceAlive(BuddyService svc) {
        return svc != null && BuddyService.get() == svc;
    }

    private static void ensure(BuddyService svc) {
        if (!isServiceAlive(svc)) return;
        if (attached && root != null && lastSvc == svc && root.isAttachedToWindow()) return;
        if (lastSvc != svc) attachFailures = 0;
        if (attachFailures >= 3) return;

        if (root != null && wm != null) {
            try {
                if (root.isAttachedToWindow()) wm.removeViewImmediate(root);
            } catch (Throwable ignored) {}
            root = null;
            attached = false;
        }
        lastSvc = svc;
        try {
            WindowManager newWm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
            if (newWm == null) {
                attachFailures++;
                return;
            }
            DisplayMetrics dm = svc.getResources().getDisplayMetrics();
            float d = dm.density;
            Rect bounds = newWm.getMaximumWindowMetrics().getBounds();
            int w = Math.max(1, bounds.width() > 0 ? bounds.width() : dm.widthPixels);
            int h = Math.max(1, bounds.height() > 0 ? bounds.height() : dm.heightPixels);
            sizePx = Math.max(26, Math.round(34 * d));

            FrameLayout newRoot = new FrameLayout(svc);
            newRoot.setAlpha(0f);
            newRoot.setVisibility(View.GONE);
            newRoot.setClickable(false);
            newRoot.setFocusable(false);

            RippleView newRipple = new RippleView(svc);
            newRoot.addView(newRipple, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            ImageView newTrail2 = makeCursorImg(svc, 0.16f);
            ImageView newTrail1 = makeCursorImg(svc, 0.32f);
            ImageView newCursor = makeCursorImg(svc, 1.0f);

            newRoot.addView(newTrail2, new FrameLayout.LayoutParams(sizePx, sizePx));
            newRoot.addView(newTrail1, new FrameLayout.LayoutParams(sizePx, sizePx));
            newRoot.addView(newCursor, new FrameLayout.LayoutParams(sizePx, sizePx));

            WindowManager.LayoutParams wlp = new WindowManager.LayoutParams(
                    w,
                    h,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            wlp.gravity = Gravity.TOP | Gravity.START;
            wlp.x = 0;
            wlp.y = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                wlp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            } else {
                wlp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            newWm.addView(newRoot, wlp);

            wm = newWm;
            root = newRoot;
            ripple = newRipple;
            trail2 = newTrail2;
            trail1 = newTrail1;
            cursor = newCursor;
            attached = true;
            attachFailures = 0;
        } catch (Throwable ignored) {
            attachFailures++;
            attached = false;
            root = null;
            cursor = null;
            trail1 = null;
            trail2 = null;
            ripple = null;
        }
    }

    private static ImageView makeCursorImg(Context c, float alpha) {
        ImageView iv = new ImageView(c);
        try {
            iv.setImageResource(R.drawable.zero_cursor);
        } catch (Throwable ignored) {}
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAlpha(alpha);
        iv.setPivotX(0f);
        iv.setPivotY(0f);
        iv.setClickable(false);
        iv.setFocusable(false);
        return iv;
    }

    private static float clamp(float v, float min, float max) {
        if (!Float.isFinite(v)) return min;
        return Math.max(min, Math.min(max, v));
    }

    /** Animate cursor smoothly along a tap or swipe gesture path (safe from any thread). */
    static void animate(BuddyService svc, List<float[]> points, long durationMs) {
        if (!isServiceAlive(svc) || points == null || points.isEmpty()) return;
        final float rawSx, rawSy, rawEx, rawEy;
        final int count;
        try {
            count = points.size();
            float[] start = points.get(0);
            float[] end = points.get(count - 1);
            if (start == null || end == null || start.length < 2 || end.length < 2) return;
            if (!Float.isFinite(start[0]) || !Float.isFinite(start[1])
                    || !Float.isFinite(end[0]) || !Float.isFinite(end[1])) return;
            rawSx = start[0];
            rawSy = start[1];
            rawEx = end[0];
            rawEy = end[1];
        } catch (Throwable ignored) {
            return;
        }
        final boolean isTap = count <= 2 && Math.hypot(rawEx - rawSx, rawEy - rawSy) < 28f;

        main.post(() -> {
            try {
                if (!isServiceAlive(svc)) return;
                ensure(svc);
                if (!attached || root == null || cursor == null) return;

                int[] winLoc = new int[2];
                try { root.getLocationOnScreen(winLoc); } catch (Throwable ignored) {}
                Rect mb = wm != null ? wm.getMaximumWindowMetrics().getBounds() : null;
                DisplayMetrics dm = svc.getResources().getDisplayMetrics();
                float maxX = Math.max(0f, (mb != null && mb.width() > 0 ? mb.width() : dm.widthPixels) - 1f);
                float maxY = Math.max(0f, (mb != null && mb.height() > 0 ? mb.height() : dm.heightPixels) - 1f);
                final float sxIn = clamp(rawSx - winLoc[0], 0f, maxX);
                final float syIn = clamp(rawSy - winLoc[1], 0f, maxY);
                final float fx = clamp(rawEx - winLoc[0], 0f, maxX);
                final float fy = clamp(rawEy - winLoc[1], 0f, maxY);

                animGen++;
                final int gen = animGen;
                main.removeCallbacks(hideTask);
                root.animate().cancel();
                cursor.animate().cancel();
                cursor.setScaleX(1f);
                cursor.setScaleY(1f);
                root.setVisibility(View.VISIBLE);
                root.animate().alpha(1f).setDuration(120).start();

                if (curX < 0 || curY < 0 || curX > maxX || curY > maxY) {
                    curX = clamp(fx - 72f, 0f, maxX);
                    curY = clamp(fy + 110f, 0f, maxY);
                    t1X = t2X = curX;
                    t1Y = t2Y = curY;
                    place(curX, curY, t1X, t1Y, t2X, t2Y);
                }

                if (moveAnim != null) {
                    moveAnim.cancel();
                    moveAnim = null;
                }
                final float sx = curX, sy = curY;
                final float tx = isTap ? fx : sxIn;
                final float ty = isTap ? fy : syIn;

                // Subtle human-like quadratic Bezier arc control point for tap glides
                float dx = fx - sx, dy = fy - sy;
                float dist = (float) Math.hypot(dx, dy);
                float arc = Math.min(48f, dist * 0.16f);
                final float cx = (sx + fx) * 0.5f + (dist > 1f ? (-dy / dist) * arc : 0f);
                final float cy = (sy + fy) * 0.5f + (dist > 1f ? (dx / dist) * arc : 0f);

                final long glideMs = isTap
                        ? Math.max(120L, Math.min(200L, Math.round(110f + dist * 0.08f)))
                        : Math.max(220L, Math.min(540L, durationMs));

                final boolean[] clicked = {false};
                final boolean[] cancelled = {false};

                moveAnim = ValueAnimator.ofFloat(0f, 1f);
                moveAnim.setDuration(glideMs);
                moveAnim.setInterpolator(EASE);
                moveAnim.addUpdateListener(a -> {
                    try {
                        if (gen != animGen || cursor == null || !attached) return;
                        float p = (float) a.getAnimatedValue();
                        float nx, ny;
                        if (isTap) {
                            float inv = 1f - p;
                            nx = inv * inv * sx + 2f * inv * p * cx + p * p * fx;
                            ny = inv * inv * sy + 2f * inv * p * cy + p * p * fy;
                        } else if (p < 0.30f) {
                            float q = p / 0.30f;
                            nx = lerp(sx, tx, q);
                            ny = lerp(sy, ty, q);
                        } else {
                            float q = (p - 0.30f) / 0.70f;
                            nx = lerp(tx, fx, q);
                            ny = lerp(ty, fy, q);
                        }
                        // Real exponentially smoothed ghost trail
                        t1X = lerp(t1X, nx, 0.36f);
                        t1Y = lerp(t1Y, ny, 0.36f);
                        t2X = lerp(t2X, t1X, 0.28f);
                        t2Y = lerp(t2Y, t1Y, 0.28f);
                        place(nx, ny, t1X, t1Y, t2X, t2Y);
                        curX = nx;
                        curY = ny;
                    } catch (Throwable ignored) {}
                });
                moveAnim.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationCancel(Animator animation) {
                        cancelled[0] = true;
                    }

                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (cancelled[0] || gen != animGen) return;
                        curX = t1X = t2X = fx;
                        curY = t1Y = t2Y = fy;
                        place(fx, fy, fx, fy, fx, fy);
                        if (isTap && !clicked[0]) {
                            clicked[0] = true;
                            triggerClick(gen, fx, fy);
                        }
                    }
                });
                moveAnim.start();
                main.postDelayed(hideTask, 1800);
            } catch (Throwable ignored) {}
        });
    }

    /** Instant click ripple at (x, y) if needed right as a tap completes. */
    static void pulseAt(BuddyService svc, float x, float y) {
        if (!isServiceAlive(svc) || !Float.isFinite(x) || !Float.isFinite(y)) return;
        main.post(() -> {
            try {
                if (!isServiceAlive(svc) || !attached || ripple == null || root == null) return;
                int[] winLoc = new int[2];
                try { root.getLocationOnScreen(winLoc); } catch (Throwable ignored) {}
                ripple.pulse(x - winLoc[0], y - winLoc[1]);
            } catch (Throwable ignored) {}
        });
    }

    private static void place(float x, float y, float tx1, float ty1, float tx2, float ty2) {
        if (cursor == null) return;
        cursor.setTranslationX(x);
        cursor.setTranslationY(y);
        if (trail1 != null) {
            trail1.setTranslationX(tx1);
            trail1.setTranslationY(ty1);
        }
        if (trail2 != null) {
            trail2.setTranslationX(tx2);
            trail2.setTranslationY(ty2);
        }
    }

    private static void triggerClick(final int gen, float x, float y) {
        try {
            if (gen != animGen) return;
            if (cursor != null) {
                cursor.animate().cancel();
                cursor.animate().scaleX(0.76f).scaleY(0.76f).setDuration(80)
                        .withEndAction(() -> {
                            try {
                                if (gen == animGen && cursor != null) {
                                    cursor.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(EASE).start();
                                }
                            } catch (Throwable ignored) {}
                        })
                        .start();
            }
            if (ripple != null) ripple.pulse(x, y);
        } catch (Throwable ignored) {}
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static final class RippleView extends View {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float rx, ry, rad, alpha;
        private ValueAnimator anim;

        RippleView(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(3.2f * d);
            ring.setColor(Color.parseColor("#6366F1"));
            inner.setStyle(Paint.Style.FILL);
            inner.setColor(Color.parseColor("#818CF8"));
            setClickable(false);
            setFocusable(false);
        }

        void cancel() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
            alpha = 0f;
            postInvalidateOnAnimation();
        }

        void pulse(float x, float y) {
            rx = x;
            ry = y;
            if (anim != null) anim.cancel();
            final float maxR = 30f * getResources().getDisplayMetrics().density;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(360);
            anim.setInterpolator(EASE);
            anim.addUpdateListener(a -> {
                float p = (float) a.getAnimatedValue();
                rad = (0.2f + 0.8f * p) * maxR;
                alpha = (1f - p);
                postInvalidateOnAnimation();
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (alpha <= 0.01f) return;
            inner.setAlpha(Math.round(alpha * 70f));
            canvas.drawCircle(rx, ry, rad * 0.65f, inner);
            ring.setAlpha(Math.round(alpha * 225f));
            canvas.drawCircle(rx, ry, rad, ring);
        }
    }
}
