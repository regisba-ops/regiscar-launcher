package com.regiscar.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Fullscreen Highway / Road Trip Cockpit Mode (1280x720 landscape):
 * Giant speedometer + animated Garage car highway + live OBD2 telemetry (RPM, Engine Temp, Battery, Load)
 * + GPS compass/altitude + live road-trip odometer/timer + distraction-free audio & volume strip.
 */
public class CockpitActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());

    private ThemeConfig themeConfig;
    private ThemeConfig.ThemePalette palette;
    private CarCatalog carCatalog;
    private AppRegistry appRegistry;
    private TripComputerStore tripStore;
    private Obd2Manager obd2Manager;
    private VoiceAssistant voiceAssistant;
    private AudioManager audioManager;
    private LocationManager locationManager;

    // Live telemetry & trip session state
    private int curSpeedKmh = 0;
    private int maxSpeedKmh = 0;
    private double sessionDistKm = 0.0;
    private long sessionStartMs = 0L;
    private Location lastLoc = null;
    private float lastBearing = -1f;
    private double lastAltitudeM = Double.NaN;
    private boolean isMuted = false;

    // UI references
    private TextView tvClock, tvDate, tvSpeedLimitPill, tvLimitBanner;
    private TextView tvRpmVal, tvRpmSub, tvTempVal, tvTempSub, tvVoltVal, tvVoltSub, tvGpsVal, tvGpsSub;
    private ProgressBar pbRpm;
    private Button btnObdAction;
    private CarRoadView carRoadView;
    private SpeedometerView speedoView;
    private Bitmap carBitmap;
    private TextView tvTripDist, tvTripTime, tvTripAvg, tvTripMax, tvFuelEconomy;
    private TextView tvNowPlayingTitle, tvNowPlayingSub, tvVolLabel;
    private Button btnPlayPause, btnMute;
    private TurnSignalCameraManager turnSignalCamManager;
    private TurnSignalCameraOverlayView cockpitLeftCamOverlay;
    private TurnSignalCameraOverlayView cockpitRightCamOverlay;

    private final Obd2Manager.Listener obdListener = new Obd2Manager.Listener() {
        @Override
        public void onObdDataUpdated(final Obd2Manager.ObdData d) {
            ui.post(new Runnable() {
                @Override public void run() { updateObdUi(d); }
            });
        }
    };

    private final LocationListener gpsListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location loc) {
            if (loc == null) return;
            if (loc.hasSpeed()) {
                int kmh = Math.max(0, Math.round(loc.getSpeed() * 3.6f));
                if (kmh < 2) kmh = 0;
                applyLiveSpeed(kmh);
            }
            if (loc.hasBearing()) lastBearing = loc.getBearing();
            if (loc.hasAltitude()) lastAltitudeM = loc.getAltitude();
            if (lastLoc != null && loc.getAccuracy() < 40f) {
                float dMeters = lastLoc.distanceTo(loc);
                if (dMeters >= 3f && dMeters < 2000f) {
                    sessionDistKm += (dMeters / 1000.0);
                }
            }
            lastLoc = loc;
            updateGpsCard();
            updateTripSessionUi();
        }
        @Override public void onStatusChanged(String p, int s, Bundle b) {}
        @Override public void onProviderEnabled(String p) {}
        @Override public void onProviderDisabled(String p) {}
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateClockAndTrip();
            updateNowPlayingStrip();
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScreenOrientationHelper.applyToActivity(this);
        if (ValetModeManager.isValetActive(this)) {
            Toast.makeText(this, "Modo Manobrista ativo: acesso bloqueado.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);

        themeConfig = new ThemeConfig(this);
        carCatalog = new CarCatalog(this);
        appRegistry = new AppRegistry(this);
        tripStore = new TripComputerStore(this);
        obd2Manager = Obd2Manager.getInstance(this);
        voiceAssistant = VoiceAssistant.getInstance(this);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        sessionStartMs = System.currentTimeMillis();

        obd2Manager.addListener(obdListener);
        turnSignalCamManager = new TurnSignalCameraManager(this, new TurnSignalCameraManager.Listener() {
            @Override
            public void onTurnSignalStateChanged(int signalMode) {
                applyCockpitTurnSignalMode(signalMode);
            }

            @Override
            public void onTurnSignalFrames(Bitmap leftBmp, Bitmap rightBmp, boolean liveVideo, String status) {
                if (cockpitLeftCamOverlay != null) {
                    cockpitLeftCamOverlay.updateFrames(leftBmp, rightBmp, liveVideo, status);
                }
                if (cockpitRightCamOverlay != null) {
                    cockpitRightCamOverlay.updateFrames(leftBmp, rightBmp, liveVideo, status);
                }
            }
        });
        buildCockpitUi();
        startGps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(ticker);
        ui.post(ticker);
        if (carRoadView != null) {
            carRoadView.setAnimating(true);
            if (carCatalog != null) {
                CarCatalog.CarModel sel = carCatalog.getSelectedCar();
                if (sel != null) applyLicensePlateToCockpitCar(sel.id);
            }
        }
        if (obd2Manager != null) updateObdUi(obd2Manager.getData());
        updateNowPlayingStrip();
        updateVolumeUi();
        if (turnSignalCamManager != null) turnSignalCamManager.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(ticker);
        if (carRoadView != null) carRoadView.setAnimating(false);
        if (turnSignalCamManager != null) turnSignalCamManager.stop();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(ticker);
        if (turnSignalCamManager != null) {
            turnSignalCamManager.release();
            turnSignalCamManager = null;
        }
        if (obd2Manager != null) obd2Manager.removeListener(obdListener);
        try { if (locationManager != null) locationManager.removeUpdates(gpsListener); } catch (Exception ignored) {}
        if (carBitmap != null && !carBitmap.isRecycled()) carBitmap.recycle();
        super.onDestroy();
    }

    private void startGps() {
        if (locationManager == null) return;
        try {
            if (Build.VERSION.SDK_INT < 23
                    || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 1, gpsListener);
                    Location last = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                    if (last != null) {
                        lastLoc = last;
                        if (last.hasAltitude()) lastAltitudeM = last.getAltitude();
                        if (last.hasBearing()) lastBearing = last.getBearing();
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        buildCockpitUi();
    }

    private void buildCockpitUi() {
        palette = themeConfig.getCurrent();
        boolean isPort = ScreenOrientationHelper.isPortrait(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(palette.bg);
        root.setPadding(dp(16), dp(10), dp(16), dp(10));

        // 1. MINIMALIST TOP BAR
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        TextView brand = new TextView(this);
        brand.setText("REGISCAR COCKPIT");
        brand.setTextColor(palette.accent);
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        brand.setTypeface(null, Typeface.BOLD);
        top.addView(brand);

        TripComputerStore.VehicleProfile vp = tripStore.loadVehicle();
        String carInfo = vp.model + (TextUtils.isEmpty(vp.plate) ? "" : (" • " + vp.plate.toUpperCase(Locale.US)));
        TextView tvVeh = makePill(carInfo, palette.cardBg, palette.textSecondary);
        addMarginStart(tvVeh, 10);
        top.addView(tvVeh);

        View sp1 = new View(this);
        sp1.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(sp1);

        tvClock = new TextView(this);
        tvClock.setTextColor(palette.textPrimary);
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tvClock.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        top.addView(tvClock);

        tvDate = new TextView(this);
        tvDate.setTextColor(palette.textSecondary);
        tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvDate.setPadding(dp(10), 0, dp(10), 0);
        top.addView(tvDate);

        View sp2 = new View(this);
        sp2.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(sp2);

        tvSpeedLimitPill = makePill("", palette.cardBg, palette.accent2);
        refreshSpeedLimitPill();
        tvSpeedLimitPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleSpeedLimit(); }
        });
        top.addView(tvSpeedLimitPill);

        TextView btnDayNight = makePill(themeConfig.getDayNightPillLabel(),
                palette.isLight ? Color.parseColor("#FEF3C7") : palette.cardBg,
                palette.isLight ? Color.parseColor("#B45309") : palette.accent);
        addMarginStart(btnDayNight, 8);
        btnDayNight.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                themeConfig.cycleDayNightMode();
                buildCockpitUi();
            }
        });
        top.addView(btnDayNight);

        TextView btnBack = new TextView(this);
        HomeButtonHelper.styleHomeButton(this, btnBack, "Home", palette.isLight);
        btnBack.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        addMarginStart(btnBack, 8);
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        top.addView(btnBack);
        root.addView(top);

        // 2. MAIN 3-PANEL HIGHWAY COCKPIT (3 Columns in Landscape; 3 Vertical Panels in Portrait!)
        LinearLayout mainRow = new LinearLayout(this);
        mainRow.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        mrLp.topMargin = dp(10);
        mrLp.bottomMargin = dp(10);
        mainRow.setLayoutParams(mrLp);

        // --- PANEL 1: OBD2 TELEMETRY & GPS COMPASS (with Left Blind-Spot Turn-Signal Camera Overlay) ---
        FrameLayout leftPanelWrap = new FrameLayout(this);
        leftPanelWrap.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.30f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.30f));

        LinearLayout leftCol = makeCard();
        leftCol.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView lHdr = makeSection("TELEMETRIA OBD2 & GPS");
        leftCol.addView(lHdr);

        // RPM Card with bar
        LinearLayout rpmCard = makeSubMetricCard();
        LinearLayout rpmTop = new LinearLayout(this);
        rpmTop.setOrientation(LinearLayout.HORIZONTAL);
        rpmTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView rpmLbl = makeSmallLabel("ROTAÇÃO (RPM)");
        rpmLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvRpmSub = makeSmallLabel("OBD2");
        tvRpmSub.setTextColor(palette.accent);
        rpmTop.addView(rpmLbl);
        rpmTop.addView(tvRpmSub);
        rpmCard.addView(rpmTop);

        tvRpmVal = makeBigMetric("0", palette.accent);
        rpmCard.addView(tvRpmVal);

        pbRpm = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbRpm.setMax(6500);
        pbRpm.setProgress(0);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        pbLp.topMargin = dp(4);
        pbRpm.setLayoutParams(pbLp);
        rpmCard.addView(pbRpm);
        leftCol.addView(rpmCard);

        // Temp + Battery side-by-side
        LinearLayout tbRow = new LinearLayout(this);
        tbRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        tbLp.topMargin = dp(8);
        tbRow.setLayoutParams(tbLp);

        LinearLayout tempCard = makeSubMetricCard();
        tempCard.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        tempCard.addView(makeSmallLabel("MOTOR"));
        tvTempVal = makeBigMetric("--°C", palette.textPrimary);
        tempCard.addView(tvTempVal);
        tvTempSub = makeSmallLabel("Aguardando");
        tempCard.addView(tvTempSub);
        tbRow.addView(tempCard);

        LinearLayout voltCard = makeSubMetricCard();
        LinearLayout.LayoutParams vcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        vcLp.leftMargin = dp(8);
        voltCard.setLayoutParams(vcLp);
        voltCard.addView(makeSmallLabel("BATERIA"));
        tvVoltVal = makeBigMetric("--.-V", palette.textPrimary);
        voltCard.addView(tvVoltVal);
        tvVoltSub = makeSmallLabel("Alternador");
        voltCard.addView(tvVoltSub);
        tbRow.addView(voltCard);
        leftCol.addView(tbRow);

        // GPS Compass & Altitude
        LinearLayout gpsCard = makeSubMetricCard();
        LinearLayout.LayoutParams gcLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.95f);
        gcLp.topMargin = dp(8);
        gpsCard.setLayoutParams(gcLp);
        gpsCard.addView(makeSmallLabel("BÚSSOLA & ALTITUDE GPS"));
        tvGpsVal = makeBigMetric("N • 0°", palette.accent2);
        tvGpsVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        gpsCard.addView(tvGpsVal);
        tvGpsSub = makeSmallLabel("Altitude: -- m");
        gpsCard.addView(tvGpsSub);
        leftCol.addView(gpsCard);

        // Quick OBD2 Connect / Demo toggle button
        btnObdAction = makeBtn("Simular OBD2 (Demo)", palette.btnBg, palette.accent);
        LinearLayout.LayoutParams oaLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        oaLp.topMargin = dp(8);
        btnObdAction.setLayoutParams(oaLp);
        btnObdAction.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Obd2Manager.ObdData d = obd2Manager.getData();
                if (d.demoMode) {
                    obd2Manager.disconnect();
                    applyLiveSpeed(0);
                    Toast.makeText(CockpitActivity.this, "Modo Demo OBD2 encerrado", Toast.LENGTH_SHORT).show();
                } else if (d.connected) {
                    Intent i = new Intent(CockpitActivity.this, ConfigActivity.class);
                    i.putExtra(ConfigActivity.EXTRA_INITIAL_TAB, ConfigActivity.TAB_OBD2);
                    startActivity(i);
                } else {
                    obd2Manager.startDemoSimulation();
                    Toast.makeText(CockpitActivity.this, "Telemetria Demo OBD2 ativada!", Toast.LENGTH_SHORT).show();
                }
            }
        });
        leftCol.addView(btnObdAction);
        leftPanelWrap.addView(leftCol);

        cockpitLeftCamOverlay = new TurnSignalCameraOverlayView(this);
        cockpitLeftCamOverlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cockpitLeftCamOverlay.setDismissListener(new TurnSignalCameraOverlayView.DismissListener() {
            @Override public void onDismissRequested() {
                if (turnSignalCamManager != null) turnSignalCamManager.dismissNow();
            }
        });
        leftPanelWrap.addView(cockpitLeftCamOverlay);
        mainRow.addView(leftPanelWrap);

        // --- CENTER COLUMN (42%): GIANT SPEEDOMETER + ANIMATED GARAGE CAR HIGHWAY ---
        FrameLayout centerStage = new FrameLayout(this);
        centerStage.setBackground(makeRounded(palette.cardBg, palette.accent, 20, 2));
        centerStage.setPadding(dp(4), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams csLp = isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.44f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.42f);
        if (isPort) { csLp.topMargin = dp(10); csLp.bottomMargin = dp(10); }
        else { csLp.leftMargin = dp(12); csLp.rightMargin = dp(12); }
        centerStage.setLayoutParams(csLp);

        carRoadView = new CarRoadView(this);
        carRoadView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        carRoadView.setThemeColors(palette.accent, palette.cardBg);
        carRoadView.setSpeedKmh(curSpeedKmh);
        CarCatalog.CarModel selectedCar = carCatalog.getSelectedCar();
        if (carBitmap != null && !carBitmap.isRecycled()) carBitmap.recycle();
        carBitmap = carCatalog.loadBitmap(selectedCar, 560);
        carRoadView.setCarBitmap(carBitmap);
        applyLicensePlateToCockpitCar(selectedCar.id);
        centerStage.addView(carRoadView);

        // Giant Speedometer at top of highway
        speedoView = new SpeedometerView(this);
        speedoView.setStyle(themeConfig.getSpeedoStyle());
        speedoView.setThemeColors(palette.accent, palette.accent2);
        speedoView.setSpeedKmh(curSpeedKmh);
        FrameLayout.LayoutParams svLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(165), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        svLp.topMargin = dp(6);
        speedoView.setLayoutParams(svLp);
        speedoView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String cur = themeConfig.getSpeedoStyle();
                String next = SpeedometerView.STYLE_DIGITAL.equals(cur) ? SpeedometerView.STYLE_SPORT
                        : (SpeedometerView.STYLE_SPORT.equals(cur) ? SpeedometerView.STYLE_ANALOG : SpeedometerView.STYLE_DIGITAL);
                themeConfig.setSpeedoStyle(next);
                speedoView.setStyle(next);
                Toast.makeText(CockpitActivity.this, "Estilo do velocímetro alterado!", Toast.LENGTH_SHORT).show();
            }
        });
        centerStage.addView(speedoView);

        // Overspeed Visual Alert Banner
        tvLimitBanner = new TextView(this);
        tvLimitBanner.setText("⚠ ACIMA DO LIMITE DE VELOCIDADE");
        tvLimitBanner.setTextColor(Color.WHITE);
        tvLimitBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvLimitBanner.setTypeface(null, Typeface.BOLD);
        tvLimitBanner.setPadding(dp(14), dp(6), dp(14), dp(6));
        tvLimitBanner.setBackground(makeRounded(Color.parseColor("#E53935"), Color.WHITE, 12, 2));
        FrameLayout.LayoutParams lbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lbLp.topMargin = dp(166);
        tvLimitBanner.setLayoutParams(lbLp);
        tvLimitBanner.setVisibility(View.GONE);
        centerStage.addView(tvLimitBanner);

        // Car badge at bottom
        boolean hideSpeedo = themeConfig != null && SpeedometerView.STYLE_NONE.equals(themeConfig.getSpeedoStyle());
        TextView tvCarBadge = new TextView(this);
        tvCarBadge.setText(hideSpeedo ? selectedCar.name : (selectedCar.name + "  •  Toque no velocímetro para mudar o estilo"));
        tvCarBadge.setTextColor(Color.WHITE);
        tvCarBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvCarBadge.setTypeface(null, Typeface.BOLD);
        tvCarBadge.setPadding(dp(12), dp(5), dp(12), dp(5));
        tvCarBadge.setBackground(makeRounded(Color.parseColor("#CC0A0E14"), palette.cardStroke, 12, 1));
        FrameLayout.LayoutParams cbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cbLp.bottomMargin = dp(10);
        tvCarBadge.setLayoutParams(cbLp);
        centerStage.addView(tvCarBadge);

        mainRow.addView(centerStage);

        // --- PANEL 3: LIVE ROAD TRIP + QUICK NAVIGATION (with Right Blind-Spot Turn-Signal Camera Overlay) ---
        FrameLayout rightPanelWrap = new FrameLayout(this);
        rightPanelWrap.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.26f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.28f));

        LinearLayout rightCol = makeCard();
        rightCol.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rightCol.addView(makeSection("VIAGEM ATUAL (ESTRADA)"));

        // 2x2 Trip Metrics Grid
        LinearLayout tr1 = new LinearLayout(this);
        tr1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tr1Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        tr1Lp.topMargin = dp(6);
        tr1.setLayoutParams(tr1Lp);

        LinearLayout cDist = makeSubMetricCard();
        cDist.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        cDist.addView(makeSmallLabel("DISTÂNCIA"));
        tvTripDist = makeBigMetric("0,0 km", palette.accent);
        tvTripDist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        cDist.addView(tvTripDist);
        tr1.addView(cDist);

        LinearLayout cTime = makeSubMetricCard();
        LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        ctLp.leftMargin = dp(8);
        cTime.setLayoutParams(ctLp);
        cTime.addView(makeSmallLabel("TEMPO"));
        tvTripTime = makeBigMetric("00:00", palette.textPrimary);
        tvTripTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        cTime.addView(tvTripTime);
        tr1.addView(cTime);
        rightCol.addView(tr1);

        LinearLayout tr2 = new LinearLayout(this);
        tr2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tr2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        tr2Lp.topMargin = dp(8);
        tr2.setLayoutParams(tr2Lp);

        LinearLayout cAvg = makeSubMetricCard();
        cAvg.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        cAvg.addView(makeSmallLabel("VEL. MÉDIA"));
        tvTripAvg = makeBigMetric("0 km/h", palette.textPrimary);
        tvTripAvg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        cAvg.addView(tvTripAvg);
        tr2.addView(cAvg);

        LinearLayout cMax = makeSubMetricCard();
        LinearLayout.LayoutParams cmLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        cmLp.leftMargin = dp(8);
        cMax.setLayoutParams(cmLp);
        cMax.addView(makeSmallLabel("VEL. MÁXIMA"));
        tvTripMax = makeBigMetric("0 km/h", palette.accent2);
        tvTripMax.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        cMax.addView(tvTripMax);
        tr2.addView(cMax);
        rightCol.addView(tr2);

        // Historical Fuel Economy & Estimated Range
        LinearLayout ecoCard = makeSubMetricCard();
        LinearLayout.LayoutParams ecLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ecLp.topMargin = dp(8);
        ecoCard.setLayoutParams(ecLp);
        ecoCard.addView(makeSmallLabel("CONSUMO & AUTONOMIA"));
        tvFuelEconomy = new TextView(this);
        tvFuelEconomy.setTextColor(palette.textPrimary);
        tvFuelEconomy.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvFuelEconomy.setTypeface(null, Typeface.BOLD);
        tvFuelEconomy.setPadding(0, dp(3), 0, 0);
        ecoCard.addView(tvFuelEconomy);
        refreshFuelEconomySummary();
        rightCol.addView(ecoCard);

        Button btnResetTrip = makeBtn("Zerar Parcial da Viagem", palette.btnBg, palette.textSecondary);
        LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        rtLp.topMargin = dp(8);
        btnResetTrip.setLayoutParams(rtLp);
        btnResetTrip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sessionDistKm = 0.0;
                maxSpeedKmh = curSpeedKmh;
                sessionStartMs = System.currentTimeMillis();
                updateTripSessionUi();
                Toast.makeText(CockpitActivity.this, "Parcial de viagem zerado!", Toast.LENGTH_SHORT).show();
            }
        });
        rightCol.addView(btnResetTrip);

        // Quick Driving Shortcuts: Waze | Maps | 360°
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams nrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        nrLp.topMargin = dp(8);
        navRow.setLayoutParams(nrLp);

        Button bWaze = makeBtn("Waze", palette.btnBg, palette.accent);
        bWaze.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bWaze.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { appRegistry.launchPackage("com.waze", "com.google.android.apps.maps"); }
        });

        Button bMaps = makeBtn("Maps", palette.btnBg, palette.textPrimary);
        LinearLayout.LayoutParams mpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        mpLp.leftMargin = dp(6);
        bMaps.setLayoutParams(mpLp);
        bMaps.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { appRegistry.launchPackage("com.google.android.apps.maps", "com.waze"); }
        });

        Button b360 = makeBtn("360°", palette.btnBg, palette.accent2);
        LinearLayout.LayoutParams c3Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        c3Lp.leftMargin = dp(6);
        b360.setLayoutParams(c3Lp);
        b360.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { appRegistry.launchPackage("com.regiscar.cam360", "com.ivicar.avm"); }
        });

        navRow.addView(bWaze);
        navRow.addView(bMaps);
        if (new AutomationManager(this).hasCamera360()) {
            navRow.addView(b360);
        }
        rightCol.addView(navRow);
        rightPanelWrap.addView(rightCol);

        cockpitRightCamOverlay = new TurnSignalCameraOverlayView(this);
        cockpitRightCamOverlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cockpitRightCamOverlay.setDismissListener(new TurnSignalCameraOverlayView.DismissListener() {
            @Override public void onDismissRequested() {
                if (turnSignalCamManager != null) turnSignalCamManager.dismissNow();
            }
        });
        rightPanelWrap.addView(cockpitRightCamOverlay);
        mainRow.addView(rightPanelWrap);
        if (turnSignalCamManager != null) {
            applyCockpitTurnSignalMode(turnSignalCamManager.getActiveSignal());
        }
        root.addView(mainRow);

        // 3. BOTTOM DISTRACTION-FREE MINI AUDIO & VOLUME BAR
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        bot.setPadding(dp(14), dp(8), dp(14), dp(8));
        bot.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 16, 1));
        bot.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

        LinearLayout npCol = new LinearLayout(this);
        npCol.setOrientation(LinearLayout.VERTICAL);
        npCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f));
        tvNowPlayingTitle = new TextView(this);
        tvNowPlayingTitle.setText("RegisCar Áudio");
        tvNowPlayingTitle.setTextColor(palette.textPrimary);
        tvNowPlayingTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvNowPlayingTitle.setTypeface(null, Typeface.BOLD);
        tvNowPlayingTitle.setSingleLine(true);
        tvNowPlayingTitle.setEllipsize(TextUtils.TruncateAt.END);
        npCol.addView(tvNowPlayingTitle);

        tvNowPlayingSub = new TextView(this);
        tvNowPlayingSub.setText("Controles rápidos sem tirar o olho da estrada");
        tvNowPlayingSub.setTextColor(palette.textSecondary);
        tvNowPlayingSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvNowPlayingSub.setSingleLine(true);
        tvNowPlayingSub.setEllipsize(TextUtils.TruncateAt.END);
        npCol.addView(tvNowPlayingSub);
        bot.addView(npCol);

        Button bPrev = makeBtn("⏮", palette.btnBg, palette.textPrimary);
        bPrev.setLayoutParams(btnFixed(dp(64), dp(46), 8));
        bPrev.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sendAudioKey("com.regiscar.player.ACTION_PREV", KeyEvent.KEYCODE_MEDIA_PREVIOUS); } });

        btnPlayPause = makeBtn("▶ / ⏸", palette.accent, palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14"));
        btnPlayPause.setLayoutParams(btnFixed(dp(84), dp(46), 6));
        btnPlayPause.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sendAudioKey("com.regiscar.player.ACTION_PLAY_PAUSE", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); } });

        Button bNext = makeBtn("⏭", palette.btnBg, palette.textPrimary);
        bNext.setLayoutParams(btnFixed(dp(64), dp(46), 6));
        bNext.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sendAudioKey("com.regiscar.player.ACTION_NEXT", KeyEvent.KEYCODE_MEDIA_NEXT); } });

        tvVolLabel = new TextView(this);
        tvVolLabel.setTextColor(palette.accent);
        tvVolLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvVolLabel.setTypeface(null, Typeface.BOLD);
        tvVolLabel.setPadding(dp(14), 0, dp(8), 0);

        Button bVolDn = makeBtn("Vol -", palette.btnBg, palette.textPrimary);
        bVolDn.setLayoutParams(btnFixed(dp(74), dp(46), 4));
        bVolDn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { adjustVol(AudioManager.ADJUST_LOWER); } });

        btnMute = makeBtn("Mudo", palette.btnBg, palette.accent2);
        btnMute.setLayoutParams(btnFixed(dp(74), dp(46), 6));
        btnMute.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { toggleMute(); } });

        Button bVolUp = makeBtn("Vol +", palette.btnBg, palette.accent);
        bVolUp.setLayoutParams(btnFixed(dp(74), dp(46), 6));
        bVolUp.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { adjustVol(AudioManager.ADJUST_RAISE); } });

        bot.addView(bPrev);
        bot.addView(btnPlayPause);
        bot.addView(bNext);
        bot.addView(tvVolLabel);
        bot.addView(bVolDn);
        bot.addView(btnMute);
        bot.addView(bVolUp);
        root.addView(bot);

        setContentView(root);
        new FontStyleManager(this).applyToTree(root, palette != null && palette.isLight);
        I18n.applyToViewTree(this, root);
        updateClockAndTrip();
        updateGpsCard();
        updateVolumeUi();
        if (obd2Manager != null) updateObdUi(obd2Manager.getData());
    }

    private void applyLiveSpeed(int kmh) {
        curSpeedKmh = Math.max(0, kmh);
        if (curSpeedKmh > maxSpeedKmh) maxSpeedKmh = curSpeedKmh;
        if (speedoView != null) speedoView.setSpeedKmh(curSpeedKmh);
        if (carRoadView != null) carRoadView.setSpeedKmh(curSpeedKmh);
        if (voiceAssistant != null) {
            voiceAssistant.checkSpeedLimit(curSpeedKmh);
            boolean over = voiceAssistant.isSpeedAlertEnabled() && curSpeedKmh > voiceAssistant.getSpeedLimitKmh();
            if (tvLimitBanner != null) tvLimitBanner.setVisibility(over ? View.VISIBLE : View.GONE);
        }
        updateTripSessionUi();
    }

    private void updateObdUi(Obd2Manager.ObdData d) {
        if (d == null) return;
        if (speedoView != null) speedoView.setObdRpm(d.connected ? d.rpm : -1);
        if (d.connected && d.speedKmh > 0 && (lastLoc == null || !lastLoc.hasSpeed())) {
            applyLiveSpeed(d.speedKmh);
        }
        if (tvRpmVal == null) return;
        if (d.connected) {
            Locale br = new Locale("pt", "BR");
            tvRpmVal.setText(String.format(br, "%,d", d.rpm));
            tvRpmSub.setText(d.demoMode ? "DEMO • Carga " + d.engineLoadPct + "%" : "OBD2 • Carga " + d.engineLoadPct + "%");
            if (pbRpm != null) pbRpm.setProgress(Math.min(6500, d.rpm));

            boolean hot = d.coolantTempC >= 102;
            tvTempVal.setText(d.coolantTempC + "°C");
            tvTempVal.setTextColor(hot ? Color.parseColor("#FF5252") : palette.textPrimary);
            tvTempSub.setText(hot ? "⚠ Motor Quente!" : "Normal");

            boolean lowBat = d.batteryVolts > 0 && d.batteryVolts < 11.8;
            tvVoltVal.setText(String.format(br, "%.1fV", d.batteryVolts));
            tvVoltVal.setTextColor(lowBat ? Color.parseColor("#FF5252") : Color.parseColor("#2EE59D"));
            tvVoltSub.setText(lowBat ? "⚠ Bateria Baixa" : "Carga OK");

            if (btnObdAction != null) {
                btnObdAction.setText(d.demoMode ? "Parar Simulação Demo" : "Diagnóstico OBD2 (Conectado)");
            }
        } else {
            tvRpmVal.setText("0");
            tvRpmSub.setText("OBD2 Desconectado");
            if (pbRpm != null) pbRpm.setProgress(0);
            tvTempVal.setText("--°C");
            tvTempVal.setTextColor(palette.textSecondary);
            tvTempSub.setText("Conecte ELM327");
            tvVoltVal.setText("--.-V");
            tvVoltVal.setTextColor(palette.textSecondary);
            tvVoltSub.setText("Sem leitura");
            if (btnObdAction != null) btnObdAction.setText("Simular OBD2 (Demo)");
        }
    }

    private void updateGpsCard() {
        if (tvGpsVal == null || tvGpsSub == null) return;
        if (lastBearing >= 0f) {
            String[] dirs = new String[]{"N", "NE", "L", "SE", "S", "SO", "O", "NO"};
            int idx = Math.round(((lastBearing % 360f) / 45f)) % 8;
            tvGpsVal.setText(dirs[idx] + " • " + Math.round(lastBearing) + "°");
        } else {
            tvGpsVal.setText("GPS Ativo");
        }
        String alt = Double.isNaN(lastAltitudeM) ? "-- m" : (Math.round(lastAltitudeM) + " m");
        tvGpsSub.setText("Altitude: " + alt);
    }

    private void updateClockAndTrip() {
        Date now = new Date();
        Locale br = new Locale("pt", "BR");
        if (tvClock != null) tvClock.setText(new SimpleDateFormat("HH:mm:ss", br).format(now));
        if (tvDate != null) tvDate.setText(new SimpleDateFormat("EEE, dd MMM", br).format(now).toUpperCase(br));
        updateTripSessionUi();
    }

    private void updateTripSessionUi() {
        if (tvTripDist == null) return;
        Locale br = new Locale("pt", "BR");
        long sec = Math.max(1L, (System.currentTimeMillis() - sessionStartMs) / 1000L);
        tvTripDist.setText(String.format(br, "%.1f km", sessionDistKm));
        tvTripTime.setText(TripComputerStore.formatDuration(sec));
        double avg = (sessionDistKm > 0.05) ? (sessionDistKm / (sec / 3600.0)) : curSpeedKmh;
        tvTripAvg.setText(Math.round(avg) + " km/h");
        tvTripMax.setText(maxSpeedKmh + " km/h");
    }

    private void refreshFuelEconomySummary() {
        if (tvFuelEconomy == null) return;
        TripComputerStore.ConsumptionSummary s = tripStore.computeSummary();
        Locale br = new Locale("pt", "BR");
        if (s.avgKmPerLAll > 0) {
            tvFuelEconomy.setText(String.format(br, "Média: %.1f km/L • Auton.: %.0f km", s.avgKmPerLAll, s.estimatedRangeKm));
        } else {
            tvFuelEconomy.setText("Cadastre abastecimentos em Bordo");
        }
    }

    private void refreshSpeedLimitPill() {
        if (tvSpeedLimitPill == null || voiceAssistant == null) return;
        if (voiceAssistant.isSpeedAlertEnabled()) {
            tvSpeedLimitPill.setText("Limite: " + voiceAssistant.getSpeedLimitKmh() + " km/h");
            tvSpeedLimitPill.setTextColor(palette.accent2);
        } else {
            tvSpeedLimitPill.setText("Limite: OFF");
            tvSpeedLimitPill.setTextColor(palette.textSecondary);
        }
    }

    private void cycleSpeedLimit() {
        int[] steps = new int[]{60, 80, 100, 110, 120};
        if (!voiceAssistant.isSpeedAlertEnabled()) {
            voiceAssistant.setSpeedAlertEnabled(true);
            voiceAssistant.setSpeedLimitKmh(steps[0]);
        } else {
            int cur = voiceAssistant.getSpeedLimitKmh();
            int next = -1;
            for (int s : steps) { if (s > cur) { next = s; break; } }
            if (next < 0) voiceAssistant.setSpeedAlertEnabled(false);
            else voiceAssistant.setSpeedLimitKmh(next);
        }
        refreshSpeedLimitPill();
    }

    private void updateNowPlayingStrip() {
        if (tvNowPlayingTitle == null) return;
        try {
            File f = new File(Environment.getExternalStorageDirectory(), "RegisCar/player_state.json");
            if (f.exists() && f.length() > 4) {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject o = new JSONObject(sb.toString());
                String title = o.optString("title", "");
                String artist = o.optString("artist", "");
                boolean playing = o.optBoolean("playing", false);
                if (!title.isEmpty()) {
                    tvNowPlayingTitle.setText(title);
                    tvNowPlayingSub.setText((playing ? "▶ " : "⏸ ") + (artist.isEmpty() ? "RegisCar Player" : artist));
                    if (btnPlayPause != null) btnPlayPause.setText(playing ? "⏸" : "▶");
                    return;
                }
            }
        } catch (Exception ignored) {}
    }

    private void sendAudioKey(String playerAction, int keyCode) {
        if (appRegistry.isInstalled("com.regiscar.player")) {
            try {
                Intent i = new Intent(playerAction);
                i.setComponent(new ComponentName("com.regiscar.player", "com.regiscar.player.PlaybackService"));
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                else startService(i);
                ui.postDelayed(new Runnable() { @Override public void run() { updateNowPlayingStrip(); } }, 250);
                return;
            } catch (Exception ignored) {}
        }
        MediaMonitorService.sendMediaCommand(this, "", keyCode);
    }

    private void adjustVol(int dir) {
        try {
            Intent nwd = new Intent("com.nwd.action.ACTION_KEY_VALUE");
            nwd.putExtra("extra_key_type", (byte) 0);
            nwd.putExtra("extra_key_value", (byte) (dir == AudioManager.ADJUST_RAISE ? 14 : 15));
            sendBroadcast(nwd);
        } catch (Exception ignored) {}
        if (audioManager != null) {
            try { audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI); } catch (Exception ignored) {}
        }
        updateVolumeUi();
    }

    private void toggleMute() {
        isMuted = !isMuted;
        try {
            Intent nwd = new Intent("com.nwd.action.ACTION_SET_MUTE");
            nwd.putExtra("extra_mute", isMuted);
            sendBroadcast(nwd);
        } catch (Exception ignored) {}
        if (audioManager != null && Build.VERSION.SDK_INT >= 23) {
            try {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        isMuted ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI);
            } catch (Exception ignored) {}
        }
        updateVolumeUi();
    }

    private void updateVolumeUi() {
        if (tvVolLabel != null && audioManager != null) {
            int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            tvVolLabel.setText(isMuted ? "MUDO" : ("Vol " + cur + "/" + max));
        }
        if (btnMute != null) btnMute.setText(isMuted ? "Som" : "Mudo");
    }

    // ---- UI HELPERS ----
    private LinearLayout makeCard() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(dp(12), dp(12), dp(12), dp(12));
        ll.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 18, 1));
        return ll;
    }

    private LinearLayout makeSubMetricCard() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER_VERTICAL);
        ll.setPadding(dp(12), dp(8), dp(12), dp(8));
        ll.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
        return ll;
    }

    private TextView makeSection(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, 0, 0, dp(6));
        return tv;
    }

    private TextView makeSmallLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private TextView makeBigMetric(String text, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setSingleLine(true);
        return tv;
    }

    private TextView makePill(String text, int bg, int fg) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(12), dp(6), dp(12), dp(6));
        tv.setBackground(makeRounded(bg, palette.cardStroke, 14, 1));
        return tv;
    }

    private Button makeBtn(String text, int bg, int fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setBackground(makeRounded(bg, palette.cardStroke, 10, 1));
        return b;
    }

    private GradientDrawable makeRounded(int fill, int stroke, int radDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(dp(radDp));
        if (strokeDp > 0) gd.setStroke(dp(strokeDp), stroke);
        return gd;
    }

    private LinearLayout.LayoutParams btnFixed(int w, int h, int marginLeftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.leftMargin = dp(marginLeftDp);
        return lp;
    }

    private void addMarginStart(View v, int dpVal) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(dpVal);
        v.setLayoutParams(lp);
    }

    private boolean cockpitMuted = false;

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT
                || keyCode == KeyEvent.KEYCODE_CHANNEL_UP
                || keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
            sendAudioKey("com.regiscar.player.ACTION_NEXT", KeyEvent.KEYCODE_MEDIA_NEXT);
            Toast.makeText(this, "Volante: Próxima ⏭", Toast.LENGTH_SHORT).show();
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                || keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN
                || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
            sendAudioKey("com.regiscar.player.ACTION_PREV", KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            Toast.makeText(this, "Volante: Anterior ⏮", Toast.LENGTH_SHORT).show();
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
                || keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            sendAudioKey("com.regiscar.player.ACTION_PLAY_PAUSE", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            Toast.makeText(this, "Volante: Play / Pause", Toast.LENGTH_SHORT).show();
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_MUTE || keyCode == KeyEvent.KEYCODE_MUTE) {
            cockpitMuted = !cockpitMuted;
            try {
                Intent m = new Intent("com.nwd.action.ACTION_SET_MUTE");
                m.putExtra("extra_mute", cockpitMuted);
                sendBroadcast(m);
            } catch (Exception ignored) {}
            if (audioManager != null) {
                try {
                    if (Build.VERSION.SDK_INT >= 23) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                                cockpitMuted ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, 0);
                    } else {
                        audioManager.setStreamMute(AudioManager.STREAM_MUSIC, cockpitMuted);
                    }
                } catch (Exception ignored) {}
            }
            Toast.makeText(this, cockpitMuted ? "Volante: Mudo 🔇" : "Volante: Som Ativo 🔊", Toast.LENGTH_SHORT).show();
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_HEADSETHOOK || keyCode == KeyEvent.KEYCODE_MENU) {
            finish(); // Return cleanly to Home screen
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void applyCockpitTurnSignalMode(int signalMode) {
        if (cockpitLeftCamOverlay != null) {
            if (signalMode == TurnSignalCameraManager.SIGNAL_LEFT
                    || signalMode == TurnSignalCameraManager.SIGNAL_HAZARD) {
                cockpitLeftCamOverlay.setMode(TurnSignalCameraOverlayView.MODE_LEFT);
            } else {
                cockpitLeftCamOverlay.setMode(TurnSignalCameraOverlayView.MODE_OFF);
            }
        }
        if (cockpitRightCamOverlay != null) {
            if (signalMode == TurnSignalCameraManager.SIGNAL_RIGHT
                    || signalMode == TurnSignalCameraManager.SIGNAL_HAZARD) {
                cockpitRightCamOverlay.setMode(TurnSignalCameraOverlayView.MODE_RIGHT);
            } else {
                cockpitRightCamOverlay.setMode(TurnSignalCameraOverlayView.MODE_OFF);
            }
        }
    }

    private void applyLicensePlateToCockpitCar(String carId) {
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
        // Mirror shared plate style/city/override from RegisCar 360 (/sdcard/RegisCar/plate_style.json)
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

    private int dp(int val) { return Math.round(val * getResources().getDisplayMetrics().density); }
}
