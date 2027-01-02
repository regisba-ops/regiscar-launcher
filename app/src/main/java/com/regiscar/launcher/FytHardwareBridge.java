package com.regiscar.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;

/**
 * Native FYT / SYU Hardware Bridge (UIS7862, UIS8581, SC9863, Teyes, Mekede, Joying)
 * for REGISCAR Launcher:
 * - Audio Source Switching (MCU Main Module 0: 1 = FM Radio, 3 = BT A2DP, 10 = Android Apps)
 * - Live FM/AM Radio Telemetry & Controls (Module 1: Frequency, Band, RDS PS, Seek/Step)
 * - Bluetooth A2DP Track Info & Controls (Module 2: Title, Artist, Prev/Next/PlayPause)
 */
public class FytHardwareBridge implements ServiceConnection {
    public static final String PKG = "com.syu.ms";
    private static final String D_TOOLKIT = "com.syu.ipc.IRemoteToolkit";
    private static final String D_MODULE = "com.syu.ipc.IRemoteModule";
    private static final String D_CALLBACK = "com.syu.ipc.IModuleCallback";

    private static final int M_MAIN = 0;
    private static final int M_RADIO = 1;
    private static final int M_BT = 2;

    public static final int APP_ID_RADIO = 1;
    public static final int APP_ID_BTAV = 3;
    public static final int APP_ID_ANDROID = 10;

    private static final int C_RADIO_NEXT_CH = 0;
    private static final int C_RADIO_PREV_CH = 1;
    private static final int C_RADIO_SEEK_UP = 5;
    private static final int C_RADIO_SEEK_DOWN = 6;
    private static final int U_RADIO_BAND = 0;
    private static final int U_RADIO_FREQ = 1;
    private static final int U_RADIO_PS = 26;

    public interface Listener {
        void onFytRadioUpdate(boolean isAm, int freqRaw, String psName);
    }

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private IBinder modMain, modRadio, modBt;
    private boolean bound = false;
    private boolean closed = false;

    private volatile boolean curAm = false;
    private volatile int curFreqRaw = 9850;
    private volatile String curPs = "";

    public FytHardwareBridge(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    public static boolean isFytPlatform(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(PKG, 0);
            return true;
        } catch (Throwable ignored) {}
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            String p1 = (String) sp.getMethod("get", String.class, String.class).invoke(null, "ro.fyt.platform", "");
            if (p1 != null && !p1.trim().isEmpty()) return true;
            String p2 = (String) sp.getMethod("get", String.class, String.class).invoke(null, "sys.fyt.platform", "");
            if (p2 != null && !p2.trim().isEmpty()) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    public boolean isConnected() {
        return modMain != null || modRadio != null;
    }

    public void start() {
        closed = false;
        boolean ok = false;
        try {
            Intent i = new Intent("com.syu.ms.toolkit");
            i.setPackage(PKG);
            ok = ctx.bindService(i, this, Context.BIND_AUTO_CREATE);
        } catch (Throwable ignored) {}
        if (!ok) {
            try { ctx.unbindService(this); } catch (Throwable ignored) {}
            try {
                Intent e = new Intent();
                e.setComponent(new ComponentName(PKG, "app.ToolkitService"));
                ok = ctx.bindService(e, this, Context.BIND_AUTO_CREATE);
            } catch (Throwable ignored) {}
        }
        bound = ok;
    }

    public void stop() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        IBinder mr;
        synchronized (this) {
            mr = modRadio;
            modMain = null;
            modRadio = null;
            modBt = null;
        }
        if (mr != null) {
            unregister(mr, cbRadio, U_RADIO_BAND);
            unregister(mr, cbRadio, U_RADIO_FREQ);
            unregister(mr, cbRadio, U_RADIO_PS);
        }
        if (bound) {
            try { ctx.unbindService(this); } catch (Throwable ignored) {}
            bound = false;
        }
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder service) {
        IBinder mm = getModule(service, M_MAIN);
        IBinder mr = getModule(service, M_RADIO);
        IBinder mb = getModule(service, M_BT);
        synchronized (this) {
            modMain = mm;
            modRadio = mr;
            modBt = mb;
        }
        if (mr != null) {
            register(mr, cbRadio, U_RADIO_BAND);
            register(mr, cbRadio, U_RADIO_FREQ);
            register(mr, cbRadio, U_RADIO_PS);
        }
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        synchronized (this) {
            modMain = null;
            modRadio = null;
            modBt = null;
        }
    }

    public void requestAudioSource(int appId) {
        IBinder mm = modMain;
        if (mm != null) sendCmd(mm, 0, new int[]{appId});
    }

    public void radioNextStation() {
        IBinder mr = modRadio;
        if (mr != null) {
            requestAudioSource(APP_ID_RADIO);
            sendCmd(mr, C_RADIO_SEEK_UP, null);
        }
    }

    public void radioPrevStation() {
        IBinder mr = modRadio;
        if (mr != null) {
            requestAudioSource(APP_ID_RADIO);
            sendCmd(mr, C_RADIO_SEEK_DOWN, null);
        }
    }

    public void btCommand(int dir) {
        IBinder mb = modBt;
        if (mb != null) {
            // 0 = prev, 1 = next, 2 = play/pause
            sendCmd(mb, dir < 0 ? 0 : (dir > 0 ? 1 : 2), null);
        }
    }

    private static IBinder getModule(IBinder tk, int moduleId) {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(D_TOOLKIT);
            d.writeInt(moduleId);
            tk.transact(1, d, r, 0);
            r.readException();
            return r.readStrongBinder();
        } catch (Throwable ignored) {
            return null;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    private static void sendCmd(IBinder mod, int cmdCode, int[] ints) {
        Parcel d = Parcel.obtain();
        try {
            d.writeInterfaceToken(D_MODULE);
            d.writeInt(cmdCode);
            d.writeIntArray(ints);
            d.writeFloatArray(null);
            d.writeStringArray(null);
            mod.transact(1, d, null, IBinder.FLAG_ONEWAY);
        } catch (Throwable ignored) {
        } finally {
            d.recycle();
        }
    }

    private static void register(IBinder mod, IBinder cb, int code) {
        Parcel d = Parcel.obtain();
        try {
            d.writeInterfaceToken(D_MODULE);
            d.writeStrongBinder(cb);
            d.writeInt(code);
            d.writeInt(1);
            mod.transact(3, d, null, IBinder.FLAG_ONEWAY);
        } catch (Throwable ignored) {
        } finally {
            d.recycle();
        }
    }

    private static void unregister(IBinder mod, IBinder cb, int code) {
        Parcel d = Parcel.obtain();
        try {
            d.writeInterfaceToken(D_MODULE);
            d.writeStrongBinder(cb);
            d.writeInt(code);
            mod.transact(4, d, null, IBinder.FLAG_ONEWAY);
        } catch (Throwable ignored) {
        } finally {
            d.recycle();
        }
    }

    private final Binder cbRadio = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                if (reply != null) reply.writeString(D_CALLBACK);
                return true;
            }
            if (code == 1) {
                try {
                    data.enforceInterface(D_CALLBACK);
                    int uCode = data.readInt();
                    int[] ints = data.createIntArray();
                    data.createFloatArray();
                    String[] strs = data.createStringArray();
                    int v = (ints != null && ints.length > 0) ? ints[0] : Integer.MIN_VALUE;
                    String s = (strs != null && strs.length > 0 && strs[0] != null) ? strs[0].trim() : "";
                    boolean changed = false;
                    if (uCode == U_RADIO_BAND && v != Integer.MIN_VALUE) {
                        curAm = (v < 65536);
                        changed = true;
                    } else if (uCode == U_RADIO_FREQ && v > 0) {
                        int norm = v;
                        if (!curAm && norm > 20000) norm = norm / 10;
                        curFreqRaw = norm;
                        changed = true;
                    } else if (uCode == U_RADIO_PS) {
                        curPs = s;
                        changed = true;
                    }
                    if (changed && listener != null && !closed) {
                        final boolean am = curAm;
                        final int fr = curFreqRaw;
                        final String ps = curPs;
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (!closed && listener != null) listener.onFytRadioUpdate(am, fr, ps);
                            }
                        });
                    }
                } catch (Throwable ignored) {}
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    };
}
