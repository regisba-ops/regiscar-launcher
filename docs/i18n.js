/**
 * REGISCAR Universal Multi-Language Engine (docs/i18n.js)
 * Supported languages:
 *   - pt: Português (Default)
 *   - en: English
 *   - es: Español
 *   - zh: 中文 (Simplified Chinese)
 *   - ru: Русский (Russian)
 *
 * Automatically injects a sleek language selector into the top navigation bar of EVERY page
 * (index.html, portal.html, rastreador.html, admin.html), persists the user's choice in
 * localStorage ('regiscar_lang') and ?lang= query param, and translates all UI copy dynamically
 * (including DOM updates via MutationObserver).
 */
(function () {
  var STORAGE_KEY = 'regiscar_lang';
  var LANGS = [
    { code: 'pt', label: 'PT', flag: '🇧🇷', name: 'Português', htmlLang: 'pt-BR' },
    { code: 'en', label: 'EN', flag: '🇺🇸', name: 'English', htmlLang: 'en' },
    { code: 'es', label: 'ES', flag: '🇪🇸', name: 'Español', htmlLang: 'es' },
    { code: 'zh', label: '中文', flag: '🇨🇳', name: '中文', htmlLang: 'zh-CN' },
    { code: 'ru', label: 'RU', flag: '🇷🇺', name: 'Русский', htmlLang: 'ru' }
  ];

  // Exact-match dictionary: Portuguese -> [en, es, zh, ru]
  var EXACT = {
    // ---- NAV & COMMON ----
    'Funcionalidades': ['Features', 'Funciones', '核心功能', 'Функции'],
    'Screenshots': ['Screenshots', 'Capturas', '界面截图', 'Скриншоты'],
    'Apps': ['Apps', 'Apps', '应用套件', 'Приложения'],
    'Novidades': ['Changelog', 'Novedades', '更新日志', 'Обновления'],
    'Comunidade': ['Community', 'Comunidad', '社区', 'Сообщество'],
    'Instalação': ['Install', 'Instalación', '安装指南', 'Установка'],
    '🚗 Meu Carro': ['🚗 My Car', '🚗 Mi Auto', '🚗 我的车辆', '🚗 Моё авто'],
    'Meu Carro': ['My Car', 'Mi Auto', '我的车辆', 'Моё авто'],
    '🔒 Admin': ['🔒 Admin', '🔒 Admin', '🔒 管理后台', '🔒 Админ'],
    'Admin': ['Admin', 'Admin', '管理后台', 'Админ'],
    'Baixar Grátis': ['Free Download', 'Descargar Gratis', '免费下载', 'Скачать бесплатно'],
    '← Site REGISCAR': ['← REGISCAR Site', '← Sitio REGISCAR', '← 返回官网', '← Сайт REGISCAR'],
    'Site': ['Home', 'Sitio', '官网', 'Сайт'],
    'Sair': ['Sign Out', 'Salir', '退出登录', 'Выйти'],
    'Atualizar': ['Refresh', 'Actualizar', '刷新', 'Обновить'],
    'Fechar': ['Close', 'Cerrar', '关闭', 'Закрыть'],
    'Salvar': ['Save', 'Guardar', '保存', 'Сохранить'],
    'Cancelar': ['Cancel', 'Cancelar', '取消', 'Отмена'],
    'Excluir': ['Delete', 'Eliminar', '删除', 'Удалить'],

    // ---- INDEX.HTML HERO & SECTIONS ----
    'Transforme sua central multimídia Android em um': [
      'Transform your Android car head unit into a',
      'Transforma tu central multimedia Android en un',
      '将您的安卓车载中控升级为',
      'Превратите вашу Android-магнитолу в'
    ],
    'cockpit inteligente de última geração': [
      'next-generation smart cockpit',
      'cockpit inteligente de última generación',
      '新一代智能驾驶舱',
      'умный кокпит нового поколения'
    ],
    '100% Gratuito • Open Source • Sem Anúncios • Android 5.0 a 14+': [
      '100% Free • Open Source • No Ads • Android 5.0 to 14+',
      '100% Gratis • Código Abierto • Sin Anuncios • Android 5.0 a 14+',
      '100% 免费 • 开源 • 无广告 • 支持 Android 5.0 至 14+',
      '100% Бесплатно • Open Source • Без рекламы • Android 5.0–14+'
    ],
    'Baixar REGISCAR Launcher (APK)': [
      'Download REGISCAR Launcher (APK)',
      'Descargar REGISCAR Launcher (APK)',
      '下载 REGISCAR 桌面 (APK)',
      'Скачать REGISCAR Launcher (APK)'
    ],
    'Ver no GitHub': ['View on GitHub', 'Ver en GitHub', '在 GitHub 查看', 'Открыть на GitHub'],
    'Abrir Portal Meu Carro': ['Open My Car Portal', 'Abrir Portal Mi Auto', '打开我的车辆门户', 'Открыть портал Моё авто'],
    'Ver Funcionalidades': ['Explore Features', 'Ver Funciones', '查看全部功能', 'Все функции'],
    'Telas Reais do Ecossistema': ['Real Ecosystem Screenshots', 'Capturas Reales del Ecosistema', '实机界面展示', 'Реальные скриншоты'],
    'Ecossistema Completo de 5 Apps': ['Complete 5-App Ecosystem', 'Ecosistema Completo de 5 Apps', '完整 5 应用生态套件', 'Полная экосистема из 5 приложений'],
    'Últimas Atualizações (Changelog ao Vivo)': ['Latest Releases (Live Changelog)', 'Últimas Actualizaciones (En Vivo)', '最新版本更新日志', 'Последние обновления (Live)'],
    'Como Instalar na Sua Central Multimídia': ['How to Install on Your Head Unit', 'Cómo Instalar en Tu Central Multimedia', '如何安装到您的车载中控', 'Как установить на вашу магнитолу'],
    'Compatibilidade': ['Compatibility', 'Compatibilidad', '设备兼容性', 'Совместимость'],
    'Perguntas Frequentes': ['Frequently Asked Questions', 'Preguntas Frecuentes', '常见问题', 'Частые вопросы'],
    'Suíte REGISCAR Completa': ['Complete REGISCAR Suite', 'Suite REGISCAR Completa', 'REGISCAR 完整套件', 'Полный пакет REGISCAR'],
    'REGISCAR Launcher': ['REGISCAR Launcher', 'REGISCAR Launcher', 'REGISCAR 车机桌面', 'REGISCAR Launcher'],
    'RegisCar Rádio': ['RegisCar Radio', 'RegisCar Radio', 'RegisCar 收音机', 'RegisCar Радио'],
    'RegisCar Player': ['RegisCar Player', 'RegisCar Player', 'RegisCar 音乐播放器', 'RegisCar Плеер'],
    'RegisCar 360°': ['RegisCar 360°', 'RegisCar 360°', 'RegisCar 360°全景', 'RegisCar 360°'],
    'RegisCar Fone': ['RegisCar Phone', 'RegisCar Teléfono', 'RegisCar 蓝牙电话', 'RegisCar Телефон'],
    'Baixar APK': ['Download APK', 'Descargar APK', '下载 APK', 'Скачать APK'],

    // ---- PORTAL.HTML ----
    'Meu Carro REGISCAR': ['REGISCAR My Car', 'Mi Auto REGISCAR', 'REGISCAR 我的车辆', 'Моё авто REGISCAR'],
    'Entrar com Google': ['Sign in with Google', 'Iniciar sesión con Google', '使用 Google 登录', 'Войти через Google'],
    '📍 Mapa & Rotas': ['📍 Map & Routes', '📍 Mapa y Rutas', '📍 地图与轨迹', '📍 Карта и маршруты'],
    'Mapa & Rotas': ['Map & Routes', 'Mapa y Rutas', '地图与轨迹', 'Карта и маршруты'],
    '📷 Câmeras & DVR': ['📷 Cameras & DVR', '📷 Cámaras y DVR', '📷 摄像头与行车记录', '📷 Камеры и DVR'],
    'Câmeras & DVR': ['Cameras & DVR', 'Cámaras y DVR', '摄像头与行车记录', 'Камеры и DVR'],
    '⛽ Bordo & Abastec.': ['⛽ Trip & Fuel', '⛽ A Bordo y Comb.', '⛽ 行车与加油', '⛽ Борт и топливо'],
    '🚗 Veículo & Perfil': ['🚗 Vehicle & Profile', '🚗 Vehículo y Perfil', '🚗 车辆与资料', '🚗 Авто и профиль'],
    '📍 Posição Ao Vivo & Histórico de Rotas': ['📍 Live Location & Route History', '📍 Ubicación en Vivo y Rutas', '📍 实时定位与历史轨迹', '📍 Геолокация и история маршрутов'],
    '🛡️ Cerca Virtual (Geofence) & Alerta de Estacionamento': [
      '🛡️ Virtual Fence (Geofence) & Parking Alert',
      '🛡️ Geocerca Virtual y Alerta de Estacionamiento',
      '🛡️ 电子围栏与停车安全警报',
      '🛡️ Геозона и охранное оповещение'
    ],
    '🎥 Câmeras Ao Vivo (Streaming) & Vídeos DVR': [
      '🎥 Live Cameras (Streaming) & DVR Videos',
      '🎥 Cámaras en Vivo y Videos DVR',
      '🎥 实时摄像头与行车记录仪视频',
      '🎥 Камеры онлайн и видео DVR'
    ],
    'Frontal': ['Front', 'Frontal', '前视', 'Передняя'],
    'Traseira': ['Rear', 'Trasera', '后视', 'Задняя'],
    'Esquerda': ['Left', 'Izquierda', '左视', 'Левая'],
    'Direita': ['Right', 'Derecha', '右视', 'Правая'],
    '360° Completo': ['Full 360°', '360° Completo', '360° 全景', '360° Полный'],
    'Atualizar Lista DVR': ['Refresh DVR List', 'Actualizar Lista DVR', '刷新行车记录列表', 'Обновить список DVR'],
    'Abrir no Google Maps': ['Open in Google Maps', 'Abrir en Google Maps', '在 Google 地图打开', 'Открыть в Google Картах'],
    '🗺 Abrir no Google Maps': ['🗺 Open in Google Maps', '🗺 Abrir en Google Maps', '🗺 在 Google 地图打开', '🗺 Открыть в Google Картах'],
    '🚘 Navegar no Waze': ['🚘 Navigate in Waze', '🚘 Navegar en Waze', '🚘 使用 Waze 导航', '🚘 Навигация в Waze'],
    '📥 Baixar Trajeto (.GPX)': ['📥 Download Route (.GPX)', '📥 Descargar Ruta (.GPX)', '📥 下载轨迹 (.GPX)', '📥 Скачать трек (.GPX)'],
    '🖨 Imprimir / Salvar Relatório PDF': ['🖨 Print / Save PDF Report', '🖨 Imprimir / Guardar PDF', '🖨 打印 / 保存 PDF 报告', '🖨 Печать / Сохранить PDF'],
    '📍 Conectar ao Carro': ['📍 Connect to Car', '📍 Conectar al Auto', '📍 连接车辆', '📍 Подключиться к авто'],
    '↻ Atualizar Agora': ['↻ Refresh Now', '↻ Actualizar Ahora', '↻ 立即刷新', '↻ Обновить сейчас'],

    // ---- RASTREADOR.HTML ----
    'Rastreador Ao Vivo': ['Live Tracker', 'Rastreador en Vivo', '实时追踪器', 'Онлайн-трекер'],
    'Aguardando código do carro...': ['Waiting for car code...', 'Esperando código del auto...', '等待车辆代码...', 'Ожидание кода авто...'],
    'Veículo & Placa': ['Vehicle & Plate', 'Vehículo y Matrícula', '车辆与车牌', 'Авто и номер'],
    'Velocidade GPS': ['GPS Speed', 'Velocidad GPS', 'GPS 车速', 'Скорость GPS'],
    'Odômetro': ['Odometer', 'Odómetro', '里程表', 'Одометр'],
    'Último Sinal': ['Last Signal', 'Última Señal', '最后信号', 'Последний сигнал'],
    'Pontos Recebidos': ['Points Received', 'Puntos Recibidos', '已接收定位点', 'Получено точек'],
    '📸 Fotos Recebidas das Câmeras do Carro': ['📸 Photos Received from Car Cameras', '📸 Fotos de las Cámaras del Auto', '📸 车辆摄像头传回的照片', '📸 Фото с камер автомобиля'],
    '🛣 Histórico Recente de Posições (Últimas 12h)': ['🛣 Recent Location History (Last 12h)', '🛣 Historial Reciente (Últimas 12h)', '🛣 近期位置记录（过去12小时）', '🛣 История позиций (за 12ч)'],
    'Horário': ['Time', 'Hora', '时间', 'Время'],
    'Coordenadas': ['Coordinates', 'Coordenadas', '坐标', 'Координаты'],
    'Velocidade': ['Speed', 'Velocidad', '速度', 'Скорость'],
    'Status': ['Status', 'Estado', '状态', 'Статус'],
    'Mapa': ['Map', 'Mapa', '地图', 'Карта'],

    // ---- ADMIN.HTML ----
    'Painel Administrativo': ['Admin Panel', 'Panel Administrativo', '管理控制台', 'Панель администратора'],
    'Acesso restrito a administradores autorizados.': [
      'Restricted access to authorized administrators.',
      'Acceso restringido a administradores autorizados.',
      '仅限授权管理员访问。',
      'Доступ только для авторизованных администраторов.'
    ],
    'Contas Registradas': ['Registered Accounts', 'Cuentas Registradas', '注册账号数', 'Аккаунты'],
    'Veículos Vinculados': ['Linked Vehicles', 'Vehículos Vinculados', '已绑定车辆', 'Привязанные авто'],
    'Online Agora': ['Online Now', 'En Línea Ahora', '当前在线', 'Сейчас онлайн'],
    'Radares Comunidade': ['Community Radars', 'Radares Comunidad', '社区雷达数', 'Камеры сообщества']
  };

  // Partial / fragment replacements for longer paragraphs, headings & dynamic labels
  var FRAGMENTS = [
    ['Rastreamento Ao Vivo', 'Live Tracking', 'Rastreo en Vivo', '实时追踪', 'Онлайн-трекинг'],
    ['Computador de Bordo', 'Trip Computer', 'Computadora de a Bordo', '行车电脑', 'Бортовой компьютер'],
    ['Câmera 360°', '360° Camera', 'Cámara 360°', '360° 全景影像', 'Камера 360°'],
    ['Câmeras 360°', '360° Cameras', 'Cámaras 360°', '360° 摄像头', 'Камеры 360°'],
    ['Equalizador LED', 'LED Equalizer', 'Ecualizador LED', 'LED 频谱均衡器', 'LED-эквалайзер'],
    ['Garagem Virtual', 'Virtual Garage', 'Garaje Virtual', '虚拟车库', 'Виртуальный гараж'],
    ['Alertas de Radares', 'Speed Camera Alerts', 'Alertas de Radares', '测速雷达提醒', 'Оповещения о камерах'],
    ['Cerca Virtual', 'Virtual Fence', 'Geocerca Virtual', '电子围栏', 'Геозона'],
    ['Histórico de Rotas', 'Route History', 'Historial de Rutas', '历史轨迹', 'История маршрутов'],
    ['Modo Manobrista', 'Valet Mode', 'Modo Valet', '代客泊车模式', 'Режим парковщика'],
    ['Perfil do Motorista', 'Driver Profile', 'Perfil del Conductor', '驾驶员资料', 'Профиль водителя'],
    ['Comando de Voz', 'Voice Command', 'Comando de Voz', '语音指令', 'Голосовое управление'],
    ['Abastecimentos', 'Fuel Refills', 'Cargas de Combustible', '加油记录', 'Заправки'],
    ['Manutenção', 'Maintenance', 'Mantenimiento', '保养维护', 'Обслуживание'],
    ['Atualização', 'Update', 'Actualización', '更新', 'Обновление'],
    ['Versão', 'Version', 'Versión', '版本', 'Версия'],
    ['Baixar', 'Download', 'Descargar', '下载', 'Скачать'],
    ['Gratuito', 'Free', 'Gratis', '免费', 'Бесплатно'],
    ['Aguardando', 'Waiting', 'Esperando', '等待中', 'Ожидание'],
    ['Conectado', 'Connected', 'Conectado', '已连接', 'Подключено'],
    ['Desconectado', 'Disconnected', 'Desconectado', '未连接', 'Отключено'],
    ['Carregando', 'Loading', 'Cargando', '加载中', 'Загрузка'],
    ['Veículo', 'Vehicle', 'Vehículo', '车辆', 'Автомобиль'],
    ['Motorista', 'Driver', 'Conductor', '驾驶员', 'Водитель'],
    ['Placa', 'Plate', 'Matrícula', '车牌', 'Номер']
  ];

  var PAGE_TITLES = {
    'index': [
      'REGISCAR Launcher — Painel Inteligente Open Source para Centrais Multimídia Android',
      'REGISCAR Launcher — Open Source Smart Cockpit for Android Car Head Units',
      'REGISCAR Launcher — Cockpit Inteligente Open Source para Centrales Android',
      'REGISCAR Launcher — 开源智能安卓车机桌面系统',
      'REGISCAR Launcher — Умная Open Source оболочка для Android-магнитол'
    ],
    'portal': [
      'Meu Carro REGISCAR — Rastreamento, Bordo & Câmeras Ao Vivo',
      'REGISCAR My Car — Live Tracking, Trip Computer & Cameras',
      'Mi Auto REGISCAR — Rastreo en Vivo, A Bordo y Cámaras',
      'REGISCAR 我的车辆 — 实时定位、行车电脑与远程影像',
      'Моё авто REGISCAR — Трекинг, бортовой компьютер и камеры'
    ],
    'rastreador': [
      'REGISCAR Rastreador — Acompanhamento Ao Vivo',
      'REGISCAR Live Tracker — Real-Time Vehicle Monitoring',
      'REGISCAR Rastreador — Seguimiento en Vivo',
      'REGISCAR 实时追踪器 — 车辆位置监控',
      'REGISCAR Трекер — Отслеживание в реальном времени'
    ],
    'admin': [
      'REGISCAR Admin — Painel Administrativo',
      'REGISCAR Admin — Administration Dashboard',
      'REGISCAR Admin — Panel de Administración',
      'REGISCAR 管理后台 — 系统管理面板',
      'REGISCAR Admin — Панель администратора'
    ]
  };

  function getLangIdx(code) {
    if (code === 'en') return 0;
    if (code === 'es') return 1;
    if (code === 'zh') return 2;
    if (code === 'ru') return 3;
    return -1;
  }

  function detectInitialLang() {
    try {
      var qs = new URLSearchParams(window.location.search);
      var q = (qs.get('lang') || '').toLowerCase();
      if (LANGS.some(function (l) { return l.code === q; })) {
        localStorage.setItem(STORAGE_KEY, q);
        return q;
      }
      var saved = (localStorage.getItem(STORAGE_KEY) || 'pt').toLowerCase();
      if (LANGS.some(function (l) { return l.code === saved; })) return saved;
    } catch (e) {}
    return 'pt';
  }

  var currentLang = detectInitialLang();
  var isApplying = false;

  function translateText(ptText, lang) {
    if (!ptText || lang === 'pt') return ptText;
    var idx = getLangIdx(lang);
    if (idx < 0) return ptText;

    var trimmed = ptText.trim();
    if (!trimmed) return ptText;
    var norm = trimmed.replace(/\s+/g, ' ');
    var extDict = window.RC_I18N_DICT || null;
    if (extDict && extDict[norm] && extDict[norm][idx]) {
      return ptText.replace(trimmed, extDict[norm][idx]);
    }
    if (extDict && extDict[trimmed] && extDict[trimmed][idx]) {
      return ptText.replace(trimmed, extDict[trimmed][idx]);
    }
    if (EXACT[norm] && EXACT[norm][idx]) {
      return ptText.replace(trimmed, EXACT[norm][idx]);
    }
    if (EXACT[trimmed] && EXACT[trimmed][idx]) {
      return ptText.replace(trimmed, EXACT[trimmed][idx]);
    }
    var out = ptText;
    for (var i = 0; i < FRAGMENTS.length; i++) {
      if (out.indexOf(FRAGMENTS[i][0]) !== -1) {
        out = out.split(FRAGMENTS[i][0]).join(FRAGMENTS[i][idx + 1]);
      }
    }
    return out;
  }

  function updatePageTitle(lang) {
    var path = (window.location.pathname || '').toLowerCase();
    var key = 'index';
    if (path.indexOf('portal') !== -1) key = 'portal';
    else if (path.indexOf('rastreador') !== -1) key = 'rastreador';
    else if (path.indexOf('admin') !== -1) key = 'admin';
    var idx = lang === 'pt' ? 0 : (getLangIdx(lang) + 1);
    if (PAGE_TITLES[key] && PAGE_TITLES[key][idx]) {
      document.title = PAGE_TITLES[key][idx];
    }
    var info = LANGS.find(function (l) { return l.code === lang; });
    if (info) document.documentElement.lang = info.htmlLang;
  }

  function translateNode(node, lang) {
    if (!node) return;
    if (node.nodeType === 3) { // TEXT_NODE
      var parent = node.parentElement;
      if (!parent) return;
      var tag = parent.tagName;
      if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'CODE' || tag === 'PRE') return;
      if (parent.closest && parent.closest('.rc-lang-switcher')) return;

      if (node._rcOrig === undefined) {
        node._rcOrig = node.nodeValue;
      }
      var nextVal = (lang === 'pt') ? node._rcOrig : translateText(node._rcOrig, lang);
      if (node.nodeValue !== nextVal) {
        node.nodeValue = nextVal;
      }
      return;
    }
    if (node.nodeType === 1) { // ELEMENT_NODE
      if (node.classList && node.classList.contains('rc-lang-switcher')) return;
      if (node.tagName === 'SCRIPT' || node.tagName === 'STYLE') return;
      if (node.hasAttribute && node.hasAttribute('placeholder')) {
        if (node.dataset.rcOrigPh === undefined) {
          node.dataset.rcOrigPh = node.getAttribute('placeholder');
        }
        var ph = (lang === 'pt') ? node.dataset.rcOrigPh : translateText(node.dataset.rcOrigPh, lang);
        if (node.getAttribute('placeholder') !== ph) node.setAttribute('placeholder', ph);
      }
      var children = node.childNodes;
      for (var i = 0; i < children.length; i++) {
        translateNode(children[i], lang);
      }
    }
  }

  function injectStyles() {
    if (document.getElementById('rc-i18n-style')) return;
    var st = document.createElement('style');
    st.id = 'rc-i18n-style';
    st.textContent =
      '.rc-lang-switcher{display:inline-flex;align-items:center;gap:4px;background:rgba(18,27,41,.92);border:1px solid #243650;border-radius:999px;padding:3px 5px;flex-shrink:0;}' +
      '.rc-lang-btn{background:transparent;border:none;color:#93a4be;font-size:12px;font-weight:800;padding:4px 8px;border-radius:999px;cursor:pointer;display:inline-flex;align-items:center;gap:3px;transition:.15s;line-height:1.1;font-family:inherit;}' +
      '.rc-lang-btn:hover{color:#fff;background:rgba(0,212,255,.14);}' +
      '.rc-lang-btn.active{background:linear-gradient(135deg,#00d4ff,#2ee59d);color:#06101a;}' +
      '@media(max-width:640px){.rc-lang-btn{padding:4px 6px;font-size:11px;}}';
    document.head.appendChild(st);
  }

  function buildSwitcher() {
    var wrap = document.createElement('div');
    wrap.className = 'rc-lang-switcher';
    wrap.setAttribute('aria-label', 'Language selector');
    LANGS.forEach(function (l) {
      var btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'rc-lang-btn' + (l.code === currentLang ? ' active' : '');
      btn.dataset.lang = l.code;
      btn.title = l.name;
      btn.textContent = l.flag + ' ' + l.label;
      btn.addEventListener('click', function () {
        setLanguage(l.code);
      });
      wrap.appendChild(btn);
    });
    return wrap;
  }

  function mountSwitcher() {
    if (document.querySelector('.rc-lang-switcher')) return;
    injectStyles();
    var sw = buildSwitcher();
    var nav = document.querySelector('header .nav') || document.querySelector('header');
    if (nav) {
      nav.appendChild(sw);
    } else {
      sw.style.position = 'fixed';
      sw.style.top = '10px';
      sw.style.right = '10px';
      sw.style.zIndex = '9999';
      document.body.appendChild(sw);
    }
  }

  function updateSwitcherUi() {
    var btns = document.querySelectorAll('.rc-lang-btn');
    for (var i = 0; i < btns.length; i++) {
      btns[i].classList.toggle('active', btns[i].dataset.lang === currentLang);
    }
  }

  function setLanguage(code) {
    if (!LANGS.some(function (l) { return l.code === code; })) code = 'pt';
    currentLang = code;
    try { localStorage.setItem(STORAGE_KEY, code); } catch (e) {}
    isApplying = true;
    try {
      updatePageTitle(code);
      translateNode(document.body, code);
      updateSwitcherUi();
    } finally {
      isApplying = false;
    }
  }

  function init() {
    mountSwitcher();
    setLanguage(currentLang);

    // Keep dynamically loaded content (like GitHub changelog, Firebase cars/DVR) translated too
    if (typeof MutationObserver !== 'undefined') {
      var obs = new MutationObserver(function (mutations) {
        if (isApplying || currentLang === 'pt') return;
        isApplying = true;
        try {
          for (var i = 0; i < mutations.length; i++) {
            var added = mutations[i].addedNodes;
            for (var j = 0; j < added.length; j++) {
              translateNode(added[j], currentLang);
            }
          }
        } finally {
          isApplying = false;
        }
      });
      obs.observe(document.body, { childList: true, subtree: true });
    }
  }

  window.rcSetLanguage = setLanguage;
  window.rcGetLanguage = function () { return currentLang; };
  window.rcT = function (ptText) { return translateText(ptText, currentLang); };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
