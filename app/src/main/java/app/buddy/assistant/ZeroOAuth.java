package app.buddy.assistant;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * OAuth 2.0 + PKCE (S256) flow for Google Drive, Gmail, and YouTube.
 * Uses the user's own Google OAuth Client ID (Android / public client — no client secret needed)
 * with redirect URI: app.zero.shivam://oauth
 */
final class ZeroOAuth {
    static final String DEFAULT_GOOGLE_CLIENT_ID = "467423766410-sel2kcgka8a5fd225g82qlmm88l7ao4u.apps.googleusercontent.com";
    /** Google OAuth 2.0 compliant single-slash reverse-client-ID redirect URI (RFC 8252). */
    static String redirectUriFor(String clientId) {
        String id = (clientId == null || clientId.trim().isEmpty()) ? DEFAULT_GOOGLE_CLIENT_ID : clientId.trim();
        if (id.endsWith(".apps.googleusercontent.com")) {
            String prefix = id.substring(0, id.length() - ".apps.googleusercontent.com".length());
            return "com.googleusercontent.apps." + prefix + ":/oauth2redirect";
        }
        return "app.zero.shivam:/oauth2redirect";
    }
    static final String REDIRECT_URI = redirectUriFor(DEFAULT_GOOGLE_CLIENT_ID);
    static final String SIGNING_SHA1 = "13:D7:3E:EA:1D:80:0C:FF:FF:83:24:4D:3E:01:F6:EB:18:43:B8:4C";
    static final String SIGNING_SHA256 = "FE:FD:AB:FA:F6:12:42:7F:37:A8:27:08:EA:3E:51:90:6D:A9:AB:E7:CD:C2:3A:3D:0F:35:46:CF:C2:CD:E2:97";
    private static final String PREFS = "zero_oauth_prefs";
    private static final String GOOGLE_AUTH = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String GOOGLE_TOKEN = "https://oauth2.googleapis.com/token";

    private ZeroOAuth() {
    }

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String googleClientId(Context c) {
        String saved = sp(c).getString("google_client_id", "").trim();
        return saved.isEmpty() ? DEFAULT_GOOGLE_CLIENT_ID : saved;
    }

    static boolean isGoogleConnected(Context c, String serviceId) {
        try {
            String tok = Secrets.get(c, "oauth_access_" + serviceId);
            return tok != null && !tok.trim().isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void disconnectGoogle(Context c, String serviceId) {
        try { Secrets.put(c, "oauth_access_" + serviceId, ""); } catch (Throwable ignored) {}
        try { Secrets.put(c, "oauth_refresh_" + serviceId, ""); } catch (Throwable ignored) {}
        try { McpServers.remove(c, serviceId); } catch (Throwable ignored) {}
    }

    static void setGoogleClientId(Context c, String clientId) {
        sp(c).edit().putString("google_client_id", clientId == null ? "" : clientId.trim()).apply();
    }

    static boolean isGoogleService(String id) {
        return "gdrive".equals(id) || "gmail".equals(id) || "youtube".equals(id);
    }

    static String scopeFor(String id) {
        switch (id) {
            case "gdrive":
                return "https://www.googleapis.com/auth/drive.readonly https://www.googleapis.com/auth/drive.file";
            case "gmail":
                return "https://www.googleapis.com/auth/gmail.modify https://www.googleapis.com/auth/gmail.send";
            case "youtube":
                return "https://www.googleapis.com/auth/youtube https://www.googleapis.com/auth/youtube.upload https://www.googleapis.com/auth/youtube.force-ssl";
            default:
                return "openid email";
        }
    }

    static void startGoogleLogin(Activity a, String serviceId, String mcpUrl, String clientId) {
        String resolvedId = (clientId == null || clientId.trim().isEmpty())
                ? googleClientId(a) : clientId.trim();
        if (resolvedId.isEmpty()) {
            resolvedId = DEFAULT_GOOGLE_CLIENT_ID;
        }
        if (!resolvedId.equals(DEFAULT_GOOGLE_CLIENT_ID)) {
            setGoogleClientId(a, resolvedId);
        }
        try {
            byte[] raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            String verifier = Base64.encodeToString(raw, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            String challenge = Base64.encodeToString(hash, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            String state = serviceId + "_" + Long.toHexString(System.currentTimeMillis());

            sp(a).edit()
                    .putString("pending_service", serviceId)
                    .putString("pending_url", mcpUrl == null ? "" : mcpUrl.trim())
                    .putString("pending_verifier", verifier)
                    .putString("pending_state", state)
                    .apply();

            String authUrl = GOOGLE_AUTH
                    + "?response_type=code"
                    + "&client_id=" + enc(resolvedId)
                    + "&redirect_uri=" + enc(redirectUriFor(resolvedId))
                    + "&scope=" + enc(scopeFor(serviceId))
                    + "&access_type=offline"
                    + "&prompt=consent"
                    + "&code_challenge=" + enc(challenge)
                    + "&code_challenge_method=S256"
                    + "&state=" + enc(state);

            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)));
        } catch (Throwable e) {
            Toast.makeText(a, "OAuth start error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** Handles app.zero.shivam://oauth?code=...&state=... callback in MainActivity. */
    static boolean handleRedirect(Activity a, Intent intent) {
        if (intent == null || intent.getData() == null) return false;
        Uri u = intent.getData();
        String scheme = u.getScheme() == null ? "" : u.getScheme();
        boolean okReverse = scheme.startsWith("com.googleusercontent.apps.");
        boolean okLegacy = "app.zero.shivam".equals(scheme);
        if (!okReverse && !okLegacy) return false;

        String err = u.getQueryParameter("error");
        if (err != null && !err.isEmpty()) {
            Toast.makeText(a, "OAuth cancelled: " + err, Toast.LENGTH_LONG).show();
            return true;
        }
        String code = u.getQueryParameter("code");
        String state = u.getQueryParameter("state");
        SharedPreferences prefs = sp(a);
        String expectedState = prefs.getString("pending_state", "");
        String serviceId = prefs.getString("pending_service", "");
        String verifier = prefs.getString("pending_verifier", "");
        String mcpUrl = prefs.getString("pending_url", "");
        String clientId = googleClientId(a);

        if (code == null || code.isEmpty() || serviceId.isEmpty() || !expectedState.equals(state)) {
            Toast.makeText(a, "Invalid OAuth callback.", Toast.LENGTH_LONG).show();
            return true;
        }

        final Context app = a.getApplicationContext();
        Toast.makeText(a, "Completing " + serviceId + " login…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String body = "grant_type=authorization_code"
                        + "&code=" + enc(code)
                        + "&client_id=" + enc(clientId)
                        + "&redirect_uri=" + enc(redirectUriFor(clientId))
                        + "&code_verifier=" + enc(verifier);
                HttpURLConnection conn = (HttpURLConnection) new URL(GOOGLE_TOKEN).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
                InputStream is = conn.getResponseCode() < 400 ? conn.getInputStream() : conn.getErrorStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while (is != null && (n = is.read(buf)) != -1) out.write(buf, 0, n);
                String resp = out.toString("UTF-8");
                if (conn.getResponseCode() >= 400) {
                    throw new RuntimeException(resp);
                }
                JSONObject json = new JSONObject(resp);
                String accessToken = json.optString("access_token", "");
                String refreshToken = json.optString("refresh_token", "");
                if (accessToken.isEmpty()) throw new RuntimeException("No access_token returned.");

                Secrets.put(app, "oauth_access_" + serviceId, accessToken);
                if (!refreshToken.isEmpty()) {
                    Secrets.put(app, "oauth_refresh_" + serviceId, refreshToken);
                }
                if (!mcpUrl.isEmpty() && McpServers.addressOk(mcpUrl)) {
                    McpServers.S srv = McpServers.find(serviceId);
                    if (srv == null) srv = new McpServers.S(serviceId);
                    srv.url = mcpUrl;
                    srv.on = true;
                    McpServers.save(app, srv, accessToken);
                } else {
                    Secrets.put(app, McpServers.secretName(serviceId), accessToken);
                }
                prefs.edit().remove("pending_state").remove("pending_verifier").apply();
                a.runOnUiThread(() -> Toast.makeText(a, serviceId + " OAuth connected! ✓", Toast.LENGTH_LONG).show());
            } catch (Throwable e) {
                a.runOnUiThread(() -> Toast.makeText(a, "OAuth error: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "zero-oauth-exchange").start();
        return true;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
