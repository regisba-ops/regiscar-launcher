package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import java.util.Locale;

public class CarRoadView extends View {
    public interface PlateDragListener {
        void onPlatePositionChanged(float cx, float cy);
    }

    private Bitmap carBitmap;
    private Bitmap plateBitmap;
    private String plateCarId = "";
    private String lastPlateKey = "";
    private boolean plateVisible = true;
    private float plateCx = 0.500f;
    private float plateCy = 0.618f;
    private float plateScale = 1.00f;
    private boolean interactiveDragEnabled = false;
    private PlateDragListener dragListener = null;
    private float lastDrawLeft = 0f, lastDrawTop = 0f, lastDrawW = 1f, lastDrawH = 1f;
    private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int accentColor = Color.parseColor("#00E5FF");
    private int cardBgColor = Color.parseColor("#111722");
    private int speedKmh = 0;
    private float phase = 0f;
    private boolean animating = true;
    private long lastFrameMs = 0L;

    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint edgeLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Rect srcRect = new Rect();
    private final RectF dstRect = new RectF();
    private final RectF viewRect = new RectF();
    private float cornerRadiusPx;

    public CarRoadView(Context context) {
        super(context);
        float d = context.getResources().getDisplayMetrics().density;
        cornerRadiusPx = 14f * d;

        edgeLinePaint.setStyle(Paint.Style.STROKE);
        edgeLinePaint.setStrokeCap(Paint.Cap.ROUND);

        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStrokeCap(Paint.Cap.ROUND);

        guidePaint.setStyle(Paint.Style.STROKE);
        guidePaint.setStrokeWidth(2.5f * d);
        guidePaint.setColor(Color.parseColor("#00E5FF"));
    }

    public void setPlateVisible(boolean visible) {
        this.plateVisible = visible;
        invalidate();
    }

    public void setPlatePlacement(float cx, float cy, float scale) {
        this.plateCx = Math.max(0.15f, Math.min(0.85f, cx));
        this.plateCy = Math.max(0.35f, Math.min(0.88f, cy));
        this.plateScale = Math.max(0.55f, Math.min(1.75f, scale));
        invalidate();
    }

    public void setInteractivePlateDrag(boolean enabled, PlateDragListener listener) {
        this.interactiveDragEnabled = enabled;
        this.dragListener = listener;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (interactiveDragEnabled && lastDrawW > 1f && lastDrawH > 1f) {
            int act = event.getAction();
            if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float nx = (event.getX() - lastDrawLeft) / lastDrawW;
                float ny = (event.getY() - lastDrawTop) / lastDrawH;
                plateCx = Math.max(0.15f, Math.min(0.85f, nx));
                plateCy = Math.max(0.35f, Math.min(0.88f, ny));
                invalidate();
                if (dragListener != null) dragListener.onPlatePositionChanged(plateCx, plateCy);
                return true;
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    public void setCarBitmap(Bitmap bmp) {
        this.carBitmap = bmp;
        invalidate();
    }

    /**
     * Stamps the vehicle's real Brazilian license plate (Mercosul or Classic Gray)
     * directly onto the rear bumper/tailgate plate recess of the displayed car!
     */
    public void setLicensePlate(String rawPlate, String citySubtitle, int style, String carId) {
        this.plateCarId = carId == null ? "" : carId.toLowerCase(Locale.US);
        String clean = rawPlate == null ? "" : rawPlate.toUpperCase(Locale.US).replaceAll("[^A-Z0-9]", "");
        if (clean.length() < 4) {
            if (plateBitmap != null && !plateBitmap.isRecycled()) plateBitmap.recycle();
            plateBitmap = null;
            lastPlateKey = "";
            invalidate();
            return;
        }
        if (clean.length() > 7) clean = clean.substring(0, 7);
        String cityClean = citySubtitle == null ? "" : citySubtitle.trim().toUpperCase(Locale.US);
        String key = clean + "|" + cityClean + "|" + style;
        if (key.equals(lastPlateKey) && plateBitmap != null && !plateBitmap.isRecycled()) {
            invalidate();
            return;
        }
        lastPlateKey = key;
        if (plateBitmap != null && !plateBitmap.isRecycled()) plateBitmap.recycle();
        plateBitmap = renderRearPlateBitmap(clean, cityClean, style);
        invalidate();
    }

    private static Bitmap renderRearPlateBitmap(String cleanPlate, String citySubtitle, int style) {
        int w = 260, h = 88;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        RectF r = new RectF(1, 1, w - 1, h - 1);
        float rad = h * 0.09f;

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(3f);

        if (style == 1) {
            // Classic Brazilian gray plate
            String disp = (cleanPlate.length() == 7)
                    ? (cleanPlate.substring(0, 3) + "-" + cleanPlate.substring(3)) : cleanPlate;
            bg.setColor(Color.parseColor("#C2C8D0"));
            c.drawRoundRect(r, rad, rad, bg);

            String sub = TextUtils.isEmpty(citySubtitle) ? "BRASIL" : citySubtitle;
            Paint hdr = new Paint(Paint.ANTI_ALIAS_FLAG);
            hdr.setColor(Color.parseColor("#2A2F36"));
            hdr.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            hdr.setTextAlign(Paint.Align.CENTER);
            hdr.setTextSize(h * 0.16f);
            c.drawText(sub, r.centerX(), r.top + h * 0.24f, hdr);

            Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
            txt.setColor(Color.parseColor("#111316"));
            txt.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            txt.setTextAlign(Paint.Align.CENTER);
            float ts = h * 0.58f;
            txt.setTextSize(ts);
            while (txt.measureText(disp) > w * 0.88f && ts > 10f) { ts -= 1f; txt.setTextSize(ts); }
            c.drawText(disp, r.centerX(), r.bottom - h * 0.15f, txt);

            border.setColor(Color.parseColor("#3B424D"));
            c.drawRoundRect(r, rad, rad, border);
        } else {
            // Mercosul Brazil plate (slightly toned for natural nighttime studio lighting!)
            bg.setColor(Color.parseColor("#ECEFF4"));
            c.drawRoundRect(r, rad, rad, bg);

            float bandH = h * 0.27f;
            Paint blue = new Paint(Paint.ANTI_ALIAS_FLAG);
            blue.setColor(Color.parseColor("#003399"));
            c.drawRoundRect(new RectF(r.left, r.top, r.right, r.top + bandH + rad), rad, rad, blue);
            c.drawRect(r.left, r.top + bandH * 0.55f, r.right, r.top + bandH, blue);

            Paint hdr = new Paint(Paint.ANTI_ALIAS_FLAG);
            hdr.setColor(Color.WHITE);
            hdr.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            hdr.setTextAlign(Paint.Align.CENTER);
            hdr.setTextSize(bandH * 0.68f);
            c.drawText("BRASIL", r.centerX(), r.top + bandH * 0.78f, hdr);

            Paint br = new Paint(Paint.ANTI_ALIAS_FLAG);
            br.setColor(Color.parseColor("#003399"));
            br.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            br.setTextSize(h * 0.16f);
            c.drawText("BR", r.left + w * 0.035f, r.bottom - h * 0.09f, br);

            // Mini Brazil flag top-right
            float fw = w * 0.085f, fh = bandH * 0.58f;
            float fx = r.right - fw - w * 0.035f, fy = r.top + (bandH - fh) * 0.5f;
            Paint gr = new Paint(Paint.ANTI_ALIAS_FLAG);
            gr.setColor(Color.parseColor("#009C3B"));
            c.drawRect(fx, fy, fx + fw, fy + fh, gr);
            Paint yl = new Paint(Paint.ANTI_ALIAS_FLAG);
            yl.setColor(Color.parseColor("#FFDF00"));
            c.drawCircle(fx + fw * 0.5f, fy + fh * 0.5f, fh * 0.34f, yl);

            Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
            txt.setColor(Color.parseColor("#111316"));
            txt.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            txt.setTextAlign(Paint.Align.CENTER);
            float ts = h * 0.60f;
            txt.setTextSize(ts);
            while (txt.measureText(cleanPlate) > w * 0.84f && ts > 10f) { ts -= 1f; txt.setTextSize(ts); }
            c.drawText(cleanPlate, r.centerX() + w * 0.02f, r.top + bandH + (h - bandH) * 0.78f, txt);

            border.setColor(Color.parseColor("#003399"));
            c.drawRoundRect(r, rad, rad, border);
        }

        // Subtle warm top license-plate lamp sheen for natural integration on rear studio car photos
        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        sheen.setShader(new LinearGradient(0, 0, 0, h,
                Color.argb(38, 255, 248, 225), Color.argb(46, 0, 0, 0), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, sheen);
        return bmp;
    }

    public void setThemeColors(int accent, int cardBg) {
        this.accentColor = accent;
        this.cardBgColor = cardBg;
        invalidate();
    }

    public void setSpeedKmh(int kmh) {
        this.speedKmh = Math.max(0, kmh);
    }

    public void setAnimating(boolean active) {
        this.animating = active;
        if (active) {
            lastFrameMs = System.currentTimeMillis();
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        viewRect.set(0, 0, w, h);
        clipPath.reset();
        clipPath.addRoundRect(viewRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = System.currentTimeMillis();
        if (lastFrameMs == 0L) lastFrameMs = now;
        float dt = Math.min(0.1f, (now - lastFrameMs) / 1000f);
        lastFrameMs = now;

        // Smooth ambient road motion even at 0 km/h, accelerating smoothly with GPS speed
        float speedFactor = 0.28f + Math.min(2.6f, speedKmh / 45f);
        phase = (phase + dt * speedFactor) % 1f;

        int save = canvas.save();
        canvas.clipPath(clipPath);

        // Background base
        canvas.drawColor(cardBgColor);

        // 1. Draw rear-view car-on-road bitmap (center-crop aligned slightly toward bottom)
        if (carBitmap != null && !carBitmap.isRecycled()) {
            int bw = carBitmap.getWidth();
            int bh = carBitmap.getHeight();
            float scale = Math.max((float) w / bw, (float) h / bh);
            float drawW = bw * scale;
            float drawH = bh * scale;
            float left = (w - drawW) * 0.5f;
            float top = (h - drawH) * 0.62f; // anchor slightly lower so car stays fully visible
            lastDrawLeft = left;
            lastDrawTop = top;
            lastDrawW = drawW;
            lastDrawH = drawH;
            srcRect.set(0, 0, bw, bh);
            dstRect.set(left, top, left + drawW, top + drawH);
            canvas.drawBitmap(carBitmap, srcRect, dstRect, bmpPaint);

            // 1B. Stamp user's real Brazilian license plate onto the configured rear position!
            if (plateVisible && plateBitmap != null && !plateBitmap.isRecycled()) {
                float hw = 0.054f * plateScale;
                float hh = 0.026f * plateScale;
                RectF plateRect = new RectF(
                        left + drawW * (plateCx - hw),
                        top + drawH * (plateCy - hh),
                        left + drawW * (plateCx + hw),
                        top + drawH * (plateCy + hh)
                );
                canvas.drawBitmap(plateBitmap, null, plateRect, bmpPaint);
                if (interactiveDragEnabled) {
                    canvas.drawRoundRect(plateRect, 4f, 4f, guidePaint);
                }
            }
        }

        // 2. Top & bottom seamless vignette blending into card background
        int transparentBg = Color.argb(0, Color.red(cardBgColor), Color.green(cardBgColor), Color.blue(cardBgColor));
        int semiBg = Color.argb(185, Color.red(cardBgColor), Color.green(cardBgColor), Color.blue(cardBgColor));
        vignettePaint.setShader(new LinearGradient(
                0, 0, 0, h * 0.42f,
                new int[]{cardBgColor, semiBg, transparentBg},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, 0, w, h * 0.42f, vignettePaint);

        vignettePaint.setShader(new LinearGradient(
                0, h * 0.80f, 0, h,
                new int[]{transparentBg, Color.argb(210, Color.red(cardBgColor), Color.green(cardBgColor), Color.blue(cardBgColor))},
                null,
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, h * 0.80f, w, h, vignettePaint);

        // 3. Subtle animated perspective highway side rails hugging the outer asphalt shoulders (never crossing the car)
        float horizonY = h * 0.62f;
        float leftTopX = w * 0.21f;
        float rightTopX = w * 0.79f;
        float leftBotX = w * 0.01f;
        float rightBotX = w * 0.99f;

        int r = Color.red(accentColor);
        int g = Color.green(accentColor);
        int b = Color.blue(accentColor);

        // Soft glowing road edge rails
        edgeLinePaint.setStrokeWidth(2.0f);
        edgeLinePaint.setShader(new LinearGradient(
                0, horizonY, 0, h,
                new int[]{Color.argb(0, r, g, b), Color.argb(85, r, g, b), Color.argb(135, r, g, b)},
                new float[]{0f, 0.35f, 1f},
                Shader.TileMode.CLAMP
        ));
        canvas.drawLine(leftTopX, horizonY, leftBotX, h, edgeLinePaint);
        canvas.drawLine(rightTopX, horizonY, rightBotX, h, edgeLinePaint);
        edgeLinePaint.setShader(null);

        // Animated perspective road dashes moving toward the bottom on both outer lanes
        int segments = 5;
        for (int i = 0; i < segments; i++) {
            float t0 = (i + phase) / (float) segments;
            float t1 = Math.min(1f, t0 + 0.09f);
            float p0 = t0 * t0;
            float p1 = t1 * t1;
            if (p1 <= 0.05f) continue;

            float y0 = horizonY + (h - horizonY) * p0;
            float y1 = horizonY + (h - horizonY) * p1;

            int alpha = (int) (Math.min(1f, p0 * 2.0f) * (1f - p0 * 0.2f) * 185);
            dashPaint.setColor(Color.argb(Math.max(0, Math.min(210, alpha)), r, g, b));
            dashPaint.setStrokeWidth(1.6f + p1 * 3.0f);

            // Left moving shoulder marker
            float lx0 = leftTopX + (leftBotX - leftTopX) * p0;
            float lx1 = leftTopX + (leftBotX - leftTopX) * p1;
            canvas.drawLine(lx0, y0, lx1, y1, dashPaint);

            // Right moving shoulder marker
            float rx0 = rightTopX + (rightBotX - rightTopX) * p0;
            float rx1 = rightTopX + (rightBotX - rightTopX) * p1;
            canvas.drawLine(rx0, y0, rx1, y1, dashPaint);
        }

        canvas.restoreToCount(save);

        if (animating) {
            postInvalidateDelayed(33);
        }
    }
}
