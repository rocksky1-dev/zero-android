package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static app.buddy.assistant.Ui.*;

/**
 * Clean frosted Skills bottom-sheet picker opened from Attach (+) -> Skills.
 * Repo URLs are intentionally left blank until the user supplies their GitHub links.
 */
final class ZeroSkillPicker {

    interface OnSkillSelected {
        void onSelected(SkillItem item);
    }

    static final class SkillItem {
        final String id;
        final String title;
        final String subtitle;
        final int iconRes;
        final int bgLight;
        final int bgDark;
        final int fgColor;
        /** GitHub repo URL / raw SKILL.md URL — populated when user supplies links. */
        final String repoUrl;

        SkillItem(String id, String title, String subtitle, int iconRes,
                  int bgLight, int bgDark, int fgColor, String repoUrl) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.iconRes = iconRes;
            this.bgLight = bgLight;
            this.bgDark = bgDark;
            this.fgColor = fgColor;
            this.repoUrl = repoUrl == null ? "" : repoUrl;
        }

        File localDir(Activity a) {
            return new File(new File(Linux.root(a), "opt/zero-skills"), id);
        }

        boolean isInstalled(Activity a) {
            File d = localDir(a);
            return new File(d, "SKILL.md").isFile() || (d.isDirectory() && d.list() != null && d.list().length > 0);
        }
    }

    // Add GitHub repo URLs here when provided by the user.
    static final List<SkillItem> CATALOG = new ArrayList<>();
    static {
        CATALOG.add(new SkillItem(
                "motion-graphics",
                "Motion Graphics",
                "Create stunning animations and motion graphics",
                R.drawable.ms_auto_awesome,
                0xFFEDE9FE, 0x337C5CFC, 0xFF6D28D9,
                ""
        ));
        CATALOG.add(new SkillItem(
                "ultimate-coder",
                "Ultimate Coder",
                "Write, run and improve your code skills",
                R.drawable.ms_terminal,
                0xFFE0F2FE, 0x330284C7, 0xFF0284C7,
                ""
        ));
        CATALOG.add(new SkillItem(
                "blender-3d",
                "Blender (3D)",
                "Learn 3D modeling and animation with Blender",
                R.drawable.bd_cube,
                0xFFFFEDD5, 0x33F97316, 0xFFEA580C,
                ""
        ));
    }

    private ZeroSkillPicker() {
    }

    static void show(Activity a, OnSkillSelected cb) {
        LinearLayout root = column(a);
        final Dialog[] sheet = new Dialog[1];

        // Header: star tile + "Skills" / subtitle + circular close button
        LinearLayout header = row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(0, 0, 0, dp(a, 14));

        FrameLayout starTile = new FrameLayout(a);
        GradientDrawable starBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                DARK ? new int[]{0x447C5CFC, 0x3338BDF8} : new int[]{0xFFF3E8FF, 0xFFE0F2FE});
        starBg.setCornerRadius(dp(a, 16));
        starTile.setBackground(starBg);
        starTile.addView(icon(a, R.drawable.ms_auto_awesome, 0xFF7C3AED, 26),
                new FrameLayout.LayoutParams(dp(a, 26), dp(a, 26), Gravity.CENTER));
        header.addView(starTile, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));

        LinearLayout hText = column(a);
        hText.setPaddingRelative(dp(a, 12), 0, dp(a, 8), 0);
        TextView hTitle = title(a, "Skills", 20);
        hText.addView(hTitle);
        hText.addView(text(a, "Explore powerful tools and skills", 13, MUTED));
        header.addView(hText, weight1());

        ImageButton close = new ImageButton(a);
        close.setImageResource(R.drawable.ms_close);
        close.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        close.setPadding(dp(a, 9), dp(a, 9), dp(a, 9), dp(a, 9));
        GradientDrawable cBg = new GradientDrawable();
        cBg.setShape(GradientDrawable.OVAL);
        cBg.setColor(DARK ? 0x22FFFFFF : 0xFFEFF4FF);
        close.setBackground(cBg);
        close.setColorFilter(TEXT);
        close.setOnClickListener(v -> {
            if (sheet[0] != null) sheet[0].dismiss();
        });
        header.addView(close, new LinearLayout.LayoutParams(dp(a, 38), dp(a, 38)));
        root.addView(header, full());

        // Search bar
        LinearLayout searchWrap = row(a);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPaddingRelative(dp(a, 12), dp(a, 6), dp(a, 12), dp(a, 6));
        searchWrap.setBackground(rounded(a, DARK ? 0x22FFFFFF : 0xFFF1F5FF, 18));
        searchWrap.addView(icon(a, R.drawable.ms_search, MUTED, 20),
                new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)));
        EditText search = new EditText(a);
        search.setHint("Search skills...");
        search.setHintTextColor(MUTED);
        search.setTextColor(TEXT);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setPaddingRelative(dp(a, 8), dp(a, 4), dp(a, 4), dp(a, 4));
        searchWrap.addView(search, weight1());
        LinearLayout.LayoutParams swp = full();
        swp.bottomMargin = dp(a, 14);
        root.addView(searchWrap, swp);

        // Cards list container
        LinearLayout list = column(a);
        root.addView(list, full());

        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            list.removeAllViews();
            String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
            int shown = 0;
            for (SkillItem item : CATALOG) {
                if (!q.isEmpty()
                        && !item.title.toLowerCase(Locale.ROOT).contains(q)
                        && !item.subtitle.toLowerCase(Locale.ROOT).contains(q)) {
                    continue;
                }
                shown++;
                list.addView(buildCard(a, item, sheet, cb), cardParams(a));
            }
            if (shown == 0) {
                TextView empty = text(a, "No matching skills found.", 13, MUTED);
                empty.setPaddingRelative(dp(a, 4), dp(a, 12), dp(a, 4), dp(a, 12));
                list.addView(empty, full());
            }
        };

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { render[0].run(); }
        });
        render[0].run();

        sheet[0] = bottomSheet(a, root);
        sheet[0].show();
    }

    private static LinearLayout.LayoutParams cardParams(Activity a) {
        LinearLayout.LayoutParams p = full();
        p.bottomMargin = dp(a, 10);
        return p;
    }

    private static View buildCard(Activity a, SkillItem item, Dialog[] sheet, OnSkillSelected cb) {
        LinearLayout card = row(a);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPaddingRelative(dp(a, 12), dp(a, 12), dp(a, 12), dp(a, 12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(a, 20));
        bg.setColor(DARK ? 0x20FFFFFF : 0xFFF7FAFF);
        bg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x33FFFFFF : 0xFFE2E8F0);
        card.setBackground(bg);

        FrameLayout tile = new FrameLayout(a);
        tile.setBackground(rounded(a, DARK ? item.bgDark : item.bgLight, 16));
        tile.addView(icon(a, item.iconRes, item.fgColor, 26),
                new FrameLayout.LayoutParams(dp(a, 26), dp(a, 26), Gravity.CENTER));
        card.addView(tile, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));

        LinearLayout info = column(a);
        info.setPaddingRelative(dp(a, 12), 0, dp(a, 10), 0);
        TextView t = text(a, item.title, 15, TEXT);
        t.setTypeface(sans(a, 700));
        info.addView(t);
        info.addView(text(a, item.subtitle, 12, MUTED));
        card.addView(info, weight1());

        ImageButton add = new ImageButton(a);
        add.setImageResource(R.drawable.ms_add);
        add.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        add.setPadding(dp(a, 9), dp(a, 9), dp(a, 9), dp(a, 9));
        GradientDrawable aBg = new GradientDrawable();
        aBg.setShape(GradientDrawable.OVAL);
        aBg.setColor(DARK ? 0x2860A5FA : 0xFFEBF3FF);
        aBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x4460A5FA : 0xFFDCEAFE);
        add.setBackground(aBg);
        add.setColorFilter(DARK ? 0xFF93C5FD : 0xFF1D4ED8);
        View.OnClickListener pick = v -> {
            if (item.repoUrl.isEmpty()) {
                Toast.makeText(a, item.title + " pill attached (GitHub link pending)", Toast.LENGTH_SHORT).show();
            }
            if (cb != null) cb.onSelected(item);
            if (sheet[0] != null) sheet[0].dismiss();
        };
        add.setOnClickListener(pick);
        card.setOnClickListener(pick);
        card.addView(add, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)));
        return card;
    }

    /** Formats the strict skill instruction prepended to a user prompt when a skill pill is active. */
    static String wrapPrompt(SkillItem item, String userText) {
        if (item == null) return userText;
        String path = "/opt/zero-skills/" + item.id + "/SKILL.md";
        return "[ACTIVE SKILL: " + item.title + "]\n"
                + "Strictly follow the \"" + item.title + "\" skill (" + item.subtitle + "). "
                + "If " + path + " exists in Linux, read and follow it carefully before producing the result.\n\n"
                + userText;
    }
}
