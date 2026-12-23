package app.buddy.assistant;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import static app.buddy.assistant.Ui.*;

/**
 * Settings → GitHub: pre-fetched GitHub CLI (gh) browser device sign-in with 8-digit code,
 * rich account details, and full HTTPS git credential setup for all AI agents.
 */
public class GitHubActivity extends Screen {
    private LinearLayout body;
    private String opened;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column(this);
        root.setBackgroundColor(BG);

        LinearLayout top = row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPaddingRelative(dp(this, 4), dp(this, 8), dp(this, 8), dp(this, 8));
        ImageButton back = iconButton(this, R.drawable.ms_arrow_back, getString(R.string.perms_back));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)));
        back.setOnClickListener(v -> finish());
        top.addView(back);

        LinearLayout titles = column(this);
        titles.setPaddingRelative(dp(this, 6), 0, dp(this, 6), 0);
        titles.addView(title(this, "GitHub", 19));
        TextView sub = text(this, "Sign in with GitHub CLI for all repositories & AI tools", 12, MUTED);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(sub);
        top.addView(titles, weight1());

        ImageButton refreshBtn = iconButton(this, R.drawable.ic_zero_refresh, "Refresh");
        refreshBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)));
        refreshBtn.setOnClickListener(v -> {
            GitHub.login = null;
            GitHub.refresh(this);
            render();
        });
        top.addView(refreshBtn);

        root.addView(top, full());
        View div = new View(this);
        div.setBackgroundColor(LINE);
        root.addView(div, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 1)));

        ScrollView sv = new ScrollView(this);
        body = column(this);
        body.setPaddingRelative(dp(this, 16), dp(this, 14), dp(this, 16), dp(this, 36));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(BG);
        frame.setFitsSystemWindows(true);
        frame.addView(root);
        setContentView(protect(frame)); // only the user signs in or out

        // Kick off instant background fetch/check so there is zero delay
        if (Linux.installed(this)) GitHub.prefetch(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        GitHub.setListener(this::render);
        if (GitHub.step == GitHub.Step.IDLE && Linux.installed(this)) {
            GitHub.refresh(this);
        }
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        GitHub.setListener(null);
    }

    private LinearLayout card() {
        LinearLayout c = column(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(this, 18));
        bg.setStroke(dp(this, 1), OUTLINE);
        c.setBackground(bg);
        c.setPaddingRelative(dp(this, 16), dp(this, 16), dp(this, 16), dp(this, 16));
        return c;
    }

    private void render() {
        body.removeAllViews();

        if (!Linux.installed(this)) {
            LinearLayout need = card();
            need.addView(title(this, "Linux tools required", 16));
            need.addView(text(this, getString(R.string.skills_need_linux), 14, MUTED), gap(8));
            body.addView(need, full());
            return;
        }

        String login = GitHub.login;
        boolean signedIn = login != null && !login.isEmpty();

        // Top status card
        LinearLayout status = card();
        LinearLayout srow = row(this);
        srow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout badge = new FrameLayout(this);
        GradientDrawable bbg = new GradientDrawable();
        bbg.setColor(signedIn ? 0x1F5CC08A : CARD2);
        bbg.setCornerRadius(dp(this, 14));
        badge.setBackground(bbg);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_zero_github);
        logo.setImageTintList(ColorStateList.valueOf(signedIn ? OK : TEXT));
        badge.addView(logo, new FrameLayout.LayoutParams(dp(this, 26), dp(this, 26), Gravity.CENTER));
        srow.addView(badge, new LinearLayout.LayoutParams(dp(this, 48), dp(this, 48)));

        LinearLayout st = column(this);
        st.setPaddingRelative(dp(this, 14), 0, dp(this, 8), 0);
        if (signedIn) {
            String heading = (GitHub.displayName != null && !GitHub.displayName.isEmpty())
                    ? GitHub.displayName : login;
            st.addView(title(this, heading, 16));
            st.addView(text(this, "@" + login, 13, MUTED));
        } else if (login == null) {
            st.addView(title(this, "Checking GitHub…", 16));
            st.addView(text(this, GitHub.prefetching ? "Preparing gh CLI in background…" : "Fetching account status…", 13, MUTED));
        } else {
            st.addView(title(this, "Not signed in", 16));
            st.addView(text(this, "Sign in below to connect all repos", 13, MUTED));
        }
        srow.addView(st, weight1());

        if (signedIn) {
            TextView pill = text(this, "SIGNED IN", 11, OK);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable pbg = new GradientDrawable();
            pbg.setColor(0x225CC08A);
            pbg.setCornerRadius(dp(this, 8));
            pill.setBackground(pbg);
            pill.setPaddingRelative(dp(this, 8), dp(this, 4), dp(this, 8), dp(this, 4));
            srow.addView(pill, wrap());
        } else {
            ImageButton rBtn = iconButton(this, R.drawable.ic_zero_refresh, "Refresh");
            rBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 36), dp(this, 36)));
            rBtn.setOnClickListener(v -> {
                GitHub.login = null;
                GitHub.refresh(this);
                render();
            });
            srow.addView(rBtn);
        }
        status.addView(srow, full());
        body.addView(status, full());

        // Step handling
        switch (GitHub.step) {
            case INSTALLING:
            case FINISHING: {
                LinearLayout prog = card();
                LinearLayout prow = row(this);
                prow.setGravity(Gravity.CENTER_VERTICAL);
                prow.addView(spinner(this, 22), new LinearLayout.LayoutParams(dp(this, 22), dp(this, 22)));
                TextView msg = title(this, getString(GitHub.step == GitHub.Step.INSTALLING
                        ? R.string.github_installing : R.string.github_finishing), 15);
                msg.setPaddingRelative(dp(this, 12), 0, 0, 0);
                prow.addView(msg, weight1());
                prog.addView(prow, full());
                prog.addView(text(this, "Setting up git & GitHub CLI with full repo, org, workflow, and gist access…", 13, MUTED), gap(10));
                body.addView(prog, gap(14));
                return;
            }
            case WAITING: {
                LinearLayout wait = card();
                wait.addView(title(this, "Sign in to GitHub", 17));
                if (!GitHub.ghVersion.isEmpty()) {
                    wait.addView(monoText(this, "gh version " + GitHub.ghVersion, 12, MUTED), gap(4));
                }
                wait.addView(text(this, "Your one-time 8-digit code", 13, MUTED), gap(14));

                FrameLayout codeBox = new FrameLayout(this);
                GradientDrawable cbg = new GradientDrawable();
                cbg.setColor(ACCENT_SOFT);
                cbg.setCornerRadius(dp(this, 14));
                cbg.setStroke(dp(this, 1), ACCENT);
                codeBox.setBackground(cbg);
                codeBox.setPaddingRelative(dp(this, 16), dp(this, 16), dp(this, 16), dp(this, 16));
                TextView codeTv = monoText(this, GitHub.code, 30, ACCENT_TEXT);
                codeTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                codeTv.setGravity(Gravity.CENTER);
                codeTv.setTextIsSelectable(true);
                codeTv.setOnClickListener(v -> copyCodeOnly());
                codeBox.addView(codeTv, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
                wait.addView(codeBox, gap(8));

                wait.addView(text(this, "1. Tap the button below — the code is copied and GitHub opens.\n"
                        + "2. Paste the code and approve Zero's access.\n"
                        + "3. Come back here — sign-in finishes automatically.", 13, TEXT2), gap(14));

                Button open = button(this, "Copy code & open GitHub", true);
                open.setOnClickListener(v -> openGitHub());
                wait.addView(open, big(14));

                LinearLayout waitRow = row(this);
                waitRow.setGravity(Gravity.CENTER_VERTICAL);
                waitRow.addView(spinner(this, 18), new LinearLayout.LayoutParams(dp(this, 18), dp(this, 18)));
                TextView wtxt = text(this, "Waiting for you to approve in the browser…", 13, MUTED);
                wtxt.setPaddingRelative(dp(this, 10), 0, dp(this, 8), 0);
                waitRow.addView(wtxt, weight1());
                TextView cancelTv = text(this, "Cancel", 14, ACCENT_TEXT);
                cancelTv.setTypeface(Typeface.DEFAULT_BOLD);
                cancelTv.setPaddingRelative(dp(this, 10), dp(this, 6), dp(this, 4), dp(this, 6));
                cancelTv.setOnClickListener(v -> GitHub.cancel());
                waitRow.addView(cancelTv, wrap());
                wait.addView(waitRow, gap(12));

                body.addView(wait, gap(14));

                if (!GitHub.code.equals(opened)) {
                    opened = GitHub.code;
                    openGitHub();
                }
                return;
            }
            case ERROR:
                body.addView(warning(this, getString(R.string.github_failed, GitHub.error)), gap(14));
                break;
            default:
                break;
        }

        if (login == null) {
            LinearLayout load = card();
            LinearLayout lrow = row(this);
            lrow.setGravity(Gravity.CENTER_VERTICAL);
            lrow.addView(spinner(this, 20), new LinearLayout.LayoutParams(dp(this, 20), dp(this, 20)));
            TextView lt = text(this, "Loading GitHub CLI & account…", 14, MUTED);
            lt.setPaddingRelative(dp(this, 12), 0, 0, 0);
            lrow.addView(lt, weight1());
            load.addView(lrow, full());
            body.addView(load, gap(14));
            return;
        }

        if (signedIn) {
            // Account details card
            LinearLayout acct = card();
            acct.addView(title(this, "Account", 16));
            acct.addView(kvRow("Username", login), gap(10));
            acct.addView(kvRow("Email", GitHub.email.isEmpty() ? "Private" : GitHub.email), gap(6));
            if (GitHub.publicRepos >= 0) {
                String repoTxt = GitHub.publicRepos + " public"
                        + (GitHub.privateRepos > 0 ? " · " + GitHub.privateRepos + " private" : "");
                acct.addView(kvRow("Repositories", repoTxt), gap(6));
            }
            if (GitHub.followers >= 0) {
                acct.addView(kvRow("Followers", GitHub.followers + " followers · " + Math.max(0, GitHub.following) + " following"), gap(6));
            }
            if (!GitHub.memberSince.isEmpty()) {
                acct.addView(kvRow("Member since", GitHub.memberSince), gap(6));
            }
            acct.addView(kvRow("Token scopes", GitHub.scopes.isEmpty() ? "gist, read:org, repo, workflow" : GitHub.scopes), gap(6));
            acct.addView(kvRow("Token stored in", "hosts.yml"), gap(6));
            acct.addView(kvRow("Git protocol", "https"), gap(6));
            if (!GitHub.ghVersion.isEmpty()) {
                acct.addView(kvRow("GitHub CLI", GitHub.ghVersion), gap(6));
            }
            acct.addView(kvRow("Runs on", "This phone"), gap(6));

            LinearLayout btns = row(this);
            Button profile = button(this, "Open profile", false);
            profile.setOnClickListener(v -> openLink(this, "https://github.com/" + login));
            LinearLayout.LayoutParams bp1 = new LinearLayout.LayoutParams(0, dp(this, 48), 1);
            bp1.setMarginEnd(dp(this, 6));
            btns.addView(profile, bp1);

            Button out = button(this, getString(R.string.signin_sign_out), false);
            out.setTextColor(ERR);
            out.setOnClickListener(v -> confirmSheet(this, getString(R.string.github_sign_out_title),
                    getString(R.string.github_sign_out_text), getString(R.string.signin_sign_out), true,
                    () -> {
                        GitHub.login = null;
                        GitHub.signOut(this);
                        render();
                    }));
            LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(0, dp(this, 48), 1);
            bp2.setMarginStart(dp(this, 6));
            btns.addView(out, bp2);
            acct.addView(btns, gap(14));
            body.addView(acct, gap(14));

            // Git status card
            LinearLayout gitCard = card();
            gitCard.addView(title(this, "Git & AI Access", 16));
            LinearLayout grow = row(this);
            grow.setGravity(Gravity.CENTER_VERTICAL);
            ImageView chk = icon(this, R.drawable.ic_zero_check_circle, OK, 20);
            grow.addView(chk, new LinearLayout.LayoutParams(dp(this, 20), dp(this, 20)));
            TextView gLabel = text(this, "git uses your GitHub login", 14, TEXT);
            gLabel.setPaddingRelative(dp(this, 10), 0, 0, 0);
            grow.addView(gLabel, weight1());
            TextView gState = text(this, "On", 13, OK);
            gState.setTypeface(Typeface.DEFAULT_BOLD);
            grow.addView(gState, wrap());
            gitCard.addView(grow, gap(10));
            gitCard.addView(text(this, "git clone, pull, push, PRs, workflows, and every AI agent (OpenCode, Own API, NVIDIA NIM, LM Studio, normal AI) have full access to your public and private repositories.", 13, MUTED), gap(6));
            body.addView(gitCard, gap(14));
            return;
        }

        // Signed-out sign-in card
        LinearLayout signCard = card();
        signCard.addView(title(this, "Sign in to GitHub", 17));
        if (!GitHub.ghVersion.isEmpty()) {
            signCard.addView(monoText(this, "gh version " + GitHub.ghVersion, 12, MUTED), gap(4));
        }
        signCard.addView(text(this, "Sign in with your browser: Zero shows an 8-digit code to confirm, then git, the terminal, and all AI agents can access your repositories — private ones too.", 14, TEXT2), gap(10));

        Button in = button(this, "Sign in with browser", true);
        in.setOnClickListener(v -> GitHub.signIn(this));
        signCard.addView(in, big(14));

        body.addView(signCard, gap(14));
    }

    private LinearLayout kvRow(String key, String value) {
        LinearLayout r = row(this);
        r.setGravity(Gravity.TOP);
        TextView k = text(this, key, 13, MUTED);
        r.addView(k, new LinearLayout.LayoutParams(dp(this, 124), LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView v = monoText(this, value, 13, TEXT);
        r.addView(v, weight1());
        return r;
    }

    private void copyCodeOnly() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("GitHub code", GitHub.code));
        Toast.makeText(this, R.string.github_code_copied, Toast.LENGTH_SHORT).show();
    }

    /** Copies the 8-digit code to clipboard and opens GitHub's device login page. */
    private void openGitHub() {
        copyCodeOnly();
        openLink(this, "https://github.com/login/device");
    }

    private LinearLayout.LayoutParams big(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 52));
        p.topMargin = dp(this, top);
        return p;
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams p = full();
        p.topMargin = dp(this, top);
        return p;
    }
}
