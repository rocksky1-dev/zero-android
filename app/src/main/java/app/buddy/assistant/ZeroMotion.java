package app.buddy.assistant;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Native 60/120fps micro-interaction and motion helpers for Zero.
 * Pure hardware-accelerated ViewPropertyAnimator transitions with zero extra dependencies.
 */
final class ZeroMotion {
    private static final DecelerateInterpolator SMOOTH_OUT = new DecelerateInterpolator(2.1f);
    private static final OvershootInterpolator SPRING_POP = new OvershootInterpolator(1.35f);

    private ZeroMotion() {
    }

    /** Tactile fluid press-scale bounce that preserves click/long-click listeners. */
    @SuppressLint("ClickableViewAccessibility")
    static void pressBounce(View v) {
        if (v == null) return;
        v.setOnTouchListener((view, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                view.animate()
                        .scaleX(0.955f)
                        .scaleY(0.955f)
                        .setDuration(95)
                        .setInterpolator(SMOOTH_OUT)
                        .start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(220)
                        .setInterpolator(SPRING_POP)
                        .start();
            }
            return false; // let normal click/ripple handling run
        });
    }

    /** Smooth staggered fade + upward glide entrance for cards, rows, and headers. */
    static void fadeSlideIn(View v, long delayMs) {
        if (v == null) return;
        float dy = Ui.dp(v.getContext(), 14);
        v.setAlpha(0f);
        v.setTranslationY(dy);
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(290)
                .setInterpolator(SMOOTH_OUT)
                .withLayer()
                .start();
    }

    /** Soft elastic pop-in for Zero's animated mascot and hero elements. */
    static void popIn(View v, long delayMs) {
        if (v == null) return;
        v.setAlpha(0f);
        v.setScaleX(0.86f);
        v.setScaleY(0.86f);
        v.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(delayMs)
                .setDuration(360)
                .setInterpolator(SPRING_POP)
                .withLayer()
                .start();
    }

    /** Subtle crossfade/glide reveal for the live activity pill above the chat composer. */
    static void revealBar(View v) {
        if (v == null) return;
        if (v.getVisibility() == View.VISIBLE && v.getAlpha() > 0.9f) return;
        v.setVisibility(View.VISIBLE);
        v.setAlpha(0f);
        v.setTranslationY(Ui.dp(v.getContext(), 8));
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(210)
                .setInterpolator(SMOOTH_OUT)
                .withLayer()
                .start();
    }
}
