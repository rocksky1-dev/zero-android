package app.buddy.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Gemini Live (gemini-live-1) real-time session engine for Zero.
 * - Silent raw AudioRecord (16kHz PCM16 LE, ZERO Android mic beep/SFX!)
 * - Natural Male Voice playback (AudioTrack 24kHz PCM16 LE)
 * - Automatic 1 FPS JPEG screen streaming via BuddyService
 * - Live tool/function calling bridged directly to Zero's phone tools
 */
final class ZeroLive {
    interface Listener {
        void onConnected();
        void onSpeakingChanged(boolean speaking);
        void onTranscript(String text, boolean isModel);
        void onToolAction(String name, String displayLabel);
        void onAutoMinimizeForPhoneAction(String name, String displayLabel);
        void onScreenPreview(Bitmap bmp, String statusText);
        void onError(String message);
        void onDisconnected();
    }

    static final String[] MALE_VOICES = {"Charon", "Puck", "Fenrir", "Orus"};
    static final String[] LIVE_MODELS = {"gemini-live-1", "gemini-4-live", "gemini-live-duplex-1"};

    private static final String TAG = "ZeroLive";
    private static volatile ZeroLive activeInstance;

    static void stopActiveIfAny() {
        ZeroLive z = activeInstance;
        if (z != null) z.stop();
    }
    private static final int IN_RATE = 16000;
    private static final int OUT_RATE = 24000;

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService toolExec = Executors.newSingleThreadExecutor();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean micOn = new AtomicBoolean(true);
    private final AtomicBoolean screenShareOn = new AtomicBoolean(false);
    private final AtomicBoolean phoneActionsOn = new AtomicBoolean(true);
    private final AtomicBoolean speaking = new AtomicBoolean(false);
    private final AtomicBoolean wakeFrame = new AtomicBoolean(false);
    private final AtomicLong lastAudioOutMs = new AtomicLong(0);

    private volatile Listener listener;
    private volatile ZeroLiveWs ws;
    private AudioRecord recorder;
    private AcousticEchoCanceler aec;
    private AudioTrack player;
    private volatile Thread micThread;
    private volatile Thread screenThread;
    private volatile Thread speakWatcher;
    private boolean autoMinimizedThisSession = false;
    private String lastLegend = "";

    ZeroLive(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    void setListener(Listener l) {
        this.listener = l;
    }

    boolean isRunning() {
        return running.get();
    }

    boolean isMicOn() {
        return micOn.get();
    }

    boolean isScreenShareOn() {
        return screenShareOn.get();
    }

    /** Completely silent mic mute/unmute (zero Android system tone/SFX). */
    void setMicOn(boolean on) {
        micOn.set(on);
    }

    void setScreenShareOn(boolean on) {
        screenShareOn.set(on);
        if (on && running.get()) {
            wakeFrame.set(true);
            startScreenLoop();
        }
        if (!on) autoMinimizedThisSession = false;
    }

    void start(String apiKey, String model, String voice, boolean shareScreen, boolean allowActions) {
        if (running.getAndSet(true)) return;
        activeInstance = this;
        ZeroLiveService.start(ctx);
        this.screenShareOn.set(shareScreen);
        this.phoneActionsOn.set(allowActions);
        this.autoMinimizedThisSession = false;
        this.lastLegend = "";

        String chosenModel = (model == null || model.trim().isEmpty()) ? "gemini-live-1" : model.trim();
        String chosenVoice = (voice == null || voice.trim().isEmpty()) ? "Charon" : voice.trim();
        String url = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=" + apiKey.trim();

        startAudioPlayer();

        ws = new ZeroLiveWs(url, new ZeroLiveWs.Listener() {
            @Override
            public void onOpen() {
                sendSetup(chosenModel, chosenVoice);
            }

            @Override
            public void onMessage(String text) {
                handleServerMessage(text);
            }

            @Override
            public void onClosed(int code, String reason) {
                stopInternal(false);
                if (code != 1000 && reason != null && !reason.isEmpty()) {
                    emitError(reason);
                }
                main.post(() -> {
                    if (listener != null) listener.onDisconnected();
                });
            }

            @Override
            public void onError(Throwable t) {
                Log.e(TAG, "WS error", t);
                String msg = t == null || t.getMessage() == null ? "Connection failed" : t.getMessage();
                stopInternal(false);
                emitError(msg);
                main.post(() -> {
                    if (listener != null) listener.onDisconnected();
                });
            }
        });
        ws.connect();
    }

    void sendUserText(String text) {
        ZeroLiveWs w = ws;
        if (!running.get() || w == null || !w.isOpen() || text == null || text.trim().isEmpty()) return;
        try {
            JSONObject msg = new JSONObject()
                    .put("clientContent", new JSONObject()
                            .put("turns", new JSONArray()
                                    .put(new JSONObject()
                                            .put("role", "user")
                                            .put("parts", new JSONArray()
                                                    .put(new JSONObject().put("text", text.trim())))))
                            .put("turnComplete", true));
            w.sendText(msg.toString());
        } catch (Throwable ignored) {
        }
    }

    void stop() {
        stopInternal(true);
        main.post(() -> {
            if (listener != null) listener.onDisconnected();
        });
    }

    private void stopInternal(boolean closeWs) {
        if (!running.getAndSet(false)) return;
        if (closeWs && ws != null) {
            try { ws.close(1000, "User ended"); } catch (Throwable ignored) {}
        }
        ws = null;
        if (micThread != null) { micThread.interrupt(); micThread = null; }
        if (screenThread != null) { screenThread.interrupt(); screenThread = null; }
        if (speakWatcher != null) { speakWatcher.interrupt(); speakWatcher = null; }
        try {
            if (aec != null) { aec.release(); aec = null; }
        } catch (Throwable ignored) {}
        try {
            if (recorder != null) {
                recorder.stop();
                recorder.release();
                recorder = null;
            }
        } catch (Throwable ignored) {}
        try {
            if (player != null) {
                player.pause();
                player.flush();
                player.release();
                player = null;
            }
        } catch (Throwable ignored) {}
        setSpeaking(false);
        ZeroLiveOverlay.hide();
        ZeroLiveService.stop(ctx);
        if (activeInstance == this) activeInstance = null;
    }

    private void sendSetup(String model, String voice) {
        try {
            String modelPath = model.startsWith("models/") ? model : "models/" + model;
            JSONObject speechCfg = new JSONObject()
                    .put("voiceConfig", new JSONObject()
                            .put("prebuiltVoiceConfig", new JSONObject()
                                    .put("voiceName", voice)));
            JSONObject genCfg = new JSONObject()
                    .put("responseModalities", new JSONArray().put("AUDIO"))
                    .put("speechConfig", speechCfg);

            String sysText = "You are Zero, a confident, ultra-fast, sharp AI voice & phone-control assistant made by SHIVAM. Speak boldly, clearly, and naturally with zero hesitation. "
                    + "Speak naturally and concisely in the user's language (Hindi, Hinglish, or English). "
                    + "Never call yourself Buddy or Gemini. If asked who made you, say: Made by SHIVAM. "
                    + "DEFAULT MODE IS CASUAL VOICE CHAT: Do NOT enter agentic mode, do NOT call phone or screen tools, and do NOT act like you are watching the screen during normal conversation. "
                    + "ONLY when the user explicitly asks to open an app, tap, type, scroll, search YouTube/Google, change settings, or read/check something on their phone, "
                    + "immediately call the matching phone tool (open_app, tap_element, youtube_search, google_search, open_settings, read_screen, tap, type_text, scroll, swipe, press, list_apps, open_url). "
                    + "IMPORTANT FOR 100% TAP ACCURACY: Every screen frame sent to you has invisible blue numbered badges [1], [2], [3]... drawn on clickable buttons (the user does NOT see these numbers). ALWAYS prefer tap_element(id) with the exact badge number instead of guessing x,y coordinates! "
                    + "Before paying money, sending a message, or deleting something, ask the user briefly out loud first.";

            JSONObject setup = new JSONObject()
                    .put("model", modelPath)
                    .put("generationConfig", genCfg)
                    .put("outputAudioTranscription", new JSONObject())
                    .put("inputAudioTranscription", new JSONObject())
                    .put("systemInstruction", new JSONObject()
                            .put("parts", new JSONArray().put(new JSONObject().put("text", sysText))));

            if (phoneActionsOn.get()) {
                setup.put("tools", new JSONArray().put(new JSONObject().put("functionDeclarations", phoneToolDeclarations())));
            }

            ws.sendText(new JSONObject().put("setup", setup).toString());
        } catch (Throwable e) {
            emitError("Setup failed: " + e.getMessage());
        }
    }

    private JSONArray phoneToolDeclarations() throws org.json.JSONException {
        JSONArray arr = new JSONArray();
        arr.put(fn("open_app", "Open an installed Android app by name (e.g. WhatsApp, YouTube, Settings).",
                new JSONObject().put("app", prop("string", "App name or package name")), new String[]{"app"}));
        arr.put(fn("read_screen", "Read visible text and UI elements on the current phone screen.",
                new JSONObject(), new String[]{}));
        arr.put(fn("tap_element", "Tap an interactive screen element with 100% accuracy using its numbered badge ID [1], [2], [3]... shown on the screen frame. ALWAYS prefer this over guessing coordinates.",
                new JSONObject().put("id", prop("integer", "Element badge number from the screen frame (e.g. 1, 2, 3)")), new String[]{"id"}));
        arr.put(fn("tap", "Fallback: tap a visible button/label or x,y coordinate on the phone screen.",
                new JSONObject()
                        .put("text", prop("string", "Visible label or button text to tap"))
                        .put("x", prop("number", "X coordinate in pixels (optional)"))
                        .put("y", prop("number", "Y coordinate in pixels (optional)")), new String[]{}));
        arr.put(fn("type_text", "Type text into the focused input field on screen.",
                new JSONObject().put("text", prop("string", "Text to type")), new String[]{"text"}));
        arr.put(fn("scroll", "Scroll the current screen up or down.",
                new JSONObject().put("direction", prop("string", "up or down")), new String[]{"direction"}));
        arr.put(fn("press", "Press a system navigation button: back, home, recents, or notifications.",
                new JSONObject().put("button", prop("string", "back, home, recents, or notifications")), new String[]{"button"}));
        arr.put(fn("list_apps", "List installed apps on the phone.", new JSONObject(), new String[]{}));
        arr.put(fn("open_url", "Open a URL in the browser.",
                new JSONObject().put("url", prop("string", "Full https URL")), new String[]{"url"}));
        arr.put(fn("youtube_search", "Instantly open YouTube search results for a query in 1 step.",
                new JSONObject().put("query", prop("string", "Search query for YouTube")), new String[]{"query"}));
        arr.put(fn("long_press", "Long press a label or x,y coordinate on screen.",
                new JSONObject()
                        .put("text", prop("string", "Label to long press"))
                        .put("x", prop("number", "X coordinate"))
                        .put("y", prop("number", "Y coordinate")), new String[]{}));
        arr.put(fn("swipe", "Swipe between two coordinates on screen.",
                new JSONObject()
                        .put("from_x", prop("number", "Start X"))
                        .put("from_y", prop("number", "Start Y"))
                        .put("to_x", prop("number", "End X"))
                        .put("to_y", prop("number", "End Y")), new String[]{"from_x", "from_y", "to_x", "to_y"}));
        arr.put(fn("google_search", "Instantly search Google in the browser in 1 step.",
                new JSONObject().put("query", prop("string", "Google search query")), new String[]{"query"}));
        arr.put(fn("open_settings", "Open an Android settings page: main, wifi, bluetooth, display, sound, battery.",
                new JSONObject().put("page", prop("string", "Settings page name")), new String[]{"page"}));
        arr.put(fn("device_status", "Get phone battery, storage, and network status instantly.",
                new JSONObject(), new String[]{}));
        arr.put(fn("set_alarm", "Set an alarm on the phone.",
                new JSONObject().put("hour", prop("number", "Hour 0-23")).put("minute", prop("number", "Minute 0-59")).put("label", prop("string", "Optional label")), new String[]{"hour", "minute"}));
        arr.put(fn("set_timer", "Set a countdown timer in seconds.",
                new JSONObject().put("seconds", prop("number", "Duration in seconds")).put("label", prop("string", "Optional label")), new String[]{"seconds"}));
        arr.put(fn("wait_for", "Wait until specific text appears on screen.",
                new JSONObject().put("text", prop("string", "Text to wait for")), new String[]{"text"}));
        arr.put(fn("run_shell", "Run a Linux/Python terminal command inside Zero Linux (full normal AI access).",
                new JSONObject().put("command", prop("string", "Shell command to run")), new String[]{"command"}));
        arr.put(fn("screenshot", "Take a full-screen snapshot of the phone.",
                new JSONObject(), new String[]{}));
        arr.put(fn("read_notifications", "Read current Android notifications.",
                new JSONObject(), new String[]{}));
        arr.put(fn("calendar_events", "List upcoming calendar events.",
                new JSONObject(), new String[]{}));
        arr.put(fn("clipboard", "Read or copy text to the phone clipboard.",
                new JSONObject().put("text", prop("string", "Optional text to copy; omit to read")), new String[]{}));
        return arr;
    }

    private static JSONObject prop(String type, String desc) throws org.json.JSONException {
        return new JSONObject().put("type", type).put("description", desc);
    }

    private static JSONObject fn(String name, String desc, JSONObject props, String[] req) throws org.json.JSONException {
        JSONObject params = new JSONObject().put("type", "OBJECT").put("properties", props);
        if (req.length > 0) {
            JSONArray r = new JSONArray();
            for (String s : req) r.put(s);
            params.put("required", r);
        }
        return new JSONObject().put("name", name).put("description", desc).put("parameters", params);
    }

    private void handleServerMessage(String raw) {
        try {
            JSONObject obj = new JSONObject(raw);
            if (obj.has("setupComplete")) {
                startMicLoop();
                startSpeakWatcher();
                if (screenShareOn.get()) startScreenLoop();
                main.post(() -> {
                    if (listener != null) listener.onConnected();
                });
                return;
            }
            if (obj.has("error")) {
                JSONObject err = obj.optJSONObject("error");
                emitError(err == null ? "Live API error" : err.optString("message", "Live API error"));
                return;
            }
            JSONObject sc = obj.optJSONObject("serverContent");
            if (sc != null) {
                JSONObject mt = sc.optJSONObject("modelTurn");
                if (mt != null) {
                    JSONArray parts = mt.optJSONArray("parts");
                    if (parts != null) {
                        for (int i = 0; i < parts.length(); i++) {
                            JSONObject p = parts.optJSONObject(i);
                            if (p == null) continue;
                            JSONObject inline = p.optJSONObject("inlineData");
                            if (inline != null && inline.optString("mimeType").startsWith("audio/pcm")) {
                                byte[] pcm = Base64.decode(inline.optString("data"), Base64.DEFAULT);
                                playPcm(pcm);
                            }
                            String txt = p.optString("text", "");
                            if (!txt.isEmpty()) emitTranscript(txt, true);
                        }
                    }
                }
                JSONObject ot = sc.optJSONObject("outputTranscription");
                if (ot != null) {
                    String txt = ot.optString("text", "");
                    if (!txt.isEmpty()) emitTranscript(txt, true);
                }
                JSONObject it = sc.optJSONObject("inputTranscription");
                if (it != null) {
                    String txt = it.optString("text", "");
                    if (!txt.isEmpty()) emitTranscript(txt, false);
                }
                if (sc.optBoolean("interrupted", false)) {
                    try {
                        if (player != null) player.flush();
                    } catch (Throwable ignored) {}
                    setSpeaking(false);
                }
            }
            JSONObject tc = obj.optJSONObject("toolCall");
            if (tc != null) {
                JSONArray fcs = tc.optJSONArray("functionCalls");
                if (fcs != null && fcs.length() > 0) {
                    handleFunctionCalls(fcs);
                }
            }
        } catch (Throwable e) {
            Log.e(TAG, "Parse error", e);
        }
    }

    private void handleFunctionCalls(JSONArray fcs) {
        toolExec.execute(() -> {
            JSONArray responses = new JSONArray();
            for (int i = 0; i < fcs.length(); i++) {
                JSONObject fc = fcs.optJSONObject(i);
                if (fc == null) continue;
                String id = fc.optString("id", "");
                String name = fc.optString("name", "");
                JSONObject args = fc.optJSONObject("args");
                if (args == null) args = new JSONObject();

                String label = formatToolLabel(name, args);
                // Auto-minimize into floating Zero Live overlay & turn on screen share!
                if (!autoMinimizedThisSession && isVisualPhoneTool(name)) {
                    autoMinimizedThisSession = true;
                    screenShareOn.set(true);
                    if (screenThread == null) startScreenLoop();
                    final String fl = label;
                    main.post(() -> {
                        if (listener != null) listener.onAutoMinimizeForPhoneAction(name, fl);
                    });
                }
                final String fl = label;
                main.post(() -> {
                    if (listener != null) listener.onToolAction(name, fl);
                });
                ZeroLiveOverlay.updateStep(label, "Watching • 1 FPS");
                if ("open_app".equals(name)) ZeroLiveOverlay.setAppIcon(ctx, args.optString("app", ""));
                else if ("youtube_search".equals(name)) ZeroLiveOverlay.setAppIcon(ctx, "YouTube");

                JSONObject toolOut;
                try {
                    BuddyService svc = BuddyService.get();
                    if (svc == null) {
                        toolOut = new JSONObject().put("error", "Accessibility service is turned off. Please enable Zero in Android Accessibility settings.");
                    } else {
                        JSONObject rawRes;
                        if ("tap_element".equals(name)) {
                            int elId = args.optInt("id", -1);
                            ZeroScreenMap.El el = ZeroScreenMap.find(elId);
                            if (el == null) {
                                ZeroScreenMap.capture(svc, 50);
                                el = ZeroScreenMap.find(elId);
                            }
                            if (el == null) {
                                rawRes = new JSONObject().put("error", "Element #" + elId + " not found. Call read_screen to get fresh numbered buttons.");
                            } else {
                                try {
                                    java.util.List<float[]> pts = new java.util.ArrayList<>();
                                    pts.add(new float[]{el.cx, el.cy});
                                    pts.add(new float[]{el.cx, el.cy});
                                    ZeroCursor.animate(svc, pts, 280L);
                                } catch (Throwable ignored) {}
                                rawRes = svc.callTool("tap", new JSONObject().put("x", el.cx).put("y", el.cy));
                            }
                        } else if ("read_screen".equals(name)) {
                            rawRes = svc.callTool("read_screen", args);
                            java.util.List<ZeroScreenMap.El> els = ZeroScreenMap.capture(svc, 50);
                            if (!els.isEmpty()) {
                                String base = simplifyToolResult(rawRes).optString("result", "");
                                rawRes = new JSONObject().put("result", ZeroScreenMap.legend(els) + "\n" + base);
                            }
                        } else if ("run_shell".equals(name)) {
                            String cmd = args.optString("command", "");
                            String out = Linux.installed(ctx) ? Linux.exec(ctx, cmd, 60) : "Linux is not installed yet.";
                            rawRes = new JSONObject().put("result", out.length() > 4000 ? out.substring(0, 4000) : out);
                        } else if ("youtube_search".equals(name)) {
                            String q = android.net.Uri.encode(args.optString("query", ""));
                            rawRes = svc.callTool("open_url", new JSONObject().put("url", "https://www.youtube.com/results?search_query=" + q));
                        } else if ("google_search".equals(name)) {
                            String q = android.net.Uri.encode(args.optString("query", ""));
                            rawRes = svc.callTool("open_url", new JSONObject().put("url", "https://www.google.com/search?q=" + q));
                        } else if ("open_settings".equals(name)) {
                            String pg = args.optString("page", "main").toLowerCase(java.util.Locale.ROOT);
                            String act = pg.contains("wifi") ? android.provider.Settings.ACTION_WIFI_SETTINGS
                                    : pg.contains("blue") ? android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
                                    : pg.contains("disp") ? android.provider.Settings.ACTION_DISPLAY_SETTINGS
                                    : pg.contains("sound") ? android.provider.Settings.ACTION_SOUND_SETTINGS
                                    : pg.contains("batt") ? android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS
                                    : android.provider.Settings.ACTION_SETTINGS;
                            android.content.Intent si = new android.content.Intent(act).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                            svc.startActivity(si);
                            rawRes = new JSONObject().put("result", "Opened " + pg + " settings");
                        } else {
                            rawRes = svc.callTool(name, args);
                        }
                        toolOut = simplifyToolResult(rawRes);
                        if (isVisualPhoneTool(name) && screenShareOn.get()) {
                            wakeFrame.set(true);
                            if (screenThread == null || !screenThread.isAlive()) startScreenLoop();
                        }
                    }
                } catch (Throwable e) {
                    try {
                        toolOut = new JSONObject().put("error", e.getMessage() == null ? "Tool failed" : e.getMessage());
                    } catch (Throwable ignored) {
                        toolOut = new JSONObject();
                    }
                }
                try {
                    responses.put(new JSONObject()
                            .put("id", id)
                            .put("name", name)
                            .put("response", toolOut));
                } catch (Throwable ignored) {}
            }
            ZeroLiveWs w = ws;
            if (w != null && w.isOpen() && running.get()) {
                try {
                    w.sendText(new JSONObject()
                            .put("toolResponse", new JSONObject().put("functionResponses", responses))
                            .toString());
                } catch (Throwable e) {
                    Log.e(TAG, "toolResponse send failed", e);
                }
            }
        });
    }

    private static boolean isVisualPhoneTool(String name) {
        return "open_app".equals(name) || "tap_element".equals(name) || "tap".equals(name)
                || "long_press".equals(name) || "type_text".equals(name)
                || "scroll".equals(name) || "swipe".equals(name) || "read_screen".equals(name)
                || "open_url".equals(name) || "press".equals(name)
                || "youtube_search".equals(name) || "google_search".equals(name)
                || "open_settings".equals(name);
    }

    private static String formatToolLabel(String name, JSONObject args) {
        switch (name) {
            case "open_app": return "Opening " + args.optString("app", "app");
            case "youtube_search": return "Searching YouTube: " + args.optString("query", "");
            case "google_search": return "Searching Google: " + args.optString("query", "");
            case "open_settings": return "Opening " + args.optString("page", "Settings");
            case "set_alarm": return "Setting alarm";
            case "set_timer": return "Setting timer";
            case "device_status": return "Checking device status";
            case "tap_element": {
                int elId = args.optInt("id", -1);
                ZeroScreenMap.El el = ZeroScreenMap.find(elId);
                return (el != null && !el.label.isEmpty()) ? "Tapping \u201c" + el.label + "\u201d" : "Tapping #" + elId;
            }
            case "tap": {
                String t = args.optString("text", "");
                return t.isEmpty() ? "Tapping screen" : "Tapping “" + t + "”";
            }
            case "long_press": return "Holding “" + args.optString("text", "item") + "”";
            case "type_text": return "Typing “" + args.optString("text", "") + "”";
            case "read_screen": return "Reading screen";
            case "scroll": return "Scrolling " + args.optString("direction", "down");
            case "swipe": return "Swiping screen";
            case "press": return "Pressing " + args.optString("button", "back");
            case "open_url": return "Opening link";
            case "wait_for": return "Waiting for “" + args.optString("text", "") + "”";
            case "run_shell": return "Running Linux command";
            case "screenshot": return "Capturing screen";
            case "read_notifications": return "Reading notifications";
            case "calendar_events": return "Checking calendar";
            case "clipboard": return "Using clipboard";
            default: return "Working…";
        }
    }

    private static JSONObject simplifyToolResult(JSONObject res) throws org.json.JSONException {
        if (res == null) return new JSONObject().put("result", "ok");
        JSONArray c = res.optJSONArray("content");
        if (c == null) return res;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < c.length(); i++) {
            JSONObject item = c.optJSONObject(i);
            if (item != null && "text".equals(item.optString("type"))) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(item.optString("text"));
            }
        }
        return new JSONObject().put("result", sb.length() == 0 ? "done" : sb.toString());
    }

    private void startAudioPlayer() {
        try {
            int minBuf = AudioTrack.getMinBufferSize(OUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            player = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(OUT_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(Math.max(minBuf, OUT_RATE / 2))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            try {
                android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    am.setMode(android.media.AudioManager.MODE_NORMAL);
                    am.setSpeakerphoneOn(true);
                }
            } catch (Throwable ignored) {}
            player.play();
        } catch (Throwable e) {
            Log.e(TAG, "AudioTrack init failed", e);
        }
    }

    private void playPcm(byte[] pcm) {
        if (player == null || !running.get()) return;
        try {
            lastAudioOutMs.set(System.currentTimeMillis());
            setSpeaking(true);
            player.write(pcm, 0, pcm.length);
        } catch (Throwable ignored) {}
    }

    private void startSpeakWatcher() {
        speakWatcher = new Thread(() -> {
            while (running.get()) {
                try {
                    Thread.sleep(160);
                    if (speaking.get() && System.currentTimeMillis() - lastAudioOutMs.get() > 420) {
                        setSpeaking(false);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "zero-live-speak-watch");
        speakWatcher.start();
    }

    private void setSpeaking(boolean now) {
        if (speaking.getAndSet(now) != now) {
            main.post(() -> {
                if (listener != null) listener.onSpeakingChanged(now);
            });
        }
    }

    @SuppressLint("MissingPermission")
    private void startMicLoop() {
        micThread = new Thread(() -> {
            int minBuf = AudioRecord.getMinBufferSize(IN_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf, IN_RATE / 4); // ~125ms chunks
            try {
                // VOICE_COMMUNICATION records silently with ZERO Android mic beep/SFX!
                recorder = new AudioRecord(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        IN_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize);
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(recorder.getAudioSessionId());
                    if (aec != null) aec.setEnabled(true);
                }
                recorder.startRecording();
                byte[] chunk = new byte[1280]; // 40ms @ 16kHz PCM16
                while (running.get()) {
                    int n = recorder.read(chunk, 0, chunk.length);
                    ZeroLiveWs w = ws;
                    if (n > 0 && micOn.get() && w != null && w.isOpen()) {
                        String b64 = Base64.encodeToString(chunk, 0, n, Base64.NO_WRAP);
                        JSONObject msg = new JSONObject()
                                .put("realtimeInput", new JSONObject()
                                        .put("mediaChunks", new JSONArray()
                                                .put(new JSONObject()
                                                        .put("mimeType", "audio/pcm;rate=16000")
                                                        .put("data", b64))));
                        w.sendText(msg.toString());
                    }
                }
            } catch (Throwable e) {
                Log.e(TAG, "Mic loop error", e);
            }
        }, "zero-live-mic");
        micThread.start();
    }

    private synchronized void startScreenLoop() {
        if (screenThread != null && screenThread.isAlive()) return;
        screenThread = new Thread(() -> {
            while (running.get()) {
                try {
                    // Wake within ~100ms after a phone action WITHOUT interrupting SSLSocket writes!
                    for (int i = 0; i < 9 && running.get(); i++) {
                        if (wakeFrame.getAndSet(false)) break;
                        Thread.sleep(100);
                    }
                    ZeroLiveWs w = ws;
                    if (!running.get() || !screenShareOn.get() || w == null || !w.isOpen()) continue;
                    BuddyService svc = BuddyService.get();
                    if (svc == null) continue;
                    JSONObject res = svc.callTool("screenshot", new JSONObject());
                    if (res == null) continue;
                    JSONArray c = res.optJSONArray("content");
                    if (c == null) continue;
                    for (int i = 0; i < c.length(); i++) {
                        JSONObject item = c.optJSONObject(i);
                        if (item != null && "image".equals(item.optString("type"))) {
                            String b64 = item.optString("data", "");
                            if (!b64.isEmpty()) {
                                byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                                Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                                String sendB64 = b64;
                                if (bmp != null) {
                                    // Keep the preview 100% clean (no numbers shown to user)
                                    final Bitmap previewBmp = bmp;
                                    main.post(() -> {
                                        if (listener != null) listener.onScreenPreview(previewBmp, "Full screen • Fast live");
                                    });
                                    // Build compact AI frame (max 720px wide) so WebSocket never chokes during taps
                                    int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
                                    int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
                                    try {
                                        android.view.WindowManager wm = (android.view.WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
                                        if (wm != null) {
                                            android.util.DisplayMetrics realDm = new android.util.DisplayMetrics();
                                            wm.getDefaultDisplay().getRealMetrics(realDm);
                                            if (realDm.widthPixels > 0 && realDm.heightPixels > 0) {
                                                screenW = realDm.widthPixels;
                                                screenH = realDm.heightPixels;
                                            }
                                        }
                                    } catch (Throwable ignored) {}
                                    Bitmap aiSrc = bmp;
                                    boolean scaledOwned = false;
                                    if (bmp.getWidth() > 720) {
                                        int tw = 720;
                                        int th = Math.max(1, Math.round(bmp.getHeight() * (720f / bmp.getWidth())));
                                        try {
                                            Bitmap scaled = Bitmap.createScaledBitmap(bmp, tw, th, true);
                                            if (scaled != null && scaled != bmp) {
                                                aiSrc = scaled;
                                                scaledOwned = true;
                                            }
                                        } catch (Throwable ignored) {}
                                    }
                                    java.util.List<ZeroScreenMap.El> els = ZeroScreenMap.capture(svc, 50);
                                    Bitmap annotated = els.isEmpty() ? aiSrc : ZeroScreenMap.annotate(aiSrc, els, screenW, screenH);
                                    if (annotated != null) {
                                        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                                        if (annotated.compress(Bitmap.CompressFormat.JPEG, 70, baos)) {
                                            sendB64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                                        }
                                        if (annotated != aiSrc && annotated != bmp) {
                                            annotated.recycle();
                                        }
                                    }
                                    if (scaledOwned && aiSrc != bmp) {
                                        aiSrc.recycle();
                                    }
                                }
                                ZeroLiveWs wSend = ws;
                                if (running.get() && screenShareOn.get() && wSend != null && wSend.isOpen()) {
                                    JSONObject msg = new JSONObject()
                                            .put("realtimeInput", new JSONObject()
                                                    .put("mediaChunks", new JSONArray()
                                                            .put(new JSONObject()
                                                                    .put("mimeType", "image/jpeg")
                                                                    .put("data", sendB64))));
                                    wSend.sendText(msg.toString());
                                }
                            }
                            break;
                        }
                    }
                } catch (InterruptedException e) {
                    if (!running.get()) return;
                } catch (Throwable ignored) {
                    // Gracefully skip rate-limited frame
                }
            }
            screenThread = null;
        }, "zero-live-screen");
        screenThread.start();
    }

    private void emitTranscript(String text, boolean isModel) {
        main.post(() -> {
            if (listener != null) listener.onTranscript(text, isModel);
        });
    }

    private void emitError(String msg) {
        main.post(() -> {
            if (listener != null) listener.onError(msg);
        });
    }
}
