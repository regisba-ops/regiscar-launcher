package com.regiscar.launcher;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;

import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Multi-platform Android head-unit detector for REGISCAR Launcher.
 * Automatically identifies NWD/K4811, FYT/SYU (UIS7862/8581/7870), Topway (TS10/TS18/TS7),
 * XYAuto (AC8227L/YT9216/8259), MTC/Microntek/HCT (PX5/PX6/PX30), Allwinner/Junsun (T3/T5/K2501),
 * or Generic Android, providing platform-specific default-launcher instructions, OEM settings intents,
 * and hardware profile hints (Radio/Bluetooth/360 packages).
 */
public class HeadUnitPlatformDetector {

    public static final String ID_NWD = "NWD";
    public static final String ID_FYT = "FYT";
    public static final String ID_TOPWAY = "TOPWAY";
    public static final String ID_XYAUTO = "XYAUTO";
    public static final String ID_MTC = "MTC";
    public static final String ID_ALLWINNER = "ALLWINNER";
    public static final String ID_GENERIC = "GENERIC";

    public static class PlatformInfo {
        public final String id;
        public final String displayName;
        public final String shortName;
        public final String detectedSignature;
        public final String summaryHeadline;
        public final String[] stepsToSetRegisCar;
        public final String[] oemSettingsPackages;
        public final String[] preferredRadioPackages;
        public final String[] preferredBtPackages;
        public final String[] preferredCam360Packages;
        public final boolean supportsNwdRadioAidl;

        public PlatformInfo(String id, String displayName, String shortName,
                            String detectedSignature, String summaryHeadline,
                            String[] stepsToSetRegisCar, String[] oemSettingsPackages,
                            String[] preferredRadioPackages, String[] preferredBtPackages,
                            String[] preferredCam360Packages, boolean supportsNwdRadioAidl) {
            this.id = id;
            this.displayName = displayName;
            this.shortName = shortName;
            this.detectedSignature = detectedSignature;
            this.summaryHeadline = summaryHeadline;
            this.stepsToSetRegisCar = stepsToSetRegisCar;
            this.oemSettingsPackages = oemSettingsPackages;
            this.preferredRadioPackages = preferredRadioPackages;
            this.preferredBtPackages = preferredBtPackages;
            this.preferredCam360Packages = preferredCam360Packages;
            this.supportsNwdRadioAidl = supportsNwdRadioAidl;
        }
    }

    private static volatile PlatformInfo cached;

    public static PlatformInfo detect(Context ctx) {
        if (cached != null) return cached;
        PackageManager pm = ctx.getPackageManager();
        String allBuild = (safeLower(Build.MANUFACTURER) + " " + safeLower(Build.MODEL) + " "
                + safeLower(Build.BOARD) + " " + safeLower(Build.HARDWARE) + " "
                + safeLower(Build.DEVICE) + " " + safeLower(Build.BRAND));

        // 1. NWD / K4811 / Lelong / Multi / Kronos
        String nwdPkg = firstInstalled(pm,
                "com.nwd.settings", "com.nwd.android.settings", "com.nwd.carsettings",
                "com.nwd.radio", "com.nwd.launcher", "com.ivicar.avm", "com.nwd.mcu");
        String nwdProp = getSysProp("ro.nwd.version");
        if (nwdPkg != null || !nwdProp.isEmpty() || allBuild.contains("k4811") || allBuild.contains("nwd") || allBuild.contains("lelong")) {
            String sig = nwdPkg != null ? nwdPkg : (!nwdProp.isEmpty() ? "ro.nwd=" + nwdProp : Build.MODEL);
            cached = new PlatformInfo(
                    ID_NWD,
                    "NWD / K4811 (Lelong / Multi / Kronos)",
                    "NWD",
                    sig,
                    "Sua central é NWD: em Config. Padrão > Tema padrão, escolha RegisCar Launcher",
                    new String[]{
                            "1. Toque em \"Abrir configurações da central\" aqui embaixo (ou abra o app de configurações da central).",
                            "2. Entre em Configs. gerais (ou Configuração do veículo) > Config. Padrão.",
                            "3. Toque em \"Tema padrão\" (deve estar \"Tema do sistema\") e escolha \"RegisCar Launcher\".",
                            "4. Desligue e ligue a central para conferir: o RegisCar deve abrir sozinho."
                    },
                    new String[]{"com.nwd.settings", "com.nwd.android.settings", "com.nwd.carsettings"},
                    new String[]{"com.lelong.k4811.radio", "com.nwd.radio", "com.navimods.radio"},
                    new String[]{"com.regiscar.fone", "com.nwd.bt", "com.nwd.bluetooth"},
                    new String[]{"com.regiscar.cam360", "com.ivicar.avm", "com.nwd.avm"},
                    true
            );
            return cached;
        }

        // 2. FYT / SYU / UIS7862 / UIS8581 / UIS7870 / Mekede / Teyes / Navifly / Joying
        String fytPkg = firstInstalled(pm,
                "com.syu.ms", "com.syu.settings", "com.syu.car", "com.syu.radio", "com.fyt.launcher");
        String fytProp = getSysProp("ro.build.fytmanufacturer");
        if (fytPkg != null || !fytProp.isEmpty()
                || allBuild.contains("uis7862") || allBuild.contains("uis8581")
                || allBuild.contains("uis7870") || allBuild.contains("ums512") || allBuild.contains("fyt")) {
            String sig = fytPkg != null ? fytPkg : (!fytProp.isEmpty() ? "fyt=" + fytProp : Build.HARDWARE);
            cached = new PlatformInfo(
                    ID_FYT,
                    "FYT / SYU (UIS7862 / UIS8581 / Teyes / Mekede / Joying)",
                    "FYT / SYU",
                    sig,
                    "Sua central é FYT/SYU: escolha RegisCar Launcher no Seletor do Android ou Config. do Carro",
                    new String[]{
                            "1. Toque em \"Seletor do Android\" aqui embaixo e escolha \"RegisCar Launcher\" > Definir como padrão.",
                            "2. Se ao reiniciar ela voltar ao tema original, toque em \"Abrir configurações da central\".",
                            "3. Vá em Configurações > Aplicativos padrão (ou Geral) > App de início e escolha \"RegisCar Launcher\"."
                    },
                    new String[]{"com.syu.settings", "com.syu.car", "com.syu.carset"},
                    new String[]{"com.lelong.k4811.radio", "com.syu.radio", "com.navimods.radio"},
                    new String[]{"com.regiscar.fone", "com.syu.bt"},
                    new String[]{"com.regiscar.cam360", "com.syu.avm", "com.syu.camera360"},
                    false
            );
            return cached;
        }

        // 3. Topway / TS10 / TS18 / TS7 / TS9
        String twPkg = firstInstalled(pm,
                "com.ts.MainUI", "com.forfan.carsetting", "com.ts.carsetting", "com.tw.carinf", "com.topway.settings");
        if (twPkg != null || allBuild.contains("ts10") || allBuild.contains("ts18") || allBuild.contains("topway")) {
            String sig = twPkg != null ? twPkg : Build.MODEL;
            cached = new PlatformInfo(
                    ID_TOPWAY,
                    "Topway (TS10 / TS18 / TS7 / TS9)",
                    "Topway TS",
                    sig,
                    "Sua central é Topway (TS10/TS18): em Car Settings ou Seletor do Android, escolha RegisCar Launcher",
                    new String[]{
                            "1. Toque em \"Seletor do Android\" abaixo e escolha \"RegisCar Launcher\" > Sempre.",
                            "2. Se a central Topway resetar no boot, toque em \"Abrir configurações da central\" (Car Settings).",
                            "3. Entre em Geral / Tema / Aplicativos Padrão > Launcher e selecione \"RegisCar Launcher\"."
                    },
                    new String[]{"com.forfan.carsetting", "com.ts.carsetting", "com.tw.carinf", "com.topway.settings"},
                    new String[]{"com.lelong.k4811.radio", "com.ts.MainUI", "com.forfan.radio"},
                    new String[]{"com.regiscar.fone", "com.forfan.bt", "com.ts.bt"},
                    new String[]{"com.regiscar.cam360", "com.ts.avm", "com.forfan.avm"},
                    false
            );
            return cached;
        }

        // 4. XYAuto / AC8227L / YT9216 / 8259 / Jancar / Podofo
        String xyPkg = firstInstalled(pm,
                "com.xyauto.carsetting", "com.xyauto.settings", "com.xyauto.radio", "com.jancar.settings", "com.atc.carsetting");
        if (xyPkg != null || allBuild.contains("ac8227") || allBuild.contains("ac8257")
                || allBuild.contains("yt9216") || allBuild.contains("yt9213") || allBuild.contains("xyauto")) {
            String sig = xyPkg != null ? xyPkg : Build.HARDWARE;
            cached = new PlatformInfo(
                    ID_XYAUTO,
                    "XYAuto / AutoChips (AC8227L / YT9216 / 8259)",
                    "XYAuto",
                    sig,
                    "Sua central é XYAuto: escolha RegisCar Launcher no Seletor do Android ou Config. do Carro",
                    new String[]{
                            "1. Toque em \"Seletor do Android\" abaixo e escolha \"RegisCar Launcher\" > Sempre.",
                            "2. Se voltar ao tema original ao religar, toque em \"Abrir configurações da central\".",
                            "3. Entre em Configurações do Carro > Aplicativos Padrão > App de Início e escolha \"RegisCar Launcher\"."
                    },
                    new String[]{"com.xyauto.carsetting", "com.xyauto.settings", "com.jancar.settings", "com.atc.carsetting"},
                    new String[]{"com.lelong.k4811.radio", "com.xyauto.radio", "com.atc.radio"},
                    new String[]{"com.regiscar.fone", "com.xyauto.bt", "com.atc.bt"},
                    new String[]{"com.regiscar.cam360", "com.xyauto.avm"},
                    false
            );
            return cached;
        }

        // 5. MTC / Microntek / HCT / PX5 / PX6 / PX30
        String mtcPkg = firstInstalled(pm,
                "com.microntek.radio", "com.microntek.carsettings", "android.microntek.service", "com.hct.carsettings");
        if (mtcPkg != null || allBuild.contains("px5") || allBuild.contains("px6") || allBuild.contains("px30") || allBuild.contains("mtc")) {
            String sig = mtcPkg != null ? mtcPkg : Build.MODEL;
            cached = new PlatformInfo(
                    ID_MTC,
                    "MTC / Microntek / HCT (PX5 / PX6 / PX30)",
                    "MTC / PX",
                    sig,
                    "Sua central é MTC/Microntek: use o Seletor do Android para definir o RegisCar Launcher",
                    new String[]{
                            "1. Toque em \"Seletor do Android\" abaixo e escolha \"RegisCar Launcher\".",
                            "2. Confirme em \"Definir como padrão\" (ou \"Sempre\").",
                            "3. Desligue e ligue a ignição para confirmar."
                    },
                    new String[]{"com.microntek.carsettings", "com.hct.carsettings"},
                    new String[]{"com.lelong.k4811.radio", "com.microntek.radio"},
                    new String[]{"com.regiscar.fone", "com.microntek.bluetooth"},
                    new String[]{"com.regiscar.cam360", "com.microntek.avm"},
                    false
            );
            return cached;
        }

        // 6. Allwinner / Junsun (T3 / T5 / K2501 / K2001)
        String awPkg = firstInstalled(pm,
                "com.tw.settings", "com.junsun.settings", "com.allwinner.settings", "com.carletter.car");
        if (awPkg != null || allBuild.contains("sun8i") || allBuild.contains("sun50i")
                || allBuild.contains("k2501") || allBuild.contains("k2001") || allBuild.contains("t3l")) {
            String sig = awPkg != null ? awPkg : Build.BOARD;
            cached = new PlatformInfo(
                    ID_ALLWINNER,
                    "Allwinner / Junsun (T3 / T5 / K2501 / K2001)",
                    "Allwinner",
                    sig,
                    "Sua central é Allwinner/Junsun: defina em Seletor do Android ou Config. da Central",
                    new String[]{
                            "1. Toque em \"Seletor do Android\" abaixo e selecione \"RegisCar Launcher\".",
                            "2. Se necessário, abra \"Configurações da central\" > Apps padrão > Tela inicial."
                    },
                    new String[]{"com.tw.settings", "com.junsun.settings", "com.allwinner.settings"},
                    new String[]{"com.lelong.k4811.radio", "com.tw.radio"},
                    new String[]{"com.regiscar.fone", "com.tw.bt"},
                    new String[]{"com.regiscar.cam360"},
                    false
            );
            return cached;
        }

        // 7. Generic Android / AOSP
        cached = new PlatformInfo(
                ID_GENERIC,
                "Android / AOSP Padrão (" + Build.MANUFACTURER + " " + Build.MODEL + ")",
                "Android Padrão",
                Build.MANUFACTURER + " " + Build.MODEL,
                "Central Android padrão: toque em Seletor do Android e escolha RegisCar Launcher",
                new String[]{
                        "1. Toque em \"Seletor do Android\" aqui embaixo.",
                        "2. Escolha \"RegisCar Launcher\" na lista e toque em \"Definir como padrão\"."
                },
                new String[]{},
                new String[]{"com.lelong.k4811.radio", "com.navimods.radio"},
                new String[]{"com.regiscar.fone"},
                new String[]{"com.regiscar.cam360"},
                false
        );
        return cached;
    }

    public static boolean isRegisCarDefaultHome(Context ctx) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null) {
                return ctx.getPackageName().equals(ri.activityInfo.packageName);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean openAndroidHomeChooser(Activity act, int requestCode) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                RoleManager rm = (RoleManager) act.getSystemService(Context.ROLE_SERVICE);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    Intent intent = rm.createRequestRoleIntent(RoleManager.ROLE_HOME);
                    act.startActivityForResult(intent, requestCode);
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        try {
            Intent i = new Intent(Settings.ACTION_HOME_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
            return true;
        } catch (Throwable ignored) {}
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
            return true;
        } catch (Throwable ignored) {}
        try {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
            return true;
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean openHeadUnitCarSettings(Context ctx, PlatformInfo info) {
        PackageManager pm = ctx.getPackageManager();
        if (info != null && info.oemSettingsPackages != null) {
            for (String pkg : info.oemSettingsPackages) {
                try {
                    Intent li = pm.getLaunchIntentForPackage(pkg);
                    if (li != null) {
                        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        ctx.startActivity(li);
                        return true;
                    }
                } catch (Throwable ignored) {}
            }
        }
        String[] extraFallbacks = new String[]{
                "com.nwd.settings", "com.nwd.android.settings", "com.syu.settings",
                "com.forfan.carsetting", "com.xyauto.carsetting", "com.tw.settings"
        };
        for (String pkg : extraFallbacks) {
            try {
                Intent li = pm.getLaunchIntentForPackage(pkg);
                if (li != null) {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(li);
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        try {
            Intent i = new Intent(Settings.ACTION_HOME_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Throwable ignored) {}
        try {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Throwable ignored) {}
        return false;
    }

    private static String firstInstalled(PackageManager pm, String... pkgs) {
        for (String p : pkgs) {
            try {
                pm.getPackageInfo(p, 0);
                return p;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    public static final String NWD_LAUNCHER_PROP = "persist.nwd.launcher.default";
    public static final String NWD_FACTORY_LAUNCHER_PKG = "com.android.launcher";
    public static final String REGISCAR_LAUNCHER_PKG = "com.regiscar.launcher";

    public static class SetPropResult {
        public boolean success;
        public String currentValue;
        public String detail;
    }

    public static String getNwdDefaultLauncherProp() {
        String v = getSysProp(NWD_LAUNCHER_PROP);
        if (!v.isEmpty()) return v;
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", NWD_LAUNCHER_PROP});
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String line = br.readLine();
            br.close();
            p.waitFor();
            return line != null ? line.trim() : "";
        } catch (Throwable ignored) {}
        return "";
    }

    public static SetPropResult applyNwdDefaultLauncherProp(String targetPkg) {
        SetPropResult res = new SetPropResult();
        String safePkg = targetPkg == null ? "" : targetPkg.trim();
        if (safePkg.isEmpty() || safePkg.contains(" ") || safePkg.contains(";")) {
            res.success = false;
            res.detail = "Package name inválido.";
            res.currentValue = getNwdDefaultLauncherProp();
            return res;
        }
        StringBuilder errLog = new StringBuilder();
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"setprop", NWD_LAUNCHER_PROP, safePkg});
            java.io.BufferedReader eb = new java.io.BufferedReader(new java.io.InputStreamReader(p.getErrorStream()));
            String ln;
            while ((ln = eb.readLine()) != null) {
                if (errLog.length() > 0) errLog.append(" ");
                errLog.append(ln);
            }
            eb.close();
            p.waitFor();
        } catch (Throwable t) {
            errLog.append(t.getMessage());
        }
        String after = getNwdDefaultLauncherProp();
        if (!safePkg.equals(after)) {
            try {
                Class<?> sp = Class.forName("android.os.SystemProperties");
                Method m = sp.getMethod("set", String.class, String.class);
                m.invoke(null, NWD_LAUNCHER_PROP, safePkg);
                after = getNwdDefaultLauncherProp();
            } catch (Throwable ignored) {}
        }
        res.currentValue = after;
        res.success = safePkg.equals(after);
        res.detail = res.success
                ? "Propriedade " + NWD_LAUNCHER_PROP + " definida para " + safePkg + "!"
                : ("Execução bloqueada pelo firmware (" + (errLog.length() > 0 ? errLog.toString() : "SELinux") + ").");
        return res;
    }

    private static String getSysProp(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method m = sp.getMethod("get", String.class, String.class);
            Object v = m.invoke(null, key, "");
            return v != null ? v.toString().trim() : "";
        } catch (Throwable ignored) {}
        return "";
    }

    private static String safeLower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US);
    }
}
