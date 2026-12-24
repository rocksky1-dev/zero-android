package app.buddy.assistant;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static app.buddy.assistant.Ui.*;

/**
 * Shared minimal Settings screen for:
 *  - REA · Reverse Engineering (mode = "rea")
 *  - Android Development (mode = "android")
 *
 * Uses Zero's SINGLE shared Alpine Linux environment (no duplicate Ubuntu containers!),
 * auto-cleans apk/npm caches after every install, detects anything installed either here
 * or by any AI agent in the terminal in real time, and fetches setup/skill files from
 * antigem/antigem_plugins@main (or a custom GitHub repo).
 */
public class ZeroToolkitsActivity extends Screen {
    static final String EXTRA_MODE = "mode";
    static final String MODE_REA = "rea";
    static final String MODE_ANDROID = "android";

    private static final class Part {
        final String id, title, size, checkCmd, installCmd, removeCmd;
        final boolean optional;
        boolean installed;
        boolean selected;

        Part(String id, String title, String size, boolean optional, boolean defaultSelected,
             String checkCmd, String installCmd, String removeCmd) {
            this.id = id;
            this.title = title;
            this.size = size;
            this.optional = optional;
            this.selected = defaultSelected;
            this.checkCmd = checkCmd;
            this.installCmd = installCmd;
            this.removeCmd = removeCmd;
        }
    }

    private String mode = MODE_REA;
    private String pluginRepo = "antigem/antigem_plugins@main";
    private final List<Part> parts = new ArrayList<>();
    private final Set<String> installedIds = new HashSet<>();
    private LinearLayout body;
    private TextView logView;
    private volatile boolean busy = false;
    private volatile String lastLog = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String m = getIntent().getStringExtra(EXTRA_MODE);
        if (MODE_ANDROID.equals(m)) mode = MODE_ANDROID;
        pluginRepo = getSharedPreferences("zero_toolkits", MODE_PRIVATE)
                .getString("plugin_repo_" + mode, "antigem/antigem_plugins@main");
        initParts();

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
        titles.addView(title(this, isRea() ? "REA · Reverse Engineering" : "Android Development", 18));
        TextView sub = text(this, isRea()
                ? "APK, DEX, Flutter & native .so analysis"
                : "Kotlin, Java, Gradle, Flutter & SDK", 12, MUTED);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(sub);
        top.addView(titles, weight1());

        ImageButton refresh = iconButton(this, R.drawable.ic_zero_refresh, "Refresh");
        refresh.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)));
        refresh.setOnClickListener(v -> detectAll());
        top.addView(refresh);

        root.addView(top, full());
        View div = new View(this);
        div.setBackgroundColor(LINE);
        root.addView(div, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 1)));

        ScrollView sv = new ScrollView(this);
        body = column(this);
        body.setPaddingRelative(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 36));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(BG);
        frame.setFitsSystemWindows(true);
        frame.addView(root);
        setContentView(protect(frame));

        render();
        if (Linux.installed(this)) detectAll();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Linux.installed(this) && !busy) detectAll();
    }

    private boolean isRea() {
        return MODE_REA.equals(mode);
    }

    private void initParts() {
        parts.clear();
        String cleanup = " && rm -rf /var/cache/apk/* /root/.npm/_cacache >/dev/null 2>&1";
        if (isRea()) {
            parts.add(new Part("base", "Base analysis tools", "≈35 MB", false, true,
                    "command -v curl >/dev/null && command -v jq >/dev/null && command -v unzip >/dev/null && command -v file >/dev/null",
                    Linux.apk(240) + "add -q curl jq unzip file binutils python3" + cleanup,
                    Linux.apk(120) + "del binutils file"));
            parts.add(new Part("java", "Java 21 (JDK)", "≈220 MB", false, true,
                    "command -v java >/dev/null && command -v javac >/dev/null",
                    Linux.apk(300) + "add -q openjdk21-jdk" + cleanup,
                    Linux.apk(120) + "del openjdk21-jdk"));
            parts.add(new Part("node", "Node.js & npm", "≈85 MB", false, true,
                    "command -v node >/dev/null && command -v npm >/dev/null",
                    Linux.apk(240) + "add -q nodejs npm" + cleanup,
                    Linux.apk(120) + "del nodejs npm"));
            parts.add(new Part("rea", "REA (rea-agents)", "≈60 MB", false, true,
                    "command -v rea >/dev/null || [ -d /usr/local/lib/node_modules/rea-agents ]",
                    "npm install -g rea-agents" + cleanup,
                    "npm uninstall -g rea-agents" + cleanup));
            parts.add(new Part("jadx", "JADX decompiler", "≈45 MB", false, true,
                    "command -v jadx >/dev/null || [ -x /opt/jadx/bin/jadx ]",
                    "mkdir -p /opt/jadx && VER=$(curl -fsSL https://api.github.com/repos/skylot/jadx/releases/latest | jq -r .tag_name | tr -d v) "
                            + "&& curl -fsSL \"https://github.com/skylot/jadx/releases/download/v${VER}/jadx-${VER}.zip\" -o /tmp/jadx.zip "
                            + "&& unzip -qo /tmp/jadx.zip -d /opt/jadx && ln -sf /opt/jadx/bin/jadx /usr/local/bin/jadx && rm -f /tmp/jadx.zip",
                    "rm -rf /opt/jadx /usr/local/bin/jadx"));
            parts.add(new Part("apktool", "apktool", "≈16 MB", false, true,
                    "command -v apktool >/dev/null || [ -f /opt/apktool/apktool.jar ]",
                    "mkdir -p /opt/apktool && VER=$(curl -fsSL https://api.github.com/repos/iBotPeaches/Apktool/releases/latest | jq -r .tag_name | tr -d v) "
                            + "&& curl -fsSL \"https://github.com/iBotPeaches/Apktool/releases/download/v${VER}/apktool_${VER}.jar\" -o /opt/apktool/apktool.jar "
                            + "&& printf '#!/bin/sh\\nexec java -jar /opt/apktool/apktool.jar \"$@\"\\n' > /usr/local/bin/apktool && chmod +x /usr/local/bin/apktool",
                    "rm -rf /opt/apktool /usr/local/bin/apktool"));
            parts.add(new Part("adb", "adb (android-tools)", "≈10 MB", true, false,
                    "command -v adb >/dev/null",
                    Linux.apk(180) + "add -q android-tools" + cleanup,
                    Linux.apk(120) + "del android-tools"));
            parts.add(new Part("rizin", "Rizin (native .so / ELF)", "≈25 MB", true, false,
                    "command -v rizin >/dev/null",
                    Linux.apk(180) + "add -q rizin" + cleanup,
                    Linux.apk(120) + "del rizin"));
            parts.add(new Part("gdb", "Debugger (gdb)", "≈35 MB", true, false,
                    "command -v gdb >/dev/null",
                    Linux.apk(180) + "add -q gdb" + cleanup,
                    Linux.apk(120) + "del gdb"));
        } else {
            parts.add(new Part("base", "Base build tools", "≈30 MB", false, true,
                    "command -v curl >/dev/null && command -v git >/dev/null && command -v unzip >/dev/null",
                    Linux.apk(240) + "add -q bash curl git unzip zip jq coreutils findutils" + cleanup,
                    Linux.apk(120) + "del zip"));
            parts.add(new Part("java", "Java 21 (JDK)", "≈220 MB", false, true,
                    "command -v java >/dev/null && command -v javac >/dev/null",
                    Linux.apk(300) + "add -q openjdk21-jdk" + cleanup,
                    Linux.apk(120) + "del openjdk21-jdk"));
            parts.add(new Part("gradle", "Gradle build tool", "≈110 MB", false, true,
                    "command -v gradle >/dev/null",
                    Linux.apk(300) + "add -q gradle" + cleanup,
                    Linux.apk(120) + "del gradle"));
            parts.add(new Part("sdk", "Android SDK cmdline-tools", "≈150 MB", false, true,
                    "[ -x /root/android-sdk/cmdline-tools/latest/bin/sdkmanager ] || [ -x \"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager\" ]",
                    "mkdir -p /root/android-sdk/cmdline-tools && curl -fsSL https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -o /tmp/cmd.zip "
                            + "&& unzip -qo /tmp/cmd.zip -d /tmp/cmd_ex && rm -rf /root/android-sdk/cmdline-tools/latest "
                            + "&& mv /tmp/cmd_ex/cmdline-tools /root/android-sdk/cmdline-tools/latest && rm -rf /tmp/cmd.zip /tmp/cmd_ex "
                            + "&& grep -q ANDROID_HOME /root/.profile 2>/dev/null || printf '\nexport ANDROID_HOME=/root/android-sdk\nexport PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools\n' >> /root/.profile",
                    "rm -rf /root/android-sdk"));
            parts.add(new Part("adb", "adb (android-tools)", "≈10 MB", true, false,
                    "command -v adb >/dev/null",
                    Linux.apk(180) + "add -q android-tools" + cleanup,
                    Linux.apk(120) + "del android-tools"));
            parts.add(new Part("node", "Node.js & npm (React Native)", "≈85 MB", true, false,
                    "command -v node >/dev/null && command -v npm >/dev/null",
                    Linux.apk(240) + "add -q nodejs npm" + cleanup,
                    Linux.apk(120) + "del nodejs npm"));
            parts.add(new Part("python", "Python 3", "≈45 MB", true, false,
                    "command -v python3 >/dev/null",
                    Linux.apk(180) + "add -q python3 py3-pip" + cleanup,
                    Linux.apk(120) + "del py3-pip python3"));
        }
    }

    private void detectAll() {
        if (!Linux.installed(this)) {
            render();
            return;
        }
        new Thread(() -> {
            StringBuilder cmd = new StringBuilder();
            for (Part p : parts) {
                cmd.append("if ").append(p.checkCmd).append("; then echo OK:").append(p.id).append("; fi; ");
            }
            String out = execSafe(cmd.toString(), 45);
            Set<String> found = new HashSet<>();
            for (String line : out.split("\n")) {
                String t = line.trim();
                if (t.startsWith("OK:")) found.add(t.substring(3).trim());
            }
            runOnUiThread(() -> {
                installedIds.clear();
                installedIds.addAll(found);
                for (Part p : parts) {
                    p.installed = found.contains(p.id);
                    if (p.installed) p.selected = false;
                }
                render();
            });
        }, "zero-tk-detect").start();
    }

    private LinearLayout card() {
        LinearLayout c = column(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(this, 18));
        bg.setStroke(dp(this, 1), OUTLINE);
        c.setBackground(bg);
        c.setPaddingRelative(dp(this, 16), dp(this, 14), dp(this, 16), dp(this, 14));
        return c;
    }

    private void render() {
        body.removeAllViews();

        int instCount = 0;
        for (Part p : parts) if (p.installed) instCount++;

        int accentTint = isRea() ? 0xFFE94B8B : 0xFF22C55E;
        int accentBg = isRea() ? 0x22E94B8B : 0x2222C55E;

        // Status / intro card
        LinearLayout intro = card();
        LinearLayout hRow = row(this);
        hRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout icBox = new FrameLayout(this);
        GradientDrawable ibg = new GradientDrawable();
        ibg.setColor(accentBg);
        ibg.setCornerRadius(dp(this, 12));
        icBox.setBackground(ibg);
        icBox.addView(icon(this, isRea() ? R.drawable.ic_zero_bug : R.drawable.ic_zero_android, accentTint, 22),
                new FrameLayout.LayoutParams(dp(this, 22), dp(this, 22), Gravity.CENTER));
        hRow.addView(icBox, new LinearLayout.LayoutParams(dp(this, 42), dp(this, 42)));

        LinearLayout ht = column(this);
        ht.setPaddingRelative(dp(this, 12), 0, dp(this, 8), 0);
        ht.addView(title(this, isRea() ? "Reverse engineering with REA" : "Build Android apps on phone", 15));
        ht.addView(text(this, "Shared Linux · Minimal storage · Auto cache-clean", 11, MUTED));
        hRow.addView(ht, weight1());

        TextView pill = text(this, instCount == 0 ? "Not set up" : instCount + "/" + parts.size() + " ready", 11,
                instCount == 0 ? MUTED : OK);
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(instCount == 0 ? CARD2 : 0x225CC08A);
        pbg.setCornerRadius(dp(this, 8));
        pill.setBackground(pbg);
        pill.setPaddingRelative(dp(this, 8), dp(this, 4), dp(this, 8), dp(this, 4));
        hRow.addView(pill, wrap());
        intro.addView(hRow, full());

        intro.addView(text(this, isRea()
                ? "Installs directly inside Zero's existing Linux (no duplicate Ubuntu container). Anything installed here or by any AI agent shows up automatically as Installed."
                : "Installs Java, Gradle, Android SDK & tools inside Zero's single shared Linux so storage stays minimal. Anything an AI installs in terminal updates live here too.",
                13, TEXT2), gap(10));
        body.addView(intro, full());

        if (!Linux.installed(this)) {
            LinearLayout need = card();
            need.addView(text(this, getString(R.string.skills_need_linux), 14, TEXT));
            body.addView(need, gap(12));
            return;
        }

        // Card 1: Setup & Skill files from antigem/antigem_plugins
        LinearLayout filesCard = card();
        filesCard.addView(title(this, "1  Setup & skill files", 15));
        filesCard.addView(text(this, "Fetches matching SKILL.md & setup guides directly into Zero's shared skills folder so every AI knows how to use these tools.", 12, MUTED), gap(6));

        LinearLayout repoRow = row(this);
        repoRow.setGravity(Gravity.CENTER_VERTICAL);
        repoRow.addView(monoText(this, "From " + pluginRepo, 12, TEXT2), weight1());
        TextView chg = text(this, "Change", 12, ACCENT_TEXT);
        chg.setTypeface(Typeface.DEFAULT_BOLD);
        chg.setPaddingRelative(dp(this, 8), dp(this, 4), dp(this, 4), dp(this, 4));
        chg.setOnClickListener(v -> promptPluginRepo());
        repoRow.addView(chg, wrap());
        filesCard.addView(repoRow, gap(8));

        Button getBtn = button(this, "Get setup & skill files", true);
        getBtn.setEnabled(!busy);
        getBtn.setOnClickListener(v -> fetchPluginSkills());
        filesCard.addView(getBtn, big(10));
        body.addView(filesCard, gap(12));

        // Card 2: Minimal Parts Checklist
        LinearLayout instCard = card();
        instCard.addView(title(this, "2  Install tools (minimal)", 15));
        instCard.addView(text(this, "Pick only the parts you need. Cache is automatically cleared after each install.", 12, MUTED), gap(4));

        int selCount = 0;
        for (Part p : parts) {
            if (!p.installed && p.selected) selCount++;
            LinearLayout pr = row(this);
            pr.setGravity(Gravity.CENTER_VERTICAL);
            pr.setPaddingRelative(dp(this, 10), dp(this, 8), dp(this, 10), dp(this, 8));
            GradientDrawable rbg = new GradientDrawable();
            rbg.setColor(CARD2);
            rbg.setCornerRadius(dp(this, 12));
            pr.setBackground(rbg);

            if (p.installed) {
                ImageView chk = icon(this, R.drawable.ic_zero_check_circle, OK, 22);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(this, 28), dp(this, 22));
                cp.setMarginEnd(dp(this, 6));
                pr.addView(chk, cp);
            } else {
                CheckBox cb = new CheckBox(this);
                cb.setChecked(p.selected);
                cb.setOnCheckedChangeListener((b, ch) -> {
                    p.selected = ch;
                    render();
                });
                pr.addView(cb, new LinearLayout.LayoutParams(dp(this, 34), dp(this, 30)));
            }

            LinearLayout pt = column(this);
            pt.addView(title(this, p.title + (p.optional ? " · opt" : ""), 14));
            pt.addView(text(this, p.installed ? "Installed · " + p.size : p.size, 11, p.installed ? OK : MUTED));
            pr.addView(pt, weight1());

            final Part target = p;
            TextView act = text(this, p.installed ? "Remove" : "Install", 12, p.installed ? ERR : ACCENT_TEXT);
            act.setTypeface(Typeface.DEFAULT_BOLD);
            act.setPaddingRelative(dp(this, 10), dp(this, 6), dp(this, 10), dp(this, 6));
            GradientDrawable abg = new GradientDrawable();
            abg.setColor(p.installed ? ERR_SOFT : ACCENT_SOFT);
            abg.setCornerRadius(dp(this, 8));
            act.setBackground(abg);
            act.setEnabled(!busy);
            act.setOnClickListener(v -> {
                if (target.installed) removePart(target);
                else {
                    List<Part> one = new ArrayList<>();
                    one.add(target);
                    installParts(one);
                }
            });
            pr.addView(act, wrap());

            instCard.addView(pr, gap(8));
        }

        if (selCount > 0) {
            Button batchBtn = button(this, busy ? "Working…" : "Install selected (" + selCount + ")", true);
            batchBtn.setEnabled(!busy);
            batchBtn.setOnClickListener(v -> {
                List<Part> todo = new ArrayList<>();
                for (Part p : parts) if (!p.installed && p.selected) todo.add(p);
                installParts(todo);
            });
            instCard.addView(batchBtn, big(12));
        }
        body.addView(instCard, gap(12));

        // Live output log card (shown when busy or after a run)
        if (busy || !lastLog.isEmpty()) {
            LinearLayout logCard = card();
            LinearLayout lr = row(this);
            lr.setGravity(Gravity.CENTER_VERTICAL);
            if (busy) {
                ProgressBar pb = new ProgressBar(this);
                lr.addView(pb, new LinearLayout.LayoutParams(dp(this, 18), dp(this, 18)));
            }
            TextView lt = title(this, busy ? "Running in shared terminal…" : "Last run output", 14);
            lt.setPaddingRelative(busy ? dp(this, 8) : 0, 0, 0, 0);
            lr.addView(lt, weight1());
            logCard.addView(lr, full());

            logView = monoText(this, lastLog.isEmpty() ? "Starting…" : lastLog, 11, TEXT2);
            logView.setTextIsSelectable(true);
            logCard.addView(logView, gap(8));
            body.addView(logCard, gap(12));
        }

        // Card 3: Quick Check & Ask AI prompts
        LinearLayout checkCard = card();
        checkCard.addView(title(this, "3  Verify & use with AI", 15));
        Button chkBtn = button(this, isRea() ? "Run tool check" : "Check installed versions", false);
        chkBtn.setEnabled(!busy);
        chkBtn.setOnClickListener(v -> runHealthCheck());
        checkCard.addView(chkBtn, big(8));

        String[] prompts = isRea()
                ? new String[]{
                "Use REA to analyze this APK, summarize its manifest, permissions and entry activity.",
                "Decompile the APK with JADX and check if it is native, Flutter or React Native."
        }
                : new String[]{
                "Set up any missing Android SDK build-tools and create a Compose hello-world app.",
                "Build a debug APK for my Android project inside the active workspace folder."
        };
        for (String pr : prompts) {
            TextView pChip = text(this, "Copy prompt: " + pr, 12, TEXT2);
            GradientDrawable pcbg = new GradientDrawable();
            pcbg.setColor(CARD2);
            pcbg.setCornerRadius(dp(this, 10));
            pChip.setBackground(pcbg);
            pChip.setPaddingRelative(dp(this, 10), dp(this, 8), dp(this, 10), dp(this, 8));
            pChip.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Prompt", pr));
                Toast.makeText(this, "Prompt copied — paste in chat!", Toast.LENGTH_SHORT).show();
            });
            checkCard.addView(pChip, gap(8));
        }
        body.addView(checkCard, gap(12));
    }

    private void promptPluginRepo() {
        final EditText et = new EditText(this);
        et.setText(pluginRepo);
        et.setSingleLine(true);
        et.setHint("owner/repo@branch");
        new AlertDialog.Builder(this)
                .setTitle("Plugins repository")
                .setView(et)
                .setPositiveButton("Save", (d, w) -> {
                    String val = et.getText().toString().trim();
                    if (!val.isEmpty()) {
                        pluginRepo = val;
                        getSharedPreferences("zero_toolkits", MODE_PRIVATE)
                                .edit().putString("plugin_repo_" + mode, val).apply();
                        render();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void installParts(List<Part> todo) {
        if (todo.isEmpty() || busy) return;
        busy = true;
        lastLog = "Installing " + todo.size() + " part(s)…";
        render();
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            for (Part p : todo) {
                sb.append("▶ ").append(p.title).append("\n");
                final String curLog = sb.toString();
                runOnUiThread(() -> { lastLog = curLog; if (logView != null) logView.setText(curLog); });
                String out = execSafe(p.installCmd + " 2>&1", 600);
                sb.append(tail(out)).append("\n");
                final String doneLog = sb.toString();
                runOnUiThread(() -> { lastLog = doneLog; if (logView != null) logView.setText(doneLog); });
            }
            runOnUiThread(() -> {
                busy = false;
                Toast.makeText(this, "Install finished — checking status…", Toast.LENGTH_SHORT).show();
                detectAll();
            });
        }, "zero-tk-install").start();
    }

    private void removePart(Part p) {
        if (busy) return;
        busy = true;
        lastLog = "Removing " + p.title + "…";
        render();
        new Thread(() -> {
            String out = execSafe(p.removeCmd + " 2>&1", 180);
            runOnUiThread(() -> {
                busy = false;
                lastLog = tail(out);
                Toast.makeText(this, "Removed " + p.title, Toast.LENGTH_SHORT).show();
                detectAll();
            });
        }, "zero-tk-remove").start();
    }

    private void runHealthCheck() {
        if (busy) return;
        busy = true;
        lastLog = "Checking installed versions…";
        render();
        String cmd = isRea()
                ? "for c in java javac node npm rea jadx apktool adb rizin gdb file; do printf '%-10s ' $c; (command -v $c || echo missing); done; "
                + "(command -v rea >/dev/null && rea --version 2>/dev/null | head -n 1 || true); "
                + "du -sh /root/.npm /var/cache/apk /opt 2>/dev/null || true"
                : "for c in java javac gradle git node npm adb python3; do printf '%-10s ' $c; (command -v $c || echo missing); done; "
                + "(java -version 2>&1 | head -n 1 || true); (gradle -v 2>/dev/null | grep '^Gradle ' || true); "
                + "ls -d /root/android-sdk/cmdline-tools/latest 2>/dev/null || echo 'android-sdk: missing'";
        new Thread(() -> {
            String out = execSafe(cmd, 60);
            runOnUiThread(() -> {
                busy = false;
                lastLog = out.trim();
                detectAll();
            });
        }, "zero-tk-check").start();
    }

    private void fetchPluginSkills() {
        if (busy) return;
        busy = true;
        lastLog = "Fetching skills from " + pluginRepo + "…";
        render();
        new Thread(() -> {
            try {
                String repoPart = pluginRepo;
                String branch = "main";
                int at = pluginRepo.indexOf('@');
                if (at > 0) {
                    repoPart = pluginRepo.substring(0, at).trim();
                    branch = pluginRepo.substring(at + 1).trim();
                }
                if (repoPart.startsWith("https://github.com/")) repoPart = repoPart.substring("https://github.com/".length());
                String api = "https://api.github.com/repos/" + repoPart + "/git/trees/" + branch + "?recursive=1";
                String treeJson = httpGet(api);
                JSONArray tree = new JSONObject(treeJson).optJSONArray("tree");
                String key = isRea() ? "rea" : "android";
                int installed = 0;
                StringBuilder log = new StringBuilder();
                if (tree != null) {
                    File linuxRoot = Linux.root(this);
                    for (int i = 0; i < tree.length() && installed < 8; i++) {
                        JSONObject node = tree.getJSONObject(i);
                        String path = node.optString("path", "");
                        String low = path.toLowerCase(Locale.ROOT);
                        if (!"blob".equals(node.optString("type"))) continue;
                        if (!(low.endsWith("skill.md") && low.contains(key))) continue;
                        String rawUrl = "https://raw.githubusercontent.com/" + repoPart + "/" + branch + "/" + path;
                        String md = httpGet(rawUrl);
                        String name = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : key;
                        if (name.contains("/")) name = name.substring(name.lastIndexOf('/') + 1);
                        name = name.replaceAll("[^a-zA-Z0-9._-]", "-").toLowerCase(Locale.ROOT);
                        File d1 = new File(linuxRoot, "root/.agents/skills/" + name);
                        File d2 = new File(linuxRoot, "root/.config/opencode/skills/" + name);
                        d1.mkdirs();
                        d2.mkdirs();
                        byte[] bytes = md.getBytes(StandardCharsets.UTF_8);
                        try (FileOutputStream f1 = new FileOutputStream(new File(d1, "SKILL.md"))) { f1.write(bytes); }
                        try (FileOutputStream f2 = new FileOutputStream(new File(d2, "SKILL.md"))) { f2.write(bytes); }
                        log.append("✓ ").append(name).append(" (").append(path).append(")\n");
                        installed++;
                    }
                }
                ZeroSkillsBridge.invalidate();
                final int cnt = installed;
                final String msg = cnt > 0
                        ? "Installed " + cnt + " skill(s) from " + pluginRepo + ":\n" + log
                        : "No matching " + key + " SKILL.md found in " + pluginRepo + ".\nYou can also add any GitHub repo from Settings → Skills.";
                runOnUiThread(() -> {
                    busy = false;
                    lastLog = msg;
                    Toast.makeText(this, cnt > 0 ? "Added " + cnt + " skill(s)!" : "No matching skill found", Toast.LENGTH_SHORT).show();
                    render();
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    busy = false;
                    lastLog = "Fetch note: " + e.getMessage() + "\nMake sure repo exists and is public, or tap Change to use another repo.";
                    render();
                });
            }
        }, "zero-tk-skills").start();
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

    private String execSafe(String cmd, int timeoutSec) {
        try {
            return execSafe(cmd, timeoutSec);
        } catch (Throwable e) {
            return "Error: " + e.getMessage();
        }
    }

    private static String tail(String s) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > 700 ? s.substring(s.length() - 700) : s;
    }

    private LinearLayout.LayoutParams big(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48));
        p.topMargin = dp(this, top);
        return p;
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams p = full();
        p.topMargin = dp(this, top);
        return p;
    }
}
