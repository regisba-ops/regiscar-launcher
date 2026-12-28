package com.regiscar.launcher;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.SharedPreferences;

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
    private final List<Listener> listeners = new ArrayList<Listener>();
    private final ObdData data = new ObdData();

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
                    String low = info.name.toLowerCase(Locale.US);
                    info.looksLikeObd = low.contains("obd") || low.contains("elm") || low.contains("v-link")
                            || low.contains("vgate") || low.contains("konnwei") || low.contains("carista")
                            || low.contains("viecar") || low.contains("ecu");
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
            socket = openBestSppSocket(dev);
            if (socket == null) {
                data.statusText = "Não foi possível conectar a " + name + " (verifique se está plugado/ignição ligada)";
                data.connected = false;
                notifyListeners();
                running = false;
                return;
            }
            inStream = socket.getInputStream();
            outStream = socket.getOutputStream();

            data.statusText = "Inicializando ELM327 (" + name + ")...";
            notifyListeners();

            // Standard ELM327 AT init sequence
            sendAtCommand("ATZ", 1800);
            sendAtCommand("ATE0", 800);
            sendAtCommand("ATL0", 800);
            sendAtCommand("ATS0", 800);
            sendAtCommand("ATH0", 800);
            sendAtCommand("ATSP0", 1200);

            data.connected = true;
            data.demoMode = false;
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

    private BluetoothSocket openBestSppSocket(BluetoothDevice dev) {
        // 1. Standard secure SPP
        try {
            BluetoothSocket s = dev.createRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            return s;
        } catch (Exception ignored) {}
        // 2. Insecure SPP (many ELM327 v1.5/v2.1 adapters)
        try {
            BluetoothSocket s = dev.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            return s;
        } catch (Exception ignored) {}
        // 3. Reflection RFCOMM channel 1 fallback (head units with custom BT stacks)
        try {
            Method m = dev.getClass().getMethod("createRfcommSocket", int.class);
            BluetoothSocket s = (BluetoothSocket) m.invoke(dev, 1);
            s.connect();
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
