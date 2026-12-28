package com.regiscar.launcher;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.util.ArrayList;
import java.util.List;

/**
 * Realistic automotive paint recolor engine for rear-view studio car bitmaps.
 * Supports both neutral/achromatic source cars (Silver, White, Gray, Black) and
 * chromatic source cars (Red, Blue, Green, Orange, etc.) while preserving:
 * - Night sky, road asphalt, lane markings, tires and under-car shadow
 * - Glowing red/amber tail lights and brake lights
 * - Rear dark glass window, wiper and license plate recess
 * - Metallic clear-coat specular highlights and 3D bodywork shading
 */
public class CarPaintRecolorer {
    public static final String COLOR_ORIGINAL = "original";

    public static class CarColorOption {
        public final String id;
        public final String name;
        public final int swatchColor;
        public final float r, g, b;         // metallic base paint RGB (0..1)
        public final float lumScale;        // overall brightness shift vs neutral silver
        public final float gamma;           // metallic contrast curve
        public final float specBoost;       // specular clear-coat highlight preservation

        public CarColorOption(String id, String name, String swatchHex,
                              float r, float g, float b,
                              float lumScale, float gamma, float specBoost) {
            this.id = id;
            this.name = name;
            this.swatchColor = Color.parseColor(swatchHex);
            this.r = r;
            this.g = g;
            this.b = b;
            this.lumScale = lumScale;
            this.gamma = gamma;
            this.specBoost = specBoost;
        }
    }

    private static final List<CarColorOption> OPTIONS = new ArrayList<CarColorOption>();

    static {
        OPTIONS.add(new CarColorOption(COLOR_ORIGINAL, "Original", "#7A8798", 1f, 1f, 1f, 1f, 1f, 0f));
        OPTIONS.add(new CarColorOption("branco", "Branco Pérola", "#F0F3F8", 0.96f, 0.97f, 1.00f, 1.24f, 0.86f, 0.45f));
        OPTIONS.add(new CarColorOption("prata", "Prata Metálico", "#B8C2CE", 0.84f, 0.87f, 0.92f, 1.02f, 0.98f, 0.40f));
        OPTIONS.add(new CarColorOption("grafite", "Cinza Grafite", "#4C5563", 0.43f, 0.47f, 0.54f, 0.56f, 1.18f, 0.48f));
        OPTIONS.add(new CarColorOption("preto", "Preto Ônix", "#1B2028", 0.19f, 0.21f, 0.26f, 0.30f, 1.38f, 0.62f));
        OPTIONS.add(new CarColorOption("vermelho", "Vermelho Rubi", "#C61C26", 0.90f, 0.13f, 0.17f, 0.92f, 1.08f, 0.42f));
        OPTIONS.add(new CarColorOption("azul", "Azul Metálico", "#1E66B8", 0.14f, 0.45f, 0.88f, 0.94f, 1.08f, 0.44f));
        OPTIONS.add(new CarColorOption("azul_marinho", "Azul Marinho", "#18305E", 0.12f, 0.23f, 0.48f, 0.62f, 1.18f, 0.50f));
        OPTIONS.add(new CarColorOption("vinho", "Vinho / Bordô", "#7A162C", 0.58f, 0.10f, 0.20f, 0.68f, 1.16f, 0.48f));
        OPTIONS.add(new CarColorOption("verde", "Verde Esmeralda", "#1D6F4B", 0.13f, 0.54f, 0.34f, 0.78f, 1.10f, 0.44f));
        OPTIONS.add(new CarColorOption("bege", "Bege Champagne", "#C6B089", 0.86f, 0.76f, 0.58f, 0.98f, 1.00f, 0.36f));
        OPTIONS.add(new CarColorOption("laranja", "Laranja Cobre", "#DA5D18", 0.94f, 0.40f, 0.10f, 0.98f, 1.05f, 0.40f));
        OPTIONS.add(new CarColorOption("amarelo", "Amarelo Esportivo", "#E0AE16", 0.96f, 0.76f, 0.11f, 1.04f, 1.00f, 0.36f));
    }

    public static List<CarColorOption> getColorOptions() {
        return OPTIONS;
    }

    public static CarColorOption getColorById(String colorId) {
        if (colorId == null || colorId.isEmpty()) return OPTIONS.get(0);
        for (CarColorOption o : OPTIONS) {
            if (o.id.equalsIgnoreCase(colorId)) return o;
        }
        return OPTIONS.get(0);
    }

    public static Bitmap recolorCarBitmap(Bitmap src, String colorId) {
        if (src == null || src.isRecycled()) return src;
        if (colorId == null || colorId.isEmpty() || COLOR_ORIGINAL.equalsIgnoreCase(colorId)) {
            return src;
        }
        CarColorOption opt = getColorById(colorId);
        if (COLOR_ORIGINAL.equals(opt.id)) return src;

        int w = src.getWidth();
        int h = src.getHeight();
        int[] pixels = new int[w * h];
        src.getPixels(pixels, 0, w, 0, 0, w, h);

        // Step 1: Analyze central bodywork region to classify source car as chromatic vs neutral
        // and measure its average bodywork luminance (so dark cars can also become white/red cleanly!)
        int[] hueBins = new int[36];
        int chromaticCount = 0;
        int totalBodySamples = 0;
        float bodyLumSum = 0f;

        int sx0 = (int) (w * 0.30f), sx1 = (int) (w * 0.70f);
        int sy0 = (int) (h * 0.55f), sy1 = (int) (h * 0.75f);
        float[] hsv = new float[3];

        for (int y = sy0; y < sy1; y += 2) {
            int row = y * w;
            for (int x = sx0; x < sx1; x += 2) {
                // Skip center plate recess when sampling car paint
                float nx = x / (float) w;
                float ny = y / (float) h;
                if (nx > 0.42f && nx < 0.58f && ny > 0.575f && ny < 0.655f) continue;

                int p = pixels[row + x];
                int r = (p >> 16) & 0xFF;
                int g = (p >> 8) & 0xFF;
                int b = p & 0xFF;
                float lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
                if (lum < 0.10f) continue;
                // Ignore bright glowing tail lights
                if (r > 215 && g < 110 && b < 110) continue;

                Color.RGBToHSV(r, g, b, hsv);
                totalBodySamples++;
                bodyLumSum += lum;
                if (hsv[1] > 0.24f && lum > 0.14f) {
                    chromaticCount++;
                    int bin = ((int) (hsv[0] / 10f)) % 36;
                    if (bin < 0) bin += 36;
                    hueBins[bin]++;
                }
            }
        }

        boolean sourceIsChromatic = totalBodySamples > 20 && (chromaticCount / (float) totalBodySamples) >= 0.30f;
        float domHue = 0f;
        if (sourceIsChromatic) {
            int bestBin = 0;
            int bestVal = -1;
            for (int i = 0; i < 36; i++) {
                int smoothed = hueBins[(i + 35) % 36] + hueBins[i] * 2 + hueBins[(i + 1) % 36];
                if (smoothed > bestVal) {
                    bestVal = smoothed;
                    bestBin = i;
                }
            }
            domHue = bestBin * 10f + 5f;
        }
        float avgBodyLum = totalBodySamples > 10 ? (bodyLumSum / totalBodySamples) : 0.45f;
        // Normalize source bodywork brightness relative to neutral silver (~0.48)
        float srcExposureComp = clamp(0.48f / Math.max(0.18f, avgBodyLum), 0.72f, 1.75f);
        boolean srcIsReddish = sourceIsChromatic && (domHue < 28f || domHue > 332f);

        // Step 2: Per-pixel paint segmentation + PBR-inspired metallic shading
        for (int y = 0; y < h; y++) {
            float ny = y / (float) h;
            if (ny < 0.33f || ny > 0.83f) continue;

            // Vertical smooth envelope for car silhouette
            float vy = smoothstep(0.34f, 0.39f, ny) * (1f - smoothstep(0.76f, 0.82f, ny));
            if (vy <= 0.001f) continue;

            // Horizontal envelope tapers slightly at the roof/cabin (ny 0.34..0.54)
            float cabinT = clamp((ny - 0.36f) / 0.18f, 0f, 1f);
            float halfW = 0.21f + 0.075f * cabinT; // ~0.21 at roof -> ~0.285 at bumper
            float xMin = 0.50f - halfW;
            float xMax = 0.50f + halfW;

            int row = y * w;
            for (int x = 0; x < w; x++) {
                float nx = x / (float) w;
                if (nx < xMin - 0.03f || nx > xMax + 0.03f) continue;

                float vx = smoothstep(xMin - 0.02f, xMin + 0.03f, nx)
                        * (1f - smoothstep(xMax - 0.03f, xMax + 0.02f, nx));
                float spatialW = vx * vy;
                if (spatialW <= 0.005f) continue;

                int p = pixels[row + x];
                int r = (p >> 16) & 0xFF;
                int g = (p >> 8) & 0xFF;
                int b = p & 0xFF;

                float rf = r / 255f;
                float gf = g / 255f;
                float bf = b / 255f;
                float lum = 0.299f * rf + 0.587f * gf + 0.114f * bf;

                // Protect tires, under-car shadow, dark window frame & black rubber trim
                float lumW = smoothstep(0.09f, 0.18f, lum);
                if (lumW <= 0.005f) continue;

                // Protect rear window interior glass zone (dark reflective glass)
                float glassProtect = 1f;
                if (nx > 0.32f && nx < 0.68f && ny > 0.405f && ny < 0.545f) {
                    float gx = smoothstep(0.32f, 0.36f, nx) * (1f - smoothstep(0.64f, 0.68f, nx));
                    float gy = smoothstep(0.405f, 0.435f, ny) * (1f - smoothstep(0.515f, 0.545f, ny));
                    float inGlass = gx * gy;
                    // Inside the rear glass, everything dark-to-medium is glass/cabin, not paint
                    if (lum < 0.46f) {
                        glassProtect = 1f - inGlass * 0.96f;
                    } else {
                        glassProtect = 1f - inGlass * 0.72f;
                    }
                }

                // Protect rear license plate recess box
                float plateProtect = 1f;
                if (nx > 0.435f && nx < 0.565f && ny > 0.58f && ny < 0.655f) {
                    float px = smoothstep(0.435f, 0.45f, nx) * (1f - smoothstep(0.55f, 0.565f, nx));
                    float py = smoothstep(0.58f, 0.595f, ny) * (1f - smoothstep(0.64f, 0.655f, ny));
                    plateProtect = 1f - px * py * 0.92f;
                }

                Color.RGBToHSV(r, g, b, hsv);
                float hue = hsv[0];
                float sat = hsv[1];

                float paintMatch;
                if (sourceIsChromatic) {
                    float hd = Math.abs(hue - domHue);
                    if (hd > 180f) hd = 360f - hd;
                    float hueW = 1f - smoothstep(26f, 52f, hd);
                    float satW = smoothstep(0.11f, 0.25f, sat);
                    paintMatch = hueW * satW;

                    // If source car is red/orange, still protect bright glowing LED tail lights
                    if (srcIsReddish && (nx < 0.365f || nx > 0.635f) && ny > 0.49f && ny < 0.66f) {
                        if (r > 195 && (r - b) > 105 && lum > 0.34f) {
                            paintMatch *= (1f - smoothstep(195f, 238f, r));
                        }
                    }
                } else {
                    // Neutral source car (Silver, White, Gray, Black):
                    // Protect glowing red/orange/amber tail lights & turn signals strongly!
                    float redExcess = (r - Math.max(g, b)) / 255f;
                    float warmExcess = ((r + g * 0.5f) / 1.5f - b) / 255f;
                    float lightProtect = (1f - smoothstep(0.08f, 0.17f, redExcess))
                            * (1f - smoothstep(0.16f, 0.28f, warmExcess));

                    // Extra protection for tail light housings on the outer edges of the rear body
                    if ((nx < 0.36f || nx > 0.64f) && ny > 0.50f && ny < 0.66f) {
                        float redHint = (r - b) / 255f;
                        lightProtect *= (1f - smoothstep(0.06f, 0.14f, redHint));
                    }

                    // Neutral bodywork has low saturation; highly saturated pixels are lights/emblems
                    float neutralW = 1f - smoothstep(0.18f, 0.34f, sat);
                    paintMatch = neutralW * lightProtect;
                }

                float weight = spatialW * lumW * glassProtect * plateProtect * paintMatch;
                if (weight <= 0.008f) continue;

                // Step 3: Compute realistic metallic automotive paint color
                // Normalize luminance relative to source body exposure, apply metallic contrast curve
                float baseL = clamp(lum * srcExposureComp, 0f, 1.15f);
                float curvedL = (float) Math.pow(clamp(baseL, 0f, 1f), opt.gamma) * opt.lumScale;

                // Specular clear-coat highlight (preserves realistic light reflections on hood/trunk creases)
                float spec = smoothstep(0.58f, 0.96f, baseL) * opt.specBoost;

                // Blend base metallic color with cool studio ambient bounce and white specular reflection
                float nr = curvedL * opt.r * 1.45f + spec * 0.85f;
                float ng = curvedL * opt.g * 1.45f + spec * 0.88f;
                float nb = curvedL * opt.b * 1.45f + spec * 0.94f;

                // Slight metallic depth floor so dark paints don't crush to flat black
                nr = clamp(nr, 0.02f, 1f);
                ng = clamp(ng, 0.02f, 1f);
                nb = clamp(nb, 0.02f, 1f);

                float outR = rf * (1f - weight) + nr * weight;
                float outG = gf * (1f - weight) + ng * weight;
                float outB = bf * (1f - weight) + nb * weight;

                int ir = (int) (clamp(outR, 0f, 1f) * 255f + 0.5f);
                int ig = (int) (clamp(outG, 0f, 1f) * 255f + 0.5f);
                int ib = (int) (clamp(outB, 0f, 1f) * 255f + 0.5f);
                pixels[row + x] = (p & 0xFF000000) | (ir << 16) | (ig << 8) | ib;
            }
        }

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(pixels, 0, w, 0, 0, w, h);
        return out;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static float smoothstep(float e0, float e1, float x) {
        if (e1 <= e0) return x >= e1 ? 1f : 0f;
        float t = clamp((x - e0) / (e1 - e0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
