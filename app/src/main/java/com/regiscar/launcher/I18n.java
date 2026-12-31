package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;

/**
 * Global Multi-Language Engine for REGISCAR Launcher & Ecosystem.
 * Supported languages:
 *   - "pt": Português (Default)
 *   - "en": English
 *   - "es": Español
 *   - "zh": 中文 (Simplified Chinese)
 *   - "ru": Русский (Russian)
 *
 * Syncs selection to /sdcard/RegisCar/language.json so companion apps (Radio, Player, 360, Fone)
 * can also read the user's preferred language.
 */
public class I18n {
    private static final String PREFS = "regiscar_i18n_prefs";
    private static final String KEY_LANG = "lang_code";

    public static final String LANG_PT = "pt";
    public static final String LANG_EN = "en";
    public static final String LANG_ES = "es";
    public static final String LANG_ZH = "zh";
    public static final String LANG_RU = "ru";

    public static final String[][] LANGUAGES = new String[][]{
            {LANG_PT, "🇧🇷 Português", "Português (Padrão)"},
            {LANG_EN, "🇺🇸 English", "English"},
            {LANG_ES, "🇪🇸 Español", "Español"},
            {LANG_ZH, "🇨🇳 中文", "中文 (简体)"},
            {LANG_RU, "🇷🇺 Русский", "Русский"}
    };

    private static volatile String cachedLang = null;
    private static volatile boolean rawDictLoaded = false;

    // Exact phrase dictionary: Portuguese (normalized) -> [en, es, zh, ru]
    private static final Map<String, String[]> EXACT = new HashMap<String, String[]>();
    // Substring / label fragment dictionary for dynamic texts (e.g., "Vol 6/15", "Limite: 110 km/h")
    private static final String[][] FRAGMENTS;

    static {
        // ---- HOME TOP BAR & COMMON BUTTONS ----
        put("VOZ", "VOICE", "VOZ", "语音", "ГОЛОС");
        put("🎤 VOZ", "🎤 VOICE", "🎤 VOZ", "🎤 语音", "🎤 ГОЛОС");
        put("Limpar RAM", "Clear RAM", "Limpiar RAM", "清理内存", "Очист. RAM");
        put("Conta Google", "Google Account", "Cuenta Google", "谷歌账号", "Аккаунт Google");
        put("Tela Off", "Screen Off", "Apagar", "息屏", "Экран выкл");
        put("Brilho", "Brightness", "Brillo", "亮度", "Яркость");
        put("Ações", "Actions", "Acciones", "快捷操作", "Действия");
        put("☰ Ações", "☰ Actions", "☰ Acciones", "☰ 快捷操作", "☰ Действия");
        put("Config.", "Settings", "Ajustes", "设置", "Настр.");
        put("Home", "Home", "Inicio", "主页", "Главная");
        put("Fechar", "Close", "Cerrar", "关闭", "Закрыть");
        put("Cancelar", "Cancel", "Cancelar", "取消", "Отмена");
        put("Salvar", "Save", "Guardar", "保存", "Сохранить");
        put("Aplicar", "Apply", "Aplicar", "应用", "Применить");
        put("Atualizar", "Update", "Actualizar", "更新", "Обновить");
        put("Todos Apps", "All Apps", "Todas Apps", "全部应用", "Все прил.");
        put("Ativo", "Active", "Activo", "已启用", "Активно");
        put("Ativado", "Enabled", "Activado", "已开启", "Включено");
        put("Desativado", "Disabled", "Desactivado", "已关闭", "Выключено");
        put("Sim", "Yes", "Sí", "是", "Да");
        put("Não", "No", "No", "否", "Нет");
        put("Testar", "Test", "Probar", "测试", "Тест");

        // ---- HOME CARDS & WIDGETS ----
        put("VELOCÍMETRO & GPS", "SPEEDOMETER & GPS", "VELOCÍMETRO Y GPS", "车速表与GPS", "СПИДОМЕТР И GPS");
        put("VEÍCULO & GPS", "VEHICLE & GPS", "VEHÍCULO Y GPS", "车辆与GPS", "АВТО И GPS");
        put("Cockpit", "Cockpit", "Cabina", "驾驶舱", "Кокпит");
        put("Trocar Carro", "Change Car", "Cambiar Auto", "更换车辆", "Сменить авто");
        put("Centralizar GPS", "Center GPS", "Centrar GPS", "居中GPS", "Центр GPS");
        put("Carro", "Car", "Auto", "车辆", "Авто");
        put("ÁUDIO & CONTROLES", "AUDIO & CONTROLS", "AUDIO Y CONTROLES", "音频与控制", "АУДИО И УПРАВЛ.");
        put("Trocar Áudio", "Switch Audio", "Cambiar Audio", "切换音源", "Сменить аудио");
        put("Rádio", "Radio", "Radio", "收音机", "Радио");
        put("Abrir Rádio", "Open Radio", "Abrir Radio", "打开收音机", "Открыть радио");
        put("Abrir Spotify", "Open Spotify", "Abrir Spotify", "打开 Spotify", "Открыть Spotify");
        put("Abrir YT Music", "Open YT Music", "Abrir YT Music", "打开 YT Music", "Открыть YT Music");
        put("Abrir Player", "Open Player", "Abrir Player", "打开播放器", "Открыть плеер");
        put("Mudo", "Mute", "Silencio", "静音", "Без звука");
        put("Mais", "More", "Más", "更多", "Ещё");
        put("VÍDEO • YOUTUBE", "VIDEO • YOUTUBE", "VIDEO • YOUTUBE", "视频 • YOUTUBE", "ВИДЕО • YOUTUBE");
        put("Escolher Vídeo", "Choose Video", "Elegir Video", "选择视频", "Выбрать видео");
        put("Buscar Vídeo", "Search Video", "Buscar Video", "搜索视频", "Поиск видео");
        put("▶ Abrir Aqui", "▶ Open Here", "▶ Abrir Aquí", "▶ 在此打开", "▶ Открыть здесь");
        put("Abrir Aqui", "Open Here", "Abrir Aquí", "在此打开", "Открыть здесь");
        put("Toque para carregar o vídeo aqui dentro\n(mantém o rádio livre enquanto inativo)",
                "Tap to load video here\n(keeps radio free while idle)",
                "Toca para cargar el video aquí\n(mantiene la radio libre si está inactivo)",
                "点击此处加载视频\n（空闲时保持收音机畅通）",
                "Нажмите для загрузки видео\n(радио остаётся свободным)");
        put("Carregando clima...", "Loading weather...", "Cargando clima...", "加载天气中...", "Загрузка погоды...");
        put("Aguardando GPS / Rede", "Waiting for GPS / Net", "Esperando GPS / Red", "等待 GPS / 网络", "Ожидание GPS / Сети");
        put("Ativar capa/título ao vivo", "Enable live cover/title", "Activar portada/título", "启用实时封面/标题", "Вкл. обложку/название");
        put("Tela apagada — Toque em qualquer lugar para acender",
                "Screen off — Tap anywhere to wake",
                "Pantalla apagada — Toca en cualquier lugar para encender",
                "屏幕已关闭 — 点击任意位置唤醒",
                "Экран выключен — Нажмите в любом месте");

        // ---- COCKPIT ----
        put("REGISCAR COCKPIT", "REGISCAR COCKPIT", "REGISCAR CABINA", "REGISCAR 驾驶舱", "REGISCAR КОКПИТ");
        put("TELEMETRIA OBD2 & GPS", "OBD2 TELEMETRY & GPS", "TELEMETRÍA OBD2 Y GPS", "OBD2 遥测与 GPS", "ТЕЛЕМЕТРИЯ OBD2 И GPS");
        put("ROTAÇÃO (RPM)", "ENGINE RPM", "REVOLUCIONES (RPM)", "转速 (RPM)", "ОБОРОТЫ (RPM)");
        put("MOTOR", "ENGINE", "MOTOR", "发动机", "ДВИГАТЕЛЬ");
        put("BATERIA", "BATTERY", "BATERÍA", "电瓶", "АКБ");
        put("BÚSSOLA & ALTITUDE GPS", "GPS COMPASS & ALTITUDE", "BRÚJULA Y ALTITUD GPS", "GPS 指南针与海拔", "КОМПАС И ВЫСОТА GPS");
        put("Aguardando", "Waiting", "Esperando", "等待中", "Ожидание");
        put("Alternador", "Alternator", "Alternador", "发电机", "Генератор");
        put("OBD2 Desconectado", "OBD2 Disconnected", "OBD2 Desconectado", "OBD2 未连接", "OBD2 отключён");
        put("Conecte ELM327", "Connect ELM327", "Conecta ELM327", "连接 ELM327", "Подкл. ELM327");
        put("Sem leitura", "No reading", "Sin lectura", "无数据", "Нет данных");
        put("Simular OBD2 (Demo)", "Simulate OBD2 (Demo)", "Simular OBD2 (Demo)", "模拟 OBD2 (演示)", "Симуляция OBD2 (Демо)");
        put("Encerrar Demo OBD2", "Stop OBD2 Demo", "Detener Demo OBD2", "停止 OBD2 演示", "Стоп OBD2 Демо");
        put("VIAGEM ATUAL (ESTRADA)", "CURRENT TRIP (HIGHWAY)", "VIAJE ACTUAL (RUTA)", "当前行程（高速）", "ТЕКУЩАЯ ПОЕЗДКА");
        put("DISTÂNCIA", "DISTANCE", "DISTANCIA", "距离", "ДИСТАНЦИЯ");
        put("TEMPO", "TIME", "TIEMPO", "时间", "ВРЕМЯ");
        put("VEL. MÉDIA", "AVG SPEED", "VEL. MEDIA", "平均车速", "СР. СКОРОСТЬ");
        put("VEL. MÁXIMA", "MAX SPEED", "VEL. MÁXIMA", "最高车速", "МАКС. СКОРОСТЬ");
        put("CONSUMO & AUTONOMIA", "FUEL & RANGE", "CONSUMO Y AUTONOMÍA", "油耗与续航", "РАСХОД И ЗАПАС");
        put("Cadastre abastecimentos em Bordo", "Log fuel refills in Trip tab", "Registra cargas en A Bordo", "在行车电脑记录加油", "Добавьте заправки в Борт");
        put("Zerar Parcial da Viagem", "Reset Trip Odometer", "Reiniciar Parcial", "清零当前行程", "Сбросить поездку");
        put("⚠ ACIMA DO LIMITE DE VELOCIDADE", "⚠ OVER SPEED LIMIT", "⚠ SOBRE EL LÍMITE DE VELOCIDAD", "⚠ 超过限速", "⚠ ПРЕВЫШЕНИЕ СКОРОСТИ");

        // ---- CONFIG SIDEBAR & HEADER ----
        put("CONFIGURAÇÕES & BORDO", "SETTINGS & TRIP COMPUTER", "AJUSTES Y A BORDO", "设置与行车电脑", "НАСТРОЙКИ И БОРТ");
        put("REGISCAR • CONFIG.", "REGISCAR • SETTINGS", "REGISCAR • AJUSTES", "REGISCAR • 设置", "REGISCAR • НАСТР.");
        put("🚗 Garagem & Carro", "🚗 Garage & Car", "🚗 Garaje y Auto", "🚗 车库与车辆", "🚗 Гараж и авто");
        put("👤 Motorista & Visual", "👤 Driver & Theme", "👤 Conductor y Tema", "👤 驾驶员与外观", "👤 Водитель и тема");
        put("☁ Conta & Rastreio", "☁ Account & Tracking", "☁ Cuenta y Rastreo", "☁ 账号与追踪", "☁ Аккаунт и трекер");
        put("⛽ Bordo & Motor", "⛽ Trip & Engine", "⛽ A Bordo y Motor", "⛽ 行车与引擎", "⛽ Борт и мотор");
        put("⚙ Sistema & Apps", "⚙ System & Apps", "⚙ Sistema y Apps", "⚙ 系统与应用", "⚙ Система и прил.");
        put("⬆ Atualizações", "⬆ Updates", "⬆ Actualizaciones", "⬆ 检查更新", "⬆ Обновления");

        // ---- CONFIG SUB-TABS & SECTIONS ----
        put("Garagem Virtual", "Virtual Garage", "Garaje Virtual", "虚拟车库", "Виртуальный гараж");
        put("Dados do Veículo", "Vehicle Info", "Datos del Vehículo", "车辆信息", "Данные авто");
        put("Abastecimento", "Fuel Refills", "Combustible", "加油记录", "Заправки");
        put("Trajetos & Relatórios", "Trips & Reports", "Viajes e Informes", "行程与报告", "Поездки и отчёты");
        put("Manutenção", "Maintenance", "Mantenimiento", "保养维护", "ТО и сервис");
        put("OBD2 (ELM327)", "OBD2 (ELM327)", "OBD2 (ELM327)", "OBD2 (ELM327)", "OBD2 (ELM327)");
        put("Sistema & Memória", "System & Memory", "Sistema y Memoria", "系统与内存", "Система и память");
        put("Comunidade", "Community", "Comunidad", "社区", "Сообщество");
        put("IDIOMA / LANGUAGE", "LANGUAGE / IDIOMA", "IDIOMA / LANGUAGE", "语言 / LANGUAGE", "ЯЗЫК / LANGUAGE");
        put("ESTILO DO VELOCÍMETRO DO PERFIL (OU TOQUE NO VELOCÍMETRO NA HOME)",
                "PROFILE SPEEDOMETER STYLE (OR TAP SPEEDOMETER ON HOME)",
                "ESTILO DEL VELOCÍMETRO DEL PERFIL (O TOCA EN INICIO)",
                "个人资料车速表样式（或在主页点击车速表切换）",
                "СТИЛЬ СПИДОМЕТРА ПРОФИЛЯ (ИЛИ НАЖМИТЕ НА ГЛАВНОЙ)");
        put("Digital Moderno", "Modern Digital", "Digital Moderno", "现代数字", "Цифровой");
        put("Esportivo RPM", "Sport RPM", "Deportivo RPM", "运动转速", "Спорт RPM");
        put("Analógico Clássico", "Classic Analog", "Analógico Clásico", "经典指针", "Аналоговый");
        put("Sem velocímetro", "No Speedometer", "Sin velocímetro", "隐藏车速表", "Без спидометра");
        put("PAPEL DE PAREDE DO PAINEL (INTERNO / SD / PENDRIVE USB)",
                "DASHBOARD WALLPAPER (INTERNAL / SD / USB DRIVE)",
                "FONDO DE PANTALLA (INTERNO / SD / USB)",
                "仪表盘壁纸（内部存储 / SD卡 / U盘）",
                "ОБОИ ПАНЕЛИ (ПАМЯТЬ / SD / USB)");
        put("Cor do Tema", "Theme Color", "Color del Tema", "主题颜色", "Цвет темы");
        put("Azul Noturno", "Midnight Blue", "Azul Nocturno", "午夜蓝", "Полуночный синий");
        put("Carbono Escuro", "Dark Carbon", "Carbono Oscuro", "暗黑碳纤维", "Тёмный карбон");
        put("Aurora Neon", "Aurora Neon", "Aurora Neón", "极光霓虹", "Неон Аврора");
        put("TEMA & CORES DO PERFIL", "PROFILE THEME & COLORS", "TEMA Y COLORES DEL PERFIL", "个人主题与配色", "ТЕМА И ЦВЕТА ПРОФИЛЯ");
        put("MODO DIA / NOITE", "DAY / NIGHT MODE", "MODO DÍA / NOCHE", "日间 / 夜间模式", "РЕЖИМ ДЕНЬ / НОЧЬ");
        put("TAMANHO DAS FONTES & LEITURA", "FONT SIZE & READABILITY", "TAMAÑO DE FUENTE", "字体大小与可读性", "РАЗМЕР ШРИФТА");
        put("ORIENTAÇÃO DA TELA (HORIZONTAL / VERTICAL TESLA)",
                "SCREEN ORIENTATION (LANDSCAPE / PORTRAIT TESLA)",
                "ORIENTACIÓN DE PANTALLA (HORIZONTAL / VERTICAL)",
                "屏幕方向（横屏 / 竖屏特斯拉模式）",
                "ОРИЕНТАЦИЯ ЭКРАНА (ГОРИЗОНТ. / ВЕРТИК.)");
        put("ATALHOS DA BARRA SUPERIOR", "TOP BAR SHORTCUTS", "ATAJOS DE BARRA SUPERIOR", "顶部快捷栏按钮", "ЯРЛЫКИ ВЕРХНЕЙ ПАНЕЛИ");
        put("ALERTAS DE RADARES, LOMBADAS & LIMITE DA VIA",
                "SPEED CAMERAS, BUMPS & ROAD LIMIT ALERTS",
                "ALERTAS DE RADARES, LOMAS Y LÍMITE",
                "测速雷达、减速带与道路限速提醒",
                "КАМЕРЫ, ЛЕЖАЧИЕ ПОЛИЦЕЙСКИЕ И ЛИМИТ");
        put("ASSISTENTE DE VOZ & COMANDOS", "VOICE ASSISTANT & COMMANDS", "ASISTENTE DE VOZ Y COMANDOS", "语音助手与语音指令", "ГОЛОСОВОЙ ПОМОЩНИК");
        put("ATUALIZAÇÕES DO ECOSSISTEMA REGISCAR",
                "REGISCAR ECOSYSTEM UPDATES",
                "ACTUALIZACIONES DEL ECOSISTEMA REGISCAR",
                "REGISCAR 全套应用更新",
                "ОБНОВЛЕНИЯ ЭКОСИСТЕМЫ REGISCAR");
        put("Verificar Agora", "Check Now", "Comprobar Ahora", "立即检查", "Проверить");
        put("Monitor ao Vivo — RAM, CPU & Temperatura",
                "Live Monitor — RAM, CPU & Temperature",
                "Monitor en Vivo — RAM, CPU y Temperatura",
                "实时监控 — 内存、CPU与温度",
                "Монитор — RAM, CPU и температура");
        put("Limpar RAM & Cache Agora", "Clear RAM & Cache Now", "Limpiar RAM y Caché", "立即清理内存与缓存", "Очистить RAM и кэш");
        put("MODO DRIVE-SAFE 4.0 (BOTÕES EXTRAGRANDES)",
                "DRIVE-SAFE 4.0 MODE (EXTRA-LARGE BUTTONS)",
                "MODO DRIVE-SAFE 4.0 (BOTONES EXTRAGRANDES)",
                "驾驶安全模式 4.0（超大防误触按钮）",
                "РЕЖИМ DRIVE-SAFE 4.0 (КРУПНЫЕ КНОПКИ)");

        // Fragment replacements for dynamic strings containing values
        FRAGMENTS = new String[][]{
                {"Atualizar • ", "Update • ", "Actualizar • ", "更新 • ", "Обновить • "},
                {"Limite: ", "Limit: ", "Límite: ", "限速: ", "Лимит: "},
                {"Altitude: ", "Altitude: ", "Altitud: ", "海拔: ", "Высота: "},
                {"Vol ", "Vol ", "Vol ", "音量 ", "Громк. "},
                {"Toque no velocímetro para mudar o estilo",
                        "Tap speedometer to change style",
                        "Toca el velocímetro para cambiar estilo",
                        "点击车速表切换样式",
                        "Нажмите на спидометр для смены стиля"},
                {"ACIMA DO LIMITE DA VIA", "OVER ROAD SPEED LIMIT", "SOBRE EL LÍMITE DE LA VÍA", "超过道路限速", "ПРЕВЫШЕНИЕ ЛИМИТА"},
                {"PRÓXIMO DO LIMITE DA VIA", "APPROACHING ROAD LIMIT", "CERCA DEL LÍMITE DE LA VÍA", "接近道路限速", "ПРИБЛИЖЕНИЕ К ЛИМИТУ"},
                {"PONTO CEGO ESQUERDO", "LEFT BLIND SPOT", "PUNTO CIEGO IZQUIERDO", "左侧盲区影像", "СЛЕПАЯ ЗОНА СЛЕВА"},
                {"PONTO CEGO DIREITO", "RIGHT BLIND SPOT", "PUNTO CIEGO DERECHO", "右侧盲区影像", "СЛЕПАЯ ЗОНА СПРАВА"},
                {"PISCA-ALERTA • ESQ | DIR", "HAZARD • LEFT | RIGHT", "BALIZAS • IZQ | DER", "双闪 • 左 | 右", "АВАРИЙКА • ЛЕВ | ПРАВ"},
                {"Motorista: ", "Driver: ", "Conductor: ", "驾驶员: ", "Водитель: "},
                {"Placa: ", "Plate: ", "Matrícula: ", "车牌: ", "Номер: "},
                {"Noite", "Night", "Noche", "夜间", "Ночь"},
                {"Dia", "Day", "Día", "日间", "День"},
                {"Auto", "Auto", "Auto", "自动", "Авто"}
        };
    }

    private static void put(String pt, String en, String es, String zh, String ru) {
        EXACT.put(pt, new String[]{en, es, zh, ru});
    }

    public static String getLanguage(Context ctx) {
        if (cachedLang != null) return cachedLang;
        if (ctx == null) return LANG_PT;
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String code = sp.getString(KEY_LANG, LANG_PT);
            if (!isSupported(code)) code = LANG_PT;
            cachedLang = code;
            return code;
        } catch (Exception e) {
            return LANG_PT;
        }
    }

    public static void setLanguage(Context ctx, String langCode) {
        if (!isSupported(langCode)) langCode = LANG_PT;
        cachedLang = langCode;
        if (ctx != null) {
            try {
                ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putString(KEY_LANG, langCode).apply();
            } catch (Exception ignored) {}
        }
        syncLanguageFile(langCode);
    }

    public static boolean isSupported(String code) {
        return LANG_PT.equals(code) || LANG_EN.equals(code) || LANG_ES.equals(code)
                || LANG_ZH.equals(code) || LANG_RU.equals(code);
    }

    public static Locale getLocale(Context ctx) {
        String lang = getLanguage(ctx);
        if (LANG_EN.equals(lang)) return Locale.US;
        if (LANG_ES.equals(lang)) return new Locale("es", "ES");
        if (LANG_ZH.equals(lang)) return Locale.SIMPLIFIED_CHINESE;
        if (LANG_RU.equals(lang)) return new Locale("ru", "RU");
        return new Locale("pt", "BR");
    }

    public static String getLanguageDisplayName(String code) {
        for (String[] row : LANGUAGES) {
            if (row[0].equals(code)) return row[1];
        }
        return "🇧🇷 Português";
    }

    private static int langIdx(String code) {
        if (LANG_EN.equals(code)) return 0;
        if (LANG_ES.equals(code)) return 1;
        if (LANG_ZH.equals(code)) return 2;
        if (LANG_RU.equals(code)) return 3;
        return -1; // PT
    }

    private static synchronized void ensureRawDictLoaded(Context ctx) {
        if (rawDictLoaded || ctx == null) return;
        rawDictLoaded = true;
        try {
            InputStream is = ctx.getApplicationContext().getResources().openRawResource(R.raw.i18n_dict);
            BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            JSONObject obj = new JSONObject(sb.toString());
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONArray arr = obj.optJSONArray(k);
                if (arr != null && arr.length() >= 4) {
                    String[] vals = new String[]{
                            arr.optString(0, k),
                            arr.optString(1, k),
                            arr.optString(2, k),
                            arr.optString(3, k)
                    };
                    if (!EXACT.containsKey(k)) {
                        EXACT.put(k, vals);
                    }
                    String trimmed = k.trim();
                    if (!EXACT.containsKey(trimmed)) {
                        EXACT.put(trimmed, vals);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    /** Translates a Portuguese UI string to the active language. */
    public static String t(Context ctx, String ptText) {
        if (ptText == null || ptText.isEmpty()) return ptText;
        String lang = getLanguage(ctx);
        int idx = langIdx(lang);
        if (idx < 0) return ptText;
        ensureRawDictLoaded(ctx);

        String trimmed = ptText.trim();
        String[] exact = EXACT.get(ptText);
        if (exact == null) exact = EXACT.get(trimmed);
        if (exact != null && idx < exact.length && exact[idx] != null && !exact[idx].isEmpty()) {
            return exact[idx];
        }
        // Fallback: replace known dynamic fragments
        String out = ptText;
        for (String[] f : FRAGMENTS) {
            if (out.contains(f[0])) {
                out = out.replace(f[0], f[idx + 1]);
            }
        }
        return out;
    }

    /**
     * Recursively translates all TextViews, Buttons, and EditText hints inside a View tree
     * when the active language is not Portuguese. Ultra-fast (~1ms) and zero layout disruption!
     */
    public static void applyToViewTree(Context ctx, View root) {
        if (root == null) return;
        String lang = getLanguage(ctx);
        if (LANG_PT.equals(lang)) return;
        applyRecursive(ctx, root);
    }

    private static void applyRecursive(Context ctx, View v) {
        if (v instanceof EditText) {
            EditText et = (EditText) v;
            CharSequence h = et.getHint();
            if (h != null && h.length() > 0) {
                String tr = t(ctx, h.toString());
                if (!tr.equals(h.toString())) et.setHint(tr);
            }
        } else if (v instanceof TextView) {
            TextView tv = (TextView) v;
            CharSequence cs = tv.getText();
            if (cs != null && cs.length() > 0) {
                String orig = cs.toString();
                String tr = t(ctx, orig);
                if (!tr.equals(orig)) tv.setText(tr);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            int n = vg.getChildCount();
            for (int i = 0; i < n; i++) {
                applyRecursive(ctx, vg.getChildAt(i));
            }
        }
    }

    private static void syncLanguageFile(String langCode) {
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "language.json");
            JSONObject o = new JSONObject();
            o.put("lang", langCode);
            o.put("updatedAt", System.currentTimeMillis());
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(o.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {}
    }
}
