package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Interactive 3/4 Automotive Studio Showcase View for Skin 3 (Garagem Viva) & "Monte o Seu Carro":
 * - Supports photorealistic layered 3/4 cutouts (Honda Fit 2007, Chevrolet Onix Premier 2020)
 *   with real-time metallic body paint recoloring that preserves glass, grille, headlights & wheels!
 * - Supports ORIGINAL vs REBAIXADO lowered stance
 * - Supports realistic interactive Headlights (Farol Baixo) + Fog Lights (Farol de Milha) with beams & lens flares!
 */
public class VivaCarShowcaseView extends View {

    private Bitmap basePhoto;
    private Bitmap wheelsPhoto;
    private Bitmap paintMask;
    private Bitmap tintedMaskCache;
    private int cachedPaintColor = -1;

    private int paintColor = 0; // 0 = original
    private boolean rebaixado = false;
    private int lightMode = VivaCarConfig.LIGHT_OFF;

    // Normalized light positions on the bitmap (0..1)
    private float hlLeftX = 0.135f, hlLeftY = 0.56f;
    private float hlRightX = 0.375f, hlRightY = 0.59f;
    private float fogLeftX = 0.115f, fogLeftY = 0.74f;
    private float fogRightX = 0.315f, fogRightY = 0.78f;
    private boolean isLayeredStudioCar = false;

    private final Paint pImg = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pFx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dstRect = new RectF();
    private final RectF wheelDstRect = new RectF();
    private final Path beamPath = new Path();

    public VivaCarShowcaseView(Context ctx) {
        super(ctx);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    private CarCatalog.CarModel boundCar;
    private CloudGarageManager boundCloudMgr;
    private CarCatalog boundCatalog;

    public void setCarModel(final CarCatalog.CarModel car, final CloudGarageManager cloudMgr, final CarCatalog catalog) {
        boundCar = car;
        boundCloudMgr = cloudMgr;
        boundCatalog = catalog;
        recycleBitmaps();
        isLayeredStudioCar = false;
        String slug = VivaCarAssetManager.resolveSlug(car);

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = 1;

        if ("fit_2007".equals(slug)) {
            basePhoto = BitmapFactory.decodeResource(getResources(), R.drawable.viva_fit_2007_photo, opts);
            wheelsPhoto = BitmapFactory.decodeResource(getResources(), R.drawable.viva_fit_2007_wheels, opts);
            paintMask = BitmapFactory.decodeResource(getResources(), R.drawable.viva_fit_2007_mask, opts);
            isLayeredStudioCar = (basePhoto != null && paintMask != null);
            hlLeftX = 0.128f;  hlLeftY = 0.562f;
            hlRightX = 0.365f; hlRightY = 0.585f;
            fogLeftX = 0.112f; fogLeftY = 0.752f;
            fogRightX = 0.300f; fogRightY = 0.790f;
        } else if ("onix_2020".equals(slug)) {
            basePhoto = BitmapFactory.decodeResource(getResources(), R.drawable.viva_onix_2020_photo, opts);
            wheelsPhoto = BitmapFactory.decodeResource(getResources(), R.drawable.viva_onix_2020_wheels, opts);
            paintMask = BitmapFactory.decodeResource(getResources(), R.drawable.viva_onix_2020_mask, opts);
            isLayeredStudioCar = (basePhoto != null && paintMask != null);
            hlLeftX = 0.108f;  hlLeftY = 0.535f;
            hlRightX = 0.352f; hlRightY = 0.580f;
            fogLeftX = 0.095f; fogLeftY = 0.720f;
            fogRightX = 0.362f; fogRightY = 0.768f;
        } else if (slug != null) {
            VivaCarAssetManager.LoadedPack pack = VivaCarAssetManager.loadCachedPack(getContext(), slug);
            if (pack != null && pack.photo != null) {
                basePhoto = pack.photo;
                wheelsPhoto = pack.wheels;
                paintMask = pack.mask;
                isLayeredStudioCar = true;
                hlLeftX = 0.135f;  hlLeftY = 0.545f;
                hlRightX = 0.360f; hlRightY = 0.575f;
                fogLeftX = 0.115f; fogLeftY = 0.725f;
                fogRightX = 0.335f; fogRightY = 0.760f;
            } else {
                // Show garage fallback immediately while downloading 3/4 studio pack in background (~0.8s)
                if (car != null) {
                    if (cloudMgr != null) basePhoto = cloudMgr.loadCarBitmap(car.id, true);
                    if (basePhoto == null && catalog != null) basePhoto = catalog.loadBitmap(car, 720);
                }
                final String targetSlug = slug;
                VivaCarAssetManager.ensureDownloadedAsync(getContext(), targetSlug, new VivaCarAssetManager.OnAssetsReadyListener() {
                    @Override public void onReady(String readySlug) {
                        if (targetSlug.equals(readySlug) && boundCar == car) {
                            setCarModel(boundCar, boundCloudMgr, boundCatalog);
                        }
                    }
                });
            }
        } else if (car != null) {
            if (cloudMgr != null) {
                basePhoto = cloudMgr.loadCarBitmap(car.id, true);
            }
            if (basePhoto == null && catalog != null) {
                basePhoto = catalog.loadBitmap(car, 720);
            }
            hlLeftX = 0.22f;  hlLeftY = 0.54f;
            hlRightX = 0.78f; hlRightY = 0.54f;
            fogLeftX = 0.20f; fogLeftY = 0.72f;
            fogRightX = 0.80f; fogRightY = 0.72f;
        }

        rebuildTintedMaskIfNeeded();
        invalidate();
    }

    public void setPaintColor(int color) {
        if (this.paintColor == color) return;
        this.paintColor = color;
        rebuildTintedMaskIfNeeded();
        invalidate();
    }

    public void setRebaixado(boolean lowered) {
        // Always keep original factory ride height in Skin Garagem
        this.rebaixado = false;
    }

    public void setLightMode(int mode) {
        // Headlight/fog-light overlays disabled in Skin Garagem
        this.lightMode = VivaCarConfig.LIGHT_OFF;
    }

    private void rebuildTintedMaskIfNeeded() {
        if (tintedMaskCache != null) {
            tintedMaskCache.recycle();
            tintedMaskCache = null;
        }
        cachedPaintColor = paintColor;
        if (!isLayeredStudioCar || paintMask == null || paintColor == 0) return;

        int w = paintMask.getWidth();
        int h = paintMask.getHeight();
        int[] px = new int[w * h];
        paintMask.getPixels(px, 0, w, 0, 0, w, h);

        int tr = Color.red(paintColor);
        int tg = Color.green(paintColor);
        int tb = Color.blue(paintColor);
        boolean isVeryDark = (tr + tg + tb) < 110;
        boolean isVeryBright = (tr + tg + tb) > 650;

        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            int a = (c >>> 24) & 0xFF;
            if (a == 0) continue;
            int lum = (c >> 16) & 0xFF; // neutral metallic luminance 0..255
            int nr, ng, nb;
            if (isVeryDark) {
                // Glossy metallic black clearcoat: deep dark base + crisp bright specular reflections
                float f = (float) Math.pow(lum / 255f, 1.85);
                int spec = lum > 175 ? (int) ((lum - 175) * 1.45f) : 0;
                nr = Math.min(255, (int) (tr * 0.45f + f * 68f) + spec);
                ng = Math.min(255, (int) (tg * 0.45f + f * 72f) + spec);
                nb = Math.min(255, (int) (tb * 0.45f + f * 82f) + spec);
            } else if (isVeryBright) {
                // Pearl white: crisp bright body + soft cool shadows
                int base = Math.min(255, (int) (lum * 0.78f + 64));
                nr = Math.min(255, (base * tr) / 255);
                ng = Math.min(255, (base * tg) / 255);
                nb = Math.min(255, (base * tb) / 255);
            } else {
                // Vibrant metallic automotive paint: multiply luminance + clearcoat highlight
                float m = Math.min(1.22f, (lum / 210f));
                int spec = lum > 195 ? (int) ((lum - 195) * 1.35f) : 0;
                nr = Math.min(255, (int) (tr * m) + spec);
                ng = Math.min(255, (int) (tg * m) + spec);
                nb = Math.min(255, (int) (tb * m) + spec);
            }
            px[i] = (a << 24) | (nr << 16) | (ng << 8) | nb;
        }
        tintedMaskCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        tintedMaskCache.setPixels(px, 0, w, 0, 0, w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0 || basePhoto == null) return;

        // Fit bitmap cleanly inside view preserving aspect ratio
        float bw = basePhoto.getWidth();
        float bh = basePhoto.getHeight();
        float scale = Math.min(vw / bw, (vh * 0.94f) / bh);
        float dw = bw * scale;
        float dh = bh * scale;
        float dx = (vw - dw) * 0.5f;
        float dy = (vh - dh) * 0.5f;
        // Wheels stay FIXED on the studio floor; when REBAIXADO, ONLY the body drops DOWN over the wheels!
        wheelDstRect.set(dx, dy, dx + dw, dy + dh);
        float bodyDrop = rebaixado ? (dh * 0.048f) : 0f;
        dstRect.set(dx, dy + bodyDrop, dx + dw, dy + dh + bodyDrop);

        // 1. Perspective-grounded contact shadow following the 3/4 chassis angle (-13 deg)
        //    so BOTH front AND rear tires sit firmly planted on the studio floor (zero floating!).
        if (isLayeredStudioCar) {
            float shCx = wheelDstRect.left + dw * 0.50f;
            float shCy = wheelDstRect.top + dh * 0.81f;
            float shRx = dw * (rebaixado ? 0.43f : 0.41f);
            float shRy = dh * (rebaixado ? 0.095f : 0.085f);
            pFx.setShader(new RadialGradient(shCx, shCy, Math.max(10f, shRx),
                    new int[]{Color.argb(rebaixado ? 225 : 195, 0, 0, 0),
                              Color.argb(105, 0, 0, 0),
                              Color.TRANSPARENT},
                    new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            c.save();
            c.rotate(-12.5f, shCx, shCy);
            c.scale(1f, shRy / Math.max(1f, shRx), shCx, shCy);
            c.drawCircle(shCx, shCy, shRx, pFx);
            c.restore();

            // Tight contact shadow directly under the rear tire (eliminates floating rear wheel!)
            float rwX = wheelDstRect.left + dw * 0.835f;
            float rwY = wheelDstRect.top + dh * 0.725f;
            float rwR = dw * 0.11f;
            pFx.setShader(new RadialGradient(rwX, rwY, Math.max(8f, rwR),
                    new int[]{Color.argb(235, 0, 0, 0), Color.argb(110, 0, 0, 0), Color.TRANSPARENT},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.save();
            c.scale(1.1f, 0.32f, rwX, rwY);
            c.drawCircle(rwX, rwY, rwR, pFx);
            c.restore();

            // Tight contact shadow directly under the front tire
            float fwX = wheelDstRect.left + dw * 0.475f;
            float fwY = wheelDstRect.top + dh * 0.905f;
            float fwR = dw * 0.145f;
            pFx.setShader(new RadialGradient(fwX, fwY, Math.max(8f, fwR),
                    new int[]{Color.argb(240, 0, 0, 0), Color.argb(115, 0, 0, 0), Color.TRANSPARENT},
                    new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            c.save();
            c.scale(1.15f, 0.30f, fwX, fwY);
            c.drawCircle(fwX, fwY, fwR, pFx);
            c.restore();
            pFx.setShader(null);
        }

        // 2. If headlights are ON, draw forward ground light projection BEFORE the car so it glows beneath the nose
        if (lightMode > VivaCarConfig.LIGHT_OFF && isLayeredStudioCar) {
            float floorX = wheelDstRect.left + dw * 0.08f;
            float floorY = wheelDstRect.bottom - dh * 0.08f;
            float coneR = dw * (lightMode == VivaCarConfig.LIGHT_FULL_FOG ? 0.46f : 0.32f);
            pFx.setShader(new RadialGradient(floorX, floorY, Math.max(10f, coneR),
                    new int[]{Color.argb(lightMode == VivaCarConfig.LIGHT_FULL_FOG ? 125 : 75, 190, 232, 255),
                              Color.argb(36, 120, 200, 255),
                              Color.TRANSPARENT},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.save();
            c.scale(1.35f, 0.28f, floorX, floorY);
            c.drawCircle(floorX, floorY, coneR, pFx);
            c.restore();
            pFx.setShader(null);
        }

        // 2.5. Draw FIXED Wheels layer first so the lowered body fenders tuck cleanly OVER the top of the tires!
        if (wheelsPhoto != null) {
            pImg.setColorFilter(null);
            c.drawBitmap(wheelsPhoto, null, wheelDstRect, pImg);
        }

        // 3. Draw base car photo (with subtle fallback tint for non-layered cars)
        pImg.setColorFilter(null);
        if (!isLayeredStudioCar && paintColor != 0) {
            pImg.setColorFilter(new PorterDuffColorFilter(
                    Color.argb(95, Color.red(paintColor), Color.green(paintColor), Color.blue(paintColor)),
                    PorterDuff.Mode.SRC_ATOP));
        }
        c.drawBitmap(basePhoto, null, dstRect, pImg);
        pImg.setColorFilter(null);

        // 4. Draw real-time recolored body paint layer (only body metal, preserving glass/wheels/lights!)
        if (isLayeredStudioCar && tintedMaskCache != null) {
            c.drawBitmap(tintedMaskCache, null, dstRect, pImg);
        }

        // 5. Draw Interactive Xenon/LED Headlights & Fog Lights (Farol Baixo / Farol Alto + Milha)
        if (lightMode >= VivaCarConfig.LIGHT_LOW) {
            boolean full = (lightMode == VivaCarConfig.LIGHT_FULL_FOG);
            float lx1 = dstRect.left + dw * hlLeftX;
            float ly1 = dstRect.top + dh * hlLeftY;
            float lx2 = dstRect.left + dw * hlRightX;
            float ly2 = dstRect.top + dh * hlRightY;

            // Main Headlights (Farol Baixo / Alto)
            drawHeadlightFlare(c, lx1, ly1, dw * (full ? 0.14f : 0.10f), full, true);
            drawHeadlightFlare(c, lx2, ly2, dw * (full ? 0.18f : 0.13f), full, false);

            // Fog Lights (Farol de Milha) in mode 2
            if (full) {
                float fx1 = dstRect.left + dw * fogLeftX;
                float fy1 = dstRect.top + dh * fogLeftY;
                float fx2 = dstRect.left + dw * fogRightX;
                float fy2 = dstRect.top + dh * fogRightY;
                drawFogLightFlare(c, fx1, fy1, dw * 0.10f);
                drawFogLightFlare(c, fx2, fy2, dw * 0.125f);
            }
        }
    }

    private void drawHeadlightFlare(Canvas c, float cx, float cy, float radius, boolean highBeam, boolean farSide) {
        // Forward volumetric beam cone (angled left-downward in 3/4 perspective)
        if (isLayeredStudioCar) {
            float beamLen = radius * (highBeam ? 3.2f : 2.0f);
            beamPath.reset();
            beamPath.moveTo(cx, cy - radius * 0.16f);
            beamPath.lineTo(cx - beamLen, cy + beamLen * 0.28f - radius * 0.55f);
            beamPath.lineTo(cx - beamLen, cy + beamLen * 0.28f + radius * 0.65f);
            beamPath.lineTo(cx, cy + radius * 0.18f);
            beamPath.close();
            pFx.setShader(new LinearGradient(cx, cy, cx - beamLen, cy + beamLen * 0.28f,
                    Color.argb(highBeam ? 120 : 68, 215, 242, 255),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.drawPath(beamPath, pFx);
            pFx.setShader(null);
        }

        // Outer Xenon blue-white halo
        pFx.setShader(new RadialGradient(cx, cy, Math.max(8f, radius),
                new int[]{Color.argb(255, 255, 255, 255),
                          Color.argb(highBeam ? 225 : 185, 210, 242, 255),
                          Color.argb(highBeam ? 115 : 70, 96, 185, 255),
                          Color.TRANSPARENT},
                new float[]{0f, 0.20f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius, pFx);

        // Crisp horizontal anamorphic lens flare streak
        float streakW = radius * (highBeam ? 2.1f : 1.45f);
        float streakH = Math.max(2f, radius * 0.08f);
        pFx.setShader(new LinearGradient(cx - streakW, cy, cx + streakW, cy,
                new int[]{Color.TRANSPARENT, Color.argb(highBeam ? 210 : 140, 180, 235, 255),
                          Color.WHITE, Color.argb(highBeam ? 210 : 140, 180, 235, 255), Color.TRANSPARENT},
                new float[]{0f, 0.35f, 0.5f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(cx - streakW, cy - streakH, cx + streakW, cy + streakH), streakH, streakH, pFx);
        pFx.setShader(null);
    }

    private void drawFogLightFlare(Canvas c, float cx, float cy, float radius) {
        // Intense ice-white / subtle cyan lower bumper fog light glow
        pFx.setShader(new RadialGradient(cx, cy, Math.max(6f, radius),
                new int[]{Color.WHITE,
                          Color.argb(225, 224, 246, 255),
                          Color.argb(120, 110, 205, 255),
                          Color.TRANSPARENT},
                new float[]{0f, 0.24f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius, pFx);

        float sw = radius * 1.6f;
        float sh = Math.max(2f, radius * 0.08f);
        pFx.setShader(new LinearGradient(cx - sw, cy, cx + sw, cy,
                new int[]{Color.TRANSPARENT, Color.argb(190, 200, 240, 255), Color.WHITE, Color.argb(190, 200, 240, 255), Color.TRANSPARENT},
                new float[]{0f, 0.35f, 0.5f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(cx - sw, cy - sh, cx + sw, cy + sh), sh, sh, pFx);
        pFx.setShader(null);
    }

    private void recycleBitmaps() {
        if (tintedMaskCache != null) { tintedMaskCache.recycle(); tintedMaskCache = null; }
        basePhoto = null;
        wheelsPhoto = null;
        paintMask = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (tintedMaskCache != null) { tintedMaskCache.recycle(); tintedMaskCache = null; }
    }
}
