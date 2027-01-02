package com.regiscar.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.widget.HorizontalScrollView;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import com.nwd.radio.service.RadioCallback;
import com.nwd.radio.service.RadioFeature;
import com.nwd.radio.service.data.Frequency;
import com.nwd.radio.service.data.RadioPoint;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newFixedThreadPool(2);

    private ThemeConfig themeConfig;
    private ThemeConfig.ThemePalette palette;
    private AppRegistry appRegistry;
    private CarCatalog carCatalog;
    private MediaSlotConfig mediaSlots;
    private TripComputerStore tripStore;
    private TripTracker tripTracker;
    private UpdateManager updateManager;
    private Obd2Manager obd2Manager;
    private VoiceAssistant voiceAssistant;
    private VoiceCommandController voiceCommandController;
    private RadarManager radarManager;
    private VehicleTrackerManager vehicleTracker;
    private RadarAlertOverlayView radarOverlay;
    private AutomationManager automationManager;
    private RemoteControlServer remoteServer;
    private volatile String remoteAudioTitle = "RegisCar";
    private volatile String remoteAudioSub = "Pronto";
    private volatile String remoteVolumeText = "";
    private TextView tvObdHomePill;
    private final Obd2Manager.Listener obdHomeListener = new Obd2Manager.Listener() {
        @Override
        public void onObdDataUpdated(final Obd2Manager.ObdData d) {
            uiHandler.post(new Runnable() {
                @Override public void run() { updateObdHomeOverlay(d); }
            });
        }
    };
    private String lastAppliedVisualKey = "";
    private String lastAppliedFontKey = "";
    private String lastAppliedTopBarKey = "";
    private String availableUpdateTag = "";
    private FontStyleManager fontStyleManager;
    private DriverProfileManager driverProfileManager;
    private CommunityManager communityManager;
    private TopBarConfig topBarConfig;
    private TextView hudSpeedTv, hudClockTv, hudMediaTv, hudTripTv;
    private AlertDialog nightHudDialog;
    private boolean suitePromptCheckedThisSession = false;

    // Live state from RegisCar Player (direct IPC without notification access)
    private String rpTitle = "";
    private String rpArtist = "";
    private String rpFolder = "";
    private boolean rpPlaying = false;
    private boolean rpHasArt = false;
    private String rpArtPath = "";
    private long rpArtLastMod = 0L;
    private Bitmap rpCachedArt = null;

    private final BroadcastReceiver playerStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            if ("com.regiscar.player.STATE_CHANGED".equals(intent.getAction())) {
                rpTitle = intent.getStringExtra("title");
                if (rpTitle == null) rpTitle = "";
                rpArtist = intent.getStringExtra("artist");
                if (rpArtist == null) rpArtist = "";
                rpFolder = intent.getStringExtra("folder");
                if (rpFolder == null) rpFolder = "";
                rpPlaying = intent.getBooleanExtra("playing", false);
                rpHasArt = intent.getBooleanExtra("has_art", false);
                rpArtPath = intent.getStringExtra("art_path");
                if (rpArtPath == null) rpArtPath = "";
                rpArtLastMod = 0L; // Force fresh art reload if changed
                updateCenterAudioWidget();
            }
        }
    };
    private AudioManager audioManager;
    private LocationManager locationManager;
    private RadioFeature radioFeature;
    private FytHardwareBridge fytBridge;
    private boolean isRadioBound = false;

    // Live state
    private byte curRadioBand = 0;
    private int curRadioFreqRaw = 10670;
    private String curRadioPs = "";
    private int curSpeedKmh = 0;
    private Double lastGpsLat = null;
    private Double lastGpsLon = null;
    private double lastSpeedFixLat = Double.NaN;
    private double lastSpeedFixLon = Double.NaN;
    private long lastSpeedFixMs = 0L;
    private boolean weatherFetchedWithGps = false;
    private String weatherDisplay = "Carregando clima...";
    private String centerWeatherMain = "Carregando clima...";
    private String centerWeatherSub = "Aguardando GPS / Rede";

    // Views
    private LinearLayout rootLayout;
    private LinearLayout tripBannerRow;
    private TextView tvTripBannerText, tvBordoPill;
    private TextView tvClock, tvDate, tvWeather, tvThemeBtn, tvUpdatesBtn, tvConfigBtn, tvQrBtn, tvValetBtn;
    private TextView tvCloudTopBtn;
    private DriveSafeConfig driveSafeConfig;
    private RegisCarCloudManager cloudManager;
    private boolean lastAppliedDriveSafe = true;
    private String lastAppliedLang = "";
    private String lastAppliedSkin = "";
    private PioneerDspEngine pioneerDsp;
    private TextView tvDolphinPresetPill;
    private TextView tvDolphinSourcePill;
    private ImageView ivDolphinMuteBtn;
    private VivaGarageBackdropView vivaBackdropView;
    private TextView tvVivaSpeed, tvVivaRpm, tvVivaTemp, tvVivaVolt, tvVivaConsumo, tvVivaConsumoAvg, tvVivaTripVal;
    private CircularObdGaugeView gVivaMotor, gVivaBatt, gVivaIntake, gVivaLoad;
    private CloudGarageManager cloudGarageManager;
    private final List<TextView> dolphinFooterPills = new ArrayList<>();
    private final List<DolphinShortcutConfig.ShortcutDef> dolphinFooterDefs = new ArrayList<>();
    private long manualAudioSwitchUntilMs = 0L;
    private long lastCloudFullSyncMs = 0L;
    private final Runnable cloudPollTicker = new Runnable() {
        @Override public void run() {
            if (cloudManager != null) {
                final double lat = lastGpsLat != null ? lastGpsLat : 0.0;
                final double lon = lastGpsLon != null ? lastGpsLon : 0.0;
                final int spd = curSpeedKmh;
                bg.execute(new Runnable() {
                    @Override public void run() {
                        RegisCarCloudManager.CloudAccount acc = cloudManager.getAccount();
                        if (acc.isRegistered() && acc.hasCloudBackend()) {
                            long now = System.currentTimeMillis();
                            if (now - lastCloudFullSyncMs >= 60000L) {
                                lastCloudFullSyncMs = now;
                                cloudManager.syncFullStateSync(lat, lon, spd);
                            }
                            cloudManager.pollAndExecuteRemoteCommandsSync(lat, lon, spd);
                        }
                    }
                });
            }
            uiHandler.postDelayed(this, 5000L);
        }
    };
    private LinearLayout driverProfilePill;
    private ValetModeManager valetManager;
    private FrameLayout valetOverlay;
    private TextView tvValetClock, tvValetCarMeta, tvValetPinDots, tvValetFeedback, tvValetLiveStats;
    private TextView btnValetRevCam;
    private final StringBuilder valetPinBuffer = new StringBuilder();
    private boolean valetReturningFromCamera = false;
    private boolean valetMutedByLock = false;
    private final Runnable valetReassertLockTask = new Runnable() {
        @Override public void run() {
            if (valetManager != null && valetManager.isActive() && !nwdReverseActive && !valetReturningFromCamera) {
                bringLauncherToFrontAfterReverse();
            }
        }
    };
    private TextView tvLeftHeaderTitle, tvLeftHeaderBtn;
    private LinearLayout leftTabsRow, leftActionRow;
    private FrameLayout leftContentFrame;
    private TurnSignalCameraManager turnSignalCamManager;
    private TurnSignalCameraOverlayView homeTurnCamOverlay;
    private WebView navWebView;
    private TextView tvSpeedValue, tvSpeedUnit, tvCarNameBadge, tvNavSpeedBadge;
    private LinearLayout navTurnBanner;
    private TextView tvNavTurnTitle, tvNavTurnSub;
    private SpeedometerView speedoView;
    private CarRoadView carRoadView;
    private Bitmap currentCarBitmap;

    // Center Card Views (Clock + GPS Weather + Audio Source)
    private static class HomeRadioFav {
        final boolean isAm;
        final String freq;
        final String name;
        HomeRadioFav(boolean isAm, String freq, String name) {
            this.isAm = isAm;
            this.freq = freq == null ? "" : freq.trim();
            this.name = name == null ? "" : name.trim();
        }
        String key() { return (isAm ? "AM_" : "FM_") + freq; }
    }
    private TextView tvCenterClock, tvCenterDate, tvCenterWeatherMain, tvCenterWeatherSub;
    private LinearLayout audioTabsRow, radioFavLeftCol, radioFavRightCol, nowPlayingRow;
    private FrameLayout audioEqOverlay;
    private AudioEqualizerView audioEqualizerView;
    private TextView tvEqTitle, tvEqArtist;
    private Button btnEqToggle;
    private boolean audioVisualizerMode = false;
    private ImageView ivRadioLogo;
    private TextView tvRadioPlaceholder, tvRadioFreq, tvRadioStation, tvAudioPermHint;
    private Button btnAudioPrev, btnAudioCenter, btnAudioPlayPause, btnAudioNext;
    private ImageView ivVivaPlayPause;
    private VivaCarShowcaseView vivaCarView;
    private List<HomeRadioFav> homeRadioFavs = new ArrayList<>();
    private long homeRadioFavsLastMod = -2L;
    private String lastRadioFavHighlightKey = "";
    private final Map<String, Bitmap> radioLogoCache = new HashMap<>();

    // Right Card Views (Mini Video + Controls)
    private FrameLayout miniVideoContainer;
    private WebView miniWebView;
    private boolean miniWebActive = false;
    private VideoView miniVideoView;
    private TextView tvVideoHeaderTitle, tvVideoStatus, tvVideoTitleOverlay;
    private ImageView ivVideoThumb;
    private LinearLayout videoActionBar;
    private TextView tvVolumeLabel;
    private Button btnMuteCtrl;
    private LinearLayout dualCenterCardRef, dualRightCardRef;
    private Button btnDualAudioTab, btnDualVideoTab;
    private int nwdCurVolume = -1;
    private boolean nwdIsMuted = false;
    private LinearLayout dockRow;
    private HorizontalScrollView dockScrollView;
    private int mediaTickCounter = 0;

    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateClock();
            updateNavTurnBanner();
            mediaTickCounter++;
            if (mediaTickCounter % 2 == 0) {
                updateCenterAudioWidget();
                updateVideoAppMetaIfNeeded();
            }
            if (mediaTickCounter % 30 == 0 && themeConfig != null) {
                String k = themeConfig.getEffectiveStateKey();
                if (!k.equals(lastAppliedVisualKey)) {
                    lastAppliedVisualKey = k;
                    buildDashboard();
                }
            }
            // Automatic RAM & cache cleanup every 5 minutes (300 seconds) silently in background!
            if (mediaTickCounter > 0 && mediaTickCounter % 300 == 0) {
                runSilentAutoRamCleanup();
            }
            if (radarManager != null && radarOverlay != null) {
                RadarManager.AlertState demo = radarManager.getActiveDemoAlert();
                if (demo != null) {
                    radarOverlay.updateAlert(demo, radarManager.getAlertDistanceMeters());
                } else if (radarOverlay.getVisibility() == View.VISIBLE
                        && !radarManager.isRadarAlertsEnabled()
                        && !radarManager.isRoadLimitAlertsEnabled()) {
                    radarOverlay.updateAlert(null, radarManager.getAlertDistanceMeters());
                }
            }
            uiHandler.postDelayed(this, 1000);
        }
    };

    private final LocationListener gpsListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location loc) {
            if (loc == null) return;
            lastGpsLat = loc.getLatitude();
            lastGpsLon = loc.getLongitude();
            if (!weatherFetchedWithGps) {
                weatherFetchedWithGps = true;
                refreshWeatherAsync();
            }
            if (navWebView != null) {
                final String js = String.format(Locale.US, "if(window.setGpsPos){window.setGpsPos(%.6f,%.6f);}", lastGpsLat, lastGpsLon);
                navWebView.post(new Runnable() {
                    @Override public void run() {
                        if (navWebView != null) navWebView.evaluateJavascript(js, null);
                    }
                });
            }
            int computedKmh = -1;
            if (loc.hasSpeed()) {
                computedKmh = Math.max(0, Math.round(loc.getSpeed() * 3.6f));
            } else if (!Double.isNaN(lastSpeedFixLat) && lastSpeedFixMs > 0L) {
                long dtMs = System.currentTimeMillis() - lastSpeedFixMs;
                if (dtMs >= 800L && dtMs <= 15000L) {
                    double distM = RadarManager.haversineMeters(lastSpeedFixLat, lastSpeedFixLon, lastGpsLat, lastGpsLon);
                    int est = (int) Math.round((distM / (dtMs / 1000.0)) * 3.6);
                    if (est >= 0 && est <= 240) computedKmh = est;
                }
            }
            lastSpeedFixLat = lastGpsLat;
            lastSpeedFixLon = lastGpsLon;
            lastSpeedFixMs = System.currentTimeMillis();
            if (computedKmh >= 0) {
                int kmh = computedKmh < 2 ? 0 : computedKmh;
                curSpeedKmh = kmh;
                if (tvSpeedValue != null) tvSpeedValue.setText(String.valueOf(curSpeedKmh));
                if (speedoView != null) speedoView.setSpeedKmh(curSpeedKmh);
                if (tvNavSpeedBadge != null) tvNavSpeedBadge.setText(curSpeedKmh + " km/h");
                if (carRoadView != null) carRoadView.setSpeedKmh(curSpeedKmh);
                if (voiceAssistant != null) voiceAssistant.checkSpeedLimit(curSpeedKmh);
            }
            if (tripTracker != null) {
                tripTracker.onLocation(loc);
            }
            if (radarManager != null && radarOverlay != null) {
                RadarManager.AlertState rState = radarManager.evaluateLocation(
                        lastGpsLat, lastGpsLon, loc.getBearing(), loc.hasBearing(), curSpeedKmh);
                radarOverlay.updateAlert(rState, radarManager.getAlertDistanceMeters());
            }
            if (vehicleTracker != null) {
                vehicleTracker.onGpsUpdate(lastGpsLat, lastGpsLon, curSpeedKmh,
                        loc.getBearing(),
                        tripTracker != null ? tripTracker.getCurrentDistanceKm() : 0.0,
                        tripTracker != null ? tripTracker.getCurrentDurationSec() : 0L);
            }
            if (cloudManager != null) {
                cloudManager.checkGeofenceOnGps(lastGpsLat, lastGpsLon, curSpeedKmh);
            }
            if (valetManager != null && valetManager.isActive()) {
                valetManager.recordGpsUpdate(lastGpsLat, lastGpsLon, curSpeedKmh);
                refreshValetStatsText();
            }
        }
        @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
        @Override public void onProviderEnabled(String provider) {}
        @Override public void onProviderDisabled(String provider) {}
    };

    private final RadioCallback.Stub radioCallback = new RadioCallback.Stub() {
        @Override public void notifyState(byte state) {}
        @Override
        public void notifyCurrentFrequency(final byte band, final int freq, final String psName, final int index) {
            uiHandler.post(new Runnable() {
                @Override
                public void run() {
                    curRadioBand = band;
                    if (freq > 0) curRadioFreqRaw = freq;
                    curRadioPs = psName == null ? "" : psName.trim();
                    updateRadioWidget();
                }
            });
        }
        @Override public void notifyNearOn(boolean on) {}
        @Override public void notifyStereo(boolean hasStereo) {}
        @Override public void notifyStereoOn(boolean on) {}
        @Override public void notifyRDSStateChange() {}
        @Override public void notifyCurrentPTYType(byte pty) {}
        @Override public void notifyPrefabFrequency(Frequency[] freqs) {}
        @Override public void notifyPrefabPTYType(byte pty) {}
        @Override public void notifyRadioPoint(RadioPoint[] points) {}
        @Override public void notifyCurrentIsTA(boolean isTa) {}
        @Override public void notifyRdsShowState(boolean show) {}
        @Override public void notifyRtMessage(String rt) {}
        @Override public void notifyRadioScanState(int state) {}
    };

    private final ServiceConnection radioConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            radioFeature = RadioFeature.Stub.asInterface(service);
            isRadioBound = true;
            try {
                radioFeature.registCallback(radioCallback);
                Frequency f = radioFeature.getCurrentFrequency();
                if (f != null && f.getFrequency() > 0) {
                    curRadioBand = f.getBandType();
                    curRadioFreqRaw = f.getFrequency();
                    curRadioPs = f.getPSName() == null ? "" : f.getPSName().trim();
                }
            } catch (Exception ignored) {}
            updateRadioWidget();
        }
        @Override
        public void onServiceDisconnected(ComponentName name) {
            radioFeature = null;
            isRadioBound = false;
        }
    };

    private boolean nwdReverseActive = false;
    private boolean mainActivityInForeground = false;
    private long bootGuardUntilElapsedMs = 0L;
    private final Runnable bootGuardReassertTask = new Runnable() {
        @Override public void run() {
            enforceBootKeepLauncherIfNeeded();
        }
    };
    private final Runnable reverseReassertTask = new Runnable() {
        @Override public void run() {
            if (nwdReverseActive) {
                try { sendBroadcast(new Intent("com.nwd.action.360.activity.out")); } catch (Exception ignored) {}
                launchRegisCar360ForReverse();
            }
        }
    };
    private final Runnable returnHomeAfterReverseTask = new Runnable() {
        @Override public void run() {
            if (!nwdReverseActive) {
                try { sendBroadcast(new Intent("com.nwd.action.360.activity.out")); } catch (Exception ignored) {}
                bringLauncherToFrontAfterReverse();
            }
        }
    };

    private final BroadcastReceiver radioBroadcast = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String act = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                // Car ignition turned off / standby: prepare guard for wakeup
                if (automationManager != null && automationManager.isBootKeepLauncherEnabled()) {
                    automationManager.recordBootAccTrigger("SCREEN_OFF_ARMED");
                }
                return;
            }
            if (Intent.ACTION_SCREEN_ON.equals(act)
                    || Intent.ACTION_USER_PRESENT.equals(act)
                    || "com.nwd.action.ACTION_ACC_ON".equals(act)
                    || "com.nwd.action.ACTION_MCU_ACC_ON".equals(act)
                    || "com.nwd.action.ACTION_MCU_WAKEUP".equals(act)
                    || "com.nwd.action.ACTION_MCU_SLEEP_EXIT".equals(act)
                    || "com.nwd.action.ACTION_POWER_ON".equals(act)
                    || "com.nwd.action.ACTION_KEY_ACC_ON".equals(act)
                    || "com.nwd.action.ACTION_ACC_STATE_CHANGE".equals(act)) {
                if ("com.nwd.action.ACTION_ACC_STATE_CHANGE".equals(act) && !isAccOnExtra(intent)) {
                    return;
                }
                startBootAccGuardWindow(act);
                return;
            }
            if ("com.android.action.ACTION_BACKCAR_STATE_CHANGE".equals(act)) {
                boolean engaged = parseBackcarIntent(intent);
                handleNwdReverseGear(engaged);
                return;
            }
            if ("com.percherry.roundadas.LOOK_AROUND_360_CAN".equals(act)) {
                if ("gear_box".equals(intent.getStringExtra("mode"))) {
                    String t = intent.getStringExtra("type");
                    if ("R".equalsIgnoreCase(t)) handleNwdReverseGear(true);
                    else if ("D".equalsIgnoreCase(t) || "P".equalsIgnoreCase(t) || "N".equalsIgnoreCase(t)) handleNwdReverseGear(false);
                }
                return;
            }
            if ("com.nwd.action.ACTION_VOLUME_STATE_CHANGE".equals(act)) {
                int v = intent.getIntExtra("extra_volume_value", -1);
                if (v < 0) v = intent.getIntExtra("extra_volume", -1);
                if (v >= 0) {
                    nwdCurVolume = v;
                    updateVolumeLabel();
                }
                return;
            }
            if ("com.nwd.ACTION_MUTE_STATE_CHANGE".equals(act)) {
                int ms = intent.getIntExtra("extra_mute_state", -1);
                if (ms >= 0) {
                    nwdIsMuted = (ms == 1);
                } else {
                    nwdIsMuted = intent.getBooleanExtra("extra_mute", nwdIsMuted);
                }
                updateVolumeLabel();
                return;
            }
            if ("com.regiscar.radio.HOME_FAVS_CHANGED".equals(act)) {
                homeRadioFavsLastMod = -2L;
                lastRadioFavHighlightKey = "";
                radioLogoCache.clear();
                updateRadioWidget();
                return;
            }
            if (SystemPerformanceMonitor.ACTION_FORCE_MEMORY_TRIM.equals(act)) {
                trimLauncherMemoryCaches();
                return;
            }
            int freq = intent.getIntExtra("extra_radio_frequence", 0);
            if (freq > 0) {
                curRadioFreqRaw = freq;
                updateRadioWidget();
                // On K4811/NWD, com.nwd.radio broadcasts frequency right when it hijacks the screen on ACC ON!
                if (isBootGuardWindowActive() && !mainActivityInForeground) {
                    enforceBootKeepLauncherIfNeeded();
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScreenOrientationHelper.applyToActivity(this);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        themeConfig = new ThemeConfig(this);
        palette = themeConfig.getCurrent();
        lastAppliedVisualKey = themeConfig.getEffectiveStateKey();
        appRegistry = new AppRegistry(this);
        appRegistry.setOnAppLaunchListener(new AppRegistry.OnAppLaunchListener() {
            @Override
            public void onBeforeLaunch(String packageName) {
                prepareAudioRouteForPackage(packageName);
            }
        });
        carCatalog = new CarCatalog(this);
        mediaSlots = new MediaSlotConfig(this);
        tripStore = new TripComputerStore(this);
        updateManager = new UpdateManager(this);
        obd2Manager = Obd2Manager.getInstance(this);
        obd2Manager.addListener(obdHomeListener);
        voiceAssistant = VoiceAssistant.getInstance(this);
        radarManager = RadarManager.getInstance(this);
        vehicleTracker = VehicleTrackerManager.getInstance(this);
        if (tripStore.loadVehicle().trackerEnabled) {
            vehicleTracker.startPeriodicTracking();
        }
        automationManager = new AutomationManager(this);
        valetManager = new ValetModeManager(this);
        fontStyleManager = new FontStyleManager(this);
        driverProfileManager = new DriverProfileManager(this);
        communityManager = new CommunityManager(this);
        topBarConfig = new TopBarConfig(this);
        driveSafeConfig = new DriveSafeConfig(this);
        cloudManager = RegisCarCloudManager.getInstance(this);
        cloudManager.setRemoteEventListener(new RegisCarCloudManager.RemoteEventListener() {
            @Override public void onRemoteFileReceived(final String fileName, final String savedPath, final String targetFolder) {
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        Toast.makeText(MainActivity.this,
                                "☁ Arquivo recebido do Portal: " + fileName,
                                Toast.LENGTH_LONG).show();
                        if ("wallpaper".equals(targetFolder) && themeConfig != null) {
                            themeConfig.setWallpaperPreset("custom");
                            applyCustomWallpaperIfPresent();
                        }
                    }
                });
            }
            @Override public void onRemoteCommandExecuted(final String commandType, final String summary) {
                if ("CAPTURE_PHOTO".equals(commandType) || "FETCH_DVR_FILE".equals(commandType)) {
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(MainActivity.this, "☁ Portal: " + summary, Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
        lastAppliedFontKey = fontStyleManager.getStateSignature();
        lastAppliedTopBarKey = topBarConfig.getStateSignature();
        lastAppliedDriveSafe = driveSafeConfig.isEnabled();
        audioVisualizerMode = getSharedPreferences("regis_launcher_prefs", MODE_PRIVATE)
                .getBoolean("audio_visualizer_mode", false);
        if (automationManager.isBootKeepLauncherEnabled()) {
            startBootAccGuardWindow("LAUNCHER_START");
        }
        initRemoteControlServer();
        tripTracker = new TripTracker(tripStore);
        tripTracker.setListener(new TripTracker.Listener() {
            @Override
            public void onTripStarted(final TripComputerStore.TripRecord previousTrip) {
                uiHandler.post(new Runnable() {
                    @Override public void run() { showLastTripBanner(previousTrip, true); }
                });
                if (vehicleTracker != null && tripStore != null) {
                    TripComputerStore.VehicleProfile vp = tripStore.loadVehicle();
                    if (vp.trackerAutoPhoto) {
                        vehicleTracker.captureCarPhotoAndPublishAsync(lastGpsLat, lastGpsLon, curSpeedKmh, vp.trackerEnabled,
                                new VehicleTrackerManager.ActionCallback() {
                                    @Override public void onDone(boolean ok, String msg, File photo) {
                                        if (ok && photo != null && tripTracker != null) {
                                            tripTracker.setCurrentTripPhotoPath(photo.getAbsolutePath());
                                        }
                                    }
                                });
                    }
                }
            }
            @Override
            public void onTripUpdated(final double distanceKm, final long durationSec, final boolean active) {
                uiHandler.post(new Runnable() {
                    @Override public void run() { updateBordoPill(distanceKm, durationSec, active); }
                });
                if (active && voiceAssistant != null) {
                    voiceAssistant.checkDrivingFatigue(durationSec);
                }
            }
            @Override
            public void onTripFinished(final TripComputerStore.TripRecord savedTrip) {
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        updateBordoPill(0, 0, false);
                        Toast.makeText(MainActivity.this,
                                String.format(new Locale("pt", "BR"), "Trajeto salvo: %.2f km (%s)",
                                        savedTrip.distanceKm, TripComputerStore.formatDuration(savedTrip.durationSec)),
                                Toast.LENGTH_LONG).show();
                    }
                });
                if (vehicleTracker != null && tripStore != null) {
                    TripComputerStore.VehicleProfile vp = tripStore.loadVehicle();
                    if (vp.trackerAutoEmailTrip && !TextUtils.isEmpty(vp.ownerEmail)) {
                        vehicleTracker.sendLocationEmailAsync(lastGpsLat, lastGpsLon, curSpeedKmh, savedTrip, null);
                    }
                }
            }
        });
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        pioneerDsp = PioneerDspEngine.getInstance(this);
        voiceCommandController = new VoiceCommandController(this, new VoiceCommandController.ActionHost() {
            @Override public void onVoiceOpenRadio(String query) {
                try {
                    Intent i = getPackageManager().getLaunchIntentForPackage("com.lelong.k4811.radio");
                    if (i != null) {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        if (!TextUtils.isEmpty(query)) i.putExtra("extra_voice_tune_query", query);
                        startActivity(i);
                    } else {
                        Toast.makeText(MainActivity.this, "RegisCar Rádio não instalado.", Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception ignored) {}
            }
            @Override public void onVoiceOpenCamera360() {
                try {
                    Intent i = getPackageManager().getLaunchIntentForPackage("com.regiscar.cam360");
                    if (i != null) {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } else {
                        Toast.makeText(MainActivity.this, "RegisCar 360° não instalado.", Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception ignored) {}
            }
            @Override public void onVoiceOpenConfig() { openConfigScreen(ConfigActivity.TAB_GARAGE); }
            @Override public void onVoiceOpenCockpit() {
                try { startActivity(new Intent(MainActivity.this, CockpitActivity.class)); } catch (Exception ignored) {}
            }
            @Override public void onVoiceScreenOff() { triggerScreenOff(); }
            @Override public void onVoiceClearRam() { triggerClearMemoryAndCache(); }
            @Override public void onVoicePauseInternalMedia() {
                try {
                    if (miniVideoView != null && miniVideoView.isPlaying()) miniVideoView.pause();
                } catch (Exception ignored) {}
                try {
                    if (miniWebView != null) miniWebView.onPause();
                } catch (Exception ignored) {}
            }
        });

        turnSignalCamManager = new TurnSignalCameraManager(this, new TurnSignalCameraManager.Listener() {
            @Override
            public void onTurnSignalStateChanged(int signalMode) {
                if (homeTurnCamOverlay == null) return;
                if (signalMode == TurnSignalCameraManager.SIGNAL_LEFT) {
                    homeTurnCamOverlay.setMode(TurnSignalCameraOverlayView.MODE_LEFT);
                } else if (signalMode == TurnSignalCameraManager.SIGNAL_RIGHT) {
                    homeTurnCamOverlay.setMode(TurnSignalCameraOverlayView.MODE_RIGHT);
                } else if (signalMode == TurnSignalCameraManager.SIGNAL_HAZARD) {
                    homeTurnCamOverlay.setMode(TurnSignalCameraOverlayView.MODE_SPLIT_HAZARD);
                } else {
                    homeTurnCamOverlay.setMode(TurnSignalCameraOverlayView.MODE_OFF);
                }
            }

            @Override
            public void onTurnSignalFrames(Bitmap leftBmp, Bitmap rightBmp, boolean liveVideo, String status) {
                if (homeTurnCamOverlay != null) {
                    homeTurnCamOverlay.updateFrames(leftBmp, rightBmp, liveVideo, status);
                }
            }
        });

        buildDashboard();
        requestPermissionsIfNeeded();
        startGpsSpeedometer();
        bindRadioService();
        registerRadioReceiver();
        try {
            registerReceiver(playerStateReceiver, new IntentFilter("com.regiscar.player.STATE_CHANGED"));
        } catch (Exception ignored) {}
        registerSwcReceiver();
        loadRegisCarPlayerStateFromDisk();
        refreshWeatherAsync();

        // Show last recorded trip summary briefly on startup if available
        TripComputerStore.TripRecord last = tripStore.getLastTrip();
        if (last != null) {
            showLastTripBanner(last, false);
        }
        checkUpdateSilently();
        obd2Manager.tryAutoConnectIfEnabled();
        uiHandler.postDelayed(new Runnable() {
            @Override public void run() {
                if (voiceAssistant != null && tripStore != null) {
                    TripComputerStore.VehicleProfile vp = tripStore.loadVehicle();
                    TripComputerStore.MaintenanceAlertSummary ma = tripStore.computeMaintenanceAlerts();
                    voiceAssistant.speakWelcomeOnStartup(vp.model, ma.overdueCount, ma.dueSoonCount);
                }
            }
        }, 2500);
        scheduleStartupAutomationsIfNeeded();
        uiHandler.postDelayed(new Runnable() {
            @Override public void run() {
                if (OnboardingWizardActivity.shouldShowOnFirstRun(MainActivity.this)) {
                    try {
                        AppRegistry.markUserLaunch();
                        startActivity(new Intent(MainActivity.this, OnboardingWizardActivity.class));
                        return;
                    } catch (Throwable ignored) {}
                }
                showSuiteAppsInstallPromptIfNeeded();
            }
        }, 1800);
        uiHandler.postDelayed(new Runnable() {
            @Override public void run() {
                syncInstallationOnStartupAsync();
                bg.execute(new Runnable() {
                    @Override public void run() {
                        try {
                            if (cloudGarageManager == null) cloudGarageManager = new CloudGarageManager(MainActivity.this);
                            cloudGarageManager.syncFromFirebaseSync();
                        } catch (Throwable ignored) {}
                    }
                });
                SkinConfig.publishEcosystemSkin(MainActivity.this, SkinConfig.getActiveSkin(MainActivity.this));
                // Pre-warm RegisCar 360 process & Camera2 metadata in background for instant reverse-gear launch!
                if (automationManager != null && automationManager.isReverse360Enabled()
                        && appRegistry != null && appRegistry.isInstalled("com.regiscar.cam360")) {
                    try {
                        Intent w = new Intent("com.regiscar.cam360.ACTION_WARMUP");
                        w.setPackage("com.regiscar.cam360");
                        sendBroadcast(w);
                    } catch (Exception ignored) {}
                }
            }
        }, 3500);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("extra_boot_acc_guard", false)) {
            startBootAccGuardWindow(intent.getStringExtra("extra_boot_acc_reason"));
        }
        if (intent != null && intent.getBooleanExtra("extra_trigger_screen_off", false)) {
            triggerScreenOff();
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        buildDashboard();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ScreenOrientationHelper.applyToActivity(this);
        mainActivityInForeground = true;
        // Keep Top Floating Volume Bar running across ALL ecosystem apps (Radio, Player, 360, Fone, Waze, etc.)
        FloatingNavBarService.startIfPermitted(this);
        // Prevent phantom Bluetooth HFP/SCO "calling own number" screen on paired iPhone/Android
        try {
            if (audioManager != null && audioManager.isBluetoothScoOn()) {
                audioManager.setBluetoothScoOn(false);
                audioManager.stopBluetoothSco();
            }
        } catch (Throwable ignored) {}
        String curKey = themeConfig != null ? themeConfig.getEffectiveStateKey() : "";
        String curFontKey = fontStyleManager != null ? fontStyleManager.getStateSignature() : "";
        String curTopKey = topBarConfig != null ? topBarConfig.getStateSignature() : "";
        boolean curDriveSafe = driveSafeConfig != null && driveSafeConfig.isEnabled();
        String curLang = I18n.getLanguage(this);
        String curSkin = SkinConfig.getActiveSkin(this);
        if ((themeConfig != null && !curKey.equals(lastAppliedVisualKey))
                || (fontStyleManager != null && !curFontKey.equals(lastAppliedFontKey))
                || (topBarConfig != null && !curTopKey.equals(lastAppliedTopBarKey))
                || (curDriveSafe != lastAppliedDriveSafe)
                || !curLang.equals(lastAppliedLang)
                || !curSkin.equals(lastAppliedSkin)) {
            lastAppliedVisualKey = curKey;
            lastAppliedFontKey = curFontKey;
            lastAppliedTopBarKey = curTopKey;
            lastAppliedDriveSafe = curDriveSafe;
            lastAppliedLang = curLang;
            lastAppliedSkin = curSkin;
            buildDashboard();
        } else if (SkinConfig.isGaragemViva(this)) {
            buildDashboard();
        } else {
            applySelectedCar();
            applyCustomWallpaperIfPresent();
            refreshDriverTopPill();
            refreshCloudTopPill();
        }
        uiHandler.removeCallbacks(clockTicker);
        uiHandler.post(clockTicker);
        uiHandler.removeCallbacks(cloudPollTicker);
        uiHandler.postDelayed(cloudPollTicker, 5000L);
        if (carRoadView != null) carRoadView.setAnimating(true);
        if (vivaBackdropView != null) vivaBackdropView.start();
        if (miniWebView != null) { try { miniWebView.onResume(); } catch (Exception ignored) {} }
        if (navWebView != null) { try { navWebView.onResume(); } catch (Exception ignored) {} }
        homeRadioFavsLastMod = -2L;
        lastRadioFavHighlightKey = "";
        radioLogoCache.clear();
        loadRegisCarPlayerStateFromDisk();
        requestRegisCarPlayerState();
        autoSyncActiveAudioModeFromPlayback();
        updateCenterAudioWidget();
        if (tripTracker == null || !tripTracker.isActive()) {
            updateBordoPill(0, 0, false);
        }
        if (obd2Manager != null) {
            updateObdHomeOverlay(obd2Manager.getData());
        }
        updateVideoAppMetaIfNeeded();
        updateVolumeLabel();
        rebuildDock();
        syncAudioEqualizerVisibility();
        if ((SkinConfig.isPioneerDolphin(this) || SkinConfig.isGaragemViva(this)) && audioEqualizerView != null) {
            audioEqualizerView.start();
            updateAudioEqStateOnly();
        }
        if (radarManager != null && radarOverlay != null) {
            RadarManager.AlertState demo = radarManager.getActiveDemoAlert();
            if (demo != null) {
                radarOverlay.updateAlert(demo, radarManager.getAlertDistanceMeters());
            } else if (!radarManager.isRadarAlertsEnabled() && !radarManager.isRoadLimitAlertsEnabled()) {
                radarOverlay.updateAlert(null, radarManager.getAlertDistanceMeters());
            }
        }
        valetReturningFromCamera = false;
        uiHandler.removeCallbacks(valetReassertLockTask);
        refreshValetTopPill();
        syncValetLockOverlay();
        if (turnSignalCamManager != null) turnSignalCamManager.start();
        FloatingNavBarService.startIfPermitted(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mainActivityInForeground = false;
        if (turnSignalCamManager != null) turnSignalCamManager.stop();
        uiHandler.removeCallbacks(clockTicker);
        if (carRoadView != null) carRoadView.setAnimating(false);
        if (vivaBackdropView != null) vivaBackdropView.stop();
        if (audioEqualizerView != null) audioEqualizerView.stop();
        if (miniWebView != null) {
            try {
                if (Build.VERSION.SDK_INT >= 21) CookieManager.getInstance().flush();
                miniWebView.onPause();
            } catch (Exception ignored) {}
        }
        if (navWebView != null) {
            try { navWebView.onPause(); } catch (Exception ignored) {}
        }
        if (valetManager != null && valetManager.isActive() && !nwdReverseActive && !valetReturningFromCamera) {
            uiHandler.removeCallbacks(valetReassertLockTask);
            uiHandler.postDelayed(valetReassertLockTask, 450);
            uiHandler.postDelayed(valetReassertLockTask, 1200);
        } else if (isBootGuardWindowActive() && !nwdReverseActive && !AppRegistry.isRecentUserLaunch(7000L)) {
            // OEM Radio (com.nwd.radio) likely stole focus during post-ignition window!
            uiHandler.removeCallbacks(bootGuardReassertTask);
            uiHandler.postDelayed(bootGuardReassertTask, 380);
            uiHandler.postDelayed(bootGuardReassertTask, 1200);
            uiHandler.postDelayed(bootGuardReassertTask, 2600);
        }
    }

    @Override
    public void onBackPressed() {
        if (valetManager != null && valetManager.isActive()) {
            Toast.makeText(this, "Modo Manobrista ativo: digite a senha PIN para sair.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (miniWebView != null && miniWebView.canGoBack()) {
            miniWebView.goBack();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (valetManager != null && valetManager.isActive()) {
            if (keyCode == KeyEvent.KEYCODE_BACK
                    || keyCode == KeyEvent.KEYCODE_MENU
                    || keyCode == KeyEvent.KEYCODE_APP_SWITCH
                    || keyCode == KeyEvent.KEYCODE_VOLUME_UP
                    || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                    || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
                    || keyCode == KeyEvent.KEYCODE_MUTE
                    || keyCode == KeyEvent.KEYCODE_MEDIA_NEXT
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    || keyCode == KeyEvent.KEYCODE_MEDIA_STOP
                    || keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND
                    || keyCode == KeyEvent.KEYCODE_CHANNEL_UP
                    || keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN
                    || keyCode == KeyEvent.KEYCODE_HEADSETHOOK
                    || keyCode == KeyEvent.KEYCODE_CALL
                    || keyCode == KeyEvent.KEYCODE_VOICE_ASSIST
                    || keyCode == KeyEvent.KEYCODE_ASSIST) {
                Toast.makeText(this, "Bloqueado pelo Modo Manobrista", Toast.LENGTH_SHORT).show();
                return true;
            }
        }
        if (automationManager != null && automationManager.isSwcEnabled()) {
            if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT
                    || keyCode == KeyEvent.KEYCODE_CHANNEL_UP
                    || keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                dispatchSwcCommand("NEXT", "NEXT (Faixa/Estação +)");
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    || keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN
                    || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
                dispatchSwcCommand("PREV", "PREV (Faixa/Estação -)");
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
                    || keyCode == KeyEvent.KEYCODE_MEDIA_STOP) {
                dispatchSwcCommand("PLAY_PAUSE", "PLAY / PAUSE");
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_VOLUME_MUTE || keyCode == KeyEvent.KEYCODE_MUTE) {
                dispatchSwcCommand("MUTE", "MUDO / SOM");
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_HEADSETHOOK || keyCode == KeyEvent.KEYCODE_MENU) {
                dispatchSwcCommand("MODE", "MODE / SRC");
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || keyCode == KeyEvent.KEYCODE_ASSIST) {
                dispatchSwcCommand("VOICE", "VOZ (Resumo Painel)");
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    private final BroadcastReceiver swcBroadcastReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (valetManager != null && valetManager.isActive()) return;
            if (intent == null || automationManager == null || !automationManager.isSwcEnabled()) return;
            String act = intent.getAction();
            if ("com.regiscar.action.SWC_COMMAND".equals(act)) {
                String cmd = intent.getStringExtra("cmd");
                if (!TextUtils.isEmpty(cmd)) {
                    dispatchSwcCommand(cmd.trim().toUpperCase(Locale.US), "SWC: " + cmd.trim());
                }
            } else if ("com.nwd.action.ACTION_SWC_KEY".equals(act) || "com.microntek.irkeyDown".equals(act)) {
                int code = intent.getIntExtra("keyCode",
                        intent.getIntExtra("keycode",
                                intent.getIntExtra("extra_key_value", -1)));
                if (code == KeyEvent.KEYCODE_MEDIA_NEXT || code == 46 || code == 298) {
                    dispatchSwcCommand("NEXT", "Volante: Próxima");
                } else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS || code == 45 || code == 297) {
                    dispatchSwcCommand("PREV", "Volante: Anterior");
                } else if (code == KeyEvent.KEYCODE_VOLUME_MUTE || code == KeyEvent.KEYCODE_MUTE || code == 299) {
                    dispatchSwcCommand("MUTE", "Volante: Mudo");
                } else if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == 300) {
                    dispatchSwcCommand("PLAY_PAUSE", "Volante: Play/Pause");
                } else if (code == KeyEvent.KEYCODE_HEADSETHOOK || code == 301) {
                    dispatchSwcCommand("MODE", "Volante: Mode");
                }
            }
        }
    };

    private void registerSwcReceiver() {
        try {
            IntentFilter f = new IntentFilter();
            f.addAction("com.regiscar.action.SWC_COMMAND");
            f.addAction("com.nwd.action.ACTION_SWC_KEY");
            f.addAction("com.microntek.irkeyDown");
            registerReceiver(swcBroadcastReceiver, f);
        } catch (Exception ignored) {}
    }

    private void dispatchSwcCommand(String cmd, String logLabel) {
        if (automationManager != null) automationManager.recordSwcEvent(logLabel);
        if ("NEXT".equals(cmd)) {
            handleAudioNext();
            Toast.makeText(this, "Volante: Próxima ⏭", Toast.LENGTH_SHORT).show();
        } else if ("PREV".equals(cmd)) {
            handleAudioPrev();
            Toast.makeText(this, "Volante: Anterior ⏮", Toast.LENGTH_SHORT).show();
        } else if ("PLAY_PAUSE".equals(cmd)) {
            handleAudioPlayPause();
            Toast.makeText(this, MediaSlotConfig.AUDIO_RADIO.equals(mediaSlots.getAudioMode())
                    ? "Volante: Mudo / Som Rádio" : "Volante: Play / Pause", Toast.LENGTH_SHORT).show();
        } else if ("MUTE".equals(cmd)) {
            toggleMute();
            Toast.makeText(this, nwdIsMuted ? "Volante: Áudio Silenciado 🔇" : "Volante: Áudio Ativado 🔊", Toast.LENGTH_SHORT).show();
        } else if ("VOL_UP".equals(cmd)) {
            adjustVolume(AudioManager.ADJUST_RAISE);
        } else if ("VOL_DOWN".equals(cmd)) {
            adjustVolume(AudioManager.ADJUST_LOWER);
        } else if ("MODE".equals(cmd)) {
            handleSwcModeAction();
        } else if ("VOICE".equals(cmd)) {
            if (automationManager != null && automationManager.isSwcVoiceSummaryEnabled()) {
                speakDriverDashboardSummary();
            }
        }
    }

    private void scheduleStartupAutomationsIfNeeded() {
        if (automationManager == null || !automationManager.shouldRunStartupOnce()) return;

        // 1. Safe Startup Volume (optional)
        final int startVol = automationManager.getStartupVolumeLevel();
        if (startVol > 0 && audioManager != null) {
            try {
                int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, Math.min(max, startVol), 0);
                updateVolumeLabel();
            } catch (Exception ignored) {}
        }

        // 2. Auto-Play Media (optional)
        if (automationManager.isAutoPlayMedia()) {
            uiHandler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (appRegistry != null && appRegistry.isInstalled("com.regiscar.player")) {
                        switchNwdAudioSource((byte) 0);
                        sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PLAY_PAUSE");
                    } else {
                        handleAudioPlayPause();
                    }
                }
            }, 3200);
        }

        // 3. Auto-Launch App after configurable delay (optional)
        final String autoApp = automationManager.getAutoLaunchApp();
        if (!TextUtils.isEmpty(autoApp) && !AutomationManager.AUTO_APP_NONE.equals(autoApp)) {
            int delayMs = automationManager.getStartupDelaySec() * 1000;
            uiHandler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (AutomationManager.AUTO_APP_COCKPIT.equals(autoApp)) {
                        AppRegistry.markUserLaunch();
                startActivity(new Intent(MainActivity.this, CockpitActivity.class));
                    } else if (AutomationManager.AUTO_APP_RADIO.equals(autoApp)) {
                        openRadioApp();
                    } else if (appRegistry != null) {
                        if (AutomationManager.AUTO_APP_PLAYER.equals(autoApp)) switchNwdAudioSource((byte) 0);
                        appRegistry.launchPackage(autoApp);
                    }
                }
            }, delayMs);
        }
    }

    private void handleSwcModeAction() {
        if (automationManager == null) return;
        String act = automationManager.getSwcModeAction();
        if (AutomationManager.SWC_MODE_COCKPIT.equals(act)) {
            startActivity(new Intent(this, CockpitActivity.class));
        } else if (AutomationManager.SWC_MODE_360.equals(act)) {
            appRegistry.launchPackage("com.regiscar.cam360", "com.ivicar.avm");
        } else if (AutomationManager.SWC_MODE_DAY_NIGHT.equals(act)) {
            themeConfig.cycleDayNightMode();
            lastAppliedVisualKey = themeConfig.getEffectiveStateKey();
            buildDashboard();
        } else {
            // Default: cycle audio hub source (Rádio -> Spotify -> YT Music -> MP3)
            String cur = mediaSlots.getAudioMode();
            String next;
            if (MediaSlotConfig.AUDIO_RADIO.equals(cur)) next = MediaSlotConfig.AUDIO_SPOTIFY;
            else if (MediaSlotConfig.AUDIO_SPOTIFY.equals(cur)) next = MediaSlotConfig.AUDIO_YTMUSIC;
            else if (MediaSlotConfig.AUDIO_YTMUSIC.equals(cur)) next = MediaSlotConfig.AUDIO_MP3;
            else next = MediaSlotConfig.AUDIO_RADIO;
            executeRemoteCommand("audio_mode", next);
            Toast.makeText(this, "Volante MODE: " + next.toUpperCase(Locale.US), Toast.LENGTH_SHORT).show();
        }
    }

    private void speakDriverDashboardSummary() {
        if (voiceAssistant == null) return;
        Locale br = new Locale("pt", "BR");
        String hora = new SimpleDateFormat("HH:mm", br).format(new Date());
        StringBuilder sb = new StringBuilder();
        sb.append("Agora são ").append(hora).append(". ");
        if (curSpeedKmh > 0) {
            sb.append("Velocidade atual ").append(curSpeedKmh).append(" quilômetros por hora. ");
        }
        if (obd2Manager != null && obd2Manager.getData().connected) {
            Obd2Manager.ObdData d = obd2Manager.getData();
            sb.append("Motor a ").append(d.coolantTempC).append(" graus e bateria em ")
                    .append(String.format(br, "%.1f", d.batteryVolts).replace('.', ',')).append(" volts. ");
        }
        if (tripStore != null) {
            TripComputerStore.MaintenanceAlertSummary ma = tripStore.computeMaintenanceAlerts();
            if (ma.overdueCount > 0) {
                sb.append("Atenção: você tem ").append(ma.overdueCount).append(" revisão vencida.");
            } else {
                sb.append("Manutenção preventiva em dia.");
            }
        }
        voiceAssistant.speakNow(sb.toString(), true);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_MODERATE) {
            trimLauncherMemoryCaches();
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        trimLauncherMemoryCaches();
    }

    private void trimLauncherMemoryCaches() {
        CarCatalog.clearMemoryCache();
        radioLogoCache.clear();
        try {
            if (miniWebView != null) miniWebView.clearCache(true);
        } catch (Throwable ignored) {}
        try {
            if (navWebView != null) navWebView.clearCache(true);
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(clockTicker);
        uiHandler.removeCallbacks(cloudPollTicker);
        if (tripTracker != null && tripTracker.isActive()) {
            tripTracker.finishCurrentTrip();
        }
        if (remoteServer != null) {
            remoteServer.stop();
        }
        if (audioEqualizerView != null) {
            audioEqualizerView.stop();
            audioEqualizerView = null;
        }
        if (voiceCommandController != null) {
            voiceCommandController.release();
            voiceCommandController = null;
        }
        if (turnSignalCamManager != null) {
            turnSignalCamManager.release();
            turnSignalCamManager = null;
        }
        releaseNavWebView();
        releaseMiniVideoViews();
        try { unregisterReceiver(radioBroadcast); } catch (Exception ignored) {}
        try { unregisterReceiver(playerStateReceiver); } catch (Exception ignored) {}
        try { unregisterReceiver(swcBroadcastReceiver); } catch (Exception ignored) {}
        if (obd2Manager != null) obd2Manager.removeListener(obdHomeListener);
        try { if (locationManager != null) locationManager.removeUpdates(gpsListener); } catch (Exception ignored) {}
        if (isRadioBound) {
            try { if (radioFeature != null) radioFeature.unRegistCallback(radioCallback); } catch (Exception ignored) {}
            try { unbindService(radioConn); } catch (Exception ignored) {}
            isRadioBound = false;
        }
        bg.shutdownNow();
        super.onDestroy();
    }

    private void requestPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT >= 23) {
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                }, 201);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (voiceCommandController != null && requestCode == VoiceCommandController.REQ_MIC_VOICE_CMD) {
            voiceCommandController.onPermissionResult(requestCode, grantResults);
            return;
        }
        startGpsSpeedometer();
        applyCustomWallpaperIfPresent();
        updateRadioWidget();
    }

    private void startGpsSpeedometer() {
        if (locationManager == null) return;
        try {
            if (Build.VERSION.SDK_INT < 23
                    || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                Location last = null;
                if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 1, gpsListener);
                    last = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                }
                if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000, 20, gpsListener);
                    if (last == null) last = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                }
                try {
                    if (locationManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)) {
                        locationManager.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 1500, 2, gpsListener);
                    }
                } catch (Exception ignored) {}
                if (last == null) {
                    try { last = locationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER); } catch (Exception ignored) {}
                }
                if (last != null) {
                    lastGpsLat = last.getLatitude();
                    lastGpsLon = last.getLongitude();
                    if (vehicleTracker != null) {
                        vehicleTracker.updateKnownGps(lastGpsLat, lastGpsLon, 0, last.getBearing(), 0.0, 0L);
                    }
                    if (radarManager != null && (radarManager.isRadarAlertsEnabled() || radarManager.isRoadLimitAlertsEnabled())) {
                        radarManager.fetchNearbyRadarsAsync(lastGpsLat, lastGpsLon, false, null);
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private boolean isAndroidOnlyAudioMode() {
        return getSharedPreferences("regiscar_audio_fix", MODE_PRIVATE).getBoolean("disable_radio_bg", false);
    }

    private void bindRadioService() {
        try {
            if (isAndroidOnlyAudioMode()) {
                // Bench / defective FM chip mode: do NOT bind RadioService; lock MCU audio to Android ARM (0)
                switchNwdAudioSource((byte) 0);
                return;
            }
            if (FytHardwareBridge.isFytPlatform(this)) {
                fytBridge = new FytHardwareBridge(this, new FytHardwareBridge.Listener() {
                    @Override public void onFytRadioUpdate(boolean isAm, int freqRaw, String psName) {
                        curRadioBand = isAm ? (byte) 3 : (byte) 0;
                        curRadioFreqRaw = freqRaw;
                        if (psName != null && !psName.isEmpty()) curRadioPs = psName;
                        updateCenterAudioWidget();
                    }
                });
                fytBridge.start();
                return;
            }
            HeadUnitPlatformDetector.PlatformInfo plat = HeadUnitPlatformDetector.detect(this);
            if (!plat.supportsNwdRadioAidl) {
                return;
            }
            Intent intent = new Intent("com.nwd.radio.service.ACTION_RADIO_SERVICE");
            intent.setComponent(new ComponentName("com.nwd.radio.service", "com.nwd.radio.service.RadioService"));
            bindService(intent, radioConn, Context.BIND_AUTO_CREATE);
        } catch (Exception ignored) {}
    }

    private void registerRadioReceiver() {
        IntentFilter f = new IntentFilter();
        f.addAction("com.nwd.action.ACTION_SEND_RADIO_FREQUENCE");
        f.addAction("com.nwd.action.ACTION_SEND_RADIO_FREQUENCE_NEW");
        f.addAction("com.nwd.action.ACTION_VOLUME_STATE_CHANGE");
        f.addAction("com.nwd.ACTION_MUTE_STATE_CHANGE");
        f.addAction("com.android.action.ACTION_BACKCAR_STATE_CHANGE");
        f.addAction("com.percherry.roundadas.LOOK_AROUND_360_CAN");
        f.addAction("com.regiscar.radio.HOME_FAVS_CHANGED");
        f.addAction(SystemPerformanceMonitor.ACTION_FORCE_MEMORY_TRIM);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction("com.nwd.action.ACTION_ACC_ON");
        f.addAction("com.nwd.action.ACTION_MCU_ACC_ON");
        f.addAction("com.nwd.action.ACTION_MCU_WAKEUP");
        f.addAction("com.nwd.action.ACTION_MCU_SLEEP_EXIT");
        f.addAction("com.nwd.action.ACTION_POWER_ON");
        f.addAction("com.nwd.action.ACTION_KEY_ACC_ON");
        f.addAction("com.nwd.action.ACTION_ACC_STATE_CHANGE");
        registerReceiver(radioBroadcast, f);
        try {
            int muteSetting = Settings.System.getInt(getContentResolver(), "mcu_mute_state", 0);
            nwdIsMuted = (muteSetting == 1);
        } catch (Exception ignored) {}
    }

    private boolean parseBackcarIntent(Intent intent) {
        Bundle b = intent.getExtras();
        if (b == null) return false;
        Object raw = b.get("extra_back_state");
        if (raw == null) raw = b.get("state");
        if (raw instanceof Boolean) return (Boolean) raw;
        if (raw instanceof Byte) return ((Byte) raw) != 0;
        if (raw instanceof Integer) return ((Integer) raw) != 0;
        if (raw instanceof String) {
            String s = ((String) raw).trim();
            return "1".equals(s) || "true".equalsIgnoreCase(s) || "R".equalsIgnoreCase(s);
        }
        return false;
    }

    private void handleNwdReverseGear(boolean engaged) {
        uiHandler.removeCallbacks(reverseReassertTask);
        uiHandler.removeCallbacks(returnHomeAfterReverseTask);
        nwdReverseActive = engaged;
        if (valetManager != null && valetManager.isActive() && !valetManager.isAllowReverseCamEnabled()) {
            return;
        }
        if (automationManager == null || !automationManager.isReverse360Enabled()) return;
        if (appRegistry == null || !appRegistry.isInstalled("com.regiscar.cam360")) return;

        if (engaged) {
            // Immediately dismiss OEM 360 and launch RegisCar 360 + fast re-asserts at +140ms & +480ms
            try { sendBroadcast(new Intent("com.nwd.action.360.activity.out")); } catch (Exception ignored) {}
            launchRegisCar360ForReverse();
            uiHandler.postDelayed(reverseReassertTask, 140);
            uiHandler.postDelayed(reverseReassertTask, 480);
        } else {
            // Tell both OEM 360 and RegisCar 360 to exit, then guarantee return straight to REGISCAR Launcher!
            try { sendBroadcast(new Intent("com.nwd.action.360.activity.out")); } catch (Exception ignored) {}
            try {
                Intent exit = new Intent("com.regiscar.cam360.ACTION_REVERSE_EXIT");
                exit.setPackage("com.regiscar.cam360");
                sendBroadcast(exit);
            } catch (Exception ignored) {}

            int frontDelaySec = automationManager.getReverseExitFrontDelaySec();
            long homeDelayMs = (frontDelaySec > 0) ? (frontDelaySec * 1000L + 150L) : 120L;
            uiHandler.postDelayed(returnHomeAfterReverseTask, homeDelayMs);
            // Second safety check to beat OEM 360 post-reverse front screen!
            uiHandler.postDelayed(returnHomeAfterReverseTask, homeDelayMs + 480L);
        }
    }

    private void bringLauncherToFrontAfterReverse() {
        try {
            Intent home = new Intent(this, MainActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(home);
        } catch (Exception ignored) {}
    }

    private void launchRegisCar360ForReverse() {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName("com.regiscar.cam360", "com.regiscar.cam360.MainActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            i.putExtra("extra_reverse_trigger", true);
            startActivity(i);
            overridePendingTransition(0, 0);
        } catch (Exception ignored) {}
    }

    private void refreshWeatherAsync() {
        final Double latSnap = lastGpsLat;
        final Double lonSnap = lastGpsLon;
        bg.execute(new Runnable() {
            @Override
            public void run() {
                final WeatherService.WeatherInfo info = WeatherService.fetchCurrentWeather(latSnap, lonSnap);
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (lastGpsLat == null && (Math.abs(info.lat) > 0.001 || Math.abs(info.lon) > 0.001)) {
                            lastGpsLat = info.lat;
                            lastGpsLon = info.lon;
                        }
                        if (info.tempC != Integer.MIN_VALUE) {
                            String sym = TextUtils.isEmpty(info.iconSymbol) ? "" : (info.iconSymbol + " ");
                            String city = TextUtils.isEmpty(info.city) ? info.condition : info.city;
                            weatherDisplay = sym + info.tempC + "°C • " + city;
                            centerWeatherMain = sym + info.tempC + "°C • " + city;
                            StringBuilder sb = new StringBuilder();
                            sb.append(info.condition);
                            if (info.humidity >= 0) sb.append(" • Umid ").append(info.humidity).append("%");
                            if (!TextUtils.isEmpty(info.source)) sb.append(" • ").append(info.source);
                            centerWeatherSub = sb.toString();
                        } else {
                            weatherDisplay = "Clima offline";
                            centerWeatherMain = "Clima offline";
                            centerWeatherSub = "Toque para atualizar";
                        }
                        if (tvWeather != null) tvWeather.setText(weatherDisplay);
                        if (tvCenterWeatherMain != null) tvCenterWeatherMain.setText(centerWeatherMain);
                        if (tvCenterWeatherSub != null) tvCenterWeatherSub.setText(centerWeatherSub);
                    }
                });
            }
        });
    }

    private void updateNavTurnBanner() {
        if (navTurnBanner == null || tvNavTurnTitle == null || tvNavTurnSub == null) return;
        MediaMonitorService.NavState ns = MediaMonitorService.getActiveNavigation();
        if (ns == null || (TextUtils.isEmpty(ns.title) && TextUtils.isEmpty(ns.subtitle))) {
            navTurnBanner.setVisibility(View.GONE);
            return;
        }
        String hdr = "🧭 " + ns.appName + (TextUtils.isEmpty(ns.title) ? "" : (" • " + ns.title));
        tvNavTurnTitle.setText(hdr);
        if (!TextUtils.isEmpty(ns.subtitle)) {
            tvNavTurnSub.setText(ns.subtitle);
            tvNavTurnSub.setVisibility(View.VISIBLE);
        } else {
            tvNavTurnSub.setVisibility(View.GONE);
        }
        navTurnBanner.setVisibility(View.VISIBLE);
        navTurnBanner.bringToFront();
    }

    private void updateClock() {
        Date now = new Date();
        Locale br = new Locale("pt", "BR");
        SimpleDateFormat tf = new SimpleDateFormat("HH:mm", br);
        SimpleDateFormat tfs = new SimpleDateFormat("HH:mm:ss", br);
        SimpleDateFormat df = new SimpleDateFormat("EEE, dd MMM", br);
        String hm = tf.format(now);
        String hms = tfs.format(now);
        String dt = df.format(now).toUpperCase(br);
        if (tvClock != null) tvClock.setText(hm);
        if (tvDate != null) tvDate.setText(dt);
        if (tvCenterClock != null) tvCenterClock.setText(hms);
        if (tvCenterDate != null) tvCenterDate.setText(dt);
        if (tvValetClock != null) tvValetClock.setText(hm + " • " + dt);
        if (valetManager != null && valetManager.isActive()) {
            refreshValetLockoutFeedback();
        }
    }

    private void updateVolumeLabel() {
        if (ivDolphinMuteBtn != null) {
            ivDolphinMuteBtn.setImageResource(nwdIsMuted ? R.drawable.ic_float_mute : R.drawable.ic_float_unmute);
            ivDolphinMuteBtn.setBackground(makeRounded(
                    nwdIsMuted ? Color.parseColor("#66FFB74D") : Color.parseColor("#AA132845"),
                    Color.parseColor("#5500D4FF"), 12, 1));
        }
        if (tvVolumeLabel == null) return;
        String volStr = "";
        if (nwdCurVolume >= 0) {
            volStr = nwdIsMuted ? ("Mudo • Vol " + nwdCurVolume) : ("Vol " + nwdCurVolume);
        } else if (audioManager != null) {
            int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            volStr = nwdIsMuted ? ("Mudo • Vol " + cur + "/" + max) : ("Vol " + cur + "/" + max);
        }
        remoteVolumeText = volStr;
        tvVolumeLabel.setText(volStr);
        if (btnMuteCtrl != null) {
            btnMuteCtrl.setText(nwdIsMuted ? "Ativar Som" : "Mudo");
        }
    }

    private boolean isNwdHeadUnit() {
        return appRegistry != null && (appRegistry.isInstalled("com.nwd.volumeview")
                || appRegistry.isInstalled("com.nwd.radio")
                || appRegistry.isInstalled("com.nwd.audioset"));
    }

    private void adjustVolume(int direction) {
        // 1. Native K4811 NWD MCU hardware volume broadcast (exact protocol from NWD Launcher BaseInterface)
        try {
            if (direction == AudioManager.ADJUST_RAISE) {
                nwdIsMuted = false;
                Intent unmute = new Intent("com.nwd.action.ACTION_SET_MUTE");
                unmute.putExtra("extra_mute", false);
                sendBroadcast(unmute);
            }
            Intent nwd = new Intent("com.nwd.action.ACTION_KEY_VALUE");
            nwd.putExtra("extra_key_type", (byte) 0);
            nwd.putExtra("extra_key_value", (byte) (direction == AudioManager.ADJUST_RAISE ? 14 : 15));
            sendBroadcast(nwd);
        } catch (Exception ignored) {}

        // 2. Also adjust Android STREAM_MUSIC with native UI bar
        if (audioManager != null) {
            try {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
            } catch (Exception ignored) {}
        }
        updateVolumeLabel();
        updateAudioEqStateOnly();
    }

    private void toggleMute() {
        nwdIsMuted = !nwdIsMuted;
        // 1. Native K4811 NWD MCU hardware mute broadcast (exact protocol from KernelUtils.requestSetMute)
        try {
            Intent nwd = new Intent("com.nwd.action.ACTION_SET_MUTE");
            nwd.putExtra("extra_mute", nwdIsMuted);
            sendBroadcast(nwd);
        } catch (Exception ignored) {}

        // 2. Also toggle Android STREAM_MUSIC mute
        if (audioManager != null) {
            try {
                if (Build.VERSION.SDK_INT >= 23) {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            nwdIsMuted ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE,
                            AudioManager.FLAG_SHOW_UI);
                } else {
                    audioManager.setStreamMute(AudioManager.STREAM_MUSIC, nwdIsMuted);
                }
            } catch (Exception ignored) {}
        }
        updateVolumeLabel();
        updateAudioEqStateOnly();
    }

    private void updateRadioWidget() {
        updateCenterAudioWidget();
    }

    private void autoSyncActiveAudioModeFromPlayback() {
        if (mediaSlots == null) return;
        if (SystemClock.elapsedRealtime() < manualAudioSwitchUntilMs) return;
        String detected = null;
        try {
            if (rpPlaying) {
                detected = MediaSlotConfig.AUDIO_MP3;
            } else {
                MediaMonitorService.NowPlaying any = MediaMonitorService.querySession(this, "");
                boolean sysMusic = (audioManager != null && audioManager.isMusicActive());
                if (any != null && any.hasActiveSession && (any.isPlaying || sysMusic)) {
                    String p = any.packageName != null ? any.packageName.toLowerCase(Locale.US) : "";
                    if (p.contains("spotify")) {
                        detected = MediaSlotConfig.AUDIO_SPOTIFY;
                    } else if (p.contains("youtube.music") || p.contains("ytmusic")) {
                        detected = MediaSlotConfig.AUDIO_YTMUSIC;
                    } else if (p.contains("regiscar.player")) {
                        detected = MediaSlotConfig.AUDIO_MP3;
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (detected != null && !detected.equals(mediaSlots.getAudioMode())) {
            mediaSlots.setAudioMode(detected);
            refreshDolphinFooterHighlights();
        }
    }

    private void refreshDolphinFooterHighlights() {
        if (mediaSlots == null || dolphinFooterPills.isEmpty()) return;
        String curAudio = mediaSlots.getAudioMode();
        int cyan = Color.parseColor("#00E5FF");
        int green = Color.parseColor("#2EE59D");
        int glassBg = Color.parseColor("#66051833");
        int glassStroke = Color.parseColor("#7700D4FF");
        int n = Math.min(dolphinFooterPills.size(), dolphinFooterDefs.size());
        for (int i = 0; i < n; i++) {
            TextView p = dolphinFooterPills.get(i);
            DolphinShortcutConfig.ShortcutDef def = dolphinFooterDefs.get(i);
            if (p == null || def == null) continue;
            boolean sel = ("radio".equals(def.id) && MediaSlotConfig.AUDIO_RADIO.equals(curAudio))
                    || ("spotify".equals(def.id) && MediaSlotConfig.AUDIO_SPOTIFY.equals(curAudio))
                    || ("ytmusic".equals(def.id) && MediaSlotConfig.AUDIO_YTMUSIC.equals(curAudio))
                    || ("music".equals(def.id) && MediaSlotConfig.AUDIO_MP3.equals(curAudio));
            p.setTextColor(sel ? Color.parseColor("#041022") : Color.parseColor("#CBE4FA"));
            p.setBackground(makeRounded(sel ? green : glassBg, sel ? cyan : glassStroke, 18, 1));
        }
    }

    private void updateCenterAudioWidget() {
        if (tvRadioFreq == null || mediaSlots == null) return;
        autoSyncActiveAudioModeFromPlayback();
        refreshDolphinFooterHighlights();
        String mode = mediaSlots.getAudioMode();

        if (MediaSlotConfig.AUDIO_RADIO.equals(mode)) {
            if (radioFavLeftCol != null) radioFavLeftCol.setVisibility(View.VISIBLE);
            if (radioFavRightCol != null) radioFavRightCol.setVisibility(View.VISIBLE);

            boolean am = curRadioBand >= 3;
            String freqDisp;
            if (am) {
                freqDisp = String.valueOf(curRadioFreqRaw);
            } else {
                int scale = (curRadioFreqRaw > 20000) ? 1000 : 100;
                freqDisp = String.format(Locale.US, "%.1f", curRadioFreqRaw / (double) scale);
            }
            String radioTitle = freqDisp + (am ? " kHz" : " MHz");
            String radioSub = !TextUtils.isEmpty(curRadioPs) ? curRadioPs : (am ? "RegisCar Rádio AM" : "RegisCar Rádio FM");
            tvRadioFreq.setText(radioTitle);
            tvRadioStation.setText(radioSub);
            remoteAudioTitle = radioTitle;
            remoteAudioSub = radioSub;
            if (tvAudioPermHint != null) tvAudioPermHint.setVisibility(View.GONE);
            if (btnAudioPlayPause != null && !SkinConfig.isPioneerDolphin(this) && !SkinConfig.isGaragemViva(this)) btnAudioPlayPause.setVisibility(View.GONE);
            if (btnAudioCenter != null) btnAudioCenter.setText("Abrir Rádio");
            if (tvDolphinSourcePill != null) tvDolphinSourcePill.setText("📻 " + (am ? "AM " : "FM ") + radioTitle + "  ●");

            syncHomeRadioFavoritesIfNeeded(am, freqDisp);

            if (ivRadioLogo != null && tvRadioPlaceholder != null) {
                String logoKey = (am ? "AM_" : "FM_") + freqDisp;
                Bitmap bmp = loadRadioLogoCached(logoKey);
                if (bmp != null) {
                    ivRadioLogo.setImageBitmap(bmp);
                    ivRadioLogo.setVisibility(View.VISIBLE);
                    tvRadioPlaceholder.setVisibility(View.GONE);
                    syncAudioEqualizerOverlayInfo(radioTitle, radioSub, true, true);
                    return;
                }
                ivRadioLogo.setVisibility(View.GONE);
                tvRadioPlaceholder.setText(freqDisp + "\n" + (am ? "AM" : "FM"));
                tvRadioPlaceholder.setVisibility(View.VISIBLE);
            }
            syncAudioEqualizerOverlayInfo(radioTitle, radioSub, true, true);
            return;
        }

        if (radioFavLeftCol != null) radioFavLeftCol.setVisibility(View.GONE);
        if (radioFavRightCol != null) radioFavRightCol.setVisibility(View.GONE);

        // Audio app mode (Spotify, YouTube Music, MP3, or Custom Audio App)
        String pkg = mediaSlots.getPreferredAudioPackage();
        String friendly = getAudioModeFriendlyName(mode, pkg);

        // Direct live integration with RegisCar Player (no Notification Access needed!)
        if (MediaSlotConfig.AUDIO_MP3.equals(mode) && appRegistry.isInstalled("com.regiscar.player")) {
            if (TextUtils.isEmpty(rpTitle)) loadRegisCarPlayerStateFromDisk();

            if (btnAudioPlayPause != null) {
                btnAudioPlayPause.setVisibility(View.VISIBLE);
                btnAudioPlayPause.setText(rpPlaying ? "⏸" : "▶");
            }
            if (ivVivaPlayPause != null) {
                ivVivaPlayPause.setImageResource(rpPlaying ? R.drawable.ic_viva_pause : R.drawable.ic_viva_play);
            }
            if (btnAudioCenter != null) {
                btnAudioCenter.setText("Abrir Player");
            }
            if (tvAudioPermHint != null) {
                tvAudioPermHint.setVisibility(View.GONE);
            }

            if (!TextUtils.isEmpty(rpTitle)) {
                tvRadioFreq.setText(rpTitle);
                String sub = !TextUtils.isEmpty(rpArtist) ? rpArtist : "RegisCar Player";
                if (!TextUtils.isEmpty(rpFolder)) sub = sub + "  •  " + rpFolder;
                String fullSub = (rpPlaying ? "▶ " : "⏸ ") + sub;
                tvRadioStation.setText(fullSub);
                remoteAudioTitle = rpTitle;
                remoteAudioSub = fullSub;
            } else {
                tvRadioFreq.setText("RegisCar Player");
                tvRadioStation.setText("Toque em ▶ ou Abrir Player para tocar MP3/USB");
                remoteAudioTitle = "RegisCar Player";
                remoteAudioSub = "Pronto para tocar MP3/USB";
            }

            if (tvDolphinSourcePill != null) tvDolphinSourcePill.setText("🎵 MP3 • RegisCar Player  ●");
            if (ivRadioLogo != null && tvRadioPlaceholder != null) {
                Bitmap art = getRegisCarPlayerArtwork();
                if (art != null) {
                    ivRadioLogo.setImageBitmap(art);
                    ivRadioLogo.setVisibility(View.VISIBLE);
                    tvRadioPlaceholder.setVisibility(View.GONE);
                } else {
                    Drawable appIcon = appRegistry.getAppIcon("com.regiscar.player");
                    if (appIcon != null) {
                        ivRadioLogo.setImageDrawable(appIcon);
                        ivRadioLogo.setVisibility(View.VISIBLE);
                        tvRadioPlaceholder.setVisibility(View.GONE);
                    } else {
                        ivRadioLogo.setVisibility(View.GONE);
                        tvRadioPlaceholder.setText("MP3");
                        tvRadioPlaceholder.setVisibility(View.VISIBLE);
                    }
                }
            }
            syncAudioEqualizerOverlayInfo(remoteAudioTitle, remoteAudioSub, rpPlaying, false);
            return;
        }

        MediaMonitorService.NowPlaying np = MediaMonitorService.querySession(this, pkg);
        if (!np.hasActiveSession) {
            // Also check any active audio session if specific package isn't reporting
            MediaMonitorService.NowPlaying any = MediaMonitorService.querySession(this, "");
            if (any.hasActiveSession && !isLikelyVideoPackage(any.packageName)) {
                np = any;
            }
        }

        if (btnAudioPlayPause != null) {
            btnAudioPlayPause.setVisibility(View.VISIBLE);
            btnAudioPlayPause.setText(np.isPlaying ? "⏸" : "▶");
        }
        if (ivVivaPlayPause != null) {
            ivVivaPlayPause.setImageResource(np.isPlaying ? R.drawable.ic_viva_pause : R.drawable.ic_viva_play);
        }
        if (btnAudioCenter != null) {
            btnAudioCenter.setText("Abrir " + friendly);
        }

        if (np.hasActiveSession && !TextUtils.isEmpty(np.title)) {
            tvRadioFreq.setText(np.title);
            String subTxt = !TextUtils.isEmpty(np.artist) ? np.artist : friendly;
            tvRadioStation.setText(subTxt);
            remoteAudioTitle = np.title;
            remoteAudioSub = subTxt;
        } else {
            tvRadioFreq.setText(friendly);
            String idleTxt = MediaMonitorService.isNotificationAccessEnabled(this)
                    ? "Toque em ▶ ou Abrir para reproduzir"
                    : "Controles ativos • toque abaixo para capas";
            tvRadioStation.setText(idleTxt);
            remoteAudioTitle = friendly;
            remoteAudioSub = idleTxt;
        }

        if (tvAudioPermHint != null) {
            boolean needPerm = !MediaMonitorService.isNotificationAccessEnabled(this);
            tvAudioPermHint.setVisibility(needPerm ? View.VISIBLE : View.GONE);
        }

        if (tvDolphinSourcePill != null) tvDolphinSourcePill.setText("🎵 " + friendly + "  ●");
        if (ivRadioLogo != null && tvRadioPlaceholder != null) {
            if (np.artwork != null) {
                ivRadioLogo.setImageBitmap(np.artwork);
                ivRadioLogo.setVisibility(View.VISIBLE);
                tvRadioPlaceholder.setVisibility(View.GONE);
            } else {
                Drawable appIcon = !TextUtils.isEmpty(pkg) ? appRegistry.getAppIcon(pkg) : null;
                if (appIcon != null) {
                    ivRadioLogo.setImageDrawable(appIcon);
                    ivRadioLogo.setVisibility(View.VISIBLE);
                    tvRadioPlaceholder.setVisibility(View.GONE);
                } else {
                    ivRadioLogo.setVisibility(View.GONE);
                    tvRadioPlaceholder.setText(friendly);
                    tvRadioPlaceholder.setVisibility(View.VISIBLE);
                }
            }
        }
        syncAudioEqualizerOverlayInfo(remoteAudioTitle, remoteAudioSub, np.isPlaying, false);
    }

    private String getAudioModeFriendlyName(String mode, String pkg) {
        if (MediaSlotConfig.AUDIO_SPOTIFY.equals(mode)) return "Spotify";
        if (MediaSlotConfig.AUDIO_YTMUSIC.equals(mode)) return "YT Music";
        if (MediaSlotConfig.AUDIO_MP3.equals(mode)) return "MP3";
        if (MediaSlotConfig.AUDIO_CUSTOM.equals(mode) && !TextUtils.isEmpty(pkg)) {
            return appRegistry.getAppLabel(pkg);
        }
        return "Rádio";
    }

    private boolean isLikelyVideoPackage(String pkg) {
        if (TextUtils.isEmpty(pkg)) return false;
        String p = pkg.toLowerCase(Locale.US);
        return p.contains("youtube") && !p.contains("music")
                || p.contains("netflix") || p.contains("globo") || p.contains("sbt")
                || p.contains("tv") || p.contains("video") || p.contains("disney")
                || p.contains("prime") || p.contains("hbo") || p.contains("max");
    }

    private void checkUpdateSilently() {
        if (updateManager == null) return;
        bg.execute(new Runnable() {
            @Override
            public void run() {
                int updatesFound = 0;
                String singleTag = "";
                for (UpdateManager.AppTarget t : UpdateManager.ALL_TARGETS) {
                    String inst = updateManager.getInstalledVersionForPackage(t.packageName);
                    if (inst.isEmpty()) continue;
                    List<UpdateManager.ReleaseInfo> rels = updateManager.fetchReleasesForTarget(t);
                    if (rels != null && !rels.isEmpty() && rels.get(0).compareToInstalled > 0) {
                        updatesFound++;
                        singleTag = rels.get(0).tagName;
                    }
                }
                if (updatesFound > 0) {
                    availableUpdateTag = (updatesFound == 1) ? singleTag : (updatesFound + " Novas");
                    uiHandler.post(new Runnable() {
                        @Override public void run() { refreshConfigUpdateBadge(); }
                    });
                }
            }
        });
    }

    private void refreshConfigUpdateBadge() {
        boolean hasUpd = availableUpdateTag != null && !availableUpdateTag.isEmpty();
        if (tvUpdatesBtn != null) {
            if (hasUpd) {
                tvUpdatesBtn.setText("Atualizar • " + availableUpdateTag);
                tvUpdatesBtn.setTextColor(Color.parseColor("#2EE59D"));
                tvUpdatesBtn.setBackground(makeRounded(Color.parseColor("#0F2D24"), Color.parseColor("#2EE59D"), 14, 1));
            } else {
                tvUpdatesBtn.setText("Atualizar");
                tvUpdatesBtn.setTextColor(palette.accent);
                tvUpdatesBtn.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 14, 1));
            }
        }
        if (tvConfigBtn != null) {
            tvConfigBtn.setText("Config.");
            tvConfigBtn.setTextColor(palette.textPrimary);
            tvConfigBtn.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 14, 1));
        }
    }

    private void applyCustomWallpaperIfPresent() {
        if (rootLayout == null) return;
        // Preserve transparent root over HD ocean / animated Viva backdrop!
        if (SkinConfig.isPioneerDolphin(this) || SkinConfig.isGaragemViva(this)) {
            rootLayout.setBackgroundColor(Color.TRANSPARENT);
            return;
        }
        // In Daylight High-Contrast mode, always keep the clean bright background for maximum sunlight readability
        if (palette != null && palette.isLight) {
            rootLayout.setBackgroundColor(palette.bg);
            return;
        }
        String preset = (themeConfig != null) ? themeConfig.getWallpaperPreset() : "theme";
        if ("custom".equals(preset)) {
            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            File[] files = new File[]{new File(dir, "wallpaper.jpg"), new File(dir, "wallpaper.png")};
            int reqW = Math.min(1280, Math.max(720, getResources().getDisplayMetrics().widthPixels));
            int reqH = Math.min(1280, Math.max(720, getResources().getDisplayMetrics().heightPixels));
            for (File f : files) {
                if (f.exists() && f.length() > 1024) {
                    Bitmap bmp = decodeSampledWallpaper(f.getAbsolutePath(), reqW, reqH);
                    if (bmp != null) {
                        rootLayout.setBackground(new BitmapDrawable(getResources(), bmp));
                        return;
                    }
                }
            }
        } else if ("midnight_blue".equals(preset)) {
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.parseColor("#071830"), Color.parseColor("#0B2447"), Color.parseColor("#050A14")});
            rootLayout.setBackground(gd);
            return;
        } else if ("carbon".equals(preset)) {
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.parseColor("#1A1E26"), Color.parseColor("#0E1117"), Color.parseColor("#080A0E")});
            rootLayout.setBackground(gd);
            return;
        } else if ("aurora_neon".equals(preset)) {
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.parseColor("#07222B"), Color.parseColor("#161130"), Color.parseColor("#080B12")});
            rootLayout.setBackground(gd);
            return;
        }
        rootLayout.setBackgroundColor(palette.bg);
    }

    private static Bitmap decodeSampledWallpaper(String path, int reqW, int reqH) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int sample = 1;
            while ((o.outWidth / sample) > reqW * 2 || (o.outHeight / sample) > reqH * 2) {
                sample *= 2;
            }
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(path, o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String getInstalledShortVersion() {
        try {
            String vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (vn != null && !vn.trim().isEmpty()) {
                String clean = vn.trim();
                String[] parts = clean.split("\\.");
                if (parts.length >= 2) {
                    return parts[0] + "." + parts[1];
                }
                return clean;
            }
        } catch (Exception ignored) {}
        return "4.12";
    }

    private void buildGaragemVivaDashboard() {
        // Reset classic/dolphin-only references cleanly
        leftContentFrame = null; leftActionRow = null; leftTabsRow = null;
        carRoadView = null; speedoView = null; dockRow = null;
        radioFavLeftCol = null; radioFavRightCol = null; nowPlayingRow = null;
        audioEqOverlay = null; audioEqualizerView = null; audioTabsRow = null;
        ivRadioLogo = null; tvRadioPlaceholder = null; tvAudioPermHint = null;
        tvThemeBtn = null; tvUpdatesBtn = null; tvConfigBtn = null; tvQrBtn = null;
        tvValetBtn = null; tvCloudTopBtn = null; driverProfilePill = null;
        tvTripBannerText = null; tvBordoPill = null; tvLeftHeaderTitle = null;
        tvLeftHeaderBtn = null; tvSpeedValue = null; tvSpeedUnit = null;
        tvCarNameBadge = null; tvNavSpeedBadge = null; navTurnBanner = null;
        tvNavTurnTitle = null; tvNavTurnSub = null; tvDolphinPresetPill = null;
        tvDolphinSourcePill = null; ivDolphinMuteBtn = null; tvVolumeLabel = null;

        final boolean isPort = ScreenOrientationHelper.isPortrait(this);
        final String curScene = SkinConfig.getVivaScene(this);
        final int accent = SkinConfig.SCENE_NEON.equals(curScene) ? Color.parseColor("#FF2E93")
                : (SkinConfig.SCENE_SUNSET.equals(curScene) ? Color.parseColor("#FF8A3D")
                : (SkinConfig.SCENE_AURORA.equals(curScene) ? Color.parseColor("#2EE59D")
                : Color.parseColor("#3B82F6")));
        final int accentLight = SkinConfig.SCENE_NEON.equals(curScene) ? Color.parseColor("#F472B6")
                : (SkinConfig.SCENE_SUNSET.equals(curScene) ? Color.parseColor("#FDBA74")
                : (SkinConfig.SCENE_AURORA.equals(curScene) ? Color.parseColor("#5EEAD4")
                : Color.parseColor("#60A5FA")));
        final int panelBg = Color.parseColor("#880C1320");
        final int panelStroke = Color.parseColor("#334155");

        FrameLayout homeFrame = new FrameLayout(this);
        homeFrame.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 1. Sporty Dark Studio Backdrop with Horizontal Light Beam
        vivaBackdropView = new VivaGarageBackdropView(this);
        vivaBackdropView.setScene(curScene);
        vivaBackdropView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        homeFrame.addView(vivaBackdropView);

        // 2. Main Sporty Foreground Layout
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setPadding(dp(18), dp(10), dp(18), dp(8));
        rootLayout.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Obd2Manager.ObdData obd = (obd2Manager != null) ? obd2Manager.getData() : null;
        boolean obdOn = (obd != null && obd.connected);

        // --- TOP ROW: Circular OBD2 Gauges (Left) | Giant Clock & Date (Center) | Weather + Circular OBD2 (Right) ---
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, isPort ? dp(74) : dp(96)));

        // Left: Motor °C + Battery V + Viagem card
        LinearLayout topLeft = new LinearLayout(this);
        topLeft.setOrientation(LinearLayout.HORIZONTAL);
        topLeft.setGravity(Gravity.CENTER_VERTICAL);
        topLeft.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f));

        int gSz = isPort ? dp(58) : dp(76);
        gVivaMotor = new CircularObdGaugeView(this);
        gVivaMotor.setGaugeData(obdOn ? String.valueOf(obd.coolantTempC) : "90", "°C", "MOTOR",
                obdOn ? (obd.coolantTempC / 130f) : 0.68f, accentLight);
        gVivaMotor.setLayoutParams(new LinearLayout.LayoutParams(gSz, gSz));
        gVivaMotor.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_OBD2); } });
        topLeft.addView(gVivaMotor);

        gVivaBatt = new CircularObdGaugeView(this);
        gVivaBatt.setGaugeData(obdOn ? String.format(Locale.US, "%.1f", obd.batteryVolts) : "14.1", "V", "BATERIA",
                obdOn ? ((float) obd.batteryVolts / 16f) : 0.85f, accentLight);
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(gSz, gSz);
        gbLp.leftMargin = dp(8);
        gVivaBatt.setLayoutParams(gbLp);
        gVivaBatt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_OBD2); } });
        topLeft.addView(gVivaBatt);

        if (!isPort) {
            LinearLayout tripCard = new LinearLayout(this);
            tripCard.setOrientation(LinearLayout.VERTICAL);
            tripCard.setGravity(Gravity.CENTER);
            tripCard.setPadding(dp(12), dp(6), dp(12), dp(6));
            tripCard.setBackground(makeRounded(panelBg, panelStroke, 10, 1));
            LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(68));
            tcLp.leftMargin = dp(10);
            tripCard.setLayoutParams(tcLp);

            TextView tHdr = new TextView(this);
            tHdr.setText("VIAGEM");
            tHdr.setTextColor(Color.parseColor("#94A3B8"));
            tHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            tHdr.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            tripCard.addView(tHdr);

            tvVivaTripVal = new TextView(this);
            tvVivaTripVal.setText("13,5 KM/L");
            tvVivaTripVal.setTextColor(Color.WHITE);
            tvVivaTripVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tvVivaTripVal.setTypeface(null, Typeface.BOLD);
            tripCard.addView(tvVivaTripVal);

            TextView tSub = new TextView(this);
            tSub.setText("Computador de Bordo");
            tSub.setTextColor(Color.parseColor("#64748B"));
            tSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
            tripCard.addView(tSub);
            tripCard.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_REPORTS); } });
            topLeft.addView(tripCard);
        }
        topRow.addView(topLeft);

        // Center: Giant Clock + Date
        LinearLayout topCenter = new LinearLayout(this);
        topCenter.setOrientation(LinearLayout.VERTICAL);
        topCenter.setGravity(Gravity.CENTER);
        topCenter.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        tvClock = new TextView(this);
        tvClock.setTextColor(Color.WHITE);
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 30 : 38);
        tvClock.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        tvClock.setGravity(Gravity.CENTER);
        topCenter.addView(tvClock);

        tvDate = new TextView(this);
        tvDate.setTextColor(Color.parseColor("#CBD5E1"));
        tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvDate.setGravity(Gravity.CENTER);
        topCenter.addView(tvDate);
        topRow.addView(topCenter);

        // Right: Admissão + Carga circular gauges + Weather + Quick Scene/Skin switch
        LinearLayout topRight = new LinearLayout(this);
        topRight.setOrientation(LinearLayout.HORIZONTAL);
        topRight.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        topRight.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f));

        if (!isPort) {
            gVivaIntake = new CircularObdGaugeView(this);
            gVivaIntake.setGaugeData(obdOn ? String.valueOf(Math.max(18, obd.coolantTempC - 55)) : "31", "°C", "ADMISSÃO",
                    0.42f, accentLight);
            gVivaIntake.setLayoutParams(new LinearLayout.LayoutParams(gSz, gSz));
            gVivaIntake.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_OBD2); } });
            topRight.addView(gVivaIntake);

            gVivaLoad = new CircularObdGaugeView(this);
            int loadPct = obdOn ? Math.min(100, Math.max(8, obd.rpm / 65)) : 40;
            gVivaLoad.setGaugeData(String.valueOf(loadPct), "%", "CARGA", loadPct / 100f, accentLight);
            LinearLayout.LayoutParams glLp = new LinearLayout.LayoutParams(gSz, gSz);
            glLp.leftMargin = dp(8);
            gVivaLoad.setLayoutParams(glLp);
            gVivaLoad.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_OBD2); } });
            topRight.addView(gVivaLoad);
        }

        LinearLayout wxCol = new LinearLayout(this);
        wxCol.setOrientation(LinearLayout.VERTICAL);
        wxCol.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.leftMargin = dp(12);
        wxCol.setLayoutParams(wlp);

        tvWeather = new TextView(this);
        tvWeather.setText(weatherDisplay);
        tvWeather.setTextColor(Color.WHITE);
        tvWeather.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvWeather.setTypeface(null, Typeface.BOLD);
        tvWeather.setSingleLine(true);
        wxCol.addView(tvWeather);

        LinearLayout tinyBtns = new LinearLayout(this);
        tinyBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.topMargin = dp(4);
        tinyBtns.setLayoutParams(tbLp);

        TextView bScene = makeVivaTopPill("🌌", panelBg, panelStroke, Color.WHITE);
        bScene.setPadding(dp(8), dp(4), dp(8), dp(4));
        bScene.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { SkinConfig.cycleVivaScene(MainActivity.this); buildDashboard(); }
        });
        tinyBtns.addView(bScene);

        TextView bSkin = makeVivaTopPill("🎨 Skin", panelBg, accentLight, accentLight);
        bSkin.setPadding(dp(8), dp(4), dp(8), dp(4));
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        skLp.leftMargin = dp(5);
        bSkin.setLayoutParams(skLp);
        bSkin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SkinConfig.toggleSkin(MainActivity.this);
                lastAppliedSkin = SkinConfig.getActiveSkin(MainActivity.this);
                buildDashboard();
            }
        });
        tinyBtns.addView(bSkin);
        wxCol.addView(tinyBtns);
        topRight.addView(wxCol);
        topRow.addView(topRight);
        rootLayout.addView(topRow);

        // --- CENTER STAGE: SPEED & CONSUMPTION (LEFT, optional) | WIDE 3/4 CAR (CENTER) | COLORFUL LED EQUALIZER (RIGHT) ---
        LinearLayout stage = new LinearLayout(this);
        stage.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        stage.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        stLp.topMargin = dp(2);
        stLp.bottomMargin = dp(6);
        stage.setLayoutParams(stLp);

        boolean showVivaTelemetry = SkinConfig.isVivaShowTelemetry(this);
        if (showVivaTelemetry) {
            // Left Combined Sporty Speed + Trip Computer Consumption Card
            LinearLayout speedCard = new LinearLayout(this);
            speedCard.setOrientation(LinearLayout.VERTICAL);
            speedCard.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            speedCard.setPadding(dp(14), dp(10), dp(14), dp(10));
            speedCard.setBackground(makeRounded(panelBg, Color.parseColor("#243B5C"), 14, 1));
            speedCard.setLayoutParams(isPort
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96))
                    : new LinearLayout.LayoutParams(dp(224), dp(224)));

            TextView tSpdHdr = new TextView(this);
            tSpdHdr.setText("VELOCIDADE");
            tSpdHdr.setTextColor(Color.parseColor("#94A3B8"));
            tSpdHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            tSpdHdr.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            speedCard.addView(tSpdHdr);

            LinearLayout spdNumRow = new LinearLayout(this);
            spdNumRow.setOrientation(LinearLayout.HORIZONTAL);
            spdNumRow.setGravity(Gravity.BOTTOM);
            int spdVal = (obdOn && obd.speedKmh > 0) ? obd.speedKmh : curSpeedKmh;
            tvVivaSpeed = new TextView(this);
            tvVivaSpeed.setText(String.valueOf(spdVal));
            tvVivaSpeed.setTextColor(Color.WHITE);
            tvVivaSpeed.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 30 : 42);
            tvVivaSpeed.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
            spdNumRow.addView(tvVivaSpeed);

            TextView tKmh = new TextView(this);
            tKmh.setText(" KM/H");
            tKmh.setTextColor(Color.parseColor("#94A3B8"));
            tKmh.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tKmh.setTypeface(null, Typeface.BOLD);
            tKmh.setPadding(0, 0, 0, dp(6));
            spdNumRow.addView(tKmh);
            speedCard.addView(spdNumRow);

            tvVivaRpm = new TextView(this);
            tvVivaRpm.setText((obdOn ? obd.rpm : 0) + " RPM");
            tvVivaRpm.setTextColor(accentLight);
            tvVivaRpm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            tvVivaRpm.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            speedCard.addView(tvVivaRpm);

            View sep = new View(this);
            sep.setBackgroundColor(Color.parseColor("#334155"));
            LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            sepLp.topMargin = dp(8);
            sepLp.bottomMargin = dp(8);
            sep.setLayoutParams(sepLp);
            speedCard.addView(sep);

            TextView tConsHdr = new TextView(this);
            tConsHdr.setText("CONSUMO BORDO");
            tConsHdr.setTextColor(Color.parseColor("#94A3B8"));
            tConsHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            tConsHdr.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            speedCard.addView(tConsHdr);

            LinearLayout consRow = new LinearLayout(this);
            consRow.setOrientation(LinearLayout.HORIZONTAL);
            consRow.setGravity(Gravity.BOTTOM);
            tvVivaConsumo = new TextView(this);
            tvVivaConsumo.setText(obdOn ? String.format(Locale.US, "%.1f", Math.max(4.5, 16.5 - (obd.rpm / 650.0))) : "14,8");
            tvVivaConsumo.setTextColor(Color.parseColor("#2EE59D"));
            tvVivaConsumo.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 24 : 30);
            tvVivaConsumo.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
            consRow.addView(tvVivaConsumo);

            TextView tKml = new TextView(this);
            tKml.setText(" KM/L");
            tKml.setTextColor(Color.parseColor("#94A3B8"));
            tKml.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            tKml.setTypeface(null, Typeface.BOLD);
            tKml.setPadding(0, 0, 0, dp(4));
            consRow.addView(tKml);
            speedCard.addView(consRow);

            tvVivaConsumoAvg = new TextView(this);
            tvVivaConsumoAvg.setText("Média da viagem 13,5 km/L");
            tvVivaConsumoAvg.setTextColor(Color.parseColor("#94A3B8"));
            tvVivaConsumoAvg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            speedCard.addView(tvVivaConsumoAvg);

            speedCard.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, CockpitActivity.class)); }
            });
            stage.addView(speedCard);
        } else {
            tvVivaSpeed = null;
            tvVivaRpm = null;
            tvVivaConsumo = null;
            tvVivaConsumoAvg = null;
        }

        // Center Wide 3/4 Interactive Car Showcase (Photorealistic Fit 2007 / Onix 2020 + Paint Color + Headlights/Fog!)
        LinearLayout carWrap = new LinearLayout(this);
        carWrap.setOrientation(LinearLayout.VERTICAL);
        carWrap.setGravity(Gravity.CENTER);
        carWrap.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final CarCatalog.CarModel activeCar = carCatalog.getSelectedCar();
        if (cloudGarageManager == null) cloudGarageManager = new CloudGarageManager(this);
        vivaCarView = new VivaCarShowcaseView(this);
        vivaCarView.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        vivaCarView.setCarModel(activeCar, cloudGarageManager, carCatalog);
        vivaCarView.setPaintColor(VivaCarConfig.getActivePaintColor(this));
        vivaCarView.setRebaixado(VivaCarConfig.isRebaixado(this));
        vivaCarView.setLightMode(VivaCarConfig.getLightMode(this));
        carWrap.addView(vivaCarView);

        String carTitle = activeCar != null ? activeCar.name : "Garagem REGISCAR";
        String fipeTxt = "";
        if (activeCar != null && cloudGarageManager != null) {
            CloudGarageManager.CloudCar cc = cloudGarageManager.findCarById(activeCar.id);
            if (cc != null && cc.fipeValue != null && !cc.fipeValue.isEmpty()) fipeTxt = " • FIPE " + cc.fipeValue;
        }

        LinearLayout capRow = new LinearLayout(this);
        capRow.setOrientation(LinearLayout.HORIZONTAL);
        capRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        capLp.topMargin = dp(2);
        capRow.setLayoutParams(capLp);

        final TextView tvLightPill = makeVivaTopPill(
                "💡 " + VivaCarConfig.getLightModeLabel(VivaCarConfig.getLightMode(this)),
                Color.parseColor("#88111E36"), Color.parseColor("#4438BDF8"), Color.parseColor("#BAE6FD"));
        View.OnClickListener toggleLights = new View.OnClickListener() {
            @Override public void onClick(View v) {
                int next = VivaCarConfig.cycleLightMode(MainActivity.this);
                if (vivaCarView != null) vivaCarView.setLightMode(next);
                tvLightPill.setText("💡 " + VivaCarConfig.getLightModeLabel(next));
                Toast.makeText(MainActivity.this, "Iluminação: " + VivaCarConfig.getLightModeLabel(next), Toast.LENGTH_SHORT).show();
            }
        };
        vivaCarView.setOnClickListener(toggleLights);
        vivaCarView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                openConfigScreen(ConfigActivity.TAB_GARAGE);
                return true;
            }
        });
        tvLightPill.setOnClickListener(toggleLights);
        capRow.addView(tvLightPill);

        TextView tvMontePill = makeVivaTopPill(
                "🎨 " + carTitle + fipeTxt + " • Montar Carro",
                Color.parseColor("#88111E36"), Color.parseColor("#3394A3B8"), Color.parseColor("#E2E8F0"));
        LinearLayout.LayoutParams mpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mpLp.leftMargin = dp(8);
        tvMontePill.setLayoutParams(mpLp);
        tvMontePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_GARAGE); }
        });
        capRow.addView(tvMontePill);
        carWrap.addView(capRow);
        stage.addView(carWrap);

        // Right Colorful LED Audio Equalizer Card (Classic Skin rainbow LED style — tap to open Graphic EQ!)
        LinearLayout eqCard = new LinearLayout(this);
        eqCard.setOrientation(LinearLayout.VERTICAL);
        eqCard.setPadding(dp(10), dp(10), dp(10), dp(8));
        eqCard.setBackground(makeRounded(panelBg, Color.parseColor("#243B5C"), 14, 1));
        eqCard.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(116))
                : new LinearLayout.LayoutParams(dp(250), dp(224)));

        LinearLayout eqHdr = new LinearLayout(this);
        eqHdr.setOrientation(LinearLayout.HORIZONTAL);
        eqHdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView tEqTitle = new TextView(this);
        tEqTitle.setText("EQUALIZADOR LED");
        tEqTitle.setTextColor(Color.parseColor("#7DD3FC"));
        tEqTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tEqTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tEqTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        eqHdr.addView(tEqTitle);

        TextView tEqTap = new TextView(this);
        tEqTap.setText("7 Bandas ▸");
        tEqTap.setTextColor(Color.parseColor("#2EE59D"));
        tEqTap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tEqTap.setTypeface(null, Typeface.BOLD);
        eqHdr.addView(tEqTap);
        eqCard.addView(eqHdr);

        audioEqualizerView = new AudioEqualizerView(this);
        LinearLayout.LayoutParams eqViewLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        eqViewLp.topMargin = dp(6);
        audioEqualizerView.setLayoutParams(eqViewLp);
        eqCard.addView(audioEqualizerView);

        View.OnClickListener openEqClick = new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, PioneerEqActivity.class));
            }
        };
        eqCard.setOnClickListener(openEqClick);
        audioEqualizerView.setOnClickListener(openEqClick);
        stage.addView(eqCard);
        rootLayout.addView(stage);

        // --- SPORTY SKEWED 6-APP SHORTCUT BAR (WAZE | GOOGLE MAPS | SPOTIFY | YT MUSIC | CARPLAY | ⊞ APPS) ---
        LinearLayout appBar = new LinearLayout(this);
        appBar.setOrientation(LinearLayout.HORIZONTAL);
        appBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        abLp.bottomMargin = dp(8);
        appBar.setLayoutParams(abLp);

        final String[][] vivaBtns = new String[][]{
                {"waze",    "📍 WAZE",        "false"},
                {"maps",    "🗺 MAPS",        "false"},
                {"spotify", "🎵 SPOTIFY",     "false"},
                {"ytmusic", "▶ YT MUSIC",     "false"},
                {"carplay", "🚘 CARPLAY",     "false"},
                {"apps",    "⊞",              "true"}
        };
        for (int i = 0; i < vivaBtns.length; i++) {
            final String bId = vivaBtns[i][0];
            boolean isPrimary = "true".equals(vivaBtns[i][2]);
            TextView tile = new TextView(this);
            tile.setText(vivaBtns[i][1]);
            tile.setGravity(Gravity.CENTER);
            tile.setSingleLine(true);
            tile.setTextColor(Color.WHITE);
            tile.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPrimary ? 22 : 12);
            tile.setTypeface(null, Typeface.BOLD);

            GradientDrawable gd = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    isPrimary
                            ? new int[]{accentLight, accent}
                            : (i == 0 || i == 2
                                ? new int[]{Color.parseColor("#CC1E3A68"), Color.parseColor("#CC13264A")}
                                : new int[]{Color.parseColor("#BB141C2B"), Color.parseColor("#CC0D131F")}));
            gd.setCornerRadius(dp(6));
            gd.setStroke(dp(1), isPrimary ? Color.parseColor("#93C5FD") : Color.parseColor("#283548"));
            tile.setBackground(gd);

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, isPrimary ? 0.65f : 1f);
            if (i > 0) tlp.leftMargin = dp(10);
            tile.setLayoutParams(tlp);
            tile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if ("apps".equals(bId)) openAllAppsDrawer();
                    else if ("waze".equals(bId)) appRegistry.launchPackage("com.waze", "com.google.android.apps.maps");
                    else if ("maps".equals(bId)) appRegistry.launchPackage("com.google.android.apps.maps", "com.waze");
                    else if ("carplay".equals(bId)) appRegistry.launchPackage("com.zjinnova.zlink", "com.carlinkit.autokit", "com.tlink.app");
                    else if ("spotify".equals(bId)) switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_SPOTIFY);
                    else if ("ytmusic".equals(bId)) switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_YTMUSIC);
                }
            });
            appBar.addView(tile);
        }
        rootLayout.addView(appBar);

        // --- BOTTOM LARGE DRIVE-SAFE TRANSPARENT GLASS CONTROL STRIP (Pioneer Golfinho style!) ---
        LinearLayout botBar = new LinearLayout(this);
        botBar.setOrientation(LinearLayout.HORIZONTAL);
        botBar.setGravity(Gravity.CENTER_VERTICAL);
        botBar.setPadding(dp(4), dp(4), dp(4), dp(2));
        botBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(72)));

        botBar.addView(makeVivaGlassFooterBtn(R.drawable.ic_viva_mic, false, new View.OnClickListener() {
            @Override public void onClick(View v) { if (voiceCommandController != null) voiceCommandController.startVoiceCommand(); }
        }));
        botBar.addView(makeVivaGlassFooterBtn(R.drawable.ic_float_vol_down, false, new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVolume(AudioManager.ADJUST_LOWER); }
        }));
        botBar.addView(makeVivaGlassFooterBtn(R.drawable.ic_viva_prev, false, new View.OnClickListener() {
            @Override public void onClick(View v) { handleAudioPrev(); }
        }));

        LinearLayout trackCol = new LinearLayout(this);
        trackCol.setOrientation(LinearLayout.VERTICAL);
        trackCol.setGravity(Gravity.CENTER);
        trackCol.setPadding(dp(8), 0, dp(8), 0);
        trackCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        tvRadioFreq = new TextView(this);
        tvRadioFreq.setText("RegisCar Áudio");
        tvRadioFreq.setTextColor(Color.WHITE);
        tvRadioFreq.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tvRadioFreq.setTypeface(null, Typeface.BOLD);
        tvRadioFreq.setGravity(Gravity.CENTER);
        tvRadioFreq.setSingleLine(true);
        tvRadioFreq.setEllipsize(TextUtils.TruncateAt.END);
        trackCol.addView(tvRadioFreq);

        tvRadioStation = new TextView(this);
        tvRadioStation.setText("Toque para abrir player");
        tvRadioStation.setTextColor(Color.parseColor("#94A3B8"));
        tvRadioStation.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvRadioStation.setGravity(Gravity.CENTER);
        tvRadioStation.setSingleLine(true);
        tvRadioStation.setEllipsize(TextUtils.TruncateAt.END);
        trackCol.addView(tvRadioStation);
        trackCol.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openCurrentAudioApp(); } });
        botBar.addView(trackCol);

        btnAudioPlayPause = null;
        btnAudioPrev = null;
        btnAudioNext = null;
        FrameLayout playWrap = makeVivaGlassFooterBtn(R.drawable.ic_viva_play, true, new View.OnClickListener() {
            @Override public void onClick(View v) { handleAudioPlayPause(); }
        });
        ivVivaPlayPause = (ImageView) playWrap.getChildAt(0);
        botBar.addView(playWrap);

        botBar.addView(makeVivaGlassFooterBtn(R.drawable.ic_viva_next, false, new View.OnClickListener() {
            @Override public void onClick(View v) { handleAudioNext(); }
        }));
        botBar.addView(makeVivaGlassFooterBtn(R.drawable.ic_float_vol_up, false, new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVolume(AudioManager.ADJUST_RAISE); }
        }));
        botBar.addView(makeVivaGlassFooterBtn(R.drawable.ic_viva_brightness, false, new View.OnClickListener() {
            @Override public void onClick(View v) { openQuickBrightnessDialog(); }
        }));
        botBar.addView(makeVivaGlassFooterBtn(R.drawable.ic_pioneer_settings, false, new View.OnClickListener() {
            @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_DRIVER_PROFILE); }
        }));

        rootLayout.addView(botBar);
        homeFrame.addView(rootLayout);

        // Keep Radar & Valet overlays active on Skin 3 too
        radarOverlay = new RadarAlertOverlayView(this);
        FrameLayout.LayoutParams roLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(132), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        radarOverlay.setLayoutParams(roLp);
        if (Build.VERSION.SDK_INT >= 21) radarOverlay.setElevation(dp(24));
        homeFrame.addView(radarOverlay);

        valetOverlay = buildValetOverlay();
        valetOverlay.setVisibility(View.GONE);
        homeFrame.addView(valetOverlay);

        setContentView(homeFrame);
        syncValetLockOverlay();
        updateClock();
        updateCenterAudioWidget();
        vivaBackdropView.start();
        if (audioEqualizerView != null) {
            audioEqualizerView.start();
            updateAudioEqStateOnly();
        }
    }

    private FrameLayout makeVivaGlassFooterBtn(int iconRes, boolean highlight, View.OnClickListener click) {
        FrameLayout box = new FrameLayout(this);
        int w = dp(highlight ? 68 : 60);
        int h = dp(highlight ? 62 : 58);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        box.setLayoutParams(lp);

        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                highlight
                        ? new int[]{Color.parseColor("#6638BDF8"), Color.parseColor("#551D4ED8")}
                        : new int[]{Color.parseColor("#381E3A68"), Color.parseColor("#280B162C")});
        gd.setCornerRadius(dp(highlight ? 31 : 16));
        gd.setStroke(dp(highlight ? 2 : 1),
                highlight ? Color.parseColor("#CC7DD3FC") : Color.parseColor("#667DD3FC"));
        box.setBackground(gd);

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setColorFilter(highlight ? Color.WHITE : Color.parseColor("#E0F2FE"), android.graphics.PorterDuff.Mode.SRC_IN);
        int icSz = dp(highlight ? 34 : 30);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER);
        iv.setLayoutParams(ilp);
        box.addView(iv);

        box.setClickable(true);
        box.setOnClickListener(click);
        return box;
    }

    private TextView makeVivaFooterIcon(String txt, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(Color.parseColor("#E2E8F0"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(10), dp(4), dp(10), dp(4));
        tv.setOnClickListener(click);
        return tv;
    }

    private TextView makeVivaTopPill(String txt, int bg, int stroke, int fg) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(7), dp(12), dp(7));
        tv.setBackground(makeRounded(bg, stroke, 16, 1));
        return tv;
    }

    private TextView addVivaGaugeCard(LinearLayout parent, String label, String val, int valColor, int bg, int stroke, boolean horizontal) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        card.setBackground(makeRounded(bg, stroke, 16, 1));
        LinearLayout.LayoutParams lp = horizontal
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
        if (parent.getChildCount() > 0) {
            if (horizontal) lp.leftMargin = dp(8);
            else lp.topMargin = dp(12);
        }
        card.setLayoutParams(lp);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_OBD2); }
        });

        TextView t1 = new TextView(this);
        t1.setText(label);
        t1.setTextColor(Color.parseColor("#94A3B8"));
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        t1.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        card.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText(val);
        t2.setTextColor(valColor);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t2.setTypeface(null, Typeface.BOLD);
        t2.setPadding(0, dp(3), 0, 0);
        card.addView(t2);
        parent.addView(card);
        return t2;
    }

    private void buildPioneerDolphinDashboard() {
        // Reset classic-only references cleanly so tickers never touch detached views
        leftContentFrame = null;
        leftActionRow = null;
        leftTabsRow = null;
        carRoadView = null;
        speedoView = null;
        dockRow = null;
        radioFavLeftCol = null;
        radioFavRightCol = null;
        nowPlayingRow = null;
        audioEqOverlay = null;
        audioTabsRow = null;
        ivRadioLogo = null;
        tvRadioPlaceholder = null;
        tvAudioPermHint = null;
        tvWeather = null;
        tvThemeBtn = null;
        tvUpdatesBtn = null;
        tvConfigBtn = null;
        tvQrBtn = null;
        tvValetBtn = null;
        tvCloudTopBtn = null;
        driverProfilePill = null;
        tvTripBannerText = null;
        tvBordoPill = null;
        tvLeftHeaderTitle = null;
        tvLeftHeaderBtn = null;
        tvSpeedValue = null;
        tvSpeedUnit = null;
        tvCarNameBadge = null;
        tvNavSpeedBadge = null;
        navTurnBanner = null;
        tvNavTurnTitle = null;
        tvNavTurnSub = null;

        final boolean isPort = ScreenOrientationHelper.isPortrait(this);
        final int cyan = Color.parseColor("#00E5FF");
        final int green = Color.parseColor("#2EE59D");
        final int glassBg = Color.parseColor("#66051833");
        final int glassStroke = Color.parseColor("#7700D4FF");

        FrameLayout homeFrame = new FrameLayout(this);
        homeFrame.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        homeFrame.setBackgroundColor(Color.parseColor("#030D1E"));

        // 1. HD Pioneer Dolphin Ocean Background
        ImageView bgIv = new ImageView(this);
        bgIv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bgIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bgIv.setImageResource(R.drawable.skin_pioneer_dolphin_bg);
        homeFrame.addView(bgIv);

        // 2. Main Interactive OEL Layout over the Ocean Backdrop
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setPadding(dp(16), dp(10), dp(16), dp(10));
        rootLayout.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- TOP OEL HEADER BAR ---
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        // Left: Carrozzeria / REGISCAR 5.0 framed brand + MOSFET subtitle
        LinearLayout brandCol = new LinearLayout(this);
        brandCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout brandLine = new LinearLayout(this);
        brandLine.setOrientation(LinearLayout.HORIZONTAL);
        brandLine.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvBoxBrand = new TextView(this);
        tvBoxBrand.setText("REGISCAR " + getInstalledShortVersion());
        tvBoxBrand.setTextColor(Color.WHITE);
        tvBoxBrand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvBoxBrand.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvBoxBrand.setPadding(dp(10), dp(3), dp(10), dp(3));
        tvBoxBrand.setBackground(makeRounded(Color.parseColor("#6604142C"), Color.WHITE, 6, 2));
        brandLine.addView(tvBoxBrand);

        TextView tvSubBrand = new TextView(this);
        tvSubBrand.setText("  Pioneer OEL");
        tvSubBrand.setTextColor(Color.parseColor("#DCEEFF"));
        tvSubBrand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tvSubBrand.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC);
        brandLine.addView(tvSubBrand);
        brandCol.addView(brandLine);

        TextView tvMosfet = new TextView(this);
        tvMosfet.setText("MOS FET 50W × 4   •   DSP GOLFINHO   •   HI-VOLT");
        tvMosfet.setTextColor(Color.parseColor("#90BBE0"));
        tvMosfet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        tvMosfet.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvMosfet.setPadding(0, dp(2), 0, 0);
        brandCol.addView(tvMosfet);
        topBar.addView(brandCol);

        // Center spacer: kept 100% open for the top Floating Volume Bar so it NEVER covers FM / Dolby-DSP!
        View spTop = new View(this);
        spTop.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.addView(spTop);

        // Quick Voice + Skin Switch + Clock/Date
        TextView btnVoice = new TextView(this);
        btnVoice.setText("🎤");
        btnVoice.setTextColor(cyan);
        btnVoice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btnVoice.setPadding(dp(10), dp(6), dp(10), dp(6));
        btnVoice.setBackground(makeRounded(glassBg, glassStroke, 12, 1));
        btnVoice.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (voiceCommandController != null) voiceCommandController.startVoiceCommand();
            }
        });
        topBar.addView(btnVoice);

        TextView btnSkin = new TextView(this);
        btnSkin.setText("🎨 Skin");
        btnSkin.setTextColor(cyan);
        btnSkin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btnSkin.setTypeface(null, Typeface.BOLD);
        btnSkin.setPadding(dp(10), dp(6), dp(10), dp(6));
        btnSkin.setBackground(makeRounded(glassBg, glassStroke, 12, 1));
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        skLp.leftMargin = dp(8);
        btnSkin.setLayoutParams(skLp);
        btnSkin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SkinConfig.toggleSkin(MainActivity.this);
                lastAppliedSkin = SkinConfig.getActiveSkin(MainActivity.this);
                buildDashboard();
            }
        });
        topBar.addView(btnSkin);

        LinearLayout clockCol = new LinearLayout(this);
        clockCol.setOrientation(LinearLayout.VERTICAL);
        clockCol.setGravity(Gravity.END);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccLp.leftMargin = dp(12);
        clockCol.setLayoutParams(ccLp);

        tvClock = new TextView(this);
        tvClock.setTextColor(Color.WHITE);
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        tvClock.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        clockCol.addView(tvClock);

        tvDate = new TextView(this);
        tvDate.setTextColor(Color.parseColor("#9CC8EB"));
        tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvDate.setTypeface(null, Typeface.BOLD);
        clockCol.addView(tvDate);
        topBar.addView(clockCol);

        rootLayout.addView(topBar);

        // --- BODY: LEFT GLASS DOCK | CENTER OCEAN + NOW PLAYING | RIGHT EQUALIZER PANEL ---
        LinearLayout bodyRow = new LinearLayout(this);
        bodyRow.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        brLp.topMargin = dp(8);
        bodyRow.setLayoutParams(brLp);

        // LEFT VERTICAL GLASS DOCK (7 User-Customizable Pioneer OEL Metallic Vector Tiles — Long-Press any slot to edit!)
        final DolphinShortcutConfig dolphinCfg = new DolphinShortcutConfig(this);
        LinearLayout leftDock = new LinearLayout(this);
        leftDock.setOrientation(isPort ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        leftDock.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(82))
                : new LinearLayout.LayoutParams(dp(116), ViewGroup.LayoutParams.MATCH_PARENT));

        String activeAudio = mediaSlots.getAudioMode();
        boolean radioActive = MediaSlotConfig.AUDIO_RADIO.equals(activeAudio);

        for (int i = 0; i < DolphinShortcutConfig.LEFT_COUNT; i++) {
            final int slotIdx = i;
            final DolphinShortcutConfig.ShortcutDef def = dolphinCfg.resolve(dolphinCfg.getLeftSlotRaw(i));
            final boolean highlight = ("radio".equals(def.id) && radioActive)
                    || ("music".equals(def.id) && !radioActive);

            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dp(4), dp(4), dp(4), dp(4));

            GradientDrawable tileBg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    highlight
                            ? new int[]{Color.parseColor("#E6007BFF"), Color.parseColor("#E0003C9E"), Color.parseColor("#D8001D5C")}
                            : new int[]{Color.parseColor("#AA0D203B"), Color.parseColor("#B8061224")});
            tileBg.setCornerRadius(dp(12));
            tileBg.setStroke(dp(highlight ? 2 : 1),
                    highlight ? Color.parseColor("#B8E6FF") : Color.parseColor("#708EB4"));
            tile.setBackground(tileBg);

            LinearLayout.LayoutParams tlp = isPort
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (i > 0) {
                if (isPort) tlp.leftMargin = dp(5);
                else tlp.topMargin = dp(5);
            }
            tile.setLayoutParams(tlp);

            ImageView ivIco = new ImageView(this);
            ivIco.setImageResource(def.iconRes);
            ivIco.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int icoSz = isPort ? dp(28) : dp(36);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(icoSz, icoSz);
            ilp.bottomMargin = dp(2);
            ivIco.setLayoutParams(ilp);
            tile.addView(ivIco);

            TextView tLbl = new TextView(this);
            tLbl.setText(def.label);
            tLbl.setTextColor(highlight ? Color.WHITE : Color.parseColor("#D4E6F8"));
            tLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 9.5f : 11.5f);
            tLbl.setTypeface(Typeface.SANS_SERIF, highlight ? Typeface.BOLD : Typeface.NORMAL);
            tLbl.setGravity(Gravity.CENTER);
            tLbl.setSingleLine(true);
            tile.addView(tLbl);

            tile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { executeDolphinShortcut(def, false); }
            });
            tile.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    showDolphinShortcutPicker(true, slotIdx);
                    return true;
                }
            });
            leftDock.addView(tile);
        }
        bodyRow.addView(leftDock);

        // CENTER COLUMN: Open Ocean Dolphin View on top + Now Playing & Pioneer Transport Controls at bottom
        LinearLayout centerCol = new LinearLayout(this);
        centerCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams centerLp = isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.1f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.35f);
        if (!isPort) {
            centerLp.leftMargin = dp(18);
            centerLp.rightMargin = dp(14);
        } else {
            centerLp.topMargin = dp(10);
        }
        centerCol.setLayoutParams(centerLp);

        // FM / Active Source + DOLBY • DSP row positioned cleanly BELOW the top floating bar!
        LinearLayout subBadgeRow = new LinearLayout(this);
        subBadgeRow.setOrientation(LinearLayout.HORIZONTAL);
        subBadgeRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = dp(4);
        sbLp.bottomMargin = dp(2);
        subBadgeRow.setLayoutParams(sbLp);

        tvDolphinSourcePill = new TextView(this);
        tvDolphinSourcePill.setText("📻 FM 106.7 MHz  ●");
        tvDolphinSourcePill.setTextColor(Color.WHITE);
        tvDolphinSourcePill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvDolphinSourcePill.setTypeface(null, Typeface.BOLD);
        tvDolphinSourcePill.setPadding(dp(12), dp(5), dp(12), dp(5));
        tvDolphinSourcePill.setBackground(makeRounded(glassBg, green, 18, 1));
        tvDolphinSourcePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCurrentAudioApp(); }
        });
        subBadgeRow.addView(tvDolphinSourcePill);

        TextView tvDspBadge = new TextView(this);
        tvDspBadge.setText("   DOLBY • DSP");
        tvDspBadge.setTextColor(Color.parseColor("#CFE6FA"));
        tvDspBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvDspBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvDspBadge.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, PioneerEqActivity.class)); }
        });
        subBadgeRow.addView(tvDspBadge);
        centerCol.addView(subBadgeRow);

        // Transparent tap zone over the HD swimming dolphins: asks to watch Pioneer Golfinho HD animation in fullscreen!
        View oceanWindow = new View(this);
        oceanWindow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        oceanWindow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { promptAndPlayDolphinVideo(); }
        });
        centerCol.addView(oceanWindow);

        // Now Playing block
        TextView tvNowHdr = new TextView(this);
        tvNowHdr.setText("▮▮▮ AGORA TOCANDO");
        tvNowHdr.setTextColor(cyan);
        tvNowHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvNowHdr.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        centerCol.addView(tvNowHdr);

        tvRadioFreq = new TextView(this);
        tvRadioFreq.setText("RegisCar Áudio");
        tvRadioFreq.setTextColor(Color.WHITE);
        tvRadioFreq.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        tvRadioFreq.setTypeface(null, Typeface.BOLD);
        tvRadioFreq.setSingleLine(true);
        tvRadioFreq.setEllipsize(TextUtils.TruncateAt.END);
        tvRadioFreq.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCurrentAudioApp(); }
        });
        centerCol.addView(tvRadioFreq);

        tvRadioStation = new TextView(this);
        tvRadioStation.setText("Pioneer Golfinho • REGISCAR 5.0");
        tvRadioStation.setTextColor(Color.parseColor("#B5D8F6"));
        tvRadioStation.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvRadioStation.setSingleLine(true);
        tvRadioStation.setEllipsize(TextUtils.TruncateAt.END);
        centerCol.addView(tvRadioStation);

        // Glowing cyan progress bar strip
        View progLine = new View(this);
        LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        plLp.topMargin = dp(10);
        plLp.bottomMargin = dp(12);
        progLine.setLayoutParams(plLp);
        GradientDrawable progGrad = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{cyan, green, Color.parseColor("#331D4E80")});
        progGrad.setCornerRadius(dp(4));
        progLine.setBackground(progGrad);
        centerCol.addView(progLine);

        // Glowing Pioneer circular transport buttons: Maps | Prev | PLAY/PAUSE | Next | Waze
        LinearLayout ctrlRow = new LinearLayout(this);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER_VERTICAL);
        ctrlRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(68)));

        Button bWazeQ = makeDolphinRoundBtn("🗺", dp(50), false);
        bWazeQ.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { appRegistry.launchPackage("com.waze", "com.google.android.apps.maps"); }
        });

        btnAudioPrev = makeDolphinRoundBtn("⏮", dp(56), false);
        btnAudioPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { handleAudioPrev(); }
        });

        btnAudioPlayPause = makeDolphinRoundBtn("⏯", dp(68), true);
        btnAudioPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { handleAudioPlayPause(); }
        });

        btnAudioNext = makeDolphinRoundBtn("⏭", dp(56), false);
        btnAudioNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { handleAudioNext(); }
        });

        Button bAllQ = makeDolphinRoundBtn("⊞", dp(50), false);
        bAllQ.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAllAppsDrawer(); }
        });

        ctrlRow.addView(bWazeQ);
        ctrlRow.addView(btnAudioPrev);
        ctrlRow.addView(btnAudioPlayPause);
        ctrlRow.addView(btnAudioNext);
        ctrlRow.addView(bAllQ);
        centerCol.addView(ctrlRow);

        // Bottom Pioneer Source Selector Pills (5 User-Customizable Slots: default FM | SPOTIFY | YT MUSIC | MP3 | COCKPIT — without APPS!)
        LinearLayout srcRow = new LinearLayout(this);
        srcRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        srLp.topMargin = dp(10);
        srcRow.setLayoutParams(srLp);

        String curAudio = mediaSlots.getAudioMode();
        dolphinFooterPills.clear();
        dolphinFooterDefs.clear();
        for (int i = 0; i < DolphinShortcutConfig.BOTTOM_COUNT; i++) {
            final int bIdx = i;
            final DolphinShortcutConfig.ShortcutDef def = dolphinCfg.resolve(dolphinCfg.getBottomSlotRaw(i));
            boolean sel = ("radio".equals(def.id) && MediaSlotConfig.AUDIO_RADIO.equals(curAudio))
                    || ("spotify".equals(def.id) && MediaSlotConfig.AUDIO_SPOTIFY.equals(curAudio))
                    || ("ytmusic".equals(def.id) && MediaSlotConfig.AUDIO_YTMUSIC.equals(curAudio))
                    || ("music".equals(def.id) && MediaSlotConfig.AUDIO_MP3.equals(curAudio));

            TextView p = new TextView(this);
            dolphinFooterPills.add(p);
            dolphinFooterDefs.add(def);
            p.setText(def.footerLabel);
            p.setGravity(Gravity.CENTER);
            p.setSingleLine(true);
            p.setTextColor(sel ? Color.parseColor("#041022") : Color.parseColor("#CBE4FA"));
            p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            p.setTypeface(null, Typeface.BOLD);
            p.setBackground(makeRounded(sel ? green : glassBg, sel ? cyan : glassStroke, 18, 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            p.setLayoutParams(lp);
            p.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { executeDolphinShortcut(def, true); }
            });
            p.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    showDolphinShortcutPicker(false, bIdx);
                    return true;
                }
            });
            srcRow.addView(p);
        }
        centerCol.addView(srcRow);
        bodyRow.addView(centerCol);

        // RIGHT COLUMN: Compact Pioneer OEL Glass Equalizer Card (leaving bottom-right clear for the HD Golfinho 1999 emblem!)
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setGravity(isPort ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        rightCol.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190))
                : new LinearLayout.LayoutParams(dp(330), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout eqCard = new LinearLayout(this);
        eqCard.setOrientation(LinearLayout.VERTICAL);
        eqCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        eqCard.setBackground(makeRounded(glassBg, glassStroke, 18, 1));
        LinearLayout.LayoutParams ecLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, isPort ? dp(170) : dp(295));
        if (!isPort) ecLp.topMargin = dp(34);
        eqCard.setLayoutParams(ecLp);

        LinearLayout eqTop = new LinearLayout(this);
        eqTop.setOrientation(LinearLayout.HORIZONTAL);
        eqTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView tvEqLbl = new TextView(this);
        tvEqLbl.setText("EQUALIZADOR");
        tvEqLbl.setTextColor(Color.parseColor("#B5D8F6"));
        tvEqLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvEqLbl.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvEqLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        eqTop.addView(tvEqLbl);

        TextView tvEqEdit = new TextView(this);
        tvEqEdit.setText("7 Bandas ▸");
        tvEqEdit.setTextColor(cyan);
        tvEqEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvEqEdit.setTypeface(null, Typeface.BOLD);
        eqTop.addView(tvEqEdit);
        eqCard.addView(eqTop);

        audioEqualizerView = new AudioEqualizerView(this);
        audioEqualizerView.setOceanPalette(true);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        avLp.topMargin = dp(8);
        avLp.bottomMargin = dp(4);
        audioEqualizerView.setLayoutParams(avLp);
        audioEqualizerView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, PioneerEqActivity.class));
            }
        });
        eqCard.addView(audioEqualizerView);

        LinearLayout bandLbls = new LinearLayout(this);
        bandLbls.setOrientation(LinearLayout.HORIZONTAL);
        String[] bl = new String[]{"GRAVE", "MÉDIO", "AGUDO"};
        for (String s : bl) {
            TextView tv = new TextView(this);
            tv.setText(s);
            tv.setTextColor(Color.parseColor("#8EB5D8"));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            bandLbls.addView(tv);
        }
        eqCard.addView(bandLbls);

        // EQ MODE Preset Pill + Master Volume controls
        LinearLayout eqBot = new LinearLayout(this);
        eqBot.setOrientation(LinearLayout.HORIZONTAL);
        eqBot.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ebLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ebLp.topMargin = dp(10);
        eqBot.setLayoutParams(ebLp);

        tvDolphinPresetPill = new TextView(this);
        String presetNm = (pioneerDsp != null) ? pioneerDsp.getActivePresetName() : "POWERFUL";
        tvDolphinPresetPill.setText("● " + presetNm);
        tvDolphinPresetPill.setTextColor(green);
        tvDolphinPresetPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvDolphinPresetPill.setTypeface(null, Typeface.BOLD);
        tvDolphinPresetPill.setPadding(dp(12), dp(7), dp(12), dp(7));
        tvDolphinPresetPill.setBackground(makeRounded(Color.parseColor("#CC082644"), cyan, 16, 1));
        tvDolphinPresetPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pioneerDsp != null) {
                    pioneerDsp.cyclePreset();
                    tvDolphinPresetPill.setText("● " + pioneerDsp.getActivePresetName());
                    Toast.makeText(MainActivity.this, "EQ Pioneer: " + pioneerDsp.getActivePresetName(), Toast.LENGTH_SHORT).show();
                }
            }
        });
        tvDolphinPresetPill.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                startActivity(new Intent(MainActivity.this, PioneerEqActivity.class));
                return true;
            }
        });
        eqBot.addView(tvDolphinPresetPill);

        View spEq = new View(this);
        spEq.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        eqBot.addView(spEq);

        tvVolumeLabel = null;

        ImageView bMute = makeDolphinEqIconBtn(
                nwdIsMuted ? R.drawable.ic_float_mute : R.drawable.ic_float_unmute,
                nwdIsMuted ? Color.parseColor("#66FFB74D") : Color.parseColor("#AA132845"));
        ivDolphinMuteBtn = bMute;
        bMute.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMute(); }
        });

        ImageView bVolDn = makeDolphinEqIconBtn(R.drawable.ic_float_vol_down, Color.parseColor("#AA132845"));
        bVolDn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVolume(AudioManager.ADJUST_LOWER); }
        });

        ImageView bVolUp = makeDolphinEqIconBtn(R.drawable.ic_float_vol_up, Color.parseColor("#AA132845"));
        bVolUp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVolume(AudioManager.ADJUST_RAISE); }
        });

        eqBot.addView(bMute);
        eqBot.addView(bVolDn);
        eqBot.addView(bVolUp);
        eqCard.addView(eqBot);
        rightCol.addView(eqCard);

        // Transparent tap zone over the HD backdrop's built-in "GOLFINHO CLÁSSICO 1999" emblem
        if (!isPort) {
            View emblemHit = new View(this);
            LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            emblemHit.setLayoutParams(emLp);
            emblemHit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(new Intent(MainActivity.this, PioneerEqActivity.class));
                }
            });
            rightCol.addView(emblemHit);
        }
        bodyRow.addView(rightCol);
        rootLayout.addView(bodyRow);
        homeFrame.addView(rootLayout);

        // Keep Turn-Signal Blind-Spot Overlay, Radar Overlay & Valet Overlay 100% active on Dolphin skin too!
        homeTurnCamOverlay = new TurnSignalCameraOverlayView(this);
        FrameLayout.LayoutParams tcLp = new FrameLayout.LayoutParams(
                dp(460), dp(300), Gravity.CENTER);
        homeTurnCamOverlay.setLayoutParams(tcLp);
        homeTurnCamOverlay.setDismissListener(new TurnSignalCameraOverlayView.DismissListener() {
            @Override public void onDismissRequested() {
                if (turnSignalCamManager != null) turnSignalCamManager.dismissNow();
            }
        });
        homeFrame.addView(homeTurnCamOverlay);

        radarOverlay = new RadarAlertOverlayView(this);
        FrameLayout.LayoutParams roLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(132), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        radarOverlay.setLayoutParams(roLp);
        if (Build.VERSION.SDK_INT >= 21) radarOverlay.setElevation(dp(24));
        radarOverlay.setDismissListener(new RadarAlertOverlayView.DismissListener() {
            @Override public void onDismissAlert(String radarId) {
                if (radarManager != null) radarManager.dismissCurrentAlert(radarId);
            }
        });
        homeFrame.addView(radarOverlay);

        valetOverlay = buildValetOverlay();
        valetOverlay.setVisibility(View.GONE);
        homeFrame.addView(valetOverlay);

        setContentView(homeFrame);
        syncValetLockOverlay();
        updateClock();
        updateCenterAudioWidget();
        updateVolumeLabel();
        if (audioEqualizerView != null) audioEqualizerView.start();
        I18n.applyToViewTree(this, rootLayout);
    }

    private static final String DOLPHIN_VIDEO_URL =
            "https://github.com/regisba-ops/regiscar-launcher/releases/download/media-assets/Pioneer_Golfinho_HD.mp4";
    private static final String DOLPHIN_VIDEO_FILENAME = "Pioneer_Golfinho_HD.mp4";

    private File resolveDolphinVideoFile() {
        try {
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dl != null && (dl.exists() || dl.mkdirs()) && dl.canWrite()) {
                return new File(dl, DOLPHIN_VIDEO_FILENAME);
            }
        } catch (Throwable ignored) {}
        File ext = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (ext != null && (ext.exists() || ext.mkdirs())) {
            return new File(ext, DOLPHIN_VIDEO_FILENAME);
        }
        return new File(getFilesDir(), DOLPHIN_VIDEO_FILENAME);
    }

    private void promptAndPlayDolphinVideo() {
        final File target = resolveDolphinVideoFile();
        final boolean alreadyDownloaded = target.exists() && target.length() > 100_000L;

        String msg = alreadyDownloaded
                ? "Deseja assistir ao vídeo de animação Pioneer Golfinho HD em tela cheia?"
                : "Deseja baixar e assistir ao vídeo de animação Pioneer Golfinho HD em tela cheia?\n\n"
                + "O arquivo será salvo automaticamente na pasta Downloads da central (" + target.getAbsolutePath()
                + ") para abrir instantaneamente nas próximas vezes.";

        new AlertDialog.Builder(this)
                .setTitle("🐬 Vídeo Pioneer Golfinho HD")
                .setMessage(msg)
                .setPositiveButton(alreadyDownloaded ? "▶ Assistir em Tela Cheia" : "⬇ Baixar e Assistir",
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                if (alreadyDownloaded) {
                                    openFullscreenDolphinVideoPlayer(target);
                                } else {
                                    downloadAndPlayDolphinVideo(target);
                                }
                            }
                        })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void downloadAndPlayDolphinVideo(final File destFile) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(16));

        final TextView tvSt = new TextView(this);
        tvSt.setText("Conectando para baixar vídeo Pioneer Golfinho HD...");
        tvSt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        box.addView(tvSt);

        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setIndeterminate(true);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(12);
        pb.setLayoutParams(plp);
        box.addView(pb);

        final boolean[] cancelled = new boolean[]{false};
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("⬇ Baixando Pioneer Golfinho HD")
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("Cancelar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { cancelled[0] = true; }
                })
                .create();
        dlg.show();

        bg.execute(new Runnable() {
            @Override public void run() {
                File tmp = new File(destFile.getParentFile(), destFile.getName() + ".part");
                java.net.HttpURLConnection conn = null;
                java.io.InputStream in = null;
                java.io.FileOutputStream fos = null;
                try {
                    String currentUrl = DOLPHIN_VIDEO_URL;
                    int redirects = 0;
                    while (redirects < 6) {
                        java.net.URL u = new java.net.URL(currentUrl);
                        conn = (java.net.HttpURLConnection) u.openConnection();
                        conn.setInstanceFollowRedirects(false);
                        conn.setConnectTimeout(15000);
                        conn.setReadTimeout(30000);
                        conn.setRequestProperty("User-Agent", "RegisCarLauncher/5.0");
                        int code = conn.getResponseCode();
                        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                            String loc = conn.getHeaderField("Location");
                            conn.disconnect();
                            if (loc == null || loc.isEmpty()) break;
                            currentUrl = loc;
                            redirects++;
                            continue;
                        }
                        if (code != 200) {
                            throw new Exception("HTTP " + code);
                        }
                        break;
                    }
                    final long total = conn != null ? conn.getContentLengthLong() : -1L;
                    in = new java.io.BufferedInputStream(conn.getInputStream());
                    fos = new java.io.FileOutputStream(tmp);
                    byte[] buf = new byte[16384];
                    long done = 0L;
                    int n;
                    int lastPct = -1;
                    while ((n = in.read(buf)) != -1) {
                        if (cancelled[0]) break;
                        fos.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            final int pct = (int) Math.min(100, (done * 100L) / total);
                            final long fDone = done;
                            if (pct != lastPct) {
                                lastPct = pct;
                                uiHandler.post(new Runnable() {
                                    @Override public void run() {
                                        pb.setIndeterminate(false);
                                        pb.setProgress(pct);
                                        tvSt.setText(String.format(Locale.US,
                                                "Baixando: %d%% (%.1f / %.1f MB)",
                                                pct, fDone / 1048576.0, total / 1048576.0));
                                    }
                                });
                            }
                        }
                    }
                    fos.flush();
                    fos.close();
                    fos = null;
                    in.close();
                    in = null;
                    if (cancelled[0]) {
                        tmp.delete();
                        return;
                    }
                    if (destFile.exists()) destFile.delete();
                    if (!tmp.renameTo(destFile)) {
                        // Cross-filesystem fallback
                        java.io.FileInputStream fis = new java.io.FileInputStream(tmp);
                        java.io.FileOutputStream out2 = new java.io.FileOutputStream(destFile);
                        while ((n = fis.read(buf)) != -1) out2.write(buf, 0, n);
                        out2.flush();
                        out2.close();
                        fis.close();
                        tmp.delete();
                    }
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            try { dlg.dismiss(); } catch (Throwable ignored) {}
                            openFullscreenDolphinVideoPlayer(destFile);
                        }
                    });
                } catch (final Throwable t) {
                    try { if (tmp.exists()) tmp.delete(); } catch (Throwable ignored) {}
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            try { dlg.dismiss(); } catch (Throwable ignored) {}
                            Toast.makeText(MainActivity.this,
                                    "Erro ao baixar vídeo: " + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                } finally {
                    try { if (fos != null) fos.close(); } catch (Throwable ignored) {}
                    try { if (in != null) in.close(); } catch (Throwable ignored) {}
                    try { if (conn != null) conn.disconnect(); } catch (Throwable ignored) {}
                }
            }
        });
    }

    private void openFullscreenDolphinVideoPlayer(final File videoFile) {
        if (videoFile == null || !videoFile.exists()) return;
        try {
            final android.app.Dialog vDlg = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            vDlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
            if (vDlg.getWindow() != null) {
                vDlg.getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                        WindowManager.LayoutParams.FLAG_FULLSCREEN);
                vDlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }

            FrameLayout root = new FrameLayout(this);
            root.setBackgroundColor(Color.BLACK);
            root.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            final VideoView vv = new VideoView(this);
            FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
            vv.setLayoutParams(vlp);
            root.addView(vv);

            final LinearLayout ctrlBar = new LinearLayout(this);
            ctrlBar.setOrientation(LinearLayout.HORIZONTAL);
            ctrlBar.setGravity(Gravity.CENTER);
            ctrlBar.setPadding(dp(16), dp(10), dp(16), dp(10));
            ctrlBar.setBackground(makeRounded(Color.parseColor("#CC051428"), Color.parseColor("#8800E5FF"), 18, 1));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            clp.bottomMargin = dp(20);
            ctrlBar.setLayoutParams(clp);

            final boolean[] looping = new boolean[]{true};
            final MediaPlayer[] mpRef = new MediaPlayer[1];

            final Button bPlay = new Button(this);
            bPlay.setText("⏸ Pausar");
            bPlay.setAllCaps(false);
            bPlay.setTextColor(Color.WHITE);
            bPlay.setBackground(makeRounded(Color.parseColor("#AA0D2E57"), Color.parseColor("#6600E5FF"), 12, 1));
            bPlay.setPadding(dp(14), 0, dp(14), 0);
            bPlay.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (vv.isPlaying()) {
                        vv.pause();
                        bPlay.setText("▶ Continuar");
                    } else {
                        vv.start();
                        bPlay.setText("⏸ Pausar");
                    }
                }
            });
            ctrlBar.addView(bPlay);

            final Button bLoop = new Button(this);
            bLoop.setText("🔁 Repetir: ON");
            bLoop.setAllCaps(false);
            bLoop.setTextColor(Color.parseColor("#2EE59D"));
            bLoop.setBackground(makeRounded(Color.parseColor("#AA0D2E57"), Color.parseColor("#662EE59D"), 12, 1));
            bLoop.setPadding(dp(14), 0, dp(14), 0);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.leftMargin = dp(10);
            bLoop.setLayoutParams(llp);
            bLoop.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    looping[0] = !looping[0];
                    if (mpRef[0] != null) {
                        try { mpRef[0].setLooping(looping[0]); } catch (Throwable ignored) {}
                    }
                    bLoop.setText(looping[0] ? "🔁 Repetir: ON" : "🔁 Repetir: OFF");
                }
            });
            ctrlBar.addView(bLoop);

            Button bClose = new Button(this);
            bClose.setText("✕ Fechar");
            bClose.setAllCaps(false);
            bClose.setTextColor(Color.WHITE);
            bClose.setBackground(makeRounded(Color.parseColor("#CC991B1B"), Color.parseColor("#FF5C6C"), 12, 1));
            bClose.setPadding(dp(14), 0, dp(14), 0);
            LinearLayout.LayoutParams xlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            xlp.leftMargin = dp(10);
            bClose.setLayoutParams(xlp);
            bClose.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { vv.stopPlayback(); } catch (Throwable ignored) {}
                    vDlg.dismiss();
                }
            });
            ctrlBar.addView(bClose);
            root.addView(ctrlBar);

            final Runnable hideCtrl = new Runnable() {
                @Override public void run() { ctrlBar.setVisibility(View.GONE); }
            };
            root.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (ctrlBar.getVisibility() == View.VISIBLE) {
                        ctrlBar.setVisibility(View.GONE);
                    } else {
                        ctrlBar.setVisibility(View.VISIBLE);
                        uiHandler.removeCallbacks(hideCtrl);
                        uiHandler.postDelayed(hideCtrl, 4500L);
                    }
                }
            });

            vv.setVideoURI(Uri.fromFile(videoFile));
            vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    mpRef[0] = mp;
                    mp.setLooping(looping[0]);
                    vv.start();
                    uiHandler.postDelayed(hideCtrl, 3500L);
                }
            });
            vv.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    if (!looping[0]) vDlg.dismiss();
                }
            });
            vv.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                    Toast.makeText(MainActivity.this, "Erro ao reproduzir vídeo (" + what + ").", Toast.LENGTH_LONG).show();
                    vDlg.dismiss();
                    return true;
                }
            });
            vDlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override public void onDismiss(DialogInterface dialog) {
                    uiHandler.removeCallbacks(hideCtrl);
                    try { vv.stopPlayback(); } catch (Throwable ignored) {}
                }
            });
            vDlg.setContentView(root);
            vDlg.show();
        } catch (Throwable t) {
            Toast.makeText(this, "Não foi possível abrir o player de vídeo: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void switchAudioSourceAndPlay(final String targetMode) {
        if (mediaSlots == null || targetMode == null) return;
        manualAudioSwitchUntilMs = SystemClock.elapsedRealtime() + 8000L;
        mediaSlots.setAudioMode(targetMode);

        if (MediaSlotConfig.AUDIO_RADIO.equals(targetMode)) {
            // 1. Stop RegisCar Player & pause Spotify / YouTube Music / any Android audio
            rpPlaying = false;
            sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PAUSE");
            MediaMonitorService.pauseAllOtherSessions(this, "");
            // 2. Switch NWD/K4811 hardware amplifier to FM Radio (source 4) & unmute
            switchNwdAudioSource((byte) 4);
            buildDashboard();
            updateCenterAudioWidget();
            return;
        }

        if (MediaSlotConfig.AUDIO_MP3.equals(targetMode)) {
            // 1. Pause Spotify / YT Music & switch hardware audio to Android ARM (source 0)
            MediaMonitorService.pauseAllOtherSessions(this, "com.regiscar.player");
            switchNwdAudioSource((byte) 0);
            if (appRegistry.isInstalled("com.regiscar.player")) {
                if (!rpPlaying) {
                    boolean sent = sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PLAY_PAUSE");
                    if (sent) {
                        rpPlaying = true;
                    } else {
                        appRegistry.launchPackage("com.regiscar.player");
                    }
                }
                requestRegisCarPlayerState();
            } else {
                appRegistry.launchPackage("com.nwd.android.music.ui");
            }
            buildDashboard();
            updateCenterAudioWidget();
            return;
        }

        if (MediaSlotConfig.AUDIO_SPOTIFY.equals(targetMode)) {
            rpPlaying = false;
            sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PAUSE");
            MediaMonitorService.pauseAllOtherSessions(this, "com.spotify.music");
            switchNwdAudioSource((byte) 0);
            MediaMonitorService.NowPlaying sp = MediaMonitorService.querySession(this, "com.spotify.music");
            if (sp != null && sp.hasActiveSession) {
                if (!sp.isPlaying) {
                    MediaMonitorService.sendMediaCommand(this, "com.spotify.music", KeyEvent.KEYCODE_MEDIA_PLAY);
                }
            } else {
                if (!appRegistry.launchPackage("com.spotify.music")) {
                    Toast.makeText(this, "Spotify não instalado nesta central.", Toast.LENGTH_SHORT).show();
                } else {
                    uiHandler.postDelayed(new Runnable() {
                        @Override public void run() {
                            MediaMonitorService.sendMediaCommand(MainActivity.this, "com.spotify.music", KeyEvent.KEYCODE_MEDIA_PLAY);
                        }
                    }, 1200L);
                }
            }
            buildDashboard();
            uiHandler.postDelayed(new Runnable() {
                @Override public void run() { updateCenterAudioWidget(); }
            }, 600L);
            return;
        }

        if (MediaSlotConfig.AUDIO_YTMUSIC.equals(targetMode)) {
            rpPlaying = false;
            sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PAUSE");
            MediaMonitorService.pauseAllOtherSessions(this, "com.google.android.apps.youtube.music");
            switchNwdAudioSource((byte) 0);
            MediaMonitorService.NowPlaying yt = MediaMonitorService.querySession(this, "com.google.android.apps.youtube.music");
            if (yt != null && yt.hasActiveSession) {
                if (!yt.isPlaying) {
                    MediaMonitorService.sendMediaCommand(this, "com.google.android.apps.youtube.music", KeyEvent.KEYCODE_MEDIA_PLAY);
                }
            } else {
                if (!appRegistry.launchPackage("com.google.android.apps.youtube.music")) {
                    Toast.makeText(this, "YouTube Music não instalado nesta central.", Toast.LENGTH_SHORT).show();
                } else {
                    uiHandler.postDelayed(new Runnable() {
                        @Override public void run() {
                            MediaMonitorService.sendMediaCommand(MainActivity.this, "com.google.android.apps.youtube.music", KeyEvent.KEYCODE_MEDIA_PLAY);
                        }
                    }, 1200L);
                }
            }
            buildDashboard();
            uiHandler.postDelayed(new Runnable() {
                @Override public void run() { updateCenterAudioWidget(); }
            }, 600L);
            return;
        }

        buildDashboard();
        updateCenterAudioWidget();
    }

    private void executeDolphinShortcut(DolphinShortcutConfig.ShortcutDef def, boolean isFooter) {
        if (def == null) return;
        String id = def.id;
        if (id.startsWith("pkg:")) {
            if (!appRegistry.launchComponent(def.customPkg, def.customActivity)) {
                Toast.makeText(this, "App não encontrado: " + def.label, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if ("radio".equals(id)) {
            if (isFooter) {
                switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_RADIO);
            } else {
                switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_RADIO);
                appRegistry.launchPackage("com.lelong.k4811.radio", "com.nwd.radio");
            }
        } else if ("music".equals(id)) {
            if (isFooter) {
                switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_MP3);
            } else {
                switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_MP3);
                appRegistry.launchPackage("com.regiscar.player", "com.spotify.music");
            }
        } else if ("spotify".equals(id)) {
            if (isFooter) {
                switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_SPOTIFY);
            } else {
                switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_SPOTIFY);
                appRegistry.launchPackage("com.spotify.music");
            }
        } else if ("ytmusic".equals(id)) {
            if (isFooter) {
                switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_YTMUSIC);
            } else {
                switchAudioSourceAndPlay(MediaSlotConfig.AUDIO_YTMUSIC);
                appRegistry.launchPackage("com.google.android.apps.youtube.music");
            }
        } else if ("cam360".equals(id)) {
            if (!appRegistry.launchPackage("com.regiscar.cam360", "com.ivicar.avm")) {
                Toast.makeText(this, "RegisCar 360 não instalado.", Toast.LENGTH_SHORT).show();
            }
        } else if ("fone".equals(id)) {
            if (FytHardwareBridge.isFytPlatform(this) && appRegistry.launchPackage("com.syu.bt", "com.syu.bluetooth")) return;
            appRegistry.launchPackage("com.regiscar.fone", "com.syu.bt", "com.nwd.android.phone", "com.ts.bt", "com.xyauto.bt", "com.microntek.bluetooth");
        } else if ("eq".equals(id)) {
            startActivity(new Intent(MainActivity.this, PioneerEqActivity.class));
        } else if ("apps".equals(id)) {
            openAllAppsDrawer();
        } else if ("settings".equals(id)) {
            openConfigScreen(ConfigActivity.TAB_DRIVER_PROFILE);
        } else if ("waze".equals(id)) {
            appRegistry.launchPackage("com.waze", "com.google.android.apps.maps");
        } else if ("maps".equals(id)) {
            appRegistry.launchPackage("com.google.android.apps.maps", "com.waze");
        } else if ("youtube".equals(id)) {
            appRegistry.launchPackage("com.google.android.youtube", "app.revanced.android.youtube");
        } else if ("netflix".equals(id)) {
            appRegistry.launchPackage("com.netflix.mediaclient", "com.amazon.avod.thirdpartyclient");
        } else if ("cockpit".equals(id)) {
            startActivity(new Intent(MainActivity.this, CockpitActivity.class));
        } else if ("obd".equals(id)) {
            openConfigScreen(ConfigActivity.TAB_OBD2);
        } else if ("carplay".equals(id)) {
            appRegistry.launchPackage("com.zjinnova.zlink", "com.carlinkit.autokit", "com.tlink.app");
        } else if ("boot".equals(id)) {
            if (!appRegistry.launchPackage("com.regiscar.boot")) {
                openConfigScreen(ConfigActivity.TAB_UPDATES);
            }
        } else if ("swc".equals(id)) {
            // Find exact steering-wheel control activity among installed apps!
            boolean launched = false;
            try {
                List<AppRegistry.AppItem> all = appRegistry.loadAllLaunchableApps();
                for (AppRegistry.AppItem it : all) {
                    String low = (it.label + " " + it.packageName + " " + it.activityName).toLowerCase(Locale.US);
                    if (low.contains("volante") || low.contains("ctrl. vol") || low.contains("swc") || low.contains("keystudy") || low.contains("steering")) {
                        launched = appRegistry.launchAppItem(it);
                        break;
                    }
                }
            } catch (Throwable ignored) {}
            if (!launched) {
                HeadUnitPlatformDetector.openHeadUnitCarSettings(this, HeadUnitPlatformDetector.detect(this));
            }
        }
    }

    private void showDolphinShortcutPicker(final boolean isLeftDock, final int slotIdx) {
        final DolphinShortcutConfig cfg = new DolphinShortcutConfig(this);
        final int n = DolphinShortcutConfig.PRESETS.length;
        String[] labels = new String[n + 2];
        for (int i = 0; i < n; i++) {
            labels[i] = DolphinShortcutConfig.PRESETS[i].label + " (" + DolphinShortcutConfig.PRESETS[i].footerLabel + ")";
        }
        labels[n] = "📱 Escolher qualquer app instalado na central...";
        labels[n + 1] = "↺ Restaurar botões padrão da Skin Golfinho";

        new AlertDialog.Builder(this)
                .setTitle((isLeftDock ? "Personalizar Botão Lateral #" : "Personalizar Botão Rodapé #") + (slotIdx + 1))
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (which < n) {
                            String chosenId = DolphinShortcutConfig.PRESETS[which].id;
                            if (isLeftDock) cfg.setLeftSlotRaw(slotIdx, chosenId);
                            else cfg.setBottomSlotRaw(slotIdx, chosenId);
                            buildDashboard();
                        } else if (which == n) {
                            showDolphinInstalledAppPicker(isLeftDock, slotIdx);
                        } else {
                            cfg.resetDefaults();
                            buildDashboard();
                            Toast.makeText(MainActivity.this, "Botões da Skin Golfinho restaurados!", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showDolphinInstalledAppPicker(final boolean isLeftDock, final int slotIdx) {
        final List<AppRegistry.AppItem> apps = appRegistry.loadAllLaunchableApps();
        if (apps.isEmpty()) return;
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            names[i] = apps.get(i).label;
        }
        new AlertDialog.Builder(this)
                .setTitle("Escolher App (com ícone estilo Pioneer)")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        AppRegistry.AppItem it = apps.get(which);
                        DolphinShortcutConfig cfg = new DolphinShortcutConfig(MainActivity.this);
                        String enc = DolphinShortcutConfig.encodeCustomApp(it.packageName, it.activityName, it.label);
                        if (isLeftDock) cfg.setLeftSlotRaw(slotIdx, enc);
                        else cfg.setBottomSlotRaw(slotIdx, enc);
                        buildDashboard();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private Button makeDolphinRoundBtn(String txt, int sizePx, boolean primary) {
        Button b = new Button(this);
        b.setText(txt);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 22 : 16);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(primary ? Color.parseColor("#CC0A3B7A") : Color.parseColor("#AA071E3D"));
        gd.setStroke(dp(primary ? 3 : 1), primary ? Color.parseColor("#00E5FF") : Color.parseColor("#7700D4FF"));
        b.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sizePx, sizePx);
        lp.rightMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private ImageView makeDolphinEqIconBtn(int resId, int fill) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(10), dp(8), dp(10), dp(8));
        iv.setBackground(makeRounded(fill, Color.parseColor("#5500D4FF"), 12, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(40));
        lp.leftMargin = dp(5);
        iv.setLayoutParams(lp);
        return iv;
    }

    private Button makeDolphinVolBtn(String txt) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextColor(Color.parseColor("#00E5FF"));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(makeRounded(Color.parseColor("#CC082644"), Color.parseColor("#6600D4FF"), 10, 1));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        return b;
    }

    // ---- BUILD DASHBOARD UI ----
    private void buildDashboard() {
        releaseNavWebView();
        releaseMiniVideoViews();
        palette = themeConfig.getCurrent();
        lastAppliedSkin = SkinConfig.getActiveSkin(this);
        if (SkinConfig.SKIN_PIONEER_DOLPHIN.equals(lastAppliedSkin)) {
            try {
                buildPioneerDolphinDashboard();
                return;
            } catch (Throwable t) {
                SkinConfig.setActiveSkin(this, SkinConfig.SKIN_CLASSIC);
                lastAppliedSkin = SkinConfig.SKIN_CLASSIC;
                Toast.makeText(this, "Skin restaurada para Clássica por segurança.", Toast.LENGTH_SHORT).show();
            }
        } else if (SkinConfig.SKIN_GARAGEM_VIVA.equals(lastAppliedSkin)) {
            try {
                buildGaragemVivaDashboard();
                return;
            } catch (Throwable t) {
                SkinConfig.setActiveSkin(this, SkinConfig.SKIN_CLASSIC);
                lastAppliedSkin = SkinConfig.SKIN_CLASSIC;
                Toast.makeText(this, "Skin restaurada para Clássica por segurança.", Toast.LENGTH_SHORT).show();
            }
        }
        vivaBackdropView = null;
        tvVivaSpeed = null; tvVivaRpm = null; tvVivaTemp = null; tvVivaVolt = null;
        tvVivaConsumo = null; tvVivaConsumoAvg = null; tvVivaTripVal = null;
        gVivaMotor = null; gVivaBatt = null; gVivaIntake = null; gVivaLoad = null;

        final boolean isPort = ScreenOrientationHelper.isPortrait(this);
        final boolean isDriveSafe = (driveSafeConfig != null && driveSafeConfig.isEnabled());
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(palette.bg);
        rootLayout.setPadding(dp(isPort ? 12 : 18), dp(10), dp(isPort ? 12 : 18), dp(10));
        applyCustomWallpaperIfPresent();

        // 1. TOP STATUS BAR (Drive-Safe 4.0: max 5 large touch targets + giant 3x3 Quick-Actions drawer!)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView brand = new TextView(this);
        String verShort = getInstalledShortVersion();
        brand.setText("REGISCAR " + verShort);
        brand.setTextColor(palette.accent);
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, isDriveSafe ? 19 : 17);
        brand.setTypeface(null, Typeface.BOLD);
        FontStyleManager.markAsTopBarItem(brand);
        topBar.addView(brand);

        tvCloudTopBtn = makeDriveSafeTopBtn("☁ Conta", palette.cardBg, Color.parseColor("#2EE59D"), isDriveSafe);
        FontStyleManager.markAsTopBarItem(tvCloudTopBtn);
        tvCloudTopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v);
                openConfigScreen(ConfigActivity.TAB_CLOUD);
            }
        });
        refreshCloudTopPill();

        // Quick System Controls (each respects TopBarConfig visibility!)
        TextView btnNightHud = makeTopPill("🌙 HUD", palette.cardBg, palette.accent);
        FontStyleManager.markAsTopBarItem(btnNightHud);
        btnNightHud.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openNightHudMode(); }
        });

        TextView btnScreenOff = makeTopPill("Tela Off", palette.cardBg, palette.textPrimary);
        FontStyleManager.markAsTopBarItem(btnScreenOff);
        btnScreenOff.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { triggerScreenOff(); }
        });

        TextView btnBright = makeTopPill("☀ Brilho", palette.cardBg, Color.parseColor("#FFB74D"));
        FontStyleManager.markAsTopBarItem(btnBright);
        btnBright.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openQuickBrightnessDialog(); }
        });

        TextView btnClearRam = makeTopPill("Limpar RAM", palette.cardBg, palette.accent);
        FontStyleManager.markAsTopBarItem(btnClearRam);
        btnClearRam.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { triggerClearMemoryAndCache(); }
        });

        TextView btnPowerOff = makeTopPill("Desligar",
                palette.isLight ? Color.parseColor("#FEE2E2") : Color.parseColor("#2A1218"),
                palette.isLight ? Color.parseColor("#B91C1C") : Color.parseColor("#FF6B6B"));
        FontStyleManager.markAsTopBarItem(btnPowerOff);
        btnPowerOff.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmPowerOffHeadUnit(); }
        });

        tvQrBtn = makeTopPill("QR", palette.cardBg, palette.accent);
        FontStyleManager.markAsTopBarItem(tvQrBtn);
        tvQrBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openRemoteQrDialog(); }
        });
        refreshQrTopPill();

        tvValetBtn = makeTopPill("Manob.", palette.cardBg, Color.parseColor("#FF9F1C"));
        FontStyleManager.markAsTopBarItem(tvValetBtn);
        tvValetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onValetTopButtonClicked(); }
        });
        refreshValetTopPill();

        driverProfilePill = new LinearLayout(this);
        driverProfilePill.setOrientation(LinearLayout.HORIZONTAL);
        driverProfilePill.setGravity(Gravity.CENTER_VERTICAL);
        driverProfilePill.setPadding(dp(8), dp(4), dp(10), dp(4));
        driverProfilePill.setBackground(makeRounded(palette.cardBg, Color.parseColor("#2EE59D"), 14, 1));
        driverProfilePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openQuickDriverProfileDialog(); }
        });
        refreshDriverTopPill();

        tvWeather = makeTopPill(weatherDisplay, palette.cardBg, palette.textPrimary);
        FontStyleManager.markAsTopBarItem(tvWeather);
        tvWeather.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refreshWeatherAsync(); Toast.makeText(MainActivity.this, "Atualizando clima...", Toast.LENGTH_SHORT).show(); }
        });

        tvThemeBtn = makeTopPill(themeConfig.getDayNightPillLabel(),
                palette.isLight ? Color.parseColor("#FEF3C7") : palette.cardBg,
                palette.isLight ? Color.parseColor("#B45309") : palette.accent);
        FontStyleManager.markAsTopBarItem(tvThemeBtn);
        tvThemeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String next = themeConfig.cycleDayNightMode();
                lastAppliedVisualKey = themeConfig.getEffectiveStateKey();
                buildDashboard();
                String msg = ThemeConfig.DAY_NIGHT_AUTO.equals(next) ? "Modo: Automático (Dia 06h–18h / Noite 18h–06h)"
                        : (ThemeConfig.DAY_NIGHT_DAY.equals(next) ? "Modo: Dia (Alto Contraste)" : "Modo: Noite");
                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
            }
        });

        tvBordoPill = makeTopPill("Bordo", palette.cardBg, palette.accent2);
        FontStyleManager.markAsTopBarItem(tvBordoPill);
        tvBordoPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                TripComputerStore.MaintenanceAlertSummary ma = tripStore != null ? tripStore.computeMaintenanceAlerts() : null;
                if (ma != null && (ma.overdueCount > 0 || ma.dueSoonCount > 0)) {
                    openConfigScreen(ConfigActivity.TAB_MAINTENANCE);
                } else {
                    openConfigScreen(ConfigActivity.TAB_REPORTS);
                }
            }
        });
        updateBordoPill(0, 0, false);

        tvUpdatesBtn = makeTopPill("Atualizar", palette.cardBg, palette.accent);
        FontStyleManager.markAsTopBarItem(tvUpdatesBtn);
        addMarginStart(tvUpdatesBtn, 6);
        tvUpdatesBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openConfigScreen(ConfigActivity.TAB_UPDATES);
            }
        });

        tvConfigBtn = makeTopPill("Config.", palette.cardBg, palette.textPrimary);
        FontStyleManager.markAsTopBarItem(tvConfigBtn);
        addMarginStart(tvConfigBtn, 6);
        tvConfigBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openConfigScreen(ConfigActivity.TAB_GARAGE);
            }
        });
        refreshConfigUpdateBadge();

        tvDate = new TextView(this);
        tvDate.setTextColor(palette.textSecondary);
        tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 11 : 12);
        tvDate.setPadding(dp(8), 0, dp(6), 0);
        FontStyleManager.markAsTopBarItem(tvDate);

        tvClock = new TextView(this);
        tvClock.setTextColor(palette.textPrimary);
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 20 : 22);
        tvClock.setTypeface(null, Typeface.BOLD);
        FontStyleManager.markAsTopBarItem(tvClock);

        // Optional top-bar pills in the responsive scrollable strip
        LinearLayout optPillsStrip = new LinearLayout(this);
        optPillsStrip.setOrientation(LinearLayout.HORIZONTAL);
        optPillsStrip.setGravity(Gravity.CENTER_VERTICAL);
        Object[][] optDefs = new Object[][]{
                {TopBarConfig.KEY_HUD_NIGHT, btnNightHud},
                {TopBarConfig.KEY_SCREEN_OFF, btnScreenOff},
                {TopBarConfig.KEY_BRIGHTNESS, btnBright},
                {TopBarConfig.KEY_DRIVER, driverProfilePill},
                {TopBarConfig.KEY_VALET, tvValetBtn},
                {TopBarConfig.KEY_CLEAR_RAM, btnClearRam},
                {TopBarConfig.KEY_POWER_OFF, btnPowerOff},
                {TopBarConfig.KEY_QR, tvQrBtn},
                {TopBarConfig.KEY_DAY_NIGHT, tvThemeBtn},
                {TopBarConfig.KEY_BORDO, tvBordoPill},
                {TopBarConfig.KEY_WEATHER, tvWeather}
        };
        int addedOpt = 0;
        for (Object[] def : optDefs) {
            String key = (String) def[0];
            View pill = (View) def[1];
            if (topBarConfig == null || topBarConfig.isVisible(key)) {
                if (addedOpt > 0) addMarginStart(pill, 6);
                optPillsStrip.addView(pill);
                addedOpt++;
            }
        }

        boolean showUpdates = (topBarConfig == null || topBarConfig.isVisible(TopBarConfig.KEY_UPDATES));
        boolean showDate = (topBarConfig == null || topBarConfig.isVisible(TopBarConfig.KEY_DATE));

        if (isDriveSafe) {
            // DRIVE-SAFE UI 4.0 TOP BAR: large targets (48dp height, 10dp dead-zone gaps), zero cramped pills!
            TextView dsVoiceBtn = makeDriveSafeTopBtn(isPort ? "🎤 Voz" : "🎤 VOZ",
                    palette.isLight ? Color.parseColor("#E0F2FE") : Color.parseColor("#12263A"),
                    palette.accent, true);
            FontStyleManager.markAsTopBarItem(dsVoiceBtn);
            dsVoiceBtn.setBackground(makeRounded(
                    palette.isLight ? Color.parseColor("#E0F2FE") : Color.parseColor("#12263A"),
                    palette.accent, 14, 2));
            dsVoiceBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    driveSafeConfig.triggerTapFeedback(v);
                    if (voiceCommandController != null) voiceCommandController.startVoiceCommand();
                }
            });
            TextView dsScreenOff = makeDriveSafeTopBtn(isPort ? "🌙 Off" : "🌙 Tela Off", palette.cardBg, palette.textPrimary, true);
            dsScreenOff.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { driveSafeConfig.triggerTapFeedback(v); triggerScreenOff(); }
            });
            TextView dsBright = makeDriveSafeTopBtn("☀ Brilho", palette.cardBg, Color.parseColor("#FFB74D"), true);
            dsBright.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { driveSafeConfig.triggerTapFeedback(v); openQuickBrightnessDialog(); }
            });
            TextView dsClearRam = makeDriveSafeTopBtn(isPort ? "🧹 RAM" : "🧹 Limpar RAM", palette.cardBg, palette.accent, true);
            FontStyleManager.markAsTopBarItem(dsClearRam);
            dsClearRam.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { driveSafeConfig.triggerTapFeedback(v); triggerClearMemoryAndCache(); }
            });
            TextView dsQuickGrid = makeDriveSafeTopBtn("☰ Ações", palette.accent,
                    palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14"), true);
            dsQuickGrid.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { driveSafeConfig.triggerTapFeedback(v); openDriveSafeQuickActionsModal(); }
            });
            TextView dsConfig = makeDriveSafeTopBtn("⚙ Config.", palette.cardBg, palette.textPrimary, true);
            dsConfig.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { driveSafeConfig.triggerTapFeedback(v); openConfigScreen(ConfigActivity.TAB_GARAGE); }
            });
            tvConfigBtn = dsConfig;
            refreshConfigUpdateBadge();

            tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 22 : 25);

            if (!isPort) {
                View sp = new View(this);
                sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                topBar.addView(sp);

                // Voice button directly to the LEFT of Limpar RAM!
                addMarginStart(dsVoiceBtn, 8);
                topBar.addView(dsVoiceBtn);
                addMarginStart(dsClearRam, 8);
                topBar.addView(dsClearRam);
                addMarginStart(tvCloudTopBtn, 8);
                topBar.addView(tvCloudTopBtn);
                addMarginStart(dsScreenOff, 8);
                topBar.addView(dsScreenOff);
                addMarginStart(dsBright, 8);
                topBar.addView(dsBright);
                addMarginStart(dsQuickGrid, 8);
                topBar.addView(dsQuickGrid);
                addMarginStart(dsConfig, 8);
                topBar.addView(dsConfig);
                if (showDate) topBar.addView(tvDate);
                topBar.addView(tvClock);
                rootLayout.addView(topBar);
            } else {
                View sp1 = new View(this);
                sp1.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                topBar.addView(sp1);
                topBar.addView(dsConfig);
                if (showDate) topBar.addView(tvDate);
                topBar.addView(tvClock);
                rootLayout.addView(topBar);

                LinearLayout dsRow2 = new LinearLayout(this);
                dsRow2.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
                r2lp.topMargin = dp(8);
                dsRow2.setLayoutParams(r2lp);

                TextView[] row2Btns = new TextView[]{dsScreenOff, dsBright, dsVoiceBtn, dsClearRam, tvCloudTopBtn, dsQuickGrid};
                for (int bi = 0; bi < row2Btns.length; bi++) {
                    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    if (bi > 0) blp.leftMargin = dp(5);
                    row2Btns[bi].setLayoutParams(blp);
                    row2Btns[bi].setGravity(Gravity.CENTER);
                    row2Btns[bi].setSingleLine(true);
                    row2Btns[bi].setPadding(dp(4), 0, dp(4), 0);
                    row2Btns[bi].setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    dsRow2.addView(row2Btns[bi]);
                }
                rootLayout.addView(dsRow2);
            }
        } else if (!isPort) {
            // Classic Horizontal Top Bar:
            HorizontalScrollView centerScroll = new HorizontalScrollView(this);
            centerScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            csLp.leftMargin = dp(10);
            csLp.rightMargin = dp(6);
            centerScroll.setLayoutParams(csLp);
            centerScroll.addView(optPillsStrip);
            topBar.addView(centerScroll);

            if (showUpdates) topBar.addView(tvUpdatesBtn);
            topBar.addView(tvConfigBtn);
            if (showDate) topBar.addView(tvDate);
            topBar.addView(tvClock);
            rootLayout.addView(topBar);
        } else {
            // Vertical (Tesla) Row 1 (ALWAYS pinned): Brand + Atualizar + Config. + Date + Clock
            View sp1 = new View(this);
            sp1.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
            topBar.addView(sp1);
            if (showUpdates) topBar.addView(tvUpdatesBtn);
            topBar.addView(tvConfigBtn);
            if (showDate) topBar.addView(tvDate);
            topBar.addView(tvClock);
            rootLayout.addView(topBar);

            // Vertical (Tesla) Row 2: Enabled Optional Shortcuts (smooth horizontal scroll)
            if (addedOpt > 0) {
                HorizontalScrollView topPillsScroll = new HorizontalScrollView(this);
                topPillsScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout.LayoutParams tpsLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tpsLp.topMargin = dp(6);
                topPillsScroll.setLayoutParams(tpsLp);
                topPillsScroll.addView(optPillsStrip);
                rootLayout.addView(topPillsScroll);
            }
        }

        // 1.5 LAST-TRIP BANNER (shown automatically when starting a new trip or on boot if a trip exists)
        tripBannerRow = new LinearLayout(this);
        tripBannerRow.setOrientation(LinearLayout.HORIZONTAL);
        tripBannerRow.setGravity(Gravity.CENTER_VERTICAL);
        tripBannerRow.setPadding(dp(14), dp(7), dp(10), dp(7));
        tripBannerRow.setBackground(makeRounded(Color.parseColor("#162338"), palette.accent, 12, 1));
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.topMargin = dp(8);
        tripBannerRow.setLayoutParams(tbLp);
        tripBannerRow.setVisibility(View.GONE);

        tvTripBannerText = new TextView(this);
        tvTripBannerText.setTextColor(palette.textPrimary);
        tvTripBannerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvTripBannerText.setTypeface(null, Typeface.BOLD);
        tvTripBannerText.setSingleLine(true);
        tvTripBannerText.setEllipsize(TextUtils.TruncateAt.END);
        tvTripBannerText.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tripBannerRow.addView(tvTripBannerText);

        TextView btnVerRel = new TextView(this);
        btnVerRel.setText("Relatório");
        btnVerRel.setTextColor((palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        btnVerRel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btnVerRel.setTypeface(null, Typeface.BOLD);
        btnVerRel.setPadding(dp(10), dp(4), dp(10), dp(4));
        btnVerRel.setBackground(makeRounded(palette.accent, palette.accent, 8, 1));
        btnVerRel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_REPORTS); }
        });
        tripBannerRow.addView(btnVerRel);

        TextView btnDismissBanner = new TextView(this);
        btnDismissBanner.setText("  ✕  ");
        btnDismissBanner.setTextColor(palette.textSecondary);
        btnDismissBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btnDismissBanner.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tripBannerRow.setVisibility(View.GONE); }
        });
        tripBannerRow.addView(btnDismissBanner);
        rootLayout.addView(tripBannerRow);

        // 2. MAIN DASHBOARD (3 Horizontal Columns in Landscape; 3 Vertical Tesla Panels in Portrait!)
        LinearLayout cardsRow = new LinearLayout(this);
        cardsRow.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        crLp.topMargin = dp(isPort ? 8 : 12);
        crLp.bottomMargin = dp(isPort ? 8 : 12);
        cardsRow.setLayoutParams(crLp);

        // In Vertical (Tesla) screens, ALWAYS use the spacious 2-division layout (Top: Car/GPS, Bottom: Audio or Video)!
        final boolean isTwoCol = isPort || ThemeConfig.LAYOUT_2_CARDS.equals(themeConfig.getHomeLayout());
        dualCenterCardRef = null;
        dualRightCardRef = null;
        btnDualAudioTab = null;
        btnDualVideoTab = null;

        // --- CARD 1: SWITCHABLE CAR / WAZE / GOOGLE MAPS + SPEEDOMETER ---
        LinearLayout leftCard = makeDashCard();
        leftCard.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 4.7f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, isTwoCol ? 0.88f : 1f));
        leftCard.setGravity(Gravity.CENTER_HORIZONTAL);

        // Card 1 top header row
        LinearLayout speedHeader = new LinearLayout(this);
        speedHeader.setOrientation(LinearLayout.HORIZONTAL);
        speedHeader.setGravity(Gravity.CENTER_VERTICAL);
        speedHeader.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tvLeftHeaderTitle = new TextView(this);
        tvLeftHeaderTitle.setText("VELOCÍMETRO & GPS");
        tvLeftHeaderTitle.setTextColor(palette.textSecondary);
        tvLeftHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvLeftHeaderTitle.setTypeface(null, Typeface.BOLD);
        tvLeftHeaderTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        speedHeader.addView(tvLeftHeaderTitle);

        TextView btnCockpit = new TextView(this);
        btnCockpit.setText("Cockpit");
        btnCockpit.setTextColor(palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14"));
        btnCockpit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btnCockpit.setTypeface(null, Typeface.BOLD);
        btnCockpit.setPadding(dp(10), dp(4), dp(10), dp(4));
        btnCockpit.setBackground(makeRounded(palette.accent, palette.accent, 10, 1));
        LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ckLp.rightMargin = dp(6);
        btnCockpit.setLayoutParams(ckLp);
        btnCockpit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AppRegistry.markUserLaunch();
                startActivity(new Intent(MainActivity.this, CockpitActivity.class));
            }
        });
        speedHeader.addView(btnCockpit);

        tvLeftHeaderBtn = new TextView(this);
        tvLeftHeaderBtn.setText("Trocar Carro");
        tvLeftHeaderBtn.setTextColor(palette.accent);
        tvLeftHeaderBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvLeftHeaderBtn.setTypeface(null, Typeface.BOLD);
        tvLeftHeaderBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        tvLeftHeaderBtn.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 10, 1));
        tvLeftHeaderBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (MediaSlotConfig.LEFT_CAR.equals(mediaSlots.getLeftMode())) {
                    openCarPickerDialog();
                } else {
                    renderLeftCardSlot();
                    Toast.makeText(MainActivity.this, "Centralizando mapa no GPS...", Toast.LENGTH_SHORT).show();
                }
            }
        });
        speedHeader.addView(tvLeftHeaderBtn);
        leftCard.addView(speedHeader);

        // Quick 1-tap switcher: Carro | Waze | Maps (with colorful brand icons)
        leftTabsRow = new LinearLayout(this);
        leftTabsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ltrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        ltrLp.topMargin = dp(8);
        leftTabsRow.setLayoutParams(ltrLp);
        leftCard.addView(leftTabsRow);
        rebuildLeftTabs();

        // Dynamic main area (Car on Highway OR Embedded Waze Live Map OR Embedded Google Maps)
        // Wrapped in leftSlotHost so TurnSignalCameraOverlayView sits cleanly on top of the car area
        // and survives renderLeftCardSlot() rebuilds!
        FrameLayout leftSlotHost = new FrameLayout(this);
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        rsLp.topMargin = dp(8);
        rsLp.bottomMargin = dp(8);
        leftSlotHost.setLayoutParams(rsLp);

        leftContentFrame = new FrameLayout(this);
        leftContentFrame.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        leftSlotHost.addView(leftContentFrame);

        homeTurnCamOverlay = new TurnSignalCameraOverlayView(this);
        homeTurnCamOverlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        homeTurnCamOverlay.setDismissListener(new TurnSignalCameraOverlayView.DismissListener() {
            @Override public void onDismissRequested() {
                if (turnSignalCamManager != null) turnSignalCamManager.dismissNow();
            }
        });
        leftSlotHost.addView(homeTurnCamOverlay);
        leftCard.addView(leftSlotHost);

        // Bottom action bar for Card 1
        leftActionRow = new LinearLayout(this);
        leftActionRow.setOrientation(LinearLayout.HORIZONTAL);
        leftActionRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        leftCard.addView(leftActionRow);

        cardsRow.addView(leftCard);
        renderLeftCardSlot();

        // --- CARD 2: CLOCK + GPS WEATHER + AUDIO HUB + CAR SHORTCUTS + VOLUME ---
        LinearLayout centerCard = makeDashCard();
        LinearLayout.LayoutParams ccLp = isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 3.5f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.12f);
        if (isPort) {
            ccLp.topMargin = dp(8);
            ccLp.bottomMargin = dp(8);
        } else {
            ccLp.leftMargin = dp(12);
            ccLp.rightMargin = dp(12);
        }
        centerCard.setLayoutParams(ccLp);
        centerCard.setGravity(Gravity.CENTER_HORIZONTAL);

        // Header row: title + Trocar Áudio pill
        LinearLayout audioHeader = new LinearLayout(this);
        audioHeader.setOrientation(LinearLayout.HORIZONTAL);
        audioHeader.setGravity(Gravity.CENTER_VERTICAL);
        audioHeader.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView lblAudio = new TextView(this);
        lblAudio.setText("ÁUDIO & CONTROLES");
        lblAudio.setTextColor(palette.textSecondary);
        lblAudio.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lblAudio.setTypeface(null, Typeface.BOLD);
        lblAudio.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        audioHeader.addView(lblAudio);

        TextView btnSwitchAudio = new TextView(this);
        btnSwitchAudio.setText("Trocar Áudio");
        btnSwitchAudio.setTextColor(palette.accent);
        btnSwitchAudio.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btnSwitchAudio.setTypeface(null, Typeface.BOLD);
        btnSwitchAudio.setPadding(dp(10), dp(4), dp(10), dp(4));
        btnSwitchAudio.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 10, 1));
        btnSwitchAudio.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAudioSourceDialog(); }
        });
        audioHeader.addView(btnSwitchAudio);
        centerCard.addView(audioHeader);

        tvCenterClock = null;
        tvCenterDate = null;
        tvCenterWeatherMain = null;
        tvCenterWeatherSub = null;

        // Quick 1-tap Audio Source Tabs (Rádio | Spotify | YT Music | MP3 with colorful brand icons)
        audioTabsRow = new LinearLayout(this);
        audioTabsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams atrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        atrLp.topMargin = dp(8);
        audioTabsRow.setLayoutParams(atrLp);
        centerCard.addView(audioTabsRow);
        rebuildAudioTabs();

        // Spacious Radio / Album Art + Frequency/Title display + 6 Radio Favorite Thumbnails OR Rainbow LED Equalizer
        FrameLayout nowPlayingFrame = new FrameLayout(this);
        LinearLayout.LayoutParams nprLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        nprLp.topMargin = dp(8);
        nprLp.bottomMargin = dp(8);
        nowPlayingFrame.setLayoutParams(nprLp);

        nowPlayingRow = new LinearLayout(this);
        nowPlayingRow.setOrientation(LinearLayout.HORIZONTAL);
        nowPlayingRow.setGravity(Gravity.CENTER_VERTICAL);
        nowPlayingRow.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        nowPlayingRow.setPadding(dp(6), dp(6), dp(6), dp(6));
        nowPlayingRow.setBackground(makeRounded(palette.bg, palette.cardStroke, 14, 1));

        int favColWidth = isPort ? dp(198) : (isTwoCol ? dp(88) : dp(68));
        radioFavLeftCol = new LinearLayout(this);
        radioFavLeftCol.setOrientation(isPort ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        radioFavLeftCol.setGravity(Gravity.CENTER_VERTICAL);
        radioFavLeftCol.setLayoutParams(new LinearLayout.LayoutParams(favColWidth, ViewGroup.LayoutParams.MATCH_PARENT));
        nowPlayingRow.addView(radioFavLeftCol);

        LinearLayout centerDisplayCol = new LinearLayout(this);
        centerDisplayCol.setOrientation(LinearLayout.VERTICAL);
        centerDisplayCol.setGravity(Gravity.CENTER);
        centerDisplayCol.setPadding(dp(4), 0, dp(4), 0);
        centerDisplayCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        FrameLayout logoFrame = new FrameLayout(this);
        int logoBoxDp = isPort ? dp(88) : (isTwoCol ? dp(80) : dp(88));
        LinearLayout.LayoutParams lfLp = new LinearLayout.LayoutParams(logoBoxDp, logoBoxDp);
        logoFrame.setLayoutParams(lfLp);
        logoFrame.setBackground(makeRounded(palette.cardBg, palette.accent, 16, 2));
        logoFrame.setPadding(dp(5), dp(5), dp(5), dp(5));
        logoFrame.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCurrentAudioApp(); }
        });

        ivRadioLogo = new ImageView(this);
        ivRadioLogo.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ivRadioLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logoFrame.addView(ivRadioLogo);

        tvRadioPlaceholder = new TextView(this);
        tvRadioPlaceholder.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tvRadioPlaceholder.setGravity(Gravity.CENTER);
        tvRadioPlaceholder.setTextColor(palette.accent);
        tvRadioPlaceholder.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tvRadioPlaceholder.setTypeface(null, Typeface.BOLD);
        logoFrame.addView(tvRadioPlaceholder);
        centerDisplayCol.addView(logoFrame);

        tvRadioFreq = new TextView(this);
        tvRadioFreq.setTextColor(palette.textPrimary);
        tvRadioFreq.setTextSize(TypedValue.COMPLEX_UNIT_SP, isTwoCol ? 22 : 20);
        tvRadioFreq.setTypeface(null, Typeface.BOLD);
        tvRadioFreq.setGravity(Gravity.CENTER);
        tvRadioFreq.setSingleLine(true);
        tvRadioFreq.setEllipsize(TextUtils.TruncateAt.END);
        tvRadioFreq.setPadding(0, dp(5), 0, 0);
        tvRadioFreq.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tvRadioFreq.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCurrentAudioApp(); }
        });
        centerDisplayCol.addView(tvRadioFreq);

        tvRadioStation = new TextView(this);
        tvRadioStation.setTextColor(palette.textSecondary);
        tvRadioStation.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvRadioStation.setGravity(Gravity.CENTER);
        tvRadioStation.setSingleLine(true);
        tvRadioStation.setEllipsize(TextUtils.TruncateAt.END);
        tvRadioStation.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        centerDisplayCol.addView(tvRadioStation);

        tvAudioPermHint = new TextView(this);
        tvAudioPermHint.setText("Ativar capa/título ao vivo");
        tvAudioPermHint.setTextColor(palette.accent2);
        tvAudioPermHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvAudioPermHint.setTypeface(null, Typeface.BOLD);
        tvAudioPermHint.setPadding(dp(8), dp(3), dp(8), dp(3));
        tvAudioPermHint.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 8, 1));
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phLp.topMargin = dp(4);
        tvAudioPermHint.setLayoutParams(phLp);
        tvAudioPermHint.setVisibility(View.GONE);
        tvAudioPermHint.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(MainActivity.this, "Ative 'RegisCar Mídia' para mostrar capa e título ao vivo", Toast.LENGTH_LONG).show();
                MediaMonitorService.openNotificationAccessSettings(MainActivity.this);
            }
        });
        centerDisplayCol.addView(tvAudioPermHint);
        nowPlayingRow.addView(centerDisplayCol);

        radioFavRightCol = new LinearLayout(this);
        radioFavRightCol.setOrientation(isPort ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        radioFavRightCol.setGravity(Gravity.CENTER_VERTICAL);
        radioFavRightCol.setLayoutParams(new LinearLayout.LayoutParams(favColWidth, ViewGroup.LayoutParams.MATCH_PARENT));
        nowPlayingRow.addView(radioFavRightCol);

        homeRadioFavsLastMod = -2L;
        lastRadioFavHighlightKey = "";
        nowPlayingFrame.addView(nowPlayingRow);

        // Rainbow LED Spectrum Equalizer Overlay (toggled by button between Bluetooth & CarPlay)
        audioEqOverlay = new FrameLayout(this);
        audioEqOverlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        audioEqOverlay.setBackground(makeRounded(Color.parseColor("#04060A"), palette.cardStroke, 14, 1));
        audioEqOverlay.setPadding(dp(2), dp(2), dp(2), dp(2));
        audioEqOverlay.setVisibility(View.GONE);

        audioEqualizerView = new AudioEqualizerView(this);
        audioEqualizerView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        audioEqOverlay.addView(audioEqualizerView);

        // Translucent top info strip inside the Equalizer showing current Song / Artist / Station!
        LinearLayout eqInfoStrip = new LinearLayout(this);
        eqInfoStrip.setOrientation(LinearLayout.VERTICAL);
        eqInfoStrip.setGravity(Gravity.CENTER_HORIZONTAL);
        eqInfoStrip.setPadding(dp(10), dp(4), dp(10), dp(5));
        GradientDrawable stripGrad = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#CC04060A"), Color.parseColor("#8804060A"), Color.TRANSPARENT});
        stripGrad.setCornerRadii(new float[]{dp(12), dp(12), dp(12), dp(12), 0, 0, 0, 0});
        eqInfoStrip.setBackground(stripGrad);
        eqInfoStrip.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        tvEqTitle = new TextView(this);
        tvEqTitle.setTextColor(Color.WHITE);
        tvEqTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 15 : 14);
        tvEqTitle.setTypeface(null, Typeface.BOLD);
        tvEqTitle.setGravity(Gravity.CENTER);
        tvEqTitle.setSingleLine(true);
        tvEqTitle.setEllipsize(TextUtils.TruncateAt.END);
        eqInfoStrip.addView(tvEqTitle);

        tvEqArtist = new TextView(this);
        tvEqArtist.setTextColor(Color.parseColor("#67E8F9"));
        tvEqArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvEqArtist.setGravity(Gravity.CENTER);
        tvEqArtist.setSingleLine(true);
        tvEqArtist.setEllipsize(TextUtils.TruncateAt.END);
        eqInfoStrip.addView(tvEqArtist);

        audioEqOverlay.addView(eqInfoStrip);
        audioEqOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCurrentAudioApp(); }
        });
        nowPlayingFrame.addView(audioEqOverlay);

        centerCard.addView(nowPlayingFrame);

        // Radio / Audio controls row (Drive-Safe 4.0: tall 58dp targets + 10dp dead-zone spacing!)
        LinearLayout radioCtrls = new LinearLayout(this);
        radioCtrls.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(isDriveSafe ? 58 : 44));
        rcLp.bottomMargin = dp(isDriveSafe ? 10 : 6);
        radioCtrls.setLayoutParams(rcLp);

        int ctrlGap = dp(isDriveSafe ? 10 : 5);
        btnAudioPrev = makeTileBtn(isDriveSafe ? "⏮" : "<<", palette.btnBg, palette.textPrimary);
        if (isDriveSafe) btnAudioPrev.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        btnAudioPrev.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f));
        btnAudioPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v); handleAudioPrev(); }
        });

        btnAudioPlayPause = makeTileBtn("▶", palette.btnBg, palette.accent);
        if (isDriveSafe) btnAudioPlayPause.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        ppLp.leftMargin = ctrlGap;
        btnAudioPlayPause.setLayoutParams(ppLp);
        btnAudioPlayPause.setVisibility(View.GONE);
        btnAudioPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v); handleAudioPlayPause(); }
        });

        btnAudioCenter = makeTileBtn("Abrir Rádio", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        if (isDriveSafe) btnAudioCenter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        LinearLayout.LayoutParams boLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.8f);
        boLp.leftMargin = ctrlGap; boLp.rightMargin = ctrlGap;
        btnAudioCenter.setLayoutParams(boLp);
        btnAudioCenter.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v); openCurrentAudioApp(); }
        });

        btnAudioNext = makeTileBtn(isDriveSafe ? "⏭" : ">>", palette.btnBg, palette.textPrimary);
        if (isDriveSafe) btnAudioNext.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        btnAudioNext.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f));
        btnAudioNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v); handleAudioNext(); }
        });

        radioCtrls.addView(btnAudioPrev);
        radioCtrls.addView(btnAudioPlayPause);
        radioCtrls.addView(btnAudioCenter);
        radioCtrls.addView(btnAudioNext);
        centerCard.addView(radioCtrls);

        if (!isDriveSafe) {
            // Classic compact row: Bluetooth | Equaliz./Ícones | CarPlay | DSP
            LinearLayout carRow = new LinearLayout(this);
            carRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams carLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
            carLp.bottomMargin = dp(4);
            carRow.setLayoutParams(carLp);

            Button bBt = makeCompactBtn("Bluetooth", palette.btnBg, palette.accent);
            bBt.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            bBt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    appRegistry.launchPackage("com.regiscar.fone", "com.nwd.android.phone", "com.nwd.bt.music");
                }
            });

            btnEqToggle = makeCompactBtn("Equaliz.", palette.btnBg, Color.parseColor("#2EE59D"));
            LinearLayout.LayoutParams eqLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            eqLp.leftMargin = dp(5);
            btnEqToggle.setLayoutParams(eqLp);
            btnEqToggle.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleAudioEqualizerMode(); }
            });

            Button bZlink = makeCompactBtn("CarPlay", palette.btnBg, palette.textPrimary);
            LinearLayout.LayoutParams zlLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            zlLp.leftMargin = dp(5); zlLp.rightMargin = dp(5);
            bZlink.setLayoutParams(zlLp);
            bZlink.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!appRegistry.launchPackage("com.zjinnova.zlink")) {
                        Toast.makeText(MainActivity.this, "ZLink não encontrado", Toast.LENGTH_SHORT).show();
                    }
                }
            });

            Button bDsp = makeCompactBtn("DSP", palette.btnBg, palette.textPrimary);
            bDsp.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.85f));
            bDsp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { appRegistry.launchPackage("com.nwd.audioset"); }
            });

            carRow.addView(bBt);
            carRow.addView(btnEqToggle);
            carRow.addView(bZlink);
            carRow.addView(bDsp);
            centerCard.addView(carRow);
        } else {
            btnEqToggle = null;
        }

        // Volume label + Vol - | Mudo | Vol + (+ giant "🎛 Mais" in Drive-Safe 4.0!)
        tvVolumeLabel = new TextView(this);
        tvVolumeLabel.setTextColor(palette.textSecondary);
        tvVolumeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, isDriveSafe ? 12 : 10);
        tvVolumeLabel.setGravity(Gravity.CENTER);
        centerCard.addView(tvVolumeLabel);

        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(isDriveSafe ? 56 : 42));
        vrLp.topMargin = dp(isDriveSafe ? 4 : 2);
        volRow.setLayoutParams(vrLp);

        int volGap = dp(isDriveSafe ? 10 : 6);
        Button bVolDown = makeTileBtn("VOL −", palette.btnBg, palette.textPrimary);
        if (isDriveSafe) bVolDown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        bVolDown.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bVolDown.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v); adjustVolume(AudioManager.ADJUST_LOWER); } });

        btnMuteCtrl = makeTileBtn("MUDO", palette.btnBg, palette.accent2);
        if (isDriveSafe) btnMuteCtrl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams muLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.95f);
        muLp.leftMargin = volGap; muLp.rightMargin = volGap;
        btnMuteCtrl.setLayoutParams(muLp);
        btnMuteCtrl.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v); toggleMute(); } });

        Button bVolUp = makeTileBtn("VOL +", palette.btnBg, palette.accent);
        if (isDriveSafe) bVolUp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        bVolUp.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bVolUp.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v); adjustVolume(AudioManager.ADJUST_RAISE); } });

        volRow.addView(bVolDown);
        volRow.addView(btnMuteCtrl);
        volRow.addView(bVolUp);

        if (isDriveSafe) {
            Button bAudioMore = makeTileBtn("🎛 Mais", palette.btnBg, Color.parseColor("#2EE59D"));
            bAudioMore.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            LinearLayout.LayoutParams amLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.95f);
            amLp.leftMargin = volGap;
            bAudioMore.setLayoutParams(amLp);
            bAudioMore.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v);
                    openDriveSafeAudioDrawerModal();
                }
            });
            volRow.addView(bAudioMore);
        }
        centerCard.addView(volRow);

        if (!isTwoCol) {
            cardsRow.addView(centerCard);
        }

        // --- CARD 3: LARGE DEDICATED MINI-VIDEO WINDOW ---
        LinearLayout rightCard = makeDashCard();
        rightCard.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 2.8f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f));

        // Header row: title + Escolher Vídeo pill
        LinearLayout vidHeader = new LinearLayout(this);
        vidHeader.setOrientation(LinearLayout.HORIZONTAL);
        vidHeader.setGravity(Gravity.CENTER_VERTICAL);
        vidHeader.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tvVideoHeaderTitle = new TextView(this);
        tvVideoHeaderTitle.setText("VÍDEO");
        tvVideoHeaderTitle.setTextColor(palette.textSecondary);
        tvVideoHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvVideoHeaderTitle.setTypeface(null, Typeface.BOLD);
        tvVideoHeaderTitle.setSingleLine(true);
        tvVideoHeaderTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvVideoHeaderTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        vidHeader.addView(tvVideoHeaderTitle);

        TextView btnPickVideo = new TextView(this);
        btnPickVideo.setText("Escolher Vídeo");
        btnPickVideo.setTextColor(palette.accent);
        btnPickVideo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btnPickVideo.setTypeface(null, Typeface.BOLD);
        btnPickVideo.setPadding(dp(10), dp(4), dp(10), dp(4));
        btnPickVideo.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 10, 1));
        btnPickVideo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openVideoPickerDialog(); }
        });
        vidHeader.addView(btnPickVideo);
        rightCard.addView(vidHeader);

        // Expanded large Mini-video display container (fills almost the entire Card 3!)
        miniVideoContainer = new FrameLayout(this);
        miniVideoContainer.setBackground(makeRounded(Color.parseColor("#070A10"), palette.cardStroke, 12, 1));
        miniVideoContainer.setPadding(dp(2), dp(2), dp(2), dp(2));
        LinearLayout.LayoutParams mvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        mvLp.topMargin = dp(8);
        mvLp.bottomMargin = dp(8);
        miniVideoContainer.setLayoutParams(mvLp);
        rightCard.addView(miniVideoContainer);

        // Mini-video quick action bar
        videoActionBar = new LinearLayout(this);
        videoActionBar.setOrientation(LinearLayout.HORIZONTAL);
        videoActionBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        rightCard.addView(videoActionBar);

        if (!isTwoCol) {
            cardsRow.addView(rightCard);
        } else {
            // 2-DIVISION WIDE LAYOUT: Right half combines Audio & Video with a crisp 1-tap top switcher!
            LinearLayout vidVolRow = new LinearLayout(this);
            vidVolRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams vvrLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
            vvrLp.topMargin = dp(6);
            vidVolRow.setLayoutParams(vvrLp);

            Button bvDn = makeCompactBtn("Vol -", palette.btnBg, palette.textPrimary);
            bvDn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            bvDn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { adjustVolume(AudioManager.ADJUST_LOWER); } });

            Button bvMu = makeCompactBtn("Mudo", palette.btnBg, palette.accent2);
            LinearLayout.LayoutParams bvmLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            bvmLp.leftMargin = dp(6); bvmLp.rightMargin = dp(6);
            bvMu.setLayoutParams(bvmLp);
            bvMu.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { toggleMute(); } });

            Button bvUp = makeCompactBtn("Vol +", palette.btnBg, palette.accent);
            bvUp.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            bvUp.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { adjustVolume(AudioManager.ADJUST_RAISE); } });

            vidVolRow.addView(bvDn);
            vidVolRow.addView(bvMu);
            vidVolRow.addView(bvUp);
            rightCard.addView(vidVolRow);

            LinearLayout dualRightCard = makeDashCard();
            LinearLayout.LayoutParams drcLp = isPort
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 5.3f)
                    : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.12f);
            if (isPort) drcLp.topMargin = dp(8);
            else drcLp.leftMargin = dp(12);
            dualRightCard.setLayoutParams(drcLp);

            // Top Segmented Switcher: Áudio & Controles | Vídeos & TV
            LinearLayout switcher = new LinearLayout(this);
            switcher.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
            swLp.bottomMargin = dp(10);
            switcher.setLayoutParams(swLp);

            btnDualAudioTab = makeTileBtn("♪ Áudio & Controles", palette.accent, palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14"));
            btnDualAudioTab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            btnDualAudioTab.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            btnDualAudioTab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchDualRightTab(ThemeConfig.DUAL_TAB_AUDIO); }
            });

            btnDualVideoTab = makeTileBtn("▶ Vídeos & TV", palette.btnBg, palette.textPrimary);
            btnDualVideoTab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            LinearLayout.LayoutParams dvtLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            dvtLp.leftMargin = dp(8);
            btnDualVideoTab.setLayoutParams(dvtLp);
            btnDualVideoTab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchDualRightTab(ThemeConfig.DUAL_TAB_VIDEO); }
            });

            switcher.addView(btnDualAudioTab);
            switcher.addView(btnDualVideoTab);
            dualRightCard.addView(switcher);

            // Strip inner card chrome so both fit flush inside the unified right card
            centerCard.setBackground(null);
            centerCard.setPadding(0, 0, 0, 0);
            centerCard.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            rightCard.setBackground(null);
            rightCard.setPadding(0, 0, 0, 0);
            rightCard.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            FrameLayout dualBody = new FrameLayout(this);
            dualBody.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            dualBody.addView(centerCard);
            dualBody.addView(rightCard);
            dualRightCard.addView(dualBody);

            dualCenterCardRef = centerCard;
            dualRightCardRef = rightCard;
            cardsRow.addView(dualRightCard);
            switchDualRightTab(themeConfig.getDualRightTab());
        }

        renderMiniVideoSlot();

        rootLayout.addView(cardsRow);

        // 3. BOTTOM CUSTOMIZABLE DOCK BAR (Drive-Safe 4.0: tall 92dp hit targets + extra spacing!)
        int iconScalePct = fontStyleManager != null ? fontStyleManager.getIconScalePct() : 100;
        int dockHeightDp = isDriveSafe ? 94 : (iconScalePct >= 130 ? 96 : (iconScalePct >= 115 ? 90 : 84));
        dockRow = new LinearLayout(this);
        dockRow.setOrientation(LinearLayout.HORIZONTAL);
        dockRow.setGravity(Gravity.CENTER_VERTICAL);
        dockRow.setPadding(dp(8), dp(6), dp(8), dp(6));
        dockScrollView = null;
        if (isPort) {
            dockScrollView = new HorizontalScrollView(this);
            dockScrollView.setHorizontalScrollBarEnabled(false);
            dockScrollView.setFillViewport(true);
            dockScrollView.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 18, 1));
            dockScrollView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(dockHeightDp)));
            dockRow.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            dockScrollView.addView(dockRow);
            rootLayout.addView(dockScrollView);
        } else {
            dockRow.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 18, 1));
            dockRow.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(dockHeightDp)));
            rootLayout.addView(dockRow);
        }

        FrameLayout homeFrame = new FrameLayout(this);
        homeFrame.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        homeFrame.addView(rootLayout);

        radarOverlay = new RadarAlertOverlayView(this);
        FrameLayout.LayoutParams roLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(132), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        radarOverlay.setLayoutParams(roLp);
        if (Build.VERSION.SDK_INT >= 21) {
            radarOverlay.setElevation(dp(24));
        }
        radarOverlay.setDismissListener(new RadarAlertOverlayView.DismissListener() {
            @Override public void onDismissAlert(String radarId) {
                if (radarManager != null) radarManager.dismissCurrentAlert(radarId);
            }
        });
        homeFrame.addView(radarOverlay);

        valetOverlay = buildValetOverlay();
        valetOverlay.setVisibility(View.GONE);
        homeFrame.addView(valetOverlay);

        setContentView(homeFrame);
        syncValetLockOverlay();
        if (radarManager != null) {
            RadarManager.AlertState demo = radarManager.getActiveDemoAlert();
            if (demo != null) {
                radarOverlay.updateAlert(demo, radarManager.getAlertDistanceMeters());
            }
        }
        updateClock();
        updateRadioWidget();
        updateVolumeLabel();
        rebuildDock();
        syncAudioEqualizerVisibility();
        I18n.applyToViewTree(this, rootLayout);
        if (fontStyleManager != null) {
            fontStyleManager.applyToTree(rootLayout, palette != null && palette.isLight);
        }
    }

    private void rebuildDock() {
        if (dockRow == null) return;
        dockRow.removeAllViews();
        boolean isPort = ScreenOrientationHelper.isPortrait(this);
        int slotCount = appRegistry != null ? appRegistry.getDockSlotCount() : AppRegistry.DOCK_SLOTS;

        // Even full-width distribution when all items fit comfortably; smooth horizontal scroll for 9/12 in Portrait
        boolean useWeightedEvenLayout = !isPort || slotCount <= 6;
        if (isPort && dockScrollView != null) {
            dockRow.setLayoutParams(new FrameLayout.LayoutParams(
                    useWeightedEvenLayout ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        int iconDp = (slotCount <= 3) ? 46 : ((slotCount <= 6) ? 44 : 40);
        float labelSp = (slotCount <= 3) ? 11.5f : ((slotCount <= 6) ? 10.5f : 10f);
        int scrollSlotWidthDp = (slotCount == 9) ? 84 : 76;

        for (int i = 0; i < slotCount; i++) {
            final int slot = i;
            final String pkg = appRegistry.getDockPackage(slot);
            final boolean isEmpty = (pkg == null || pkg.isEmpty());
            String label = isEmpty ? "Adicionar" : appRegistry.getAppLabel(pkg);
            Drawable icon = isEmpty ? null : appRegistry.getAppIcon(pkg);

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = useWeightedEvenLayout
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    : new LinearLayout.LayoutParams(dp(scrollSlotWidthDp), ViewGroup.LayoutParams.MATCH_PARENT);
            item.setLayoutParams(lp);

            if (icon != null) {
                ImageView iv = new ImageView(this);
                iv.setLayoutParams(new LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)));
                iv.setImageDrawable(icon);
                item.addView(iv);
            } else {
                TextView badge = new TextView(this);
                badge.setLayoutParams(new LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)));
                badge.setGravity(Gravity.CENTER);
                badge.setText(isEmpty ? "+" : (label.length() > 0 ? label.substring(0, 1).toUpperCase(Locale.US) : "+"));
                badge.setTextColor(isEmpty ? palette.accent : palette.textSecondary);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, isEmpty ? 20 : 17);
                badge.setTypeface(null, Typeface.BOLD);
                badge.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 12, 1));
                item.addView(badge);
            }

            TextView tv = new TextView(this);
            tv.setText(label);
            tv.setTextColor(isEmpty ? palette.textSecondary : palette.textPrimary);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSp);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(2), dp(2), dp(2), 0);
            FontStyleManager.markAsIconLabel(tv);
            item.addView(tv);

            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isEmpty || !appRegistry.launchPackage(pkg)) {
                        openDockAppPicker(slot);
                    }
                }
            });
            item.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    openDockAppPicker(slot);
                    return true;
                }
            });
            dockRow.addView(item);
        }

        // Last slot: All Apps Drawer button with crisp 3x3 icon, balanced with the shortcuts
        LinearLayout allBtn = new LinearLayout(this);
        allBtn.setOrientation(LinearLayout.VERTICAL);
        allBtn.setGravity(Gravity.CENTER);
        allBtn.setBackground(makeRounded(palette.btnBg, palette.accent, 14, 1));
        LinearLayout.LayoutParams alp = useWeightedEvenLayout
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                : new LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.MATCH_PARENT);
        alp.leftMargin = dp(4);
        allBtn.setLayoutParams(alp);

        ImageView allIcon = new ImageView(this);
        allIcon.setLayoutParams(new LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)));
        allIcon.setImageDrawable(BrandIcons.createAllAppsDrawable(this, dp(56), palette.accent));
        allBtn.addView(allIcon);

        TextView gridSub = new TextView(this);
        gridSub.setText("Todos Apps");
        gridSub.setTextColor(palette.accent);
        gridSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSp);
        gridSub.setTypeface(null, Typeface.BOLD);
        gridSub.setSingleLine(true);
        gridSub.setGravity(Gravity.CENTER);
        gridSub.setPadding(dp(2), dp(2), dp(2), 0);
        FontStyleManager.markAsIconLabel(gridSub);
        allBtn.addView(gridSub);

        allBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAllAppsDrawer(); }
        });
        dockRow.addView(allBtn);
        I18n.applyToViewTree(this, dockRow);
        if (fontStyleManager != null) {
            fontStyleManager.applyToTree(dockRow, palette != null && palette.isLight);
        }
    }

    // ---- LEFT CARD (CAR / WAZE / MAPS) METHODS ----
    private void releaseNavWebView() {
        if (navWebView != null) {
            try {
                navWebView.stopLoading();
                navWebView.loadUrl("about:blank");
                navWebView.destroy();
            } catch (Exception ignored) {}
            navWebView = null;
        }
    }

    private LinearLayout makeBrandTabButton(String iconKey, String label, boolean active) {
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.HORIZONTAL);
        tab.setGravity(Gravity.CENTER);
        tab.setPadding(dp(4), dp(2), dp(4), dp(2));
        int bg = active ? Color.argb(48, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent)) : palette.btnBg;
        tab.setBackground(makeRounded(bg, active ? palette.accent : palette.cardStroke, 10, active ? 2 : 1));

        ImageView iv = new ImageView(this);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(20), dp(20));
        ilp.rightMargin = dp(5);
        iv.setLayoutParams(ilp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageDrawable(BrandIcons.getTabIcon(this, appRegistry, iconKey, dp(24)));
        tab.addView(iv);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setSingleLine(true);
        tv.setTextColor(active ? palette.textPrimary : palette.textSecondary);
        tab.addView(tv);
        return tab;
    }

    private void rebuildLeftTabs() {
        if (leftTabsRow == null || mediaSlots == null) return;
        leftTabsRow.removeAllViews();
        String curMode = mediaSlots.getLeftMode();
        final String[][] tabs = new String[][]{
                {MediaSlotConfig.LEFT_CAR, "car", "Carro"},
                {MediaSlotConfig.LEFT_WAZE, "waze", "Waze"},
                {MediaSlotConfig.LEFT_MAPS, "maps", "Maps"}
        };
        for (int i = 0; i < tabs.length; i++) {
            final String modeId = tabs[i][0];
            String iconKey = tabs[i][1];
            String label = tabs[i][2];
            boolean active = modeId.equals(curMode);
            LinearLayout tab = makeBrandTabButton(iconKey, label, active);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            tab.setLayoutParams(lp);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mediaSlots.setLeftMode(modeId);
                    rebuildLeftTabs();
                    renderLeftCardSlot();
                }
            });
            leftTabsRow.addView(tab);
        }
    }

    private void renderLeftCardSlot() {
        if (leftContentFrame == null || leftActionRow == null || mediaSlots == null) return;
        releaseNavWebView();
        if (carRoadView != null) {
            carRoadView.setAnimating(false);
            carRoadView = null;
        }
        leftContentFrame.removeAllViews();
        leftActionRow.removeAllViews();
        tvSpeedValue = null;
        tvSpeedUnit = null;
        speedoView = null;
        tvCarNameBadge = null;
        tvObdHomePill = null;
        tvNavSpeedBadge = null;
        navTurnBanner = null;
        tvNavTurnTitle = null;
        tvNavTurnSub = null;

        String mode = mediaSlots.getLeftMode();

        boolean hideSpeedo = themeConfig != null && SpeedometerView.STYLE_NONE.equals(themeConfig.getSpeedoStyle());
        if (MediaSlotConfig.LEFT_CAR.equals(mode)) {
            if (tvLeftHeaderTitle != null) tvLeftHeaderTitle.setText(hideSpeedo ? "VEÍCULO & GPS" : "VELOCÍMETRO & GPS");
            if (tvLeftHeaderBtn != null) tvLeftHeaderBtn.setText("Trocar Carro");

            leftContentFrame.setBackground(null);
            leftContentFrame.setPadding(0, 0, 0, 0);
            leftContentFrame.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openCarPickerDialog(); }
            });

            carRoadView = new CarRoadView(this);
            carRoadView.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            carRoadView.setThemeColors(palette.accent, palette.cardBg);
            carRoadView.setSpeedKmh(curSpeedKmh);
            leftContentFrame.addView(carRoadView);

            speedoView = new SpeedometerView(this);
            speedoView.setStyle(themeConfig.getSpeedoStyle());
            speedoView.setThemeColors(palette.accent, palette.accent2);
            speedoView.setSpeedKmh(curSpeedKmh);
            FrameLayout.LayoutParams soLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(118),
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            soLp.topMargin = dp(2);
            speedoView.setLayoutParams(soLp);
            speedoView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String cur = themeConfig.getSpeedoStyle();
                    String next;
                    String label;
                    if (SpeedometerView.STYLE_DIGITAL.equals(cur)) {
                        next = SpeedometerView.STYLE_SPORT;
                        label = "Esportivo RPM";
                    } else if (SpeedometerView.STYLE_SPORT.equals(cur)) {
                        next = SpeedometerView.STYLE_ANALOG;
                        label = "Analógico Clássico";
                    } else {
                        next = SpeedometerView.STYLE_DIGITAL;
                        label = "Digital Moderno";
                    }
                    themeConfig.setSpeedoStyle(next);
                    lastAppliedVisualKey = themeConfig.getEffectiveStateKey();
                    speedoView.setStyle(next);
                    Toast.makeText(MainActivity.this, "Velocímetro: " + label, Toast.LENGTH_SHORT).show();
                }
            });
            leftContentFrame.addView(speedoView);

            tvCarNameBadge = new TextView(this);
            tvCarNameBadge.setTextColor(palette.textPrimary);
            tvCarNameBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvCarNameBadge.setTypeface(null, Typeface.BOLD);
            tvCarNameBadge.setPadding(dp(12), dp(4), dp(12), dp(4));
            tvCarNameBadge.setBackground(makeRounded(Color.parseColor("#B80B1018"), palette.cardStroke, 12, 1));
            FrameLayout.LayoutParams cbLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            cbLp.bottomMargin = dp(6);
            tvCarNameBadge.setLayoutParams(cbLp);
            leftContentFrame.addView(tvCarNameBadge);

            // Live OBD2 Telemetry Pill (shown automatically when ELM327 or Demo is active)
            tvObdHomePill = new TextView(this);
            tvObdHomePill.setTextColor(Color.WHITE);
            tvObdHomePill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvObdHomePill.setTypeface(null, Typeface.BOLD);
            tvObdHomePill.setPadding(dp(10), dp(4), dp(10), dp(4));
            tvObdHomePill.setBackground(makeRounded(Color.parseColor("#CC0B1622"), palette.accent, 10, 1));
            FrameLayout.LayoutParams obLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            obLp.bottomMargin = dp(34);
            tvObdHomePill.setLayoutParams(obLp);
            tvObdHomePill.setVisibility(View.GONE);
            tvObdHomePill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openConfigScreen(ConfigActivity.TAB_OBD2); }
            });
            leftContentFrame.addView(tvObdHomePill);
            if (obd2Manager != null) updateObdHomeOverlay(obd2Manager.getData());

            applySelectedCar();

            LinearLayout btnWaze = makeBrandTabButton("waze", "Waze", false);
            btnWaze.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            btnWaze.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!appRegistry.launchPackage("com.waze", "com.google.android.apps.maps")) {
                        Toast.makeText(MainActivity.this, "Waze não instalado", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            leftActionRow.addView(btnWaze);

            LinearLayout btnMaps = makeBrandTabButton("maps", "Maps", false);
            LinearLayout.LayoutParams mpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            mpLp.leftMargin = dp(8);
            btnMaps.setLayoutParams(mpLp);
            btnMaps.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!appRegistry.launchPackage("com.google.android.apps.maps", "com.waze")) {
                        Toast.makeText(MainActivity.this, "Maps não instalado", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            leftActionRow.addView(btnMaps);
            I18n.applyToViewTree(this, leftContentFrame);
            I18n.applyToViewTree(this, leftActionRow);
            return;
        }

        // Embedded Live GPS Map (Waze Dark Traffic / Google Maps Traffic) inside Card 1
        final boolean isWaze = MediaSlotConfig.LEFT_WAZE.equals(mode);
        if (tvLeftHeaderTitle != null) tvLeftHeaderTitle.setText(isWaze ? "WAZE • MAPA & TRÂNSITO" : "GOOGLE MAPS • AO VIVO");
        if (tvLeftHeaderBtn != null) tvLeftHeaderBtn.setText("Centralizar GPS");

        leftContentFrame.setOnClickListener(null);
        leftContentFrame.setBackground(makeRounded(Color.parseColor("#070A10"), palette.cardStroke, 12, 1));
        leftContentFrame.setPadding(dp(2), dp(2), dp(2), dp(2));

        double lat = (lastGpsLat != null) ? lastGpsLat : -16.6869;
        double lon = (lastGpsLon != null) ? lastGpsLon : -49.2648;
        String mapHtml = buildLiveMiniMapHtml(lat, lon, isWaze);

        navWebView = new WebView(this);
        navWebView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        navWebView.setBackgroundColor(Color.parseColor("#0D131F"));
        WebSettings ws = navWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setGeolocationEnabled(true);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 21) {
            ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }
        navWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, true, false);
            }
        });
        navWebView.setWebViewClient(new WebViewClient());
        navWebView.loadDataWithBaseURL("https://maps.google.com/", mapHtml, "text/html", "UTF-8", null);
        leftContentFrame.addView(navWebView);

        // Floating compact speed pill in top-left corner over the live map
        tvNavSpeedBadge = new TextView(this);
        tvNavSpeedBadge.setText(curSpeedKmh + " km/h");
        if (hideSpeedo) tvNavSpeedBadge.setVisibility(View.GONE);

        // Live Turn-by-Turn Navigation Banner (reads active Waze / Google Maps route notification!)
        navTurnBanner = new LinearLayout(this);
        navTurnBanner.setOrientation(LinearLayout.VERTICAL);
        navTurnBanner.setPadding(dp(10), dp(7), dp(10), dp(7));
        navTurnBanner.setBackground(makeRounded(Color.parseColor("#E60B2E26"), Color.parseColor("#2EE59D"), 12, 2));
        FrameLayout.LayoutParams ntLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        ntLp.setMargins(dp(8), dp(8), dp(8), 0);
        navTurnBanner.setLayoutParams(ntLp);
        navTurnBanner.setVisibility(View.GONE);
        navTurnBanner.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MediaMonitorService.NavState ns = MediaMonitorService.getActiveNavigation();
                String targetPkg = (ns != null && !TextUtils.isEmpty(ns.packageName))
                        ? ns.packageName : (isWaze ? "com.waze" : "com.google.android.apps.maps");
                appRegistry.launchPackage(targetPkg, "com.waze");
            }
        });
        tvNavTurnTitle = new TextView(this);
        tvNavTurnTitle.setTextColor(Color.WHITE);
        tvNavTurnTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvNavTurnTitle.setTypeface(null, Typeface.BOLD);
        tvNavTurnTitle.setSingleLine(true);
        tvNavTurnTitle.setEllipsize(TextUtils.TruncateAt.END);
        navTurnBanner.addView(tvNavTurnTitle);

        tvNavTurnSub = new TextView(this);
        tvNavTurnSub.setTextColor(Color.parseColor("#A7F3D0"));
        tvNavTurnSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvNavTurnSub.setSingleLine(true);
        tvNavTurnSub.setEllipsize(TextUtils.TruncateAt.END);
        navTurnBanner.addView(tvNavTurnSub);
        leftContentFrame.addView(navTurnBanner);
        updateNavTurnBanner();
        tvNavSpeedBadge.setTextColor(palette.accent);
        tvNavSpeedBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvNavSpeedBadge.setTypeface(null, Typeface.BOLD);
        tvNavSpeedBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        tvNavSpeedBadge.setBackground(makeRounded(Color.parseColor("#E00B1018"), palette.accent, 10, 1));
        FrameLayout.LayoutParams sbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        sbLp.leftMargin = dp(8);
        sbLp.topMargin = dp(8);
        tvNavSpeedBadge.setLayoutParams(sbLp);
        leftContentFrame.addView(tvNavSpeedBadge);

        Button btnCenterGps = makeCompactBtn("GPS", palette.btnBg, palette.textPrimary);
        btnCenterGps.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.7f));
        btnCenterGps.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { renderLeftCardSlot(); }
        });
        leftActionRow.addView(btnCenterGps);

        Button btnOpenNavApp = makeTileBtn(isWaze ? "Abrir Waze (App)" : "Abrir Maps (PiP / Rota)", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        LinearLayout.LayoutParams oaLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.8f);
        oaLp.leftMargin = dp(6);
        btnOpenNavApp.setLayoutParams(oaLp);
        btnOpenNavApp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String primary = isWaze ? "com.waze" : "com.google.android.apps.maps";
                String fallback = isWaze ? "com.google.android.apps.maps" : "com.waze";
                if (!appRegistry.launchPackage(primary, fallback)) {
                    Toast.makeText(MainActivity.this, (isWaze ? "Waze" : "Google Maps") + " não instalado", Toast.LENGTH_SHORT).show();
                }
            }
        });
        leftActionRow.addView(btnOpenNavApp);
    }

    private String buildLiveMiniMapHtml(double lat, double lon, boolean wazeStyle) {
        // Pure ES5 zero-dependency live tile map compatible with Android 10 WebView (Google Streets + Live Traffic / Waze Dark Night style)
        String filterCss = wazeStyle
                ? "filter: invert(92%) hue-rotate(185deg) saturate(135%) brightness(92%) contrast(105%);"
                : "filter: saturate(108%) contrast(103%);";
        String pinColor = wazeStyle ? "#00E5FF" : "#1A73E8";
        String badgeText = wazeStyle ? "WAZE • TRÂNSITO AO VIVO" : "GOOGLE MAPS • TRÂNSITO";
        return "<!DOCTYPE html><html><head><meta charset='utf-8'/>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'/>"
                + "<style>"
                + "html,body{margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:#0d131f;font-family:sans-serif;}"
                + "#map{position:absolute;top:0;left:0;right:0;bottom:0;overflow:hidden;touch-action:none;}"
                + "#tiles{position:absolute;top:0;left:0;right:0;bottom:0;" + filterCss + "}"
                + ".tile{position:absolute;width:256px;height:256px;border:0;user-select:none;-webkit-user-drag:none;}"
                + "#pin{position:absolute;left:50%;top:50%;width:20px;height:20px;margin:-10px 0 0 -10px;border-radius:50%;"
                + "background:" + pinColor + ";border:3px solid #fff;box-shadow:0 0 14px " + pinColor + ",0 2px 6px rgba(0,0,0,0.7);z-index:10;}"
                + "#pinPulse{position:absolute;left:50%;top:50%;width:42px;height:42px;margin:-21px 0 0 -21px;border-radius:50%;"
                + "background:" + pinColor + ";opacity:0.28;z-index:9;}"
                + "#zoomBox{position:absolute;right:8px;top:8px;z-index:20;}"
                + ".zbtn{width:30px;height:30px;margin-bottom:5px;border-radius:8px;border:1px solid #2a394e;background:rgba(11,16,24,0.88);color:#fff;font-size:18px;font-weight:bold;line-height:28px;text-align:center;}"
                + "#tag{position:absolute;left:8px;bottom:8px;z-index:20;background:rgba(11,16,24,0.84);color:#e2ecff;font-size:10px;font-weight:bold;padding:4px 8px;border-radius:8px;border:1px solid #26354a;}"
                + "</style></head><body>"
                + "<div id='map'><div id='tiles'></div><div id='pinPulse'></div><div id='pin'></div></div>"
                + "<div id='zoomBox'><div class='zbtn' onclick='chgZ(1)'>+</div><div class='zbtn' onclick='chgZ(-1)'>-</div></div>"
                + "<div id='tag'>" + badgeText + "</div>"
                + "<script>"
                + "var lat=" + String.format(Locale.US, "%.6f", lat) + ",lon=" + String.format(Locale.US, "%.6f", lon) + ",zoom=15;"
                + "var drag=false,sx=0,sy=0,ox=0,oy=0;"
                + "function lon2x(lo,z){return (lo+180)/360*Math.pow(2,z);}"
                + "function lat2y(la,z){var r=la*Math.PI/180;return (1-Math.log(Math.tan(r)+1/Math.cos(r))/Math.PI)/2*Math.pow(2,z);}"
                + "function render(){"
                + "var el=document.getElementById('tiles');el.innerHTML='';"
                + "var w=window.innerWidth||340,h=window.innerHeight||320;"
                + "var cx=lon2x(lon,zoom)*256-ox,cy=lat2y(lat,zoom)*256-oy;"
                + "var tx0=Math.floor((cx-w/2)/256),tx1=Math.floor((cx+w/2)/256);"
                + "var ty0=Math.floor((cy-h/2)/256),ty1=Math.floor((cy+h/2)/256);"
                + "var maxT=Math.pow(2,zoom);"
                + "for(var tx=tx0;tx<=tx1;tx++){for(var ty=ty0;ty<=ty1;ty++){"
                + "if(ty<0||ty>=maxT)continue;"
                + "var wx=((tx%maxT)+maxT)%maxT;"
                + "var img=document.createElement('img');img.className='tile';"
                + "img.style.left=Math.round(tx*256-cx+w/2)+'px';img.style.top=Math.round(ty*256-cy+h/2)+'px';"
                + "img.src='https://mt'+((wx+ty)&3)+'.google.com/vt/lyrs=m,traffic&x='+wx+'&y='+ty+'&z='+zoom+'&hl=pt-BR';"
                + "el.appendChild(img);}}"
                + "}"
                + "function chgZ(d){zoom=Math.max(10,Math.min(18,zoom+d));ox=0;oy=0;render();}"
                + "window.setGpsPos=function(la,lo){lat=la;lon=lo;ox=0;oy=0;render();};"
                + "var m=document.getElementById('map');"
                + "m.addEventListener('touchstart',function(e){if(e.touches.length===1){drag=true;sx=e.touches[0].clientX;sy=e.touches[0].clientY;}});"
                + "m.addEventListener('touchmove',function(e){if(drag&&e.touches.length===1){ox+=e.touches[0].clientX-sx;oy+=e.touches[0].clientY-sy;sx=e.touches[0].clientX;sy=e.touches[0].clientY;render();}});"
                + "m.addEventListener('touchend',function(){drag=false;});"
                + "window.addEventListener('resize',render);"
                + "render();"
                + "</script></body></html>";
    }

    private void prepareAudioRouteForPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        String low = pkg.toLowerCase(Locale.US);
        // Radio apps keep FM/AM hardware source (4)
        if ("com.lelong.k4811.radio".equals(low) || "com.nwd.radio".equals(low) || "com.navimods.radio".equals(low)) {
            rpPlaying = false;
            sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PAUSE");
            MediaMonitorService.pauseAllOtherSessions(this, "");
            switchNwdAudioSource((byte) 4);
            return;
        }
        // Any Android audio/video/streaming app MUST release FM Radio and switch MCU to ARM (0) + unmute
        boolean isAndroidMedia = low.contains("spotify")
                || low.contains("youtube")
                || low.contains("ytmusic")
                || low.contains("netflix")
                || low.contains("amazon.avod")
                || low.contains("disney")
                || low.contains("globoplay")
                || low.contains("hbo")
                || low.contains("deezer")
                || low.contains("tidal")
                || low.contains("soundcloud")
                || low.contains("amazon.mp3")
                || low.contains("regiscar.player")
                || low.contains("android.music")
                || low.contains("bt.music")
                || low.contains("vlc")
                || low.contains("mxtech")
                || low.contains("zlink")
                || low.contains("autokit")
                || low.contains("tlink")
                || low.contains("player")
                || low.contains("music")
                || low.contains("video")
                || low.contains("radio"); // web radios (TuneIn, RadiosNet, etc.)
        if (isAndroidMedia) {
            if (!low.contains("regiscar.player")) {
                rpPlaying = false;
                sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PAUSE");
            }
            MediaMonitorService.pauseAllOtherSessions(this, pkg);
            if (mediaSlots != null) {
                if (low.contains("spotify")) {
                    mediaSlots.setAudioMode(MediaSlotConfig.AUDIO_SPOTIFY);
                } else if (low.contains("youtube.music") || low.contains("ytmusic")) {
                    mediaSlots.setAudioMode(MediaSlotConfig.AUDIO_YTMUSIC);
                } else if (low.contains("regiscar.player")) {
                    mediaSlots.setAudioMode(MediaSlotConfig.AUDIO_MP3);
                }
            }
            switchNwdAudioSource((byte) 0);
        }
    }

    private void switchNwdAudioSource(final byte sourceId) {
        try {
            if (fytBridge != null && fytBridge.isConnected()) {
                fytBridge.requestAudioSource(sourceId == (byte) 4
                        ? FytHardwareBridge.APP_ID_RADIO
                        : FytHardwareBridge.APP_ID_ANDROID);
            }
            if (sourceId == (byte) 0) {
                // 1. Release NWD FM/AM Radio background service FIRST so MCU frees the amplifier mux
                if (radioFeature != null) {
                    try { radioFeature.setRadioBackServiceOn(false); } catch (Exception ignored) {}
                }
                // 2. Switch hardware audio mux to ARM / Android (Spotify, YouTube Music, YouTube, Netflix, MP3)
                Intent src = new Intent("com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE");
                src.putExtra("extra_source_id", (byte) 0);
                sendBroadcast(src);
                // 3. Unmute MCU and Android STREAM_MUSIC
                nwdIsMuted = false;
                Intent unmute = new Intent("com.nwd.action.ACTION_SET_MUTE");
                unmute.putExtra("extra_mute", false);
                sendBroadcast(unmute);
                try {
                    if (audioManager != null && Build.VERSION.SDK_INT >= 23) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
                    }
                } catch (Exception ignored) {}
                // 4. Re-confirm ARM source + unmute after 350ms (NWD MCU sometimes briefly mutes when FM chip closes)
                uiHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (radioFeature != null) {
                                try { radioFeature.setRadioBackServiceOn(false); } catch (Exception ignored) {}
                            }
                            Intent src2 = new Intent("com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE");
                            src2.putExtra("extra_source_id", (byte) 0);
                            sendBroadcast(src2);
                            Intent unmute2 = new Intent("com.nwd.action.ACTION_SET_MUTE");
                            unmute2.putExtra("extra_mute", false);
                            sendBroadcast(unmute2);
                        } catch (Exception ignored) {}
                    }
                }, 350L);
            } else {
                // 4 = FM/AM Radio hardware source
                Intent src = new Intent("com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE");
                src.putExtra("extra_source_id", sourceId);
                sendBroadcast(src);
                if (sourceId == (byte) 4) {
                    nwdIsMuted = false;
                    Intent unmute = new Intent("com.nwd.action.ACTION_SET_MUTE");
                    unmute.putExtra("extra_mute", false);
                    sendBroadcast(unmute);
                    if (radioFeature != null) {
                        radioFeature.setRadioBackServiceOn(true);
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private void openRadioApp() {
        // Stop any embedded mini-video so K4811 FM Radio audio never conflicts with WebView audio
        if (miniWebActive || miniWebView != null || miniVideoView != null) {
            miniWebActive = false;
            releaseMiniVideoViews();
            renderMiniVideoSlot();
        }
        switchNwdAudioSource((byte) 4);
        if (!appRegistry.launchPackage(
                "com.lelong.k4811.radio", "com.syu.radio", "com.syu.carradio",
                "com.nwd.radio", "com.navimods.radio", "com.ts.MainUI",
                "com.xyauto.radio", "com.microntek.radio")) {
            Toast.makeText(this, "Nenhum app de rádio encontrado", Toast.LENGTH_SHORT).show();
        }
    }

    // ---- CENTER CARD AUDIO HUB METHODS ----
    private void rebuildAudioTabs() {
        if (audioTabsRow == null || mediaSlots == null) return;
        audioTabsRow.removeAllViews();
        String curMode = mediaSlots.getAudioMode();
        final String[][] tabs = new String[][]{
                {MediaSlotConfig.AUDIO_RADIO, "radio", "Rádio"},
                {MediaSlotConfig.AUDIO_SPOTIFY, "spotify", "Spotify"},
                {MediaSlotConfig.AUDIO_YTMUSIC, "ytmusic", "YT Music"},
                {MediaSlotConfig.AUDIO_MP3, "mp3", "MP3"}
        };
        for (int i = 0; i < tabs.length; i++) {
            final String modeId = tabs[i][0];
            String iconKey = tabs[i][1];
            String label = tabs[i][2];
            boolean active = modeId.equals(curMode);
            LinearLayout tab = makeBrandTabButton(iconKey, label, active);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(5);
            tab.setLayoutParams(lp);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    manualAudioSwitchUntilMs = SystemClock.elapsedRealtime() + 8000L;
                    mediaSlots.setAudioMode(modeId);
                    if (MediaSlotConfig.AUDIO_RADIO.equals(modeId)) {
                        if (miniWebActive || miniWebView != null) {
                            miniWebActive = false;
                            releaseMiniVideoViews();
                            renderMiniVideoSlot();
                        }
                        rpPlaying = false;
                        sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PAUSE");
                        MediaMonitorService.pauseAllOtherSessions(MainActivity.this, "");
                        switchNwdAudioSource((byte) 4);
                    } else {
                        if (!MediaSlotConfig.AUDIO_MP3.equals(modeId)) {
                            rpPlaying = false;
                            sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PAUSE");
                        }
                        String keepPkg = MediaSlotConfig.AUDIO_SPOTIFY.equals(modeId) ? "com.spotify.music"
                                : (MediaSlotConfig.AUDIO_YTMUSIC.equals(modeId) ? "com.google.android.apps.youtube.music"
                                : "com.regiscar.player");
                        MediaMonitorService.pauseAllOtherSessions(MainActivity.this, keepPkg);
                        switchNwdAudioSource((byte) 0);
                    }
                    rebuildAudioTabs();
                    updateCenterAudioWidget();
                }
            });
            audioTabsRow.addView(tab);
        }
    }

    private void openCurrentAudioApp() {
        String mode = mediaSlots.getAudioMode();
        if (MediaSlotConfig.AUDIO_RADIO.equals(mode)) {
            openRadioApp();
        } else if (MediaSlotConfig.AUDIO_SPOTIFY.equals(mode)) {
            switchNwdAudioSource((byte) 0);
            if (!appRegistry.launchPackage("com.spotify.music")) {
                Toast.makeText(this, "Spotify não instalado", Toast.LENGTH_SHORT).show();
            }
        } else if (MediaSlotConfig.AUDIO_YTMUSIC.equals(mode)) {
            switchNwdAudioSource((byte) 0);
            if (!appRegistry.launchPackage("com.google.android.apps.youtube.music", "com.google.android.youtube")) {
                Toast.makeText(this, "YouTube Music não instalado", Toast.LENGTH_SHORT).show();
            }
        } else if (MediaSlotConfig.AUDIO_MP3.equals(mode)) {
            switchNwdAudioSource((byte) 0);
            if (!appRegistry.launchPackage("com.regiscar.player", "com.nwd.android.music.ui", "com.nwd.bt.music", "com.android.music")) {
                openCustomAudioAppPicker();
            }
        } else {
            switchNwdAudioSource((byte) 0);
            String customPkg = mediaSlots.getCustomAudioPackage();
            if (!appRegistry.launchPackage(customPkg)) {
                openCustomAudioAppPicker();
            }
        }
    }

    private boolean sendRegisCarPlayerCommand(String action) {
        if (!appRegistry.isInstalled("com.regiscar.player")) return false;
        try {
            Intent i = new Intent(action);
            i.setComponent(new ComponentName("com.regiscar.player", "com.regiscar.player.PlaybackService"));
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void requestRegisCarPlayerState() {
        loadRegisCarPlayerStateFromDisk();
        if (appRegistry.isInstalled("com.regiscar.player")) {
            try {
                Intent i = new Intent("com.regiscar.player.ACTION_REQUEST_STATE");
                i.setComponent(new ComponentName("com.regiscar.player", "com.regiscar.player.PlaybackService"));
                startService(i);
            } catch (Exception ignored) {}
        }
    }

    private void loadRegisCarPlayerStateFromDisk() {
        try {
            File f = new File(Environment.getExternalStorageDirectory(), "RegisCar/player_state.json");
            if (!f.exists() || f.length() < 4) return;
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            JSONObject obj = new JSONObject(sb.toString());
            rpTitle = obj.optString("title", "");
            rpArtist = obj.optString("artist", "");
            rpFolder = obj.optString("folder", "");
            rpPlaying = obj.optBoolean("playing", false);
            rpHasArt = obj.optBoolean("has_art", false);
            rpArtPath = obj.optString("art_path", "");
        } catch (Exception ignored) {}
    }

    private Bitmap getRegisCarPlayerArtwork() {
        if (!rpHasArt || TextUtils.isEmpty(rpArtPath)) return null;
        try {
            File f = new File(rpArtPath);
            if (!f.exists() || f.length() < 256) return null;
            long lm = f.lastModified();
            if (rpCachedArt != null && lm == rpArtLastMod) return rpCachedArt;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bmp != null) {
                rpCachedArt = bmp;
                rpArtLastMod = lm;
            }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private void handleAudioPrev() {
        String mode = mediaSlots.getAudioMode();
        if (MediaSlotConfig.AUDIO_RADIO.equals(mode)) {
            stepRegisteredRadioStation(false);
        } else if (MediaSlotConfig.AUDIO_MP3.equals(mode)
                && sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PREV")) {
            switchNwdAudioSource((byte) 0);
            uiHandler.postDelayed(new Runnable() { @Override public void run() { updateCenterAudioWidget(); } }, 250);
        } else {
            switchNwdAudioSource((byte) 0);
            MediaMonitorService.sendMediaCommand(this, mediaSlots.getPreferredAudioPackage(), KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            uiHandler.postDelayed(new Runnable() { @Override public void run() { updateCenterAudioWidget(); } }, 350);
        }
    }

    private void handleAudioPlayPause() {
        String mode = mediaSlots.getAudioMode();
        if (MediaSlotConfig.AUDIO_RADIO.equals(mode)) {
            // In Radio mode, Play/Pause on steering wheel toggles Radio Mute without cutting FM audio source!
            toggleMute();
            return;
        }
        switchNwdAudioSource((byte) 0);
        if (MediaSlotConfig.AUDIO_MP3.equals(mode)
                && sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PLAY_PAUSE")) {
            uiHandler.postDelayed(new Runnable() { @Override public void run() { updateCenterAudioWidget(); } }, 250);
        } else {
            MediaMonitorService.sendMediaCommand(this, mediaSlots.getPreferredAudioPackage(), KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            uiHandler.postDelayed(new Runnable() { @Override public void run() { updateCenterAudioWidget(); } }, 350);
        }
    }

    private void handleAudioNext() {
        String mode = mediaSlots.getAudioMode();
        if (MediaSlotConfig.AUDIO_RADIO.equals(mode)) {
            stepRegisteredRadioStation(true);
        } else if (MediaSlotConfig.AUDIO_MP3.equals(mode)
                && sendRegisCarPlayerCommand("com.regiscar.player.ACTION_NEXT")) {
            switchNwdAudioSource((byte) 0);
            uiHandler.postDelayed(new Runnable() { @Override public void run() { updateCenterAudioWidget(); } }, 250);
        } else {
            switchNwdAudioSource((byte) 0);
            MediaMonitorService.sendMediaCommand(this, mediaSlots.getPreferredAudioPackage(), KeyEvent.KEYCODE_MEDIA_NEXT);
            uiHandler.postDelayed(new Runnable() { @Override public void run() { updateCenterAudioWidget(); } }, 350);
        }
    }

    private List<Double> loadRegisteredRadioStationsSorted(boolean isAm) {
        TreeSet<Double> sorted = new TreeSet<>();

        // 1. Read stations saved by K4811 Rádio in /sdcard/K4811/radio/radio.config.json
        try {
            File f = new File(Environment.getExternalStorageDirectory(), "K4811/radio/radio.config.json");
            if (f.exists() && f.length() > 10) {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject root = new JSONObject(sb.toString());
                JSONObject bands = root.optJSONObject("bands");
                if (bands != null) {
                    String[] bandKeys = isAm ? new String[]{"AM1", "AM2"} : new String[]{"FM1", "FM2", "FM3"};
                    for (String bk : bandKeys) {
                        JSONObject b = bands.optJSONObject(bk);
                        if (b == null) continue;
                        for (int i = 1; i <= 60; i++) {
                            String mk = "M" + i;
                            if (b.has(mk)) {
                                double v = b.optDouble(mk, -1);
                                if (v > 0) {
                                    double rounded = isAm ? Math.round(v) : (Math.round(v * 10.0) / 10.0);
                                    sorted.add(rounded);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // 2. Fallback: read logos saved in /sdcard/K4811/radio/FM_*.png or AM_*.png
        if (sorted.isEmpty()) {
            try {
                File dir = new File(Environment.getExternalStorageDirectory(), "K4811/radio");
                File[] files = dir.listFiles();
                String prefix = isAm ? "AM_" : "FM_";
                if (files != null) {
                    for (File fl : files) {
                        String name = fl.getName();
                        if (name.startsWith(prefix) && name.endsWith(".png")) {
                            String num = name.substring(prefix.length(), name.length() - 4);
                            try {
                                double v = Double.parseDouble(num);
                                if (v > 0) {
                                    sorted.add(isAm ? Math.round(v) : (Math.round(v * 10.0) / 10.0));
                                }
                            } catch (Exception ignored2) {}
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 3. Fallback: hardware prefab stations from NWD RadioService
        if (sorted.isEmpty() && radioFeature != null) {
            try {
                Frequency[] prefabs = radioFeature.getPrefabFrequency();
                if (prefabs != null) {
                    for (Frequency fr : prefabs) {
                        if (fr == null || fr.getFrequency() <= 0) continue;
                        boolean fAm = fr.getBandType() >= 3;
                        if (fAm != isAm) continue;
                        double v = isAm ? fr.getFrequency() : (fr.getFrequency() / (fr.getFrequency() > 20000 ? 1000.0 : 100.0));
                        sorted.add(isAm ? Math.round(v) : (Math.round(v * 10.0) / 10.0));
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 4. Sensible defaults (useful in emulator or before first scan)
        if (sorted.isEmpty()) {
            if (isAm) {
                int[] amDef = new int[]{530, 620, 700, 820, 960, 1100, 1220, 1340, 1500, 1600, 1710};
                for (int v : amDef) sorted.add((double) v);
            } else {
                double[] fmDef = new double[]{88.5, 91.9, 92.7, 94.9, 95.9, 97.1, 98.3, 99.1, 99.5, 102.1, 103.7, 106.7};
                for (double v : fmDef) sorted.add(v);
            }
        }

        return new ArrayList<>(sorted);
    }

    private void stepRegisteredRadioStation(boolean next) {
        switchNwdAudioSource((byte) 4);
        if (fytBridge != null && fytBridge.isConnected()) {
            if (next) fytBridge.radioNextStation();
            else fytBridge.radioPrevStation();
            return;
        }
        boolean isAm = curRadioBand >= 3;
        List<Double> stations = loadRegisteredRadioStationsSorted(isAm);
        if (stations.isEmpty()) {
            if (radioFeature != null) { try { radioFeature.seek(next); } catch (Exception ignored) {} }
            return;
        }

        int scale = isAm ? 1 : (curRadioFreqRaw > 20000 ? 1000 : 100);
        double curVal = isAm ? curRadioFreqRaw : (Math.round((curRadioFreqRaw / (double) scale) * 10.0) / 10.0);

        int targetIdx;
        if (next) {
            // First station strictly greater than current frequency; wrap to 0 if at/above max
            targetIdx = 0;
            for (int i = 0; i < stations.size(); i++) {
                if (stations.get(i) > curVal + 0.01) {
                    targetIdx = i;
                    break;
                }
            }
        } else {
            // Last station strictly less than current frequency; wrap to last if at/below min
            targetIdx = stations.size() - 1;
            for (int i = stations.size() - 1; i >= 0; i--) {
                if (stations.get(i) < curVal - 0.01) {
                    targetIdx = i;
                    break;
                }
            }
        }

        double targetFreq = stations.get(targetIdx);
        int targetRaw = isAm ? (int) Math.round(targetFreq) : (int) Math.round(targetFreq * scale);
        curRadioFreqRaw = targetRaw;
        curRadioPs = "Estação " + (targetIdx + 1) + "/" + stations.size() + (isAm ? " • AM" : " • FM");

        if (radioFeature != null) {
            try {
                // CRITICAL K4811 RULE: param3 MUST be 0 to tune exact frequency (non-zero loads MCU EEPROM slot)
                radioFeature.setCurrentFrequency(targetRaw, curRadioBand, 0);
            } catch (Exception ignored) {}
        }
        updateCenterAudioWidget();
    }

    // ---- 6 HOME RADIO FAVORITES (3 LEFT + 3 RIGHT THUMBNAILS) ----
    private Bitmap loadRadioLogoCached(String key) {
        if (TextUtils.isEmpty(key)) return null;
        if (radioLogoCache.containsKey(key)) {
            return radioLogoCache.get(key);
        }
        if (radioLogoCache.size() >= 16) {
            radioLogoCache.clear();
        }
        try {
            File logoFile = new File(Environment.getExternalStorageDirectory(), "K4811/radio/" + key + ".png");
            if (logoFile.exists() && logoFile.length() > 100) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(logoFile.getAbsolutePath(), o);
                int sample = 1;
                while (o.outWidth / sample > 240 || o.outHeight / sample > 240) sample *= 2;
                o.inJustDecodeBounds = false;
                o.inSampleSize = sample;
                Bitmap bmp = BitmapFactory.decodeFile(logoFile.getAbsolutePath(), o);
                radioLogoCache.put(key, bmp);
                return bmp;
            }
        } catch (Throwable ignored) {
        }
        radioLogoCache.put(key, null);
        return null;
    }

    private List<HomeRadioFav> loadHomeRadioFavoritesFromDisk() {
        List<HomeRadioFav> result = new ArrayList<>();
        try {
            File f = new File(Environment.getExternalStorageDirectory(), "K4811/radio/home_favorites.json");
            if (f.exists() && f.length() > 5) {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject root = new JSONObject(sb.toString());
                JSONArray arr = root.optJSONArray("favorites");
                if (arr != null) {
                    Set<String> seen = new LinkedHashSet<>();
                    for (int i = 0; i < arr.length() && result.size() < 6; i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        boolean am = "AM".equalsIgnoreCase(o.optString("band", "FM"));
                        String freq = o.optString("freq", "").trim();
                        String name = o.optString("name", "").trim();
                        if (freq.isEmpty()) continue;
                        HomeRadioFav fav = new HomeRadioFav(am, freq, name);
                        if (seen.add(fav.key())) result.add(fav);
                    }
                }
                return result;
            }
        } catch (Exception ignored) {
        }

        // Smart fallback before user chooses custom 6 favorites in RegisCar Rádio:
        // pull first 6 registered FM stations so quick-access slots work out-of-the-box!
        List<Double> fmList = loadRegisteredRadioStationsSorted(false);
        for (int i = 0; i < Math.min(6, fmList.size()); i++) {
            String fDisp = String.format(Locale.US, "%.1f", fmList.get(i));
            result.add(new HomeRadioFav(false, fDisp, ""));
        }
        return result;
    }

    private void syncHomeRadioFavoritesIfNeeded(boolean curAm, String curFreqDisp) {
        if (radioFavLeftCol == null || radioFavRightCol == null) return;
        File f = new File(Environment.getExternalStorageDirectory(), "K4811/radio/home_favorites.json");
        long lm = f.exists() ? f.lastModified() : -1L;
        String activeKey = (curAm ? "AM_" : "FM_") + curFreqDisp;
        boolean needReload = (lm != homeRadioFavsLastMod);
        boolean needHighlight = !activeKey.equals(lastRadioFavHighlightKey);
        if (!needReload && !needHighlight && radioFavLeftCol.getChildCount() == 3) {
            return;
        }
        if (needReload) {
            homeRadioFavsLastMod = lm;
            radioLogoCache.clear();
            homeRadioFavs = loadHomeRadioFavoritesFromDisk();
        }
        lastRadioFavHighlightKey = activeKey;
        rebuildRadioFavThumbnails(activeKey);
    }

    private void rebuildRadioFavThumbnails(String activeKey) {
        if (radioFavLeftCol == null || radioFavRightCol == null) return;
        radioFavLeftCol.removeAllViews();
        radioFavRightCol.removeAllViews();

        boolean isPort = ScreenOrientationHelper.isPortrait(this);
        for (int slot = 0; slot < 6; slot++) {
            HomeRadioFav fav = (slot < homeRadioFavs.size()) ? homeRadioFavs.get(slot) : null;
            View thumb = buildRadioFavThumbView(fav, slot, activeKey);
            LinearLayout.LayoutParams lp = isPort
                    ? new LinearLayout.LayoutParams(0, dp(72), 1f)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (isPort) { if (slot % 3 > 0) lp.leftMargin = dp(5); }
            else { if (slot % 3 > 0) lp.topMargin = dp(4); }
            thumb.setLayoutParams(lp);
            if (slot < 3) {
                radioFavLeftCol.addView(thumb);
            } else {
                radioFavRightCol.addView(thumb);
            }
        }
    }

    private View buildRadioFavThumbView(final HomeRadioFav fav, final int slotIdx, String activeKey) {
        FrameLayout tile = new FrameLayout(this);
        if (fav == null) {
            tile.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 10, 1));
            TextView tvAdd = new TextView(this);
            tvAdd.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            tvAdd.setGravity(Gravity.CENTER);
            tvAdd.setText("+\nRádio " + (slotIdx + 1));
            tvAdd.setTextColor(palette.textSecondary);
            tvAdd.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
            tvAdd.setTypeface(null, Typeface.BOLD);
            tile.addView(tvAdd);
            tile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openRadioHomeFavoritesPicker(); }
            });
            return tile;
        }

        boolean active = fav.key().equals(activeKey);
        int bgCol = active
                ? (palette.isLight ? Color.parseColor("#DBEAFE") : Color.parseColor("#132A3E"))
                : palette.cardBg;
        int strokeCol = active ? palette.accent : palette.cardStroke;
        tile.setBackground(makeRounded(bgCol, strokeCol, 10, active ? 2 : 1));
        tile.setPadding(dp(3), dp(3), dp(3), dp(3));

        Bitmap bmp = loadRadioLogoCached(fav.key());
        if (bmp != null) {
            ImageView iv = new ImageView(this);
            FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            ivLp.bottomMargin = dp(10);
            iv.setLayoutParams(ivLp);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(bmp);
            tile.addView(iv);

            TextView badge = new TextView(this);
            badge.setText(fav.freq);
            badge.setTextColor(active ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : Color.WHITE);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setGravity(Gravity.CENTER);
            badge.setSingleLine(true);
            badge.setPadding(dp(4), 0, dp(4), 0);
            badge.setBackground(makeRounded(
                    active ? palette.accent : Color.parseColor("#CC0A0E14"),
                    active ? palette.accent : Color.TRANSPARENT, 6, 0));
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            badge.setLayoutParams(bLp);
            tile.addView(badge);
        } else {
            LinearLayout fallback = new LinearLayout(this);
            fallback.setOrientation(LinearLayout.VERTICAL);
            fallback.setGravity(Gravity.CENTER);
            fallback.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView tf = new TextView(this);
            tf.setText(fav.freq);
            tf.setTextColor(active ? palette.accent : palette.textPrimary);
            tf.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tf.setTypeface(null, Typeface.BOLD);
            tf.setGravity(Gravity.CENTER);
            tf.setSingleLine(true);

            TextView ts = new TextView(this);
            String sub = !TextUtils.isEmpty(fav.name) ? fav.name : (fav.isAm ? "AM" : "FM");
            ts.setText(sub);
            ts.setTextColor(palette.textSecondary);
            ts.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8);
            ts.setGravity(Gravity.CENTER);
            ts.setSingleLine(true);
            ts.setEllipsize(TextUtils.TruncateAt.END);

            fallback.addView(tf);
            fallback.addView(ts);
            tile.addView(fallback);
        }

        tile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tuneToHomeRadioFavorite(fav); }
        });
        tile.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                openRadioHomeFavoritesPicker();
                return true;
            }
        });
        return tile;
    }

    private void tuneToHomeRadioFavorite(HomeRadioFav fav) {
        if (fav == null || TextUtils.isEmpty(fav.freq)) return;
        // Stop any embedded mini-video so FM/AM audio plays cleanly
        if (miniWebActive || miniWebView != null || miniVideoView != null) {
            miniWebActive = false;
            releaseMiniVideoViews();
            renderMiniVideoSlot();
        }
        switchNwdAudioSource((byte) 4);

        byte targetBand = fav.isAm ? (byte) 3 : (byte) 0;
        int scale = fav.isAm ? 1 : (curRadioFreqRaw > 20000 ? 1000 : 100);
        int targetRaw;
        try {
            double val = Double.parseDouble(fav.freq.replace(',', '.'));
            targetRaw = fav.isAm ? (int) Math.round(val) : (int) Math.round(val * scale);
        } catch (Exception e) {
            return;
        }

        curRadioBand = targetBand;
        curRadioFreqRaw = targetRaw;
        curRadioPs = !TextUtils.isEmpty(fav.name) ? fav.name : (fav.isAm ? "Rádio AM" : "Rádio FM");

        if (radioFeature != null) {
            try {
                // CRITICAL K4811 RULE: param3 MUST be 0 to tune exact frequency!
                radioFeature.setCurrentFrequency(targetRaw, targetBand, 0);
            } catch (Exception ignored) {}
        }
        updateCenterAudioWidget();
    }

    private void openRadioHomeFavoritesPicker() {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName("com.lelong.k4811.radio", "com.lelong.k4811.radio.MainActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra("extra_open_home_favs", true);
            startActivity(i);
        } catch (Exception e) {
            openRadioApp();
        }
    }

    private void openAudioSourceDialog() {
        String[] opts = new String[]{
                "RegisCar Rádio FM/AM (Nativo)",
                "Spotify",
                "YouTube Music",
                "Player MP3 / Música da Central",
                "Escolher outro app de áudio instalado...",
                "Ativar leitura de capa e título ao vivo (Notificações)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Fonte de Áudio do Painel Central")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            mediaSlots.setAudioMode(MediaSlotConfig.AUDIO_RADIO);
                            rebuildAudioTabs();
                            updateCenterAudioWidget();
                        } else if (which == 1) {
                            mediaSlots.setAudioMode(MediaSlotConfig.AUDIO_SPOTIFY);
                            rebuildAudioTabs();
                            updateCenterAudioWidget();
                        } else if (which == 2) {
                            mediaSlots.setAudioMode(MediaSlotConfig.AUDIO_YTMUSIC);
                            rebuildAudioTabs();
                            updateCenterAudioWidget();
                        } else if (which == 3) {
                            mediaSlots.setAudioMode(MediaSlotConfig.AUDIO_MP3);
                            rebuildAudioTabs();
                            updateCenterAudioWidget();
                        } else if (which == 4) {
                            openCustomAudioAppPicker();
                        } else if (which == 5) {
                            MediaMonitorService.openNotificationAccessSettings(MainActivity.this);
                        }
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void openCustomAudioAppPicker() {
        final List<AppRegistry.AppItem> apps = appRegistry.loadAllLaunchableApps();
        String[] labels = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) labels[i] = apps.get(i).label;
        new AlertDialog.Builder(this)
                .setTitle("Escolher App de Áudio / MP3")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        mediaSlots.setCustomAudioPackage(apps.get(which).packageName);
                        mediaSlots.setAudioMode(MediaSlotConfig.AUDIO_CUSTOM);
                        rebuildAudioTabs();
                        updateCenterAudioWidget();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // ---- RIGHT CARD MINI-VIDEO PLAYER METHODS ----
    private void releaseMiniVideoViews() {
        if (miniWebView != null) {
            try {
                miniWebView.stopLoading();
                miniWebView.loadUrl("about:blank");
                miniWebView.destroy();
            } catch (Exception ignored) {}
            miniWebView = null;
        }
        if (miniVideoView != null) {
            try { miniVideoView.stopPlayback(); } catch (Exception ignored) {}
            miniVideoView = null;
        }
    }

    private void renderMiniVideoSlot() {
        if (miniVideoContainer == null || videoActionBar == null || mediaSlots == null) return;
        releaseMiniVideoViews();
        miniVideoContainer.removeAllViews();
        videoActionBar.removeAllViews();
        ivVideoThumb = null;
        tvVideoStatus = null;
        tvVideoTitleOverlay = null;

        String mode = mediaSlots.getVideoMode();
        String title = mediaSlots.getVideoTitle();
        if (tvVideoHeaderTitle != null) {
            tvVideoHeaderTitle.setText("VÍDEO • " + title.toUpperCase(new Locale("pt", "BR")));
        }

        if (MediaSlotConfig.VIDEO_YOUTUBE_MINI.equals(mode) || MediaSlotConfig.VIDEO_WEB_CHANNEL.equals(mode)) {
            if (!miniWebActive) {
                // Lazy-load poster: do NOT instantiate WebView on startup so K4811 FM Radio audio is NEVER interrupted!
                LinearLayout poster = new LinearLayout(this);
                poster.setOrientation(LinearLayout.VERTICAL);
                poster.setGravity(Gravity.CENTER);
                poster.setPadding(dp(12), dp(8), dp(12), dp(8));
                poster.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                TextView ytBadge = new TextView(this);
                ytBadge.setText("▶");
                ytBadge.setTextColor(Color.WHITE);
                ytBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
                ytBadge.setGravity(Gravity.CENTER);
                ytBadge.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(50)));
                ytBadge.setBackground(makeRounded(Color.parseColor("#FF0000"), Color.parseColor("#FF5252"), 14, 1));
                poster.addView(ytBadge);

                TextView ytTitle = new TextView(this);
                ytTitle.setText(title);
                ytTitle.setTextColor(palette.textPrimary);
                ytTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                ytTitle.setTypeface(null, Typeface.BOLD);
                ytTitle.setGravity(Gravity.CENTER);
                ytTitle.setPadding(0, dp(8), 0, 0);
                poster.addView(ytTitle);

                TextView ytSub = new TextView(this);
                ytSub.setText("Toque para carregar o vídeo aqui dentro\n(mantém o rádio livre enquanto inativo)");
                ytSub.setTextColor(palette.textSecondary);
                ytSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                ytSub.setGravity(Gravity.CENTER);
                ytSub.setPadding(dp(4), dp(4), dp(4), 0);
                poster.addView(ytSub);

                poster.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        switchNwdAudioSource((byte) 0);
                        miniWebActive = true;
                        renderMiniVideoSlot();
                    }
                });
                miniVideoContainer.addView(poster);

                Button bSearchIdle = makeCompactBtn("Buscar Vídeo", palette.btnBg, palette.textPrimary);
                bSearchIdle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                bSearchIdle.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        switchNwdAudioSource((byte) 0);
                        miniWebActive = true;
                        renderMiniVideoSlot();
                        openYoutubeQuickSearchDialog();
                    }
                });

                Button bLoadNow = makeCompactBtn("▶ Abrir Aqui", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
                LinearLayout.LayoutParams lnLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f);
                lnLp.leftMargin = dp(6);
                bLoadNow.setLayoutParams(lnLp);
                bLoadNow.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        switchNwdAudioSource((byte) 0);
                        miniWebActive = true;
                        renderMiniVideoSlot();
                    }
                });

                videoActionBar.addView(bSearchIdle);
                videoActionBar.addView(bLoadNow);
                return;
            }

            miniWebView = new WebView(this);
            miniWebView.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            miniWebView.setBackgroundColor(Color.parseColor("#070A10"));
            WebSettings ws = miniWebView.getSettings();
            ws.setJavaScriptEnabled(true);
            ws.setDomStorageEnabled(true);
            ws.setDatabaseEnabled(true);
            ws.setMediaPlaybackRequiresUserGesture(true);
            ws.setLoadWithOverviewMode(true);
            ws.setUseWideViewPort(true);
            ws.setBuiltInZoomControls(false);
            try {
                String ua = ws.getUserAgentString();
                if (ua != null) ws.setUserAgentString(ua.replace("; wv)", ")"));
            } catch (Exception ignored) {}
            try {
                CookieManager cm = CookieManager.getInstance();
                cm.setAcceptCookie(true);
                if (Build.VERSION.SDK_INT >= 21) {
                    cm.setAcceptThirdPartyCookies(miniWebView, true);
                }
            } catch (Exception ignored) {}
            if (Build.VERSION.SDK_INT >= 21) {
                ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            }
            miniWebView.setWebChromeClient(new WebChromeClient());
            miniWebView.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, String url) {
                    if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                        view.loadUrl(url);
                        return true;
                    }
                    return false;
                }
                @Override
                public void onPageFinished(WebView view, String url) {
                    try {
                        if (Build.VERSION.SDK_INT >= 21) CookieManager.getInstance().flush();
                        injectCleanMiniVideoCss(view, false);
                    } catch (Exception ignored) {}
                }
            });
            miniWebView.loadUrl(mediaSlots.getVideoUrl());
            miniVideoContainer.addView(miniWebView);

            Button bBack = makeCompactBtn("◄", palette.btnBg, palette.textPrimary);
            bBack.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.5f));
            bBack.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { if (miniWebView != null && miniWebView.canGoBack()) miniWebView.goBack(); }
            });

            Button bSearch = makeCompactBtn("Buscar", palette.btnBg, palette.textPrimary);
            LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
            bsLp.leftMargin = dp(4);
            bSearch.setLayoutParams(bsLp);
            bSearch.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openYoutubeQuickSearchDialog(); }
            });

            Button bExpand = makeCompactBtn("Expandir", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
            LinearLayout.LayoutParams bfLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f);
            bfLp.leftMargin = dp(4);
            bExpand.setLayoutParams(bfLp);
            bExpand.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openFullscreenWebDialog(); }
            });

            Button bStop = makeCompactBtn("Parar", palette.btnBg, Color.parseColor("#FF5252"));
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.8f);
            stLp.leftMargin = dp(4);
            bStop.setLayoutParams(stLp);
            bStop.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    miniWebActive = false;
                    releaseMiniVideoViews();
                    renderMiniVideoSlot();
                }
            });

            videoActionBar.addView(bBack);
            videoActionBar.addView(bSearch);
            videoActionBar.addView(bExpand);
            videoActionBar.addView(bStop);
            return;
        }

        if (MediaSlotConfig.VIDEO_LOCAL_MP4.equals(mode)) {
            final String path = mediaSlots.getLocalVideoPath();
            File vf = new File(path);
            if (vf.exists()) {
                miniVideoView = new VideoView(this);
                miniVideoView.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
                miniVideoView.setVideoPath(path);
                miniVideoView.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                    @Override public void onPrepared(MediaPlayer mp) {
                        mp.setLooping(true);
                        miniVideoView.start();
                    }
                });
                miniVideoContainer.addView(miniVideoView);

                Button bPlay = makeCompactBtn("▶ / ⏸", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
                bPlay.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                bPlay.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (miniVideoView != null) {
                            if (miniVideoView.isPlaying()) miniVideoView.pause(); else miniVideoView.start();
                        }
                    }
                });

                Button bChg = makeCompactBtn("Trocar MP4", palette.btnBg, palette.textPrimary);
                LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                chLp.leftMargin = dp(6);
                bChg.setLayoutParams(chLp);
                bChg.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { openLocalVideoPicker(); }
                });
                videoActionBar.addView(bPlay);
                videoActionBar.addView(bChg);
                return;
            }
        }

        // Native Video / TV App Mode (YouTube/ReVanced, The TV, Globoplay, Netflix, SBT, etc.)
        final String pkg = mediaSlots.resolvePreferredVideoPackage(appRegistry);
        final String appName = appRegistry.getAppLabel(pkg);
        if (tvVideoHeaderTitle != null) {
            tvVideoHeaderTitle.setText("VÍDEO • " + appName.toUpperCase(new Locale("pt", "BR")));
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ivVideoThumb = new ImageView(this);
        ivVideoThumb.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(64)));
        ivVideoThumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable ic = appRegistry.getAppIcon(pkg);
        if (ic != null) {
            ivVideoThumb.setImageDrawable(ic);
            box.addView(ivVideoThumb);
        } else {
            TextView vBadge = new TextView(this);
            vBadge.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(64)));
            vBadge.setGravity(Gravity.CENTER);
            vBadge.setText("▶");
            vBadge.setTextColor(palette.accent);
            vBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
            vBadge.setBackground(makeRounded(palette.btnBg, palette.accent, 16, 2));
            box.addView(vBadge);
        }

        tvVideoTitleOverlay = new TextView(this);
        tvVideoTitleOverlay.setText(appName + " (Já Logado)");
        tvVideoTitleOverlay.setTextColor(palette.textPrimary);
        tvVideoTitleOverlay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvVideoTitleOverlay.setTypeface(null, Typeface.BOLD);
        tvVideoTitleOverlay.setGravity(Gravity.CENTER);
        tvVideoTitleOverlay.setSingleLine(true);
        tvVideoTitleOverlay.setEllipsize(TextUtils.TruncateAt.END);
        tvVideoTitleOverlay.setPadding(0, dp(6), 0, 0);
        box.addView(tvVideoTitleOverlay);

        tvVideoStatus = new TextView(this);
        tvVideoStatus.setText("Abra o vídeo e aperte Home para ficar em miniatura (PiP) aqui");
        tvVideoStatus.setTextColor(palette.textSecondary);
        tvVideoStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvVideoStatus.setGravity(Gravity.CENTER);
        tvVideoStatus.setPadding(dp(6), dp(3), dp(6), dp(6));
        box.addView(tvVideoStatus);

        TextView btnPipCfg = new TextView(this);
        btnPipCfg.setText("Configurar PiP");
        btnPipCfg.setTextColor(palette.accent2);
        btnPipCfg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        btnPipCfg.setTypeface(null, Typeface.BOLD);
        btnPipCfg.setPadding(dp(12), dp(4), dp(12), dp(4));
        btnPipCfg.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 10, 1));
        btnPipCfg.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btnPipCfg.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPipSettingsForPackage(pkg); }
        });
        box.addView(btnPipCfg);

        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!appRegistry.launchPackage(pkg)) {
                    Toast.makeText(MainActivity.this, appName + " não encontrado — escolha outro app", Toast.LENGTH_SHORT).show();
                    openVideoPickerDialog();
                }
            }
        });
        miniVideoContainer.addView(box);

        Button bVPrev = makeCompactBtn("<<", palette.btnBg, palette.textPrimary);
        bVPrev.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.7f));
        bVPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { MediaMonitorService.sendMediaCommand(MainActivity.this, pkg, KeyEvent.KEYCODE_MEDIA_PREVIOUS); }
        });

        Button bVPlay = makeCompactBtn("▶ / ⏸", palette.btnBg, palette.accent);
        LinearLayout.LayoutParams vpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        vpLp.leftMargin = dp(5);
        bVPlay.setLayoutParams(vpLp);
        bVPlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { MediaMonitorService.sendMediaCommand(MainActivity.this, pkg, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); }
        });

        Button bVOpen = makeCompactBtn("Abrir / PiP", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        LinearLayout.LayoutParams voLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f);
        voLp.leftMargin = dp(5);
        bVOpen.setLayoutParams(voLp);
        bVOpen.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!appRegistry.launchPackage(pkg)) {
                    Toast.makeText(MainActivity.this, appName + " não instalado", Toast.LENGTH_SHORT).show();
                    openVideoPickerDialog();
                }
            }
        });

        videoActionBar.addView(bVPrev);
        videoActionBar.addView(bVPlay);
        videoActionBar.addView(bVOpen);
        updateVideoAppMetaIfNeeded();
    }

    private void injectCleanMiniVideoCss(WebView view, boolean expanded) {
        if (view == null) return;
        // Hide YouTube mobile bottom nav bar in compact mode so video fills the card cleanly
        String css = expanded
                ? "ytm-pivot-bar-renderer{display:flex !important;}"
                : "ytm-pivot-bar-renderer,.pivot-bar-renderer,ytm-app-banner{display:none !important;} body{padding-bottom:0 !important;}";
        String js = "(function(){"
                + "var id='regiscar_yt_css';"
                + "var st=document.getElementById(id);"
                + "if(!st){st=document.createElement('style');st.id=id;document.head.appendChild(st);}"
                + "st.innerHTML='" + css + "';"
                + "if(!(" + expanded + ") && location.pathname.indexOf('/watch')===0){window.scrollTo(0,0);}"
                + "})();";
        try {
            view.evaluateJavascript(js, null);
        } catch (Exception ignored) {}
    }

    private void openYoutubeQuickSearchDialog() {
        final EditText input = new EditText(this);
        input.setHint("Digite música, clipe ou canal (ex: SBT ao vivo, sertanejo)");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Buscar Vídeo no YouTube (toca dentro do card)")
                .setView(input)
                .setPositiveButton("Buscar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String q = input.getText().toString().trim();
                        if (!q.isEmpty() && miniWebView != null) {
                            String url = "https://m.youtube.com/results?search_query=" + Uri.encode(q);
                            miniWebView.loadUrl(url);
                            // Expand automatically so user can pick the video comfortably and then minimize back into card
                            openFullscreenWebDialog();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void openFullscreenWebDialog() {
        if (miniWebView == null || miniVideoContainer == null) return;

        // Reparent the EXACT SAME live WebView into a big full-screen dialog so playback NEVER stops!
        ViewGroup curParent = (ViewGroup) miniWebView.getParent();
        if (curParent != null) curParent.removeView(miniWebView);

        final FrameLayout bigContainer = new FrameLayout(this);
        bigContainer.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(520)));
        bigContainer.setBackgroundColor(Color.parseColor("#070A10"));
        miniWebView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bigContainer.addView(miniWebView);
        injectCleanMiniVideoCss(miniWebView, true);

        final Runnable restoreToCard = new Runnable() {
            @Override public void run() {
                if (miniWebView == null || miniVideoContainer == null) return;
                ViewGroup p = (ViewGroup) miniWebView.getParent();
                if (p != null) p.removeView(miniWebView);
                miniWebView.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                miniVideoContainer.removeAllViews();
                miniVideoContainer.addView(miniWebView);
                injectCleanMiniVideoCss(miniWebView, false);
                try {
                    if (Build.VERSION.SDK_INT >= 21) CookieManager.getInstance().flush();
                } catch (Exception ignored) {}
            }
        };

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("YouTube / Vídeo Expandido (escolha o vídeo e toque em Minimizar no Card)")
                .setView(bigContainer)
                .setPositiveButton("Minimizar no Card (Continuar Tocando)", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        restoreToCard.run();
                    }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface d) {
                        restoreToCard.run();
                    }
                })
                .create();
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.94f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void openPipSettingsForPackage(String pkg) {
        try {
            Intent i = new Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS");
            if (!TextUtils.isEmpty(pkg)) i.setData(Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Exception ignored) {}
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Abra Configurações > Apps > Picture-in-picture", Toast.LENGTH_LONG).show();
        }
    }

    private void updateVideoAppMetaIfNeeded() {
        if (mediaSlots == null || !MediaSlotConfig.VIDEO_APP.equals(mediaSlots.getVideoMode())) return;
        if (tvVideoTitleOverlay == null || tvVideoStatus == null) return;
        String pkg = mediaSlots.resolvePreferredVideoPackage(appRegistry);
        MediaMonitorService.NowPlaying np = MediaMonitorService.querySession(this, pkg);
        if (np.hasActiveSession && !TextUtils.isEmpty(np.title)) {
            tvVideoTitleOverlay.setText(np.title);
            tvVideoStatus.setText((np.isPlaying ? "▶ Tocando agora" : "⏸ Pausado")
                    + (!TextUtils.isEmpty(np.artist) ? " • " + np.artist : ""));
            if (np.artwork != null && ivVideoThumb != null) {
                ivVideoThumb.setImageBitmap(np.artwork);
            }
        }
    }

    private void openVideoPickerDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(16), dp(12), dp(16), dp(12));
        container.setBackgroundColor(palette.bg);
        sv.addView(container);

        final AlertDialog[] dlgRef = new AlertDialog[1];

        // Section 1 (TOP): Live Embedded Mini-Player (Plays INSIDE the card — NO floating PiP!)
        TextView h1 = new TextView(this);
        h1.setText("PLAYER EMBUTIDO DENTRO DO CARD (YOUTUBE / TV WEB / MP4)");
        h1.setTextColor(palette.accent);
        h1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        h1.setTypeface(null, Typeface.BOLD);
        h1.setPadding(0, 0, 0, dp(6));
        container.addView(h1);

        for (final MediaSlotConfig.WebChannel ch : MediaSlotConfig.WEB_CHANNELS) {
            TextView row = makePickerRow(ch.name, "Toca preso dentro do espaço do card (use Expandir para navegar em tela grande)");
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String m = "yt_home".equals(ch.id) ? MediaSlotConfig.VIDEO_YOUTUBE_MINI : MediaSlotConfig.VIDEO_WEB_CHANNEL;
                    mediaSlots.setWebVideo(m, ch.name, ch.url);
                    miniWebActive = true;
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    renderMiniVideoSlot();
                }
            });
            container.addView(row);
        }

        TextView customUrlRow = makePickerRow("Digitar Link / Canal Web (Globo, SBT, IPTV Web...)", "Cole qualquer URL de vídeo/TV web para tocar dentro do card");
        customUrlRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                openCustomVideoUrlDialog();
            }
        });
        container.addView(customUrlRow);

        TextView localMp4Row = makePickerRow("Vídeo Local MP4 (Memória / Pendrive)", "Reproduz MP4 de /RegisCar/videos, /Movies ou /Download dentro do card");
        localMp4Row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                openLocalVideoPicker();
            }
        });
        container.addView(localMp4Row);

        // Section 2: External Installed Apps (Optional)
        TextView h2 = new TextView(this);
        h2.setText("ATALHO PARA APPS EXTERNOS (THE TV, GLOBOPLAY, NETFLIX, SBT...)");
        h2.setTextColor(palette.accent2);
        h2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        h2.setTypeface(null, Typeface.BOLD);
        h2.setPadding(0, dp(14), 0, dp(6));
        container.addView(h2);

        List<AppRegistry.AppItem> allApps = appRegistry.loadAllLaunchableApps();
        for (final AppRegistry.AppItem app : allApps) {
            String low = (app.label + " " + app.packageName).toLowerCase(Locale.US);
            if (low.contains("youtube") || low.contains("revanced") || low.contains("vanced")
                    || low.contains("smarttube") || low.contains("netflix") || low.contains("globo")
                    || low.contains("sbt") || low.contains("the tv") || low.contains("thetv")
                    || low.contains("unitv") || low.contains("iptv") || low.contains("tv")
                    || low.contains("video") || low.contains("disney") || low.contains("prime")
                    || low.contains("hbo") || low.contains("max") || low.contains("vlc")
                    || low.contains("mxtech") || low.contains("pluto") || low.contains("twitch")) {
                TextView row = makePickerRow(app.label, "Abre o app instalado na central");
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mediaSlots.setVideoApp(app.packageName, app.label);
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        renderMiniVideoSlot();
                    }
                });
                container.addView(row);
            }
        }

        TextView anyAppRow = makePickerRow("Escolher QUALQUER app instalado na central...", "Ver lista completa de " + allApps.size() + " aplicativos");
        anyAppRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                openAnyVideoAppPicker();
            }
        });
        container.addView(anyAppRow);

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Escolher Player / App de Vídeo");
        b.setView(sv);
        b.setNegativeButton("Fechar", null);
        dlgRef[0] = b.create();
        dlgRef[0].show();
    }

    private void openAnyVideoAppPicker() {
        final List<AppRegistry.AppItem> apps = appRegistry.loadAllLaunchableApps();
        String[] labels = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) labels[i] = apps.get(i).label;
        new AlertDialog.Builder(this)
                .setTitle("Escolher App de Vídeo / TV")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        mediaSlots.setVideoApp(apps.get(which).packageName, apps.get(which).label);
                        renderMiniVideoSlot();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void openCustomVideoUrlDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://m.youtube.com ou link do canal");
        input.setText(mediaSlots.getVideoUrl());
        new AlertDialog.Builder(this)
                .setTitle("Link de Vídeo / Canal Web")
                .setView(input)
                .setPositiveButton("Abrir no Mini-Player", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String url = input.getText().toString().trim();
                        if (!url.isEmpty()) {
                            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
                            mediaSlots.setWebVideo(MediaSlotConfig.VIDEO_WEB_CHANNEL, "TV / Web", url);
                            renderMiniVideoSlot();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void openLocalVideoPicker() {
        final List<File> vids = MediaSlotConfig.scanLocalVideos();
        if (vids.isEmpty()) {
            Toast.makeText(this, "Coloque arquivos .mp4 em /sdcard/RegisCar/videos ou /sdcard/Movies", Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[vids.size()];
        for (int i = 0; i < vids.size(); i++) names[i] = vids.get(i).getName();
        new AlertDialog.Builder(this)
                .setTitle("Escolher Vídeo Local (MP4)")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        File f = vids.get(which);
                        mediaSlots.setLocalVideo(f.getAbsolutePath(), f.getName());
                        renderMiniVideoSlot();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private TextView makePickerRow(String title, String sub) {
        TextView tv = new TextView(this);
        tv.setText(title + "\n" + sub);
        tv.setTextColor(palette.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setPadding(dp(12), dp(9), dp(12), dp(9));
        tv.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 10, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private Button makeCompactBtn(String text, int bgColor, int fgColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fgColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setBackground(makeRounded(bgColor, palette.cardStroke, 10, 1));
        return b;
    }

    private void applySelectedCar() {
        if (carCatalog == null || carRoadView == null) return;
        CarCatalog.CarModel selected = carCatalog.getSelectedCar();
        Bitmap bmp = carCatalog.loadBitmap(selected, 560);
        if (currentCarBitmap != null && currentCarBitmap != bmp
                && !currentCarBitmap.isRecycled()
                && !CarCatalog.isCachedBitmap(currentCarBitmap)) {
            currentCarBitmap.recycle();
        }
        currentCarBitmap = bmp;
        carRoadView.setCarBitmap(bmp);
        carRoadView.setThemeColors(palette.accent, palette.cardBg);
        applyLicensePlateToCarRoadView(selected.id);
        if (tvCarNameBadge != null) {
            String cid = carCatalog.getCarColorId(selected);
            String label = selected.name;
            if (!cid.equalsIgnoreCase(selected.defaultColorId)
                    && !CarPaintRecolorer.COLOR_ORIGINAL.equalsIgnoreCase(cid)) {
                label = selected.name + " • " + CarPaintRecolorer.getColorById(cid).name;
            }
            tvCarNameBadge.setText(label + "  ▾");
        }
    }

    private void applyLicensePlateToCarRoadView(String carId) {
        if (carRoadView == null) return;
        String plate = "";
        String city = "";
        int style = 0; // 0=Mercosul, 1=Classic
        try {
            if (tripStore != null) {
                TripComputerStore.VehicleProfile vp = tripStore.loadVehicle();
                if (vp != null && !TextUtils.isEmpty(vp.plate)) {
                    plate = vp.plate.trim();
                }
            }
        } catch (Exception ignored) {}
        // Also read shared plate style/city/override from RegisCar 360 (/sdcard/RegisCar/plate_style.json)
        try {
            File sf = new File(Environment.getExternalStorageDirectory(), "RegisCar/plate_style.json");
            if (sf.exists() && sf.length() > 5) {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(sf), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject o = new JSONObject(sb.toString());
                style = o.optInt("style", 0);
                city = o.optString("city", "");
                if (TextUtils.isEmpty(plate)) {
                    plate = o.optString("plate", "").trim();
                }
            }
        } catch (Exception ignored) {}
        boolean showPlate = carCatalog == null || carCatalog.isHomePlateVisible();
        carRoadView.setPlateVisible(showPlate);
        CarCatalog.PlatePlacement pp = carCatalog != null
                ? carCatalog.getPlatePlacement(carId)
                : CarCatalog.getDefaultPlatePlacement(carId);
        carRoadView.setPlatePlacement(pp.cx, pp.cy, pp.scale);
        carRoadView.setLicensePlate(plate, city, style, carId);
    }

    private void openCarPickerDialog() {
        final List<CarCatalog.CarModel> cars = carCatalog.getAllCars();
        final String currentId = carCatalog.getSelectedCarId();
        final CarCatalog.CarModel activeCar = carCatalog.getSelectedCar();

        ScrollView sv = new ScrollView(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(16), dp(12), dp(16), dp(14));
        container.setBackgroundColor(palette.bg);
        sv.addView(container);

        final AlertDialog[] dlgRef = new AlertDialog[1];

        // 1. QUICK PAINT COLOR BAR FOR ACTIVE CAR (1-tap color change right from Home!)
        LinearLayout quickColorCard = new LinearLayout(this);
        quickColorCard.setOrientation(LinearLayout.VERTICAL);
        quickColorCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        quickColorCard.setBackground(makeRounded(palette.cardBg, palette.accent, 14, 1));
        LinearLayout.LayoutParams qcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qcLp.bottomMargin = dp(10);
        quickColorCard.setLayoutParams(qcLp);

        final TextView tvQuickColorTitle = new TextView(this);
        tvQuickColorTitle.setText("Cor Rápida — " + activeCar.name + "  (" + carCatalog.getCarColorDisplayName(activeCar) + ")");
        tvQuickColorTitle.setTextColor(palette.accent);
        tvQuickColorTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvQuickColorTitle.setTypeface(null, Typeface.BOLD);
        tvQuickColorTitle.setPadding(0, 0, 0, dp(8));
        quickColorCard.addView(tvQuickColorTitle);

        HorizontalScrollView hsvColors = new HorizontalScrollView(this);
        hsvColors.setHorizontalScrollBarEnabled(false);
        final LinearLayout colorStrip = new LinearLayout(this);
        colorStrip.setOrientation(LinearLayout.HORIZONTAL);
        colorStrip.setGravity(Gravity.CENTER_VERTICAL);
        hsvColors.addView(colorStrip);
        quickColorCard.addView(hsvColors);

        final List<CarPaintRecolorer.CarColorOption> colorOpts = CarPaintRecolorer.getColorOptions();
        final String activeColorId = carCatalog.getCarColorId(activeCar);
        for (int c = 0; c < colorOpts.size(); c++) {
            final CarPaintRecolorer.CarColorOption opt = colorOpts.get(c);
            boolean selColor = opt.id.equalsIgnoreCase(activeColorId);

            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(9), dp(6), dp(10), dp(6));
            chip.setBackground(makeRounded(
                    selColor ? palette.btnBg : palette.bg,
                    selColor ? palette.accent : palette.cardStroke,
                    18, selColor ? 2 : 1));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (c > 0) clp.leftMargin = dp(6);
            chip.setLayoutParams(clp);

            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(opt.swatchColor);
            dg.setStroke(dp(1), Color.WHITE);
            dot.setBackground(dg);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(16), dp(16));
            dlp.rightMargin = dp(6);
            dot.setLayoutParams(dlp);
            chip.addView(dot);

            TextView tvC = new TextView(this);
            tvC.setText(opt.name);
            tvC.setTextColor(selColor ? palette.accent : palette.textPrimary);
            tvC.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvC.setTypeface(null, selColor ? Typeface.BOLD : Typeface.NORMAL);
            chip.addView(tvC);

            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    carCatalog.setCarColorId(activeCar.id, opt.id);
                    applySelectedCar();
                    Toast.makeText(MainActivity.this,
                            activeCar.name + " → " + opt.name, Toast.LENGTH_SHORT).show();
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                }
            });
            colorStrip.addView(chip);
        }
        // Quick License Plate Position & Hide controls right below Quick Paint Colors!
        LinearLayout quickPlateRow = new LinearLayout(this);
        quickPlateRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qprLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        qprLp.topMargin = dp(10);
        quickPlateRow.setLayoutParams(qprLp);

        Button btnAdjPlate = makeTileBtn("🔢 Ajustar Posição da Placa", palette.btnBg, palette.accent);
        btnAdjPlate.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f));
        btnAdjPlate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                PlatePositionDialog.show(MainActivity.this, carCatalog, activeCar, palette, new Runnable() {
                    @Override public void run() { applySelectedCar(); }
                });
            }
        });
        quickPlateRow.addView(btnAdjPlate);

        final boolean plateCurVis = carCatalog.isHomePlateVisible();
        Button btnTogglePlate = makeTileBtn(
                plateCurVis ? "🚫 Ocultar Placa" : "👁 Mostrar Placa",
                palette.btnBg,
                plateCurVis ? Color.parseColor("#FFB74D") : Color.parseColor("#2EE59D"));
        LinearLayout.LayoutParams tpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.95f);
        tpLp.leftMargin = dp(8);
        btnTogglePlate.setLayoutParams(tpLp);
        btnTogglePlate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !carCatalog.isHomePlateVisible();
                carCatalog.setHomePlateVisible(next);
                applySelectedCar();
                Toast.makeText(MainActivity.this,
                        next ? "Placa exibida no carro da Tela Principal!" : "Placa ocultada no carro da Tela Principal!",
                        Toast.LENGTH_SHORT).show();
                if (dlgRef[0] != null) dlgRef[0].dismiss();
            }
        });
        quickPlateRow.addView(btnTogglePlate);
        quickColorCard.addView(quickPlateRow);

        container.addView(quickColorCard);

        Button btnSearchOnline = makeTileBtn("Buscar Foto de Carro na Internet (Garagem)", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        LinearLayout.LayoutParams soBtnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        soBtnLp.bottomMargin = dp(10);
        btnSearchOnline.setLayoutParams(soBtnLp);
        btnSearchOnline.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                openConfigScreen(ConfigActivity.TAB_GARAGE);
            }
        });
        container.addView(btnSearchOnline);

        for (int i = 0; i < cars.size(); i++) {
            final CarCatalog.CarModel car = cars.get(i);
            boolean isSelected = car.id.equals(currentId);
            CarPaintRecolorer.CarColorOption carColorOpt = CarPaintRecolorer.getColorById(carCatalog.getCarColorId(car));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(10), dp(12), dp(10));
            row.setBackground(makeRounded(
                    palette.cardBg,
                    isSelected ? palette.accent : palette.cardStroke,
                    14,
                    isSelected ? 2 : 1
            ));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) rlp.topMargin = dp(8);
            row.setLayoutParams(rlp);

            ImageView thumb = new ImageView(this);
            thumb.setLayoutParams(new LinearLayout.LayoutParams(dp(84), dp(84)));
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Bitmap tb = carCatalog.loadBitmap(car, 180);
            if (tb != null) thumb.setImageBitmap(tb);
            row.addView(thumb);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ilp.leftMargin = dp(12);
            info.setLayoutParams(ilp);

            TextView tvName = new TextView(this);
            tvName.setText(car.name + (isSelected ? "  [ATIVO]" : ""));
            tvName.setTextColor(isSelected ? palette.accent : palette.textPrimary);
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tvName.setTypeface(null, Typeface.BOLD);
            info.addView(tvName);

            TextView tvSub = new TextView(this);
            tvSub.setText(car.subtitle);
            tvSub.setTextColor(palette.textSecondary);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvSub.setPadding(0, dp(2), 0, 0);
            info.addView(tvSub);

            LinearLayout colorInfoRow = new LinearLayout(this);
            colorInfoRow.setOrientation(LinearLayout.HORIZONTAL);
            colorInfoRow.setGravity(Gravity.CENTER_VERTICAL);
            colorInfoRow.setPadding(0, dp(4), 0, 0);

            View cDot = new View(this);
            GradientDrawable cBg = new GradientDrawable();
            cBg.setShape(GradientDrawable.OVAL);
            cBg.setColor(carColorOpt.swatchColor);
            cBg.setStroke(dp(1), palette.textSecondary);
            cDot.setBackground(cBg);
            LinearLayout.LayoutParams cdlp = new LinearLayout.LayoutParams(dp(10), dp(10));
            cdlp.rightMargin = dp(5);
            cDot.setLayoutParams(cdlp);
            colorInfoRow.addView(cDot);

            TextView tvCol = new TextView(this);
            tvCol.setText("Cor: " + carColorOpt.name);
            tvCol.setTextColor(palette.textSecondary);
            tvCol.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            colorInfoRow.addView(tvCol);
            info.addView(colorInfoRow);
            row.addView(info);

            Button btnCor = makeTileBtn("Trocar Cor", palette.btnBg, palette.accent2);
            btnCor.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams bclp = new LinearLayout.LayoutParams(dp(96), dp(36));
            bclp.leftMargin = dp(8);
            btnCor.setLayoutParams(bclp);
            btnCor.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    openQuickHomeColorDialog(car);
                }
            });
            row.addView(btnCor);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    carCatalog.setSelectedCarId(car.id);
                    applySelectedCar();
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    Toast.makeText(MainActivity.this, "Carro selecionado: " + car.name, Toast.LENGTH_SHORT).show();
                }
            });
            container.addView(row);
        }

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Garagem RegisCar — Escolher Carro & Cor");
        b.setView(sv);
        b.setNegativeButton("Fechar", null);
        dlgRef[0] = b.create();
        dlgRef[0].show();
    }

    private void openQuickHomeColorDialog(final CarCatalog.CarModel car) {
        final List<CarPaintRecolorer.CarColorOption> colors = CarPaintRecolorer.getColorOptions();
        final String[] chosenColorId = new String[]{ carCatalog.getCarColorId(car) };

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.setBackgroundColor(palette.cardBg);

        LinearLayout leftPrev = new LinearLayout(this);
        leftPrev.setOrientation(LinearLayout.VERTICAL);
        leftPrev.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lpLeft = new LinearLayout.LayoutParams(dp(220), ViewGroup.LayoutParams.WRAP_CONTENT);
        lpLeft.rightMargin = dp(12);
        leftPrev.setLayoutParams(lpLeft);

        final ImageView ivPrev = new ImageView(this);
        ivPrev.setLayoutParams(new LinearLayout.LayoutParams(dp(210), dp(210)));
        ivPrev.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivPrev.setBackground(makeRounded(palette.bg, palette.accent, 12, 2));
        Bitmap initialBmp = carCatalog.loadBitmapWithColor(car, 340, chosenColorId[0]);
        if (initialBmp != null) ivPrev.setImageBitmap(initialBmp);
        leftPrev.addView(ivPrev);

        final TextView tvPrev = new TextView(this);
        tvPrev.setText(car.name + "\nCor: " + CarPaintRecolorer.getColorById(chosenColorId[0]).name);
        tvPrev.setTextColor(palette.textPrimary);
        tvPrev.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvPrev.setTypeface(null, Typeface.BOLD);
        tvPrev.setGravity(Gravity.CENTER);
        tvPrev.setPadding(0, dp(8), 0, 0);
        leftPrev.addView(tvPrev);
        root.addView(leftPrev);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(0, dp(280), 1f));
        final LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(grid);
        root.addView(sv);

        final Runnable[] renderGrid = new Runnable[1];
        renderGrid[0] = new Runnable() {
            @Override public void run() {
                grid.removeAllViews();
                int cols = 2;
                for (int i = 0; i < colors.size(); i += cols) {
                    LinearLayout r = new LinearLayout(MainActivity.this);
                    r.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = dp(6);
                    r.setLayoutParams(rlp);
                    for (int c = 0; c < cols; c++) {
                        int idx = i + c;
                        if (idx >= colors.size()) {
                            View sp = new View(MainActivity.this);
                            sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                            r.addView(sp);
                            continue;
                        }
                        final CarPaintRecolorer.CarColorOption opt = colors.get(idx);
                        boolean act = opt.id.equalsIgnoreCase(chosenColorId[0]);
                        LinearLayout tile = new LinearLayout(MainActivity.this);
                        tile.setOrientation(LinearLayout.HORIZONTAL);
                        tile.setGravity(Gravity.CENTER_VERTICAL);
                        tile.setPadding(dp(8), dp(8), dp(8), dp(8));
                        tile.setBackground(makeRounded(
                                act ? palette.btnBg : palette.bg,
                                act ? palette.accent : palette.cardStroke,
                                10, act ? 2 : 1));
                        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                        if (c > 0) tlp.leftMargin = dp(6);
                        tile.setLayoutParams(tlp);

                        View dot = new View(MainActivity.this);
                        GradientDrawable dg = new GradientDrawable();
                        dg.setShape(GradientDrawable.OVAL);
                        dg.setColor(opt.swatchColor);
                        dg.setStroke(dp(1), Color.WHITE);
                        dot.setBackground(dg);
                        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(18), dp(18));
                        dlp.rightMargin = dp(7);
                        dot.setLayoutParams(dlp);
                        tile.addView(dot);

                        TextView lbl = new TextView(MainActivity.this);
                        lbl.setText(opt.name);
                        lbl.setTextColor(act ? palette.accent : palette.textPrimary);
                        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                        lbl.setTypeface(null, act ? Typeface.BOLD : Typeface.NORMAL);
                        lbl.setSingleLine(true);
                        lbl.setEllipsize(TextUtils.TruncateAt.END);
                        tile.addView(lbl);

                        tile.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                chosenColorId[0] = opt.id;
                                tvPrev.setText(car.name + "\nCor: " + opt.name);
                                renderGrid[0].run();
                                bg.execute(new Runnable() {
                                    @Override public void run() {
                                        final Bitmap bmp = carCatalog.loadBitmapWithColor(car, 340, opt.id);
                                        uiHandler.post(new Runnable() {
                                            @Override public void run() { if (bmp != null) ivPrev.setImageBitmap(bmp); }
                                        });
                                    }
                                });
                            }
                        });
                        r.addView(tile);
                    }
                    grid.addView(r);
                }
            }
        };
        renderGrid[0].run();

        new AlertDialog.Builder(this)
                .setTitle("Cor Rápida — " + car.name)
                .setView(root)
                .setPositiveButton("Aplicar na Tela Principal", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        carCatalog.setCarColorId(car.id, chosenColorId[0]);
                        carCatalog.setSelectedCarId(car.id);
                        applySelectedCar();
                        Toast.makeText(MainActivity.this,
                                car.name + " • " + CarPaintRecolorer.getColorById(chosenColorId[0]).name,
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // ---- NIGHT HUD MODE (OLED MINIMAL SPEED + CLOCK + MUSIC + DIMMER) ----
    private void openNightHudMode() {
        final WindowManager.LayoutParams origLp = getWindow().getAttributes();
        final float origBright = origLp.screenBrightness;
        final float[] hudBright = new float[]{0.14f};
        origLp.screenBrightness = hudBright[0];
        getWindow().setAttributes(origLp);

        LinearLayout hudRoot = new LinearLayout(this);
        hudRoot.setOrientation(LinearLayout.VERTICAL);
        hudRoot.setGravity(Gravity.CENTER);
        hudRoot.setBackgroundColor(Color.BLACK);
        hudRoot.setPadding(dp(24), dp(20), dp(24), dp(20));

        hudClockTv = new TextView(this);
        hudClockTv.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        hudClockTv.setTextColor(Color.parseColor("#546E7A"));
        hudClockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        hudClockTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        hudClockTv.setGravity(Gravity.CENTER);
        hudRoot.addView(hudClockTv);

        hudSpeedTv = new TextView(this);
        hudSpeedTv.setText(String.valueOf(curSpeedKmh));
        hudSpeedTv.setTextColor(Color.parseColor("#00B8D4"));
        hudSpeedTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 118);
        hudSpeedTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        hudSpeedTv.setGravity(Gravity.CENTER);
        hudRoot.addView(hudSpeedTv);

        TextView unit = new TextView(this);
        unit.setText("KM/H  •  MODO HUD NOTURNO");
        unit.setTextColor(Color.parseColor("#37474F"));
        unit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        unit.setTypeface(null, Typeface.BOLD);
        unit.setGravity(Gravity.CENTER);
        hudRoot.addView(unit);

        hudMediaTv = new TextView(this);
        hudMediaTv.setText(remoteAudioTitle + (TextUtils.isEmpty(remoteAudioSub) ? "" : ("  •  " + remoteAudioSub)));
        hudMediaTv.setTextColor(Color.parseColor("#78909C"));
        hudMediaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        hudMediaTv.setGravity(Gravity.CENTER);
        hudMediaTv.setPadding(0, dp(18), 0, dp(6));
        hudRoot.addView(hudMediaTv);

        hudTripTv = new TextView(this);
        hudTripTv.setTextColor(Color.parseColor("#455A64"));
        hudTripTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hudTripTv.setGravity(Gravity.CENTER);
        hudRoot.addView(hudTripTv);

        LinearLayout ctrlRow = new LinearLayout(this);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.topMargin = dp(22);
        ctrlRow.setLayoutParams(crLp);

        TextView bDim = makeTopPill("Brilho -", Color.parseColor("#10161D"), Color.parseColor("#78909C"));
        bDim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                hudBright[0] = Math.max(0.02f, hudBright[0] - 0.08f);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = hudBright[0];
                getWindow().setAttributes(lp);
            }
        });
        TextView bUp = makeTopPill("Brilho +", Color.parseColor("#10161D"), Color.parseColor("#78909C"));
        addMarginStart(bUp, 12);
        bUp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                hudBright[0] = Math.min(0.85f, hudBright[0] + 0.12f);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = hudBright[0];
                getWindow().setAttributes(lp);
            }
        });
        TextView bExit = makeTopPill("Sair do HUD", Color.parseColor("#10161D"), Color.parseColor("#00B8D4"));
        addMarginStart(bExit, 12);
        ctrlRow.addView(bDim);
        ctrlRow.addView(bUp);
        ctrlRow.addView(bExit);
        hudRoot.addView(ctrlRow);

        TextView tip = new TextView(this);
        tip.setText("Toque na tela para voltar ao painel completo");
        tip.setTextColor(Color.parseColor("#263238"));
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tip.setPadding(0, dp(10), 0, 0);
        tip.setGravity(Gravity.CENTER);
        hudRoot.addView(tip);

        final Runnable hudRefresh = new Runnable() {
            @Override public void run() {
                if (nightHudDialog == null || !nightHudDialog.isShowing()) return;
                if (hudClockTv != null) hudClockTv.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
                if (hudSpeedTv != null) hudSpeedTv.setText(String.valueOf(curSpeedKmh));
                if (hudMediaTv != null) {
                    hudMediaTv.setText(remoteAudioTitle + (TextUtils.isEmpty(remoteAudioSub) ? "" : ("  •  " + remoteAudioSub)));
                }
                if (hudTripTv != null) {
                    if (tripTracker != null && tripTracker.isActive()) {
                        hudTripTv.setText(String.format(new Locale("pt", "BR"),
                                "Trajeto: %.1f km  •  %s",
                                tripTracker.getCurrentDistanceKm(),
                                TripComputerStore.formatDuration(tripTracker.getCurrentDurationSec())));
                    } else {
                        hudTripTv.setText(weatherDisplay);
                    }
                }
                uiHandler.postDelayed(this, 1000);
            }
        };

        nightHudDialog = new AlertDialog.Builder(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                .setView(hudRoot)
                .setCancelable(true)
                .create();
        View.OnClickListener closeHud = new View.OnClickListener() {
            @Override public void onClick(View v) {
                uiHandler.removeCallbacks(hudRefresh);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = origBright;
                getWindow().setAttributes(lp);
                if (nightHudDialog != null) nightHudDialog.dismiss();
            }
        };
        hudRoot.setOnClickListener(closeHud);
        bExit.setOnClickListener(closeHud);
        nightHudDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                uiHandler.removeCallbacks(hudRefresh);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = origBright;
                getWindow().setAttributes(lp);
                nightHudDialog = null;
            }
        });
        nightHudDialog.show();
        uiHandler.post(hudRefresh);
    }

    // ---- QUICK SCREEN BRIGHTNESS CONTROL (WINDOW + SYSTEM + K4811 BACKLIGHT) ----
    private void openQuickBrightnessDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(10));
        box.setBackgroundColor(palette.cardBg);

        final TextView tvVal = new TextView(this);
        float curB = getWindow().getAttributes().screenBrightness;
        int curPct = curB < 0 ? 75 : Math.max(5, Math.min(100, Math.round(curB * 100f)));
        tvVal.setText("Brilho da Tela: " + (curB < 0 ? "Automático" : (curPct + "%")));
        tvVal.setTextColor(palette.accent);
        tvVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvVal.setTypeface(null, Typeface.BOLD);
        box.addView(tvVal);

        final android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(95);
        sb.setProgress(Math.max(0, curPct - 5));
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.topMargin = dp(10);
        sblp.bottomMargin = dp(12);
        sb.setLayoutParams(sblp);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                int pct = progress + 5;
                tvVal.setText("Brilho da Tela: " + pct + "%");
                if (fromUser) applyScreenBrightnessPct(pct);
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) {}
        });
        box.addView(sb);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int[] presets = new int[]{15, 40, 70, 100, -1};
        String[] labels = new String[]{"15% Noite", "40%", "70%", "100% Sol", "Auto"};
        for (int i = 0; i < presets.length; i++) {
            final int p = presets[i];
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setAllCaps(false);
            b.setTextColor(palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            b.setTypeface(null, Typeface.BOLD);
            b.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 10, 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    applyScreenBrightnessPct(p);
                    if (p < 0) {
                        tvVal.setText("Brilho da Tela: Automático");
                    } else {
                        sb.setProgress(Math.max(0, p - 5));
                        tvVal.setText("Brilho da Tela: " + p + "%");
                    }
                }
            });
            row.addView(b);
        }
        box.addView(row);

        new AlertDialog.Builder(this)
                .setTitle("☀ Controle Rápido de Brilho")
                .setView(box)
                .setPositiveButton("Fechar", null)
                .show();
    }

    private void applyScreenBrightnessPct(int pct) {
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = pct < 0 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : Math.max(0.05f, Math.min(1.0f, pct / 100f));
            getWindow().setAttributes(lp);
            if (pct >= 0) {
                int sysVal = Math.max(12, Math.min(255, Math.round(pct * 2.55f)));
                try { Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, sysVal); } catch (Exception ignored) {}
                try {
                    Intent bl = new Intent("com.nwd.action.ACTION_SET_BACKLIGHT");
                    bl.putExtra("extra_backlight", sysVal);
                    sendBroadcast(bl);
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }

    private TextView makeDriveSafeTopBtn(String text, int bgColor, int textColor, boolean driveSafe) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, driveSafe ? 14 : 11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(driveSafe ? 16 : 10), dp(driveSafe ? 11 : 6), dp(driveSafe ? 16 : 10), dp(driveSafe ? 11 : 6));
        tv.setBackground(makeRounded(bgColor, palette.cardStroke, driveSafe ? 14 : 12, 1));
        return tv;
    }

    private void refreshCloudTopPill() {
        if (tvCloudTopBtn == null || cloudManager == null) return;
        RegisCarCloudManager.CloudAccount acc = cloudManager.getAccount();
        if (acc.isRegistered()) {
            String first = acc.userName != null && !acc.userName.isEmpty() ? acc.userName.split("\\s+")[0] : "Conectado";
            tvCloudTopBtn.setText("☁ " + first);
            tvCloudTopBtn.setTextColor(Color.parseColor("#2EE59D"));
            tvCloudTopBtn.setBackground(makeRounded(
                    palette.isLight ? Color.parseColor("#DCFCE7") : Color.parseColor("#112C24"),
                    Color.parseColor("#2EE59D"), 14, 1));
        } else {
            tvCloudTopBtn.setText(ScreenOrientationHelper.isPortrait(this) ? "☁ Conta" : "☁ Conta Google");
            tvCloudTopBtn.setTextColor(palette.accent);
            tvCloudTopBtn.setBackground(makeRounded(palette.cardBg, palette.accent, 14, 1));
        }
    }

    /**
     * DRIVE-SAFE 4.0: Giant 3x3 Quick-Actions Grid (84dp tiles, 12dp dead-zone gaps)
     * Replaces cramped 13-pill top bar so drivers NEVER accidentally tap Desligar or Manobrista!
     */
    private void openDriveSafeQuickActionsModal() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(palette.bg);
        root.setPadding(dp(18), dp(14), dp(18), dp(16));

        TextView ttl = new TextView(this);
        ttl.setText("☰ PAINEL RÁPIDO — MODO DIREÇÃO 4.0");
        ttl.setTextColor(palette.accent);
        ttl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        ttl.setTypeface(null, Typeface.BOLD);
        ttl.setPadding(0, 0, 0, dp(12));
        root.addView(ttl);

        final AlertDialog[] dlgRef = new AlertDialog[1];
        final Object[][] actions = new Object[][]{
                {"🌙\nHUD Noturno", palette.accent, new Runnable() { @Override public void run() { openNightHudMode(); } }},
                {"☁\nConta & Portal", Color.parseColor("#2EE59D"), new Runnable() { @Override public void run() { openConfigScreen(ConfigActivity.TAB_CLOUD); } }},
                {"👤\nMotorista", Color.parseColor("#2EE59D"), new Runnable() { @Override public void run() { openQuickDriverProfileDialog(); } }},
                {"🌓\nDia / Noite", Color.parseColor("#FFB74D"), new Runnable() { @Override public void run() {
                    themeConfig.cycleDayNightMode();
                    lastAppliedVisualKey = themeConfig.getEffectiveStateKey();
                    buildDashboard();
                } }},
                {"🐬\nSkin Golfinho", Color.parseColor("#00E5FF"), new Runnable() { @Override public void run() {
                    SkinConfig.toggleSkin(MainActivity.this);
                    lastAppliedSkin = SkinConfig.getActiveSkin(MainActivity.this);
                    buildDashboard();
                } }},
                {"🎚\nEqualizador DSP", Color.parseColor("#2EE59D"), new Runnable() { @Override public void run() {
                    startActivity(new Intent(MainActivity.this, PioneerEqActivity.class));
                } }},
                {"🔧\nBordo / Revisões", palette.accent2, new Runnable() { @Override public void run() { openConfigScreen(ConfigActivity.TAB_REPORTS); } }},
                {"🔒\nManobrista", Color.parseColor("#FF9F1C"), new Runnable() { @Override public void run() { onValetTopButtonClicked(); } }},
                {"⏻\nDesligar", Color.parseColor("#FF6B6B"), new Runnable() { @Override public void run() { confirmPowerOffHeadUnit(); } }}
        };

        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(86));
            if (r > 0) rlp.topMargin = dp(12);
            row.setLayoutParams(rlp);
            for (int c = 0; c < 3; c++) {
                int idx = r * 3 + c;
                final String label = (String) actions[idx][0];
                final int fg = (Integer) actions[idx][1];
                final Runnable act = (Runnable) actions[idx][2];
                Button b = makeTileBtn(label, palette.cardBg, fg);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c > 0) blp.leftMargin = dp(12);
                b.setLayoutParams(blp);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v);
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        act.run();
                    }
                });
                row.addView(b);
            }
            root.addView(row);
        }

        dlgRef[0] = new AlertDialog.Builder(this)
                .setView(root)
                .setNegativeButton("Fechar", null)
                .show();
    }

    /**
     * DRIVE-SAFE 4.0: Giant 2x3 Audio & Car Source Modal (replaces cramped 36dp Bluetooth/Eq/CarPlay/DSP strip!)
     */
    private void openDriveSafeAudioDrawerModal() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(palette.bg);
        root.setPadding(dp(18), dp(14), dp(18), dp(16));

        TextView ttl = new TextView(this);
        ttl.setText("🎛 CONTROLES DE ÁUDIO & CONEXÕES");
        ttl.setTextColor(palette.accent);
        ttl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        ttl.setTypeface(null, Typeface.BOLD);
        ttl.setPadding(0, 0, 0, dp(12));
        root.addView(ttl);

        final AlertDialog[] dlgRef = new AlertDialog[1];
        String eqLbl = audioVisualizerMode ? "📻\nVer Ícones Rádio" : "📊\nEqualizador LED";
        final Object[][] opts = new Object[][]{
                {"📞\nBluetooth / Fone", palette.accent, new Runnable() { @Override public void run() {
                    if (FytHardwareBridge.isFytPlatform(MainActivity.this) && appRegistry.launchPackage("com.syu.bt", "com.syu.bluetooth")) return;
                    appRegistry.launchPackage("com.regiscar.fone", "com.syu.bt", "com.nwd.android.phone", "com.nwd.bt.music", "com.ts.bt", "com.xyauto.bt", "com.microntek.bluetooth");
                } }},
                {eqLbl, Color.parseColor("#2EE59D"), new Runnable() { @Override public void run() { toggleAudioEqualizerMode(); } }},
                {"📱\nCarPlay / ZLink", palette.textPrimary, new Runnable() { @Override public void run() {
                    if (!appRegistry.launchPackage("com.zjinnova.zlink", "com.syu.carlink", "com.carlinkit.autokit", "com.tlink.app")) {
                        Toast.makeText(MainActivity.this, "CarPlay / ZLink não encontrado", Toast.LENGTH_SHORT).show();
                    }
                } }},
                {"🎚\nEqualizador DSP", Color.parseColor("#FFB74D"), new Runnable() { @Override public void run() {
                    if (!appRegistry.launchPackage("com.syu.eq", "com.nwd.audioset", "com.ts.eq", "com.xyauto.eq")) {
                        startActivity(new Intent(MainActivity.this, PioneerEqActivity.class));
                    }
                } }},
                {"🎵\nTrocar App Áudio", palette.accent, new Runnable() { @Override public void run() { openAudioSourceDialog(); } }},
                {"🚗\nTrocar Carro", Color.parseColor("#2EE59D"), new Runnable() { @Override public void run() { openCarPickerDialog(); } }}
        };

        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
            if (r > 0) rlp.topMargin = dp(12);
            row.setLayoutParams(rlp);
            for (int c = 0; c < 3; c++) {
                int idx = r * 3 + c;
                final String label = (String) opts[idx][0];
                final int fg = (Integer) opts[idx][1];
                final Runnable act = (Runnable) opts[idx][2];
                Button b = makeTileBtn(label, palette.cardBg, fg);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c > 0) blp.leftMargin = dp(12);
                b.setLayoutParams(blp);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (driveSafeConfig != null) driveSafeConfig.triggerTapFeedback(v);
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        act.run();
                    }
                });
                row.addView(b);
            }
            root.addView(row);
        }

        dlgRef[0] = new AlertDialog.Builder(this)
                .setView(root)
                .setNegativeButton("Fechar", null)
                .show();
    }

    // ---- TOP BAR SYSTEM CONTROLS (K4811 NWD HARDWARE + FALLBACKS) ----
    private void triggerScreenOff() {
        // 1. Try native NWD K4811 ScreenOffActivity / Backlight switch
        try {
            Intent bl = new Intent("com.nwd.action.ACTION_SET_BACKLIGHT_SWITCH");
            bl.putExtra("extra_backlight_switch", false);
            sendBroadcast(bl);
        } catch (Exception ignored) {}

        if (launchComponentIfPresent("com.nwd.screenoff", "com.nwd.screenoff.ScreenOffActivity")) return;

        // 2. True 100% fullscreen pitch-black overlay — tap ANYWHERE on the entire screen to wake back up!
        final WindowManager.LayoutParams origLp = getWindow().getAttributes();
        final float origBright = origLp.screenBrightness;
        origLp.screenBrightness = 0.01f;
        getWindow().setAttributes(origLp);

        LinearLayout black = new LinearLayout(this);
        black.setOrientation(LinearLayout.VERTICAL);
        black.setGravity(Gravity.CENTER);
        black.setBackgroundColor(Color.BLACK);
        black.setClickable(true);
        black.setFocusable(true);
        black.setPadding(dp(32), dp(32), dp(32), dp(32));
        black.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("🌙  TELA APAGADA");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        black.addView(tvTitle);

        TextView hint = new TextView(this);
        hint.setText("Toque em qualquer lugar da tela para acender");
        hint.setTextColor(Color.parseColor("#E6EDF3"));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(14), 0, 0);
        black.addView(hint);

        final android.app.Dialog dlg = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(black, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dlg.setCancelable(true);

        final Runnable restoreScreen = new Runnable() {
            private boolean done = false;
            @Override public void run() {
                if (done) return;
                done = true;
                try {
                    Intent blOn = new Intent("com.nwd.action.ACTION_SET_BACKLIGHT_SWITCH");
                    blOn.putExtra("extra_backlight_switch", true);
                    sendBroadcast(blOn);
                } catch (Exception ignored) {}
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = origBright;
                getWindow().setAttributes(lp);
                try { if (dlg.isShowing()) dlg.dismiss(); } catch (Exception ignored) {}
            }
        };

        View.OnClickListener wakeClick = new View.OnClickListener() {
            @Override public void onClick(View v) { restoreScreen.run(); }
        };
        View.OnTouchListener wakeTouch = new View.OnTouchListener() {
            @Override public boolean onTouch(View v, android.view.MotionEvent ev) {
                if (ev != null && ev.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    restoreScreen.run();
                    return true;
                }
                return false;
            }
        };
        black.setOnClickListener(wakeClick);
        black.setOnTouchListener(wakeTouch);
        tvTitle.setOnClickListener(wakeClick);
        hint.setOnClickListener(wakeClick);

        dlg.setOnCancelListener(new DialogInterface.OnCancelListener() {
            @Override public void onCancel(DialogInterface d) {
                restoreScreen.run();
            }
        });
        dlg.show();

        Window w = dlg.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.BLACK));
            w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
            WindowManager.LayoutParams dlp = w.getAttributes();
            dlp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            dlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            dlp.screenBrightness = 0.01f;
            w.setAttributes(dlp);
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private void runSilentAutoRamCleanup() {
        bg.execute(new Runnable() {
            @Override public void run() {
                try {
                    deleteDirContents(getCacheDir());
                    CarCatalog.clearMemoryCache();
                    Intent trim = new Intent(SystemPerformanceMonitor.ACTION_FORCE_MEMORY_TRIM);
                    sendBroadcast(trim);
                    System.gc();
                } catch (Throwable ignored) {}
            }
        });
    }

    private void triggerClearMemoryAndCache() {
        // 1. Clean internal app cache + suite caches + trigger GC
        long freedBytes = deleteDirContents(getCacheDir());
        CarCatalog.clearMemoryCache();
        try { sendBroadcast(new Intent(SystemPerformanceMonitor.ACTION_FORCE_MEMORY_TRIM)); } catch (Throwable ignored) {}
        System.gc();

        // 2. Launch native K4811 OneKeyClear or CacheClear if installed
        boolean launchedNwd = appRegistry.launchPackage("com.nwd.android.onekeyclear", "com.nwd.android.cacheclear");

        // 3. Report available RAM
        String ramMsg = "";
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                long freeMb = mi.availMem / (1024L * 1024L);
                long totalMb = mi.totalMem / (1024L * 1024L);
                ramMsg = " • RAM livre: " + freeMb + "/" + totalMb + " MB";
            }
        } catch (Exception ignored) {}

        Toast.makeText(this,
                (launchedNwd ? "Limpeza de memória K4811 executada" : "Cache limpo (" + (freedBytes / 1024L) + " KB)") + ramMsg,
                Toast.LENGTH_LONG).show();
    }

    private long deleteDirContents(File dir) {
        if (dir == null || !dir.exists()) return 0;
        long bytes = 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        for (File f : files) {
            if (f.isDirectory()) {
                bytes += deleteDirContents(f);
                f.delete();
            } else {
                bytes += f.length();
                f.delete();
            }
        }
        return bytes;
    }

    private void confirmPowerOffHeadUnit() {
        new AlertDialog.Builder(this)
                .setTitle("Desligar Central (Standby)")
                .setMessage("Deseja desligar a tela e silenciar a central (Standby)?")
                .setPositiveButton("Desligar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            // 1. Mute audio + send NWD MCU Power / Standby key & backlight off
                            Intent mute = new Intent("com.nwd.action.ACTION_SET_MUTE");
                            mute.putExtra("extra_mute", true);
                            sendBroadcast(mute);

                            Intent osPower = new Intent("com.nwd.action.ACTION_OS_KEY_VALUE");
                            osPower.putExtra("extra_key_value", (byte) 0); // OsKeyValue.POWER = 0
                            sendBroadcast(osPower);

                            Intent mcuPower = new Intent("com.nwd.action.ACTION_KEY_VALUE");
                            mcuPower.putExtra("extra_key_type", (byte) 1);
                            mcuPower.putExtra("extra_key_value", (byte) 0);
                            sendBroadcast(mcuPower);

                            Intent bl = new Intent("com.nwd.action.ACTION_SET_BACKLIGHT_SWITCH");
                            bl.putExtra("extra_backlight_switch", false);
                            sendBroadcast(bl);
                        } catch (Exception ignored) {}
                        triggerScreenOff();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private boolean launchComponentIfPresent(String pkg, String cls) {
        try {
            Intent i = new Intent();
            i.setClassName(pkg, cls);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (getPackageManager().resolveActivity(i, 0) != null) {
                startActivity(i);
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void openConfigScreen(int initialTab) {
        AppRegistry.markUserLaunch();
        Intent i = new Intent(this, ConfigActivity.class);
        i.putExtra(ConfigActivity.EXTRA_INITIAL_TAB, initialTab);
        startActivity(i);
    }

    private void updateObdHomeOverlay(Obd2Manager.ObdData d) {
        if (d != null && d.connected) {
            if (tvVivaSpeed != null) tvVivaSpeed.setText(String.valueOf(d.speedKmh > 0 ? d.speedKmh : curSpeedKmh));
            if (tvVivaRpm != null) tvVivaRpm.setText(d.rpm + " RPM");
            if (gVivaMotor != null) gVivaMotor.setGaugeData(String.valueOf(d.coolantTempC), "°C", "MOTOR", d.coolantTempC / 130f, Color.parseColor("#60A5FA"));
            if (gVivaBatt != null) gVivaBatt.setGaugeData(String.format(Locale.US, "%.1f", d.batteryVolts), "V", "BATERIA", (float) d.batteryVolts / 16f, Color.parseColor("#60A5FA"));
            if (gVivaLoad != null) {
                int lp = Math.min(100, Math.max(8, d.rpm / 65));
                gVivaLoad.setGaugeData(String.valueOf(lp), "%", "CARGA", lp / 100f, Color.parseColor("#60A5FA"));
            }
            if (tvVivaConsumo != null) tvVivaConsumo.setText(String.format(Locale.US, "%.1f", Math.max(4.5, 16.5 - (d.rpm / 650.0))));
        }
        if (voiceAssistant != null && d != null && d.connected) {
            voiceAssistant.checkObdAlerts(d);
            if (curSpeedKmh == 0 && d.speedKmh > 0 && !d.demoMode) {
                voiceAssistant.checkSpeedLimit(d.speedKmh);
            }
        }
        if (speedoView != null) {
            speedoView.setObdRpm((d != null && d.connected) ? d.rpm : -1);
            if (d != null && d.connected && curSpeedKmh == 0 && d.speedKmh > 0) {
                speedoView.setSpeedKmh(d.speedKmh);
            }
        }
        if (tvObdHomePill == null) return;
        if (d == null || !d.connected) {
            tvObdHomePill.setVisibility(View.GONE);
            return;
        }
        boolean hot = d.coolantTempC >= 102;
        boolean lowBat = d.batteryVolts > 0 && d.batteryVolts < 11.8;
        boolean hasDtc = d.dtcCodes != null && !d.dtcCodes.isEmpty();

        Locale br = new Locale("pt", "BR");
        String txt = String.format(br, "%,d RPM  •  %d°C  •  %.1fV%s",
                d.rpm, d.coolantTempC, d.batteryVolts, hasDtc ? ("  •  ⚠" + d.dtcCodes.size()) : "");
        tvObdHomePill.setText(txt);
        int border = (hot || lowBat || hasDtc) ? Color.parseColor("#FF5252") : palette.accent;
        int bg = (hot || lowBat) ? Color.parseColor("#D94A1118") : Color.parseColor("#D00B1622");
        tvObdHomePill.setBackground(makeRounded(bg, border, 10, 1));
        tvObdHomePill.setTextColor((hot || lowBat) ? Color.parseColor("#FFCDD2") : Color.WHITE);
        tvObdHomePill.setVisibility(View.VISIBLE);
    }

    private void updateBordoPill(double distKm, long durSec, boolean active) {
        if (tvBordoPill == null) return;
        if (active) {
            tvBordoPill.setText(String.format(new Locale("pt", "BR"), "Em trajeto: %.1f km • %s",
                    distKm, TripComputerStore.formatDuration(durSec)));
            tvBordoPill.setTextColor(palette.accent2);
            tvBordoPill.setBackground(makeRounded(palette.cardBg, palette.accent2, 14, 1));
        } else {
            TripComputerStore.MaintenanceAlertSummary ma = tripStore != null ? tripStore.computeMaintenanceAlerts() : null;
            if (ma != null && ma.overdueCount > 0) {
                tvBordoPill.setText("Revisão! (" + ma.overdueCount + ")");
                tvBordoPill.setTextColor(Color.parseColor("#FF6B6B"));
                tvBordoPill.setBackground(makeRounded(Color.parseColor("#2A1218"), Color.parseColor("#FF5252"), 14, 1));
            } else if (ma != null && ma.dueSoonCount > 0) {
                tvBordoPill.setText("Revisão (" + ma.dueSoonCount + ")");
                tvBordoPill.setTextColor(Color.parseColor("#FFB74D"));
                tvBordoPill.setBackground(makeRounded(Color.parseColor("#2A2115"), Color.parseColor("#FFB74D"), 14, 1));
            } else {
                tvBordoPill.setText("Bordo");
                tvBordoPill.setTextColor(palette.accent2);
                tvBordoPill.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 14, 1));
            }
        }
    }

    private final Runnable hideBannerRunnable = new Runnable() {
        @Override public void run() {
            if (tripBannerRow != null) tripBannerRow.setVisibility(View.GONE);
        }
    };

    private void showLastTripBanner(TripComputerStore.TripRecord prev, boolean newTripStarting) {
        if (tripBannerRow == null || tvTripBannerText == null) return;
        Locale br = new Locale("pt", "BR");
        String msg;
        if (prev != null) {
            SimpleDateFormat df = new SimpleDateFormat("dd/MM HH:mm", br);
            String prefix = newTripStarting ? "Novo trajeto iniciado! Último percurso: " : "Último percurso: ";
            msg = prefix + String.format(br, "%.2f km • %s (%s)",
                    prev.distanceKm, TripComputerStore.formatDuration(prev.durationSec), df.format(new Date(prev.startTimeMs)));
        } else if (newTripStarting) {
            msg = "Novo trajeto iniciado! Gravando distância e tempo automaticamente pelo GPS.";
        } else {
            return;
        }
        tvTripBannerText.setText(msg);
        tripBannerRow.setVisibility(View.VISIBLE);
        uiHandler.removeCallbacks(hideBannerRunnable);
        uiHandler.postDelayed(hideBannerRunnable, 14000);
    }

    private void openThemePickerDialog() {
        String[] names = new String[ThemeConfig.THEMES.length];
        for (int i = 0; i < ThemeConfig.THEMES.length; i++) {
            names[i] = ThemeConfig.THEMES[i].name;
        }
        new AlertDialog.Builder(this)
                .setTitle("Escolher Tema do RegisCar Launcher")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        themeConfig.setTheme(ThemeConfig.THEMES[which].id);
                        buildDashboard();
                        Toast.makeText(MainActivity.this, "Tema aplicado: " + ThemeConfig.THEMES[which].name, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void openDockAppPicker(final int slot) {
        final List<AppRegistry.AppItem> apps = appRegistry.loadAllLaunchableApps();
        String[] labels = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) labels[i] = apps.get(i).label;

        String curPkg = appRegistry.getDockPackage(slot);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Escolher app para o atalho #" + (slot + 1))
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        appRegistry.setDockPackage(slot, apps.get(which).packageName);
                        rebuildDock();
                        Toast.makeText(MainActivity.this, "Fixado no atalho #" + (slot + 1) + ": " + apps.get(which).label, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancelar", null);

        if (curPkg != null && !curPkg.isEmpty()) {
            b.setNeutralButton("Remover Atalho (+)", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    appRegistry.setDockPackage(slot, "");
                    rebuildDock();
                    Toast.makeText(MainActivity.this, "Atalho #" + (slot + 1) + " liberado", Toast.LENGTH_SHORT).show();
                }
            });
        }
        b.show();
    }

    private void openAllAppsDrawer() {
        final List<AppRegistry.AppItem> apps = appRegistry.loadAllLaunchableApps();
        ScrollView sv = new ScrollView(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(16), dp(16), dp(16), dp(16));
        container.setBackgroundColor(palette.bg);
        sv.addView(container);

        final AlertDialog[] dlgRef = new AlertDialog[1];
        int cols = 5;
        int rows = (apps.size() + cols - 1) / cols;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(104));
            if (r > 0) rlp.topMargin = dp(8);
            row.setLayoutParams(rlp);

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx >= apps.size()) {
                    View empty = new View(this);
                    empty.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                    row.addView(empty);
                    continue;
                }
                final AppRegistry.AppItem item = apps.get(idx);
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(dp(6), dp(6), dp(6), dp(6));
                tile.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 12, 1));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c > 0) tlp.leftMargin = dp(8);
                tile.setLayoutParams(tlp);

                ImageView iv = new ImageView(this);
                iv.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
                if (item.icon != null) iv.setImageDrawable(item.icon);
                tile.addView(iv);

                TextView tv = new TextView(this);
                tv.setText(item.label);
                tv.setTextColor(palette.textPrimary);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setPadding(0, dp(4), 0, 0);
                FontStyleManager.markAsIconLabel(tv);
                tile.addView(tv);

                tile.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        appRegistry.launchAppItem(item);
                    }
                });
                row.addView(tile);
            }
            container.addView(row);
        }

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Aplicativos Instalados (" + apps.size() + ")");
        b.setView(sv);
        b.setNegativeButton("Fechar", null);
        if (fontStyleManager != null) {
            fontStyleManager.applyToTree(container, palette != null && palette.isLight);
        }
        dlgRef[0] = b.create();
        dlgRef[0].show();
    }

    // ---- REMOTE CONTROL VIA QR CODE (SMARTPHONE BROWSER) ----
    private static final String REMOTE_PREFS = "regiscar_remote_prefs";

    private boolean isRemoteAutoStartEnabled() {
        return getSharedPreferences(REMOTE_PREFS, Context.MODE_PRIVATE).getBoolean("auto_start", false);
    }

    private void setRemoteAutoStartEnabled(boolean enabled) {
        getSharedPreferences(REMOTE_PREFS, Context.MODE_PRIVATE).edit().putBoolean("auto_start", enabled).apply();
    }

    private void saveRemotePin(String pin) {
        getSharedPreferences(REMOTE_PREFS, Context.MODE_PRIVATE).edit().putString("pin", pin).apply();
    }

    private void initRemoteControlServer() {
        remoteServer = new RemoteControlServer(new RemoteControlServer.ActionDelegate() {
            @Override
            public JSONObject getLiveStatusJson() {
                JSONObject o = new JSONObject();
                try {
                    Locale br = new Locale("pt", "BR");
                    String carName = (carCatalog != null) ? carCatalog.getSelectedCar().name : "RegisCar";
                    String mode = (mediaSlots != null) ? mediaSlots.getAudioMode() : MediaSlotConfig.AUDIO_RADIO;
                    Obd2Manager.ObdData obd = (obd2Manager != null) ? obd2Manager.getData() : null;
                    int liveSpeed = curSpeedKmh;
                    if (liveSpeed == 0 && obd != null && obd.connected && obd.speedKmh > 0) liveSpeed = obd.speedKmh;

                    o.put("car", carName);
                    o.put("audioMode", mode);
                    o.put("audioTitle", remoteAudioTitle);
                    o.put("audioSub", remoteAudioSub);
                    o.put("volume", remoteVolumeText);
                    o.put("speedKmh", liveSpeed);

                    o.put("obdConnected", obd != null && obd.connected);
                    o.put("obdDemo", obd != null && obd.demoMode);
                    o.put("obdRpm", obd != null ? obd.rpm : 0);
                    o.put("obdTemp", obd != null ? obd.coolantTempC : 0);
                    o.put("obdVolts", obd != null ? String.format(br, "%.1f", obd.batteryVolts) : "0,0");
                    o.put("obdLoad", obd != null ? obd.engineLoadPct : 0);

                    if (tripStore != null) {
                        TripComputerStore.ConsumptionSummary cs = tripStore.computeSummary();
                        o.put("avgKmL", cs.avgKmPerLAll > 0 ? String.format(br, "%.1f km/L", cs.avgKmPerLAll) : "-- km/L");
                        o.put("rangeKm", cs.estimatedRangeKm > 0 ? String.format(br, "%.0f km", cs.estimatedRangeKm) : "");

                        TripComputerStore.MaintenanceAlertSummary ma = tripStore.computeMaintenanceAlerts();
                        if (ma.overdueCount > 0) {
                            o.put("maintLevel", 2);
                            o.put("maintText", ma.overdueCount + " vencida(s)");
                        } else if (ma.dueSoonCount > 0) {
                            o.put("maintLevel", 1);
                            o.put("maintText", ma.dueSoonCount + " próxima(s)");
                        } else {
                            o.put("maintLevel", 0);
                            o.put("maintText", "✓ Em dia");
                        }

                        TripComputerStore.TripRecord last = tripStore.getLastTrip();
                        if (last != null) {
                            o.put("lastTrip", String.format(br, "Últ: %.1f km (%s)", last.distanceKm, TripComputerStore.formatDuration(last.durationSec)));
                        } else {
                            o.put("lastTrip", "Nenhum trajeto salvo");
                        }
                    }
                } catch (Exception ignored) {}
                return o;
            }

            @Override
            public List<AppRegistry.AppItem> getInstalledApps() {
                return appRegistry != null ? appRegistry.loadAllLaunchableApps() : new ArrayList<AppRegistry.AppItem>();
            }

            @Override
            public void onRemoteCommand(final String cmd, final String arg) {
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        executeRemoteCommand(cmd, arg);
                    }
                });
            }
        });
        String savedPin = getSharedPreferences(REMOTE_PREFS, Context.MODE_PRIVATE).getString("pin", "");
        if (savedPin != null && savedPin.length() >= 4) {
            remoteServer.setSessionPin(savedPin);
        } else {
            saveRemotePin(remoteServer.getSessionPin());
        }
        if (isRemoteAutoStartEnabled()) {
            remoteServer.start();
        }
    }

    private void executeRemoteCommand(String cmd, String arg) {
        if (cmd == null) return;
        if (valetManager != null && valetManager.isActive()) {
            Toast.makeText(this, "Comando remoto bloqueado pelo Modo Manobrista", Toast.LENGTH_SHORT).show();
            return;
        }
        if ("prev".equals(cmd)) {
            handleAudioPrev();
        } else if ("play_pause".equals(cmd)) {
            handleAudioPlayPause();
        } else if ("next".equals(cmd)) {
            handleAudioNext();
        } else if ("audio_mode".equals(cmd) && !TextUtils.isEmpty(arg)) {
            mediaSlots.setAudioMode(arg);
            if (MediaSlotConfig.AUDIO_RADIO.equals(arg)) {
                if (miniWebActive || miniWebView != null) {
                    miniWebActive = false;
                    releaseMiniVideoViews();
                    renderMiniVideoSlot();
                }
                switchNwdAudioSource((byte) 4);
            } else {
                switchNwdAudioSource((byte) 0);
            }
            rebuildAudioTabs();
            updateCenterAudioWidget();
        } else if ("vol_down".equals(cmd)) {
            adjustVolume(AudioManager.ADJUST_LOWER);
        } else if ("vol_up".equals(cmd)) {
            adjustVolume(AudioManager.ADJUST_RAISE);
        } else if ("mute".equals(cmd)) {
            toggleMute();
        } else if ("yt_search".equals(cmd) && !TextUtils.isEmpty(arg)) {
            switchNwdAudioSource((byte) 0);
            String q = arg.trim();
            String url = "https://m.youtube.com/results?search_query=" + Uri.encode(q);
            mediaSlots.setWebVideo(MediaSlotConfig.VIDEO_YOUTUBE_MINI, "YouTube", url);
            miniWebActive = true;
            if (dualRightCardRef != null) switchDualRightTab(ThemeConfig.DUAL_TAB_VIDEO);
            renderMiniVideoSlot();
            Toast.makeText(this, "Remoto: buscando '" + q + "' no YouTube", Toast.LENGTH_SHORT).show();
        } else if ("launch".equals(cmd) && !TextUtils.isEmpty(arg)) {
            if ("com.lelong.k4811.radio".equals(arg)) {
                openRadioApp();
            } else {
                if ("com.regiscar.player".equals(arg)) switchNwdAudioSource((byte) 0);
                if (!appRegistry.launchPackage(arg)) {
                    Toast.makeText(this, "App não instalado: " + arg, Toast.LENGTH_SHORT).show();
                }
            }
        } else if ("home".equals(cmd)) {
            Intent h = new Intent(this, MainActivity.class);
            h.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(h);
        } else if ("cockpit".equals(cmd)) {
            startActivity(new Intent(this, CockpitActivity.class));
        } else if ("obd_demo".equals(cmd)) {
            if (obd2Manager != null) {
                if (obd2Manager.getData().demoMode) {
                    obd2Manager.disconnect();
                    Toast.makeText(this, "Remoto: Simulação OBD2 desligada", Toast.LENGTH_SHORT).show();
                } else {
                    obd2Manager.startDemoSimulation();
                    Toast.makeText(this, "Remoto: Simulação OBD2 ativada!", Toast.LENGTH_SHORT).show();
                }
            }
        } else if ("day_night".equals(cmd)) {
            themeConfig.cycleDayNightMode();
            lastAppliedVisualKey = themeConfig.getEffectiveStateKey();
            buildDashboard();
        } else if ("clear_ram".equals(cmd)) {
            triggerClearMemoryAndCache();
        } else if ("screen_off".equals(cmd)) {
            triggerScreenOff();
        }
    }

    private void refreshQrTopPill() {
        if (tvQrBtn == null) return;
        boolean on = (remoteServer != null && remoteServer.isRunning());
        if (on) {
            tvQrBtn.setText("QR • ON");
            tvQrBtn.setTextColor(palette.isLight ? Color.parseColor("#047857") : Color.parseColor("#2EE59D"));
            tvQrBtn.setBackground(makeRounded(
                    palette.isLight ? Color.parseColor("#D1FAE5") : Color.parseColor("#0F2D24"),
                    palette.isLight ? Color.parseColor("#059669") : Color.parseColor("#2EE59D"),
                    14, 1));
        } else {
            tvQrBtn.setText("QR");
            tvQrBtn.setTextColor(palette.accent);
            tvQrBtn.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 14, 1));
        }
    }

    private void openRemoteQrDialog() {
        if (remoteServer == null) initRemoteControlServer();
        if (!remoteServer.isRunning()) {
            if (!remoteServer.start()) {
                Toast.makeText(this, "Não foi possível abrir a porta " + RemoteControlServer.PORT, Toast.LENGTH_LONG).show();
                return;
            }
            refreshQrTopPill();
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(20), dp(18), dp(20), dp(18));
        root.setBackgroundColor(palette.bg);

        // Left: Crisp white padded QR Code card (ensures fast smartphone camera lock)
        LinearLayout qrBox = new LinearLayout(this);
        qrBox.setOrientation(LinearLayout.VERTICAL);
        qrBox.setGravity(Gravity.CENTER);
        qrBox.setPadding(dp(12), dp(12), dp(12), dp(12));
        qrBox.setBackground(makeRounded(Color.WHITE, palette.accent, 16, 2));
        LinearLayout.LayoutParams qbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qrBox.setLayoutParams(qbLp);

        final ImageView ivQr = new ImageView(this);
        ivQr.setLayoutParams(new LinearLayout.LayoutParams(dp(250), dp(250)));
        ivQr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qrBox.addView(ivQr);
        root.addView(qrBox);

        // Right: Instructions, live URL, status and controls
        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        icLp.leftMargin = dp(20);
        infoCol.setLayoutParams(icLp);

        TextView badge = new TextView(this);
        badge.setText("CONTROLE REMOTO PELO CELULAR");
        badge.setTextColor(palette.accent);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        badge.setTypeface(null, Typeface.BOLD);
        infoCol.addView(badge);

        TextView title = new TextView(this);
        title.setText("Escaneie o QR Code com a câmera");
        title.setTextColor(palette.textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(0, dp(4), 0, dp(8));
        infoCol.addView(title);

        TextView steps = new TextView(this);
        steps.setText("1. Conecte o celular no mesmo Wi-Fi ou Hotspot da central.\n"
                + "2. Aponte a câmera do celular para o QR Code ao lado (não precisa instalar nenhum aplicativo).\n"
                + "3. Troque músicas/rádio, ajuste volume, busque vídeos no YouTube e abra qualquer app direto do celular.");
        steps.setTextColor(palette.textSecondary);
        steps.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        steps.setLineSpacing(dp(2), 1.0f);
        infoCol.addView(steps);

        final TextView tvUrl = new TextView(this);
        tvUrl.setTextColor(palette.accent);
        tvUrl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvUrl.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvUrl.setPadding(dp(12), dp(8), dp(12), dp(8));
        tvUrl.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 10, 1));
        LinearLayout.LayoutParams urlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        urlLp.topMargin = dp(12);
        tvUrl.setLayoutParams(urlLp);
        infoCol.addView(tvUrl);

        final TextView tvStatus = new TextView(this);
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvStatus.setTypeface(null, Typeface.BOLD);
        tvStatus.setPadding(0, dp(8), 0, dp(12));
        infoCol.addView(tvStatus);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        final Button btnNewPin = makeTileBtn("Novo Código (PIN)", palette.btnBg, palette.textPrimary);
        btnNewPin.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final Button btnToggle = makeTileBtn("Desligar Servidor",
                palette.isLight ? Color.parseColor("#FEE2E2") : Color.parseColor("#2A1218"),
                palette.isLight ? Color.parseColor("#B91C1C") : Color.parseColor("#FF6B6B"));
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        tgLp.leftMargin = dp(8);
        btnToggle.setLayoutParams(tgLp);

        btnRow.addView(btnNewPin);
        btnRow.addView(btnToggle);
        infoCol.addView(btnRow);

        final Button btnAutoStart = makeTileBtn("", palette.btnBg, palette.accent);
        LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        asLp.topMargin = dp(8);
        btnAutoStart.setLayoutParams(asLp);
        infoCol.addView(btnAutoStart);

        root.addView(infoCol);

        final Runnable refreshUi = new Runnable() {
            @Override
            public void run() {
                boolean running = remoteServer.isRunning();
                boolean autoOn = isRemoteAutoStartEnabled();
                String url = remoteServer.getAccessUrl();
                tvUrl.setText(running ? url : "Servidor desligado");
                if (running) {
                    Bitmap qr = QrCodeGenerator.generateQrBitmap(url, dp(250));
                    ivQr.setImageBitmap(qr);
                    ivQr.setAlpha(1.0f);
                    tvStatus.setText("● Servidor ativo na porta " + RemoteControlServer.PORT
                            + "  •  PIN: " + remoteServer.getSessionPin()
                            + "  •  Comandos: " + remoteServer.getCommandCount());
                    tvStatus.setTextColor(palette.isLight ? Color.parseColor("#047857") : Color.parseColor("#2EE59D"));
                    btnToggle.setText("Desligar Servidor");
                } else {
                    ivQr.setAlpha(0.25f);
                    tvStatus.setText("○ Servidor desligado — toque em Ligar Servidor para reconectar");
                    tvStatus.setTextColor(palette.textSecondary);
                    btnToggle.setText("Ligar Servidor");
                }
                btnAutoStart.setText(autoOn
                        ? "✓ Auto-Ligar ao Iniciar a Central: ATIVADO (PIN salvo)"
                        : "Auto-Ligar ao Iniciar a Central: DESATIVADO");
                btnAutoStart.setTextColor(autoOn ? (palette.isLight ? Color.parseColor("#047857") : Color.parseColor("#2EE59D")) : palette.textSecondary);
                btnAutoStart.setBackground(makeRounded(
                        autoOn ? (palette.isLight ? Color.parseColor("#D1FAE5") : Color.parseColor("#0F2D24")) : palette.btnBg,
                        autoOn ? Color.parseColor("#2EE59D") : palette.cardStroke, 10, 1));
                refreshQrTopPill();
            }
        };
        refreshUi.run();

        btnNewPin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                remoteServer.regeneratePin();
                saveRemotePin(remoteServer.getSessionPin());
                if (!remoteServer.isRunning()) remoteServer.start();
                refreshUi.run();
                Toast.makeText(MainActivity.this, "Novo PIN salvo: " + remoteServer.getSessionPin(), Toast.LENGTH_SHORT).show();
            }
        });

        btnAutoStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !isRemoteAutoStartEnabled();
                setRemoteAutoStartEnabled(next);
                if (next && !remoteServer.isRunning()) remoteServer.start();
                refreshUi.run();
                Toast.makeText(MainActivity.this,
                        next ? "QR Remoto ligará automaticamente ao iniciar a central!" : "Auto-Ligar desativado",
                        Toast.LENGTH_LONG).show();
            }
        });

        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (remoteServer.isRunning()) {
                    remoteServer.stop();
                    Toast.makeText(MainActivity.this, "Controle remoto desligado", Toast.LENGTH_SHORT).show();
                } else {
                    remoteServer.start();
                    Toast.makeText(MainActivity.this, "Controle remoto ativado", Toast.LENGTH_SHORT).show();
                }
                refreshUi.run();
            }
        });

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(root)
                .setPositiveButton("Manter Ativo e Fechar", null)
                .create();
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.78f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void switchDualRightTab(String tab) {
        if (themeConfig != null) themeConfig.setDualRightTab(tab);
        boolean isVid = ThemeConfig.DUAL_TAB_VIDEO.equals(tab);
        if (dualCenterCardRef != null) dualCenterCardRef.setVisibility(isVid ? View.GONE : View.VISIBLE);
        if (dualRightCardRef != null) dualRightCardRef.setVisibility(isVid ? View.VISIBLE : View.GONE);
        int onAcc = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");
        if (btnDualAudioTab != null) {
            btnDualAudioTab.setBackground(makeRounded(!isVid ? palette.accent : palette.btnBg, !isVid ? palette.accent : palette.cardStroke, 12, 1));
            btnDualAudioTab.setTextColor(!isVid ? onAcc : palette.textPrimary);
        }
        if (btnDualVideoTab != null) {
            btnDualVideoTab.setBackground(makeRounded(isVid ? palette.accent : palette.btnBg, isVid ? palette.accent : palette.cardStroke, 12, 1));
            btnDualVideoTab.setTextColor(isVid ? onAcc : palette.textPrimary);
        }
    }

    // ---- UI Helpers ----
    private LinearLayout makeDashCard() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(dp(16), dp(14), dp(16), dp(14));
        ll.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 18, 2));
        return ll;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private TextView makeTopPill(String text, int bgColor, int fgColor) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(fgColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(12), dp(6), dp(12), dp(6));
        tv.setBackground(makeRounded(bgColor, palette.cardStroke, 14, 1));
        return tv;
    }

    private Button makeTileBtn(String text, int bgColor, int fgColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fgColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(null, Typeface.BOLD);
        b.setBackground(makeRounded(bgColor, palette.cardStroke, 12, 1));
        return b;
    }

    private GradientDrawable makeRounded(int fillColor, int strokeColor, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) gd.setStroke(dp(strokeDp), strokeColor);
        return gd;
    }

    private void addMarginStart(View v, int dpVal) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(dpVal);
        v.setLayoutParams(lp);
    }

    // =========================================================================
    // VALET MODE (MODO MANOBRISTA — FULLSCREEN PIN LOCK & CAMERA-ONLY ACCESS)
    // =========================================================================
    private void refreshValetTopPill() {
        if (tvValetBtn == null || valetManager == null) return;
        if (valetManager.hasPin()) {
            tvValetBtn.setText("Manob.");
            tvValetBtn.setTextColor(palette.isLight ? Color.parseColor("#B45309") : Color.parseColor("#FF9F1C"));
            tvValetBtn.setBackground(makeRounded(
                    palette.isLight ? Color.parseColor("#FEF3C7") : Color.parseColor("#2A2110"),
                    Color.parseColor("#FF9F1C"), 14, 1));
        } else {
            tvValetBtn.setText("Manob.");
            tvValetBtn.setTextColor(palette.textSecondary);
            tvValetBtn.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 14, 1));
        }
    }

    private void onValetTopButtonClicked() {
        if (valetManager == null) return;
        if (!valetManager.hasPin()) {
            Toast.makeText(this, "Defina primeiro sua senha PIN de Manobrista em Sistema & Temas.", Toast.LENGTH_LONG).show();
            openConfigScreen(ConfigActivity.TAB_SYSTEM);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Ativar Modo Manobrista?")
                .setMessage("Bloquear a central agora com sua senha PIN?\n\n• Apps, rádio, música, volume e configurações ficam bloqueados.\n• Apenas a Câmera de Ré / 360 continua permitida para estacionar.")
                .setPositiveButton("BLOQUEAR AGORA", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        activateValetModeNow();
                    }
                })
                .setNegativeButton("Configurar Senha", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        openConfigScreen(ConfigActivity.TAB_SYSTEM);
                    }
                })
                .setNeutralButton("Cancelar", null)
                .show();
    }

    private void activateValetModeNow() {
        if (valetManager == null || !valetManager.activate()) return;
        valetPinBuffer.setLength(0);
        if (valetManager.isMuteAudioEnabled()) {
            enforceValetMute(true);
        }
        syncValetLockOverlay();
        Toast.makeText(this, "Modo Manobrista ATIVADO", Toast.LENGTH_SHORT).show();
    }

    private void enforceValetMute(boolean mute) {
        if (mute) {
            valetMutedByLock = true;
            nwdIsMuted = true;
            // Pause any active media player
            try {
                MediaMonitorService.sendMediaCommand(this, mediaSlots != null ? mediaSlots.getPreferredAudioPackage() : "", KeyEvent.KEYCODE_MEDIA_PAUSE);
            } catch (Exception ignored) {}
            try {
                sendRegisCarPlayerCommand("com.regiscar.player.ACTION_PAUSE");
            } catch (Exception ignored) {}
        } else {
            if (!valetMutedByLock) return;
            valetMutedByLock = false;
            nwdIsMuted = false;
        }
        try {
            Intent nwd = new Intent("com.nwd.action.ACTION_SET_MUTE");
            nwd.putExtra("extra_mute", mute);
            sendBroadcast(nwd);
        } catch (Exception ignored) {}
        if (audioManager != null) {
            try {
                if (Build.VERSION.SDK_INT >= 23) {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            mute ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, 0);
                } else {
                    audioManager.setStreamMute(AudioManager.STREAM_MUSIC, mute);
                }
            } catch (Exception ignored) {}
        }
        updateVolumeLabel();
    }

    private FrameLayout buildValetOverlay() {
        FrameLayout ov = new FrameLayout(this);
        ov.setBackgroundColor(Color.parseColor("#FA070B12"));
        ov.setClickable(true);
        ov.setFocusable(true);
        ov.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        boolean isPortValet = ScreenOrientationHelper.isPortrait(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(isPortValet ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(isPortValet ? 16 : 28), dp(isPortValet ? 16 : 22), dp(isPortValet ? 16 : 28), dp(isPortValet ? 16 : 22));
        row.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- LEFT/TOP PANEL: Status + Vehicle + Reverse Camera Button ----
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_VERTICAL);
        left.setBackground(makeRounded(Color.parseColor("#111824"), Color.parseColor("#FF9F1C"), 18, 2));
        left.setPadding(dp(isPortValet ? 18 : 26), dp(isPortValet ? 16 : 24), dp(isPortValet ? 18 : 26), dp(isPortValet ? 16 : 24));
        LinearLayout.LayoutParams llp = isPortValet
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 44f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 54f);
        if (isPortValet) llp.bottomMargin = dp(12);
        else llp.rightMargin = dp(18);
        left.setLayoutParams(llp);

        TextView badge = new TextView(this);
        badge.setText("PROTEÇÃO ATIVA  •  VALET MODE");
        badge.setTextColor(Color.parseColor("#0A0E14"));
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setPadding(dp(12), dp(5), dp(12), dp(5));
        badge.setBackground(makeRounded(Color.parseColor("#FF9F1C"), Color.parseColor("#FF9F1C"), 14, 0));
        LinearLayout.LayoutParams bdgLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bdgLp.bottomMargin = dp(12);
        badge.setLayoutParams(bdgLp);
        left.addView(badge);

        TextView title = new TextView(this);
        title.setText("MODO MANOBRISTA ATIVO");
        title.setTextColor(Color.parseColor("#F2F7FF"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setTypeface(null, Typeface.BOLD);
        left.addView(title);

        tvValetCarMeta = new TextView(this);
        tvValetCarMeta.setTextColor(Color.parseColor("#00D4FF"));
        tvValetCarMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvValetCarMeta.setTypeface(null, Typeface.BOLD);
        tvValetCarMeta.setPadding(0, dp(6), 0, dp(4));
        left.addView(tvValetCarMeta);

        tvValetClock = new TextView(this);
        tvValetClock.setTextColor(Color.parseColor("#8CA0B8"));
        tvValetClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tvValetClock.setPadding(0, 0, 0, dp(16));
        left.addView(tvValetClock);

        TextView rules = new TextView(this);
        rules.setText(
                "Central multimídia bloqueada pelo proprietário:\n"
                        + "• Aplicativos, rádio, músicas, volume e configurações desativados.\n"
                        + "• Comandos de volante e controle remoto QR bloqueados.\n"
                        + "• Apenas a Câmera de Ré / 360 permanece disponível para manobras.");
        rules.setTextColor(Color.parseColor("#CBD5E1"));
        rules.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        rules.setLineSpacing(dp(5), 1f);
        rules.setBackground(makeRounded(Color.parseColor("#0B1019"), Color.parseColor("#243347"), 12, 1));
        rules.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(14);
        rules.setLayoutParams(rlp);
        left.addView(rules);

        tvValetLiveStats = new TextView(this);
        tvValetLiveStats.setTextColor(Color.parseColor("#8CA0B8"));
        tvValetLiveStats.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvValetLiveStats.setPadding(dp(4), 0, 0, dp(14));
        left.addView(tvValetLiveStats);

        btnValetRevCam = new TextView(this);
        btnValetRevCam.setText("ABRIR CÂMERA DE RÉ / 360");
        btnValetRevCam.setTextColor(Color.parseColor("#06202A"));
        btnValetRevCam.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btnValetRevCam.setTypeface(null, Typeface.BOLD);
        btnValetRevCam.setGravity(Gravity.CENTER);
        btnValetRevCam.setBackground(makeRounded(Color.parseColor("#00D4FF"), Color.parseColor("#00D4FF"), 12, 0));
        btnValetRevCam.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        btnValetRevCam.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openReverseCameraDuringValet(); }
        });
        left.addView(btnValetRevCam);
        row.addView(left);

        // ---- RIGHT/BOTTOM PANEL: PIN Unlock Keypad ----
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setBackground(makeRounded(Color.parseColor("#111824"), Color.parseColor("#243347"), 18, 1));
        right.setPadding(dp(isPortValet ? 16 : 22), dp(isPortValet ? 14 : 18), dp(isPortValet ? 16 : 22), dp(isPortValet ? 14 : 18));
        right.setLayoutParams(isPortValet
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 56f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 46f));

        TextView pinHdr = new TextView(this);
        pinHdr.setText("Desbloquear Central (Senha PIN)");
        pinHdr.setTextColor(Color.parseColor("#F2F7FF"));
        pinHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        pinHdr.setTypeface(null, Typeface.BOLD);
        pinHdr.setGravity(Gravity.CENTER);
        right.addView(pinHdr);

        tvValetPinDots = new TextView(this);
        tvValetPinDots.setText("Digite sua senha PIN");
        tvValetPinDots.setTextColor(Color.parseColor("#8CA0B8"));
        tvValetPinDots.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tvValetPinDots.setTypeface(null, Typeface.BOLD);
        tvValetPinDots.setGravity(Gravity.CENTER);
        tvValetPinDots.setBackground(makeRounded(Color.parseColor("#090D14"), Color.parseColor("#243347"), 12, 1));
        LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
        pdLp.topMargin = dp(10);
        pdLp.bottomMargin = dp(6);
        tvValetPinDots.setLayoutParams(pdLp);
        right.addView(tvValetPinDots);

        tvValetFeedback = new TextView(this);
        tvValetFeedback.setText("Somente o proprietário pode liberar o acesso");
        tvValetFeedback.setTextColor(Color.parseColor("#8CA0B8"));
        tvValetFeedback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvValetFeedback.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.bottomMargin = dp(10);
        tvValetFeedback.setLayoutParams(fbLp);
        right.addView(tvValetFeedback);

        String[][] keys = new String[][]{
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"Limpar", "0", "⌫"}
        };
        LinearLayout padBox = new LinearLayout(this);
        padBox.setOrientation(LinearLayout.VERTICAL);
        padBox.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        for (int r = 0; r < 4; r++) {
            LinearLayout kr = new LinearLayout(this);
            kr.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (r < 3) klp.bottomMargin = dp(8);
            kr.setLayoutParams(klp);
            for (int c = 0; c < 3; c++) {
                final String k = keys[r][c];
                TextView btn = new TextView(this);
                btn.setText(k);
                btn.setTextColor("Limpar".equals(k) ? Color.parseColor("#FF9F1C") : Color.parseColor("#F2F7FF"));
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, "Limpar".equals(k) ? 14 : 22);
                btn.setTypeface(null, Typeface.BOLD);
                btn.setGravity(Gravity.CENTER);
                btn.setBackground(makeRounded(Color.parseColor("#1B2635"), Color.parseColor("#2A3B52"), 12, 1));
                LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c < 2) kp.rightMargin = dp(8);
                btn.setLayoutParams(kp);
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { onValetKeyPressed(k); }
                });
                kr.addView(btn);
            }
            padBox.addView(kr);
        }
        right.addView(padBox);

        TextView btnUnlock = new TextView(this);
        btnUnlock.setText("DESBLOQUEAR CENTRAL");
        btnUnlock.setTextColor(Color.parseColor("#062619"));
        btnUnlock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btnUnlock.setTypeface(null, Typeface.BOLD);
        btnUnlock.setGravity(Gravity.CENTER);
        btnUnlock.setBackground(makeRounded(Color.parseColor("#2EE59D"), Color.parseColor("#2EE59D"), 12, 0));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        ulp.topMargin = dp(10);
        btnUnlock.setLayoutParams(ulp);
        btnUnlock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { attemptValetUnlock(); }
        });
        right.addView(btnUnlock);

        row.addView(right);
        ov.addView(row);
        return ov;
    }

    private void syncValetLockOverlay() {
        if (valetOverlay == null || valetManager == null) return;
        boolean active = valetManager.isActive();
        valetOverlay.setVisibility(active ? View.VISIBLE : View.GONE);
        if (!active) return;

        if (valetManager.isMuteAudioEnabled() && !nwdIsMuted) {
            enforceValetMute(true);
        }
        if (tvValetCarMeta != null && tripStore != null) {
            TripComputerStore.VehicleProfile vp = tripStore.loadVehicle();
            String model = TextUtils.isEmpty(vp.model) ? "Veículo Protegido" : vp.model;
            String plate = TextUtils.isEmpty(vp.plate) ? "" : ("  •  Placa " + vp.plate.toUpperCase(Locale.US));
            tvValetCarMeta.setText(model + plate);
        }
        if (btnValetRevCam != null) {
            btnValetRevCam.setVisibility(valetManager.isAllowReverseCamEnabled() ? View.VISIBLE : View.GONE);
        }
        refreshValetPinDisplay();
        refreshValetStatsText();
        refreshValetLockoutFeedback();
    }

    private void refreshValetStatsText() {
        if (tvValetLiveStats == null || valetManager == null || !valetManager.isActive()) return;
        String startStr = new SimpleDateFormat("HH:mm", new Locale("pt", "BR"))
                .format(new Date(valetManager.getSessionStartMs()));
        tvValetLiveStats.setText(String.format(new Locale("pt", "BR"),
                "Ativado às %s  •  Distância: %.2f km  •  Vel. máx: %d km/h  •  Tentativas erradas: %d",
                startStr, valetManager.getSessionDistanceKm(), valetManager.getSessionMaxSpeedKmh(),
                valetManager.getFailedAttemptsTotal()));
    }

    private void refreshValetLockoutFeedback() {
        if (tvValetFeedback == null || valetManager == null) return;
        int rem = valetManager.getLockoutRemainingSec();
        if (rem > 0) {
            tvValetFeedback.setText("Muitas tentativas incorretas! Aguarde " + rem + "s...");
            tvValetFeedback.setTextColor(Color.parseColor("#FF5252"));
        }
    }

    private void refreshValetPinDisplay() {
        if (tvValetPinDots == null) return;
        if (valetPinBuffer.length() == 0) {
            tvValetPinDots.setText("Digite sua senha PIN");
            tvValetPinDots.setTextColor(Color.parseColor("#64748B"));
        } else {
            StringBuilder dots = new StringBuilder();
            for (int i = 0; i < valetPinBuffer.length(); i++) {
                if (i > 0) dots.append("  ");
                dots.append("●");
            }
            tvValetPinDots.setText(dots.toString());
            tvValetPinDots.setTextColor(Color.parseColor("#00D4FF"));
        }
    }

    private void onValetKeyPressed(String key) {
        if (valetManager == null) return;
        int rem = valetManager.getLockoutRemainingSec();
        if (rem > 0) {
            refreshValetLockoutFeedback();
            return;
        }
        if ("Limpar".equals(key)) {
            valetPinBuffer.setLength(0);
        } else if ("⌫".equals(key)) {
            if (valetPinBuffer.length() > 0) valetPinBuffer.deleteCharAt(valetPinBuffer.length() - 1);
        } else if (valetPinBuffer.length() < 8) {
            valetPinBuffer.append(key);
        }
        refreshValetPinDisplay();
        if (tvValetFeedback != null) {
            tvValetFeedback.setText("Toque em DESBLOQUEAR CENTRAL para confirmar");
            tvValetFeedback.setTextColor(Color.parseColor("#8CA0B8"));
        }
    }

    private void attemptValetUnlock() {
        if (valetManager == null) return;
        int rem = valetManager.getLockoutRemainingSec();
        if (rem > 0) {
            refreshValetLockoutFeedback();
            return;
        }
        String typed = valetPinBuffer.toString();
        if (typed.length() < 4) {
            if (tvValetFeedback != null) {
                tvValetFeedback.setText("Digite pelo menos 4 dígitos da senha PIN");
                tvValetFeedback.setTextColor(Color.parseColor("#FF9F1C"));
            }
            return;
        }
        if (valetManager.verifyPin(typed)) {
            valetPinBuffer.setLength(0);
            ValetModeManager.SessionReport rep = valetManager.deactivateWithReport();
            enforceValetMute(false);
            if (valetOverlay != null) valetOverlay.setVisibility(View.GONE);
            refreshValetTopPill();
            showValetUnlockReportDialog(rep);
        } else {
            valetPinBuffer.setLength(0);
            refreshValetPinDisplay();
            int totalErr = valetManager.recordFailedAttempt();
            refreshValetStatsText();
            int lockRem = valetManager.getLockoutRemainingSec();
            if (tvValetFeedback != null) {
                if (lockRem > 0) {
                    tvValetFeedback.setText("Senha incorreta! Bloqueio temporário por " + lockRem + "s.");
                } else {
                    tvValetFeedback.setText("Senha incorreta! Tentativa #" + totalErr + " registrada.");
                }
                tvValetFeedback.setTextColor(Color.parseColor("#FF5252"));
            }
        }
    }

    private void showValetUnlockReportDialog(ValetModeManager.SessionReport rep) {
        if (rep == null) return;
        boolean alert = rep.maxSpeedKmh >= ValetModeManager.SPEED_WARNING_KMH || rep.failedAttempts > 0;
        StringBuilder msg = new StringBuilder();
        msg.append("Central desbloqueada com sucesso!\n\n");
        msg.append("• Duração do bloqueio: ").append(ValetModeManager.formatDuration(rep.durationSec)).append("\n");
        msg.append("• Distância percorrida: ").append(String.format(new Locale("pt", "BR"), "%.2f km", rep.distanceKm)).append("\n");
        msg.append("• Velocidade máxima: ").append(rep.maxSpeedKmh).append(" km/h");
        if (rep.maxSpeedKmh >= ValetModeManager.SPEED_WARNING_KMH) {
            msg.append("  ⚠ ACIMA DE ").append(ValetModeManager.SPEED_WARNING_KMH).append(" KM/H!");
        }
        msg.append("\n• Tentativas de senha erradas: ").append(rep.failedAttempts);
        new AlertDialog.Builder(this)
                .setTitle(alert ? "⚠ Relatório do Modo Manobrista" : "✓ Modo Manobrista Encerrado")
                .setMessage(msg.toString())
                .setPositiveButton("OK", null)
                .show();
    }

    private void openReverseCameraDuringValet() {
        if (valetManager == null || !valetManager.isAllowReverseCamEnabled()) return;
        valetReturningFromCamera = true;
        boolean launched = false;
        if (appRegistry != null && appRegistry.isInstalled("com.regiscar.cam360")) {
            launchRegisCar360ForReverse();
            launched = true;
        } else if (appRegistry != null) {
            launched = appRegistry.launchPackage("com.ivicar.avm", "com.nwd.avm", "com.nwd.backcar");
        }
        if (!launched) {
            try {
                sendBroadcast(new Intent("com.nwd.action.360.activity.in"));
                Toast.makeText(this, "Engate a marcha ré ou verifique o app de câmera 360.", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
            valetReturningFromCamera = false;
        }
    }

    // =========================================================================
    // BOOT / ACC-ON GUARD (KEEP REGISCAR LAUNCHER IN FRONT OVER OEM RADIO)
    // =========================================================================
    private boolean isBootGuardWindowActive() {
        return automationManager != null
                && automationManager.isBootKeepLauncherEnabled()
                && bootGuardUntilElapsedMs > SystemClock.elapsedRealtime();
    }

    private void startBootAccGuardWindow(String reason) {
        if (automationManager == null || !automationManager.isBootKeepLauncherEnabled()) return;
        int durSec = automationManager.getBootGuardDurationSec();
        bootGuardUntilElapsedMs = SystemClock.elapsedRealtime() + (durSec * 1000L);
        automationManager.recordBootAccTrigger(reason == null ? "ACC_ON" : reason);
        uiHandler.removeCallbacks(bootGuardReassertTask);

        int[] checksMs = new int[]{700, 1800, 3200, 5000, 7500, 10500};
        for (int delay : checksMs) {
            if (delay < durSec * 1000) {
                uiHandler.postDelayed(bootGuardReassertTask, delay);
            }
        }
    }

    private void enforceBootKeepLauncherIfNeeded() {
        if (!isBootGuardWindowActive()) return;
        if (nwdReverseActive) return;
        if (mainActivityInForeground) return;
        if (OnboardingWizardActivity.isWizardForeground) return;
        if (AppRegistry.isRecentUserLaunch(9000L)) return;

        // Pull REGISCAR Launcher explicitly back to foreground WITHOUT stopping hardware FM audio!
        try {
            Intent home = new Intent(this, MainActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(home);
        } catch (Exception ignored) {}
    }

    private static boolean isAccOnExtra(Intent intent) {
        if (intent == null || intent.getExtras() == null) return true;
        Object raw = intent.getExtras().get("extra_acc_state");
        if (raw == null) raw = intent.getExtras().get("state");
        if (raw == null) raw = intent.getExtras().get("acc");
        if (raw == null) return true;
        if (raw instanceof Boolean) return (Boolean) raw;
        if (raw instanceof Number) return ((Number) raw).intValue() != 0;
        String s = String.valueOf(raw).trim();
        return "1".equals(s) || "true".equalsIgnoreCase(s) || "on".equalsIgnoreCase(s);
    }

    // =========================================================================
    // 1-TAP DRIVER PROFILES + SUITE APPS INSTALLER PROMPT + INSTALLATION SYNC
    // =========================================================================
    private void refreshDriverTopPill() {
        if (driverProfilePill == null || driverProfileManager == null) return;
        driverProfilePill.removeAllViews();
        DriverProfileManager.DriverProfile active = driverProfileManager.getActiveProfile();
        Bitmap av = driverProfileManager.loadDriverPhotoCircular(active, dp(20));
        if (av != null) {
            ImageView iv = new ImageView(this);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(20), dp(20));
            ilp.rightMargin = dp(6);
            iv.setLayoutParams(ilp);
            iv.setImageBitmap(av);
            driverProfilePill.addView(iv);
        }
        TextView tv = new TextView(this);
        String nm = active != null ? active.name : "Perfil";
        if (nm.length() > 12) nm = nm.substring(0, 12);
        tv.setText((av == null ? "👤 " : "") + nm);
        tv.setTextColor(Color.parseColor("#2EE59D"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setSingleLine(true);
        FontStyleManager.markAsTopBarItem(tv);
        driverProfilePill.addView(tv);
    }

    private void openQuickDriverProfileDialog() {
        if (driverProfileManager == null) return;
        final List<DriverProfileManager.DriverProfile> all = driverProfileManager.getAllProfiles();
        final String activeId = driverProfileManager.getActiveProfileId();

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));
        root.setBackgroundColor(palette.bg);
        sv.addView(root);

        TextView sub = new TextView(this);
        sub.setText("Toque em um motorista para trocar carro, tema, fontes, atalhos do dock e rádios favoritas em 1 toque:");
        sub.setTextColor(palette.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setPadding(0, 0, 0, dp(10));
        root.addView(sub);

        final AlertDialog[] dlgRef = new AlertDialog[1];
        for (final DriverProfileManager.DriverProfile prof : all) {
            boolean isAct = prof.id.equals(activeId);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(makeRounded(
                    isAct ? Color.parseColor("#0F2D24") : palette.cardBg,
                    isAct ? Color.parseColor("#2EE59D") : palette.cardStroke,
                    12, isAct ? 2 : 1));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(8);
            row.setLayoutParams(rlp);

            Bitmap av = driverProfileManager.loadDriverPhotoCircular(prof, dp(48));
            if (av != null) {
                ImageView iv = new ImageView(this);
                iv.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
                iv.setImageBitmap(av);
                row.addView(iv);
            } else {
                TextView ph = new TextView(this);
                ph.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
                ph.setGravity(Gravity.CENTER);
                ph.setText("👤");
                ph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
                ph.setBackground(makeRounded(palette.btnBg, isAct ? Color.parseColor("#2EE59D") : palette.cardStroke, 24, 1));
                row.addView(ph);
            }

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = dp(12);
            col.setLayoutParams(clp);

            TextView t1 = new TextView(this);
            t1.setText(prof.name + (isAct ? "  ✓ ATIVO" : ""));
            t1.setTextColor(isAct ? Color.parseColor("#2EE59D") : palette.textPrimary);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            t1.setTypeface(null, Typeface.BOLD);
            col.addView(t1);

            TextView t2 = new TextView(this);
            t2.setText(driverProfileManager.describeProfile(prof));
            t2.setTextColor(palette.textSecondary);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            col.addView(t2);
            row.addView(col);

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    DriverProfileManager.DriverProfile activated = driverProfileManager.switchToProfile(prof.id);
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    lastAppliedVisualKey = themeConfig.getEffectiveStateKey();
                    lastAppliedFontKey = fontStyleManager.getStateSignature();
        audioVisualizerMode = getSharedPreferences("regis_launcher_prefs", MODE_PRIVATE)
                .getBoolean("audio_visualizer_mode", false);
                    buildDashboard();
                    Toast.makeText(MainActivity.this, "Perfil ativado: " + activated.name, Toast.LENGTH_SHORT).show();
                    if (voiceAssistant != null && voiceAssistant.isEnabled()) {
                        voiceAssistant.speakNow("Perfil " + activated.name + " ativado.", true);
                    }
                }
            });
            root.addView(row);
        }

        if (fontStyleManager != null) {
            fontStyleManager.applyToTree(root, palette != null && palette.isLight);
        }

        dlgRef[0] = new AlertDialog.Builder(this)
                .setTitle("👤 Perfis de Motorista (1 Toque)")
                .setView(sv)
                .setPositiveButton("Cadastrar / Editar Perfil", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        openConfigScreen(ConfigActivity.TAB_DRIVER_PROFILE);
                    }
                })
                .setNegativeButton("Fechar", null)
                .create();
        dlgRef[0].show();
    }

    private void showSuiteAppsInstallPromptIfNeeded() {
        if (suitePromptCheckedThisSession || isFinishing()) return;
        suitePromptCheckedThisSession = true;
        if (valetManager != null && valetManager.isActive()) return;

        final android.content.SharedPreferences sp = getSharedPreferences("regiscar_onboarding", MODE_PRIVATE);
        if (sp.getBoolean("suite_prompt_dismissed", false)) return;

        final List<UpdateManager.AppTarget> missing = new ArrayList<>();
        UpdateManager.AppTarget[] companions = new UpdateManager.AppTarget[]{
                UpdateManager.TARGET_RADIO,
                UpdateManager.TARGET_PLAYER,
                UpdateManager.TARGET_CAM360,
                UpdateManager.TARGET_FONE,
                UpdateManager.TARGET_BOOT
        };
        for (UpdateManager.AppTarget t : companions) {
            if (appRegistry != null && !appRegistry.isInstalled(t.packageName)) {
                missing.add(t);
            }
        }
        if (missing.isEmpty()) return;

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));
        root.setBackgroundColor(palette.bg);
        sv.addView(root);

        TextView intro = new TextView(this);
        intro.setText("Bem-vindo à REGISCAR Launcher! Detectamos que " + missing.size()
                + " aplicativo(s) complementar(es) do ecossistema REGISCAR ainda não estão instalados nesta central. Deseja instalar agora?");
        intro.setTextColor(palette.textPrimary);
        intro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        intro.setPadding(0, 0, 0, dp(10));
        root.addView(intro);

        final TextView tvDlStatus = new TextView(this);
        tvDlStatus.setTextColor(palette.accent);
        tvDlStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvDlStatus.setVisibility(View.GONE);
        root.addView(tvDlStatus);

        final ProgressBar pbDl = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbDl.setMax(100);
        pbDl.setVisibility(View.GONE);
        root.addView(pbDl);

        for (final UpdateManager.AppTarget t : companions) {
            boolean installed = appRegistry != null && appRegistry.isInstalled(t.packageName);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(makeRounded(palette.cardBg, installed ? Color.parseColor("#2EE59D") : palette.cardStroke, 10, 1));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(8);
            row.setLayoutParams(rlp);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView t1 = new TextView(this);
            t1.setText(t.displayName);
            t1.setTextColor(palette.textPrimary);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            t1.setTypeface(null, Typeface.BOLD);
            info.addView(t1);

            TextView t2 = new TextView(this);
            t2.setText(describeSuiteApp(t.id));
            t2.setTextColor(palette.textSecondary);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            info.addView(t2);
            row.addView(info);

            if (installed) {
                TextView ok = new TextView(this);
                ok.setText("✓ Instalado");
                ok.setTextColor(Color.parseColor("#2EE59D"));
                ok.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                ok.setTypeface(null, Typeface.BOLD);
                ok.setPadding(dp(8), dp(4), dp(4), dp(4));
                row.addView(ok);
            } else {
                Button bInst = makeCompactBtn("⬇ Instalar", palette.accent, palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14"));
                bInst.setLayoutParams(new LinearLayout.LayoutParams(dp(100), dp(36)));
                bInst.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        pbDl.setVisibility(View.VISIBLE);
                        pbDl.setProgress(0);
                        tvDlStatus.setVisibility(View.VISIBLE);
                        tvDlStatus.setText("Buscando última versão de " + t.displayName + " no GitHub...");
                        bg.execute(new Runnable() {
                            @Override public void run() {
                                List<UpdateManager.ReleaseInfo> rels = updateManager.fetchReleasesForTarget(t);
                                if (rels == null || rels.isEmpty()) {
                                    uiHandler.post(new Runnable() {
                                        @Override public void run() {
                                            pbDl.setVisibility(View.GONE);
                                            tvDlStatus.setText("Sem conexão com o GitHub para " + t.displayName + ". Tente pela aba Atualizar.");
                                        }
                                    });
                                    return;
                                }
                                final UpdateManager.ReleaseInfo latest = rels.get(0);
                                final File apk = updateManager.downloadApk(latest, new UpdateManager.DownloadProgressListener() {
                                    @Override public void onProgress(final int pct, long dl, long tot) {
                                        uiHandler.post(new Runnable() {
                                            @Override public void run() {
                                                if (pct >= 0) pbDl.setProgress(pct);
                                                tvDlStatus.setText("Baixando " + t.displayName + " " + latest.tagName + " (" + Math.max(0, pct) + "%)...");
                                            }
                                        });
                                    }
                                });
                                uiHandler.post(new Runnable() {
                                    @Override public void run() {
                                        pbDl.setVisibility(View.GONE);
                                        if (apk == null) {
                                            tvDlStatus.setText("Erro ao baixar " + t.displayName + ": " + updateManager.getLastError());
                                            return;
                                        }
                                        tvDlStatus.setText("Download pronto! Abrindo instalador de " + t.displayName + "...");
                                        if (!updateManager.canInstallPackages(MainActivity.this)) {
                                            Toast.makeText(MainActivity.this, "Ative 'Permitir desta fonte' e toque em Instalar novamente.", Toast.LENGTH_LONG).show();
                                            updateManager.openUnknownSourcesSettings(MainActivity.this);
                                        } else {
                                            updateManager.launchApkInstaller(MainActivity.this, apk);
                                        }
                                    }
                                });
                            }
                        });
                    }
                });
                row.addView(bInst);
            }
            root.addView(row);
        }

        new AlertDialog.Builder(this)
                .setTitle("Instalar Aplicativos do Sistema REGISCAR?")
                .setView(sv)
                .setPositiveButton("Abrir Central de Apps", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        openConfigScreen(ConfigActivity.TAB_UPDATES);
                    }
                })
                .setNeutralButton("Lembrar Depois", null)
                .setNegativeButton("Não Perguntar Mais", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        sp.edit().putBoolean("suite_prompt_dismissed", true).apply();
                    }
                })
                .show();
    }

    private static String describeSuiteApp(String id) {
        if ("radio".equals(id)) return "Rádio FM/AM com logomarcas automáticas + Web Rádio Brasil";
        if ("player".equals(id)) return "Player MP3/USB por pastas com capas e letras online";
        if ("cam360".equals(id)) return "Câmeras 360° + carro 3D sincronizado com a Garagem";
        if ("fone".equals(id)) return "Telefone Bluetooth com discador, contatos e histórico";
        if ("boot".equals(id)) return "Resgate de emergência e seletor rápido de tema padrão da central";
        return "Aplicativo oficial do ecossistema REGISCAR";
    }

    private void syncInstallationOnStartupAsync() {
        if (communityManager == null) return;
        bg.execute(new Runnable() {
            @Override public void run() {
                String drv = driverProfileManager != null ? driverProfileManager.getActiveProfile().name : "";
                String veh = "";
                if (tripStore != null) {
                    TripComputerStore.VehicleProfile vp = tripStore.loadVehicle();
                    if (vp != null && !TextUtils.isEmpty(vp.model)) {
                        veh = vp.model + (!TextUtils.isEmpty(vp.year) ? (" " + vp.year) : "");
                    }
                }
                if (TextUtils.isEmpty(veh) && carCatalog != null) {
                    CarCatalog.CarModel cm = carCatalog.getSelectedCar();
                    if (cm != null) veh = cm.name;
                }
                String ver = updateManager != null ? ("v" + updateManager.getInstalledVersionName()) : "v3.23.0";
                String scr = ScreenOrientationHelper.isPortrait(MainActivity.this) ? "Vertical (Tesla)" : "Horizontal";
                StringBuilder apps = new StringBuilder("Launcher");
                if (appRegistry != null) {
                    if (appRegistry.isInstalled("com.lelong.k4811.radio")) apps.append(", Rádio");
                    if (appRegistry.isInstalled("com.regiscar.player")) apps.append(", Player");
                    if (appRegistry.isInstalled("com.regiscar.cam360")) apps.append(", 360");
                    if (appRegistry.isInstalled("com.regiscar.fone")) apps.append(", Fone");
                }
                communityManager.syncInstallationIfChanged(drv, veh, ver, scr, apps.toString(), false);
            }
        });
    }

    private void toggleAudioEqualizerMode() {
        audioVisualizerMode = !audioVisualizerMode;
        getSharedPreferences("regis_launcher_prefs", MODE_PRIVATE)
                .edit().putBoolean("audio_visualizer_mode", audioVisualizerMode).apply();
        if (audioVisualizerMode && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            try {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 205);
            } catch (Exception ignored) {}
        }
        syncAudioEqualizerVisibility();
    }

    private void syncAudioEqualizerVisibility() {
        if (nowPlayingRow == null || audioEqOverlay == null) return;
        boolean isRadio = mediaSlots == null || MediaSlotConfig.AUDIO_RADIO.equals(mediaSlots.getAudioMode());
        if (audioVisualizerMode) {
            nowPlayingRow.setVisibility(View.GONE);
            audioEqOverlay.setVisibility(View.VISIBLE);
            if (audioEqualizerView != null) {
                audioEqualizerView.start();
            }
            if (btnEqToggle != null) {
                btnEqToggle.setText(isRadio ? "Ícones" : "Capa");
                btnEqToggle.setTextColor(Color.parseColor("#0A0E14"));
                btnEqToggle.setBackground(makeRounded(Color.parseColor("#2EE59D"), Color.parseColor("#2EE59D"), 10, 1));
            }
        } else {
            audioEqOverlay.setVisibility(View.GONE);
            nowPlayingRow.setVisibility(View.VISIBLE);
            if (audioEqualizerView != null) {
                audioEqualizerView.stop();
            }
            if (btnEqToggle != null) {
                btnEqToggle.setText("Equaliz.");
                btnEqToggle.setTextColor(Color.parseColor("#2EE59D"));
                btnEqToggle.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 10, 1));
            }
        }
    }

    private void syncAudioEqualizerOverlayInfo(String title, String artistOrSub, boolean isPlaying, boolean isHardwareRadio) {
        if (tvEqTitle != null) {
            tvEqTitle.setText(TextUtils.isEmpty(title) ? "Áudio REGISCAR" : title);
        }
        if (tvEqArtist != null) {
            String baseSub = TextUtils.isEmpty(artistOrSub) ? "" : artistOrSub;
            String badge = (audioEqualizerView != null && audioEqualizerView.isReceivingRealFft())
                    ? "● FFT AO VIVO" : (nwdIsMuted ? "🔇 MUDO" : "♪ EQUALIZADOR");
            tvEqArtist.setText(baseSub.isEmpty() ? badge : (baseSub + "  •  " + badge));
        }
        if (audioEqualizerView != null) {
            boolean sysMusic = (audioManager != null && audioManager.isMusicActive());
            audioEqualizerView.setAudioState(isPlaying || sysMusic || rpPlaying, nwdIsMuted, isHardwareRadio);
            if (SkinConfig.isPioneerDolphin(this) || SkinConfig.isGaragemViva(this)) {
                audioEqualizerView.start();
            }
        }
        if (btnEqToggle != null && audioVisualizerMode) {
            btnEqToggle.setText(isHardwareRadio ? "Ícones" : "Capa");
        }
    }

    private void updateAudioEqStateOnly() {
        if (audioEqualizerView == null || mediaSlots == null) return;
        boolean isRadio = MediaSlotConfig.AUDIO_RADIO.equals(mediaSlots.getAudioMode());
        boolean sysMusic = (audioManager != null && audioManager.isMusicActive());
        boolean sessionPlaying = false;
        try {
            MediaMonitorService.NowPlaying np = MediaMonitorService.querySession(this, "");
            sessionPlaying = (np != null && np.isPlaying);
        } catch (Throwable ignored) {}
        audioEqualizerView.setAudioState(isRadio || rpPlaying || sysMusic || sessionPlaying, nwdIsMuted, isRadio);
        if (SkinConfig.isPioneerDolphin(this)) {
            audioEqualizerView.start();
        }
    }

    private int dp(int val) { return Math.round(val * getResources().getDisplayMetrics().density); }
}
