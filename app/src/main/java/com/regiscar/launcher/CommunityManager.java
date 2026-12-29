package com.regiscar.launcher;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages REGISCAR Community features:
 * - Static Brazilian PIX BR Code (EMVCo + CRC16-CCITT-FALSE) for supporters
 * - Direct submission of Suggestions, Car Requests and Supporter Names to regisba2026@gmail.com
 * - Zero-secret GitHub sync (reads public community/apoiadores.json + generates pre-filled GitHub Issues
 *   that auto-update community/sugestoes.json, pedidos_carros.json and apoiadores.json via GitHub Actions)
 * - Local backup log in /sdcard/RegisCar/
 */
public class CommunityManager {
    public static final String PIX_KEY_EMV = "+5562996050321";
    public static final String PIX_KEY_DISPLAY = "(62) 99605-0321";
    public static final String PIX_BENEFICIARY_DISPLAY = "Ricardo Régis de Barros Alves";
    public static final String PIX_BENEFICIARY_EMV = "RICARDO REGIS B ALVES";
    public static final String PIX_BANK_DISPLAY = "Banco Itaú";
    public static final String PIX_CITY_EMV = "GOIANIA";
    public static final String PIX_TXID = "REGISCAR";

    public static final String TARGET_EMAIL = "regisba2026@gmail.com";
    private static final String FORMSUBMIT_ENDPOINT = "https://formsubmit.co/ajax/" + TARGET_EMAIL;
    public static final String GITHUB_REPO = "regisba-ops/regiscar-launcher";
    private static final String SUPPORTERS_RAW_URL =
            "https://raw.githubusercontent.com/" + GITHUB_REPO + "/main/community/apoiadores.json";
    private static final String INSTALLATIONS_RAW_URL =
            "https://raw.githubusercontent.com/" + GITHUB_REPO + "/main/community/instalacoes.json";
    private static final String INSTALL_PREFS = "regiscar_install_registry";

    public static class SubmitResult {
        public final boolean emailed;
        public final boolean savedLocally;
        public final String message;
        public final String githubIssueUrl;

        public SubmitResult(boolean emailed, boolean savedLocally, String message, String githubIssueUrl) {
            this.emailed = emailed;
            this.savedLocally = savedLocally;
            this.message = message;
            this.githubIssueUrl = githubIssueUrl;
        }
    }

    public static class Supporter {
        public final String name;
        public final String date;
        public final boolean fromGitHub;

        public Supporter(String name, String date, boolean fromGitHub) {
            this.name = name;
            this.date = date;
            this.fromGitHub = fromGitHub;
        }
    }

    public static class InstallationRecord {
        public final String installId;
        public final String driverName;
        public final String vehicle;
        public final String version;
        public final String screen;
        public final String apps;
        public final String date;

        public InstallationRecord(String installId, String driverName, String vehicle,
                                  String version, String screen, String apps, String date) {
            this.installId = installId;
            this.driverName = driverName;
            this.vehicle = vehicle;
            this.version = version;
            this.screen = screen;
            this.apps = apps;
            this.date = date;
        }
    }

    private final Context ctx;

    public CommunityManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    // =========================================================================
    // 1. BRAZILIAN PIX EMV BR CODE GENERATOR (BACEN STANDARD + CRC-16/CCITT-FALSE)
    // =========================================================================
    public static String buildStaticPixBrCode() {
        String gui = tlv("00", "br.gov.bcb.pix");
        String key = tlv("01", PIX_KEY_EMV);
        String merchantAcc = tlv("26", gui + key);
        String additional = tlv("62", tlv("05", PIX_TXID));

        String payloadNoCrc =
                tlv("00", "01") +                 // Payload Format Indicator
                merchantAcc +                     // Merchant Account Information (PIX)
                tlv("52", "0000") +               // Merchant Category Code
                tlv("53", "986") +                // Currency: BRL (986)
                tlv("58", "BR") +                 // Country Code
                tlv("59", PIX_BENEFICIARY_EMV) +  // Merchant Name (max 25 ASCII)
                tlv("60", PIX_CITY_EMV) +         // Merchant City (max 15 ASCII)
                additional +                      // Additional Data Field (TxID)
                "6304";                           // CRC16 Tag + Length

        int crc = crc16CcittFalse(payloadNoCrc.getBytes(StandardCharsets.UTF_8));
        return payloadNoCrc + String.format(Locale.US, "%04X", crc & 0xFFFF);
    }

    private static String tlv(String id, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        return id + String.format(Locale.US, "%02d", bytes.length) + value;
    }

    public static int crc16CcittFalse(byte[] bytes) {
        int crc = 0xFFFF;
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return crc & 0xFFFF;
    }

    // =========================================================================
    // 2. SUGGESTIONS, CAR REQUESTS & SUPPORTERS SUBMISSION
    // =========================================================================
    public SubmitResult submitSuggestion(String name, String email, String whatsapp, String description) {
        String cleanName = safeTrim(name);
        String cleanEmail = safeTrim(email);
        String cleanWhats = safeTrim(whatsapp);
        String cleanDesc = safeTrim(description);

        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("_subject", "[REGISCAR] Nova Sugestão de " + (cleanName.isEmpty() ? "Usuário" : cleanName));
        fields.put("Tipo", "Dica / Sugestão de Melhoria");
        fields.put("Nome", cleanName.isEmpty() ? "Anônimo" : cleanName);
        if (!cleanEmail.isEmpty()) fields.put("Email", cleanEmail);
        if (!cleanWhats.isEmpty()) fields.put("WhatsApp", cleanWhats);
        fields.put("Sugestao", cleanDesc);
        fields.put("Data", nowIso());

        boolean saved = appendLocalSubmission("sugestao", fields);
        boolean sent = postToFormSubmit(fields);

        // GitHub public issue NEVER includes private email or WhatsApp
        String ghTitle = "[Sugestão] " + (cleanDesc.length() > 55 ? cleanDesc.substring(0, 55) + "..." : cleanDesc);
        String ghBody = "Nome: " + (cleanName.isEmpty() ? "Anônimo" : cleanName) + "\n"
                + "Sugestão: " + cleanDesc;
        String ghUrl = buildGitHubIssueUrl("sugestao", ghTitle, ghBody);

        String msg = sent
                ? "Sugestão enviada para " + TARGET_EMAIL + " com sucesso!"
                : "Salva localmente na central. Verifique a internet ou escaneie o QR Code para enviar ao GitHub.";
        return new SubmitResult(sent, saved, msg, ghUrl);
    }

    public SubmitResult submitCarRequest(String brand, String model, String year, String color, String requesterName, String contact) {
        String b = safeTrim(brand);
        String m = safeTrim(model);
        String y = safeTrim(year);
        String c = safeTrim(color);
        String rn = safeTrim(requesterName);
        String ct = safeTrim(contact);

        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("_subject", "[REGISCAR] Pedido de Carro: " + b + " " + m + " " + y + " " + c);
        fields.put("Tipo", "Pedido de Criação de Carro na Garagem");
        fields.put("Marca", b);
        fields.put("Modelo", m);
        fields.put("Ano", y);
        fields.put("Cor", c);
        fields.put("Solicitante", rn.isEmpty() ? "Não informado" : rn);
        if (!ct.isEmpty()) fields.put("Contato", ct);
        fields.put("Data", nowIso());

        boolean saved = appendLocalSubmission("pedido_carro", fields);
        boolean sent = postToFormSubmit(fields);

        String ghTitle = "[Carro] " + b + " " + m + " " + y + " " + c;
        String ghBody = "Marca: " + b + "\n"
                + "Modelo: " + m + "\n"
                + "Ano: " + y + "\n"
                + "Cor: " + c + "\n"
                + "Nome: " + (rn.isEmpty() ? "Anônimo" : rn);
        String ghUrl = buildGitHubIssueUrl("pedido-carro", ghTitle, ghBody);

        String msg = sent
                ? "Pedido do carro \"" + b + " " + m + "\" enviado para " + TARGET_EMAIL + "!"
                : "Pedido salvo localmente. Conecte ao Wi-Fi ou use o QR Code para registrar direto no GitHub.";
        return new SubmitResult(sent, saved, msg, ghUrl);
    }

    public SubmitResult registerSupporter(String supporterName) {
        String cleanName = safeTrim(supporterName);
        boolean savedLocal = saveLocalSupporterName(cleanName);

        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("_subject", "[REGISCAR] Novo Apoiador: " + cleanName);
        fields.put("Tipo", "Registro na Lista de Apoiadores (PIX)");
        fields.put("Nome_Apoiador", cleanName);
        fields.put("Data", nowIso());

        appendLocalSubmission("apoiador", fields);
        boolean sent = postToFormSubmit(fields);

        String ghTitle = "[Apoiador] " + cleanName;
        String ghBody = "Nome: " + cleanName;
        String ghUrl = buildGitHubIssueUrl("apoiador", ghTitle, ghBody);

        String msg = sent
                ? "Obrigado, " + cleanName + "! Seu nome foi adicionado e enviado para a lista de apoiadores!"
                : "Obrigado, " + cleanName + "! Seu nome já aparece no mural local. Escaneie o QR Code para publicar no GitHub!";
        return new SubmitResult(sent, savedLocal, msg, ghUrl);
    }

    // =========================================================================
    // 2B. INSTALLATION REGISTRY (TRACK INSTALLATIONS + DRIVER & VEHICLE IN GITHUB)
    // =========================================================================
    public String getOrCreateInstallId() {
        android.content.SharedPreferences p = ctx.getSharedPreferences(INSTALL_PREFS, Context.MODE_PRIVATE);
        String id = p.getString("install_id", "");
        if (TextUtils.isEmpty(id)) {
            String rand = Long.toHexString(System.currentTimeMillis() ^ (long) (Math.random() * 99999999L)).toUpperCase(Locale.US);
            if (rand.length() > 8) rand = rand.substring(rand.length() - 8);
            id = "RC-" + rand;
            p.edit().putString("install_id", id).apply();
        }
        return id;
    }

    public String buildInstallationGitHubUrl(String driverName, String vehicleInfo, String launcherVersion, String screenDesc, String appsSummary) {
        String id = getOrCreateInstallId();
        String drv = safeTrim(driverName);
        if (drv.isEmpty()) drv = "Não informado";
        String veh = safeTrim(vehicleInfo);
        if (veh.isEmpty()) veh = "Não informado";
        String ghTitle = "[Instalação] " + drv + " - " + veh;
        String ghBody = "ID: " + id + "\n"
                + "Motorista: " + drv + "\n"
                + "Veiculo: " + veh + "\n"
                + "Versao: " + safeTrim(launcherVersion) + "\n"
                + "Tela: " + safeTrim(screenDesc) + "\n"
                + "Apps: " + safeTrim(appsSummary);
        return buildGitHubIssueUrl("instalacao", ghTitle, ghBody);
    }

    /**
     * Automatically logs this installation (with Driver & Vehicle if registered) to regisba2026@gmail.com
     * and local /sdcard/RegisCar/ only when fingerprint changes (1st run, driver renamed, or vehicle updated).
     */
    public SubmitResult syncInstallationIfChanged(String driverName, String vehicleInfo, String launcherVersion,
                                                  String screenDesc, String appsSummary, boolean force) {
        String id = getOrCreateInstallId();
        String drv = safeTrim(driverName);
        String veh = safeTrim(vehicleInfo);
        String ver = safeTrim(launcherVersion);
        String scr = safeTrim(screenDesc);
        String apps = safeTrim(appsSummary);
        String fp = id + "|" + drv + "|" + veh + "|" + ver + "|" + apps;

        android.content.SharedPreferences p = ctx.getSharedPreferences(INSTALL_PREFS, Context.MODE_PRIVATE);
        String lastFp = p.getString("last_sent_fp", "");
        String ghUrl = buildInstallationGitHubUrl(drv, veh, ver, scr, apps);
        if (!force && fp.equals(lastFp)) {
            return new SubmitResult(false, true, "Instalação já sincronizada (" + id + ").", ghUrl);
        }

        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("_subject", "[REGISCAR] Instalação " + id + " — " + (drv.isEmpty() ? "Central" : drv)
                + (veh.isEmpty() ? "" : (" (" + veh + ")")));
        fields.put("Tipo", "Registro de Instalação REGISCAR");
        fields.put("ID_Instalacao", id);
        fields.put("Motorista", drv.isEmpty() ? "Não informado" : drv);
        fields.put("Veiculo", veh.isEmpty() ? "Não informado" : veh);
        fields.put("Versao_Launcher", ver);
        fields.put("Tela", scr);
        fields.put("Apps_Suite", apps);
        fields.put("Data", nowIso());

        boolean saved = appendLocalSubmission("instalacao", fields);
        boolean sent = postToFormSubmit(fields);
        if (sent) {
            p.edit().putString("last_sent_fp", fp).apply();
        }
        String msg = sent
                ? "Instalação " + id + " registrada com sucesso!"
                : "Salva localmente (" + id + "). Escaneie o QR Code para publicar na lista do GitHub!";
        return new SubmitResult(sent, saved, msg, ghUrl);
    }

    public List<InstallationRecord> loadInstallations(boolean fetchRemote) {
        List<InstallationRecord> list = new ArrayList<InstallationRecord>();
        String raw = null;
        if (fetchRemote) {
            raw = httpGetString(INSTALLATIONS_RAW_URL + "?t=" + (System.currentTimeMillis() / 30000L));
            if (!TextUtils.isEmpty(raw)) {
                writeTextFile(getFile("instalacoes_cache.json"), raw);
            }
        }
        if (TextUtils.isEmpty(raw)) {
            raw = readTextFile(getFile("instalacoes_cache.json"));
        }
        if (!TextUtils.isEmpty(raw)) {
            try {
                JSONObject root = new JSONObject(raw);
                JSONArray arr = root.optJSONArray("instalacoes");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        list.add(new InstallationRecord(
                                safeTrim(o.optString("install_id", "")),
                                safeTrim(o.optString("motorista", "Não informado")),
                                safeTrim(o.optString("veiculo", "Não informado")),
                                safeTrim(o.optString("versao", "")),
                                safeTrim(o.optString("tela", "")),
                                safeTrim(o.optString("apps", "")),
                                safeTrim(o.optString("data", ""))));
                    }
                }
            } catch (Exception ignored) {}
        }
        return list;
    }

    public static String buildGitHubIssueUrl(String label, String title, String body) {
        try {
            // Keep URL compact so QR Code stays clean and super easy to scan (<= 350 bytes)
            String t = title == null ? "" : title.trim();
            if (t.length() > 75) t = t.substring(0, 75);
            String b = body == null ? "" : body.trim();
            if (b.length() > 140) b = b.substring(0, 140);
            return "https://github.com/" + GITHUB_REPO + "/issues/new"
                    + "?labels=" + URLEncoder.encode(label, "UTF-8")
                    + "&title=" + URLEncoder.encode(t, "UTF-8")
                    + "&body=" + URLEncoder.encode(b, "UTF-8");
        } catch (Exception e) {
            return "https://github.com/" + GITHUB_REPO + "/issues/new";
        }
    }

    public static Intent buildEmailFallbackIntent(String subject, String body) {
        Intent i = new Intent(Intent.ACTION_SENDTO);
        i.setData(Uri.parse("mailto:" + TARGET_EMAIL
                + "?subject=" + Uri.encode(subject)
                + "&body=" + Uri.encode(body)));
        return i;
    }

    // =========================================================================
    // 3. SUPPORTERS WALL (REMOTE GITHUB JSON + LOCAL FALLBACK, NAMES ONLY!)
    // =========================================================================
    public List<Supporter> loadSupporters(boolean fetchRemote) {
        Map<String, Supporter> merged = new LinkedHashMap<String, Supporter>();

        if (fetchRemote) {
            String remoteJson = httpGetString(SUPPORTERS_RAW_URL + "?t=" + (System.currentTimeMillis() / 30000L));
            if (!TextUtils.isEmpty(remoteJson)) {
                try {
                    JSONObject root = new JSONObject(remoteJson);
                    JSONArray arr = root.optJSONArray("apoiadores");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            String nome = safeTrim(o.optString("nome", ""));
                            String data = safeTrim(o.optString("data", ""));
                            if (!nome.isEmpty()) {
                                merged.put(nome.toLowerCase(Locale.US), new Supporter(nome, data, true));
                            }
                        }
                    }
                    // Cache remote copy locally for offline display
                    writeTextFile(getFile("apoiadores_cache.json"), remoteJson);
                } catch (Exception ignored) {}
            }
        }

        // If offline or remote failed, read cached GitHub list
        if (merged.isEmpty()) {
            String cached = readTextFile(getFile("apoiadores_cache.json"));
            if (!TextUtils.isEmpty(cached)) {
                try {
                    JSONObject root = new JSONObject(cached);
                    JSONArray arr = root.optJSONArray("apoiadores");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            String nome = safeTrim(o.optString("nome", ""));
                            String data = safeTrim(o.optString("data", ""));
                            if (!nome.isEmpty()) {
                                merged.put(nome.toLowerCase(Locale.US), new Supporter(nome, data, true));
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }
        }

        // Always merge locally recorded supporter names
        String localStr = readTextFile(getFile("apoiadores_local.json"));
        if (!TextUtils.isEmpty(localStr)) {
            try {
                JSONArray arr = new JSONArray(localStr);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String nome = safeTrim(o.optString("nome", ""));
                    String data = safeTrim(o.optString("data", ""));
                    if (!nome.isEmpty() && !merged.containsKey(nome.toLowerCase(Locale.US))) {
                        merged.put(nome.toLowerCase(Locale.US), new Supporter(nome, data, false));
                    }
                }
            } catch (Exception ignored) {}
        }

        if (merged.isEmpty()) {
            merged.put("ricardo", new Supporter("Ricardo Régis (Criador)", "2026-12-28", true));
        }
        return new ArrayList<Supporter>(merged.values());
    }

    private boolean saveLocalSupporterName(String name) {
        if (TextUtils.isEmpty(name)) return false;
        try {
            File f = getFile("apoiadores_local.json");
            JSONArray arr = new JSONArray();
            String prev = readTextFile(f);
            if (!TextUtils.isEmpty(prev)) {
                try { arr = new JSONArray(prev); } catch (Exception ignored) {}
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && name.equalsIgnoreCase(o.optString("nome", ""))) {
                    return true;
                }
            }
            JSONObject item = new JSONObject();
            item.put("nome", name);
            item.put("data", new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()));
            arr.put(item);
            return writeTextFile(f, arr.toString(2));
        } catch (Exception e) {
            return false;
        }
    }

    private boolean appendLocalSubmission(String kind, Map<String, String> fields) {
        try {
            File f = getFile("community_submissions.json");
            JSONArray arr = new JSONArray();
            String prev = readTextFile(f);
            if (!TextUtils.isEmpty(prev)) {
                try { arr = new JSONArray(prev); } catch (Exception ignored) {}
            }
            JSONObject item = new JSONObject();
            item.put("kind", kind);
            for (Map.Entry<String, String> e : fields.entrySet()) {
                item.put(e.getKey(), e.getValue());
            }
            arr.put(item);
            return writeTextFile(f, arr.toString(2));
        } catch (Exception e) {
            return false;
        }
    }

    private boolean postToFormSubmit(Map<String, String> fields) {
        HttpURLConnection conn = null;
        try {
            JSONObject payload = new JSONObject();
            for (Map.Entry<String, String> e : fields.entrySet()) {
                payload.put(e.getKey(), e.getValue());
            }
            payload.put("_captcha", "false");
            payload.put("_template", "table");

            byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            URL url = new URL(FORMSUBMIT_ENDPOINT);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Origin", "https://regisba-ops.github.io");
            conn.setRequestProperty("Referer", "https://regisba-ops.github.io/regiscar-launcher/");
            conn.setRequestProperty("User-Agent", "RegisCarLauncher/3.13");

            OutputStream os = conn.getOutputStream();
            os.write(bodyBytes);
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String httpGetString(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "RegisCarLauncher/3.13");
            if (conn.getResponseCode() != 200) return null;
            InputStream is = conn.getInputStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            br.close();
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private File getFile(String name) {
        File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, name);
    }

    private static String readTextFile(File f) {
        if (f == null || !f.exists()) return null;
        try {
            FileInputStream fis = new FileInputStream(f);
            byte[] buf = new byte[(int) Math.min(f.length(), 256 * 1024)];
            int n = fis.read(buf);
            fis.close();
            return n > 0 ? new String(buf, 0, n, StandardCharsets.UTF_8) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean writeTextFile(File f, String content) {
        try {
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String nowIso() {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("pt", "BR")).format(new Date());
    }
}
