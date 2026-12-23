package app.buddy.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GitHub for Zero's Linux tools and all AI agents (Settings → GitHub):
 * pre-installs/fetches git + GitHub CLI (gh) in the background so there is zero delay,
 * signs in with the 8-digit browser device flow (full repo, read:org, workflow, gist scopes),
 * and configures git HTTPS credentials so every AI agent can access all repositories.
 */
final class GitHub {
    enum Step { IDLE, INSTALLING, WAITING, FINISHING, ERROR }

    static volatile Step step = Step.IDLE;
    /** The signed-in account's login, "" when signed out, null before the first check. */
    static volatile String login;
    static volatile String code = "", error = "";
    static volatile String ghVersion = "";
    static volatile String displayName = "";
    static volatile String email = "";
    static volatile String memberSince = "";
    static volatile String scopes = "";
    static volatile int publicRepos = -1;
    static volatile int privateRepos = -1;
    static volatile int followers = -1;
    static volatile int following = -1;
    static volatile boolean gitReady = false;
    static volatile boolean prefetching = false;

    private static Process process;
    private static Runnable listener;
    private static volatile long lastPrefetchMs = 0L;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private GitHub() {
    }

    static void setListener(Runnable l) {
        listener = l;
    }

    private static void changed() {
        main.post(() -> {
            Runnable l = listener;
            if (l != null) l.run();
        });
    }

    /** Human-readable status summary for the top-level Settings card. */
    static String statusSummary(Context c) {
        if (login != null && !login.isEmpty()) {
            StringBuilder sb = new StringBuilder("Signed in as @").append(login);
            if (publicRepos >= 0) {
                int total = publicRepos + Math.max(0, privateRepos);
                sb.append(" · ").append(total).append(total == 1 ? " repo" : " repos");
            }
            return sb.toString();
        }
        return c.getString(R.string.settings_github_sub);
    }

    /**
     * Silently pre-installs git/github-cli/jq if missing and fetches gh version + login status
     * in the background so opening Settings → GitHub is instant with zero delay.
     */
    static void prefetch(Context c) {
        if (prefetching || step == Step.INSTALLING || step == Step.WAITING || step == Step.FINISHING) return;
        if (!Linux.installed(c)) return;
        long now = System.currentTimeMillis();
        if (now - lastPrefetchMs < 60_000L && login != null && !ghVersion.isEmpty()) return;
        lastPrefetchMs = now;
        prefetching = true;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                String out = Linux.exec(app,
                        "(command -v gh >/dev/null && command -v git >/dev/null && command -v jq >/dev/null) "
                                + "|| " + Linux.apk(240) + "add -q git github-cli jq 2>/dev/null; "
                                + "command -v gh >/dev/null && gh --version 2>/dev/null | head -n 1 || true", 300);
                parseVersion(out);
            } catch (Exception ignored) {
            } finally {
                prefetching = false;
            }
            refreshInternal(app);
        }, "github-prefetch").start();
    }

    /** Refreshes gh version, signed-in profile details, token scopes, and git helper state. */
    static void refresh(Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> refreshInternal(app), "github").start();
    }

    private static void refreshInternal(Context app) {
        try {
            if (!Linux.installed(app)) {
                login = "";
                changed();
                return;
            }
            String cmd = "echo \"GHV:$(command -v gh >/dev/null && gh --version 2>/dev/null | head -n 1)\"; "
                    + "if command -v gh >/dev/null && gh auth status -h github.com >/dev/null 2>&1; then "
                    + "  echo \"AUTH:OK\"; "
                    + "  echo \"SCOPES:$(gh auth status -h github.com 2>&1 | sed -n 's/.*Token scopes: *//p' | head -n 1)\"; "
                    + "  echo \"GITHELPER:$(git config --global --get credential.https://github.com.helper 2>/dev/null)\"; "
                    + "  u=$(gh api user 2>/dev/null); "
                    + "  if command -v jq >/dev/null && [ -n \"$u\" ]; then "
                    + "    echo \"LOGIN:$(echo \"$u\" | jq -r '.login // \"\"')\"; "
                    + "    echo \"NAME:$(echo \"$u\" | jq -r '.name // \"\"')\"; "
                    + "    echo \"EMAIL:$(echo \"$u\" | jq -r '.email // \"Private\"')\"; "
                    + "    echo \"PUB:$(echo \"$u\" | jq -r '.public_repos // -1')\"; "
                    + "    echo \"PRIV:$(echo \"$u\" | jq -r '.total_private_repos // -1')\"; "
                    + "    echo \"FOL:$(echo \"$u\" | jq -r '.followers // -1')\"; "
                    + "    echo \"FING:$(echo \"$u\" | jq -r '.following // -1')\"; "
                    + "    echo \"SINCE:$(echo \"$u\" | jq -r '.created_at // \"\"' | cut -c1-10)\"; "
                    + "  else "
                    + "    echo \"LOGIN:$(gh api user -q .login 2>/dev/null)\"; "
                    + "  fi; "
                    + "else "
                    + "  echo \"AUTH:NO\"; "
                    + "fi";
            String out = Linux.exec(app, cmd, 45);
            boolean authOk = false;
            String newLogin = "";
            for (String raw : out.split("\n")) {
                String line = raw.trim();
                if (line.startsWith("GHV:")) {
                    parseVersion(line.substring(4));
                } else if (line.equals("AUTH:OK")) {
                    authOk = true;
                } else if (line.startsWith("LOGIN:")) {
                    newLogin = line.substring(6).trim();
                } else if (line.startsWith("NAME:")) {
                    displayName = line.substring(5).trim();
                } else if (line.startsWith("EMAIL:")) {
                    String em = line.substring(6).trim();
                    email = em.isEmpty() || "null".equals(em) ? "Private" : em;
                } else if (line.startsWith("SCOPES:")) {
                    scopes = line.substring(7).trim().replace("'", "");
                } else if (line.startsWith("GITHELPER:")) {
                    gitReady = !line.substring(10).trim().isEmpty();
                } else if (line.startsWith("PUB:")) {
                    publicRepos = parseIntSafe(line.substring(4).trim());
                } else if (line.startsWith("PRIV:")) {
                    privateRepos = parseIntSafe(line.substring(5).trim());
                } else if (line.startsWith("FOL:")) {
                    followers = parseIntSafe(line.substring(4).trim());
                } else if (line.startsWith("FING:")) {
                    following = parseIntSafe(line.substring(5).trim());
                } else if (line.startsWith("SINCE:")) {
                    memberSince = line.substring(6).trim();
                }
            }
            if (authOk && newLogin.matches("[A-Za-z0-9-]+")) {
                login = newLogin;
            } else {
                clearProfile();
            }
        } catch (Exception e) {
            clearProfile();
        }
        changed();
    }

    private static void clearProfile() {
        login = "";
        displayName = "";
        email = "";
        memberSince = "";
        scopes = "";
        publicRepos = -1;
        privateRepos = -1;
        followers = -1;
        following = -1;
        gitReady = false;
    }

    private static void parseVersion(String s) {
        if (s == null) return;
        Matcher m = Pattern.compile("gh version ([0-9]+\\.[0-9]+(?:\\.[0-9]+)?)").matcher(s);
        if (m.find()) ghVersion = m.group(1);
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return -1;
        }
    }

    static synchronized void signIn(Context c) {
        if (step == Step.INSTALLING || step == Step.WAITING || step == Step.FINISHING) return;
        final Context app = c.getApplicationContext();
        step = Step.INSTALLING;
        code = "";
        error = "";
        changed();
        new Thread(() -> {
            try {
                String inst = Linux.exec(app,
                        "(command -v gh >/dev/null && command -v git >/dev/null && command -v jq >/dev/null) "
                                + "|| " + Linux.apk(240) + "add -q git github-cli jq 2>&1; "
                                + "command -v gh >/dev/null && gh --version 2>/dev/null | head -n 1 && echo HAVE_GH", 600);
                parseVersion(inst);
                if (!inst.contains("HAVE_GH")) throw new Exception(Linux.lockNote(app, tail(inst)));
                Process p = Linux.builder(app, "/bin/sh", "-c",
                        "gh auth login --web -h github.com -p https --skip-ssh-key -s repo,read:org,workflow,gist 2>&1").start();
                synchronized (GitHub.class) {
                    process = p;
                }
                StringBuilder out = new StringBuilder();
                Pattern codeRe = Pattern.compile("one-time code: ([A-Z0-9]{4}-[A-Z0-9]{4})");
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    for (String line; (line = r.readLine()) != null; ) {
                        out.append(line).append('\n');
                        Matcher m = codeRe.matcher(line);
                        if (m.find()) {
                            code = m.group(1);
                            step = Step.WAITING;
                            changed();
                        }
                    }
                }
                int exit = p.waitFor();
                if (step == Step.IDLE) return; // cancelled
                if (exit != 0) throw new Exception(tail(out.toString()));
                step = Step.FINISHING;
                changed();
                // git pushes through gh's sign-in, with the account's name and private noreply address
                Linux.exec(app, "gh auth setup-git -h github.com; u=$(gh api user); "
                        + "l=$(echo \"$u\" | jq -r .login); i=$(echo \"$u\" | jq -r .id); n=$(echo \"$u\" | jq -r '.name // .login'); "
                        + "git config --global user.name \"$n\"; git config --global user.email \"$i+$l@users.noreply.github.com\"; "
                        + "git config --global init.defaultBranch main", 60);
                step = Step.IDLE;
                refreshInternal(app);
            } catch (Exception e) {
                if (step == Step.IDLE) return;
                error = String.valueOf(e.getMessage());
                step = Step.ERROR;
                changed();
            } finally {
                synchronized (GitHub.class) {
                    process = null;
                }
            }
        }, "github-login").start();
    }

    static synchronized void cancel() {
        step = Step.IDLE;
        code = "";
        if (process != null) process.destroy();
        changed();
    }

    static void signOut(Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                Linux.exec(app, "gh auth logout -h github.com -y 2>&1; "
                        + "git config --global --unset credential.https://github.com.helper; "
                        + "git config --global --unset credential.https://gist.github.com.helper; true", 40);
            } catch (Exception ignored) {
            }
            clearProfile();
            changed();
        }, "github").start();
    }

    private static String tail(String s) {
        s = s.replace("[exit 1]", "").trim();
        return s.length() > 400 ? s.substring(s.length() - 400) : s;
    }
}
