package com.regiscar.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ConfigActivity extends Activity {
    public static final String EXTRA_INITIAL_TAB = "initial_tab";
    public static final int TAB_GARAGE = 0;
    public static final int TAB_VEHICLE = 1;
    public static final int TAB_FUEL = 2;
    public static final int TAB_REPORTS = 3;
    public static final int TAB_MAINTENANCE = 4;
    public static final int TAB_OBD2 = 5;
    public static final int TAB_SYSTEM = 6;
    public static final int TAB_UPDATES = 7;
    public static final int TAB_COMMUNITY = 8;
    public static final int TAB_DRIVER_PROFILE = 9;
    public static final int TAB_CLOUD = 10;
    private static final int REQ_PICK_WALLPAPER = 505;
    private static final int REQ_RESTORE_BACKUP = 506;
    private static final int REQ_PICK_DRIVER_PHOTO = 507;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newFixedThreadPool(4);

    private ThemeConfig themeConfig;
    private ThemeConfig.ThemePalette palette;
    private CarCatalog carCatalog;
    private TripComputerStore store;
    private AppRegistry appRegistry;
    private UpdateManager updateManager;
    private BackupManager backupManager;
    private Obd2Manager obd2Manager;
    private VoiceAssistant voiceAssistant;
    private RadarManager radarManager;
    private VehicleTrackerManager trackerManager;
    private CommunityManager communityManager;
    private ValetModeManager valetManager;
    private FontStyleManager fontStyleManager;
    private DriverProfileManager driverProfileManager;
    private TopBarConfig topBarConfig;
    private DriveSafeConfig driveSafeConfig;
    private RegisCarCloudManager cloudManager;
    private String activeCloudPairCode = "";
    private final Runnable cloudPairPollTask = new Runnable() {
        @Override public void run() {
            if (!configActivityResumed || activeTab != TAB_CLOUD || cloudManager == null || TextUtils.isEmpty(activeCloudPairCode)) return;
            final String code = activeCloudPairCode;
            bg.execute(new Runnable() {
                @Override public void run() {
                    final boolean paired = cloudManager.checkPairingCompletedSync(code);
                    if (paired) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                if (activeTab == TAB_CLOUD) {
                                    Toast.makeText(ConfigActivity.this, "☁ Conta Google vinculada com sucesso!", Toast.LENGTH_LONG).show();
                                    selectTab(TAB_CLOUD);
                                }
                            }
                        });
                    }
                }
            });
            uiHandler.postDelayed(this, 3500L);
        }
    };
    private SystemPerformanceMonitor perfMonitor;
    private boolean configActivityResumed = false;
    private TextView tvPerfUptime, tvPerfSysRamPct, tvPerfSysRamDetail;
    private TextView tvPerfAppRamVal, tvPerfAppRamDetail;
    private TextView tvPerfCpuVal, tvPerfCpuDetail;
    private TextView tvPerfTempVal, tvPerfTempBadge, tvPerfTempDetail, tvPerfOptStatus;
    private View barPerfSysRam, barPerfAppRam, barPerfSysCpu, barPerfAppCpu;
    private final Runnable perfTicker = new Runnable() {
        @Override
        public void run() {
            if (!configActivityResumed || activeTab != TAB_SYSTEM || perfMonitor == null) return;
            bg.execute(new Runnable() {
                @Override
                public void run() {
                    final SystemPerformanceMonitor.Snapshot snap = perfMonitor.sample(ConfigActivity.this);
                    uiHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (configActivityResumed && activeTab == TAB_SYSTEM) {
                                updateLivePerformanceViews(snap);
                            }
                        }
                    });
                }
            });
            uiHandler.postDelayed(this, 1500);
        }
    };
    private String pendingDriverPhotoProfileId = "";

    private int activeTab = TAB_GARAGE;
    private LinearLayout sidebarMenu;
    private FrameLayout contentPane;
    private TextView tvSearchStatus;
    private LinearLayout searchResultsBox;
    private TextView tvObdStatus, tvObdRpm, tvObdTemp, tvObdVolt, tvObdSpeed, tvObdLoad, tvObdThrottle;
    private LinearLayout obdDtcListBox;
    private final Obd2Manager.Listener obdListener = new Obd2Manager.Listener() {
        @Override
        public void onObdDataUpdated(final Obd2Manager.ObdData d) {
            uiHandler.post(new Runnable() {
                @Override public void run() {
                    if (activeTab == TAB_OBD2) refreshObdLiveViews(d);
                }
            });
        }
    };
    private TextView tvUpdateStatus;
    private ProgressBar pbUpdateDownload;
    private LinearLayout updatesAppTabsRow;
    private LinearLayout updatesListBox;
    private TextView tvUpdateTargetMeta;
    private Button btnUpdateAllSuite;
    private TextView tvSuiteBatchSummary;
    private int selectedUpdateTargetIdx = 0;
    private final java.util.Map<String, List<UpdateManager.ReleaseInfo>> cachedReleasesByApp =
            new java.util.HashMap<String, List<UpdateManager.ReleaseInfo>>();
    private final java.util.Map<String, String> lastErrorByApp =
            new java.util.HashMap<String, String>();
    private boolean isDownloadingUpdate = false;
    private volatile boolean isBatchDownloadingCars = false;

    private static class PendingSuiteUpdate {
        final UpdateManager.AppTarget target;
        final UpdateManager.ReleaseInfo release;
        final boolean isInstall;
        File downloadedApk;
        PendingSuiteUpdate(UpdateManager.AppTarget t, UpdateManager.ReleaseInfo r, boolean inst) {
            this.target = t; this.release = r; this.isInstall = inst;
        }
    }
    private final List<PendingSuiteUpdate> suiteUpdateQueue = new ArrayList<PendingSuiteUpdate>();
    private int suiteUpdateQueueIdx = -1;
    private boolean waitingForInstallerReturn = false;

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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        themeConfig = new ThemeConfig(this);
        palette = themeConfig.getCurrent();
        carCatalog = new CarCatalog(this);
        store = new TripComputerStore(this);
        appRegistry = new AppRegistry(this);
        updateManager = new UpdateManager(this);
        backupManager = new BackupManager(this);
        obd2Manager = Obd2Manager.getInstance(this);
        obd2Manager.addListener(obdListener);
        voiceAssistant = VoiceAssistant.getInstance(this);
        radarManager = RadarManager.getInstance(this);
        trackerManager = VehicleTrackerManager.getInstance(this);
        communityManager = new CommunityManager(this);
        valetManager = new ValetModeManager(this);
        fontStyleManager = new FontStyleManager(this);
        driverProfileManager = new DriverProfileManager(this);
        topBarConfig = new TopBarConfig(this);
        driveSafeConfig = new DriveSafeConfig(this);
        cloudManager = RegisCarCloudManager.getInstance(this);
        perfMonitor = new SystemPerformanceMonitor();

        if (getIntent() != null) {
            activeTab = getIntent().getIntExtra(EXTRA_INITIAL_TAB, TAB_GARAGE);
        }

        buildShell();
        selectTab(activeTab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        configActivityResumed = true;
        if (activeTab == TAB_SYSTEM) {
            startPerfTicker();
        }
        if (waitingForInstallerReturn) {
            waitingForInstallerReturn = false;
            uiHandler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (configActivityResumed) {
                        advanceSuiteUpdateQueue();
                    }
                }
            }, 650L);
        } else if (activeTab == TAB_UPDATES) {
            rebuildUpdateAppTabs();
            refreshSuiteUpdateAllButton();
        }
    }

    @Override
    protected void onPause() {
        configActivityResumed = false;
        stopPerfTicker();
        super.onPause();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_MODERATE) {
            CarCatalog.clearMemoryCache();
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        CarCatalog.clearMemoryCache();
    }

    @Override
    protected void onDestroy() {
        configActivityResumed = false;
        stopPerfTicker();
        if (obd2Manager != null) obd2Manager.removeListener(obdListener);
        bg.shutdownNow();
        super.onDestroy();
    }

    private void startPerfTicker() {
        uiHandler.removeCallbacks(perfTicker);
        if (perfMonitor != null) {
            uiHandler.post(perfTicker);
        }
    }

    private void stopPerfTicker() {
        uiHandler.removeCallbacks(perfTicker);
        uiHandler.removeCallbacks(cloudPairPollTask);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        buildShell();
        selectTab(activeTab);
    }

    private void buildShell() {
        palette = themeConfig.getCurrent();
        boolean isPort = ScreenOrientationHelper.isPortrait(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        root.setBackgroundColor(palette.bg);
        root.setPadding(dp(isPort ? 10 : 14), dp(10), dp(isPort ? 10 : 14), dp(10));

        if (!isPort) {
            // --- LEFT SIDEBAR (Landscape) ---
            LinearLayout leftCol = new LinearLayout(this);
            leftCol.setOrientation(LinearLayout.VERTICAL);
            leftCol.setPadding(dp(12), dp(14), dp(12), dp(14));
            leftCol.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 16, 1));
            leftCol.setLayoutParams(new LinearLayout.LayoutParams(dp(236), ViewGroup.LayoutParams.MATCH_PARENT));

            TextView brand = new TextView(this);
            brand.setText("REGISCAR");
            brand.setTextColor(palette.accent);
            brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            brand.setTypeface(null, Typeface.BOLD);
            leftCol.addView(brand);

            TextView sub = new TextView(this);
            sub.setText("CONFIGURAÇÕES & BORDO");
            sub.setTextColor(palette.textSecondary);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            sub.setPadding(0, 0, 0, dp(14));
            leftCol.addView(sub);

            ScrollView sidebarScroll = new ScrollView(this);
            sidebarScroll.setVerticalScrollBarEnabled(false);
            sidebarScroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            sidebarMenu = new LinearLayout(this);
            sidebarMenu.setOrientation(LinearLayout.VERTICAL);
            sidebarMenu.setPadding(0, 0, 0, dp(8));
            sidebarScroll.addView(sidebarMenu);
            leftCol.addView(sidebarScroll);

            Button btnBack = makeBtn("Home", palette.btnBg, palette.textPrimary);
            HomeButtonHelper.styleHomeButton(this, btnBack, "Home", palette.isLight);
            btnBack.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
            btnBack.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { finish(); }
            });
            leftCol.addView(btnBack);
            root.addView(leftCol);
        } else {
            // --- TOP HEADER + HORIZONTAL SCROLLABLE GROUPS (Vertical / Tesla — Drive-Safe XL!) ---
            LinearLayout topBox = new LinearLayout(this);
            topBox.setOrientation(LinearLayout.VERTICAL);
            topBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            topBox.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 16, 1));
            LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tblp.bottomMargin = dp(10);
            topBox.setLayoutParams(tblp);

            LinearLayout hdr = new LinearLayout(this);
            hdr.setOrientation(LinearLayout.HORIZONTAL);
            hdr.setGravity(Gravity.CENTER_VERTICAL);
            TextView brand = new TextView(this);
            brand.setText("REGISCAR • CONFIG.");
            brand.setTextColor(palette.accent);
            brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            brand.setTypeface(null, Typeface.BOLD);
            brand.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            hdr.addView(brand);

            Button btnBack = makeBtn("Home", palette.btnBg, palette.textPrimary);
            HomeButtonHelper.styleHomeButton(this, btnBack, "Home", palette.isLight);
            btnBack.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
            btnBack.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { finish(); }
            });
            hdr.addView(btnBack);
            topBox.addView(hdr);

            HorizontalScrollView tabScroll = new HorizontalScrollView(this);
            tabScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tslp.topMargin = dp(10);
            tabScroll.setLayoutParams(tslp);
            sidebarMenu = new LinearLayout(this);
            sidebarMenu.setOrientation(LinearLayout.HORIZONTAL);
            tabScroll.addView(sidebarMenu);
            topBox.addView(tabScroll);
            root.addView(topBox);
        }

        // --- CONTENT PANE ---
        contentPane = new FrameLayout(this);
        LinearLayout.LayoutParams cpLp = isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (!isPort) cpLp.leftMargin = dp(12);
        contentPane.setLayoutParams(cpLp);
        contentPane.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 16, 1));
        contentPane.setPadding(dp(isPort ? 12 : 18), dp(12), dp(isPort ? 12 : 18), dp(12));
        root.addView(contentPane);

        setContentView(root);
    }

    private int getConfigGroupForTab(int tab) {
        if (tab == TAB_GARAGE || tab == TAB_VEHICLE) return 0;
        if (tab == TAB_DRIVER_PROFILE) return 1;
        if (tab == TAB_CLOUD) return 2;
        if (tab == TAB_FUEL || tab == TAB_REPORTS || tab == TAB_MAINTENANCE || tab == TAB_OBD2) return 3;
        if (tab == TAB_UPDATES) return 5;
        return 4; // TAB_SYSTEM, TAB_COMMUNITY
    }

    private void rebuildSidebar() {
        sidebarMenu.removeAllViews();
        boolean isPort = ScreenOrientationHelper.isPortrait(this);
        int activeGroup = getConfigGroupForTab(activeTab);

        // DRIVE-SAFE 3.0: 6 GIANT grouped category buttons (56dp tall!) including direct Atualizações shortcut!
        final int[] groupDefaultTab = new int[]{
                TAB_GARAGE,
                TAB_DRIVER_PROFILE,
                TAB_CLOUD,
                TAB_FUEL,
                TAB_SYSTEM,
                TAB_UPDATES
        };
        final String[] groupLabels = new String[]{
                "🚗 Garagem & Carro",
                "👤 Motorista & Visual",
                "☁ Conta & Rastreio",
                "⛽ Bordo & Motor",
                "⚙ Sistema & Apps",
                "⬆ Atualizações"
        };
        for (int i = 0; i < groupLabels.length; i++) {
            final int targetTab = groupDefaultTab[i];
            boolean sel = (i == activeGroup);
            TextView tv = new TextView(this);
            tv.setText(groupLabels[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, isPort ? 14 : 15);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setPadding(dp(14), dp(10), dp(14), dp(10));
            tv.setTextColor(sel ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : palette.textPrimary);
            tv.setBackground(makeRounded(sel ? palette.accent : palette.btnBg, sel ? palette.accent : palette.cardStroke, 13, sel ? 2 : 1));
            LinearLayout.LayoutParams lp = isPort
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52))
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
            if (isPort) { if (i > 0) lp.leftMargin = dp(8); }
            else { if (i > 0) lp.topMargin = dp(8); }
            tv.setLayoutParams(lp);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTab(targetTab); }
            });
            sidebarMenu.addView(tv);
        }
    }

    private void addDriveSafeSubTabsBar(LinearLayout body, int activeGroup) {
        int[] subIds = null;
        String[] subLabels = null;
        if (activeGroup == 0) {
            subIds = new int[]{TAB_GARAGE, TAB_VEHICLE};
            subLabels = new String[]{"🚗 Garagem (58+ Carros)", "📋 Dados do Veículo"};
        } else if (activeGroup == 3) {
            subIds = new int[]{TAB_FUEL, TAB_REPORTS, TAB_MAINTENANCE, TAB_OBD2};
            subLabels = new String[]{"⛽ Abastec.", "🛣 Trajetos", "🔧 Manut.", "🔌 OBD2"};
        } else if (activeGroup == 4 || activeGroup == 5) {
            subIds = new int[]{TAB_SYSTEM, TAB_UPDATES, TAB_COMMUNITY};
            subLabels = new String[]{"📊 Sistema & RAM", "⬆ Atualizações", "💡 Sugestões & PIX"};
        }
        if (subIds == null) return;

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        blp.bottomMargin = dp(12);
        bar.setLayoutParams(blp);

        for (int i = 0; i < subIds.length; i++) {
            final int tabId = subIds[i];
            boolean sel = (tabId == activeTab);
            Button b = makeBtn(subLabels[i],
                    sel ? palette.accent : palette.btnBg,
                    sel ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            b.setBackground(makeRounded(sel ? palette.accent : palette.btnBg, sel ? palette.accent : palette.cardStroke, 12, sel ? 2 : 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (activeTab != tabId) selectTab(tabId);
                }
            });
            bar.addView(b);
        }
        body.addView(bar);
    }

    private void enforceDriveSafeConfigHeights(View v) {
        if (v == null) return;
        if (v instanceof Button) {
            Button b = (Button) v;
            b.setMinimumHeight(dp(50));
            ViewGroup.LayoutParams lp = b.getLayoutParams();
            if (lp != null && lp.height > 0 && lp.height < dp(50)) {
                lp.height = dp(50);
                b.setLayoutParams(lp);
            }
            if (b.getTextSize() < TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13.5f, getResources().getDisplayMetrics())) {
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            }
        } else if (v instanceof EditText) {
            EditText et = (EditText) v;
            et.setMinimumHeight(dp(48));
            ViewGroup.LayoutParams lp = et.getLayoutParams();
            if (lp != null && lp.height > 0 && lp.height < dp(48)) {
                lp.height = dp(48);
                et.setLayoutParams(lp);
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                enforceDriveSafeConfigHeights(vg.getChildAt(i));
            }
        }
    }

    private void selectTab(int tab) {
        stopPerfTicker();
        activeTab = tab;
        rebuildSidebar();
        contentPane.removeAllViews();

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.addView(body);
        contentPane.addView(sv);

        // Grouped Drive-Safe sub-tabs bar at top of content when category has multiple screens
        addDriveSafeSubTabsBar(body, getConfigGroupForTab(tab));

        if (tab == TAB_GARAGE) buildGarageTab(body);
        else if (tab == TAB_DRIVER_PROFILE) buildDriverProfileTab(body);
        else if (tab == TAB_CLOUD) buildCloudAccountTab(body);
        else if (tab == TAB_VEHICLE) buildVehicleTab(body);
        else if (tab == TAB_FUEL) buildFuelTab(body);
        else if (tab == TAB_REPORTS) buildReportsTab(body);
        else if (tab == TAB_MAINTENANCE) buildMaintenanceTab(body);
        else if (tab == TAB_OBD2) buildObd2Tab(body);
        else if (tab == TAB_SYSTEM) buildSystemTab(body);
        else if (tab == TAB_UPDATES) buildUpdatesTab(body);
        else buildCommunityTab(body);

        // Ensure ALL buttons & inputs inside every config tab meet Drive-Safe 3.0 minimum touch size!
        enforceDriveSafeConfigHeights(body);

        if (fontStyleManager != null) {
            fontStyleManager.applyToTree(getWindow().getDecorView(), palette != null && palette.isLight);
        }
        I18n.applyToViewTree(this, getWindow().getDecorView());
    }

    // =========================================================================
    // MONTE O SEU CARRO — INTERACTIVE 3/4 STUDIO CONFIGURATOR
    // =========================================================================
    private void buildMonteSeuCarroCard(LinearLayout body) {
        final CarCatalog.CarModel activeCar = carCatalog.getSelectedCar();
        final CloudGarageManager cloudMgr = new CloudGarageManager(this);
        boolean isPort = ScreenOrientationHelper.isPortrait(this);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(16), dp(14), dp(16), dp(16));
        outer.setBackground(makeRounded(Color.parseColor("#0A101D"), Color.parseColor("#1E293B"), 16, 1));
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        oLp.bottomMargin = dp(12);
        outer.setLayoutParams(oLp);

        TextView tTag = new TextView(this);
        tTag.setText("CONFIGURADOR INTERATIVO");
        tTag.setTextColor(Color.parseColor("#EF4444"));
        tTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tTag.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        outer.addView(tTag);

        TextView tTitle = new TextView(this);
        tTitle.setText("MONTE O SEU CARRO");
        tTitle.setTextColor(Color.WHITE);
        tTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
        tTitle.setTypeface(null, Typeface.BOLD);
        tTitle.setPadding(0, dp(2), 0, dp(2));
        outer.addView(tTitle);

        TextView tSub = new TextView(this);
        tSub.setText("Escolha o carro, o estilo (Original ou Rebaixado), a cor da lataria e teste os faróis + milha. É assim que ele aparece na tela principal da Garagem Viva.");
        tSub.setTextColor(Color.parseColor("#94A3B8"));
        tSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tSub.setPadding(0, 0, 0, dp(12));
        outer.addView(tSub);

        // Two-column split (Left: Live Studio Preview | Right: 1 Carro / 2 Estilo / 3 Cor)
        LinearLayout split = new LinearLayout(this);
        split.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        split.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- LEFT COLUMN: STUDIO PREVIEW + FAROL & VER NA GARAGEM VIVA ---
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f));

        LinearLayout previewBox = new LinearLayout(this);
        previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setPadding(dp(14), dp(12), dp(14), dp(10));
        GradientDrawable prevBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#0D1526"), Color.parseColor("#070C17"), Color.parseColor("#0D1B32")});
        prevBg.setCornerRadius(dp(14));
        prevBg.setStroke(dp(1), Color.parseColor("#24344D"));
        previewBox.setBackground(prevBg);

        // Preview Top Header (Car Name + Style + Clock)
        LinearLayout prevHdr = new LinearLayout(this);
        prevHdr.setOrientation(LinearLayout.HORIZONTAL);
        prevHdr.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView tvPrevName = new TextView(this);
        tvPrevName.setText(activeCar != null ? activeCar.name.toUpperCase(Locale.ROOT) : "HONDA FIT 2007 PRATA");
        tvPrevName.setTextColor(Color.WHITE);
        tvPrevName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        tvPrevName.setTypeface(null, Typeface.BOLD);
        nameCol.addView(tvPrevName);

        final TextView tvPrevStyle = new TextView(this);
        tvPrevStyle.setText((VivaCarConfig.isRebaixado(this) ? "Rebaixado" : "Original")
                + " • " + VivaCarConfig.getActiveColorLabel(this)
                + " • " + VivaCarConfig.getLightModeLabel(VivaCarConfig.getLightMode(this)));
        tvPrevStyle.setTextColor(Color.parseColor("#94A3B8"));
        tvPrevStyle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        nameCol.addView(tvPrevStyle);
        prevHdr.addView(nameCol);

        TextView tvPrevClock = new TextView(this);
        tvPrevClock.setText(new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date()));
        tvPrevClock.setTextColor(Color.parseColor("#CBD5E1"));
        tvPrevClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tvPrevClock.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        prevHdr.addView(tvPrevClock);
        previewBox.addView(prevHdr);

        // Live 3/4 Car Showcase View
        final VivaCarShowcaseView showcase = new VivaCarShowcaseView(this);
        showcase.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        showcase.setCarModel(activeCar, cloudMgr, carCatalog);
        showcase.setPaintColor(VivaCarConfig.getActivePaintColor(this));
        showcase.setRebaixado(VivaCarConfig.isRebaixado(this));
        showcase.setLightMode(VivaCarConfig.getLightMode(this));
        previewBox.addView(showcase);
        leftCol.addView(previewBox);

        // Preview Action Buttons (FAROL + VER NA GARAGEM VIVA)
        LinearLayout prevBtns = new LinearLayout(this);
        prevBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        pbLp.topMargin = dp(10);
        prevBtns.setLayoutParams(pbLp);

        final Button bFarol = makeBtn("💡 FAROL: " + VivaCarConfig.getLightModeLabel(VivaCarConfig.getLightMode(this)).toUpperCase(Locale.ROOT),
                Color.parseColor("#111A2E"), Color.parseColor("#E0F2FE"));
        bFarol.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        bFarol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        View.OnClickListener cycleLightAction = new View.OnClickListener() {
            @Override public void onClick(View v) {
                int next = VivaCarConfig.cycleLightMode(ConfigActivity.this);
                showcase.setLightMode(next);
                bFarol.setText("💡 FAROL: " + VivaCarConfig.getLightModeLabel(next).toUpperCase(Locale.ROOT));
                tvPrevStyle.setText((VivaCarConfig.isRebaixado(ConfigActivity.this) ? "Rebaixado" : "Original")
                        + " • " + VivaCarConfig.getActiveColorLabel(ConfigActivity.this)
                        + " • " + VivaCarConfig.getLightModeLabel(next));
            }
        };
        bFarol.setOnClickListener(cycleLightAction);
        showcase.setOnClickListener(cycleLightAction);
        prevBtns.addView(bFarol);

        final boolean allowSkin3Card = SkinConfig.canUseSkin3(this);
        Button bUseViva = makeBtn(allowSkin3Card ? "✨ VER NA GARAGEM VIVA" : "🔒 GARAGEM VIVA (TESTER)",
                allowSkin3Card ? Color.parseColor("#1D4ED8") : Color.parseColor("#1E293B"),
                allowSkin3Card ? Color.WHITE : Color.parseColor("#94A3B8"));
        bUseViva.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        LinearLayout.LayoutParams uvLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        uvLp.leftMargin = dp(8);
        bUseViva.setLayoutParams(uvLp);
        bUseViva.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!SkinConfig.canUseSkin3(ConfigActivity.this)) {
                    Toast.makeText(ConfigActivity.this, "A Skin 3 (Garagem Viva) está liberada apenas para contas Testadores Beta.", Toast.LENGTH_LONG).show();
                    return;
                }
                SkinConfig.setActiveSkin(ConfigActivity.this, SkinConfig.SKIN_GARAGEM_VIVA);
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Garagem Viva ativada com seu carro personalizado!", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
        prevBtns.addView(bUseViva);
        leftCol.addView(prevBtns);
        split.addView(leftCol);

        // --- RIGHT COLUMN: 1 CARRO | 2 ESTILO | 3 COR DA LATARIA ---
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setPadding(dp(14), dp(12), dp(14), dp(12));
        rightCol.setBackground(makeRounded(Color.parseColor("#0F172A"), Color.parseColor("#1E293B"), 14, 1));
        LinearLayout.LayoutParams rcLp = isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f);
        if (isPort) rcLp.topMargin = dp(12);
        else rcLp.leftMargin = dp(14);
        rightCol.setLayoutParams(rcLp);

        // 1 CARRO
        TextView t1 = new TextView(this);
        t1.setText("1  CARRO (MODELOS 3/4 ESTÚDIO)");
        t1.setTextColor(Color.parseColor("#94A3B8"));
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        t1.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        rightCol.addView(t1);

        LinearLayout carPickRow = new LinearLayout(this);
        carPickRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cprLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        cprLp.topMargin = dp(6);
        cprLp.bottomMargin = dp(12);
        carPickRow.setLayoutParams(cprLp);

        boolean isFit = activeCar != null && activeCar.id != null && activeCar.id.contains("honda_fit");
        boolean isOnix = activeCar != null && activeCar.id != null && activeCar.id.contains("onix");

        Button bFit = makeBtn((isFit ? "✓ " : "") + "Fit 2007",
                isFit ? Color.parseColor("#1E3A8A") : Color.parseColor("#162033"),
                isFit ? Color.WHITE : Color.parseColor("#CBD5E1"));
        bFit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        bFit.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bFit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                carCatalog.setSelectedCarId("honda_fit_2007_prata");
                driverProfileManager.saveCurrentStateToActiveProfile();
                selectTab(TAB_GARAGE);
            }
        });
        carPickRow.addView(bFit);

        Button bOnix = makeBtn((isOnix ? "✓ " : "") + "Onix 2020",
                isOnix ? Color.parseColor("#1E3A8A") : Color.parseColor("#162033"),
                isOnix ? Color.WHITE : Color.parseColor("#CBD5E1"));
        bOnix.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        LinearLayout.LayoutParams onLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        onLp.leftMargin = dp(6);
        bOnix.setLayoutParams(onLp);
        bOnix.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                carCatalog.setSelectedCarId("chevrolet_onix_2020_preto");
                driverProfileManager.saveCurrentStateToActiveProfile();
                selectTab(TAB_GARAGE);
            }
        });
        carPickRow.addView(bOnix);

        Button bTrocar = makeBtn("Trocar", Color.parseColor("#0B253A"), Color.parseColor("#38BDF8"));
        bTrocar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.78f);
        trLp.leftMargin = dp(6);
        bTrocar.setLayoutParams(trLp);
        bTrocar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final List<CarCatalog.CarModel> all = carCatalog.getAllCars();
                String[] names = new String[all.size()];
                for (int i = 0; i < all.size(); i++) names[i] = all.get(i).name;
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Escolha seu Carro")
                        .setItems(names, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                carCatalog.setSelectedCarId(all.get(w).id);
                                driverProfileManager.saveCurrentStateToActiveProfile();
                                selectTab(TAB_GARAGE);
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        carPickRow.addView(bTrocar);
        rightCol.addView(carPickRow);

        // 2 ESTILO (ORIGINAL | REBAIXADO)
        TextView t2 = new TextView(this);
        t2.setText("2  ESTILO");
        t2.setTextColor(Color.parseColor("#94A3B8"));
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        t2.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        rightCol.addView(t2);

        LinearLayout styleRow = new LinearLayout(this);
        styleRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        stLp.topMargin = dp(6);
        stLp.bottomMargin = dp(12);
        styleRow.setLayoutParams(stLp);

        final boolean isReb = VivaCarConfig.isRebaixado(this);
        final Button bOrig = new Button(this);
        bOrig.setText("ORIGINAL");
        bOrig.setAllCaps(false);
        bOrig.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        bOrig.setTypeface(null, Typeface.BOLD);
        bOrig.setTextColor(Color.WHITE);
        bOrig.setBackground(makeRounded(
                !isReb ? Color.parseColor("#2A1219") : Color.parseColor("#111827"),
                !isReb ? Color.parseColor("#EF4444") : Color.parseColor("#283548"), 10, !isReb ? 2 : 1));
        bOrig.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final Button bReb = new Button(this);
        bReb.setText("REBAIXADO");
        bReb.setAllCaps(false);
        bReb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        bReb.setTypeface(null, Typeface.BOLD);
        bReb.setTextColor(Color.WHITE);
        bReb.setBackground(makeRounded(
                isReb ? Color.parseColor("#2A1219") : Color.parseColor("#111827"),
                isReb ? Color.parseColor("#EF4444") : Color.parseColor("#283548"), 10, isReb ? 2 : 1));
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rbLp.leftMargin = dp(8);
        bReb.setLayoutParams(rbLp);

        bOrig.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                VivaCarConfig.setStyle(ConfigActivity.this, VivaCarConfig.STYLE_ORIGINAL);
                showcase.setRebaixado(false);
                bOrig.setBackground(makeRounded(Color.parseColor("#2A1219"), Color.parseColor("#EF4444"), 10, 2));
                bReb.setBackground(makeRounded(Color.parseColor("#111827"), Color.parseColor("#283548"), 10, 1));
                tvPrevStyle.setText("Original • " + VivaCarConfig.getActiveColorLabel(ConfigActivity.this)
                        + " • " + VivaCarConfig.getLightModeLabel(VivaCarConfig.getLightMode(ConfigActivity.this)));
            }
        });
        bReb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                VivaCarConfig.setStyle(ConfigActivity.this, VivaCarConfig.STYLE_REBAIXADO);
                showcase.setRebaixado(true);
                bReb.setBackground(makeRounded(Color.parseColor("#2A1219"), Color.parseColor("#EF4444"), 10, 2));
                bOrig.setBackground(makeRounded(Color.parseColor("#111827"), Color.parseColor("#283548"), 10, 1));
                tvPrevStyle.setText("Rebaixado • " + VivaCarConfig.getActiveColorLabel(ConfigActivity.this)
                        + " • " + VivaCarConfig.getLightModeLabel(VivaCarConfig.getLightMode(ConfigActivity.this)));
            }
        });
        styleRow.addView(bOrig);
        styleRow.addView(bReb);
        rightCol.addView(styleRow);

        // 3 COR DA LATARIA (2 rows x 7 glossy circular swatches)
        TextView t3 = new TextView(this);
        t3.setText("3  COR DA LATARIA");
        t3.setTextColor(Color.parseColor("#94A3B8"));
        t3.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        t3.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        rightCol.addView(t3);

        final TextView tvColorLabel = new TextView(this);
        tvColorLabel.setText("Cor: " + VivaCarConfig.getActiveColorLabel(this));
        tvColorLabel.setTextColor(Color.parseColor("#CBD5E1"));
        tvColorLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvColorLabel.setTypeface(null, Typeface.BOLD);
        tvColorLabel.setPadding(0, dp(8), 0, 0);

        String activeColorId = VivaCarConfig.getColorId(this);
        for (int rowIdx = 0; rowIdx < 2; rowIdx++) {
            LinearLayout swRow = new LinearLayout(this);
            swRow.setOrientation(LinearLayout.HORIZONTAL);
            swRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            swLp.topMargin = dp(8);
            swRow.setLayoutParams(swLp);

            for (int colIdx = 0; colIdx < 7; colIdx++) {
                int idx = rowIdx * 7 + colIdx;
                if (idx >= VivaCarConfig.SWATCHES.length) break;
                final VivaCarConfig.PaintOption opt = VivaCarConfig.SWATCHES[idx];
                boolean sel = opt.id.equals(activeColorId);

                FrameLayout swWrap = new FrameLayout(this);
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, dp(42), 1f);
                swWrap.setLayoutParams(wlp);

                View dot = new View(this);
                int dSz = dp(36);
                FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dSz, dSz, Gravity.CENTER);
                dot.setLayoutParams(dlp);

                GradientDrawable circle;
                if (opt.isRainbow) {
                    circle = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                            new int[]{Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA});
                } else {
                    circle = new GradientDrawable();
                    circle.setColor(opt.swatchColor);
                }
                circle.setShape(GradientDrawable.OVAL);
                circle.setStroke(dp(sel ? 3 : 1), sel ? Color.WHITE : Color.parseColor("#475569"));
                dot.setBackground(circle);
                swWrap.addView(dot);

                swWrap.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (opt.isRainbow) {
                            openCustomPaintColorDialog(showcase, tvColorLabel, tvPrevStyle);
                            return;
                        }
                        VivaCarConfig.setColorId(ConfigActivity.this, opt.id);
                        showcase.setPaintColor(VivaCarConfig.getActivePaintColor(ConfigActivity.this));
                        tvColorLabel.setText("Cor: " + opt.label);
                        tvPrevStyle.setText((VivaCarConfig.isRebaixado(ConfigActivity.this) ? "Rebaixado" : "Original")
                                + " • " + opt.label
                                + " • " + VivaCarConfig.getLightModeLabel(VivaCarConfig.getLightMode(ConfigActivity.this)));
                        selectTab(TAB_GARAGE);
                    }
                });
                swRow.addView(swWrap);
            }
            rightCol.addView(swRow);
        }
        rightCol.addView(tvColorLabel);

        split.addView(rightCol);
        outer.addView(split);
        body.addView(outer);
    }

    private void openCustomPaintColorDialog(final VivaCarShowcaseView showcase,
                                            final TextView tvColorLabel,
                                            final TextView tvPrevStyle) {
        int cur = VivaCarConfig.getCustomColor(this);
        final int[] rgb = new int[]{Color.red(cur), Color.green(cur), Color.blue(cur)};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(10));

        final View preview = new View(this);
        preview.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        preview.setBackground(makeRounded(cur, Color.WHITE, 10, 1));
        box.addView(preview);

        final String[] names = new String[]{"Vermelho (R)", "Verde (G)", "Azul (B)"};
        for (int i = 0; i < 3; i++) {
            final int ch = i;
            TextView lbl = new TextView(this);
            lbl.setText(names[i] + ": " + rgb[i]);
            lbl.setTextColor(Color.WHITE);
            lbl.setPadding(0, dp(8), 0, dp(2));
            box.addView(lbl);

            android.widget.SeekBar sb = new android.widget.SeekBar(this);
            sb.setMax(255);
            sb.setProgress(rgb[i]);
            final TextView fLbl = lbl;
            sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean u) {
                    rgb[ch] = p;
                    fLbl.setText(names[ch] + ": " + p);
                    int c = Color.rgb(rgb[0], rgb[1], rgb[2]);
                    preview.setBackground(makeRounded(c, Color.WHITE, 10, 1));
                    showcase.setPaintColor(c);
                }
                @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
                @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
            });
            box.addView(sb);
        }

        new AlertDialog.Builder(this)
                .setTitle("🎨 Cor Personalizada da Lataria")
                .setView(box)
                .setPositiveButton("Aplicar Cor", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int c = Color.rgb(rgb[0], rgb[1], rgb[2]);
                        VivaCarConfig.setCustomColor(ConfigActivity.this, c);
                        showcase.setPaintColor(c);
                        tvColorLabel.setText("Cor: Personalizada");
                        tvPrevStyle.setText((VivaCarConfig.isRebaixado(ConfigActivity.this) ? "Rebaixado" : "Original")
                                + " • Personalizada • " + VivaCarConfig.getLightModeLabel(VivaCarConfig.getLightMode(ConfigActivity.this)));
                        selectTab(TAB_GARAGE);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // =========================================================================
    // TAB 0: GARAGE & ONLINE REAR-VIEW CAR SEARCH
    // =========================================================================
    private void buildGarageTab(LinearLayout body) {
        body.addView(makePageHeader("Monte o Seu Carro & Garagem",
                "Personalize o carro, estilo (Original ou Rebaixado), cor da lataria e faróis — sincronizado ao vivo na Garagem Viva."));

        // "MONTE O SEU CARRO" Interactive 2-Column Studio Configurator
        buildMonteSeuCarroCard(body);

        // Quick Default Launcher / System Theme bar
        buildDefaultLauncherCard(body, true);

        // Search bar
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = dp(10);
        searchRow.setLayoutParams(srLp);

        final EditText etQuery = makeInput("Ex: Honda Fit 2007 prata, Corolla 2020 preto, Civic branco...");
        etQuery.setLayoutParams(new LinearLayout.LayoutParams(0, dp(46), 1f));
        searchRow.addView(etQuery);

        Button btnSearch = makeBtn("Buscar Traseira Online", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(dp(210), dp(46));
        bsLp.leftMargin = dp(10);
        btnSearch.setLayoutParams(bsLp);
        searchRow.addView(btnSearch);
        body.addView(searchRow);

        // Quick Top 50 Brazil 2026 row: 1-tap catalog + 1-tap batch download of +15 cars
        LinearLayout top50Row = new LinearLayout(this);
        top50Row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams t50Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        t50Lp.topMargin = dp(8);
        top50Row.setLayoutParams(t50Lp);

        Button btnTop50 = makeBtn("Catálogo Top 50 Brasil 2026", palette.btnBg, palette.accent2);
        btnTop50.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btnTop50.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        btnTop50.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String[] top50 = new String[]{
                        "Fiat Strada vermelho", "Volkswagen Polo azul", "Volkswagen Tera branco", "Fiat Argo cinza",
                        "Volkswagen T-Cross prata", "Chevrolet Onix preto", "BYD Dolphin Mini verde", "Hyundai HB20 azul",
                        "Hyundai Creta branco", "Volkswagen Saveiro prata", "Fiat Mobi vermelho", "Renault Kwid laranja",
                        "Chevrolet Tracker azul", "Toyota Yaris Cross cinza", "Jeep Compass verde", "Volkswagen Nivus cinza",
                        "Fiat Fastback preto", "Toyota Hilux branco", "Fiat Toro vinho", "Toyota Corolla Cross azul",
                        "Jeep Renegade laranja", "Nissan Kicks vermelho", "Fiat Pulse azul", "Chevrolet Onix Plus prata",
                        "Fiat Cronos branco", "Honda HR-V azul", "Toyota Corolla preto", "Volkswagen Virtus cinza",
                        "BYD Song Plus azul", "GWM Haval H6 cinza", "Caoa Chery Tiggo 7 vermelho", "Renault Kardian laranja",
                        "Ford Ranger azul", "Chevrolet S10 cinza", "Ram Rampage vermelho", "Chevrolet Montana verde",
                        "Citroen Basalt vermelho", "BYD Dolphin azul", "Peugeot 2008 cinza", "Chevrolet Spin branco",
                        "Honda City cinza", "Honda City Hatch vermelho", "Jeep Commander marrom", "Renault Duster verde",
                        "Peugeot 208 azul", "Citroen C3 azul", "Caoa Chery Tiggo 5X branco", "BYD King preto",
                        "Nissan Versa vermelho", "Mitsubishi Triton laranja"
                };
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Top 50 Mais Vendidos Brasil 2026")
                        .setItems(top50, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                etQuery.setText(top50[which]);
                                btnSearch.performClick();
                            }
                        })
                        .setNegativeButton("Fechar", null)
                        .show();
            }
        });
        top50Row.addView(btnTop50);

        final Button btnBatchTop = makeBtn(isBatchDownloadingCars ? "Parar Download em Lote" : "Baixar 16 Restantes Top 50 (1 Toque)",
                palette.btnBg, palette.accent);
        btnBatchTop.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f);
        btLp.leftMargin = dp(8);
        btnBatchTop.setLayoutParams(btLp);
        btnBatchTop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleBatchDownloadTopCars(btnBatchTop); }
        });
        top50Row.addView(btnBatchTop);

        Button btnReqNewCar = makeBtn("+ Solicitar Carro", palette.btnBg, Color.parseColor("#2EE59D"));
        btnReqNewCar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams rqLp = new LinearLayout.LayoutParams(dp(145), ViewGroup.LayoutParams.MATCH_PARENT);
        rqLp.leftMargin = dp(8);
        btnReqNewCar.setLayoutParams(rqLp);
        btnReqNewCar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                TripComputerStore.VehicleProfile vp = store.loadVehicle();
                openCarRequestDialog(vp != null ? vp.model : "", vp != null ? vp.year : "");
            }
        });
        top50Row.addView(btnReqNewCar);
        body.addView(top50Row);

        tvSearchStatus = new TextView(this);
        tvSearchStatus.setTextColor(palette.textSecondary);
        tvSearchStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvSearchStatus.setPadding(0, dp(6), 0, dp(6));
        body.addView(tvSearchStatus);

        searchResultsBox = new LinearLayout(this);
        searchResultsBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(searchResultsBox);

        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String q = etQuery.getText().toString().trim();
                if (q.isEmpty()) {
                    Toast.makeText(ConfigActivity.this, "Digite o nome/modelo do carro (ex: Honda Fit 2007 prata)", Toast.LENGTH_SHORT).show();
                    return;
                }
                tvSearchStatus.setText("Buscando fotos da traseira de \"" + q + "\" na internet...");
                searchResultsBox.removeAllViews();
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final List<CarImageSearcher.SearchResult> found = CarImageSearcher.searchRearCarImages(q);
                        uiHandler.post(new Runnable() {
                            @Override public void run() { renderSearchResults(q, found); }
                        });
                    }
                });
            }
        });

        // License Plate Visibility & Per-Car Position Bar on Garage tab
        LinearLayout plateBar = new LinearLayout(this);
        plateBar.setOrientation(LinearLayout.HORIZONTAL);
        plateBar.setGravity(Gravity.CENTER_VERTICAL);
        plateBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        plateBar.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.topMargin = dp(8);
        plateBar.setLayoutParams(pbLp);

        final CheckBox cbShowHomePlate = new CheckBox(this);
        cbShowHomePlate.setText("Exibir placa no carro da Tela Principal");
        cbShowHomePlate.setTextColor(palette.textPrimary);
        cbShowHomePlate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbShowHomePlate.setTypeface(null, Typeface.BOLD);
        cbShowHomePlate.setChecked(carCatalog.isHomePlateVisible());
        cbShowHomePlate.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f));
        cbShowHomePlate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                carCatalog.setHomePlateVisible(cbShowHomePlate.isChecked());
                Toast.makeText(ConfigActivity.this,
                        cbShowHomePlate.isChecked() ? "Placa ATIVADA no carro da Home!" : "Placa OCULTA no carro da Home!",
                        Toast.LENGTH_SHORT).show();
            }
        });
        plateBar.addView(cbShowHomePlate);

        Button btnAdjustPlate = makeBtn("🔢 Ajustar Posição da Placa", palette.btnBg, palette.accent);
        btnAdjustPlate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(dp(230), dp(46));
        apLp.leftMargin = dp(8);
        btnAdjustPlate.setLayoutParams(apLp);
        btnAdjustPlate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                CarCatalog.CarModel active = carCatalog.getSelectedCar();
                PlatePositionDialog.show(ConfigActivity.this, carCatalog, active, palette, new Runnable() {
                    @Override public void run() {
                        cbShowHomePlate.setChecked(carCatalog.isHomePlateVisible());
                    }
                });
            }
        });
        plateBar.addView(btnAdjustPlate);
        body.addView(plateBar);

        // Installed / Saved Garage section
        TextView sec = new TextView(this);
        sec.setText("CARROS NA SUA GARAGEM (TOQUE PARA USAR NA TELA PRINCIPAL)");
        sec.setTextColor(palette.accent);
        sec.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sec.setTypeface(null, Typeface.BOLD);
        sec.setPadding(0, dp(14), 0, dp(8));
        body.addView(sec);

        List<CarCatalog.CarModel> cars = carCatalog.getAllCars();
        String curId = carCatalog.getSelectedCarId();
        int cols = 3;
        for (int i = 0; i < cars.size(); i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(10);
            row.setLayoutParams(rlp);

            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                if (idx >= cars.size()) {
                    View sp = new View(this);
                    sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                    row.addView(sp);
                    continue;
                }
                final CarCatalog.CarModel car = cars.get(idx);
                boolean selected = car.id.equals(curId);

                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(8), dp(8), dp(8), dp(8));
                card.setBackground(makeRounded(palette.bg, selected ? palette.accent : palette.cardStroke, 12, selected ? 2 : 1));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) clp.leftMargin = dp(8);
                card.setLayoutParams(clp);

                ImageView iv = new ImageView(this);
                iv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(126)));
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                Bitmap bmp = carCatalog.loadBitmap(car, 260);
                if (bmp != null) iv.setImageBitmap(bmp);
                card.addView(iv);

                TextView tvName = new TextView(this);
                tvName.setText(car.name + (selected ? "  [ATIVO]" : ""));
                tvName.setTextColor(selected ? palette.accent : palette.textPrimary);
                tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                tvName.setTypeface(null, Typeface.BOLD);
                tvName.setSingleLine(true);
                tvName.setEllipsize(TextUtils.TruncateAt.END);
                tvName.setPadding(0, dp(6), 0, dp(2));
                card.addView(tvName);

                String activeColorId = carCatalog.getCarColorId(car);
                CarPaintRecolorer.CarColorOption activeColorOpt = CarPaintRecolorer.getColorById(activeColorId);
                LinearLayout colorTagRow = new LinearLayout(this);
                colorTagRow.setOrientation(LinearLayout.HORIZONTAL);
                colorTagRow.setGravity(Gravity.CENTER_VERTICAL);
                colorTagRow.setPadding(0, 0, 0, dp(5));

                View swatchDot = new View(this);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(activeColorOpt.swatchColor);
                dotBg.setStroke(dp(1), palette.textSecondary);
                swatchDot.setBackground(dotBg);
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
                dotLp.rightMargin = dp(5);
                swatchDot.setLayoutParams(dotLp);
                colorTagRow.addView(swatchDot);

                TextView tvColorLbl = new TextView(this);
                tvColorLbl.setText("Cor: " + activeColorOpt.name);
                tvColorLbl.setTextColor(palette.textSecondary);
                tvColorLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                tvColorLbl.setSingleLine(true);
                tvColorLbl.setEllipsize(TextUtils.TruncateAt.END);
                colorTagRow.addView(tvColorLbl);
                card.addView(colorTagRow);

                LinearLayout actRow = new LinearLayout(this);
                actRow.setOrientation(LinearLayout.HORIZONTAL);
                Button bUse = makeBtn(selected ? "Ativo" : "Usar",
                        selected ? palette.accent : palette.btnBg,
                        selected ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : palette.textPrimary);
                bUse.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                bUse.setLayoutParams(new LinearLayout.LayoutParams(0, dp(34), 1f));
                bUse.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        carCatalog.setSelectedCarId(car.id);
                        Toast.makeText(ConfigActivity.this, "Carro ativo: " + car.name, Toast.LENGTH_SHORT).show();
                        selectTab(TAB_GARAGE);
                    }
                });
                actRow.addView(bUse);

                Button bColor = makeBtn("Trocar Cor", palette.btnBg, palette.accent2);
                bColor.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(0, dp(34), 1.05f);
                clrLp.leftMargin = dp(5);
                bColor.setLayoutParams(clrLp);
                bColor.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { openCarColorPickerDialog(car); }
                });
                actRow.addView(bColor);

                if (car.customFilePath != null) {
                    Button bDel = makeBtn("✕", palette.btnBg, Color.parseColor("#FF5252"));
                    bDel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(38), dp(34));
                    dlp.leftMargin = dp(6);
                    bDel.setLayoutParams(dlp);
                    bDel.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            new File(car.customFilePath).delete();
                            Toast.makeText(ConfigActivity.this, "Removido da garagem", Toast.LENGTH_SHORT).show();
                            selectTab(TAB_GARAGE);
                        }
                    });
                    actRow.addView(bDel);
                }
                card.addView(actRow);
                row.addView(card);
            }
            body.addView(row);
        }
    }

    private void toggleBatchDownloadTopCars(final Button btnBatch) {
        if (isBatchDownloadingCars) {
            isBatchDownloadingCars = false;
            btnBatch.setText("Baixar 16 Restantes Top 50 (1 Toque)");
            return;
        }
        final String[][] pack = new String[][]{
                {"#32 Renault Kardian Laranja", "Renault Kardian traseira laranja"},
                {"#33 Ford Ranger Azul", "Ford Ranger traseira azul"},
                {"#35 Ram Rampage Vermelho", "Ram Rampage traseira vermelho"},
                {"#36 Chevrolet Montana Verde", "Chevrolet Montana traseira verde"},
                {"#37 Citroen Basalt Vermelho", "Citroen Basalt traseira vermelho"},
                {"#38 BYD Dolphin Azul", "BYD Dolphin traseira azul"},
                {"#39 Peugeot 2008 Cinza", "Peugeot 2008 traseira cinza"},
                {"#40 Chevrolet Spin Branco", "Chevrolet Spin traseira branco"},
                {"#42 Honda City Hatch Vermelho", "Honda City Hatch traseira vermelho"},
                {"#43 Jeep Commander Marrom", "Jeep Commander traseira marrom"},
                {"#44 Renault Duster Verde", "Renault Duster traseira verde"},
                {"#45 Peugeot 208 Azul", "Peugeot 208 traseira azul"},
                {"#47 Caoa Chery Tiggo 5X Branco", "Caoa Chery Tiggo 5X traseira branco"},
                {"#48 BYD King Preto", "BYD King traseira preto"},
                {"#49 Nissan Versa Vermelho", "Nissan Versa traseira vermelho"},
                {"#50 Mitsubishi Triton Laranja", "Mitsubishi L200 Triton traseira laranja"}
        };
        isBatchDownloadingCars = true;
        btnBatch.setText("Baixando 0/" + pack.length + " (Parar)");
        if (tvSearchStatus != null) {
            tvSearchStatus.setText("Baixando os 16 modelos restantes para completar 50/50 Top Brasil na sua garagem...");
        }
        bg.execute(new Runnable() {
            @Override public void run() {
                int added = 0;
                for (int i = 0; i < pack.length && isBatchDownloadingCars; i++) {
                    final int idx = i + 1;
                    final String displayName = pack[i][0];
                    final String query = pack[i][1];
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            btnBatch.setText("Baixando " + idx + "/" + pack.length + " (Parar)");
                            if (tvSearchStatus != null) {
                                tvSearchStatus.setText("Buscando traseira (" + idx + "/" + pack.length + "): " + displayName + "...");
                            }
                        }
                    });
                    List<CarImageSearcher.SearchResult> found = CarImageSearcher.searchRearCarImages(query);
                    if (found != null && !found.isEmpty()) {
                        for (int r = 0; r < Math.min(3, found.size()); r++) {
                            File saved = CarImageSearcher.saveCarToGarage(displayName, found.get(r).fullUrl, found.get(r).thumbUrl);
                            if (saved != null) {
                                added++;
                                break;
                            }
                        }
                    }
                }
                final int totalAdded = added;
                isBatchDownloadingCars = false;
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        btnBatch.setText("Baixar +15 Carros Top 2026 (1 Toque)");
                        Toast.makeText(ConfigActivity.this,
                                "Pack Top 2026 concluído! " + totalAdded + " carro(s) adicionados à garagem.",
                                Toast.LENGTH_LONG).show();
                        if (activeTab == TAB_GARAGE) selectTab(TAB_GARAGE);
                    }
                });
            }
        });
    }

    private void renderSearchResults(final String queryName, List<CarImageSearcher.SearchResult> found) {
        searchResultsBox.removeAllViews();
        if (found == null || found.isEmpty()) {
            tvSearchStatus.setText("Nenhuma foto encontrada para \"" + queryName + "\". Tente outro nome ou verifique o Wi-Fi.");
            return;
        }
        tvSearchStatus.setText("Encontradas " + found.size() + " fotos! Toque em qualquer foto para adicionar à sua garagem:");

        int cols = 3;
        for (int i = 0; i < found.size(); i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(8);
            row.setLayoutParams(rlp);

            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                if (idx >= found.size()) {
                    View sp = new View(this);
                    sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                    row.addView(sp);
                    continue;
                }
                final CarImageSearcher.SearchResult res = found.get(idx);
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setPadding(dp(6), dp(6), dp(6), dp(6));
                tile.setBackground(makeRounded(palette.bg, palette.accent2, 10, 1));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) tlp.leftMargin = dp(8);
                tile.setLayoutParams(tlp);

                final ImageView iv = new ImageView(this);
                iv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(115)));
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundColor(Color.parseColor("#0A0F18"));
                tile.addView(iv);

                Button btnAdd = makeBtn("+ Adicionar à Garagem", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
                btnAdd.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
                alp.topMargin = dp(6);
                btnAdd.setLayoutParams(alp);
                tile.addView(btnAdd);

                bg.execute(new Runnable() {
                    @Override public void run() {
                        final Bitmap tb = CarImageSearcher.downloadBitmap(res.thumbUrl, 260);
                        if (tb != null) {
                            uiHandler.post(new Runnable() {
                                @Override public void run() { iv.setImageBitmap(tb); }
                            });
                        }
                    }
                });

                View.OnClickListener saveClick = new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        tvSearchStatus.setText("Baixando e salvando \"" + queryName + "\" na garagem...");
                        bg.execute(new Runnable() {
                            @Override public void run() {
                                final File saved = CarImageSearcher.saveCarToGarage(queryName, res.fullUrl, res.thumbUrl);
                                uiHandler.post(new Runnable() {
                                    @Override public void run() {
                                        if (saved != null) {
                                            carCatalog.setSelectedCarId("custom:" + saved.getAbsolutePath());
                                            Toast.makeText(ConfigActivity.this,
                                                    "Salvo na garagem e aplicado na Home: " + queryName,
                                                    Toast.LENGTH_LONG).show();
                                            selectTab(TAB_GARAGE);
                                        } else {
                                            Toast.makeText(ConfigActivity.this, "Falha ao baixar esta imagem; tente outra foto", Toast.LENGTH_SHORT).show();
                                        }
                                    }
                                });
                            }
                        });
                    }
                };
                iv.setOnClickListener(saveClick);
                btnAdd.setOnClickListener(saveClick);
                row.addView(tile);
            }
            searchResultsBox.addView(row);
        }
    }

    // =========================================================================
    // TAB 1: VEHICLE PROFILE REGISTRATION
    // =========================================================================
    private void buildVehicleTab(LinearLayout body) {
        body.addView(makePageHeader("Cadastro do Veículo (Computador de Bordo)",
                "Cadastre os dados do seu carro para cálculos precisos de autonomia, custo/km e odômetro."));

        final TripComputerStore.VehicleProfile v = store.loadVehicle();

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(14), dp(12), dp(14), dp(14));
        form.setBackground(makeRounded(palette.bg, palette.cardStroke, 14, 1));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(12);
        form.setLayoutParams(flp);

        final EditText etModel = makeInput("Ex: Honda Fit 1.4 LX");
        etModel.setText(v.model);
        final EditText etYear = makeNumberInput("Ex: 2007", false);
        etYear.setText(v.year);
        form.addView(makeFormPair("Modelo do Carro", etModel, "Ano", etYear));

        final EditText etPlate = makeInput("Ex: ABC-1D23");
        etPlate.setText(v.plate);
        final EditText etOdo = makeNumberInput("Ex: 145000", true);
        etOdo.setText(v.currentOdometerKm > 0 ? String.format(Locale.US, "%.1f", v.currentOdometerKm) : "");
        form.addView(makeFormPair("Placa", etPlate, "Quilometragem Atual (km)", etOdo));

        final EditText etTank = makeNumberInput("Ex: 42", true);
        etTank.setText(String.format(Locale.US, "%.0f", v.tankCapacityL));
        final EditText etPrice = makeNumberInput("Ex: 5.99", true);
        etPrice.setText(String.format(Locale.US, "%.2f", v.lastFuelPrice));
        form.addView(makeFormPair("Capacidade do Tanque (Litros)", etTank, "Valor do Litro (R$)", etPrice));

        final EditText etOwnerEmail = makeInput("Ex: seuemail@gmail.com (rastreamento e relatórios)");
        etOwnerEmail.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        etOwnerEmail.setText(v.ownerEmail);
        final EditText etOwnerWhats = makeInput("Ex: (62) 99605-0321 (link do rastreador)");
        etOwnerWhats.setInputType(InputType.TYPE_CLASS_PHONE);
        etOwnerWhats.setText(v.ownerWhatsApp);
        form.addView(makeFormPair("E-mail (Rastreamento & Relatórios)", etOwnerEmail, "WhatsApp (Rastreamento)", etOwnerWhats));

        // Fuel type pills
        TextView lblFuel = new TextView(this);
        lblFuel.setText("Tipo de Combustível Principal");
        lblFuel.setTextColor(palette.textSecondary);
        lblFuel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lblFuel.setPadding(0, dp(10), 0, dp(6));
        form.addView(lblFuel);

        final String[] chosenFuel = new String[]{v.defaultFuel};
        final LinearLayout fuelRow = new LinearLayout(this);
        fuelRow.setOrientation(LinearLayout.HORIZONTAL);
        fuelRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        final String[] fuelOpts = new String[]{"Gasolina", "Etanol", "Diesel", "Flex"};
        renderFuelSelector(fuelRow, fuelOpts, chosenFuel);
        form.addView(fuelRow);

        Button btnSave = makeBtn("Salvar Dados do Veículo", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        svLp.topMargin = dp(16);
        btnSave.setLayoutParams(svLp);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.model = etModel.getText().toString().trim();
                v.year = etYear.getText().toString().trim();
                v.plate = etPlate.getText().toString().trim().toUpperCase(Locale.US);
                v.defaultFuel = chosenFuel[0];
                v.tankCapacityL = parseDoubleSafe(etTank.getText().toString(), 42.0);
                v.lastFuelPrice = parseDoubleSafe(etPrice.getText().toString(), 5.99);
                v.currentOdometerKm = parseDoubleSafe(etOdo.getText().toString(), v.currentOdometerKm);
                v.ownerEmail = etOwnerEmail.getText().toString().trim();
                v.ownerWhatsApp = etOwnerWhats.getText().toString().trim();
                store.saveVehicle(v);
                Toast.makeText(ConfigActivity.this, "Veículo e contatos de rastreamento salvos!", Toast.LENGTH_SHORT).show();
            }
        });
        form.addView(btnSave);

        Button btnPlatePosVeh = makeBtn("🔢 Posição / Ocultar Placa no Carro da Home", palette.btnBg, palette.accent);
        LinearLayout.LayoutParams ppvLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        ppvLp.topMargin = dp(10);
        btnPlatePosVeh.setLayoutParams(ppvLp);
        btnPlatePosVeh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                CarCatalog.CarModel active = carCatalog.getSelectedCar();
                PlatePositionDialog.show(ConfigActivity.this, carCatalog, active, palette, null);
            }
        });
        form.addView(btnPlatePosVeh);
        body.addView(form);

        // ZERO-SERVER VEHICLE TRACKING & CAMERA REPORT CARD
        LinearLayout trkCard = new LinearLayout(this);
        trkCard.setOrientation(LinearLayout.VERTICAL);
        trkCard.setPadding(dp(14), dp(12), dp(14), dp(14));
        trkCard.setBackground(makeRounded(palette.bg, palette.accent, 14, 1));
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tclp.topMargin = dp(12);
        trkCard.setLayoutParams(tclp);

        TextView trkHdr = new TextView(this);
        trkHdr.setText("📍 RASTREAMENTO DO CARRO & FOTOS DAS CÂMERAS (SEM SERVIDOR PRÓPRIO)");
        trkHdr.setTextColor(palette.accent);
        trkHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        trkHdr.setTypeface(null, Typeface.BOLD);
        trkCard.addView(trkHdr);

        TextView trkSub = new TextView(this);
        trkSub.setText("Acompanhe o carro ao vivo no navegador do celular (mapa + velocidade + fotos das câmeras) usando link secreto grátis no GitHub Pages + relay público ntfy.sh — sem precisar contratar servidor!");
        trkSub.setTextColor(palette.textSecondary);
        trkSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        trkSub.setPadding(0, dp(3), 0, dp(8));
        trkCard.addView(trkSub);

        final CheckBox cbTrkOn = new CheckBox(this);
        cbTrkOn.setText("Ativar Rastreamento Online (publicar GPS em tempo real para o navegador do celular)");
        cbTrkOn.setTextColor(palette.textPrimary);
        cbTrkOn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbTrkOn.setTypeface(null, Typeface.BOLD);
        cbTrkOn.setChecked(v.trackerEnabled);
        cbTrkOn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.trackerEnabled = cbTrkOn.isChecked();
                v.ownerEmail = etOwnerEmail.getText().toString().trim();
                v.ownerWhatsApp = etOwnerWhats.getText().toString().trim();
                store.saveVehicle(v);
                if (v.trackerEnabled) {
                    Toast.makeText(ConfigActivity.this, "Ativando Rastreador Ao Vivo e enviando posição GPS agora...", Toast.LENGTH_SHORT).show();
                    trackerManager.enableAndPublishNow(new VehicleTrackerManager.ActionCallback() {
                        @Override public void onDone(final boolean ok, final String msg, File f) {
                            uiHandler.post(new Runnable() {
                                @Override public void run() {
                                    Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show();
                                    if (activeTab == TAB_VEHICLE) selectTab(TAB_VEHICLE);
                                }
                            });
                        }
                    });
                } else {
                    trackerManager.stopPeriodicTracking();
                    Toast.makeText(ConfigActivity.this, "Rastreamento Online pausado.", Toast.LENGTH_SHORT).show();
                    selectTab(TAB_VEHICLE);
                }
            }
        });
        trkCard.addView(cbTrkOn);

        TextView tvTrkLiveStatus = new TextView(this);
        tvTrkLiveStatus.setText((v.trackerEnabled ? "🟢 ATIVO (" + v.trackerIntervalSec + "s) • " : "⚪ Pausado • ") + trackerManager.getLastStatusText());
        tvTrkLiveStatus.setTextColor(v.trackerEnabled ? Color.parseColor("#2EE59D") : palette.textSecondary);
        tvTrkLiveStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvTrkLiveStatus.setTypeface(null, Typeface.BOLD);
        tvTrkLiveStatus.setPadding(dp(4), dp(2), 0, dp(6));
        trkCard.addView(tvTrkLiveStatus);

        final CheckBox cbTrkMail = new CheckBox(this);
        cbTrkMail.setText("Enviar relatório automático por e-mail ao finalizar cada trajeto");
        cbTrkMail.setTextColor(palette.textPrimary);
        cbTrkMail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbTrkMail.setChecked(v.trackerAutoEmailTrip);
        cbTrkMail.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.trackerAutoEmailTrip = cbTrkMail.isChecked();
                v.ownerEmail = etOwnerEmail.getText().toString().trim();
                store.saveVehicle(v);
            }
        });
        trkCard.addView(cbTrkMail);

        final CheckBox cbTrkPhoto = new CheckBox(this);
        cbTrkPhoto.setText("Capturar foto da câmera do carro automaticamente ao iniciar trajeto");
        cbTrkPhoto.setTextColor(palette.textPrimary);
        cbTrkPhoto.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbTrkPhoto.setChecked(v.trackerAutoPhoto);
        cbTrkPhoto.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.trackerAutoPhoto = cbTrkPhoto.isChecked();
                store.saveVehicle(v);
            }
        });
        trkCard.addView(cbTrkPhoto);

        final CheckBox cbSmartPark = new CheckBox(this);
        cbSmartPark.setText("Modo Economia Estacionado (30s em movimento / 3 min parado — preserva cota grátis ntfy.sh)");
        cbSmartPark.setTextColor(palette.textPrimary);
        cbSmartPark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbSmartPark.setChecked(v.trackerSmartParkThrottle);
        cbSmartPark.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.trackerSmartParkThrottle = cbSmartPark.isChecked();
                store.saveVehicle(v);
            }
        });
        trkCard.addView(cbSmartPark);

        // Optional Unlimited Free Firebase Realtime Database URL (Spark Plan)
        TextView lblFb = new TextView(this);
        lblFb.setText("Opcional — Firebase Realtime DB (Plano Spark 100% Grátis • Histórico de vários dias sem limite de 250/dia):");
        lblFb.setTextColor(palette.textSecondary);
        lblFb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        lblFb.setPadding(0, dp(8), 0, dp(4));
        trkCard.addView(lblFb);

        LinearLayout fbRow = new LinearLayout(this);
        fbRow.setOrientation(LinearLayout.HORIZONTAL);
        fbRow.setGravity(Gravity.CENTER_VERTICAL);
        fbRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        final EditText etFbUrl = makeInput("Ex: https://meu-carro-default-rtdb.firebaseio.com (deixe vazio p/ ntfy.sh)");
        etFbUrl.setText(v.trackerFirebaseUrl);
        etFbUrl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f));
        fbRow.addView(etFbUrl);

        Button bSaveFb = makeBtn("Salvar DB", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        bSaveFb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams sflp = new LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.MATCH_PARENT);
        sflp.leftMargin = dp(6);
        bSaveFb.setLayoutParams(sflp);
        bSaveFb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                String raw = etFbUrl.getText().toString().trim();
                String norm = VehicleTrackerManager.normalizeFirebaseBaseUrl(raw);
                if (!raw.isEmpty() && norm.isEmpty()) {
                    Toast.makeText(ConfigActivity.this, "URL Firebase inválida (precisa terminar em firebaseio.com ou firebasedatabase.app)", Toast.LENGTH_LONG).show();
                    return;
                }
                v.trackerFirebaseUrl = norm;
                store.saveVehicle(v);
                Toast.makeText(ConfigActivity.this,
                        norm.isEmpty() ? "Usando relay gratuito padrão (ntfy.sh)!" : "Firebase Realtime DB ativado! QR atualizado.",
                        Toast.LENGTH_LONG).show();
                selectTab(TAB_VEHICLE);
            }
        });
        fbRow.addView(bSaveFb);

        Button bFbHelp = makeBtn("❓ Ajuda", palette.btnBg, palette.accent2);
        bFbHelp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams fhlp = new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.MATCH_PARENT);
        fhlp.leftMargin = dp(6);
        bFbHelp.setLayoutParams(fhlp);
        bFbHelp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Como criar Firebase Grátis (3 passos)")
                        .setMessage("1. Acesse console.firebase.google.com (com sua conta Google) e crie um projeto gratuito (Plano Spark).\n\n"
                                + "2. No menu Criação → Realtime Database → Criar Banco de Dados → Modo de Teste.\n\n"
                                + "3. Copie a URL exibida no topo (ex: https://seu-app-default-rtdb.firebaseio.com) e cole aqui!\n\n"
                                + "Vantagens: 100% gratuito, sem limite de 250 envios/dia e histórico salvo por dias/semanas direto no seu banco!")
                        .setPositiveButton("Entendi", null)
                        .show();
            }
        });
        fbRow.addView(bFbHelp);
        trkCard.addView(fbRow);

        // Secret code + interval row
        LinearLayout codeRow = new LinearLayout(this);
        codeRow.setOrientation(LinearLayout.HORIZONTAL);
        codeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        crLp.topMargin = dp(8);
        codeRow.setLayoutParams(crLp);

        TextView tvCode = new TextView(this);
        tvCode.setText("Código Secreto: " + v.trackerCode + "   •   Intervalo:");
        tvCode.setTextColor(palette.textSecondary);
        tvCode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvCode.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        codeRow.addView(tvCode);

        int[] intOpts = new int[]{30, 60, 180, 300};
        String[] intLbls = new String[]{"30s", "60s", "3m", "5m"};
        for (int i = 0; i < intOpts.length; i++) {
            final int sec = intOpts[i];
            boolean sel = (v.trackerIntervalSec == sec);
            Button b = makeBtn(intLbls[i], sel ? palette.accent : palette.btnBg,
                    sel ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.MATCH_PARENT);
            lp.leftMargin = dp(5);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View vw) {
                    v.trackerIntervalSec = sec;
                    store.saveVehicle(v);
                    if (v.trackerEnabled) {
                        trackerManager.startPeriodicTracking();
                    }
                    selectTab(TAB_VEHICLE);
                }
            });
            codeRow.addView(b);
        }

        Button bRegen = makeBtn("↻ Novo Código", palette.btnBg, palette.accent2);
        bRegen.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        LinearLayout.LayoutParams rgLp = new LinearLayout.LayoutParams(dp(116), ViewGroup.LayoutParams.MATCH_PARENT);
        rgLp.leftMargin = dp(8);
        bRegen.setLayoutParams(rgLp);
        bRegen.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.trackerCode = TripComputerStore.generateRandomTrackerCode();
                store.saveVehicle(v);
                Toast.makeText(ConfigActivity.this, "Novo código secreto gerado: " + v.trackerCode, Toast.LENGTH_SHORT).show();
                selectTab(TAB_VEHICLE);
            }
        });
        codeRow.addView(bRegen);
        trkCard.addView(codeRow);

        // Action Buttons Row 1: Open Web Tracker QR | Send Email Now
        LinearLayout trkRow1 = new LinearLayout(this);
        trkRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tr1Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        tr1Lp.topMargin = dp(10);
        trkRow1.setLayoutParams(tr1Lp);

        Button bQrWeb = makeBtn("📱 QR Rastreador (Celular)", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        bQrWeb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bQrWeb.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bQrWeb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.trackerEnabled = true;
                v.ownerEmail = etOwnerEmail.getText().toString().trim();
                v.ownerWhatsApp = etOwnerWhats.getText().toString().trim();
                store.saveVehicle(v);
                trackerManager.enableAndPublishNow(new VehicleTrackerManager.ActionCallback() {
                    @Override public void onDone(final boolean ok, final String msg, File f) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() { Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show(); }
                        });
                    }
                });
                String url = trackerManager.getWebTrackerUrl(v);
                showGitHubQrDialog("Rastreador Ao Vivo no Navegador do Celular",
                        "Rastreador ATIVADO (envio imediato + a cada " + v.trackerIntervalSec + "s)! Escaneie no celular para acompanhar mapa, velocidade e fotos das câmeras ao vivo.\nLink: " + url,
                        url);
            }
        });
        trkRow1.addView(bQrWeb);

        Button bMailNow = makeBtn("✉ Enviar Posição p/ E-mail", palette.btnBg, palette.accent);
        bMailNow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams mnLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        mnLp.leftMargin = dp(8);
        bMailNow.setLayoutParams(mnLp);
        bMailNow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.ownerEmail = etOwnerEmail.getText().toString().trim();
                v.ownerWhatsApp = etOwnerWhats.getText().toString().trim();
                store.saveVehicle(v);
                double[] pos = readBestLastGps();
                Toast.makeText(ConfigActivity.this, "Enviando coordenadas e link do rastreador...", Toast.LENGTH_SHORT).show();
                trackerManager.sendLocationEmailAsync(pos[0], pos[1], 0, store.getLastTrip(), new VehicleTrackerManager.ActionCallback() {
                    @Override public void onDone(final boolean ok, final String msg, File f) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() { Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show(); }
                        });
                    }
                });
            }
        });
        trkRow1.addView(bMailNow);
        trkCard.addView(trkRow1);

        // Action Buttons Row 2: WhatsApp Link/QR | Capture Camera Photo + Report
        LinearLayout trkRow2 = new LinearLayout(this);
        trkRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tr2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        tr2Lp.topMargin = dp(8);
        trkRow2.setLayoutParams(tr2Lp);

        Button bWhats = makeBtn("💬 Enviar Link no WhatsApp", palette.btnBg, Color.parseColor("#2EE59D"));
        bWhats.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bWhats.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bWhats.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                v.ownerWhatsApp = etOwnerWhats.getText().toString().trim();
                store.saveVehicle(v);
                double[] pos = readBestLastGps();
                trackerManager.publishTelemetryAsync(v, pos[0], pos[1], 0, 0f, 0, 0, null, null);
                String waUrl = trackerManager.buildWhatsAppTrackingUrl(v, pos[0], pos[1], 0);
                showGitHubQrDialog("Enviar Rastreamento por WhatsApp",
                        "Escaneie no celular para abrir o WhatsApp já preenchido com o link do rastreador ao vivo e as coordenadas GPS do carro!",
                        waUrl);
            }
        });
        trkRow2.addView(bWhats);

        Button bSnap = makeBtn("📸 Tirar Foto Câmera & Relatório", Color.parseColor("#2EE59D"), Color.parseColor("#0A0E14"));
        bSnap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams snLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        snLp.leftMargin = dp(8);
        bSnap.setLayoutParams(snLp);
        bSnap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                double[] pos = readBestLastGps();
                Toast.makeText(ConfigActivity.this, "Capturando foto da câmera do carro e atualizando relatório...", Toast.LENGTH_SHORT).show();
                trackerManager.captureCarPhotoAndPublishAsync(pos[0], pos[1], 0, true, new VehicleTrackerManager.ActionCallback() {
                    @Override public void onDone(final boolean ok, final String msg, File f) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() { Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show(); }
                        });
                    }
                });
            }
        });
        trkRow2.addView(bSnap);
        trkCard.addView(trkRow2);
        body.addView(trkCard);

        // Card: Request creation of a new car in the Garage directly from Trip Computer
        LinearLayout reqCard = new LinearLayout(this);
        reqCard.setOrientation(LinearLayout.HORIZONTAL);
        reqCard.setGravity(Gravity.CENTER_VERTICAL);
        reqCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        reqCard.setBackground(makeRounded(palette.bg, palette.accent2, 14, 1));
        LinearLayout.LayoutParams rclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rclp.topMargin = dp(12);
        reqCard.setLayoutParams(rclp);

        LinearLayout reqTxtCol = new LinearLayout(this);
        reqTxtCol.setOrientation(LinearLayout.VERTICAL);
        reqTxtCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView reqTitle = new TextView(this);
        reqTitle.setText("Não encontrou seu carro na Garagem?");
        reqTitle.setTextColor(palette.textPrimary);
        reqTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        reqTitle.setTypeface(null, Typeface.BOLD);
        reqTxtCol.addView(reqTitle);

        TextView reqSub = new TextView(this);
        reqSub.setText("Solicite a criação do seu modelo informando Marca, Modelo, Ano de fabricação e Cor. Enviaremos seu pedido para nossa equipe e GitHub!");
        reqSub.setTextColor(palette.textSecondary);
        reqSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        reqSub.setPadding(0, dp(3), dp(10), 0);
        reqTxtCol.addView(reqSub);
        reqCard.addView(reqTxtCol);

        Button btnReqCar = makeBtn("Solicitar Criação de Carro", palette.accent2, Color.parseColor("#0A0E14"));
        btnReqCar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btnReqCar.setPadding(dp(14), 0, dp(14), 0);
        btnReqCar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        btnReqCar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                openCarRequestDialog(etModel.getText().toString().trim(), etYear.getText().toString().trim());
            }
        });
        reqCard.addView(btnReqCar);
        body.addView(reqCard);
    }

    private void renderFuelSelector(final LinearLayout row, final String[] opts, final String[] holder) {
        row.removeAllViews();
        for (int i = 0; i < opts.length; i++) {
            final String opt = opts[i];
            boolean act = opt.equalsIgnoreCase(holder[0]);
            Button b = makeBtn(opt, act ? palette.accent : palette.btnBg, act ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : palette.textPrimary);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View vw) {
                    holder[0] = opt;
                    renderFuelSelector(row, opts, holder);
                }
            });
            row.addView(b);
        }
    }

    // =========================================================================
    // TAB 2: FUELING LOGS
    // =========================================================================
    private void buildFuelTab(LinearLayout body) {
        body.addView(makePageHeader("Controle de Abastecimentos",
                "Registre cada abastecimento (Gasolina, Etanol ou Diesel) para calcular consumo real em km/L."));

        Button btnAdd = makeBtn("+ Registrar Novo Abastecimento", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        alp.topMargin = dp(10);
        alp.bottomMargin = dp(12);
        btnAdd.setLayoutParams(alp);
        btnAdd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAddFuelDialog(); }
        });
        body.addView(btnAdd);

        List<TripComputerStore.FuelEntry> list = store.loadFuelEntries();
        if (list.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Nenhum abastecimento registrado ainda.\nToque no botão acima para lançar o primeiro abastecimento com a quilometragem atual!");
            empty.setTextColor(palette.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            empty.setPadding(dp(12), dp(24), dp(12), dp(12));
            empty.setGravity(Gravity.CENTER);
            body.addView(empty);
            return;
        }

        Locale br = new Locale("pt", "BR");
        for (int i = list.size() - 1; i >= 0; i--) {
            final TripComputerStore.FuelEntry e = list.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(8);
            row.setLayoutParams(rlp);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView t1 = new TextView(this);
            t1.setText(e.dateStr + "  •  " + e.fuelType.toUpperCase(br)
                    + (e.computedKmPerL > 0 ? String.format(br, "  •  %.1f km/L", e.computedKmPerL) : ""));
            t1.setTextColor(e.computedKmPerL > 0 ? palette.accent : palette.textPrimary);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            t1.setTypeface(null, Typeface.BOLD);
            info.addView(t1);

            TextView t2 = new TextView(this);
            t2.setText(String.format(br, "%.2f L  ×  R$ %.2f/L  =  R$ %.2f   |   Odômetro: %.1f km",
                    e.liters, e.pricePerLiter, e.totalCost, e.odometerKm));
            t2.setTextColor(palette.textSecondary);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            t2.setPadding(0, dp(3), 0, 0);
            info.addView(t2);
            row.addView(info);

            Button bDel = makeBtn("✕", palette.btnBg, Color.parseColor("#FF5252"));
            bDel.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(36)));
            bDel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.deleteFuelEntry(e.id);
                    selectTab(TAB_FUEL);
                }
            });
            row.addView(bDel);
            body.addView(row);
        }
    }

    private void openAddFuelDialog() {
        final TripComputerStore.VehicleProfile v = store.loadVehicle();
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        box.setBackgroundColor(palette.bg);
        sv.addView(box);

        final String[] chosenFuel = new String[]{
                ("Etanol".equalsIgnoreCase(v.defaultFuel) || "Diesel".equalsIgnoreCase(v.defaultFuel)) ? v.defaultFuel : "Gasolina"
        };
        LinearLayout fuelRow = new LinearLayout(this);
        fuelRow.setOrientation(LinearLayout.HORIZONTAL);
        fuelRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        renderFuelSelector(fuelRow, new String[]{"Gasolina", "Etanol", "Diesel"}, chosenFuel);
        box.addView(fuelRow);

        String nowStr = new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("pt", "BR")).format(new Date());
        final EditText etDate = makeInput("dd/MM/yyyy HH:mm");
        etDate.setText(nowStr);
        final EditText etOdo = makeNumberInput("Km atual do carro", true);
        if (v.currentOdometerKm > 0) etOdo.setText(String.format(Locale.US, "%.1f", v.currentOdometerKm));
        box.addView(makeFormPair("Data / Hora", etDate, "Quilometragem (km)", etOdo));

        final EditText etPrice = makeNumberInput("Ex: 5.99", true);
        if (v.lastFuelPrice > 0) etPrice.setText(String.format(Locale.US, "%.2f", v.lastFuelPrice));
        final EditText etLiters = makeNumberInput("Ex: 35.0", true);
        box.addView(makeFormPair("Preço por Litro (R$)", etPrice, "Litros Abastecidos (L)", etLiters));

        final EditText etTotal = makeNumberInput("Calculado automaticamente", true);
        box.addView(makeLabeledField("Valor Total (R$)", etTotal));

        final boolean[] updating = new boolean[]{false};
        TextWatcher recalc = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (updating[0]) return;
                double p = parseDoubleSafe(etPrice.getText().toString(), 0);
                double l = parseDoubleSafe(etLiters.getText().toString(), 0);
                if (p > 0 && l > 0) {
                    updating[0] = true;
                    etTotal.setText(String.format(Locale.US, "%.2f", p * l));
                    updating[0] = false;
                }
            }
        };
        etPrice.addTextChangedListener(recalc);
        etLiters.addTextChangedListener(recalc);

        final CheckBox cbFull = new CheckBox(this);
        cbFull.setText("Tanque completo (melhora precisão da média km/L)");
        cbFull.setTextColor(palette.textPrimary);
        cbFull.setChecked(true);
        cbFull.setPadding(0, dp(8), 0, 0);
        box.addView(cbFull);

        new AlertDialog.Builder(this)
                .setTitle("Novo Abastecimento")
                .setView(sv)
                .setPositiveButton("Salvar Abastecimento", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        double price = parseDoubleSafe(etPrice.getText().toString(), 0);
                        double liters = parseDoubleSafe(etLiters.getText().toString(), 0);
                        double total = parseDoubleSafe(etTotal.getText().toString(), price * liters);
                        if (liters <= 0 && price > 0 && total > 0) liters = total / price;
                        if (total <= 0 && price > 0 && liters > 0) total = price * liters;
                        double odo = parseDoubleSafe(etOdo.getText().toString(), v.currentOdometerKm);

                        if (liters <= 0 && total <= 0) {
                            Toast.makeText(ConfigActivity.this, "Informe os litros ou o valor total", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        TripComputerStore.FuelEntry e = new TripComputerStore.FuelEntry();
                        e.timestampMs = System.currentTimeMillis();
                        e.dateStr = etDate.getText().toString().trim();
                        e.fuelType = chosenFuel[0];
                        e.pricePerLiter = price;
                        e.liters = liters;
                        e.totalCost = total;
                        e.odometerKm = odo;
                        e.fullTank = cbFull.isChecked();
                        store.addFuelEntry(e);
                        Toast.makeText(ConfigActivity.this, "Abastecimento salvo!", Toast.LENGTH_SHORT).show();
                        selectTab(TAB_FUEL);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // =========================================================================
    // TAB 3: TRIPS & CONSUMPTION REPORTS
    // =========================================================================
    private void buildReportsTab(LinearLayout body) {
        body.addView(makePageHeader("Relatórios de Consumo & Trajetos",
                "Resumo automático de km/L, custo por km, autonomia estimada e histórico de percursos."));

        LinearLayout repActRow = new LinearLayout(this);
        repActRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams raLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        raLp.topMargin = dp(10);
        repActRow.setLayoutParams(raLp);

        Button bGenReport = makeBtn("📄 Gerar Relatório c/ Fotos (HTML / Celular)", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        bGenReport.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bGenReport.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.2f));
        bGenReport.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                Toast.makeText(ConfigActivity.this, "Gerando relatório completo de trajetos com fotos...", Toast.LENGTH_SHORT).show();
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final File rep = trackerManager.generateTripsHtmlReportBlocking();
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                if (rep != null) {
                                    String localUrl = "http://" + RemoteControlServer.getLocalIpAddress() + ":" + RemoteControlServer.PORT + "/relatorio";
                                    showGitHubQrDialog("Relatório de Trajetos com Fotos Pronto!",
                                            "Salvo em: " + rep.getAbsolutePath() + "\nConecte no Wi-Fi/Hotspot da central (com QR ON) e escaneie para abrir e imprimir em PDF no celular!",
                                            localUrl);
                                } else {
                                    Toast.makeText(ConfigActivity.this, "Erro ao gerar relatório HTML.", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                    }
                });
            }
        });
        repActRow.addView(bGenReport);

        Button bOpenTrack = makeBtn("📍 Rastreador Ao Vivo (QR)", palette.btnBg, Color.parseColor("#2EE59D"));
        bOpenTrack.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams otLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        otLp.leftMargin = dp(8);
        bOpenTrack.setLayoutParams(otLp);
        bOpenTrack.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                TripComputerStore.VehicleProfile vp = store.loadVehicle();
                vp.trackerEnabled = true;
                if (vp.trackerIntervalSec < 15) vp.trackerIntervalSec = 30;
                store.saveVehicle(vp);
                Toast.makeText(ConfigActivity.this,
                        "Ativando Rastreador Ao Vivo (a cada " + vp.trackerIntervalSec + "s) e enviando GPS agora...",
                        Toast.LENGTH_SHORT).show();
                trackerManager.enableAndPublishNow(new VehicleTrackerManager.ActionCallback() {
                    @Override public void onDone(final boolean ok, final String msg, File f) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show();
                                if (activeTab == TAB_REPORTS) selectTab(TAB_REPORTS);
                            }
                        });
                    }
                });
                String url = trackerManager.getWebTrackerUrl(vp);
                showGitHubQrDialog("Rastreador Ao Vivo no Navegador (" + vp.trackerIntervalSec + "s)",
                        "Rastreador ATIVADO! A posição GPS foi enviada agora e continuará sendo registrada e atualizada a cada "
                                + vp.trackerIntervalSec + " segundos automaticamente.\nEscaneie no celular para ver no mapa:\n" + url,
                        url);
            }
        });
        repActRow.addView(bOpenTrack);
        body.addView(repActRow);

        TripComputerStore.ConsumptionSummary sum = store.computeSummary();
        final TripComputerStore.VehicleProfile v = store.loadVehicle();

        // Live Tracker Quick Status & Control Strip right inside Trajetos e Relatórios!
        LinearLayout trkStrip = new LinearLayout(this);
        trkStrip.setOrientation(LinearLayout.HORIZONTAL);
        trkStrip.setGravity(Gravity.CENTER_VERTICAL);
        trkStrip.setPadding(dp(12), dp(8), dp(10), dp(8));
        trkStrip.setBackground(makeRounded(palette.cardBg,
                v.trackerEnabled ? Color.parseColor("#2EE59D") : palette.cardStroke, 12, 1));
        LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tsLp.topMargin = dp(8);
        trkStrip.setLayoutParams(tsLp);

        TextView tvTrkBar = new TextView(this);
        tvTrkBar.setText(v.trackerEnabled
                ? ("🟢 Rastreador Ao Vivo ATIVO (a cada " + v.trackerIntervalSec + "s)\n" + trackerManager.getLastStatusText())
                : "⚪ Rastreador Ao Vivo desativado • Toque em \"Ativar 30s\" ou \"Rastreador Ao Vivo (QR)\" para enviar GPS");
        tvTrkBar.setTextColor(v.trackerEnabled ? Color.parseColor("#2EE59D") : palette.textSecondary);
        tvTrkBar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvTrkBar.setTypeface(null, Typeface.BOLD);
        tvTrkBar.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        trkStrip.addView(tvTrkBar);

        Button bSendNow = makeBtn(v.trackerEnabled ? "📡 Enviar Agora" : "▶ Ativar (30s)",
                v.trackerEnabled ? palette.accent : Color.parseColor("#2EE59D"),
                Color.parseColor("#0A0E14"));
        bSendNow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bSendNow.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams snBarLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        snBarLp.leftMargin = dp(8);
        bSendNow.setLayoutParams(snBarLp);
        bSendNow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                Toast.makeText(ConfigActivity.this, "Enviando coordenada GPS atual...", Toast.LENGTH_SHORT).show();
                trackerManager.enableAndPublishNow(new VehicleTrackerManager.ActionCallback() {
                    @Override public void onDone(final boolean ok, final String msg, File f) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show();
                                if (activeTab == TAB_REPORTS) selectTab(TAB_REPORTS);
                            }
                        });
                    }
                });
            }
        });
        trkStrip.addView(bSendNow);

        if (v.trackerEnabled) {
            Button bPauseTrk = makeBtn("⏸ Pausar", palette.btnBg, Color.parseColor("#FF9500"));
            bPauseTrk.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            bPauseTrk.setPadding(dp(10), 0, dp(10), 0);
            LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            ptLp.leftMargin = dp(6);
            bPauseTrk.setLayoutParams(ptLp);
            bPauseTrk.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View vw) {
                    v.trackerEnabled = false;
                    store.saveVehicle(v);
                    trackerManager.stopPeriodicTracking();
                    Toast.makeText(ConfigActivity.this, "Rastreador Ao Vivo pausado.", Toast.LENGTH_SHORT).show();
                    selectTab(TAB_REPORTS);
                }
            });
            trkStrip.addView(bPauseTrk);
        }
        body.addView(trkStrip);

        Locale br = new Locale("pt", "BR");

        // 4 KPI Cards Row
        LinearLayout kpiRow = new LinearLayout(this);
        kpiRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.topMargin = dp(10);
        kpiRow.setLayoutParams(klp);

        kpiRow.addView(makeKpiBox("MÉDIA GERAL",
                sum.avgKmPerLAll > 0 ? String.format(br, "%.1f km/L", sum.avgKmPerLAll) : "-- km/L",
                sum.estimatedRangeKm > 0 ? String.format(br, "Autonomia ~%.0f km", sum.estimatedRangeKm) : "Cadastre 2 abastecimentos",
                palette.accent, false));
        kpiRow.addView(makeKpiBox("CUSTO / KM",
                sum.costPerKm > 0 ? String.format(br, "R$ %.2f", sum.costPerKm) : "--",
                String.format(br, "Odômetro: %.0f km", v.currentOdometerKm),
                palette.accent2, true));
        kpiRow.addView(makeKpiBox("TOTAL GASTO",
                String.format(br, "R$ %.2f", sum.totalSpent),
                String.format(br, "%.1f L (%d abast.)", sum.totalLiters, sum.fuelCount),
                palette.textPrimary, true));
        kpiRow.addView(makeKpiBox("PERCURSOS",
                String.format(br, "%.1f km", sum.totalTripKm),
                sum.tripCount + " trajetos • " + TripComputerStore.formatDuration(sum.totalTripSec),
                palette.accent, true));
        body.addView(kpiRow);

        // Fuel breakdown line
        if (sum.avgKmPerLGasolina > 0 || sum.avgKmPerLEtanol > 0 || sum.avgKmPerLDiesel > 0) {
            StringBuilder fb = new StringBuilder("Por combustível:  ");
            if (sum.avgKmPerLGasolina > 0) fb.append(String.format(br, "Gasolina %.1f km/L   ", sum.avgKmPerLGasolina));
            if (sum.avgKmPerLEtanol > 0) fb.append(String.format(br, "Etanol %.1f km/L   ", sum.avgKmPerLEtanol));
            if (sum.avgKmPerLDiesel > 0) fb.append(String.format(br, "Diesel %.1f km/L", sum.avgKmPerLDiesel));
            TextView tvBreak = new TextView(this);
            tvBreak.setText(fb.toString());
            tvBreak.setTextColor(palette.textPrimary);
            tvBreak.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvBreak.setPadding(dp(10), dp(8), dp(10), dp(8));
            tvBreak.setBackground(makeRounded(palette.bg, palette.cardStroke, 10, 1));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(8);
            tvBreak.setLayoutParams(blp);
            body.addView(tvBreak);
        }

        // Action Row: Export Report + Manual Trip entry
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        arlp.topMargin = dp(10);
        arlp.bottomMargin = dp(12);
        actRow.setLayoutParams(arlp);

        Button btnExport = makeBtn("Exportar CSV + TXT", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        btnExport.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        btnExport.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                File rep = store.exportReportFiles();
                if (rep != null) {
                    Toast.makeText(ConfigActivity.this,
                            "Salvo em " + rep.getParent() + " (relatorio_regiscar.txt e abastecimentos.csv)",
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(ConfigActivity.this, "Erro ao exportar relatório", Toast.LENGTH_SHORT).show();
                }
            }
        });
        actRow.addView(btnExport);

        Button btnExportGpx = makeBtn("🗺 Exportar Trajeto GPX", palette.btnBg, Color.parseColor("#2EE59D"));
        btnExportGpx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams gpxLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        gpxLp.leftMargin = dp(8);
        btnExportGpx.setLayoutParams(gpxLp);
        btnExportGpx.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final File gpx = trackerManager.exportTrackerLogAsGpx();
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                if (gpx != null) {
                                    Toast.makeText(ConfigActivity.this,
                                            "Trajeto GPX salvo em: " + gpx.getAbsolutePath(),
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(ConfigActivity.this,
                                            "Nenhum ponto GPS gravado ainda para gerar GPX.",
                                            Toast.LENGTH_LONG).show();
                                }
                            }
                        });
                    }
                });
            }
        });
        actRow.addView(btnExportGpx);

        Button btnManualTrip = makeBtn("+ Trajeto Manual", palette.btnBg, palette.textPrimary);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        mtLp.leftMargin = dp(8);
        btnManualTrip.setLayoutParams(mtLp);
        btnManualTrip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) { openManualTripDialog(); }
        });
        actRow.addView(btnManualTrip);
        body.addView(actRow);

        // Trips History
        TextView hTrips = new TextView(this);
        hTrips.setText("HISTÓRICO DE TRAJETOS REGISTRADOS (INÍCIO → TÉRMINO)");
        hTrips.setTextColor(palette.accent);
        hTrips.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hTrips.setTypeface(null, Typeface.BOLD);
        hTrips.setPadding(0, dp(4), 0, dp(8));
        body.addView(hTrips);

        List<TripComputerStore.TripRecord> trips = store.loadTrips();
        if (trips.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Nenhum percurso registrado ainda.\nOs trajetos são gravados automaticamente pelo GPS assim que você dirigir o carro (ou use '+ Registrar Trajeto Manual' para testar).");
            empty.setTextColor(palette.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setPadding(dp(8), dp(16), dp(8), dp(8));
            empty.setGravity(Gravity.CENTER);
            body.addView(empty);
            return;
        }

        SimpleDateFormat dfStart = new SimpleDateFormat("dd/MM/yyyy HH:mm", br);
        SimpleDateFormat dfEnd = new SimpleDateFormat("HH:mm", br);
        for (int i = trips.size() - 1; i >= 0; i--) {
            TripComputerStore.TripRecord t = trips.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            card.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(8);
            card.setLayoutParams(clp);

            TextView l1 = new TextView(this);
            l1.setText(dfStart.format(new Date(t.startTimeMs)) + "  →  " + dfEnd.format(new Date(t.endTimeMs))
                    + String.format(br, "   |   %.2f km   •   %s", t.distanceKm, TripComputerStore.formatDuration(t.durationSec)));
            l1.setTextColor(palette.textPrimary);
            l1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            l1.setTypeface(null, Typeface.BOLD);
            card.addView(l1);

            String estCost = (sum.costPerKm > 0) ? String.format(br, "   •   Custo est.: R$ %.2f", t.distanceKm * sum.costPerKm) : "";
            TextView l2 = new TextView(this);
            l2.setText(String.format(br, "Vel. média: %.0f km/h   •   Máx: %.0f km/h%s",
                    t.avgSpeedKmh, t.maxSpeedKmh, estCost));
            l2.setTextColor(palette.textSecondary);
            l2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            l2.setPadding(0, dp(3), 0, 0);
            card.addView(l2);
            body.addView(card);
        }
    }

    private void openManualTripDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        box.setBackgroundColor(palette.bg);

        final EditText etDist = makeNumberInput("Ex: 14.5", true);
        final EditText etMins = makeNumberInput("Ex: 25", false);
        box.addView(makeFormPair("Distância percorrida (km)", etDist, "Tempo gasto (minutos)", etMins));

        new AlertDialog.Builder(this)
                .setTitle("Registrar Trajeto Manual")
                .setView(box)
                .setPositiveButton("Salvar Trajeto", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        double dist = parseDoubleSafe(etDist.getText().toString(), 0);
                        long mins = Math.max(1, Math.round(parseDoubleSafe(etMins.getText().toString(), 10)));
                        if (dist <= 0) {
                            Toast.makeText(ConfigActivity.this, "Informe a distância em km", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        long end = System.currentTimeMillis();
                        long durSec = mins * 60L;
                        TripComputerStore.TripRecord rec = new TripComputerStore.TripRecord();
                        rec.startTimeMs = end - durSec * 1000L;
                        rec.endTimeMs = end;
                        rec.distanceKm = dist;
                        rec.durationSec = durSec;
                        rec.avgSpeedKmh = dist / (durSec / 3600.0);
                        rec.maxSpeedKmh = rec.avgSpeedKmh * 1.3;
                        store.addTrip(rec);
                        Toast.makeText(ConfigActivity.this, "Trajeto salvo!", Toast.LENGTH_SHORT).show();
                        selectTab(TAB_REPORTS);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // =========================================================================
    // TAB 4: PREVENTIVE MAINTENANCE (KM & DATE ALERTS)
    // =========================================================================
    private void buildMaintenanceTab(LinearLayout body) {
        body.addView(makePageHeader("Manutenção Preventiva & Revisões",
                "Cadastre revisões por km ou data (óleo, filtros, freios, pneus, IPVA) com alerta automático na tela inicial."));

        final TripComputerStore.VehicleProfile v = store.loadVehicle();
        TripComputerStore.MaintenanceAlertSummary alertSum = store.computeMaintenanceAlerts();
        List<TripComputerStore.MaintenanceItem> items = store.loadMaintenanceItems();
        Locale br = new Locale("pt", "BR");

        // 3 KPI Cards
        LinearLayout kpiRow = new LinearLayout(this);
        kpiRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.topMargin = dp(10);
        kpiRow.setLayoutParams(klp);

        String alertVal;
        String alertSub;
        int alertColor;
        if (alertSum.overdueCount > 0) {
            alertVal = alertSum.overdueCount + " Vencida(s)";
            alertSub = alertSum.dueSoonCount > 0 ? ("+ " + alertSum.dueSoonCount + " em breve") : alertSum.mostUrgentTitle;
            alertColor = Color.parseColor("#FF5252");
        } else if (alertSum.dueSoonCount > 0) {
            alertVal = alertSum.dueSoonCount + " Em Breve";
            alertSub = alertSum.mostUrgentTitle;
            alertColor = Color.parseColor("#FFB74D");
        } else {
            alertVal = "Tudo em Dia";
            alertSub = alertSum.totalCount + " revisão(ões) monitorada(s)";
            alertColor = Color.parseColor("#2EE59D");
        }

        kpiRow.addView(makeKpiBox("ODÔMETRO ATUAL",
                String.format(br, "%.0f km", v.currentOdometerKm),
                v.model + (TextUtils.isEmpty(v.year) ? "" : (" " + v.year)),
                palette.accent, false));
        kpiRow.addView(makeKpiBox("ALERTAS DE REVISÃO", alertVal, alertSub, alertColor, true));
        kpiRow.addView(makeKpiBox("ÚLTIMOS GASTOS",
                String.format(br, "R$ %.2f", alertSum.totalSpent),
                "Soma dos últimos valores",
                palette.textPrimary, true));
        body.addView(kpiRow);

        // Action Buttons Row
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        arlp.topMargin = dp(10);
        arlp.bottomMargin = dp(12);
        actRow.setLayoutParams(arlp);

        Button btnAdd = makeBtn("+ Cadastrar Manutenção / Revisão", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        btnAdd.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f));
        btnAdd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) { openMaintenanceEditorDialog(null); }
        });
        actRow.addView(btnAdd);

        Button btnSeed = makeBtn("Carregar Checklist Padrão", palette.btnBg, palette.accent2);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.95f);
        slp.leftMargin = dp(8);
        btnSeed.setLayoutParams(slp);
        btnSeed.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View vw) {
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Carregar Checklist Padrão?")
                        .setMessage("Adiciona 5 revisões essenciais (Óleo, Filtros, Rodízio, Freios e IPVA) calculadas a partir do odômetro atual ("
                                + String.format(new Locale("pt", "BR"), "%.0f km", v.currentOdometerKm) + ").")
                        .setPositiveButton("Adicionar 5 Itens", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                store.seedDefaultMaintenanceChecklist();
                                Toast.makeText(ConfigActivity.this, "Checklist padrão adicionado!", Toast.LENGTH_SHORT).show();
                                selectTab(TAB_MAINTENANCE);
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        actRow.addView(btnSeed);
        body.addView(actRow);

        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Nenhuma manutenção cadastrada ainda.\nToque em 'Carregar Checklist Padrão' para começar em 1 toque ou '+ Cadastrar Manutenção' para criar a sua!");
            empty.setTextColor(palette.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(24), dp(12), dp(12));
            body.addView(empty);
            return;
        }

        SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy", br);
        long now = System.currentTimeMillis();
        for (final TripComputerStore.MaintenanceItem m : items) {
            int st = TripComputerStore.computeMaintenanceStatus(m, v.currentOdometerKm);
            int borderColor = (st == TripComputerStore.MaintenanceItem.STATUS_OVERDUE) ? Color.parseColor("#FF5252")
                    : (st == TripComputerStore.MaintenanceItem.STATUS_DUE_SOON ? Color.parseColor("#FFB74D") : palette.cardStroke);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(10), dp(14), dp(10));
            card.setBackground(makeRounded(palette.bg, borderColor, 12, st > 0 ? 2 : 1));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(8);
            card.setLayoutParams(clp);

            // Top Row: Title + Badge + Action Buttons
            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout leftInfo = new LinearLayout(this);
            leftInfo.setOrientation(LinearLayout.VERTICAL);
            leftInfo.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout titleLine = new LinearLayout(this);
            titleLine.setOrientation(LinearLayout.HORIZONTAL);
            titleLine.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvT = new TextView(this);
            tvT.setText(m.title);
            tvT.setTextColor(palette.textPrimary);
            tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tvT.setTypeface(null, Typeface.BOLD);
            titleLine.addView(tvT);

            TextView badge = new TextView(this);
            if (st == TripComputerStore.MaintenanceItem.STATUS_OVERDUE) {
                badge.setText(" VENCIDA ");
                badge.setTextColor(Color.WHITE);
                badge.setBackground(makeRounded(Color.parseColor("#D32F2F"), Color.parseColor("#FF5252"), 8, 1));
            } else if (st == TripComputerStore.MaintenanceItem.STATUS_DUE_SOON) {
                badge.setText(" EM BREVE ");
                badge.setTextColor((palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
                badge.setBackground(makeRounded(Color.parseColor("#FFB74D"), Color.parseColor("#FFB74D"), 8, 1));
            } else {
                badge.setText(" EM DIA ");
                badge.setTextColor((palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
                badge.setBackground(makeRounded(Color.parseColor("#2EE59D"), Color.parseColor("#2EE59D"), 8, 1));
            }
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.leftMargin = dp(8);
            badge.setLayoutParams(bLp);
            titleLine.addView(badge);
            leftInfo.addView(titleLine);

            // Status detail line (km & date remaining)
            StringBuilder detail = new StringBuilder();
            if (m.nextDueKm > 0) {
                double remKm = m.nextDueKm - v.currentOdometerKm;
                if (remKm <= 0) {
                    detail.append(String.format(br, "Venceu há %.0f km (meta %.0f km)", Math.abs(remKm), m.nextDueKm));
                } else {
                    detail.append(String.format(br, "Faltam %.0f km (em %.0f km)", remKm, m.nextDueKm));
                }
            }
            if (m.nextDueDateMs > 0) {
                if (detail.length() > 0) detail.append("   •   ");
                long remDays = (m.nextDueDateMs - now) / 86400000L;
                if (remDays <= 0) {
                    detail.append("Venceu em " + df.format(new Date(m.nextDueDateMs)));
                } else {
                    detail.append("Data: " + df.format(new Date(m.nextDueDateMs)) + " (" + remDays + " dias)");
                }
            }
            if (m.lastCost > 0) {
                if (detail.length() > 0) detail.append("   •   ");
                detail.append(String.format(br, "Último: R$ %.2f", m.lastCost));
            }

            TextView tvDet = new TextView(this);
            tvDet.setText(detail.length() > 0 ? detail.toString() : ("Categoria: " + m.category));
            tvDet.setTextColor(st == TripComputerStore.MaintenanceItem.STATUS_OVERDUE ? Color.parseColor("#FF8A80")
                    : (st == TripComputerStore.MaintenanceItem.STATUS_DUE_SOON ? Color.parseColor("#FFD180") : palette.textSecondary));
            tvDet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvDet.setPadding(0, dp(3), 0, 0);
            leftInfo.addView(tvDet);

            if (!TextUtils.isEmpty(m.notes)) {
                TextView tvN = new TextView(this);
                tvN.setText(m.category + " • " + m.notes);
                tvN.setTextColor(palette.textSecondary);
                tvN.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                tvN.setPadding(0, dp(2), 0, 0);
                leftInfo.addView(tvN);
            }
            topRow.addView(leftInfo);

            Button bDone = makeBtn("✓ Feita", Color.parseColor("#0F2D24"), Color.parseColor("#2EE59D"));
            bDone.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(84), dp(36));
            dLp.leftMargin = dp(8);
            bDone.setLayoutParams(dLp);
            bDone.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View vw) { openMarkMaintenanceDoneDialog(m); }
            });
            topRow.addView(bDone);

            Button bEdit = makeBtn("Editar", palette.btnBg, palette.textPrimary);
            bEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(dp(68), dp(36));
            eLp.leftMargin = dp(6);
            bEdit.setLayoutParams(eLp);
            bEdit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View vw) { openMaintenanceEditorDialog(m); }
            });
            topRow.addView(bEdit);

            Button bDel = makeBtn("✕", palette.btnBg, Color.parseColor("#FF5252"));
            bDel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams xLp = new LinearLayout.LayoutParams(dp(38), dp(36));
            xLp.leftMargin = dp(6);
            bDel.setLayoutParams(xLp);
            bDel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View vw) {
                    store.deleteMaintenanceItem(m.id);
                    Toast.makeText(ConfigActivity.this, "Removido: " + m.title, Toast.LENGTH_SHORT).show();
                    selectTab(TAB_MAINTENANCE);
                }
            });
            topRow.addView(bDel);

            card.addView(topRow);
            body.addView(card);
        }
    }

    private void openMarkMaintenanceDoneDialog(final TripComputerStore.MaintenanceItem m) {
        final TripComputerStore.VehicleProfile v = store.loadVehicle();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(8));

        final EditText etCost = makeNumberInput("Valor pago R$ (opcional)", true);
        if (m.lastCost > 0) etCost.setText(String.format(Locale.US, "%.2f", m.lastCost));
        box.addView(makeLabeledField("Valor pago na revisão (R$)", etCost));

        new AlertDialog.Builder(this)
                .setTitle("Confirmar Revisão Feita Hoje")
                .setMessage("Marcar \"" + m.title + "\" como realizada hoje com odômetro "
                        + String.format(new Locale("pt", "BR"), "%.0f km", v.currentOdometerKm)
                        + "?\nO próximo vencimento será recalculado automaticamente.")
                .setView(box)
                .setPositiveButton("Confirmar ✓", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        double cost = parseDoubleSafe(etCost.getText().toString(), 0);
                        store.markMaintenanceDoneToday(m.id, cost);
                        Toast.makeText(ConfigActivity.this, "Revisão renovada!", Toast.LENGTH_SHORT).show();
                        selectTab(TAB_MAINTENANCE);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void openMaintenanceEditorDialog(final TripComputerStore.MaintenanceItem existing) {
        final TripComputerStore.VehicleProfile v = store.loadVehicle();
        final SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy", new Locale("pt", "BR"));

        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(10));
        box.setBackgroundColor(palette.bg);
        sv.addView(box);

        final EditText etTitle = makeInput("Ex: Troca de Óleo do Motor");
        final EditText etIntKm = makeNumberInput("Ex: 10000 (0 = sem km)", true);
        final EditText etNextKm = makeNumberInput("Ex: " + Math.round(v.currentOdometerKm + 10000), true);
        final EditText etIntMonths = makeNumberInput("Ex: 6 (0 = sem data)", false);
        final EditText etNextDate = makeInput("dd/MM/yyyy");
        final EditText etCost = makeNumberInput("Ex: 280.00", true);
        final EditText etNotes = makeInput("Ex: Óleo 5W30 sintético, oficina...");

        final String[] chosenCat = new String[]{existing != null ? existing.category : "Motor"};

        if (existing == null) {
            Button bTemplates = makeBtn("Modelos Prontos (Preencher em 1 toque)", palette.btnBg, palette.accent2);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
            tlp.bottomMargin = dp(8);
            bTemplates.setLayoutParams(tlp);
            bTemplates.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View vw) {
                    final String[] labels = new String[]{
                            "Troca de Óleo + Filtro (10.000 km / 6 meses)",
                            "Filtro de Ar e Cabine (10.000 km / 12 meses)",
                            "Rodízio e Alinhamento (10.000 km / 6 meses)",
                            "Pastilhas e Fluido de Freio (25.000 km / 12 meses)",
                            "Correia Dentada / Velas (50.000 km / 36 meses)",
                            "Bateria 12V (24 meses)",
                            "IPVA / Licenciamento Anual (12 meses)"
                    };
                    final Object[][] vals = new Object[][]{
                            {"Troca de Óleo + Filtro", "Motor", 10000.0, 6},
                            {"Filtro de Ar e Cabine", "Motor", 10000.0, 12},
                            {"Rodízio e Alinhamento", "Pneus", 10000.0, 6},
                            {"Pastilhas e Fluido de Freio", "Freios", 25000.0, 12},
                            {"Correia Dentada / Velas", "Motor", 50000.0, 36},
                            {"Bateria 12V", "Geral", 0.0, 24},
                            {"IPVA / Licenciamento Anual", "Documentos", 0.0, 12}
                    };
                    new AlertDialog.Builder(ConfigActivity.this)
                            .setTitle("Escolher Modelo Pronto")
                            .setItems(labels, new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int which) {
                                    etTitle.setText((String) vals[which][0]);
                                    chosenCat[0] = (String) vals[which][1];
                                    double ikm = (Double) vals[which][2];
                                    int imon = (Integer) vals[which][3];
                                    etIntKm.setText(ikm > 0 ? String.format(Locale.US, "%.0f", ikm) : "0");
                                    etNextKm.setText(ikm > 0 ? String.format(Locale.US, "%.0f", v.currentOdometerKm + ikm) : "");
                                    etIntMonths.setText(String.valueOf(imon));
                                    etNextDate.setText(imon > 0 ? df.format(new Date(TripComputerStore.addMonths(System.currentTimeMillis(), imon))) : "");
                                }
                            })
                            .show();
                }
            });
            box.addView(bTemplates);
        } else {
            etTitle.setText(existing.title);
            if (existing.intervalKm > 0) etIntKm.setText(String.format(Locale.US, "%.0f", existing.intervalKm));
            if (existing.nextDueKm > 0) etNextKm.setText(String.format(Locale.US, "%.0f", existing.nextDueKm));
            if (existing.intervalMonths > 0) etIntMonths.setText(String.valueOf(existing.intervalMonths));
            if (existing.nextDueDateMs > 0) etNextDate.setText(df.format(new Date(existing.nextDueDateMs)));
            if (existing.lastCost > 0) etCost.setText(String.format(Locale.US, "%.2f", existing.lastCost));
            etNotes.setText(existing.notes);
        }

        box.addView(makeLabeledField("Nome da Manutenção / Revisão", etTitle));

        LinearLayout catRow = new LinearLayout(this);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        crLp.topMargin = dp(8);
        catRow.setLayoutParams(crLp);
        renderFuelSelector(catRow, new String[]{"Motor", "Freios", "Pneus", "Documentos", "Geral"}, chosenCat);
        box.addView(catRow);

        box.addView(makeFormPair("Intervalo (km)", etIntKm, "Próximo Vencimento (km)", etNextKm));
        box.addView(makeFormPair("Intervalo (meses)", etIntMonths, "Próxima Data (dd/MM/aaaa)", etNextDate));
        box.addView(makeFormPair("Último Valor Pago (R$)", etCost, "Observações", etNotes));

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Nova Manutenção Preventiva" : "Editar Manutenção")
                .setView(sv)
                .setPositiveButton("Salvar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String title = etTitle.getText().toString().trim();
                        if (title.isEmpty()) {
                            Toast.makeText(ConfigActivity.this, "Informe o nome da manutenção", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        TripComputerStore.MaintenanceItem item = (existing != null) ? existing : new TripComputerStore.MaintenanceItem();
                        item.title = title;
                        item.category = chosenCat[0];
                        item.intervalKm = Math.max(0, parseDoubleSafe(etIntKm.getText().toString(), 0));
                        double nKm = parseDoubleSafe(etNextKm.getText().toString(), 0);
                        if (nKm <= 0 && item.intervalKm > 0) nKm = v.currentOdometerKm + item.intervalKm;
                        item.nextDueKm = nKm;
                        item.intervalMonths = Math.max(0, (int) Math.round(parseDoubleSafe(etIntMonths.getText().toString(), 0)));
                        long parsedDate = parseDateSafe(etNextDate.getText().toString());
                        if (parsedDate <= 0 && item.intervalMonths > 0) {
                            parsedDate = TripComputerStore.addMonths(System.currentTimeMillis(), item.intervalMonths);
                        }
                        item.nextDueDateMs = parsedDate;
                        item.lastCost = Math.max(0, parseDoubleSafe(etCost.getText().toString(), 0));
                        item.notes = etNotes.getText().toString().trim();
                        if (item.lastDateMs <= 0) item.lastDateMs = System.currentTimeMillis();
                        if (item.lastKm <= 0) item.lastKm = v.currentOdometerKm;

                        store.saveMaintenanceItem(item);
                        Toast.makeText(ConfigActivity.this, "Manutenção salva!", Toast.LENGTH_SHORT).show();
                        selectTab(TAB_MAINTENANCE);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private long parseDateSafe(String s) {
        if (TextUtils.isEmpty(s)) return 0;
        try {
            Date d = new SimpleDateFormat("dd/MM/yyyy", new Locale("pt", "BR")).parse(s.trim());
            return d != null ? d.getTime() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    // =========================================================================
    // TAB 5: OBD2 BLUETOOTH (ELM327 LIVE TELEMETRY & DTC SCANNER)
    // =========================================================================
    private void buildObd2Tab(LinearLayout body) {
        body.addView(makePageHeader("Scanner OBD2 Bluetooth (ELM327)",
                "Conecte um adaptador OBD2 Bluetooth (ELM327 v1.5/v2.1) para ver RPM real, temperatura do motor, bateria e erros da injeção."));

        final int onAcc = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");
        final Obd2Manager.ObdData d = obd2Manager.getData();

        // Connection Status & Controls Card
        LinearLayout connCard = new LinearLayout(this);
        connCard.setOrientation(LinearLayout.VERTICAL);
        connCard.setPadding(dp(14), dp(10), dp(14), dp(10));
        connCard.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccLp.topMargin = dp(10);
        connCard.setLayoutParams(ccLp);

        tvObdStatus = new TextView(this);
        tvObdStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvObdStatus.setTypeface(null, Typeface.BOLD);
        connCard.addView(tvObdStatus);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        brLp.topMargin = dp(8);
        btnRow.setLayoutParams(brLp);

        Button bPick = makeBtn("🔍 Buscar ELM327 (BT)", palette.btnBg, palette.accent);
        bPick.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bPick.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bPick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openObdDevicePickerDialog(); }
        });
        btnRow.addView(bPick);

        Button bConn = makeBtn(d.connected ? "Desconectar" : "Conectar OBD2",
                d.connected ? Color.parseColor("#D32F2F") : palette.accent,
                d.connected ? Color.WHITE : onAcc);
        bConn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        clp.leftMargin = dp(8);
        bConn.setLayoutParams(clp);
        bConn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (obd2Manager.getData().connected) {
                    obd2Manager.disconnect();
                } else {
                    obd2Manager.connectSavedDevice();
                }
                selectTab(TAB_OBD2);
            }
        });
        btnRow.addView(bConn);

        Button bDemo = makeBtn(d.demoMode ? "Parar Demo" : "Testar Simulação (Demo)",
                d.demoMode ? Color.parseColor("#3B2B16") : palette.btnBg,
                Color.parseColor("#FFB74D"));
        bDemo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.15f);
        dlp.leftMargin = dp(8);
        bDemo.setLayoutParams(dlp);
        bDemo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (obd2Manager.getData().demoMode) {
                    obd2Manager.disconnect();
                } else {
                    obd2Manager.startDemoSimulation();
                }
                selectTab(TAB_OBD2);
            }
        });
        btnRow.addView(bDemo);
        connCard.addView(btnRow);

        final CheckBox cbAuto = new CheckBox(this);
        cbAuto.setText("Conectar automaticamente ao ELM327 ao abrir o RegisCar Launcher");
        cbAuto.setTextColor(palette.textSecondary);
        cbAuto.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbAuto.setChecked(obd2Manager.isAutoConnectEnabled());
        cbAuto.setPadding(0, dp(6), 0, 0);
        cbAuto.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                obd2Manager.setAutoConnectEnabled(cbAuto.isChecked());
            }
        });
        connCard.addView(cbAuto);
        body.addView(connCard);

        // Live 6-Gauge Telemetry Grid (2 rows x 3 cards)
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1Lp.topMargin = dp(10);
        row1.setLayoutParams(r1Lp);

        tvObdRpm = addObdMetricCard(row1, "RPM DO MOTOR", "0 RPM", false);
        tvObdTemp = addObdMetricCard(row1, "TEMP. DO MOTOR", "-- °C", true);
        tvObdVolt = addObdMetricCard(row1, "BATERIA 12V", "-- V", true);
        body.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = dp(8);
        row2.setLayoutParams(r2Lp);

        tvObdSpeed = addObdMetricCard(row2, "VELOCIDADE ECU", "0 km/h", false);
        tvObdLoad = addObdMetricCard(row2, "CARGA DO MOTOR", "0 %", true);
        tvObdThrottle = addObdMetricCard(row2, "ACELERADOR / AR", "0 %", true);
        body.addView(row2);

        // DTC Fault Scanner Section
        TextView hDtc = new TextView(this);
        hDtc.setText("CÓDIGOS DE ERRO DA INJEÇÃO (DTC — MODE 03 / 04)");
        hDtc.setTextColor(palette.accent);
        hDtc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hDtc.setTypeface(null, Typeface.BOLD);
        hDtc.setPadding(0, dp(14), 0, dp(8));
        body.addView(hDtc);

        LinearLayout dtcBtns = new LinearLayout(this);
        dtcBtns.setOrientation(LinearLayout.HORIZONTAL);
        dtcBtns.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        Button bReadDtc = makeBtn("Ler Códigos de Erro (ECU)", palette.accent, onAcc);
        bReadDtc.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.2f));
        bReadDtc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!obd2Manager.getData().connected) {
                    Toast.makeText(ConfigActivity.this, "Conecte o adaptador ELM327 primeiro (ou ative Modo Demo)", Toast.LENGTH_SHORT).show();
                    return;
                }
                obd2Manager.requestReadDtcCodes();
                Toast.makeText(ConfigActivity.this, "Lendo códigos de erro da ECU...", Toast.LENGTH_SHORT).show();
            }
        });
        dtcBtns.addView(bReadDtc);

        Button bClearDtc = makeBtn("Apagar Erros (Reset Luz Injeção)",
                palette.isLight ? Color.parseColor("#FEE2E2") : Color.parseColor("#2A1218"),
                palette.isLight ? Color.parseColor("#B91C1C") : Color.parseColor("#FF6B6B"));
        LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        cdLp.leftMargin = dp(8);
        bClearDtc.setLayoutParams(cdLp);
        bClearDtc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!obd2Manager.getData().connected) {
                    Toast.makeText(ConfigActivity.this, "Conecte o adaptador ELM327 primeiro", Toast.LENGTH_SHORT).show();
                    return;
                }
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Apagar Códigos de Erro (Mode 04)?")
                        .setMessage("Isso envia o comando OBD2 '04' para apagar a luz da injeção e limpar os códigos gravados na ECU. Deseja continuar?")
                        .setPositiveButton("Apagar Erros", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dlg, int w) {
                                obd2Manager.requestClearDtcCodes();
                                Toast.makeText(ConfigActivity.this, "Comando de limpeza enviado à ECU!", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        dtcBtns.addView(bClearDtc);
        body.addView(dtcBtns);

        obdDtcListBox = new LinearLayout(this);
        obdDtcListBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams olLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olLp.topMargin = dp(8);
        obdDtcListBox.setLayoutParams(olLp);
        body.addView(obdDtcListBox);

        refreshObdLiveViews(d);
    }

    private TextView addObdMetricCard(LinearLayout row, String label, String initialVal, boolean marginLeft) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (marginLeft) lp.leftMargin = dp(8);
        box.setLayoutParams(lp);

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(palette.textSecondary);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        l.setTypeface(null, Typeface.BOLD);
        box.addView(l);

        TextView v = new TextView(this);
        v.setText(initialVal);
        v.setTextColor(palette.accent);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        v.setTypeface(null, Typeface.BOLD);
        v.setPadding(0, dp(3), 0, 0);
        box.addView(v);

        row.addView(box);
        return v;
    }

    private void refreshObdLiveViews(Obd2Manager.ObdData d) {
        if (tvObdStatus == null || d == null) return;
        String savedName = obd2Manager.getSavedDeviceName();
        String savedInfo = savedName.isEmpty() ? "Nenhum adaptador selecionado" : ("Adaptador: " + savedName);
        String diag = (d.diagText != null && !d.diagText.isEmpty() && d.connected) ? ("  •  " + d.diagText) : "";
        tvObdStatus.setText("Status: " + d.statusText + "   |   " + savedInfo + diag);
        tvObdStatus.setTextColor(d.connected ? Color.parseColor("#2EE59D") : palette.textSecondary);

        Locale br = new Locale("pt", "BR");
        if (tvObdRpm != null) {
            tvObdRpm.setText(d.connected ? String.format(br, "%,d RPM", d.rpm) : "-- RPM");
            tvObdRpm.setTextColor(d.rpm >= 5500 ? Color.parseColor("#FF5252") : palette.accent);
        }
        if (tvObdTemp != null) {
            tvObdTemp.setText(d.connected ? (d.coolantTempC + " °C") : "-- °C");
            tvObdTemp.setTextColor(d.coolantTempC >= 102 ? Color.parseColor("#FF5252")
                    : (d.coolantTempC >= 70 ? Color.parseColor("#2EE59D") : palette.textPrimary));
        }
        if (tvObdVolt != null) {
            tvObdVolt.setText(d.connected && d.batteryVolts > 0 ? String.format(br, "%.1f V", d.batteryVolts) : "-- V");
            tvObdVolt.setTextColor(d.batteryVolts > 0 && d.batteryVolts < 11.8 ? Color.parseColor("#FF5252")
                    : (d.batteryVolts >= 13.4 ? Color.parseColor("#2EE59D") : palette.accent2));
        }
        if (tvObdSpeed != null) tvObdSpeed.setText(d.connected ? (d.speedKmh + " km/h") : "-- km/h");
        if (tvObdLoad != null) tvObdLoad.setText(d.connected ? (d.engineLoadPct + " %") : "-- %");
        if (tvObdThrottle != null) tvObdThrottle.setText(d.connected ? (d.throttlePct + "% • " + d.intakeTempC + "°C") : "--");

        if (obdDtcListBox != null) {
            obdDtcListBox.removeAllViews();
            if (!d.connected) {
                TextView info = new TextView(this);
                info.setText("Pareie seu adaptador ELM327 nas configurações Bluetooth da central (PIN geralmente 1234 ou 0000), depois toque em 'Escolher ELM327' e 'Conectar OBD2'.");
                info.setTextColor(palette.textSecondary);
                info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                info.setPadding(dp(8), dp(6), dp(8), dp(6));
                obdDtcListBox.addView(info);
            } else if (d.dtcCodes == null || d.dtcCodes.isEmpty()) {
                TextView ok = new TextView(this);
                ok.setText("✓ Nenhum código de erro (DTC) ativo na ECU!");
                ok.setTextColor(Color.parseColor("#2EE59D"));
                ok.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                ok.setTypeface(null, Typeface.BOLD);
                ok.setPadding(dp(12), dp(10), dp(12), dp(10));
                ok.setBackground(makeRounded(palette.bg, Color.parseColor("#2EE59D"), 10, 1));
                obdDtcListBox.addView(ok);
            } else {
                for (String code : d.dtcCodes) {
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(dp(12), dp(8), dp(12), dp(8));
                    row.setBackground(makeRounded(palette.bg, Color.parseColor("#FF5252"), 10, 1));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = dp(6);
                    row.setLayoutParams(lp);

                    TextView c1 = new TextView(this);
                    c1.setText("⚠ " + code);
                    c1.setTextColor(Color.parseColor("#FF5252"));
                    c1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                    c1.setTypeface(null, Typeface.BOLD);
                    row.addView(c1);

                    TextView c2 = new TextView(this);
                    c2.setText(Obd2Manager.describeDtc(code));
                    c2.setTextColor(palette.textPrimary);
                    c2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    row.addView(c2);
                    obdDtcListBox.addView(row);
                }
            }
        }
    }

    private void openObdDevicePickerDialog() {
        final int onAcc = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.setBackgroundColor(palette.bg);

        final TextView tvScanStatus = new TextView(this);
        tvScanStatus.setText("Iniciando busca de dispositivos Bluetooth próximos...");
        tvScanStatus.setTextColor(palette.accent);
        tvScanStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvScanStatus.setTypeface(null, Typeface.BOLD);
        tvScanStatus.setPadding(0, 0, 0, dp(8));
        root.addView(tvScanStatus);

        LinearLayout toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        trLp.bottomMargin = dp(10);
        toolsRow.setLayoutParams(trLp);

        final Button bRescan = makeBtn("🔄 Buscar Agora", palette.accent, onAcc);
        bRescan.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bRescan.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        toolsRow.addView(bRescan);

        Button bManualMac = makeBtn("⌨ MAC Manual", palette.btnBg, palette.textPrimary);
        bManualMac.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams mmLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        mmLp.leftMargin = dp(6);
        bManualMac.setLayoutParams(mmLp);
        toolsRow.addView(bManualMac);

        Button bSysBt = makeBtn("⚙ BT Central", palette.btnBg, palette.accent2);
        bSysBt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        sbLp.leftMargin = dp(6);
        bSysBt.setLayoutParams(sbLp);
        toolsRow.addView(bSysBt);
        root.addView(toolsRow);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(290)));
        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox);
        root.addView(sv);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("🔍 Buscar & Conectar OBD2 (Bluetooth)")
                .setView(root)
                .setNegativeButton("Fechar", null)
                .create();

        final Obd2Manager.ScanListener scanCb = new Obd2Manager.ScanListener() {
            @Override
            public void onScanDeviceListChanged(final List<Obd2Manager.PairedDeviceInfo> devices, boolean scanning, String statusMsg) {
                tvScanStatus.setText((scanning ? "📡 " : "✓ ") + statusMsg);
                bRescan.setText(scanning ? "⏳ Buscando..." : "🔄 Buscar Agora");
                listBox.removeAllViews();
                if (devices == null || devices.isEmpty()) {
                    TextView empty = new TextView(ConfigActivity.this);
                    empty.setText("Nenhum dispositivo encontrado ainda.\nVerifique se o ELM327 está plugado na porta OBD2 do carro com a ignição ligada e toque em 'Buscar Agora' ou 'BT Central'.");
                    empty.setTextColor(palette.textSecondary);
                    empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    empty.setPadding(dp(8), dp(12), dp(8), dp(12));
                    listBox.addView(empty);
                    return;
                }
                for (final Obd2Manager.PairedDeviceInfo di : devices) {
                    LinearLayout item = new LinearLayout(ConfigActivity.this);
                    item.setOrientation(LinearLayout.HORIZONTAL);
                    item.setGravity(Gravity.CENTER_VERTICAL);
                    item.setPadding(dp(12), dp(10), dp(12), dp(10));
                    int stroke = di.looksLikeObd ? Color.parseColor("#2EE59D") : palette.cardStroke;
                    item.setBackground(makeRounded(palette.cardBg, stroke, 12, di.looksLikeObd ? 2 : 1));
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    ilp.bottomMargin = dp(7);
                    item.setLayoutParams(ilp);

                    LinearLayout infoCol = new LinearLayout(ConfigActivity.this);
                    infoCol.setOrientation(LinearLayout.VERTICAL);
                    infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    TextView t1 = new TextView(ConfigActivity.this);
                    t1.setText((di.looksLikeObd ? "🚗 " : "📶 ") + di.name);
                    t1.setTextColor(di.looksLikeObd ? Color.parseColor("#2EE59D") : palette.textPrimary);
                    t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                    t1.setTypeface(null, Typeface.BOLD);
                    infoCol.addView(t1);

                    String meta = di.address + (di.isPaired ? "  •  Pareado" : "  •  Novo (tocar para parear)");
                    if (di.rssi != 0) meta += "  •  " + di.rssi + " dBm";
                    if (di.looksLikeObd) meta += "  •  OBD2";
                    TextView t2 = new TextView(ConfigActivity.this);
                    t2.setText(meta);
                    t2.setTextColor(palette.textSecondary);
                    t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    infoCol.addView(t2);
                    item.addView(infoCol);

                    TextView pill = new TextView(ConfigActivity.this);
                    pill.setText(di.isPaired ? "Conectar" : "Parear");
                    pill.setTextColor(di.looksLikeObd ? Color.parseColor("#06101A") : palette.accent);
                    pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    pill.setTypeface(null, Typeface.BOLD);
                    pill.setPadding(dp(12), dp(7), dp(12), dp(7));
                    pill.setBackground(makeRounded(di.looksLikeObd ? Color.parseColor("#2EE59D") : palette.btnBg, stroke, 10, 1));
                    item.addView(pill);

                    item.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            obd2Manager.stopBluetoothScan();
                            dlg.dismiss();
                            Toast.makeText(ConfigActivity.this,
                                    (di.isPaired ? "Conectando a " : "Pareando e conectando a ") + di.name + "...",
                                    Toast.LENGTH_SHORT).show();
                            obd2Manager.pairAndConnectDevice(di.name, di.address);
                            selectTab(TAB_OBD2);
                        }
                    });
                    listBox.addView(item);
                }
            }
        };

        bRescan.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                obd2Manager.startBluetoothScan(scanCb);
            }
        });
        bSysBt.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); }
                catch (Exception ignored) {}
            }
        });
        bManualMac.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final EditText et = makeInput("Ex: 00:1D:A5:68:98:8B");
                et.setText(obd2Manager.getSavedDeviceMac());
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Conectar OBD2 por Endereço MAC")
                        .setView(et)
                        .setPositiveButton("Conectar", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d2, int w2) {
                                String mac = et.getText().toString().trim().toUpperCase(Locale.US);
                                if (mac.length() >= 11) {
                                    obd2Manager.stopBluetoothScan();
                                    dlg.dismiss();
                                    obd2Manager.pairAndConnectDevice("OBD2 (" + mac + ")", mac);
                                    selectTab(TAB_OBD2);
                                }
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });

        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface dialog) {
                obd2Manager.stopBluetoothScan();
            }
        });
        dlg.show();
        obd2Manager.startBluetoothScan(scanCb);
    }

    private void buildSkinAndEqCard(LinearLayout body, int onAccentText) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRounded(palette.bg, Color.parseColor("#00E5FF"), 14, 2));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        clp.bottomMargin = dp(12);
        card.setLayoutParams(clp);

        TextView hdr = new TextView(this);
        hdr.setText("🎨 SKIN DA TELA PRINCIPAL (REGISCAR 5.0) & EQUALIZADOR PIONEER DSP");
        hdr.setTextColor(Color.parseColor("#00E5FF"));
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hdr.setTypeface(null, Typeface.BOLD);
        card.addView(hdr);

        TextView sub = new TextView(this);
        sub.setText("Escolha o visual completo da tela inicial: Clássica (4.x) ou Pioneer Golfinho OEL 1999 com atalhos do ecossistema REGISCAR.");
        sub.setTextColor(palette.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setPadding(0, dp(3), 0, dp(10));
        card.addView(sub);

        String activeSkin = SkinConfig.getActiveSkin(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

        boolean isClassic = SkinConfig.SKIN_CLASSIC.equals(activeSkin);
        Button bClassic = makeBtn((isClassic ? "✓ " : "") + "🖥 Skin Clássica\nREGISCAR 4.x Drive-Safe",
                isClassic ? palette.accent : palette.btnBg,
                isClassic ? onAccentText : palette.textPrimary);
        bClassic.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bClassic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SkinConfig.setActiveSkin(ConfigActivity.this, SkinConfig.SKIN_CLASSIC);
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Skin Clássica salva no perfil! Volte à Home para visualizar.", Toast.LENGTH_SHORT).show();
                selectTab(TAB_DRIVER_PROFILE);
            }
        });
        row.addView(bClassic);

        boolean isDolphin = SkinConfig.SKIN_PIONEER_DOLPHIN.equals(activeSkin);
        Button bDolphin = makeBtn((isDolphin ? "✓ " : "") + "🐬 Pioneer Golfinho\nOEL Clássico 1999 HD",
                isDolphin ? Color.parseColor("#00D4FF") : Color.parseColor("#0A2242"),
                isDolphin ? Color.parseColor("#040D1C") : Color.parseColor("#7CE8FF"));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        dlp.leftMargin = dp(10);
        bDolphin.setLayoutParams(dlp);
        bDolphin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SkinConfig.setActiveSkin(ConfigActivity.this, SkinConfig.SKIN_PIONEER_DOLPHIN);
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Skin Pioneer Golfinho OEL 1999 salva no perfil! Volte à Home!", Toast.LENGTH_SHORT).show();
                selectTab(TAB_DRIVER_PROFILE);
            }
        });
        row.addView(bDolphin);

        final boolean canSkin3 = SkinConfig.canUseSkin3(this);
        boolean isViva = canSkin3 && SkinConfig.SKIN_GARAGEM_VIVA.equals(activeSkin);
        Button bViva = makeBtn(
                canSkin3
                        ? ((isViva ? "✓ " : "") + "✨ Garagem Viva\nEstúdio • OBD2 & FIPE")
                        : "🔒 Garagem Viva\nExclusivo Testadores",
                isViva ? Color.parseColor("#FF2E93") : (canSkin3 ? Color.parseColor("#1D1036") : Color.parseColor("#161B26")),
                isViva ? Color.WHITE : (canSkin3 ? Color.parseColor("#E9D5FF") : Color.parseColor("#64748B")));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        vlp.leftMargin = dp(8);
        bViva.setLayoutParams(vlp);
        bViva.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!SkinConfig.canUseSkin3(ConfigActivity.this)) {
                    Toast.makeText(ConfigActivity.this, "A Skin 3 (Garagem Viva) está liberada apenas para contas Testadores Beta.", Toast.LENGTH_LONG).show();
                    return;
                }
                SkinConfig.setActiveSkin(ConfigActivity.this, SkinConfig.SKIN_GARAGEM_VIVA);
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Skin 3 — Garagem Viva salva no perfil! Volte à Home!", Toast.LENGTH_SHORT).show();
                selectTab(TAB_DRIVER_PROFILE);
            }
        });
        row.addView(bViva);
        card.addView(row);

        if (canSkin3) {
            final boolean showVivaTel = SkinConfig.isVivaShowTelemetry(this);
            Button bVivaTel = makeBtn(
                    (showVivaTel ? "✓ " : "○ ") + "Skin 3 (Garagem Viva): Exibir Velocidade e Consumo do Bordo à Esquerda — "
                            + (showVivaTel ? "ATIVADO" : "DESATIVADO"),
                    showVivaTel ? Color.parseColor("#0D2B3E") : Color.parseColor("#161B26"),
                    showVivaTel ? Color.parseColor("#7DD3FC") : Color.parseColor("#94A3B8"));
            LinearLayout.LayoutParams vtLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
            vtLp.topMargin = dp(8);
            bVivaTel.setLayoutParams(vtLp);
            bVivaTel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            bVivaTel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean next = !SkinConfig.isVivaShowTelemetry(ConfigActivity.this);
                    SkinConfig.setVivaShowTelemetry(ConfigActivity.this, next);
                    Toast.makeText(ConfigActivity.this,
                            next ? "Velocidade e Consumo ativados na Skin 3!" : "Velocidade e Consumo ocultados na Skin 3!",
                            Toast.LENGTH_SHORT).show();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            card.addView(bVivaTel);
        }

        Button bEq = makeBtn("🎚 Abrir Equalizador Gráfico Pioneer Golfinho (7 Bandas EEQ + Loudness + BMX + MOSFET)",
                Color.parseColor("#0D2D2A"), Color.parseColor("#2EE59D"));
        LinearLayout.LayoutParams eqLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        eqLp.topMargin = dp(10);
        bEq.setLayoutParams(eqLp);
        bEq.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(ConfigActivity.this, PioneerEqActivity.class));
            }
        });
        card.addView(bEq);
        body.addView(card);
    }

    // =========================================================================
    // TAB 9: PERFIL DO MOTORISTA (NOME, FOTO, TEMAS, CORES, FONTES, TAMANHOS E LAYOUT)
    // =========================================================================
    private void buildDriverProfileTab(LinearLayout body) {
        body.addView(makePageHeader("Perfil do Motorista",
                "Cadastre nome e foto (Interno / SD / Pendrive) e personalize temas, cores da tela, fontes, tamanhos dos ícones, velocímetro e layout — tudo salvo automaticamente no perfil ativo."));

        final int onAccentText = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");

        // 0. REGISCAR 5.0 — HOME SCREEN SKIN SELECTOR + PIONEER GOLFINHO GRAPHIC EQ!
        buildSkinAndEqCard(body, onAccentText);

        // 0B. FLOATING SIDE NAVIGATION & VOLUME BAR (PER DRIVER PROFILE!)
        buildFloatingNavBarCard(body, onAccentText);

        // 1. DRIVER PROFILES (1-TAP SWITCH + DRIVER NAME & PHOTO FROM SD/USB/INTERNAL)
        buildDriverProfilesSection(body, onAccentText);

        // 2. DAY / NIGHT MODE & SCREEN COLOR THEME (LINKED TO ACTIVE DRIVER PROFILE!)
        TextView tDn = new TextView(this);
        tDn.setText("MODO DIA / NOITE & TEMA DE CORES DA TELA (VINCULADO AO PERFIL)");
        tDn.setTextColor(palette.accent);
        tDn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tDn.setTypeface(null, Typeface.BOLD);
        tDn.setPadding(0, dp(14), 0, dp(8));
        body.addView(tDn);

        LinearLayout dnRow = new LinearLayout(this);
        dnRow.setOrientation(LinearLayout.HORIZONTAL);
        dnRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        final String[][] dnOpts = new String[][]{
                {ThemeConfig.DAY_NIGHT_AUTO, "Auto (06h–18h Dia)"},
                {ThemeConfig.DAY_NIGHT_DAY, "☀ Sempre Dia (Alto Contraste)"},
                {ThemeConfig.DAY_NIGHT_NIGHT, "☾ Sempre Noite"}
        };
        String curDn = themeConfig.getDayNightMode();
        for (int i = 0; i < dnOpts.length; i++) {
            final String modeId = dnOpts[i][0];
            boolean sel = modeId.equals(curDn);
            Button b = makeBtn(dnOpts[i][1], sel ? palette.accent : palette.btnBg, sel ? onAccentText : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    themeConfig.setDayNightMode(modeId);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    buildShell();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            dnRow.addView(b);
        }
        body.addView(dnRow);

        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        trLp.topMargin = dp(8);
        themeRow.setLayoutParams(trLp);
        String nightId = themeConfig.getNightTheme().id;
        for (int i = 0; i < ThemeConfig.THEMES.length; i++) {
            final ThemeConfig.ThemePalette tp = ThemeConfig.THEMES[i];
            boolean sel = tp.id.equals(nightId);
            Button b = makeBtn(tp.name, sel ? tp.accent : palette.btnBg,
                    sel ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : (palette.isLight ? palette.textPrimary : tp.accent));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    themeConfig.setTheme(tp.id);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    buildShell();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            themeRow.addView(b);
        }
        body.addView(themeRow);

        // 3. FONTS, PERCENTAGE SIZES (INFO & ICONS), TEXT COLORS & CUSTOM STYLES (LINKED TO ACTIVE PROFILE!)
        buildFontStylesSection(body, onAccentText);

        // 4. SPEEDOMETER STYLE (LINKED TO ACTIVE PROFILE!)
        TextView tSpeedo = new TextView(this);
        tSpeedo.setText("ESTILO DO VELOCÍMETRO DO PERFIL (OU TOQUE NO VELOCÍMETRO NA HOME)");
        tSpeedo.setTextColor(palette.accent);
        tSpeedo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tSpeedo.setTypeface(null, Typeface.BOLD);
        tSpeedo.setPadding(0, dp(14), 0, dp(8));
        body.addView(tSpeedo);

        final String[][] speedoOpts = new String[][]{
                {SpeedometerView.STYLE_DIGITAL, "Digital Moderno"},
                {SpeedometerView.STYLE_SPORT, "Esportivo RPM"},
                {SpeedometerView.STYLE_ANALOG, "Analógico Clássico"},
                {SpeedometerView.STYLE_NONE, "Sem velocímetro"}
        };
        String curSpeedo = themeConfig.getSpeedoStyle();
        for (int row = 0; row < 2; row++) {
            LinearLayout speedoRow = new LinearLayout(this);
            speedoRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
            if (row > 0) srLp.topMargin = dp(8);
            speedoRow.setLayoutParams(srLp);
            for (int col = 0; col < 2; col++) {
                int idx = row * 2 + col;
                final String stId = speedoOpts[idx][0];
                final String stLabel = speedoOpts[idx][1];
                boolean sel = stId.equals(curSpeedo);
                Button b = makeBtn(stLabel, sel ? palette.accent : palette.btnBg,
                        sel ? onAccentText : palette.textPrimary);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (col > 0) lp.leftMargin = dp(8);
                b.setLayoutParams(lp);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        themeConfig.setSpeedoStyle(stId);
                        driverProfileManager.saveCurrentStateToActiveProfile();
                        String msg = SpeedometerView.STYLE_NONE.equals(stId)
                                ? "Velocímetro ocultado neste perfil!"
                                : ("Velocímetro salvo no perfil: " + stLabel);
                        Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_SHORT).show();
                        selectTab(TAB_DRIVER_PROFILE);
                    }
                });
                speedoRow.addView(b);
            }
            body.addView(speedoRow);
        }

        // 5. WALLPAPER (PRESETS + BUILT-IN INTERNAL/SD/USB IMAGE BROWSER!)
        TextView tWall = new TextView(this);
        tWall.setText("PAPEL DE PAREDE DO PAINEL (INTERNO / SD / PENDRIVE USB)");
        tWall.setTextColor(palette.accent);
        tWall.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tWall.setTypeface(null, Typeface.BOLD);
        tWall.setPadding(0, dp(14), 0, dp(8));
        body.addView(tWall);

        LinearLayout wallRow = new LinearLayout(this);
        wallRow.setOrientation(LinearLayout.HORIZONTAL);
        wallRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        final String[][] wallOpts = new String[][]{
                {"theme", "Cor do Tema"},
                {"midnight_blue", "Azul Noturno"},
                {"carbon", "Carbono Escuro"},
                {"aurora_neon", "Aurora Neon"}
        };
        String curWall = themeConfig.getWallpaperPreset();
        for (int i = 0; i < wallOpts.length; i++) {
            final String wId = wallOpts[i][0];
            boolean sel = wId.equals(curWall);
            Button b = makeBtn(wallOpts[i][1], sel ? palette.accent : palette.btnBg,
                    sel ? onAccentText : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    themeConfig.setWallpaperPreset(wId);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    Toast.makeText(ConfigActivity.this, "Papel de parede salvo no perfil!", Toast.LENGTH_SHORT).show();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            wallRow.addView(b);
        }
        body.addView(wallRow);

        LinearLayout wallPhotoRow = new LinearLayout(this);
        wallPhotoRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams wprLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        wprLp.topMargin = dp(8);
        wallPhotoRow.setLayoutParams(wprLp);

        Button bPickWall = makeBtn("📁 Escolher Papel de Parede (Central / SD / USB)" + ("custom".equals(curWall) ? "  [ATIVO]" : ""),
                "custom".equals(curWall) ? palette.accent : palette.btnBg,
                "custom".equals(curWall) ? onAccentText : palette.accent2);
        bPickWall.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f));
        bPickWall.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                launchWallpaperImageBrowser();
            }
        });
        wallPhotoRow.addView(bPickWall);

        Button bClearPhoto = makeBtn("Usar Padrão", palette.btnBg, palette.textSecondary);
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.6f);
        cpLp.leftMargin = dp(8);
        bClearPhoto.setLayoutParams(cpLp);
        bClearPhoto.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                themeConfig.setWallpaperPreset("theme");
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Fundo padrão restaurado!", Toast.LENGTH_SHORT).show();
                selectTab(TAB_DRIVER_PROFILE);
            }
        });
        wallPhotoRow.addView(bClearPhoto);
        body.addView(wallPhotoRow);

        // 6. HOME LAYOUT (2 vs 3 DIVISIONS) & BOTTOM DOCK SHORTCUT COUNT (LINKED TO ACTIVE PROFILE!)
        boolean isPortNow = ScreenOrientationHelper.isPortrait(this);
        TextView tLay = new TextView(this);
        tLay.setText("DIVISÃO DA TELA PRINCIPAL (PADRÃO 2 DIVISÕES AMPLAS)");
        tLay.setTextColor(palette.accent);
        tLay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tLay.setTypeface(null, Typeface.BOLD);
        tLay.setPadding(0, dp(14), 0, dp(8));
        body.addView(tLay);

        TextView tvOnly2 = new TextView(this);
        tvOnly2.setText("✓ A Skin Clássica utiliza o padrão fixo de 2 Divisões Amplas (Carro / Velocímetro / GPS + alternância rápida entre Áudio & Vídeos/TV) tanto na Horizontal quanto na Vertical, oferecendo botões maiores e leitura mais segura ao dirigir.");
        tvOnly2.setTextColor(palette.textPrimary);
        tvOnly2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvOnly2.setPadding(dp(12), dp(10), dp(12), dp(10));
        tvOnly2.setBackground(makeRounded(palette.bg, palette.accent, 12, 1));
        body.addView(tvOnly2);

        TextView tDock = new TextView(this);
        tDock.setText("ATALHOS DE APLICATIVOS NA BARRA INFERIOR DO PERFIL");
        tDock.setTextColor(palette.accent);
        tDock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tDock.setTypeface(null, Typeface.BOLD);
        tDock.setPadding(0, dp(14), 0, dp(6));
        body.addView(tDock);

        TextView tDockSub = new TextView(this);
        tDockSub.setText("Defina quantos atalhos aparecem na barra inferior deste motorista (além de Todos Apps), com espaçamento uniforme:");
        tDockSub.setTextColor(palette.textSecondary);
        tDockSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tDockSub.setPadding(0, 0, 0, dp(8));
        body.addView(tDockSub);

        LinearLayout dockCntRow = new LinearLayout(this);
        dockCntRow.setOrientation(LinearLayout.HORIZONTAL);
        dockCntRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        int curDockCount = appRegistry != null ? appRegistry.getDockSlotCount() : AppRegistry.DOCK_SLOTS;
        for (int di = 0; di < AppRegistry.DOCK_COUNT_OPTIONS.length; di++) {
            final int optCount = AppRegistry.DOCK_COUNT_OPTIONS[di];
            boolean sel = (curDockCount == optCount);
            Button bCnt = makeBtn(optCount + " Atalhos",
                    sel ? palette.accent : palette.btnBg,
                    sel ? onAccentText : palette.textPrimary);
            bCnt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (di > 0) dlp.leftMargin = dp(8);
            bCnt.setLayoutParams(dlp);
            bCnt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (appRegistry != null) {
                        appRegistry.setDockSlotCount(optCount);
                    }
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    Toast.makeText(ConfigActivity.this,
                            "Barra inferior do perfil configurada para " + optCount + " atalhos!",
                            Toast.LENGTH_SHORT).show();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            dockCntRow.addView(bCnt);
        }
        body.addView(dockCntRow);
    }

    // =========================================================================
    // TAB 10: CONTA GOOGLE & PORTAL WEB ("MINHA GARAGEM REGISCAR" — CUSTO R$ 0)
    // =========================================================================
    private void buildCloudAccountTab(LinearLayout body) {
        final int onAcc = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");
        final int green = Color.parseColor("#2EE59D");
        final int cyan = Color.parseColor("#00D4FF");
        final boolean isPort = ScreenOrientationHelper.isPortrait(this);
        final RegisCarCloudManager.CloudAccount acc = cloudManager.getAccount();

        body.addView(makePageHeader("Conta Google & Rastreamento Online",
                "100% automático e gratuito: aponte o celular para o QR Code abaixo e entre com sua Conta Google para rastrear seu carro, ver câmeras e enviar arquivos!"));

        // 1. ACCOUNT STATUS CARD
        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        statusCard.setBackground(makeRounded(palette.cardBg, acc.isRegistered() ? green : cyan, 14, 1));
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.topMargin = dp(8);
        statusCard.setLayoutParams(sclp);

        TextView tvSt = new TextView(this);
        tvSt.setText(acc.isRegistered()
                ? ("● CONECTADO: " + acc.userName + " (" + acc.userEmail + ")")
                : "○ ESCANEIE O QR CODE ABAIXO PARA CONECTAR SEU CARRO");
        tvSt.setTextColor(acc.isRegistered() ? green : cyan);
        tvSt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvSt.setTypeface(null, Typeface.BOLD);
        statusCard.addView(tvSt);

        TextView tvMeta = new TextView(this);
        tvMeta.setText("Central: " + acc.deviceId
                + "  •  Nuvem REGISCAR: Ativa (Automática)"
                + (TextUtils.isEmpty(acc.lastSyncMsg) ? "" : ("\n" + acc.lastSyncMsg)));
        tvMeta.setTextColor(palette.textSecondary);
        tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvMeta.setPadding(0, dp(4), 0, dp(10));
        statusCard.addView(tvMeta);

        LinearLayout stBtns = new LinearLayout(this);
        stBtns.setOrientation(LinearLayout.HORIZONTAL);
        stBtns.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        final Button bSync = makeBtn("☁ Sincronizar Carro & Perfis Agora", green, onAcc);
        bSync.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        bSync.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f));
        bSync.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                bSync.setEnabled(false);
                bSync.setText("Sincronizando...");
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final String res = cloudManager.syncFullStateSync(0.0, 0.0, 0);
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(ConfigActivity.this, res, Toast.LENGTH_LONG).show();
                                if (activeTab == TAB_CLOUD) selectTab(TAB_CLOUD);
                            }
                        });
                    }
                });
            }
        });
        stBtns.addView(bSync);

        if (acc.isRegistered()) {
            Button bOut = makeBtn("Sair da Conta", Color.parseColor("#3B161C"), Color.parseColor("#FF6B6B"));
            bOut.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.8f);
            olp.leftMargin = dp(10);
            bOut.setLayoutParams(olp);
            bOut.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    cloudManager.signOut();
                    Toast.makeText(ConfigActivity.this, "Conta Google desconectada desta central.", Toast.LENGTH_SHORT).show();
                    selectTab(TAB_CLOUD);
                }
            });
            stBtns.addView(bOut);
        }
        statusCard.addView(stBtns);
        body.addView(statusCard);

        // 2. QR CODE & ON-DEVICE LOGIN CARD (PERSISTENT BACKGROUND WATCHER EVEN WHILE CHROME IS OPEN!)
        activeCloudPairCode = cloudManager.getOrCreatePairingCode();
        final String pairUrl = cloudManager.buildPortalPairingUrl(activeCloudPairCode);
        if (acc.hasCloudBackend() && !acc.isRegistered()) {
            cloudManager.startPairingWatcher(activeCloudPairCode, new Runnable() {
                @Override public void run() {
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(ConfigActivity.this, "☁ Conta Google vinculada e sincronizada!", Toast.LENGTH_LONG).show();
                            if (activeTab == TAB_CLOUD) selectTab(TAB_CLOUD);
                        }
                    });
                }
            });
        }

        LinearLayout qrCard = new LinearLayout(this);
        qrCard.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        qrCard.setGravity(Gravity.CENTER_VERTICAL);
        qrCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        qrCard.setBackground(makeRounded(palette.bg, palette.cardStroke, 14, 1));
        LinearLayout.LayoutParams qclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qclp.topMargin = dp(10);
        qrCard.setLayoutParams(qclp);

        ImageView ivQr = new ImageView(this);
        int qrSz = dp(156);
        LinearLayout.LayoutParams qilp = new LinearLayout.LayoutParams(qrSz, qrSz);
        if (isPort) { qilp.gravity = Gravity.CENTER_HORIZONTAL; qilp.bottomMargin = dp(10); }
        else qilp.rightMargin = dp(16);
        ivQr.setLayoutParams(qilp);
        ivQr.setBackgroundColor(Color.WHITE);
        ivQr.setPadding(dp(6), dp(6), dp(6), dp(6));
        try {
            Bitmap qrBmp = QrCodeGenerator.generateQrBitmap(pairUrl, 320);
            if (qrBmp != null) ivQr.setImageBitmap(qrBmp);
        } catch (Throwable ignored) {}
        qrCard.addView(ivQr);

        LinearLayout qrInfo = new LinearLayout(this);
        qrInfo.setOrientation(LinearLayout.VERTICAL);
        qrInfo.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tQrH = new TextView(this);
        tQrH.setText("CONEXÃO AUTOMÁTICA PELO CELULAR (2 PASSOS)");
        tQrH.setTextColor(cyan);
        tQrH.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tQrH.setTypeface(null, Typeface.BOLD);
        qrInfo.addView(tQrH);

        TextView tCode = new TextView(this);
        tCode.setText("Código: " + activeCloudPairCode);
        tCode.setTextColor(Color.WHITE);
        tCode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tCode.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tCode.setPadding(0, dp(4), 0, dp(6));
        qrInfo.addView(tCode);

        TextView tSteps = new TextView(this);
        tSteps.setText("OPÇÃO 1 (Mais rápida): Aponte a câmera do celular para o QR Code e toque em 'Entrar com Google'.\n"
                + "OPÇÃO 2 (Aqui na central): Toque no botão abaixo para fazer login com sua Conta Google direto nesta tela!");
        tSteps.setTextColor(palette.textSecondary);
        tSteps.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        qrInfo.addView(tSteps);

        LinearLayout qrBtns = new LinearLayout(this);
        qrBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        qblp.topMargin = dp(10);
        qrBtns.setLayoutParams(qblp);

        Button bLoginHere = makeBtn("🔑 Entrar com Google aqui na Central", cyan, onAcc);
        bLoginHere.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        bLoginHere.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.45f));
        bLoginHere.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // Start persistent background watcher BEFORE opening Chrome so pairing completes even while Chrome is in foreground!
                cloudManager.startPairingWatcher(activeCloudPairCode, new Runnable() {
                    @Override public void run() {
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(ConfigActivity.this, "☁ Conta Google vinculada e carro sincronizado!", Toast.LENGTH_LONG).show();
                                if (activeTab == TAB_CLOUD) selectTab(TAB_CLOUD);
                            }
                        });
                    }
                });
                try {
                    Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(pairUrl));
                    browserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(browserIntent);
                    Toast.makeText(ConfigActivity.this, "Entre com sua Conta Google — o carro será vinculado automaticamente!", Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(ConfigActivity.this, "Navegador não encontrado na central — use o QR Code pelo celular.", Toast.LENGTH_LONG).show();
                }
            }
        });
        qrBtns.addView(bLoginHere);

        Button bNewQr = makeBtn("🔄 Novo Código", palette.btnBg, palette.textPrimary);
        bNewQr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams nqlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.75f);
        nqlp.leftMargin = dp(8);
        bNewQr.setLayoutParams(nqlp);
        bNewQr.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                cloudManager.generateNewPairingCode();
                selectTab(TAB_CLOUD);
            }
        });
        qrBtns.addView(bNewQr);
        qrInfo.addView(qrBtns);
        qrCard.addView(qrInfo);
        body.addView(qrCard);

        // 3. REMOTE PRIVACY PERMISSIONS (USER IN 100% CONTROL!)
        TextView tPerm = new TextView(this);
        tPerm.setText("PERMISSÕES REMOTAS DO PORTAL WEB (PRIVACIDADE DO MOTORISTA)");
        tPerm.setTextColor(palette.accent);
        tPerm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tPerm.setTypeface(null, Typeface.BOLD);
        tPerm.setPadding(0, dp(14), 0, dp(6));
        body.addView(tPerm);

        LinearLayout permRow = new LinearLayout(this);
        permRow.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        permRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Object[][] pDefs = new Object[][]{
                {"📍 Rastreamento GPS", acc.allowTracking, 0},
                {"📤 Receber Arquivos", acc.allowFiles, 1},
                {"📷 Câmeras & DVR", acc.allowCameras, 2}
        };
        for (int i = 0; i < pDefs.length; i++) {
            final String lbl = (String) pDefs[i][0];
            final boolean on = (Boolean) pDefs[i][1];
            final int which = (Integer) pDefs[i][2];
            Button bp = makeBtn((on ? "✓ " : "✕ ") + lbl,
                    on ? Color.parseColor("#112C24") : palette.btnBg,
                    on ? green : palette.textSecondary);
            bp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams plp = isPort
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
                    : new LinearLayout.LayoutParams(0, dp(50), 1f);
            if (i > 0) {
                if (isPort) plp.topMargin = dp(8);
                else plp.leftMargin = dp(8);
            }
            bp.setLayoutParams(plp);
            bp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean nt = which == 0 ? !acc.allowTracking : acc.allowTracking;
                    boolean nf = which == 1 ? !acc.allowFiles : acc.allowFiles;
                    boolean nc = which == 2 ? !acc.allowCameras : acc.allowCameras;
                    cloudManager.setPermissions(nt, nf, nc);
                    selectTab(TAB_CLOUD);
                }
            });
            permRow.addView(bp);
        }
        body.addView(permRow);
    }

    private void buildDriveSafeCard(LinearLayout body) {
        if (driveSafeConfig == null) return;
        final int onAcc = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");
        final int green = Color.parseColor("#2EE59D");
        boolean dsOn = driveSafeConfig.isEnabled();
        boolean beepOn = driveSafeConfig.isTapSoundEnabled();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(12));
        card.setBackground(makeRounded(palette.cardBg, dsOn ? green : palette.cardStroke, 14, 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        card.setLayoutParams(clp);

        TextView ttl = new TextView(this);
        ttl.setText("🚘 INTERFACE DRIVE-SAFE 4.0 (BOTÕES GRANDES ANTI-TOQUE ACIDENTAL)");
        ttl.setTextColor(dsOn ? green : palette.accent);
        ttl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        ttl.setTypeface(null, Typeface.BOLD);
        card.addView(ttl);

        TextView sub = new TextView(this);
        sub.setText("Projetado para carro em movimento: botões grandes (56–66 dp), espaçamento amplo entre toques, barra superior limpa + Painel Rápido 3×3 sem risco de clicar em Desligar/Manobrista sem querer.");
        sub.setTextColor(palette.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setPadding(0, dp(4), 0, dp(8));
        card.addView(sub);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        Button bMode = makeBtn(dsOn ? "✓ Drive-Safe 4.0 ATIVO" : "Ativar Drive-Safe 4.0",
                dsOn ? green : palette.btnBg, dsOn ? onAcc : palette.textPrimary);
        bMode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bMode.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.2f));
        bMode.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                driveSafeConfig.setEnabled(!driveSafeConfig.isEnabled());
                Toast.makeText(ConfigActivity.this,
                        driveSafeConfig.isEnabled() ? "Modo Drive-Safe 4.0 ativado!" : "Modo Clássico compacto ativado!",
                        Toast.LENGTH_SHORT).show();
                selectTab(TAB_SYSTEM);
            }
        });
        row.addView(bMode);

        Button bBeep = makeBtn(beepOn ? "🔊 Bip ao Clicar: ON" : "🔇 Bip ao Clicar: OFF",
                beepOn ? palette.accent : palette.btnBg, beepOn ? onAcc : palette.textPrimary);
        bBeep.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        blp.leftMargin = dp(8);
        bBeep.setLayoutParams(blp);
        bBeep.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                driveSafeConfig.setTapSoundEnabled(!driveSafeConfig.isTapSoundEnabled());
                driveSafeConfig.triggerTapFeedback(v);
                selectTab(TAB_SYSTEM);
            }
        });
        row.addView(bBeep);
        card.addView(row);
        body.addView(card);
    }

    // =========================================================================
    // LIVE SYSTEM & LAUNCHER PERFORMANCE MONITOR (RAM, CPU, TEMP + OPTIMIZER)
    // =========================================================================
    private void buildLivePerformanceCard(LinearLayout body) {
        final int onAccentText = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");
        final int green = Color.parseColor("#2EE59D");
        final int cyan = Color.parseColor("#00D4FF");
        final boolean isPort = ScreenOrientationHelper.isPortrait(this);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackground(makeRounded(palette.cardBg, cyan, 14, 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        card.setLayoutParams(clp);

        // Header row
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("MONITOR DE MEMÓRIA, CPU & TEMPERATURA");
        tvTitle.setTextColor(cyan);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hdr.addView(tvTitle);

        TextView tvLiveBadge = new TextView(this);
        tvLiveBadge.setText("● AO VIVO");
        tvLiveBadge.setTextColor(green);
        tvLiveBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvLiveBadge.setTypeface(null, Typeface.BOLD);
        tvLiveBadge.setPadding(dp(8), dp(2), dp(8), dp(2));
        tvLiveBadge.setBackground(makeRounded(Color.parseColor("#112C24"), green, 10, 1));
        hdr.addView(tvLiveBadge);
        card.addView(hdr);

        tvPerfUptime = new TextView(this);
        tvPerfUptime.setText("Lendo telemetria da central em tempo real...");
        tvPerfUptime.setTextColor(palette.textSecondary);
        tvPerfUptime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvPerfUptime.setPadding(0, dp(3), 0, dp(8));
        card.addView(tvPerfUptime);

        // Row 1: System RAM + Launcher RAM
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row1.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Tile 1: System RAM
        LinearLayout tSysRam = makePerfTile(isPort, false);
        TextView lSysRam = makePerfLabel("RAM DO SISTEMA");
        tSysRam.addView(lSysRam);
        tvPerfSysRamPct = makePerfBigVal("--%");
        tSysRam.addView(tvPerfSysRamPct);
        barPerfSysRam = addPerfBar(tSysRam);
        tvPerfSysRamDetail = makePerfSub("Calculando memória total...");
        tSysRam.addView(tvPerfSysRamDetail);
        row1.addView(tSysRam);

        // Tile 2: Launcher RAM
        LinearLayout tAppRam = makePerfTile(isPort, true);
        TextView lAppRam = makePerfLabel("RAM DA REGISCAR LAUNCHER");
        tAppRam.addView(lAppRam);
        tvPerfAppRamVal = makePerfBigVal("-- MB (0,0%)");
        tAppRam.addView(tvPerfAppRamVal);
        barPerfAppRam = addPerfBar(tAppRam);
        tvPerfAppRamDetail = makePerfSub("Java Heap • Nativa • Cache");
        tAppRam.addView(tvPerfAppRamDetail);
        row1.addView(tAppRam);
        card.addView(row1);

        // Row 2: CPU (System + Launcher) + Processor Temperature
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(8);
        row2.setLayoutParams(r2lp);

        // Tile 3: CPU System & Launcher
        LinearLayout tCpu = makePerfTile(isPort, false);
        TextView lCpu = makePerfLabel("USO DE PROCESSADOR (CPU AO VIVO)");
        tCpu.addView(lCpu);
        tvPerfCpuVal = makePerfBigVal("Sistema: --%  •  Launcher: --%");
        tvPerfCpuVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tCpu.addView(tvPerfCpuVal);
        TextView lBarSys = makePerfMiniBarLabel("CPU Total do Sistema");
        tCpu.addView(lBarSys);
        barPerfSysCpu = addPerfBar(tCpu);
        TextView lBarApp = makePerfMiniBarLabel("CPU da REGISCAR Launcher");
        tCpu.addView(lBarApp);
        barPerfAppCpu = addPerfBar(tCpu);
        tvPerfCpuDetail = makePerfSub("Lendo núcleos e frequência...");
        tCpu.addView(tvPerfCpuDetail);
        row2.addView(tCpu);

        // Tile 4: Processor Temperature
        LinearLayout tTemp = makePerfTile(isPort, true);
        TextView lTemp = makePerfLabel("TEMPERATURA DO PROCESSADOR / PLACA");
        tTemp.addView(lTemp);

        LinearLayout tempValRow = new LinearLayout(this);
        tempValRow.setOrientation(LinearLayout.HORIZONTAL);
        tempValRow.setGravity(Gravity.CENTER_VERTICAL);
        tvPerfTempVal = makePerfBigVal("-- °C");
        tempValRow.addView(tvPerfTempVal);

        tvPerfTempBadge = new TextView(this);
        tvPerfTempBadge.setText("Normal");
        tvPerfTempBadge.setTextColor(green);
        tvPerfTempBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvPerfTempBadge.setTypeface(null, Typeface.BOLD);
        tvPerfTempBadge.setPadding(dp(8), dp(2), dp(8), dp(2));
        tvPerfTempBadge.setBackground(makeRounded(Color.parseColor("#112C24"), green, 10, 1));
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tblp.leftMargin = dp(10);
        tvPerfTempBadge.setLayoutParams(tblp);
        tempValRow.addView(tvPerfTempBadge);
        tTemp.addView(tempValRow);

        tvPerfTempDetail = makePerfSub("Sensor térmico da central...");
        tTemp.addView(tvPerfTempDetail);
        row2.addView(tTemp);
        card.addView(row2);

        // Action row: Optimize Memory Now
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(isPort ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        actRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arlp.topMargin = dp(10);
        actRow.setLayoutParams(arlp);

        tvPerfOptStatus = new TextView(this);
        tvPerfOptStatus.setText("Caches de carros, logos e miniaturas protegidos contra estouro de memória (OOM).");
        tvPerfOptStatus.setTextColor(palette.textSecondary);
        tvPerfOptStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvPerfOptStatus.setLayoutParams(isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actRow.addView(tvPerfOptStatus);

        final Button btnOpt = makeBtn("🧹 Otimizar Memória Agora", green, onAccentText);
        btnOpt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btnOpt.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams bolp = new LinearLayout.LayoutParams(
                isPort ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        if (isPort) bolp.topMargin = dp(6);
        else bolp.leftMargin = dp(10);
        btnOpt.setLayoutParams(bolp);
        btnOpt.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btnOpt.setEnabled(false);
                btnOpt.setText("Limpando cache...");
                bg.execute(new Runnable() {
                    @Override
                    public void run() {
                        final SystemPerformanceMonitor.OptimizeResult r = perfMonitor.optimizeMemoryNow(ConfigActivity.this);
                        final SystemPerformanceMonitor.Snapshot snap = perfMonitor.sample(ConfigActivity.this);
                        uiHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                btnOpt.setEnabled(true);
                                btnOpt.setText("🧹 Otimizar Memória Agora");
                                updateLivePerformanceViews(snap);
                                String msg = String.format(new Locale("pt", "BR"),
                                        "Memória otimizada! PSS: %.1f → %.1f MB (liberados %.1f MB, %d arq. temp.)",
                                        r.beforePssMb, r.afterPssMb, r.freedMb, r.cacheFilesRemoved);
                                if (tvPerfOptStatus != null) {
                                    tvPerfOptStatus.setText(msg);
                                    tvPerfOptStatus.setTextColor(green);
                                }
                                Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                });
            }
        });
        actRow.addView(btnOpt);
        card.addView(actRow);

        body.addView(card);

        // Start live refresh loop immediately
        if (perfMonitor != null) {
            perfMonitor.resetBaseline();
            startPerfTicker();
        }
    }

    private LinearLayout makePerfTile(boolean isPort, boolean isSecond) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.setBackground(makeRounded(palette.bg, palette.cardStroke, 10, 1));
        LinearLayout.LayoutParams lp = isPort
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (isSecond) {
            if (isPort) lp.topMargin = dp(8);
            else lp.leftMargin = dp(8);
        }
        box.setLayoutParams(lp);
        return box;
    }

    private TextView makePerfLabel(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private TextView makePerfBigVal(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(palette.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, dp(2), 0, dp(4));
        return tv;
    }

    private TextView makePerfMiniBarLabel(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        tv.setPadding(0, dp(2), 0, dp(2));
        return tv;
    }

    private TextView makePerfSub(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setPadding(0, dp(4), 0, 0);
        return tv;
    }

    private View addPerfBar(LinearLayout parent) {
        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 6, 0));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        tlp.bottomMargin = dp(3);
        track.setLayoutParams(tlp);

        View fill = new View(this);
        fill.setBackground(makeRounded(Color.parseColor("#2EE59D"), 0, 6, 0));
        fill.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.05f));
        track.addView(fill);

        View rest = new View(this);
        rest.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.95f));
        track.addView(rest);

        parent.addView(track);
        return fill;
    }

    private void setPerfBarProgress(View fill, float pct, int color) {
        if (fill == null || !(fill.getParent() instanceof LinearLayout)) return;
        float clamped = Math.max(2f, Math.min(100f, pct));
        LinearLayout track = (LinearLayout) fill.getParent();
        if (track.getChildCount() >= 2) {
            LinearLayout.LayoutParams lpFill = (LinearLayout.LayoutParams) fill.getLayoutParams();
            LinearLayout.LayoutParams lpRest = (LinearLayout.LayoutParams) track.getChildAt(1).getLayoutParams();
            lpFill.weight = clamped;
            lpRest.weight = Math.max(0.1f, 100f - clamped);
            fill.setLayoutParams(lpFill);
            track.getChildAt(1).setLayoutParams(lpRest);
        }
        fill.setBackground(makeRounded(color, 0, 6, 0));
    }

    private void updateLivePerformanceViews(SystemPerformanceMonitor.Snapshot s) {
        if (s == null || tvPerfSysRamPct == null) return;
        Locale pt = new Locale("pt", "BR");
        int green = Color.parseColor("#2EE59D");
        int amber = Color.parseColor("#FFB74D");
        int red = Color.parseColor("#FF5252");
        int cyan = Color.parseColor("#00D4FF");

        // Header uptime
        String freqStr = (s.cpuCurMhz > 0 && s.cpuMaxMhz > 0)
                ? (" • Clock: " + s.cpuCurMhz + "/" + s.cpuMaxMhz + " MHz")
                : "";
        tvPerfUptime.setText("Central ligada há " + SystemPerformanceMonitor.formatUptime(s.uptimeSec)
                + " • " + s.cpuCores + " núcleos" + freqStr
                + " • Atualização a cada 1,5s");

        // 1. System RAM
        int sysRamColor = (s.sysLowMemory || s.sysUsedPct >= 85) ? red : (s.sysUsedPct >= 70 ? amber : green);
        tvPerfSysRamPct.setText(s.sysUsedPct + "% usada" + (s.sysLowMemory ? " (CRÍTICO!)" : ""));
        tvPerfSysRamPct.setTextColor(sysRamColor);
        setPerfBarProgress(barPerfSysRam, s.sysUsedPct, sysRamColor);
        tvPerfSysRamDetail.setText(String.format(pt, "Usada: %d MB / Total: %d MB • Livre: %d MB",
                s.sysUsedMb, s.sysTotalMb, s.sysFreeMb));

        // 2. Launcher RAM
        int appRamColor = s.appPctOfSystemRam >= 12f ? red : (s.appPctOfSystemRam >= 7f ? amber : cyan);
        tvPerfAppRamVal.setText(String.format(pt, "%.1f MB (%.1f%% da RAM)", s.appPssMb, s.appPctOfSystemRam));
        tvPerfAppRamVal.setTextColor(appRamColor);
        // Scale bar so 20% of system RAM fills bar visually, or raw pct if higher
        float appBarVisual = Math.min(100f, Math.max(3f, s.appPctOfSystemRam * 4f));
        setPerfBarProgress(barPerfAppRam, appBarVisual, appRamColor);
        tvPerfAppRamDetail.setText(String.format(pt, "Java: %.1f/%.0f MB • Nativa: %.1f MB • Carros: %d KB",
                s.javaUsedMb, s.javaMaxMb, s.nativeHeapMb, s.carCacheKb));

        // 3. CPU (System + Launcher)
        int sysCpuColor = s.sysCpuPct >= 85 ? red : (s.sysCpuPct >= 60 ? amber : green);
        int appCpuColor = s.appCpuPct >= 35f ? red : (s.appCpuPct >= 15f ? amber : cyan);
        tvPerfCpuVal.setText(String.format(pt, "Sistema: %d%%  •  Launcher: %.1f%%", s.sysCpuPct, s.appCpuPct));
        tvPerfCpuVal.setTextColor(palette.textPrimary);
        setPerfBarProgress(barPerfSysCpu, s.sysCpuPct, sysCpuColor);
        setPerfBarProgress(barPerfAppCpu, Math.max(2f, s.appCpuPct), appCpuColor);
        tvPerfCpuDetail.setText((s.sysCpuEstimatedFromFreq ? "CPU total via clock • " : "CPU total via kernel • ")
                + "Launcher: medição direta do processo (" + s.activeThreads + " threads)");

        // 4. Processor Temperature
        if (s.tempC > 0f) {
            int tColor = s.tempC >= 75f ? red : (s.tempC >= 58f ? amber : green);
            tvPerfTempVal.setText(String.format(pt, "%.1f °C", s.tempC));
            tvPerfTempVal.setTextColor(tColor);
            tvPerfTempBadge.setText(s.tempStatus);
            tvPerfTempBadge.setTextColor(tColor);
            tvPerfTempBadge.setBackground(makeRounded(
                    s.tempC >= 75f ? Color.parseColor("#331216")
                            : (s.tempC >= 58f ? Color.parseColor("#332612") : Color.parseColor("#112C24")),
                    tColor, 10, 1));
            tvPerfTempDetail.setText("Sensor: " + s.tempSource
                    + (s.tempC >= 75f ? " • Atenção: central aquecida!" : " • Temperatura segura"));
        } else {
            tvPerfTempVal.setText("N/D");
            tvPerfTempVal.setTextColor(palette.textSecondary);
            tvPerfTempBadge.setText("Sem sensor");
            tvPerfTempDetail.setText("Esta placa não expõe sensor térmico ao Android.");
        }
    }

    // =========================================================================
    // TAB 6: SISTEMA & RECURSOS (MANOBRISTA, RADARES, CÂMERA 360, VOZ & BACKUP)
    private void buildFloatingNavBarCard(LinearLayout body, int onAccentText) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRounded(palette.bg, Color.parseColor("#2EE59D"), 14, 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(12);
        card.setLayoutParams(clp);

        TextView title = new TextView(this);
        title.setText("🎛 BARRA LATERAL FLUTUANTE (VOLUME / HOME / MUDO / TELA OFF)");
        title.setTextColor(Color.parseColor("#2EE59D"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        title.setTypeface(null, Typeface.BOLD);
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Ideal para centrais sem botões físicos: mantém uma barra lateral recolhível por cima de qualquer aplicativo (Waze, YouTube, Netflix, Rádio e Launcher).");
        sub.setTextColor(palette.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setPadding(0, dp(3), 0, dp(8));
        card.addView(sub);

        boolean active = FloatingNavBarService.isEnabled(this);
        String curPos = FloatingNavBarService.getPosition(this);

        Button bToggle = makeBtn(active ? "✓ Barra Flutuante ATIVA (Todos os Apps)" : "Ativar Barra Flutuante",
                active ? Color.parseColor("#2EE59D") : palette.btnBg,
                active ? Color.parseColor("#040D1C") : palette.textPrimary);
        LinearLayout.LayoutParams tglLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        tglLp.bottomMargin = dp(8);
        bToggle.setLayoutParams(tglLp);
        bToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !FloatingNavBarService.isEnabled(ConfigActivity.this);
                if (next && !FloatingNavBarService.canDrawOverlays(ConfigActivity.this)) {
                    Toast.makeText(ConfigActivity.this, "Autorize 'Sobrepor a outros apps' para o REGISCAR e volte!", Toast.LENGTH_LONG).show();
                    FloatingNavBarService.openOverlayPermissionSettings(ConfigActivity.this);
                    FloatingNavBarService.setEnabled(ConfigActivity.this, true);
                } else {
                    FloatingNavBarService.setEnabled(ConfigActivity.this, next);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    Toast.makeText(ConfigActivity.this, next ? "Barra flutuante ativada em todos os apps!" : "Barra flutuante desativada.", Toast.LENGTH_SHORT).show();
                }
                selectTab(TAB_DRIVER_PROFILE);
            }
        });
        card.addView(bToggle);

        LinearLayout posRow = new LinearLayout(this);
        posRow.setOrientation(LinearLayout.HORIZONTAL);
        posRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        String[][] posOpts = new String[][]{
                {FloatingNavBarService.POS_TOP, "⬆ Topo"},
                {FloatingNavBarService.POS_BOTTOM, "⬇ Rodapé"},
                {FloatingNavBarService.POS_LEFT, "⬅ Esquerda"},
                {FloatingNavBarService.POS_RIGHT, "➡ Direita"}
        };
        for (int pi = 0; pi < posOpts.length; pi++) {
            final String pId = posOpts[pi][0];
            boolean sel = pId.equals(curPos);
            Button bp = makeBtn(posOpts[pi][1],
                    sel ? palette.accent : palette.btnBg,
                    sel ? (palette.isLight ? Color.WHITE : Color.parseColor("#040D1C")) : palette.textPrimary);
            bp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (pi > 0) plp.leftMargin = dp(6);
            bp.setLayoutParams(plp);
            bp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    FloatingNavBarService.setPosition(ConfigActivity.this, pId);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            posRow.addView(bp);
        }
        card.addView(posRow);
        body.addView(card);
    }

    private void buildLanguageCard(LinearLayout body, int onAccentText) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRounded(palette.bg, palette.accent, 14, 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(12);
        card.setLayoutParams(clp);

        TextView title = new TextView(this);
        title.setText("🌐 IDIOMA / LANGUAGE");
        title.setTextColor(palette.accent);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(null, Typeface.BOLD);
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Português (padrão), English, Español, 中文 e Русский");
        sub.setTextColor(palette.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setPadding(0, dp(2), 0, dp(10));
        card.addView(sub);

        String curLang = I18n.getLanguage(this);
        // Row 1: Português | English | Español
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        for (int i = 0; i < 3; i++) {
            final String code = I18n.LANGUAGES[i][0];
            final String label = I18n.LANGUAGES[i][1];
            boolean sel = code.equals(curLang);
            Button b = makeBtn(label, sel ? palette.accent : palette.btnBg,
                    sel ? onAccentText : palette.textPrimary);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    I18n.setLanguage(ConfigActivity.this, code);
                    if (voiceAssistant != null) voiceAssistant.refreshLanguage();
                    Toast.makeText(ConfigActivity.this, label, Toast.LENGTH_SHORT).show();
                    buildShell();
                    selectTab(TAB_SYSTEM);
                }
            });
            r1.addView(b);
        }
        card.addView(r1);

        // Row 2: 中文 | Русский
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        r2Lp.topMargin = dp(8);
        r2.setLayoutParams(r2Lp);
        for (int i = 3; i < 5; i++) {
            final String code = I18n.LANGUAGES[i][0];
            final String label = I18n.LANGUAGES[i][1];
            boolean sel = code.equals(curLang);
            Button b = makeBtn(label, sel ? palette.accent : palette.btnBg,
                    sel ? onAccentText : palette.textPrimary);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 3) lp.leftMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    I18n.setLanguage(ConfigActivity.this, code);
                    if (voiceAssistant != null) voiceAssistant.refreshLanguage();
                    Toast.makeText(ConfigActivity.this, label, Toast.LENGTH_SHORT).show();
                    buildShell();
                    selectTab(TAB_SYSTEM);
                }
            });
            r2.addView(b);
        }
        card.addView(r2);
        body.addView(card);
    }

    // =========================================================================
    private void buildSystemTab(LinearLayout body) {
        body.addView(makePageHeader("Sistema & Recursos da Central",
                "Tema padrão, orientação de tela, Modo Manobrista, bloqueio do rádio original, radares, voz TTS, câmera 360° e backup (.zip)."));

        final int onAccentText = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");

        // LANGUAGE / IDIOMA SELECTOR (PT DEFAULT, EN, ES, ZH, RU)
        buildLanguageCard(body, onAccentText);

        // DEFAULT LAUNCHER / SYSTEM THEME SELECTOR (RIGHT AT THE START OF SYSTEM SETTINGS!)
        buildDefaultLauncherCard(body, false);

        // BENCH / ANDROID-ONLY AUDIO FIX CARD (FOR UNITS WITH DEFECTIVE FM CHIP / NO ANTENNA)
        buildAndroidOnlyAudioCard(body);

        // DRIVE-SAFE UI 4.0 ERGONOMICS CARD (BIG TOUCH TARGETS + TAP FEEDBACK)
        buildDriveSafeCard(body);

        // LIVE SYSTEM & LAUNCHER PERFORMANCE MONITOR (RAM, CPU, PROCESSOR TEMPERATURE + OPTIMIZER)
        buildLivePerformanceCard(body);

        // Quick link card pointing to the unified Driver Profile tab
        LinearLayout profJump = new LinearLayout(this);
        profJump.setOrientation(LinearLayout.HORIZONTAL);
        profJump.setGravity(Gravity.CENTER_VERTICAL);
        profJump.setPadding(dp(12), dp(10), dp(12), dp(10));
        profJump.setBackground(makeRounded(palette.bg, Color.parseColor("#2EE59D"), 12, 1));
        LinearLayout.LayoutParams pjlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pjlp.topMargin = dp(10);
        profJump.setLayoutParams(pjlp);

        TextView tvPj = new TextView(this);
        tvPj.setText("👤 Temas, cores, fontes, tamanhos dos ícones e foto do motorista agora ficam reunidos em \"Perfil do Motorista\".");
        tvPj.setTextColor(palette.textPrimary);
        tvPj.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvPj.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        profJump.addView(tvPj);

        Button bOpenProf = makeBtn("Abrir Perfil", Color.parseColor("#2EE59D"), Color.parseColor("#0A0E14"));
        bOpenProf.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bOpenProf.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams oplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        oplp.leftMargin = dp(8);
        bOpenProf.setLayoutParams(oplp);
        bOpenProf.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectTab(TAB_DRIVER_PROFILE); }
        });
        profJump.addView(bOpenProf);
        body.addView(profJump);

        // SCREEN ORIENTATION SELECTOR (AUTO / HORIZONTAL / VERTICAL TESLA — SYNCED TO ALL 5 APPS!)
        TextView tOri = new TextView(this);
        tOri.setText("ORIENTAÇÃO DA CENTRAL (HORIZONTAL OU VERTICAL ESTILO TESLA — TODOS OS 5 APPS)");
        tOri.setTextColor(palette.accent);
        tOri.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tOri.setTypeface(null, Typeface.BOLD);
        tOri.setPadding(0, dp(12), 0, dp(6));
        body.addView(tOri);

        TextView tOriInfo = new TextView(this);
        tOriInfo.setText("Tela detectada agora: " + ScreenOrientationHelper.describeCurrentScreen(this)
                + " • A escolha vale automaticamente para Launcher, Rádio, Player, 360 e Fone.");
        tOriInfo.setTextColor(palette.textSecondary);
        tOriInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tOriInfo.setPadding(0, 0, 0, dp(8));
        body.addView(tOriInfo);

        LinearLayout oriRow = new LinearLayout(this);
        oriRow.setOrientation(LinearLayout.HORIZONTAL);
        oriRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        String curOriMode = ScreenOrientationHelper.getMode(this);
        String[][] oriOpts = new String[][]{
                {ScreenOrientationHelper.MODE_AUTO, "Automático\n(Detecta Tela)"},
                {ScreenOrientationHelper.MODE_LANDSCAPE, "Horizontal\n(Paisagem)"},
                {ScreenOrientationHelper.MODE_PORTRAIT, "Vertical\n(Estilo Tesla)"}
        };
        for (int oi = 0; oi < oriOpts.length; oi++) {
            final String modeId = oriOpts[oi][0];
            boolean sel = curOriMode.equals(modeId);
            Button bOri = makeBtn(oriOpts[oi][1], sel ? palette.accent : palette.btnBg, sel ? onAccentText : palette.textPrimary);
            bOri.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (oi > 0) olp.leftMargin = dp(8);
            bOri.setLayoutParams(olp);
            bOri.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ScreenOrientationHelper.setMode(ConfigActivity.this, modeId);
                    ScreenOrientationHelper.applyToActivity(ConfigActivity.this);
                    Toast.makeText(ConfigActivity.this, "Orientação aplicada para todos os 5 apps!", Toast.LENGTH_SHORT).show();
                    buildShell();
                    selectTab(TAB_SYSTEM);
                }
            });
            oriRow.addView(bOri);
        }
        body.addView(oriRow);

        // TOP BAR SYSTEM SHORTCUTS VISIBILITY SELECTOR (RESPONSIVE + LINKED TO DRIVER PROFILE!)
        TextView tTopSc = new TextView(this);
        tTopSc.setText("ATALHOS DO TOPO DA TELA PRINCIPAL (DEFINA O QUE EXIBIR — CONFIG. E RELÓGIO SEMPRE FIXOS)");
        tTopSc.setTextColor(palette.accent);
        tTopSc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tTopSc.setTypeface(null, Typeface.BOLD);
        tTopSc.setPadding(0, dp(14), 0, dp(6));
        body.addView(tTopSc);

        LinearLayout topScCard = new LinearLayout(this);
        topScCard.setOrientation(LinearLayout.VERTICAL);
        topScCard.setPadding(dp(12), dp(10), dp(12), dp(12));
        topScCard.setBackground(makeRounded(palette.bg, palette.accent, 12, 1));

        TextView tvTopScDesc = new TextView(this);
        tvTopScDesc.setText("Ative ou desative cada atalho da barra superior (ex: desative Manobrista, Limpar RAM ou Desligar para deixar o topo mais limpo). A barra se adapta automaticamente mesmo com fontes ampliadas em 150%, e a escolha fica salva no Perfil do Motorista ativo!");
        tvTopScDesc.setTextColor(palette.textSecondary);
        tvTopScDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvTopScDesc.setPadding(0, 0, 0, dp(8));
        topScCard.addView(tvTopScDesc);

        // Preset buttons: Todos | Essenciais | Minimalista
        LinearLayout topPresetRow = new LinearLayout(this);
        topPresetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tprLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        tprLp.bottomMargin = dp(8);
        topPresetRow.setLayoutParams(tprLp);

        Button bTopAll = makeBtn("✓ Mostrar Todos (" + TopBarConfig.ALL_ITEMS.length + ")", palette.btnBg, Color.parseColor("#2EE59D"));
        bTopAll.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bTopAll.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bTopAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                topBarConfig.applyPresetAll();
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Todos os atalhos do topo ativados!", Toast.LENGTH_SHORT).show();
                selectTab(TAB_SYSTEM);
            }
        });

        Button bTopEss = makeBtn("★ Essenciais (Limpo)", palette.btnBg, palette.accent);
        bTopEss.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams telp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        telp.leftMargin = dp(6);
        bTopEss.setLayoutParams(telp);
        bTopEss.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                topBarConfig.applyPresetEssentials();
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Atalhos essenciais aplicados no topo!", Toast.LENGTH_SHORT).show();
                selectTab(TAB_SYSTEM);
            }
        });

        Button bTopMin = makeBtn("◯ Minimalista", palette.btnBg, palette.textSecondary);
        bTopMin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams tmlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        tmlp.leftMargin = dp(6);
        bTopMin.setLayoutParams(tmlp);
        bTopMin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                topBarConfig.applyPresetMinimal();
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Barra superior minimalista aplicada!", Toast.LENGTH_SHORT).show();
                selectTab(TAB_SYSTEM);
            }
        });
        topPresetRow.addView(bTopAll);
        topPresetRow.addView(bTopEss);
        topPresetRow.addView(bTopMin);
        topScCard.addView(topPresetRow);

        // 2-column grid of toggle chips for every top-bar shortcut
        int cols = ScreenOrientationHelper.isPortrait(this) ? 2 : 3;
        for (int i = 0; i < TopBarConfig.ALL_ITEMS.length; i += cols) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
            if (i > 0) rlp.topMargin = dp(6);
            r.setLayoutParams(rlp);
            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                if (idx >= TopBarConfig.ALL_ITEMS.length) {
                    View sp = new View(this);
                    LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    if (c > 0) splp.leftMargin = dp(6);
                    sp.setLayoutParams(splp);
                    r.addView(sp);
                    continue;
                }
                final TopBarConfig.ShortcutItem item = TopBarConfig.ALL_ITEMS[idx];
                final boolean on = topBarConfig.isVisible(item.key);
                Button b = makeBtn((on ? "✓ " : "✕ ") + item.label,
                        on ? Color.parseColor("#0F2D24") : palette.btnBg,
                        on ? Color.parseColor("#2EE59D") : palette.textSecondary);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c > 0) blp.leftMargin = dp(6);
                b.setLayoutParams(blp);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        topBarConfig.setVisible(item.key, !on);
                        driverProfileManager.saveCurrentStateToActiveProfile();
                        selectTab(TAB_SYSTEM);
                    }
                });
                r.addView(b);
            }
            topScCard.addView(r);
        }
        body.addView(topScCard);

        // VALET MODE (MODO MANOBRISTA) SECTION
        TextView tVal = new TextView(this);
        tVal.setText("MODO MANOBRISTA (BLOQUEIO POR SENHA PIN)");
        tVal.setTextColor(Color.parseColor("#FF9F1C"));
        tVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tVal.setTypeface(null, Typeface.BOLD);
        tVal.setPadding(0, dp(14), 0, dp(8));
        body.addView(tVal);

        LinearLayout valCard = new LinearLayout(this);
        valCard.setOrientation(LinearLayout.VERTICAL);
        valCard.setPadding(dp(12), dp(10), dp(12), dp(12));
        valCard.setBackground(makeRounded(palette.bg, Color.parseColor("#FF9F1C"), 12, 1));

        boolean hasValetPin = valetManager != null && valetManager.hasPin();
        TextView tvValStatus = new TextView(this);
        tvValStatus.setText(hasValetPin
                ? "Senha de Manobrista configurada! Quando ativado, bloqueia apps, rádio, música, volume e configurações — liberando no máximo a Câmera de Ré / 360."
                : "Nenhuma senha definida ainda. Cadastre um PIN numérico (4 a 8 dígitos) para ativar o Modo Manobrista sempre que entregar o carro.");
        tvValStatus.setTextColor(palette.textPrimary);
        tvValStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        valCard.addView(tvValStatus);

        String lastValRep = valetManager != null ? valetManager.getLastReportSummary() : "";
        if (!TextUtils.isEmpty(lastValRep)) {
            TextView tvValLast = new TextView(this);
            tvValLast.setText("Última sessão: " + lastValRep);
            tvValLast.setTextColor(palette.accent);
            tvValLast.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvValLast.setPadding(0, dp(4), 0, 0);
            valCard.addView(tvValLast);
        }

        final CheckBox cbValMute = new CheckBox(this);
        cbValMute.setText("Silenciar rádio e mídia automaticamente ao ativar o Modo Manobrista");
        cbValMute.setTextColor(palette.textPrimary);
        cbValMute.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbValMute.setChecked(valetManager == null || valetManager.isMuteAudioEnabled());
        cbValMute.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (valetManager != null) valetManager.setMuteAudioEnabled(cbValMute.isChecked());
            }
        });
        valCard.addView(cbValMute);

        final CheckBox cbValRev = new CheckBox(this);
        cbValRev.setText("Permitir Câmera de Ré / 360 durante o Modo Manobrista (recomendado)");
        cbValRev.setTextColor(palette.textPrimary);
        cbValRev.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbValRev.setChecked(valetManager == null || valetManager.isAllowReverseCamEnabled());
        cbValRev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (valetManager != null) valetManager.setAllowReverseCamEnabled(cbValRev.isChecked());
            }
        });
        valCard.addView(cbValRev);

        LinearLayout valBtns = new LinearLayout(this);
        valBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        vblp.topMargin = dp(8);
        valBtns.setLayoutParams(vblp);

        Button bSetValPin = makeBtn(hasValetPin ? "Alterar Senha PIN" : "Definir Senha de Manobrista",
                palette.btnBg, palette.accent);
        bSetValPin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bSetValPin.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bSetValPin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showValetPinSetupDialog(false); }
        });
        valBtns.addView(bSetValPin);

        Button bActivateValet = makeBtn("Ativar Modo Manobrista Agora",
                Color.parseColor("#FF9F1C"), Color.parseColor("#0A0E14"));
        bActivateValet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams avl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.2f);
        avl.leftMargin = dp(8);
        bActivateValet.setLayoutParams(avl);
        bActivateValet.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (valetManager == null || !valetManager.hasPin()) {
                    showValetPinSetupDialog(true);
                } else {
                    confirmAndActivateValetFromConfig();
                }
            }
        });
        valBtns.addView(bActivateValet);

        if (hasValetPin) {
            Button bRemovePin = makeBtn("Remover Senha", Color.parseColor("#2A1519"), Color.parseColor("#FF6B6B"));
            bRemovePin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams rpl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.8f);
            rpl.leftMargin = dp(8);
            bRemovePin.setLayoutParams(rpl);
            bRemovePin.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showRemoveValetPinDialog(); }
            });
            valBtns.addView(bRemovePin);
        }
        valCard.addView(valBtns);
        body.addView(valCard);

        // BOOT / ACC-ON GUARD (PREVENT OEM RADIO FROM OPENING ON CAR STARTUP)
        TextView tBoot = new TextView(this);
        tBoot.setText("INICIALIZAÇÃO DO CARRO (BLOQUEAR RÁDIO ORIGINAL AO LIGAR)");
        tBoot.setTextColor(palette.accent2);
        tBoot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tBoot.setTypeface(null, Typeface.BOLD);
        tBoot.setPadding(0, dp(14), 0, dp(8));
        body.addView(tBoot);

        LinearLayout bootCard = new LinearLayout(this);
        bootCard.setOrientation(LinearLayout.VERTICAL);
        bootCard.setPadding(dp(12), dp(10), dp(12), dp(12));
        bootCard.setBackground(makeRounded(palette.bg, palette.accent2, 12, 1));

        final AutomationManager bootAutoMgr = new AutomationManager(this);
        final CheckBox cbBootKeep = new CheckBox(this);
        cbBootKeep.setText("Sempre abrir na REGISCAR Launcher ao ligar o carro (impede o Rádio Original de assumir a tela, mantendo o som FM tocando)");
        cbBootKeep.setTextColor(palette.textPrimary);
        cbBootKeep.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbBootKeep.setTypeface(null, Typeface.BOLD);
        cbBootKeep.setChecked(bootAutoMgr.isBootKeepLauncherEnabled());
        cbBootKeep.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                bootAutoMgr.setBootKeepLauncherEnabled(cbBootKeep.isChecked());
                Toast.makeText(ConfigActivity.this,
                        cbBootKeep.isChecked()
                                ? "Proteção anti-rádio original ATIVADA ao ligar o carro!"
                                : "Proteção de inicialização desativada.",
                        Toast.LENGTH_SHORT).show();
            }
        });
        bootCard.addView(cbBootKeep);

        LinearLayout bootDurRow = new LinearLayout(this);
        bootDurRow.setOrientation(LinearLayout.HORIZONTAL);
        bootDurRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bdlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        bdlp.topMargin = dp(6);
        bootDurRow.setLayoutParams(bdlp);

        TextView tvBootDur = new TextView(this);
        tvBootDur.setText("Tempo de proteção ao ligar:");
        tvBootDur.setTextColor(palette.textSecondary);
        tvBootDur.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvBootDur.setPadding(0, 0, dp(10), 0);
        bootDurRow.addView(tvBootDur);

        int curBootSec = bootAutoMgr.getBootGuardDurationSec();
        int[] bootOpts = new int[]{8, 14, 22};
        for (final int secOpt : bootOpts) {
            boolean sel = (curBootSec == secOpt);
            Button bSec = makeBtn(secOpt + "s", sel ? palette.accent : palette.btnBg, sel ? onAccentText : palette.textPrimary);
            bSec.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.MATCH_PARENT);
            spLp.rightMargin = dp(8);
            bSec.setLayoutParams(spLp);
            bSec.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    bootAutoMgr.setBootGuardDurationSec(secOpt);
                    selectTab(TAB_SYSTEM);
                }
            });
            bootDurRow.addView(bSec);
        }
        bootCard.addView(bootDurRow);

        boolean canOverlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        TextView tvBootHint = new TextView(this);
        tvBootHint.setText(canOverlay
                ? "✓ Permissão 'Sobrepor outros apps' (Android 10) CONCEDIDA — retorno instantâneo garantido."
                : "⚠ No Android 10, toque em 'Ativar Sobreposição' abaixo para garantir que a Launcher volte à frente do Rádio Original ao ligar a chave.");
        tvBootHint.setTextColor(canOverlay ? Color.parseColor("#2EE59D") : Color.parseColor("#FF9F1C"));
        tvBootHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvBootHint.setPadding(0, dp(6), 0, dp(8));
        bootCard.addView(tvBootHint);

        LinearLayout bootBtns = new LinearLayout(this);
        bootBtns.setOrientation(LinearLayout.HORIZONTAL);
        bootBtns.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        Button bOverlay = makeBtn(canOverlay ? "✓ Sobreposição Ativa" : "Ativar Sobreposição (Android 10)",
                canOverlay ? palette.btnBg : palette.accent, canOverlay ? Color.parseColor("#2EE59D") : onAccentText);
        bOverlay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bOverlay.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.1f));
        bOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (Build.VERSION.SDK_INT >= 23) {
                        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName()));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    }
                } catch (Exception e) {
                    Toast.makeText(ConfigActivity.this, "Abra Ajustes → Apps → RegisCar Launcher → Sobrepor outros apps.", Toast.LENGTH_LONG).show();
                }
            }
        });
        bootBtns.addView(bOverlay);

        Button bOemRadioInfo = makeBtn("Info App Rádio Original", palette.btnBg, palette.textPrimary);
        bOemRadioInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams orLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        orLp.leftMargin = dp(8);
        bOemRadioInfo.setLayoutParams(orLp);
        bOemRadioInfo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String[] oemPkgs = new String[]{"com.nwd.radio", "com.nwd.fm", "com.tw.radio", "com.syu.radio"};
                String found = null;
                for (String p : oemPkgs) {
                    if (appRegistry != null && appRegistry.isInstalled(p)) { found = p; break; }
                }
                if (found != null) {
                    try {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + found));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } catch (Exception ignored) {}
                } else {
                    Toast.makeText(ConfigActivity.this, "App de rádio original (com.nwd.radio) não detectado neste aparelho.", Toast.LENGTH_LONG).show();
                }
            }
        });
        bootBtns.addView(bOemRadioInfo);
        bootCard.addView(bootBtns);
        body.addView(bootCard);

        // SPEED CAMERA (RADAR) & ROAD SPEED LIMIT ALERTS SECTION
        TextView tRad = new TextView(this);
        tRad.setText("ALERTAS DE RADARES & LIMITE DE VELOCIDADE DA VIA");
        tRad.setTextColor(Color.parseColor("#FF5252"));
        tRad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tRad.setTypeface(null, Typeface.BOLD);
        tRad.setPadding(0, dp(14), 0, dp(8));
        body.addView(tRad);

        LinearLayout radCard = new LinearLayout(this);
        radCard.setOrientation(LinearLayout.VERTICAL);
        radCard.setPadding(dp(12), dp(10), dp(12), dp(12));
        radCard.setBackground(makeRounded(palette.bg, Color.parseColor("#FF5252"), 12, 1));

        final CheckBox cbRadMain = new CheckBox(this);
        cbRadMain.setText("Apresentar alertas de radares na Tela Principal (placa R-19 sobreposta no topo)");
        cbRadMain.setTextColor(palette.textPrimary);
        cbRadMain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbRadMain.setTypeface(null, Typeface.BOLD);
        cbRadMain.setChecked(radarManager.isRadarAlertsEnabled());
        cbRadMain.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                radarManager.setRadarAlertsEnabled(cbRadMain.isChecked());
                Toast.makeText(ConfigActivity.this,
                        cbRadMain.isChecked() ? "Alertas de radares ATIVADOS na Home!" : "Alertas de radares desativados.",
                        Toast.LENGTH_SHORT).show();
            }
        });
        radCard.addView(cbRadMain);

        final CheckBox cbRadRoad = new CheckBox(this);
        cbRadRoad.setText("Alertar limite de velocidade da via atual (mesmo sem radar próximo)");
        cbRadRoad.setTextColor(palette.textPrimary);
        cbRadRoad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbRadRoad.setChecked(radarManager.isRoadLimitAlertsEnabled());
        cbRadRoad.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                radarManager.setRoadLimitAlertsEnabled(cbRadRoad.isChecked());
            }
        });
        radCard.addView(cbRadRoad);

        final CheckBox cbRadAudio = new CheckBox(this);
        cbRadAudio.setText("Aviso falado por voz (TTS em português) ao aproximar de radar/lombada ou exceder velocidade");
        cbRadAudio.setTextColor(palette.textPrimary);
        cbRadAudio.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbRadAudio.setChecked(radarManager.isVoiceAlertsEnabled());
        cbRadAudio.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                radarManager.setVoiceAlertsEnabled(cbRadAudio.isChecked());
            }
        });
        radCard.addView(cbRadAudio);

        final CheckBox cbRadCommunity = new CheckBox(this);
        cbRadCommunity.setText("Rede Colaborativa REGISCAR (estilo Waze: compartilhar e receber radares/lombadas de outros motoristas)");
        cbRadCommunity.setTextColor(palette.textPrimary);
        cbRadCommunity.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbRadCommunity.setChecked(radarManager.isCommunityShareEnabled());
        cbRadCommunity.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                radarManager.setCommunityShareEnabled(cbRadCommunity.isChecked());
                if (cbRadCommunity.isChecked()) radarManager.fetchCommunityRadarsAsync();
            }
        });
        radCard.addView(cbRadCommunity);

        final CheckBox cbRadBumps = new CheckBox(this);
        cbRadBumps.setText("Detectar e alertar quebra-molas / lombadas físicas (placa amarela A-18 • raio 250m)");
        cbRadBumps.setTextColor(palette.textPrimary);
        cbRadBumps.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbRadBumps.setChecked(radarManager.isPhysicalBumpsEnabled());
        cbRadBumps.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                radarManager.setPhysicalBumpsEnabled(cbRadBumps.isChecked());
                Toast.makeText(ConfigActivity.this,
                        cbRadBumps.isChecked() ? "Quebra-molas / lombadas físicas ATIVADOS! Toque em 'Buscar Radares (25 km)' para atualizar."
                                : "Quebra-molas físicos desativados (Lombadas Eletrônicas continuam ativas).",
                        Toast.LENGTH_LONG).show();
            }
        });
        radCard.addView(cbRadBumps);

        // ---- INDEPENDENT AUDIBLE BEEP & VOLUME CONTROLS (v4.8.0) ----
        LinearLayout beepBox = new LinearLayout(this);
        beepBox.setOrientation(LinearLayout.VERTICAL);
        beepBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        beepBox.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 10, 1));
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbLp.topMargin = dp(8);
        bbLp.bottomMargin = dp(4);
        beepBox.setLayoutParams(bbLp);

        TextView tvBeepHdr = new TextView(this);
        tvBeepHdr.setText("🔊 BIPES SONOROS INDIVIDUAIS & VOLUME POR ALERTA (0% A 100%)");
        tvBeepHdr.setTextColor(palette.accent);
        tvBeepHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvBeepHdr.setTypeface(null, Typeface.BOLD);
        tvBeepHdr.setPadding(0, 0, 0, dp(6));
        beepBox.addView(tvBeepHdr);

        addBeepVolumeControlRow(beepBox,
                "🚨 Bipe sonoro quando houver Radar Próximo",
                radarManager.isRadarBeepEnabled(),
                radarManager.getRadarBeepVolume(),
                RadarManager.CAT_RADAR);
        addBeepVolumeControlRow(beepBox,
                "⚡ Bipe sonoro quando Limite de Velocidade da Via for ultrapassado",
                radarManager.isSpeedLimitBeepEnabled(),
                radarManager.getSpeedLimitBeepVolume(),
                RadarManager.CAT_SPEED_LIMIT);
        addBeepVolumeControlRow(beepBox,
                "〰 Bipe sonoro para Quebra-molas / Lombadas",
                radarManager.isBumpBeepEnabled(),
                radarManager.getBumpBeepVolume(),
                RadarManager.CAT_BUMP);

        radCard.addView(beepBox);

        // Distance & Tolerance selectors (2 clean Drive-Safe rows: 50m default + 100/200/300/600/1000m)
        LinearLayout radDistRow = new LinearLayout(this);
        radDistRow.setOrientation(LinearLayout.HORIZONTAL);
        radDistRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rdrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        rdrLp.topMargin = dp(8);
        radDistRow.setLayoutParams(rdrLp);

        TextView lblDist = new TextView(this);
        lblDist.setText("Antecipação:");
        lblDist.setTextColor(palette.textSecondary);
        lblDist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lblDist.setPadding(0, 0, dp(8), 0);
        radDistRow.addView(lblDist);

        int[] distOpts = new int[]{50, 100, 200, 300, 600, 1000};
        int curDist = radarManager.getAlertDistanceMeters();
        for (int i = 0; i < distOpts.length; i++) {
            final int dm = distOpts[i];
            boolean sel = (dm == curDist);
            Button b = makeBtn(dm + "m", sel ? palette.accent : palette.btnBg, sel ? onAccentText : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(5);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    radarManager.setAlertDistanceMeters(dm);
                    selectTab(TAB_SYSTEM);
                }
            });
            radDistRow.addView(b);
        }
        radCard.addView(radDistRow);

        LinearLayout radTolRow = new LinearLayout(this);
        radTolRow.setOrientation(LinearLayout.HORIZONTAL);
        radTolRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rtrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        rtrLp.topMargin = dp(6);
        radTolRow.setLayoutParams(rtrLp);

        TextView lblTol = new TextView(this);
        lblTol.setText("Tolerância de velocidade:");
        lblTol.setTextColor(palette.textSecondary);
        lblTol.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lblTol.setPadding(0, 0, dp(8), 0);
        radTolRow.addView(lblTol);

        int[] tolOpts = new int[]{0, 3, 5};
        int curTol = radarManager.getSpeedToleranceKmh();
        for (int i = 0; i < tolOpts.length; i++) {
            final int tk = tolOpts[i];
            boolean sel = (tk == curTol);
            Button b = makeBtn("+" + tk + " km/h", sel ? palette.accent2 : palette.btnBg, sel ? Color.parseColor("#0A0E14") : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    radarManager.setSpeedToleranceKmh(tk);
                    selectTab(TAB_SYSTEM);
                }
            });
            radTolRow.addView(b);
        }
        radCard.addView(radTolRow);

        String gpsDiag = "Sem sinal GPS ainda";
        try {
            android.location.LocationManager lm = (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                android.location.Location loc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
                if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER);
                if (loc != null) {
                    gpsDiag = String.format(Locale.US, "GPS OK (%.4f, %.4f)", loc.getLatitude(), loc.getLongitude());
                }
            }
        } catch (Exception ignored) {}

        final TextView tvRadMeta = new TextView(this);
        tvRadMeta.setText("Base ativa: " + radarManager.getTotalKnownRadarsCount()
                + " pontos  •  " + gpsDiag
                + "\n• OpenStreetMap (25 km — radares, lombadas eletrônicas, relações e semáforos): " + radarManager.getOsmRadarsCount()
                + "\n• Rede Colaborativa REGISCAR (estilo Waze): " + radarManager.getCommunityRadarsCount()
                + "\n• MapaRadar / iGO Offline (.txt em /RegisCar ou /Download): " + radarManager.getCustomRadarsCount()
                + " (" + radarManager.getLoadedCustomFilesSummary() + ")"
                + "\n• Seus Radares Marcados: " + radarManager.getUserRadarsCount()
                + "\nStatus: " + radarManager.getLastSyncStatusMessage());
        tvRadMeta.setTextColor(palette.textSecondary);
        tvRadMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvRadMeta.setPadding(0, dp(8), 0, dp(8));
        radCard.addView(tvRadMeta);

        LinearLayout radActRow = new LinearLayout(this);
        radActRow.setOrientation(LinearLayout.HORIZONTAL);
        radActRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        Button bSyncRad = makeBtn("↻ Buscar Radares (25 km)", palette.btnBg, palette.accent);
        bSyncRad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bSyncRad.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bSyncRad.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                radarManager.reloadOfflineFiles();
                double lat = -16.6869, lon = -49.2648; // Goiânia default if GPS unavailable
                boolean hasRealGps = false;
                try {
                    android.location.LocationManager lm = (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
                    if (lm != null) {
                        android.location.Location loc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                        if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
                        if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER);
                        if (loc != null) { lat = loc.getLatitude(); lon = loc.getLongitude(); hasRealGps = true; }
                    }
                } catch (Exception ignored) {}
                tvRadMeta.setText("Buscando radares, lombadas eletrônicas e semáforos num raio de 25 km ("
                        + (hasRealGps ? String.format(Locale.US, "%.4f, %.4f", lat, lon) : "sem GPS — usando Goiânia/BR teste") + ")...");
                radarManager.fetchNearbyRadarsAsync(lat, lon, true, new RadarManager.SyncCallback() {
                    @Override public void onSyncFinished(final boolean ok, final int total, final String msg) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                tvRadMeta.setText(msg + "\nArquivos MapaRadar: " + radarManager.getLoadedCustomFilesSummary());
                                Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                });
            }
        });
        radActRow.addView(bSyncRad);

        Button bAddRad = makeBtn("+ Marcar Radar / Lombada", palette.btnBg, Color.parseColor("#2EE59D"));
        bAddRad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        arLp.leftMargin = dp(6);
        bAddRad.setLayoutParams(arLp);
        bAddRad.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String[] types = new String[]{
                        "Radar Fixo",
                        "Lombada Eletrônica",
                        "Semáforo c/ Radar",
                        "Radar Móvel",
                        "Polícia Rodoviária",
                        "Lombada Física"
                };
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("1/2 — Tipo de Alerta na Posição GPS Atual")
                        .setItems(types, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d1, final int typeIdx) {
                                final String chosenType = types[typeIdx];
                                final int[] lims = new int[]{30, 40, 50, 60, 70, 80, 90, 100, 110, 120};
                                String[] lbls = new String[]{"30 km/h", "40 km/h", "50 km/h", "60 km/h", "70 km/h", "80 km/h", "90 km/h", "100 km/h", "110 km/h", "120 km/h"};
                                new AlertDialog.Builder(ConfigActivity.this)
                                        .setTitle("2/2 — Limite de Velocidade (" + chosenType + ")")
                                        .setItems(lbls, new DialogInterface.OnClickListener() {
                                            @Override public void onClick(DialogInterface d2, int which) {
                                                double lat = 0, lon = 0;
                                                try {
                                                    android.location.LocationManager lm = (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
                                                    if (lm != null) {
                                                        android.location.Location loc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                                                        if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
                                                        if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER);
                                                        if (loc != null) { lat = loc.getLatitude(); lon = loc.getLongitude(); }
                                                    }
                                                } catch (Exception ignored) {}
                                                boolean share = radarManager.isCommunityShareEnabled();
                                                if (radarManager.addUserRadar(lat, lon, lims[which], chosenType, share)) {
                                                    Toast.makeText(ConfigActivity.this,
                                                            chosenType + " de " + lims[which] + " km/h salvo"
                                                                    + (share ? " e compartilhado na Rede REGISCAR!" : " localmente!"),
                                                            Toast.LENGTH_LONG).show();
                                                    selectTab(TAB_SYSTEM);
                                                } else {
                                                    Toast.makeText(ConfigActivity.this, "Aguardando sinal GPS para marcar a coordenada exata!", Toast.LENGTH_LONG).show();
                                                }
                                            }
                                        })
                                        .setNegativeButton("Cancelar", null)
                                        .show();
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        radActRow.addView(bAddRad);

        Button bTestRad = makeBtn("🚨 Testar na Home", Color.parseColor("#D32F2F"), Color.WHITE);
        bTestRad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.85f);
        trLp.leftMargin = dp(6);
        bTestRad.setLayoutParams(trLp);
        bTestRad.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String[] levels = new String[]{
                        "1. Radar Próximo (60 km/h a 350m • GPS 48 km/h + Bipe Radar)",
                        "2. Atenção Próximo do Limite (Radar 60 a 210m • GPS 57 km/h)",
                        "3. CRÍTICO Acima do Limite no Radar (60 a 120m • GPS 76 km/h!)",
                        "4. Limite da Via Ultrapassado (Via 40 km/h • GPS 54 km/h + Bipe Via)",
                        "5. Quebra-molas / Lombada Física (Placa Amarela A-18 a 140m + Bipe)"
                };
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Testar Alerta e Bipe na Tela Principal")
                        .setItems(levels, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                RadarManager.AlertState st;
                                if (which == 0) {
                                    st = new RadarManager.AlertState(RadarManager.LEVEL_INFO, true, 60, 48, 350,
                                            "RADAR FIXO À FRENTE", "Limite 60 km/h  •  a 350 m  •  GPS: 48 km/h",
                                            "Av. Principal", 60, "demo:1", RadarManager.CAT_RADAR, false);
                                } else if (which == 1) {
                                    st = new RadarManager.AlertState(RadarManager.LEVEL_WARN_NEAR, true, 60, 57, 210,
                                            "ATENÇÃO • RADAR FIXO", "Limite 60 km/h a 210 m  •  GPS: 57 km/h",
                                            "Av. Principal", 60, "demo:2", RadarManager.CAT_RADAR, false);
                                } else if (which == 2) {
                                    st = new RadarManager.AlertState(RadarManager.LEVEL_CRITICAL_OVER, true, 60, 76, 120,
                                            "ACIMA DO LIMITE (+16 km/h)! REDUZA AGORA", "Radar Fixo a 120 m  •  GPS: 76 km/h",
                                            "Av. Principal", 60, "demo:3", RadarManager.CAT_RADAR, false);
                                } else if (which == 3) {
                                    st = new RadarManager.AlertState(RadarManager.LEVEL_CRITICAL_OVER, false, 40, 54, -1,
                                            "ACIMA DO LIMITE DA VIA (+14 km/h)!", "Av. Principal  •  Limite 40 km/h  •  GPS: 54 km/h",
                                            "Av. Principal", 40, "demo:4", RadarManager.CAT_SPEED_LIMIT, false);
                                } else {
                                    st = new RadarManager.AlertState(RadarManager.LEVEL_WARN_NEAR, true, 30, 38, 140,
                                            "QUEBRA-MOLAS / LOMBADA À FRENTE", "Atenção a 140 m  •  GPS: 38 km/h",
                                            "Av. Principal", 40, "demo:5", RadarManager.CAT_BUMP, true);
                                }
                                radarManager.setRadarAlertsEnabled(true);
                                radarManager.setDemoAlert(st, 15000L);
                                finish(); // Jump straight back to Home so user sees & hears the live overlay!
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        radActRow.addView(bTestRad);
        radCard.addView(radActRow);
        body.addView(radCard);

        // BACKUP & RESTORE (.ZIP)
        TextView tBk = new TextView(this);
        tBk.setText("BACKUP & RESTAURAÇÃO COMPLETA (.ZIP) — DADOS, GARAGEM, CAPAS, RÁDIO E DOCK");
        tBk.setTextColor(palette.accent);
        tBk.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tBk.setTypeface(null, Typeface.BOLD);
        tBk.setPadding(0, dp(14), 0, dp(8));
        body.addView(tBk);

        LinearLayout bkRow = new LinearLayout(this);
        bkRow.setOrientation(LinearLayout.HORIZONTAL);
        bkRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        Button bExportZip = makeBtn("Criar Backup Completo (.zip)", palette.accent, onAccentText);
        bExportZip.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bExportZip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runCreateBackupZip(); }
        });
        bkRow.addView(bExportZip);

        Button bRestoreZip = makeBtn("Restaurar Backup (.zip)", palette.btnBg, palette.accent2);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rlp.leftMargin = dp(8);
        bRestoreZip.setLayoutParams(rlp);
        bRestoreZip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openRestoreBackupDialog(); }
        });
        bkRow.addView(bRestoreZip);
        body.addView(bkRow);

        // VOICE ASSISTANT (TTS PT-BR)
        TextView tVoice = new TextView(this);
        tVoice.setText("ASSISTENTE DE VOZ / AVISOS FALADOS (TTS PORTUGUÊS)");
        tVoice.setTextColor(palette.accent);
        tVoice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tVoice.setTypeface(null, Typeface.BOLD);
        tVoice.setPadding(0, dp(14), 0, dp(8));
        body.addView(tVoice);

        LinearLayout voiceCard = new LinearLayout(this);
        voiceCard.setOrientation(LinearLayout.VERTICAL);
        voiceCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        voiceCard.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));

        final CheckBox cbVoiceMaster = new CheckBox(this);
        cbVoiceMaster.setText("Ativar Assistente de Voz (avisos falados sem tirar o olho da estrada)");
        cbVoiceMaster.setTextColor(palette.textPrimary);
        cbVoiceMaster.setTypeface(null, Typeface.BOLD);
        cbVoiceMaster.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        cbVoiceMaster.setChecked(voiceAssistant.isEnabled());
        cbVoiceMaster.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { voiceAssistant.setEnabled(cbVoiceMaster.isChecked()); }
        });
        voiceCard.addView(cbVoiceMaster);

        LinearLayout vChecksRow1 = new LinearLayout(this);
        vChecksRow1.setOrientation(LinearLayout.HORIZONTAL);
        final CheckBox cbWelc = new CheckBox(this);
        cbWelc.setText("Boas-vindas ao ligar");
        cbWelc.setTextColor(palette.textSecondary);
        cbWelc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbWelc.setChecked(voiceAssistant.isWelcomeEnabled());
        cbWelc.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cbWelc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { voiceAssistant.setWelcomeEnabled(cbWelc.isChecked()); }
        });
        vChecksRow1.addView(cbWelc);

        final CheckBox cbMaintV = new CheckBox(this);
        cbMaintV.setText("Avisar revisão vencida");
        cbMaintV.setTextColor(palette.textSecondary);
        cbMaintV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbMaintV.setChecked(voiceAssistant.isMaintenanceAlertEnabled());
        cbMaintV.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cbMaintV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { voiceAssistant.setMaintenanceAlertEnabled(cbMaintV.isChecked()); }
        });
        vChecksRow1.addView(cbMaintV);
        voiceCard.addView(vChecksRow1);

        LinearLayout vChecksRow2 = new LinearLayout(this);
        vChecksRow2.setOrientation(LinearLayout.HORIZONTAL);
        final CheckBox cbSpdV = new CheckBox(this);
        cbSpdV.setText("Alerta limite velocidade (" + voiceAssistant.getSpeedLimitKmh() + " km/h)");
        cbSpdV.setTextColor(palette.textSecondary);
        cbSpdV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbSpdV.setChecked(voiceAssistant.isSpeedAlertEnabled());
        cbSpdV.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cbSpdV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { voiceAssistant.setSpeedAlertEnabled(cbSpdV.isChecked()); }
        });
        vChecksRow2.addView(cbSpdV);

        final CheckBox cbObdV = new CheckBox(this);
        cbObdV.setText("Alertas OBD2 (Motor >102°C / Bat <11.8V)");
        cbObdV.setTextColor(palette.textSecondary);
        cbObdV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cbObdV.setChecked(voiceAssistant.isObdAlertEnabled());
        cbObdV.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cbObdV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { voiceAssistant.setObdAlertEnabled(cbObdV.isChecked()); }
        });
        vChecksRow2.addView(cbObdV);
        voiceCard.addView(vChecksRow2);

        // Quick Speed Limit Selector Pills
        LinearLayout spdLimRow = new LinearLayout(this);
        spdLimRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        slLp.topMargin = dp(6);
        spdLimRow.setLayoutParams(slLp);

        int[] limits = new int[]{60, 80, 100, 110, 120};
        int curLim = voiceAssistant.getSpeedLimitKmh();
        for (int i = 0; i < limits.length; i++) {
            final int lim = limits[i];
            boolean sel = (lim == curLim);
            Button b = makeBtn(lim + " km/h", sel ? palette.accent : palette.btnBg, sel ? onAccentText : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    voiceAssistant.setSpeedLimitKmh(lim);
                    Toast.makeText(ConfigActivity.this, "Limite de velocidade por voz: " + lim + " km/h", Toast.LENGTH_SHORT).show();
                    selectTab(TAB_SYSTEM);
                }
            });
            spdLimRow.addView(b);
        }
        voiceCard.addView(spdLimRow);

        // Driving Fatigue / Break Reminder Selector
        TextView lblFat = new TextView(this);
        lblFat.setText("Alerta de Fadiga / Pausa na Estrada (aviso falado após tempo contínuo dirigindo):");
        lblFat.setTextColor(palette.textSecondary);
        lblFat.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        lblFat.setPadding(0, dp(8), 0, dp(4));
        voiceCard.addView(lblFat);

        LinearLayout fatRow = new LinearLayout(this);
        fatRow.setOrientation(LinearLayout.HORIZONTAL);
        fatRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        int[] fatOpts = new int[]{0, 60, 90, 120};
        String[] fatLbls = new String[]{"Desligado", "1 hora", "1h30", "2 horas"};
        int curFat = voiceAssistant.getFatigueReminderMinutes();
        for (int i = 0; i < fatOpts.length; i++) {
            final int fm = fatOpts[i];
            boolean sel = (fm == curFat);
            Button b = makeBtn(fatLbls[i], sel ? palette.accent : palette.btnBg, sel ? onAccentText : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    voiceAssistant.setFatigueReminderMinutes(fm);
                    Toast.makeText(ConfigActivity.this,
                            fm == 0 ? "Alerta de pausa/fadiga desativado." : ("Alerta de pausa configurado para " + fm + " minutos!"),
                            Toast.LENGTH_SHORT).show();
                    selectTab(TAB_SYSTEM);
                }
            });
            fatRow.addView(b);
        }
        voiceCard.addView(fatRow);

        LinearLayout voiceActs = new LinearLayout(this);
        voiceActs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vaLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        vaLp.topMargin = dp(8);
        voiceActs.setLayoutParams(vaLp);

        Button bTestVoice = makeBtn("🔊 Testar Voz Agora", palette.accent, onAccentText);
        bTestVoice.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.2f));
        bTestVoice.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                TripComputerStore.VehicleProfile vp = store.loadVehicle();
                voiceAssistant.speakTest(vp.model);
                Toast.makeText(ConfigActivity.this, "Reproduzindo teste de voz em português...", Toast.LENGTH_SHORT).show();
            }
        });
        voiceActs.addView(bTestVoice);

        Button bTtsSet = makeBtn("Ajustes de Voz Android", palette.btnBg, palette.textPrimary);
        LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        tsLp.leftMargin = dp(8);
        bTtsSet.setLayoutParams(tsLp);
        bTtsSet.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { voiceAssistant.openAndroidTtsSettings(ConfigActivity.this); }
        });
        voiceActs.addView(bTtsSet);
        voiceCard.addView(voiceActs);
        body.addView(voiceCard);

        // Startup Automation & Steering Wheel Controls (SWC) Card
        final AutomationManager autoMgr = new AutomationManager(this);
        LinearLayout autoCard = new LinearLayout(this);
        autoCard.setOrientation(LinearLayout.VERTICAL);
        autoCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        autoCard.setBackground(makeRounded(palette.bg, palette.accent2, 14, 1));
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.topMargin = dp(12);
        autoCard.setLayoutParams(acLp);

        TextView tAuto = new TextView(this);
        tAuto.setText("AUTOMAÇÃO AO LIGAR A CENTRAL & BOTÕES DO VOLANTE (SWC)");
        tAuto.setTextColor(palette.accent2);
        tAuto.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tAuto.setTypeface(null, Typeface.BOLD);
        autoCard.addView(tAuto);

        TextView tAutoSub = new TextView(this);
        tAutoSub.setText("App ao ligar: " + autoMgr.getAutoLaunchAppLabel()
                + "  •  Atraso: " + autoMgr.getStartupDelaySec() + "s"
                + "  •  Última tecla SWC: " + autoMgr.getLastSwcEvent());
        tAutoSub.setTextColor(palette.textSecondary);
        tAutoSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tAutoSub.setPadding(0, dp(4), 0, dp(8));
        autoCard.addView(tAutoSub);

        LinearLayout autoRow1 = new LinearLayout(this);
        autoRow1.setOrientation(LinearLayout.HORIZONTAL);
        autoRow1.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        Button bPickAutoApp = makeBtn("App ao Ligar: " + autoMgr.getAutoLaunchAppLabel(), palette.btnBg, palette.accent);
        bPickAutoApp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bPickAutoApp.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f));
        bPickAutoApp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String[] labels = new String[AutomationManager.AUTO_APP_OPTIONS.length];
                for (int i = 0; i < labels.length; i++) labels[i] = AutomationManager.AUTO_APP_OPTIONS[i][1];
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Abrir automaticamente ao ligar a central")
                        .setItems(labels, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                autoMgr.setAutoLaunchApp(AutomationManager.AUTO_APP_OPTIONS[which][0]);
                                selectTab(TAB_SYSTEM);
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        autoRow1.addView(bPickAutoApp);

        Button bDelay = makeBtn("Atraso: " + autoMgr.getStartupDelaySec() + "s", palette.btnBg, palette.textPrimary);
        bDelay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.7f);
        dlLp.leftMargin = dp(6);
        bDelay.setLayoutParams(dlLp);
        bDelay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] steps = new int[]{3, 5, 8, 12};
                int cur = autoMgr.getStartupDelaySec();
                int next = steps[0];
                for (int s : steps) { if (s > cur) { next = s; break; } }
                autoMgr.setStartupDelaySec(next);
                selectTab(TAB_SYSTEM);
            }
        });
        autoRow1.addView(bDelay);

        int sv = autoMgr.getStartupVolumeLevel();
        Button bStartVol = makeBtn(sv > 0 ? ("Vol Início: " + sv) : "Vol Início: OFF",
                sv > 0 ? palette.accent : palette.btnBg, sv > 0 ? onAccentText : palette.textSecondary);
        bStartVol.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.85f);
        svLp.leftMargin = dp(6);
        bStartVol.setLayoutParams(svLp);
        bStartVol.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] lvls = new int[]{0, 5, 8, 10, 12};
                int cur = autoMgr.getStartupVolumeLevel();
                int next = lvls[0];
                for (int l : lvls) { if (l > cur) { next = l; break; } }
                autoMgr.setStartupVolumeLevel(next);
                selectTab(TAB_SYSTEM);
            }
        });
        autoRow1.addView(bStartVol);
        autoCard.addView(autoRow1);

        LinearLayout autoRow2 = new LinearLayout(this);
        autoRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ar2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        ar2Lp.topMargin = dp(8);
        autoRow2.setLayoutParams(ar2Lp);

        boolean ap = autoMgr.isAutoPlayMedia();
        Button bAutoPlay = makeBtn(ap ? "✓ Auto-Play Música" : "Auto-Play Música: OFF",
                ap ? palette.accent : palette.btnBg, ap ? onAccentText : palette.textSecondary);
        bAutoPlay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bAutoPlay.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bAutoPlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                autoMgr.setAutoPlayMedia(!autoMgr.isAutoPlayMedia());
                selectTab(TAB_SYSTEM);
            }
        });
        autoRow2.addView(bAutoPlay);

        boolean swcOn = autoMgr.isSwcEnabled();
        Button bSwcToggle = makeBtn(swcOn ? "✓ Volante SWC: ON" : "Volante SWC: OFF",
                swcOn ? Color.parseColor("#2EE59D") : palette.btnBg,
                swcOn ? Color.parseColor("#0A0E14") : palette.textSecondary);
        bSwcToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        stLp.leftMargin = dp(6);
        bSwcToggle.setLayoutParams(stLp);
        bSwcToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                autoMgr.setSwcEnabled(!autoMgr.isSwcEnabled());
                selectTab(TAB_SYSTEM);
            }
        });
        autoRow2.addView(bSwcToggle);

        Button bSwcMode = makeBtn("Botão MODE", palette.btnBg, palette.accent2);
        bSwcMode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams smLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        smLp.leftMargin = dp(6);
        bSwcMode.setLayoutParams(smLp);
        bSwcMode.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String[] labels = new String[AutomationManager.SWC_MODE_OPTIONS.length];
                for (int i = 0; i < labels.length; i++) labels[i] = AutomationManager.SWC_MODE_OPTIONS[i][1];
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Ação do botão MODE / SRC do Volante")
                        .setItems(labels, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                autoMgr.setSwcModeAction(AutomationManager.SWC_MODE_OPTIONS[which][0]);
                                Toast.makeText(ConfigActivity.this, "MODE: " + labels[which], Toast.LENGTH_SHORT).show();
                                selectTab(TAB_SYSTEM);
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        autoRow2.addView(bSwcMode);
        autoCard.addView(autoRow2);

        LinearLayout autoRow3 = new LinearLayout(this);
        autoRow3.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ar3Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        ar3Lp.topMargin = dp(8);
        autoRow3.setLayoutParams(ar3Lp);

        Button bLearnSwc = makeBtn("Configurar Botões Volante K4811", palette.btnBg, palette.textPrimary);
        bLearnSwc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bLearnSwc.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f));
        bLearnSwc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!appRegistry.launchPackage("com.htg.dash.nwd.volante", "com.nwd.can.setting", "com.android.car.setting")) {
                    Toast.makeText(ConfigActivity.this, "Abra Ajustes da Central > Controle do Volante", Toast.LENGTH_LONG).show();
                }
            }
        });
        autoRow3.addView(bLearnSwc);

        boolean vSum = autoMgr.isSwcVoiceSummaryEnabled();
        Button bSwcVoice = makeBtn(vSum ? "✓ Botão Voz: Resumo" : "Botão Voz: OFF",
                vSum ? palette.btnBg : palette.btnBg, vSum ? palette.accent : palette.textSecondary);
        bSwcVoice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams sv2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        sv2Lp.leftMargin = dp(6);
        bSwcVoice.setLayoutParams(sv2Lp);
        bSwcVoice.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                autoMgr.setSwcVoiceSummaryEnabled(!autoMgr.isSwcVoiceSummaryEnabled());
                selectTab(TAB_SYSTEM);
            }
        });
        autoRow3.addView(bSwcVoice);
        autoCard.addView(autoRow3);

        // Row 4: Vehicle Camera Setup (Does this car have a 360° Camera Kit? Rear/Front-only cars won't trigger RegisCar 360!)
        TextView lblCam = new TextView(this);
        lblCam.setText("CÂMERAS DO VEÍCULO — O CARRO POSSUI CÂMERA 360°?");
        lblCam.setTextColor(palette.accent);
        lblCam.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        lblCam.setTypeface(null, Typeface.BOLD);
        lblCam.setPadding(0, dp(12), 0, dp(6));
        autoCard.addView(lblCam);

        int camMode = autoMgr.getVehicleCameraMode();
        LinearLayout camModeRow = new LinearLayout(this);
        camModeRow.setOrientation(LinearLayout.HORIZONTAL);
        camModeRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        String[][] camOpts = new String[][]{
                {String.valueOf(AutomationManager.CAM_MODE_NO_360), "Não possui 360°\n(Só Ré / Ré + Frontal)"},
                {String.valueOf(AutomationManager.CAM_MODE_360_REGISCAR), "Possui Câmera 360°\n(Abrir RegisCar 360 na Ré)"},
                {String.valueOf(AutomationManager.CAM_MODE_360_ORIGINAL), "Possui Câmera 360°\n(Manter 360 Original na Ré)"}
        };
        for (int i = 0; i < camOpts.length; i++) {
            final int mVal = Integer.parseInt(camOpts[i][0]);
            boolean sel = (camMode == mVal);
            Button b = makeBtn(camOpts[i][1],
                    sel ? (mVal == AutomationManager.CAM_MODE_360_REGISCAR ? Color.parseColor("#2EE59D") : palette.accent) : palette.btnBg,
                    sel ? Color.parseColor("#0A0E14") : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            b.setSingleLine(false);
            b.setMaxLines(2);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) blp.leftMargin = dp(6);
            b.setLayoutParams(blp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    autoMgr.setVehicleCameraMode(mVal);
                    String msg = (mVal == AutomationManager.CAM_MODE_360_REGISCAR)
                            ? "Câmera 360° ativada: ao engatar a Ré, abrirá o RegisCar 360!"
                            : (mVal == AutomationManager.CAM_MODE_360_ORIGINAL
                                ? "Câmera 360°: mantendo o app 360 original ao engatar a Ré."
                                : "Modo sem Câmera 360°: RegisCar 360 não será chamado na Ré (mantém câmera de ré/frontal nativa).");
                    Toast.makeText(ConfigActivity.this, msg, Toast.LENGTH_LONG).show();
                    selectTab(TAB_SYSTEM);
                }
            });
            camModeRow.addView(b);
        }
        autoCard.addView(camModeRow);

        if (camMode == AutomationManager.CAM_MODE_360_REGISCAR) {
            LinearLayout testRow = new LinearLayout(this);
            testRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams trwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
            trwLp.topMargin = dp(6);
            testRow.setLayoutParams(trwLp);

            Button bTestRev = makeBtn("Simular Engate de Ré (Testar RegisCar 360)", palette.btnBg, palette.accent2);
            bTestRev.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            bTestRev.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            bTestRev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent sim = new Intent("com.android.action.ACTION_BACKCAR_STATE_CHANGE");
                    sim.putExtra("extra_back_state", (byte) 1);
                    sendBroadcast(sim);
                }
            });
            testRow.addView(bTestRev);
            autoCard.addView(testRow);
        }
        body.addView(autoCard);

        Button bCarSet = makeBtn("Abrir Ajustes da Central Android", palette.btnBg, palette.textPrimary);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        l1.topMargin = dp(16);
        bCarSet.setLayoutParams(l1);
        bCarSet.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { appRegistry.launchPackage("com.android.car.setting", "com.android.settings"); }
        });
        body.addView(bCarSet);

        Button bNotif = makeBtn("Ativar Leitura de Capa/Música (Acesso a Notificações)", palette.btnBg, palette.accent);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        l2.topMargin = dp(10);
        bNotif.setLayoutParams(l2);
        bNotif.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { MediaMonitorService.openNotificationAccessSettings(ConfigActivity.this); }
        });
        body.addView(bNotif);

        TextView pathInfo = new TextView(this);
        pathInfo.setText("Pasta de dados salvos: " + store.getStorageDir().getAbsolutePath()
                + "\n• veiculo.json, abastecimentos.json, trajetos.json\n• cars/ (fotos da garagem)\n• videos/ (vídeos MP4 locais)");
        pathInfo.setTextColor(palette.textSecondary);
        pathInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pathInfo.setPadding(dp(12), dp(14), dp(12), dp(14));
        pathInfo.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
        LinearLayout.LayoutParams l3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l3.topMargin = dp(16);
        pathInfo.setLayoutParams(l3);
        body.addView(pathInfo);
    }

    // =========================================================================
    // TAB 5: UNIFIED GITHUB OTA UPDATES (LAUNCHER + K4811 RÁDIO + PLAYER)
    // =========================================================================
    private void buildBetaTesterReviewCard(LinearLayout body) {
        final String curVer = "v" + updateManager.getInstalledVersionName();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRounded(palette.bg, Color.parseColor("#FFB74D"), 14, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        card.setLayoutParams(lp);

        TextView ttl = new TextView(this);
        ttl.setText("🧪 PROGRAMA BETA TESTER — Versão em Teste: " + curVer);
        ttl.setTextColor(Color.parseColor("#FFB74D"));
        ttl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        ttl.setTypeface(null, Typeface.BOLD);
        card.addView(ttl);

        final TextView sub = new TextView(this);
        sub.setText("Você está validando a versão " + curVer + ". Aprove ou reprove abaixo — sua avaliação aparece no Portal Admin para o administrador decidir a liberação geral.");
        sub.setTextColor(palette.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        sub.setPadding(0, dp(4), 0, dp(10));
        card.addView(sub);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        Button bApprove = makeBtn("✅ Aprovar Versão " + curVer, Color.parseColor("#2EE59D"), Color.parseColor("#04160F"));
        bApprove.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bApprove.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sub.setText("⏳ Enviando aprovação para o Portal Admin...");
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final boolean ok = updateManager.submitBetaReviewSync("launcher", curVer, true, "");
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                sub.setText(ok
                                        ? "✅ Versão " + curVer + " marcada como APROVADA no Portal Admin! (Aguardando liberação do Administrador)"
                                        : "⚠ Erro ao enviar avaliação. Verifique a internet da central.");
                                Toast.makeText(ConfigActivity.this, ok ? "Avaliação APROVADA enviada!" : "Falha ao enviar avaliação.", Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                });
            }
        });
        row.addView(bApprove);

        Button bReject = makeBtn("❌ Reprovar (Informar Motivo)", Color.parseColor("#D32F2F"), Color.WHITE);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rl.leftMargin = dp(8);
        bReject.setLayoutParams(rl);
        bReject.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final EditText etReason = makeInput("Descreva o problema encontrado (obrigatório)...");
                etReason.setMinLines(3);
                LinearLayout box = new LinearLayout(ConfigActivity.this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(dp(16), dp(10), dp(16), dp(6));
                box.addView(etReason);
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("❌ Reprovar Versão Beta " + curVer)
                        .setMessage("Informe o motivo da reprovação (obrigatório) para aparecer no Portal Admin:")
                        .setView(box)
                        .setPositiveButton("Enviar Reprovação", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                final String reason = etReason.getText().toString().trim();
                                if (reason.length() < 3) {
                                    Toast.makeText(ConfigActivity.this, "Digite o motivo da reprovação antes de enviar!", Toast.LENGTH_LONG).show();
                                    return;
                                }
                                sub.setText("⏳ Registrando reprovação no Portal Admin...");
                                bg.execute(new Runnable() {
                                    @Override public void run() {
                                        final boolean ok = updateManager.submitBetaReviewSync("launcher", curVer, false, reason);
                                        uiHandler.post(new Runnable() {
                                            @Override public void run() {
                                                sub.setText(ok
                                                        ? "❌ Versão " + curVer + " marcada como REPROVADA no Portal Admin: \"" + reason + "\""
                                                        : "⚠ Erro ao enviar reprovação. Verifique a internet.");
                                                Toast.makeText(ConfigActivity.this, ok ? "Reprovação registrada no Admin!" : "Falha ao enviar.", Toast.LENGTH_LONG).show();
                                            }
                                        });
                                    }
                                });
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        row.addView(bReject);
        card.addView(row);
        body.addView(card);
    }

    private void buildUpdatesTab(LinearLayout body) {
        body.addView(makePageHeader("Central de Atualizações (Ecossistema RegisCar)",
                "Compare os 5 apps com o GitHub e atualize todos em sequência com 1 toque (Launcher, Rádio, Player, 360 e Fone)."));

        // BETA TESTER VALIDATION CARD (only visible to approved Beta Testers!)
        if (updateManager != null && updateManager.isTestAccount()) {
            buildBetaTesterReviewCard(body);
        }

        // 1-TAP UPDATE ALL 5 SUITE APPS BANNER CARD
        LinearLayout batchCard = new LinearLayout(this);
        batchCard.setOrientation(LinearLayout.VERTICAL);
        batchCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        batchCard.setBackground(makeRounded(palette.bg, Color.parseColor("#2EE59D"), 14, 2));
        LinearLayout.LayoutParams bcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bcLp.topMargin = dp(8);
        batchCard.setLayoutParams(bcLp);

        tvSuiteBatchSummary = new TextView(this);
        tvSuiteBatchSummary.setText("Comparando versões instaladas dos 5 apps REGISCAR com o GitHub...");
        tvSuiteBatchSummary.setTextColor(palette.textPrimary);
        tvSuiteBatchSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tvSuiteBatchSummary.setTypeface(null, Typeface.BOLD);
        tvSuiteBatchSummary.setPadding(0, 0, 0, dp(8));
        batchCard.addView(tvSuiteBatchSummary);

        btnUpdateAllSuite = makeBtn("🚀 Atualizar Todos os 5 Apps REGISCAR", Color.parseColor("#2EE59D"), Color.parseColor("#04160F"));
        btnUpdateAllSuite.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btnUpdateAllSuite.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));
        btnUpdateAllSuite.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onClickUpdateAllSuiteButton(); }
        });
        batchCard.addView(btnUpdateAllSuite);
        body.addView(batchCard);

        // 5 App Switcher Cards: RegisCar Launcher | Rádio | Player | 360 | Fone
        updatesAppTabsRow = new LinearLayout(this);
        updatesAppTabsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atLp.topMargin = dp(10);
        updatesAppTabsRow.setLayoutParams(atLp);
        body.addView(updatesAppTabsRow);

        // Info & Actions Card for selected app
        LinearLayout infoCard = new LinearLayout(this);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setPadding(dp(14), dp(10), dp(14), dp(10));
        infoCard.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        icLp.topMargin = dp(8);
        infoCard.setLayoutParams(icLp);

        tvUpdateTargetMeta = new TextView(this);
        tvUpdateTargetMeta.setTextColor(palette.textPrimary);
        tvUpdateTargetMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvUpdateTargetMeta.setTypeface(null, Typeface.BOLD);
        infoCard.addView(tvUpdateTargetMeta);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        brLp.topMargin = dp(8);
        btnRow.setLayoutParams(brLp);

        Button btnCheckAll = makeBtn("Verificar Todos os " + UpdateManager.ALL_TARGETS.length + " Apps no GitHub", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        btnCheckAll.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f));
        btnCheckAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkAllEcosystemReleases(); }
        });
        btnRow.addView(btnCheckAll);

        Button btnRepo = makeBtn("Alterar Repositório", palette.btnBg, palette.textPrimary);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.8f);
        rLp.leftMargin = dp(8);
        btnRepo.setLayoutParams(rLp);
        btnRepo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openChangeRepoDialog(); }
        });
        btnRow.addView(btnRepo);
        infoCard.addView(btnRow);
        body.addView(infoCard);

        tvUpdateStatus = new TextView(this);
        tvUpdateStatus.setTextColor(palette.textSecondary);
        tvUpdateStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvUpdateStatus.setPadding(0, dp(8), 0, dp(4));
        body.addView(tvUpdateStatus);

        pbUpdateDownload = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbUpdateDownload.setMax(100);
        pbUpdateDownload.setProgress(0);
        pbUpdateDownload.setVisibility(View.GONE);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(14));
        pbLp.bottomMargin = dp(8);
        pbUpdateDownload.setLayoutParams(pbLp);
        body.addView(pbUpdateDownload);

        updatesListBox = new LinearLayout(this);
        updatesListBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(updatesListBox);

        rebuildUpdateAppTabs();
        if (cachedReleasesByApp.size() == UpdateManager.ALL_TARGETS.length) {
            renderSelectedAppReleases();
        } else {
            checkAllEcosystemReleases();
        }
    }

    private UpdateManager.AppTarget getSelectedUpdateTarget() {
        if (selectedUpdateTargetIdx < 0 || selectedUpdateTargetIdx >= UpdateManager.ALL_TARGETS.length) {
            selectedUpdateTargetIdx = 0;
        }
        return UpdateManager.ALL_TARGETS[selectedUpdateTargetIdx];
    }

    private void rebuildUpdateAppTabs() {
        if (updatesAppTabsRow == null) return;
        updatesAppTabsRow.removeAllViews();

        for (int i = 0; i < UpdateManager.ALL_TARGETS.length; i++) {
            final int idx = i;
            UpdateManager.AppTarget t = UpdateManager.ALL_TARGETS[i];
            boolean sel = (i == selectedUpdateTargetIdx);
            String inst = updateManager.getInstalledVersionForPackage(t.packageName);
            List<UpdateManager.ReleaseInfo> rels = cachedReleasesByApp.get(t.id);

            boolean hasNewer = false;
            String latestTag = "";
            if (rels != null && !rels.isEmpty()) {
                latestTag = rels.get(0).tagName;
                if (!inst.isEmpty() && rels.get(0).compareToInstalled > 0) hasNewer = true;
            }

            String statusTxt;
            int statusColor;
            if (inst.isEmpty()) {
                statusTxt = latestTag.isEmpty() ? "Não instalado" : ("Instalar " + latestTag);
                statusColor = Color.parseColor("#FFB74D");
            } else if (hasNewer) {
                statusTxt = "v" + inst + " → NOVA " + latestTag;
                statusColor = Color.parseColor("#2EE59D");
            } else {
                statusTxt = "v" + inst + "  (Atualizado)";
                statusColor = sel ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : palette.textSecondary;
            }

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(dp(10), dp(8), dp(10), dp(8));
            int bg = sel ? palette.accent : (hasNewer ? Color.parseColor("#0F2D24") : palette.btnBg);
            int stroke = hasNewer ? Color.parseColor("#2EE59D") : (sel ? palette.accent : palette.cardStroke);
            card.setBackground(makeRounded(bg, stroke, 12, sel || hasNewer ? 2 : 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            card.setLayoutParams(lp);

            TextView tvName = new TextView(this);
            tvName.setText(t.displayName);
            tvName.setTextColor(sel ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : palette.textPrimary);
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tvName.setTypeface(null, Typeface.BOLD);
            tvName.setSingleLine(true);
            card.addView(tvName);

            TextView tvSt = new TextView(this);
            tvSt.setText(statusTxt);
            tvSt.setTextColor(sel && !hasNewer && !inst.isEmpty() ? (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")) : (sel && hasNewer ? Color.parseColor("#062619") : statusColor));
            tvSt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvSt.setTypeface(null, Typeface.BOLD);
            tvSt.setSingleLine(true);
            card.addView(tvSt);

            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedUpdateTargetIdx = idx;
                    rebuildUpdateAppTabs();
                    renderSelectedAppReleases();
                }
            });
            updatesAppTabsRow.addView(card);
        }

        UpdateManager.AppTarget active = getSelectedUpdateTarget();
        if (tvUpdateTargetMeta != null) {
            String inst = updateManager.getInstalledVersionForPackage(active.packageName);
            String verTxt = inst.isEmpty() ? "Ainda não instalado nesta central" : ("v" + inst);
            tvUpdateTargetMeta.setText(active.displayName + "  (" + verTxt + ")   •   github.com/"
                    + updateManager.getRepoForTarget(active));
        }
        refreshSuiteUpdateAllButton();
    }

    private void addBeepVolumeControlRow(LinearLayout parent, String title, boolean enabled, int volumePct, final int category) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(dp(8), dp(6), dp(8), dp(8));
        block.setBackground(makeRounded(palette.bg, palette.cardStroke, 10, 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = dp(6);
        block.setLayoutParams(blp);

        final CheckBox cb = new CheckBox(this);
        cb.setText(title);
        cb.setTextColor(palette.textPrimary);
        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cb.setTypeface(null, Typeface.BOLD);
        cb.setChecked(enabled);
        cb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean on = cb.isChecked();
                if (category == RadarManager.CAT_RADAR) radarManager.setRadarBeepEnabled(on);
                else if (category == RadarManager.CAT_SPEED_LIMIT) radarManager.setSpeedLimitBeepEnabled(on);
                else radarManager.setBumpBeepEnabled(on);
            }
        });
        block.addView(cb);

        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        volRow.setGravity(Gravity.CENTER_VERTICAL);
        volRow.setPadding(dp(6), dp(2), dp(2), 0);

        final TextView tvVol = new TextView(this);
        tvVol.setText("Vol: " + volumePct + "%");
        tvVol.setTextColor(palette.accent);
        tvVol.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvVol.setTypeface(null, Typeface.BOLD);
        tvVol.setLayoutParams(new LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));
        volRow.addView(tvVol);

        android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(100);
        sb.setProgress(volumePct);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sblp.leftMargin = dp(4);
        sblp.rightMargin = dp(8);
        sb.setLayoutParams(sblp);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                tvVol.setText("Vol: " + progress + "%");
                if (fromUser) {
                    if (category == RadarManager.CAT_RADAR) radarManager.setRadarBeepVolume(progress);
                    else if (category == RadarManager.CAT_SPEED_LIMIT) radarManager.setSpeedLimitBeepVolume(progress);
                    else radarManager.setBumpBeepVolume(progress);
                }
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                radarManager.testCategoryBeep(category);
            }
        });
        volRow.addView(sb);

        Button btnTest = makeBtn("🔊 Testar", palette.btnBg, palette.accent);
        btnTest.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btnTest.setLayoutParams(new LinearLayout.LayoutParams(dp(92), dp(38)));
        btnTest.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                radarManager.testCategoryBeep(category);
            }
        });
        volRow.addView(btnTest);

        block.addView(volRow);
        parent.addView(block);
    }

    private boolean isSelfLauncherTarget(UpdateManager.AppTarget t) {
        if (t == null) return false;
        return UpdateManager.TARGET_LAUNCHER.id.equals(t.id)
                || getPackageName().equals(t.packageName);
    }

    private List<PendingSuiteUpdate> sortCompanionsFirstLauncherLast(List<PendingSuiteUpdate> input) {
        List<PendingSuiteUpdate> ordered = new ArrayList<PendingSuiteUpdate>();
        PendingSuiteUpdate selfLauncher = null;
        for (PendingSuiteUpdate item : input) {
            if (isSelfLauncherTarget(item.target)) {
                selfLauncher = item;
            } else {
                ordered.add(item);
            }
        }
        if (selfLauncher != null) ordered.add(selfLauncher);
        return ordered;
    }

    private List<PendingSuiteUpdate> collectPendingSuiteUpdates(boolean includeNotInstalled) {
        List<PendingSuiteUpdate> raw = new ArrayList<PendingSuiteUpdate>();
        for (int i = 0; i < UpdateManager.ALL_TARGETS.length; i++) {
            UpdateManager.AppTarget t = UpdateManager.ALL_TARGETS[i];
            List<UpdateManager.ReleaseInfo> rels = cachedReleasesByApp.get(t.id);
            if (rels == null || rels.isEmpty()) continue;
            UpdateManager.ReleaseInfo latest = rels.get(0);
            String inst = updateManager.getInstalledVersionForPackage(t.packageName);
            boolean notInstalled = inst.isEmpty();
            boolean newer = !notInstalled && UpdateManager.compareVersions(latest.tagName, inst) > 0;
            if (newer || (includeNotInstalled && notInstalled)) {
                raw.add(new PendingSuiteUpdate(t, latest, notInstalled));
            }
        }
        // Always update companion apps FIRST (Rádio, Player, 360°, Fone) and REGISCAR Launcher LAST!
        return sortCompanionsFirstLauncherLast(raw);
    }

    private void refreshSuiteUpdateAllButton() {
        if (btnUpdateAllSuite == null || tvSuiteBatchSummary == null) return;
        if (isDownloadingUpdate) return;

        if (!suiteUpdateQueue.isEmpty() && suiteUpdateQueueIdx >= 0 && suiteUpdateQueueIdx < suiteUpdateQueue.size()) {
            PendingSuiteUpdate cur = suiteUpdateQueue.get(suiteUpdateQueueIdx);
            tvSuiteBatchSummary.setText("Fila em andamento (" + (suiteUpdateQueueIdx + 1) + "/" + suiteUpdateQueue.size()
                    + "): " + cur.target.displayName + " " + cur.release.tagName);
            btnUpdateAllSuite.setText("⏭ Instalar Próximo (" + (suiteUpdateQueueIdx + 1) + "/" + suiteUpdateQueue.size() + "): " + cur.target.displayName);
            btnUpdateAllSuite.setBackground(makeRounded(Color.parseColor("#FFB74D"), Color.parseColor("#FFB74D"), 12, 0));
            btnUpdateAllSuite.setTextColor(Color.parseColor("#0A0E14"));
            return;
        }

        if (cachedReleasesByApp.size() < UpdateManager.ALL_TARGETS.length) {
            tvSuiteBatchSummary.setText("Verificando " + cachedReleasesByApp.size() + "/" + UpdateManager.ALL_TARGETS.length
                    + " apps REGISCAR no GitHub...");
            btnUpdateAllSuite.setText("⏳ Verificando os 5 Apps no GitHub...");
            btnUpdateAllSuite.setBackground(makeRounded(palette.btnBg, palette.cardStroke, 12, 1));
            btnUpdateAllSuite.setTextColor(palette.textSecondary);
            return;
        }

        List<PendingSuiteUpdate> outdated = collectPendingSuiteUpdates(false);
        List<PendingSuiteUpdate> allPending = collectPendingSuiteUpdates(true);
        int missingCount = allPending.size() - outdated.size();

        if (!outdated.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < outdated.size(); i++) {
                if (i > 0) names.append(" → ");
                names.append((i + 1)).append("º ")
                        .append(outdated.get(i).target.displayName.replace("RegisCar ", ""))
                        .append(" ").append(outdated.get(i).release.tagName);
            }
            tvSuiteBatchSummary.setText("🔔 Ordem (" + outdated.size() + " app(s), Launcher sempre por último): " + names.toString()
                    + (missingCount > 0 ? ("  •  +" + missingCount + " não instalado(s)") : ""));
            btnUpdateAllSuite.setText("🚀 Atualizar Todos os " + outdated.size() + " Apps Desatualizados (1 Toque)");
            btnUpdateAllSuite.setBackground(makeRounded(Color.parseColor("#2EE59D"), Color.parseColor("#2EE59D"), 12, 0));
            btnUpdateAllSuite.setTextColor(Color.parseColor("#04160F"));
        } else if (missingCount > 0) {
            tvSuiteBatchSummary.setText("✅ Todos os apps instalados estão atualizados! Há " + missingCount
                    + " app(s) da suíte REGISCAR ainda não instalado(s).");
            btnUpdateAllSuite.setText("📦 Instalar " + missingCount + " App(s) Faltante(s) da Suíte (1 Toque)");
            btnUpdateAllSuite.setBackground(makeRounded(palette.accent, palette.accent, 12, 0));
            btnUpdateAllSuite.setTextColor(palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14"));
        } else {
            tvSuiteBatchSummary.setText("✅ Todos os 5 apps REGISCAR (Launcher, Rádio, Player, 360 e Fone) estão 100% atualizados!");
            btnUpdateAllSuite.setText("✅ Tudo Atualizado — Toque para Reverificar os 5 Apps");
            btnUpdateAllSuite.setBackground(makeRounded(palette.btnBg, Color.parseColor("#2EE59D"), 12, 1));
            btnUpdateAllSuite.setTextColor(Color.parseColor("#2EE59D"));
        }
    }

    private void onClickUpdateAllSuiteButton() {
        if (isDownloadingUpdate) {
            Toast.makeText(this, "Download em andamento, aguarde...", Toast.LENGTH_SHORT).show();
            return;
        }
        // Resume active queue if user tapped manually
        if (!suiteUpdateQueue.isEmpty() && suiteUpdateQueueIdx >= 0 && suiteUpdateQueueIdx < suiteUpdateQueue.size()) {
            launchCurrentQueueInstaller();
            return;
        }
        if (cachedReleasesByApp.size() < UpdateManager.ALL_TARGETS.length) {
            checkAllEcosystemReleases();
            return;
        }
        final List<PendingSuiteUpdate> outdated = collectPendingSuiteUpdates(false);
        final List<PendingSuiteUpdate> allWithMissing = collectPendingSuiteUpdates(true);

        if (outdated.isEmpty() && allWithMissing.isEmpty()) {
            checkAllEcosystemReleases();
            return;
        }

        if (!outdated.isEmpty() && allWithMissing.size() > outdated.size()) {
            int miss = allWithMissing.size() - outdated.size();
            new AlertDialog.Builder(this)
                    .setTitle("Atualizar Suíte REGISCAR")
                    .setMessage("Encontramos " + outdated.size() + " app(s) com atualização disponível e "
                            + miss + " app(s) ainda não instalado(s). O que deseja fazer?")
                    .setPositiveButton("Atualizar " + outdated.size() + " Desatualizados", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            startBatchSuiteUpdate(outdated);
                        }
                    })
                    .setNeutralButton("Todos (" + allWithMissing.size() + " Apps)", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            startBatchSuiteUpdate(allWithMissing);
                        }
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
        } else {
            startBatchSuiteUpdate(!outdated.isEmpty() ? outdated : allWithMissing);
        }
    }

    private void startBatchSuiteUpdate(final List<PendingSuiteUpdate> items) {
        if (items == null || items.isEmpty()) return;
        if (!updateManager.canInstallPackages(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Permissão para Instalar Atualizações")
                    .setMessage("Ative 'Permitir desta fonte' para que a REGISCAR Launcher atualize os 5 aplicativos em sequência.")
                    .setPositiveButton("Abrir Permissão", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            updateManager.openUnknownSourcesSettings(ConfigActivity.this);
                        }
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }

        final List<PendingSuiteUpdate> orderedItems = sortCompanionsFirstLauncherLast(items);
        isDownloadingUpdate = true;
        suiteUpdateQueue.clear();
        suiteUpdateQueueIdx = -1;
        waitingForInstallerReturn = false;

        if (pbUpdateDownload != null) {
            pbUpdateDownload.setVisibility(View.VISIBLE);
            pbUpdateDownload.setProgress(0);
        }
        if (btnUpdateAllSuite != null) {
            btnUpdateAllSuite.setText("⬇ Baixando " + orderedItems.size() + " APK(s) (Launcher por último)...");
        }

        bg.execute(new Runnable() {
            @Override public void run() {
                final List<PendingSuiteUpdate> ready = new ArrayList<PendingSuiteUpdate>();
                final int total = orderedItems.size();
                for (int i = 0; i < total; i++) {
                    final int step = i + 1;
                    final PendingSuiteUpdate item = orderedItems.get(i);
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            if (tvSuiteBatchSummary != null) {
                                tvSuiteBatchSummary.setText("⬇ Baixando (" + step + "/" + total + "): "
                                        + item.target.displayName + " " + item.release.tagName + "...");
                            }
                            if (tvUpdateStatus != null) {
                                tvUpdateStatus.setText("Baixando (" + step + "/" + total + "): " + item.release.apkName + "...");
                                tvUpdateStatus.setTextColor(palette.accent);
                            }
                        }
                    });
                    File apk = updateManager.downloadApk(item.release, new UpdateManager.DownloadProgressListener() {
                        @Override public void onProgress(final int percent, final long downloadedBytes, final long totalBytes) {
                            uiHandler.post(new Runnable() {
                                @Override public void run() {
                                    if (pbUpdateDownload != null && percent >= 0) {
                                        int overall = ((step - 1) * 100 + percent) / total;
                                        pbUpdateDownload.setProgress(overall);
                                    }
                                    if (tvUpdateStatus != null) {
                                        String pTxt = percent >= 0 ? (" " + percent + "%") : "";
                                        tvUpdateStatus.setText("Baixando (" + step + "/" + total + "): "
                                                + item.target.displayName + " " + item.release.tagName + pTxt
                                                + " (" + UpdateManager.formatSize(downloadedBytes) + ")");
                                    }
                                }
                            });
                        }
                    });
                    if (apk != null) {
                        item.downloadedApk = apk;
                        ready.add(item);
                    }
                }

                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        isDownloadingUpdate = false;
                        if (pbUpdateDownload != null) pbUpdateDownload.setVisibility(View.GONE);
                        if (ready.isEmpty()) {
                            if (tvUpdateStatus != null) {
                                tvUpdateStatus.setText("Falha ao baixar os APKs. Verifique a conexão com a internet.");
                                tvUpdateStatus.setTextColor(Color.parseColor("#FF5252"));
                            }
                            refreshSuiteUpdateAllButton();
                            return;
                        }
                        List<PendingSuiteUpdate> finalOrdered = sortCompanionsFirstLauncherLast(ready);
                        suiteUpdateQueue.clear();
                        suiteUpdateQueue.addAll(finalOrdered);
                        suiteUpdateQueueIdx = 0;
                        if (tvUpdateStatus != null) {
                            tvUpdateStatus.setText("✅ " + finalOrdered.size() + " APK(s) baixado(s)! Instalando apps da suíte primeiro e Launcher por último...");
                            tvUpdateStatus.setTextColor(Color.parseColor("#2EE59D"));
                        }
                        launchCurrentQueueInstaller();
                    }
                });
            }
        });
    }

    private void launchCurrentQueueInstaller() {
        if (suiteUpdateQueue.isEmpty() || suiteUpdateQueueIdx < 0 || suiteUpdateQueueIdx >= suiteUpdateQueue.size()) {
            suiteUpdateQueue.clear();
            suiteUpdateQueueIdx = -1;
            waitingForInstallerReturn = false;
            rebuildUpdateAppTabs();
            return;
        }
        PendingSuiteUpdate cur = suiteUpdateQueue.get(suiteUpdateQueueIdx);
        String msg = "Instalando (" + (suiteUpdateQueueIdx + 1) + "/" + suiteUpdateQueue.size() + "): "
                + cur.target.displayName + " " + cur.release.tagName;
        if (tvSuiteBatchSummary != null) tvSuiteBatchSummary.setText("📦 " + msg);
        if (tvUpdateStatus != null) {
            tvUpdateStatus.setText(msg + " — toque em Instalar e aguarde o próximo app!");
            tvUpdateStatus.setTextColor(Color.parseColor("#2EE59D"));
        }
        refreshSuiteUpdateAllButton();
        waitingForInstallerReturn = true;
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        if (!updateManager.launchApkInstaller(this, cur.downloadedApk)) {
            waitingForInstallerReturn = false;
            Toast.makeText(this, "Não foi possível abrir o instalador para " + cur.target.displayName, Toast.LENGTH_LONG).show();
            advanceSuiteUpdateQueue();
        }
    }

    private void advanceSuiteUpdateQueue() {
        if (suiteUpdateQueue.isEmpty() || suiteUpdateQueueIdx < 0) return;
        suiteUpdateQueueIdx++;
        if (suiteUpdateQueueIdx >= suiteUpdateQueue.size()) {
            int doneCount = suiteUpdateQueue.size();
            suiteUpdateQueue.clear();
            suiteUpdateQueueIdx = -1;
            waitingForInstallerReturn = false;
            rebuildUpdateAppTabs();
            renderSelectedAppReleases();
            if (tvUpdateStatus != null) {
                tvUpdateStatus.setText("🎉 Fila concluída! " + doneCount + " app(s) da suíte REGISCAR processado(s).");
                tvUpdateStatus.setTextColor(Color.parseColor("#2EE59D"));
            }
            Toast.makeText(this, "Atualização dos " + doneCount + " apps REGISCAR concluída!", Toast.LENGTH_LONG).show();
            return;
        }
        rebuildUpdateAppTabs();
        launchCurrentQueueInstaller();
    }

    private void openChangeRepoDialog() {
        final UpdateManager.AppTarget target = getSelectedUpdateTarget();
        final EditText et = makeInput("usuario/repositorio");
        et.setText(updateManager.getRepoForTarget(target));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(8));
        box.addView(et);

        new AlertDialog.Builder(this)
                .setTitle("Repositório GitHub — " + target.displayName)
                .setMessage("Informe no formato usuario/repositorio (ex: " + target.defaultRepo + "):")
                .setView(box)
                .setPositiveButton("Salvar e Verificar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        updateManager.setRepoForTarget(target, et.getText().toString());
                        cachedReleasesByApp.remove(target.id);
                        checkAllEcosystemReleases();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void checkAllEcosystemReleases() {
        if (tvUpdateStatus != null) {
            tvUpdateStatus.setText("Consultando versões no GitHub para os 5 apps (Launcher, Rádio, Player, 360 e Fone)...");
            tvUpdateStatus.setTextColor(palette.accent);
        }
        if (updatesListBox != null) updatesListBox.removeAllViews();

        final int[] remaining = new int[]{UpdateManager.ALL_TARGETS.length};
        for (int i = 0; i < UpdateManager.ALL_TARGETS.length; i++) {
            final UpdateManager.AppTarget target = UpdateManager.ALL_TARGETS[i];
            bg.execute(new Runnable() {
                @Override public void run() {
                    UpdateManager localMgr = new UpdateManager(ConfigActivity.this);
                    final List<UpdateManager.ReleaseInfo> list = localMgr.fetchReleasesForTarget(target);
                    final String err = localMgr.getLastError();
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            cachedReleasesByApp.put(target.id, list);
                            lastErrorByApp.put(target.id, err);
                            remaining[0]--;
                            if (activeTab != TAB_UPDATES) return;
                            // Auto-select first app that has an update when finishing check
                            if (remaining[0] == 0) {
                                for (int k = 0; k < UpdateManager.ALL_TARGETS.length; k++) {
                                    UpdateManager.AppTarget tk = UpdateManager.ALL_TARGETS[k];
                                    String inst = updateManager.getInstalledVersionForPackage(tk.packageName);
                                    List<UpdateManager.ReleaseInfo> rk = cachedReleasesByApp.get(tk.id);
                                    if (!inst.isEmpty() && rk != null && !rk.isEmpty() && rk.get(0).compareToInstalled > 0) {
                                        selectedUpdateTargetIdx = k;
                                        break;
                                    }
                                }
                            }
                            rebuildUpdateAppTabs();
                            renderSelectedAppReleases();
                        }
                    });
                }
            });
        }
    }

    private void renderSelectedAppReleases() {
        if (updatesListBox == null || tvUpdateStatus == null) return;
        final UpdateManager.AppTarget target = getSelectedUpdateTarget();
        List<UpdateManager.ReleaseInfo> list = cachedReleasesByApp.get(target.id);
        String err = lastErrorByApp.get(target.id);
        if (err != null && !err.isEmpty()) {
            updatesListBox.removeAllViews();
            tvUpdateStatus.setText(err);
            tvUpdateStatus.setTextColor(Color.parseColor("#FF7043"));
            return;
        }
        if (list == null) {
            tvUpdateStatus.setText("Consultando " + target.displayName + " no GitHub...");
            tvUpdateStatus.setTextColor(palette.accent);
            return;
        }
        renderReleasesList(target, list);
    }

    private void renderReleasesList(final UpdateManager.AppTarget target, List<UpdateManager.ReleaseInfo> list) {
        if (updatesListBox == null || tvUpdateStatus == null) return;
        updatesListBox.removeAllViews();

        if (list == null || list.isEmpty()) {
            tvUpdateStatus.setText("Nenhuma versão com arquivo APK encontrada para " + target.displayName + ".");
            tvUpdateStatus.setTextColor(palette.textSecondary);
            return;
        }

        String instVer = updateManager.getInstalledVersionForPackage(target.packageName);
        if (instVer.isEmpty()) {
            tvUpdateStatus.setText(target.displayName + " ainda não está instalado. Toque em 'Baixar e Instalar' na versão mais recente abaixo!");
            tvUpdateStatus.setTextColor(Color.parseColor("#FFB74D"));
        } else {
            int newerCount = 0;
            for (UpdateManager.ReleaseInfo r : list) {
                if (r.compareToInstalled > 0) newerCount++;
            }
            if (newerCount > 0) {
                tvUpdateStatus.setText(target.displayName + ": há " + newerCount + " atualização(ões) mais nova(s) disponível(is)!");
                tvUpdateStatus.setTextColor(Color.parseColor("#2EE59D"));
            } else {
                tvUpdateStatus.setText(target.displayName + " está na versão mais recente (v" + instVer
                        + "). Total de " + list.size() + " versão(ões) no GitHub:");
                tvUpdateStatus.setTextColor(palette.accent);
            }
        }

        for (final UpdateManager.ReleaseInfo rel : list) {
            boolean notInstalled = rel.targetNotInstalled;
            boolean isNewer = !notInstalled && rel.compareToInstalled > 0;
            boolean isCurrent = !notInstalled && rel.compareToInstalled == 0;

            int borderColor = (isNewer || notInstalled) ? Color.parseColor("#2EE59D")
                    : (isCurrent ? palette.accent : palette.cardStroke);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            card.setBackground(makeRounded(palette.bg, borderColor, 12, isNewer || isCurrent ? 2 : 1));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(10);
            card.setLayoutParams(clp);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout titleCol = new LinearLayout(this);
            titleCol.setOrientation(LinearLayout.VERTICAL);
            titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout tagLine = new LinearLayout(this);
            tagLine.setOrientation(LinearLayout.HORIZONTAL);
            tagLine.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(rel.tagName + "  —  " + rel.title);
            tvTitle.setTextColor(palette.textPrimary);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tvTitle.setTypeface(null, Typeface.BOLD);
            tagLine.addView(tvTitle);

            TextView badge = new TextView(this);
            if (notInstalled) {
                badge.setText(" DISPONÍVEL ");
                badge.setTextColor((palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
                badge.setBackground(makeRounded(Color.parseColor("#2EE59D"), Color.parseColor("#2EE59D"), 8, 1));
            } else if (isNewer) {
                badge.setText(" NOVA ATUALIZAÇÃO ");
                badge.setTextColor((palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
                badge.setBackground(makeRounded(Color.parseColor("#2EE59D"), Color.parseColor("#2EE59D"), 8, 1));
            } else if (isCurrent) {
                badge.setText(" INSTALADA ");
                badge.setTextColor((palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
                badge.setBackground(makeRounded(palette.accent, palette.accent, 8, 1));
            } else {
                badge.setText(" ANTERIOR ");
                badge.setTextColor(Color.parseColor("#FFB74D"));
                badge.setBackground(makeRounded(Color.parseColor("#2A2115"), Color.parseColor("#FFB74D"), 8, 1));
            }
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.leftMargin = dp(8);
            badge.setLayoutParams(bLp);
            tagLine.addView(badge);
            titleCol.addView(tagLine);

            String meta = (rel.publishedDate.isEmpty() ? "" : "Publicado em " + rel.publishedDate)
                    + (rel.apkSizeBytes > 0 ? "   •   " + UpdateManager.formatSize(rel.apkSizeBytes) : "")
                    + "   •   " + rel.apkName;
            TextView tvMeta = new TextView(this);
            tvMeta.setText(meta);
            tvMeta.setTextColor(palette.textSecondary);
            tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvMeta.setPadding(0, dp(2), 0, 0);
            titleCol.addView(tvMeta);
            top.addView(titleCol);

            String btnLabel;
            int btnBg;
            int btnFg;
            if (notInstalled) {
                btnLabel = "Baixar e Instalar";
                btnBg = Color.parseColor("#2EE59D");
                btnFg = (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14"));
            } else if (isNewer) {
                btnLabel = "Baixar e Atualizar";
                btnBg = Color.parseColor("#2EE59D");
                btnFg = (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14"));
            } else if (isCurrent) {
                btnLabel = "Reinstalar";
                btnBg = palette.btnBg;
                btnFg = palette.textPrimary;
            } else {
                btnLabel = "Voltar p/ " + rel.tagName;
                btnBg = Color.parseColor("#3B2B16");
                btnFg = Color.parseColor("#FFB74D");
            }
            Button btnAct = makeBtn(btnLabel, btnBg, btnFg);
            btnAct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(dp(168), dp(42));
            aLp.leftMargin = dp(10);
            btnAct.setLayoutParams(aLp);
            btnAct.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startDownloadAndInstall(target, rel); }
            });
            top.addView(btnAct);
            card.addView(top);

            if (rel.body != null && !rel.body.isEmpty()) {
                TextView tvNotes = new TextView(this);
                tvNotes.setText(rel.body);
                tvNotes.setTextColor(palette.textSecondary);
                tvNotes.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                tvNotes.setPadding(0, dp(8), 0, 0);
                card.addView(tvNotes);
            }

            updatesListBox.addView(card);
        }
    }

    private void startDownloadAndInstall(final UpdateManager.AppTarget target, final UpdateManager.ReleaseInfo rel) {
        if (isDownloadingUpdate) {
            Toast.makeText(this, "Aguarde o download atual terminar...", Toast.LENGTH_SHORT).show();
            return;
        }
        isDownloadingUpdate = true;
        if (pbUpdateDownload != null) {
            pbUpdateDownload.setVisibility(View.VISIBLE);
            pbUpdateDownload.setProgress(0);
        }
        if (tvUpdateStatus != null) {
            tvUpdateStatus.setText("Baixando " + rel.apkName + "...");
            tvUpdateStatus.setTextColor(palette.accent);
        }

        bg.execute(new Runnable() {
            @Override public void run() {
                final File apk = updateManager.downloadApk(rel, new UpdateManager.DownloadProgressListener() {
                    @Override
                    public void onProgress(final int percent, final long downloadedBytes, final long totalBytes) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                if (pbUpdateDownload != null && percent >= 0) {
                                    pbUpdateDownload.setProgress(percent);
                                }
                                if (tvUpdateStatus != null) {
                                    String pctTxt = (percent >= 0) ? (" " + percent + "%") : "";
                                    tvUpdateStatus.setText("Baixando " + rel.apkName + pctTxt
                                            + " (" + UpdateManager.formatSize(downloadedBytes) + ")...");
                                }
                            }
                        });
                    }
                });
                final String err = updateManager.getLastError();
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        isDownloadingUpdate = false;
                        if (pbUpdateDownload != null) pbUpdateDownload.setVisibility(View.GONE);
                        if (apk == null) {
                            if (tvUpdateStatus != null) {
                                tvUpdateStatus.setText(err.isEmpty() ? "Falha ao baixar o APK." : err);
                                tvUpdateStatus.setTextColor(Color.parseColor("#FF5252"));
                            }
                            Toast.makeText(ConfigActivity.this, "Erro no download: " + err, Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (tvUpdateStatus != null) {
                            tvUpdateStatus.setText("Download concluído em: " + apk.getAbsolutePath());
                            tvUpdateStatus.setTextColor(Color.parseColor("#2EE59D"));
                        }

                        if (!rel.targetNotInstalled && rel.compareToInstalled < 0) {
                            showDowngradeDialog(target, rel, apk);
                        } else {
                            proceedInstallApk(apk);
                        }
                    }
                });
            }
        });
    }

    private void proceedInstallApk(final File apk) {
        if (!updateManager.canInstallPackages(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Permissão para Instalar Atualizações")
                    .setMessage("Ative a opção \"Permitir desta fonte\" para o RegisCar Launcher conseguir instalar atualizações automaticamente.\n\nDepois volte e toque no botão novamente.")
                    .setPositiveButton("Abrir Permissão", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            updateManager.openUnknownSourcesSettings(ConfigActivity.this);
                        }
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }
        if (!updateManager.launchApkInstaller(this, apk)) {
            Toast.makeText(this, "APK salvo em " + apk.getAbsolutePath() + ". Instale pelo Gerenciador de Arquivos.", Toast.LENGTH_LONG).show();
        }
    }

    private void showDowngradeDialog(final UpdateManager.AppTarget target, final UpdateManager.ReleaseInfo rel, final File apk) {
        new AlertDialog.Builder(this)
                .setTitle("Voltar " + target.displayName + " para " + rel.tagName)
                .setMessage("O arquivo " + apk.getName() + " foi baixado em:\n"
                        + apk.getAbsolutePath() + "\n\n"
                        + "Por segurança do Android, para voltar a uma versão mais antiga:\n"
                        + "1) Desinstale a versão atual de " + target.displayName + " (seus dados em " + target.dataDirHint + " continuam 100% salvos!)\n"
                        + "2) Abra a pasta Download no Gerenciador de Arquivos e toque em " + apk.getName() + ".\n\n"
                        + "O que deseja fazer agora?")
                .setPositiveButton("Desinstalar Versão Atual", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        updateManager.launchUninstallPackage(ConfigActivity.this, target.packageName);
                    }
                })
                .setNeutralButton("Tentar Instalar Direto", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        proceedInstallApk(apk);
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void runCreateBackupZip() {
        Toast.makeText(this, "Gerando backup completo (.zip)...", Toast.LENGTH_SHORT).show();
        bg.execute(new Runnable() {
            @Override public void run() {
                final BackupManager.BackupResult res = backupManager.createFullBackup();
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        new AlertDialog.Builder(ConfigActivity.this)
                                .setTitle(res.ok ? "Backup Completo Criado!" : "Erro no Backup")
                                .setMessage(res.message + (res.ok ? "\n\nGuarde este arquivo .zip no pendrive ou nuvem para restaurar tudo em 1 toque se resetar a central." : ""))
                                .setPositiveButton("OK", null)
                                .show();
                    }
                });
            }
        });
    }

    private void openRestoreBackupDialog() {
        final List<File> backups = backupManager.listAvailableBackups();
        String[] labels = new String[backups.size() + 1];
        SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("pt", "BR"));
        for (int i = 0; i < backups.size(); i++) {
            File f = backups.get(i);
            labels[i] = f.getName() + "  (" + UpdateManager.formatSize(f.length()) + " • " + df.format(new Date(f.lastModified())) + ")";
        }
        labels[backups.size()] = "Procurar arquivo .zip no Armazenamento / Pendrive...";

        new AlertDialog.Builder(this)
                .setTitle("Restaurar Backup RegisCar (.zip)")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == backups.size()) {
                            try {
                                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                                i.setType("application/zip");
                                i.addCategory(Intent.CATEGORY_OPENABLE);
                                startActivityForResult(Intent.createChooser(i, "Escolher Backup (.zip)"), REQ_RESTORE_BACKUP);
                            } catch (Exception e) {
                                Toast.makeText(ConfigActivity.this, "Coloque o backup .zip na pasta /sdcard/Download/", Toast.LENGTH_LONG).show();
                            }
                            return;
                        }
                        final File chosen = backups.get(which);
                        new AlertDialog.Builder(ConfigActivity.this)
                                .setTitle("Confirmar Restauração")
                                .setMessage("Restaurar todos os dados, carros, abastecimentos, revisões, estações/logos do rádio e atalhos do dock a partir de:\n" + chosen.getName() + "?")
                                .setPositiveButton("Restaurar Agora", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d2, int w2) {
                                        bg.execute(new Runnable() {
                                            @Override public void run() {
                                                final BackupManager.BackupResult res = backupManager.restoreBackupFromFile(chosen);
                                                uiHandler.post(new Runnable() {
                                                    @Override public void run() {
                                                        Toast.makeText(ConfigActivity.this, res.message, Toast.LENGTH_LONG).show();
                                                        if (res.ok) {
                                                            buildShell();
                                                            selectTab(TAB_SYSTEM);
                                                        }
                                                    }
                                                });
                                            }
                                        });
                                    }
                                })
                                .setNegativeButton("Cancelar", null)
                                .show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_DRIVER_PHOTO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            final String targetProfId = !TextUtils.isEmpty(pendingDriverPhotoProfileId)
                    ? pendingDriverPhotoProfileId : driverProfileManager.getActiveProfileId();
            bg.execute(new Runnable() {
                @Override public void run() {
                    final boolean ok = driverProfileManager.saveDriverPhotoFromUri(targetProfId, uri);
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(ConfigActivity.this,
                                    ok ? "Foto do motorista salva com sucesso!" : "Não foi possível carregar a foto escolhida.",
                                    Toast.LENGTH_SHORT).show();
                            selectTab(TAB_DRIVER_PROFILE);
                        }
                    });
                }
            });
            return;
        }
        if (requestCode == REQ_RESTORE_BACKUP && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            Toast.makeText(this, "Restaurando backup selecionado...", Toast.LENGTH_SHORT).show();
            bg.execute(new Runnable() {
                @Override public void run() {
                    final BackupManager.BackupResult res = backupManager.restoreBackupFromUri(uri);
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(ConfigActivity.this, res.message, Toast.LENGTH_LONG).show();
                            if (res.ok) {
                                buildShell();
                                selectTab(TAB_SYSTEM);
                            }
                        }
                    });
                }
            });
            return;
        }
        if (requestCode == REQ_PICK_WALLPAPER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            bg.execute(new Runnable() {
                @Override public void run() {
                    boolean ok = false;
                    InputStream in = null;
                    FileOutputStream fos = null;
                    try {
                        File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
                        if (!dir.exists()) dir.mkdirs();
                        File dst = new File(dir, "wallpaper.jpg");
                        in = getContentResolver().openInputStream(uri);
                        if (in != null) {
                            fos = new FileOutputStream(dst);
                            byte[] buf = new byte[16384];
                            int r;
                            while ((r = in.read(buf)) != -1) fos.write(buf, 0, r);
                            fos.flush();
                            ok = true;
                        }
                    } catch (Exception ignored) {
                    } finally {
                        try { if (in != null) in.close(); } catch (Exception ignored) {}
                        try { if (fos != null) fos.close(); } catch (Exception ignored) {}
                    }
                    final boolean saved = ok;
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            if (saved) {
                                themeConfig.setWallpaperPreset("custom");
                                driverProfileManager.saveCurrentStateToActiveProfile();
                                Toast.makeText(ConfigActivity.this, "Papel de parede salvo e aplicado no perfil!", Toast.LENGTH_SHORT).show();
                                selectTab(TAB_DRIVER_PROFILE);
                            } else {
                                Toast.makeText(ConfigActivity.this, "Erro ao copiar imagem selecionada", Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                }
            });
        }
    }

    // =========================================================================
    // TAB 8: SUGGESTIONS, CAR REQUESTS & SUPPORTERS (PIX)
    // =========================================================================
    private void buildCommunityTab(LinearLayout body) {
        body.addView(makePageHeader("Dicas, Sugestões & Apoiadores",
                "Envie ideias de melhorias, peça novos carros para a garagem ou apoie o projeto REGISCAR via PIX."));

        final String pixPayload = CommunityManager.buildStaticPixBrCode();

        // ---------------------------------------------------------------------
        // CARD 0: LISTA DE INSTALAÇÕES REGISTRADAS NO GITHUB (MOTORISTA + VEÍCULO)
        // ---------------------------------------------------------------------
        buildInstallationsCommunityCard(body);

        // ---------------------------------------------------------------------
        // CARD 1: APOIADORES & DOAÇÃO PIX
        // ---------------------------------------------------------------------
        LinearLayout pixCard = new LinearLayout(this);
        pixCard.setOrientation(LinearLayout.VERTICAL);
        pixCard.setPadding(dp(14), dp(12), dp(14), dp(14));
        pixCard.setBackground(makeRounded(palette.bg, palette.accent, 14, 1));
        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pcLp.topMargin = dp(12);
        pixCard.setLayoutParams(pcLp);

        TextView pixHdr = new TextView(this);
        pixHdr.setText("❤ APOIE O PROJETO REGISCAR (PIX)");
        pixHdr.setTextColor(palette.accent);
        pixHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        pixHdr.setTypeface(null, Typeface.BOLD);
        pixCard.addView(pixHdr);

        TextView pixIntro = new TextView(this);
        pixIntro.setText("O REGISCAR é gratuito e de código aberto. Fique à vontade para contribuir com qualquer valor — você pode doar de forma anônima ou registrar apenas o seu nome no Mural de Apoiadores!");
        pixIntro.setTextColor(palette.textSecondary);
        pixIntro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        pixIntro.setPadding(0, dp(3), 0, dp(10));
        pixCard.addView(pixIntro);

        // Two-column PIX row: Left = crisp scannable QR Code, Right = PIX details & Copy buttons
        LinearLayout pixRow = new LinearLayout(this);
        pixRow.setOrientation(LinearLayout.HORIZONTAL);
        pixRow.setGravity(Gravity.CENTER_VERTICAL);
        pixCard.addView(pixRow);

        LinearLayout qrBox = new LinearLayout(this);
        qrBox.setOrientation(LinearLayout.VERTICAL);
        qrBox.setGravity(Gravity.CENTER_HORIZONTAL);
        qrBox.setPadding(dp(8), dp(8), dp(8), dp(6));
        qrBox.setBackground(makeRounded(Color.WHITE, palette.accent, 12, 2));
        LinearLayout.LayoutParams qbLp = new LinearLayout.LayoutParams(dp(186), ViewGroup.LayoutParams.WRAP_CONTENT);
        qbLp.rightMargin = dp(14);
        qrBox.setLayoutParams(qbLp);

        ImageView ivPixQr = new ImageView(this);
        ivPixQr.setLayoutParams(new LinearLayout.LayoutParams(dp(168), dp(168)));
        ivPixQr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap pixQrBmp = QrCodeGenerator.generateQrBitmap(pixPayload, 420);
        if (pixQrBmp != null) ivPixQr.setImageBitmap(pixQrBmp);
        qrBox.addView(ivPixQr);

        TextView tvQrCap = new TextView(this);
        tvQrCap.setText("Escaneie no App do Banco");
        tvQrCap.setTextColor(Color.parseColor("#111827"));
        tvQrCap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvQrCap.setTypeface(null, Typeface.BOLD);
        tvQrCap.setGravity(Gravity.CENTER);
        tvQrCap.setPadding(0, dp(4), 0, 0);
        qrBox.addView(tvQrCap);
        pixRow.addView(qrBox);

        LinearLayout pixInfo = new LinearLayout(this);
        pixInfo.setOrientation(LinearLayout.VERTICAL);
        pixInfo.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvPixDetails = new TextView(this);
        tvPixDetails.setText(
                "Chave PIX (Celular):  " + CommunityManager.PIX_KEY_DISPLAY + "\n"
                + "Favorecido:  " + CommunityManager.PIX_BENEFICIARY_DISPLAY + "\n"
                + "Instituição:  " + CommunityManager.PIX_BANK_DISPLAY + "\n"
                + "Doação Anônima:  100% liberada — basta escanear o QR Code!"
        );
        tvPixDetails.setTextColor(palette.textPrimary);
        tvPixDetails.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvPixDetails.setLineSpacing(dp(4), 1f);
        pixInfo.addView(tvPixDetails);

        LinearLayout copyRow = new LinearLayout(this);
        copyRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        crLp.topMargin = dp(10);
        copyRow.setLayoutParams(crLp);

        Button btnCopyKey = makeBtn("Copiar Chave PIX", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        btnCopyKey.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btnCopyKey.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        btnCopyKey.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                copyToClipboard("Chave PIX REGISCAR", CommunityManager.PIX_KEY_EMV);
                Toast.makeText(ConfigActivity.this, "Chave PIX copiada: " + CommunityManager.PIX_KEY_DISPLAY, Toast.LENGTH_SHORT).show();
            }
        });
        copyRow.addView(btnCopyKey);

        Button btnCopyCode = makeBtn("Copiar PIX Copia e Cola", palette.btnBg, palette.accent2);
        btnCopyCode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.1f);
        ccLp.leftMargin = dp(8);
        btnCopyCode.setLayoutParams(ccLp);
        btnCopyCode.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                copyToClipboard("PIX Copia e Cola REGISCAR", pixPayload);
                Toast.makeText(ConfigActivity.this, "Código PIX Copia e Cola copiado!", Toast.LENGTH_SHORT).show();
            }
        });
        copyRow.addView(btnCopyCode);
        pixInfo.addView(copyRow);

        // Register supporter name row (ONLY name is stored publicly!)
        TextView tvRegLbl = new TextView(this);
        tvRegLbl.setText("Fez uma doação e quer seu nome na Lista de Apoiadores? (Somente o nome será exibido)");
        tvRegLbl.setTextColor(palette.textSecondary);
        tvRegLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvRegLbl.setPadding(0, dp(10), 0, dp(4));
        pixInfo.addView(tvRegLbl);

        LinearLayout regSupRow = new LinearLayout(this);
        regSupRow.setOrientation(LinearLayout.HORIZONTAL);
        regSupRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText etSupName = makeInput("Seu nome (deixe em branco se preferir anônimo)");
        etSupName.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 1f));
        regSupRow.addView(etSupName);

        final Button btnRegSup = makeBtn("Registrar Apoio", Color.parseColor("#2EE59D"), Color.parseColor("#0A0E14"));
        btnRegSup.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(dp(140), dp(40));
        rsLp.leftMargin = dp(8);
        btnRegSup.setLayoutParams(rsLp);
        regSupRow.addView(btnRegSup);
        pixInfo.addView(regSupRow);
        pixRow.addView(pixInfo);

        // Supporters Wall (shows ONLY supporter names!)
        LinearLayout wallHdrRow = new LinearLayout(this);
        wallHdrRow.setOrientation(LinearLayout.HORIZONTAL);
        wallHdrRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams whLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        whLp.topMargin = dp(12);
        wallHdrRow.setLayoutParams(whLp);

        TextView tvWallHdr = new TextView(this);
        tvWallHdr.setText("MURAL DE APOIADORES (SOMENTE NOMES)");
        tvWallHdr.setTextColor(palette.accent2);
        tvWallHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvWallHdr.setTypeface(null, Typeface.BOLD);
        tvWallHdr.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        wallHdrRow.addView(tvWallHdr);

        Button btnRefreshSup = makeBtn("↻ Atualizar Lista", palette.btnBg, palette.textPrimary);
        btnRefreshSup.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        btnRefreshSup.setLayoutParams(new LinearLayout.LayoutParams(dp(120), dp(30)));
        wallHdrRow.addView(btnRefreshSup);
        pixCard.addView(wallHdrRow);

        final LinearLayout supportersBox = new LinearLayout(this);
        supportersBox.setOrientation(LinearLayout.VERTICAL);
        supportersBox.setPadding(0, dp(6), 0, 0);
        pixCard.addView(supportersBox);

        final Runnable loadSupportersTask = new Runnable() {
            @Override public void run() {
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final List<CommunityManager.Supporter> list = communityManager.loadSupporters(true);
                        uiHandler.post(new Runnable() {
                            @Override public void run() { renderSupportersWall(supportersBox, list); }
                        });
                    }
                });
            }
        };
        // Instant local/cache render first, then refresh from GitHub
        renderSupportersWall(supportersBox, communityManager.loadSupporters(false));
        loadSupportersTask.run();

        btnRefreshSup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(ConfigActivity.this, "Atualizando lista de apoiadores do GitHub...", Toast.LENGTH_SHORT).show();
                loadSupportersTask.run();
            }
        });

        btnRegSup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String nm = etSupName.getText().toString().trim();
                if (nm.isEmpty()) {
                    Toast.makeText(ConfigActivity.this, "Doação anônima agradecida! Informe um nome se quiser aparecer no mural.", Toast.LENGTH_LONG).show();
                    return;
                }
                btnRegSup.setEnabled(false);
                btnRegSup.setText("Registrando...");
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final CommunityManager.SubmitResult res = communityManager.registerSupporter(nm);
                        final List<CommunityManager.Supporter> updated = communityManager.loadSupporters(false);
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                btnRegSup.setEnabled(true);
                                btnRegSup.setText("Registrar Apoio");
                                etSupName.setText("");
                                renderSupportersWall(supportersBox, updated);
                                showSubmissionResultDialog("Apoiador Registrado!", res);
                            }
                        });
                    }
                });
            }
        });

        body.addView(pixCard);

        // ---------------------------------------------------------------------
        // CARD 2: DICAS & SUGESTÕES DE MELHORIAS
        // ---------------------------------------------------------------------
        LinearLayout sugCard = new LinearLayout(this);
        sugCard.setOrientation(LinearLayout.VERTICAL);
        sugCard.setPadding(dp(14), dp(12), dp(14), dp(14));
        sugCard.setBackground(makeRounded(palette.bg, palette.cardStroke, 14, 1));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.topMargin = dp(12);
        sugCard.setLayoutParams(scLp);

        TextView sugHdr = new TextView(this);
        sugHdr.setText("💡 DICAS & SUGESTÕES DE MELHORIA");
        sugHdr.setTextColor(palette.accent);
        sugHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sugHdr.setTypeface(null, Typeface.BOLD);
        sugCard.addView(sugHdr);

        TextView sugSub = new TextView(this);
        sugSub.setText("Conte qual funcionalidade você gostaria de ver no REGISCAR! Enviado para " + CommunityManager.TARGET_EMAIL + " e opcionalmente gravado no GitHub.");
        sugSub.setTextColor(palette.textSecondary);
        sugSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sugSub.setPadding(0, dp(2), 0, dp(6));
        sugCard.addView(sugSub);

        final EditText etSugName = makeInput("Seu Nome");
        final EditText etSugEmail = makeInput("Seu E-mail (opcional)");
        etSugEmail.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        sugCard.addView(makeFormPair("Nome", etSugName, "E-mail", etSugEmail));

        final EditText etSugWhats = makeInput("Ex: (62) 99999-9999 (opcional)");
        etSugWhats.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout whatsBox = makeLabeledField("WhatsApp (opcional)", etSugWhats);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = dp(8);
        whatsBox.setLayoutParams(wlp);
        sugCard.addView(whatsBox);

        final EditText etSugDesc = makeInput("Descreva sua dica, sugestão ou nova funcionalidade que deseja...");
        etSugDesc.setSingleLine(false);
        etSugDesc.setMinLines(3);
        etSugDesc.setMaxLines(5);
        etSugDesc.setGravity(Gravity.TOP | Gravity.START);
        etSugDesc.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)));
        LinearLayout descBox = makeLabeledField("Descrição da Sugestão / Funcionalidade Desejada", etSugDesc);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(8);
        descBox.setLayoutParams(dlp);
        sugCard.addView(descBox);

        LinearLayout sugBtnRow = new LinearLayout(this);
        sugBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        sbLp.topMargin = dp(10);
        sugBtnRow.setLayoutParams(sbLp);

        final Button btnSendSug = makeBtn("Enviar Sugestão (E-mail)", palette.accent, (palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14")));
        btnSendSug.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f));
        sugBtnRow.addView(btnSendSug);

        Button btnSugGhQr = makeBtn("Gravar no GitHub (QR Celular)", palette.btnBg, palette.accent2);
        LinearLayout.LayoutParams sqLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        sqLp.leftMargin = dp(8);
        btnSugGhQr.setLayoutParams(sqLp);
        sugBtnRow.addView(btnSugGhQr);
        sugCard.addView(sugBtnRow);

        btnSendSug.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String nm = etSugName.getText().toString().trim();
                final String em = etSugEmail.getText().toString().trim();
                final String wh = etSugWhats.getText().toString().trim();
                final String ds = etSugDesc.getText().toString().trim();
                if (ds.isEmpty()) {
                    Toast.makeText(ConfigActivity.this, "Descreva sua dica ou sugestão antes de enviar!", Toast.LENGTH_SHORT).show();
                    return;
                }
                btnSendSug.setEnabled(false);
                btnSendSug.setText("Enviando...");
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final CommunityManager.SubmitResult res = communityManager.submitSuggestion(nm, em, wh, ds);
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                btnSendSug.setEnabled(true);
                                btnSendSug.setText("Enviar Sugestão (E-mail)");
                                if (res.emailed || res.savedLocally) etSugDesc.setText("");
                                showSubmissionResultDialog("Sugestão Recebida!", res);
                            }
                        });
                    }
                });
            }
        });

        btnSugGhQr.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String nm = etSugName.getText().toString().trim();
                String ds = etSugDesc.getText().toString().trim();
                if (ds.isEmpty()) {
                    Toast.makeText(ConfigActivity.this, "Digite sua sugestão primeiro para gerar o QR Code do GitHub!", Toast.LENGTH_SHORT).show();
                    return;
                }
                String title = "[Sugestão] " + (ds.length() > 50 ? ds.substring(0, 50) + "..." : ds);
                String bodyTxt = "Nome: " + (nm.isEmpty() ? "Anônimo" : nm) + "\nSugestão: " + ds;
                String url = CommunityManager.buildGitHubIssueUrl("sugestao", title, bodyTxt);
                showGitHubQrDialog("Gravar Sugestão no GitHub",
                        "Escaneie no celular e toque em \"Submit new issue\" — o GitHub salvará automaticamente no arquivo community/sugestoes.json!",
                        url);
            }
        });
        body.addView(sugCard);

        // ---------------------------------------------------------------------
        // CARD 3: SOLICITAR CRIAÇÃO DE NOVO CARRO NA GARAGEM
        // ---------------------------------------------------------------------
        LinearLayout carReqCard = new LinearLayout(this);
        carReqCard.setOrientation(LinearLayout.VERTICAL);
        carReqCard.setPadding(dp(14), dp(12), dp(14), dp(14));
        carReqCard.setBackground(makeRounded(palette.bg, palette.cardStroke, 14, 1));
        LinearLayout.LayoutParams crCardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crCardLp.topMargin = dp(12);
        crCardLp.bottomMargin = dp(14);
        carReqCard.setLayoutParams(crCardLp);

        TextView carReqHdr = new TextView(this);
        carReqHdr.setText("🚗 SOLICITAR CRIAÇÃO DE NOVO CARRO");
        carReqHdr.setTextColor(Color.parseColor("#2EE59D"));
        carReqHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        carReqHdr.setTypeface(null, Typeface.BOLD);
        carReqCard.addView(carReqHdr);

        TextView carReqSub = new TextView(this);
        carReqSub.setText("Informe Marca, Modelo, Ano de fabricação e Cor do seu veículo para adicionarmos à Garagem Oficial (enviado para " + CommunityManager.TARGET_EMAIL + " e GitHub).");
        carReqSub.setTextColor(palette.textSecondary);
        carReqSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        carReqSub.setPadding(0, dp(2), 0, dp(6));
        carReqCard.addView(carReqSub);

        final EditText etCarBrand = makeInput("Ex: Honda, Kia, Fiat, Toyota...");
        final EditText etCarModel = makeInput("Ex: Fit, Sportage, Corolla...");
        carReqCard.addView(makeFormPair("Marca", etCarBrand, "Modelo", etCarModel));

        final EditText etCarYear = makeNumberInput("Ex: 2015", false);
        final EditText etCarColor = makeInput("Ex: Grafite, Prata, Cinza, Preto...");
        carReqCard.addView(makeFormPair("Ano de Fabricação", etCarYear, "Cor", etCarColor));

        final EditText etCarUser = makeInput("Seu Nome (opcional)");
        final EditText etCarContact = makeInput("E-mail ou WhatsApp (opcional)");
        carReqCard.addView(makeFormPair("Seu Nome (opcional)", etCarUser, "Contato (opcional)", etCarContact));

        LinearLayout carBtnRow = new LinearLayout(this);
        carBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        cbLp.topMargin = dp(10);
        carBtnRow.setLayoutParams(cbLp);

        final Button btnSendCar = makeBtn("Solicitar Carro (E-mail)", Color.parseColor("#2EE59D"), Color.parseColor("#0A0E14"));
        btnSendCar.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f));
        carBtnRow.addView(btnSendCar);

        Button btnCarGhQr = makeBtn("Gravar no GitHub (QR Celular)", palette.btnBg, palette.accent2);
        LinearLayout.LayoutParams cqLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        cqLp.leftMargin = dp(8);
        btnCarGhQr.setLayoutParams(cqLp);
        carBtnRow.addView(btnCarGhQr);
        carReqCard.addView(carBtnRow);

        btnSendCar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String br = etCarBrand.getText().toString().trim();
                final String mo = etCarModel.getText().toString().trim();
                final String yr = etCarYear.getText().toString().trim();
                final String cl = etCarColor.getText().toString().trim();
                final String us = etCarUser.getText().toString().trim();
                final String ct = etCarContact.getText().toString().trim();
                if (br.isEmpty() || mo.isEmpty()) {
                    Toast.makeText(ConfigActivity.this, "Informe pelo menos a Marca e o Modelo do carro!", Toast.LENGTH_SHORT).show();
                    return;
                }
                btnSendCar.setEnabled(false);
                btnSendCar.setText("Enviando pedido...");
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final CommunityManager.SubmitResult res = communityManager.submitCarRequest(br, mo, yr, cl, us, ct);
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                btnSendCar.setEnabled(true);
                                btnSendCar.setText("Solicitar Carro (E-mail)");
                                if (res.emailed || res.savedLocally) {
                                    etCarBrand.setText("");
                                    etCarModel.setText("");
                                    etCarYear.setText("");
                                    etCarColor.setText("");
                                }
                                showSubmissionResultDialog("Pedido de Carro Enviado!", res);
                            }
                        });
                    }
                });
            }
        });

        btnCarGhQr.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String br = etCarBrand.getText().toString().trim();
                String mo = etCarModel.getText().toString().trim();
                String yr = etCarYear.getText().toString().trim();
                String cl = etCarColor.getText().toString().trim();
                String us = etCarUser.getText().toString().trim();
                if (br.isEmpty() || mo.isEmpty()) {
                    Toast.makeText(ConfigActivity.this, "Informe Marca e Modelo primeiro para gerar o QR Code!", Toast.LENGTH_SHORT).show();
                    return;
                }
                String title = "[Carro] " + br + " " + mo + " " + yr + " " + cl;
                String bodyTxt = "Marca: " + br + "\nModelo: " + mo + "\nAno: " + yr + "\nCor: " + cl
                        + "\nNome: " + (us.isEmpty() ? "Anônimo" : us);
                String url = CommunityManager.buildGitHubIssueUrl("pedido-carro", title, bodyTxt);
                showGitHubQrDialog("Gravar Pedido de Carro no GitHub",
                        "Escaneie no celular e confirme o envio — o GitHub salvará automaticamente em community/pedidos_carros.json!",
                        url);
            }
        });
        body.addView(carReqCard);
    }

    private void renderSupportersWall(LinearLayout container, List<CommunityManager.Supporter> list) {
        if (container == null) return;
        container.removeAllViews();
        if (list == null || list.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("Seja o primeiro apoiador no mural!");
            tv.setTextColor(palette.textSecondary);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            container.addView(tv);
            return;
        }
        int cols = 3;
        for (int i = 0; i < list.size(); i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(6);
            row.setLayoutParams(rlp);
            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                if (idx >= list.size()) {
                    View sp = new View(this);
                    sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                    row.addView(sp);
                    continue;
                }
                CommunityManager.Supporter s = list.get(idx);
                TextView chip = new TextView(this);
                chip.setText("★  " + s.name);
                chip.setTextColor(palette.textPrimary);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                chip.setTypeface(null, Typeface.BOLD);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setPadding(dp(10), dp(7), dp(10), dp(7));
                chip.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 10, 1));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) clp.leftMargin = dp(6);
                chip.setLayoutParams(clp);
                row.addView(chip);
            }
            container.addView(row);
        }
    }

    private void showSubmissionResultDialog(String title, final CommunityManager.SubmitResult res) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(res.message + "\n\nDeseja também escanear um QR Code no celular para gravar automaticamente no repositório GitHub?")
                .setPositiveButton("OK", null);
        if (!TextUtils.isEmpty(res.githubIssueUrl)) {
            b.setNeutralButton("QR Code p/ GitHub", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    showGitHubQrDialog("Sincronizar com GitHub",
                            "Escaneie este QR Code com seu celular e toque em \"Submit new issue\" para gravar direto nos arquivos do GitHub!",
                            res.githubIssueUrl);
                }
            });
        }
        b.show();
    }

    private void showGitHubQrDialog(String title, String subtitle, final String url) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(14));
        root.setBackgroundColor(palette.cardBg);

        TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextColor(palette.textSecondary);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvSub.setGravity(Gravity.CENTER);
        tvSub.setPadding(0, 0, 0, dp(12));
        root.addView(tvSub);

        LinearLayout qrWrap = new LinearLayout(this);
        qrWrap.setGravity(Gravity.CENTER);
        qrWrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        qrWrap.setPadding(dp(10), dp(10), dp(10), dp(10));
        qrWrap.setBackground(makeRounded(Color.WHITE, palette.accent, 12, 2));
        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(230), dp(230)));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap qr = QrCodeGenerator.generateQrBitmap(url, 480);
        if (qr != null) iv.setImageBitmap(qr);
        qrWrap.addView(iv);
        root.addView(qrWrap);

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(root)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Abrir no Navegador", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                        } catch (Exception e) {
                            Toast.makeText(ConfigActivity.this, "Escaneie o QR Code pelo celular!", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .show();
    }

    private void openCarRequestDialog(String prefillModel, String prefillYear) {
        ScrollView sv = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(14), dp(18), dp(14));
        form.setBackgroundColor(palette.cardBg);
        sv.addView(form);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("Informe os dados do veículo para criarmos na Garagem Oficial do REGISCAR (enviado para " + CommunityManager.TARGET_EMAIL + " e opcionalmente GitHub):");
        tvInfo.setTextColor(palette.textSecondary);
        tvInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvInfo.setPadding(0, 0, 0, dp(8));
        form.addView(tvInfo);

        String guessBrand = "";
        String guessModel = prefillModel == null ? "" : prefillModel.trim();
        if (guessModel.contains(" ")) {
            int sp = guessModel.indexOf(' ');
            guessBrand = guessModel.substring(0, sp).trim();
            guessModel = guessModel.substring(sp + 1).trim();
        }

        final EditText etBrand = makeInput("Ex: Honda, Kia, Toyota, VW...");
        etBrand.setText(guessBrand);
        final EditText etModel = makeInput("Ex: Fit, Sportage, Civic...");
        etModel.setText(guessModel);
        form.addView(makeFormPair("Marca *", etBrand, "Modelo *", etModel));

        final EditText etYear = makeNumberInput("Ex: 2015", false);
        etYear.setText(prefillYear == null ? "" : prefillYear.trim());
        final EditText etColor = makeInput("Ex: Cinza Grafite, Prata, Preto...");
        form.addView(makeFormPair("Ano de Fabricação *", etYear, "Cor *", etColor));

        final EditText etName = makeInput("Seu Nome (opcional)");
        final EditText etContact = makeInput("E-mail ou WhatsApp (opcional)");
        form.addView(makeFormPair("Seu Nome", etName, "E-mail ou WhatsApp", etContact));

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Solicitar Criação de Carro")
                .setView(sv)
                .setPositiveButton("Enviar Pedido", null)
                .setNegativeButton("Cancelar", null)
                .create();
        dlg.show();

        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String br = etBrand.getText().toString().trim();
                final String mo = etModel.getText().toString().trim();
                final String yr = etYear.getText().toString().trim();
                final String cl = etColor.getText().toString().trim();
                final String nm = etName.getText().toString().trim();
                final String ct = etContact.getText().toString().trim();
                if (br.isEmpty() || mo.isEmpty()) {
                    Toast.makeText(ConfigActivity.this, "Informe Marca e Modelo do carro!", Toast.LENGTH_SHORT).show();
                    return;
                }
                dlg.dismiss();
                Toast.makeText(ConfigActivity.this, "Enviando pedido do carro " + br + " " + mo + "...", Toast.LENGTH_SHORT).show();
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final CommunityManager.SubmitResult res = communityManager.submitCarRequest(br, mo, yr, cl, nm, ct);
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                showSubmissionResultDialog("Pedido de Carro Enviado!", res);
                            }
                        });
                    }
                });
            }
        });
    }

    private void openCarColorPickerDialog(final CarCatalog.CarModel car) {
        final List<CarPaintRecolorer.CarColorOption> colors = CarPaintRecolorer.getColorOptions();
        final String[] chosenColorId = new String[]{ carCatalog.getCarColorId(car) };

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.setBackgroundColor(palette.cardBg);

        // Left: Live preview of selected car with chosen automotive paint!
        LinearLayout leftPrev = new LinearLayout(this);
        leftPrev.setOrientation(LinearLayout.VERTICAL);
        leftPrev.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lpLeft = new LinearLayout.LayoutParams(dp(230), ViewGroup.LayoutParams.WRAP_CONTENT);
        lpLeft.rightMargin = dp(14);
        leftPrev.setLayoutParams(lpLeft);

        final ImageView ivPrev = new ImageView(this);
        ivPrev.setLayoutParams(new LinearLayout.LayoutParams(dp(220), dp(220)));
        ivPrev.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivPrev.setBackground(makeRounded(palette.bg, palette.accent, 12, 2));
        Bitmap initialBmp = carCatalog.loadBitmapWithColor(car, 340, chosenColorId[0]);
        if (initialBmp != null) ivPrev.setImageBitmap(initialBmp);
        leftPrev.addView(ivPrev);

        final TextView tvPrevColor = new TextView(this);
        tvPrevColor.setText(car.name + "\nCor: " + CarPaintRecolorer.getColorById(chosenColorId[0]).name);
        tvPrevColor.setTextColor(palette.textPrimary);
        tvPrevColor.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvPrevColor.setTypeface(null, Typeface.BOLD);
        tvPrevColor.setGravity(Gravity.CENTER);
        tvPrevColor.setPadding(0, dp(8), 0, 0);
        leftPrev.addView(tvPrevColor);
        root.addView(leftPrev);

        // Right: Scrollable grid of popular automotive colors
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(0, dp(290), 1f));
        final LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(grid);
        root.addView(sv);

        final Runnable[] renderSwatches = new Runnable[1];
        renderSwatches[0] = new Runnable() {
            @Override public void run() {
                grid.removeAllViews();
                int cols = 2;
                for (int i = 0; i < colors.size(); i += cols) {
                    LinearLayout row = new LinearLayout(ConfigActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = dp(6);
                    row.setLayoutParams(rlp);
                    for (int c = 0; c < cols; c++) {
                        int idx = i + c;
                        if (idx >= colors.size()) {
                            View sp = new View(ConfigActivity.this);
                            sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                            row.addView(sp);
                            continue;
                        }
                        final CarPaintRecolorer.CarColorOption opt = colors.get(idx);
                        boolean active = opt.id.equalsIgnoreCase(chosenColorId[0]);

                        LinearLayout tile = new LinearLayout(ConfigActivity.this);
                        tile.setOrientation(LinearLayout.HORIZONTAL);
                        tile.setGravity(Gravity.CENTER_VERTICAL);
                        tile.setPadding(dp(8), dp(8), dp(8), dp(8));
                        tile.setBackground(makeRounded(
                                active ? palette.btnBg : palette.bg,
                                active ? palette.accent : palette.cardStroke,
                                10, active ? 2 : 1));
                        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                        if (c > 0) tlp.leftMargin = dp(6);
                        tile.setLayoutParams(tlp);

                        View dot = new View(ConfigActivity.this);
                        GradientDrawable dg = new GradientDrawable();
                        dg.setShape(GradientDrawable.OVAL);
                        dg.setColor(opt.swatchColor);
                        dg.setStroke(dp(1), Color.WHITE);
                        dot.setBackground(dg);
                        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(20), dp(20));
                        dlp.rightMargin = dp(8);
                        dot.setLayoutParams(dlp);
                        tile.addView(dot);

                        TextView lbl = new TextView(ConfigActivity.this);
                        lbl.setText(opt.name);
                        lbl.setTextColor(active ? palette.accent : palette.textPrimary);
                        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                        lbl.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
                        lbl.setSingleLine(true);
                        lbl.setEllipsize(TextUtils.TruncateAt.END);
                        tile.addView(lbl);

                        tile.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                chosenColorId[0] = opt.id;
                                tvPrevColor.setText(car.name + "\nCor: " + opt.name);
                                renderSwatches[0].run();
                                bg.execute(new Runnable() {
                                    @Override public void run() {
                                        final Bitmap preview = carCatalog.loadBitmapWithColor(car, 340, opt.id);
                                        uiHandler.post(new Runnable() {
                                            @Override public void run() {
                                                if (preview != null) ivPrev.setImageBitmap(preview);
                                            }
                                        });
                                    }
                                });
                            }
                        });
                        row.addView(tile);
                    }
                    grid.addView(row);
                }
            }
        };
        renderSwatches[0].run();

        new AlertDialog.Builder(this)
                .setTitle("Escolher Cor — " + car.name)
                .setView(root)
                .setPositiveButton("Aplicar Cor & Usar na Home", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        carCatalog.setCarColorId(car.id, chosenColorId[0]);
                        carCatalog.setSelectedCarId(car.id);
                        Toast.makeText(ConfigActivity.this,
                                car.name + " atualizado para " + CarPaintRecolorer.getColorById(chosenColorId[0]).name + "!",
                                Toast.LENGTH_SHORT).show();
                        selectTab(TAB_GARAGE);
                    }
                })
                .setNeutralButton("Só Salvar Cor", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        carCatalog.setCarColorId(car.id, chosenColorId[0]);
                        Toast.makeText(ConfigActivity.this,
                                "Cor salva: " + CarPaintRecolorer.getColorById(chosenColorId[0]).name,
                                Toast.LENGTH_SHORT).show();
                        selectTab(TAB_GARAGE);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private double[] readBestLastGps() {
        if (trackerManager != null) {
            double[] best = trackerManager.resolveBestGps();
            return new double[]{best[0], best[1]};
        }
        try {
            android.location.LocationManager lm = (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                android.location.Location loc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
                if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER);
                if (loc != null) return new double[]{loc.getLatitude(), loc.getLongitude()};
            }
        } catch (Exception ignored) {}
        return new double[]{0.0, 0.0};
    }

    private void copyToClipboard(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
            }
        } catch (Exception ignored) {}
    }

    // ---- UI HELPERS ----
    private LinearLayout makePageHeader(String title, String subtitle) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(palette.textPrimary);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setTypeface(null, Typeface.BOLD);
        h.addView(t);
        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextColor(palette.textSecondary);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        s.setPadding(0, dp(2), 0, 0);
        h.addView(s);
        return h;
    }

    private LinearLayout makeKpiBox(String label, String val, String sub, int valColor, boolean marginLeft) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.setBackground(makeRounded(palette.bg, palette.cardStroke, 12, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (marginLeft) lp.leftMargin = dp(8);
        b.setLayoutParams(lp);

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(palette.textSecondary);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        l.setTypeface(null, Typeface.BOLD);
        b.addView(l);

        TextView v = new TextView(this);
        v.setText(val);
        v.setTextColor(valColor);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        v.setTypeface(null, Typeface.BOLD);
        v.setPadding(0, dp(3), 0, dp(2));
        b.addView(v);

        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(palette.textSecondary);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        b.addView(s);
        return b;
    }

    private LinearLayout makeFormPair(String l1, View v1, String l2, View v2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(8);
        row.setLayoutParams(rlp);

        LinearLayout left = makeLabeledField(l1, v1);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(left);

        LinearLayout right = makeLabeledField(l2, v2);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rightLp.leftMargin = dp(10);
        right.setLayoutParams(rightLp);
        row.addView(right);
        return row;
    }

    private LinearLayout makeLabeledField(String label, View field) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setPadding(0, 0, 0, dp(4));
        ll.addView(tv);
        ll.addView(field);
        return ll;
    }

    private EditText makeInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#6B7B94"));
        et.setTextColor(palette.textPrimary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        et.setSingleLine(true);
        et.setPadding(dp(14), dp(10), dp(14), dp(10));
        et.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 12, 1));
        et.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        return et;
    }

    private EditText makeNumberInput(String hint, boolean decimal) {
        EditText et = makeInput(hint);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        return et;
    }

    private Button makeBtn(String text, int bgColor, int fgColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fgColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(null, Typeface.BOLD);
        b.setMinimumHeight(dp(50));
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        b.setBackground(makeRounded(bgColor, palette.cardStroke, 12, 1));
        return b;
    }

    private GradientDrawable makeRounded(int fillColor, int strokeColor, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), strokeColor);
        return gd;
    }

    private double parseDoubleSafe(String s, double def) {
        if (TextUtils.isEmpty(s)) return def;
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (Exception e) {
            return def;
        }
    }

    private void showValetPinSetupDialog(final boolean activateAfterSave) {
        final boolean hasExisting = valetManager != null && valetManager.hasPin();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(8));

        final EditText etCur = new EditText(this);
        if (hasExisting) {
            etCur.setHint("Senha atual de manobrista");
            etCur.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            box.addView(etCur);
        }

        final EditText etNew = new EditText(this);
        etNew.setHint("Nova senha numérica (4 a 8 dígitos)");
        etNew.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        box.addView(etNew);

        final EditText etConf = new EditText(this);
        etConf.setHint("Confirmar nova senha");
        etConf.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        box.addView(etConf);

        new AlertDialog.Builder(this)
                .setTitle(hasExisting ? "Alterar Senha de Manobrista" : "Definir Senha de Manobrista")
                .setMessage("Escolha uma senha numérica fácil para você lembrar. Ela será exigida para desbloquear a central.")
                .setView(box)
                .setPositiveButton("Salvar Senha", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (valetManager == null) return;
                        if (hasExisting && !valetManager.verifyPin(etCur.getText().toString())) {
                            Toast.makeText(ConfigActivity.this, "Senha atual incorreta!", Toast.LENGTH_LONG).show();
                            return;
                        }
                        String p1 = ValetModeManager.sanitizePin(etNew.getText().toString());
                        String p2 = ValetModeManager.sanitizePin(etConf.getText().toString());
                        if (p1.length() < 4 || p1.length() > 8) {
                            Toast.makeText(ConfigActivity.this, "A senha deve ter entre 4 e 8 números.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!p1.equals(p2)) {
                            Toast.makeText(ConfigActivity.this, "As senhas não conferem. Tente novamente.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        valetManager.setPin(p1);
                        Toast.makeText(ConfigActivity.this, "Senha de Manobrista salva com sucesso!", Toast.LENGTH_SHORT).show();
                        if (activateAfterSave) {
                            confirmAndActivateValetFromConfig();
                        } else {
                            selectTab(TAB_SYSTEM);
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showRemoveValetPinDialog() {
        final EditText etCur = new EditText(this);
        etCur.setHint("Digite a senha atual para remover");
        etCur.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(dp(20), dp(12), dp(20), dp(8));
        wrap.addView(etCur, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle("Remover Senha de Manobrista")
                .setView(wrap)
                .setPositiveButton("Remover", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (valetManager == null) return;
                        if (!valetManager.verifyPin(etCur.getText().toString())) {
                            Toast.makeText(ConfigActivity.this, "Senha atual incorreta!", Toast.LENGTH_LONG).show();
                            return;
                        }
                        valetManager.clearPin();
                        Toast.makeText(ConfigActivity.this, "Senha de Manobrista removida.", Toast.LENGTH_SHORT).show();
                        selectTab(TAB_SYSTEM);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void confirmAndActivateValetFromConfig() {
        new AlertDialog.Builder(this)
                .setTitle("Ativar Modo Manobrista?")
                .setMessage("A central será bloqueada imediatamente.\n\n• Apps, rádio, música, volume e configurações ficam bloqueados.\n• Apenas a Câmera de Ré / 360 continua permitida para manobras.\n• Somente sua senha PIN libera a central novamente.")
                .setPositiveButton("BLOQUEAR AGORA", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (valetManager != null && valetManager.activate()) {
                            Toast.makeText(ConfigActivity.this, "Modo Manobrista ATIVADO!", Toast.LENGTH_SHORT).show();
                            finish();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void buildAndroidOnlyAudioCard(LinearLayout body) {
        final android.content.SharedPreferences sp = getSharedPreferences("regiscar_audio_fix", MODE_PRIVATE);
        final boolean enabled = sp.getBoolean("disable_radio_bg", false);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 14, 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        card.setLayoutParams(clp);

        TextView tHdr = new TextView(this);
        tHdr.setText("🔇 Modo Somente Áudio Android (Correção de Corte de Áudio / Bancada)");
        tHdr.setTextColor(palette.textPrimary);
        tHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tHdr.setTypeface(null, Typeface.BOLD);
        card.addView(tHdr);

        TextView tDesc = new TextView(this);
        tDesc.setText("Desativa a conexão em segundo plano com o serviço de Rádio FM da central e trava o amplificador no áudio Android (MP3, Spotify, YouTube). Use apenas em centrais de bancada sem antena FM ou com chip de rádio com defeito que corta o som a cada 2 segundos.");
        tDesc.setTextColor(palette.textSecondary);
        tDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tDesc.setPadding(0, dp(4), 0, dp(8));
        card.addView(tDesc);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        Button bToggle = makeBtn(
                enabled ? "✓ ATIVADO (Rádio FM em 2º plano bloqueado)" : "○ DESATIVADO (Padrão normal com Rádio FM)",
                enabled ? Color.parseColor("#0F2D24") : palette.btnBg,
                enabled ? Color.parseColor("#2EE59D") : palette.textPrimary);
        bToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        bToggle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f));
        bToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !sp.getBoolean("disable_radio_bg", false);
                sp.edit().putBoolean("disable_radio_bg", next).apply();
                if (next) {
                    try {
                        Intent src = new Intent("com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE");
                        src.putExtra("extra_source_id", (byte) 0);
                        sendBroadcast(src);
                        Intent unm = new Intent("com.nwd.action.ACTION_SET_MUTE");
                        unm.putExtra("extra_mute", false);
                        sendBroadcast(unm);
                    } catch (Throwable ignored) {}
                }
                Toast.makeText(ConfigActivity.this,
                        next ? "Modo Somente Áudio Android ATIVADO! Reinicie ou volte à Home." : "Modo normal com Rádio FM restaurado.",
                        Toast.LENGTH_LONG).show();
                selectTab(TAB_SYSTEM);
            }
        });
        row.addView(bToggle);

        Button bLog = makeBtn("🩺 Diagnóstico Áudio", Color.parseColor("#1B3152"), Color.parseColor("#7DD3FC"));
        bLog.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.8f);
        llp.leftMargin = dp(8);
        bLog.setLayoutParams(llp);
        bLog.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                StringBuilder sb = new StringBuilder();
                try {
                    Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-t", "120"});
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
                    String line;
                    while ((line = br.readLine()) != null) {
                        String low = line.toLowerCase(Locale.US);
                        if (low.contains("audio") || low.contains("radio") || low.contains("nwd") || low.contains("mute") || low.contains("focus")) {
                            sb.append(line).append("\n");
                        }
                    }
                    br.close();
                } catch (Throwable t) {
                    sb.append("Erro ao ler logcat: ").append(t.getMessage());
                }
                if (sb.length() == 0) sb.append("Nenhum evento recente de áudio/rádio no buffer do app.");
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("🩺 Log Recente de Áudio / Rádio")
                        .setMessage(sb.toString())
                        .setPositiveButton("Fechar", null)
                        .show();
            }
        });
        row.addView(bLog);

        card.addView(row);
        body.addView(card);
    }

    private void buildDefaultLauncherCard(LinearLayout body, boolean compact) {
        boolean isRegisDefault = isRegisCarDefaultLauncher();
        String curDefLabel = getCurrentDefaultLauncherLabel();
        int onAccentText = palette.isLight ? Color.WHITE : Color.parseColor("#0A0E14");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(makeRounded(palette.bg, isRegisDefault ? Color.parseColor("#2EE59D") : palette.accent, 12, 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        if (compact) clp.bottomMargin = dp(4);
        card.setLayoutParams(clp);

        TextView hdr = new TextView(this);
        hdr.setText("TEMA PADRÃO DA CENTRAL (REGISCAR LAUNCHER OU TEMA DO SISTEMA)");
        hdr.setTextColor(isRegisDefault ? Color.parseColor("#2EE59D") : palette.accent);
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hdr.setTypeface(null, Typeface.BOLD);
        card.addView(hdr);

        HeadUnitPlatformDetector.PlatformInfo plat = HeadUnitPlatformDetector.detect(this);
        TextView sub = new TextView(this);
        sub.setText((isRegisDefault
                ? "✓ REGISCAR Launcher está definida como Tema Padrão da central."
                : "○ Tema padrão atual da central: " + curDefLabel + ".")
                + "\n⚙ Plataforma detectada: " + plat.displayName
                + "\n💡 " + plat.summaryHeadline);
        sub.setTextColor(palette.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setPadding(0, dp(3), 0, dp(8));
        card.addView(sub);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        Button bSetRegis = makeBtn(
                isRegisDefault ? "✓ REGISCAR Padrão" : "★ Definir REGISCAR",
                isRegisDefault ? Color.parseColor("#0F2D24") : palette.accent,
                isRegisDefault ? Color.parseColor("#2EE59D") : onAccentText);
        bSetRegis.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bSetRegis.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.1f));
        bSetRegis.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openDefaultLauncherSelector(true);
            }
        });

        Button bSetSys = makeBtn("↩ Tema Original", palette.btnBg, Color.parseColor("#FFB74D"));
        bSetSys.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f);
        slp.leftMargin = dp(6);
        bSetSys.setLayoutParams(slp);
        bSetSys.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openDefaultLauncherSelector(false);
            }
        });

        Button bCarSet = makeBtn("⚙ Config. " + plat.shortName, palette.btnBg, palette.textPrimary);
        bCarSet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.95f);
        vlp.leftMargin = dp(6);
        bCarSet.setLayoutParams(vlp);
        bCarSet.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                HeadUnitPlatformDetector.openHeadUnitCarSettings(ConfigActivity.this,
                        HeadUnitPlatformDetector.detect(ConfigActivity.this));
            }
        });

        Button bWizard = makeBtn("🧭 Assistente", Color.parseColor("#1B3152"), Color.parseColor("#00D2FF"));
        bWizard.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        wlp.leftMargin = dp(6);
        bWizard.setLayoutParams(wlp);
        bWizard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(ConfigActivity.this, OnboardingWizardActivity.class));
                } catch (Throwable ignored) {}
            }
        });

        row.addView(bSetRegis);
        row.addView(bSetSys);
        row.addView(bCarSet);
        row.addView(bWizard);
        card.addView(row);

        if (!compact) {
            Button bUninstall = makeBtn("🗑 Desinstalar REGISCAR Launcher (Voltar ao Tema Original e Remover App)",
                    Color.parseColor("#2D1518"), Color.parseColor("#FCA5A5"));
            bUninstall.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
            ulp.topMargin = dp(8);
            bUninstall.setLayoutParams(ulp);
            bUninstall.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(ConfigActivity.this)
                            .setTitle("🗑 Desinstalar REGISCAR Launcher")
                            .setMessage("Para desinstalar com segurança, primeiro certifique-se de que o Tema Original da central está selecionado.\n\nDeseja abrir a desinstalação do REGISCAR Launcher agora?")
                            .setPositiveButton("Desinstalar Agora", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    try { stopService(new Intent(ConfigActivity.this, FloatingNavBarService.class)); } catch (Throwable ignored) {}
                                    try { getPackageManager().clearPackagePreferredActivities(getPackageName()); } catch (Throwable ignored) {}
                                    try {
                                        HeadUnitPlatformDetector.PlatformInfo p = HeadUnitPlatformDetector.detect(ConfigActivity.this);
                                        if (HeadUnitPlatformDetector.ID_NWD.equals(p.id)) {
                                            HeadUnitPlatformDetector.applyNwdDefaultLauncherProp(HeadUnitPlatformDetector.NWD_FACTORY_LAUNCHER_PKG);
                                        }
                                    } catch (Throwable ignored) {}
                                    try {
                                        Intent del = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName()));
                                        del.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                        startActivity(del);
                                    } catch (Throwable t) {
                                        try {
                                            Intent info = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:" + getPackageName()));
                                            info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                            startActivity(info);
                                        } catch (Throwable ignored) {}
                                    }
                                }
                            })
                            .setNeutralButton("Voltar Tema Original Primeiro", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    openDefaultLauncherSelector(false);
                                }
                            })
                            .setNegativeButton("Cancelar", null)
                            .show();
                }
            });
            card.addView(bUninstall);
        }
        body.addView(card);
    }

    private boolean isRegisCarDefaultLauncher() {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
        } catch (Exception e) {
            return false;
        }
    }

    private String getCurrentDefaultLauncherLabel() {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null) {
                if ("android".equals(ri.activityInfo.packageName)) return "Nenhum definido (perguntar sempre)";
                CharSequence lbl = ri.loadLabel(getPackageManager());
                return lbl != null ? lbl.toString() : ri.activityInfo.packageName;
            }
        } catch (Exception ignored) {}
        return "Tema do Sistema";
    }

    private void openDefaultLauncherSelector(final boolean wantRegisCar) {
        String msg = wantRegisCar
                ? "Na tela que vai abrir, escolha 'RegisCar Launcher' como App de Início / Tema Padrão (ou selecione em Configurações do Veículo → Tema da Central)."
                : "Na tela que vai abrir, selecione o Launcher / Tema Original da central para voltar ao tema do sistema (ou altere em Configurações do Veículo).";
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        // 1. Try Android native Home / Default Launcher settings first
        try {
            Intent homeSet = new Intent(Settings.ACTION_HOME_SETTINGS);
            homeSet.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(homeSet);
            return;
        } catch (Exception ignored) {}
        // 2. Fallback: Manage Default Apps settings
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                Intent defApps = new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS);
                defApps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(defApps);
                return;
            }
        } catch (Exception ignored) {}
        // 3. Fallback: Open head-unit original Car Settings app
        openOriginalCarSettingsApp();
    }

    private void openOriginalCarSettingsApp() {
        String[] carSettingPkgs = new String[]{
                "com.android.car.setting",
                "com.nwd.carsetting",
                "com.nwd.settings",
                "com.tw.carsetting",
                "com.syu.settings",
                "com.ts.MainUI"
        };
        if (appRegistry != null && appRegistry.launchPackage(carSettingPkgs)) {
            Toast.makeText(this, "Abrindo Configurações do Veículo da central...", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível abrir as Configurações do Sistema.", Toast.LENGTH_SHORT).show();
        }
    }

    private void buildDriverProfilesSection(LinearLayout body, final int onAccentText) {
        TextView tProf = new TextView(this);
        tProf.setText("PERFIS DE MOTORISTA EM 1 TOQUE (NOME, FOTO E PREFERÊNCIAS)");
        tProf.setTextColor(Color.parseColor("#2EE59D"));
        tProf.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tProf.setTypeface(null, Typeface.BOLD);
        tProf.setPadding(0, dp(16), 0, dp(6));
        body.addView(tProf);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(12));
        card.setBackground(makeRounded(palette.bg, Color.parseColor("#2EE59D"), 12, 1));

        final DriverProfileManager.DriverProfile active = driverProfileManager.getActiveProfile();
        List<DriverProfileManager.DriverProfile> allProfiles = driverProfileManager.getAllProfiles();

        // Active driver header with circular photo + name + summary
        LinearLayout activeRow = new LinearLayout(this);
        activeRow.setOrientation(LinearLayout.HORIZONTAL);
        activeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arlp.bottomMargin = dp(10);
        activeRow.setLayoutParams(arlp);

        Bitmap avatarBmp = driverProfileManager.loadDriverPhotoCircular(active, dp(56));
        if (avatarBmp != null) {
            ImageView ivAv = new ImageView(this);
            ivAv.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
            ivAv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ivAv.setImageBitmap(avatarBmp);
            ivAv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openEditDriverProfileDialog(active, false); }
            });
            activeRow.addView(ivAv);
        } else {
            TextView tvAv = new TextView(this);
            tvAv.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
            tvAv.setGravity(Gravity.CENTER);
            tvAv.setText("👤");
            tvAv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            tvAv.setBackground(makeRounded(palette.cardBg, Color.parseColor("#2EE59D"), 28, 2));
            tvAv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openEditDriverProfileDialog(active, false); }
            });
            activeRow.addView(tvAv);
        }

        LinearLayout activeTxt = new LinearLayout(this);
        activeTxt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        atlp.leftMargin = dp(12);
        activeTxt.setLayoutParams(atlp);

        TextView tvName = new TextView(this);
        tvName.setText("Perfil Ativo: " + active.name);
        tvName.setTextColor(Color.parseColor("#2EE59D"));
        tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvName.setTypeface(null, Typeface.BOLD);
        activeTxt.addView(tvName);

        TextView tvMeta = new TextView(this);
        tvMeta.setText(driverProfileManager.describeProfile(active));
        tvMeta.setTextColor(palette.textSecondary);
        tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        activeTxt.addView(tvMeta);
        activeRow.addView(activeTxt);
        card.addView(activeRow);

        // 1-tap horizontal profile chips
        HorizontalScrollView profScroll = new HorizontalScrollView(this);
        profScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout profRow = new LinearLayout(this);
        profRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < allProfiles.size(); i++) {
            final DriverProfileManager.DriverProfile prof = allProfiles.get(i);
            boolean isAct = prof.id.equals(active.id);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(10), dp(7), dp(12), dp(7));
            chip.setBackground(makeRounded(
                    isAct ? Color.parseColor("#2EE59D") : palette.btnBg,
                    isAct ? Color.parseColor("#2EE59D") : palette.cardStroke, 12, 1));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) clp.leftMargin = dp(8);
            chip.setLayoutParams(clp);

            Bitmap miniAv = driverProfileManager.loadDriverPhotoCircular(prof, dp(24));
            if (miniAv != null) {
                ImageView ivM = new ImageView(this);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(24), dp(24));
                mlp.rightMargin = dp(6);
                ivM.setLayoutParams(mlp);
                ivM.setImageBitmap(miniAv);
                chip.addView(ivM);
            }

            TextView tvChip = new TextView(this);
            tvChip.setText((miniAv == null ? "👤 " : "") + prof.name);
            tvChip.setTextColor(isAct ? Color.parseColor("#0A0E14") : palette.textPrimary);
            tvChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvChip.setTypeface(null, Typeface.BOLD);
            chip.addView(tvChip);

            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    driverProfileManager.switchToProfile(prof.id);
                    Toast.makeText(ConfigActivity.this, "Perfil ativado: " + prof.name, Toast.LENGTH_SHORT).show();
                    buildShell();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            profRow.addView(chip);
        }
        profScroll.addView(profRow);
        card.addView(profScroll);

        // Management action buttons
        LinearLayout actBtns = new LinearLayout(this);
        actBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        ablp.topMargin = dp(10);
        actBtns.setLayoutParams(ablp);

        Button bEdit = makeBtn("✎ Nome / Foto", palette.btnBg, palette.accent);
        bEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bEdit.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bEdit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openEditDriverProfileDialog(active, false); }
        });

        Button bNew = makeBtn("+ Novo Motorista", palette.accent, onAccentText);
        bNew.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams bnlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.15f);
        bnlp.leftMargin = dp(6);
        bNew.setLayoutParams(bnlp);
        bNew.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openEditDriverProfileDialog(null, true); }
        });

        Button bSaveCur = makeBtn("💾 Salvar Atual", palette.btnBg, Color.parseColor("#2EE59D"));
        bSaveCur.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams bslp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        bslp.leftMargin = dp(6);
        bSaveCur.setLayoutParams(bslp);
        bSaveCur.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                driverProfileManager.saveCurrentStateToActiveProfile();
                Toast.makeText(ConfigActivity.this, "Preferências salvas no perfil \"" + active.name + "\"!", Toast.LENGTH_SHORT).show();
                selectTab(TAB_DRIVER_PROFILE);
            }
        });

        actBtns.addView(bEdit);
        actBtns.addView(bNew);
        actBtns.addView(bSaveCur);
        if (allProfiles.size() > 1) {
            Button bDel = makeBtn("✕", Color.parseColor("#2A1519"), Color.parseColor("#FF6B6B"));
            bDel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            LinearLayout.LayoutParams bdlp = new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT);
            bdlp.leftMargin = dp(6);
            bDel.setLayoutParams(bdlp);
            bDel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(ConfigActivity.this)
                            .setTitle("Excluir Perfil \"" + active.name + "\"?")
                            .setMessage("Deseja excluir este perfil de motorista?")
                            .setPositiveButton("Excluir", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    driverProfileManager.deleteProfile(active.id);
                                    buildShell();
                                    selectTab(TAB_DRIVER_PROFILE);
                                }
                            })
                            .setNegativeButton("Cancelar", null)
                            .show();
                }
            });
            actBtns.addView(bDel);
        }
        card.addView(actBtns);
        body.addView(card);
    }

    private void openEditDriverProfileDialog(final DriverProfileManager.DriverProfile existing, final boolean isNew) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(12), dp(18), dp(10));
        box.setBackgroundColor(palette.cardBg);

        final EditText etName = makeInput("Nome do Motorista (ex: Ricardo, Maria, Estrada)");
        if (!isNew && existing != null) etName.setText(existing.name);
        box.addView(makeLabeledField("Nome do Motorista *", etName));

        if (!isNew && existing != null) {
            LinearLayout photoRow = new LinearLayout(this);
            photoRow.setOrientation(LinearLayout.HORIZONTAL);
            photoRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prlp.topMargin = dp(12);
            photoRow.setLayoutParams(prlp);

            Bitmap curPhoto = driverProfileManager.loadDriverPhotoCircular(existing, dp(60));
            if (curPhoto != null) {
                ImageView iv = new ImageView(this);
                iv.setLayoutParams(new LinearLayout.LayoutParams(dp(60), dp(60)));
                iv.setImageBitmap(curPhoto);
                photoRow.addView(iv);
            } else {
                TextView ph = new TextView(this);
                ph.setLayoutParams(new LinearLayout.LayoutParams(dp(60), dp(60)));
                ph.setGravity(Gravity.CENTER);
                ph.setText("👤");
                ph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
                ph.setBackground(makeRounded(palette.bg, palette.accent, 30, 1));
                photoRow.addView(ph);
            }

            Button bPickPhoto = makeBtn("📁 Escolher Foto (Interno / SD / Pendrive)", palette.btnBg, palette.accent);
            bPickPhoto.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams pplp = new LinearLayout.LayoutParams(0, dp(42), 1f);
            pplp.leftMargin = dp(10);
            bPickPhoto.setLayoutParams(pplp);
            photoRow.addView(bPickPhoto);

            final AlertDialog[] dlgHolder = new AlertDialog[1];
            bPickPhoto.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String typed = etName.getText().toString().trim();
                    if (!typed.isEmpty()) driverProfileManager.renameProfile(existing.id, typed);
                    pendingDriverPhotoProfileId = existing.id;
                    if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                    launchDriverPhotoPicker();
                }
            });
            box.addView(photoRow);

            if (curPhoto != null) {
                Button bClearPh = makeBtn("Remover Foto", Color.parseColor("#2A1519"), Color.parseColor("#FF6B6B"));
                bClearPh.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
                clp.topMargin = dp(8);
                bClearPh.setLayoutParams(clp);
                bClearPh.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        driverProfileManager.clearDriverPhoto(existing.id);
                        if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                        selectTab(TAB_DRIVER_PROFILE);
                    }
                });
                box.addView(bClearPh);
            }

            dlgHolder[0] = new AlertDialog.Builder(this)
                    .setTitle("Cadastro do Motorista — Nome e Foto")
                    .setView(box)
                    .setPositiveButton("Salvar Motorista", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            String nm = etName.getText().toString().trim();
                            if (!nm.isEmpty()) {
                                driverProfileManager.renameProfile(existing.id, nm);
                                syncInstallationRecordAsync(false);
                                Toast.makeText(ConfigActivity.this, "Motorista atualizado: " + nm, Toast.LENGTH_SHORT).show();
                                selectTab(TAB_DRIVER_PROFILE);
                            }
                        }
                    })
                    .setNegativeButton("Cancelar", null)
                    .create();
            dlgHolder[0].show();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("+ Novo Perfil de Motorista")
                    .setMessage("O novo perfil copiará suas configurações atuais (carro, tema, cores, fontes e dock) e você poderá escolher a foto (Interno / SD / Pendrive) em seguida.")
                    .setView(box)
                    .setPositiveButton("Criar & Escolher Foto", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            String nm = etName.getText().toString().trim();
                            if (nm.isEmpty()) nm = "Novo Motorista";
                            DriverProfileManager.DriverProfile created = driverProfileManager.createProfileFromCurrent(nm);
                            pendingDriverPhotoProfileId = created.id;
                            syncInstallationRecordAsync(false);
                            launchDriverPhotoPicker();
                        }
                    })
                    .setNeutralButton("Só Criar", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            String nm = etName.getText().toString().trim();
                            if (nm.isEmpty()) nm = "Novo Motorista";
                            driverProfileManager.createProfileFromCurrent(nm);
                            syncInstallationRecordAsync(false);
                            Toast.makeText(ConfigActivity.this, "Perfil criado: " + nm, Toast.LENGTH_SHORT).show();
                            selectTab(TAB_DRIVER_PROFILE);
                        }
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
        }
    }

    private void launchDriverPhotoPicker() {
        final String targetProfId = !TextUtils.isEmpty(pendingDriverPhotoProfileId)
                ? pendingDriverPhotoProfileId : driverProfileManager.getActiveProfileId();
        new DeviceImageBrowserDialog(this, "Foto do Motorista — Interno / SD / Pendrive",
                new DeviceImageBrowserDialog.OnImageSelectedListener() {
                    @Override public void onImagePicked(final Bitmap bitmap, File sourceFile) {
                        bg.execute(new Runnable() {
                            @Override public void run() {
                                final boolean ok = driverProfileManager.saveDriverPhotoBitmap(targetProfId, bitmap);
                                uiHandler.post(new Runnable() {
                                    @Override public void run() {
                                        Toast.makeText(ConfigActivity.this,
                                                ok ? "Foto do motorista salva com sucesso!" : "Não foi possível salvar a foto.",
                                                Toast.LENGTH_SHORT).show();
                                        selectTab(TAB_DRIVER_PROFILE);
                                    }
                                });
                            }
                        });
                    }

                    @Override public void onRequestSystemGallery() {
                        try {
                            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                            pick.addCategory(Intent.CATEGORY_OPENABLE);
                            pick.setType("image/*");
                            startActivityForResult(Intent.createChooser(pick, "Escolher Foto do Motorista"), REQ_PICK_DRIVER_PHOTO);
                        } catch (Exception e) {
                            Toast.makeText(ConfigActivity.this, "Galeria nativa indisponível nesta central — use o navegador de pastas acima.", Toast.LENGTH_LONG).show();
                        }
                    }
                }).show();
    }

    private void launchWallpaperImageBrowser() {
        new DeviceImageBrowserDialog(this, "Papel de Parede — Interno / SD / Pendrive",
                new DeviceImageBrowserDialog.OnImageSelectedListener() {
                    @Override public void onImagePicked(final Bitmap bitmap, final File sourceFile) {
                        bg.execute(new Runnable() {
                            @Override public void run() {
                                boolean ok = false;
                                FileOutputStream fos = null;
                                try {
                                    File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
                                    if (!dir.exists()) dir.mkdirs();
                                    File dst = new File(dir, "wallpaper.jpg");
                                    fos = new FileOutputStream(dst);
                                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos);
                                    fos.flush();
                                    ok = true;
                                } catch (Exception ignored) {
                                } finally {
                                    try { if (fos != null) fos.close(); } catch (Exception ignored) {}
                                }
                                final boolean saved = ok;
                                uiHandler.post(new Runnable() {
                                    @Override public void run() {
                                        if (saved) {
                                            themeConfig.setWallpaperPreset("custom");
                                            driverProfileManager.saveCurrentStateToActiveProfile();
                                            Toast.makeText(ConfigActivity.this, "Papel de parede salvo no perfil!", Toast.LENGTH_SHORT).show();
                                            selectTab(TAB_DRIVER_PROFILE);
                                        } else {
                                            Toast.makeText(ConfigActivity.this, "Erro ao salvar papel de parede.", Toast.LENGTH_SHORT).show();
                                        }
                                    }
                                });
                            }
                        });
                    }

                    @Override public void onRequestSystemGallery() {
                        try {
                            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                            i.setType("image/*");
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            startActivityForResult(Intent.createChooser(i, "Escolher Papel de Parede"), REQ_PICK_WALLPAPER);
                        } catch (Exception e) {
                            Toast.makeText(ConfigActivity.this, "Galeria nativa indisponível — use o navegador de pastas.", Toast.LENGTH_LONG).show();
                        }
                    }
                }).show();
    }

    private void buildFontStylesSection(LinearLayout body, final int onAccentText) {
        TextView tFont = new TextView(this);
        tFont.setText("FONTES, TAMANHOS PERCENTUAIS, CORES E ESTILOS PERSONALIZADOS");
        tFont.setTextColor(palette.accent);
        tFont.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tFont.setTypeface(null, Typeface.BOLD);
        tFont.setPadding(0, dp(16), 0, dp(6));
        body.addView(tFont);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(12));
        card.setBackground(makeRounded(palette.bg, palette.accent, 12, 1));

        // 1. Live Preview Card
        LinearLayout prevBox = new LinearLayout(this);
        prevBox.setOrientation(LinearLayout.HORIZONTAL);
        prevBox.setGravity(Gravity.CENTER_VERTICAL);
        prevBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        prevBox.setBackground(makeRounded(palette.cardBg, palette.cardStroke, 10, 1));
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pblp.bottomMargin = dp(10);
        prevBox.setLayoutParams(pblp);

        LinearLayout prevIconCol = new LinearLayout(this);
        prevIconCol.setOrientation(LinearLayout.VERTICAL);
        prevIconCol.setGravity(Gravity.CENTER);
        prevIconCol.setPadding(dp(6), dp(4), dp(12), dp(4));
        TextView prevIcGlyph = new TextView(this);
        prevIcGlyph.setText("📻");
        prevIcGlyph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        FontStyleManager.markPreserveColor(prevIcGlyph);
        prevIconCol.addView(prevIcGlyph);
        TextView prevIcLbl = new TextView(this);
        prevIcLbl.setText("Rádio FM");
        prevIcLbl.setTextColor(palette.textPrimary);
        prevIcLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        FontStyleManager.markAsIconLabel(prevIcLbl);
        prevIconCol.addView(prevIcLbl);
        prevBox.addView(prevIconCol);

        LinearLayout prevInfoCol = new LinearLayout(this);
        prevInfoCol.setOrientation(LinearLayout.VERTICAL);
        prevInfoCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView prevInfo1 = new TextView(this);
        prevInfo1.setText("Prévia: 106.7 MHz • 80 km/h");
        prevInfo1.setTextColor(palette.textPrimary);
        prevInfo1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        prevInfo1.setTypeface(null, Typeface.BOLD);
        prevInfoCol.addView(prevInfo1);

        TextView prevInfo2 = new TextView(this);
        prevInfo2.setText("Estilo: " + fontStyleManager.getActiveStyleName()
                + "  •  Info: " + fontStyleManager.getInfoScalePct() + "%"
                + "  •  Ícones: " + fontStyleManager.getIconScalePct() + "%");
        prevInfo2.setTextColor(palette.textSecondary);
        prevInfo2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        prevInfoCol.addView(prevInfo2);
        prevBox.addView(prevInfoCol);
        card.addView(prevBox);

        // 2. Ready-to-use + User Custom Styles row
        TextView lblSty = new TextView(this);
        lblSty.setText("Estilos Prontos & Meus Estilos (1 toque para aplicar • segure um estilo seu para apagar):");
        lblSty.setTextColor(palette.textSecondary);
        lblSty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        lblSty.setPadding(0, 0, 0, dp(6));
        card.addView(lblSty);

        HorizontalScrollView styScroll = new HorizontalScrollView(this);
        styScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout styRow = new LinearLayout(this);
        styRow.setOrientation(LinearLayout.HORIZONTAL);
        String curStyName = fontStyleManager.getActiveStyleName();
        List<FontStyleManager.TypographyStyle> allStyles = fontStyleManager.getAllStyles();
        for (int i = 0; i < allStyles.size(); i++) {
            final FontStyleManager.TypographyStyle st = allStyles.get(i);
            boolean sel = st.name.equalsIgnoreCase(curStyName);
            Button bSt = makeBtn((st.isCustom ? "★ " : "") + st.name,
                    sel ? palette.accent : palette.btnBg,
                    sel ? onAccentText : palette.textPrimary);
            bSt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            bSt.setPadding(dp(10), dp(4), dp(10), dp(4));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            if (i > 0) slp.leftMargin = dp(6);
            bSt.setLayoutParams(slp);
            bSt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    fontStyleManager.applyStyle(st);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    Toast.makeText(ConfigActivity.this, "Estilo aplicado ao perfil: " + st.name, Toast.LENGTH_SHORT).show();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            if (st.isCustom) {
                bSt.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        new AlertDialog.Builder(ConfigActivity.this)
                                .setTitle("Excluir Estilo \"" + st.name + "\"?")
                                .setPositiveButton("Excluir", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        fontStyleManager.deleteCustomStyle(st.id);
                                        selectTab(TAB_DRIVER_PROFILE);
                                    }
                                })
                                .setNegativeButton("Cancelar", null)
                                .show();
                        return true;
                    }
                });
            }
            styRow.addView(bSt);
        }

        Button bSaveStyle = makeBtn("+ Salvar Meu Estilo", Color.parseColor("#0F2D24"), Color.parseColor("#2EE59D"));
        bSaveStyle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bSaveStyle.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams sdlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        sdlp.leftMargin = dp(8);
        bSaveStyle.setLayoutParams(sdlp);
        bSaveStyle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final EditText et = makeInput("Nome do estilo (ex: Sem Óculos, Dia Forte, Meu Estilo)");
                LinearLayout wrap = new LinearLayout(ConfigActivity.this);
                wrap.setPadding(dp(18), dp(12), dp(18), dp(8));
                wrap.addView(et);
                new AlertDialog.Builder(ConfigActivity.this)
                        .setTitle("Criar Novo Estilo de Fonte")
                        .setMessage("Salva a fonte, cor e percentuais atuais como um estilo rápido:")
                        .setView(wrap)
                        .setPositiveButton("Salvar Estilo", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                String nm = et.getText().toString().trim();
                                if (nm.isEmpty()) nm = "Meu Estilo";
                                fontStyleManager.saveCurrentAsCustomStyle(nm);
                                driverProfileManager.saveCurrentStateToActiveProfile();
                                Toast.makeText(ConfigActivity.this, "Estilo salvo no perfil: " + nm, Toast.LENGTH_SHORT).show();
                                selectTab(TAB_DRIVER_PROFILE);
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        styRow.addView(bSaveStyle);
        styScroll.addView(styRow);
        card.addView(styScroll);

        // 3. Percentage scale for Information texts
        card.addView(buildScaleControlRow(
                "Tamanho das Fontes de Informações: " + fontStyleManager.getInfoScalePct() + "%",
                fontStyleManager.getInfoScalePct(), true, onAccentText));

        // 4. Percentage scale for Icon labels
        card.addView(buildScaleControlRow(
                "Tamanho das Fontes nos Ícones (Dock / Apps / Rádio): " + fontStyleManager.getIconScalePct() + "%",
                fontStyleManager.getIconScalePct(), false, onAccentText));

        // 5. Font Family selector
        TextView lblFam = new TextView(this);
        lblFam.setText("Tipo de Fonte:");
        lblFam.setTextColor(palette.textSecondary);
        lblFam.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        lblFam.setPadding(0, dp(10), 0, dp(5));
        card.addView(lblFam);

        HorizontalScrollView famScroll = new HorizontalScrollView(this);
        famScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout famRow = new LinearLayout(this);
        famRow.setOrientation(LinearLayout.HORIZONTAL);
        String curFam = fontStyleManager.getFontFamily();
        for (int i = 0; i < FontStyleManager.FONT_OPTIONS.length; i++) {
            final FontStyleManager.FontOption fo = FontStyleManager.FONT_OPTIONS[i];
            boolean sel = fo.id.equals(curFam);
            Button b = makeBtn(fo.label, sel ? palette.accent : palette.btnBg, sel ? onAccentText : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            b.setPadding(dp(10), dp(4), dp(10), dp(4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    fontStyleManager.setFontFamily(fo.id);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            famRow.addView(b);
        }
        famScroll.addView(famRow);
        card.addView(famScroll);

        // 6. Text Color selector
        TextView lblCol = new TextView(this);
        lblCol.setText("Cor das Fontes (com proteção automática de contraste):");
        lblCol.setTextColor(palette.textSecondary);
        lblCol.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        lblCol.setPadding(0, dp(10), 0, dp(5));
        card.addView(lblCol);

        HorizontalScrollView colScroll = new HorizontalScrollView(this);
        colScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout colRow = new LinearLayout(this);
        colRow.setOrientation(LinearLayout.HORIZONTAL);
        String curCol = fontStyleManager.getTextColorId();
        for (int i = 0; i < FontStyleManager.COLOR_OPTIONS.length; i++) {
            final FontStyleManager.ColorOption co = FontStyleManager.COLOR_OPTIONS[i];
            boolean sel = co.id.equals(curCol);
            Button b = makeBtn(co.label,
                    sel ? palette.accent : palette.btnBg,
                    sel ? onAccentText : (palette.isLight ? co.lightPrimary : co.darkSecondary));
            FontStyleManager.markPreserveColor(b);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            b.setPadding(dp(10), dp(4), dp(10), dp(4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    fontStyleManager.setTextColorId(co.id);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            colRow.addView(b);
        }
        colScroll.addView(colRow);
        card.addView(colScroll);

        body.addView(card);
    }

    private LinearLayout buildScaleControlRow(String title, final int currentPct, final boolean isInfoScale, final int onAccentText) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = dp(10);
        wrap.setLayoutParams(wlp);

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setPadding(0, 0, 0, dp(5));
        wrap.addView(tv);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        Button bMinus = makeBtn("-5%", palette.btnBg, palette.accent2);
        bMinus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bMinus.setPadding(dp(8), dp(2), dp(8), dp(2));
        bMinus.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(36)));
        bMinus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (isInfoScale) fontStyleManager.setInfoScalePct(currentPct - 5);
                else fontStyleManager.setIconScalePct(currentPct - 5);
                driverProfileManager.saveCurrentStateToActiveProfile();
                selectTab(TAB_DRIVER_PROFILE);
            }
        });
        row.addView(bMinus);

        for (final int pct : FontStyleManager.QUICK_SCALES) {
            boolean sel = (currentPct == pct);
            Button b = makeBtn(pct + "%", sel ? palette.accent : palette.btnBg, sel ? onAccentText : palette.textPrimary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            b.setPadding(dp(8), dp(2), dp(8), dp(2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(36));
            lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isInfoScale) fontStyleManager.setInfoScalePct(pct);
                    else fontStyleManager.setIconScalePct(pct);
                    driverProfileManager.saveCurrentStateToActiveProfile();
                    selectTab(TAB_DRIVER_PROFILE);
                }
            });
            row.addView(b);
        }

        Button bPlus = makeBtn("+5%", palette.btnBg, Color.parseColor("#2EE59D"));
        bPlus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bPlus.setPadding(dp(8), dp(2), dp(8), dp(2));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(54), dp(36));
        plp.leftMargin = dp(6);
        bPlus.setLayoutParams(plp);
        bPlus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (isInfoScale) fontStyleManager.setInfoScalePct(currentPct + 5);
                else fontStyleManager.setIconScalePct(currentPct + 5);
                driverProfileManager.saveCurrentStateToActiveProfile();
                selectTab(TAB_DRIVER_PROFILE);
            }
        });
        row.addView(bPlus);

        hsv.addView(row);
        wrap.addView(hsv);
        return wrap;
    }

    private void buildInstallationsCommunityCard(LinearLayout body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRounded(palette.bg, Color.parseColor("#2EE59D"), 14, 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(12);
        card.setLayoutParams(clp);

        TextView hdr = new TextView(this);
        hdr.setText("📋 INSTALAÇÕES REGISTRADAS NO REPOSITÓRIO GITHUB");
        hdr.setTextColor(Color.parseColor("#2EE59D"));
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hdr.setTypeface(null, Typeface.BOLD);
        card.addView(hdr);

        final TextView tvMeta = new TextView(this);
        tvMeta.setText("Consultando lista de instalações em github.com/" + CommunityManager.GITHUB_REPO + "...");
        tvMeta.setTextColor(palette.textSecondary);
        tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvMeta.setPadding(0, dp(3), 0, dp(8));
        card.addView(tvMeta);

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(listBox);

        Button bRegNow = makeBtn("Registrar Minha Instalação no GitHub (Motorista + Veículo)",
                Color.parseColor("#2EE59D"), Color.parseColor("#0A0E14"));
        bRegNow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        rlp.topMargin = dp(8);
        bRegNow.setLayoutParams(rlp);
        bRegNow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(ConfigActivity.this, "Enviando registro desta instalação...", Toast.LENGTH_SHORT).show();
                bg.execute(new Runnable() {
                    @Override public void run() {
                        final CommunityManager.SubmitResult res = performInstallationSyncNow(true);
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                showSubmissionResultDialog("Registro de Instalação REGISCAR", res);
                            }
                        });
                    }
                });
            }
        });
        card.addView(bRegNow);
        body.addView(card);

        bg.execute(new Runnable() {
            @Override public void run() {
                final List<CommunityManager.InstallationRecord> list = communityManager.loadInstallations(true);
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        tvMeta.setText("ID desta central: " + communityManager.getOrCreateInstallId()
                                + "  •  " + list.size() + " instalação(ões) registrada(s) no repositório:");
                        listBox.removeAllViews();
                        int maxShow = Math.min(12, list.size());
                        for (int i = list.size() - 1; i >= list.size() - maxShow; i--) {
                            CommunityManager.InstallationRecord rec = list.get(i);
                            TextView row = new TextView(ConfigActivity.this);
                            row.setText("• " + rec.driverName + " — " + rec.vehicle
                                    + (TextUtils.isEmpty(rec.version) ? "" : (" (" + rec.version + ")"))
                                    + (TextUtils.isEmpty(rec.date) ? "" : (" • " + rec.date)));
                            row.setTextColor(palette.textPrimary);
                            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                            row.setPadding(dp(4), dp(2), dp(4), dp(2));
                            listBox.addView(row);
                        }
                    }
                });
            }
        });
    }

    private void syncInstallationRecordAsync(final boolean force) {
        bg.execute(new Runnable() {
            @Override public void run() {
                performInstallationSyncNow(force);
            }
        });
    }

    private CommunityManager.SubmitResult performInstallationSyncNow(boolean force) {
        String driver = driverProfileManager != null ? driverProfileManager.getActiveProfile().name : "";
        String veh = "";
        if (store != null) {
            TripComputerStore.VehicleProfile vi = store.loadVehicle();
            if (vi != null && !TextUtils.isEmpty(vi.model)) {
                veh = vi.model + (!TextUtils.isEmpty(vi.year) ? (" " + vi.year) : "");
            }
        }
        if (TextUtils.isEmpty(veh) && carCatalog != null) {
            CarCatalog.CarModel cm = carCatalog.getSelectedCar();
            if (cm != null) veh = cm.name;
        }
        String ver = updateManager != null ? ("v" + updateManager.getInstalledVersionName()) : "v3.23.0";
        String scr = ScreenOrientationHelper.isPortrait(this) ? "Vertical (Tesla)" : "Horizontal";
        StringBuilder apps = new StringBuilder("Launcher");
        if (appRegistry != null) {
            if (appRegistry.isInstalled("com.lelong.k4811.radio")) apps.append(", Rádio");
            if (appRegistry.isInstalled("com.regiscar.player")) apps.append(", Player");
            if (appRegistry.isInstalled("com.regiscar.cam360")) apps.append(", 360");
            if (appRegistry.isInstalled("com.regiscar.fone")) apps.append(", Fone");
        }
        return communityManager.syncInstallationIfChanged(driver, veh, ver, scr, apps.toString(), force);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
