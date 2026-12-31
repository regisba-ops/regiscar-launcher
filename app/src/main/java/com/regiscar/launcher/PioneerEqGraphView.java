package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * Interactive 7-Band Pioneer OEL Graphic Equalizer View:
 * - Touch/drag any of the 7 frequency columns (50Hz..12.5kHz) to adjust gain (-12..+12 dB)
 * - Displays LED segmented vertical meters + smooth acoustic response spline curve
 *   reflecting combined EEQ + Loudness + Sound Retriever + HPF!
 */
public class PioneerEqGraphView extends View {

    public interface OnBandChangedListener {
        void onBandChanged(int bandIdx, float newDb);
    }

    private PioneerDspEngine engine;
    private OnBandChangedListener listener;
    private int activeDragBand = -1;

    private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGrid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pZero = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBarOn = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBarOff = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pCurve = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pCurveFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pKnob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pKnobGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curvePath = new Path();
    private final Path fillPath = new Path();
    private final RectF segRect = new RectF();
    private final float dp;

    public PioneerEqGraphView(Context ctx) {
        super(ctx);
        dp = ctx.getResources().getDisplayMetrics().density;

        pBg.setColor(Color.parseColor("#061326"));
        pGrid.setColor(Color.parseColor("#1D3858"));
        pGrid.setStrokeWidth(1f * dp);
        pZero.setColor(Color.parseColor("#3B6B9A"));
        pZero.setStrokeWidth(1.5f * dp);

        pBarOff.setColor(Color.parseColor("#122640"));

        pCurve.setStyle(Paint.Style.STROKE);
        pCurve.setStrokeWidth(2.6f * dp);
        pCurve.setColor(Color.parseColor("#2EE59D"));
        pCurve.setStrokeCap(Paint.Cap.ROUND);
        pCurve.setStrokeJoin(Paint.Join.ROUND);

        pCurveFill.setStyle(Paint.Style.FILL);

        pKnob.setColor(Color.parseColor("#00E5FF"));
        pKnobGlow.setColor(Color.parseColor("#4400E5FF"));

        pTxt.setColor(Color.parseColor("#9CC2E6"));
        pTxt.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        pTxt.setTextAlign(Paint.Align.CENTER);

        pDb.setColor(Color.WHITE);
        pDb.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        pDb.setTextAlign(Paint.Align.CENTER);
    }

    public void bindEngine(PioneerDspEngine dsp, OnBandChangedListener l) {
        this.engine = dsp;
        this.listener = l;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (engine == null) return false;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return false;

        float padL = 36f * dp;
        float padR = 14f * dp;
        float padT = 26f * dp;
        float padB = 34f * dp;
        float plotW = w - padL - padR;
        float plotH = h - padT - padB;
        if (plotW <= 10 || plotH <= 10) return false;

        int act = event.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            activeDragBand = mapXToBand(event.getX(), padL, plotW);
            applyTouchY(activeDragBand, event.getY(), padT, plotH);
            return true;
        } else if (act == MotionEvent.ACTION_MOVE) {
            int band = mapXToBand(event.getX(), padL, plotW);
            if (band >= 0 && band < 7) activeDragBand = band;
            if (activeDragBand >= 0) applyTouchY(activeDragBand, event.getY(), padT, plotH);
            return true;
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            activeDragBand = -1;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }

    private int mapXToBand(float x, float padL, float plotW) {
        float rel = (x - padL) / plotW;
        int idx = (int) Math.floor(rel * 7f);
        return Math.max(0, Math.min(6, idx));
    }

    private void applyTouchY(int band, float y, float padT, float plotH) {
        if (band < 0 || band >= 7 || engine == null) return;
        float norm = 1f - ((y - padT) / plotH); // 1.0 top (+12), 0.0 bottom (-12)
        float db = (norm * 24f) - 12f;
        db = Math.max(-12f, Math.min(12f, Math.round(db))); // clean 1 dB steps
        engine.setBandGain(band, db);
        if (listener != null) listener.onBandChanged(band, db);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        if (w <= 10 || h <= 10) return;

        float padL = 36f * dp;
        float padR = 14f * dp;
        float padT = 26f * dp;
        float padB = 34f * dp;
        float plotW = w - padL - padR;
        float plotH = h - padT - padB;
        float zeroY = padT + plotH * 0.5f;

        // Background rounded panel
        c.drawRoundRect(0, 0, w, h, 14f * dp, 14f * dp, pBg);

        // Horizontal dB grid (+12, +6, 0, -6, -12)
        pTxt.setTextSize(9.5f * dp);
        pTxt.setTextAlign(Paint.Align.RIGHT);
        String[] dbLabels = new String[]{"+12", "+6", "0dB", "-6", "-12"};
        for (int g = 0; g < 5; g++) {
            float gy = padT + (plotH * g / 4f);
            c.drawLine(padL, gy, w - padR, gy, g == 2 ? pZero : pGrid);
            c.drawText(dbLabels[g], padL - 6f * dp, gy + 3.5f * dp, pTxt);
        }

        if (engine == null) return;
        float[] userDb = engine.bandsDb;
        float[] effDb = engine.computeEffective7BandDb();

        float colW = plotW / 7f;
        float barW = Math.min(28f * dp, colW * 0.44f);
        int segCount = 16;
        float segGap = 2.5f * dp;
        float segH = (plotH - (segCount - 1) * segGap) / segCount;

        float[] effXs = new float[7];
        float[] effYs = new float[7];

        for (int i = 0; i < 7; i++) {
            float cx = padL + colW * (i + 0.5f);
            float dbVal = engine.enabled ? userDb[i] : 0f;
            float normUser = (dbVal + 12f) / 24f; // 0..1
            int litSegs = Math.round(normUser * segCount);

            // Segmented Pioneer OEL vertical LED bars
            for (int s = 0; s < segCount; s++) {
                float top = padT + plotH - (s + 1) * segH - s * segGap;
                segRect.set(cx - barW * 0.5f, top, cx + barW * 0.5f, top + segH);
                boolean lit = s < litSegs;
                if (lit) {
                    if (s >= 12) pBarOn.setColor(Color.parseColor("#2EE59D"));
                    else if (s >= 8) pBarOn.setColor(Color.parseColor("#00E5FF"));
                    else pBarOn.setColor(Color.parseColor("#1D8CF8"));
                    c.drawRoundRect(segRect, 2f * dp, 2f * dp, pBarOn);
                } else {
                    c.drawRoundRect(segRect, 2f * dp, 2f * dp, pBarOff);
                }
            }

            // Effective combined acoustic curve point
            float eVal = Math.max(-12f, Math.min(12f, effDb[i]));
            effXs[i] = cx;
            effYs[i] = padT + plotH * (1f - (eVal + 12f) / 24f);

            // Top dB readout
            pDb.setTextSize(10.5f * dp);
            pDb.setColor(i == activeDragBand ? Color.parseColor("#2EE59D") : Color.WHITE);
            String dbStr = (dbVal > 0 ? "+" : "") + String.format(Locale.US, "%.0f", dbVal);
            c.drawText(dbStr, cx, padT - 8f * dp, pDb);

            // Bottom frequency label
            pTxt.setTextAlign(Paint.Align.CENTER);
            pTxt.setTextSize(10.5f * dp);
            pTxt.setColor(i == activeDragBand ? Color.parseColor("#00E5FF") : Color.parseColor("#9CC2E6"));
            c.drawText(PioneerDspEngine.BAND_LABELS[i], cx, h - 10f * dp, pTxt);
        }

        // Draw smooth spline curve for effective acoustic response (EEQ + Loudness + Retriever + HPF)
        curvePath.reset();
        fillPath.reset();
        curvePath.moveTo(effXs[0], effYs[0]);
        fillPath.moveTo(effXs[0], zeroY);
        fillPath.lineTo(effXs[0], effYs[0]);
        for (int i = 0; i < 6; i++) {
            float midX = (effXs[i] + effXs[i + 1]) * 0.5f;
            float midY = (effYs[i] + effYs[i + 1]) * 0.5f;
            curvePath.quadTo(effXs[i], effYs[i], midX, midY);
            fillPath.quadTo(effXs[i], effYs[i], midX, midY);
        }
        curvePath.lineTo(effXs[6], effYs[6]);
        fillPath.lineTo(effXs[6], effYs[6]);
        fillPath.lineTo(effXs[6], zeroY);
        fillPath.close();

        pCurveFill.setShader(new LinearGradient(0, padT, 0, padT + plotH,
                Color.parseColor("#382EE59D"), Color.parseColor("#0800E5FF"), Shader.TileMode.CLAMP));
        c.drawPath(fillPath, pCurveFill);
        c.drawPath(curvePath, pCurve);

        // Glowing draggable thumb dots at user EEQ points
        for (int i = 0; i < 7; i++) {
            float cx = padL + colW * (i + 0.5f);
            float dbVal = engine.enabled ? userDb[i] : 0f;
            float cy = padT + plotH * (1f - (dbVal + 12f) / 24f);
            float r = (i == activeDragBand) ? 11f * dp : 7.5f * dp;
            c.drawCircle(cx, cy, r * 1.55f, pKnobGlow);
            c.drawCircle(cx, cy, r, pKnob);
        }
    }
}
