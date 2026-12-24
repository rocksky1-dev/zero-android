package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Clean bottom sheet for real Piper TTS:
 * - Fetches live official neural voices from HuggingFace (rhasspy/piper-voices/voices.json)
 * - Shows honest runtime status (never fakes READY if the binary cannot run)
 * - Filter chips: All / Hindi / English / Installed
 * - Plays ONLY real Piper neural audio via Demo (no robotic espeak-ng fallback)
 */
final class ZeroPiperSheet {
    private static final String FILTER_ALL = "all";
    private static final String FILTER_HI = "hi";
    private static final String FILTER_EN = "en";
    private static final String FILTER_INSTALLED = "installed";

    private ZeroPiperSheet() {}

    static void show(Activity a, Runnable onUpdated) {
        if (a == null || a.isFinishing()) return;
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final LinearLayout[] holder = new LinearLayout[1];
        final String[] activeFilter = {FILTER_ALL};
        final boolean[] fetchingCatalog = {false};
        final boolean[] healthChecked = {false};
        final List<ZeroPiper.VoiceDef> voices = new ArrayList<>(ZeroPiper.getKnownVoices(a));

        Runnable rebuild = new Runnable() {
            @Override
            public void run() {
                if (a.isFinishing()) return;
                LinearLayout sheet = buildContent(a, d, this, onUpdated, voices, activeFilter, fetchingCatalog);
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

        // Real engine health check (never fake READY)
        if (!healthChecked[0] && ZeroPiper.isEngineInstalled(a)) {
            healthChecked[0] = true;
            ZeroPiper.checkEngineHealth(a, rebuild);
        }

        // Auto-fetch latest official HuggingFace voice catalog
        fetchingCatalog[0] = true;
        rebuild.run();
        ZeroPiper.fetchCatalog(a, (list, fromNet, err) -> {
            fetchingCatalog[0] = false;
            if (list != null && !list.isEmpty()) {
                voices.clear();
                voices.addAll(list);
            }
            rebuild.run();
        });
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private static LinearLayout buildContent(
            Activity a,
            Dialog d,
            Runnable rebuild,
            Runnable onUpdated,
            List<ZeroPiper.VoiceDef> allVoices,
            String[] activeFilter,
            boolean[] fetchingCatalog
    ) {
        boolean installed = ZeroPiper.isInstalled(a);
        boolean verified = ZeroPiper.isEngineVerified();
        String engineErr = ZeroPiper.lastError();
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
        sub.setText(fetchingCatalog[0]
                ? "Fetching real voices from HuggingFace…"
                : allVoices.size() + " real neural voices • No robotic fallback");
        sub.setTextSize(12f);
        sub.setTextColor(Color.parseColor("#64748B"));
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView pill = new TextView(a);
        pill.setTextSize(10.5f);
        pill.setTypeface(Ui.sans(a, 700));
        pill.setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4));
        GradientDrawable pBg = new GradientDrawable();
        pBg.setCornerRadius(dp(a, 99));
        if (installed && verified) {
            pill.setText("✓ READY");
            pill.setTextColor(Color.parseColor("#047857"));
            pBg.setColor(Color.parseColor("#D1FAE5"));
        } else if (installed && !engineErr.isEmpty()) {
            pill.setText("⚠ ERROR");
            pill.setTextColor(Color.parseColor("#B91C1C"));
            pBg.setColor(Color.parseColor("#FEE2E2"));
        } else if (installed) {
            pill.setText("CHECKING…");
            pill.setTextColor(Color.parseColor("#92400E"));
            pBg.setColor(Color.parseColor("#FEF3C7"));
        } else {
            pill.setText("REAL NEURAL");
            pill.setTextColor(Color.parseColor("#1D4ED8"));
            pBg.setColor(Color.parseColor("#DBEAFE"));
        }
        pill.setBackground(pBg);
        head.addView(pill);
        sheet.addView(head);

        // Honest error banner if Piper binary fails on Alpine musl
        if (!engineErr.isEmpty()) {
            TextView errBanner = new TextView(a);
            errBanner.setText("Real Piper binary error (fake espeak-ng disabled):\n" + engineErr);
            errBanner.setTextSize(11.5f);
            errBanner.setTextColor(Color.parseColor("#991B1B"));
            errBanner.setPadding(dp(a, 12), dp(a, 9), dp(a, 12), dp(a, 9));
            GradientDrawable eb = new GradientDrawable();
            eb.setColor(Color.parseColor("#FEF2F2"));
            eb.setCornerRadius(dp(a, 12));
            eb.setStroke(dp(a, 1), Color.parseColor("#FECACA"));
            errBanner.setBackground(eb);
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ep.topMargin = dp(a, 10);
            sheet.addView(errBanner, ep);
        }

        // Filter row + Fetch button
        HorizontalScrollView filterScroll = new HorizontalScrollView(a);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filterRow = new LinearLayout(a);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);

        String[][] filters = {
                {FILTER_ALL, "All"},
                {FILTER_HI, "Hindi"},
                {FILTER_EN, "English"},
                {FILTER_INSTALLED, "Installed"}
        };
        for (String[] f : filters) {
            boolean active = f[0].equals(activeFilter[0]);
            TextView chip = pillBtn(a, f[1], active ? "#2563EB" : "#F1F5F9", active ? "#FFFFFF" : "#334155");
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            fp.setMarginEnd(dp(a, 8));
            chip.setOnClickListener(v -> {
                activeFilter[0] = f[0];
                rebuild.run();
            });
            filterRow.addView(chip, fp);
        }

        TextView refreshBtn = pillBtn(a, fetchingCatalog[0] ? "Fetching…" : "↻ Fetch Voices", "#E0EAFF", "#1D4ED8");
        refreshBtn.setOnClickListener(v -> {
            if (fetchingCatalog[0]) return;
            fetchingCatalog[0] = true;
            rebuild.run();
            ZeroPiper.fetchCatalog(a, (list, fromNet, err) -> {
                fetchingCatalog[0] = false;
                if (list != null && !list.isEmpty()) {
                    allVoices.clear();
                    allVoices.addAll(list);
                }
                Toast.makeText(a,
                        fromNet ? ("Fetched " + list.size() + " real Piper voices!") : ("Fetch failed: " + err),
                        Toast.LENGTH_SHORT).show();
                rebuild.run();
            });
        });
        filterRow.addView(refreshBtn);
        filterScroll.addView(filterRow);
        LinearLayout.LayoutParams fsp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        fsp.topMargin = dp(a, 12);
        sheet.addView(filterScroll, fsp);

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
        pcp.topMargin = dp(a, 10);
        sheet.addView(progCard, pcp);

        // Demo status text
        TextView demoStatus = new TextView(a);
        demoStatus.setTextSize(12);
        demoStatus.setTextColor(Color.parseColor("#1D4ED8"));
        demoStatus.setPadding(dp(a, 4), dp(a, 8), dp(a, 4), 0);
        demoStatus.setVisibility(View.GONE);
        sheet.addView(demoStatus);

        // Voices list (capped height so bottom sheet stays sleek and scrollable)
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
                Toast.makeText(a, "Real Piper TTS installed! Tap Demo to hear it.", Toast.LENGTH_SHORT).show();
                rebuild.run();
            }

            @Override
            public void onError(String message) {
                busy[0] = false;
                progCard.setVisibility(View.VISIBLE);
                progStep.setText("Error: " + message);
                speedTxt.setText("");
                if (actionBtnRef[0] != null && !installed) {
                    actionBtnRef[0].setText("Retry Install Piper TTS");
                }
                Toast.makeText(a, message, Toast.LENGTH_LONG).show();
                rebuild.run();
            }
        };

        int shown = 0;
        for (ZeroPiper.VoiceDef v : allVoices) {
            boolean hasVoice = ZeroPiper.isVoiceInstalled(a, v.id);
            if (FILTER_HI.equals(activeFilter[0]) && !v.langCode.startsWith("hi_")) continue;
            if (FILTER_EN.equals(activeFilter[0]) && !v.langCode.startsWith("en_")) continue;
            if (FILTER_INSTALLED.equals(activeFilter[0]) && !hasVoice) continue;
            if (shown >= 60 && !hasVoice) continue; // keep UI snappy
            shown++;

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
            vn.setTextSize(14f);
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
                    demoStatus.setTextColor(Color.parseColor("#1D4ED8"));
                    ZeroPiper.demo(a, v.id, v.demoText, (status, isBusy) -> {
                        demoStatus.setText(status);
                        demoStatus.setTextColor(Color.parseColor(
                                status.startsWith("Piper error") ? "#B91C1C" : "#1D4ED8"));
                        demoStatus.setVisibility(View.VISIBLE);
                    });
                });
                card.addView(demoBtn);
            } else {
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
                } else if (!busy[0]) {
                    busy[0] = true;
                    ZeroPiper.downloadVoice(a, v.id, installCb);
                }
            });

            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(a, 10);
            list.addView(card, cp);
        }

        if (shown == 0) {
            TextView empty = new TextView(a);
            empty.setText("No voices in this filter yet. Tap 'All' or 'Fetch Voices'.");
            empty.setTextSize(12.5f);
            empty.setTextColor(Color.parseColor("#64748B"));
            empty.setPadding(dp(a, 6), dp(a, 18), dp(a, 6), dp(a, 18));
            empty.setGravity(Gravity.CENTER);
            list.addView(empty);
        }

        sv.addView(list);
        int maxListH = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.42f);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, maxListH);
        svp.topMargin = dp(a, 6);
        sheet.addView(sv, svp);

        // Primary bottom action button
        TextView actionBtn = new TextView(a);
        actionBtnRef[0] = actionBtn;
        actionBtn.setTextSize(15f);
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
            actionBtn.setText("Install Real Piper TTS (Ryan • ~88 MB)");
            actionBtn.setOnClickListener(view -> {
                if (busy[0]) return;
                busy[0] = true;
                actionBtn.setText("Installing…");
                ZeroPiper.installEngineAndVoice(a, ZeroPiper.VOICES[0].id, installCb);
            });
        } else {
            ZeroPiper.VoiceDef cur = ZeroPiper.findVoice(a, activeVoice);
            actionBtn.setText("▶ Play Real Demo: " + cur.name);
            actionBtn.setOnClickListener(view -> {
                demoStatus.setVisibility(View.VISIBLE);
                demoStatus.setTextColor(Color.parseColor("#1D4ED8"));
                ZeroPiper.demo(a, cur.id, cur.demoText, (status, isBusy) -> {
                    demoStatus.setText(status);
                    demoStatus.setTextColor(Color.parseColor(
                            status.startsWith("Piper error") ? "#B91C1C" : "#1D4ED8"));
                    demoStatus.setVisibility(View.VISIBLE);
                });
            });
        }

        LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        abp.topMargin = dp(a, 14);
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
