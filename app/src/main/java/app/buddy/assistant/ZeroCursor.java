package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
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
 * Smooth 60fps human-like AI cursor overlay using the user's glossy blue-purple zero_cursor.png.
 * - Glides smoothly along curved ease-out paths with subtle motion-blur ghost trail
 * - Plays a tactile click ripple & scale bounce on taps
 * - Tracks swipes/scrolls smoothly across the screen
 * - Auto-fades away after 1.8s idle so it never clutters the user's screen
 *
 * Crash-proofed for all Android OEM ROMs:
 * - Never attaches to a dead/unbound AccessibilityService
 * - Drops FLAG_LAYOUT_NO_LIMITS to avoid OEM SurfaceFlinger / WindowManager crashes
 * - Synchronous detach on main thread during onDestroy/onUnbind (zero window-token leaks)
 * - Generation counter cancels stale fade-out end actions cleanly
 * - Sanitizes all coordinates (no NaN/Infinity/negative bounds)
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
                root.animate().alpha(0f).setDuration(260).withEndAction(() -> {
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
            if (ripple != null) {
                ripple.cancel();
            }
            if (cursor != null) {
                cursor.animate().cancel();
            }
            if (root != null) {
                root.animate().cancel();
                if (wm != null) {
                    try {
                        if (root.isAttachedToWindow()) {
                            wm.removeViewImmediate(root);
                        }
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
        curX = -1;
        curY = -1;
    }

    private static boolean isServiceAlive(BuddyService svc) {
        return svc != null && BuddyService.get() == svc;
    }

    private static void ensure(BuddyService svc) {
        if (!isServiceAlive(svc)) return;
        if (attached && root != null && lastSvc == svc && root.isAttachedToWindow()) return;
        if (lastSvc != svc) {
            attachFailures = 0;
        }
        if (attachFailures >= 2) return;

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
            int w = Math.max(1, dm.widthPixels);
            int h = Math.max(1, dm.heightPixels);
            sizePx = Math.max(24, Math.round(32 * d));

            FrameLayout newRoot = new FrameLayout(svc);
            newRoot.setAlpha(0f);
            newRoot.setVisibility(View.GONE);
            newRoot.setClickable(false);
            newRoot.setFocusable(false);

            RippleView newRipple = new RippleView(svc);
            newRoot.addView(newRipple, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            ImageView newTrail2 = makeCursorImg(svc, 0.16f);
            ImageView newTrail1 = makeCursorImg(svc, 0.30f);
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
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            wlp.gravity = Gravity.TOP | Gravity.START;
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

                DisplayMetrics dm = svc.getResources().getDisplayMetrics();
                float maxX = Math.max(0f, dm.widthPixels - 1f);
                float maxY = Math.max(0f, dm.heightPixels - 1f);
                final float sxIn = clamp(rawSx, 0f, maxX);
                final float syIn = clamp(rawSy, 0f, maxY);
                final float fx = clamp(rawEx, 0f, maxX);
                final float fy = clamp(rawEy, 0f, maxY);

                animGen++;
                final int gen = animGen;
                main.removeCallbacks(hideTask);
                root.animate().cancel();
                cursor.animate().cancel();
                cursor.setScaleX(1f);
                cursor.setScaleY(1f);
                root.setVisibility(View.VISIBLE);
                root.animate().alpha(1f).setDuration(140).start();

                if (curX < 0 || curY < 0 || curX > maxX || curY > maxY) {
                    curX = clamp(fx - 80f, 0f, maxX);
                    curY = clamp(fy + 120f, 0f, maxY);
                    place(curX, curY, curX, curY, curX, curY);
                }

                if (moveAnim != null) moveAnim.cancel();
                final float sx = curX, sy = curY;
                final float tx = isTap ? fx : sxIn;
                final float ty = isTap ? fy : syIn;
                final long glideMs = isTap ? 220L : Math.max(220L, Math.min(520L, durationMs));

                final boolean[] clicked = {false};
                moveAnim = ValueAnimator.ofFloat(0f, 1f);
                moveAnim.setDuration(glideMs);
                moveAnim.setInterpolator(EASE);
                moveAnim.addUpdateListener(a -> {
                    try {
                        if (gen != animGen || cursor == null || !attached) return;
                        float p = (float) a.getAnimatedValue();
                        float nx, ny;
                        if (isTap) {
                            nx = lerp(sx, fx, p);
                            ny = lerp(sy, fy, p);
                        } else if (p < 0.35f) {
                            float q = p / 0.35f;
                            nx = lerp(sx, tx, q);
                            ny = lerp(sy, ty, q);
                        } else {
                            float q = (p - 0.35f) / 0.65f;
                            nx = lerp(tx, fx, q);
                            ny = lerp(ty, fy, q);
                        }
                        float t1x = lerp(curX, nx, 0.45f), t1y = lerp(curY, ny, 0.45f);
                        float t2x = lerp(curX, nx, 0.20f), t2y = lerp(curY, ny, 0.20f);
                        place(nx, ny, t1x, t1y, t2x, t2y);
                        curX = nx;
                        curY = ny;
                        if (p >= 0.99f && isTap && !clicked[0]) {
                            clicked[0] = true;
                            triggerClick(gen, fx, fy);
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

    private static void triggerClick(final int gen, float x, float y) {
        try {
            if (gen != animGen) return;
            if (cursor != null) {
                cursor.animate().cancel();
                cursor.animate().scaleX(0.78f).scaleY(0.78f).setDuration(90)
                        .withEndAction(() -> {
                            try {
                                if (gen == animGen && cursor != null) {
                                    cursor.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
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
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float rx, ry, rad, alpha;
        private ValueAnimator anim;

        RippleView(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.5f * c.getResources().getDisplayMetrics().density);
            paint.setColor(Color.parseColor("#6366F1"));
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
            final float maxR = 28f * getResources().getDisplayMetrics().density;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(340);
            anim.setInterpolator(EASE);
            anim.addUpdateListener(a -> {
                float p = (float) a.getAnimatedValue();
                rad = p * maxR;
                alpha = (1f - p) * 210f;
                postInvalidateOnAnimation();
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
