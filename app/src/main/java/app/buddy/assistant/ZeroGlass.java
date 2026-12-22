package app.buddy.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

/**
 * Zero liquid-glass visual system matching the approved pearl-white and sky-blue glass wave theme.
 * Falls back cleanly to a dark navy translucent surface when Dark mode is selected.
 */
final class ZeroGlass {
    static final int NAVY_TEXT = 0xFF0B1636;
    static final int NAVY_TEXT2 = 0xFF334566;
    static final int NAVY_MUTED = 0xFF667899;
    static final int SKY_PRIMARY = 0xFF1A7CFF;
    static final int SKY_BRIGHT = 0xFF47A7FF;
    static final int SKY_DEEP = 0xFF1565F5;
    static final int PEARL_BG = 0xFFF7FAFF;

    private ZeroGlass() {
    }

    /** Full-screen pearl-white background with translucent flowing sky-blue glass waves. */
    static Drawable waveBackground() {
        return new WaveBackgroundDrawable(Ui.DARK);
    }

    /** Sculpted frosted white-blue liquid glass pill or card with crisp specular rim. */
    static Drawable glassSurface(Context c, int radiusDp) {
        if (Ui.DARK) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(0xE0161F33);
            d.setCornerRadius(Ui.dp(c, radiusDp));
            d.setStroke(Math.max(1, Ui.dp(c, 1)), 0x336CAEFF);
            return d;
        }
        float r = Ui.dp(c, radiusDp);
        // Outer subtle cool blue-silver border + soft translucent glass fill
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xF2FFFFFF, 0xE6F2F8FF, 0xEDF8FCFF});
        base.setCornerRadius(r);
        base.setStroke(Math.max(1, Ui.dp(c, 1)), 0x70BCD7FA);

        // Inner crisp white specular top rim
        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x99FFFFFF, 0x1AFFFFFF, 0x00FFFFFF});
        sheen.setCornerRadius(r);
        LayerDrawable layer = new LayerDrawable(new Drawable[]{base, sheen});
        int inset = Math.max(1, Ui.dp(c, 1));
        layer.setLayerInset(1, inset, inset, inset, inset);
        return layer;
    }

    /** Floating bottom navigation pill in frosted liquid glass. */
    static Drawable navPill(Context c) {
        return glassSurface(c, 34);
    }

    /** Composer pill matching the sculpted frosted glass input bar. */
    static Drawable composerPill(Context c) {
        return glassSurface(c, 28);
    }

    /** Grouped list card surface in frosted glass. */
    static Drawable cardGroup(Context c) {
        return glassSurface(c, 22);
    }

    /** Active tab/chip capsule with subtle sky-blue liquid tint. */
    static Drawable activeChip(Context c, int radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                Ui.DARK
                        ? new int[]{0x551A7CFF, 0x3347A7FF}
                        : new int[]{0x38289BFF, 0x2467B8FF});
        d.setCornerRadius(Ui.dp(c, radiusDp));
        d.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.DARK ? 0x665FA8FF : 0x554FA3FF);
        return d;
    }

    /** Vibrant glossy sky-blue pill/button matching the primary Mic and Approve actions. */
    static Drawable primaryGloss(Context c, int radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{SKY_BRIGHT, SKY_PRIMARY, SKY_DEEP});
        d.setCornerRadius(Ui.dp(c, radiusDp));
        d.setStroke(Math.max(1, Ui.dp(c, 1)), 0x80FFFFFF);
        return d;
    }

    private static final class WaveBackgroundDrawable extends Drawable {
        private final boolean dark;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        WaveBackgroundDrawable(boolean dark) {
            this.dark = dark;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0 || h <= 0) return;

            // Base canvas gradient
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, w, h,
                    dark ? new int[]{0xFF0A1124, 0xFF0D1730, 0xFF091022}
                            : new int[]{0xFFFAFCFF, 0xFFFFFFFF, 0xFFF3F8FF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);

            // Soft ambient top-left glow
            paint.setShader(new RadialGradient(w * 0.08f, h * 0.06f, Math.max(w, h) * 0.55f,
                    dark ? new int[]{0x2E1A7CFF, 0x001A7CFF} : new int[]{0x426BB8FF, 0x00D8ECFF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);

            // Flowing top-left outer wave ribbon
            path.reset();
            path.moveTo(0, 0);
            path.lineTo(w * 0.72f, 0);
            path.cubicTo(w * 0.62f, h * 0.12f, w * 0.34f, h * 0.24f, 0, h * 0.31f);
            path.close();
            paint.setShader(new LinearGradient(0, 0, w * 0.65f, h * 0.28f,
                    dark ? new int[]{0x241D7BFF, 0x0B4DA8FF} : new int[]{0x3D9CC9FF, 0x18CBE3FF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            // Flowing top-left inner crisp glass edge wave
            path.reset();
            path.moveTo(0, 0);
            path.lineTo(w * 0.48f, 0);
            path.cubicTo(w * 0.36f, h * 0.13f, w * 0.22f, h * 0.20f, 0, h * 0.24f);
            path.close();
            paint.setShader(new LinearGradient(0, 0, w * 0.45f, h * 0.22f,
                    dark ? new int[]{0x2E3F96FF, 0x081A7CFF} : new int[]{0x5280B8FF, 0x1ADCEEFF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            // Subtle white rim line along top-left wave
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, w * 0.004f));
            paint.setColor(dark ? 0x267AB8FF : 0x99FFFFFF);
            path.reset();
            path.moveTo(w * 0.48f, 0);
            path.cubicTo(w * 0.36f, h * 0.13f, w * 0.22f, h * 0.20f, 0, h * 0.24f);
            canvas.drawPath(path, paint);

            // Bottom-right sweeping glass wave outer
            paint.setStyle(Paint.Style.FILL);
            path.reset();
            path.moveTo(w, h);
            path.lineTo(w, h * 0.62f);
            path.cubicTo(w * 0.72f, h * 0.63f, w * 0.48f, h * 0.79f, w * 0.40f, h);
            path.close();
            paint.setShader(new LinearGradient(w * 0.45f, h, w, h * 0.65f,
                    dark ? new int[]{0x241A7CFF, 0x0A4AA5FF} : new int[]{0x3894C5FF, 0x14D4EAFF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            // Bottom-right sweeping glass wave inner
            path.reset();
            path.moveTo(w, h);
            path.lineTo(w, h * 0.71f);
            path.cubicTo(w * 0.79f, h * 0.73f, w * 0.62f, h * 0.85f, w * 0.56f, h);
            path.close();
            paint.setShader(new LinearGradient(w * 0.58f, h, w, h * 0.72f,
                    dark ? new int[]{0x303591FF, 0x0E1A7CFF} : new int[]{0x4A7CB6FF, 0x22E2F2FF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            // Crisp specular rim on bottom-right wave
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, w * 0.004f));
            paint.setColor(dark ? 0x267AB8FF : 0xB3FFFFFF);
            path.reset();
            path.moveTo(w, h * 0.71f);
            path.cubicTo(w * 0.79f, h * 0.73f, w * 0.62f, h * 0.85f, w * 0.56f, h);
            canvas.drawPath(path, paint);

            // Soft bottom-right ambient radial glow
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(w * 0.88f, h * 0.88f, Math.max(w, h) * 0.42f,
                    dark ? new int[]{0x262988FF, 0x001A7CFF} : new int[]{0x2E74B9FF, 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP));
            rect.set(b);
            canvas.drawRect(rect, paint);
            paint.setShader(null);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
