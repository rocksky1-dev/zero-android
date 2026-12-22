package app.buddy.assistant;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Invisible Set-of-Mark (SoM) Element Numbering System for Zero Live:
 * - Collects every visible clickable/editable/scrollable UI element from AccessibilityService
 * - Draws crisp numbered badges [1], [2], [3]... ONLY on the off-screen JPEG sent to Gemini
 *   (the user's real phone screen stays 100% clean — zero numbers visible to user!)
 * - Maps each element ID directly to its exact real pixel center (cx, cy) for 100% accurate tap_element(id)!
 */
final class ZeroScreenMap {
    static final class El {
        final int id;
        final String label;
        final int cx, cy;
        final Rect bounds;

        El(int id, String label, int cx, int cy, Rect bounds) {
            this.id = id;
            this.label = label;
            this.cx = cx;
            this.cy = cy;
            this.bounds = bounds;
        }
    }

    private static final Map<Integer, El> LAST_MAP = new HashMap<>();

    static synchronized El find(int id) {
        return LAST_MAP.get(id);
    }

    /** Collect interactive nodes from the active screen and store their exact pixel centers. */
    static synchronized List<El> capture(BuddyService svc, int maxItems) {
        LAST_MAP.clear();
        List<El> out = new ArrayList<>();
        if (svc == null) return out;
        try {
            AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            if (root == null) return out;
            collect(root, out, maxItems);
            for (El e : out) LAST_MAP.put(e.id, e);
        } catch (Throwable ignored) {}
        return out;
    }

    private static void collect(AccessibilityNodeInfo node, List<El> out, int maxItems) {
        if (node == null || out.size() >= maxItems) return;
        try {
            if (node.isVisibleToUser()) {
                boolean interactive = node.isClickable() || node.isLongClickable()
                        || node.isEditable() || node.isCheckable();
                String txt = textOf(node);
                if (interactive || !txt.isEmpty()) {
                    Rect r = new Rect();
                    node.getBoundsInScreen(r);
                    if (r.width() >= 20 && r.height() >= 20 && r.top >= 0 && r.left >= 0) {
                        if (interactive) {
                            int id = out.size() + 1;
                            String label = txt.isEmpty() ? "button" : (txt.length() > 36 ? txt.substring(0, 36) : txt);
                            out.add(new El(id, label, r.centerX(), r.centerY(), r));
                        }
                    }
                }
            }
            int count = node.getChildCount();
            for (int i = 0; i < count && out.size() < maxItems; i++) {
                collect(node.getChild(i), out, maxItems);
            }
        } catch (Throwable ignored) {}
    }

    private static String textOf(AccessibilityNodeInfo n) {
        CharSequence t = n.getText();
        if (t != null && t.length() > 0) return t.toString().replace('\n', ' ').trim();
        CharSequence d = n.getContentDescription();
        if (d != null && d.length() > 0) return d.toString().replace('\n', ' ').trim();
        return "";
    }

    /** Draw clean numbered SoM badges ONLY on a copy of the bitmap sent to Gemini (never on user's screen). */
    static Bitmap annotate(Bitmap src, List<El> els, int screenW, int screenH) {
        if (src == null || els == null || els.isEmpty() || screenW <= 0 || screenH <= 0) return src;
        try {
            Bitmap copy = src.copy(Bitmap.Config.ARGB_8888, true);
            Canvas c = new Canvas(copy);
            float sx = (float) copy.getWidth() / screenW;
            float sy = (float) copy.getHeight() / screenH;

            float uiScale = Math.max(1f, copy.getWidth() / 720f);
            Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            boxPaint.setStyle(Paint.Style.STROKE);
            boxPaint.setStrokeWidth(2f * uiScale);
            boxPaint.setColor(0x993B82F6);

            Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            pillPaint.setColor(0xEE1D4ED8);

            Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(16f * uiScale);
            textPaint.setFakeBoldText(true);
            textPaint.setTextAlign(Paint.Align.CENTER);

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            for (El e : els) {
                RectF rf = new RectF(
                        e.bounds.left * sx,
                        e.bounds.top * sy,
                        e.bounds.right * sx,
                        e.bounds.bottom * sy
                );
                c.drawRect(rf, boxPaint);
                String num = String.valueOf(e.id);
                float pw = Math.max(22f * uiScale, textPaint.measureText(num) + 10f * uiScale);
                float ph = 20f * uiScale;
                float lx = Math.max(0f, Math.min(copy.getWidth() - pw, rf.left));
                float ly = Math.max(0f, Math.min(copy.getHeight() - ph, rf.top));
                c.drawRoundRect(new RectF(lx, ly, lx + pw, ly + ph), 5f * uiScale, 5f * uiScale, pillPaint);
                float baseline = ly + (ph - (fm.ascent + fm.descent)) / 2f;
                c.drawText(num, lx + pw / 2f, baseline, textPaint);
            }
            return copy;
        } catch (Throwable ignored) {
            return src;
        }
    }

    /** Compact text legend sent alongside the annotated frame so Gemini knows every element number. */
    static String legend(List<El> els) {
        if (els == null || els.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("Interactive elements (use tap_element with exact ID):\n");
        for (El e : els) {
            sb.append('[').append(e.id).append("] \"").append(e.label).append("\"")
                    .append(" @(").append(e.cx).append(',').append(e.cy).append(")\n");
        }
        return sb.toString();
    }
}
