package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static app.buddy.assistant.Ui.*;

/**
 * Clean frosted Skills bottom-sheet picker opened from Attach (+) -> Skills.
 * For repo-backed skills (Motion Graphics & Ultimate Coder): tapping '+' checks
 * /opt/zero-skills/<id>/ and, if missing, shows a live progress bar while saving SKILL.md
 * and cloning its GitHub repos straight through Zero's Linux terminal so the AI never has
 * to waste turns installing them.
 */
final class ZeroSkillPicker {

    interface OnSkillSelected {
        void onSelected(SkillItem item);
    }

    static final class RepoSpec {
        final String folder;
        final String url;

        RepoSpec(String folder, String url) {
            this.folder = folder;
            this.url = url;
        }
    }

    static final class SkillItem {
        final String id;
        final String title;
        final String subtitle;
        final int iconRes;
        final int bgLight;
        final int bgDark;
        final int fgColor;
        final String assetSkillFile;
        final RepoSpec[] repos;

        SkillItem(String id, String title, String subtitle, int iconRes,
                  int bgLight, int bgDark, int fgColor, String assetSkillFile, RepoSpec[] repos) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.iconRes = iconRes;
            this.bgLight = bgLight;
            this.bgDark = bgDark;
            this.fgColor = fgColor;
            this.assetSkillFile = assetSkillFile == null ? "" : assetSkillFile;
            this.repos = repos == null ? new RepoSpec[0] : repos;
        }

        File localDir(Context c) {
            return new File(new File(Linux.root(c), "opt/zero-skills"), id);
        }

        boolean isInstalled(Context c) {
            File d = localDir(c);
            if (!new File(d, "SKILL.md").isFile()) return false;
            if (repos.length == 0) return true;
            int have = 0;
            for (RepoSpec r : repos) {
                if (hasRepoAnywhere(c, this, r)) have++;
            }
            return have == repos.length;
        }

        int installedRepoCount(Context c) {
            int have = 0;
            for (RepoSpec r : repos) {
                if (hasRepoAnywhere(c, this, r)) have++;
            }
            return have;
        }
    }

    private static final String CLI_ANYTHING_URL = "https://github.com/HKUDS/CLI-Anything.git";

    private static final RepoSpec[] MOTION_GRAPHICS_REPOS = new RepoSpec[]{
            new RepoSpec("hyperframes", "https://github.com/heygen-com/hyperframes.git"),
            new RepoSpec("motion-design-skill", "https://github.com/lottiefiles/motion-design-skill.git"),
            new RepoSpec("lemo-opuscar", "https://github.com/lemomo-ai/lemo-opuscar.git"),
            new RepoSpec("pixelfx", "https://github.com/patch-gg/pixelfx.git"),
            new RepoSpec("earshot", "https://github.com/Leonxlnx/earshot.git"),
            new RepoSpec("CLI-Anything", CLI_ANYTHING_URL),
    };

    private static final RepoSpec[] ULTIMATE_CODER_REPOS = new RepoSpec[]{
            new RepoSpec("android-skills", "https://github.com/android/skills.git"),
            new RepoSpec("ui-ux-pro-max-skill", "https://github.com/nextlevelbuilder/ui-ux-pro-max-skill.git"),
            new RepoSpec("awesome-gamedev-agent-skills", "https://github.com/gamedev-skills/awesome-gamedev-agent-skills.git"),
            new RepoSpec("CLI-Anything", CLI_ANYTHING_URL),
    };

    private static final RepoSpec[] BLENDER_3D_REPOS = new RepoSpec[]{
            new RepoSpec("CLI-Anything", CLI_ANYTHING_URL),
    };

    private static final RepoSpec[] IMAGE_CREATOR_REPOS = new RepoSpec[]{
            new RepoSpec("logo-design-skill", "https://github.com/kaankiziltug/logo-design-skill.git"),
            new RepoSpec("CLI-Anything", CLI_ANYTHING_URL),
    };

    private static final RepoSpec[] DOCUMENTATION_REPOS = new RepoSpec[]{
            new RepoSpec("CLI-Anything", CLI_ANYTHING_URL),
    };

    static final List<SkillItem> CATALOG = new ArrayList<>();
    static {
        CATALOG.add(new SkillItem(
                "image-creator",
                "Image Creator",
                "Logo Design, GIMP, Inkscape & Mermaid",
                R.drawable.ic_skill_image,
                0xFFFCE7F3, 0x33EC4899, 0x00000000,
                "linux/image-creator-SKILL.md",
                IMAGE_CREATOR_REPOS
        ));
        CATALOG.add(new SkillItem(
                "documentation",
                "Documentation",
                "LibreOffice, Draw.io & Mermaid (CLI-Anything)",
                R.drawable.ic_skill_docs,
                0xFFD1FAE5, 0x3310B981, 0x00000000,
                "linux/documentation-SKILL.md",
                DOCUMENTATION_REPOS
        ));
        CATALOG.add(new SkillItem(
                "motion-graphics",
                "Motion Graphics",
                "HyperFrames, LottieFiles, Opuscar, PixelFX, Earshot, Audacity & Shotcut",
                R.drawable.ic_skill_motion,
                0xFFEDE9FE, 0x337C5CFC, 0x00000000,
                "linux/motion-graphics-SKILL.md",
                MOTION_GRAPHICS_REPOS
        ));
        CATALOG.add(new SkillItem(
                "ultimate-coder",
                "Ultimate Coder",
                "Android, UI/UX Pro Max, GameDev & Godot",
                R.drawable.ic_skill_coder,
                0xFFE0F2FE, 0x330284C7, 0x00000000,
                "linux/ultimate-coder-SKILL.md",
                ULTIMATE_CODER_REPOS
        ));
        CATALOG.add(new SkillItem(
                "blender-3d",
                "Blender (3D)",
                "CLI-Anything Blender harness + 1:1 live preview",
                R.drawable.ic_skill_blender,
                0xFFFFEDD5, 0x33F97316, 0x00000000,
                "linux/blender-3d-SKILL.md",
                BLENDER_3D_REPOS
        ));
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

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
        ImageView bookIv = new ImageView(a);
        bookIv.setImageResource(R.drawable.ic_skills_book);
        bookIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        starTile.addView(bookIv, new FrameLayout.LayoutParams(dp(a, 28), dp(a, 28), Gravity.CENTER));
        header.addView(starTile, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));

        LinearLayout hText = column(a);
        hText.setPaddingRelative(dp(a, 12), 0, dp(a, 8), 0);
        hText.addView(title(a, "Skills", 20));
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

        // Live download / setup progress card (hidden until downloading)
        LinearLayout progCard = column(a);
        progCard.setVisibility(View.GONE);
        progCard.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        progCard.setBackground(rounded(a, DARK ? 0x337C5CFC : 0xFFEDE9FE, 16));
        TextView progTitle = text(a, "Fetching skill assets…", 13, DARK ? 0xFFE9D5FF : 0xFF4C1D95);
        progTitle.setTypeface(sans(a, 700));
        progCard.addView(progTitle, full());
        ProgressBar progBar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        progBar.setMax(100);
        progBar.setProgress(0);
        LinearLayout.LayoutParams pbp = full();
        pbp.topMargin = dp(a, 6);
        pbp.bottomMargin = dp(a, 4);
        progCard.addView(progBar, pbp);
        TextView progSub = text(a, "", 11, DARK ? 0xFFCBD5E1 : 0xFF5B21B6);
        progCard.addView(progSub, full());
        LinearLayout.LayoutParams pcp = full();
        pcp.bottomMargin = dp(a, 12);
        root.addView(progCard, pcp);

        // Search bar
        LinearLayout searchWrap = row(a);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPaddingRelative(dp(a, 12), dp(a, 6), dp(a, 12), dp(a, 6));
        searchWrap.setBackground(rounded(a, DARK ? 0x22FFFFFF : 0xFFF1F5FF, 18));
        searchWrap.addView(icon(a, R.drawable.ms_public, MUTED, 20),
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

        final boolean[] busy = {false};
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
                list.addView(buildCard(a, item, sheet, cb, progCard, progTitle, progBar, progSub, busy, render[0]), cardParams(a));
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

    private static View buildCard(Activity a, SkillItem item, Dialog[] sheet, OnSkillSelected cb,
                                  LinearLayout progCard, TextView progTitle, ProgressBar progBar,
                                  TextView progSub, boolean[] busy, Runnable refresh) {
        boolean ready = item.repos.length > 0 && item.isInstalled(a);
        int haveRepos = item.installedRepoCount(a);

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
        if (item.fgColor == 0) {
            ImageView iv = new ImageView(a);
            iv.setImageResource(item.iconRes);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(iv, new FrameLayout.LayoutParams(dp(a, 30), dp(a, 30), Gravity.CENTER));
        } else {
            tile.addView(icon(a, item.iconRes, item.fgColor, 26),
                    new FrameLayout.LayoutParams(dp(a, 26), dp(a, 26), Gravity.CENTER));
        }
        card.addView(tile, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));

        LinearLayout info = column(a);
        info.setPaddingRelative(dp(a, 12), 0, dp(a, 10), 0);
        TextView t = text(a, item.title, 15, TEXT);
        t.setTypeface(sans(a, 700));
        info.addView(t);
        String sub = item.subtitle;
        if (item.repos.length > 0) {
            sub = ready ? ("Ready ✓ · " + item.repos.length + "/" + item.repos.length + " repos cached")
                    : (haveRepos > 0 ? (haveRepos + "/" + item.repos.length + " repos fetched · Tap + to finish")
                    : item.subtitle);
        }
        info.addView(text(a, sub, 12, ready ? OK : MUTED));
        card.addView(info, weight1());

        ImageButton add = new ImageButton(a);
        add.setImageResource(ready ? R.drawable.ms_check : R.drawable.ms_add);
        add.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        add.setPadding(dp(a, 9), dp(a, 9), dp(a, 9), dp(a, 9));
        GradientDrawable aBg = new GradientDrawable();
        aBg.setShape(GradientDrawable.OVAL);
        if (ready) {
            aBg.setColor(DARK ? 0x3310B981 : 0xFFDCFCE7);
            aBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x6610B981 : 0xFFBBF7D0);
            add.setColorFilter(OK);
        } else {
            aBg.setColor(DARK ? 0x2860A5FA : 0xFFEBF3FF);
            aBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x4460A5FA : 0xFFDCEAFE);
            add.setColorFilter(DARK ? 0xFF93C5FD : 0xFF1D4ED8);
        }
        add.setBackground(aBg);

        View.OnClickListener pick = v -> {
            if (busy[0]) return;
            if (item.repos.length == 0) {
                Toast.makeText(a, item.title + " pill attached (GitHub link pending)", Toast.LENGTH_SHORT).show();
                if (cb != null) cb.onSelected(item);
                if (sheet[0] != null) sheet[0].dismiss();
                return;
            }
            if (item.isInstalled(a)) {
                if (cb != null) cb.onSelected(item);
                if (sheet[0] != null) sheet[0].dismiss();
                return;
            }
            if (!Linux.installed(a)) {
                Toast.makeText(a, "Install Linux tools first in Settings, then tap + again.", Toast.LENGTH_LONG).show();
                return;
            }
            busy[0] = true;
            progCard.setVisibility(View.VISIBLE);
            progBar.setProgress(4);
            progTitle.setText("Setting up " + item.title + "…");
            progSub.setText("Saving SKILL.md and checking terminal tools…");
            final Context app = a.getApplicationContext();

            new Thread(() -> installSkillRepos(app, item, (pct, heading, detail) -> MAIN.post(() -> {
                progBar.setProgress(Math.max(0, Math.min(100, pct)));
                progTitle.setText(heading);
                progSub.setText(detail);
            }), (okCount, total, lastErr) -> MAIN.post(() -> {
                busy[0] = false;
                if (okCount == total) {
                    Toast.makeText(a, item.title + " ready (" + okCount + "/" + total + " repos) ✓", Toast.LENGTH_SHORT).show();
                    if (cb != null) cb.onSelected(item);
                    if (sheet[0] != null) sheet[0].dismiss();
                } else {
                    progTitle.setText("Fetched " + okCount + "/" + total + " repos");
                    progSub.setText(lastErr.isEmpty() ? "Tap + to retry remaining repos." : lastErr);
                    refresh.run();
                    Toast.makeText(a, "Fetched " + okCount + "/" + total + " repos — tap + to retry", Toast.LENGTH_LONG).show();
                }
            })), "zero-skill-fetch").start();
        };
        add.setOnClickListener(pick);
        card.setOnClickListener(pick);
        card.addView(add, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)));
        return card;
    }

    private interface ProgCb {
        void onProgress(int pct, String heading, String detail);
    }

    private interface DoneCb {
        void onDone(int okCount, int total, String lastErr);
    }

    private static void installSkillRepos(Context app, SkillItem item, ProgCb prog, DoneCb done) {
        int total = item.repos.length;
        int okCount = 0;
        String lastErr = "";
        try {
            File baseDir = item.localDir(app);
            File reposDir = new File(baseDir, "repos");
            if (!reposDir.exists()) reposDir.mkdirs();

            // 1. Copy bundled SKILL.md into /opt/zero-skills/<id>/SKILL.md
            if (!item.assetSkillFile.isEmpty()) {
                File dst = new File(baseDir, "SKILL.md");
                try (InputStream is = app.getAssets().open(item.assetSkillFile);
                     FileOutputStream os = new FileOutputStream(dst)) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = is.read(buf)) != -1) os.write(buf, 0, n);
                }
            }

            // 2. Ensure git & ca-certificates exist inside Alpine
            prog.onProgress(8, "Preparing Linux terminal…", "Checking git & certificates…");
            execSafe(app, "(command -v git >/dev/null || apk add --no-cache -q git ca-certificates >/dev/null 2>&1)", 120);

            // 3. Shallow-clone each repository into /opt/zero-skills/<id>/repos/<folder>
            for (int i = 0; i < total; i++) {
                RepoSpec repo = item.repos[i];
                File target = new File(reposDir, repo.folder);
                int startPct = 12 + (i * 85) / total;
                if (isNonEmptyDir(target)) {
                    okCount++;
                    prog.onProgress(startPct + (80 / total),
                            "Fetching " + (i + 1) + "/" + total + " · " + repo.folder,
                            "Already cached ✓");
                    continue;
                }
                String linuxTarget = "/opt/zero-skills/" + item.id + "/repos/" + repo.folder;
                String sharedOwner = findExistingRepoOwner(app, item.id, repo);
                if (sharedOwner != null) {
                    // Reuse any repo already downloaded by another skill via relative symlink (0 extra storage, 0 re-download)
                    String relTarget = "../../" + sharedOwner + "/repos/" + repo.folder;
                    prog.onProgress(startPct,
                            "Linking " + (i + 1) + "/" + total + " · " + repo.folder,
                            "Reusing from " + sharedOwner + " (0 extra storage)…");
                    execSafe(app, "rm -rf '" + linuxTarget + "' && ln -sfn '" + relTarget + "' '" + linuxTarget + "' 2>&1", 30);
                    okCount++;
                    prog.onProgress(startPct + (80 / total),
                            "Linked " + (i + 1) + "/" + total + " · " + repo.folder,
                            "Reused from " + sharedOwner + " ✓");
                    continue;
                }
                prog.onProgress(startPct,
                        "Downloading " + (i + 1) + "/" + total + " · " + repo.folder,
                        repo.url);
                String cmd = "rm -rf '" + linuxTarget + "' && git clone --depth 1 --single-branch '"
                        + repo.url + "' '" + linuxTarget + "' 2>&1";
                String out = execSafe(app, cmd, 180);
                if (isNonEmptyDir(target)) {
                    okCount++;
                    prog.onProgress(startPct + (80 / total),
                            "Added " + (i + 1) + "/" + total + " · " + repo.folder,
                            "Saved to " + linuxTarget + " ✓");
                } else {
                    lastErr = repo.folder + ": " + trimOneLine(out);
                }
            }
            if ("blender-3d".equals(item.id) && okCount == total) {
                prog.onProgress(94, "Preparing Blender preview & CLI…", "Creating /tmp/zero-blender-preview/ & checking blender…");
                execSafe(app, "mkdir -p /tmp/zero-blender-preview && (command -v blender >/dev/null || apk add --no-cache -q blender >/dev/null 2>&1 || true)", 180);
            }
            if (okCount == total) {
                prog.onProgress(100, item.title + " ready! ✓", "All " + total + " repos fetched & linked.");
            }
        } catch (Throwable e) {
            lastErr = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        done.onDone(okCount, total, lastErr);
    }

    private static boolean isNonEmptyDir(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        String[] list = dir.list();
        return list != null && list.length > 0;
    }

    private static String findExistingRepoOwner(Context app, String excludeId, RepoSpec repo) {
        File skillsRoot = new File(Linux.root(app), "opt/zero-skills");
        File[] siblings = skillsRoot.listFiles();
        if (siblings == null) return null;
        String fallback = null;
        for (File sib : siblings) {
            if (!sib.isDirectory() || sib.getName().equals(excludeId)) continue;
            File cand = new File(new File(sib, "repos"), repo.folder);
            if (!isNonEmptyDir(cand)) continue;
            try {
                if (cand.getAbsolutePath().equals(cand.getCanonicalPath())) {
                    return sib.getName(); // prefer real directory over chained symlink
                }
            } catch (Throwable ignored) {}
            if (fallback == null) fallback = sib.getName();
        }
        return fallback;
    }

    private static boolean hasRepoAnywhere(Context app, SkillItem item, RepoSpec repo) {
        File local = new File(new File(item.localDir(app), "repos"), repo.folder);
        return isNonEmptyDir(local) || findExistingRepoOwner(app, item.id, repo) != null;
    }

    private static String execSafe(Context app, String shCmd, int timeoutSec) {
        try {
            ProcessBuilder pb = Linux.builder(app, "/bin/sh", "-c", shCmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            Thread drain = new Thread(() -> {
                try (InputStream is = p.getInputStream()) {
                    byte[] b = new byte[2048];
                    int n;
                    while ((n = is.read(b)) != -1) {
                        if (bo.size() < 4096) bo.write(b, 0, n);
                    }
                } catch (Throwable ignored) {}
            }, "zero-skill-drain");
            drain.setDaemon(true);
            drain.start();
            boolean fin = p.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!fin) {
                try { p.destroyForcibly(); } catch (Throwable ignored) {}
                return "timeout after " + timeoutSec + "s";
            }
            try { drain.join(1500); } catch (InterruptedException ignored) {}
            return bo.toString(StandardCharsets.UTF_8.name()).trim();
        } catch (Throwable e) {
            return e.getMessage() == null ? e.toString() : e.getMessage();
        }
    }

    private static String trimOneLine(String s) {
        if (s == null) return "";
        String one = s.replaceAll("\\s+", " ").trim();
        return one.length() > 90 ? one.substring(0, 89) + "…" : one;
    }

    /** Formats the crisp 1-line repo routing guide prepended to a user prompt when a skill pill is active. */
    static String wrapPrompt(SkillItem item, String userText) {
        if (item == null) return userText;
        String base = "/opt/zero-skills/" + item.id;
        String path = base + "/SKILL.md";
        if ("image-creator".equals(item.id)) {
            return "[ACTIVE SKILL: Image Creator]\n"
                    + "Read " + path + " first. Cached in " + base + "/repos/ (do NOT re-clone):\n"
                    + "- logo-design-skill: SVG brand logos/app icons (1,400+ refs + 16px/mono/squint test sheets).\n"
                    + "- CLI-Anything/gimp: photo edits, retouch, thumbnails, posters & BG removal.\n"
                    + "- CLI-Anything/inkscape: crisp vector art, stickers, badges & SVG->PNG export.\n"
                    + "- CLI-Anything/mermaid: flowcharts, architecture, sequence & ER diagrams.\n"
                    + "Auto-pick the best tool, verify exported dimensions, and report exact saved file paths. If a repo is shared, reuse /opt/zero-skills/*/repos/<name> — NEVER re-clone.\n\n"
                    + userText;
        }
        if ("documentation".equals(item.id)) {
            return "[ACTIVE SKILL: Documentation]\n"
                    + "Read " + path + " first. Cached in " + base + "/repos/CLI-Anything (do NOT re-clone):\n"
                    + "- libreoffice: Writer (.docx/.pdf), Calc (.xlsx) & Impress (.pptx) decks.\n"
                    + "- drawio: editable architecture, UML, network & wireframe diagrams.\n"
                    + "- mermaid: fast flowcharts, ERDs, sequence & Gantt charts.\n"
                    + "Export mobile-friendly PDF/PNG previews alongside editable sources and report exact paths. If CLI-Anything is shared, reuse /opt/zero-skills/*/repos/CLI-Anything — NEVER re-clone.\n\n"
                    + userText;
        }
        if ("motion-graphics".equals(item.id)) {
            return "[ACTIVE SKILL: Motion Graphics Studio]\n"
                    + "Read " + path + " first. Cached in " + base + "/repos/ (do NOT re-clone):\n"
                    + "- hyperframes: HTML/CSS/GSAP->MP4 engine (~450 registry blocks: titles, transitions, charts, 3D & camera moves).\n"
                    + "- motion-design-skill: LottieFiles easing, overshoot & choreography.\n"
                    + "- lemo-opuscar: 99 code film styles (Canvas/WebGL direction & style guides).\n"
                    + "- pixelfx: 244 code VFX assets (fire, explosions, water, ice, magic, moves, 61 character-acted powers + glow/hitstop).\n"
                    + "- earshot: 922 procedural SFX & seamless looping background ambience (plain-English audio synthesis).\n"
                    + "- CLI-Anything/audacity: voice cleanup, noise removal & gentle EQ.\n"
                    + "- CLI-Anything/shotcut: multi-clip video cuts, transitions & final timeline export.\n"
                    + "QUALITY BAR: Detailed 3D/visual scenes (real pixelfx assets for power/action), clean untouched natural voiceover, "
                    + "CONTINUOUS smooth low-volume mood-matched background ambience (-22 to -18 dB under voice, low-pass soft, 1.5-2s fade-in/out so it never irritates ears), "
                    + "plus subtle synced earshot SFX. Render Android-safe H.264 (yuv420p, +faststart, AAC 48kHz). Reuse any shared /opt/zero-skills/*/repos/<name> — NEVER re-clone.\n\n"
                    + userText;
        }
        if ("ultimate-coder".equals(item.id)) {
            return "[ACTIVE SKILL: Ultimate Coder]\n"
                    + "Read " + path + " first. Cached in " + base + "/repos/ (do NOT re-clone):\n"
                    + "- android-skills: Kotlin/Java, Compose, Material 3, Gradle & Play-ready APKs.\n"
                    + "- ui-ux-pro-max-skill: design systems, palettes, typography, 34 landing patterns & UI anti-pattern checks.\n"
                    + "- awesome-gamedev-agent-skills: 82 game dev skills across 12 engines + router & Game Loop.\n"
                    + "- CLI-Anything/godot: Godot project.godot, .tscn scenes, GDScript & headless checks.\n"
                    + "For Android apps, ALWAYS design and set a custom launcher logo (adaptive XML + PNG fallbacks, never default template icon). Reuse any shared /opt/zero-skills/*/repos/<name> — NEVER re-clone.\n\n"
                    + userText;
        }
        if ("blender-3d".equals(item.id)) {
            return "[ACTIVE SKILL: Blender (3D) · CLI-Anything]\n"
                    + "Read " + path + " first. Cached in " + base + "/repos/CLI-Anything (do NOT re-clone).\n"
                    + "- CLI-Anything/blender: detailed multi-part 3D modeling, PBR materials, 3-point lighting, animation & GLB export.\n"
                    + "For 3D videos, add smooth camera easing + continuous low-volume ambient sound (-22 to -18 dB, 1.5-2s fades) + subtle SFX.\n"
                    + "LIVE PREVIEW: At every stage, write /tmp/zero-blender-preview/status.txt, copy previous hero.png to prev_hero.png, "
                    + "atomically write 1:1 (768x768) hero.png (via hero_tmp.png), and export live /tmp/zero-blender-preview/model.glb (via model_tmp.glb).\n\n"
                    + userText;
        }
        return "[ACTIVE SKILL: " + item.title + "]\n"
                + "Strictly follow " + path + " (" + item.subtitle + ") before producing the result.\n\n"
                + userText;
    }
}
