package app.buddy.assistant;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static app.buddy.assistant.Ui.*;

/** An agent's steps in the chat (see Work): a row each while it works, and the card they fold into once it is done. */
final class WorkUi {
    private static final int[][] TINT = { // {its tile, its mark}, by kind: WEB, SEARCH, EDIT, RUN, PHONE, READ, OTHER
            {0xFF16333A, 0xFF8FDCE2}, {0xFF2B2540, 0xFFCDBBFF}, {0xFF3A2D12, 0xFFF0CF78}, {0xFF1B2B4A, 0xFF94BCFF},
            {0xFF3A2434, 0xFFF0A8D4}, {0xFF2B2540, 0xFFCDBBFF}, {0xFF2A2724, 0xFFC9C3B9}};
    private static final int[][] TINT_LIGHT = {
            {0xFFD8EEF0, 0xFF12616A}, {0xFFE9E2FB, 0xFF5A3FA8}, {0xFFF8E9C4, 0xFF7A5600}, {0xFFDDE8FB, 0xFF1F55A8},
            {0xFFF9DFEE, 0xFF97316D}, {0xFFE9E2FB, 0xFF5A3FA8}, {0xFFE9E5DE, 0xFF57524B}};

    private WorkUi() {
    }

    static int[] tint(int kind, boolean failed) {
        if (failed) return DARK ? new int[]{0xFF40221F, 0xFFF5A89B} : new int[]{0xFFFADFDB, 0xFFA33A2A};
        int[][] t = DARK ? TINT : TINT_LIGHT;
        return t[Math.max(0, Math.min(kind, t.length - 1))];
    }

    private static int good() {
        return DARK ? 0xFF7DD3A3 : 0xFF1F7A45;
    }

    static int symbol(Work w) {
        return symbol(w == null ? Work.OTHER : w.kind);
    }

    static int symbol(int kind) {
        switch (kind) {
            case Work.WEB: return R.drawable.ms_public;
            case Work.SEARCH: return R.drawable.ms_search;
            case Work.EDIT: return R.drawable.ms_edit;
            case Work.RUN: return R.drawable.ms_terminal;
            case Work.PHONE: return R.drawable.ms_smartphone;
            case Work.READ: return R.drawable.ms_description;
            default: return R.drawable.ms_build_circle;
        }
    }

    /** "4 s", "1 min 20 s"; "" under a second or when it isn't known. */
    static String time(Context c, long ms) {
        long s = Math.round(ms / 1000.0);
        if (ms < 0 || s < 1) return "";
        return s < 60 ? c.getString(R.string.work_secs, (int) s) : s < 3600 ? c.getString(R.string.work_mins, (int) (s / 60), (int) (s % 60))
                : c.getString(R.string.work_hours, (int) (s / 3600), (int) (s % 3600 / 60));
    }

    /** The colour of what came of a step: red when it failed, green for a command that says it went well. */
    private static int ink(Work w) {
        if (w.failed) return tint(0, true)[1];
        return w.kind == Work.RUN && WorkText.tone(w.sub) > 0 ? good() : MUTED;
    }

    // ------------------------------------------------------------------ a row

    /** What a step's row asks of the chat around it. */
    interface Host {
        /** The step on the whole screen (its live picture there, if it has one). */
        void full(Sessions.Msg m);

        /** A row opened or closed: the chat's live picture may go to it, or from it. */
        void opened(Row r);

        /**
         * A tap on a running step's live picture: the page in the browser to use, or the app on the hidden screen with
         * Show on my screen (as the old work window's picture did).
         */
        void livePicture(Sessions.Msg m);

        /** The user opened, closed or grew a row: the chat keeps it where it is (it doesn't follow the end). */
        void toggled();

        /** A tap on the running step's row: the run's live panel (Live) shows or goes. */
        void liveToggle();

        /** The run's live panel shows (the running step's row says it is open). */
        boolean liveShown();

        /** Something opens over the chat now (a step's picture in the viewer). */
        default void leaving() {
        }

        /** Words in a step's details: selectable, or copied on a long press where text can't be selected. */
        default void words(TextView v, String text) {
            v.setTextIsSelectable(true);
        }
    }

    /** A step's words without the mark an answer to it starts with ("✓ ", "✗ ", "✎ "): its row has its own. */
    static String bare(String s) {
        return s.startsWith("✓ ") || s.startsWith("✗ ") || s.startsWith("✎ ") ? s.substring(2) : s;
    }

    /** The run's running step: the last of its steps still open (it opens by itself, and has the live picture). */
    static boolean live(Sessions.Session ses, Sessions.Msg m) {
        return ses != null && ses.running && m != null && m.work != null && m.work.running;
    }

    /**
     * Each step's row as the user left it, by its message: rows are made again when the chat is drawn again (a turned
     * phone, the chat redrawn), and keep it so. Flags: opened, expanded, closed by the user, opened by itself, touched.
     */
    private static final java.util.Map<Sessions.Msg, Integer> STATE = new java.util.WeakHashMap<>();
    private static final int OPENED = 1, EXPANDED = 2, SHUT = 4, AUTO = 8, KEPT = 16;

    /** A step's panel, folded: about eight lines of text, a picture's height. */
    private static final int TEXT_DP = 196, PICTURE_DP = 420;

    /** Same finished step as the user sees it. A series of missed taps can alternate element numbers. */
    static boolean same(Sessions.Msg a, Sessions.Msg b) {
        Work x = a.work, y = b.work;
        if (x == null || y == null || x.running || y.running || x.kind != y.kind || !x.tool.equals(y.tool)
                || !x.title().equals(y.title()) || (x.failed || a.notDone) != (y.failed || b.notDone)) return false;
        if ((x.failed || a.notDone) && x.buddysPhone() && "tap".equals(x.tool)) return true;
        return a.text.equals(b.text) && x.sub.equals(y.sub) && x.file.equals(y.file);
    }

    /** A tap shows the individual rows, each with its own result, timing and picture. */
    static final class Repeats {
        final LinearLayout view;
        private final TextView label;
        private final ImageView arrow;
        private final Sessions.Msg first;
        private String drawn = "";
        boolean open;

        Repeats(Context c, Sessions.Msg first, Runnable changed) {
            this.first = first;
            view = row(c);
            view.setMinimumHeight(dp(c, 44));
            view.setPaddingRelative(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
            view.addView(icon(c, symbol(first.work), tint(first.work.kind, first.work.failed || first.notDone)[1], 18));
            label = text(c, "", 14, TEXT);
            label.setPaddingRelative(dp(c, 12), 0, dp(c, 8), 0);
            view.addView(label, weight1());
            arrow = icon(c, R.drawable.ms_expand_more, MUTED, 18);
            view.addView(arrow);
            view.setBackgroundResource(ripple(c, false));
            view.setOnClickListener(v -> {
                open = !open;
                changed.run();
            });
        }

        void sync(int count) {
            Context c = view.getContext();
            Work w = first.work;
            view.setVisibility(View.VISIBLE);
            String key = count + "|" + w.version + "|" + open;
            if (drawn.equals(key)) return;
            drawn = key;
            label.setText(repeat(c, first, count));
            view.setContentDescription(label.getText());
            arrow.setImageResource(open ? R.drawable.ms_expand_less : R.drawable.ms_expand_more);
            view.setStateDescription(c.getString(open ? R.string.work_details_open : R.string.work_details_closed));
        }
    }

    /**
     * One step in the stream, in a line: its mark, what it did and what came of it, a small picture, how long. A tap
     * opens what it worked on under it (WorkView: the code written, a command and its output, a change, a folder, a
     * file read, the phone or the page as a picture), in a box of about eight lines with "All N lines" to see the
     * rest there and a button for the whole screen; a step with nothing of that kind opens what it asked, what came
     * back and how long it took. The running step opens by itself and shows its work as it comes; closed by the
     * user, it stays closed. Several may be open at once.
     */
    static final class Row {
        final Sessions.Msg msg;
        /** The step: its line, and under it its panel or its details, while open. */
        final LinearLayout view;
        final LinearLayout line;
        private final Context c;
        private final Host host;
        /** Where its state is kept as the user left it (see STATE). */
        private final java.util.Map<Sessions.Msg, Integer> state;
        private final FrameLayout tile;
        private final TextView title, sub, time;
        private final ImageView thumb, arrow;
        private final LinearLayout more, panel, foot;
        private final Box box;
        private final TextView footText;
        private WorkView work;
        /** auto: it opened by itself (the running step); kept: the user opened, closed or grew it since. */
        private boolean opened, expanded, shut, auto, kept, live;
        private String drawn = "", thumbOf = "";

        Row(Context c, Sessions.Msg msg, Host host) {
            this(c, msg, host, STATE);
        }

        Row(Context c, Sessions.Msg msg, Host host, java.util.Map<Sessions.Msg, Integer> state) {
            this.c = c;
            this.msg = msg;
            this.host = host;
            this.state = state == null ? STATE : state;
            view = column(c);
            line = row(c);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setMinimumHeight(dp(c, 44));
            line.setPaddingRelative(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
            view.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            tile = new FrameLayout(c);
            line.addView(tile, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
            LinearLayout words = column(c);
            words.setPaddingRelative(dp(c, 10), 0, dp(c, 8), 0);
            title = text(c, "", 14, TEXT);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(title);
            sub = text(c, "", 13, MUTED); // (only for a step that failed: why, under it)
            words.addView(sub);
            line.addView(words, weight1());
            // (the phone or the page after it, small)
            thumb = new WorkView.Top(c);
            thumb.setBackground(rounded(c, CARD2, 6));
            thumb.setClipToOutline(true);
            thumb.setVisibility(View.GONE);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(dp(c, 44), dp(c, 28));
            tp.setMarginEnd(dp(c, 8));
            line.addView(thumb, tp);
            time = text(c, "", 12, MUTED);
            line.addView(time);
            arrow = icon(c, R.drawable.ms_expand_more, MUTED, 18);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18));
            ap.setMarginStart(dp(c, 6));
            arrow.setVisibility(View.GONE);
            line.addView(arrow, ap);
            more = column(c);
            more.setPaddingRelative(dp(c, 40), dp(c, 2), dp(c, 12), dp(c, 12));
            more.setVisibility(View.GONE);
            view.addView(more, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            // its work, in a dark box under its line, and under that what more there is
            panel = column(c);
            panel.setBackground(rounded(c, 0xFF0B0A09, 12));
            panel.setClipToOutline(true);
            box = new Box(c);
            panel.addView(box, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            foot = row(c);
            foot.setGravity(Gravity.CENTER_VERTICAL);
            foot.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    new android.graphics.drawable.ColorDrawable(0xFF22201E), new android.graphics.drawable.ColorDrawable(0xFF0B0A09)}) {{
                setLayerInset(1, 0, Math.max(1, dp(c, 1)), 0, 0);
            }});
            footText = single(text(c, "", 13, 0xFF8AB4F8));
            footText.setGravity(Gravity.CENTER_VERTICAL);
            footText.setPaddingRelative(dp(c, 12), 0, dp(c, 12), 0);
            footText.setMinHeight(dp(c, 44));
            footText.setBackgroundResource(ripple(c, false));
            footText.setOnClickListener(v -> footTap());
            foot.addView(footText, weight1());
            android.widget.ImageButton big = iconButton(c, R.drawable.ms_open_in_full, c.getString(R.string.work_full_screen), 0xFFC9C3B9);
            big.setOnClickListener(v -> host.full(msg));
            foot.addView(big, new LinearLayout.LayoutParams(dp(c, 48), dp(c, 44)));
            panel.addView(foot, full());
            panel.setVisibility(View.GONE);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pp.setMarginStart(dp(c, 38));
            pp.setMarginEnd(dp(c, 10));
            pp.bottomMargin = dp(c, 10);
            view.addView(panel, pp);
            Integer was = this.state.get(msg); // (the field: the parameter may be null)
            if (was != null) {
                opened = (was & OPENED) != 0;
                expanded = (was & EXPANDED) != 0;
                shut = (was & SHUT) != 0;
                auto = (was & AUTO) != 0;
                kept = (was & KEPT) != 0;
            }
            line.setOnClickListener(v -> {
                host.toggled();
                if (live) { // (its work is in the run's live panel, under it: that shows or goes)
                    host.liveToggle();
                    drawn = "";
                    sync(true);
                    return;
                }
                opened = !opened;
                kept = true;
                if (!opened) {
                    shut = true; // (the running step, closed by the user, stays closed)
                    expanded = false;
                    drop();
                }
                drawn = "";
                sync(live);
                host.opened(this);
            });
            line.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
                    super.onInitializeAccessibilityNodeInfo(v, i);
                    i.setClassName(android.widget.Button.class.getName());
                }
            });
            sync(false);
        }

        /** Its work view while its panel is open (the chat's live picture draws into it), else null. */
        WorkView work() {
            return opened && panel.getVisibility() == View.VISIBLE ? work : null;
        }

        boolean opened() {
            return opened;
        }

        /** The step's picture comes live while it runs: the phone's hidden screen, or the page in the browser. */
        static boolean livePicture(Work w) {
            return w != null && w.running && (w.kind == Work.PHONE || w.kind == Work.WEB && w.tool.startsWith("browser_"));
        }

        /** Something of it for the panel: what WorkView draws, or its live picture while it runs. */
        private static boolean visual(Work w) {
            return WorkView.has(w) || livePicture(w);
        }

        /** Its kept picture, finished (a tap shows it in the picture viewer). */
        private static java.io.File picture(Work w) {
            if (w == null || w.running) return null;
            if (w.kind == Work.PHONE || w.kind == Work.OTHER || w.kind == Work.WEB && (w.tool.startsWith("browser_") || w.pictureFile() != null)) {
                return w.pictureFile();
            }
            return null;
        }

        private void footTap() {
            Work w = msg.work;
            if (w != null && w.running) {
                host.full(msg);
                return;
            }
            host.toggled();
            expanded = !expanded;
            kept = true;
            drawn = "";
            sync(live);
        }

        /** Its panel's pictures and text go (closed, or its run folded): made again when it opens. */
        private void drop() {
            boolean had = work != null;
            if (work != null) work.clear();
            box.removeAllViews();
            work = null;
            if (had) host.opened(this); // (the live picture drawn into it lets go of it)
        }

        private void save() {
            state.put(msg, (opened ? OPENED : 0) | (expanded ? EXPANDED : 0) | (shut ? SHUT : 0) | (auto ? AUTO : 0) | (kept ? KEPT : 0));
        }

        /** What it asked and what came back, in a few lines under it. */
        private void details(Work w, String shown) {
            more.removeAllViews();
            if (w != null && w.buddysPhone()) { // (its answer was the agent's: a short line instead, and how long)
                TextView v = text(c, w.noPicture(), 13, w.failed || msg.notDone ? tint(0, true)[1] : MUTED);
                more.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                String took = time(c, w.ms);
                if (!took.isEmpty()) pair(R.string.work_took, took, TEXT);
                return;
            }
            String asked = bare(msg.text.trim());
            if (!asked.equals(shown)) pair(R.string.work_asked, asked, TEXT);
            else if (cut()) whole(asked);
            String back = w == null ? "" : w.detail("out").trim();
            String[] lines = back.split("\n", -1);
            if (lines.length > 12) back = String.join("\n", java.util.Arrays.copyOf(lines, 12)) + "\n…";
            boolean failed = msg.notDone || w != null && w.failed;
            // (Buddy's own word to the agent that it was done, "Shown.", "Pressed.", is nothing for the user)
            boolean nod = w != null && w.buddys() && !failed && back.matches("[\\p{L} ]{1,24}\\.?");
            if (!nod) pair(R.string.work_came_back, back.isEmpty() ? c.getString(R.string.work_nothing_back) : back,
                    failed ? tint(0, true)[1] : back.isEmpty() ? MUTED : TEXT);
            String took = w == null ? "" : time(c, w.ms);
            if (!took.isEmpty()) pair(R.string.work_took, took, TEXT);
        }

        /** Its line doesn't show all of its words. */
        private boolean cut() {
            android.text.Layout l = title.getLayout();
            return l == null ? title.getText().length() > 40 : l.getLineCount() > 0 && l.getEllipsisCount(l.getLineCount() - 1) > 0;
        }

        /** Its words in full, above what came back. */
        private void whole(String s) {
            TextView v = text(c, s, 14, TEXT);
            host.words(v, s);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            more.addView(v, p);
        }

        private void pair(int label, String value, int ink) {
            LinearLayout r = row(c);
            TextView l = text(c, c.getString(label), 13, MUTED);
            r.addView(l, new LinearLayout.LayoutParams(dp(c, 88), LinearLayout.LayoutParams.WRAP_CONTENT));
            TextView v = text(c, value, 13, ink);
            host.words(v, value);
            r.addView(v, weight1());
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (more.getChildCount() > 0) p.topMargin = dp(c, 6);
            more.addView(r, p);
        }

        /** Its run is folded: closed, and no pictures held (sync brings the thumbnail back when it opens). */
        void release() {
            if (opened) {
                opened = expanded = false;
                drop();
                save();
            }
            thumb.setImageDrawable(null);
            thumb.setTag(R.id.thumb_of, null);
            thumbOf = "";
            drawn = "";
        }

        /** How many lines the panel's text has (for "All N lines"), or 0 when it isn't lines. */
        private static int lines(Work w) {
            // (a page's words on paper are read on the whole screen: in its panel they scroll)
            String s = w.kind == Work.RUN || w.kind == Work.READ || w.kind == Work.SEARCH || w.kind == Work.OTHER
                    || w.kind == Work.PHONE ? w.detail("out") : "";
            if (s.isEmpty()) return 0;
            String t = s.replaceAll("\\s+$", "");
            int n = 1;
            for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') n++;
            return n + (w.kind == Work.RUN && w.has("cmd") ? 1 : 0);
        }

        /** As its step is now; live: it is the run's running step (it opens by itself, once). */
        void sync(boolean live) {
            this.live = live;
            Work w = msg.work;
            boolean failed = msg.notDone || w != null && w.failed, now = w != null && w.running;
            // (the running step has no panel of its own: the run's one live panel is under it, see Live)
            if (live && opened && !kept) opened = false;
            String key = (w == null ? 0 : w.version) + "|" + failed + now + opened + expanded + live + (live && host.liveShown());
            if (key.equals(drawn)) return;
            drawn = key;
            save();
            int[] t = tint(w == null ? Work.OTHER : w.kind, failed);
            tile.removeAllViews();
            tile.addView(icon(c, symbol(w), t[1], 18), new FrameLayout.LayoutParams(dp(c, 18), dp(c, 18), Gravity.CENTER));
            String s = bare(w == null ? msg.text.trim() : w.title());
            String under = w == null ? "" : w.sub;
            if (now) {
                under = w.draft && w.added > 0 ? c.getResources().getQuantityString(R.plurals.work_lines, w.added, w.added)
                        : c.getString(R.string.work_now);
            } else if (failed && (under.isEmpty() || opened && w != null && w.buddysPhone())) {
                // In an open phone step the reason is in its details, even if it has a picture.
                under = c.getString(R.string.work_failed);
            }
            // what came of it on the same line, quieter; why it failed under it, in full
            boolean below = failed && !under.isEmpty();
            android.text.SpannableStringBuilder said = new android.text.SpannableStringBuilder(s);
            if (!under.isEmpty() && !below) {
                int from = said.length();
                said.append(" · ").append(under);
                said.setSpan(new android.text.style.ForegroundColorSpan(now ? ACCENT_TEXT : ink(w)), from, said.length(), 0);
            }
            title.setText(said);
            title.setMaxLines(w == null ? 6 : 1);
            sub.setText(below ? under : "");
            sub.setMaxLines(opened ? Integer.MAX_VALUE : 3);
            sub.setVisibility(below ? View.VISIBLE : View.GONE);
            sub.setTextColor(tint(0, true)[1]);
            time.setText(now || w == null ? "" : time(c, w.ms));
            java.io.File f = w == null || w.shot.isEmpty() ? null : w.pictureFile();
            String of = f == null ? "" : f.getPath();
            if (!of.equals(thumbOf)) {
                thumbOf = of;
                thumb.setImageDrawable(null);
                int tw = dp(c, 44);
                thumb.setTag(R.id.thumb_of, f == null ? null : f.getPath() + "@" + tw); // (a late one for another step isn't shown)
                if (f != null) WorkView.loadThumb(f, thumb, tw);
            }
            boolean visual = visual(w);
            thumb.setVisibility(f == null || opened && visual ? View.GONE : View.VISIBLE);
            arrow.setVisibility(View.VISIBLE);
            boolean shows = live ? host.liveShown() : opened;
            arrow.setImageResource(shows ? R.drawable.ms_expand_less : R.drawable.ms_expand_more);
            // open: its work in the panel; with nothing of that kind, what it asked and got (not while it runs)
            boolean showPanel = opened && visual && !live, showMore = opened && !visual && !now && !live;
            if (showPanel && failed && w.buddysPhone()) showMore = true; // show the reason with the picture too
            if (showPanel) paintPanel(w);
            else if (work != null) drop();
            panel.setVisibility(showPanel ? View.VISIBLE : View.GONE);
            if (showMore) details(w, s);
            more.setVisibility(showMore ? View.VISIBLE : View.GONE);
            view.setBackground(opened ? rounded(c, CARD, 14) : null);
            line.setForeground(c.getDrawable(ripple(c, false)));
            line.setContentDescription(s + (under.isEmpty() ? "" : ", " + under));
            line.setStateDescription(c.getString((live ? host.liveShown() : opened) ? R.string.work_details_open : R.string.work_details_closed));
        }

        /** The panel as the step is now: its work view (made when it opens), sized, and its footer. */
        private void paintPanel(Work w) {
            boolean pic = livePicture(w) || picture(w) != null;
            if (work == null) {
                work = new WorkView(c, false);
                // (finished: from its start; running: its end as it comes, and it stays so when it ends: no jump)
                work.tapped = !w.running;
                box.removeAllViews();
                box.addView(work, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
                work.setOnClickListener(v -> {
                    java.io.File f = picture(msg.work);
                    if (livePicture(msg.work)) host.livePicture(msg);
                    else if (f != null) {
                        host.leaving();
                        PictureActivity.openStep(c, msg.work.shot, f.getName());
                    } else host.full(msg);
                });
                work.setContentDescription(c.getString(pic ? R.string.work_see_big : R.string.work_full_screen));
            }
            // (a live picture is drawn by the chat's one live pane, not from the step: the two would fight)
            work.all = expanded;
            if (!livePicture(w) && WorkView.has(w)) work.show(w);
            box.max = pic ? 0 : expanded ? -1 : dp(c, TEXT_DP);
            box.fixed = pic ? dp(c, PICTURE_DP) : 0;
            box.requestLayout();
            int n = lines(w);
            String label = w.running ? c.getString(R.string.work_follow_full)
                    : w.kind == Work.EDIT ? c.getString(expanded ? R.string.work_less : R.string.work_whole_change)
                    : n > 8 ? (expanded ? c.getString(R.string.work_less) : c.getResources().getQuantityString(R.plurals.work_all_lines, n, n)) : "";
            footText.setText(label);
            footText.setClickable(!label.isEmpty());
            foot.setVisibility(pic && !w.running ? View.GONE : View.VISIBLE);
        }
    }

    /**
     * The run's one live panel: what its running step works on (the phone's hidden screen or the page as they are, the
     * file being written, the command's output as it comes). A slim line stands in while a picture is coming.
     */
    static final class Live {
        final LinearLayout view;
        final WorkView work;
        private final Box box;
        private final LinearLayout slim, panel;

        Live(Activity c, Runnable tap, Runnable full) {
            view = column(c);
            slim = row(c);
            slim.setGravity(Gravity.CENTER_VERTICAL);
            slim.setMinimumHeight(dp(c, 44));
            slim.setPaddingRelative(dp(c, 12), 0, dp(c, 12), 0);
            slim.setBackground(rounded(c, 0xFF0B0A09, 12));
            slim.addView(spinner(c, 16), new LinearLayout.LayoutParams(dp(c, 16), dp(c, 16)));
            TextView t = text(c, c.getString(R.string.work_getting_screen), 13, 0xFFA39D93);
            t.setPaddingRelative(dp(c, 10), 0, 0, 0);
            slim.addView(t, weight1());
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            view.addView(slim, sp);
            panel = column(c);
            panel.setBackground(rounded(c, 0xFF0B0A09, 12));
            panel.setClipToOutline(true);
            box = new Box(c);
            box.max = dp(c, TEXT_DP);
            work = new WorkView(c, false);
            work.setOnClickListener(v -> tap.run());
            work.setContentDescription(c.getString(R.string.work_see_big));
            box.addView(work, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            panel.addView(box, full());
            LinearLayout foot = row(c);
            foot.setGravity(Gravity.CENTER_VERTICAL);
            View rule = new View(c);
            rule.setBackgroundColor(0xFF22201E);
            panel.addView(rule, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
            TextView follow = single(text(c, c.getString(R.string.work_follow_full), 13, 0xFF8AB4F8));
            follow.setGravity(Gravity.CENTER_VERTICAL);
            follow.setPaddingRelative(dp(c, 12), 0, dp(c, 12), 0);
            follow.setMinHeight(dp(c, 44));
            follow.setBackgroundResource(ripple(c, false));
            follow.setOnClickListener(v -> full.run());
            foot.addView(follow, weight1());
            android.widget.ImageButton big = iconButton(c, R.drawable.ms_open_in_full, c.getString(R.string.work_full_screen), 0xFFC9C3B9);
            big.setOnClickListener(v -> full.run());
            foot.addView(big, new LinearLayout.LayoutParams(dp(c, 48), dp(c, 44)));
            panel.addView(foot, full());
            view.addView(panel, full());
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            view.setLayoutParams(vp);
            paint(false, false);
        }

        void paint(boolean fresh, boolean waits) {
            panel.setVisibility(fresh ? View.VISIBLE : View.GONE);
            slim.setVisibility(!fresh && waits ? View.VISIBLE : View.GONE);
            int height = work.livePicture() ? dp(view.getContext(), PICTURE_DP) : 0;
            if (box.fixed != height) {
                box.fixed = height;
                box.requestLayout();
            }
        }

        /** Out of its row, and nothing held (the run is over, or the chat goes). */
        void reset() {
            if (view.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) view.getParent()).removeView(view);
            work.clear();
            paint(false, false);
        }

        /** Under this row (the running step's), moved there as it is. */
        void under(Row r) {
            if (view.getParent() == r.view) return;
            if (view.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) view.getParent()).removeView(view);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginStart(dp(view.getContext(), 38));
            lp.setMarginEnd(dp(view.getContext(), 10));
            lp.bottomMargin = dp(view.getContext(), 10);
            r.view.addView(view, lp);
        }
    }

    /** The panel's box: as tall as its content up to max (-1: no limit), or a fixed height for a picture. */
    private static final class Box extends FrameLayout {
        int max = -1, fixed;

        Box(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            if (fixed > 0) hs = MeasureSpec.makeMeasureSpec(fixed, MeasureSpec.EXACTLY);
            else if (max > 0) hs = MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST);
            super.onMeasure(ws, hs);
        }
    }

    // ------------------------------------------------------------------ a step on the whole screen

    /**
     * The step on the whole screen, as its panel draws it with the room for all of it. A running one follows as it goes:
     * its text as it comes, its live picture through the chat's one live pane (taken from the step's panel meanwhile,
     * and given back when the step ends or the view closes). Its chat screen pauses, resumes and closes it.
     */
    static final class Full {
        private final android.app.Dialog d;
        private final Work w;
        private final WorkPane live;
        private final WorkView v;
        private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        private final Runnable tick = this::tick;
        /** The live pane draws into this view now. */
        private boolean owns, on = true;

        Full(Activity a, Sessions.Msg m, WorkPane live, Host host, Runnable closed) {
            this.w = m.work;
            this.live = live;
            d = new android.app.Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen);
            LinearLayout col = column(a);
            col.setBackgroundColor(0xFF0B0A09);
            LinearLayout bar = row(a);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setMinimumHeight(dp(a, 56));
            bar.setPaddingRelative(dp(a, 4), 0, dp(a, 12), 0);
            bar.setBackgroundColor(0xFF1C1B19);
            android.widget.ImageButton back = iconButton(a, R.drawable.ms_arrow_back, a.getString(R.string.chat_back), 0xFFF3EFE8);
            back.setOnClickListener(x -> d.dismiss());
            bar.addView(back, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));
            TextView t = single(text(a, bare(w.title()), 16, 0xFFF3EFE8));
            t.setPaddingRelative(dp(a, 4), 0, 0, 0);
            bar.addView(t, weight1());
            col.addView(bar, full());
            v = new WorkView(a, false);
            v.tapped = !w.running;
            v.all = true;
            col.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
            v.setOnClickListener(x -> {
                java.io.File f = Row.picture(w);
                if (Row.livePicture(w)) host.livePicture(m);
                else if (f != null) PictureActivity.openStep(a, w.shot, f.getName());
            });
            d.setContentView(col);
            d.setOnDismissListener(x -> {
                main.removeCallbacks(tick);
                letGo();
                v.clear();
                if (closed != null) closed.run();
            });
            if (!WorkView.has(w) && !Row.livePicture(w)) v.words(m.text);
            d.show();
            tick();
        }

        private void letGo() {
            if (owns && live != null) live.detach();
            owns = false;
        }

        private void tick() {
            main.removeCallbacks(tick);
            if (!on || !d.isShowing()) return;
            if (Row.livePicture(w) && live != null) {
                live.into(v);
                owns = true;
                live.lookAt(w);
            } else {
                letGo(); // (its live picture is over: no more frames over the step's own)
                if (WorkView.has(w)) v.show(w);
            }
            // (a step that will never end, one dropped while it was written, stops it too: running is off then)
            if (w.running) main.postDelayed(tick, 500);
        }

        /** Its chat screen went away (Home, another app): nothing watched or fetched meanwhile. */
        void pause() {
            on = false;
            main.removeCallbacks(tick);
            letGo();
        }

        void resume() {
            on = true;
            tick();
        }

        /** The chat changed (its step may have ended, the next begun): looked at now, not at the next tick. */
        void check() {
            if (on) tick();
        }

        void close() {
            if (d.isShowing()) d.dismiss();
        }
    }

    // ------------------------------------------------------------------ the agent's thinking, in the stream

    /** ZeroCode-style collapsible 1-line "Thinking process · <snippet>" row with lightbulb icon. */
    static final class Thought {
        final Sessions.Msg msg;
        final LinearLayout view;
        private final TextView chevron, headline, body;
        private String drawn;
        private boolean live, whole;

        Thought(Context c, Sessions.Msg msg, Runnable copied) {
            this.msg = msg;
            view = column(c);
            view.setPaddingRelative(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));

            // Compact 1-line header: › 💡 Thinking process · <snippet>
            LinearLayout head = row(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPaddingRelative(dp(c, 4), dp(c, 5), dp(c, 6), dp(c, 5));
            head.setBackground(rounded(c, DARK ? 0x16FFFFFF : 0x0C0B1636, 10));

            chevron = text(c, "›", 15, MUTED);
            chevron.setTypeface(sans(c, 700));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(c, 16), LinearLayout.LayoutParams.WRAP_CONTENT);
            chevron.setGravity(Gravity.CENTER);
            head.addView(chevron, cp);

            ImageView bulb = new ImageView(c);
            bulb.setImageResource(R.drawable.ic_pill_plan);
            bulb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(c, 15), dp(c, 15));
            bp.setMarginStart(dp(c, 2));
            bp.setMarginEnd(dp(c, 6));
            head.addView(bulb, bp);

            headline = text(c, "Thinking process", 12, MUTED);
            headline.setSingleLine(true);
            headline.setEllipsize(android.text.TextUtils.TruncateAt.END);
            head.addView(headline, weight1());
            view.addView(head, full());

            // Collapsible full thought body (hidden by default so screen never fills up)
            body = text(c, "", 13, MUTED);
            body.setLineSpacing(0, 1.18f);
            body.setPaddingRelative(dp(c, 24), dp(c, 6), dp(c, 8), dp(c, 6));
            body.setVisibility(View.GONE);
            view.addView(body, full());

            View.OnClickListener toggle = v -> {
                whole = !whole;
                drawn = null;
                sync();
            };
            head.setOnClickListener(toggle);
            body.setOnClickListener(toggle);

            View.OnLongClickListener copy = v -> {
                c.getSystemService(android.content.ClipboardManager.class)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Zero", msg.thought == null ? "" : msg.thought));
                if (copied != null) copied.run();
                return true;
            };
            head.setOnLongClickListener(copy);
            body.setOnLongClickListener(copy);
            sync();
        }

        private static String oneLineSummary(String t) {
            if (t == null || t.isEmpty()) return "Reasoning…";
            String clean = t.replaceAll("(?m)^\\s*[#*]+\\s*|\\*\\*", "")
                    .replaceAll("\\s+", " ").trim();
            if (clean.isEmpty()) return "Reasoning…";
            int stop = clean.indexOf('.');
            if (stop > 12 && stop < 72) clean = clean.substring(0, stop);
            if (clean.length() > 72) clean = clean.substring(0, 71).trim() + "…";
            return clean;
        }

        void sync() {
            String t = msg.thought == null ? "" : msg.thought.trim();
            if (t.equals(drawn) && live == msg.thinking) return;
            drawn = t;
            live = msg.thinking;

            String snippet = oneLineSummary(t);
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
            String prefix = "Thinking process";
            sb.append(prefix);
            sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    0, prefix.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.ForegroundColorSpan(DARK ? 0xFFE2E8F0 : 0xFF334155),
                    0, prefix.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append("  ·  ").append(snippet);
            headline.setText(sb);

            chevron.setText(whole ? "⌄" : "›");
            if (whole) {
                body.setVisibility(View.VISIBLE);
                body.setText(t.isEmpty() ? "Reasoning…" : markdown(t, null));
            } else {
                body.setVisibility(View.GONE);
            }
        }
    }

    // ------------------------------------------------------------------ the card after it

    /**
     * What a run's steps came to, in one line: how it ended and in how long, how many steps, a mark for each kind of
     * thing it did. A tap opens the steps under it (each a row that opens under itself), and closes them.
     */
    static final class Summary {
        final String head, many, preview;
        final int ranCount, failCount, tools, thoughts;
        final Set<Integer> kinds = new LinkedHashSet<>();
        final boolean bad, stopped;

        Summary(Context a, List<Sessions.Msg> steps) {
            long ms = 0;
            String end = "";
            int tTools = 0;
            int tThoughts = 0;
            int tRan = 0;
            int tFail = 0;
            boolean known = false;
            String lastLine = "";
            for (Sessions.Msg m : steps) {
                if (m.ranMs > 0) {
                    ms += m.ranMs;
                    end = m.ranEnd;
                    known = true;
                }
                if (m.thought != null) {
                    tThoughts++;
                    if (lastLine.isEmpty()) {
                        String th = m.thought.replace('\n', ' ').trim();
                        if (!th.isEmpty()) lastLine = th;
                    }
                } else {
                    tTools++;
                    if (m.work != null) {
                        kinds.add(m.work.kind);
                        if (m.work.failed) tFail++;
                        else if (m.work.kind == Work.RUN) tRan++;
                        String cmd = m.work.has("cmd") ? m.work.detail("cmd").replace('\n', ' ').trim() : "";
                        String ttl = m.work.title() == null ? "" : m.work.title().trim();
                        if (!cmd.isEmpty()) lastLine = (m.work.kind == Work.RUN ? (m.work.running ? "Running: " : "Ran: ") : "") + cmd;
                        else if (!ttl.isEmpty()) lastLine = ttl;
                    }
                }
            }
            tools = tTools;
            thoughts = tThoughts;
            ranCount = tRan;
            failCount = tFail;
            bad = "failed".equals(end);
            stopped = "stopped".equals(end);
            String took = known ? time(a, Math.max(1000, ms)) : "";
            StringBuilder h = new StringBuilder();
            if (bad) h.append(took.isEmpty() ? "Failed" : "Failed " + took);
            else if (stopped) h.append(took.isEmpty() ? "Stopped" : "Stopped " + took);
            else h.append(took.isEmpty() ? "Worked" : "Worked " + took);
            if (tools > 0) h.append(" · ").append(tools).append(tools == 1 ? " tool" : " tools");
        if (liveCount > 0) h.append(" · ").append(liveCount).append(" running");
            head = h.toString();
            many = "";
            preview = lastLine.length() > 88 ? lastLine.substring(0, 88) + "…" : lastLine;
        }
    }

    /** Tiny crisp green-tick (terminal runs) + red-cross (failed tool/file calls) badge row — zero emojis. */
    private static LinearLayout statChips(Context a, int ranCount, int failCount) {
        LinearLayout row = row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        // Green tick + ran terminal count
        LinearLayout okPill = row(a);
        okPill.setGravity(Gravity.CENTER_VERTICAL);
        okPill.setPaddingRelative(dp(a, 5), dp(a, 2), dp(a, 6), dp(a, 2));
        okPill.setBackground(rounded(a, DARK ? 0x2610B981 : 0xFFE6FAF1, 8));
        okPill.addView(icon(a, R.drawable.ms_check, 0xFF10B981, 12),
                new LinearLayout.LayoutParams(dp(a, 12), dp(a, 12)));
        TextView okTv = text(a, String.valueOf(ranCount), 11, DARK ? 0xFF6EE7B7 : 0xFF047857);
        okTv.setTypeface(sans(a, 700));
        okTv.setPaddingRelative(dp(a, 2), 0, 0, 0);
        okPill.addView(okTv);
        row.addView(okPill, wrap());

        // Red cross + failed calls/files count
        LinearLayout failPill = row(a);
        failPill.setGravity(Gravity.CENTER_VERTICAL);
        failPill.setPaddingRelative(dp(a, 5), dp(a, 2), dp(a, 6), dp(a, 2));
        failPill.setBackground(rounded(a, DARK ? 0x26EF4444 : 0xFFFEECEC, 8));
        failPill.addView(icon(a, R.drawable.ms_close, 0xFFEF4444, 12),
                new LinearLayout.LayoutParams(dp(a, 12), dp(a, 12)));
        TextView failTv = text(a, String.valueOf(failCount), 11, DARK ? 0xFFFCA5A5 : 0xFFB91C1C);
        failTv.setTypeface(sans(a, 700));
        failTv.setPaddingRelative(dp(a, 2), 0, 0, 0);
        failPill.addView(failTv);
        LinearLayout.LayoutParams fp = wrap();
        fp.setMarginStart(dp(a, 5));
        row.addView(failPill, fp);
        return row;
    }

    static String repeat(Context c, Sessions.Msg first, int count) {
        Work w = first.work;
        String name = w.title();
        if (w.failed || first.notDone) name += " · " + c.getString(R.string.work_failed);
        return c.getString(R.string.work_repeat, name, count);
    }

    static View done(Context a, List<Sessions.Msg> steps, boolean open, Runnable all) {
        Summary summary = new Summary(a, steps);
        boolean bad = summary.bad, stopped = summary.stopped;

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(a, 14));
        bg.setStroke(dp(a, 1), LINE);
        card.setBackground(bg);
        card.setPaddingRelative(dp(a, 12), dp(a, 10), dp(a, 10), dp(a, 10));

        ImageView mark = icon(a, bad ? R.drawable.ms_error : stopped ? R.drawable.ms_close : R.drawable.ms_check,
                bad ? ERR : stopped ? MUTED : OK, 18);
        card.addView(mark);

        LinearLayout mid = column(a);
        mid.setPaddingRelative(dp(a, 10), 0, dp(a, 8), 0);

        LinearLayout headRow = row(a);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView headTv = text(a, summary.head, 13, TEXT);
        headTv.setTypeface(sans(a, 600));
        headTv.setSingleLine(true);
        headTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        headRow.addView(headTv, wrap());
        LinearLayout chips = statChips(a, summary.ranCount, summary.failCount);
        LinearLayout.LayoutParams chp = wrap();
        chp.setMarginStart(dp(a, 7));
        headRow.addView(chips, chp);
        mid.addView(headRow, full());

        if (!summary.preview.isEmpty()) {
            TextView prevTv = text(a, summary.preview, 12, MUTED);
            prevTv.setSingleLine(true);
            prevTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams pp = full();
            pp.topMargin = dp(a, 1);
            mid.addView(prevTv, pp);
        }
        card.addView(mid, weight1());

        ImageView arrow = icon(a, open ? R.drawable.ms_expand_more : R.drawable.ms_chevron_right, MUTED, 20);
        card.addView(arrow, new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)));

        card.setForeground(a.getDrawable(ripple(a, false)));
        card.setOnClickListener(v -> all.run());
        card.setContentDescription(summary.head + ", " + a.getString(open ? R.string.work_hide_steps : R.string.work_every_step));
        return card;
    }

    /** ZeroCode-style compact collapsible card shown WHILE the agent is still working. */
    static View working(Context a, List<Sessions.Msg> steps, Sessions.Session ses, boolean open, Runnable toggle) {
        int tools = 0;
        int ranCount = 0;
        int liveCount = 0;
        int failCount = 0;
        long ms = 0;
        String lastLine = "";
        String activeLine = "";
        for (Sessions.Msg m : steps) {
            if (m.ranMs > 0) ms += m.ranMs;
            if (m.thought != null) {
                if (lastLine.isEmpty()) {
                    String th = m.thought.replace('\n', ' ').trim();
                    if (!th.isEmpty()) lastLine = th;
                }
            } else {
                tools++;
                if (m.work != null) {
                    boolean isLive = WorkUi.live(ses, m);
                    if (m.work.failed) failCount++;
                    else if (isLive) liveCount++;
                    else if (m.work.kind == Work.RUN) ranCount++;
                    String cmd = m.work.has("cmd") ? m.work.detail("cmd").replace('\n', ' ').trim() : "";
                    String ttl = m.work.title() == null ? "" : m.work.title().trim();
                    if (!cmd.isEmpty()) {
                        String line = (m.work.kind == Work.RUN ? (isLive ? "Running: " : "Ran: ") : "") + cmd;
                        if (isLive) activeLine = line;
                        else lastLine = line;
                    } else if (!ttl.isEmpty()) {
                        if (isLive) activeLine = ttl;
                        else lastLine = ttl;
                    }
                }
            }
        }
        if (!activeLine.isEmpty()) lastLine = activeLine;
        String took = ms > 0 ? time(a, Math.max(1000, ms)) : "";
        StringBuilder h = new StringBuilder();
        h.append(took.isEmpty() ? "Working" : "Working " + took);
        if (tools > 0) h.append(" · ").append(tools).append(tools == 1 ? " tool" : " tools");
        String head = h.toString();
        String preview = lastLine.length() > 88 ? lastLine.substring(0, 88) + "…" : lastLine;

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(a, 14));
        bg.setStroke(dp(a, 1), LINE);
        card.setBackground(bg);
        card.setPaddingRelative(dp(a, 12), dp(a, 10), dp(a, 10), dp(a, 10));

        View dot = new View(a);
        android.graphics.drawable.GradientDrawable dbg = new android.graphics.drawable.GradientDrawable();
        dbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dbg.setColor(0xFFF59E0B);
        dot.setBackground(dbg);
        card.addView(dot, new LinearLayout.LayoutParams(dp(a, 9), dp(a, 9)));

        LinearLayout mid = column(a);
        mid.setPaddingRelative(dp(a, 10), 0, dp(a, 8), 0);

        LinearLayout headRow = row(a);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView headTv = text(a, head, 13, TEXT);
        headTv.setTypeface(sans(a, 600));
        headTv.setSingleLine(true);
        headTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        headRow.addView(headTv, wrap());
        LinearLayout chips = statChips(a, ranCount, failCount);
        LinearLayout.LayoutParams chp = wrap();
        chp.setMarginStart(dp(a, 7));
        headRow.addView(chips, chp);
        mid.addView(headRow, full());

        if (!preview.isEmpty()) {
            TextView prevTv = text(a, preview, 12, MUTED);
            prevTv.setSingleLine(true);
            prevTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams pp = full();
            pp.topMargin = dp(a, 1);
            mid.addView(prevTv, pp);
        }
        card.addView(mid, weight1());

        ImageView arrow = icon(a, open ? R.drawable.ms_expand_more : R.drawable.ms_chevron_right, MUTED, 20);
        card.addView(arrow, new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)));

        card.setForeground(a.getDrawable(ripple(a, false)));
        card.setOnClickListener(v -> toggle.run());
        card.setContentDescription(head + ", " + a.getString(open ? R.string.work_hide_steps : R.string.work_every_step));
        return card;
    }

}
