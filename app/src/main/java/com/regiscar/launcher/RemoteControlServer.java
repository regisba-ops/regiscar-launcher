package com.regiscar.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Lightweight embedded HTTP server allowing a smartphone on the same Wi-Fi/Hotspot
 * to scan a QR Code and remotely control media, volume, YouTube search, and launch apps on the head unit.
 */
public class RemoteControlServer {
    public static final int PORT = 8765;

    public interface ActionDelegate {
        JSONObject getLiveStatusJson();
        List<AppRegistry.AppItem> getInstalledApps();
        void onRemoteCommand(String cmd, String arg);
    }

    private final ActionDelegate delegate;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running = false;
    private String sessionPin;
    private int commandCount = 0;

    public RemoteControlServer(ActionDelegate delegate) {
        this.delegate = delegate;
        regeneratePin();
    }

    public void regeneratePin() {
        int pin = 1000 + new Random().nextInt(9000);
        this.sessionPin = String.valueOf(pin);
    }

    public void setSessionPin(String pin) {
        if (pin != null && pin.trim().length() >= 4) {
            this.sessionPin = pin.trim();
        }
    }

    public String getSessionPin() {
        return sessionPin;
    }

    public boolean isRunning() {
        return running;
    }

    public int getCommandCount() {
        return commandCount;
    }

    public String getAccessUrl() {
        return "http://" + getLocalIpAddress() + ":" + PORT + "/?t=" + sessionPin;
    }

    public synchronized boolean start() {
        if (running) return true;
        try {
            serverSocket = new ServerSocket(PORT);
            serverSocket.setReuseAddress(true);
            running = true;
            acceptThread = new Thread(new Runnable() {
                @Override public void run() {
                    while (running) {
                        try {
                            final Socket client = serverSocket.accept();
                            new Thread(new Runnable() {
                                @Override public void run() { handleClient(client); }
                            }).start();
                        } catch (Exception e) {
                            if (!running) break;
                        }
                    }
                }
            }, "RegisCar-RemoteServer");
            acceptThread.start();
            return true;
        } catch (Exception e) {
            running = false;
            return false;
        }
    }

    public synchronized void stop() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) {}
        serverSocket = null;
    }

    private void handleClient(Socket sock) {
        try {
            sock.setSoTimeout(5000);
            BufferedReader br = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8));
            String reqLine = br.readLine();
            if (reqLine == null || reqLine.isEmpty()) { sock.close(); return; }

            // Drain HTTP headers
            String line;
            while ((line = br.readLine()) != null && !line.isEmpty()) {}

            String[] parts = reqLine.split(" ");
            String fullPath = parts.length >= 2 ? parts[1] : "/";
            String path = fullPath;
            Map<String, String> query = new HashMap<String, String>();
            int qIdx = fullPath.indexOf('?');
            if (qIdx >= 0) {
                path = fullPath.substring(0, qIdx);
                parseQuery(fullPath.substring(qIdx + 1), query);
            }

            OutputStream out = sock.getOutputStream();
            String token = query.get("t");
            boolean authed = sessionPin.equals(token);

            if ("/".equals(path) || "/index.html".equals(path)) {
                if (!authed) {
                    sendResponse(out, 403, "text/html; charset=UTF-8",
                            "<html><body style='background:#0A0E14;color:#fff;font-family:sans-serif;text-align:center;padding:40px'><h2>RegisCar Controle Remoto</h2><p>Escaneie o QR Code exibido na tela da central multimídia para autorizar o acesso.</p></body></html>");
                } else {
                    sendResponse(out, 200, "text/html; charset=UTF-8", buildMobileWebUiHtml(sessionPin));
                }
            } else if ("/api/status".equals(path)) {
                if (!authed) {
                    sendResponse(out, 403, "application/json", "{\"ok\":false,\"error\":\"unauthorized\"}");
                } else {
                    JSONObject st = delegate.getLiveStatusJson();
                    sendResponse(out, 200, "application/json; charset=UTF-8", st.toString());
                }
            } else if ("/api/apps".equals(path)) {
                if (!authed) {
                    sendResponse(out, 403, "application/json", "{\"ok\":false}");
                } else {
                    JSONArray arr = new JSONArray();
                    List<AppRegistry.AppItem> apps = delegate.getInstalledApps();
                    for (AppRegistry.AppItem a : apps) {
                        JSONObject o = new JSONObject();
                        o.put("label", a.label);
                        o.put("pkg", a.packageName);
                        arr.put(o);
                    }
                    sendResponse(out, 200, "application/json; charset=UTF-8", arr.toString());
                }
            } else if ("/api/cmd".equals(path)) {
                if (!authed) {
                    sendResponse(out, 403, "application/json", "{\"ok\":false,\"error\":\"unauthorized\"}");
                } else {
                    String cmd = query.get("c");
                    String arg = query.get("a");
                    if (cmd != null && !cmd.isEmpty()) {
                        commandCount++;
                        delegate.onRemoteCommand(cmd, arg != null ? arg : "");
                    }
                    sendResponse(out, 200, "application/json; charset=UTF-8", "{\"ok\":true}");
                }
            } else if ("/relatorio".equals(path) || "/relatorio.html".equals(path)) {
                java.io.File rf = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "RegisCar/relatorio_trajetos.html");
                if (rf.exists() && rf.length() > 20) {
                    java.io.FileInputStream fis = new java.io.FileInputStream(rf);
                    byte[] data = new byte[(int) Math.min(rf.length(), 8 * 1024 * 1024)];
                    int n = fis.read(data);
                    fis.close();
                    sendResponse(out, 200, "text/html; charset=UTF-8", n > 0 ? new String(data, 0, n, StandardCharsets.UTF_8) : "");
                } else {
                    sendResponse(out, 200, "text/html; charset=UTF-8",
                            "<html><body style='background:#0A0E14;color:#fff;font-family:sans-serif;padding:30px'><h2>Relatório ainda não gerado</h2><p>Abra Config. → Trajetos &amp; Relatórios na central e toque em Gerar Relatório c/ Fotos.</p></body></html>");
                }
            } else {
                sendResponse(out, 404, "text/plain", "Not Found");
            }
        } catch (Exception ignored) {
        } finally {
            try { sock.close(); } catch (Exception ignored) {}
        }
    }

    private void sendResponse(OutputStream out, int code, String contentType, String body) throws Exception {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String status = (code == 200) ? "200 OK" : (code == 403 ? "403 Forbidden" : "404 Not Found");
        String header = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }

    private void parseQuery(String qs, Map<String, String> out) {
        if (qs == null || qs.isEmpty()) return;
        for (String pair : qs.split("&")) {
            int eq = pair.indexOf('=');
            try {
                if (eq > 0) {
                    String k = URLDecoder.decode(pair.substring(0, eq), "UTF-8");
                    String v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                    out.put(k, v);
                }
            } catch (Exception ignored) {}
        }
    }

    public static String getLocalIpAddress() {
        String fallback = "127.0.0.1";
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName().toLowerCase(Locale.US);
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        String ip = addr.getHostAddress();
                        if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("eth")) {
                            return ip;
                        }
                        fallback = ip;
                    }
                }
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    private String buildMobileWebUiHtml(String pin) {
        return "<!DOCTYPE html><html lang='pt-BR'><head>"
                + "<meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'>"
                + "<title>RegisCar Controle Remoto</title>"
                + "<style>"
                + "*{box-sizing:border-box;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;}"
                + "body{margin:0;background:#0A0E14;color:#fff;padding:14px;padding-bottom:32px;}"
                + ".top{display:flex;justify-content:space-between;align-items:center;margin-bottom:12px;}"
                + ".brand{color:#00D4FF;font-weight:800;font-size:18px;letter-spacing:1px;}"
                + ".pill{background:#131A24;border:1px solid #223044;color:#2EE59D;padding:5px 10px;border-radius:14px;font-size:11px;font-weight:700;}"
                + ".card{background:#131A24;border:1px solid #223044;border-radius:16px;padding:14px;margin-bottom:12px;}"
                + ".sec{color:#8B9BB4;font-size:11px;font-weight:700;letter-spacing:.7px;margin-bottom:8px;text-transform:uppercase;}"
                + ".np-title{font-size:18px;font-weight:800;margin-bottom:2px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;}"
                + ".np-sub{font-size:13px;color:#00D4FF;margin-bottom:12px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;}"
                + ".row{display:flex;gap:8px;margin-bottom:8px;}"
                + ".row:last-child{margin-bottom:0;}"
                + "button{flex:1;background:#1B2433;color:#fff;border:1px solid #2A3B52;border-radius:12px;padding:14px 8px;font-size:14px;font-weight:700;cursor:pointer;-webkit-tap-highlight-color:transparent;}"
                + "button:active{transform:scale(0.96);opacity:0.85;}"
                + ".accent{background:#00D4FF;color:#0A0E14;border-color:#00D4FF;}"
                + ".amber{color:#FF9500;}"
                + ".red{background:#2A1218;color:#FF6B6B;border-color:#5C222A;}"
                + ".tabs button{padding:10px 4px;font-size:12px;}"
                + ".tabs button.active{background:#0E2D3D;border-color:#00D4FF;color:#00D4FF;}"
                + ".grid{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;}"
                + ".grid button{padding:12px 6px;font-size:12px;}"
                + ".tgrid{display:grid;grid-template-columns:repeat(2,1fr);gap:8px;margin-bottom:8px;}"
                + ".tbox{background:#0A0E14;border:1px solid #223044;border-radius:12px;padding:10px;}"
                + ".tlbl{font-size:10px;color:#8B9BB4;font-weight:700;text-transform:uppercase;}"
                + ".tval{font-size:18px;font-weight:800;color:#00D4FF;margin-top:2px;}"
                + ".tval.ok{color:#2EE59D;}.tval.warn{color:#FF9500;}.tval.bad{color:#FF5252;}"
                + ".tsub{font-size:11px;color:#8B9BB4;margin-top:2px;}"
                + "input{width:100%;background:#0A0E14;color:#fff;border:1px solid #223044;border-radius:10px;padding:11px 12px;font-size:14px;margin-bottom:8px;}"
                + ".applist{max-height:240px;overflow-y:auto;display:grid;grid-template-columns:repeat(2,1fr);gap:6px;}"
                + ".applist button{padding:10px 8px;font-size:12px;text-align:left;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;}"
                + ".toast{position:fixed;bottom:14px;left:50%;transform:translateX(-50%);background:#00D4FF;color:#0A0E14;padding:8px 16px;border-radius:20px;font-weight:700;font-size:12px;display:none;z-index:99;}"
                + "</style></head><body>"
                + "<div class='top'><div class='brand'>REGISCAR REMOTO</div><div class='pill' id='st'>● Conectado</div></div>"

                + "<div class='card'>"
                + "<div class='sec'>Telemetria OBD2 & Bordo ao Vivo <span id='obdSt' style='color:#2EE59D;float:right'></span></div>"
                + "<div class='tgrid'>"
                + "<div class='tbox'><div class='tlbl'>Velocidade / RPM</div><div class='tval' id='tSpeed'>0 km/h</div><div class='tsub' id='tRpm'>OBD2: -- RPM</div></div>"
                + "<div class='tbox'><div class='tlbl'>Motor & Bateria</div><div class='tval ok' id='tMotor'>-- °C</div><div class='tsub' id='tBat'>Bateria: -- V</div></div>"
                + "<div class='tbox'><div class='tlbl'>Consumo & Autonomia</div><div class='tval' id='tEco'>-- km/L</div><div class='tsub' id='tRange'>Autonomia: --</div></div>"
                + "<div class='tbox'><div class='tlbl'>Manutenção & Trajeto</div><div class='tval ok' id='tMaint'>Em dia</div><div class='tsub' id='tTrip'>Sem trajeto</div></div>"
                + "</div>"
                + "<div class='row'>"
                + "<button onclick=\"cmd('obd_demo')\" id='btnObd'>⚡ Simular OBD2</button>"
                + "<button class='accent' onclick=\"cmd('cockpit')\">🏎 Abrir Cockpit</button>"
                + "</div>"
                + "</div>"

                + "<div class='card'>"
                + "<div class='sec'>Áudio & Mídia na Central</div>"
                + "<div class='np-title' id='npTitle'>Carregando...</div>"
                + "<div class='np-sub' id='npSub'>Aguardando central</div>"
                + "<div class='row tabs'>"
                + "<button id='tab_radio' onclick=\"cmd('audio_mode','radio')\">Rádio</button>"
                + "<button id='tab_spotify' onclick=\"cmd('audio_mode','spotify')\">Spotify</button>"
                + "<button id='tab_ytmusic' onclick=\"cmd('audio_mode','ytmusic')\">YT Music</button>"
                + "<button id='tab_mp3' onclick=\"cmd('audio_mode','mp3')\">MP3</button>"
                + "</div>"
                + "<div class='row'>"
                + "<button onclick=\"cmd('prev')\">⏮ Anterior</button>"
                + "<button class='accent' onclick=\"cmd('play_pause')\">▶ / ⏸</button>"
                + "<button onclick=\"cmd('next')\">Próxima ⏭</button>"
                + "</div>"
                + "</div>"

                + "<div class='card'>"
                + "<div class='sec'>Volume da Central <span id='volTxt' style='color:#00D4FF;float:right'></span></div>"
                + "<div class='row'>"
                + "<button onclick=\"cmd('vol_down')\">🔉 Vol -</button>"
                + "<button class='amber' onclick=\"cmd('mute')\">🔇 Mudo</button>"
                + "<button class='accent' onclick=\"cmd('vol_up')\">🔊 Vol +</button>"
                + "</div>"
                + "</div>"

                + "<div class='card'>"
                + "<div class='sec'>Buscar Vídeo no YouTube da Central</div>"
                + "<div class='row'>"
                + "<input id='ytq' placeholder='Digite música ou vídeo...' style='margin:0;flex:2'>"
                + "<button class='accent' style='flex:0.8' onclick='sendYt()'>▶ Abrir</button>"
                + "</div>"
                + "</div>"

                + "<div class='card'>"
                + "<div class='sec'>Atalhos Rápidos na Tela da Central</div>"
                + "<div class='grid'>"
                + "<button onclick=\"cmd('launch','com.lelong.k4811.radio')\">📻 Rádio</button>"
                + "<button onclick=\"cmd('launch','com.regiscar.player')\">🎵 Player</button>"
                + "<button onclick=\"cmd('launch','com.regiscar.cam360')\">📷 360 DVR</button>"
                + "<button onclick=\"cmd('launch','com.waze')\">🚗 Waze</button>"
                + "<button onclick=\"cmd('launch','com.google.android.apps.maps')\">🗺 Maps</button>"
                + "<button onclick=\"cmd('launch','com.spotify.music')\">🎧 Spotify</button>"
                + "<button onclick=\"cmd('cockpit')\">🏎 Cockpit</button>"
                + "<button onclick=\"cmd('home')\">🏠 Home</button>"
                + "<button onclick=\"cmd('day_night')\">☀/☾ Tema</button>"
                + "<button class='red' onclick=\"cmd('screen_off')\">🌑 Tela Off</button>"
                + "</div>"
                + "</div>"

                + "<div class='card'>"
                + "<div class='sec'>Todos os Aplicativos da Central</div>"
                + "<input id='appFilter' placeholder='Filtrar aplicativo...' oninput='renderApps()'>"
                + "<div class='applist' id='appList'></div>"
                + "</div>"

                + "<div class='toast' id='toast'></div>"
                + "<script>"
                + "var T='" + pin + "'; var ALL_APPS=[];"
                + "function showToast(m){var el=document.getElementById('toast');el.textContent=m;el.style.display='block';clearTimeout(window._tt);window._tt=setTimeout(function(){el.style.display='none';},1600);}"
                + "function cmd(c,a){var u='/api/cmd?t='+T+'&c='+encodeURIComponent(c)+(a?'&a='+encodeURIComponent(a):'');"
                + "fetch(u).then(function(){showToast('Comando enviado!');setTimeout(poll,350);}).catch(function(){showToast('Sem conexão com a central');});}"
                + "function sendYt(){var q=document.getElementById('ytq').value.trim();if(!q)return;cmd('yt_search',q);document.getElementById('ytq').value='';}"
                + "function poll(){fetch('/api/status?t='+T).then(function(r){return r.json();}).then(function(d){"
                + "document.getElementById('st').textContent='● '+d.car;"
                + "document.getElementById('npTitle').textContent=d.audioTitle||'RegisCar';"
                + "document.getElementById('npSub').textContent=d.audioSub||'';"
                + "document.getElementById('volTxt').textContent=d.volume||'';"
                + "document.getElementById('tSpeed').textContent=(d.speedKmh||0)+' km/h';"
                + "document.getElementById('obdSt').textContent=d.obdConnected?(d.obdDemo?'OBD2 Demo':'OBD2 Ativo'):'OBD2 Off';"
                + "document.getElementById('tRpm').textContent=d.obdConnected?(d.obdRpm+' RPM • Carga '+d.obdLoad+'%'):'OBD2 desconectado';"
                + "var tm=document.getElementById('tMotor');tm.textContent=d.obdConnected?(d.obdTemp+' °C'):'-- °C';tm.className='tval '+(d.obdTemp>=102?'bad':'ok');"
                + "document.getElementById('tBat').textContent=d.obdConnected?('Bateria: '+d.obdVolts+' V'):'Bateria: -- V';"
                + "document.getElementById('tEco').textContent=d.avgKmL||'-- km/L';"
                + "document.getElementById('tRange').textContent=d.rangeKm?('Autonomia: '+d.rangeKm):'Cadastre em Bordo';"
                + "var ma=document.getElementById('tMaint');ma.textContent=d.maintText||'Em dia';ma.className='tval '+(d.maintLevel===2?'bad':(d.maintLevel===1?'warn':'ok'));"
                + "document.getElementById('tTrip').textContent=d.lastTrip||'Pronto p/ rodar';"
                + "document.getElementById('btnObd').textContent=d.obdDemo?'⏹ Parar OBD2 Demo':'⚡ Simular OBD2';"
                + "['radio','spotify','ytmusic','mp3'].forEach(function(m){var b=document.getElementById('tab_'+m);if(b)b.className=(d.audioMode===m?'active':'');});"
                + "}).catch(function(){document.getElementById('st').textContent='○ Reconectando...';});}"
                + "function renderApps(){var q=document.getElementById('appFilter').value.toLowerCase();var box=document.getElementById('appList');box.innerHTML='';"
                + "ALL_APPS.forEach(function(a){if(q && a.label.toLowerCase().indexOf(q)<0)return;"
                + "var b=document.createElement('button');b.textContent=a.label;b.onclick=function(){cmd('launch',a.pkg);};box.appendChild(b);});}"
                + "fetch('/api/apps?t='+T).then(function(r){return r.json();}).then(function(arr){ALL_APPS=arr;renderApps();});"
                + "poll();setInterval(poll,2000);"
                + "</script></body></html>";
    }
}
