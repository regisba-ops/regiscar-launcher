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

/**
 * High-visibility top-of-screen Speed Camera (Radar) & Road Speed Limit Overlay!
 * Renders an authentic Brazilian R-19 speed-limit sign (white circle + thick red border)
 * alongside a radar camera icon, live distance progress bar, GPS speed badge, and 3 progressive
 * visual intensity levels (Informative -> Pulsing Amber Near Limit -> Flashing Red Over Limit!).
 */
public class RadarAlertOverlayView extends View {
    public interface DismissListener {
        void onDismissAlert(String radarId);
    }

    private RadarManager.AlertState state;
    private int maxAlertDistM = 600;
    private DismissListener dismissListener;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint signWhitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint signRedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint signTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint signUnitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cardRect = new RectF();
    private final RectF closeRect = new RectF();
    private final RectF progBgRect = new RectF();
    private final RectF progFgRect = new RectF();
    private final Path camBodyPath = new Path();

    public RadarAlertOverlayView(Context context) {
        super(context);
        setVisibility(GONE);

        borderPaint.setStyle(Paint.Style.STROKE);
        signWhitePaint.setColor(Color.WHITE);
        signRedPaint.setColor(Color.parseColor("#E51A22"));
        signRedPaint.setStyle(Paint.Style.STROKE);

        signTextPaint.setColor(Color.parseColor("#111318"));
        signTextPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        signTextPaint.setTextAlign(Paint.Align.CENTER);

        signUnitPaint.setColor(Color.parseColor("#333842"));
        signUnitPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        signUnitPaint.setTextAlign(Paint.Align.CENTER);

        titlePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        subPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    public void setDismissListener(DismissListener l) {
        this.dismissListener = l;
    }

    public void updateAlert(RadarManager.AlertState newState, int maxDistMeters) {
        this.state = newState;
        this.maxAlertDistM = Math.max(250, maxDistMeters);
        if (newState == null || newState.level == RadarManager.LEVEL_NONE) {
            setVisibility(GONE);
        } else {
            setVisibility(VISIBLE);
            invalidate();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && state != null) {
            if (closeRect.contains(event.getX(), event.getY()) || cardRect.contains(event.getX(), event.getY())) {
                if (dismissListener != null) {
                    dismissListener.onDismissAlert(state.radarId);
                }
                setVisibility(GONE);
                return true;
            }
        }
        return cardRect.contains(event.getX(), event.getY());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (state == null || state.level == RadarManager.LEVEL_NONE) return;

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float d = getResources().getDisplayMetrics().density;
        long now = System.currentTimeMillis();
        float pulse = (float) (0.5 + 0.5 * Math.sin(now / (state.level == RadarManager.LEVEL_CRITICAL_OVER ? 130.0 : 280.0)));

        // Card grows slightly and intensifies on higher aggressiveness levels!
        float cardW = Math.min(w - 24f * d, (state.level == RadarManager.LEVEL_CRITICAL_OVER ? 690f : 610f) * d);
        float cardH = (state.level == RadarManager.LEVEL_CRITICAL_OVER ? 112f : 96f) * d;
        float left = (w - cardW) * 0.5f;
        float top = 8f * d;
        cardRect.set(left, top, left + cardW, top + cardH);

        int bgStart, bgEnd, borderColor, accentColor;
        if (state.level == RadarManager.LEVEL_CRITICAL_OVER) {
            int rPulse = (int) (135 + pulse * 85);
            bgStart = Color.argb(246, rPulse, 14, 24);
            bgEnd = Color.argb(246, 72, 8, 16);
            borderColor = Color.argb(255, 255, (int) (45 + pulse * 70), (int) (45 + pulse * 70));
            accentColor = Color.parseColor("#FFEB3B");
        } else if (state.level == RadarManager.LEVEL_WARN_NEAR) {
            int aPulse = (int) (185 + pulse * 55);
            bgStart = Color.argb(242, 62, 36, 8);
            bgEnd = Color.argb(242, 28, 18, 8);
            borderColor = Color.argb(aPulse, 255, 167, 38);
            accentColor = Color.parseColor("#FFB300");
        } else {
            bgStart = Color.argb(238, 12, 24, 38);
            bgEnd = Color.argb(238, 9, 16, 26);
            borderColor = Color.parseColor("#00E5FF");
            accentColor = Color.parseColor("#00E5FF");
        }

        // Drop glow + rounded card
        bgPaint.setShader(new LinearGradient(left, top, left + cardW, top + cardH,
                bgStart, bgEnd, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(cardRect, 18f * d, 18f * d, bgPaint);
        bgPaint.setShader(null);

        borderPaint.setColor(borderColor);
        borderPaint.setStrokeWidth((state.level == RadarManager.LEVEL_CRITICAL_OVER ? (3.5f + pulse * 2f) : 2.5f) * d);
        canvas.drawRoundRect(cardRect, 18f * d, 18f * d, borderPaint);

        // 1. Official Brazilian R-19 Speed Limit Sign OR Yellow A-18 Speed Bump Sign (Left)
        float signScale = (state.level == RadarManager.LEVEL_CRITICAL_OVER) ? (1.0f + pulse * 0.06f) : 1.0f;
        float signR = (cardH * 0.39f) * signScale;
        float signCx = left + 16f * d + cardH * 0.39f;
        float signCy = top + cardH * 0.5f;

        if (state.isPhysicalBump) {
            drawSpeedBumpSignA18(canvas, signCx, signCy, signR, d);
        } else {
            canvas.drawCircle(signCx, signCy, signR, signWhitePaint);
            signRedPaint.setStrokeWidth(signR * 0.21f);
            canvas.drawCircle(signCx, signCy, signR - signR * 0.11f, signRedPaint);

            String limStr = String.valueOf(state.limitKmh);
            signTextPaint.setTextSize(signR * (limStr.length() >= 3 ? 0.72f : 0.88f));
            canvas.drawText(limStr, signCx, signCy + signR * 0.18f, signTextPaint);
            signUnitPaint.setTextSize(signR * 0.28f);
            canvas.drawText("km/h", signCx, signCy + signR * 0.54f, signUnitPaint);
        }

        // 2. Radar Camera Vector Icon (when it's a speed camera alert, not physical bump)
        float textStartX = signCx + signR + 16f * d;
        if (state.isRadar && !state.isPhysicalBump) {
            float icCx = textStartX + 18f * d;
            float icCy = signCy;
            drawRadarCameraIcon(canvas, icCx, icCy, 18f * d, accentColor, state.level >= RadarManager.LEVEL_WARN_NEAR ? pulse : 0.3f, d);
            textStartX = icCx + 28f * d;
        }

        // 3. Speed & Distance Text Block
        float rightEdge = left + cardW - 16f * d;
        float closeSize = 26f * d;
        closeRect.set(rightEdge - closeSize, top + 10f * d, rightEdge, top + 10f * d + closeSize);

        // Close pill
        badgePaint.setColor(Color.argb(90, 255, 255, 255));
        canvas.drawRoundRect(closeRect, 8f * d, 8f * d, badgePaint);
        titlePaint.setColor(Color.WHITE);
        titlePaint.setTextSize(13f * d);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("✕", closeRect.centerX(), closeRect.centerY() + 4.5f * d, titlePaint);
        titlePaint.setTextAlign(Paint.Align.LEFT);

        // GPS Speed badge pill on right side
        float spdBoxW = 94f * d;
        float spdBoxH = 44f * d;
        float spdLeft = rightEdge - closeSize - 10f * d - spdBoxW;
        float spdTop = top + (cardH - spdBoxH) * 0.5f;
        RectF spdRect = new RectF(spdLeft, spdTop, spdLeft + spdBoxW, spdTop + spdBoxH);
        badgePaint.setColor(state.level == RadarManager.LEVEL_CRITICAL_OVER
                ? Color.argb(220, 255, 23, 68)
                : Color.argb(150, 0, 0, 0));
        canvas.drawRoundRect(spdRect, 12f * d, 12f * d, badgePaint);
        titlePaint.setColor(Color.WHITE);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setTextSize(19f * d);
        canvas.drawText(String.valueOf(state.currentSpeedKmh), spdRect.centerX(), spdRect.top + 24f * d, titlePaint);
        subPaint.setColor(Color.argb(210, 255, 255, 255));
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTextSize(9.5f * d);
        canvas.drawText("GPS km/h", spdRect.centerX(), spdRect.bottom - 6f * d, subPaint);

        // Main Title & Subtitle
        titlePaint.setTextAlign(Paint.Align.LEFT);
        titlePaint.setColor(state.level == RadarManager.LEVEL_CRITICAL_OVER ? Color.WHITE : accentColor);
        titlePaint.setTextSize((state.level == RadarManager.LEVEL_CRITICAL_OVER ? 16.5f : 15f) * d);
        canvas.drawText(state.title, textStartX, top + 34f * d, titlePaint);

        subPaint.setTextAlign(Paint.Align.LEFT);
        subPaint.setColor(Color.parseColor("#E6EEF8"));
        subPaint.setTextSize(12.5f * d);
        canvas.drawText(state.subtitle, textStartX, top + 58f * d, subPaint);

        // 4. Live Approach Distance Progress Bar (for speed cameras)
        if (state.isRadar && state.distanceMeters > 0) {
            float barW = Math.max(80f * d, spdLeft - 14f * d - textStartX);
            float barY = top + cardH - 22f * d;
            progBgRect.set(textStartX, barY, textStartX + barW, barY + 8f * d);
            badgePaint.setColor(Color.argb(95, 255, 255, 255));
            canvas.drawRoundRect(progBgRect, 4f * d, 4f * d, badgePaint);

            float prox = 1f - Math.max(0f, Math.min(1f, state.distanceMeters / (float) maxAlertDistM));
            progFgRect.set(textStartX, barY, textStartX + Math.max(12f * d, barW * prox), barY + 8f * d);
            badgePaint.setColor(accentColor);
            canvas.drawRoundRect(progFgRect, 4f * d, 4f * d, badgePaint);
        }

        // Keep pulsing smoothly while visible on WARN or CRITICAL levels!
        if (state.level >= RadarManager.LEVEL_WARN_NEAR) {
            postInvalidateDelayed(45);
        }
    }

    private void drawRadarCameraIcon(Canvas canvas, float cx, float cy, float r, int color, float pulse, float d) {
        iconPaint.setStyle(Paint.Style.FILL);
        iconPaint.setColor(Color.argb(45, Color.red(color), Color.green(color), Color.blue(color)));
        canvas.drawCircle(cx, cy, r * 1.15f, iconPaint);

        // Pole
        iconPaint.setColor(Color.parseColor("#D0DCEB"));
        canvas.drawRect(cx - 2.2f * d, cy + 5f * d, cx + 2.2f * d, cy + r * 0.95f, iconPaint);

        // Camera housing
        RectF body = new RectF(cx - 12f * d, cy - 8f * d, cx + 10f * d, cy + 6f * d);
        iconPaint.setColor(Color.WHITE);
        canvas.drawRoundRect(body, 3.5f * d, 3.5f * d, iconPaint);

        // Lens
        iconPaint.setColor(Color.parseColor("#111827"));
        canvas.drawCircle(cx + 2f * d, cy - 1f * d, 4.4f * d, iconPaint);
        iconPaint.setColor(color);
        canvas.drawCircle(cx + 2f * d, cy - 1f * d, 2.2f * d, iconPaint);

        // Radar radio waves (pulsing!)
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeWidth(1.8f * d);
        iconPaint.setColor(Color.argb((int) (120 + pulse * 135), Color.red(color), Color.green(color), Color.blue(color)));
        RectF arc1 = new RectF(cx + 7f * d, cy - 12f * d, cx + 19f * d, cy + 8f * d);
        canvas.drawArc(arc1, -48f, 96f, false, iconPaint);
        RectF arc2 = new RectF(cx + 11f * d, cy - 16f * d, cx + 25f * d, cy + 12f * d);
        canvas.drawArc(arc2, -48f, 96f, false, iconPaint);
    }

    /** Official Brazilian A-18 yellow diamond sign for speed bumps / quebra-molas! */
    private void drawSpeedBumpSignA18(Canvas canvas, float cx, float cy, float r, float d) {
        Path diamond = new Path();
        diamond.moveTo(cx, cy - r * 1.06f);
        diamond.lineTo(cx + r * 1.06f, cy);
        diamond.lineTo(cx, cy + r * 1.06f);
        diamond.lineTo(cx - r * 1.06f, cy);
        diamond.close();

        iconPaint.setStyle(Paint.Style.FILL);
        iconPaint.setColor(Color.parseColor("#FFC107"));
        canvas.drawPath(diamond, iconPaint);

        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeWidth(2.6f * d);
        iconPaint.setColor(Color.parseColor("#111318"));
        canvas.drawPath(diamond, iconPaint);

        // Black road line + speed bump hump silhouette inside diamond
        Path bump = new Path();
        float baseY = cy + r * 0.24f;
        bump.moveTo(cx - r * 0.56f, baseY);
        bump.lineTo(cx - r * 0.30f, baseY);
        bump.quadTo(cx, cy - r * 0.36f, cx + r * 0.30f, baseY);
        bump.lineTo(cx + r * 0.56f, baseY);
        bump.lineTo(cx + r * 0.56f, baseY + r * 0.14f);
        bump.lineTo(cx - r * 0.56f, baseY + r * 0.14f);
        bump.close();

        iconPaint.setStyle(Paint.Style.FILL);
        iconPaint.setColor(Color.parseColor("#111318"));
        canvas.drawPath(bump, iconPaint);
    }
}
