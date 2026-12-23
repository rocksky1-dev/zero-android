package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * In-chat Mini File Manager & Project Folder Picker for Zero.
 * - Browse both Zero Workspace and Phone Storage folders (/storage/emulated/0)
 * - Create new folders and files right inside the picker
 * - Tap "Use this folder" to bind the active chat so OpenCode & ALL normal/API AIs
 *   read, edit, and build everything directly inside that folder!
 */
final class ZeroProjectsSheet {
    interface OnPicked {
        void onSelected(String displayName, String absPath);
    }

    private ZeroProjectsSheet() {
    }

    /** Saved custom phone project path for a chat (empty = default workspace / ses.folder). */
    static String activePath(Context c, Sessions.Session ses) {
        if (c == null || ses == null || ses.id == null) return "";
        return Prefs.zeroProjPath(c, ses.id);
    }

    static String activeLabel(Context c, Sessions.Session ses) {
        if (c == null || ses == null) return "Projects";
        String custom = activePath(c, ses);
        if (!custom.isEmpty()) {
            String n = new File(custom).getName();
            if (!n.isEmpty()) return n;
        }
        if (ses.folder != null && !ses.folder.isEmpty()) {
            String n = new File(ses.folder).getName();
            if (!n.isEmpty()) return n;
        }
        return "Projects";
    }

    static boolean hasProject(Context c, Sessions.Session ses) {
        if (c == null || ses == null) return false;
        return !activePath(c, ses).isEmpty() || (ses.folder != null && !ses.folder.isEmpty());
    }

    static void saveCustomPath(Context c, Sessions.Session ses, String path) {
        if (c == null || ses == null || ses.id == null) return;
        Prefs.setZeroProjPath(c, ses.id, path);
    }

    /**
     * Opens the "Select Workspace" dialog:
     * - "General (No Workspace)" card
     * - Available workspace folders (Zero workspace + active custom folder)
     * - "Use Git Repository…" button (shown when GitHub is signed in)
     * - "Browse or Open Other Folder…" primary button (opens full mini file manager)
     */
    static void show(Activity a, Sessions.Session ses, ChatHub hub, OnPicked onPicked) {
        if (a == null || ses == null || a.isFinishing()) return;
        final File wsRoot = new File(a.getFilesDir(), "linux/alpine/root/.buddy/work");
        if (!wsRoot.exists()) wsRoot.mkdirs();

        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.BG);
        bg.setCornerRadius(dp(a, 24));
        bg.setStroke(dp(a, 1), Ui.OUTLINE);
        root.setBackground(bg);

        // Header
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout hBadge = new FrameLayout(a);
        GradientDrawable hb = new GradientDrawable();
        hb.setColor(Ui.ACCENT_SOFT);
        hb.setCornerRadius(dp(a, 12));
        hBadge.setBackground(hb);
        ImageView hIcon = new ImageView(a);
        hIcon.setImageResource(R.drawable.ms_folder);
        hIcon.setImageTintList(ColorStateList.valueOf(Ui.ACCENT));
        hBadge.addView(hIcon, new FrameLayout.LayoutParams(dp(a, 22), dp(a, 22), Gravity.CENTER));
        head.addView(hBadge, new LinearLayout.LayoutParams(dp(a, 42), dp(a, 42)));

        LinearLayout hTitles = new LinearLayout(a);
        hTitles.setOrientation(LinearLayout.VERTICAL);
        hTitles.setPaddingRelative(dp(a, 12), 0, dp(a, 8), 0);
        TextView hTitle = new TextView(a);
        hTitle.setText("Select Workspace");
        hTitle.setTextSize(18);
        hTitle.setTypeface(Typeface.DEFAULT_BOLD);
        hTitle.setTextColor(Ui.TEXT);
        hTitles.addView(hTitle);
        TextView hCount = new TextView(a);
        hCount.setTextSize(12);
        hCount.setTextColor(Ui.MUTED);
        hTitles.addView(hCount);
        head.addView(hTitles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final LinearLayout listBox = new LinearLayout(a);
        listBox.setOrientation(LinearLayout.VERTICAL);

        ImageView refreshBtn = new ImageView(a);
        refreshBtn.setImageResource(R.drawable.ic_zero_refresh);
        refreshBtn.setImageTintList(ColorStateList.valueOf(Ui.MUTED));
        int rp = dp(a, 8);
        refreshBtn.setPadding(rp, rp, rp, rp);
        head.addView(refreshBtn, new LinearLayout.LayoutParams(dp(a, 38), dp(a, 38)));

        ImageView closeBtn = new ImageView(a);
        closeBtn.setImageResource(R.drawable.ms_close);
        closeBtn.setImageTintList(ColorStateList.valueOf(Ui.MUTED));
        closeBtn.setPadding(rp, rp, rp, rp);
        closeBtn.setOnClickListener(v -> d.dismiss());
        head.addView(closeBtn, new LinearLayout.LayoutParams(dp(a, 38), dp(a, 38)));

        root.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(a);
        sv.addView(listBox);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        svp.topMargin = dp(a, 14);
        svp.bottomMargin = dp(a, 14);
        root.addView(sv, svp);

        final Runnable populate = () -> {
            listBox.removeAllViews();
            String curCustom = activePath(a, ses);
            String curFolder = (ses.folder != null) ? ses.folder : "";
            boolean isGeneral = curCustom.isEmpty() && curFolder.isEmpty();

            // 1. General (No Workspace)
            listBox.addView(workspaceCard(a, "General (No Workspace)",
                    "Chat without attaching to a directory", true, isGeneral, () -> {
                        saveCustomPath(a, ses, "");
                        if (hub != null && ses.folder != null && !ses.folder.isEmpty()) {
                            hub.setFolder(ses, "");
                        }
                        if (onPicked != null) onPicked.onSelected("Projects", "");
                        d.dismiss();
                    }));

            // Gather workspace folders
            List<File> folders = new ArrayList<>();
            File[] wsKids = wsRoot.listFiles();
            if (wsKids != null) {
                for (File f : wsKids) {
                    if (f.isDirectory() && !f.getName().startsWith(".")) folders.add(f);
                }
            }
            Collections.sort(folders, Comparator.comparing(f -> f.getName().toLowerCase(Locale.ROOT)));

            // Include active custom phone folder if outside wsRoot
            if (!curCustom.isEmpty()) {
                File cf = new File(curCustom);
                boolean already = false;
                for (File f : folders) {
                    if (f.getAbsolutePath().equals(cf.getAbsolutePath())) {
                        already = true;
                        break;
                    }
                }
                if (!already && cf.exists() && cf.isDirectory()) {
                    folders.add(0, cf);
                }
            }

            hCount.setText(folders.size() + (folders.size() == 1 ? " available workspace" : " available workspaces"));

            for (File f : folders) {
                final String abs = f.getAbsolutePath();
                boolean active = abs.equals(curCustom)
                        || (curCustom.isEmpty() && !curFolder.isEmpty() && f.getName().equals(new File(curFolder).getName()));
                LinearLayout card = workspaceCard(a, f.getName(), abs, false, active, () -> {
                    saveCustomPath(a, ses, abs);
                    if (onPicked != null) onPicked.onSelected(f.getName(), abs);
                    Toast.makeText(a, "Project: " + f.getName(), Toast.LENGTH_SHORT).show();
                    d.dismiss();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(a, 10);
                listBox.addView(card, lp);
            }
        };

        populate.run();
        refreshBtn.setOnClickListener(v -> {
            if (Linux.installed(a)) GitHub.refresh(a);
            populate.run();
        });

        // If GitHub is connected, show "Use Git Repository…" button
        boolean ghConnected = GitHub.login != null && !GitHub.login.isEmpty();
        if (ghConnected) {
            LinearLayout ghBtn = new LinearLayout(a);
            ghBtn.setOrientation(LinearLayout.HORIZONTAL);
            ghBtn.setGravity(Gravity.CENTER);
            ghBtn.setPadding(dp(a, 16), dp(a, 13), dp(a, 16), dp(a, 13));
            GradientDrawable ghBg = new GradientDrawable();
            ghBg.setColor(Color.TRANSPARENT);
            ghBg.setCornerRadius(dp(a, 14));
            ghBg.setStroke(dp(a, 1), Ui.ACCENT);
            ghBtn.setBackground(ghBg);
            ImageView ghIc = new ImageView(a);
            ghIc.setImageResource(R.drawable.ic_zero_github);
            ghIc.setImageTintList(ColorStateList.valueOf(Ui.ACCENT_TEXT));
            ghBtn.addView(ghIc, new LinearLayout.LayoutParams(dp(a, 18), dp(a, 18)));
            TextView ghTx = new TextView(a);
            ghTx.setText("Use Git Repository…");
            ghTx.setTextSize(14);
            ghTx.setTypeface(Typeface.DEFAULT_BOLD);
            ghTx.setTextColor(Ui.ACCENT_TEXT);
            ghTx.setPaddingRelative(dp(a, 8), 0, 0, 0);
            ghBtn.addView(ghTx);
            ghBtn.setOnClickListener(v -> {
                d.dismiss();
                showGitRepos(a, ses, hub, onPicked);
            });
            LinearLayout.LayoutParams ghp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ghp.bottomMargin = dp(a, 10);
            root.addView(ghBtn, ghp);
        }

        // Primary button: Browse or Open Other Folder…
        LinearLayout browseBtn = new LinearLayout(a);
        browseBtn.setOrientation(LinearLayout.HORIZONTAL);
        browseBtn.setGravity(Gravity.CENTER);
        browseBtn.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 14));
        GradientDrawable brBg = new GradientDrawable();
        brBg.setColor(Ui.ACCENT);
        brBg.setCornerRadius(dp(a, 14));
        browseBtn.setBackground(brBg);
        ImageView brIc = new ImageView(a);
        brIc.setImageResource(R.drawable.ms_folder);
        brIc.setImageTintList(ColorStateList.valueOf(Ui.ON_ACCENT));
        browseBtn.addView(brIc, new LinearLayout.LayoutParams(dp(a, 18), dp(a, 18)));
        TextView brTx = new TextView(a);
        brTx.setText("Browse or Open Other Folder…");
        brTx.setTextSize(14);
        brTx.setTypeface(Typeface.DEFAULT_BOLD);
        brTx.setTextColor(Ui.ON_ACCENT);
        brTx.setPaddingRelative(dp(a, 8), 0, 0, 0);
        browseBtn.addView(brTx);
        browseBtn.setOnClickListener(v -> {
            d.dismiss();
            showBrowser(a, ses, hub, onPicked);
        });
        root.addView(browseBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        d.setContentView(root);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int w = (int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f);
            int h = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.72f);
            d.getWindow().setLayout(w, h);
        }
        d.show();
    }

    private static LinearLayout workspaceCard(Activity a, String name, String subtitle,
                                              boolean isGeneral, boolean active, Runnable onTap) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(a, 14), dp(a, 14), dp(a, 14), dp(a, 14));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(active ? Ui.ACCENT_SOFT : Ui.CARD);
        cbg.setCornerRadius(dp(a, 16));
        cbg.setStroke(dp(a, active ? 2 : 1), active ? Ui.ACCENT : Ui.OUTLINE);
        card.setBackground(cbg);

        FrameLayout icBox = new FrameLayout(a);
        GradientDrawable ibg = new GradientDrawable();
        ibg.setColor(active ? 0x33FFFFFF : Ui.CARD2);
        ibg.setCornerRadius(dp(a, 12));
        icBox.setBackground(ibg);
        ImageView ic = new ImageView(a);
        ic.setImageResource(isGeneral ? R.drawable.ic_zero_github : R.drawable.ms_folder);
        if (isGeneral) ic.setImageResource(R.drawable.ms_public);
        ic.setImageTintList(ColorStateList.valueOf(active ? Ui.ACCENT : Ui.MUTED));
        icBox.addView(ic, new FrameLayout.LayoutParams(dp(a, 20), dp(a, 20), Gravity.CENTER));
        card.addView(icBox, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)));

        LinearLayout mid = new LinearLayout(a);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPaddingRelative(dp(a, 12), 0, dp(a, 8), 0);

        LinearLayout titleRow = new LinearLayout(a);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView nm = new TextView(a);
        nm.setText(name);
        nm.setTextSize(15);
        nm.setTypeface(Typeface.DEFAULT_BOLD);
        nm.setTextColor(Ui.TEXT);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleRow.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (active) {
            TextView pill = new TextView(a);
            pill.setText("Active");
            pill.setTextSize(11);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            pill.setTextColor(Ui.ACCENT_TEXT);
            GradientDrawable pbg = new GradientDrawable();
            pbg.setColor(Ui.ACCENT_SOFT);
            pbg.setCornerRadius(dp(a, 8));
            pill.setBackground(pbg);
            pill.setPadding(dp(a, 8), dp(a, 2), dp(a, 8), dp(a, 2));
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pp.setMarginStart(dp(a, 6));
            titleRow.addView(pill, pp);
        }
        mid.addView(titleRow);

        TextView sub = new TextView(a);
        sub.setText(subtitle);
        sub.setTextSize(12);
        sub.setTextColor(Ui.MUTED);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(sub);

        card.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (active) {
            ImageView chk = new ImageView(a);
            chk.setImageResource(R.drawable.ic_zero_check_circle);
            chk.setImageTintList(ColorStateList.valueOf(Ui.ACCENT));
            card.addView(chk, new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22)));
        }

        card.setOnClickListener(v -> onTap.run());
        return card;
    }

    /**
     * Fetches the signed-in user's GitHub repositories via `gh repo list`, lets them search & tap one,
     * clones it into Zero's workspace (or pulls if already cloned), and binds it as the active project.
     */
    static void showGitRepos(Activity a, Sessions.Session ses, ChatHub hub, OnPicked onPicked) {
        if (a == null || ses == null || a.isFinishing()) return;
        final File wsRoot = new File(a.getFilesDir(), "linux/alpine/root/.buddy/work");
        if (!wsRoot.exists()) wsRoot.mkdirs();

        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.BG);
        bg.setCornerRadius(dp(a, 24));
        bg.setStroke(dp(a, 1), Ui.OUTLINE);
        root.setBackground(bg);

        // Header
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ghLogo = new ImageView(a);
        ghLogo.setImageResource(R.drawable.ic_zero_github);
        ghLogo.setImageTintList(ColorStateList.valueOf(Ui.TEXT));
        head.addView(ghLogo, new LinearLayout.LayoutParams(dp(a, 24), dp(a, 24)));
        TextView title = new TextView(a);
        title.setText("GitHub Repositories");
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Ui.TEXT);
        title.setPaddingRelative(dp(a, 10), 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView closeBtn = new ImageView(a);
        closeBtn.setImageResource(R.drawable.ms_close);
        closeBtn.setImageTintList(ColorStateList.valueOf(Ui.MUTED));
        int rp = dp(a, 6);
        closeBtn.setPadding(rp, rp, rp, rp);
        closeBtn.setOnClickListener(v -> d.dismiss());
        head.addView(closeBtn, new LinearLayout.LayoutParams(dp(a, 36), dp(a, 36)));
        root.addView(head);

        final EditText search = new EditText(a);
        search.setHint("Search repositories…");
        search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(Ui.CARD);
        sbg.setCornerRadius(dp(a, 12));
        sbg.setStroke(dp(a, 1), Ui.OUTLINE);
        search.setBackground(sbg);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(a, 12);
        root.addView(search, sp);

        final TextView statusTv = new TextView(a);
        statusTv.setText("Fetching your repositories…");
        statusTv.setTextSize(13);
        statusTv.setTextColor(Ui.MUTED);
        statusTv.setPadding(0, dp(a, 10), 0, dp(a, 6));
        root.addView(statusTv);

        final ProgressBar pb = new ProgressBar(a);
        LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(dp(a, 28), dp(a, 28));
        pbp.gravity = Gravity.CENTER_HORIZONTAL;
        pbp.topMargin = dp(a, 12);
        root.addView(pb, pbp);

        final LinearLayout listBox = new LinearLayout(a);
        listBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(a);
        sv.addView(listBox);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        svp.topMargin = dp(a, 6);
        root.addView(sv, svp);

        final List<JSONObject> allRepos = new ArrayList<>();
        final Runnable renderRepos = () -> {
            listBox.removeAllViews();
            String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
            int shown = 0;
            for (JSONObject r : allRepos) {
                String name = r.optString("name", "");
                String nwo = r.optString("nameWithOwner", name);
                String desc = r.optString("description", "");
                boolean priv = r.optBoolean("isPrivate", false);
                if (!q.isEmpty() && !nwo.toLowerCase(Locale.ROOT).contains(q)
                        && !desc.toLowerCase(Locale.ROOT).contains(q)) continue;
                shown++;

                LinearLayout card = new LinearLayout(a);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
                GradientDrawable cbg = new GradientDrawable();
                cbg.setColor(Ui.CARD);
                cbg.setCornerRadius(dp(a, 14));
                cbg.setStroke(dp(a, 1), Ui.OUTLINE);
                card.setBackground(cbg);

                LinearLayout topR = new LinearLayout(a);
                topR.setOrientation(LinearLayout.HORIZONTAL);
                topR.setGravity(Gravity.CENTER_VERTICAL);
                TextView nt = new TextView(a);
                nt.setText(nwo);
                nt.setTextSize(14);
                nt.setTypeface(Typeface.DEFAULT_BOLD);
                nt.setTextColor(Ui.TEXT);
                nt.setSingleLine(true);
                nt.setEllipsize(android.text.TextUtils.TruncateAt.END);
                topR.addView(nt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView vis = new TextView(a);
                vis.setText(priv ? "Private" : "Public");
                vis.setTextSize(10);
                vis.setTypeface(Typeface.DEFAULT_BOLD);
                vis.setTextColor(priv ? Ui.ACCENT_TEXT : Ui.OK);
                GradientDrawable vbg = new GradientDrawable();
                vbg.setColor(priv ? Ui.ACCENT_SOFT : 0x225CC08A);
                vbg.setCornerRadius(dp(a, 6));
                vis.setBackground(vbg);
                vis.setPadding(dp(a, 6), dp(a, 2), dp(a, 6), dp(a, 2));
                topR.addView(vis);
                card.addView(topR);

                if (!desc.isEmpty() && !"null".equals(desc)) {
                    TextView dt = new TextView(a);
                    dt.setText(desc);
                    dt.setTextSize(12);
                    dt.setTextColor(Ui.MUTED);
                    dt.setMaxLines(2);
                    dt.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    dt.setPadding(0, dp(a, 4), 0, 0);
                    card.addView(dt);
                }

                final String targetName = name;
                final String targetNwo = nwo;
                card.setOnClickListener(v -> {
                    statusTv.setText("Cloning " + targetNwo + "…");
                    pb.setVisibility(View.VISIBLE);
                    listBox.setEnabled(false);
                    new Thread(() -> {
                        String cmd = "mkdir -p /root/.buddy/work && cd /root/.buddy/work && "
                                + "if [ -d \"" + targetName + "/.git\" ]; then "
                                + "  cd \"" + targetName + "\" && git pull --ff-only 2>&1; "
                                + "else "
                                + "  gh repo clone \"" + targetNwo + "\" \"" + targetName + "\" 2>&1; "
                                + "fi";
                        String out = execSafe(a.getApplicationContext(), cmd, 300);
                        File target = new File(wsRoot, targetName);
                        a.runOnUiThread(() -> {
                            pb.setVisibility(View.GONE);
                            if (target.isDirectory()) {
                                String abs = target.getAbsolutePath();
                                saveCustomPath(a, ses, abs);
                                if (onPicked != null) onPicked.onSelected(targetName, abs);
                                Toast.makeText(a, "Repo ready: " + targetName, Toast.LENGTH_SHORT).show();
                                d.dismiss();
                            } else {
                                statusTv.setText("Clone failed — check connection");
                                Toast.makeText(a, "Clone failed: " + out.substring(0, Math.min(120, out.length())), Toast.LENGTH_LONG).show();
                            }
                        });
                    }, "gh-clone").start();
                });

                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cp.topMargin = dp(a, 8);
                listBox.addView(card, cp);
            }
            if (shown == 0 && !allRepos.isEmpty()) {
                statusTv.setText("No repositories match \"" + q + "\"");
            } else if (!allRepos.isEmpty()) {
                statusTv.setText(shown + " repositories · Tap one to clone & use");
            }
        };

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { renderRepos.run(); }
        });

        d.setContentView(root);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int w = (int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f);
            int h = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.78f);
            d.getWindow().setLayout(w, h);
        }
        d.show();

        // Fetch repos in background
        new Thread(() -> {
            String raw = Linux.exec(a.getApplicationContext(),
                    "gh repo list --limit 100 --json name,nameWithOwner,description,isPrivate,updatedAt 2>/dev/null", 60);
            int sIdx = raw.indexOf('[');
            int eIdx = raw.lastIndexOf(']');
            final List<JSONObject> parsed = new ArrayList<>();
            if (sIdx >= 0 && eIdx > sIdx) {
                try {
                    JSONArray arr = new JSONArray(raw.substring(sIdx, eIdx + 1));
                    for (int i = 0; i < arr.length(); i++) {
                        parsed.add(arr.getJSONObject(i));
                    }
                } catch (Exception ignored) {
                }
            }
            a.runOnUiThread(() -> {
                pb.setVisibility(View.GONE);
                allRepos.clear();
                allRepos.addAll(parsed);
                if (parsed.isEmpty()) {
                    statusTv.setText("No repositories found or gh not ready.");
                } else {
                    renderRepos.run();
                }
            });
        }, "gh-repos").start();
    }

    static void showBrowser(Activity a, Sessions.Session ses, ChatHub hub, OnPicked onPicked) {
        if (a == null || ses == null || a.isFinishing()) return;
        final File phoneRoot = Environment.getExternalStorageDirectory();
        final File wsRoot = new File(a.getFilesDir(), "linux/alpine/root/.buddy/work");
        if (!wsRoot.exists()) wsRoot.mkdirs();

        final String curCustom = activePath(a, ses);
        final File[] curDir = new File[]{
                !curCustom.isEmpty() && new File(curCustom).isDirectory() ? new File(curCustom)
                        : (phoneRoot != null && phoneRoot.exists() && phoneRoot.canRead() ? phoneRoot : wsRoot)
        };

        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(a, 16), dp(a, 16), dp(a, 16), dp(a, 16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#FAFCFF"));
        bg.setCornerRadius(dp(a, 24));
        root.setBackground(bg);

        // Header row: Back + Title + Close
        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        final TextView upBtn = new TextView(a);
        upBtn.setText("←");
        upBtn.setTextSize(20);
        upBtn.setTextColor(Color.parseColor("#0F172A"));
        upBtn.setPadding(dp(a, 6), dp(a, 4), dp(a, 12), dp(a, 4));
        hdr.addView(upBtn);

        TextView title = new TextView(a);
        title.setText("Projects & Folders");
        title.setTextSize(17);
        title.setTextColor(Color.parseColor("#0B1636"));
        title.setTypeface(Ui.sans(a, 700));
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeBtn = new TextView(a);
        closeBtn.setText("✕");
        closeBtn.setTextSize(17);
        closeBtn.setTextColor(Color.parseColor("#64748B"));
        closeBtn.setPadding(dp(a, 10), dp(a, 4), dp(a, 6), dp(a, 4));
        closeBtn.setOnClickListener(v -> d.dismiss());
        hdr.addView(closeBtn);
        root.addView(hdr);

        // Current path line
        final TextView pathView = new TextView(a);
        pathView.setTextSize(11.5f);
        pathView.setTextColor(Color.parseColor("#475569"));
        pathView.setSingleLine(true);
        pathView.setPadding(dp(a, 4), dp(a, 4), dp(a, 4), dp(a, 8));
        root.addView(pathView);

        // Quick root + Create actions row
        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.bottomMargin = dp(a, 10);

        final Runnable[] renderRef = new Runnable[1];

        actions.addView(chip(a, "Phone", v -> {
            if (phoneRoot != null && phoneRoot.exists()) {
                curDir[0] = phoneRoot;
                renderRef[0].run();
            }
        }));
        actions.addView(chip(a, "Workspace", v -> {
            curDir[0] = wsRoot;
            renderRef[0].run();
        }));
        actions.addView(chip(a, "+ Folder", v -> promptCreate(a, "New folder name", name -> {
            File f = new File(curDir[0], name);
            if (f.mkdirs() || f.isDirectory()) {
                Toast.makeText(a, "Created folder: " + name, Toast.LENGTH_SHORT).show();
                renderRef[0].run();
            } else {
                Toast.makeText(a, "Could not create folder here", Toast.LENGTH_SHORT).show();
            }
        })));
        actions.addView(chip(a, "+ File", v -> promptCreate(a, "New file name (e.g. index.html)", name -> {
            try {
                File f = new File(curDir[0], name);
                if (f.createNewFile() || f.exists()) {
                    Toast.makeText(a, "Created file: " + name, Toast.LENGTH_SHORT).show();
                    renderRef[0].run();
                }
            } catch (Throwable e) {
                Toast.makeText(a, "Could not create file: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        })));
        root.addView(actions, actLp);

        // Scrollable file & folder list
        ScrollView scroll = new ScrollView(a);
        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        int maxH = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.44f);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        // Bottom buttons: Default (Reset) + Use this folder
        LinearLayout bottom = new LinearLayout(a);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams botLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        botLp.topMargin = dp(a, 12);

        TextView resetBtn = new TextView(a);
        resetBtn.setText("Default");
        resetBtn.setTextSize(14);
        resetBtn.setTextColor(Color.parseColor("#475569"));
        resetBtn.setTypeface(Ui.sans(a, 600));
        resetBtn.setGravity(Gravity.CENTER);
        resetBtn.setPadding(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 12));
        GradientDrawable rBg = new GradientDrawable();
        rBg.setColor(Color.parseColor("#E2E8F0"));
        rBg.setCornerRadius(dp(a, 99));
        resetBtn.setBackground(rBg);
        resetBtn.setOnClickListener(v -> {
            saveCustomPath(a, ses, "");
            if (hub != null) hub.setFolder(ses, "");
            Toast.makeText(a, "Switched back to Default workspace", Toast.LENGTH_SHORT).show();
            d.dismiss();
            if (onPicked != null) onPicked.onSelected("Projects", "");
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMarginEnd(dp(a, 10));
        bottom.addView(resetBtn, rlp);

        TextView useBtn = new TextView(a);
        useBtn.setText("✓  Use this folder");
        useBtn.setTextSize(14.5f);
        useBtn.setTextColor(Color.WHITE);
        useBtn.setTypeface(Ui.sans(a, 700));
        useBtn.setGravity(Gravity.CENTER);
        useBtn.setPadding(dp(a, 18), dp(a, 12), dp(a, 18), dp(a, 12));
        GradientDrawable uBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#2563EB"), Color.parseColor("#7C3AED")});
        uBg.setCornerRadius(dp(a, 99));
        useBtn.setBackground(uBg);
        useBtn.setOnClickListener(v -> {
            File chosen = curDir[0];
            String abs = chosen.getAbsolutePath();
            String wsAbs = wsRoot.getAbsolutePath();
            if (abs.startsWith(wsAbs)) {
                String rel = abs.length() > wsAbs.length() ? abs.substring(wsAbs.length() + 1) : "";
                saveCustomPath(a, ses, "");
                if (hub != null) hub.setFolder(ses, rel);
            } else {
                saveCustomPath(a, ses, abs);
                // Best-effort symlink inside Zero Linux workspace so all agents can also see it natively
                try {
                    File linkDir = new File(wsRoot, chosen.getName().replaceAll("[^a-zA-Z0-9._-]", "_"));
                    if (!linkDir.exists()) {
                        android.system.Os.symlink(abs, linkDir.getAbsolutePath());
                    }
                    if (hub != null) hub.setFolder(ses, linkDir.getName());
                } catch (Throwable ignored) {}
            }
            Toast.makeText(a, "Project folder: " + chosen.getName(), Toast.LENGTH_SHORT).show();
            d.dismiss();
            if (onPicked != null) onPicked.onSelected(chosen.getName(), abs);
        });
        bottom.addView(useBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bottom, botLp);

        upBtn.setOnClickListener(v -> {
            File parent = curDir[0].getParentFile();
            if (parent != null && parent.canRead()) {
                curDir[0] = parent;
                renderRef[0].run();
            }
        });

        renderRef[0] = () -> {
            pathView.setText(curDir[0].getAbsolutePath());
            list.removeAllViews();
            File[] raw = curDir[0].listFiles();
            List<File> items = new ArrayList<>();
            if (raw != null) items.addAll(Arrays.asList(raw));
            Collections.sort(items, (f1, f2) -> {
                if (f1.isDirectory() != f2.isDirectory()) return f1.isDirectory() ? -1 : 1;
                return f1.getName().toLowerCase(Locale.ROOT).compareTo(f2.getName().toLowerCase(Locale.ROOT));
            });

            if (items.isEmpty()) {
                TextView empty = new TextView(a);
                empty.setText("Empty folder (tap + Folder or + File to create one)");
                empty.setTextSize(13);
                empty.setTextColor(Color.parseColor("#64748B"));
                empty.setPadding(dp(a, 12), dp(a, 24), dp(a, 12), dp(a, 24));
                empty.setGravity(Gravity.CENTER);
                list.addView(empty);
                return;
            }

            for (final File f : items) {
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
                GradientDrawable rbg = new GradientDrawable();
                rbg.setColor(Color.WHITE);
                rbg.setCornerRadius(dp(a, 12));
                rbg.setStroke(dp(a, 1), Color.parseColor("#E2E8F0"));
                row.setBackground(rbg);

                ImageView ic = new ImageView(a);
                ic.setImageResource(f.isDirectory() ? R.drawable.ms_folder : R.drawable.ms_description);
                ic.setColorFilter(f.isDirectory() ? Color.parseColor("#2563EB") : Color.parseColor("#64748B"));
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22));
                icLp.setMarginEnd(dp(a, 12));
                row.addView(ic, icLp);

                LinearLayout tx = new LinearLayout(a);
                tx.setOrientation(LinearLayout.VERTICAL);
                TextView nm = new TextView(a);
                nm.setText(f.getName());
                nm.setTextSize(13.5f);
                nm.setTextColor(Color.parseColor("#0F172A"));
                nm.setTypeface(Ui.sans(a, f.isDirectory() ? 600 : 400));
                nm.setSingleLine(true);
                tx.addView(nm);
                if (!f.isDirectory()) {
                    TextView sz = new TextView(a);
                    sz.setText(ZeroLocalModels.formatBytes(f.length()));
                    sz.setTextSize(11);
                    sz.setTextColor(Color.parseColor("#64748B"));
                    tx.addView(sz);
                }
                row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (f.isDirectory()) {
                    TextView arrow = new TextView(a);
                    arrow.setText("›");
                    arrow.setTextSize(18);
                    arrow.setTextColor(Color.parseColor("#94A3B8"));
                    row.addView(arrow);
                    row.setOnClickListener(v -> {
                        curDir[0] = f;
                        renderRef[0].run();
                    });
                }

                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = dp(a, 6);
                list.addView(row, rowLp);
            }
        };

        renderRef[0].run();
        d.setContentView(root);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int w = Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.94f);
            d.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setGravity(Gravity.CENTER);
        }
        d.show();
    }

    private static TextView chip(Activity a, String label, View.OnClickListener onClick) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(12);
        t.setTextColor(Color.parseColor("#1E3A8A"));
        t.setTypeface(Ui.sans(a, 600));
        t.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor("#EFF6FF"));
        g.setCornerRadius(dp(a, 99));
        g.setStroke(dp(a, 1), Color.parseColor("#BFDBFE"));
        t.setBackground(g);
        t.setOnClickListener(onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(a, 6));
        t.setLayoutParams(lp);
        return t;
    }

    private static void promptCreate(Activity a, String hint, java.util.function.Consumer<String> onName) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(a, 18));
        box.setBackground(bg);

        final EditText et = new EditText(a);
        et.setHint(hint);
        et.setSingleLine(true);
        et.setTextSize(14);
        et.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        box.addView(et);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        TextView cancel = new TextView(a);
        cancel.setText("Cancel");
        cancel.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));
        cancel.setTextColor(Color.parseColor("#64748B"));
        cancel.setOnClickListener(v -> d.dismiss());
        row.addView(cancel);

        TextView ok = new TextView(a);
        ok.setText("Create");
        ok.setTypeface(Ui.sans(a, 700));
        ok.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
        ok.setTextColor(Color.parseColor("#2563EB"));
        ok.setOnClickListener(v -> {
            String n = et.getText().toString().trim();
            if (!n.isEmpty()) {
                d.dismiss();
                onName.accept(n);
            }
        });
        row.addView(ok);
        box.addView(row);

        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            d.getWindow().setLayout(Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.86f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    private static String execSafe(Context c, String cmd, int timeoutSec) {
        try {
            return Linux.exec(c, cmd, timeoutSec);
        } catch (Throwable e) {
            return "Error: " + e.getMessage();
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
