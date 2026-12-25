package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static app.buddy.assistant.Ui.*;

/**
 * Clean frosted MCP connector sheet opened from Attach (+) -> MCP.
 * - GitHub opens Zero's built-in GitHubActivity.
 * - Every other app opens a clean one-screen setup dialog pre-filled with its MCP URL and
 *   saves credentials encrypted via Zero's real McpServers proxy (key never enters Linux).
 */
final class ZeroMcpPicker {

    static final class ServerItem {
        final String id;
        final String name;
        final String subtitle;
        final int iconRes;
        final String defaultUrl;
        final String keyLabel;
        final String keyHint;
        final String helpText;

        ServerItem(String id, String name, String subtitle, int iconRes,
                   String defaultUrl, String keyLabel, String keyHint, String helpText) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.iconRes = iconRes;
            this.defaultUrl = defaultUrl;
            this.keyLabel = keyLabel;
            this.keyHint = keyHint;
            this.helpText = helpText;
        }
    }

    static final List<ServerItem> CATALOG = new ArrayList<>();
    static {
        CATALOG.add(new ServerItem("github", "GitHub", "Repositories, issues and more.",
                R.drawable.ic_mcp_github, "", "Personal Access Token", "ghp_...",
                "Built-in GitHub integration — tap to open."));
        CATALOG.add(new ServerItem("notion", "Notion", "Notes, pages and knowledge.",
                R.drawable.ic_mcp_notion, "https://mcp.notion.com/mcp",
                "Notion Integration Token", "ntn_...",
                "Create an internal integration at notion.so/my-integrations and paste the secret token."));
        CATALOG.add(new ServerItem("facebook", "Facebook", "Manage pages and posts.",
                R.drawable.ic_mcp_facebook, "",
                "Meta Page Access Token", "EAA...",
                "Enter your hosted Facebook MCP server URL and Meta Graph API Page token (Pages/Business only)."));
        CATALOG.add(new ServerItem("instagram", "Instagram", "View and manage your Instagram.",
                R.drawable.ic_mcp_instagram, "",
                "Meta Business Token", "EAA...",
                "Enter your hosted Instagram MCP server URL and Meta Graph API Business token."));
        CATALOG.add(new ServerItem("youtube", "YouTube", "Search videos and manage channel.",
                R.drawable.ic_mcp_youtube, "",
                "YouTube Data API Key / OAuth Token", "AIza...",
                "Enter your YouTube MCP server URL and API key or OAuth bearer token."));
        CATALOG.add(new ServerItem("canva", "Canva", "Create and edit stunning designs.",
                R.drawable.ic_mcp_canva, "https://mcp.canva.com/mcp",
                "Canva OAuth / Bearer Token", "Bearer token",
                "Uses Canva's official MCP endpoint (mcp.canva.com). Paste your OAuth/access token."));
        CATALOG.add(new ServerItem("gdrive", "Google Drive", "Access and manage your files.",
                R.drawable.ic_mcp_gdrive, "",
                "Google OAuth Bearer Token", "ya29...",
                "Enter your Google Drive MCP server URL and OAuth access token."));
        CATALOG.add(new ServerItem("gmail", "Gmail", "Read and send emails.",
                R.drawable.ic_mcp_gmail, "",
                "Google OAuth Bearer Token", "ya29...",
                "Enter your Gmail MCP server URL and OAuth access token."));
        CATALOG.add(new ServerItem("elevenlabs", "ElevenLabs", "AI voices, SFX, music & dubbing.",
                R.drawable.ic_mcp_elevenlabs, "",
                "ElevenLabs API Key", "sk_...",
                "Enter your ElevenLabs MCP or proxy server URL (e.g. local elevenlabs-mcp bridge) and paste your API key from elevenlabs.io/app/api/api-keys (free tier: 10k credits/mo). Note: api.elevenlabs.io/v1/mcp uses OAuth instead of a direct API key."));
    }

    private ZeroMcpPicker() {
    }

    static boolean isConnected(Activity a, ServerItem item) {
        if ("github".equals(item.id)) {
            return GitHub.login != null && !GitHub.login.isEmpty();
        }
        if (ZeroOAuth.isGoogleService(item.id) && ZeroOAuth.isGoogleConnected(a, item.id)) {
            return true;
        }
        McpServers.S s = McpServers.find(item.id);
        return s != null && s.on && !s.url.isEmpty();
    }

    static void show(Activity a) {
        LinearLayout root = column(a);
        final Dialog[] sheet = new Dialog[1];

        // Header: chip icon + "MCP" / subtitle + circular close button
        LinearLayout header = row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(0, 0, 0, dp(a, 14));

        FrameLayout chipTile = new FrameLayout(a);
        GradientDrawable tileBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                DARK ? new int[]{0x440EA5E9, 0x337C5CFC} : new int[]{0xFFE0F2FE, 0xFFEDE9FE});
        tileBg.setCornerRadius(dp(a, 16));
        chipTile.setBackground(tileBg);
        chipTile.addView(icon(a, R.drawable.ms_memory, 0xFF2563EB, 26),
                new FrameLayout.LayoutParams(dp(a, 26), dp(a, 26), Gravity.CENTER));
        header.addView(chipTile, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));

        LinearLayout hText = column(a);
        hText.setPaddingRelative(dp(a, 12), 0, dp(a, 8), 0);
        hText.addView(title(a, "MCP", 20));
        hText.addView(text(a, "Connect with MCP servers", 13, MUTED));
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
        searchWrap.addView(icon(a, R.drawable.ms_public, MUTED, 20),
                new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)));
        EditText search = new EditText(a);
        search.setHint("Search MCP servers...");
        search.setHintTextColor(MUTED);
        search.setTextColor(TEXT);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setPaddingRelative(dp(a, 8), dp(a, 4), dp(a, 4), dp(a, 4));
        searchWrap.addView(search, weight1());
        LinearLayout.LayoutParams swp = full();
        swp.bottomMargin = dp(a, 12);
        root.addView(searchWrap, swp);

        // Scrollable cards list
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = column(a);
        sv.addView(list);
        int maxH = Math.min(dp(a, 440), (int) (a.getResources().getDisplayMetrics().heightPixels * 0.56f));
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxH));

        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            list.removeAllViews();
            String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
            int shown = 0;
            for (ServerItem item : CATALOG) {
                if (!q.isEmpty()
                        && !item.name.toLowerCase(Locale.ROOT).contains(q)
                        && !item.subtitle.toLowerCase(Locale.ROOT).contains(q)) {
                    continue;
                }
                shown++;
                list.addView(buildCard(a, item, sheet, render[0]), cardParams(a));
            }
            if (shown == 0) {
                TextView empty = text(a, "No matching MCP servers found.", 13, MUTED);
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

        // Footer link to manage custom MCP servers
        TextView manage = text(a, "Manage custom MCP servers →", 13, ACCENT_TEXT);
        manage.setTypeface(sans(a, 600));
        manage.setGravity(Gravity.CENTER);
        manage.setPaddingRelative(0, dp(a, 12), 0, dp(a, 4));
        manage.setOnClickListener(v -> {
            if (sheet[0] != null) sheet[0].dismiss();
            a.startActivity(new Intent(a, McpServersActivity.class));
        });
        root.addView(manage, full());

        sheet[0] = bottomSheet(a, root);
        sheet[0].setOnDismissListener(di -> GitHub.setListener(null));
        GitHub.setListener(() -> a.runOnUiThread(() -> {
            if (!a.isFinishing()) render[0].run();
        }));
        GitHub.prefetch(a);
        sheet[0].show();
    }

    private static LinearLayout.LayoutParams cardParams(Activity a) {
        LinearLayout.LayoutParams p = full();
        p.bottomMargin = dp(a, 9);
        return p;
    }

    private static View buildCard(Activity a, ServerItem item, Dialog[] parentSheet, Runnable refresh) {
        boolean connected = isConnected(a, item);

        LinearLayout card = row(a);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPaddingRelative(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(a, 20));
        bg.setColor(DARK ? 0x20FFFFFF : 0xFFF7FAFF);
        bg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x33FFFFFF : 0xFFE2E8F0);
        card.setBackground(bg);

        FrameLayout tile = new FrameLayout(a);
        boolean lightBadge = "github".equals(item.id) || "notion".equals(item.id);
        tile.setBackground(rounded(a, lightBadge ? 0xFFFFFFFF : (DARK ? 0x28FFFFFF : 0xFFFFFFFF), 14));
        ImageView logo = new ImageView(a);
        logo.setImageResource(item.iconRes);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.addView(logo, new FrameLayout.LayoutParams(dp(a, 28), dp(a, 28), Gravity.CENTER));
        card.addView(tile, new LinearLayout.LayoutParams(dp(a, 44), dp(a, 44)));

        LinearLayout info = column(a);
        info.setPaddingRelative(dp(a, 12), 0, dp(a, 8), 0);
        TextView t = text(a, item.name, 15, TEXT);
        t.setTypeface(sans(a, 700));
        info.addView(t);
        String subTxt = item.subtitle;
        if ("github".equals(item.id) && connected && GitHub.login != null && !GitHub.login.isEmpty()) {
            subTxt = "@" + GitHub.login + " • Connected";
        }
        info.addView(text(a, subTxt, 12, MUTED));
        card.addView(info, weight1());

        LinearLayout pill = row(a);
        pill.setGravity(Gravity.CENTER);
        pill.setPaddingRelative(dp(a, 12), dp(a, 7), dp(a, 14), dp(a, 7));
        GradientDrawable pBg = new GradientDrawable();
        pBg.setCornerRadius(dp(a, 20));
        if (connected) {
            pBg.setColor(DARK ? 0x3310B981 : 0xFFDCFCE7);
            pBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x6610B981 : 0xFFBBF7D0);
        } else {
            pBg.setColor(DARK ? 0x2860A5FA : 0xFFEBF3FF);
            pBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x4460A5FA : 0xFFDCEAFE);
        }
        pill.setBackground(pBg);
        String pillLabel = connected ? "✓ Added" : "+ Add";
        if ("github".equals(item.id) && connected) {
            int pub = GitHub.publicRepos >= 0 ? GitHub.publicRepos : 0;
            int priv = GitHub.privateRepos >= 0 ? GitHub.privateRepos : 0;
            if (GitHub.publicRepos >= 0 || GitHub.privateRepos >= 0) {
                int total = pub + priv;
                pillLabel = total + (total == 1 ? " repo" : " repos");
            } else {
                pillLabel = "✓ Connected";
            }
        }
        TextView pillTxt = text(a, pillLabel, 13,
                connected ? OK : (DARK ? 0xFF93C5FD : 0xFF1D4ED8));
        pillTxt.setTypeface(sans(a, 700));
        pill.addView(pillTxt);

        View.OnClickListener click = v -> {
            if ("github".equals(item.id)) {
                if (parentSheet[0] != null) parentSheet[0].dismiss();
                a.startActivity(new Intent(a, GitHubActivity.class));
            } else {
                showSetupDialog(a, item, refresh);
            }
        };
        pill.setOnClickListener(click);
        card.setOnClickListener(click);
        card.addView(pill, wrap());
        return card;
    }

    private static void showSetupDialog(Activity a, ServerItem item, Runnable onChanged) {
        McpServers.S existing = McpServers.find(item.id);
        LinearLayout c = column(a);
        final Dialog[] d = new Dialog[1];

        LinearLayout hdr = row(a);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(a);
        logo.setImageResource(item.iconRes);
        hdr.addView(logo, new LinearLayout.LayoutParams(dp(a, 30), dp(a, 30)));
        TextView h = title(a, "Connect " + item.name, 18);
        h.setPaddingRelative(dp(a, 10), 0, 0, 0);
        hdr.addView(h, weight1());
        c.addView(hdr, full());

        boolean isGoogle = ZeroOAuth.isGoogleService(item.id);
        boolean googleOk = isGoogle && ZeroOAuth.isGoogleConnected(a, item.id);

        TextView help = text(a,
                isGoogle
                        ? (googleOk
                            ? (item.name + " is connected via Google OAuth. You can use it directly or reconnect anytime.")
                            : ("One-tap Google OAuth login — no API key or setup needed."))
                        : item.helpText,
                13, googleOk ? OK : MUTED);
        help.setPaddingRelative(0, dp(a, 6), 0, dp(a, 12));
        c.addView(help, full());

        final LinearLayout manualBox = column(a);
        if (isGoogle) {
            Button googleBtn = button(a, googleOk ? "Reconnect with Google" : "Continue with Google", true);
            googleBtn.setOnClickListener(v -> {
                ZeroOAuth.startGoogleLogin(a, item.id, existing != null ? existing.url : item.defaultUrl, ZeroOAuth.googleClientId(a));
                if (d[0] != null) d[0].dismiss();
            });
            LinearLayout.LayoutParams gbp = full();
            gbp.bottomMargin = dp(a, 8);
            c.addView(googleBtn, gbp);

            if (googleOk) {
                Button dcBtn = button(a, "Disconnect " + item.name, false);
                dcBtn.setOnClickListener(v -> {
                    ZeroOAuth.disconnectGoogle(a, item.id);
                    Toast.makeText(a, item.name + " disconnected", Toast.LENGTH_SHORT).show();
                    if (d[0] != null) d[0].dismiss();
                    if (onChanged != null) onChanged.run();
                });
                LinearLayout.LayoutParams dcp = full();
                dcp.bottomMargin = dp(a, 8);
                c.addView(dcBtn, dcp);
            }

            TextView advToggle = text(a, "Advanced (custom MCP URL / token) ▾", 12, ACCENT_TEXT);
            advToggle.setTypeface(sans(a, 600));
            advToggle.setGravity(Gravity.CENTER);
            advToggle.setPaddingRelative(0, dp(a, 4), 0, dp(a, 8));
            advToggle.setOnClickListener(v -> {
                boolean show = manualBox.getVisibility() != View.VISIBLE;
                manualBox.setVisibility(show ? View.VISIBLE : View.GONE);
                advToggle.setText(show ? "Advanced (custom MCP URL / token) ▴" : "Advanced (custom MCP URL / token) ▾");
            });
            c.addView(advToggle, full());
            manualBox.setVisibility(View.GONE);
        }

        manualBox.addView(sectionLabel(a, "MCP Server URL"), full());
        EditText urlIn = new EditText(a);
        urlIn.setHint("https://...");
        urlIn.setText(existing != null ? existing.url : item.defaultUrl);
        urlIn.setTextColor(TEXT);
        urlIn.setHintTextColor(MUTED);
        urlIn.setTextSize(14);
        urlIn.setSingleLine(true);
        urlIn.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        urlIn.setBackground(rounded(a, DARK ? 0x22FFFFFF : 0xFFF1F5FF, 12));
        LinearLayout.LayoutParams up = full();
        up.bottomMargin = dp(a, 10);
        manualBox.addView(urlIn, up);

        manualBox.addView(sectionLabel(a, item.keyLabel), full());
        EditText keyIn = new EditText(a);
        keyIn.setHint(existing != null ? "Leave blank to keep saved token" : item.keyHint);
        keyIn.setTextColor(TEXT);
        keyIn.setHintTextColor(MUTED);
        keyIn.setTextSize(14);
        keyIn.setSingleLine(true);
        keyIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyIn.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        keyIn.setBackground(rounded(a, DARK ? 0x22FFFFFF : 0xFFF1F5FF, 12));
        LinearLayout.LayoutParams kp = full();
        kp.bottomMargin = dp(a, 14);
        manualBox.addView(keyIn, kp);

        if (isGoogle) {
            manualBox.addView(sectionLabel(a, "Custom OAuth Client ID (optional)"), full());
            EditText cidIn = new EditText(a);
            cidIn.setHint("Default Zero Client ID built in");
            cidIn.setText(ZeroOAuth.googleClientId(a));
            cidIn.setTextColor(TEXT);
            cidIn.setHintTextColor(MUTED);
            cidIn.setTextSize(12);
            cidIn.setSingleLine(true);
            cidIn.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
            cidIn.setBackground(rounded(a, DARK ? 0x22FFFFFF : 0xFFF1F5FF, 12));
            LinearLayout.LayoutParams cp = full();
            cp.bottomMargin = dp(a, 6);
            manualBox.addView(cidIn, cp);

            TextView redir = text(a, "Redirect URI: " + ZeroOAuth.REDIRECT_URI, 11, MUTED);
            redir.setPaddingRelative(0, 0, 0, dp(a, 8));
            manualBox.addView(redir, full());
        }

        LinearLayout btns = row(a);
        if (existing != null) {
            Button rm = button(a, "Disconnect", false);
            rm.setOnClickListener(v -> {
                McpServers.remove(a, item.id);
                Toast.makeText(a, item.name + " disconnected", Toast.LENGTH_SHORT).show();
                if (d[0] != null) d[0].dismiss();
                if (onChanged != null) onChanged.run();
            });
            LinearLayout.LayoutParams rmp = new LinearLayout.LayoutParams(0, dp(a, 44), 1f);
            rmp.setMarginEnd(dp(a, 8));
            btns.addView(rm, rmp);
        }
        Button save = button(a, existing != null ? "Save Changes" : "Save & Connect", true);
        save.setOnClickListener(v -> {
            String url = urlIn.getText() == null ? "" : urlIn.getText().toString().trim();
            String key = keyIn.getText() == null ? "" : keyIn.getText().toString().trim();
            if (!McpServers.addressOk(url)) {
                Toast.makeText(a, "Enter a valid https:// MCP server URL", Toast.LENGTH_LONG).show();
                return;
            }
            if (existing == null && key.isEmpty()) {
                Toast.makeText(a, "Please paste your " + item.keyLabel, Toast.LENGTH_LONG).show();
                return;
            }
            try {
                McpServers.S srv = existing != null ? existing : new McpServers.S(item.id);
                srv.url = url;
                srv.on = true;
                McpServers.save(a, srv, key.isEmpty() ? null : key);
                Toast.makeText(a, item.name + " connected! ✓", Toast.LENGTH_SHORT).show();
                if (d[0] != null) d[0].dismiss();
                if (onChanged != null) onChanged.run();
            } catch (Exception e) {
                Toast.makeText(a, "Save error: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        btns.addView(save, new LinearLayout.LayoutParams(0, dp(a, 44), 1f));
        manualBox.addView(btns, full());
        c.addView(manualBox, full());

        d[0] = bottomSheet(a, c);
        d[0].show();
    }
}
