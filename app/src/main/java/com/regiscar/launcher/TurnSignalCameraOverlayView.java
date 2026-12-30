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
import android.view.MotionEvent;
import android.view.View;

/**
 * Overlay view for live Blind-Spot side cameras triggered by 12V turn-signal / hazard wires
 * (or CANBUS). Used both inside Home's car slot (full L, full R, or 50/50 L|R Hazard split)
 * and inside Cockpit's Left & Right side panels (keeping the car always centered).
 */
public class TurnSignalCameraOverlayView extends View {

    public static final int MODE_OFF = 0;
    public static final int MODE_LEFT = 1;
    public static final int MODE_RIGHT = 2;
    public static final int MODE_SPLIT_HAZARD = 3;

    public interface DismissListener {
        void onDismissRequested();
    }

    private int mode = MODE_OFF;
    private Bitmap leftFrame;
    private Bitmap rightFrame;
    private String sourceStatus = "Conectando câmera 360°...";
    private boolean liveVideo = false;
    private boolean blinkPhase = true;
    private DismissListener dismissListener;

    private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint pBar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pSub = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGuide = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pCloseBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect srcRect = new Rect();
    private final RectF dstRect = new RectF();
    private final RectF closeRect = new RectF();
    private final RectF roundClip = new RectF();
    private final Path clipPath = new Path();
    private final float dp;

    private final Runnable blinkTask = new Runnable() {
        @Override
        public void run() {
            if (getVisibility() != VISIBLE || mode == MODE_OFF) return;
            blinkPhase = !blinkPhase;
            invalidate();
            postDelayed(this, 420L);
        }
    };

    public TurnSignalCameraOverlayView(Context ctx) {
        super(ctx);
        dp = ctx.getResources().getDisplayMetrics().density;

        pBg.setStyle(Paint.Style.FILL);
        pBg.setColor(Color.parseColor("#080D16"));

        pBorder.setStyle(Paint.Style.STROKE);
        pBorder.setStrokeWidth(3f * dp);

        pText.setColor(Color.WHITE);
        pText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pText.setTextAlign(Paint.Align.CENTER);

        pSub.setColor(Color.parseColor("#CBD5E1"));
        pSub.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pSub.setTextAlign(Paint.Align.CENTER);

        pGuide.setStyle(Paint.Style.STROKE);
        pGuide.setStrokeCap(Paint.Cap.ROUND);

        pCloseBg.setStyle(Paint.Style.FILL);
        pCloseBg.setColor(Color.parseColor("#CC111827"));

        setClickable(true);
        setVisibility(GONE);
    }

    public void setDismissListener(DismissListener listener) {
        this.dismissListener = listener;
    }

    public int getMode() {
        return mode;
    }

    public void setMode(int newMode) {
        if (this.mode == newMode) {
            if (newMode != MODE_OFF && getVisibility() != VISIBLE) {
                setVisibility(VISIBLE);
                startBlink();
            }
            return;
        }
        this.mode = newMode;
        if (newMode == MODE_OFF) {
            removeCallbacks(blinkTask);
            leftFrame = null;
            rightFrame = null;
            liveVideo = false;
            setVisibility(GONE);
        } else {
            blinkPhase = true;
            setVisibility(VISIBLE);
            startBlink();
            invalidate();
        }
    }

    public void updateFrames(Bitmap left, Bitmap right, boolean isLive, String status) {
        this.leftFrame = left;
        this.rightFrame = right;
        this.liveVideo = isLive;
        if (status != null) this.sourceStatus = status;
        if (mode != MODE_OFF && getVisibility() == VISIBLE) {
            invalidate();
        }
    }

    private void startBlink() {
        removeCallbacks(blinkTask);
        postDelayed(blinkTask, 420L);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(blinkTask);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            float x = event.getX();
            float y = event.getY();
            if (closeRect.contains(x, y)) {
                if (dismissListener != null) {
                    dismissListener.onDismissRequested();
                } else {
                    setMode(MODE_OFF);
                }
                return true;
            }
        }
        return true; // Consume touches while camera overlay is visible so car picker isn't triggered accidentally
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        if (w <= 4 || h <= 4 || mode == MODE_OFF) return;

        float radius = 14f * dp;
        c.save();
        roundClip.set(0, 0, w, h);
        clipPath.reset();
        clipPath.addRoundRect(roundClip, radius, radius, Path.Direction.CW);
        c.clipPath(clipPath);

        c.drawRect(0, 0, w, h, pBg);

        if (mode == MODE_SPLIT_HAZARD) {
            int mid = w / 2;
            drawCameraRegion(c, leftFrame, true, 0, 0, mid - (int) (1.5f * dp), h);
            drawCameraRegion(c, rightFrame, false, mid + (int) (1.5f * dp), 0, w, h);

            // Vertical divider between Left and Right cameras
            pBar.setColor(blinkPhase ? Color.parseColor("#FFB300") : Color.parseColor("#00E5FF"));
            c.drawRect(mid - 1.5f * dp, 0, mid + 1.5f * dp, h, pBar);

            // Sub-labels on bottom of each half
            drawCornerBadge(c, "◀ ESQUERDA", 8f * dp, h - 26f * dp, Color.parseColor("#00E676"));
            drawCornerBadge(c, "DIREITA ▶", mid + 8f * dp, h - 26f * dp, Color.parseColor("#00E676"));
        } else if (mode == MODE_LEFT) {
            drawCameraRegion(c, leftFrame, true, 0, 0, w, h);
        } else if (mode == MODE_RIGHT) {
            drawCameraRegion(c, rightFrame, false, 0, 0, w, h);
        }

        // Top translucent header banner with blinking turn arrow
        float hdrH = Math.min(40f * dp, h * 0.22f);
        pBar.setColor(Color.parseColor("#CC070D17"));
        c.drawRect(0, 0, w, hdrH, pBar);

        int accentColor;
        String title;
        if (mode == MODE_SPLIT_HAZARD) {
            accentColor = blinkPhase ? Color.parseColor("#FFB300") : Color.parseColor("#EF4444");
            title = (blinkPhase ? "◀ ⚠ " : "  ⚠ ") + "PISCA-ALERTA • ESQ | DIR" + (blinkPhase ? " ⚠ ▶" : " ⚠  ");
        } else if (mode == MODE_LEFT) {
            accentColor = blinkPhase ? Color.parseColor("#00E676") : Color.parseColor("#0A6E3F");
            title = (blinkPhase ? "◀◀ " : "   ") + "PONTO CEGO ESQUERDO";
        } else {
            accentColor = blinkPhase ? Color.parseColor("#00E676") : Color.parseColor("#0A6E3F");
            title = "PONTO CEGO DIREITO" + (blinkPhase ? " ▶▶" : "   ");
        }

        pText.setColor(accentColor);
        pText.setTextSize(Math.min(14f * dp, hdrH * 0.44f));
        pText.setTextAlign(Paint.Align.CENTER);
        float textY = hdrH * 0.66f;
        c.drawText(title, w * 0.5f - 14f * dp, textY, pText);

        // Close button (X) at top-right
        float cbSize = Math.max(26f * dp, hdrH - 6f * dp);
        closeRect.set(w - cbSize - 6f * dp, (hdrH - cbSize) * 0.5f, w - 6f * dp, (hdrH + cbSize) * 0.5f);
        c.drawRoundRect(closeRect, 8f * dp, 8f * dp, pCloseBg);
        pText.setColor(Color.WHITE);
        pText.setTextSize(13f * dp);
        c.drawText("✕", closeRect.centerX(), closeRect.centerY() + 4.5f * dp, pText);

        // Bottom live status strip (only on single camera modes; hazard has L/R badges)
        if (mode != MODE_SPLIT_HAZARD) {
            float botH = 22f * dp;
            pBar.setColor(Color.parseColor("#B8070D17"));
            c.drawRect(0, h - botH, w, h, pBar);
            pSub.setTextSize(10f * dp);
            pSub.setColor(liveVideo ? Color.parseColor("#2EE59D") : Color.parseColor("#94A3B8"));
            pSub.setTextAlign(Paint.Align.CENTER);
            String st = liveVideo ? ("● AO VIVO • " + sourceStatus) : ("● SINAL 12V • " + sourceStatus);
            c.drawText(st, w * 0.5f, h - 7f * dp, pSub);
        }

        // Glowing border matching active blinker state
        pBorder.setColor(accentColor);
        c.drawRoundRect(1.5f * dp, 1.5f * dp, w - 1.5f * dp, h - 1.5f * dp, radius, radius, pBorder);
        c.restore();
    }

    private void drawCameraRegion(Canvas c, Bitmap bmp, boolean isLeft, int l, int t, int r, int b) {
        int rw = r - l;
        int rh = b - t;
        if (rw <= 2 || rh <= 2) return;

        if (bmp != null && !bmp.isRecycled() && bmp.getWidth() > 4 && bmp.getHeight() > 4) {
            // CENTER_CROP so camera fills the slot cleanly without distortion
            float bw = bmp.getWidth();
            float bh = bmp.getHeight();
            float viewAspect = (float) rw / (float) rh;
            float bmpAspect = bw / bh;
            if (bmpAspect > viewAspect) {
                int cropW = (int) (bh * viewAspect);
                int xOff = Math.max(0, (bmp.getWidth() - cropW) / 2);
                srcRect.set(xOff, 0, Math.min(bmp.getWidth(), xOff + cropW), bmp.getHeight());
            } else {
                int cropH = (int) (bw / viewAspect);
                int yOff = Math.max(0, (bmp.getHeight() - cropH) / 2);
                srcRect.set(0, yOff, bmp.getWidth(), Math.min(bmp.getHeight(), yOff + cropH));
            }
            dstRect.set(l, t, r, b);
            c.drawBitmap(bmp, srcRect, dstRect, pBmp);
        } else {
            // Stylized live automotive blind-spot fallback canvas (visible while connecting or on emulator)
            Paint gradPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            gradPaint.setShader(new LinearGradient(l, t, l, b,
                    Color.parseColor("#0C1626"), Color.parseColor("#182538"), Shader.TileMode.CLAMP));
            c.drawRect(l, t, r, b, gradPaint);

            // Perspective road shoulder & blind-spot grid
            pGuide.setStrokeWidth(2f * dp);
            pGuide.setColor(Color.parseColor("#334155"));
            float horizonY = t + rh * 0.34f;
            c.drawLine(l, horizonY, r, horizonY, pGuide);

            float anchorX = isLeft ? (r - rw * 0.14f) : (l + rw * 0.14f);
            float outerX = isLeft ? (l + rw * 0.12f) : (r - rw * 0.12f);
            pGuide.setColor(Color.parseColor("#5500E5FF"));
            c.drawLine(anchorX, b, isLeft ? l + rw * 0.52f : r - rw * 0.52f, horizonY, pGuide);
            c.drawLine(outerX, b, isLeft ? l + rw * 0.36f : r - rw * 0.36f, horizonY, pGuide);

            // Center informative label
            pText.setColor(Color.parseColor("#E2E8F0"));
            pText.setTextSize(Math.min(13f * dp, rw * 0.068f));
            pText.setTextAlign(Paint.Align.CENTER);
            c.drawText(isLeft ? "CÂMERA LATERAL ESQ." : "CÂMERA LATERAL DIR.", l + rw * 0.5f, t + rh * 0.50f, pText);

            pSub.setColor(Color.parseColor("#94A3B8"));
            pSub.setTextSize(Math.min(10.5f * dp, rw * 0.052f));
            pSub.setTextAlign(Paint.Align.CENTER);
            c.drawText("Sinal 12V Seta • 360°", l + rw * 0.5f, t + rh * 0.50f + 16f * dp, pSub);
        }

        // Subtle blind-spot curb/distance guide overlay (green far, yellow mid, red close)
        drawBlindSpotGuides(c, isLeft, l, t, rw, rh);
    }

    private void drawBlindSpotGuides(Canvas c, boolean isLeft, int l, int t, int rw, int rh) {
        pGuide.setStrokeWidth(2.4f * dp);
        float botY = t + rh - 22f * dp;
        float midY = t + rh * 0.72f;
        float topY = t + rh * 0.52f;
        float carEdgeX = isLeft ? (l + rw * 0.86f) : (l + rw * 0.14f);
        float laneMidX = isLeft ? (l + rw * 0.44f) : (l + rw * 0.56f);
        float laneFarX = isLeft ? (l + rw * 0.22f) : (l + rw * 0.78f);

        pGuide.setColor(Color.parseColor("#AAEF4444"));
        c.drawLine(carEdgeX, botY, laneMidX, botY, pGuide);

        pGuide.setColor(Color.parseColor("#AAF59E0B"));
        c.drawLine(carEdgeX + (isLeft ? -rw * 0.06f : rw * 0.06f), midY, laneFarX + (isLeft ? rw * 0.12f : -rw * 0.12f), midY, pGuide);

        pGuide.setColor(Color.parseColor("#AA22C55E"));
        c.drawLine(carEdgeX + (isLeft ? -rw * 0.12f : rw * 0.12f), topY, laneFarX, topY, pGuide);
    }

    private void drawCornerBadge(Canvas c, String text, float x, float y, int color) {
        pSub.setTextSize(10f * dp);
        pSub.setTextAlign(Paint.Align.LEFT);
        float tw = pSub.measureText(text);
        pBar.setColor(Color.parseColor("#CC070D17"));
        c.drawRoundRect(x - 4f * dp, y - 12f * dp, x + tw + 8f * dp, y + 4f * dp, 6f * dp, 6f * dp, pBar);
        pSub.setColor(color);
        c.drawText(text, x + 2f * dp, y, pSub);
    }
}
