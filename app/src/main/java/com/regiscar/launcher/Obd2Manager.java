package com.regiscar.launcher;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Obd2Manager {
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34DD");
    private static final String PREFS = "regiscar_obd2_prefs";
    private static final String KEY_MAC = "obd_mac";
    private static final String KEY_NAME = "obd_name";
    private static final String KEY_AUTOCONNECT = "obd_autoconnect";

    public static class ObdData {
        public boolean connected = false;
        public boolean demoMode = false;
        public String statusText = "Desconectado";
        public String diagText = "";
        public int rpm = 0;
        public int speedKmh = 0;
        public int coolantTempC = 0;
        public double batteryVolts = 0.0;
        public int engineLoadPct = 0;
        public int throttlePct = 0;
        public int intakeTempC = 0;
        public List<String> dtcCodes = new ArrayList<String>();
        public long updatedAtMs = 0L;
    }

    public static class PairedDeviceInfo {
        public String name;
        public String address;
        public boolean looksLikeObd;
        public boolean isPaired = true;
        public int rssi = 0;
    }

    public interface ScanListener {
        void onScanDeviceListChanged(List<PairedDeviceInfo> devices, boolean scanning, String statusMsg);
    }

    public interface Listener {
        void onObdDataUpdated(ObdData data);
    }

    private static Obd2Manager instance;
    private static final Map<String, String> DTC_DESCRIPTIONS = new HashMap<String, String>();

    static {
        DTC_DESCRIPTIONS.put("P0100", "Circuito do sensor MAF (fluxo de ar)");
        DTC_DESCRIPTIONS.put("P0105", "Sensor de pressão absoluta do coletor (MAP)");
        DTC_DESCRIPTIONS.put("P0110", "Sensor de temperatura do ar de admissão (IAT)");
        DTC_DESCRIPTIONS.put("P0115", "Sensor de temperatura do motor (ECT)");
        DTC_DESCRIPTIONS.put("P0118", "Sinal alto no sensor de temperatura do motor");
        DTC_DESCRIPTIONS.put("P0120", "Sensor de posição da borboleta / acelerador (TPS)");
        DTC_DESCRIPTIONS.put("P0128", "Válvula termostática (motor abaixo da temp. ideal)");
        DTC_DESCRIPTIONS.put("P0130", "Sonda Lambda (Banco 1, Sensor 1)");
        DTC_DESCRIPTIONS.put("P0135", "Aquecedor da Sonda Lambda (Banco 1, Sensor 1)");
        DTC_DESCRIPTIONS.put("P0141", "Aquecedor da Sonda Lambda (Banco 1, Sensor 2)");
        DTC_DESCRIPTIONS.put("P0171", "Mistura ar/combustível muito pobre (Banco 1)");
        DTC_DESCRIPTIONS.put("P0172", "Mistura ar/combustível muito rica (Banco 1)");
        DTC_DESCRIPTIONS.put("P0300", "Falha de ignição aleatória / múltiplos cilindros");
        DTC_DESCRIPTIONS.put("P0301", "Falha de ignição detectada no Cilindro 1");
        DTC_DESCRIPTIONS.put("P0302", "Falha de ignição detectada no Cilindro 2");
        DTC_DESCRIPTIONS.put("P0303", "Falha de ignição detectada no Cilindro 3");
        DTC_DESCRIPTIONS.put("P0304", "Falha de ignição detectada no Cilindro 4");
        DTC_DESCRIPTIONS.put("P0325", "Sensor de detonação (Knock Sensor)");
        DTC_DESCRIPTIONS.put("P0335", "Sensor de rotação do virabrequim (CKP)");
        DTC_DESCRIPTIONS.put("P0340", "Sensor de fase do comando de válvulas (CMP)");
        DTC_DESCRIPTIONS.put("P0401", "Fluxo insuficiente na válvula EGR");
        DTC_DESCRIPTIONS.put("P0420", "Eficiência do catalisador abaixo do limite");
        DTC_DESCRIPTIONS.put("P0442", "Pequeno vazamento no sistema EVAP (canister)");
        DTC_DESCRIPTIONS.put("P0455", "Grande vazamento no sistema EVAP (tampa/tanque)");
        DTC_DESCRIPTIONS.put("P0500", "Sensor de velocidade do veículo (VSS)");
        DTC_DESCRIPTIONS.put("P0505", "Sistema de controle da marcha lenta (IAC)");
        DTC_DESCRIPTIONS.put("P0562", "Tensão baixa do sistema elétrico / bateria");
        DTC_DESCRIPTIONS.put("P0563", "Tensão alta do sistema elétrico / alternador");
        DTC_DESCRIPTIONS.put("P0700", "Falha no módulo de controle da transmissão (AT/CVT)");
        DTC_DESCRIPTIONS.put("U0100", "Perda de comunicação com o módulo do motor (ECM)");
    }

    private final Context ctx;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<Listener>();
    private final ObdData data = new ObdData();

    private final Map<String, PairedDeviceInfo> scannedMap = new HashMap<String, PairedDeviceInfo>();
    private ScanListener scanListener = null;
    private boolean scanReceiverRegistered = false;
    private boolean isScanningBt = false;
    private String pendingPairMac = "";
    private String pendingPairName = "";

    private final BroadcastReceiver btScanReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String act = intent.getAction();
            if (BluetoothDevice.ACTION_FOUND.equals(act)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (dev == null || dev.getAddress() == null) return;
                short rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (short) 0);
                addOrUpdateScannedDevice(dev, rssi);
                notifyScanListener("Buscando dispositivos Bluetooth próximos...");
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(act)) {
                isScanningBt = false;
                notifyScanListener("Busca concluída (" + scannedMap.size() + " dispositivos encontrados)");
            } else if (BluetoothDevice.ACTION_PAIRING_REQUEST.equals(act)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (dev != null && dev.getAddress() != null
                        && dev.getAddress().equalsIgnoreCase(pendingPairMac)) {
                    try {
                        dev.setPin("1234".getBytes("UTF-8"));
                    } catch (Throwable ignored) {}
                }
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(act)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (dev != null && dev.getAddress() != null) {
                    addOrUpdateScannedDevice(dev, 0);
                    int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE);
                    if (dev.getAddress().equalsIgnoreCase(pendingPairMac)) {
                        if (state == BluetoothDevice.BOND_BONDED) {
                            String n = !pendingPairName.isEmpty() ? pendingPairName : (dev.getName() != null ? dev.getName() : dev.getAddress());
                            String m = dev.getAddress();
                            pendingPairMac = "";
                            pendingPairName = "";
                            setSavedDevice(n, m);
                            connectSavedDevice();
                            notifyScanListener("Pareado com sucesso! Conectando ao OBD2...");
                        } else if (state == BluetoothDevice.BOND_NONE) {
                            pendingPairMac = "";
                            pendingPairName = "";
                            data.statusText = "Pareamento recusado — tente PIN 1234 ou 0000 no Bluetooth da central";
                            notifyListeners();
                            notifyScanListener("Pareamento não concluído. Tente pelo Bluetooth da central.");
                        }
                    }
                }
            }
        }
    };

    private BluetoothSocket socket;
    private InputStream inStream;
    private OutputStream outStream;
    private Thread workerThread;
    private volatile boolean running = false;
    private volatile boolean requestReadDtc = false;
    private volatile boolean requestClearDtc = false;

    public static synchronized Obd2Manager getInstance(Context ctx) {
        if (instance == null) {
            instance = new Obd2Manager(ctx.getApplicationContext());
        }
        return instance;
    }

    private Obd2Manager(Context ctx) {
        this.ctx = ctx;
        this.prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public synchronized void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyListeners() {
        List<Listener> copy;
        synchronized (this) {
            copy = new ArrayList<Listener>(listeners);
        }
        for (Listener l : copy) {
            try { l.onObdDataUpdated(data); } catch (Exception ignored) {}
        }
    }

    public ObdData getData() {
        return data;
    }

    public String getSavedDeviceMac() { return prefs.getString(KEY_MAC, ""); }
    public String getSavedDeviceName() { return prefs.getString(KEY_NAME, ""); }
    public boolean isAutoConnectEnabled() { return prefs.getBoolean(KEY_AUTOCONNECT, false); }
    public void setAutoConnectEnabled(boolean en) { prefs.edit().putBoolean(KEY_AUTOCONNECT, en).apply(); }

    public void setSavedDevice(String name, String mac) {
        prefs.edit().putString(KEY_NAME, name != null ? name : "").putString(KEY_MAC, mac != null ? mac : "").apply();
    }

    public static boolean looksLikeObdName(String name) {
        if (name == null) return false;
        String low = name.toLowerCase(Locale.US);
        return low.contains("obd") || low.contains("elm") || low.contains("v-link")
                || low.contains("vgate") || low.contains("konnwei") || low.contains("carista")
                || low.contains("viecar") || low.contains("veepeak") || low.contains("bafx")
                || low.contains("ancel") || low.contains("foxwell") || low.contains("scan")
                || low.contains("ecu") || low.contains("canbus");
    }

    private void addOrUpdateScannedDevice(BluetoothDevice d, int rssi) {
        if (d == null || d.getAddress() == null) return;
        String addr = d.getAddress().toUpperCase(Locale.US);
        PairedDeviceInfo info = scannedMap.get(addr);
        if (info == null) {
            info = new PairedDeviceInfo();
            info.address = addr;
            scannedMap.put(addr, info);
        }
        String nm = null;
        try { nm = d.getName(); } catch (Exception ignored) {}
        if (nm != null && !nm.trim().isEmpty()) {
            info.name = nm.trim();
        } else if (info.name == null || info.name.isEmpty()) {
            info.name = addr;
        }
        info.looksLikeObd = looksLikeObdName(info.name);
        try { info.isPaired = (d.getBondState() == BluetoothDevice.BOND_BONDED); } catch (Exception ignored) {}
        if (rssi != 0) info.rssi = rssi;
    }

    private List<PairedDeviceInfo> buildSortedScannedList() {
        List<PairedDeviceInfo> out = new ArrayList<PairedDeviceInfo>(scannedMap.values());
        Collections.sort(out, new Comparator<PairedDeviceInfo>() {
            @Override public int compare(PairedDeviceInfo a, PairedDeviceInfo b) {
                if (a.looksLikeObd != b.looksLikeObd) return a.looksLikeObd ? -1 : 1;
                if (a.isPaired != b.isPaired) return a.isPaired ? -1 : 1;
                if (a.rssi != 0 && b.rssi != 0 && a.rssi != b.rssi) return Integer.compare(b.rssi, a.rssi);
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return out;
    }

    private void notifyScanListener(final String msg) {
        final ScanListener l = scanListener;
        if (l == null) return;
        final List<PairedDeviceInfo> list = buildSortedScannedList();
        final boolean scanning = isScanningBt;
        mainHandler.post(new Runnable() {
            @Override public void run() {
                try { l.onScanDeviceListChanged(list, scanning, msg); } catch (Exception ignored) {}
            }
        });
    }

    public void startBluetoothScan(ScanListener listener) {
        this.scanListener = listener;
        scannedMap.clear();
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                isScanningBt = false;
                notifyScanListener("Bluetooth não encontrado neste dispositivo.");
                return;
            }
            if (!adapter.isEnabled()) {
                try { adapter.enable(); } catch (Exception ignored) {}
            }
            // Seed with already paired devices first
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice d : bonded) addOrUpdateScannedDevice(d, 0);
            }
            if (!scanReceiverRegistered) {
                IntentFilter f = new IntentFilter();
                f.addAction(BluetoothDevice.ACTION_FOUND);
                f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
                f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
                f.addAction(BluetoothDevice.ACTION_PAIRING_REQUEST);
                ctx.registerReceiver(btScanReceiver, f);
                scanReceiverRegistered = true;
            }
            try { if (adapter.isDiscovering()) adapter.cancelDiscovery(); } catch (Exception ignored) {}
            isScanningBt = adapter.startDiscovery();
            notifyScanListener(isScanningBt
                    ? "Buscando adaptadores OBD2 / Bluetooth próximos..."
                    : "Mostrando dispositivos pareados (ativa Bluetooth para descobrir novos)");
        } catch (Throwable t) {
            isScanningBt = false;
            notifyScanListener("Exibindo dispositivos pareados (" + t.getMessage() + ")");
        }
    }

    public void stopBluetoothScan() {
        scanListener = null;
        isScanningBt = false;
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null && adapter.isDiscovering()) adapter.cancelDiscovery();
        } catch (Exception ignored) {}
        if (scanReceiverRegistered) {
            try { ctx.unregisterReceiver(btScanReceiver); } catch (Exception ignored) {}
            scanReceiverRegistered = false;
        }
    }

    public void pairAndConnectDevice(String name, String mac) {
        if (mac == null || mac.trim().isEmpty()) return;
        String cleanMac = mac.trim().toUpperCase(Locale.US);
        String cleanName = (name == null || name.trim().isEmpty()) ? cleanMac : name.trim();
        setSavedDevice(cleanName, cleanMac);
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                connectSavedDevice();
                return;
            }
            try { if (adapter.isDiscovering()) adapter.cancelDiscovery(); } catch (Exception ignored) {}
            BluetoothDevice dev = adapter.getRemoteDevice(cleanMac);
            if (dev.getBondState() == BluetoothDevice.BOND_BONDED) {
                connectSavedDevice();
            } else {
                pendingPairMac = cleanMac;
                pendingPairName = cleanName;
                if (!scanReceiverRegistered) {
                    IntentFilter f = new IntentFilter();
                    f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
                    f.addAction(BluetoothDevice.ACTION_PAIRING_REQUEST);
                    ctx.registerReceiver(btScanReceiver, f);
                    scanReceiverRegistered = true;
                }
                data.statusText = "Pareando com " + cleanName + " (PIN padrão 1234 ou 0000)...";
                notifyListeners();
                boolean startedBond = false;
                if (Build.VERSION.SDK_INT >= 19) {
                    startedBond = dev.createBond();
                } else {
                    try {
                        Method m = dev.getClass().getMethod("createBond");
                        startedBond = Boolean.TRUE.equals(m.invoke(dev));
                    } catch (Exception ignored) {}
                }
                if (!startedBond) {
                    // Try direct insecure RFCOMM even without bond (many ELM327 work directly!)
                    connectSavedDevice();
                }
            }
        } catch (Throwable t) {
            connectSavedDevice();
        }
    }

    public List<PairedDeviceInfo> listPairedBluetoothDevices() {
        List<PairedDeviceInfo> out = new ArrayList<PairedDeviceInfo>();
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) return out;
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice d : bonded) {
                    PairedDeviceInfo info = new PairedDeviceInfo();
                    info.name = d.getName() != null ? d.getName() : d.getAddress();
                    info.address = d.getAddress();
                    info.looksLikeObd = looksLikeObdName(info.name);
                    info.isPaired = true;
                    out.add(info);
                }
            }
            Collections.sort(out, new Comparator<PairedDeviceInfo>() {
                @Override public int compare(PairedDeviceInfo a, PairedDeviceInfo b) {
                    if (a.looksLikeObd != b.looksLikeObd) return a.looksLikeObd ? -1 : 1;
                    return a.name.compareToIgnoreCase(b.name);
                }
            });
        } catch (Exception ignored) {}
        return out;
    }

    public void tryAutoConnectIfEnabled() {
        if (running || data.connected || data.demoMode) return;
        if (isAutoConnectEnabled() && !getSavedDeviceMac().isEmpty()) {
            connectSavedDevice();
        }
    }

    public void connectSavedDevice() {
        String mac = getSavedDeviceMac();
        if (mac == null || mac.isEmpty()) {
            data.connected = false;
            data.demoMode = false;
            data.statusText = "Escolha primeiro um adaptador ELM327 pareado";
            notifyListeners();
            return;
        }
        disconnect();
        running = true;
        final String targetMac = mac;
        final String targetName = getSavedDeviceName().isEmpty() ? mac : getSavedDeviceName();
        data.statusText = "Conectando a " + targetName + "...";
        notifyListeners();

        workerThread = new Thread(new Runnable() {
            @Override public void run() {
                runElm327Loop(targetMac, targetName);
            }
        }, "RegisCar-OBD2");
        workerThread.start();
    }

    public void startDemoSimulation() {
        disconnect();
        running = true;
        data.demoMode = true;
        data.connected = true;
        data.statusText = "Simulação Ativa (Modo Demo)";
        data.dtcCodes = new ArrayList<String>();
        data.dtcCodes.add("P0420");
        notifyListeners();

        workerThread = new Thread(new Runnable() {
            @Override public void run() {
                double t = 0;
                while (running) {
                    t += 0.35;
                    data.rpm = (int) Math.round(920 + 1850 * (0.5 + 0.5 * Math.sin(t)) + 450 * Math.abs(Math.sin(t * 2.1)));
                    data.speedKmh = (int) Math.round(Math.max(0, (data.rpm - 800) / 36.0));
                    data.coolantTempC = (int) Math.round(88 + 3 * Math.sin(t * 0.25));
                    data.batteryVolts = Math.round((14.1 + 0.15 * Math.sin(t * 0.5)) * 10.0) / 10.0;
                    data.engineLoadPct = (int) Math.round(22 + 45 * (0.5 + 0.5 * Math.sin(t)));
                    data.throttlePct = (int) Math.round(14 + 38 * (0.5 + 0.5 * Math.sin(t)));
                    data.intakeTempC = 34;
                    data.updatedAtMs = System.currentTimeMillis();

                    if (requestClearDtc) {
                        requestClearDtc = false;
                        data.dtcCodes.clear();
                    }
                    if (requestReadDtc) {
                        requestReadDtc = false;
                    }
                    notifyListeners();
                    try { Thread.sleep(500); } catch (InterruptedException e) { break; }
                }
            }
        }, "RegisCar-OBD2-Demo");
        workerThread.start();
    }

    public void disconnect() {
        running = false;
        closeSocket();
        if (workerThread != null) {
            workerThread.interrupt();
            workerThread = null;
        }
        data.connected = false;
        data.demoMode = false;
        data.statusText = "Desconectado";
        notifyListeners();
    }

    public void requestReadDtcCodes() {
        requestReadDtc = true;
    }

    public void requestClearDtcCodes() {
        requestClearDtc = true;
    }

    private void runElm327Loop(String mac, String name) {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                data.statusText = "Bluetooth desligado na central";
                data.connected = false;
                notifyListeners();
                running = false;
                return;
            }
            try { adapter.cancelDiscovery(); } catch (Exception ignored) {}

            BluetoothDevice dev = adapter.getRemoteDevice(mac);
            socket = null;
            for (int attempt = 1; attempt <= 2 && running && socket == null; attempt++) {
                data.statusText = "Conectando a " + name + " (tentativa " + attempt + "/2)...";
                notifyListeners();
                try { adapter.cancelDiscovery(); } catch (Exception ignored) {}
                socket = openBestSppSocket(dev);
                if (socket == null && attempt < 2 && running) {
                    try { Thread.sleep(850); } catch (InterruptedException ignored) { break; }
                }
            }
            if (socket == null) {
                data.statusText = "Não foi possível conectar a " + name + " (verifique ignição ligada e pareamento BT)";
                data.connected = false;
                notifyListeners();
                running = false;
                return;
            }
            inStream = socket.getInputStream();
            outStream = socket.getOutputStream();

            data.statusText = "Inicializando ELM327 (" + name + ")...";
            notifyListeners();

            // Standard ELM327 AT init sequence + chip identification + protocol fallback
            sendAtCommand("ATZ", 1800);
            String chipId = sendAtCommand("ATI", 800).replace("\r", " ").replace("\n", " ").trim();
            sendAtCommand("ATE0", 700);
            sendAtCommand("ATL0", 700);
            sendAtCommand("ATS0", 700);
            sendAtCommand("ATH0", 700);
            sendAtCommand("ATSP0", 1200);
            String probe = sendAtCommand("0100", 2500);
            if (probe.toUpperCase(Locale.US).contains("UNABLE") || probe.toUpperCase(Locale.US).contains("ERROR")) {
                // Fallback to CAN 11-bit 500k (most 2008+ cars) then ISO 9141-2 (2004-2008 cars like Honda Fit 2007!)
                sendAtCommand("ATSP6", 1000);
                String p6 = sendAtCommand("0100", 2000);
                if (p6.toUpperCase(Locale.US).contains("UNABLE") || p6.toUpperCase(Locale.US).contains("ERROR")) {
                    sendAtCommand("ATSP3", 1000);
                    sendAtCommand("0100", 2000);
                }
            }

            data.connected = true;
            data.demoMode = false;
            data.diagText = (chipId.isEmpty() ? "ELM327" : chipId) + (data.diagText.isEmpty() ? "" : (" • " + data.diagText));
            data.statusText = "Conectado • " + name;
            notifyListeners();

            int tick = 0;
            while (running) {
                // High-frequency live PIDs
                String rpmRaw = sendAtCommand("010C", 1200);
                int rpm = parseRpm(rpmRaw);
                if (rpm >= 0) data.rpm = rpm;

                String spdRaw = sendAtCommand("010D", 1000);
                int spd = parseSingleBytePid(spdRaw, "410D");
                if (spd >= 0) data.speedKmh = spd;

                // Medium-frequency PIDs (every ~1.5s)
                if (tick % 3 == 0) {
                    String coolRaw = sendAtCommand("0105", 1000);
                    int coolByte = parseSingleBytePid(coolRaw, "4105");
                    if (coolByte >= 0) data.coolantTempC = coolByte - 40;

                    String voltRaw = sendAtCommand("ATRV", 1000);
                    double v = parseVoltage(voltRaw);
                    if (v > 0) data.batteryVolts = v;
                }

                if (tick % 4 == 1) {
                    String loadRaw = sendAtCommand("0104", 1000);
                    int loadB = parseSingleBytePid(loadRaw, "4104");
                    if (loadB >= 0) data.engineLoadPct = Math.round(loadB * 100f / 255f);

                    String tpsRaw = sendAtCommand("0111", 1000);
                    int tpsB = parseSingleBytePid(tpsRaw, "4111");
                    if (tpsB >= 0) data.throttlePct = Math.round(tpsB * 100f / 255f);

                    String iatRaw = sendAtCommand("010F", 1000);
                    int iatB = parseSingleBytePid(iatRaw, "410F");
                    if (iatB >= 0) data.intakeTempC = iatB - 40;
                }

                // On-demand DTC read / clear
                if (requestClearDtc) {
                    requestClearDtc = false;
                    sendAtCommand("04", 2000);
                    data.dtcCodes = new ArrayList<String>();
                }
                if (requestReadDtc) {
                    requestReadDtc = false;
                    String dtcRaw = sendAtCommand("03", 2500);
                    data.dtcCodes = parseDtcCodes(dtcRaw);
                }

                data.updatedAtMs = System.currentTimeMillis();
                notifyListeners();
                tick++;
                try { Thread.sleep(350); } catch (InterruptedException e) { break; }
            }
        } catch (Exception e) {
            data.statusText = "Conexão OBD2 perdida: " + e.getMessage();
            data.connected = false;
            notifyListeners();
        } finally {
            closeSocket();
            running = false;
            if (!data.demoMode) {
                data.connected = false;
                notifyListeners();
            }
        }
    }

    private static boolean isLikelyPhoneDevice(BluetoothDevice dev) {
        if (dev == null) return false;
        try {
            android.bluetooth.BluetoothClass bc = dev.getBluetoothClass();
            if (bc != null && bc.getMajorDeviceClass() == android.bluetooth.BluetoothClass.Device.Major.PHONE) {
                return true;
            }
        } catch (Throwable ignored) {}
        try {
            String n = dev.getName();
            if (n != null) {
                String low = n.toLowerCase(Locale.US);
                if (low.contains("iphone") || low.contains("galaxy") || low.contains("samsung")
                        || low.contains("xiaomi") || low.contains("redmi") || low.contains("motorola")
                        || low.contains("pixel") || low.contains("moto g") || low.contains("celular")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private BluetoothSocket openBestSppSocket(BluetoothDevice dev) {
        if (isLikelyPhoneDevice(dev)) {
            data.statusText = "Dispositivo selecionado é um celular, não um scanner OBD2.";
            return null;
        }
        // 1. Insecure SPP first (fastest & most reliable on ELM327 v1.5/v2.1 + K4811 head units)
        try {
            BluetoothSocket s = dev.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            data.diagText = "Insecure SPP";
            return s;
        } catch (Exception ignored) {}
        // 2. Standard secure SPP
        try {
            BluetoothSocket s = dev.createRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            data.diagText = "Secure SPP";
            return s;
        } catch (Exception ignored) {}
        // 3. Reflection Insecure RFCOMM channel 1
        try {
            Method m = dev.getClass().getMethod("createInsecureRfcommSocket", int.class);
            BluetoothSocket s = (BluetoothSocket) m.invoke(dev, 1);
            s.connect();
            data.diagText = "RFCOMM Insecure ch1";
            return s;
        } catch (Exception ignored) {}
        // 4. Reflection RFCOMM channel 1
        try {
            Method m = dev.getClass().getMethod("createRfcommSocket", int.class);
            BluetoothSocket s = (BluetoothSocket) m.invoke(dev, 1);
            s.connect();
            data.diagText = "RFCOMM ch1";
            return s;
        } catch (Exception ignored) {}
        // 5. Reflection RFCOMM channel 2 (some v2.1 clones)
        try {
            Method m = dev.getClass().getMethod("createRfcommSocket", int.class);
            BluetoothSocket s = (BluetoothSocket) m.invoke(dev, 2);
            s.connect();
            data.diagText = "RFCOMM ch2";
            return s;
        } catch (Exception ignored) {}
        return null;
    }

    private String sendAtCommand(String cmd, long timeoutMs) throws Exception {
        if (outStream == null || inStream == null) return "";
        // Flush stale input bytes
        while (inStream.available() > 0) inStream.read();

        outStream.write((cmd + "\r").getBytes("US-ASCII"));
        outStream.flush();

        StringBuilder sb = new StringBuilder();
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (running && System.currentTimeMillis() < deadline) {
            if (inStream.available() > 0) {
                int b = inStream.read();
                if (b < 0) break;
                char ch = (char) b;
                if (ch == '>') break;
                sb.append(ch);
            } else {
                try { Thread.sleep(20); } catch (InterruptedException e) { break; }
            }
        }
        return sb.toString().trim();
    }

    private void closeSocket() {
        try { if (inStream != null) inStream.close(); } catch (Exception ignored) {}
        try { if (outStream != null) outStream.close(); } catch (Exception ignored) {}
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        inStream = null;
        outStream = null;
        socket = null;
    }

    // ---- OBD2 RESPONSE PARSERS ----
    private static String cleanHex(String raw) {
        if (raw == null) return "";
        return raw.toUpperCase(Locale.US).replaceAll("[^0-9A-F]", "");
    }

    private static int parseRpm(String raw) {
        String hex = cleanHex(raw);
        int idx = hex.indexOf("410C");
        if (idx < 0 || idx + 8 > hex.length()) return -1;
        try {
            int a = Integer.parseInt(hex.substring(idx + 4, idx + 6), 16);
            int b = Integer.parseInt(hex.substring(idx + 6, idx + 8), 16);
            return ((a * 256) + b) / 4;
        } catch (Exception e) {
            return -1;
        }
    }

    private static int parseSingleBytePid(String raw, String headerHex) {
        String hex = cleanHex(raw);
        int idx = hex.indexOf(headerHex);
        if (idx < 0 || idx + headerHex.length() + 2 > hex.length()) return -1;
        try {
            return Integer.parseInt(hex.substring(idx + headerHex.length(), idx + headerHex.length() + 2), 16);
        } catch (Exception e) {
            return -1;
        }
    }

    private static double parseVoltage(String raw) {
        if (raw == null) return 0;
        String clean = raw.replaceAll("[^0-9.]", "");
        if (clean.isEmpty()) return 0;
        try {
            double v = Double.parseDouble(clean);
            return (v >= 5.0 && v <= 20.0) ? Math.round(v * 10.0) / 10.0 : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static List<String> parseDtcCodes(String raw) {
        List<String> out = new ArrayList<String>();
        String hex = cleanHex(raw);
        int idx = hex.indexOf("43");
        if (idx < 0) return out;
        String payload = hex.substring(idx + 2);
        // Handle CAN byte-count prefix if payload length mod 4 == 2
        if (payload.length() % 4 == 2 && payload.length() >= 6) {
            payload = payload.substring(2);
        }
        char[] prefix = new char[]{'P', 'C', 'B', 'U'};
        for (int i = 0; i + 4 <= payload.length(); i += 4) {
            String word = payload.substring(i, i + 4);
            if ("0000".equals(word)) continue;
            try {
                int first = Integer.parseInt(word.substring(0, 1), 16);
                char letter = prefix[(first >> 2) & 0x03];
                int d1 = first & 0x03;
                String code = "" + letter + d1 + word.substring(1);
                if (!out.contains(code)) out.add(code);
            } catch (Exception ignored) {}
        }
        return out;
    }

    public static String describeDtc(String code) {
        if (code == null) return "";
        String desc = DTC_DESCRIPTIONS.get(code.toUpperCase(Locale.US));
        if (desc != null) return desc;
        if (code.startsWith("P")) return "Código de falha do motor / transmissão (Powertrain)";
        if (code.startsWith("C")) return "Código de falha de chassi / ABS";
        if (code.startsWith("B")) return "Código de falha de carroceria / conforto";
        if (code.startsWith("U")) return "Código de falha de rede / comunicação CAN";
        return "Código de diagnóstico OBD2";
    }
}
