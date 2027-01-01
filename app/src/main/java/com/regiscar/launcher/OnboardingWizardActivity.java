package com.regiscar.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * First-run Onboarding Wizard ("Vamos preparar sua central") inspired by Rota Launcher,
 * upgraded with REGISCAR multi-platform detection (NWD, FYT/SYU, Topway, XYAuto, MTC, Allwinner, AOSP)
 * and 1-tap RegisCar Boot rescue app installation.
 */
public class OnboardingWizardActivity extends Activity {

    public static final String PREFS = "regiscar_onboarding";
    public static final String KEY_WIZARD_DONE = "wizard_v5_completed";
    public static volatile boolean isWizardForeground = false;

    private static final int REQ_LOC = 5011;
    private static final int REQ_HOME_ROLE = 5012;

    private static final int BG_DARK = Color.parseColor("#080D16");
    private static final int CARD_BG = Color.parseColor("#111A2C");
    private static final int CARD_STROKE = Color.parseColor("#2A3D62");
    private static final int ACCENT_BLUE = Color.parseColor("#2563EB");
    private static final int ACCENT_CYAN = Color.parseColor("#00D2FF");
    private static final int ACCENT_GREEN = Color.parseColor("#2EE59D");
    private static final int ACCENT_AMBER = Color.parseColor("#F59E0B");
    private static final int TEXT_PRIMARY = Color.parseColor("#F8FAFC");
    private static final int TEXT_SECONDARY = Color.parseColor("#94A3B8");

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private HeadUnitPlatformDetector.PlatformInfo platform;
    private UpdateManager updateManager;
    private boolean isDownloadingBoot = false;

    public static boolean shouldShowOnFirstRun(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, MODE_PRIVATE);
        return !sp.getBoolean(KEY_WIZARD_DONE, false);
    }

    public static void markCompleted(Context ctx) {
        ctx.getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit().putBoolean(KEY_WIZARD_DONE, true).apply();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        try {
            getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                    WindowManager.LayoutParams.FLAG_FULLSCREEN);
        } catch (Throwable ignored) {}
        ScreenOrientationHelper.applyToActivity(this);
        platform = HeadUnitPlatformDetector.detect(this);
        updateManager = new UpdateManager(this);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isWizardForeground = true;
        if (!isDownloadingBoot) {
            buildUi();
        }
    }

    @Override
    protected void onPause() {
        isWizardForeground = false;
        super.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_HOME_ROLE) {
            buildUi();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOC) {
            buildUi();
        }
    }

    private boolean isLocationGranted() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isNotifAccessGranted() {
        try {
            return MediaMonitorService.isNotificationAccessEnabled(this);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean isBootAppInstalled() {
        try {
            getPackageManager().getPackageInfo(UpdateManager.TARGET_BOOT.packageName, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG_DARK);
        sv.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(18), dp(22), dp(24));
        sv.addView(root);

        // TOP HEADER
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trlp.bottomMargin = dp(4);
        topRow.setLayoutParams(trlp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Vamos preparar sua central");
        tvTitle.setTextColor(TEXT_PRIMARY);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(tvTitle);

        TextView tvPlatBadge = new TextView(this);
        tvPlatBadge.setText("⚙ " + platform.shortName);
        tvPlatBadge.setTextColor(ACCENT_CYAN);
        tvPlatBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvPlatBadge.setTypeface(null, Typeface.BOLD);
        tvPlatBadge.setPadding(dp(12), dp(6), dp(12), dp(6));
        tvPlatBadge.setBackground(makeRounded(Color.parseColor("#132642"), ACCENT_CYAN, 20, 1));
        topRow.addView(tvPlatBadge);
        root.addView(topRow);

        TextView tvSub = new TextView(this);
        tvSub.setText("Cada item liga um recurso. Você pode pular e ativar depois em Configurações → Sistema & Apps.");
        tvSub.setTextColor(TEXT_SECONDARY);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvSub.setPadding(0, 0, 0, dp(14));
        root.addView(tvSub);

        // =========================================================================
        // CARD 1: LOCALIZAÇÃO (GPS)
        // =========================================================================
        boolean locOn = isLocationGranted();
        LinearLayout cardLoc = makeCard(locOn ? ACCENT_GREEN : CARD_STROKE);
        cardLoc.addView(makeCardHeader("📍 Localização", locOn ? "Ativado" : "Desativado", locOn));
        cardLoc.addView(makeBodyText(
                "Usada no velocímetro GPS, computador de bordo, alertas de radares/lombadas, previsão do tempo local e rastreamento no Portal Meu Carro."));
        if (!locOn) {
            Button btnLoc = makePillBtn("Ativar localização", ACCENT_BLUE, Color.WHITE);
            btnLoc.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (Build.VERSION.SDK_INT >= 23) {
                        requestPermissions(new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                        }, REQ_LOC);
                    }
                }
            });
            cardLoc.addView(btnLoc);
        }
        root.addView(cardLoc);

        // =========================================================================
        // CARD 2: MÚSICA NA TELA & ROTAS (ACESSO A NOTIFICAÇÕES)
        // =========================================================================
        boolean notifOn = isNotifAccessGranted();
        LinearLayout cardMedia = makeCard(notifOn ? ACCENT_GREEN : CARD_STROKE);
        cardMedia.addView(makeCardHeader("🎵 Música na tela & Rotas", notifOn ? "Ativado" : "Desativado", notifOn));
        cardMedia.addView(makeBodyText(
                "Mostra o nome da música, a capa do álbum (Spotify / YouTube Music) e as setas de direção do Waze e Google Maps. O app não lê mensagens pessoais nem envia dados."));
        if (!notifOn) {
            Button btnNotif = makePillBtn("Ativar acesso a notificações", ACCENT_BLUE, Color.WHITE);
            btnNotif.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    MediaMonitorService.openNotificationAccessSettings(OnboardingWizardActivity.this);
                }
            });
            cardMedia.addView(btnNotif);
        }
        root.addView(cardMedia);

        // =========================================================================
        // CARD 3: TELA INICIAL PADRÃO (COM DETECÇÃO MULTIPLATAFORMA)
        // =========================================================================
        boolean homeOn = HeadUnitPlatformDetector.isRegisCarDefaultHome(this);
        LinearLayout cardHome = makeCard(homeOn ? ACCENT_GREEN : CARD_STROKE);
        cardHome.addView(makeCardHeader("🏠 Tela inicial padrão", homeOn ? "Ativado" : "Desativado", homeOn));
        cardHome.addView(makeBodyText(
                "Faz a REGISCAR Launcher abrir automaticamente ao ligar a central e ao tocar no botão Home. "
                + "Plataforma identificada: " + platform.displayName + "."));

        TextView tvHeadline = new TextView(this);
        tvHeadline.setText(platform.summaryHeadline);
        tvHeadline.setTextColor(TEXT_PRIMARY);
        tvHeadline.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvHeadline.setTypeface(null, Typeface.BOLD);
        tvHeadline.setPadding(0, dp(6), 0, dp(4));
        cardHome.addView(tvHeadline);

        StringBuilder stepsSb = new StringBuilder();
        for (int i = 0; i < platform.stepsToSetRegisCar.length; i++) {
            if (i > 0) stepsSb.append("\n");
            stepsSb.append(platform.stepsToSetRegisCar[i]);
        }
        TextView tvSteps = new TextView(this);
        tvSteps.setText(stepsSb.toString());
        tvSteps.setTextColor(TEXT_SECONDARY);
        tvSteps.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvSteps.setLineSpacing(dp(2), 1f);
        tvSteps.setPadding(0, 0, 0, dp(8));
        cardHome.addView(tvSteps);

        LinearLayout homeBtnsRow = new LinearLayout(this);
        homeBtnsRow.setOrientation(LinearLayout.HORIZONTAL);
        homeBtnsRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button btnChooseHome = makePillBtn("Escolher tela inicial", ACCENT_BLUE, Color.WHITE);
        btnChooseHome.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showHomeChooserDialog();
            }
        });
        homeBtnsRow.addView(btnChooseHome);

        Button btnNwdProp = makePillBtn("⚡ Forçar via Terminal NWD (setprop)", Color.parseColor("#1E293B"), ACCENT_AMBER);
        LinearLayout.LayoutParams nwdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        nwdLp.topMargin = dp(10);
        nwdLp.leftMargin = dp(10);
        btnNwdProp.setLayoutParams(nwdLp);
        btnNwdProp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showNwdSetPropDialog();
            }
        });
        homeBtnsRow.addView(btnNwdProp);
        cardHome.addView(homeBtnsRow);
        root.addView(cardHome);

        // =========================================================================
        // CARD 4: REGISCAR BOOT (RESGATE DE TEMA ORIGINAL)
        // =========================================================================
        boolean bootOn = isBootAppInstalled();
        LinearLayout cardBoot = makeCard(bootOn ? ACCENT_GREEN : ACCENT_CYAN);
        cardBoot.addView(makeCardHeader("🛡 RegisCar Boot (Resgate de Tema)",
                bootOn ? "Instalado" : "Recomendado", bootOn));
        cardBoot.addView(makeBodyText(
                "Utilitário independente e ultraleve que fica salvo na sua central para trocar o tema padrão ou voltar imediatamente ao tema original de fábrica caso algum dia precise."));

        final TextView tvBootStatus = new TextView(this);
        tvBootStatus.setTextColor(ACCENT_CYAN);
        tvBootStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvBootStatus.setVisibility(View.GONE);
        tvBootStatus.setPadding(0, dp(4), 0, dp(4));
        cardBoot.addView(tvBootStatus);

        final ProgressBar pbBoot = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbBoot.setMax(100);
        pbBoot.setVisibility(View.GONE);
        cardBoot.addView(pbBoot);

        if (bootOn) {
            Button btnOpenBoot = makePillBtn("Abrir RegisCar Boot", Color.parseColor("#1D3557"), ACCENT_CYAN);
            btnOpenBoot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        Intent li = getPackageManager().getLaunchIntentForPackage(UpdateManager.TARGET_BOOT.packageName);
                        if (li != null) startActivity(li);
                    } catch (Throwable ignored) {}
                }
            });
            cardBoot.addView(btnOpenBoot);
        } else {
            final Button btnInstallBoot = makePillBtn("Instalar RegisCar Boot agora", ACCENT_GREEN, Color.parseColor("#06131A"));
            btnInstallBoot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isDownloadingBoot) return;
                    isDownloadingBoot = true;
                    btnInstallBoot.setEnabled(false);
                    tvBootStatus.setVisibility(View.VISIBLE);
                    tvBootStatus.setText("Buscando RegisCar Boot no GitHub...");
                    pbBoot.setVisibility(View.VISIBLE);
                    pbBoot.setIndeterminate(true);

                    bg.execute(new Runnable() {
                        @Override public void run() {
                            try {
                                final java.util.List<UpdateManager.ReleaseInfo> rels = updateManager.fetchReleasesForTarget(UpdateManager.TARGET_BOOT);
                                final UpdateManager.ReleaseInfo rel = (rels != null && !rels.isEmpty()) ? rels.get(0) : null;
                                if (rel == null || rel.apkUrl == null || rel.apkUrl.isEmpty()) {
                                    ui.post(new Runnable() {
                                        @Override public void run() {
                                            isDownloadingBoot = false;
                                            btnInstallBoot.setEnabled(true);
                                            pbBoot.setVisibility(View.GONE);
                                            tvBootStatus.setText("Não foi possível localizar o APK no momento. Tente pela aba Atualizações.");
                                        }
                                    });
                                    return;
                                }
                                ui.post(new Runnable() {
                                    @Override public void run() {
                                        pbBoot.setIndeterminate(false);
                                        tvBootStatus.setText("Baixando RegisCar Boot " + rel.tagName + "...");
                                    }
                                });
                                final File apk = updateManager.downloadApk(rel, new UpdateManager.DownloadProgressListener() {
                                    @Override public void onProgress(final int pct, long dl, long total) {
                                        ui.post(new Runnable() {
                                            @Override public void run() { pbBoot.setProgress(pct); }
                                        });
                                    }
                                });
                                ui.post(new Runnable() {
                                    @Override public void run() {
                                        isDownloadingBoot = false;
                                        btnInstallBoot.setEnabled(true);
                                        pbBoot.setVisibility(View.GONE);
                                        if (apk != null && apk.exists()) {
                                            tvBootStatus.setText("Download concluído! Abrindo instalador...");
                                            updateManager.launchApkInstaller(OnboardingWizardActivity.this, apk);
                                        } else {
                                            tvBootStatus.setText("Erro ao baixar RegisCar Boot. Tente novamente.");
                                        }
                                    }
                                });
                            } catch (final Throwable t) {
                                ui.post(new Runnable() {
                                    @Override public void run() {
                                        isDownloadingBoot = false;
                                        btnInstallBoot.setEnabled(true);
                                        pbBoot.setVisibility(View.GONE);
                                        tvBootStatus.setText("Sem conexão no momento (" + t.getMessage() + ").");
                                    }
                                });
                            }
                        }
                    });
                }
            });
            cardBoot.addView(btnInstallBoot);
        }
        root.addView(cardBoot);

        // =========================================================================
        // BOTTOM PRIMARY FINISH BUTTON
        // =========================================================================
        Button btnFinish = new Button(this);
        btnFinish.setText("Concluir");
        btnFinish.setAllCaps(false);
        btnFinish.setTextColor(Color.WHITE);
        btnFinish.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btnFinish.setTypeface(null, Typeface.BOLD);
        btnFinish.setBackground(makeRounded(ACCENT_BLUE, Color.TRANSPARENT, 26, 0));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        flp.topMargin = dp(6);
        btnFinish.setLayoutParams(flp);
        btnFinish.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                markCompleted(OnboardingWizardActivity.this);
                finish();
            }
        });
        root.addView(btnFinish);

        setContentView(sv);
    }

    private void showNwdSetPropDialog() {
        String curVal = HeadUnitPlatformDetector.getNwdDefaultLauncherProp();
        final String cmdSet = "setprop " + HeadUnitPlatformDetector.NWD_LAUNCHER_PROP + " " + HeadUnitPlatformDetector.REGISCAR_LAUNCHER_PKG;
        final String cmdRestore = "setprop " + HeadUnitPlatformDetector.NWD_LAUNCHER_PROP + " " + HeadUnitPlatformDetector.NWD_FACTORY_LAUNCHER_PKG;

        new AlertDialog.Builder(this)
                .setTitle("⚡ Modo Terminal NWD (setprop)")
                .setMessage("Para centrais NWD que não exibem a RegisCar Launcher na lista de Temas Padrão (sem precisar de root):\n\n"
                        + "Valor atual: " + (curVal.isEmpty() ? "(não definido)" : curVal) + "\n\n"
                        + "• Ativar REGISCAR:\n" + cmdSet + "\n\n"
                        + "• Restaurar Original:\n" + cmdRestore + "\n\n"
                        + "⚠ Aviso: altera a propriedade de boot da multimídia. Use por sua conta e risco e reinicie a central após aplicar.")
                .setPositiveButton("⚡ Ativar REGISCAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        executeNwdSetPropWithFallback(HeadUnitPlatformDetector.REGISCAR_LAUNCHER_PKG, cmdSet);
                    }
                })
                .setNeutralButton("🛡 Restaurar Original", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        executeNwdSetPropWithFallback(HeadUnitPlatformDetector.NWD_FACTORY_LAUNCHER_PKG, cmdRestore);
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void executeNwdSetPropWithFallback(String pkg, String cmd) {
        HeadUnitPlatformDetector.SetPropResult r = HeadUnitPlatformDetector.applyNwdDefaultLauncherProp(pkg);
        if (r.success) {
            Toast.makeText(this, "✅ " + r.detail + " Reinicie a central!", Toast.LENGTH_LONG).show();
            buildUi();
        } else {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("setprop_nwd", cmd));
            } catch (Throwable ignored) {}
            new AlertDialog.Builder(this)
                    .setTitle("Comando copiado para o Termux")
                    .setMessage(r.detail + "\n\nO comando exato foi COPIADO para a área de transferência. Abra o Termux e cole:\n\n" + cmd)
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    private void showHomeChooserDialog() {
        boolean isDef = HeadUnitPlatformDetector.isRegisCarDefaultHome(this);
        StringBuilder msg = new StringBuilder();
        if (isDef) {
            msg.append("A central já aponta para o RegisCar. Se ao ligar ela ainda voltar para o tema dela, siga os passos:\n\n");
        } else {
            msg.append("Escolha o RegisCar Launcher como tela inicial padrão. Se ao reiniciar ela voltar ao tema original, siga os passos da sua plataforma:\n\n");
        }
        msg.append(platform.summaryHeadline).append("\n\n");
        for (int i = 0; i < platform.stepsToSetRegisCar.length; i++) {
            if (i > 0) msg.append("\n");
            msg.append(platform.stepsToSetRegisCar[i]);
        }

        new AlertDialog.Builder(this)
                .setTitle("Deixar o RegisCar como tela inicial")
                .setMessage(msg.toString())
                .setNeutralButton("Seletor do Android", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        boolean ok = HeadUnitPlatformDetector.openAndroidHomeChooser(OnboardingWizardActivity.this, REQ_HOME_ROLE);
                        if (!ok) {
                            Toast.makeText(OnboardingWizardActivity.this,
                                    "Toque em 'Abrir configurações da central'.", Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setPositiveButton("Abrir configurações da central", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        HeadUnitPlatformDetector.openHeadUnitCarSettings(OnboardingWizardActivity.this, platform);
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private LinearLayout makeCard(int strokeColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(makeRounded(CARD_BG, strokeColor, 14, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout makeCardHeader(String title, String status, boolean active) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextColor(TEXT_PRIMARY);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t1.setTypeface(null, Typeface.BOLD);
        row.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText("   " + status);
        t2.setTextColor(active ? ACCENT_GREEN : ACCENT_AMBER);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t2.setTypeface(null, Typeface.BOLD);
        row.addView(t2);
        return row;
    }

    private TextView makeBodyText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(TEXT_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setLineSpacing(dp(2), 1f);
        return tv;
    }

    private Button makePillBtn(String text, int bgColor, int txtColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(txtColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setBackground(makeRounded(bgColor, Color.TRANSPARENT, 22, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable makeRounded(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0 && stroke != Color.TRANSPARENT) {
            gd.setStroke(dp(strokeDp), stroke);
        }
        return gd;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
