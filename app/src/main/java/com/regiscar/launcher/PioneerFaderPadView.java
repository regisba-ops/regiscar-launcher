package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Interactive Visual Car Cabin Fader / Balance Pad (Pioneer OEL style).
 * Drag the glowing acoustic focus dot inside the cabin to adjust Balance (-10..+10) & Fader (-10..+10).
 */
public class PioneerFaderPadView extends View {

    public interface OnFaderBalanceListener {
        void onFaderBalanceChanged(int balance, int fader);
    }

    private int balance = 0; // -10 (Left) .. +10 (Right)
    private int fader = 0;   // -10 (Rear) .. +10 (Front)
    private OnFaderBalanceListener listener;

    private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pCar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF carRect = new RectF();
    private final float dp;

    public PioneerFaderPadView(Context ctx) {
        super(ctx);
        dp = ctx.getResources().getDisplayMetrics().density;
        pBg.setColor(Color.parseColor("#061326"));
        pCar.setStyle(Paint.Style.STROKE);
        pCar.setStrokeWidth(2f * dp);
        pCar.setColor(Color.parseColor("#2B5C8F"));
        pLine.setColor(Color.parseColor("#1D3858"));
        pLine.setStrokeWidth(1.2f * dp);
        pDot.setColor(Color.parseColor("#00E5FF"));
        pGlow.setColor(Color.parseColor("#442EE59D"));
        pTxt.setColor(Color.parseColor("#9CC2E6"));
        pTxt.setTextSize(11f * dp);
        pTxt.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pTxt.setTextAlign(Paint.Align.CENTER);
    }

    public void setValues(int bal, int fad, OnFaderBalanceListener l) {
        this.balance = Math.max(-10, Math.min(10, bal));
        this.fader = Math.max(-10, Math.min(10, fad));
        this.listener = l;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return false;
        int act = event.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float pad = 28f * dp;
            float nx = (event.getX() - pad) / Math.max(1f, w - 2 * pad); // 0..1
            float ny = (event.getY() - pad) / Math.max(1f, h - 2 * pad); // 0..1
            nx = Math.max(0f, Math.min(1f, nx));
            ny = Math.max(0f, Math.min(1f, ny));
            balance = Math.round((nx * 20f) - 10f);
            fader = Math.round(((1f - ny) * 20f) - 10f);
            if (listener != null) listener.onFaderBalanceChanged(balance, fader);
            invalidate();
            return true;
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        if (w <= 10 || h <= 10) return;

        c.drawRoundRect(0, 0, w, h, 14f * dp, 14f * dp, pBg);

        float pad = 28f * dp;
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        c.drawLine(pad, cy, w - pad, cy, pLine);
        c.drawLine(cx, pad, cx, h - pad, pLine);

        // Stylized top-down car cabin silhouette
        float cw = Math.min(w * 0.44f, 150f * dp);
        float ch = Math.min(h * 0.72f, 190f * dp);
        carRect.set(cx - cw * 0.5f, cy - ch * 0.5f, cx + cw * 0.5f, cy + ch * 0.5f);
        c.drawRoundRect(carRect, 24f * dp, 24f * dp, pCar);

        // 4 corner speaker rings
        pCar.setColor(Color.parseColor("#00D4FF"));
        c.drawCircle(carRect.left + 12f * dp, carRect.top + 26f * dp, 5f * dp, pCar);
        c.drawCircle(carRect.right - 12f * dp, carRect.top + 26f * dp, 5f * dp, pCar);
        c.drawCircle(carRect.left + 12f * dp, carRect.bottom - 26f * dp, 5f * dp, pCar);
        c.drawCircle(carRect.right - 12f * dp, carRect.bottom - 26f * dp, 5f * dp, pCar);
        pCar.setColor(Color.parseColor("#2B5C8F"));

        // Direction labels
        c.drawText("FRENTE", cx, 18f * dp, pTxt);
        c.drawText("TRÁS", cx, h - 8f * dp, pTxt);
        c.drawText("ESQ", 16f * dp, cy + 4f * dp, pTxt);
        c.drawText("DIR", w - 16f * dp, cy + 4f * dp, pTxt);

        // Acoustic focus dot
        float fx = pad + ((balance + 10f) / 20f) * (w - 2 * pad);
        float fy = pad + ((10f - fader) / 20f) * (h - 2 * pad);
        c.drawCircle(fx, fy, 26f * dp, pGlow);
        c.drawCircle(fx, fy, 11f * dp, pDot);
    }
}
