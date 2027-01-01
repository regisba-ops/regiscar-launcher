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
 * Animated Live Garage Backdrop for Skin 3 (Rota / Garagem Viva):
 * Renders a smooth, lightweight moving automotive horizon with perspective neon floor grid,
 * drifting ambient particles/stars, and glowing spotlight under the vehicle.
 * Supports 4 scenes: Highway Night, Neon Cyberpunk, Aurora Ocean, and Sunset Drive.
 */
public class VivaGarageBackdropView extends View {
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private String scene = SkinConfig.SCENE_HIGHWAY;
    private float phase = 0f;
    private long lastMs = 0L;
    private boolean animating = false;

    private final float[] starX = new float[42];
    private final float[] starY = new float[42];
    private final float[] starSpeed = new float[42];

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!animating) return;
            long now = SystemClock.elapsedRealtime();
            float dt = Math.min(0.06f, Math.max(0.016f, (now - lastMs) / 1000f));
            lastMs = now;
            phase = (phase + dt * 0.55f) % 1.0f;
            for (int i = 0; i < starX.length; i++) {
                starX[i] -= dt * starSpeed[i];
                if (starX[i] < 0f) starX[i] += 1f;
            }
            invalidate();
            postDelayed(this, 33L);
        }
    };

    public VivaGarageBackdropView(Context ctx) {
        super(ctx);
        for (int i = 0; i < starX.length; i++) {
            starX[i] = ((i * 37) % 100) / 100f;
            starY[i] = ((i * 23) % 52) / 100f;
            starSpeed[i] = 0.015f + ((i % 5) * 0.012f);
        }
        gridPaint.setStrokeWidth(2f);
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

        int topCol, midCol, botCol, accentCol;
        if (SkinConfig.SCENE_NEON.equals(scene)) {
            topCol = Color.parseColor("#0B041B");
            midCol = Color.parseColor("#240B45");
            botCol = Color.parseColor("#0A0316");
            accentCol = Color.parseColor("#FF2E93");
        } else if (SkinConfig.SCENE_AURORA.equals(scene)) {
            topCol = Color.parseColor("#03131A");
            midCol = Color.parseColor("#0A363B");
            botCol = Color.parseColor("#041114");
            accentCol = Color.parseColor("#2EE59D");
        } else if (SkinConfig.SCENE_SUNSET.equals(scene)) {
            topCol = Color.parseColor("#160812");
            midCol = Color.parseColor("#4A1B14");
            botCol = Color.parseColor("#120806");
            accentCol = Color.parseColor("#FF8A3D");
        } else {
            topCol = Color.parseColor("#050A14");
            midCol = Color.parseColor("#0D1E38");
            botCol = Color.parseColor("#040810");
            accentCol = Color.parseColor("#38BDF8");
        }

        // 1. Animated Sky-to-Road Gradient
        bgPaint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{topCol, midCol, botCol}, new float[]{0f, 0.54f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bgPaint);

        // 2. Drifting Ambient Particles / Night Stars
        starPaint.setColor(Color.argb(135, 220, 240, 255));
        for (int i = 0; i < starX.length; i++) {
            float r = (i % 3 == 0) ? 2.6f : 1.5f;
            canvas.drawCircle(starX[i] * w, starY[i] * h, r, starPaint);
        }

        // 3. Horizon Glow & Spotlight under Car
        float horizonY = h * 0.55f;
        glowPaint.setShader(new RadialGradient(w * 0.5f, h * 0.62f, w * 0.42f,
                Color.argb(105, Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)),
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(0, h * 0.2f, w, h, glowPaint);

        // 4. Perspective Moving Road / Neon Grid Lines
        gridPaint.setColor(Color.argb(95, Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol)));
        canvas.drawLine(0, horizonY, w, horizonY, gridPaint);

        // Horizontal depth lines moving toward viewer
        for (int i = 0; i < 8; i++) {
            float t = (i + phase) / 8f;
            float y = horizonY + (t * t) * (h - horizonY);
            gridPaint.setAlpha((int) (35 + 115 * t));
            canvas.drawLine(0, y, w, y, gridPaint);
        }
        // Perspective radial lines from center vanishing point
        float vx = w * 0.5f;
        gridPaint.setAlpha(65);
        for (int k = -5; k <= 5; k++) {
            float bx = vx + k * (w * 0.22f);
            canvas.drawLine(vx, horizonY, bx, h, gridPaint);
        }
    }
}
