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
import android.view.View;

public class CarRoadView extends View {
    private Bitmap carBitmap;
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
    }

    public void setCarBitmap(Bitmap bmp) {
        this.carBitmap = bmp;
        invalidate();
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
            srcRect.set(0, 0, bw, bh);
            dstRect.set(left, top, left + drawW, top + drawH);
            canvas.drawBitmap(carBitmap, srcRect, dstRect, bmpPaint);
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
