package com.regiscar.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Hands-Free Automotive Voice Command Controller for REGISCAR Launcher (v4.9.0).
 *
 * Designed for cars without a steering-wheel voice button (e.g. Honda Fit 2007):
 *  1. Immediately interrupts/mutes ALL head-unit audio (FM Radio, Spotify, YouTube Music, YouTube, MP3)
 *     while listening so the microphone captures the driver's voice cleanly.
 *  2. Parses natural Portuguese automotive commands:
 *       - Radio ("tocar rádio Jovem Pan", "ouvir rádio 99.5")
 *       - YouTube Music / Spotify / YouTube / MP3 Player ("tocar sertanejo no YouTube Music", "tocar Spotify")
 *       - Phone calls ("ligar para Maria", "ligar para 153")
 *       - GPS Navigation ("navegar para Goiânia Shopping", "ir para Aeroporto", "Waze para ...", "Maps para ...")
 *       - Head-unit controls ("abrir câmera 360", "configurações", "cockpit", "apagar tela", "limpar memória")
 *  3. Confirms aloud via TTS what was understood ("Entendi: ... Está correto? Diga sim ou não.")
 *     and automatically opens the mic for hands-free YES/NO confirmation (with Drive-Safe buttons too).
 *  4. Restores head-unit audio cleanly when finished or cancelled.
 */
public class VoiceCommandController {
    public static final int REQ_MIC_VOICE_CMD = 612;

    public interface ActionHost {
        void onVoiceOpenRadio(String query);
        void onVoiceOpenCamera360();
        void onVoiceOpenConfig();
        void onVoiceOpenCockpit();
        void onVoiceScreenOff();
        void onVoiceClearRam();
        void onVoicePauseInternalMedia();
    }

    private static final int CMD_RADIO = 1;
    private static final int CMD_YT_MUSIC = 2;
    private static final int CMD_SPOTIFY = 3;
    private static final int CMD_YOUTUBE = 4;
    private static final int CMD_MP3 = 5;
    private static final int CMD_CALL = 6;
    private static final int CMD_NAV_WAZE = 7;
    private static final int CMD_NAV_MAPS = 8;
    private static final int CMD_CAM360 = 9;
    private static final int CMD_CONFIG = 10;
    private static final int CMD_COCKPIT = 11;
    private static final int CMD_SCREEN_OFF = 12;
    private static final int CMD_CLEAR_RAM = 13;

    private static class ParsedCommand {
        final int type;
        final String target;
        final String displayTitle;
        final String spokenConfirm;
        final boolean switchesAudioSource;

        ParsedCommand(int type, String target, String displayTitle, String spokenConfirm, boolean switchesAudioSource) {
            this.type = type;
            this.target = target == null ? "" : target.trim();
            this.displayTitle = displayTitle;
            this.spokenConfirm = spokenConfirm;
            this.switchesAudioSource = switchesAudioSource;
        }
    }

    private final Activity activity;
    private final ActionHost host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AudioManager audioManager;

    private SpeechRecognizer recognizer;
    private AlertDialog activeDialog;
    private TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private boolean audioSuspended = false;
    private boolean streamMuted = false;

    public VoiceCommandController(Activity activity, ActionHost host) {
        this.activity = activity;
        this.host = host;
        this.audioManager = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
        initTts();
    }

    private void initTts() {
        try {
            tts = new TextToSpeech(activity.getApplicationContext(), new TextToSpeech.OnInitListener() {
                @Override public void onInit(int status) {
                    if (status == TextToSpeech.SUCCESS && tts != null) {
                        try {
                            tts.setLanguage(new Locale("pt", "BR"));
                            tts.setSpeechRate(1.03f);
                            ttsReady = true;
                        } catch (Throwable ignored) {}
                    }
                }
            });
        } catch (Throwable ignored) {}
    }

    public void release() {
        cleanupSession(true, false);
        try {
            if (tts != null) {
                tts.stop();
                tts.shutdown();
                tts = null;
            }
        } catch (Throwable ignored) {}
    }

    public void startVoiceCommand() {
        if (Build.VERSION.SDK_INT >= 23
                && activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC_VOICE_CMD);
            return;
        }

        ComponentName svc = findInstalledRecognitionService();
        if (svc == null && !SpeechRecognizer.isRecognitionAvailable(activity)) {
            showInstallVoiceEngineDialog();
            return;
        }

        openCommandListeningDialog(svc);
    }

    public void onPermissionResult(int requestCode, int[] grantResults) {
        if (requestCode == REQ_MIC_VOICE_CMD) {
            if (grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceCommand();
            } else {
                Toast.makeText(activity, "Permita o acesso ao Microfone para usar o Comando de Voz!", Toast.LENGTH_LONG).show();
            }
        }
    }

    // =========================================================================
    // AUDIO SUSPENSION (INTERRUPTS RADIO FM, SPOTIFY, YT MUSIC, YOUTUBE, MP3!)
    // =========================================================================
    private void suspendAllHeadUnitAudio(boolean muteStreamNow) {
        try {
            if (!audioSuspended) {
                if (host != null) host.onVoicePauseInternalMedia();
                if (audioManager != null) {
                    audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC,
                            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE);
                    try {
                        audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
                        audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE));
                    } catch (Throwable ignored) {}
                }
                // Pause RegisCar Player & mute K4811 / RegisCar Radio FM/Web
                try {
                    Intent nwdMute = new Intent("com.nwd.action.ACTION_SET_MUTE");
                    nwdMute.putExtra("extra_mute", true);
                    activity.sendBroadcast(nwdMute);
                } catch (Throwable ignored) {}
                try {
                    Intent radMute = new Intent("com.regiscar.radio.ACTION_SET_MUTE");
                    radMute.putExtra("extra_mute", true);
                    activity.sendBroadcast(radMute);
                } catch (Throwable ignored) {}
                audioSuspended = true;
            }

            if (audioManager != null) {
                if (muteStreamNow && !streamMuted) {
                    if (Build.VERSION.SDK_INT >= 23) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0);
                    } else {
                        audioManager.setStreamMute(AudioManager.STREAM_MUSIC, true);
                    }
                    streamMuted = true;
                } else if (!muteStreamNow && streamMuted) {
                    if (Build.VERSION.SDK_INT >= 23) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
                    } else {
                        audioManager.setStreamMute(AudioManager.STREAM_MUSIC, false);
                    }
                    streamMuted = false;
                }
            }
        } catch (Throwable ignored) {}
    }

    private void restoreHeadUnitAudio(boolean keepRadioMuted) {
        try {
            if (audioManager != null && streamMuted) {
                if (Build.VERSION.SDK_INT >= 23) {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
                } else {
                    audioManager.setStreamMute(AudioManager.STREAM_MUSIC, false);
                }
                streamMuted = false;
            }
            if (audioSuspended) {
                if (audioManager != null) {
                    audioManager.abandonAudioFocus(null);
                }
                if (!keepRadioMuted) {
                    try {
                        Intent nwdUnmute = new Intent("com.nwd.action.ACTION_SET_MUTE");
                        nwdUnmute.putExtra("extra_mute", false);
                        activity.sendBroadcast(nwdUnmute);
                    } catch (Throwable ignored) {}
                    try {
                        Intent radUnmute = new Intent("com.regiscar.radio.ACTION_SET_MUTE");
                        radUnmute.putExtra("extra_mute", false);
                        activity.sendBroadcast(radUnmute);
                    } catch (Throwable ignored) {}
                }
                audioSuspended = false;
            }
        } catch (Throwable ignored) {}
    }

    private void cleanupSession(boolean restoreAudio, boolean keepRadioMuted) {
        try {
            if (recognizer != null) {
                recognizer.cancel();
                recognizer.destroy();
                recognizer = null;
            }
        } catch (Throwable ignored) {}
        try {
            if (activeDialog != null && activeDialog.isShowing()) {
                activeDialog.dismiss();
            }
            activeDialog = null;
        } catch (Throwable ignored) {}
        if (restoreAudio) {
            restoreHeadUnitAudio(keepRadioMuted);
        }
    }

    // =========================================================================
    // STEP 1: LISTEN TO DRIVER'S VOICE COMMAND
    // =========================================================================
    private void openCommandListeningDialog(final ComponentName svcComp) {
        cleanupSession(false, false);
        suspendAllHeadUnitAudio(true);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(22), dp(18), dp(22), dp(18));
        box.setBackgroundColor(Color.parseColor("#131A24"));

        TextView tvMic = new TextView(activity);
        tvMic.setText("🎤");
        tvMic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 42);
        tvMic.setGravity(Gravity.CENTER);
        box.addView(tvMic);

        final TextView tvStatus = new TextView(activity);
        tvStatus.setText("Áudio pausado • Pode falar seu comando!");
        tvStatus.setTextColor(Color.parseColor("#2EE59D"));
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tvStatus.setTypeface(Typeface.DEFAULT_BOLD);
        tvStatus.setGravity(Gravity.CENTER);
        tvStatus.setPadding(0, dp(6), 0, dp(6));
        box.addView(tvStatus);

        final TextView tvPartial = new TextView(activity);
        tvPartial.setText("Exemplos:\n• \"Tocar rádio Jovem Pan\" ou \"Rádio 99.5\"\n• \"Tocar YouTube Music\" ou \"Tocar Spotify\"\n• \"Ligar para Maria\" ou \"Ligar para 153\"\n• \"Navegar para Goiânia Shopping\"");
        tvPartial.setTextColor(Color.parseColor("#93A4BE"));
        tvPartial.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvPartial.setGravity(Gravity.CENTER);
        tvPartial.setPadding(0, dp(4), 0, dp(12));
        box.addView(tvPartial);

        final ProgressBar pbRms = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        pbRms.setMax(100);
        pbRms.setProgress(12);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14));
        rlp.bottomMargin = dp(16);
        pbRms.setLayoutParams(rlp);
        box.addView(pbRms);

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        final TextView btnRetry = makePill("↻ Falar Novamente", "#12263A", "#00D4FF", "#00D4FF");
        LinearLayout.LayoutParams rtp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rtp.rightMargin = dp(8);
        btnRetry.setLayoutParams(rtp);
        btnRetry.setVisibility(View.GONE);
        btnRow.addView(btnRetry);

        TextView btnCancel = makePill("✕ Cancelar", "#1B2635", "#F2F7FF", "#2A3A4F");
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cleanupSession(true, false); }
        });
        btnRow.addView(btnCancel);
        box.addView(btnRow);

        activeDialog = new AlertDialog.Builder(activity)
                .setView(box)
                .setCancelable(true)
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface d) { cleanupSession(true, false); }
                })
                .create();
        activeDialog.show();

        try {
            recognizer = (svcComp != null)
                    ? SpeechRecognizer.createSpeechRecognizer(activity, svcComp)
                    : SpeechRecognizer.createSpeechRecognizer(activity);
        } catch (Throwable t) {
            try {
                recognizer = SpeechRecognizer.createSpeechRecognizer(activity);
            } catch (Throwable t2) {
                cleanupSession(true, false);
                showInstallVoiceEngineDialog();
                return;
            }
        }

        final Intent recIntent = buildPtBrRecIntent(3);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {
                tvStatus.setText("🎤 Ouvindo... Pode falar agora!");
                tvStatus.setTextColor(Color.parseColor("#2EE59D"));
            }
            @Override public void onBeginningOfSpeech() {
                tvStatus.setText("🎤 Captando seu comando...");
            }
            @Override public void onRmsChanged(float rmsdB) {
                pbRms.setProgress(Math.max(5, Math.min(100, Math.round((rmsdB + 2f) * 8.5f))));
            }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {
                tvStatus.setText("⏳ Interpretando comando...");
                tvStatus.setTextColor(Color.parseColor("#FFB74D"));
            }
            @Override public void onError(int error) {
                tvStatus.setText("⚠ " + friendlyError(error));
                tvStatus.setTextColor(Color.parseColor("#FFB74D"));
                pbRms.setProgress(0);
                btnRetry.setVisibility(View.VISIBLE);
            }
            @Override public void onPartialResults(Bundle partialResults) {
                ArrayList<String> parts = partialResults != null
                        ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                if (parts != null && !parts.isEmpty() && !TextUtils.isEmpty(parts.get(0))) {
                    tvPartial.setText("\"" + parts.get(0) + "\"");
                    tvPartial.setTextColor(Color.parseColor("#F2F7FF"));
                    tvPartial.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                }
            }
            @Override public void onResults(Bundle results) {
                ArrayList<String> matches = results != null
                        ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                cleanupSession(false, false);
                if (matches != null && !matches.isEmpty() && !TextUtils.isEmpty(matches.get(0))) {
                    String spoken = matches.get(0).trim();
                    ParsedCommand cmd = parseSpokenCommand(spoken);
                    if (cmd != null) {
                        openConfirmationDialog(spoken, cmd, svcComp);
                    } else {
                        speakTts("Não entendi o comando " + spoken + ". Tente dizer tocar rádio, ligar para ou navegar para.",
                                new Runnable() {
                                    @Override public void run() { restoreHeadUnitAudio(false); }
                                });
                        Toast.makeText(activity, "Comando não reconhecido: \"" + spoken + "\"", Toast.LENGTH_LONG).show();
                    }
                } else {
                    restoreHeadUnitAudio(false);
                }
            }
            @Override public void onEvent(int eventType, Bundle params) {}
        });

        btnRetry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                suspendAllHeadUnitAudio(true);
                btnRetry.setVisibility(View.GONE);
                tvStatus.setText("🎤 Ouvindo... Pode falar agora!");
                tvStatus.setTextColor(Color.parseColor("#2EE59D"));
                try { if (recognizer != null) recognizer.startListening(recIntent); } catch (Throwable ignored) {}
            }
        });

        // Short 220ms pause after muting audio so speakers are silent before mic opens
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                try { if (recognizer != null) recognizer.startListening(recIntent); }
                catch (Throwable e) {
                    cleanupSession(true, false);
                    showInstallVoiceEngineDialog();
                }
            }
        }, 220);
    }

    // =========================================================================
    // STEP 2: NATURAL PORTUGUESE COMMAND PARSER
    // =========================================================================
    private ParsedCommand parseSpokenCommand(String raw) {
        if (TextUtils.isEmpty(raw)) return null;
        String low = raw.toLowerCase(new Locale("pt", "BR")).trim();

        // 1. Phone call ("ligar para ...", "chamar ...", "telefonar para ...", "discar ...")
        if (low.startsWith("ligar") || low.startsWith("chamar") || low.startsWith("telefonar")
                || low.startsWith("discar") || low.contains("fazer ligação") || low.contains("fazer ligacao")) {
            String target = low
                    .replaceFirst("^(fazer\\s+liga[çc][ãa]o|ligar|chamar|telefonar|discar)\\s*(para\\s+|pra\\s+|pro\\s+|o\\s+|a\\s+)?", "")
                    .trim();
            if (!target.isEmpty()) {
                return new ParsedCommand(CMD_CALL, target,
                        "📞 Ligar para: " + capitalizeWords(target),
                        "Entendi: ligar para " + formatTargetForSpeech(target) + ". Está correto? Diga sim ou não.",
                        true);
            }
        }

        // 2. GPS Navigation ("navegar para ...", "ir para ...", "gps para ...", "waze para ...", "maps para ...", "como chegar ...")
        if (low.contains("navegar") || low.contains("waze") || low.contains("google maps") || low.contains("maps")
                || low.startsWith("ir para") || low.startsWith("ir pra") || low.startsWith("rota para")
                || low.startsWith("levar para") || low.startsWith("como chegar") || low.startsWith("gps")) {
            boolean preferMaps = low.contains("maps") && !low.contains("waze");
            String dest = low
                    .replaceAll("\\b(no|pelo|com\\s+o|abrir|usar|iniciar)\\s+(waze|google\\s+maps|maps|gps)\\b", "")
                    .replaceAll("\\b(waze|google\\s+maps|maps|gps)\\b", "")
                    .replaceFirst("^(navegar|ir|rota|levar|como\\s+chegar|endere[çc]o)\\s*(para\\s+|pra\\s+|at[ée]\\s+|em\\s+|no\\s+|na\\s+)?", "")
                    .replaceFirst("^(para\\s+|pra\\s+|at[ée]\\s+)", "")
                    .trim();
            String appLabel = preferMaps ? "Google Maps" : "Waze / GPS";
            if (!dest.isEmpty()) {
                return new ParsedCommand(preferMaps ? CMD_NAV_MAPS : CMD_NAV_WAZE, dest,
                        "🗺 Navegar (" + appLabel + "): " + capitalizeWords(dest),
                        "Entendi: navegar no " + appLabel + " para " + dest + ". Está correto? Diga sim ou não.",
                        false);
            } else {
                return new ParsedCommand(preferMaps ? CMD_NAV_MAPS : CMD_NAV_WAZE, "",
                        "🗺 Abrir " + appLabel,
                        "Entendi: abrir " + appLabel + ". Está correto? Diga sim ou não.",
                        false);
            }
        }

        // 3. YouTube Music
        if (low.contains("youtube music") || low.contains("yt music") || low.contains("music")) {
            String query = low
                    .replaceAll("\\b(tocar|ouvir|colocar|abrir|no|na|o|a)\\b", " ")
                    .replace("youtube music", "").replace("yt music", "").replace("music", "")
                    .replaceAll("\\s+", " ").trim();
            String desc = query.isEmpty() ? "Abrir YouTube Music" : ("Tocar \"" + capitalizeWords(query) + "\" no YouTube Music");
            String spk = query.isEmpty()
                    ? "Entendi: abrir YouTube Music. Está correto? Diga sim ou não."
                    : ("Entendi: tocar " + query + " no YouTube Music. Está correto? Diga sim ou não.");
            return new ParsedCommand(CMD_YT_MUSIC, query, "🎵 " + desc, spk, true);
        }

        // 4. Spotify
        if (low.contains("spotify")) {
            String query = low
                    .replaceAll("\\b(tocar|ouvir|colocar|abrir|no|na|o|a)\\b", " ")
                    .replace("spotify", "")
                    .replaceAll("\\s+", " ").trim();
            String desc = query.isEmpty() ? "Abrir Spotify" : ("Tocar \"" + capitalizeWords(query) + "\" no Spotify");
            String spk = query.isEmpty()
                    ? "Entendi: abrir Spotify. Está correto? Diga sim ou não."
                    : ("Entendi: tocar " + query + " no Spotify. Está correto? Diga sim ou não.");
            return new ParsedCommand(CMD_SPOTIFY, query, "🎧 " + desc, spk, true);
        }

        // 5. YouTube (video)
        if (low.contains("youtube")) {
            String query = low
                    .replaceAll("\\b(tocar|ouvir|ver|assistir|colocar|abrir|no|na|o|a)\\b", " ")
                    .replace("youtube", "")
                    .replaceAll("\\s+", " ").trim();
            String desc = query.isEmpty() ? "Abrir YouTube" : ("Buscar \"" + capitalizeWords(query) + "\" no YouTube");
            String spk = query.isEmpty()
                    ? "Entendi: abrir YouTube. Está correto? Diga sim ou não."
                    : ("Entendi: buscar " + query + " no YouTube. Está correto? Diga sim ou não.");
            return new ParsedCommand(CMD_YOUTUBE, query, "▶ " + desc, spk, true);
        }

        // 6. Radio ("tocar rádio Jovem Pan", "ouvir 99.5", "sintonizar ...", "fm")
        if (low.contains("rádio") || low.contains("radio") || low.contains("sintonizar")
                || low.contains(" fm") || low.endsWith("fm") || low.contains("estação") || low.contains("estacao")) {
            String station = low
                    .replaceAll("\\b(tocar|ouvir|colocar|abrir|sintonizar|na|no|a|o|r[áa]dio|esta[çc][ãa]o|emissora|fm)\\b", " ")
                    .replaceAll("\\s+", " ").trim();
            String desc = station.isEmpty() ? "Abrir RegisCar Rádio" : ("Sintonizar Rádio: " + capitalizeWords(station));
            String spk = station.isEmpty()
                    ? "Entendi: abrir o rádio. Está correto? Diga sim ou não."
                    : ("Entendi: sintonizar rádio " + station + ". Está correto? Diga sim ou não.");
            return new ParsedCommand(CMD_RADIO, station, "📻 " + desc, spk, true);
        }

        // 7. MP3 / Player
        if (low.contains("mp3") || low.contains("pendrive") || low.contains("player") || low.contains("música") || low.contains("musica")) {
            return new ParsedCommand(CMD_MP3, "",
                    "💿 Tocar Músicas (RegisCar Player MP3)",
                    "Entendi: abrir o Player de MP3. Está correto? Diga sim ou não.",
                    true);
        }

        // 8. Head-unit shortcuts
        if (low.contains("360") || low.contains("câmera") || low.contains("camera")) {
            return new ParsedCommand(CMD_CAM360, "", "📷 Abrir Câmera 360°",
                    "Entendi: abrir câmera 360. Está correto? Diga sim ou não.", false);
        }
        if (low.contains("configura")) {
            return new ParsedCommand(CMD_CONFIG, "", "⚙ Abrir Configurações",
                    "Entendi: abrir configurações. Está correto? Diga sim ou não.", false);
        }
        if (low.contains("cockpit") || low.contains("viagem")) {
            return new ParsedCommand(CMD_COCKPIT, "", "🏎 Abrir Modo Cockpit",
                    "Entendi: abrir modo cockpit. Está correto? Diga sim ou não.", false);
        }
        if (low.contains("apagar tela") || low.contains("desligar tela") || low.contains("tela off")) {
            return new ParsedCommand(CMD_SCREEN_OFF, "", "🌙 Apagar Tela (Tela Off)",
                    "Entendi: apagar a tela. Está correto? Diga sim ou não.", false);
        }
        if (low.contains("limpar mem") || low.contains("limpar ram")) {
            return new ParsedCommand(CMD_CLEAR_RAM, "", "🧹 Limpar Memória RAM",
                    "Entendi: limpar memória RAM. Está correto? Diga sim ou não.", false);
        }

        return null;
    }

    // =========================================================================
    // STEP 3: SPOKEN + VISUAL CONFIRMATION (HANDS-FREE YES / NO)
    // =========================================================================
    private void openConfirmationDialog(final String rawSpoken, final ParsedCommand cmd, final ComponentName svcComp) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(22), dp(18), dp(22), dp(18));
        box.setBackgroundColor(Color.parseColor("#131A24"));

        TextView tvHeard = new TextView(activity);
        tvHeard.setText("Você disse: \"" + rawSpoken + "\"");
        tvHeard.setTextColor(Color.parseColor("#93A4BE"));
        tvHeard.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvHeard.setGravity(Gravity.CENTER);
        box.addView(tvHeard);

        TextView tvAction = new TextView(activity);
        tvAction.setText(cmd.displayTitle);
        tvAction.setTextColor(Color.parseColor("#F2F7FF"));
        tvAction.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        tvAction.setTypeface(Typeface.DEFAULT_BOLD);
        tvAction.setGravity(Gravity.CENTER);
        tvAction.setPadding(0, dp(10), 0, dp(8));
        box.addView(tvAction);

        final TextView tvPrompt = new TextView(activity);
        tvPrompt.setText("🔊 Confirmando em voz alta...");
        tvPrompt.setTextColor(Color.parseColor("#FFB74D"));
        tvPrompt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvPrompt.setTypeface(Typeface.DEFAULT_BOLD);
        tvPrompt.setGravity(Gravity.CENTER);
        tvPrompt.setPadding(0, dp(4), 0, dp(10));
        box.addView(tvPrompt);

        final ProgressBar pbRms = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        pbRms.setMax(100);
        pbRms.setProgress(10);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14));
        rlp.bottomMargin = dp(16);
        pbRms.setLayoutParams(rlp);
        box.addView(pbRms);

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        TextView btnNo = makePill("✕ NÃO", "#2A151A", "#FF8A80", "#5C252E");
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.95f);
        nlp.rightMargin = dp(8);
        btnNo.setLayoutParams(nlp);
        btnRow.addView(btnNo);

        TextView btnAgain = makePill("🎤 Repetir", "#12263A", "#00D4FF", "#00D4FF");
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        alp.rightMargin = dp(8);
        btnAgain.setLayoutParams(alp);
        btnRow.addView(btnAgain);

        TextView btnYes = makePill("✓ SIM, Executar", "#2EE59D", "#062619", "#2EE59D");
        btnYes.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f));
        btnRow.addView(btnYes);
        box.addView(btnRow);

        final boolean[] resolved = new boolean[]{false};

        activeDialog = new AlertDialog.Builder(activity)
                .setView(box)
                .setCancelable(true)
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface d) {
                        resolved[0] = true;
                        try { if (tts != null) tts.stop(); } catch (Throwable ignored) {}
                        cleanupSession(true, false);
                    }
                })
                .create();
        activeDialog.show();

        btnNo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                resolved[0] = true;
                try { if (tts != null) tts.stop(); } catch (Throwable ignored) {}
                cleanupSession(true, false);
            }
        });
        btnAgain.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                resolved[0] = true;
                try { if (tts != null) tts.stop(); } catch (Throwable ignored) {}
                openCommandListeningDialog(svcComp);
            }
        });
        btnYes.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                resolved[0] = true;
                try { if (tts != null) tts.stop(); } catch (Throwable ignored) {}
                cleanupSession(true, cmd.switchesAudioSource);
                executeParsedCommand(cmd);
            }
        });

        final Runnable startYesNoMic = new Runnable() {
            @Override public void run() {
                if (resolved[0] || activeDialog == null || !activeDialog.isShowing()) return;
                suspendAllHeadUnitAudio(true);
                tvPrompt.setText("🎤 Diga \"SIM\" para executar ou \"NÃO\" para cancelar");
                tvPrompt.setTextColor(Color.parseColor("#2EE59D"));

                try {
                    if (recognizer != null) {
                        recognizer.cancel();
                        recognizer.destroy();
                        recognizer = null;
                    }
                    recognizer = (svcComp != null)
                            ? SpeechRecognizer.createSpeechRecognizer(activity, svcComp)
                            : SpeechRecognizer.createSpeechRecognizer(activity);
                } catch (Throwable t) {
                    tvPrompt.setText("Toque em SIM ou NÃO abaixo");
                    tvPrompt.setTextColor(Color.parseColor("#FFB74D"));
                    return;
                }

                recognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) {
                        tvPrompt.setText("🎤 Pode responder: \"SIM\" ou \"NÃO\"...");
                        tvPrompt.setTextColor(Color.parseColor("#2EE59D"));
                    }
                    @Override public void onBeginningOfSpeech() {}
                    @Override public void onRmsChanged(float rmsdB) {
                        pbRms.setProgress(Math.max(5, Math.min(100, Math.round((rmsdB + 2f) * 8.5f))));
                    }
                    @Override public void onBufferReceived(byte[] buffer) {}
                    @Override public void onEndOfSpeech() {
                        tvPrompt.setText("⏳ Conferindo resposta...");
                        tvPrompt.setTextColor(Color.parseColor("#FFB74D"));
                    }
                    @Override public void onError(int error) {
                        if (resolved[0]) return;
                        pbRms.setProgress(0);
                        tvPrompt.setText("⚠ Não ouvi. Toque em 'SIM', 'NÃO' ou 'Repetir'.");
                        tvPrompt.setTextColor(Color.parseColor("#FFB74D"));
                    }
                    @Override public void onPartialResults(Bundle partialResults) {
                        if (resolved[0]) return;
                        ArrayList<String> parts = partialResults != null
                                ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        if (parts != null && !parts.isEmpty() && !TextUtils.isEmpty(parts.get(0))) {
                            String low = parts.get(0).toLowerCase(new Locale("pt", "BR"));
                            tvPrompt.setText("🎤 Ouvi: \"" + parts.get(0) + "\"");
                            if (isYes(low)) {
                                resolved[0] = true;
                                cleanupSession(true, cmd.switchesAudioSource);
                                executeParsedCommand(cmd);
                            } else if (isNo(low)) {
                                resolved[0] = true;
                                cleanupSession(false, false);
                                speakTts("Comando cancelado.", new Runnable() {
                                    @Override public void run() { restoreHeadUnitAudio(false); }
                                });
                            }
                        }
                    }
                    @Override public void onResults(Bundle results) {
                        if (resolved[0]) return;
                        ArrayList<String> matches = results != null
                                ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        if (matches != null) {
                            for (String m : matches) {
                                if (m == null) continue;
                                String low = m.toLowerCase(new Locale("pt", "BR"));
                                if (isYes(low)) {
                                    resolved[0] = true;
                                    cleanupSession(true, cmd.switchesAudioSource);
                                    executeParsedCommand(cmd);
                                    return;
                                }
                                if (isNo(low)) {
                                    resolved[0] = true;
                                    cleanupSession(false, false);
                                    speakTts("Comando cancelado.", new Runnable() {
                                        @Override public void run() { restoreHeadUnitAudio(false); }
                                    });
                                    return;
                                }
                            }
                        }
                        pbRms.setProgress(0);
                        tvPrompt.setText("⚠ Diga \"SIM\" ou \"NÃO\", ou toque nos botões abaixo.");
                        tvPrompt.setTextColor(Color.parseColor("#FFB74D"));
                    }
                    @Override public void onEvent(int eventType, Bundle params) {}
                });

                ui.postDelayed(new Runnable() {
                    @Override public void run() {
                        try { if (!resolved[0] && recognizer != null) recognizer.startListening(buildPtBrRecIntent(5)); }
                        catch (Throwable ignored) {}
                    }
                }, 200);
            }
        };

        speakTts(cmd.spokenConfirm, startYesNoMic);
    }

    // =========================================================================
    // STEP 4: EXECUTE CONFIRMED COMMAND
    // =========================================================================
    private void executeParsedCommand(ParsedCommand cmd) {
        try {
            switch (cmd.type) {
                case CMD_RADIO:
                    if (host != null) host.onVoiceOpenRadio(cmd.target);
                    break;
                case CMD_YT_MUSIC:
                    launchMediaAppSearch("com.google.android.apps.youtube.music", cmd.target, "YouTube Music");
                    break;
                case CMD_SPOTIFY:
                    launchMediaAppSearch("com.spotify.music", cmd.target, "Spotify");
                    break;
                case CMD_YOUTUBE:
                    launchYouTubeSearch(cmd.target);
                    break;
                case CMD_MP3:
                    launchPackageOrToast("com.regiscar.player", "RegisCar Player");
                    break;
                case CMD_CALL:
                    launchFoneAutoDial(cmd.target);
                    break;
                case CMD_NAV_WAZE:
                    launchNavigation(false, cmd.target);
                    break;
                case CMD_NAV_MAPS:
                    launchNavigation(true, cmd.target);
                    break;
                case CMD_CAM360:
                    if (host != null) host.onVoiceOpenCamera360();
                    break;
                case CMD_CONFIG:
                    if (host != null) host.onVoiceOpenConfig();
                    break;
                case CMD_COCKPIT:
                    if (host != null) host.onVoiceOpenCockpit();
                    break;
                case CMD_SCREEN_OFF:
                    if (host != null) host.onVoiceScreenOff();
                    break;
                case CMD_CLEAR_RAM:
                    if (host != null) host.onVoiceClearRam();
                    break;
            }
        } catch (Throwable t) {
            Toast.makeText(activity, "Erro ao executar comando: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void launchMediaAppSearch(String pkg, String query, String appName) {
        PackageManager pm = activity.getPackageManager();
        if (!TextUtils.isEmpty(query)) {
            try {
                Intent play = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
                play.setPackage(pkg);
                play.putExtra(android.app.SearchManager.QUERY, query);
                play.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
                play.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (play.resolveActivity(pm) != null) {
                    activity.startActivity(play);
                    return;
                }
            } catch (Throwable ignored) {}
        }
        launchPackageOrToast(pkg, appName);
    }

    private void launchYouTubeSearch(String query) {
        if (!TextUtils.isEmpty(query)) {
            try {
                Intent i = new Intent(Intent.ACTION_SEARCH);
                i.setPackage("com.google.android.youtube");
                i.putExtra("query", query);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(activity.getPackageManager()) != null) {
                    activity.startActivity(i);
                    return;
                }
            } catch (Throwable ignored) {}
        }
        launchPackageOrToast("com.google.android.youtube", "YouTube");
    }

    private void launchFoneAutoDial(String target) {
        try {
            Intent i = activity.getPackageManager().getLaunchIntentForPackage("com.regiscar.fone");
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                i.putExtra("extra_voice_auto_dial", target);
                activity.startActivity(i);
                return;
            }
        } catch (Throwable ignored) {}
        Toast.makeText(activity, "Instale o RegisCar Fone na aba Atualizações para ligações por voz!", Toast.LENGTH_LONG).show();
    }

    private void launchNavigation(boolean preferMaps, String destination) {
        PackageManager pm = activity.getPackageManager();
        if (TextUtils.isEmpty(destination)) {
            if (preferMaps) launchPackageOrToast("com.google.android.apps.maps", "Google Maps");
            else if (!tryLaunchPackage("com.waze")) launchPackageOrToast("com.google.android.apps.maps", "Google Maps");
            return;
        }
        try {
            String enc = URLEncoder.encode(destination, "UTF-8");
            if (!preferMaps) {
                Intent waze = new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=" + enc + "&navigate=yes"));
                waze.setPackage("com.waze");
                waze.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (waze.resolveActivity(pm) != null) {
                    activity.startActivity(waze);
                    return;
                }
            }
            Intent maps = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + enc));
            maps.setPackage("com.google.android.apps.maps");
            maps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (maps.resolveActivity(pm) != null) {
                activity.startActivity(maps);
                return;
            }
            Intent geo = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + enc));
            geo.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(geo);
        } catch (Throwable e) {
            Toast.makeText(activity, "Nenhum aplicativo de GPS (Waze ou Google Maps) encontrado.", Toast.LENGTH_LONG).show();
        }
    }

    private boolean tryLaunchPackage(String pkg) {
        try {
            Intent i = activity.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(i);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void launchPackageOrToast(String pkg, String name) {
        if (!tryLaunchPackage(pkg)) {
            Toast.makeText(activity, name + " não está instalado nesta central.", Toast.LENGTH_LONG).show();
        }
    }

    // =========================================================================
    // TTS & SPEECH RECOGNIZER HELPERS
    // =========================================================================
    private void speakTts(final String phrase, final Runnable onDone) {
        // Temporarily unmute STREAM_MUSIC so TTS confirmation is heard loudly (while Radio/Spotify remain paused!)
        suspendAllHeadUnitAudio(false);
        if (tts != null && ttsReady && !TextUtils.isEmpty(phrase)) {
            final String uid = "vc_" + System.currentTimeMillis();
            final boolean[] fired = new boolean[]{false};
            final Runnable safeDone = new Runnable() {
                @Override public void run() {
                    if (!fired[0]) {
                        fired[0] = true;
                        if (onDone != null) ui.post(onDone);
                    }
                }
            };
            try {
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) {}
                    @Override public void onDone(String utteranceId) { if (uid.equals(utteranceId)) safeDone.run(); }
                    @Override public void onError(String utteranceId) { if (uid.equals(utteranceId)) safeDone.run(); }
                });
                Bundle params = new Bundle();
                params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC);
                tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, params, uid);
                ui.postDelayed(safeDone, Math.max(2600L, phrase.length() * 88L));
                return;
            } catch (Throwable ignored) {}
        }
        if (onDone != null) ui.postDelayed(onDone, 350L);
    }

    private Intent buildPtBrRecIntent(int maxResults) {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, maxResults);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, activity.getPackageName());
        return i;
    }

    private ComponentName findInstalledRecognitionService() {
        try {
            List<ResolveInfo> services = activity.getPackageManager()
                    .queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE), 0);
            if (services != null && !services.isEmpty()) {
                ComponentName fallback = null;
                for (ResolveInfo ri : services) {
                    if (ri.serviceInfo == null) continue;
                    String pkg = ri.serviceInfo.packageName;
                    ComponentName cn = new ComponentName(pkg, ri.serviceInfo.name);
                    if ("com.google.android.tts".equals(pkg) || "com.google.android.as".equals(pkg)) return cn;
                    if (fallback == null) fallback = cn;
                }
                return fallback;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void showInstallVoiceEngineDialog() {
        new AlertDialog.Builder(activity)
                .setTitle("🎤 Motor de Voz não instalado")
                .setMessage("Esta central Android ainda não possui um serviço de reconhecimento de voz ativo.\n\n"
                        + "Toque abaixo para instalar na Play Store \"Reconhecimento e síntese de fala\" (Google).")
                .setPositiveButton("▶ Play Store (Voz Google)", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        openPlayStore("com.google.android.tts");
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void openPlayStore(String pkg) {
        try {
            Intent m = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg));
            m.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(m);
        } catch (Exception e) {
            try {
                Intent w = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + pkg));
                w.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(w);
            } catch (Exception ignored) {}
        }
    }

    private static boolean isYes(String s) {
        String t = " " + s.replaceAll("[^a-zà-ú0-9 ]", " ") + " ";
        return t.contains(" sim ") || t.contains(" correto ") || t.contains(" certo ")
                || t.contains(" confirma") || t.contains(" pode ") || t.contains(" ok ")
                || t.contains(" isso ") || t.contains(" claro ") || t.contains(" executa")
                || t.contains(" vai ") || t.contains(" positivo ") || t.contains(" yes ");
    }

    private static boolean isNo(String s) {
        String t = " " + s.replaceAll("[^a-zà-ú0-9 ]", " ") + " ";
        return t.contains(" não ") || t.contains(" nao ") || t.contains(" cancela")
                || t.contains(" errado ") || t.contains(" para ") || t.contains(" negativo ")
                || t.contains(" repetir ") || t.contains(" no ");
    }

    private static String friendlyError(int err) {
        switch (err) {
            case SpeechRecognizer.ERROR_NO_MATCH: return "Não consegui entender. Fale novamente mais perto do microfone.";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "Nenhuma voz detectada. Tente falar novamente.";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "Sem internet (baixe Português offline em Voz do Google).";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "Permissão de Microfone negada.";
            default: return "Erro no reconhecimento de voz (código " + err + ").";
        }
    }

    private static String formatTargetForSpeech(String target) {
        String d = target.replaceAll("[^0-9]", "");
        if (d.length() >= 3 && d.length() <= 4 && d.length() >= target.replace(" ", "").length() - 1) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < d.length(); i++) {
                if (i > 0) sb.append(" ");
                sb.append(d.charAt(i));
            }
            return sb.toString();
        }
        return target;
    }

    private static String capitalizeWords(String s) {
        if (TextUtils.isEmpty(s)) return "";
        String[] parts = s.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(" ");
            String p = parts[i];
            if (!p.isEmpty()) {
                sb.append(Character.toUpperCase(p.charAt(0)));
                if (p.length() > 1) sb.append(p.substring(1));
            }
        }
        return sb.toString();
    }

    private TextView makePill(String text, String bgHex, String fgHex, String strokeHex) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(fgHex));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(dp(12));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        tv.setBackground(gd);
        return tv;
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
