package com.regiscar.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/**
 * Intercepta eventos de BOOT / ACC-ON / Wakeup da central automotiva (Android 10 / K4811 NWD)
 * para impedir que o aplicativo de Rádio Original (com.nwd.radio) roube a tela ao ligar o carro,
 * trazendo o REGISCAR Launcher para frente mantendo o áudio FM tocando.
 */
public class BootAccGuardReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context context, Intent intent) {
        if (context == null || intent == null) return;
        final String action = intent.getAction();
        if (action == null) return;

        // Ignore ACC_OFF state if ACTION_ACC_STATE_CHANGE reports off (0 / false)
        if ("com.nwd.action.ACTION_ACC_STATE_CHANGE".equals(action)) {
            if (!isAccOnFromIntent(intent)) return;
        }

        AutomationManager am = new AutomationManager(context);
        if (!am.isBootKeepLauncherEnabled() && !ValetModeManager.isValetActive(context)) {
            return;
        }

        am.recordBootAccTrigger(action);

        // Immediately bring REGISCAR Launcher to front and arm the post-ignition guard window
        launchHomeGuard(context, action);

        // Secondary re-assert pulses to beat delayed OEM radio launch (com.nwd.radio / com.syu.radio opens 1-9s after ACC ON)
        final Handler h = new Handler(Looper.getMainLooper());
        final int[] delaysMs = new int[]{800, 2200, 4500, 7200, 10000};
        for (int d : delaysMs) {
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    AutomationManager check = new AutomationManager(context);
                    if (check.isBootKeepLauncherEnabled() || ValetModeManager.isValetActive(context)) {
                        launchHomeGuard(context, action);
                    }
                }
            }, d);
        }
    }

    public static void launchHomeGuard(Context context, String reason) {
        try {
            Intent i = new Intent(context, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            i.putExtra("extra_boot_acc_guard", true);
            i.putExtra("extra_boot_acc_reason", reason == null ? "" : reason);
            context.startActivity(i);
        } catch (Exception ignored) {}
    }

    private static boolean isAccOnFromIntent(Intent intent) {
        if (intent.getExtras() == null) return true;
        Object raw = intent.getExtras().get("extra_acc_state");
        if (raw == null) raw = intent.getExtras().get("state");
        if (raw == null) raw = intent.getExtras().get("acc");
        if (raw == null) return true;
        if (raw instanceof Boolean) return (Boolean) raw;
        if (raw instanceof Number) return ((Number) raw).intValue() != 0;
        String s = String.valueOf(raw).trim();
        return "1".equals(s) || "true".equalsIgnoreCase(s) || "on".equalsIgnoreCase(s);
    }
}
