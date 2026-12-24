package app.buddy.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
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
 * iOS 27 3D Liquid Glass visual system for Zero (Light: Frosted Ice, Dark: Obsidian Midnight).
 * - Renders the real fluid silk-glass wallpapers (bg_liquid_light / bg_liquid_dark) with crisp center-crop.
 * - Multi-layer translucent frosted glass cards with inner specular top-bevel highlights & subtle refraction rims.
 * - Glossy 3D water-drop sapphire primary buttons and luminous active slider capsules.
 */
final class ZeroGlass {
    static final int NAVY_TEXT = 0xFF0A1633;
    static final int NAVY_TEXT2 = 0xFF334768;
    static final int NAVY_MUTED = 0xFF64799B;
    static final int SKY_PRIMARY = 0xFF167BFF;
    static final int SKY_BRIGHT = 0xFF4BB4FF;
    static final int SKY_DEEP = 0xFF0C5CF2;
    static final int PEARL_BG = 0xFFF4F8FF;

    private static volatile Context appCtx;
    private static volatile Bitmap lightWall;
    private static volatile Bitmap darkWall;

    private ZeroGlass() {
    }

    /** Call once early (Theme.apply / MainActivity.onCreate) so wallpaper backgrounds load everywhere. */
    static void init(Context c) {
        if (c != null && appCtx == null) {
            appCtx = c.getApplicationContext();
        }
    }

    private static Bitmap wallBitmap(boolean dark) {
        Context c = appCtx;
        if (c == null) return null;
        try {
            if (dark) {
                if (darkWall == null || darkWall.isRecycled()) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    darkWall = BitmapFactory.decodeResource(c.getResources(), R.drawable.bg_liquid_dark, o);
                }
                return darkWall;
            } else {
                if (lightWall == null || lightWall.isRecycled()) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    lightWall = BitmapFactory.decodeResource(c.getResources(), R.drawable.bg_liquid_light, o);
                }
                return lightWall;
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Full-screen fluid iOS 27 liquid-glass wallpaper (auto-switches between Light & Dark). */
    static Drawable waveBackground() {
        return new FluidBackdropDrawable(Ui.DARK);
    }

    /** Full-screen fluid iOS 27 liquid-glass wallpaper using provided Context. */
    static Drawable waveBackground(Context c) {
        init(c);
        return new FluidBackdropDrawable(Ui.DARK);
    }

    /** Sculpted 3D frosted crystal-glass card or pill with specular inner-bevel rim highlights. */
    static Drawable glassSurface(Context c, int radiusDp) {
        init(c);
        float r = Ui.dp(c, radiusDp);
        int inset = Math.max(1, Ui.dp(c, 1));
        if (Ui.DARK) {
            // Smoked translucent obsidian glass base
            GradientDrawable base = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{0xC2131F36, 0xAE0C162A, 0xC4101C32});
            base.setCornerRadius(r);
            base.setStroke(inset, 0x4288BCFF);

            // Razor-sharp top ice-white specular rim
            GradientDrawable topSheen = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x38FFFFFF, 0x0CFFFFFF, 0x00FFFFFF});
            topSheen.setCornerRadius(r);

            // Subtle bottom inner depth
            GradientDrawable bottomGlow = new GradientDrawable(
                    GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[]{0x184896FF, 0x00000000, 0x00000000});
            bottomGlow.setCornerRadius(r);

            LayerDrawable layer = new LayerDrawable(new Drawable[]{base, topSheen, bottomGlow});
            layer.setLayerInset(1, inset, inset, inset, inset);
            layer.setLayerInset(2, inset, inset, inset, inset);
            return layer;
        }

        // Light mode: thick frosted pearl-ice crystal glass
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xDEFFFFFF, 0xC6EFF6FF, 0xD8F8FCFF});
        base.setCornerRadius(r);
        base.setStroke(inset, 0x85BBD7FA);

        // Bright white top-edge specular reflection
        GradientDrawable topSheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xD8FFFFFF, 0x26FFFFFF, 0x00FFFFFF});
        topSheen.setCornerRadius(r);

        // Soft bottom refraction tint
        GradientDrawable bottomEdge = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x1C6A9FD8, 0x00FFFFFF, 0x00FFFFFF});
        bottomEdge.setCornerRadius(r);

        LayerDrawable layer = new LayerDrawable(new Drawable[]{base, topSheen, bottomEdge});
        layer.setLayerInset(1, inset, inset, inset, inset);
        layer.setLayerInset(2, inset, inset, inset, inset);
        return layer;
    }

    /** Floating bottom navigation dock in thick curved 3D liquid glass. */
    static Drawable navPill(Context c) {
        return glassSurface(c, 36);
    }

    /** Composer pill matching the sculpted frosted liquid-glass input bar. */
    static Drawable composerPill(Context c) {
        return glassSurface(c, 36);
    }

    /** Grouped list card surface in 3D frosted liquid glass. */
    static Drawable cardGroup(Context c) {
        return glassSurface(c, 24);
    }

    /** Luminous 3D liquid-glass active tab/slider capsule. */
    static Drawable activeChip(Context c, int radiusDp) {
        float r = Ui.dp(c, radiusDp);
        int inset = Math.max(1, Ui.dp(c, 1));
        if (Ui.DARK) {
            GradientDrawable base = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{0x7A2186FF, 0x521759C4});
            base.setCornerRadius(r);
            base.setStroke(inset, 0x8889C8FF);

            GradientDrawable sheen = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x55FFFFFF, 0x0DFFFFFF, 0x00FFFFFF});
            sheen.setCornerRadius(r);
            LayerDrawable layer = new LayerDrawable(new Drawable[]{base, sheen});
            layer.setLayerInset(1, inset, inset, inset, inset);
            return layer;
        }
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xD8D6EBFF, 0xB8C3E1FF});
        base.setCornerRadius(r);
        base.setStroke(inset, 0xCCFFFFFF);

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xB8FFFFFF, 0x22FFFFFF, 0x00FFFFFF});
        sheen.setCornerRadius(r);
        LayerDrawable layer = new LayerDrawable(new Drawable[]{base, sheen});
        layer.setLayerInset(1, inset, inset, inset, inset);
        return layer;
    }

    /** Glossy 3D water-drop sapphire pill/button (matches "+ New chat" and primary actions). */
    static Drawable primaryGloss(Context c, int radiusDp) {
        float r = Ui.dp(c, radiusDp);
        int inset = Math.max(1, Ui.dp(c, 1));
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{SKY_BRIGHT, SKY_PRIMARY, SKY_DEEP});
        base.setCornerRadius(r);
        base.setStroke(inset, 0x99FFFFFF);

        GradientDrawable arc = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x96FFFFFF, 0x1AFFFFFF, 0x00FFFFFF});
        arc.setCornerRadius(r);

        LayerDrawable layer = new LayerDrawable(new Drawable[]{base, arc});
        layer.setLayerInset(1, inset * 2, inset, inset * 2, Math.max(inset, Ui.dp(c, 12)));
        return layer;
    }

    private static final class FluidBackdropDrawable extends Drawable {
        private final boolean dark;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint washPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Rect src = new Rect();
        private final RectF dst = new RectF();

        FluidBackdropDrawable(boolean dark) {
            this.dark = dark;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0 || h <= 0) return;

            Bitmap bmp = wallBitmap(dark);
            if (bmp != null && !bmp.isRecycled()) {
                // CENTER_CROP wallpaper drawing
                int bw = bmp.getWidth();
                int bh = bmp.getHeight();
                float scale = Math.max(w / bw, h / bh);
                float cropW = w / scale;
                float cropH = h / scale;
                int left = Math.max(0, Math.round((bw - cropW) / 2f));
                int top = Math.max(0, Math.round((bh - cropH) / 2f));
                src.set(left, top, Math.min(bw, Math.round(left + cropW)), Math.min(bh, Math.round(top + cropH)));
                dst.set(b);
                canvas.drawBitmap(bmp, src, dst, paint);

                // Very subtle readability wash so glass cards pop cleanly
                washPaint.setColor(dark ? 0x18060D1E : 0x18F8FBFF);
                canvas.drawRect(b, washPaint);
                return;
            }

            // Procedural fallback if bitmap isn't ready yet
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, w, h,
                    dark ? new int[]{0xFF060D1E, 0xFF0B1730, 0xFF070F22}
                            : new int[]{0xFFF4F8FF, 0xFFFFFFFF, 0xFFEAF3FF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);

            paint.setShader(new RadialGradient(w * 0.10f, h * 0.08f, Math.max(w, h) * 0.55f,
                    dark ? new int[]{0x381A7CFF, 0x001A7CFF} : new int[]{0x426BB8FF, 0x00D8ECFF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);

            path.reset();
            path.moveTo(0, 0);
            path.lineTo(w * 0.72f, 0);
            path.cubicTo(w * 0.62f, h * 0.12f, w * 0.34f, h * 0.24f, 0, h * 0.31f);
            path.close();
            paint.setShader(new LinearGradient(0, 0, w * 0.65f, h * 0.28f,
                    dark ? new int[]{0x281D7BFF, 0x0B4DA8FF} : new int[]{0x3D9CC9FF, 0x18CBE3FF},
                    null, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);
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
