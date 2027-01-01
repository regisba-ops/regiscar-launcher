package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * Sporty Dark Automotive Studio Backdrop for Skin 3 (Garagem Viva):
 * Renders a sleek dark showroom wall with subtle vertical studio panels, a crisp glowing
 * horizontal horizon light beam behind the vehicle, soft floor reflection under the car,
 * and subtle animated light pulse across 4 selectable themes (Sport Studio, Neon, Aurora, Sunset).
 */
public class VivaGarageBackdropView extends View {
    private final Paint bgPaint = new Paint();
    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint floorGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private String scene = SkinConfig.SCENE_HIGHWAY;
    private float phase = 0f;
    private long lastMs = 0L;
    private boolean animating = false;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!animating) return;
            long now = SystemClock.elapsedRealtime();
            float dt = Math.min(0.06f, Math.max(0.016f, (now - lastMs) / 1000f));
            lastMs = now;
            phase = (phase + dt * 0.45f) % 6.28318f;
            invalidate();
            postDelayed(this, 45L);
        }
    };

    public VivaGarageBackdropView(Context ctx) {
        super(ctx);
        panelPaint.setStrokeWidth(1.5f);
        beamCorePaint.setStrokeWidth(3f);
    }

    public void setScene(String sceneId) {
        this.scene = (sceneId != null) ? sceneId : SkinConfig.SCENE_HIGHWAY;
        invalidate();
    }

    public void start() {
        if (animating) return;
        animating = true;
        lastMs = SystemClock.elapsedRealtime();
        removeCallbacks(ticker);
        post(ticker);
    }

    public void stop() {
        animating = false;
        removeCallbacks(ticker);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        int topCol, wallCol, floorCol, accentCol;
        if (SkinConfig.SCENE_NEON.equals(scene)) {
            topCol = Color.parseColor("#090416");
            wallCol = Color.parseColor("#180A30");
            floorCol = Color.parseColor("#0A0518");
            accentCol = Color.parseColor("#FF2E93");
        } else if (SkinConfig.SCENE_AURORA.equals(scene)) {
            topCol = Color.parseColor("#040F14");
            wallCol = Color.parseColor("#0B242B");
            floorCol = Color.parseColor("#051116");
            accentCol = Color.parseColor("#2EE59D");
        } else if (SkinConfig.SCENE_SUNSET.equals(scene)) {
            topCol = Color.parseColor("#14090B");
            wallCol = Color.parseColor("#2C1514");
            floorCol = Color.parseColor("#0F080A");
            accentCol = Color.parseColor("#FF8A3D");
        } else {
            // Default: Sporty Dark Automotive Studio (matching sleek dark showroom)
            topCol = Color.parseColor("#070B12");
            wallCol = Color.parseColor("#111927");
            floorCol = Color.parseColor("#090E18");
            accentCol = Color.parseColor("#60A5FA");
        }

        float horizonY = h * 0.51f;

        // 1. Dark Studio Wall (top) + Glossy Floor (bottom)
        bgPaint.setShader(new LinearGradient(0, 0, 0, horizonY, topCol, wallCol, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, horizonY, bgPaint);

        bgPaint.setShader(new LinearGradient(0, horizonY, 0, h, Color.parseColor("#141E30"), floorCol, Shader.TileMode.CLAMP));
        canvas.drawRect(0, horizonY, w, h, bgPaint);

        // 2. Subtle vertical showroom wall panel seams
        panelPaint.setColor(Color.argb(24, 255, 255, 255));
        for (int i = 1; i < 6; i++) {
            float x = w * (i / 6f);
            canvas.drawLine(x, 0, x, horizonY, panelPaint);
        }

        // 3. Soft animated horizontal light beam behind the vehicle
        float pulse = 0.85f + 0.15f * (float) Math.sin(phase);
        int glowAlpha = (int) (135 * pulse);
        beamGlowPaint.setShader(new LinearGradient(0, horizonY - h * 0.055f, 0, horizonY + h * 0.055f,
                new int[]{
                        Color.TRANSPARENT,
                        Color.argb(glowAlpha, Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)),
                        Color.TRANSPARENT
                },
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, horizonY - h * 0.055f, w, horizonY + h * 0.055f, beamGlowPaint);

        beamCorePaint.setShader(new LinearGradient(0, horizonY, w, horizonY,
                new int[]{
                        Color.TRANSPARENT,
                        Color.argb(230, 220, 240, 255),
                        Color.WHITE,
                        Color.argb(230, 220, 240, 255),
                        Color.TRANSPARENT
                },
                new float[]{0.02f, 0.25f, 0.5f, 0.75f, 0.98f}, Shader.TileMode.CLAMP));
        canvas.drawLine(0, horizonY, w, horizonY, beamCorePaint);

        // 4. Soft under-car showroom floor reflection spotlight
        floorGlowPaint.setShader(new RadialGradient(w * 0.5f, horizonY + h * 0.14f, w * 0.34f,
                Color.argb((int) (65 * pulse), Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)),
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(0, horizonY, w, h, floorGlowPaint);
    }
}
