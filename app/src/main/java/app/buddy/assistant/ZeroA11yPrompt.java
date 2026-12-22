package app.buddy.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/**
 * Clean, unmistakable center UI popup when Android Accessibility is OFF.
 * Tapping "Turn On Accessibility" redirects straight to Android's Accessibility settings page.
 */
final class ZeroA11yPrompt {
    private static WeakReference<Dialog> showingRef = new WeakReference<>(null);
    private static boolean dismissedThisSession = false;

    private ZeroA11yPrompt() {
    }

    /** Reset session dismiss flag (e.g. when app comes back from background). */
    static void resetDismiss() {
        dismissedThisSession = false;
    }

    /**
     * Show the Accessibility OFF popup if the service is currently disabled.
     * @param a hosting Activity
     * @param force true when triggered by a user action needing Accessibility (ignores soft dismiss)
     */
    static void showIfOff(Activity a, boolean force) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        if (SetupState.accessibilityEnabled(a)) {
            dismissedThisSession = false;
            dismissCurrent();
            return;
        }
        if (!force && dismissedThisSession) return;
        Dialog existing = showingRef.get();
        if (existing != null && existing.isShowing()) return;

        a.runOnUiThread(() -> {
            if (a.isFinishing() || a.isDestroyed() || SetupState.accessibilityEnabled(a)) return;
            Dialog cur = showingRef.get();
            if (cur != null && cur.isShowing()) return;

            final Dialog d = new Dialog(a);
            d.setCancelable(true);

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(a, 24), dp(a, 24), dp(a, 24), dp(a, 20));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.WHITE);
            bg.setCornerRadius(dp(a, 24));
            bg.setStroke(dp(a, 1), Color.parseColor("#E2E8F0"));
            card.setBackground(bg);

            // Icon badge
            ImageView icon = new ImageView(a);
            icon.setImageResource(R.drawable.ic_zero_settings);
            icon.setColorFilter(Color.parseColor("#2563EB"));
            icon.setPadding(dp(a, 14), dp(a, 14), dp(a, 14), dp(a, 14));
            GradientDrawable icBg = new GradientDrawable();
            icBg.setShape(GradientDrawable.OVAL);
            icBg.setColor(Color.parseColor("#EFF6FF"));
            icon.setBackground(icBg);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(a, 54), dp(a, 54));
            icLp.bottomMargin = dp(a, 14);
            card.addView(icon, icLp);

            // Title
            TextView title = new TextView(a);
            title.setText("Accessibility is Off");
            title.setTextSize(19);
            title.setTextColor(Color.parseColor("#0F172A"));
            title.setTypeface(Ui.sans(a, 700));
            title.setGravity(Gravity.CENTER);
            card.addView(title);

            // Subtitle
            TextView msg = new TextView(a);
            msg.setText("Turn on Zero Accessibility to tap buttons accurately, scroll, read screens, and use the smooth AI cursor.");
            msg.setTextSize(13.5f);
            msg.setTextColor(Color.parseColor("#475569"));
            msg.setGravity(Gravity.CENTER);
            msg.setPadding(0, dp(a, 8), 0, dp(a, 20));
            card.addView(msg);

            // Primary Turn On button
            TextView turnOn = new TextView(a);
            turnOn.setText("Turn On Accessibility");
            turnOn.setTextSize(15);
            turnOn.setTextColor(Color.WHITE);
            turnOn.setTypeface(Ui.sans(a, 700));
            turnOn.setGravity(Gravity.CENTER);
            turnOn.setPadding(0, dp(a, 14), 0, dp(a, 14));
            GradientDrawable btnBg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{Color.parseColor("#2563EB"), Color.parseColor("#7C3AED")});
            btnBg.setCornerRadius(dp(a, 99));
            turnOn.setBackground(btnBg);
            turnOn.setOnClickListener(v -> {
                dismissedThisSession = true;
                try { d.dismiss(); } catch (Throwable ignored) {}
                try {
                    Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    a.startActivity(i);
                } catch (Throwable ignored) {}
            });
            card.addView(turnOn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Later button
            TextView later = new TextView(a);
            later.setText("Later");
            later.setTextSize(14);
            later.setTextColor(Color.parseColor("#64748B"));
            later.setTypeface(Ui.sans(a, 600));
            later.setGravity(Gravity.CENTER);
            later.setPadding(0, dp(a, 14), 0, dp(a, 4));
            later.setOnClickListener(v -> {
                dismissedThisSession = true;
                try { d.dismiss(); } catch (Throwable ignored) {}
            });
            card.addView(later, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            d.setOnDismissListener(dialog -> {
                Dialog curRef = showingRef.get();
                if (curRef == dialog) showingRef = new WeakReference<>(null);
            });

            d.setContentView(card);
            if (d.getWindow() != null) {
                d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                int w = Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.88f);
                d.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
                d.getWindow().setGravity(Gravity.CENTER);
            }
            showingRef = new WeakReference<>(d);
            try { d.show(); } catch (Throwable ignored) {}
        });
    }

    private static void dismissCurrent() {
        Dialog d = showingRef.get();
        if (d != null && d.isShowing()) {
            try { d.dismiss(); } catch (Throwable ignored) {}
        }
        showingRef = new WeakReference<>(null);
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }
}
