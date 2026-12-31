package com.regiscar.launcher;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

/**
 * Automotive Rainbow LED Segmented Spectrum Equalizer View:
 * - Renders 30 segmented LED columns transitioning smoothly from Purple/Magenta (left/bass)
 *   through Blue -> Cyan -> Green -> Yellow -> Orange -> Red (right/treble) with vertical
 *   luminous glow beams above each bar on a deep black rounded panel.
 * - Uses real Android Visualizer FFT capture (session 0) for Spotify, YouTube Music, MP3 & Web audio
 *   when RECORD_AUDIO permission is granted, and seamlessly falls back to an organic music-rhythm
 *   spectrum engine for hardware MCU FM Radio (which bypasses Android's ARM audio mixer).
 */
public class AudioEqualizerView extends View {
    private static final int NUM_BARS = 30;
    private static final int NUM_SEGMENTS = 18;

    private final float[] barLevels = new float[NUM_BARS];
    private final float[] targetLevels = new float[NUM_BARS];
    private final float[] peakLevels = new float[NUM_BARS];
    private final float[] fftLevels = new float[NUM_BARS];
    private final int[] barColors = new int[NUM_BARS];
    private final int[] barGlowColors = new int[NUM_BARS];

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint segPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dimSegPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bgRect = new RectF();
    private final RectF segRect = new RectF();

    private Visualizer visualizer;
    private volatile long lastRealFftMs = 0L;
    private boolean activePlaying = true;
    private boolean muted = false;
    private boolean hardwareRadioMode = true;
    private boolean animating = false;
    private float simPhase = 0f;
    private long lastFrameMs = 0L;

    private final Runnable frameTicker = new Runnable() {
        @Override
        public void run() {
            if (!animating) return;
            stepAnimation();
            invalidate();
            postDelayed(this, 33L); // ~30 FPS smooth automotive refresh
        }
    };

    public AudioEqualizerView(Context context) {
        super(context);
        bgPaint.setColor(Color.parseColor("#04060A"));
        bgPaint.setStyle(Paint.Style.FILL);

        dimSegPaint.setColor(Color.argb(26, 255, 255, 255));
        dimSegPaint.setStyle(Paint.Style.FILL);

        buildRainbowPalette();
    }

    private void buildRainbowPalette() {
        // Exact rainbow progression from user reference:
        // Magenta/Purple -> Indigo/Blue -> Cyan -> Green -> Yellow -> Orange -> Red
        int[] stops = new int[]{
                Color.parseColor("#B517D9"),
                Color.parseColor("#6E28FF"),
                Color.parseColor("#007BFF"),
                Color.parseColor("#00E5FF"),
                Color.parseColor("#00E676"),
                Color.parseColor("#B2FF00"),
                Color.parseColor("#FFEE00"),
                Color.parseColor("#FF8C00"),
                Color.parseColor("#FF1744")
        };
        for (int i = 0; i < NUM_BARS; i++) {
            float t = (float) i / (NUM_BARS - 1);
            float scaled = t * (stops.length - 1);
            int idx = Math.min(stops.length - 2, (int) scaled);
            float frac = scaled - idx;
            int col = lerpColor(stops[idx], stops[idx + 1], frac);
            barColors[i] = col;
            barGlowColors[i] = Color.argb(135, Color.red(col), Color.green(col), Color.blue(col));
        }
    }

    private static int lerpColor(int a, int b, float t) {
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }

    public void setOceanPalette(boolean ocean) {
        int[] stops = ocean
                ? new int[]{
                        Color.parseColor("#0D47A1"),
                        Color.parseColor("#0288D1"),
                        Color.parseColor("#00D4FF"),
                        Color.parseColor("#00E5FF"),
                        Color.parseColor("#2EE59D"),
                        Color.parseColor("#00D4FF"),
                        Color.parseColor("#0288D1"),
                        Color.parseColor("#0D47A1")
                }
                : new int[]{
                        Color.parseColor("#D500F9"),
                        Color.parseColor("#651FFF"),
                        Color.parseColor("#2979FF"),
                        Color.parseColor("#00E5FF"),
                        Color.parseColor("#00E676"),
                        Color.parseColor("#76FF03"),
                        Color.parseColor("#FFEA00"),
                        Color.parseColor("#FF9100"),
                        Color.parseColor("#FF1744")
                };
        for (int i = 0; i < NUM_BARS; i++) {
            float t = (float) i / (NUM_BARS - 1);
            float scaled = t * (stops.length - 1);
            int idx = Math.min(stops.length - 2, (int) scaled);
            float frac = scaled - idx;
            int col = lerpColor(stops[idx], stops[idx + 1], frac);
            barColors[i] = col;
            barGlowColors[i] = Color.argb(135, Color.red(col), Color.green(col), Color.blue(col));
        }
        invalidate();
    }

    public void setAudioState(boolean isPlaying, boolean isMuted, boolean isHardwareRadio) {
        this.activePlaying = isPlaying;
        this.muted = isMuted;
        this.hardwareRadioMode = isHardwareRadio;
        if (animating) {
            if (!isHardwareRadio && visualizer == null) {
                tryStartRealVisualizer();
            }
        }
    }

    public boolean isReceivingRealFft() {
        return (SystemClock.elapsedRealtime() - lastRealFftMs) < 1400L;
    }

    public void start() {
        if (animating) return;
        animating = true;
        lastFrameMs = SystemClock.elapsedRealtime();
        tryStartRealVisualizer();
        removeCallbacks(frameTicker);
        post(frameTicker);
    }

    public void stop() {
        animating = false;
        removeCallbacks(frameTicker);
        releaseVisualizer();
    }

    public void tryStartRealVisualizer() {
        if (visualizer != null) return;
        try {
            if (Build.VERSION.SDK_INT >= 23
                    && getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            visualizer = new Visualizer(0); // Global Android audio output mix
            int[] range = Visualizer.getCaptureSizeRange();
            int capSize = (range != null && range.length >= 2)
                    ? Math.max(range[0], Math.min(256, range[1]))
                    : 128;
            visualizer.setCaptureSize(capSize);
            visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer v, byte[] waveform, int samplingRate) {}

                @Override
                public void onFftDataCapture(Visualizer v, byte[] fft, int samplingRate) {
                    if (fft == null || fft.length < 8) return;
                    int bins = fft.length / 2;
                    float maxVal = 0f;
                    for (int bar = 0; bar < NUM_BARS; bar++) {
                        // Logarithmic frequency mapping across usable spectrum bins
                        float ratio0 = (float) Math.pow((double) bar / NUM_BARS, 1.45);
                        float ratio1 = (float) Math.pow((double) (bar + 1) / NUM_BARS, 1.45);
                        int startBin = Math.max(1, Math.min(bins - 1, (int) (ratio0 * (bins - 2)) + 1));
                        int endBin = Math.max(startBin + 1, Math.min(bins, (int) (ratio1 * (bins - 2)) + 2));

                        float sumMag = 0f;
                        int count = 0;
                        for (int k = startBin; k < endBin; k++) {
                            int re = fft[2 * k];
                            int im = (2 * k + 1 < fft.length) ? fft[2 * k + 1] : 0;
                            float mag = (float) Math.hypot(re, im);
                            sumMag += mag;
                            count++;
                        }
                        float avg = count > 0 ? (sumMag / count) : 0f;
                        // Logarithmic dB compression for punchy visual response
                        float norm = (float) (Math.log1p(avg * 1.4) / Math.log1p(90.0));
                        // Gentle treble boost so right-side yellow/red bars dance vividly
                        norm *= (0.85f + 0.45f * ((float) bar / NUM_BARS));
                        norm = Math.max(0f, Math.min(1f, norm));
                        fftLevels[bar] = norm;
                        if (norm > maxVal) maxVal = norm;
                    }
                    if (maxVal > 0.045f) {
                        lastRealFftMs = SystemClock.elapsedRealtime();
                    }
                }
            }, Math.max(Visualizer.getMaxCaptureRate() / 2, 10000), false, true);
            visualizer.setEnabled(true);
        } catch (Throwable ignored) {
            releaseVisualizer();
        }
    }

    private void releaseVisualizer() {
        if (visualizer != null) {
            try { visualizer.setEnabled(false); } catch (Throwable ignored) {}
            try { visualizer.release(); } catch (Throwable ignored) {}
            visualizer = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private void stepAnimation() {
        long now = SystemClock.elapsedRealtime();
        float dt = Math.min(0.08f, Math.max(0.016f, (now - lastFrameMs) / 1000f));
        lastFrameMs = now;
        simPhase += dt * 4.8f;

        boolean useReal = !muted && isReceivingRealFft();
        boolean alive = !muted && (activePlaying || hardwareRadioMode);

        // Organic musical beat envelope when hardware FM radio or no FFT signal is active
        float beatPulse = (float) (0.5 + 0.5 * Math.sin(simPhase * 1.95));
        beatPulse = beatPulse * beatPulse;
        float midGroove = (float) (0.5 + 0.5 * Math.sin(simPhase * 1.25 + 1.1));
        float hiShimmer = (float) (0.5 + 0.5 * Math.sin(simPhase * 3.1 + 2.3));

        for (int i = 0; i < NUM_BARS; i++) {
            if (!alive) {
                targetLevels[i] = 0.03f;
            } else if (useReal) {
                targetLevels[i] = Math.max(0.05f, fftLevels[i]);
            } else {
                float x = (float) i / (NUM_BARS - 1);
                // Bass peak (left), vocal/mid body (center), treble sparkle (right)
                float bassWave = (float) Math.exp(-Math.pow((x - 0.14f) / 0.17f, 2)) * (0.35f + 0.55f * beatPulse);
                float midWave = (float) Math.exp(-Math.pow((x - 0.50f) / 0.24f, 2)) * (0.38f + 0.58f * midGroove);
                float hiWave = (float) Math.exp(-Math.pow((x - 0.84f) / 0.18f, 2)) * (0.24f + 0.48f * hiShimmer);
                float ripple = (float) (0.14 * Math.sin(simPhase * 2.4 + i * 0.68)
                        + 0.10 * Math.cos(simPhase * 3.7 - i * 1.15));
                float lvl = bassWave + midWave + hiWave + ripple;
                targetLevels[i] = Math.max(0.08f, Math.min(0.96f, lvl));
            }

            // Fast attack, smooth musical decay
            float cur = barLevels[i];
            float tgt = targetLevels[i];
            if (tgt > cur) {
                barLevels[i] = cur + (tgt - cur) * 0.55f;
            } else {
                barLevels[i] = cur + (tgt - cur) * 0.22f;
            }

            if (barLevels[i] > peakLevels[i]) {
                peakLevels[i] = barLevels[i];
            } else {
                peakLevels[i] = Math.max(barLevels[i], peakLevels[i] - dt * 0.42f);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float density = getResources().getDisplayMetrics().density;
        float corner = 12f * density;

        // 1. Deep black rounded housing
        bgRect.set(0f, 0f, w, h);
        canvas.drawRoundRect(bgRect, corner, corner, bgPaint);

        float padX = 8f * density;
        float padBottom = 6f * density;
        float padTop = 6f * density;
        float usableW = w - padX * 2f;
        float usableH = h - padTop - padBottom;
        if (usableW <= 0 || usableH <= 0) return;

        float colStride = usableW / NUM_BARS;
        float colGap = Math.max(1.5f * density, colStride * 0.22f);
        float colW = Math.max(2f, colStride - colGap);

        float segStride = usableH / NUM_SEGMENTS;
        float segGap = Math.max(1.2f * density, segStride * 0.28f);
        float segH = Math.max(1.8f, segStride - segGap);
        float segRadius = Math.min(2f * density, segH * 0.35f);

        for (int i = 0; i < NUM_BARS; i++) {
            float left = padX + i * colStride + colGap * 0.5f;
            float right = left + colW;
            float lvl = barLevels[i];
            int litCount = Math.max(1, Math.round(lvl * NUM_SEGMENTS));
            float topLitY = (h - padBottom) - (litCount * segStride);

            // 2. Vertical luminous aura beam rising above each active bar (signature look!)
            if (lvl > 0.08f) {
                float beamTop = Math.max(padTop, topLitY - usableH * (0.28f + 0.35f * lvl));
                LinearGradient lg = new LinearGradient(
                        left, topLitY + segStride, left, beamTop,
                        barGlowColors[i], Color.TRANSPARENT, Shader.TileMode.CLAMP);
                glowPaint.setShader(lg);
                canvas.drawRect(left - colGap * 0.25f, beamTop, right + colGap * 0.25f, topLitY + segStride, glowPaint);
            }

            // 3. Draw segmented LED bricks from bottom up
            segPaint.setColor(barColors[i]);
            for (int s = 0; s < NUM_SEGMENTS; s++) {
                float segBottom = (h - padBottom) - s * segStride;
                float segTop = segBottom - segH;
                segRect.set(left, segTop, right, segBottom);
                if (s < litCount) {
                    canvas.drawRoundRect(segRect, segRadius, segRadius, segPaint);
                } else if (s == Math.min(NUM_SEGMENTS - 1, Math.round(peakLevels[i] * NUM_SEGMENTS)) && peakLevels[i] > 0.10f) {
                    // Bright peak-hold LED cap
                    canvas.drawRoundRect(segRect, segRadius, segRadius, segPaint);
                } else {
                    canvas.drawRoundRect(segRect, segRadius, segRadius, dimSegPaint);
                }
            }
        }
    }
}
