package app.buddy.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Full-screen Zero Live Mode (Gemini Live API: gemini-live-1) with:
 * - Setup sheet (model badge, saved Google AI Studio API key, Natural Male Voice selector,
 *   1 FPS screen share & Accessibility phone-action toggles, free-tier privacy notice)
 * - Active page: "● LIVE  Zero AI • Free" top pill, gear icon, dual looping MP4 animations
 *   (live_listening.mp4 & live_speaking.mp4) with smooth crossfade, live captions, tool action chip,
 *   1 FPS screen preview thumbnail, and 4-button frosted dock with silent mic toggle.
 * - Smoothly auto-minimizes into ZeroLiveOverlay whenever Gemini calls a phone action tool.
 */
public class ZeroLiveActivity extends Activity {
    private static final int REQ_AUDIO = 4109;
    private static ZeroLive sharedLive;

    private ZeroLive live;
    private TextureView listenTex;
    private TextureView speakTex;
    private MediaPlayer listenMp;
    private MediaPlayer speakMp;
    private TextView captionView;
    private TextView actionChip;
    private ImageView previewImg;
    private View previewCard;
    private TextView statusPill;
    private ImageButton micBtn;
    private ImageButton shareBtn;
    private View rootView;
    private boolean pendingStartAfterPerm;
    private boolean isSpeakingNow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (sharedLive == null) sharedLive = new ZeroLive(this);
        live = sharedLive;
        ZeroLiveOverlay.hide();

        buildUi();
        attachListener();

        if (getIntent() != null && getIntent().getBooleanExtra("open_setup", false)) {
            showSetupSheet();
        } else if (live.isRunning()) {
            captionView.setText("Listening…");
        } else if (Prefs.zeroLiveApiKey(this).isEmpty()) {
            showSetupSheet();
        } else {
            startLiveSession();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        ZeroLiveOverlay.hide();
        if (rootView != null) {
            rootView.setScaleX(1f);
            rootView.setScaleY(1f);
            rootView.setAlpha(1f);
        }
        if (intent != null && intent.getBooleanExtra("open_setup", false)) {
            showSetupSheet();
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        rootView = root;
        // Soft pearl-white & ice-blue glass background
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#F7FAFF"), Color.parseColor("#EEF4FF"), Color.parseColor("#E9EEFF")});
        root.setBackground(bg);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(20), dp(42), dp(20), dp(28));

        // TOP BAR: "● LIVE  Zero AI • Free" pill + settings gear icon
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        statusPill = new TextView(this);
        statusPill.setText("●  LIVE   Zero AI • Free");
        statusPill.setTextSize(13);
        statusPill.setTextColor(Color.parseColor("#0B1636"));
        statusPill.setTypeface(Ui.sans(this, 600));
        statusPill.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(Color.parseColor("#E6FFFFFF"));
        pillBg.setCornerRadius(dp(99));
        pillBg.setStroke(dp(1), Color.parseColor("#DCE6FF"));
        statusPill.setBackground(pillBg);
        statusPill.setElevation(dp(4));
        topBar.addView(statusPill);

        View spacer = new View(this);
        topBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        ImageButton gear = new ImageButton(this);
        gear.setImageResource(R.drawable.ic_zero_settings);
        gear.setColorFilter(Color.parseColor("#334155"));
        gear.setBackground(null);
        gear.setContentDescription("Live Mode settings");
        gear.setOnClickListener(v -> showSetupSheet());
        topBar.addView(gear, new LinearLayout.LayoutParams(dp(42), dp(42)));

        col.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // CENTER: Dual looping MP4 robot animations (listening <-> speaking)
        FrameLayout orbWrap = new FrameLayout(this);
        int orbSize = dp(292);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(orbSize, orbSize);
        op.topMargin = dp(28);
        op.bottomMargin = dp(18);

        GradientDrawable halo = new GradientDrawable();
        halo.setShape(GradientDrawable.OVAL);
        halo.setColor(Color.parseColor("#F5F9FF"));
        halo.setStroke(dp(2), Color.parseColor("#DCE8FF"));
        orbWrap.setBackground(halo);
        orbWrap.setClipToOutline(true);
        orbWrap.setElevation(dp(10));

        listenTex = makeLoopTexture("zero_live/live_listening.mp4", true);
        speakTex = makeLoopTexture("zero_live/live_speaking.mp4", false);
        speakTex.setAlpha(0f);
        orbWrap.addView(listenTex, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        orbWrap.addView(speakTex, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        col.addView(orbWrap, op);

        // LIVE CAPTION
        captionView = new TextView(this);
        captionView.setText("Connecting to Zero Live…");
        captionView.setTextSize(20);
        captionView.setTextColor(Color.parseColor("#0B1636"));
        captionView.setTypeface(Ui.sans(this, 600));
        captionView.setGravity(Gravity.CENTER);
        captionView.setMaxLines(3);
        LinearLayout.LayoutParams capP = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        capP.topMargin = dp(8);
        capP.bottomMargin = dp(12);
        col.addView(captionView, capP);

        // TOOL ACTION PILL
        actionChip = new TextView(this);
        actionChip.setText("Model: gemini-live-1 • Male Voice");
        actionChip.setTextSize(12.5f);
        actionChip.setTextColor(Color.parseColor("#334155"));
        actionChip.setTypeface(Ui.sans(this, 500));
        actionChip.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable acBg = new GradientDrawable();
        acBg.setColor(Color.parseColor("#DCE8FFFF"));
        acBg.setCornerRadius(dp(99));
        acBg.setStroke(dp(1), Color.parseColor("#D5E1FF"));
        actionChip.setBackground(acBg);
        col.addView(actionChip);

        View flex = new View(this);
        col.addView(flex, new LinearLayout.LayoutParams(1, 0, 1f));

        // COMPACT SCREEN SHARE PREVIEW CARD
        LinearLayout pCard = new LinearLayout(this);
        previewCard = pCard;
        pCard.setOrientation(LinearLayout.VERTICAL);
        pCard.setGravity(Gravity.CENTER_HORIZONTAL);
        pCard.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable pcBg = new GradientDrawable();
        pcBg.setColor(Color.parseColor("#EEFFFFFF"));
        pcBg.setCornerRadius(dp(16));
        pcBg.setStroke(dp(1), Color.parseColor("#DCE6FF"));
        pCard.setBackground(pcBg);
        pCard.setElevation(dp(4));

        previewImg = new ImageView(this);
        previewImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        previewImg.setBackgroundColor(Color.parseColor("#0F172A"));
        previewImg.setImageResource(R.drawable.zero_logo_card);
        pCard.addView(previewImg, new LinearLayout.LayoutParams(dp(84), dp(178)));

        TextView pLabel = new TextView(this);
        pLabel.setText("Full screen • Fast live");
        pLabel.setTextSize(11);
        pLabel.setTextColor(Color.parseColor("#546489"));
        pLabel.setPadding(0, dp(4), 0, 0);
        pCard.addView(pLabel);
        pCard.setVisibility(Prefs.zeroLiveScreenShare(this) ? View.VISIBLE : View.GONE);

        LinearLayout.LayoutParams pcp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pcp.bottomMargin = dp(18);
        col.addView(pCard, pcp);

        // 4-BUTTON FROSTED CONTROL DOCK
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(Color.parseColor("#F0FFFFFF"));
        dockBg.setCornerRadius(dp(40));
        dockBg.setStroke(dp(1), Color.parseColor("#DCE6FF"));
        dock.setBackground(dockBg);
        dock.setElevation(dp(10));

        // 1. Silent Mic Toggle
        micBtn = dockCircle(R.drawable.ms_mic, Color.parseColor("#1A7CFF"), Color.WHITE);
        micBtn.setOnClickListener(v -> {
            boolean next = !live.isMicOn();
            live.setMicOn(next);
            styleDockCircle(micBtn, next ? Color.parseColor("#1A7CFF") : Color.parseColor("#E8EEF9"),
                    next ? Color.WHITE : Color.parseColor("#475569"));
            captionView.setText(next ? "Listening…" : "Mic muted (silent)");
        });
        dock.addView(micBtn, dockLp());

        // 2. Screen Share Toggle (OFF by default — auto-enables only when a phone task starts)
        boolean initShare = Prefs.zeroLiveScreenShare(this);
        shareBtn = dockCircle(R.drawable.ic_zero_screen,
                initShare ? Color.parseColor("#6D5BFF") : Color.parseColor("#E8EEF9"),
                initShare ? Color.WHITE : Color.parseColor("#475569"));
        shareBtn.setOnClickListener(v -> {
            boolean next = !live.isScreenShareOn();
            if (next && !SetupState.accessibilityEnabled(ZeroLiveActivity.this)) {
                ZeroA11yPrompt.showIfOff(ZeroLiveActivity.this, true);
                return;
            }
            live.setScreenShareOn(next);
            previewCard.setVisibility(next ? View.VISIBLE : View.GONE);
            styleDockCircle(shareBtn, next ? Color.parseColor("#6D5BFF") : Color.parseColor("#E8EEF9"),
                    next ? Color.WHITE : Color.parseColor("#475569"));
        });
        dock.addView(shareBtn, dockLp());

        // 3. Back to Chat / Keyboard
        ImageButton kbBtn = dockCircle(R.drawable.ms_edit, Color.parseColor("#F4F7FF"), Color.parseColor("#334155"));
        kbBtn.setOnClickListener(v -> finish());
        dock.addView(kbBtn, dockLp());

        // 4. Red End Button
        ImageButton endBtn = dockCircle(R.drawable.ms_close, Color.parseColor("#EF4444"), Color.WHITE);
        endBtn.setOnClickListener(v -> {
            live.stop();
            finish();
        });
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        dock.addView(endBtn, endLp);

        col.addView(dock, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        root.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    private LinearLayout.LayoutParams dockLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(56));
        lp.setMarginEnd(dp(14));
        return lp;
    }

    private ImageButton dockCircle(int iconRes, int bgCol, int fgCol) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(iconRes);
        styleDockCircle(b, bgCol, fgCol);
        return b;
    }

    private void styleDockCircle(ImageButton b, int bgCol, int fgCol) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(bgCol);
        b.setBackground(g);
        b.setColorFilter(fgCol);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setPadding(dp(15), dp(15), dp(15), dp(15));
    }

    private TextureView makeLoopTexture(String assetPath, boolean isListen) {
        TextureView tv = new TextureView(this);
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                try {
                    MediaPlayer mp = new MediaPlayer();
                    AssetFileDescriptor afd = getAssets().openFd(assetPath);
                    mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                    afd.close();
                    mp.setSurface(new Surface(st));
                    mp.setLooping(true);
                    mp.setVolume(0f, 0f);
                    mp.setOnPreparedListener(MediaPlayer::start);
                    mp.prepareAsync();
                    if (isListen) listenMp = mp;
                    else speakMp = mp;
                } catch (Throwable ignored) {}
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {}

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {}
        });
        return tv;
    }

    private void setSpeakingUi(boolean speaking) {
        if (isSpeakingNow == speaking) return;
        isSpeakingNow = speaking;
        if (speakTex != null) {
            speakTex.animate().alpha(speaking ? 1f : 0f).setDuration(180).start();
        }
    }

    private void attachListener() {
        live.setListener(new ZeroLive.Listener() {
            @Override
            public void onConnected() {
                String v = Prefs.zeroLiveVoice(ZeroLiveActivity.this);
                captionView.setText("Listening…");
                actionChip.setText("gemini-live-1 • " + v + " (Male)");
            }

            @Override
            public void onSpeakingChanged(boolean speaking) {
                setSpeakingUi(speaking);
            }

            @Override
            public void onTranscript(String text, boolean isModel) {
                if (captionView != null && text != null && !text.trim().isEmpty()) {
                    captionView.setText(text.trim());
                }
            }

            @Override
            public void onToolAction(String name, String displayLabel) {
                if (actionChip != null) actionChip.setText("Action: " + displayLabel);
            }

            @Override
            public void onAutoMinimizeForPhoneAction(String name, String displayLabel) {
                // Smoothly shrink Zero Live face down and hand off to ZeroLiveOverlay!
                if (!SetupState.accessibilityEnabled(ZeroLiveActivity.this)) {
                    ZeroA11yPrompt.showIfOff(ZeroLiveActivity.this, true);
                    return;
                }
                BuddyService svc = BuddyService.get();
                if (svc != null) {
                    ZeroLiveOverlay.show(
                            svc,
                            displayLabel,
                            "Listening • 1 FPS",
                            () -> live.stop(),
                            () -> {
                                boolean next = !live.isScreenShareOn();
                                live.setScreenShareOn(next);
                                ZeroLiveOverlay.updateStep(
                                        next ? "Read screen • 1 FPS" : "Screen paused",
                                        next ? "Watching • 1 FPS" : "Audio only");
                            }
                    );
                }
                if (rootView != null) {
                    rootView.animate()
                            .scaleX(0.32f).scaleY(0.32f)
                            .translationY(dp(260))
                            .alpha(0f)
                            .setDuration(260)
                            .withEndAction(() -> {
                                moveTaskToBack(true);
                                rootView.setScaleX(1f);
                                rootView.setScaleY(1f);
                                rootView.setTranslationY(0f);
                                rootView.setAlpha(1f);
                            })
                            .start();
                } else {
                    moveTaskToBack(true);
                }
            }

            @Override
            public void onScreenPreview(Bitmap bmp, String statusText) {
                if (previewImg != null && bmp != null) {
                    previewImg.setImageBitmap(bmp);
                    if (previewCard != null && previewCard.getVisibility() != View.VISIBLE) {
                        previewCard.setVisibility(View.VISIBLE);
                    }
                    if (shareBtn != null) {
                        styleDockCircle(shareBtn, Color.parseColor("#6D5BFF"), Color.WHITE);
                    }
                }
            }

            @Override
            public void onError(String message) {
                Toast.makeText(ZeroLiveActivity.this, "Live error: " + message, Toast.LENGTH_LONG).show();
                if (captionView != null) captionView.setText(message);
            }

            @Override
            public void onDisconnected() {
                setSpeakingUi(false);
            }
        });
    }

    private void startLiveSession() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingStartAfterPerm = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        String key = Prefs.zeroLiveApiKey(this);
        if (key.isEmpty()) {
            showSetupSheet();
            return;
        }
        captionView.setText("Connecting to Zero Live…");
        live.start(
                key,
                Prefs.zeroLiveModel(this),
                Prefs.zeroLiveVoice(this),
                Prefs.zeroLiveScreenShare(this),
                Prefs.zeroLivePhoneActions(this)
        );
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_AUDIO && pendingStartAfterPerm) {
            pendingStartAfterPerm = false;
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startLiveSession();
            } else {
                Toast.makeText(this, "Microphone permission is required for Zero Live Mode.", Toast.LENGTH_LONG).show();
            }
        }
    }

    /** Clean frosted Setup Bottom Sheet matching the approved design. */
    private void showSetupSheet() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(14), dp(20), dp(22));
        GradientDrawable sBg = new GradientDrawable();
        sBg.setColor(Color.parseColor("#FAFCFF"));
        sBg.setCornerRadii(new float[]{dp(26), dp(26), dp(26), dp(26), 0, 0, 0, 0});
        sheet.setBackground(sBg);

        // Grab handle
        View handle = new View(this);
        GradientDrawable hBg = new GradientDrawable();
        hBg.setColor(Color.parseColor("#CBD5E1"));
        hBg.setCornerRadius(dp(4));
        handle.setBackground(hBg);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(40), dp(4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(14);
        sheet.addView(handle, hp);

        // Header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.zero_logo_head);
        head.addView(logo, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.setPadding(dp(12), 0, 0, 0);
        TextView t = new TextView(this);
        t.setText("Zero Live Mode");
        t.setTextSize(19);
        t.setTextColor(Color.parseColor("#0B1636"));
        t.setTypeface(Ui.sans(this, 700));
        ht.addView(t);
        TextView sub = new TextView(this);
        sub.setText("Voice + live screen control");
        sub.setTextSize(13);
        sub.setTextColor(Color.parseColor("#64748B"));
        ht.addView(sub);
        head.addView(ht, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(head);

        // Model selector row (defaults to gemini-live-1)
        final String[] selModel = {Prefs.zeroLiveModel(this)};
        final TextView modelCard = new TextView(this);
        modelCard.setText("Model:  " + selModel[0] + "   •   Free Tier");
        modelCard.setTextSize(14);
        modelCard.setTextColor(Color.parseColor("#0B1636"));
        modelCard.setTypeface(Ui.sans(this, 600));
        modelCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable mcBg = new GradientDrawable();
        mcBg.setColor(Color.parseColor("#EEF4FF"));
        mcBg.setCornerRadius(dp(14));
        mcBg.setStroke(dp(1), Color.parseColor("#D4E2FF"));
        modelCard.setBackground(mcBg);
        modelCard.setOnClickListener(v -> {
            int idx = 0;
            for (int i = 0; i < ZeroLive.LIVE_MODELS.length; i++) {
                if (ZeroLive.LIVE_MODELS[i].equals(selModel[0])) idx = (i + 1) % ZeroLive.LIVE_MODELS.length;
            }
            selModel[0] = ZeroLive.LIVE_MODELS[idx];
            modelCard.setText("Model:  " + selModel[0] + "   •   Free Tier");
        });
        LinearLayout.LayoutParams mcp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mcp.topMargin = dp(14);
        sheet.addView(modelCard, mcp);

        // Natural Male Voice selector
        final String[] selVoice = {Prefs.zeroLiveVoice(this)};
        final TextView voiceCard = new TextView(this);
        voiceCard.setText("Voice:  " + selVoice[0] + "  (Natural Male)  ▾");
        voiceCard.setTextSize(14);
        voiceCard.setTextColor(Color.parseColor("#0B1636"));
        voiceCard.setTypeface(Ui.sans(this, 500));
        voiceCard.setPadding(dp(14), dp(11), dp(14), dp(11));
        voiceCard.setBackground(mcBg);
        voiceCard.setOnClickListener(v -> {
            int idx = 0;
            for (int i = 0; i < ZeroLive.MALE_VOICES.length; i++) {
                if (ZeroLive.MALE_VOICES[i].equals(selVoice[0])) idx = (i + 1) % ZeroLive.MALE_VOICES.length;
            }
            selVoice[0] = ZeroLive.MALE_VOICES[idx];
            voiceCard.setText("Voice:  " + selVoice[0] + "  (Natural Male)  ▾");
        });
        LinearLayout.LayoutParams vcp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vcp.topMargin = dp(10);
        sheet.addView(voiceCard, vcp);

        // API key label + Get Free Key link
        LinearLayout keyRow = new LinearLayout(this);
        keyRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView kl = new TextView(this);
        kl.setText("Google AI Studio API Key");
        kl.setTextSize(13);
        kl.setTextColor(Color.parseColor("#0B1636"));
        kl.setTypeface(Ui.sans(this, 600));
        keyRow.addView(kl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView getKey = new TextView(this);
        getKey.setText("Get Free Key ↗");
        getKey.setTextSize(12.5f);
        getKey.setTextColor(Color.parseColor("#1A7CFF"));
        getKey.setTypeface(Ui.sans(this, 600));
        getKey.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))); }
            catch (Throwable ignored) {}
        });
        keyRow.addView(getKey);
        LinearLayout.LayoutParams krp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        krp.topMargin = dp(14);
        sheet.addView(keyRow, krp);

        final EditText keyInput = new EditText(this);
        keyInput.setHint("Paste AIza... key (saved automatically)");
        keyInput.setText(Prefs.zeroLiveApiKey(this));
        keyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyInput.setTextSize(14);
        keyInput.setTextColor(Color.parseColor("#0B1636"));
        keyInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable kBg = new GradientDrawable();
        kBg.setColor(Color.WHITE);
        kBg.setCornerRadius(dp(12));
        kBg.setStroke(dp(1), Color.parseColor("#CBD5E1"));
        keyInput.setBackground(kBg);
        LinearLayout.LayoutParams kip = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kip.topMargin = dp(6);
        sheet.addView(keyInput, kip);

        // Toggles
        final Switch screenSw = new Switch(this);
        screenSw.setText("Share live screen (off by default, auto-on for tasks)");
        screenSw.setTextSize(14);
        screenSw.setTextColor(Color.parseColor("#0B1636"));
        screenSw.setChecked(Prefs.zeroLiveScreenShare(this));
        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        swp.topMargin = dp(12);
        sheet.addView(screenSw, swp);

        final Switch actSw = new Switch(this);
        actSw.setText("Allow phone actions (Accessibility)");
        actSw.setTextSize(14);
        actSw.setTextColor(Color.parseColor("#0B1636"));
        actSw.setChecked(Prefs.zeroLivePhoneActions(this));
        sheet.addView(actSw, swp);

        // Free tier privacy warning
        TextView warn = new TextView(this);
        warn.setText("🛡  Free tier data may be used by Google to improve products. Avoid UPI & passwords.");
        warn.setTextSize(12);
        warn.setTextColor(Color.parseColor("#78350F"));
        warn.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable wBg = new GradientDrawable();
        wBg.setColor(Color.parseColor("#FFFBEB"));
        wBg.setCornerRadius(dp(12));
        wBg.setStroke(dp(1), Color.parseColor("#FDE68A"));
        warn.setBackground(wBg);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wp.topMargin = dp(12);
        sheet.addView(warn, wp);

        // Glossy blue-to-purple Start Live button
        TextView startBtn = new TextView(this);
        startBtn.setText("Start Live");
        startBtn.setTextSize(16);
        startBtn.setTextColor(Color.WHITE);
        startBtn.setTypeface(Ui.sans(this, 700));
        startBtn.setGravity(Gravity.CENTER);
        startBtn.setPadding(0, dp(14), 0, dp(14));
        GradientDrawable sbBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#2563EB"), Color.parseColor("#7C3AED")});
        sbBg.setCornerRadius(dp(99));
        startBtn.setBackground(sbBg);
        startBtn.setElevation(dp(6));
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sbp.topMargin = dp(16);
        startBtn.setOnClickListener(v -> {
            String k = keyInput.getText().toString().trim();
            if (k.isEmpty()) {
                Toast.makeText(this, "Please paste your free Google AI Studio API key first.", Toast.LENGTH_SHORT).show();
                return;
            }
            Prefs.setZeroLiveApiKey(this, k);
            Prefs.setZeroLiveModel(this, selModel[0]);
            Prefs.setZeroLiveVoice(this, selVoice[0]);
            Prefs.setZeroLiveScreenShare(this, screenSw.isChecked());
            Prefs.setZeroLivePhoneActions(this, actSw.isChecked());
            previewCard.setVisibility(screenSw.isChecked() ? View.VISIBLE : View.GONE);
            d.dismiss();
            if (live.isRunning()) live.stop();
            startLiveSession();
        });
        sheet.addView(startBtn, sbp);

        d.setContentView(sheet);
        if (d.getWindow() != null) {
            d.getWindow().setGravity(Gravity.BOTTOM);
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            d.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { if (listenMp != null) listenMp.release(); } catch (Throwable ignored) {}
        try { if (speakMp != null) speakMp.release(); } catch (Throwable ignored) {}
    }
}
