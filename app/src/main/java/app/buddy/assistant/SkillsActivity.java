package app.buddy.assistant;

import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import static app.buddy.assistant.Ui.*;

/**
 * Settings → Skills: the skills Claude Code, Codex and OpenCode share (see Skills). Import one (.zip, .skill or
 * SKILL.md, as Claude and ChatGPT export them), write one, look at one, or delete it.
 */
public class SkillsActivity extends Screen {
    private static final int PICK = 41;
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column(this);
        root.setBackgroundColor(BG);
        LinearLayout top = row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPaddingRelative(dp(this, 4), dp(this, 4), dp(this, 16), dp(this, 4));
        ImageButton back = iconButton(this, R.drawable.ms_arrow_back, getString(R.string.perms_back));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView t = title(this, getString(R.string.skills_title), 18);
        t.setPaddingRelative(dp(this, 6), 0, 0, 0);
        top.addView(t, weight1());
        ImageButton rBtn = iconButton(this, R.drawable.ic_zero_refresh, "Refresh");
        rBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)));
        rBtn.setOnClickListener(v -> render());
        top.addView(rBtn);
        root.addView(top, full());
        ScrollView sv = new ScrollView(this);
        body = column(this);
        body.setPaddingRelative(dp(this, 20), dp(this, 4), dp(this, 20), dp(this, 32));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(BG);
        frame.setFitsSystemWindows(true);
        frame.addView(root);
        setContentView(protect(frame)); // skills are instructions for the agents: only the user changes them
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    /** Real sync with Chat's ZeroSkillPicker: shows every installed Zero repo-backed skill right in Settings. */
    private void addZeroSkillsSyncSection() {
        List<ZeroSkillPicker.SkillItem> installed = new ArrayList<>();
        for (ZeroSkillPicker.SkillItem item : ZeroSkillPicker.CATALOG) {
            if (item.isInstalled(this)) installed.add(item);
        }
        LinearLayout card = column(this);
        card.setPaddingRelative(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12));
        card.setBackground(ZeroGlass.cardGroup(this));
        LinearLayout hdr = row(this);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = title(this, "Zero Chat Skills", 15);
        hdr.addView(h, weight1());
        TextView badge = text(this, installed.size() + " synced", 11, installed.isEmpty() ? MUTED : OK);
        badge.setTypeface(sans(this, 700));
        badge.setPaddingRelative(dp(this, 8), dp(this, 3), dp(this, 8), dp(this, 3));
        badge.setBackground(rounded(this, installed.isEmpty() ? CARD2 : 0x2210B981, 10));
        hdr.addView(badge);
        card.addView(hdr, full());

        if (installed.isEmpty()) {
            TextView none = text(this, "Skills installed from Chat (+) will automatically sync here.", 12, MUTED);
            none.setPaddingRelative(0, dp(this, 6), 0, dp(this, 8));
            card.addView(none, full());
        } else {
            for (ZeroSkillPicker.SkillItem item : installed) {
                LinearLayout sr = row(this);
                sr.setGravity(Gravity.CENTER_VERTICAL);
                sr.setPaddingRelative(0, dp(this, 8), 0, dp(this, 4));
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setImageResource(item.iconRes);
                sr.addView(iv, new LinearLayout.LayoutParams(dp(this, 26), dp(this, 26)));
                LinearLayout info = column(this);
                info.setPaddingRelative(dp(this, 10), 0, dp(this, 8), 0);
                info.addView(title(this, item.title, 14));
                info.addView(text(this, item.installedRepoCount(this) + "/" + item.repos.length + " repos • Synced from Chat", 11, MUTED));
                sr.addView(info, weight1());
                TextView ok = text(this, "✓ Installed", 11, OK);
                ok.setTypeface(sans(this, 700));
                sr.addView(ok);
                card.addView(sr, full());
            }
        }
        Button manage = button(this, "Browse Chat Skills →", false);
        manage.setOnClickListener(v -> ZeroSkillPicker.show(this, null));
        LinearLayout.LayoutParams mp = full();
        mp.topMargin = dp(this, 8);
        card.addView(manage, mp);

        LinearLayout.LayoutParams cp = full();
        cp.bottomMargin = dp(this, 14);
        body.addView(card, cp);
    }

    private void render() {
        body.removeAllViews();
        addZeroSkillsSyncSection();
        addGithubSkillsCard();
        body.addView(text(this, getString(R.string.skills_intro), 13, MUTED), full());
        if (!Linux.installed(this)) {
            body.addView(text(this, getString(R.string.skills_need_linux), 15, TEXT), gap(18));
            return;
        }
        List<Skills.Skill> all = Skills.all(this);
        if (all.isEmpty()) body.addView(text(this, getString(R.string.skills_none), 15, TEXT), gap(18));
        for (int i = 0; i < all.size(); i++) body.addView(skillRow(all.get(i)), gap(i == 0 ? 14 : 4));
        LinearLayout btns = row(this);
        Button imp = button(this, getString(R.string.skills_import), all.isEmpty());
        imp.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK));
        Button write = button(this, getString(R.string.skills_write), false);
        write.setOnClickListener(v -> writeSheet());
        btns.addView(imp, new LinearLayout.LayoutParams(0, dp(this, 48), 1));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, dp(this, 48), 1);
        wp.setMarginStart(dp(this, 8));
        btns.addView(write, wp);
        body.addView(btns, gap(14));
        body.addView(text(this, getString(R.string.skills_how), 13, MUTED), gap(12));
    }

    private LinearLayout skillRow(Skills.Skill s) {
        LinearLayout r = row(this);
        r.setPaddingRelative(dp(this, 14), dp(this, 12), dp(this, 10), dp(this, 12));
        r.setBackground(outlined(this, CARD, 16, OUTLINE, 1));
        LinearLayout t = column(this);
        t.addView(single(monoText(this, "/" + s.name, 14, TEXT)));
        if (!s.description.isEmpty()) {
            TextView d = text(this, s.description, 12, MUTED);
            d.setMaxLines(3);
            d.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.addView(d);
        }
        r.addView(t, weight1());
        r.addView(icon(this, R.drawable.ms_chevron_right, MUTED, 22));
        r.setOnClickListener(v -> showSkill(s));
        return r;
    }

    /** Its instructions, and Delete. */
    private void showSkill(Skills.Skill s) {
        LinearLayout c = column(this);
        c.addView(single(monoText(this, "/" + s.name, 18, TEXT)));
        if (!s.description.isEmpty()) c.addView(text(this, s.description, 13, MUTED), gap(4));
        String bodyText = Skills.frontMatter(Skills.read(new java.io.File(s.dir, "SKILL.md")))[2];
        if (bodyText.length() > 4000) bodyText = bodyText.substring(0, 4000) + "…";
        TextView b = monoText(this, bodyText, 12, TEXT);
        b.setBackground(rounded(this, BG, 12));
        b.setPaddingRelative(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
        b.setTextIsSelectable(true);
        c.addView(b, gap(12));
        Button del = button(this, getString(R.string.skills_delete), false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48));
        lp.topMargin = dp(this, 14);
        if (s.name.equals(Skills.OWN)) c.addView(text(this, getString(R.string.skills_buddys), 13, MUTED), gap(12));
        else c.addView(del, lp);
        Dialog d = bottomSheet(this, protect(c));
        del.setOnClickListener(v -> confirmSheet(this, getString(R.string.skills_delete_title, s.name),
                getString(R.string.skills_delete_text), getString(R.string.skills_delete), true, () -> {
                    Skills.delete(s);
                    d.dismiss();
                    render();
                }));
        d.show();
    }

    /** A new skill: its name, when to use it, and the instructions. */
    private void writeSheet() {
        LinearLayout c = column(this);
        c.addView(title(this, getString(R.string.skills_write), 18));
        c.addView(text(this, getString(R.string.skills_write_info), 13, MUTED), gap(4));
        EditText name = field(getString(R.string.skills_name_hint), true);
        EditText desc = field(getString(R.string.skills_desc_hint), false);
        EditText instr = field(getString(R.string.skills_instructions_hint), false);
        instr.setMinLines(6);
        instr.setGravity(Gravity.TOP | Gravity.START);
        c.addView(name, gap(12));
        c.addView(desc, gap(8));
        c.addView(instr, gap(8));
        Button save = button(this, getString(R.string.api_keys_save), true);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 52));
        sp.topMargin = dp(this, 14);
        c.addView(save, sp);
        Dialog d = bottomSheet(this, protect(c));
        save.setOnClickListener(v -> {
            if (instr.getText().toString().trim().isEmpty() || desc.getText().toString().trim().isEmpty()) {
                Toast.makeText(this, R.string.skills_need_all, Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                String n = Skills.create(this, name.getText().toString(), desc.getText().toString(), instr.getText().toString());
                Toast.makeText(this, getString(R.string.skills_added, n), Toast.LENGTH_LONG).show();
                d.dismiss();
                render();
            } catch (Exception e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        d.show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        new Thread(() -> {
            String msg;
            try {
                msg = getString(R.string.skills_added, Skills.importUri(this, uri));
            } catch (Exception e) {
                msg = e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> {
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                render();
            });
        }, "skill-import").start();
    }

    private EditText field(String hint, boolean single) {
        EditText et = new EditText(this);
        Ui.caret(et);
        et.setHint(hint);
        et.setHintTextColor(MUTED);
        et.setTextColor(TEXT);
        et.setTextSize(14);
        et.setSingleLine(single);
        if (!single) et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setPaddingRelative(dp(this, 12), dp(this, 12), dp(this, 12), dp(this, 12));
        et.setBackground(outlined(this, BG, 12, OUTLINE, 1));
        return et;
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams p = full();
        p.topMargin = dp(this, top);
        return p;
    }

    /** Card to discover and install SKILL.md files directly from any GitHub repo or folder link. */
    private void addGithubSkillsCard() {
        LinearLayout card = column(this);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(CARD);
        cbg.setCornerRadius(dp(this, 18));
        cbg.setStroke(dp(this, 1), OUTLINE);
        card.setBackground(cbg);
        card.setPaddingRelative(dp(this, 16), dp(this, 14), dp(this, 16), dp(this, 14));

        LinearLayout hdr = row(this);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(icon(this, R.drawable.ic_zero_github, TEXT, 20),
                new LinearLayout.LayoutParams(dp(this, 20), dp(this, 20)));
        TextView ht = title(this, "Add skills from GitHub", 16);
        ht.setPaddingRelative(dp(this, 8), 0, 0, 0);
        hdr.addView(ht, weight1());
        card.addView(hdr, full());

        TextView desc = text(this, "Paste owner/repo or a GitHub folder link. Every folder with SKILL.md appears below so you can add it instantly.", 12, MUTED);
        LinearLayout.LayoutParams dp1 = full();
        dp1.topMargin = dp(this, 6);
        card.addView(desc, dp1);

        LinearLayout inpRow = row(this);
        inpRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText input = new EditText(this);
        input.setHint("owner/repo or github.com link");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setTextSize(14);
        input.setSingleLine(true);
        input.setPaddingRelative(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
        GradientDrawable ibg = new GradientDrawable();
        ibg.setColor(CARD2);
        ibg.setCornerRadius(dp(this, 12));
        ibg.setStroke(dp(this, 1), OUTLINE);
        input.setBackground(ibg);
        inpRow.addView(input, new LinearLayout.LayoutParams(0, dp(this, 44), 1f));

        final TextView findBtn = text(this, "Find", 14, ON_ACCENT);
        findBtn.setTypeface(Typeface.DEFAULT_BOLD);
        findBtn.setGravity(Gravity.CENTER);
        GradientDrawable fbg = new GradientDrawable();
        fbg.setColor(ACCENT);
        fbg.setCornerRadius(dp(this, 12));
        findBtn.setBackground(fbg);
        LinearLayout.LayoutParams fbp = new LinearLayout.LayoutParams(dp(this, 68), dp(this, 44));
        fbp.setMarginStart(dp(this, 8));
        inpRow.addView(findBtn, fbp);

        LinearLayout.LayoutParams irp = full();
        irp.topMargin = dp(this, 10);
        card.addView(inpRow, irp);

        final TextView statusTv = text(this, "", 12, MUTED);
        statusTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams sp = full();
        sp.topMargin = dp(this, 8);
        card.addView(statusTv, sp);

        final ProgressBar pb = new ProgressBar(this);
        pb.setVisibility(View.GONE);
        LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(dp(this, 24), dp(this, 24));
        pbp.gravity = Gravity.CENTER_HORIZONTAL;
        pbp.topMargin = dp(this, 8);
        card.addView(pb, pbp);

        final LinearLayout resultsBox = column(this);
        LinearLayout.LayoutParams rbp = full();
        rbp.topMargin = dp(this, 8);
        card.addView(resultsBox, rbp);

        findBtn.setOnClickListener(v -> {
            String raw = input.getText() == null ? "" : input.getText().toString().trim();
            if (raw.isEmpty()) {
                Toast.makeText(this, "Paste a GitHub repo or link first", Toast.LENGTH_SHORT).show();
                return;
            }
            findBtn.setEnabled(false);
            findBtn.setAlpha(0.6f);
            pb.setVisibility(View.VISIBLE);
            statusTv.setVisibility(View.VISIBLE);
            statusTv.setText("Scanning repository for SKILL.md files…");
            resultsBox.removeAllViews();

            new Thread(() -> {
                try {
                    String[] parsed = parseGhSkillUrl(raw);
                    if (parsed == null) throw new IllegalArgumentException("Use owner/repo or https://github.com/owner/repo");
                    String owner = parsed[0], repo = parsed[1], branch = parsed[2], subPath = parsed[3];

                    // Resolve default branch if not specified
                    if (branch.isEmpty()) {
                        String meta = httpGet("https://api.github.com/repos/" + owner + "/" + repo);
                        JSONObject mo = new JSONObject(meta);
                        branch = mo.optString("default_branch", "main");
                    }
                    final String useBranch = branch;
                    String treeJson = httpGet("https://api.github.com/repos/" + owner + "/" + repo
                            + "/git/trees/" + useBranch + "?recursive=1");
                    JSONArray tree = new JSONObject(treeJson).optJSONArray("tree");
                    final List<String> skillPaths = new ArrayList<>();
                    if (tree != null) {
                        for (int i = 0; i < tree.length(); i++) {
                            JSONObject node = tree.getJSONObject(i);
                            String p = node.optString("path", "");
                            if (!"blob".equals(node.optString("type"))) continue;
                            if (!subPath.isEmpty() && !p.startsWith(subPath)) continue;
                            if (p.equalsIgnoreCase("SKILL.md") || p.toLowerCase(Locale.ROOT).endsWith("/skill.md")) {
                                skillPaths.add(p);
                            }
                        }
                    }

                    runOnUiThread(() -> {
                        pb.setVisibility(View.GONE);
                        findBtn.setEnabled(true);
                        findBtn.setAlpha(1f);
                        if (skillPaths.isEmpty()) {
                            statusTv.setText("No SKILL.md files found in " + owner + "/" + repo);
                            return;
                        }
                        statusTv.setText("Found " + skillPaths.size() + " skill(s) in " + owner + "/" + repo + " (" + useBranch + ")");
                        int maxShow = Math.min(40, skillPaths.size());
                        for (int i = 0; i < maxShow; i++) {
                            final String sPath = skillPaths.get(i);
                            final String sName = skillNameFromPath(sPath, repo);
                            LinearLayout sRow = row(this);
                            sRow.setGravity(Gravity.CENTER_VERTICAL);
                            sRow.setPaddingRelative(dp(this, 10), dp(this, 8), dp(this, 10), dp(this, 8));
                            GradientDrawable sbg = new GradientDrawable();
                            sbg.setColor(CARD2);
                            sbg.setCornerRadius(dp(this, 10));
                            sRow.setBackground(sbg);

                            LinearLayout st = column(this);
                            st.addView(title(this, sName, 14));
                            TextView pt = text(this, sPath, 11, MUTED);
                            pt.setSingleLine(true);
                            pt.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                            st.addView(pt);
                            sRow.addView(st, weight1());

                            final TextView addBtn = text(this, "Add", 12, ACCENT_TEXT);
                            addBtn.setTypeface(Typeface.DEFAULT_BOLD);
                            addBtn.setPaddingRelative(dp(this, 12), dp(this, 6), dp(this, 12), dp(this, 6));
                            GradientDrawable abg = new GradientDrawable();
                            abg.setColor(ACCENT_SOFT);
                            abg.setCornerRadius(dp(this, 8));
                            addBtn.setBackground(abg);
                            addBtn.setOnClickListener(av -> {
                                addBtn.setText("…");
                                addBtn.setEnabled(false);
                                installSkillFromGh(owner, repo, useBranch, sPath, sName, addBtn);
                            });
                            sRow.addView(addBtn, wrap());

                            LinearLayout.LayoutParams srp = full();
                            srp.topMargin = dp(this, 6);
                            resultsBox.addView(sRow, srp);
                        }
                        if (skillPaths.size() > maxShow) {
                            resultsBox.addView(text(this, "+ " + (skillPaths.size() - maxShow) + " more (paste a subfolder link to narrow down)", 11, MUTED));
                        }
                    });
                } catch (Throwable e) {
                    runOnUiThread(() -> {
                        pb.setVisibility(View.GONE);
                        findBtn.setEnabled(true);
                        findBtn.setAlpha(1f);
                        statusTv.setText("Error: " + e.getMessage());
                    });
                }
            }, "gh-skills-find").start();
        });

        LinearLayout.LayoutParams cardLp = full();
        cardLp.topMargin = dp(this, 8);
        cardLp.bottomMargin = dp(this, 12);
        body.addView(card, cardLp);
    }

    private void installSkillFromGh(String owner, String repo, String branch, String sPath, String sName, TextView addBtn) {
        new Thread(() -> {
            try {
                String rawUrl = "https://raw.githubusercontent.com/" + owner + "/" + repo + "/" + branch + "/" + sPath;
                String md = httpGet(rawUrl);
                String safeName = sName.replaceAll("[^a-zA-Z0-9._-]", "-").toLowerCase(Locale.ROOT);
                if (safeName.isEmpty()) safeName = "skill";
                File linuxRoot = Linux.root(this);
                File d1 = new File(linuxRoot, "root/.agents/skills/" + safeName);
                File d2 = new File(linuxRoot, "root/.config/opencode/skills/" + safeName);
                d1.mkdirs();
                d2.mkdirs();
                byte[] bytes = md.getBytes(StandardCharsets.UTF_8);
                try (FileOutputStream f1 = new FileOutputStream(new File(d1, "SKILL.md"))) {
                    f1.write(bytes);
                }
                try (FileOutputStream f2 = new FileOutputStream(new File(d2, "SKILL.md"))) {
                    f2.write(bytes);
                }
                final String doneName = safeName;
                runOnUiThread(() -> {
                    addBtn.setText("Added ✓");
                    addBtn.setTextColor(OK);
                    ZeroSkillsBridge.invalidate();
                    Toast.makeText(this, "Added skill: " + doneName, Toast.LENGTH_SHORT).show();
                    render();
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    addBtn.setText("Retry");
                    addBtn.setEnabled(true);
                    Toast.makeText(this, "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }, "gh-skill-add").start();
    }

    private static String skillNameFromPath(String path, String fallback) {
        int slash = path.lastIndexOf('/');
        if (slash <= 0) return fallback;
        String parent = path.substring(0, slash);
        int ps = parent.lastIndexOf('/');
        return ps >= 0 ? parent.substring(ps + 1) : parent;
    }

    private static String[] parseGhSkillUrl(String raw) {
        String s = raw.trim().replaceAll("/+$", "");
        if (s.startsWith("https://github.com/")) s = s.substring("https://github.com/".length());
        else if (s.startsWith("http://github.com/")) s = s.substring("http://github.com/".length());
        else if (s.startsWith("github.com/")) s = s.substring("github.com/".length());
        if (s.endsWith(".git")) s = s.substring(0, s.length() - 4);
        String[] parts = s.split("/");
        if (parts.length < 2) return null;
        String owner = parts[0].trim();
        String repo = parts[1].trim();
        if (owner.isEmpty() || repo.isEmpty()) return null;
        String branch = "";
        String subPath = "";
        if (parts.length >= 4 && ("tree".equals(parts[2]) || "blob".equals(parts[2]))) {
            branch = parts[3];
            if (parts.length > 4) {
                StringBuilder sb = new StringBuilder();
                for (int i = 4; i < parts.length; i++) {
                    if (i > 4) sb.append('/');
                    sb.append(parts[i]);
                }
                subPath = sb.toString();
            }
        }
        return new String[]{owner, repo, branch, subPath};
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", "Zero-Android/1.0");
        conn.setRequestProperty("Accept", "application/vnd.github+json,*/*");
        int code = conn.getResponseCode();
        if (code >= 400) {
            conn.disconnect();
            throw new IllegalStateException("HTTP " + code);
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

}
