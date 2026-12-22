package app.buddy.assistant;

import android.content.Context;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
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

    /** Frosted glass live activity pill shown above the composer while Zero is active. */
    static final class ActivityBar {
        final LinearLayout view;
        private final ImageView bot;
        private final TextView label;
        private final TextView stateTag;

        ActivityBar(Context c) {
            view = Ui.row(c);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPaddingRelative(Ui.dp(c, 8), Ui.dp(c, 5), Ui.dp(c, 14), Ui.dp(c, 5));
            view.setBackground(ZeroGlass.glassSurface(c, 22));
            view.setElevation(Ui.dp(c, 3));

            bot = mascotView(c, 34, THINKING);
            view.addView(bot);

            LinearLayout tx = Ui.column(c);
            tx.setPaddingRelative(Ui.dp(c, 8), 0, Ui.dp(c, 8), 0);
            label = Ui.single(Ui.title(c, "Zero", 13));
            label.setTextColor(Ui.TEXT);
            tx.addView(label);
            stateTag = Ui.single(Ui.text(c, "", 12, Ui.TEXT2));
            tx.addView(stateTag);
            view.addView(tx, Ui.weight1());
            view.setVisibility(View.GONE);
        }

        void update(boolean running, String status) {
            if (!running) {
                view.setVisibility(View.GONE);
                stop(bot);
                return;
            }
            String state = forStatus(status, true);
            apply(bot, state);
            String title = displayLabel(state);
            label.setText("Zero · " + title);
            String detail = status == null || status.trim().isEmpty() ? defaultDetail(state) : status.trim();
            stateTag.setText(detail);
            ZeroMotion.revealBar(view);
        }

        void pause() {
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
