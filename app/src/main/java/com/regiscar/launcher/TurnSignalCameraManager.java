package com.regiscar.launcher;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.os.Binder;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.lang.reflect.Method;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Listens for 12V turn-signal trigger wire events (red wires wired to the K4811 360 harness)
 * as well as CANBUS turn-signal broadcasts and SystemProperties, applying smart 12V blinker
 * debounce/hold (default 2.0s) and automatic Left+Right Hazard fusion.
 *
 * When active, streams live Left / Right camera crops via K4811's exported AVM SharedMemory
 * service (com.ivicar.avm / com.nwd.360.ACTION_GDCAMERA_SERVICE) with fallback to direct
 * Android Camera preview, disconnecting immediately when the turn signal ends.
 */
@SuppressWarnings("deprecation")
public class TurnSignalCameraManager {

    public static final int SIGNAL_OFF = 0;
    public static final int SIGNAL_LEFT = 1;
    public static final int SIGNAL_RIGHT = 2;
    public static final int SIGNAL_HAZARD = 3;

    public interface Listener {
        void onTurnSignalStateChanged(int signalMode);
        void onTurnSignalFrames(Bitmap leftBmp, Bitmap rightBmp, boolean liveVideo, String status);
    }

    // Shared config read from /sdcard/RegisCar/360_turn_signal.json (written by RegisCar 360 v2.4.0+)
    private boolean cfgEnabled = false; // Default OFF until enabled in RegisCar 360 settings!
    private int cfgHoldMs = 2000;
    private boolean cfgSuppressOem = true;
    private int cfgQuadPreset = 0;
    private int cfgLayoutMode = 0; // 0=AUTO, 1=1x4, 2=2x2, 3=SINGLE

    private final Context ctx;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean started = false;
    private boolean receiverRegistered = false;

    // 12V pulsing-wire state & debounce
    private int activeSignal = SIGNAL_OFF;
    private long lastLeftPulseMs = 0L;
    private long lastRightPulseMs = 0L;
    private long holdUntilMs = 0L;
    private int lastPropRaw = -1;

    // Live camera streaming (AVM SharedMemory primary + Camera1 fallback)
    private static final String SERVICE_ACTION = "com.nwd.360.ACTION_GDCAMERA_SERVICE";
    private static final String SERVICE_PKG = "com.ivicar.avm";
    private static final String DESC_SERVICE = "com.autonavi.amapauto.gdarcameraservice.IGDCameraService";
    private static final String DESC_CALLBACK = "com.autonavi.amapauto.gdarcameraservice.IGDCameraStateCallBack";
    private static final String CLIENT_ID = "com.regiscar.launcher.turncam";

    private static final int TX_REGISTER_CB = 1;
    private static final int TX_UNREGISTER_CB = 2;
    private static final int TX_IS_SUPPORT = 3;
    private static final int TX_IS_CONNECTED = 5;
    private static final int TX_INIT_CAMERA = 7;
    private static final int TX_OPEN_CAMERA = 8;
    private static final int TX_CLOSE_CAMERA = 9;
    private static final int TX_UNINIT_CAMERA = 10;

    private static final int CB_ON_CONNECTED = 1;
    private static final int CB_ON_DISCONNECTED = 2;
    private static final int CB_ON_OPENED = 3;
    private static final int CB_ON_CLOSED = 4;
    private static final int CB_ON_ERROR = 5;

    private static final int HEADER_SIZE = 20;
    private static final byte FLAG_CAN_READ = 0;
    private static final byte FLAG_CAN_WRITE = 1;

    private boolean cameraActive = false;
    private boolean avmBound = false;
    private IBinder avmService;
    private ParcelFileDescriptor avmPfd;
    private Thread avmReaderThread;
    private final AtomicBoolean avmReading = new AtomicBoolean(false);
    private volatile int avmW = 1280;
    private volatile int avmH = 720;
    private volatile int avmFrameSz = 1280 * 720 * 3 / 2;
    private volatile long avmFrameCount = 0;

    // Fallback Camera1
    private Camera fallbackCam;
    private SurfaceTexture fallbackTex;
    private int fallbackW = 640;
    private int fallbackH = 480;

    // Reusable decode buffers (avoid GC pressure at ~15 fps)
    private long lastDecodeMs = 0L;
    private int[] leftArgbBuf;
    private int[] rightArgbBuf;
    private Bitmap leftBitmap;
    private Bitmap rightBitmap;
    private String lastCamStatus = "Conectando câmera 360°...";
    private boolean hasLiveFrames = false;

    private final Runnable holdExpireTask = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            long now = System.currentTimeMillis();
            if (activeSignal != SIGNAL_OFF && now >= holdUntilMs) {
                setActiveSignal(SIGNAL_OFF);
            }
        }
    };

    private final Runnable avmFallbackCheckTask = new Runnable() {
        @Override
        public void run() {
            if (!cameraActive || avmFrameCount > 0) return;
            // AVM service didn't deliver frames within 1.2s -> try direct Camera fallback
            openFallbackCamera();
        }
    };

    private final Runnable sysPropPoller = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            if (cfgEnabled) {
                int sig = pollTurnSignalSystemProperties();
                if (sig > 0) {
                    onSignalPulse(sig, cfgHoldMs);
                } else if (sig == 0 && lastPropRaw > 0) {
                    // Property explicitly dropped back to 0 (blinker OFF phase on 12V wire) -> let holdMs smooth it!
                }
                lastPropRaw = sig;
            }
            ui.postDelayed(this, 260L);
        }
    };

    private final BroadcastReceiver signalReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String act = intent.getAction();
            if (act == null) return;

            if ("com.regiscar.cam360.TURN_SIGNAL_CFG_CHANGED".equals(act)) {
                reloadConfigFromDisk();
                if (!cfgEnabled && activeSignal != SIGNAL_OFF) {
                    setActiveSignal(SIGNAL_OFF);
                }
                return;
            }

            if ("com.regiscar.action.TEST_TURN_SIGNAL".equals(act)) {
                reloadConfigFromDisk();
                int sig = intent.getIntExtra("extra_turnsignals",
                        intent.getIntExtra("signal", SIGNAL_OFF));
                int dur = intent.getIntExtra("duration_ms", 5000);
                if (sig <= 0) {
                    setActiveSignal(SIGNAL_OFF);
                } else {
                    if (!cfgEnabled) cfgEnabled = true;
                    onSignalPulse(sig, Math.max(1500, Math.min(15000, dur)));
                }
                return;
            }

            if (!cfgEnabled) return;

            int parsed = parseTurnSignalFromIntent(intent);
            if (parsed > 0) {
                onSignalPulse(parsed, cfgHoldMs);
            }
        }
    };

    public TurnSignalCameraManager(Context context, Listener listener) {
        this.ctx = context.getApplicationContext();
        this.listener = listener;
        reloadConfigFromDisk();
    }

    public void reloadConfigFromDisk() {
        try {
            File f = new File(Environment.getExternalStorageDirectory(), "RegisCar/360_turn_signal.json");
            if (f.exists() && f.length() > 5) {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject o = new JSONObject(sb.toString());
                cfgEnabled = o.optBoolean("enabled", false);
                cfgHoldMs = Math.max(1000, Math.min(5000, o.optInt("holdMs", 2000)));
                cfgSuppressOem = o.optBoolean("suppressOem", true);
                cfgQuadPreset = o.optInt("quadPreset", 0);
                cfgLayoutMode = o.optInt("layoutMode", 0);
            }
        } catch (Exception ignored) {}
    }

    public boolean isEnabled() {
        return cfgEnabled;
    }

    public int getActiveSignal() {
        return activeSignal;
    }

    public void start() {
        reloadConfigFromDisk();
        if (started) return;
        started = true;
        if (!receiverRegistered) {
            IntentFilter f = new IntentFilter();
            f.addAction("com.regiscar.cam360.TURN_SIGNAL_CFG_CHANGED");
            f.addAction("com.regiscar.action.TEST_TURN_SIGNAL");
            // K4811 / NWD / AVM / FYT / TS / XYAuto / SYU 12V & CANBUS turn-signal broadcasts
            f.addAction("com.nwd.action.360.lightsignals.state");
            f.addAction("com.nwd.action.ACTION_TURN_SIGNAL");
            f.addAction("com.nwd.action.ACTION_LAMP_STATE");
            f.addAction("com.android.action.ACTION_LAMP_STATE");
            f.addAction("com.fyt.action.LIGHT_STATE");
            f.addAction("com.ts.MainUI.TURN_SIGNAL");
            f.addAction("com.xyauto.action.TURN_LIGHT");
            f.addAction("com.syu.canbus.TURN_LIGHT");
            f.addAction("com.percherry.roundadas.LOOK_AROUND_360_CAN");
            try {
                ctx.registerReceiver(signalReceiver, f);
                receiverRegistered = true;
            } catch (Exception ignored) {}
        }
        ui.removeCallbacks(sysPropPoller);
        ui.postDelayed(sysPropPoller, 400L);
    }

    public void stop() {
        started = false;
        ui.removeCallbacks(sysPropPoller);
        ui.removeCallbacks(holdExpireTask);
        ui.removeCallbacks(avmFallbackCheckTask);
        if (receiverRegistered) {
            try { ctx.unregisterReceiver(signalReceiver); } catch (Exception ignored) {}
            receiverRegistered = false;
        }
        setActiveSignal(SIGNAL_OFF);
    }

    public void release() {
        stop();
        stopCameraStream();
        if (leftBitmap != null && !leftBitmap.isRecycled()) leftBitmap.recycle();
        if (rightBitmap != null && !rightBitmap.isRecycled()) rightBitmap.recycle();
        leftBitmap = null;
        rightBitmap = null;
    }

    public void dismissNow() {
        lastLeftPulseMs = 0L;
        lastRightPulseMs = 0L;
        holdUntilMs = 0L;
        setActiveSignal(SIGNAL_OFF);
    }

    private void onSignalPulse(int rawSignal, int holdWindowMs) {
        if (rawSignal <= 0) return;
        long now = System.currentTimeMillis();
        int resolved = rawSignal;

        if (rawSignal == SIGNAL_LEFT) {
            lastLeftPulseMs = now;
            if (now - lastRightPulseMs <= 1200L) {
                resolved = SIGNAL_HAZARD;
            }
        } else if (rawSignal == SIGNAL_RIGHT) {
            lastRightPulseMs = now;
            if (now - lastLeftPulseMs <= 1200L) {
                resolved = SIGNAL_HAZARD;
            }
        } else if (rawSignal == SIGNAL_HAZARD) {
            lastLeftPulseMs = now;
            lastRightPulseMs = now;
            resolved = SIGNAL_HAZARD;
        }

        // Suppress OEM 360 fullscreen window when turn-signal fires so our Launcher/Cockpit overlay stays visible
        if (cfgSuppressOem) {
            try { ctx.sendBroadcast(new Intent("com.nwd.action.360.activity.out")); } catch (Exception ignored) {}
        }

        holdUntilMs = now + Math.max(1200, holdWindowMs);
        ui.removeCallbacks(holdExpireTask);
        ui.postDelayed(holdExpireTask, Math.max(1200, holdWindowMs) + 60L);

        setActiveSignal(resolved);
    }

    private void setActiveSignal(final int newSignal) {
        boolean changed = (this.activeSignal != newSignal);
        this.activeSignal = newSignal;

        if (newSignal == SIGNAL_OFF) {
            stopCameraStream();
        } else if (!cameraActive) {
            startCameraStream();
        }

        if (changed && listener != null) {
            ui.post(new Runnable() {
                @Override public void run() {
                    listener.onTurnSignalStateChanged(newSignal);
                }
            });
        }
    }

    private int parseTurnSignalFromIntent(Intent intent) {
        // 1. Primary K4811 / AVM integer codes: 0=Off, 1=Left, 2=Right, 3=Hazard
        String[] intKeys = new String[]{
                "extra_turnsignals", "turnsignals", "turn_signal", "turnSignal",
                "turn_light", "light_state", "lamp_state", "state", "status", "value", "cmd"
        };
        for (String k : intKeys) {
            if (intent.hasExtra(k)) {
                try {
                    int v = intent.getIntExtra(k, -1);
                    if (v == 1 || v == 2 || v == 3) return v;
                    if (v == 0) return 0;
                    // Some MCU ROMs send bitmasks or string codes
                    String sv = intent.getStringExtra(k);
                    int sp = parseTurnSignalString(sv);
                    if (sp >= 0) return sp;
                } catch (Exception ignored) {}
            }
        }
        // 2. Separate boolean extras (left / right / hazard)
        boolean bL = intent.getBooleanExtra("left", false) || intent.getBooleanExtra("left_turn", false)
                || intent.getIntExtra("left", 0) == 1;
        boolean bR = intent.getBooleanExtra("right", false) || intent.getBooleanExtra("right_turn", false)
                || intent.getIntExtra("right", 0) == 1;
        boolean bH = intent.getBooleanExtra("hazard", false) || intent.getBooleanExtra("double_flash", false)
                || intent.getIntExtra("hazard", 0) == 1;
        if (bH || (bL && bR)) return SIGNAL_HAZARD;
        if (bL) return SIGNAL_LEFT;
        if (bR) return SIGNAL_RIGHT;
        return -1;
    }

    private static int parseTurnSignalString(String s) {
        if (s == null) return -1;
        String u = s.trim().toUpperCase(Locale.US);
        if (u.isEmpty()) return -1;
        if ("3".equals(u) || u.contains("HAZARD") || u.contains("BOTH") || u.contains("DOUBLE") || u.contains("ALERT")) return SIGNAL_HAZARD;
        if ("1".equals(u) || u.contains("LEFT") || "L".equals(u)) return SIGNAL_LEFT;
        if ("2".equals(u) || u.contains("RIGHT") || "R".equals(u)) return SIGNAL_RIGHT;
        if ("0".equals(u) || u.contains("OFF") || u.contains("NONE")) return SIGNAL_OFF;
        return -1;
    }

    private static int pollTurnSignalSystemProperties() {
        String[] keys = new String[]{
                "sys.nwd.turn_light",
                "sys.nwd.light_signal",
                "sys.fyt.turn_signal",
                "sys.car.turnlight",
                "persist.nwd.turn_light"
        };
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            for (String k : keys) {
                String val = (String) get.invoke(null, k, "");
                int parsed = parseTurnSignalString(val);
                if (parsed > 0) return parsed;
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    // =========================================================================
    // LIVE CAMERA STREAMING (K4811 AVM SharedMemory + Android Camera Fallback)
    // =========================================================================

    private void startCameraStream() {
        cameraActive = true;
        hasLiveFrames = false;
        avmFrameCount = 0;
        lastCamStatus = "Conectando câmera 360°...";
        notifyFramesToUi();

        boolean bound = false;
        try {
            Intent intent = new Intent(SERVICE_ACTION);
            intent.setPackage(SERVICE_PKG);
            bound = ctx.bindService(intent, avmConn, Context.BIND_AUTO_CREATE);
            avmBound = bound;
        } catch (Exception ignored) {
            avmBound = false;
        }

        ui.removeCallbacks(avmFallbackCheckTask);
        if (bound) {
            ui.postDelayed(avmFallbackCheckTask, 1200L);
        } else {
            openFallbackCamera();
        }
    }

    private void stopCameraStream() {
        cameraActive = false;
        ui.removeCallbacks(avmFallbackCheckTask);
        stopAvmReader();
        IBinder svc = avmService;
        if (svc != null) {
            try { callAvmSimpleString(svc, TX_CLOSE_CAMERA); } catch (Exception ignored) {}
            try { callAvmSimpleString(svc, TX_UNINIT_CAMERA); } catch (Exception ignored) {}
            try { callAvmCallbackBinder(svc, TX_UNREGISTER_CB); } catch (Exception ignored) {}
        }
        avmService = null;
        if (avmBound) {
            try { ctx.unbindService(avmConn); } catch (Exception ignored) {}
            avmBound = false;
        }
        closeFallbackCamera();
        hasLiveFrames = false;
    }

    private final ServiceConnection avmConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            avmService = service;
            if (!cameraActive) return;
            new Thread(new Runnable() {
                @Override public void run() { startAvmHandshake(); }
            }, "TurnCam-AvmHandshake").start();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            avmService = null;
            stopAvmReader();
        }
    };

    private final Binder avmCallbackBinder = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            switch (code) {
                case INTERFACE_TRANSACTION:
                    if (reply != null) reply.writeString(DESC_CALLBACK);
                    return true;
                case CB_ON_CONNECTED:
                    data.enforceInterface(DESC_CALLBACK);
                    if (reply != null) reply.writeNoException();
                    return true;
                case CB_ON_DISCONNECTED:
                    data.enforceInterface(DESC_CALLBACK);
                    stopAvmReader();
                    if (reply != null) reply.writeNoException();
                    return true;
                case CB_ON_OPENED:
                    data.enforceInterface(DESC_CALLBACK);
                    ParcelFileDescriptor pfd = null;
                    if (data.readInt() != 0) {
                        pfd = ParcelFileDescriptor.CREATOR.createFromParcel(data);
                    }
                    int w = 1280, h = 720, sz = 0;
                    if (data.readInt() != 0) {
                        data.readInt(); // fmt
                        data.readInt(); // dType
                        data.readInt(); // useType
                        w = data.readInt();
                        h = data.readInt();
                        data.readString(); // camId
                        sz = data.readInt();
                    }
                    data.readString(); // clientId
                    if (reply != null) reply.writeNoException();
                    handleAvmOpened(pfd, w, h, sz);
                    return true;
                case CB_ON_CLOSED:
                    data.enforceInterface(DESC_CALLBACK);
                    data.readInt();
                    data.readString();
                    stopAvmReader();
                    if (reply != null) reply.writeNoException();
                    return true;
                case CB_ON_ERROR:
                    data.enforceInterface(DESC_CALLBACK);
                    data.readInt();
                    data.readString();
                    if (reply != null) reply.writeNoException();
                    return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    };

    private void startAvmHandshake() {
        IBinder svc = avmService;
        if (svc == null || !cameraActive) return;
        try {
            callAvmCallbackBinder(svc, TX_REGISTER_CB);
            callAvmSimpleString(svc, TX_IS_SUPPORT);
            callAvmSimpleString(svc, TX_IS_CONNECTED);
            callAvmInitCamera(svc, 17, 0, 0, 1280, 720, "0");
            callAvmSimpleString(svc, TX_OPEN_CAMERA);
        } catch (Exception ignored) {}
    }

    private boolean callAvmSimpleString(IBinder svc, int txCode) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_SERVICE);
            data.writeString(CLIENT_ID);
            svc.transact(txCode, data, reply, 0);
            reply.readException();
            return reply.readInt() != 0;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private boolean callAvmCallbackBinder(IBinder svc, int txCode) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_SERVICE);
            data.writeString(CLIENT_ID);
            data.writeStrongBinder(avmCallbackBinder);
            svc.transact(txCode, data, reply, 0);
            reply.readException();
            return reply.readInt() != 0;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private boolean callAvmInitCamera(IBinder svc, int fmt, int dataType, int useType, int w, int h, String camId) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_SERVICE);
            data.writeString(CLIENT_ID);
            data.writeInt(1);
            data.writeInt(fmt);
            data.writeInt(dataType);
            data.writeInt(useType);
            data.writeInt(w);
            data.writeInt(h);
            data.writeString(camId);
            data.writeInt(0);
            svc.transact(TX_INIT_CAMERA, data, reply, 0);
            reply.readException();
            return reply.readInt() != 0;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private void handleAvmOpened(final ParcelFileDescriptor pfd, int w, int h, int sz) {
        stopAvmReader();
        if (pfd == null || !cameraActive) return;
        avmPfd = pfd;
        avmW = (w > 160 && w <= 3840) ? w : 1280;
        avmH = (h > 120 && h <= 2880) ? h : 720;
        int exp = avmW * avmH * 3 / 2;
        avmFrameSz = (sz >= exp) ? sz : exp;
        avmReading.set(true);
        lastCamStatus = "AVM 360° " + avmW + "×" + avmH;

        avmReaderThread = new Thread(new Runnable() {
            @Override
            public void run() {
                readAvmSharedMemoryLoop(pfd);
            }
        }, "TurnCam-ShmReader");
        avmReaderThread.start();
    }

    private void readAvmSharedMemoryLoop(ParcelFileDescriptor pfd) {
        final int yuvBytes = avmW * avmH * 3 / 2;
        final int mapLen = Math.max(HEADER_SIZE + avmFrameSz, HEADER_SIZE + yuvBytes);
        byte[] frameBuf = new byte[yuvBytes];
        byte[] hdr = new byte[HEADER_SIZE];

        MappedByteBuffer mapped = null;
        FileChannel rwCh = null;
        try {
            RandomAccessFile raf = new RandomAccessFile("/proc/self/fd/" + pfd.getFd(), "rw");
            rwCh = raf.getChannel();
            mapped = rwCh.map(FileChannel.MapMode.READ_WRITE, 0, mapLen);
        } catch (Throwable ignored) {
            mapped = null;
        }

        if (mapped != null) {
            try {
                mapped.put(0, FLAG_CAN_WRITE);
                while (avmReading.get() && cameraActive) {
                    if (mapped.get(0) == FLAG_CAN_READ) {
                        for (int i = 0; i < HEADER_SIZE; i++) hdr[i] = mapped.get(i);
                        int off = readBigEndianInt(hdr, 2);
                        if (off < HEADER_SIZE || off + yuvBytes > mapLen) off = HEADER_SIZE;
                        mapped.position(off);
                        mapped.get(frameBuf, 0, yuvBytes);
                        mapped.put(0, FLAG_CAN_WRITE);
                        avmFrameCount++;
                        processNv21Frame(frameBuf, avmW, avmH);
                    } else {
                        Thread.sleep(16);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                try { if (rwCh != null) rwCh.close(); } catch (Exception ignored) {}
            }
            return;
        }

        FileInputStream fis = null;
        try {
            fis = new FileInputStream(pfd.getFileDescriptor());
            while (avmReading.get() && cameraActive) {
                fis.getChannel().position(0);
                int rHdr = fis.read(hdr, 0, HEADER_SIZE);
                if (rHdr == HEADER_SIZE && hdr[0] == FLAG_CAN_READ) {
                    int off = readBigEndianInt(hdr, 2);
                    if (off < HEADER_SIZE) off = HEADER_SIZE;
                    fis.getChannel().position(off);
                    int got = 0;
                    while (got < yuvBytes) {
                        int n = fis.read(frameBuf, got, yuvBytes - got);
                        if (n <= 0) break;
                        got += n;
                    }
                    if (got == yuvBytes) {
                        avmFrameCount++;
                        processNv21Frame(frameBuf, avmW, avmH);
                    }
                }
                Thread.sleep(45);
            }
        } catch (Throwable ignored) {
        } finally {
            try { if (fis != null) fis.close(); } catch (Exception ignored) {}
        }
    }

    private void stopAvmReader() {
        avmReading.set(false);
        if (avmReaderThread != null) {
            try { avmReaderThread.join(220); } catch (Exception ignored) {}
            avmReaderThread = null;
        }
        if (avmPfd != null) {
            try { avmPfd.close(); } catch (Exception ignored) {}
            avmPfd = null;
        }
    }

    private void openFallbackCamera() {
        if (!cameraActive || fallbackCam != null) return;
        try {
            int nCams = Camera.getNumberOfCameras();
            if (nCams <= 0) {
                lastCamStatus = "Aguardando câmera 360° (modo simulação)";
                notifyFramesToUi();
                return;
            }
            // Prefer secondary / 360 camera ID 1 on K4811 if present, else 0
            int camId = (nCams > 1) ? 1 : 0;
            try {
                fallbackCam = Camera.open(camId);
            } catch (Exception e) {
                if (camId != 0) fallbackCam = Camera.open(0);
            }
            if (fallbackCam == null) {
                lastCamStatus = "Câmera ocupada pelo sistema 360°";
                notifyFramesToUi();
                return;
            }
            Camera.Parameters params = fallbackCam.getParameters();
            params.setPreviewFormat(ImageFormat.NV21);
            List<Camera.Size> sizes = params.getSupportedPreviewSizes();
            if (sizes != null && !sizes.isEmpty()) {
                Camera.Size best = sizes.get(0);
                for (Camera.Size s : sizes) {
                    if (s.width == 1280 && s.height == 2880) { best = s; break; }
                    if (s.width == 1280 && s.height == 720) { best = s; }
                }
                fallbackW = best.width;
                fallbackH = best.height;
                params.setPreviewSize(fallbackW, fallbackH);
            }
            fallbackCam.setParameters(params);
            fallbackTex = new SurfaceTexture(10);
            fallbackCam.setPreviewTexture(fallbackTex);
            int bufSize = fallbackW * fallbackH * 3 / 2;
            fallbackCam.addCallbackBuffer(new byte[bufSize]);
            fallbackCam.addCallbackBuffer(new byte[bufSize]);
            fallbackCam.setPreviewCallbackWithBuffer(new Camera.PreviewCallback() {
                @Override
                public void onPreviewFrame(byte[] data, Camera camera) {
                    if (cameraActive && data != null) {
                        processNv21Frame(data, fallbackW, fallbackH);
                    }
                    try { camera.addCallbackBuffer(data); } catch (Exception ignored) {}
                }
            });
            fallbackCam.startPreview();
            lastCamStatus = "Câmera 360° " + fallbackW + "×" + fallbackH;
        } catch (Throwable t) {
            closeFallbackCamera();
            lastCamStatus = "Aguardando vídeo 360°";
            notifyFramesToUi();
        }
    }

    private void closeFallbackCamera() {
        if (fallbackCam != null) {
            try { fallbackCam.setPreviewCallbackWithBuffer(null); } catch (Exception ignored) {}
            try { fallbackCam.stopPreview(); } catch (Exception ignored) {}
            try { fallbackCam.release(); } catch (Exception ignored) {}
            fallbackCam = null;
        }
        if (fallbackTex != null) {
            try { fallbackTex.release(); } catch (Exception ignored) {}
            fallbackTex = null;
        }
    }

    /**
     * Extracts Left and/or Right camera band from NV21 (1x4 vertical K4811 or 2x2 quad)
     * at ~15 fps with 2x subsampling for ultra-low CPU & RAM usage.
     */
    private void processNv21Frame(byte[] nv21, int w, int h) {
        if (!cameraActive || activeSignal == SIGNAL_OFF) return;
        long now = System.currentTimeMillis();
        if (now - lastDecodeMs < 66L) return; // cap at ~15 fps
        lastDecodeMs = now;
        if (nv21 == null || nv21.length < w * h * 3 / 2) return;

        boolean isSingle = (cfgLayoutMode == 3);
        boolean is1x4 = (cfgLayoutMode == 1) || (cfgLayoutMode == 0 && h > w * 1.4f);

        int[] slotMap = getSlotMap(is1x4);
        int leftSlot = slotMap[2];
        int rightSlot = slotMap[3];

        boolean needLeft = (activeSignal == SIGNAL_LEFT || activeSignal == SIGNAL_HAZARD);
        boolean needRight = (activeSignal == SIGNAL_RIGHT || activeSignal == SIGNAL_HAZARD);

        if (needLeft) {
            int[] r = computeSlotRect(leftSlot, w, h, is1x4, isSingle);
            leftBitmap = decodeNv21CropToBitmap(nv21, w, h, r[0], r[1], r[2], r[3], leftBitmap, true);
        }
        if (needRight) {
            int[] r = computeSlotRect(rightSlot, w, h, is1x4, isSingle);
            rightBitmap = decodeNv21CropToBitmap(nv21, w, h, r[0], r[1], r[2], r[3], rightBitmap, false);
        }

        hasLiveFrames = true;
        notifyFramesToUi();
    }

    private int[] getSlotMap(boolean is1x4Vertical) {
        if (is1x4Vertical) {
            if (cfgQuadPreset == 1) return new int[]{0, 1, 2, 3};
            if (cfgQuadPreset == 2) return new int[]{3, 0, 2, 1};
            if (cfgQuadPreset == 3) return new int[]{0, 3, 1, 2};
            return new int[]{3, 0, 1, 2}; // K4811 native: 0=Rear, 1=Left, 2=Right, 3=Front
        } else {
            if (cfgQuadPreset == 1) return new int[]{0, 1, 2, 3};
            if (cfgQuadPreset == 2) return new int[]{0, 2, 1, 3};
            if (cfgQuadPreset == 3) return new int[]{1, 0, 3, 2};
            return new int[]{0, 2, 3, 1}; // K4811 2x2: TL=Front, TR=Right, BL=Rear, BR=Left
        }
    }

    private static int[] computeSlotRect(int slot, int w, int h, boolean is1x4, boolean isSingle) {
        if (isSingle) return new int[]{0, 0, w, h};
        if (is1x4) {
            int bandH = h / 4;
            int y0 = Math.max(0, Math.min(3, slot)) * bandH;
            return new int[]{0, y0, w, bandH};
        } else {
            int halfW = w / 2;
            int halfH = h / 2;
            int col = (slot == 1 || slot == 3) ? 1 : 0;
            int row = (slot == 2 || slot == 3) ? 1 : 0;
            return new int[]{col * halfW, row * halfH, halfW, halfH};
        }
    }

    private Bitmap decodeNv21CropToBitmap(byte[] nv21, int frameW, int frameH,
                                          int rx, int ry, int rw, int rh,
                                          Bitmap reuse, boolean isLeft) {
        int step = (rw > 480) ? 2 : 1;
        int outW = Math.max(2, rw / step);
        int outH = Math.max(2, rh / step);
        int total = outW * outH;

        int[] buf = isLeft ? leftArgbBuf : rightArgbBuf;
        if (buf == null || buf.length != total) {
            buf = new int[total];
            if (isLeft) leftArgbBuf = buf; else rightArgbBuf = buf;
        }
        Bitmap bmp = reuse;
        if (bmp == null || bmp.isRecycled() || bmp.getWidth() != outW || bmp.getHeight() != outH) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
            bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        }

        final int yPlane = frameW * frameH;
        int idx = 0;
        for (int oy = 0; oy < outH; oy++) {
            int sy = ry + oy * step;
            if (sy >= frameH) sy = frameH - 1;
            int yRow = sy * frameW;
            int uvRow = yPlane + (sy >> 1) * frameW;
            for (int ox = 0; ox < outW; ox++) {
                int sx = rx + ox * step;
                if (sx >= frameW) sx = frameW - 1;
                int yVal = (nv21[yRow + sx] & 0xFF) - 16;
                if (yVal < 0) yVal = 0;
                int uvOff = uvRow + (sx & ~1);
                int vVal = (nv21[uvOff] & 0xFF) - 128;
                int uVal = (nv21[uvOff + 1] & 0xFF) - 128;
                int y1192 = 1192 * yVal;
                int r = (y1192 + 1634 * vVal) >> 10;
                int g = (y1192 - 833 * vVal - 400 * uVal) >> 10;
                int b = (y1192 + 2066 * uVal) >> 10;
                if (r < 0) r = 0; else if (r > 255) r = 255;
                if (g < 0) g = 0; else if (g > 255) g = 255;
                if (b < 0) b = 0; else if (b > 255) b = 255;
                buf[idx++] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        bmp.setPixels(buf, 0, outW, 0, 0, outW, outH);
        return bmp;
    }

    private void notifyFramesToUi() {
        if (listener == null) return;
        final Bitmap l = leftBitmap;
        final Bitmap r = rightBitmap;
        final boolean live = hasLiveFrames;
        final String st = lastCamStatus;
        ui.post(new Runnable() {
            @Override public void run() {
                listener.onTurnSignalFrames(l, r, live, st);
            }
        });
    }

    private static int readBigEndianInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24)
                | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8)
                | (b[off + 3] & 0xFF);
    }
}
