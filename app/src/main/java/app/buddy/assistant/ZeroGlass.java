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
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.View;

/**
 * iOS 27 3D Liquid Glass visual system for Zero (Light: Frosted Crystal Ice, Dark: Obsidian Midnight).
 * - Renders the real fluid silk-glass wallpapers (bg_liquid_light / bg_liquid_dark) with crisp center-crop.
 * - Multi-layer translucent frosted glass surfaces with bright specular edge bevels & refraction sheen
 *   so the fluid backdrop subtly shines through cards, composer pills, and the floating bottom dock.
 * - Caches the header logo bitmap so redraws never cause image decoding flicker.
 */
final class ZeroGlass {
    static final int NAVY_TEXT = 0xFF0A1633;
    static final int NAVY_TEXT2 = 0xFF334768;
    static final int NAVY_MUTED = 0xFF5D7396;
    static final int SKY_PRIMARY = 0xFF167BFF;
    static final int SKY_BRIGHT = 0xFF54BAFF;
    static final int SKY_DEEP = 0xFF0C5CF2;
    static final int PEARL_BG = 0xFFF4F8FF;

    private static volatile Context appCtx;
    private static volatile Bitmap lightWall;
    private static volatile Bitmap darkWall;
    private static volatile Bitmap cachedLogo;

    private ZeroGlass() {
    }

    /** Call once early (Theme.apply / MainActivity.onCreate) so wallpaper backgrounds load everywhere. */
    static void init(Context c) {
        if (c != null && appCtx == null) {
            appCtx = c.getApplicationContext();
        }
    }

    /** Cached header Zero logo bitmap so frequent list redraws never flicker blank. */
    static Bitmap logoBitmap(Context c) {
        init(c);
        Context ctx = appCtx != null ? appCtx : c;
        if (ctx == null) return null;
        if (cachedLogo == null || cachedLogo.isRecycled()) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inScaled = true;
                cachedLogo = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.zero_logo_card, o);
            } catch (Throwable ignored) {
                return null;
            }
        }
        return cachedLogo;
    }

    /** Optional hardware-accelerated backdrop blur on Android 12+ (API 31+). */
    static void applyBlur(View v, float radiusPx) {
        if (v == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        try {
            if (radiusPx > 0.5f) {
                v.setRenderEffect(RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP));
            } else {
                v.setRenderEffect(null);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Applies soft liquid-glass elevation + tinted ambient/spot shadow (API 28+). */
    static void applyFloatShadow(View v, int elevationDp, boolean dark) {
        if (v == null) return;
        v.setElevation(Ui.dp(v.getContext(), elevationDp));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            v.setOutlineAmbientShadowColor(dark ? 0x88000000 : 0x383868B8);
            v.setOutlineSpotShadowColor(dark ? 0xAA000818 : 0x442E64C0);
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

    /** Sculpted 3D translucent frosted liquid-glass card or pill with bright edge refraction bevels. */
    static Drawable glassSurface(Context c, int radiusDp) {
        return buildGlass(c, radiusDp, Ui.DARK ? 0x8F : 0x9C, Ui.DARK ? 0x72 : 0x76);
    }

    private static Drawable buildGlass(Context c, int radiusDp, int alphaHi, int alphaLo) {
        init(c);
        float r = Ui.dp(c, radiusDp);
        int rim = Math.max(1, Ui.dp(c, 1));
        int bevel = Math.max(1, Ui.dp(c, 2));

        if (Ui.DARK) {
            // Outer dark smoked obsidian glass body (translucent so fluid waves glow through)
            int c0 = (alphaHi << 24) | 0x152542;
            int c1 = (alphaLo << 24) | 0x0B152A;
            int c2 = (alphaHi << 24) | 0x0E1B33;
            GradientDrawable base = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, new int[]{c0, c1, c2});
            base.setCornerRadius(r);
            base.setStroke(rim, 0x62A2CEFF);

            // Top specular ice-white reflection arc
            GradientDrawable topArc = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x46FFFFFF, 0x14FFFFFF, 0x00FFFFFF});
            topArc.setCornerRadius(Math.max(0, r - rim));

            // Bottom subtle sapphire inner refraction glow
            GradientDrawable botGlow = new GradientDrawable(
                    GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[]{0x2E3B82F6, 0x00000000, 0x00000000});
            botGlow.setCornerRadius(Math.max(0, r - rim));

            LayerDrawable layer = new LayerDrawable(new Drawable[]{base, topArc, botGlow});
            layer.setLayerInset(1, bevel, rim, bevel, rim);
            layer.setLayerInset(2, bevel, rim, bevel, rim);
            return layer;
        }

        // Light mode: true iOS 27 translucent crystal frosted glass
        int c0 = (alphaHi << 24) | 0xFFFFFF;
        int c1 = (alphaLo << 24) | 0xECF4FF;
        int c2 = (alphaHi << 24) | 0xF7FBFF;
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{c0, c1, c2});
        base.setCornerRadius(r);
        base.setStroke(rim, 0xEEFFFFFF);

        // Subtle cool-blue inner edge halo giving that thick 3D glass thickness
        GradientDrawable innerRim = new GradientDrawable();
        innerRim.setCornerRadius(Math.max(0, r - rim));
        innerRim.setColor(0x00000000);
        innerRim.setStroke(rim, 0x558CB9EE);

        // Glossy top specular light sheen
        GradientDrawable topArc = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xD8FFFFFF, 0x38FFFFFF, 0x00FFFFFF});
        topArc.setCornerRadius(Math.max(0, r - rim));

        // Soft bottom sky refraction tint
        GradientDrawable botGlow = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x2867A6EC, 0x00FFFFFF, 0x00FFFFFF});
        botGlow.setCornerRadius(Math.max(0, r - rim));

        LayerDrawable layer = new LayerDrawable(new Drawable[]{base, innerRim, topArc, botGlow});
        layer.setLayerInset(1, rim, rim, rim, rim);
        layer.setLayerInset(2, bevel, rim, bevel, rim);
        layer.setLayerInset(3, bevel, rim, bevel, rim);
        return layer;
    }

    /** Floating bottom navigation dock in thick translucent curved 3D liquid glass. */
    static Drawable navPill(Context c) {
        return buildGlass(c, 36, Ui.DARK ? 0xA6 : 0xAC, Ui.DARK ? 0x82 : 0x80);
    }

    /** Composer pill matching the sculpted frosted liquid-glass input bar. */
    static Drawable composerPill(Context c) {
        return buildGlass(c, 34, Ui.DARK ? 0xAA : 0xB2, Ui.DARK ? 0x84 : 0x88);
    }

    /** Grouped list card surface in 3D frosted liquid glass. */
    static Drawable cardGroup(Context c) {
        return buildGlass(c, 24, Ui.DARK ? 0x92 : 0x9E, Ui.DARK ? 0x72 : 0x7C);
    }

    /** Luminous 3D liquid-glass active tab/slider capsule. */
    static Drawable activeChip(Context c, int radiusDp) {
        float r = Ui.dp(c, radiusDp);
        int rim = Math.max(1, Ui.dp(c, 1));
        if (Ui.DARK) {
            GradientDrawable base = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{0x8C2A8EFF, 0x5E185AC8});
            base.setCornerRadius(r);
            base.setStroke(rim, 0xAA9ED2FF);

            GradientDrawable sheen = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x66FFFFFF, 0x10FFFFFF, 0x00FFFFFF});
            sheen.setCornerRadius(Math.max(0, r - rim));
            LayerDrawable layer = new LayerDrawable(new Drawable[]{base, sheen});
            layer.setLayerInset(1, rim, rim, rim, rim);
            return layer;
        }
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xC8D8ECFF, 0x9CC2E2FF});
        base.setCornerRadius(r);
        base.setStroke(rim, 0xEEFFFFFF);

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xCCFFFFFF, 0x26FFFFFF, 0x00FFFFFF});
        sheen.setCornerRadius(Math.max(0, r - rim));
        LayerDrawable layer = new LayerDrawable(new Drawable[]{base, sheen});
        layer.setLayerInset(1, rim, rim, rim, rim);
        return layer;
    }

    /** Glossy 3D water-drop sapphire pill/button (matches "+ New chat" and primary actions). */
    static Drawable primaryGloss(Context c, int radiusDp) {
        float r = Ui.dp(c, radiusDp);
        int rim = Math.max(1, Ui.dp(c, 1));
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{SKY_BRIGHT, SKY_PRIMARY, SKY_DEEP});
        base.setCornerRadius(r);
        base.setStroke(rim, 0xB8FFFFFF);

        GradientDrawable arc = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xAAFFFFFF, 0x1CFFFFFF, 0x00FFFFFF});
        arc.setCornerRadius(Math.max(0, r - rim));

        LayerDrawable layer = new LayerDrawable(new Drawable[]{base, arc});
        layer.setLayerInset(1, rim * 2, rim, rim * 2, Math.max(rim, Ui.dp(c, 12)));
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

                washPaint.setColor(dark ? 0x14060D1E : 0x12F8FBFF);
                canvas.drawRect(b, washPaint);
                return;
            }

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
