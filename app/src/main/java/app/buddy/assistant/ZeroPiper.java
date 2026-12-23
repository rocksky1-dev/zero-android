package app.buddy.assistant;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Local Piper TTS engine running inside Zero Linux (Alpine aarch64).
 * - Downloads the official piper_linux_aarch64 binary + HuggingFace ONNX voices
 *   with live MB/s speed, byte progress, and percentage reporting.
 * - Sets up compatibility libraries (gcompat, libstdc++, libgcc) in the terminal.
 * - Synthesizes natural neural speech to WAV and plays it via MediaPlayer.
 */
final class ZeroPiper {
    private static final String TAG = "ZeroPiper";
    private static final String ENGINE_URL =
            "https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_aarch64.tar.gz";

    static final class VoiceDef {
        final String id;
        final String name;
        final String subtitle;
        final String onnxUrl;
        final String jsonUrl;
        final String approxSize;

        VoiceDef(String id, String name, String subtitle, String onnxUrl, String jsonUrl, String approxSize) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.onnxUrl = onnxUrl;
            this.jsonUrl = jsonUrl;
            this.approxSize = approxSize;
        }
    }

    static final VoiceDef[] VOICES = {
            new VoiceDef(
                    "en_US-ryan-medium",
                    "Ryan (US Male)",
                    "Natural, clear, crisp male voice • Default",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/en_US-ryan-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/en_US-ryan-medium.onnx.json",
                    "63 MB"
            ),
            new VoiceDef(
                    "en_GB-alan-medium",
                    "Alan (UK Male)",
                    "Smooth British male narrator voice",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alan/medium/en_GB-alan-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alan/medium/en_GB-alan-medium.onnx.json",
                    "63 MB"
            ),
            new VoiceDef(
                    "hi_IN-pratham-medium",
                    "Pratham (Hindi Male)",
                    "Natural Indian Hindi male voice",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx",
                    "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx.json",
                    "64 MB"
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

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService synthExec = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean busySpeaking = new AtomicBoolean(false);
    private static final AtomicBoolean installCancelled = new AtomicBoolean(false);
    private static volatile MediaPlayer player;
    private static volatile int playGen = 0;
    private static volatile String lastError = "";

    private ZeroPiper() {}

    static VoiceDef findVoice(String id) {
        if (id != null) {
            for (VoiceDef v : VOICES) {
                if (v.id.equals(id)) return v;
            }
        }
        return VOICES[0];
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

    static boolean isVoiceInstalled(Context c, String id) {
        File onnx = voiceOnnx(c, id);
        File json = voiceJson(c, id);
        return onnx.exists() && onnx.length() > 1_000_000L && json.exists() && json.length() > 100L;
    }

    static boolean hasAnyVoice(Context c) {
        for (VoiceDef v : VOICES) {
            if (isVoiceInstalled(c, v.id)) return true;
        }
        return false;
    }

    static boolean isInstalled(Context c) {
        return Linux.installed(c) && isEngineInstalled(c) && hasAnyVoice(c);
    }

    static String activeVoiceId(Context c) {
        String pref = Prefs.piperVoice(c);
        if (isVoiceInstalled(c, pref)) return pref;
        for (VoiceDef v : VOICES) {
            if (isVoiceInstalled(c, v.id)) return v.id;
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

    static void installEngineAndVoice(Context c, String voiceId, ProgressListener cb) {
        final Context app = c.getApplicationContext();
        final VoiceDef voice = findVoice(voiceId);
        installCancelled.set(false);

        new Thread(() -> {
            try {
                if (!Linux.installed(app)) {
                    postErr(cb, "Zero Linux is not installed yet. Please open Settings and install Linux tools first.");
                    return;
                }

                // Step 1: Compatibility libraries in Alpine terminal
                postProg(cb, "Setting up Linux terminal dependencies…", 4, "", "");
                String depOut = execSafe(app, "apk add --no-cache gcompat libstdc++ libgcc libatomic espeak-ng 2>&1", 180);
                if (installCancelled.get()) {
                    postErr(cb, "Cancelled");
                    return;
                }
                Log.i(TAG, "apk deps: " + depOut);

                // Step 2: Download Piper binary archive if missing
                if (!isEngineInstalled(app)) {
                    File optDir = new File(Linux.root(app), "opt");
                    if (!optDir.exists()) optDir.mkdirs();
                    File archive = new File(optDir, "piper_linux_aarch64.tar.gz");
                    downloadWithProgress(
                            ENGINE_URL,
                            archive,
                            "Downloading Piper TTS engine…",
                            8, 42,
                            cb
                    );
                    if (installCancelled.get()) {
                        postErr(cb, "Cancelled");
                        return;
                    }

                    postProg(cb, "Extracting Piper engine in terminal…", 45, "", "");
                    String extOut = execSafe(app,
                            "mkdir -p /opt/piper/voices && tar -xzf /opt/piper_linux_aarch64.tar.gz -C /opt && chmod +x /opt/piper/piper && rm -f /opt/piper_linux_aarch64.tar.gz 2>&1",
                            120);
                    Log.i(TAG, "extract: " + extOut);
                    if (!isEngineInstalled(app)) {
                        postErr(cb, "Piper extraction failed: " + trimShort(extOut));
                        return;
                    }
                }

                // Step 3: Download chosen voice (.onnx + .onnx.json)
                if (!isVoiceInstalled(app, voice.id)) {
                    downloadVoiceFiles(app, voice, 48, 98, cb);
                }

                if (installCancelled.get()) {
                    postErr(cb, "Cancelled");
                    return;
                }

                Prefs.setPiperVoice(app, voice.id);
                Prefs.setSpeechEngine(app, "piper");
                postProg(cb, "Piper TTS ready!", 100, "", "");
                main.post(cb::onDone);
            } catch (Throwable e) {
                Log.e(TAG, "Piper install failed", e);
                postErr(cb, e.getMessage() == null ? "Install failed" : e.getMessage());
            }
        }, "zero-piper-install").start();
    }

    static void downloadVoice(Context c, String voiceId, ProgressListener cb) {
        final Context app = c.getApplicationContext();
        final VoiceDef voice = findVoice(voiceId);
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

    private static void downloadVoiceFiles(Context app, VoiceDef voice, int startPct, int endPct, ProgressListener cb) throws IOException {
        File dir = voicesDir(app);
        if (!dir.exists()) dir.mkdirs();

        File jsonDst = voiceJson(app, voice.id);
        postProg(cb, "Downloading " + voice.name + " config…", startPct, "", "");
        downloadWithProgress(voice.jsonUrl, jsonDst, "Downloading " + voice.name + " config…", startPct, startPct + 2, cb);

        File onnxDst = voiceOnnx(app, voice.id);
        downloadWithProgress(voice.onnxUrl, onnxDst, "Downloading " + voice.name + "…", startPct + 2, endPct, cb);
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
            try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(part));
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
        if (listener != null) main.post(() -> listener.onState("Generating demo…", true));
        synthExec.execute(() -> {
            File wav = synthesizeToWav(app, voiceId, sampleText);
            if (gen != playGen) return;
            if (wav == null || !wav.exists() || wav.length() < 44) {
                busySpeaking.set(false);
                String reason = lastError.isEmpty() ? "Demo failed" : trimShort(lastError);
                if (listener != null) main.post(() -> listener.onState("Demo error: " + reason, false));
                return;
            }
            if (listener != null) main.post(() -> listener.onState("Playing: \"" + sampleText + "\"", true));
            playWav(wav, gen, () -> {
                if (listener != null) main.post(() -> listener.onState("Ready", false));
            });
        });
    }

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
                lastError = "Voice model file missing or incomplete — re-download voice.";
                return null;
            }
            String modelPath = "/opt/piper/voices/" + voiceId + ".onnx";
            String configPath = "/opt/piper/voices/" + voiceId + ".onnx.json";
            String shCmd = "cd /opt/piper && LC_ALL=C LANG=C OMP_NUM_THREADS=1 MALLOC_ARENA_MAX=1 "
                    + "ORT_DISABLE_ALL_OPTIMIZATIONS=1 LD_LIBRARY_PATH=/opt/piper /opt/piper/piper"
                    + " --model " + modelPath
                    + " --config " + configPath
                    + " --espeak_data /opt/piper/espeak-ng-data"
                    + " --output_file /tmp/zero_piper_out.wav";
            ProcessBuilder pb = Linux.builder(app, "/bin/sh", "-c", shCmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            try (OutputStream os = p.getOutputStream()) {
                os.write((text.trim() + "\n").getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            java.io.ByteArrayOutputStream logOut = new java.io.ByteArrayOutputStream();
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
                return outWav;
            }
            // Fallback: Alpine native espeak-ng when glibc ONNX Runtime hits Ort::Exception under proot/gcompat
            Log.w(TAG, "Piper failed (" + code + "): " + outStr + " — trying native espeak-ng fallback");
            String espeakLang = voiceId.startsWith("hi_") ? "hi" : (voiceId.startsWith("en_GB") ? "en-gb" : "en-us");
            String safeText = text.trim().replace("'", "'\\''");
            String fallbackCmd = "(command -v espeak-ng >/dev/null || apk add --no-cache -q espeak-ng >/dev/null 2>&1) "
                    + "&& espeak-ng -v " + espeakLang + " -s 160 -w /tmp/zero_piper_out.wav '" + safeText + "'";
            String fbOut = execSafe(app, fallbackCmd, 60);
            if (outWav.exists() && outWav.length() >= 44) {
                return outWav;
            }
            lastError = (outStr.isEmpty() ? ("exit " + code) : outStr)
                    + (fbOut.isEmpty() ? "" : " | fallback: " + fbOut);
            return null;
        } catch (Throwable e) {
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
        return s.length() > 160 ? s.substring(0, 160) : s;
    }
}
