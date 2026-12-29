package com.regiscar.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.HashMap;
import java.util.Locale;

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
    private final AudioManager audioManager;
    private TextToSpeech tts;
    private volatile boolean ready = false;
    private String pendingSpeech = null;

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
        this.audioManager = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        initTts();
    }

    private void initTts() {
        try {
            tts = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
                @Override
                public void onInit(int status) {
                    if (status == TextToSpeech.SUCCESS && tts != null) {
                        int res = tts.setLanguage(new Locale("pt", "BR"));
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts.setLanguage(new Locale("pt"));
                        }
                        tts.setSpeechRate(1.02f);
                        tts.setPitch(1.0f);
                        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override public void onStart(String utteranceId) {}
                            @Override public void onDone(String utteranceId) { abandonDuckFocus(); }
                            @Override public void onError(String utteranceId) { abandonDuckFocus(); }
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

    public void speakNow(String text, boolean flush) {
        if (text == null || text.trim().isEmpty()) return;
        if (tts == null) initTts();
        if (!ready) {
            pendingSpeech = text;
            return;
        }
        try {
            requestDuckFocus();
            int mode = flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
            String uid = "rc_" + System.currentTimeMillis();
            if (Build.VERSION.SDK_INT >= 21) {
                Bundle params = new Bundle();
                params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC);
                tts.speak(text, mode, params, uid);
            } else {
                HashMap<String, String> map = new HashMap<String, String>();
                map.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uid);
                tts.speak(text, mode, map);
            }
        } catch (Exception ignored) {
            abandonDuckFocus();
        }
    }

    public void openAndroidTtsSettings(Context activityCtx) {
        try {
            Intent i = new Intent("com.android.settings.TTS_SETTINGS");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activityCtx.startActivity(i);
        } catch (Exception ignored) {}
    }

    private void requestDuckFocus() {
        try {
            if (audioManager != null) {
                audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            }
        } catch (Exception ignored) {}
    }

    private void abandonDuckFocus() {
        try {
            if (audioManager != null) {
                audioManager.abandonAudioFocus(null);
            }
        } catch (Exception ignored) {}
    }
}
