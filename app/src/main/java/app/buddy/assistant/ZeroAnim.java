package app.buddy.assistant;

import android.content.Context;
import android.animation.ValueAnimator;
import android.graphics.ImageDecoder;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Loads and loops Zero's transparent, KB-compressed animated WebP mascot clips
 * from assets/zero_anims/ (idle, thinking, searching, working, looking, agentic).
 */
final class ZeroAnim {
    static final String IDLE = "idle";
    static final String THINKING = "thinking";
    static final String SEARCHING = "searching";
    static final String WORKING = "working";
    static final String LOOKING = "looking";
    static final String AGENTIC = "agentic";

    private ZeroAnim() {
    }

    /**
     * Deterministically choose the animation state from the session's ACTUAL current/running Work step,
     * falling back to status text only when no structured Work step is active.
     */
    static String forSession(Sessions.Session ses, Sessions.Session busyMember) {
        if (ses == null) return IDLE;
        Sessions.Session target = busyMember != null ? busyMember : ses;
        boolean running = target.running || (busyMember != null);
        if (!running) return IDLE;

        // Check team / sub-agent coordination first
        if (busyMember != null) return AGENTIC;

        // Find the latest running Work step (or most recent Work step in the current turn)
        Work active = null;
        if (target.messages != null) {
            for (int i = target.messages.size() - 1; i >= 0; i--) {
                Sessions.Msg m = target.messages.get(i);
                if (m == null) continue;
                if (m.kind == Bubble.Kind.USER) break; // stop at start of this turn
                if (m.work != null) {
                    if (m.work.running) {
                        active = m.work;
                        break;
                    }
                    if (active == null) active = m.work;
                }
            }
        }
        if (active != null) {
            String tool = active.title() == null ? "" : active.title().toLowerCase(Locale.ROOT);
            switch (active.kind) {
                case Work.SEARCH:
                case Work.WEB:
                    return SEARCHING;
                case Work.READ:
                    return LOOKING;
                case Work.EDIT:
                case Work.RUN:
                    return WORKING;
                case Work.PHONE:
                    if (tool.contains("look") || tool.contains("read") || tool.contains("screen")
                            || tool.contains("shot") || tool.contains("check") || tool.contains("view")) {
                        return LOOKING;
                    }
                    return WORKING;
                default:
                    if (tool.contains("team") || tool.contains("plan") || tool.contains("agent")
                            || tool.contains("schedule") || tool.contains("task")) {
                        return AGENTIC;
                    }
                    break;
            }
        }
        String st = target.status == null ? "" : target.status;
        if (target.auto && st.isEmpty()) return AGENTIC;
        return forStatus(st, true);
    }

    /** Pick the best animation clip name for the agent's current live status text. */
    static String forStatus(String status, boolean running) {
        if (!running) return IDLE;
        String s = status == null ? "" : status.toLowerCase(Locale.ROOT);
        if (s.contains("search") || s.contains("browse") || s.contains("web")
                || s.contains("fetch") || s.contains("find") || s.contains("lookup")
                || s.contains("google") || s.contains("url")) {
            return SEARCHING;
        }
        if (s.contains("look") || s.contains("screen") || s.contains("read")
                || s.contains("view") || s.contains("inspect") || s.contains("check")
                || s.contains("captur") || s.contains("photo") || s.contains("image")) {
            return LOOKING;
        }
        if (s.contains("run") || s.contains("code") || s.contains("write")
                || s.contains("edit") || s.contains("build") || s.contains("install")
                || s.contains("tap") || s.contains("type") || s.contains("open")
                || s.contains("shell") || s.contains("exec") || s.contains("save")
                || s.contains("send") || s.contains("reply") || s.contains("scroll")) {
            return WORKING;
        }
        if (s.contains("plan") || s.contains("agent") || s.contains("auto")
                || s.contains("team") || s.contains("delegate") || s.contains("step")
                || s.contains("task") || s.contains("routine")) {
            return AGENTIC;
        }
        return THINKING;
    }

    /** Decode a looping transparent animated WebP from assets/zero_anims/. */
    static Drawable load(Context c, String state) {
        String name = safeName(state);
        try {
            ImageDecoder.Source src = ImageDecoder.createSource(c.getAssets(), "zero_anims/" + name + ".webp");
            Drawable d = ImageDecoder.decodeDrawable(src);
            if (d instanceof AnimatedImageDrawable) {
                AnimatedImageDrawable anim = (AnimatedImageDrawable) d;
                anim.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                anim.start();
            }
            return d;
        } catch (Exception e) {
            return c.getDrawable(R.drawable.bubble_face);
        }
    }

    /** Swap and loop the animation on an ImageView only when the state actually changed. */
    static void apply(ImageView view, String state) {
        if (view == null) return;
        String name = safeName(state);
        Object prev = view.getTag();
        if (name.equals(prev)) {
            Drawable d = view.getDrawable();
            if (d instanceof AnimatedImageDrawable && !((AnimatedImageDrawable) d).isRunning()) {
                ((AnimatedImageDrawable) d).start();
            }
            return;
        }
        Drawable old = view.getDrawable();
        if (old instanceof AnimatedImageDrawable) {
            ((AnimatedImageDrawable) old).stop();
        }
        view.setTag(name);
        Drawable d = load(view.getContext(), name);
        view.setImageDrawable(d);
    }

    /** Stop playback cleanly when a view goes offscreen. */
    static void stop(ImageView view) {
        if (view == null) return;
        Drawable d = view.getDrawable();
        if (d instanceof AnimatedImageDrawable) {
            ((AnimatedImageDrawable) d).stop();
        }
    }

    /** Create a centered transparent looping Zero mascot ImageView. */
    static ImageView mascotView(Context c, int sizeDp, String initialState) {
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackground(null);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        apply(iv, initialState);
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, sizeDp), Ui.dp(c, sizeDp)));
        return iv;
    }

    /** TextView with a smooth ChatGPT/Gemini-style left-to-right silver & blue shimmer shine. */
    private static final class ShimmerTextView extends TextView {
        private LinearGradient shader;
        private final Matrix matrix = new Matrix();
        private ValueAnimator anim;
        private float shift = 0f;

        ShimmerTextView(Context c) {
            super(c);
        }

        private void ensureShader(int w) {
            if (w <= 0) return;
            int[] colors = Ui.DARK
                    ? new int[]{0xFF64748B, 0xFF94A3B8, 0xFF38BDF8, 0xFFF8FAFC, 0xFF60A5FA, 0xFF64748B}
                    : new int[]{0xFF64748B, 0xFF475569, 0xFF2563EB, 0xFFE2E8F0, 0xFF3B82F6, 0xFF64748B};
            float[] stops = new float[]{0f, 0.25f, 0.45f, 0.55f, 0.72f, 1f};
            shader = new LinearGradient(-w, 0, w, 0, colors, stops, Shader.TileMode.CLAMP);
            getPaint().setShader(shader);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            ensureShader(w);
        }

        void startShimmer() {
            if (anim != null && anim.isRunning()) return;
            anim = ValueAnimator.ofFloat(-1f, 2f);
            anim.setDuration(1550L);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                shift = (float) a.getAnimatedValue();
                if (shader != null && getWidth() > 0) {
                    matrix.setTranslate(shift * getWidth(), 0);
                    shader.setLocalMatrix(matrix);
                    invalidate();
                }
            });
            anim.start();
        }

        void stopShimmer() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
        }
    }

    /**
     * Minimal inline Thinking indicator (no bulky card):
     * small animated Zero icon + shimmering "Thinking..." (silver + blue sweep).
     * Automatically hides the moment a reply starts streaming OR a terminal/tool
     * Working card appears in the chat — zero duplicate/fake "Thinking..." bars.
     */
    static final class ActivityBar {
        final LinearLayout view;
        private final ImageView bot;
        private final ShimmerTextView label;
        private long lastSwitchMs = 0L;
        private String currentState = "";

        ActivityBar(Context c) {
            view = Ui.row(c);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPaddingRelative(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6));
            view.setBackground(null);

            bot = mascotView(c, 28, THINKING);
            view.addView(bot);

            label = new ShimmerTextView(c);
            label.setText("Thinking…");
            label.setTextSize(15);
            label.setTypeface(Ui.sans(c, 600));
            label.setSingleLine(true);
            label.setPaddingRelative(Ui.dp(c, 10), 0, Ui.dp(c, 4), 0);
            view.addView(label, Ui.wrap());
            view.setVisibility(View.GONE);
        }

        private boolean hasActiveWorkOrReply(Sessions.Session target) {
            if (target == null || target.messages == null) return false;
            for (int i = target.messages.size() - 1; i >= 0; i--) {
                Sessions.Msg m = target.messages.get(i);
                if (m == null) continue;
                if (m.kind == Bubble.Kind.USER) break;
                if (m.work != null) return true; // collapsible Working card handles tool runs
                if (m.thought == null && m.text != null && !m.text.trim().isEmpty()) {
                    return true; // reply text is already arriving
                }
            }
            return false;
        }

        void updateForSession(Sessions.Session ses, Sessions.Session busyMember) {
            boolean running = (ses != null && ses.running) || busyMember != null;
            Sessions.Session target = busyMember != null ? busyMember : ses;
            if (!running || hasActiveWorkOrReply(target)) {
                hide();
                return;
            }
            applyState(forSession(ses, busyMember));
        }

        void update(boolean running, String status) {
            if (!running) {
                hide();
                return;
            }
            applyState(forStatus(status, true));
        }

        private void applyState(String desired) {
            long now = android.os.SystemClock.uptimeMillis();
            if (currentState.isEmpty() || desired.equals(currentState) || (now - lastSwitchMs) >= 650L) {
                currentState = desired;
                lastSwitchMs = now;
                apply(bot, desired);
                label.setText(displayLabel(desired) + "…");
            }
            if (view.getVisibility() != View.VISIBLE) {
                view.setVisibility(View.VISIBLE);
            }
            label.startShimmer();
        }

        private void hide() {
            currentState = "";
            view.setVisibility(View.GONE);
            label.stopShimmer();
            stop(bot);
        }

        void pause() {
            label.stopShimmer();
            stop(bot);
        }
    }

    private static String safeName(String state) {
        if (state == null) return IDLE;
        switch (state) {
            case THINKING:
            case SEARCHING:
            case WORKING:
            case LOOKING:
            case AGENTIC:
            case IDLE:
                return state;
            default:
                return IDLE;
        }
    }

    private static String displayLabel(String state) {
        switch (state) {
            case SEARCHING:
                return "Searching";
            case WORKING:
                return "Working";
            case LOOKING:
                return "Looking";
            case AGENTIC:
                return "Auto-Pilot";
            case THINKING:
                return "Thinking";
            default:
                return "Ready";
        }
    }

    private static String defaultDetail(String state) {
        switch (state) {
            case SEARCHING:
                return "Checking web & sources…";
            case WORKING:
                return "Running your request…";
            case LOOKING:
                return "Inspecting screen & context…";
            case AGENTIC:
                return "Coordinating steps…";
            default:
                return "Thinking through it…";
        }
    }
}
