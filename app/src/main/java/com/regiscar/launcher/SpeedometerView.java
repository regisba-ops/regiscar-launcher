package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.View;

public class SpeedometerView extends View {
    public static final String STYLE_DIGITAL = "digital";
    public static final String STYLE_SPORT = "sport";
    public static final String STYLE_ANALOG = "analog";
    public static final String STYLE_NONE = "none";

    private int speedKmh = 0;
    private int obdRpm = -1; // >= 0 when ELM327 OBD2 is connected
    private String style = STYLE_DIGITAL;
    private int accentColor = Color.parseColor("#00D4FF");
    private int accent2Color = Color.parseColor("#FF9500");

    private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pArc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pNeedle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pSub = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    public SpeedometerView(Context ctx) {
        super(ctx);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public void setStyle(String style) {
        this.style = (style == null || style.isEmpty()) ? STYLE_DIGITAL : style;
        setVisibility(STYLE_NONE.equals(this.style) ? GONE : VISIBLE);
        invalidate();
    }

    public void setThemeColors(int accent, int accent2) {
        this.accentColor = accent;
        this.accent2Color = accent2;
        invalidate();
    }

    public void setSpeedKmh(int kmh) {
        int clamped = Math.max(0, Math.min(260, kmh));
        if (clamped != this.speedKmh) {
            this.speedKmh = clamped;
            invalidate();
        }
    }

    public void setObdRpm(int rpm) {
        int clamped = rpm < 0 ? -1 : Math.min(8000, rpm);
        if (clamped != this.obdRpm) {
            this.obdRpm = clamped;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (STYLE_NONE.equals(style)) return;

        float d = getResources().getDisplayMetrics().density;

        if (STYLE_ANALOG.equals(style)) {
            drawAnalog(c, w, h, d);
        } else if (STYLE_SPORT.equals(style)) {
            drawSport(c, w, h, d);
        } else {
            drawDigital(c, w, h, d);
        }
    }

    private void drawDigital(Canvas c, int w, int h, float d) {
        pText.setColor(accentColor);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTypeface(Typeface.DEFAULT_BOLD);
        pText.setTextSize(50f * d);
        pText.setShadowLayer(12f, 0f, 3f, Color.BLACK);
        c.drawText(String.valueOf(speedKmh), w / 2f, 52f * d, pText);

        pSub.setColor(Color.WHITE);
        pSub.setTextAlign(Paint.Align.CENTER);
        pSub.setTypeface(Typeface.DEFAULT_BOLD);
        pSub.setTextSize(12f * d);
        pSub.setShadowLayer(6f, 0f, 2f, Color.BLACK);
        c.drawText("km/h", w / 2f, 68f * d, pSub);
    }

    private void drawSport(Canvas c, int w, int h, float d) {
        float padX = w * 0.08f;
        float barTop = 10f * d;
        float barH = 14f * d;
        int segments = 18;
        float gap = 3f * d;
        float segW = (w - 2f * padX - (segments - 1) * gap) / segments;
        float frac = (obdRpm >= 0) ? Math.min(1f, obdRpm / 6500f) : Math.min(1f, speedKmh / 180f);
        int lit = Math.round(frac * segments);

        for (int i = 0; i < segments; i++) {
            float l = padX + i * (segW + gap);
            float t = barTop + (i < 6 ? (6 - i) * 0.6f * d : 0f);
            float r = l + segW;
            float b = barTop + barH;
            if (i < lit) {
                if (i >= 14) pBg.setColor(Color.parseColor("#FF3B30"));
                else if (i >= 10) pBg.setColor(accent2Color);
                else pBg.setColor(accentColor);
            } else {
                pBg.setColor(Color.argb(95, 255, 255, 255));
            }
            pBg.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(l, t, r, b), 3f * d, 3f * d, pBg);
        }

        // Speed text with sport slant feel
        pText.setColor(speedKmh >= 120 ? Color.parseColor("#FF5252") : Color.WHITE);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
        pText.setTextSize(46f * d);
        pText.setShadowLayer(12f, 0f, 3f, Color.BLACK);
        c.drawText(String.valueOf(speedKmh), w / 2f, 64f * d, pText);

        pSub.setColor(accentColor);
        pSub.setTextAlign(Paint.Align.CENTER);
        pSub.setTypeface(Typeface.DEFAULT_BOLD);
        pSub.setTextSize(11f * d);
        pSub.setShadowLayer(6f, 0f, 2f, Color.BLACK);
        c.drawText(obdRpm >= 0 ? ("KM/H  •  " + obdRpm + " RPM") : "KM/H  •  SPORT", w / 2f, 80f * d, pSub);
    }

    private void drawAnalog(Canvas c, int w, int h, float d) {
        float size = Math.min(w * 0.52f, h * 0.94f);
        float radius = size / 2f;
        float cx = w / 2f;
        float cy = radius + 4f * d;

        // Translucent dark dial face
        pBg.setStyle(Paint.Style.FILL);
        pBg.setColor(Color.argb(195, 10, 15, 24));
        c.drawCircle(cx, cy, radius, pBg);

        // Outer ring
        pArc.setStyle(Paint.Style.STROKE);
        pArc.setStrokeWidth(3f * d);
        pArc.setColor(Color.argb(140, 140, 170, 210));
        c.drawCircle(cx, cy, radius - 2f * d, pArc);

        // Active sweep arc (135 deg to 405 deg = 270 deg span for 0..220 km/h)
        float startAngle = 135f;
        float sweepMax = 270f;
        float frac = Math.min(1f, speedKmh / 220f);
        float rArc = radius - 9f * d;
        oval.set(cx - rArc, cy - rArc, cx + rArc, cy + rArc);

        pArc.setStrokeCap(Paint.Cap.ROUND);
        pArc.setStrokeWidth(5f * d);
        pArc.setColor(Color.argb(55, 255, 255, 255));
        c.drawArc(oval, startAngle, sweepMax, false, pArc);

        if (frac > 0.005f) {
            pArc.setColor(speedKmh >= 140 ? Color.parseColor("#FF3B30") : accentColor);
            c.drawArc(oval, startAngle, sweepMax * frac, false, pArc);
        }

        // Tick marks every 20 km/h (0..220 = 12 ticks)
        pTick.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i <= 11; i++) {
            float deg = startAngle + (sweepMax * i / 11f);
            double rad = Math.toRadians(deg);
            boolean major = (i % 2 == 0);
            float inner = radius - (major ? 17f : 13f) * d;
            float outer = radius - 7f * d;
            pTick.setColor(i >= 8 ? Color.parseColor("#FF6B6B") : Color.WHITE);
            pTick.setStrokeWidth((major ? 2.2f : 1.3f) * d);
            c.drawLine(
                    cx + (float) Math.cos(rad) * inner,
                    cy + (float) Math.sin(rad) * inner,
                    cx + (float) Math.cos(rad) * outer,
                    cy + (float) Math.sin(rad) * outer,
                    pTick
            );
        }

        // Glowing Needle
        float needleDeg = startAngle + sweepMax * frac;
        double nRad = Math.toRadians(needleDeg);
        pNeedle.setColor(Color.parseColor("#FF3B30"));
        pNeedle.setStrokeWidth(2.8f * d);
        pNeedle.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(
                cx - (float) Math.cos(nRad) * (6f * d),
                cy - (float) Math.sin(nRad) * (6f * d),
                cx + (float) Math.cos(nRad) * (radius - 16f * d),
                cy + (float) Math.sin(nRad) * (radius - 16f * d),
                pNeedle
        );
        pBg.setColor(accentColor);
        c.drawCircle(cx, cy, 4.5f * d, pBg);

        // Digital readout inside lower dial
        pText.setColor(Color.WHITE);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTypeface(Typeface.DEFAULT_BOLD);
        pText.setTextSize(20f * d);
        pText.setShadowLayer(6f, 0f, 1f, Color.BLACK);
        c.drawText(String.valueOf(speedKmh), cx, cy + radius * 0.56f, pText);

        pSub.setColor(accentColor);
        pSub.setTextAlign(Paint.Align.CENTER);
        pSub.setTypeface(Typeface.DEFAULT_BOLD);
        pSub.setTextSize(8.5f * d);
        pSub.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
        c.drawText("km/h", cx, cy + radius * 0.77f, pSub);
    }
}
