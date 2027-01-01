package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Lightweight circular automotive OBD2 gauge (Motor °C, Battery V, Intake °C, Engine Load %)
 * for the sporty Skin 3 (Garagem Viva) top telemetry bar.
 */
public class CircularObdGaugeView extends View {
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();

    private String valueText = "--";
    private String unitText = "";
    private String labelText = "";
    private float fraction = 0.55f;
    private int accentColor = Color.parseColor("#38BDF8");

    public CircularObdGaugeView(Context ctx) {
        super(ctx);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setColor(Color.parseColor("#334155"));
        trackPaint.setStrokeCap(Paint.Cap.ROUND);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setColor(accentColor);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);

        valPaint.setColor(Color.WHITE);
        valPaint.setTypeface(Typeface.SANS_SERIF);
        valPaint.setFakeBoldText(true);
        valPaint.setTextAlign(Paint.Align.CENTER);

        unitPaint.setColor(Color.parseColor("#94A3B8"));
        unitPaint.setTextAlign(Paint.Align.CENTER);

        labelPaint.setColor(Color.parseColor("#94A3B8"));
        labelPaint.setTypeface(Typeface.MONOSPACE);
        labelPaint.setFakeBoldText(true);
        labelPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setGaugeData(String value, String unit, String label, float frac, int color) {
        this.valueText = value != null ? value : "--";
        this.unitText = unit != null ? unit : "";
        this.labelText = label != null ? label : "";
        this.fraction = Math.max(0f, Math.min(1f, frac));
        this.accentColor = color;
        arcPaint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float labelH = h * 0.22f;
        float ringSize = Math.min(w, h - labelH) * 0.86f;
        float cx = w * 0.5f;
        float cy = (h - labelH) * 0.52f;
        float stroke = Math.max(4f, ringSize * 0.11f);
        float half = ringSize * 0.5f - stroke * 0.5f;

        trackPaint.setStrokeWidth(stroke);
        arcPaint.setStrokeWidth(stroke);
        arcRect.set(cx - half, cy - half, cx + half, cy + half);

        // 240-degree sporty open-bottom gauge arc
        canvas.drawArc(arcRect, 150f, 240f, false, trackPaint);
        canvas.drawArc(arcRect, 150f, 240f * fraction, false, arcPaint);

        valPaint.setTextSize(ringSize * 0.31f);
        canvas.drawText(valueText, cx, cy + ringSize * 0.08f, valPaint);

        if (!unitText.isEmpty()) {
            unitPaint.setTextSize(ringSize * 0.17f);
            canvas.drawText(unitText, cx, cy + ringSize * 0.30f, unitPaint);
        }

        if (!labelText.isEmpty()) {
            labelPaint.setTextSize(Math.max(10f, labelH * 0.62f));
            canvas.drawText(labelText, cx, h - 2f, labelPaint);
        }
    }
}
