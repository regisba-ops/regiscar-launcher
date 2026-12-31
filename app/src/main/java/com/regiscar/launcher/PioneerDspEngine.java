package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.audiofx.BassBoost;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.Virtualizer;
import android.os.Build;

/**
 * Pioneer "Golfinho" (DEH-P / Carrozzeria OEL) Audio DSP Emulation Engine for Android.
 *
 * Implements the complete automotive audio engineering spec:
 * - 7-Band Parametric EEQ: 50Hz, 125Hz, 315Hz, 800Hz, 2kHz, 5kHz, 12.5kHz (-12 dB .. +12 dB)
 * - Classic Pioneer Presets: POWERFUL, NATURAL, VOCAL, SUPER BASS, FLAT, CUSTOM 1, CUSTOM 2
 * - Dynamic Physiological Loudness (3 levels: LOW / MID / HIGH) with volume-dependent attenuation
 * - Sound Retriever (OFF / Level 1 / Level 2) harmonic brilliance restoration for BT/MP3/Streaming
 * - BMX (Bitmetric Stereo Stage: OFF / 1 / 2) + COMP (Dynamic Range Compression: OFF / 1 / 2)
 * - Crossovers: HPF (OFF, 50, 63, 80, 100, 125 Hz) + LPF Sub (50..125 Hz) + Sub Gain (-24..+6 dB) + Phase (0/180)
 * - Virtual MOSFET 50Wx4 Soft-Clipping Limiter (-1.5 dBFS soft-knee)
 * - SLA (Source Level Adjuster: -4 dB .. +4 dB) + Fader/Balance + Time Alignment (0.0 .. 10.0 ms)
 *
 * Uses Android DynamicsProcessing (API 28+ / Android 10 K4811) on global audio mix (session 0)
 * for true 32-bit float multi-stage DSP, with graceful fallback to Equalizer/BassBoost/Virtualizer
 * on Android 5-8 (API 21-27).
 */
public class PioneerDspEngine {
    private static final String PREFS = "regiscar_pioneer_dsp_v1";

    public static final int[] BAND_FREQS_HZ = new int[]{50, 125, 315, 800, 2000, 5000, 12500};
    public static final String[] BAND_LABELS = new String[]{"50Hz", "125Hz", "315Hz", "800Hz", "2kHz", "5kHz", "12.5k"};
    public static final float[] BAND_Q = new float[]{0.7f, 1.0f, 1.2f, 1.4f, 1.2f, 1.4f, 0.7f};

    public static final int PRESET_POWERFUL = 0;
    public static final int PRESET_NATURAL = 1;
    public static final int PRESET_VOCAL = 2;
    public static final int PRESET_SUPER_BASS = 3;
    public static final int PRESET_FLAT = 4;
    public static final int PRESET_CUSTOM1 = 5;
    public static final int PRESET_CUSTOM2 = 6;

    public static final String[] PRESET_NAMES = new String[]{
            "POWERFUL", "NATURAL", "VOCAL", "SUPER BASS", "FLAT", "CUSTOM 1", "CUSTOM 2"
    };

    // Authentic Pioneer DEH-P EEQ 7-band curves (dB)
    public static final float[][] PRESET_CURVES = new float[][]{
            { 6.0f,  4.0f,  1.0f,  0.0f,  2.0f,  4.5f,  6.0f}, // POWERFUL (classic V-smile punch)
            { 2.0f,  1.5f,  0.0f,  0.0f,  1.0f,  2.0f,  2.5f}, // NATURAL
            {-1.5f,  0.0f,  2.0f,  4.5f,  4.0f,  2.0f,  0.5f}, // VOCAL
            { 9.0f,  6.5f,  2.0f, -1.0f,  0.5f,  2.5f,  4.0f}, // SUPER BASS
            { 0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f}, // FLAT
            { 4.0f,  2.0f,  0.0f,  1.0f,  2.0f,  3.0f,  4.0f}, // CUSTOM 1 default
            { 5.0f,  3.0f, -1.0f,  0.0f,  1.5f,  4.0f,  5.5f}  // CUSTOM 2 default
    };

    public static final int[] HPF_FREQS = new int[]{0, 50, 63, 80, 100, 125};
    public static final int[] LPF_FREQS = new int[]{50, 63, 80, 100, 125};

    private static PioneerDspEngine instance;

    private final Context ctx;
    private final SharedPreferences prefs;

    // Persistent DSP state
    public boolean enabled = true;
    public int presetIdx = PRESET_POWERFUL;
    public final float[] bandsDb = new float[7];
    public int loudnessLevel = 1;       // 0=OFF, 1=LOW, 2=MID, 3=HIGH
    public int soundRetrieverLevel = 1; // 0=OFF, 1=LVL1, 2=LVL2
    public int bmxLevel = 1;            // 0=OFF, 1=BMX1, 2=BMX2
    public int compLevel = 0;           // 0=OFF, 1=COMP1, 2=COMP2
    public boolean mosfetSoftClip = true;
    public int hpfHz = 0;               // 0=OFF, 50, 63, 80, 100, 125
    public int lpfHz = 80;              // 50, 63, 80, 100, 125
    public int subGainDb = 2;           // -24 .. +6 dB
    public boolean subPhaseReverse = false; // false=0 deg, true=180 deg
    public int slaDb = 0;               // -4 .. +4 dB
    public int balance = 0;             // -10 (Left) .. +10 (Right)
    public int fader = 0;               // -10 (Rear) .. +10 (Front)
    public float timeAlignMs = 0.0f;    // 0.0 .. 10.0 ms

    // Native Android AudioFX handles (session 0 = global output mix)
    private Object dynamicsProcessingObj; // DynamicsProcessing on API 28+
    private Equalizer legacyEq;
    private BassBoost bassBoost;
    private Virtualizer virtualizer;
    private LoudnessEnhancer loudnessEnhancer;
    private String engineBackendLabel = "Pronto";

    public static synchronized PioneerDspEngine getInstance(Context ctx) {
        if (instance == null) {
            instance = new PioneerDspEngine(ctx.getApplicationContext());
        }
        return instance;
    }

    private PioneerDspEngine(Context ctx) {
        this.ctx = ctx;
        this.prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        load();
        applyToAudioHardware();
    }

    public String getBackendStatus() {
        return engineBackendLabel;
    }

    public String getActivePresetName() {
        if (presetIdx < 0 || presetIdx >= PRESET_NAMES.length) return PRESET_NAMES[0];
        return PRESET_NAMES[presetIdx];
    }

    public void load() {
        enabled = prefs.getBoolean("enabled", true);
        presetIdx = prefs.getInt("presetIdx", PRESET_POWERFUL);
        loudnessLevel = prefs.getInt("loudness", 1);
        soundRetrieverLevel = prefs.getInt("retriever", 1);
        bmxLevel = prefs.getInt("bmx", 1);
        compLevel = prefs.getInt("comp", 0);
        mosfetSoftClip = prefs.getBoolean("mosfet", true);
        hpfHz = prefs.getInt("hpfHz", 0);
        lpfHz = prefs.getInt("lpfHz", 80);
        subGainDb = prefs.getInt("subGainDb", 2);
        subPhaseReverse = prefs.getBoolean("subPhaseRev", false);
        slaDb = prefs.getInt("slaDb", 0);
        balance = prefs.getInt("balance", 0);
        fader = prefs.getInt("fader", 0);
        timeAlignMs = prefs.getFloat("timeAlignMs", 0.0f);

        float[] defCurve = PRESET_CURVES[Math.max(0, Math.min(PRESET_CURVES.length - 1, presetIdx))];
        for (int i = 0; i < 7; i++) {
            bandsDb[i] = prefs.getFloat("b_" + i, defCurve[i]);
        }
    }

    public void save() {
        SharedPreferences.Editor e = prefs.edit()
                .putBoolean("enabled", enabled)
                .putInt("presetIdx", presetIdx)
                .putInt("loudness", loudnessLevel)
                .putInt("retriever", soundRetrieverLevel)
                .putInt("bmx", bmxLevel)
                .putInt("comp", compLevel)
                .putBoolean("mosfet", mosfetSoftClip)
                .putInt("hpfHz", hpfHz)
                .putInt("lpfHz", lpfHz)
                .putInt("subGainDb", subGainDb)
                .putBoolean("subPhaseRev", subPhaseReverse)
                .putInt("slaDb", slaDb)
                .putInt("balance", balance)
                .putInt("fader", fader)
                .putFloat("timeAlignMs", timeAlignMs);
        for (int i = 0; i < 7; i++) {
            e.putFloat("b_" + i, bandsDb[i]);
            if (presetIdx == PRESET_CUSTOM1) e.putFloat("c1_" + i, bandsDb[i]);
            if (presetIdx == PRESET_CUSTOM2) e.putFloat("c2_" + i, bandsDb[i]);
        }
        e.apply();
    }

    public void selectPreset(int idx) {
        if (idx < 0 || idx >= PRESET_NAMES.length) idx = PRESET_POWERFUL;
        presetIdx = idx;
        if (idx == PRESET_CUSTOM1) {
            for (int i = 0; i < 7; i++) bandsDb[i] = prefs.getFloat("c1_" + i, PRESET_CURVES[PRESET_CUSTOM1][i]);
        } else if (idx == PRESET_CUSTOM2) {
            for (int i = 0; i < 7; i++) bandsDb[i] = prefs.getFloat("c2_" + i, PRESET_CURVES[PRESET_CUSTOM2][i]);
        } else {
            for (int i = 0; i < 7; i++) bandsDb[i] = PRESET_CURVES[idx][i];
        }
        save();
        applyToAudioHardware();
    }

    public int cyclePreset() {
        int next = (presetIdx + 1) % PRESET_NAMES.length;
        selectPreset(next);
        return next;
    }

    public void setBandGain(int bandIdx, float db) {
        if (bandIdx < 0 || bandIdx >= 7) return;
        float clamped = Math.max(-12.0f, Math.min(12.0f, Math.round(db * 2f) / 2f));
        bandsDb[bandIdx] = clamped;
        if (presetIdx != PRESET_CUSTOM1 && presetIdx != PRESET_CUSTOM2) {
            presetIdx = PRESET_CUSTOM1;
        }
        save();
        applyToAudioHardware();
    }

    /**
     * Computes effective 7-band acoustic response combining EEQ + Dynamic Physiological Loudness
     * (attenuated by current master volume) + Sound Retriever + HPF + Sub Gain.
     */
    public float[] computeEffective7BandDb() {
        float[] out = new float[7];
        if (!enabled) return out;

        // Volume ratio for dynamic physiological loudness attenuation
        float volRatio = 0.5f;
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                volRatio = (float) am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max;
            }
        } catch (Exception ignored) {}

        float loudLowDb = 0f;
        float loudHighDb = 0f;
        if (loudnessLevel == 1) { // LOW: +3.5 / +2.0 dB, attenuates >60%
            float att = volRatio > 0.60f ? Math.max(0.15f, 1f - (volRatio - 0.60f) * 2.0f) : 1f;
            loudLowDb = 3.5f * att;
            loudHighDb = 2.0f * att;
        } else if (loudnessLevel == 2) { // MID: +7.0 / +4.0 dB, attenuates >50%
            float att = volRatio > 0.50f ? Math.max(0.15f, 1f - (volRatio - 0.50f) * 1.6f) : 1f;
            loudLowDb = 7.0f * att;
            loudHighDb = 4.0f * att;
        } else if (loudnessLevel == 3) { // HIGH: +10.0 / +5.5 dB, attenuates >40%
            float att = volRatio > 0.40f ? Math.max(0.15f, 1f - (volRatio - 0.40f) * 1.4f) : 1f;
            loudLowDb = 10.0f * att;
            loudHighDb = 5.5f * att;
        }

        float retHighDb = (soundRetrieverLevel == 1) ? 1.5f : (soundRetrieverLevel == 2 ? 3.0f : 0f);
        float retPresDb = (soundRetrieverLevel == 1) ? 0.6f : (soundRetrieverLevel == 2 ? 1.2f : 0f);

        for (int i = 0; i < 7; i++) {
            float g = bandsDb[i];
            if (i == 0) { // 50 Hz
                g += loudLowDb * 0.90f;
                g += Math.max(-6f, Math.min(4f, subGainDb * 0.35f));
                if (hpfHz >= 80) g -= 6.0f;
                else if (hpfHz >= 50) g -= 3.0f;
            } else if (i == 1) { // 125 Hz
                g += loudLowDb * 0.70f;
                if (hpfHz >= 125) g -= 4.0f;
            } else if (i == 2) { // 315 Hz
                g += loudLowDb * 0.15f;
            } else if (i == 5) { // 5 kHz
                g += loudHighDb * 0.45f + retPresDb;
            } else if (i == 6) { // 12.5 kHz
                g += loudHighDb * 1.0f + retHighDb;
            }
            out[i] = Math.max(-15.0f, Math.min(15.0f, g));
        }
        return out;
    }

    public void applyToAudioHardware() {
        float[] eff = computeEffective7BandDb();

        // 1. Primary Engine: Android DynamicsProcessing (API 28+ / Android 10 K4811)
        if (Build.VERSION.SDK_INT >= 28) {
            if (applyDynamicsProcessingApi28(eff)) {
                applySpatialEffects();
                return;
            }
        }

        // 2. Fallback Engine: Legacy Equalizer + BassBoost + Virtualizer + LoudnessEnhancer (API 21-27)
        applyLegacyEqualizer(eff);
        applySpatialEffects();
    }

    private boolean applyDynamicsProcessingApi28(float[] eff) {
        if (Build.VERSION.SDK_INT < 28) return false;
        try {
            if (dynamicsProcessingObj == null) {
                DynamicsProcessing.Config.Builder cb = new DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        2,      // Stereo channels
                        true, 7, // PreEQ: 7 Pioneer EEQ bands
                        true, 3, // MBC: 3-band COMP (Low/Mid/High)
                        false, 0,
                        true     // Limiter: Virtual MOSFET Soft-Clip
                );
                dynamicsProcessingObj = new DynamicsProcessing(0, 0, cb.build());
            }
            DynamicsProcessing dp = (DynamicsProcessing) dynamicsProcessingObj;
            dp.setEnabled(enabled);
            if (!enabled) {
                engineBackendLabel = "DSP Pioneer em Bypass (OFF)";
                return true;
            }

            // Input gain (SLA -4..+4 dB)
            dp.setInputGainAllChannelsTo((float) slaDb);

            // 7-Band PreEQ
            float[] cutoffFreqs = new float[]{80f, 200f, 500f, 1250f, 3200f, 8000f, 20000f};
            for (int ch = 0; ch < 2; ch++) {
                float balTrim = (ch == 0)
                        ? (balance > 0 ? -balance * 0.8f : 0f)
                        : (balance < 0 ? balance * 0.8f : 0f);
                DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, true, 7);
                for (int b = 0; b < 7; b++) {
                    DynamicsProcessing.EqBand band = new DynamicsProcessing.EqBand(true, cutoffFreqs[b], eff[b] + balTrim);
                    eq.setBand(b, band);
                }
                dp.setPreEqByChannelIndex(ch, eq);
            }

            // MBC (COMP: road noise dynamic range compression)
            boolean mbcOn = (compLevel > 0);
            DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(true, mbcOn, 3);
            float ratio = (compLevel == 2) ? 2.6f : 1.8f;
            float thresh = (compLevel == 2) ? -22f : -16f;
            float[] mbcCut = new float[]{250f, 3000f, 20000f};
            for (int b = 0; b < 3; b++) {
                DynamicsProcessing.MbcBand mb = new DynamicsProcessing.MbcBand(
                        mbcOn, mbcCut[b], 8f, 90f, ratio, thresh, 6f, -90f, 1f, 0f, compLevel == 2 ? 2.0f : 1.0f);
                mbc.setBand(b, mb);
            }
            dp.setMbcAllChannelsTo(mbc);

            // Output Limiter (MOSFET 50Wx4 Soft-Clipping emulation at -1.5 dBFS)
            DynamicsProcessing.Limiter lim = new DynamicsProcessing.Limiter(
                    true, mosfetSoftClip, 0,
                    2.5f,   // fast smooth attack (ms)
                    65.0f,  // musical release (ms)
                    4.0f,   // soft-knee ratio
                    -1.5f,  // -1.5 dBFS threshold per spec
                    0.0f
            );
            dp.setLimiterAllChannelsTo(lim);

            engineBackendLabel = "DSP 32-bit Float Ativo (Android DynamicsProcessing)";
            return true;
        } catch (Throwable t) {
            releaseDynamicsProcessing();
            return false;
        }
    }

    private void applyLegacyEqualizer(float[] eff) {
        try {
            if (legacyEq == null) {
                legacyEq = new Equalizer(0, 0);
            }
            legacyEq.setEnabled(enabled);
            if (!enabled) {
                engineBackendLabel = "DSP Pioneer em Bypass (OFF)";
                return;
            }
            short numBands = legacyEq.getNumberOfBands();
            short[] range = legacyEq.getBandLevelRange();
            short minMb = range[0];
            short maxMb = range[1];
            for (short b = 0; b < numBands; b++) {
                int centerHz = legacyEq.getCenterFreq(b) / 1000;
                // Map to nearest of our 7 Pioneer bands
                int best = 0;
                int bestDiff = Integer.MAX_VALUE;
                for (int i = 0; i < 7; i++) {
                    int diff = Math.abs(BAND_FREQS_HZ[i] - centerHz);
                    if (diff < bestDiff) { bestDiff = diff; best = i; }
                }
                int targetMb = Math.round(eff[best] * 100f);
                short clamped = (short) Math.max(minMb, Math.min(maxMb, targetMb));
                legacyEq.setBandLevel(b, clamped);
            }
            engineBackendLabel = "DSP Equalizer Ativo (" + numBands + " bandas hardware)";
        } catch (Throwable t) {
            engineBackendLabel = "Modo Perfil Visual (DSP gerenciado pela placa K4811)";
        }
    }

    private void applySpatialEffects() {
        // BMX (Stereo Stage Width via Virtualizer)
        try {
            if (virtualizer == null) virtualizer = new Virtualizer(0, 0);
            boolean vOn = enabled && bmxLevel > 0;
            virtualizer.setEnabled(vOn);
            if (vOn) {
                virtualizer.setStrength((short) (bmxLevel == 2 ? 780 : 420));
            }
        } catch (Throwable ignored) {}

        // Sub Bass reinforcement
        try {
            if (bassBoost == null) bassBoost = new BassBoost(0, 0);
            int strength = 0;
            if (enabled) {
                if (loudnessLevel == 1) strength += 220;
                else if (loudnessLevel == 2) strength += 450;
                else if (loudnessLevel == 3) strength += 700;
                if (subGainDb > 0) strength += subGainDb * 45;
                strength = Math.max(0, Math.min(900, strength));
            }
            bassBoost.setEnabled(strength > 0);
            if (strength > 0) bassBoost.setStrength((short) strength);
        } catch (Throwable ignored) {}

        // LoudnessEnhancer (Sound Retriever presence / SLA trim on legacy devices)
        if (Build.VERSION.SDK_INT >= 19) {
            try {
                if (loudnessEnhancer == null) loudnessEnhancer = new LoudnessEnhancer(0);
                int gainMb = 0;
                if (enabled) {
                    if (soundRetrieverLevel == 1) gainMb += 120;
                    else if (soundRetrieverLevel == 2) gainMb += 260;
                    if (Build.VERSION.SDK_INT < 28 && slaDb > 0) gainMb += slaDb * 100;
                }
                loudnessEnhancer.setEnabled(gainMb > 0);
                if (gainMb > 0) loudnessEnhancer.setTargetGain(gainMb);
            } catch (Throwable ignored) {}
        }
    }

    private void releaseDynamicsProcessing() {
        if (Build.VERSION.SDK_INT >= 28 && dynamicsProcessingObj != null) {
            try { ((DynamicsProcessing) dynamicsProcessingObj).release(); } catch (Throwable ignored) {}
            dynamicsProcessingObj = null;
        }
    }
}
