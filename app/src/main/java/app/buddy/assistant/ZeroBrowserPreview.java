package app.buddy.assistant;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import static app.buddy.assistant.Ui.*;

/**
 * Manus-style floating mini browser preview bar docked right above the chat composer,
 * opening a sleek full-height Live Preview Sheet.
 *
 * By default the live preview is TOUCH-LOCKED (an invisible shield blocks all taps/scrolls)
 * so the user cannot accidentally interfere while Zero is browsing. Only after tapping
 * "Take control" does touch/scroll/typing unlock (and Zero pauses cleanly until released).
 */
final class ZeroBrowserPreview extends LinearLayout implements Browser.Listener {
    private final Activity a;
    private final String key;

    // Mini dock pill views
    private final ThumbView miniThumb;
    private final View miniDot;
    private final TextView miniTitle;
    private final TextView miniUrl;
    private ObjectAnimator pulseAnim;

    private boolean shown;
    private boolean thumbWatching;

    // Full preview modal state (non-null while sheet is open)
    private Dialog previewDialog;
    private PreviewFrameView fullFrame;
    private View touchShield;
    private LinearLayout controlPill;
    private ImageView controlIcon;
    private TextView controlLabel;
    private TextView fullAddress;
    private TextView statusTitle;
    private TextView statusSub;
    private LinearLayout fullControlsRow;
    private LinearLayout fullTyping;
    private EditText fullField;
    private LinearLayout fullDialogRow;
    private TextView fullDialogText;
    private boolean hasControl;
    private boolean fullWatching;
    private volatile JSONArray boxes;

    private final Runnable followMarks = new Runnable() {
        @Override
        public void run() {
            if (previewDialog == null || !previewDialog.isShowing() || Browser.marks(key) == null) {
                boxes = null;
                if (fullFrame != null) fullFrame.invalidate();
                return;
            }
            Browser.later(() -> {
                boxes = Browser.markBoxes(key, false);
                post(() -> {
                    if (fullFrame != null) fullFrame.invalidate();
                });
            });
            postDelayed(this, 500);
        }
    };

    ZeroBrowserPreview(Activity a, String key) {
        super(a);
        this.a = a;
        this.key = key;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPaddingRelative(dp(a, 7), dp(a, 6), dp(a, 10), dp(a, 6));
        setBackground(ZeroGlass.glassSurface(a, 20));
        ZeroGlass.applyFloatShadow(this, DARK ? 4 : 7, DARK);
        setClickable(true);
        setFocusable(true);
        setOnClickListener(v -> openPreviewSheet());

        // Left: sleek rounded live thumbnail preview
        FrameLayout thumbBox = new FrameLayout(a);
        GradientDrawable tbBg = new GradientDrawable();
        tbBg.setCornerRadius(dp(a, 11));
        tbBg.setColor(DARK ? 0xFF141B29 : 0xFFEAF1FB);
        tbBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x44FFFFFF : 0xCCFFFFFF);
        thumbBox.setBackground(tbBg);
        thumbBox.setClipToOutline(true);
        final float tbRadius = dp(a, 11);
        thumbBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), tbRadius);
            }
        });
        miniThumb = new ThumbView(a);
        thumbBox.addView(miniThumb, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        addView(thumbBox, new LayoutParams(dp(a, 58), dp(a, 38)));

        // Middle: pulsing live dot + "Zero is using Browser" + short domain
        LinearLayout info = column(a);
        info.setPaddingRelative(dp(a, 10), 0, dp(a, 8), 0);

        LinearLayout titleRow = row(a);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        miniDot = new View(a);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFF10B981);
        miniDot.setBackground(dotBg);
        LayoutParams dpParams = new LayoutParams(dp(a, 8), dp(a, 8));
        dpParams.setMarginEnd(dp(a, 7));
        titleRow.addView(miniDot, dpParams);

        miniTitle = single(text(a, "Zero is using Browser", 13, TEXT));
        miniTitle.setTypeface(sans(a, 700));
        titleRow.addView(miniTitle);
        info.addView(titleRow);

        miniUrl = single(text(a, "Live preview · Tap to view", 11, MUTED));
        miniUrl.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(miniUrl);
        addView(info, weight1());

        // Right: expand indicator icon inside subtle circular chip
        FrameLayout expandWrap = new FrameLayout(a);
        GradientDrawable exBg = new GradientDrawable();
        exBg.setShape(GradientDrawable.OVAL);
        exBg.setColor(DARK ? 0x22FFFFFF : 0xCCEEF4FF);
        exBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x33FFFFFF : 0xFFFFFFFF);
        expandWrap.setBackground(exBg);
        ImageView expandIv = icon(a, R.drawable.ms_open_in_full, DARK ? 0xFFE2E8F0 : 0xFF1E3A5F, 16);
        expandWrap.addView(expandIv, new FrameLayout.LayoutParams(dp(a, 16), dp(a, 16), Gravity.CENTER));
        addView(expandWrap, new LayoutParams(dp(a, 30), dp(a, 30)));

        startPulse();
        refresh();
    }

    private void startPulse() {
        if (pulseAnim != null) return;
        pulseAnim = ObjectAnimator.ofFloat(miniDot, View.ALPHA, 1f, 0.35f);
        pulseAnim.setDuration(900);
        pulseAnim.setRepeatMode(ValueAnimator.REVERSE);
        pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnim.start();
    }

    private void stopPulse() {
        if (pulseAnim != null) {
            pulseAnim.cancel();
            pulseAnim = null;
        }
        miniDot.setAlpha(1f);
    }

    void setShown(boolean on) {
        shown = on;
        if (on) {
            Browser.addListener(this);
            startPulse();
        } else {
            Browser.removeListener(this);
            stopPulse();
        }
        refresh();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopPulse();
        if (thumbWatching) {
            thumbWatching = false;
            Browser.unwatch(key, miniThumb);
        }
        if (fullWatching && fullFrame != null) {
            fullWatching = false;
            Browser.unwatch(key, fullFrame);
        }
        removeCallbacks(followMarks);
    }

    @Override
    public void onBrowserChanged() {
        refresh();
    }

    void refresh() {
        String[] page = Browser.page(key);
        String rawUrl = (page == null || page[0] == null) ? "" : page[0].trim();
        String host = displayHost(rawUrl);
        BuddyService svc = BuddyService.get();
        boolean paused = svc != null && svc.pausedForBrowser();

        if (paused) {
            miniTitle.setText("You're controlling Browser");
            miniUrl.setText(host.isEmpty() ? "Tap to open live view" : host);
        } else {
            miniTitle.setText("Zero is using Browser");
            miniUrl.setText(host.isEmpty() ? "Tap to watch live" : (host + " · Tap to preview"));
        }

        boolean wantThumb = shown && Browser.available(a);
        if (wantThumb != thumbWatching) {
            thumbWatching = wantThumb;
            if (wantThumb) Browser.watch(a, key, miniThumb);
            else Browser.unwatch(key, miniThumb);
        }

        // Sync full preview sheet if open
        if (previewDialog != null && previewDialog.isShowing()) {
            refreshSheet(rawUrl, host, paused);
        }
    }

    private void refreshSheet(String rawUrl, String host, boolean paused) {
        if (fullAddress != null) {
            fullAddress.setText(host.isEmpty() ? (rawUrl.isEmpty() ? "about:blank" : rawUrl) : host);
        }
        if (statusTitle != null) {
            statusTitle.setText(hasControl ? "You are in control" : "Zero is using Browser");
        }
        if (statusSub != null) {
            statusSub.setText(hasControl
                    ? (rawUrl.isEmpty() ? "Touch & scroll unlocked" : rawUrl)
                    : (paused ? "Paused · tap Take control to interact"
                    : (rawUrl.isEmpty() ? "View-only live preview" : rawUrl)));
        }
        if (touchShield != null) {
            touchShield.setVisibility(hasControl ? View.GONE : View.VISIBLE);
        }
        if (fullControlsRow != null) {
            fullControlsRow.setVisibility(hasControl ? View.VISIBLE : View.GONE);
        }
        if (!hasControl && fullTyping != null) {
            fullTyping.setVisibility(View.GONE);
        }
        if (controlPill != null && controlLabel != null && controlIcon != null) {
            GradientDrawable cBg = new GradientDrawable();
            cBg.setCornerRadius(dp(a, 99));
            if (hasControl) {
                cBg.setColor(0xFF059669);
                cBg.setStroke(Math.max(1, dp(a, 1)), 0x66FFFFFF);
                controlIcon.setImageResource(R.drawable.ms_check);
                controlIcon.setColorFilter(0xFFFFFFFF);
                controlLabel.setText("Done · Hand back");
                controlLabel.setTextColor(0xFFFFFFFF);
            } else {
                cBg.setColor(DARK ? 0xEE1E293B : 0xF5FFFFFF);
                cBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x44FFFFFF : 0xFFE2E8F0);
                controlIcon.setImageResource(R.drawable.ic_take_control);
                controlIcon.setColorFilter(DARK ? 0xFFF8FAFC : 0xFF0F172A);
                controlLabel.setText("Take control");
                controlLabel.setTextColor(DARK ? 0xFFF8FAFC : 0xFF0F172A);
            }
            controlPill.setBackground(cBg);
            controlPill.setElevation(dp(a, 6));
        }

        if (fullDialogRow != null) {
            JSONObject d = Browser.dialog(key);
            fullDialogRow.setVisibility(d != null && hasControl ? View.VISIBLE : View.GONE);
            if (d != null && fullDialogText != null) {
                fullDialogText.setText(a.getString(R.string.browser_dialog, d.optString("message")));
            }
        }

        boolean wantFull = Browser.available(a);
        if (wantFull != fullWatching && fullFrame != null) {
            fullWatching = wantFull;
            if (wantFull) Browser.watch(a, key, fullFrame);
            else Browser.unwatch(key, fullFrame);
        }
    }

    private void openPreviewSheet() {
        if (previewDialog != null && previewDialog.isShowing()) return;
        hasControl = false; // ALWAYS locked until user taps "Take control"

        LinearLayout sheet = column(a);
        sheet.setPaddingRelative(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 16));
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setCornerRadii(new float[]{
                dp(a, 28), dp(a, 28), dp(a, 28), dp(a, 28), 0, 0, 0, 0
        });
        sheetBg.setColor(DARK ? 0xFF0E1420 : 0xFFF8FAFC);
        sheet.setBackground(sheetBg);

        // Drag handle pill
        View handle = new View(a);
        handle.setBackground(rounded(a, DARK ? 0x44FFFFFF : 0xFFCBD5E1, 99));
        LayoutParams hp = new LayoutParams(dp(a, 38), dp(a, 4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(a, 10);
        sheet.addView(handle, hp);

        // Header: [X]   Zero's Browser   [• Live]
        LinearLayout head = row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(0, 0, 0, dp(a, 12));

        ImageButton closeBtn = new ImageButton(a);
        closeBtn.setImageResource(R.drawable.ms_close);
        closeBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        closeBtn.setPadding(dp(a, 9), dp(a, 9), dp(a, 9), dp(a, 9));
        GradientDrawable cbBg = new GradientDrawable();
        cbBg.setShape(GradientDrawable.OVAL);
        cbBg.setColor(DARK ? 0x22FFFFFF : 0xFFFFFFFF);
        cbBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x33FFFFFF : 0xFFE2E8F0);
        closeBtn.setBackground(cbBg);
        closeBtn.setColorFilter(TEXT);
        closeBtn.setOnClickListener(v -> {
            if (previewDialog != null) previewDialog.dismiss();
        });
        head.addView(closeBtn, new LayoutParams(dp(a, 38), dp(a, 38)));

        TextView headTitle = text(a, "Zero's Browser", 18, TEXT);
        headTitle.setTypeface(sans(a, 700));
        headTitle.setGravity(Gravity.CENTER);
        head.addView(headTitle, weight1());

        LinearLayout liveBadge = row(a);
        liveBadge.setGravity(Gravity.CENTER_VERTICAL);
        liveBadge.setPaddingRelative(dp(a, 10), dp(a, 5), dp(a, 10), dp(a, 5));
        GradientDrawable lbBg = new GradientDrawable();
        lbBg.setCornerRadius(dp(a, 99));
        lbBg.setColor(DARK ? 0x2610B981 : 0xFFDCFCE7);
        liveBadge.setBackground(lbBg);
        View liveDot = new View(a);
        GradientDrawable ldBg = new GradientDrawable();
        ldBg.setShape(GradientDrawable.OVAL);
        ldBg.setColor(0xFF10B981);
        liveDot.setBackground(ldBg);
        LayoutParams ldp = new LayoutParams(dp(a, 7), dp(a, 7));
        ldp.setMarginEnd(dp(a, 6));
        liveBadge.addView(liveDot, ldp);
        TextView liveTxt = text(a, "Live", 12, DARK ? 0xFF6EE7B7 : 0xFF047857);
        liveTxt.setTypeface(sans(a, 700));
        liveBadge.addView(liveTxt);
        head.addView(liveBadge, wrap());
        sheet.addView(head, full());

        // Framed live preview card with inner URL pill + touch shield + floating Take control pill
        FrameLayout previewCard = new FrameLayout(a);
        GradientDrawable pcBg = new GradientDrawable();
        pcBg.setCornerRadius(dp(a, 20));
        pcBg.setColor(DARK ? 0xFF141B29 : 0xFFFFFFFF);
        pcBg.setStroke(Math.max(1, dp(a, 1)), DARK ? 0x33FFFFFF : 0xFFE2E8F0);
        previewCard.setBackground(pcBg);
        previewCard.setClipToOutline(true);
        final float pcRad = dp(a, 20);
        previewCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), pcRad);
            }
        });

        LinearLayout innerFrameCol = column(a);
        // Subtle URL bar inside top of browser card (editable only when user has control)
        LinearLayout urlBar = row(a);
        urlBar.setGravity(Gravity.CENTER_VERTICAL);
        urlBar.setPaddingRelative(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        urlBar.setBackgroundColor(DARK ? 0xFF1B2333 : 0xFFF1F5F9);
        fullAddress = single(text(a, "", 12, DARK ? 0xFFCBD5E1 : 0xFF475569));
        fullAddress.setTypeface(sans(a, 600));
        fullAddress.setGravity(Gravity.CENTER);
        fullAddress.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        urlBar.addView(fullAddress, weight1());
        urlBar.setOnClickListener(v -> {
            if (hasControl) editAddress();
        });
        innerFrameCol.addView(urlBar, full());

        // Frame area with touch-lock overlay
        FrameLayout frameStack = new FrameLayout(a);
        fullFrame = new PreviewFrameView(a);
        frameStack.addView(fullFrame, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Invisible touch shield: consumes all touches while hasControl == false
        touchShield = new View(a);
        touchShield.setClickable(true);
        touchShield.setFocusable(true);
        touchShield.setOnTouchListener((v, e) -> true);
        frameStack.addView(touchShield, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Floating "Take control" / "Done · Hand back" pill centered near bottom of preview
        controlPill = row(a);
        controlPill.setGravity(Gravity.CENTER_VERTICAL);
        controlPill.setPaddingRelative(dp(a, 16), dp(a, 10), dp(a, 18), dp(a, 10));
        controlPill.setClickable(true);
        controlIcon = new ImageView(a);
        controlIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LayoutParams cip = new LayoutParams(dp(a, 18), dp(a, 18));
        cip.setMarginEnd(dp(a, 8));
        controlPill.addView(controlIcon, cip);
        controlLabel = text(a, "Take control", 14, TEXT);
        controlLabel.setTypeface(sans(a, 700));
        controlPill.addView(controlLabel);
        controlPill.setOnClickListener(v -> toggleControl());

        FrameLayout.LayoutParams cpp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cpp.bottomMargin = dp(a, 16);
        frameStack.addView(controlPill, cpp);

        innerFrameCol.addView(frameStack, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        previewCard.addView(innerFrameCol, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        int sheetFrameH = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.56f);
        LayoutParams pcp = new LayoutParams(LayoutParams.MATCH_PARENT, sheetFrameH);
        pcp.bottomMargin = dp(a, 12);
        sheet.addView(previewCard, pcp);

        // Optional JS alert/confirm row when user has control
        fullDialogRow = row(a);
        fullDialogRow.setGravity(Gravity.CENTER_VERTICAL);
        fullDialogRow.setPaddingRelative(dp(a, 12), dp(a, 6), dp(a, 8), dp(a, 6));
        fullDialogRow.setBackground(rounded(a, CARD2, 12));
        fullDialogText = text(a, "", 13, TEXT);
        fullDialogRow.addView(fullDialogText, weight1());
        Button no = button(a, a.getString(android.R.string.cancel), false);
        no.setOnClickListener(v -> answerDialog(false));
        fullDialogRow.addView(no, new LayoutParams(LayoutParams.WRAP_CONTENT, dp(a, 34)));
        Button yes = button(a, a.getString(android.R.string.ok), true);
        yes.setOnClickListener(v -> answerDialog(true));
        LayoutParams yp = new LayoutParams(LayoutParams.WRAP_CONTENT, dp(a, 34));
        yp.setMarginStart(dp(a, 6));
        fullDialogRow.addView(yes, yp);
        fullDialogRow.setVisibility(View.GONE);
        LayoutParams drp = full();
        drp.bottomMargin = dp(a, 8);
        sheet.addView(fullDialogRow, drp);

        // Optional typing row (shown only when user has control & taps keyboard button)
        fullTyping = row(a);
        fullTyping.setGravity(Gravity.CENTER_VERTICAL);
        fullTyping.setPaddingRelative(dp(a, 6), dp(a, 4), dp(a, 6), dp(a, 8));
        fullField = new EditText(a);
        Ui.caret(fullField);
        fullField.setHint(R.string.browser_type_hint);
        fullField.setHintTextColor(MUTED);
        fullField.setTextColor(TEXT);
        fullField.setTextSize(14);
        fullField.setSingleLine(true);
        fullField.setImeOptions(EditorInfo.IME_ACTION_SEND);
        fullField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        fullField.setPaddingRelative(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        fullField.setBackground(outlined(a, BG, 12, OUTLINE, 1));
        fullField.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEND || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                typeNow();
                return true;
            }
            return false;
        });
        fullTyping.addView(fullField, weight1());
        Button bs = button(a, "⌫", false);
        bs.setOnClickListener(v -> Browser.later(() -> Browser.key(key, "Backspace")));
        LayoutParams bsp = new LayoutParams(dp(a, 44), dp(a, 38));
        bsp.setMarginStart(dp(a, 6));
        fullTyping.addView(bs, bsp);
        Button enter = button(a, a.getString(R.string.browser_enter), false);
        enter.setOnClickListener(v -> {
            String t = fullField.getText().toString();
            fullField.setText("");
            Browser.later(() -> {
                if (!t.isEmpty()) Browser.insertText(key, t);
                Browser.key(key, "Enter");
            });
        });
        LayoutParams ep = new LayoutParams(LayoutParams.WRAP_CONTENT, dp(a, 38));
        ep.setMarginStart(dp(a, 6));
        fullTyping.addView(enter, ep);
        fullTyping.setVisibility(View.GONE);
        sheet.addView(fullTyping, full());

        // Bottom Manus-style status row: [globe tile]  Zero is using Browser / URL   [back][kb] (when unlocked)
        LinearLayout foot = row(a);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout globeTile = new FrameLayout(a);
        globeTile.setBackground(rounded(a, DARK ? 0x22FFFFFF : 0xFFEFF4FF, 12));
        ImageView globeIv = icon(a, R.drawable.ms_public, DARK ? 0xFFE2E8F0 : 0xFF334155, 22);
        globeTile.addView(globeIv, new FrameLayout.LayoutParams(dp(a, 22), dp(a, 22), Gravity.CENTER));
        foot.addView(globeTile, new LayoutParams(dp(a, 42), dp(a, 42)));

        LinearLayout footText = column(a);
        footText.setPaddingRelative(dp(a, 12), 0, dp(a, 8), 0);
        statusTitle = single(text(a, "Zero is using Browser", 15, TEXT));
        statusTitle.setTypeface(sans(a, 700));
        footText.addView(statusTitle);
        statusSub = single(text(a, "", 12, MUTED));
        statusSub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        footText.addView(statusSub);
        foot.addView(footText, weight1());

        // Quick Back & Keyboard buttons — shown ONLY after user taps Take control
        fullControlsRow = row(a);
        fullControlsRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton backBtn = iconButton(a, R.drawable.ms_arrow_back, a.getString(R.string.browser_back), TEXT);
        backBtn.setOnClickListener(v -> Browser.later(() -> Browser.back(key)));
        fullControlsRow.addView(backBtn, new LayoutParams(dp(a, 38), dp(a, 38)));
        ImageButton kbBtn = iconButton(a, R.drawable.ms_keyboard_hide, a.getString(R.string.browser_keyboard), TEXT);
        kbBtn.setRotation(180);
        kbBtn.setOnClickListener(v -> {
            boolean open = fullTyping.getVisibility() != View.VISIBLE;
            fullTyping.setVisibility(open ? View.VISIBLE : View.GONE);
            if (open) {
                fullField.requestFocus();
                fullField.postDelayed(() -> {
                    InputMethodManager imm = a.getSystemService(InputMethodManager.class);
                    if (imm != null) imm.showSoftInput(fullField, 0);
                }, 120);
            }
        });
        fullControlsRow.addView(kbBtn, new LayoutParams(dp(a, 38), dp(a, 38)));
        fullControlsRow.setVisibility(View.GONE);
        foot.addView(fullControlsRow, wrap());
        sheet.addView(foot, full());

        previewDialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        previewDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        previewDialog.setContentView(sheet);
        Window w = previewDialog.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.45f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        previewDialog.setOnDismissListener(d -> {
            removeCallbacks(followMarks);
            if (fullWatching && fullFrame != null) {
                fullWatching = false;
                Browser.unwatch(key, fullFrame);
            }
            // If user dismissed without handing back, keep paused state intact; reset sheet UI lock on next open
            hasControl = false;
            fullFrame = null;
            touchShield = null;
            controlPill = null;
            previewDialog = null;
            refresh();
        });
        previewDialog.show();
        refresh();
        removeCallbacks(followMarks);
        followMarks.run();
    }

    private void toggleControl() {
        hasControl = !hasControl;
        BuddyService svc = BuddyService.get();
        if (hasControl) {
            Browser.touched(key);
            if (svc != null) svc.pauseForBrowser(key);
        } else {
            if (svc != null && svc.pausedForBrowser()) svc.resume();
        }
        refresh();
    }

    private void typeNow() {
        if (!hasControl || fullField == null) return;
        String t = fullField.getText().toString();
        if (t.isEmpty()) return;
        fullField.setText("");
        Browser.touched(key);
        Browser.later(() -> Browser.insertText(key, t));
    }

    private void answerDialog(boolean ok) {
        if (!hasControl) return;
        Browser.touched(key);
        Browser.later(() -> Browser.answerDialog(key, ok));
    }

    private void editAddress() {
        if (!hasControl) return;
        LinearLayout c = column(a);
        c.addView(title(a, a.getString(R.string.browser_go_title), 18));
        EditText url = new EditText(a);
        Ui.caret(url);
        String[] page = Browser.page(key);
        url.setText(page == null || "about:blank".equals(page[0]) ? "" : page[0]);
        url.setSelectAllOnFocus(true);
        url.setHint(R.string.browser_address_hint);
        url.setHintTextColor(MUTED);
        url.setTextColor(TEXT);
        url.setSingleLine(true);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setImeOptions(EditorInfo.IME_ACTION_GO);
        url.setPaddingRelative(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        url.setBackground(outlined(a, BG, 12, OUTLINE, 1));
        LayoutParams up = full();
        up.topMargin = dp(a, 12);
        c.addView(url, up);
        Button go = button(a, a.getString(R.string.browser_go), true);
        LayoutParams gp = new LayoutParams(LayoutParams.MATCH_PARENT, dp(a, 48));
        gp.topMargin = dp(a, 12);
        c.addView(go, gp);
        Dialog d = bottomSheet(a, c);
        Runnable open = () -> {
            String u = url.getText().toString().trim();
            d.dismiss();
            if (u.isEmpty()) return;
            String to = u.matches("(?i)^https?://.*") ? u : u.contains(".") && !u.contains(" ") ? "https://" + u
                    : "https://duckduckgo.com/?q=" + Uri.encode(u);
            Browser.touched(key);
            Browser.later(() -> {
                if (Browser.ensure(a, 120_000) == null) Browser.navigate(key, to);
            });
        };
        go.setOnClickListener(v -> open.run());
        url.setOnEditorActionListener((v, id, e) -> {
            open.run();
            return true;
        });
        d.show();
    }

    private static String displayHost(String raw) {
        if (raw == null || raw.isEmpty() || "about:blank".equals(raw)) return "";
        try {
            Uri u = Uri.parse(raw);
            String h = u.getHost();
            return h == null || h.isEmpty() ? raw : h;
        } catch (Throwable e) {
            return raw;
        }
    }

    // --------------------------------------------------------- Mini live thumb

    private final class ThumbView extends View implements Browser.Frames {
        private Bitmap bmp;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF dst = new RectF();

        ThumbView(Context c) {
            super(c);
        }

        @Override
        public void onFrame(Bitmap b, float w, float h) {
            post(() -> {
                bmp = b;
                invalidate();
            });
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (bmp == null) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(0xFF10B981);
                c.drawCircle(getWidth() / 2f, getHeight() / 2f, dp(a, 6), p);
                return;
            }
            float vw = getWidth(), vh = getHeight();
            float s = Math.max(vw / bmp.getWidth(), vh / bmp.getHeight());
            float w = bmp.getWidth() * s, h = bmp.getHeight() * s;
            dst.set((vw - w) / 2f, 0, (vw + w) / 2f, h);
            c.drawBitmap(bmp, null, dst, paint);
        }
    }

    // --------------------------------------------------------- Full live frame

    private final class PreviewFrameView extends View implements Browser.Frames {
        private Bitmap bitmap;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF dst = new RectF();
        private final int slop = ViewConfiguration.get(a).getScaledTouchSlop();
        private float downX, downY, lastX, lastY, pendingDy, pendingDx;
        private boolean dragging;
        private long lastWheel;
        private final Paint markStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint markFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint markText = new Paint(Paint.ANTI_ALIAS_FLAG);

        PreviewFrameView(Context c) {
            super(c);
            setBackgroundColor(DARK ? 0xFF0F172A : 0xFFF1F5F9);
            markStroke.setStyle(Paint.Style.STROKE);
            markStroke.setStrokeWidth(dp(a, 3));
            markStroke.setColor(ACCENT);
            markFill.setColor(ACCENT);
            markText.setColor(ON_ACCENT);
            markText.setTextSize(dp(a, 13));
            markText.setTypeface(sans(a, 600));
        }

        @Override
        public void onFrame(Bitmap b, float w, float h) {
            post(() -> {
                bitmap = b;
                invalidate();
            });
        }

        private void place() {
            float vw = getWidth(), vh = getHeight();
            float s = Math.min(vw / Browser.WIDTH, vh / Browser.HEIGHT);
            float w = Browser.WIDTH * s, h = Browser.HEIGHT * s;
            dst.set((vw - w) / 2f, (vh - h) / 2f, (vw + w) / 2f, (vh + h) / 2f);
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (bitmap == null) {
                Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
                t.setColor(MUTED);
                t.setTextSize(dp(a, 13));
                t.setTextAlign(Paint.Align.CENTER);
                String msg = a.getString(Browser.state == Browser.State.INSTALLING
                        ? R.string.browser_installing : R.string.browser_starting);
                c.drawText(msg, getWidth() / 2f, getHeight() / 2f, t);
                return;
            }
            place();
            c.save();
            c.clipRect(0, 0, getWidth(), getHeight());
            c.drawBitmap(bitmap, null, dst, paint);
            drawMarks(c);
            c.restore();
        }

        private void drawMarks(Canvas c) {
            JSONArray m = Browser.marks(key), b = boxes;
            if (m == null || b == null) return;
            float s = dst.width() / Browser.WIDTH, pad = dp(a, 4);
            for (int i = 0; i < m.length() && i < b.length(); i++) {
                JSONObject r = b.optJSONObject(i);
                if (r == null) continue;
                RectF box = new RectF(dst.left + (float) r.optDouble("x") * s - pad,
                        dst.top + (float) r.optDouble("y") * s - pad,
                        dst.left + (float) (r.optDouble("x") + r.optDouble("w")) * s + pad,
                        dst.top + (float) (r.optDouble("y") + r.optDouble("h")) * s + pad);
                if (box.bottom < dst.top || box.top > dst.bottom) continue;
                c.drawRoundRect(box, dp(a, 8), dp(a, 8), markStroke);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!hasControl) return false; // double guard: never accept touch while locked
            place();
            float s = dst.width() / Browser.WIDTH;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    downX = lastX = e.getX();
                    downY = lastY = e.getY();
                    dragging = false;
                    pendingDx = pendingDy = 0;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && Math.hypot(e.getX() - downX, e.getY() - downY) > slop) {
                        dragging = true;
                        Browser.touched(key);
                    }
                    if (dragging) {
                        pendingDy += (lastY - e.getY()) / s;
                        pendingDx += (lastX - e.getX()) / s;
                        lastX = e.getX();
                        lastY = e.getY();
                        if (System.currentTimeMillis() - lastWheel > 60) flushWheel(e, s);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        flushWheel(e, s);
                    } else if (dst.contains(e.getX(), e.getY())) {
                        double x = (e.getX() - dst.left) / s, y = (e.getY() - dst.top) / s;
                        Browser.touched(key);
                        Browser.later(() -> Browser.click(key, x, y));
                        performClick();
                    }
                    return true;
                default:
                    return true;
            }
        }

        private void flushWheel(MotionEvent e, float s) {
            lastWheel = System.currentTimeMillis();
            if (Math.abs(pendingDy) < 1 && Math.abs(pendingDx) < 1) return;
            final double dx = pendingDx, dy = pendingDy;
            final double x = Math.max(1, Math.min(Browser.WIDTH - 1, (e.getX() - dst.left) / s));
            final double y = Math.max(1, Math.min(Browser.HEIGHT - 1, (e.getY() - dst.top) / s));
            pendingDx = pendingDy = 0;
            Browser.later(() -> Browser.wheel(key, x, y, dx, dy));
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }
    }
}
