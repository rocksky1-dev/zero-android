package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Clean bottom sheet for installing Piper TTS, watching real-time download speed & progress,
 * selecting installed voices, and playing the "Hi, I am Zero!" demo.
 */
final class ZeroPiperSheet {
    private ZeroPiperSheet() {}

    static void show(Activity a, Runnable onUpdated) {
        if (a == null || a.isFinishing()) return;
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final LinearLayout[] holder = new LinearLayout[1];

        Runnable rebuild = new Runnable() {
            @Override
            public void run() {
                LinearLayout sheet = buildContent(a, d, this, onUpdated);
                if (holder[0] == null) {
                    holder[0] = new LinearLayout(a);
                    holder[0].setOrientation(LinearLayout.VERTICAL);
                    holder[0].addView(sheet);
                    d.setContentView(holder[0]);
                } else {
                    holder[0].removeAllViews();
                    holder[0].addView(sheet);
                }
            }
        };

        rebuild.run();
        if (d.getWindow() != null) {
            d.getWindow().setGravity(Gravity.BOTTOM);
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            d.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        d.setOnDismissListener(di -> ZeroPiper.cancelInstall());
        d.show();
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private static LinearLayout buildContent(Activity a, Dialog d, Runnable rebuild, Runnable onUpdated) {
        boolean installed = ZeroPiper.isInstalled(a);
        String activeVoice = ZeroPiper.activeVoiceId(a);

        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(a, 20), dp(a, 14), dp(a, 20), dp(a, 22));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#FAFCFF"));
        bg.setCornerRadii(new float[]{dp(a, 26), dp(a, 26), dp(a, 26), dp(a, 26), 0, 0, 0, 0});
        sheet.setBackground(bg);

        // Grab handle
        View handle = new View(a);
        GradientDrawable hBg = new GradientDrawable();
        hBg.setColor(Color.parseColor("#CBD5E1"));
        hBg.setCornerRadius(dp(a, 4));
        handle.setBackground(hBg);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(a, 40), dp(a, 4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(a, 14);
        sheet.addView(handle, hp);

        // Header
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(a);
        title.setText(installed ? "Piper TTS Voices" : "Install Piper TTS");
        title.setTextSize(19);
        title.setTextColor(Color.parseColor("#0B1636"));
        title.setTypeface(Ui.sans(a, 700));
        titles.addView(title);

        TextView sub = new TextView(a);
        sub.setText(installed
                ? "Offline neural voice • Select a voice or tap Demo"
                : "Fast offline neural voice — replaces Android's robotic TTS");
        sub.setTextSize(12.5f);
        sub.setTextColor(Color.parseColor("#64748B"));
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (installed) {
            TextView pill = new TextView(a);
            pill.setText("✓ READY");
            pill.setTextSize(11);
            pill.setTextColor(Color.parseColor("#047857"));
            pill.setTypeface(Ui.sans(a, 700));
            pill.setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4));
            GradientDrawable pBg = new GradientDrawable();
            pBg.setColor(Color.parseColor("#D1FAE5"));
            pBg.setCornerRadius(dp(a, 99));
            pill.setBackground(pBg);
            head.addView(pill);
        }
        sheet.addView(head);

        // Progress card (hidden until download/install starts)
        LinearLayout progCard = new LinearLayout(a);
        progCard.setOrientation(LinearLayout.VERTICAL);
        progCard.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        GradientDrawable pcBg = new GradientDrawable();
        pcBg.setColor(Color.parseColor("#EEF4FF"));
        pcBg.setCornerRadius(dp(a, 14));
        pcBg.setStroke(dp(a, 1), Color.parseColor("#C7D9FF"));
        progCard.setBackground(pcBg);
        progCard.setVisibility(View.GONE);

        TextView progStep = new TextView(a);
        progStep.setText("Preparing…");
        progStep.setTextSize(13);
        progStep.setTextColor(Color.parseColor("#0B1636"));
        progStep.setTypeface(Ui.sans(a, 600));
        progCard.addView(progStep);

        ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(0);
        LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 8));
        pbp.topMargin = dp(a, 8);
        pbp.bottomMargin = dp(a, 6);
        progCard.addView(pb, pbp);

        LinearLayout statsRow = new LinearLayout(a);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView bytesTxt = new TextView(a);
        bytesTxt.setTextSize(12);
        bytesTxt.setTextColor(Color.parseColor("#475569"));
        statsRow.addView(bytesTxt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView speedTxt = new TextView(a);
        speedTxt.setTextSize(12);
        speedTxt.setTextColor(Color.parseColor("#1D4ED8"));
        speedTxt.setTypeface(Ui.sans(a, 700));
        statsRow.addView(speedTxt);
        progCard.addView(statsRow);

        LinearLayout.LayoutParams pcp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pcp.topMargin = dp(a, 12);
        sheet.addView(progCard, pcp);

        // Demo status text
        TextView demoStatus = new TextView(a);
        demoStatus.setTextSize(12);
        demoStatus.setTextColor(Color.parseColor("#1D4ED8"));
        demoStatus.setPadding(dp(a, 4), dp(a, 8), dp(a, 4), 0);
        demoStatus.setVisibility(View.GONE);
        sheet.addView(demoStatus);

        // Voices list
        ScrollView sv = new ScrollView(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);

        final boolean[] busy = {false};
        final TextView[] actionBtnRef = new TextView[1];

        ZeroPiper.ProgressListener installCb = new ZeroPiper.ProgressListener() {
            @Override
            public void onProgress(String stepText, int percent, String speedText, String bytesText) {
                progCard.setVisibility(View.VISIBLE);
                progStep.setText(stepText + " (" + percent + "%)");
                pb.setProgress(percent);
                bytesTxt.setText(bytesText == null ? "" : bytesText);
                speedTxt.setText(speedText == null ? "" : speedText);
            }

            @Override
            public void onDone() {
                busy[0] = false;
                Prefs.setSpeechEngine(a, "piper");
                Prefs.setSpeakReplies(a, true);
                if (onUpdated != null) onUpdated.run();
                Toast.makeText(a, "Piper TTS installed! Tap Demo to hear Zero.", Toast.LENGTH_SHORT).show();
                rebuild.run();
            }

            @Override
            public void onError(String message) {
                busy[0] = false;
                progStep.setText("Error: " + message);
                speedTxt.setText("");
                if (actionBtnRef[0] != null && !installed) {
                    actionBtnRef[0].setText("Retry Install Piper TTS");
                }
                Toast.makeText(a, message, Toast.LENGTH_LONG).show();
            }
        };

        for (ZeroPiper.VoiceDef v : ZeroPiper.VOICES) {
            boolean hasVoice = ZeroPiper.isVoiceInstalled(a, v.id);
            boolean selected = hasVoice && v.id.equals(activeVoice) && "piper".equals(Prefs.speechEngine(a));

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(a, 14), dp(a, 12), dp(a, 12), dp(a, 12));
            GradientDrawable cBg = new GradientDrawable();
            cBg.setColor(selected ? Color.parseColor("#EEF4FF") : Color.WHITE);
            cBg.setCornerRadius(dp(a, 14));
            cBg.setStroke(dp(a, selected ? 2 : 1), Color.parseColor(selected ? "#2563EB" : "#E2E8F0"));
            card.setBackground(cBg);

            LinearLayout info = new LinearLayout(a);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView vn = new TextView(a);
            vn.setText(v.name + (selected ? "  ✓" : ""));
            vn.setTextSize(14.5f);
            vn.setTextColor(Color.parseColor("#0B1636"));
            vn.setTypeface(Ui.sans(a, 600));
            info.addView(vn);
            TextView vs = new TextView(a);
            vs.setText(v.subtitle + " • " + v.approxSize);
            vs.setTextSize(11.5f);
            vs.setTextColor(Color.parseColor("#64748B"));
            info.addView(vs);
            card.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (hasVoice && ZeroPiper.isEngineInstalled(a)) {
                TextView demoBtn = pillBtn(a, "▶ Demo", "#E0EAFF", "#1D4ED8");
                demoBtn.setOnClickListener(view -> {
                    demoStatus.setVisibility(View.VISIBLE);
                    ZeroPiper.demo(a, v.id, "Hi, I am Zero!", (status, isBusy) -> {
                        demoStatus.setText(status);
                        demoStatus.setVisibility(View.VISIBLE);
                    });
                });
                card.addView(demoBtn);
            } else if (installed) {
                TextView dlBtn = pillBtn(a, "Get " + v.approxSize, "#F1F5F9", "#334155");
                dlBtn.setOnClickListener(view -> {
                    if (busy[0]) return;
                    busy[0] = true;
                    ZeroPiper.downloadVoice(a, v.id, installCb);
                });
                card.addView(dlBtn);
            }

            card.setOnClickListener(view -> {
                if (hasVoice && ZeroPiper.isEngineInstalled(a)) {
                    Prefs.setPiperVoice(a, v.id);
                    Prefs.setSpeechEngine(a, "piper");
                    Prefs.setSpeakReplies(a, true);
                    if (onUpdated != null) onUpdated.run();
                    rebuild.run();
                } else if (installed && !busy[0]) {
                    busy[0] = true;
                    ZeroPiper.downloadVoice(a, v.id, installCb);
                }
            });

            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(a, 10);
            list.addView(card, cp);
        }

        sv.addView(list);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        svp.topMargin = dp(a, 6);
        sheet.addView(sv, svp);

        // Primary bottom action button
        TextView actionBtn = new TextView(a);
        actionBtnRef[0] = actionBtn;
        actionBtn.setTextSize(15.5f);
        actionBtn.setTextColor(Color.WHITE);
        actionBtn.setTypeface(Ui.sans(a, 700));
        actionBtn.setGravity(Gravity.CENTER);
        actionBtn.setPadding(0, dp(a, 13), 0, dp(a, 13));
        GradientDrawable abBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#2563EB"), Color.parseColor("#7C3AED")});
        abBg.setCornerRadius(dp(a, 99));
        actionBtn.setBackground(abBg);
        actionBtn.setElevation(dp(a, 4));

        if (!installed) {
            actionBtn.setText("Install Piper TTS (Ryan • ~88 MB)");
            actionBtn.setOnClickListener(view -> {
                if (busy[0]) return;
                busy[0] = true;
                actionBtn.setText("Installing…");
                ZeroPiper.installEngineAndVoice(a, ZeroPiper.VOICES[0].id, installCb);
            });
        } else {
            actionBtn.setText("▶ Play Demo: \"Hi, I am Zero!\"");
            actionBtn.setOnClickListener(view -> {
                demoStatus.setVisibility(View.VISIBLE);
                ZeroPiper.demo(a, ZeroPiper.activeVoiceId(a), "Hi, I am Zero!", (status, isBusy) -> {
                    demoStatus.setText(status);
                    demoStatus.setVisibility(View.VISIBLE);
                });
            });
        }

        LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        abp.topMargin = dp(a, 16);
        sheet.addView(actionBtn, abp);

        return sheet;
    }

    private static TextView pillBtn(Activity a, String text, String bgHex, String fgHex) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTextColor(Color.parseColor(fgHex));
        tv.setTypeface(Ui.sans(a, 600));
        tv.setPadding(dp(a, 12), dp(a, 7), dp(a, 12), dp(a, 7));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor(bgHex));
        g.setCornerRadius(dp(a, 99));
        tv.setBackground(g);
        return tv;
    }
}
