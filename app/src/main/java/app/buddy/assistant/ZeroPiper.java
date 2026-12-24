package app.buddy.assistant;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Real local Piper TTS engine running inside Zero Linux (aarch64).
 * - Fetches the real official voice catalog from HuggingFace (rhasspy/piper-voices/voices.json).
 * - Downloads the real piper_linux_aarch64 binary + chosen .onnx neural voice with live MB/s progress.
 * - Verifies the Piper binary actually runs (never lies with a fake READY badge).
 * - NO espeak-ng / robotic fake fallback: ONLY real Piper neural speech or a clear error message.
 */
final class ZeroPiper {
    private static final String TAG = "ZeroPiper";
    private static final String ENGINE_URL =
            "https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_aarch64.tar.gz";
    private static final String CATALOG_URL =
            "https://huggingface.co/rhasspy/piper-voices/resolve/main/voices.json";

    static final class VoiceDef {
        final String id;
        final String name;
        final String subtitle;
        final String langCode; // e.g. "en_US", "en_GB", "hi_IN"
        final String quality;  // e.g. "medium", "high", "low"
        final String onnxUrl;
        final String jsonUrl;
        final String approxSize;
        final String demoText;

        VoiceDef(String id, String name, String subtitle, String langCode, String quality,
                 String onnxUrl, String jsonUrl, String approxSize, String demoText) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.langCode = langCode;
            this.quality = quality;
            this.onnxUrl = onnxUrl;
            this.jsonUrl = jsonUrl;
            this.approxSize = approxSize;
            this.demoText = demoText;
        }
    }

    /** Curated high-quality neural voices used as instant fallback before live catalog sync. */
    static final VoiceDef[] VOICES = {
            new VoiceDef(
                    "en_US-ryan-medium",
                    "Ryan (US Male)",
                    "Natural, clear, crisp American male • Default",
                    "en_US", "medium",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/en_US-ryan-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/en_US-ryan-medium.onnx.json",
                    "63 MB",
                    "Hi, I am Zero! How can I help you today?"
            ),
            new VoiceDef(
                    "en_US-lessac-high",
                    "Lessac (US Female • High)",
                    "Expressive, studio-quality human voice",
                    "en_US", "high",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/high/en_US-lessac-high.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/high/en_US-lessac-high.onnx.json",
                    "114 MB",
                    "Hi, I am Zero! How can I help you today?"
            ),
            new VoiceDef(
                    "en_US-amy-medium",
                    "Amy (US Female)",
                    "Warm, friendly American female voice",
                    "en_US", "medium",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/amy/medium/en_US-amy-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/amy/medium/en_US-amy-medium.onnx.json",
                    "63 MB",
                    "Hi, I am Zero! How can I help you today?"
            ),
            new VoiceDef(
                    "en_US-joe-medium",
                    "Joe (US Male)",
                    "Deep, calm American male narrator",
                    "en_US", "medium",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/joe/medium/en_US-joe-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/joe/medium/en_US-joe-medium.onnx.json",
                    "63 MB",
                    "Hi, I am Zero! How can I help you today?"
            ),
            new VoiceDef(
                    "en_GB-alan-medium",
                    "Alan (UK Male)",
                    "Smooth British male narrator voice",
                    "en_GB", "medium",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alan/medium/en_GB-alan-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alan/medium/en_GB-alan-medium.onnx.json",
                    "63 MB",
                    "Hello, I am Zero. Ready whenever you are."
            ),
            new VoiceDef(
                    "en_GB-alba-medium",
                    "Alba (UK Female)",
                    "Clear Scottish / UK female voice",
                    "en_GB", "medium",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alba/medium/en_GB-alba-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alba/medium/en_GB-alba-medium.onnx.json",
                    "63 MB",
                    "Hello, I am Zero. Ready whenever you are."
            ),
            new VoiceDef(
                    "hi_IN-pratham-medium",
                    "Pratham (Hindi Male)",
                    "Natural Indian Hindi male voice",
                    "hi_IN", "medium",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx.json",
                    "64 MB",
                    "नमस्ते, मैं ज़ीरो हूँ! आज मैं आपकी क्या मदद कर सकता हूँ?"
            ),
            new VoiceDef(
                    "hi_IN-priyamvada-medium",
                    "Priyamvada (Hindi Female)",
                    "Natural Indian Hindi female voice",
                    "hi_IN", "medium",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/priyamvada/medium/hi_IN-priyamvada-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/priyamvada/medium/hi_IN-priyamvada-medium.onnx.json",
                    "64 MB",
                    "नमस्ते, मैं ज़ीरो हूँ! आज मैं आपकी क्या मदद कर सकती हूँ?"
            ),
            new VoiceDef(
                    "hi_IN-rohan-medium",
                    "Rohan (Hindi Male)",
                    "Smooth Indian Hindi male voice",
                    "hi_IN", "medium",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/rohan/medium/hi_IN-rohan-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/rohan/medium/hi_IN-rohan-medium.onnx.json",
                    "64 MB",
                    "नमस्ते, मैं ज़ीरो हूँ! आज मैं आपकी क्या मदद कर सकता हूँ?"
            )
    };

    interface ProgressListener {
        void onProgress(String stepText, int percent, String speedText, String bytesText);
        void onDone();
        void onError(String message);
    }

    interface DemoListener {
        void onState(String status, boolean busy);
    }

    interface CatalogListener {
        void onCatalog(List<VoiceDef> voices, boolean fromNetwork, String error);
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService synthExec = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean busySpeaking = new AtomicBoolean(false);
    private static final AtomicBoolean installCancelled = new AtomicBoolean(false);
    private static volatile MediaPlayer player;
    private static volatile int playGen = 0;
    private static volatile String lastError = "";
    private static volatile List<VoiceDef> cachedCatalog = null;
    private static volatile Boolean engineWorksCache = null;

    private ZeroPiper() {}

    static List<VoiceDef> getKnownVoices(Context c) {
        if (cachedCatalog != null && !cachedCatalog.isEmpty()) return cachedCatalog;
        File f = catalogFile(c);
        if (f.isFile() && f.length() > 1000L) {
            try {
                List<VoiceDef> parsed = parseCatalogJson(readFileUtf8(f));
                if (!parsed.isEmpty()) {
                    cachedCatalog = parsed;
                    return parsed;
                }
            } catch (Throwable ignored) {}
        }
        List<VoiceDef> def = new ArrayList<>();
        Collections.addAll(def, VOICES);
        return def;
    }

    static VoiceDef findVoice(Context c, String id) {
        if (id != null) {
            for (VoiceDef v : getKnownVoices(c)) {
                if (v.id.equals(id)) return v;
            }
            for (VoiceDef v : VOICES) {
                if (v.id.equals(id)) return v;
            }
        }
        return VOICES[0];
    }

    static VoiceDef findVoice(String id) {
        if (id != null) {
            if (cachedCatalog != null) {
                for (VoiceDef v : cachedCatalog) {
                    if (v.id.equals(id)) return v;
                }
            }
            for (VoiceDef v : VOICES) {
                if (v.id.equals(id)) return v;
            }
        }
        return VOICES[0];
    }

    /** Fetch the real live Piper voice catalog from HuggingFace rhasspy/piper-voices/voices.json. */
    static void fetchCatalog(Context c, CatalogListener cb) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                String json = httpGetText(CATALOG_URL);
                List<VoiceDef> parsed = parseCatalogJson(json);
                if (parsed.isEmpty()) {
                    throw new IOException("Empty voice catalog returned from HuggingFace");
                }
                File f = catalogFile(app);
                File parent = f.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
                cachedCatalog = parsed;
                main.post(() -> cb.onCatalog(parsed, true, null));
            } catch (Throwable e) {
                Log.w(TAG, "Catalog fetch failed", e);
                List<VoiceDef> fallback = getKnownVoices(app);
                String err = e.getMessage() == null ? "Could not fetch voice list" : e.getMessage();
                main.post(() -> cb.onCatalog(fallback, false, err));
            }
        }, "zero-piper-catalog").start();
    }

    private static List<VoiceDef> parseCatalogJson(String json) {
        List<VoiceDef> out = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(json);
            Iterator<String> keys = root.keys();
            List<VoiceDef> priority = new ArrayList<>();
            List<VoiceDef> others = new ArrayList<>();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject o = root.optJSONObject(key);
                if (o == null) continue;
                String name = o.optString("name", key);
                String quality = o.optString("quality", "medium");
                JSONObject langObj = o.optJSONObject("language");
                String langCode = langObj != null ? langObj.optString("code", "en_US") : "en_US";
                String langName = langObj != null ? langObj.optString("name_english", langCode) : langCode;
                String country = langObj != null ? langObj.optString("country_english", "") : "";

                // Keep Hindi + English voices front and center (and skip x_low robotic voices)
                boolean isHi = langCode.startsWith("hi_");
                boolean isEn = langCode.startsWith("en_");
                if ("x_low".equals(quality) && !isHi) continue;

                JSONObject files = o.optJSONObject("files");
                if (files == null) continue;
                String onnxPath = null;
                String jsonPath = null;
                long onnxBytes = 0L;
                Iterator<String> fKeys = files.keys();
                while (fKeys.hasNext()) {
                    String fk = fKeys.next();
                    if (fk.endsWith(".onnx")) {
                        onnxPath = fk;
                        JSONObject meta = files.optJSONObject(fk);
                        if (meta != null) onnxBytes = meta.optLong("size_bytes", 0L);
                    } else if (fk.endsWith(".onnx.json")) {
                        jsonPath = fk;
                    }
                }
                if (onnxPath == null || jsonPath == null) continue;

                String prettyName = capitalize(name.replace('_', ' ')) + " ("
                        + (isHi ? "Hindi" : (langCode.equals("en_GB") ? "UK" : (langCode.equals("en_US") ? "US" : langName)))
                        + " • " + capitalize(quality) + ")";
                String subtitle = langName + (country.isEmpty() ? "" : " (" + country + ")")
                        + " • Real Piper Neural";
                String base = "https://huggingface.co/rhasspy/piper-voices/resolve/main/";
                String sizeTxt = onnxBytes > 0 ? Math.max(1, Math.round(onnxBytes / (1024.0 * 1024.0))) + " MB" : "~63 MB";
                String demo = isHi
                        ? "नमस्ते, मैं ज़ीरो हूँ! आज मैं आपकी क्या मदद कर सकता हूँ?"
                        : "Hi, I am Zero! How can I help you today?";
                VoiceDef vd = new VoiceDef(key, prettyName, subtitle, langCode, quality,
                        base + onnxPath, base + jsonPath, sizeTxt, demo);

                if (isHi || isEn) priority.add(vd);
                else others.add(vd);
            }
            // Sort Hindi and English medium/high first
            Collections.sort(priority, (a, b) -> {
                int sa = scoreVoice(a);
                int sb = scoreVoice(b);
                if (sa != sb) return Integer.compare(sa, sb);
                return a.name.compareToIgnoreCase(b.name);
            });
            out.addAll(priority);
            out.addAll(others);
        } catch (Throwable e) {
            Log.e(TAG, "Failed parsing Piper voices.json", e);
        }
        return out;
    }

    private static int scoreVoice(VoiceDef v) {
        if (v.id.equals("en_US-ryan-medium")) return 0;
        if (v.id.equals("en_US-lessac-high")) return 1;
        if (v.id.equals("hi_IN-pratham-medium")) return 2;
        if (v.id.equals("hi_IN-priyamvada-medium")) return 3;
        if (v.id.equals("hi_IN-rohan-medium")) return 4;
        if (v.id.equals("en_GB-alan-medium")) return 5;
        if (v.id.equals("en_US-amy-medium")) return 6;
        if (v.langCode.startsWith("hi_")) return 10;
        if ("high".equals(v.quality) && v.langCode.startsWith("en_")) return 15;
        if ("medium".equals(v.quality) && v.langCode.startsWith("en_")) return 20;
        return 30;
    }

    static File catalogFile(Context c) {
        return new File(Linux.root(c), "opt/piper/voices_catalog.json");
    }

    static File engineBin(Context c) {
        return new File(Linux.root(c), "opt/piper/piper");
    }

    static File voicesDir(Context c) {
        return new File(Linux.root(c), "opt/piper/voices");
    }

    static File voiceOnnx(Context c, String id) {
        return new File(voicesDir(c), id + ".onnx");
    }

    static File voiceJson(Context c, String id) {
        return new File(voicesDir(c), id + ".onnx.json");
    }

    static boolean isEngineInstalled(Context c) {
        File f = engineBin(c);
        return f.exists() && f.length() > 100_000L;
    }

    /** True only if the Piper binary actually executed cleanly during our last self-test. */
    static boolean isEngineVerified() {
        return Boolean.TRUE.equals(engineWorksCache);
    }

    static String lastError() {
        return lastError;
    }

    static boolean isVoiceInstalled(Context c, String id) {
        File onnx = voiceOnnx(c, id);
        File json = voiceJson(c, id);
        return onnx.exists() && onnx.length() > 1_000_000L && json.exists() && json.length() > 100L;
    }

    static boolean hasAnyVoice(Context c) {
        File dir = voicesDir(c);
        if (!dir.isDirectory()) return false;
        File[] files = dir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            if (f.getName().endsWith(".onnx") && f.length() > 1_000_000L) {
                String id = f.getName().substring(0, f.getName().length() - 5);
                if (isVoiceInstalled(c, id)) return true;
            }
        }
        return false;
    }

    static boolean isInstalled(Context c) {
        return Linux.installed(c) && isEngineInstalled(c) && hasAnyVoice(c);
    }

    static String activeVoiceId(Context c) {
        String pref = Prefs.piperVoice(c);
        if (isVoiceInstalled(c, pref)) return pref;
        File dir = voicesDir(c);
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().endsWith(".onnx") && f.length() > 1_000_000L) {
                    String id = f.getName().substring(0, f.getName().length() - 5);
                    if (isVoiceInstalled(c, id)) return id;
                }
            }
        }
        return VOICES[0].id;
    }

    static void cancelInstall() {
        installCancelled.set(true);
    }

    static boolean active() {
        return busySpeaking.get();
    }

    static void stop() {
        playGen++;
        busySpeaking.set(false);
        MediaPlayer mp = player;
        player = null;
        if (mp != null) {
            try { mp.stop(); } catch (Throwable ignored) {}
            try { mp.release(); } catch (Throwable ignored) {}
        }
    }

    /** Run a real self-test on /opt/piper/piper so we never pretend a broken binary is READY. */
    static void checkEngineHealth(Context c, Runnable onDone) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            if (!Linux.installed(app) || !isEngineInstalled(app)) {
                engineWorksCache = false;
                if (onDone != null) main.post(onDone);
                return;
            }
            String out = execSafe(app,
                    "LD_LIBRARY_PATH=/opt/piper /opt/piper/piper --version 2>&1 || LD_LIBRARY_PATH=/opt/piper /opt/piper/piper --help >/dev/null 2>&1; echo __RC__=$?",
                    20);
            boolean ok = out.contains("__RC__=0");
            engineWorksCache = ok;
            if (!ok) {
                lastError = "Piper binary cannot run on Alpine musl: " + trimShort(out.replace("__RC__=", "exit "));
                Log.e(TAG, lastError);
            } else {
                lastError = "";
            }
            if (onDone != null) main.post(onDone);
        }, "zero-piper-check").start();
    }

    static void installEngineAndVoice(Context c, String voiceId, ProgressListener cb) {
        final Context app = c.getApplicationContext();
        final VoiceDef voice = findVoice(app, voiceId);
        installCancelled.set(false);

        new Thread(() -> {
            try {
                if (!Linux.installed(app)) {
                    postErr(cb, "Zero Linux is not installed yet. Please open Settings and install Linux tools first.");
                    return;
                }

                // Step 1: Compatibility libraries in Alpine terminal (no espeak-ng fake voice!)
                postProg(cb, "Installing Piper runtime libraries…", 4, "", "");
                String depOut = execSafe(app, "apk add --no-cache gcompat libstdc++ libgcc libatomic 2>&1", 180);
                if (installCancelled.get()) {
                    postErr(cb, "Cancelled");
                    return;
                }
                Log.i(TAG, "apk deps: " + depOut);

                // Step 2: Download official Piper binary archive if missing
                if (!isEngineInstalled(app)) {
                    File optDir = new File(Linux.root(app), "opt");
                    if (!optDir.exists()) optDir.mkdirs();
                    File archive = new File(optDir, "piper_linux_aarch64.tar.gz");
                    downloadWithProgress(
                            ENGINE_URL,
                            archive,
                            "Downloading real Piper TTS engine…",
                            8, 42,
                            cb
                    );
                    if (installCancelled.get()) {
                        postErr(cb, "Cancelled");
                        return;
                    }

                    postProg(cb, "Extracting Piper engine…", 45, "", "");
                    String extOut = execSafe(app,
                            "mkdir -p /opt/piper/voices && tar -xzf /opt/piper_linux_aarch64.tar.gz -C /opt && chmod +x /opt/piper/piper && rm -f /opt/piper_linux_aarch64.tar.gz 2>&1",
                            120);
                    Log.i(TAG, "extract: " + extOut);
                    if (!isEngineInstalled(app)) {
                        postErr(cb, "Piper extraction failed: " + trimShort(extOut));
                        return;
                    }
                }

                // Verify the binary actually launches
                postProg(cb, "Verifying Piper neural runtime…", 47, "", "");
                String testOut = execSafe(app,
                        "LD_LIBRARY_PATH=/opt/piper /opt/piper/piper --version 2>&1 || LD_LIBRARY_PATH=/opt/piper /opt/piper/piper --help >/dev/null 2>&1; echo __RC__=$?",
                        20);
                engineWorksCache = testOut.contains("__RC__=0");
                if (!Boolean.TRUE.equals(engineWorksCache)) {
                    lastError = "Piper runtime error (glibc/musl): " + trimShort(testOut);
                    postErr(cb, lastError);
                    return;
                }

                // Step 3: Download chosen real HuggingFace neural voice (.onnx + .onnx.json)
                if (!isVoiceInstalled(app, voice.id)) {
                    downloadVoiceFiles(app, voice, 48, 98, cb);
                }

                if (installCancelled.get()) {
                    postErr(cb, "Cancelled");
                    return;
                }

                Prefs.setPiperVoice(app, voice.id);
                Prefs.setSpeechEngine(app, "piper");
                postProg(cb, "Real Piper TTS ready!", 100, "", "");
                main.post(cb::onDone);
            } catch (Throwable e) {
                Log.e(TAG, "Piper install failed", e);
                postErr(cb, e.getMessage() == null ? "Install failed" : e.getMessage());
            }
        }, "zero-piper-install").start();
    }

    static void downloadVoice(Context c, String voiceId, ProgressListener cb) {
        final Context app = c.getApplicationContext();
        final VoiceDef voice = findVoice(app, voiceId);
        installCancelled.set(false);
        new Thread(() -> {
            try {
                if (!isEngineInstalled(app)) {
                    installEngineAndVoice(app, voiceId, cb);
                    return;
                }
                downloadVoiceFiles(app, voice, 2, 98, cb);
                if (installCancelled.get()) {
                    postErr(cb, "Cancelled");
                    return;
                }
                Prefs.setPiperVoice(app, voice.id);
                Prefs.setSpeechEngine(app, "piper");
                postProg(cb, voice.name + " ready!", 100, "", "");
                main.post(cb::onDone);
            } catch (Throwable e) {
                Log.e(TAG, "Voice download failed", e);
                postErr(cb, e.getMessage() == null ? "Voice download failed" : e.getMessage());
            }
        }, "zero-piper-voice-dl").start();
    }

    static void deleteVoice(Context c, String voiceId) {
        File o = voiceOnnx(c, voiceId);
        File j = voiceJson(c, voiceId);
        if (o.exists()) o.delete();
        if (j.exists()) j.delete();
    }

    private static void downloadVoiceFiles(Context app, VoiceDef voice, int startPct, int endPct, ProgressListener cb) throws IOException {
        File dir = voicesDir(app);
        if (!dir.exists()) dir.mkdirs();

        File jsonDst = voiceJson(app, voice.id);
        postProg(cb, "Downloading " + voice.name + " config…", startPct, "", "");
        downloadWithProgress(voice.jsonUrl, jsonDst, "Downloading " + voice.name + " config…", startPct, startPct + 2, cb);

        File onnxDst = voiceOnnx(app, voice.id);
        downloadWithProgress(voice.onnxUrl, onnxDst, "Downloading " + voice.name + "…", startPct + 2, endPct, cb);
    }

    private static String httpGetText(String urlStr) throws IOException {
        String currentUrl = urlStr;
        HttpURLConnection conn = null;
        for (int hops = 0; hops < 8; hops++) {
            URL u = new URL(currentUrl);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(25_000);
            conn.setRequestProperty("User-Agent", "Zero-Android/1.0");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) throw new IOException("Empty redirect location");
                currentUrl = new URL(u, loc).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new IOException("HTTP " + code + " fetching voice catalog");
            }
            break;
        }
        if (conn == null) throw new IOException("Could not connect");
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private static String readFileUtf8(File f) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(f));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static void downloadWithProgress(
            String urlStr,
            File dst,
            String stepLabel,
            int startPct,
            int endPct,
            ProgressListener cb
    ) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File part = new File(parent, dst.getName() + ".part");
        if (part.exists()) part.delete();
        String currentUrl = urlStr;
        HttpURLConnection conn = null;

        for (int hops = 0; hops < 8; hops++) {
            URL u = new URL(currentUrl);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(20_000);
            conn.setReadTimeout(30_000);
            conn.setRequestProperty("User-Agent", "Zero-Android/1.0");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) throw new IOException("Empty redirect location");
                currentUrl = new URL(u, loc).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new IOException("HTTP " + code + " while downloading " + dst.getName());
            }
            break;
        }
        if (conn == null) throw new IOException("Could not connect");

        long total = conn.getContentLengthLong();
        byte[] buf = new byte[16 * 1024];
        long downloaded = 0L;
        long startNs = System.nanoTime();
        long lastUiMs = 0L;
        double emaSpeed = 0.0;
        long lastBytes = 0L;
        long lastSampleNs = startNs;

        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             FileOutputStream out = new FileOutputStream(part)) {
            int n;
            while ((n = in.read(buf)) != -1) {
                if (installCancelled.get()) {
                    throw new IOException("Download cancelled");
                }
                out.write(buf, 0, n);
                downloaded += n;

                long nowMs = System.currentTimeMillis();
                if (nowMs - lastUiMs >= 160 || (total > 0 && downloaded == total)) {
                    long nowNs = System.nanoTime();
                    double dt = Math.max(0.001, (nowNs - lastSampleNs) / 1e9);
                    double inst = (downloaded - lastBytes) / dt;
                    emaSpeed = emaSpeed == 0.0 ? inst : (emaSpeed * 0.65 + inst * 0.35);
                    lastBytes = downloaded;
                    lastSampleNs = nowNs;
                    lastUiMs = nowMs;

                    int pct;
                    if (total > 0) {
                        pct = startPct + (int) Math.round((endPct - startPct) * (downloaded / (double) total));
                    } else {
                        pct = Math.min(endPct - 1, startPct + 5);
                    }
                    String spd = formatSpeed(emaSpeed);
                    String bytesTxt = total > 0
                            ? formatMb(downloaded) + " / " + formatMb(total)
                            : formatMb(downloaded);
                    postProg(cb, stepLabel, pct, spd, bytesTxt);
                }
            }
            out.flush();
        } finally {
            conn.disconnect();
        }

        if (dst.exists()) dst.delete();
        if (!part.renameTo(dst)) {
            try (InputStream in = new BufferedInputStream(new FileInputStream(part));
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] cp = new byte[16 * 1024];
                int r;
                while ((r = in.read(cp)) != -1) out.write(cp, 0, r);
                out.flush();
            } finally {
                part.delete();
            }
            if (!dst.exists() || dst.length() == 0) {
                throw new IOException("Failed to save " + dst.getName() + " (" + dst.getAbsolutePath() + ")");
            }
        }
    }

    static void speak(Context c, String text, java.util.function.Consumer<String> onFallback) {
        if (text == null || text.trim().isEmpty()) return;
        final Context app = c.getApplicationContext();
        if (!isInstalled(app)) {
            if (onFallback != null) onFallback.accept(text);
            return;
        }
        final int gen = ++playGen;
        busySpeaking.set(true);
        final String voiceId = activeVoiceId(app);
        synthExec.execute(() -> {
            File wav = synthesizeToWav(app, voiceId, text);
            if (gen != playGen) return;
            if (wav == null || !wav.exists() || wav.length() < 44) {
                busySpeaking.set(false);
                if (onFallback != null) main.post(() -> onFallback.accept(text));
                return;
            }
            playWav(wav, gen, null);
        });
    }

    static void demo(Context c, String voiceId, String sampleText, DemoListener listener) {
        final Context app = c.getApplicationContext();
        if (!isEngineInstalled(app) || !isVoiceInstalled(app, voiceId)) {
            if (listener != null) main.post(() -> listener.onState("Download this voice first", false));
            return;
        }
        stop();
        final int gen = ++playGen;
        busySpeaking.set(true);
        final VoiceDef def = findVoice(app, voiceId);
        final String line = (sampleText != null && !sampleText.trim().isEmpty()) ? sampleText.trim() : def.demoText;
        if (listener != null) main.post(() -> listener.onState("Generating real Piper voice (" + def.name + ")…", true));
        synthExec.execute(() -> {
            File wav = synthesizeToWav(app, voiceId, line);
            if (gen != playGen) return;
            if (wav == null || !wav.exists() || wav.length() < 44) {
                busySpeaking.set(false);
                String reason = lastError.isEmpty() ? "Piper synthesis failed" : trimShort(lastError);
                if (listener != null) main.post(() -> listener.onState("Piper error: " + reason, false));
                return;
            }
            if (listener != null) main.post(() -> listener.onState("Playing real voice: " + def.name, true));
            playWav(wav, gen, () -> {
                if (listener != null) main.post(() -> listener.onState("Ready • Real Piper neural audio", false));
            });
        });
    }

    /**
     * Synthesize speech using ONLY the real Piper neural binary + downloaded .onnx voice model.
     * NO fake espeak-ng fallback! If Piper fails, returns null and sets lastError.
     */
    private static File synthesizeToWav(Context app, String voiceId, String text) {
        lastError = "";
        try {
            File tmpDir = new File(Linux.root(app), "tmp");
            if (!tmpDir.exists()) tmpDir.mkdirs();
            File outWav = new File(tmpDir, "zero_piper_out.wav");
            if (outWav.exists()) outWav.delete();
            File vOnnx = voiceOnnx(app, voiceId);
            File vJson = voiceJson(app, voiceId);
            if (!vOnnx.isFile() || vOnnx.length() < 1_000_000L || !vJson.isFile() || vJson.length() < 100L) {
                lastError = "Voice model missing or incomplete — re-download " + voiceId + ".";
                return null;
            }
            String modelPath = "/opt/piper/voices/" + voiceId + ".onnx";
            String configPath = "/opt/piper/voices/" + voiceId + ".onnx.json";
            String shCmd = "cd /opt/piper && LC_ALL=C LANG=C OMP_NUM_THREADS=2 MALLOC_ARENA_MAX=1 "
                    + "LD_LIBRARY_PATH=/opt/piper /opt/piper/piper"
                    + " --model " + modelPath
                    + " --config " + configPath
                    + " --espeak_data /opt/piper/espeak-ng-data"
                    + " --noise_scale 0.667 --length_scale 1.0 --noise_w 0.8"
                    + " --output_file /tmp/zero_piper_out.wav";
            ProcessBuilder pb = Linux.builder(app, "/bin/sh", "-c", shCmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            try (OutputStream os = p.getOutputStream()) {
                os.write((text.trim() + "\n").getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            ByteArrayOutputStream logOut = new ByteArrayOutputStream();
            try (InputStream is = p.getInputStream()) {
                byte[] b = new byte[1024];
                int n;
                while ((n = is.read(b)) != -1) {
                    if (logOut.size() < 4096) logOut.write(b, 0, n);
                }
            }
            int code = p.waitFor();
            String outStr = logOut.toString("UTF-8").trim();
            if (code == 0 && outWav.exists() && outWav.length() >= 44) {
                engineWorksCache = true;
                return outWav;
            }
            engineWorksCache = false;
            lastError = outStr.isEmpty() ? ("Piper exited with code " + code) : outStr;
            Log.e(TAG, "Real Piper failed (NO espeak fallback): " + lastError);
            return null;
        } catch (Throwable e) {
            engineWorksCache = false;
            lastError = e.getMessage() == null ? e.toString() : e.getMessage();
            Log.e(TAG, "Piper synthesize error", e);
            return null;
        }
    }

    private static void playWav(File wav, int gen, Runnable onFinished) {
        main.post(() -> {
            if (gen != playGen) return;
            try {
                MediaPlayer mp = new MediaPlayer();
                player = mp;
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
                mp.setDataSource(wav.getAbsolutePath());
                mp.setOnCompletionListener(m -> {
                    if (player == m) player = null;
                    busySpeaking.set(false);
                    try { m.release(); } catch (Throwable ignored) {}
                    if (onFinished != null) onFinished.run();
                });
                mp.setOnErrorListener((m, what, extra) -> {
                    if (player == m) player = null;
                    busySpeaking.set(false);
                    try { m.release(); } catch (Throwable ignored) {}
                    if (onFinished != null) onFinished.run();
                    return true;
                });
                mp.prepareAsync();
                mp.setOnPreparedListener(m -> {
                    if (gen != playGen) {
                        try { m.release(); } catch (Throwable ignored) {}
                        return;
                    }
                    m.start();
                });
            } catch (Throwable e) {
                Log.e(TAG, "MediaPlayer error", e);
                busySpeaking.set(false);
                if (onFinished != null) onFinished.run();
            }
        });
    }

    private static String execSafe(Context c, String cmd, int timeoutSec) {
        try {
            return Linux.exec(c, cmd, timeoutSec);
        } catch (Exception e) {
            return "ERROR: " + (e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private static void postProg(ProgressListener cb, String step, int pct, String speed, String bytes) {
        if (cb == null) return;
        int clamped = Math.max(0, Math.min(100, pct));
        main.post(() -> cb.onProgress(step, clamped, speed, bytes));
    }

    private static void postErr(ProgressListener cb, String msg) {
        if (cb == null) return;
        main.post(() -> cb.onError(msg));
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    private static String formatMb(long bytes) {
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static String formatSpeed(double bytesPerSec) {
        if (bytesPerSec >= 1024 * 1024) {
            return String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.0f KB/s", Math.max(1.0, bytesPerSec / 1024.0));
    }

    private static String trimShort(String s) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > 180 ? s.substring(0, 180) : s;
    }
}
