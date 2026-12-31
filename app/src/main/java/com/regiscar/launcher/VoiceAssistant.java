package com.regiscar.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.File;
import java.io.FileInputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Automotive Voice Assistant with 100% NON-INTRUSIVE PCM MIXING:
 * NEVER calls tts.speak() directly because Google TTS on Android 10 / K4811 requests
 * AUDIOFOCUS_GAIN_TRANSIENT internally inside com.google.android.tts, which pauses or ducks
 * Spotify, Netflix, YouTube, YouTube Music, MP3 & FM Radio!
 *
 * Instead, synthesizes speech offline to a temporary WAV via tts.synthesizeToFile() and plays
 * the raw PCM samples directly through AudioTrack(USAGE_MEDIA / CONTENT_TYPE_MUSIC) with ZERO
 * AudioFocus calls — guaranteeing media playback NEVER pauses or lowers volume!
 */
public class VoiceAssistant {
    private static final String PREFS = "regiscar_voice_prefs";
    private static final String KEY_ENABLED = "voice_enabled";
    private static final String KEY_WELCOME = "voice_welcome";
    private static final String KEY_SPEED = "voice_speed_enabled";
    private static final String KEY_SPEED_LIMIT = "voice_speed_limit";
    private static final String KEY_OBD = "voice_obd_enabled";
    private static final String KEY_MAINT = "voice_maint_enabled";
    private static final String KEY_FATIGUE_MIN = "voice_fatigue_min";

    private static VoiceAssistant instance;

    private final Context ctx;
    private final SharedPreferences prefs;
    private final ExecutorService playbackExec = Executors.newSingleThreadExecutor();
    private final ConcurrentHashMap<String, File> pendingWavFiles = new ConcurrentHashMap<String, File>();
    private TextToSpeech tts;
    private volatile boolean ready = false;
    private String pendingSpeech = null;
    private volatile AudioTrack activeTrack = null;

    // Anti-spam cooldown timestamps
    private boolean welcomeSpokenThisSession = false;
    private long lastSpeedAlertMs = 0L;
    private boolean speedWasOverLimit = false;
    private long lastHotEngineAlertMs = 0L;
    private long lastLowBatteryAlertMs = 0L;
    private boolean dtcAlertSpokenThisSession = false;
    private long lastFatigueAlertMs = 0L;

    public static synchronized VoiceAssistant getInstance(Context ctx) {
        if (instance == null) {
            instance = new VoiceAssistant(ctx.getApplicationContext());
        }
        return instance;
    }

    private VoiceAssistant(Context ctx) {
        this.ctx = ctx;
        this.prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        initTts();
    }

    private void initTts() {
        try {
            tts = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
                @Override
                public void onInit(int status) {
                    if (status == TextToSpeech.SUCCESS && tts != null) {
                        Locale loc = I18n.getLocale(ctx);
                        int res = tts.setLanguage(loc);
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts.setLanguage(new Locale("pt", "BR"));
                        }
                        tts.setSpeechRate(1.02f);
                        tts.setPitch(1.0f);
                        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override public void onStart(String utteranceId) {}
                            @Override public void onDone(String utteranceId) {
                                final File wav = pendingWavFiles.remove(utteranceId);
                                if (wav != null && wav.exists() && wav.length() > 44) {
                                    playbackExec.execute(new Runnable() {
                                        @Override public void run() {
                                            playWavPureMediaMix(wav);
                                        }
                                    });
                                } else if (wav != null) {
                                    try { wav.delete(); } catch (Exception ignored) {}
                                }
                            }
                            @Override public void onError(String utteranceId) {
                                File wav = pendingWavFiles.remove(utteranceId);
                                if (wav != null) {
                                    try { wav.delete(); } catch (Exception ignored) {}
                                }
                            }
                        });
                        ready = true;
                        if (pendingSpeech != null) {
                            String s = pendingSpeech;
                            pendingSpeech = null;
                            speakNow(s, false);
                        }
                    }
                }
            });
        } catch (Exception ignored) {
            ready = false;
        }
    }

    // --- PREFERENCES ---
    public boolean isEnabled() { return prefs.getBoolean(KEY_ENABLED, true); }
    public void setEnabled(boolean v) { prefs.edit().putBoolean(KEY_ENABLED, v).apply(); }

    public boolean isWelcomeEnabled() { return prefs.getBoolean(KEY_WELCOME, true); }
    public void setWelcomeEnabled(boolean v) { prefs.edit().putBoolean(KEY_WELCOME, v).apply(); }

    public boolean isSpeedAlertEnabled() { return prefs.getBoolean(KEY_SPEED, true); }
    public void setSpeedAlertEnabled(boolean v) { prefs.edit().putBoolean(KEY_SPEED, v).apply(); }

    public int getSpeedLimitKmh() { return prefs.getInt(KEY_SPEED_LIMIT, 110); }
    public void setSpeedLimitKmh(int kmh) {
        int clamped = Math.max(30, Math.min(200, kmh));
        prefs.edit().putInt(KEY_SPEED_LIMIT, clamped).apply();
    }

    public boolean isObdAlertEnabled() { return prefs.getBoolean(KEY_OBD, true); }
    public void setObdAlertEnabled(boolean v) { prefs.edit().putBoolean(KEY_OBD, v).apply(); }

    public boolean isMaintenanceAlertEnabled() { return prefs.getBoolean(KEY_MAINT, true); }
    public void setMaintenanceAlertEnabled(boolean v) { prefs.edit().putBoolean(KEY_MAINT, v).apply(); }

    /** Continuous driving fatigue break reminder in minutes (0 = OFF, default 120 = 2 hours). */
    public int getFatigueReminderMinutes() { return prefs.getInt(KEY_FATIGUE_MIN, 120); }
    public void setFatigueReminderMinutes(int mins) { prefs.edit().putInt(KEY_FATIGUE_MIN, Math.max(0, mins)).apply(); }

    public void checkDrivingFatigue(long continuousDriveSec) {
        if (!isEnabled()) return;
        int limitMin = getFatigueReminderMinutes();
        if (limitMin <= 0) return;
        if (continuousDriveSec >= limitMin * 60L) {
            long now = System.currentTimeMillis();
            if (now - lastFatigueAlertMs >= 30 * 60 * 1000L) {
                lastFatigueAlertMs = now;
                String dur = (limitMin % 60 == 0)
                        ? ((limitMin / 60) + (limitMin == 60 ? " hora" : " horas"))
                        : (limitMin + " minutos");
                speakNow("Atenção motorista! Você já está dirigindo há " + dur
                        + " seguidas. Faça uma breve pausa para descansar.", false);
            }
        }
    }

    // --- SMART AUTOMOTIVE SPEECH EVENTS ---
    public void speakWelcomeOnStartup(String vehicleModel, int overdueMaintCount, int dueSoonMaintCount) {
        if (!isEnabled() || welcomeSpokenThisSession) return;
        welcomeSpokenThisSession = true;

        StringBuilder sb = new StringBuilder();
        if (isWelcomeEnabled()) {
            String car = (vehicleModel != null && !vehicleModel.trim().isEmpty()) ? vehicleModel.trim() : "seu carro";
            sb.append("Bem-vindo ao ").append(car).append(". Tenha uma ótima viagem. ");
        }
        if (isMaintenanceAlertEnabled()) {
            if (overdueMaintCount > 0) {
                sb.append("Atenção: há ").append(overdueMaintCount)
                        .append(overdueMaintCount == 1 ? " revisão vencida" : " revisões vencidas")
                        .append(" no computador de bordo.");
            } else if (dueSoonMaintCount > 0) {
                sb.append("Lembrete: há ").append(dueSoonMaintCount)
                        .append(dueSoonMaintCount == 1 ? " revisão próxima do vencimento." : " revisões próximas do vencimento.");
            }
        }
        String text = sb.toString().trim();
        if (!text.isEmpty()) {
            speakNow(text, false);
        }
    }

    public void checkSpeedLimit(int currentKmh) {
        if (!isEnabled() || !isSpeedAlertEnabled()) return;
        int limit = getSpeedLimitKmh();
        if (currentKmh <= limit - 10) {
            speedWasOverLimit = false;
            return;
        }
        if (currentKmh > limit) {
            long now = System.currentTimeMillis();
            if (!speedWasOverLimit || (now - lastSpeedAlertMs) >= 45000L) {
                speedWasOverLimit = true;
                lastSpeedAlertMs = now;
                speakNow("Atenção! Velocidade acima de " + limit + " quilômetros por hora.", true);
            }
        }
    }

    public void checkObdAlerts(Obd2Manager.ObdData d) {
        if (!isEnabled() || !isObdAlertEnabled() || d == null || !d.connected) return;
        long now = System.currentTimeMillis();

        if (d.coolantTempC >= 102 && (now - lastHotEngineAlertMs) >= 60000L) {
            lastHotEngineAlertMs = now;
            speakNow("Alerta crítico! Temperatura do motor elevada: " + d.coolantTempC + " graus.", true);
            return;
        }
        if (d.batteryVolts > 0 && d.batteryVolts < 11.8 && (now - lastLowBatteryAlertMs) >= 90000L) {
            lastLowBatteryAlertMs = now;
            String vSpoken = String.format(new Locale("pt", "BR"), "%.1f", d.batteryVolts).replace('.', ',');
            speakNow("Atenção! Tensão da bateria baixa: " + vSpoken + " volts.", false);
            return;
        }
        if (!d.demoMode && d.dtcCodes != null && !d.dtcCodes.isEmpty() && !dtcAlertSpokenThisSession) {
            dtcAlertSpokenThisSession = true;
            speakNow("Atenção! Código de falha detectado na injeção eletrônica.", false);
        }
    }

    public void speakTest(String vehicleModel) {
        String car = (vehicleModel != null && !vehicleModel.trim().isEmpty()) ? vehicleModel.trim() : "seu carro";
        String msg = "Assistente de voz RegisCar ativado! Bem-vindo ao " + car
                + ". Limite de velocidade configurado para " + getSpeedLimitKmh() + " quilômetros por hora.";
        speakNow(msg, true);
    }

    /**
     * Synthesizes speech to an offscreen WAV file and mixes PCM directly via AudioTrack(USAGE_MEDIA).
     * NEVER calls tts.speak() and NEVER requests AudioFocus — Spotify, Netflix, YouTube, MP3 & Radio
     * continue playing completely uninterrupted!
     */
    public void speakNow(String text, boolean flush) {
        if (text == null || text.trim().isEmpty()) return;
        if (tts == null) initTts();
        if (!ready) {
            pendingSpeech = text;
            return;
        }
        try {
            if (flush) {
                AudioTrack prev = activeTrack;
                if (prev != null) {
                    try { prev.stop(); } catch (Throwable ignored) {}
                }
            }
            String uid = "rc_wav_" + System.currentTimeMillis();
            File outFile = new File(ctx.getCacheDir(), uid + ".wav");
            pendingWavFiles.put(uid, outFile);
            int r;
            if (Build.VERSION.SDK_INT >= 21) {
                Bundle params = new Bundle();
                r = tts.synthesizeToFile(text, params, outFile, uid);
            } else {
                HashMap<String, String> map = new HashMap<String, String>();
                map.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uid);
                r = tts.synthesizeToFile(text, map, outFile.getAbsolutePath());
            }
            if (r != TextToSpeech.SUCCESS) {
                pendingWavFiles.remove(uid);
                try { outFile.delete(); } catch (Exception ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    private void playWavPureMediaMix(File wavFile) {
        AudioTrack track = null;
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(wavFile);
            byte[] hdr = new byte[44];
            if (fis.read(hdr) < 44) return;
            // Parse standard RIFF/WAVE header (channels, sampleRate, bitsPerSample, locate "data" chunk)
            int channels = ((hdr[23] & 0xFF) << 8) | (hdr[22] & 0xFF);
            int sampleRate = ((hdr[27] & 0xFF) << 24) | ((hdr[26] & 0xFF) << 16)
                    | ((hdr[25] & 0xFF) << 8) | (hdr[24] & 0xFF);
            int bitsPerSample = ((hdr[35] & 0xFF) << 8) | (hdr[34] & 0xFF);
            if (sampleRate < 8000 || sampleRate > 48000) sampleRate = 22050;
            if (channels != 1 && channels != 2) channels = 1;
            int encoding = (bitsPerSample == 8) ? AudioFormat.ENCODING_PCM_8BIT : AudioFormat.ENCODING_PCM_16BIT;
            int chMask = (channels == 2) ? AudioFormat.CHANNEL_OUT_STEREO : AudioFormat.CHANNEL_OUT_MONO;

            // Read entire remaining file and locate "data" chunk safely if extra WAV metadata chunks exist
            byte[] full = new byte[(int) Math.min(wavFile.length(), 4 * 1024 * 1024)];
            fis.close();
            fis = new FileInputStream(wavFile);
            int totalRead = 0;
            while (totalRead < full.length) {
                int n = fis.read(full, totalRead, full.length - totalRead);
                if (n <= 0) break;
                totalRead += n;
            }
            int dataOffset = 44;
            int dataLen = Math.max(0, totalRead - 44);
            for (int i = 12; i < totalRead - 8; i++) {
                if (full[i] == 'd' && full[i + 1] == 'a' && full[i + 2] == 't' && full[i + 3] == 'a') {
                    int chunkSz = ((full[i + 7] & 0xFF) << 24) | ((full[i + 6] & 0xFF) << 16)
                            | ((full[i + 5] & 0xFF) << 8) | (full[i + 4] & 0xFF);
                    dataOffset = i + 8;
                    dataLen = Math.min(chunkSz, totalRead - dataOffset);
                    break;
                }
            }
            if (dataLen <= 0) return;

            int minBuf = AudioTrack.getMinBufferSize(sampleRate, chMask, encoding);
            int bufSize = Math.max(minBuf * 2, 8192);
            if (Build.VERSION.SDK_INT >= 21) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build();
                AudioFormat fmt = new AudioFormat.Builder()
                        .setEncoding(encoding)
                        .setSampleRate(sampleRate)
                        .setChannelMask(chMask)
                        .build();
                track = new AudioTrack(attrs, fmt, bufSize, AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);
            } else {
                track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate, chMask, encoding, bufSize, AudioTrack.MODE_STREAM);
            }
            if (track.getState() != AudioTrack.STATE_INITIALIZED) return;
            activeTrack = track;
            track.play();
            int pos = dataOffset;
            int end = dataOffset + dataLen;
            while (pos < end && track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                int chunk = Math.min(4096, end - pos);
                int w = track.write(full, pos, chunk);
                if (w <= 0) break;
                pos += w;
            }
        } catch (Throwable ignored) {
        } finally {
            if (activeTrack == track) activeTrack = null;
            try { if (fis != null) fis.close(); } catch (Exception ignored) {}
            try {
                if (track != null) {
                    if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.stop();
                    track.release();
                }
            } catch (Throwable ignored) {}
            try { wavFile.delete(); } catch (Exception ignored) {}
        }
    }

    public void refreshLanguage() {
        try {
            if (tts != null && ready) {
                Locale loc = I18n.getLocale(ctx);
                int res = tts.setLanguage(loc);
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(new Locale("pt", "BR"));
                }
            }
        } catch (Exception ignored) {}
    }

    public void openAndroidTtsSettings(Context activityCtx) {
        try {
            Intent i = new Intent("com.android.settings.TTS_SETTINGS");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activityCtx.startActivity(i);
        } catch (Exception ignored) {}
    }
}
