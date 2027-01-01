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

        float horizonY = h * 0.56f;
        float pulse = 0.90f + 0.10f * (float) Math.sin(phase);

        // 1. Seamless Dark Studio Wall -> Glossy Showroom Floor (NO harsh horizontal line!)
        bgPaint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{topCol, wallCol, Color.parseColor("#131D2E"), floorCol, Color.parseColor("#05080F")},
                new float[]{0.0f, 0.42f, 0.62f, 0.82f, 1.0f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bgPaint);

        // 2. Very subtle vertical showroom wall panel seams fading gently into the floor
        panelPaint.setShader(new LinearGradient(0, 0, 0, horizonY,
                Color.argb(18, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        for (int i = 1; i < 6; i++) {
            float x = w * (i / 6f);
            canvas.drawLine(x, 0, x, horizonY, panelPaint);
        }
        panelPaint.setShader(null);

        // 3. Soft studio floor spotlight glow (grounded, no floating horizon cut)
        floorGlowPaint.setShader(new RadialGradient(w * 0.5f, h * 0.66f, w * 0.42f,
                new int[]{
                        Color.argb((int) (54 * pulse), Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)),
                        Color.argb((int) (18 * pulse), Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)),
                        Color.TRANSPARENT
                },
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, h * 0.30f, w, h, floorGlowPaint);
    }
}
