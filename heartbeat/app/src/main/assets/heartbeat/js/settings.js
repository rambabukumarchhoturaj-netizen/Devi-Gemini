/* DEVI Settings: 12 sections, each on its own nested page.
   Native Keystore bridge stays the only place that touches the Gemini key. */
(function(){
 "use strict";

 const SECTIONS = [
   {id:"battery", icon:"🔋", title:"Battery Settings",
    desc:"Optimization, background service और exemption"},
   {id:"advanced", icon:"⚙", title:"Advanced Settings",
    desc:"Language, storage, app info और maintenance"},
   {id:"pc", icon:"💻", title:"PC / Computer Settings",
    desc:"Computer connection की वास्तविक स्थिति"},
   {id:"home", icon:"⌂", title:"Home Settings",
    desc:"Persona, Home capsule और first screen"},
   {id:"ai", icon:"✦", title:"AI & API Settings",
    desc:"Gemini API key, connection test और providers"},
   {id:"model", icon:"◈", title:"Model Settings",
    desc:"Text model चयन और capability filter"},
   {id:"voice", icon:"🎙", title:"Voice Settings",
    desc:"Natural voice, playback और fallback"},
   {id:"weather", icon:"☀", title:"Weather & Location Settings",
    desc:"Location permission, manual city और provider"},
   {id:"notifications", icon:"🔔", title:"Notification Settings",
    desc:"Notification permission और listener access"},
   {id:"privacy", icon:"🛡", title:"Privacy & Permissions",
    desc:"सभी Android permissions और data नियम"},
   {id:"memory", icon:"✿", title:"Memory Settings",
    desc:"Local memories और chat history"},
   {id:"connectors", icon:"🔌", title:"Connectivity / Connectors",
    desc:"Tool registry और real capability status"}
 ];

 let settingsOpen = false;
 let stack = [];
 let state = {};
 let system = {};
 let pendingSave = false;
 let lastVoices = [];
 let selectedVoice = "";
 let voiceLanguage = "";
 let autoVoice = true;
 let androidTtsFallback = false;
 let noteText = "";
 let noteError = false;

 function el(id){ return document.getElementById(id); }

 function bridgeCall(name){
   const bridge = window.HeartbeatChat;
   if(!bridge || typeof bridge[name] !== "function") return null;
   try{
     return bridge[name].apply(bridge, Array.prototype.slice.call(arguments, 1));
   }catch(error){
     return null;
   }
 }

 function escapeHtml(value){
   return String(value == null ? "" : value)
     .replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;")
     .replace(/"/g,"&quot;").replace(/'/g,"&#39;");
 }

 function statusClass(status){
   const value = String(status || "").toLowerCase();
   if(value.indexOf("connected") === 0 || value.indexOf("ready") === 0
      || value.indexOf("granted") === 0 || value.indexOf("available") === 0
      || value.indexOf("on") === 0){
     return "status-connected";
   }
   if(value.indexOf("pending") === 0 || value.indexOf("configured") === 0
      || value.indexOf("testing") === 0 || value.indexOf("checking") === 0
      || value.indexOf("off") === 0){
     return "status-pending";
   }
   return "status-error";
 }

 function consentOn(flag){
   return !!(state.consent && state.consent[flag] === true);
 }

 function consentLabel(flag){
   return consentOn(flag) ? "ON" : "OFF";
 }

 function setNote(text, error){
   noteText = text || "";
   noteError = !!error;
   const node = el("settingsNote");
   if(!node) return;
   node.textContent = noteText;
   node.className = "devi-status-line "
     + (noteError ? "status-error" : "status-connected");
 }

 function setText(id, text, status){
   const node = el(id);
   if(!node) return;
   node.textContent = text == null ? "" : text;
   if(status !== undefined){
     node.className = "devi-status-line " + statusClass(status);
   }
 }

 function pageShell(title, subtitle, body){
   return `
    <div class="devi-mobile-page devi-settings-page">
      <div class="devi-page-header">
        <button type="button" class="devi-page-back" data-settings-back
          aria-label="वापस">←</button>
        <div class="devi-page-heading">
          <strong>${escapeHtml(title)}</strong>
          ${subtitle ? `<small>${escapeHtml(subtitle)}</small>` : ""}
        </div>
        <button type="button" class="devi-page-home" data-settings-home
          aria-label="Home">⌂</button>
      </div>
      <div class="devi-page-scroll">
        ${body}
        <div id="settingsNote" class="devi-status-line"></div>
      </div>
    </div>`;
 }

 function tile(icon, title, desc, path){
   return `
    <button type="button" class="devi-tile" data-settings-go="${escapeHtml(path)}">
      <span class="devi-tile-icon" aria-hidden="true">${icon}</span>
      <span class="devi-tile-text">
        <strong>${escapeHtml(title)}</strong>
        ${desc ? `<small>${escapeHtml(desc)}</small>` : ""}
      </span>
      <span class="devi-tile-arrow" aria-hidden="true">›</span>
    </button>`;
 }

 function statusRow(label, id, value, status){
   return `<div class="devi-status-row">
     <span>${escapeHtml(label)}</span>
     <strong id="${id}" class="devi-status-line ${statusClass(status || value)}">
       ${escapeHtml(value == null ? "…" : value)}
     </strong>
   </div>`;
 }

 function actionButton(label, id, kind){
   return `<button type="button" id="${id}"
     class="devi-action-button${kind ? " " + kind : ""}">${escapeHtml(label)}</button>`;
 }

 function geminiTestText(){
   if(state.testRunning){
     const phase = state.testPhase ? String(state.testPhase) : "जाँच";
     return "Testing · " + phase + "…";
   }
   if(state.testFailed) return "Failed · दोबारा Test करें";
   if(String(state.chatStatus || "").indexOf("Connected") === 0){
     const ms = Number(state.testDurationMs);
     if(isFinite(ms) && ms > 0){
       return "OK · " + (ms / 1000).toFixed(1) + "s";
     }
     return "OK";
   }
   return "Not tested";
 }

 function geminiTestTone(){
   if(state.testRunning) return "Pending";
   if(state.testFailed) return "Unavailable";
   if(String(state.chatStatus || "").indexOf("Connected") === 0){
     return "Available";
   }
   return "Pending";
 }

 /* ------------------------------ pages ------------------------------ */

 function pageRoot(){
   return pageShell("Settings", "DEVI का व्यवस्थित control centre",
     `<div class="devi-tile-list">
        ${SECTIONS.map(section =>
          tile(section.icon, section.title, section.desc, section.id)).join("")}
      </div>
      <p class="devi-small-note">हर section का अपना page है। नीचे के Home buttons
      सिर्फ Home interface पर दिखते हैं; यहाँ Back से पिछला page खुलता है।</p>`);
 }

 function pageBattery(){
   const status = system.battery && system.battery.status
     ? system.battery.status : "Unknown · status refresh करें";
   return pageShell("Battery Settings", "Background service के लिए power rules",
     `<section class="devi-settings-card">
        ${statusRow("Battery optimization", "batteryStatus", status)}
        <p class="devi-small-note">Exemption मिलने पर Wake Word और Gemini voice
        background में कम बंद होते हैं। Android system dialog खुद दिखाएगा।</p>
        <div class="devi-action-row">
          ${actionButton("Battery exemption माँगें", "batteryRequest", "primary")}
          ${actionButton("App settings खोलें", "batteryAppSettings")}
          ${actionButton("↻ Refresh", "batteryRefresh")}
        </div>
      </section>
      <section class="devi-settings-card">
        <h3>यह क्या बदलता है</h3>
        <p class="devi-small-note">यह setting सिर्फ Android की battery
        optimization स्थिति दिखाती/माँगती है। कोई fake "optimized" दावा नहीं
        किया जाता; status वही है जो Android बताता है।</p>
      </section>`);
 }

 function pageAdvanced(){
   return pageShell("Advanced Settings", "भाषा, storage और maintenance",
     `<section class="devi-settings-card">
        <div class="devi-tile-list">
          ${tile("अ/A", "भाषा बदलें", "Hindi ↔ English UI toggle", "advanced/language")}
          ${tile("🧹", "Chat history साफ करें", "Native memory database", "advanced/storage")}
          ${tile("ℹ", "App जानकारी", "Version और build channel", "advanced/about")}
        </div>
      </section>`);
 }

 function pageAdvancedLanguage(){
   const language = (document.documentElement.getAttribute("lang") || "hi");
   return pageShell("भाषा", "UI language",
     `<section class="devi-settings-card">
        ${statusRow("वर्तमान UI भाषा", "advLanguage", language === "en" ? "English" : "हिंदी")}
        <p class="devi-small-note">भाषा बदलने पर सिर्फ interface बदलता है; AI जवाब
        की भाषा Settings में चुनी भाषा और आपके संदेश से तय होती है।</p>
        <div class="devi-action-row">
          ${actionButton("Hindi / English toggle", "advLanguageToggle", "primary")}
        </div>
      </section>`);
 }

 function pageAdvancedStorage(){
   return pageShell("Storage", "Local chat history",
     `<section class="devi-settings-card">
        ${statusRow("Native chat messages", "advChatCount",
          system.memory ? String(system.memory.chatCount) : "…")}
        ${statusRow("Native memories", "advMemoryCount",
          system.memory ? String(system.memory.memoryCount) : "…")}
        <p class="devi-small-note">Chat history हटाने से Gemini API key या
        Settings नहीं हटतीं। यह action पूर्ववत नहीं होता।</p>
        <div class="devi-action-row">
          ${actionButton("Chat history साफ करें", "advClearChat", "danger")}
          ${actionButton("↻ Refresh", "advStorageRefresh")}
        </div>
      </section>`);
 }

 function pageAdvancedAbout(){
   return pageShell("App जानकारी", "Build और architecture",
     `<section class="devi-settings-card">
        ${statusRow("App", "advAppName", "DEVI Gemini")}
        ${statusRow("Version", "advAppVersion", "3.6.1-gemini (42)")}
        ${statusRow("UI", "advAppUi", "Heartbeat WebView")}
        ${statusRow("AI engine", "advAppEngine", "Gemini only")}
        ${statusRow("Tool registry", "advAppTools",
          system.toolsAvailable != null
            ? system.toolsAvailable + " / " + system.toolsTotal + " available"
            : "…")}
        <p class="devi-small-note">API key इस फोन के encrypted Keystore storage
        में रहती है; JavaScript या logs में नहीं भेजी जाती।</p>
      </section>`);
 }

 function pagePc(){
   return pageShell("PC / Computer Settings", "Computer connection",
     `<section class="devi-settings-card">
        ${statusRow("PC connector", "pcStatus", "Unavailable · not implemented")}
        <p class="devi-small-note">इस build में कोई PC transport (USB, LAN,
        WebSocket या companion app) मौजूद नहीं है। इसलिए DEVI न computer
        commands भेज सकती है, न remote files पढ़ सकती है।</p>
        <p class="devi-small-note">जुड़ने के लिए जरूरी होगा: pairing/transport,
        authentication, permission model और एक real executor. तब तक यह
        section सिर्फ स्थिति बताता है।</p>
        <div class="devi-action-row">
          ${actionButton("Tool registry देखें", "pcOpenConnectors", "primary")}
        </div>
      </section>`);
 }

 function pageHome(){
   const personas = ["Care","Friend","Teacher","Assistant"];
   let current = "Assistant";
   try{
     const saved = localStorage.getItem("devi-persona-mode");
     if(saved && personas.indexOf(saved) >= 0) current = saved;
   }catch(error){}

   return pageShell("Home Settings", "First interface और persona",
     `<section class="devi-settings-card">
        <h3>Persona mode</h3>
        <select id="settingsPersona" class="devi-settings-input">
          ${personas.map(value => `<option value="${value}"
            ${value === current ? "selected" : ""}>${value}</option>`).join("")}
        </select>
        <p class="devi-small-note">Persona अभी local preference है; AI के
        व्यवहार पर असर तभी पड़ेगा जब वह prompt में भेजा जाए।</p>
      </section>
      <section class="devi-settings-card">
        <h3>Home capsule</h3>
        <p class="devi-small-note">Home capsule को drag करके ऊपर-नीचे किया जा सकता
        है। नीचे की position reset करने पर वह अपनी default जगह लौट आएगी।</p>
        <div class="devi-action-row">
          ${actionButton("Capsule position reset", "homeResetCapsule")}
          ${actionButton("Home खोलें", "homeOpenHome", "primary")}
        </div>
      </section>
      <section class="devi-settings-card">
        <h3>Home navigation</h3>
        <p class="devi-small-note">छह मुख्य buttons (Home, Scan, Voice, Mind,
        Live, Chat) सिर्फ Home पर दिखते हैं। किसी भी अंदरूनी page पर वे
        hidden रहते हैं।</p>
      </section>`);
 }

 function pageAi(){
   return pageShell("AI & API Settings", "Gemini API और providers",
     `<section class="devi-settings-card">
        ${statusRow("API key", "aiKeyState",
          state.keySaved ? "Saved · encrypted" : "Not saved",
          state.keySaved ? "Available" : "Unavailable")}
        ${statusRow("Chat", "aiChatStatus", state.chatStatus || "…")}
        ${statusRow("Natural Voice", "aiVoiceStatus", state.voiceStatus || "…")}
        ${statusRow("Internet", "aiInternet",
          system.internet === true ? "Available" : "Unavailable",
          system.internet === true ? "Available" : "Unavailable")}
        ${statusRow("Cloud consent", "aiCloudConsent",
          consentLabel("cloud"), consentLabel("cloud"))}
        ${statusRow("Paid API consent", "aiPaidConsent",
          consentLabel("paid"), consentLabel("paid"))}
      </section>
      <section class="devi-settings-card">
        <h3>Cloud / API Consent</h3>
        <p class="devi-small-note">Cloud request (Gemini API + tool results) के लिए
        Cloud use और Paid API दोनों consent जरूरी हैं। ON करते समय असली Android
        confirmation dialog खुलेगा; OFF करने पर तुरंत रुक जाएगा।</p>
        <div class="devi-action-row">
          ${actionButton("Cloud consent ON/OFF", "aiCloudConsentToggle")}
          ${actionButton("Paid API consent ON/OFF", "aiPaidConsentToggle")}
        </div>
      </section>
      <div class="devi-tile-list">
        ${tile("🔑", "Gemini API", "Key setup, connection test और disconnect", "ai/gemini")}
        ${tile("◈", "Model Configuration", "Text models और capability filter", "ai/models")}
        ${tile("🔌", "Other AI Providers", "कौन से providers मौजूद हैं", "ai/providers")}
      </div>`);
 }

 function pageAiGemini(){
   return pageShell("Gemini API", "Key और connection",
     `<section class="devi-settings-card">
        ${statusRow("Key", "geminiKeyState2",
          state.keySaved ? "API key encrypted storage में सेव है।"
            : "API key सेव नहीं है।",
          state.keySaved ? "Available" : "Unavailable")}
        ${statusRow("Chat", "geminiChatStatus", state.chatStatus || "…")}
        ${statusRow("Connection Test", "geminiTestStatus", geminiTestText(), geminiTestTone())}
        ${statusRow("TTS", "geminiVoiceStatus", state.voiceStatus || "…")}
        ${statusRow("Model", "geminiModelState", state.model || "कोई model चुना नहीं")}
      </section>
      <div class="devi-tile-list">
        ${tile("🔑", "API Key Setup", "Key डालें, दिखाएँ और सेव करें", "ai/gemini/key")}
        ${tile("🔍", "Connection Test", "असली Gemini API call से जाँच", "ai/gemini/test")}
        ${tile("◈", "Model Configuration", "उपलब्ध text models", "ai/models")}
      </div>
      <section class="devi-settings-card">
        <div class="devi-action-row">
          ${actionButton("✕ Key हटाएँ", "geminiDisconnect", "danger")}
        </div>
      </section>`);
 }

 function pageAiKey(){
   return pageShell("API Key Setup", "Gemini API key",
     `<section class="devi-settings-card">
        <p class="devi-small-note" id="geminiKeyState">Key status लोड हो रहा है…</p>
        <input id="geminiKeyInput" class="devi-settings-input"
          type="password" placeholder="Gemini API key"
          autocomplete="off" autocapitalize="off" spellcheck="false">
        <div class="devi-action-row">
          ${actionButton("👁 दिखाएँ", "geminiShowKey")}
          ${actionButton("सेव करें", "geminiSaveKey", "primary")}
          ${actionButton("🔍 टेस्ट करें", "geminiTestKey")}
        </div>
        ${statusRow("Chat", "geminiChatStatus", state.chatStatus || "…")}
        ${statusRow("Connection Test", "geminiTestStatus", geminiTestText(), geminiTestTone())}
        <p class="devi-small-note">Key सेव करते ही fast test अपने आप शुरू होता है।
        Key सिर्फ Android Keystore-backed storage में जाती है; यह JS, UI या logs
        में वापस नहीं पढ़ी जाती।</p>
      </section>`);
 }

 function pageAiTest(){
   return pageShell("Connection Test", "असली API call, fake success नहीं",
     `<section class="devi-settings-card">
        ${statusRow("Chat", "geminiChatStatus", state.chatStatus || "…")}
        ${statusRow("Connection Test", "geminiTestStatus", geminiTestText(), geminiTestTone())}
        ${statusRow("Natural Voice", "geminiVoiceStatus", state.voiceStatus || "…")}
        <p class="devi-small-note">Test अब saved text model पर सिर्फ एक छोटी असली
        Gemini request भेजता है (model list दोबारा download नहीं होती), इसलिए
        status तुरंत Testing → OK/Failed होता है। Success सिर्फ असली API जवाब पर
        दिखता है; key न होने या quota/network fail होने पर error ही दिखता है।</p>
        <div class="devi-action-row">
          ${actionButton("🔍 Test Connection", "geminiTestKey", "primary")}
          ${actionButton("↻ Status refresh", "aiTestRefresh")}
        </div>
      </section>`);
 }

 function pageAiModels(){
   return pageShell("Model Configuration", "Text chat models",
     `<section class="devi-settings-card">
        ${statusRow("चुना हुआ model", "geminiModelNote", state.model || "कोई model चुना नहीं")}
        <div id="geminiModels" class="devi-model-list"></div>
        <div class="devi-action-row">
          ${actionButton("↻ Models refresh", "geminiRefreshModels")}
        </div>
        <p class="devi-small-note">सिर्फ text-capable models दिखते हैं। Audio-only
        या TTS models chat के लिए कभी नहीं चुने जाते; कोई silent substitution
        नहीं होता।</p>
      </section>`);
 }

 function pageAiProviders(){
   return pageShell("AI Providers", "क्या वास्तव में जुड़ा है",
     `<section class="devi-settings-card">
        ${statusRow("Gemini (primary)", "providerGemini",
          state.chatStatus || "Pending", state.chatStatus || "Pending")}
        ${statusRow("OpenRouter", "providerOpenRouter", "Removed from this build")}
        ${statusRow("Groq", "providerGroq", "Removed from this build")}
        ${statusRow("Local model", "providerLocal", "Not connected")}
        <p class="devi-small-note">DEVI इस build में Gemini-only है। हटाए गए
        providers को UI में दोबारा नहीं जोड़ा गया, ताकि कोई झूठा "connected"
        status न दिखे।</p>
      </section>`);
 }

 function pageModel(){
   return pageShell("Model Settings", "Text model और capability",
     `<section class="devi-settings-card">
        ${statusRow("चुना हुआ model", "geminiModelNote", state.model || "कोई model चुना नहीं")}
        <div id="geminiModels" class="devi-model-list"></div>
        <div class="devi-action-row">
          ${actionButton("↻ Models refresh", "geminiRefreshModels")}
          ${actionButton("AI & API Settings", "modelOpenAi", "primary")}
        </div>
        <p class="devi-small-note">Model सूची live Gemini API से आती है और
        capability के हिसाब से filter होती है।</p>
      </section>`);
 }

 function pageVoice(){
   return pageShell("Voice Settings", "Natural voice और playback",
     `<section class="devi-settings-card">
        ${statusRow("Gemini Natural Voice", "voiceTtsStatus",
          state.voiceStatus || "…")}
        ${statusRow("चुनी हुई voice", "voiceSelectedStatus",
          state.selectedVoice || "Default", "Available")}
        ${statusRow("Auto Voice", "voiceAutoStatus",
          autoVoice ? "ON" : "OFF", autoVoice ? "Available" : "Pending")}
        ${statusRow("Android TTS fallback", "voiceFallbackStatus",
          androidTtsFallback ? "ON" : "OFF",
          androidTtsFallback ? "Available" : "Pending")}
      </section>
      <div class="devi-tile-list">
        ${tile("🎙", "Natural Voice", "Voice चुनें, filter और preview", "voice/voices")}
        ${tile("▶", "Playback Controls", "Play, pause, resume, stop", "voice/playback")}
      </div>
      <section class="devi-settings-card">
        <div class="devi-action-row">
          ${actionButton("Auto Voice toggle", "autoVoiceToggle")}
          ${actionButton("Android fallback toggle", "androidTtsFallbackToggle")}
        </div>
        <p class="devi-small-note">Gemini TTS fail होने पर app चुपचाप Android TTS
        पर नहीं जाता। Fallback सिर्फ तभी चलता है जब वह यहाँ ON हो और status में
        "Android TTS fallback" लिखा हो।</p>
      </section>`);
 }

 function pageVoiceVoices(){
   return pageShell("Natural Voice", "Gemini prebuilt voices",
     `<section class="devi-settings-card">
        <div class="devi-action-row">
          <button type="button" class="devi-chip" data-voice-lang="">All</button>
          <button type="button" class="devi-chip" data-voice-lang="hi">हिंदी</button>
          <button type="button" class="devi-chip" data-voice-lang="en">English</button>
        </div>
        <div id="geminiVoices" class="devi-model-list" data-source="documented"></div>
        <div class="devi-status-line" id="geminiVoiceNote"></div>
        <div class="devi-action-row">
          ${actionButton("↻ Voices refresh", "geminiRefreshVoices")}
          ${actionButton("▶ Preview", "geminiPreviewVoice", "primary")}
          ${actionButton("⏹ Stop", "geminiStopVoice")}
        </div>
        <div class="devi-status-line" id="geminiVoiceTestStatus"></div>
        <p class="devi-small-note">TTS input की भाषा अपने आप detect होती है; यह
        filter सिर्फ voice metadata के लिए है। API हर voice का free/paid tier
        नहीं बताती, इसलिए कोई tier दावा नहीं किया जाता।</p>
      </section>`);
 }

 function pageVoicePlayback(){
   return pageShell("Playback Controls", "Gemini answer audio",
     `<section class="devi-settings-card">
        <div class="devi-status-line" id="voicePlaybackState">Playback स्थिति: …</div>
        <div class="devi-action-row">
          ${actionButton("▶ Play", "voicePlay", "primary")}
          ${actionButton("⏸ Pause", "voicePause")}
          ${actionButton("⏵ Resume", "voiceResume")}
          ${actionButton("⏹ Stop", "voiceStop", "danger")}
        </div>
        <p class="devi-small-note">ये controls वही queue चलाते हैं जो chat जवाब
        के लिए Gemini TTS से बनती है। नया जवाब आने पर पुरानी audio queue
        साफ हो जाती है, इसलिए दो जवाब मिक्स नहीं होते।</p>
      </section>`);
 }

 function pageWeather(){
   const permission = (system.permissions && system.permissions.location) || "unknown";
   const manualCity = (system.weather && system.weather.manualCity) || "";
   const provider = (system.weather && system.weather.provider) || "Open-Meteo";
   return pageShell("Weather & Location", "Permission, city और provider",
     `<section class="devi-settings-card">
        ${statusRow("Location permission", "weatherPermissionStatus",
          permission, permission === "granted" ? "Available" : "Unavailable")}
        ${statusRow("GPS / Location service", "weatherGpsStatus",
          "Device पर जाँचें", "Pending")}
        ${statusRow("Manual city", "weatherCityValue",
          manualCity || "सेट नहीं", manualCity ? "Available" : "Pending")}
        ${statusRow("Weather provider", "weatherProviderValue",
          provider, "Available")}
        ${statusRow("Internet", "weatherInternetStatus",
          system.internet === true ? "Available" : "Unavailable",
          system.internet === true ? "Available" : "Unavailable")}
        ${statusRow("Last updated", "weatherUpdatedValue", "Weather page पर दिखेगा")}
      </section>
      <div class="devi-tile-list">
        ${tile("📍", "Location & Permission", "Permission माँगें या manual city सेट करें", "weather/location")}
        ${tile("☀", "Provider & Test", "Open-Meteo connection test", "weather/provider")}
      </div>
      <section class="devi-settings-card">
        <div class="devi-action-row">
          ${actionButton("☀ Weather page खोलें", "weatherOpenPage", "primary")}
          ${actionButton("↻ Refresh status", "weatherRefresh")}
        </div>
        <p class="devi-small-note">Permission न मिलने पर manual city हमेशा उपलब्ध
        रहती है। कोई fake weather success नहीं दिखाया जाता।</p>
      </section>`);
 }

 function pageWeatherLocation(){
   const permission = (system.permissions && system.permissions.location) || "unknown";
   const manualCity = (system.weather && system.weather.manualCity) || "";
   return pageShell("Location & Permission", "GPS या manual city",
     `<section class="devi-settings-card">
        ${statusRow("Permission", "weatherPermissionStatus", permission,
          permission === "granted" ? "Available" : "Unavailable")}
        <div class="devi-action-row">
          ${actionButton("📍 Location permission माँगें", "weatherRequestLocation", "primary")}
          ${actionButton("App settings खोलें", "weatherAppSettings")}
        </div>
        <p class="devi-small-note">Permission deny होने पर Android settings में
        जाकर "Location" को Allow करें, या नीचे manual city सेट करें।</p>
      </section>
      <section class="devi-settings-card">
        <h3>Manual city</h3>
        <input id="weatherCityInput" class="devi-settings-input" type="text"
          placeholder="जैसे: Jaipur" value="${escapeHtml(manualCity)}"
          autocomplete="off">
        <div class="devi-action-row">
          ${actionButton("City सेट करें", "weatherSaveCity", "primary")}
          ${actionButton("City हटाएँ", "weatherClearCity")}
        </div>
        <div class="devi-status-line" id="weatherCityStatus"></div>
        <p class="devi-small-note">City का नाम Open-Meteo geocoding से ढूँढा
        जाता है; coordinates मिलने पर वही weather के लिए use होते हैं।</p>
      </section>`);
 }

 function pageWeatherProvider(){
   return pageShell("Weather Provider", "Open-Meteo",
     `<section class="devi-settings-card">
        ${statusRow("Provider", "weatherProviderValue", "Open-Meteo", "Available")}
        ${statusRow("API key", "weatherProviderKey", "जरूरी नहीं", "Available")}
        ${statusRow("Forecast endpoint", "weatherProviderEndpoint",
          "api.open-meteo.com/v1/forecast", "Available")}
        <div class="devi-action-row">
          ${actionButton("🔍 Test connection", "weatherTestConnection", "primary")}
        </div>
        <div class="devi-status-line" id="weatherTestStatus"></div>
        <p class="devi-small-note">Test असली endpoint पर छोटी request भेजता है।
        Fail होने पर वही error दिखेगा; कोई cached success नहीं।</p>
      </section>`);
 }

 function pageNotifications(){
   const permission = (system.permissions && system.permissions.notifications)
     || "unknown";
   const listener = system.notifications && system.notifications.listenerAccess;
   return pageShell("Notification Settings", "Permission और listener",
     `<section class="devi-settings-card">
        ${statusRow("Notification permission", "notifPermissionStatus",
          permission, permission === "granted" ? "Available" : "Unavailable")}
        ${statusRow("Notification listener access", "notifListenerStatus",
          listener ? "Available · granted" : "Unavailable · not granted",
          listener ? "Available" : "Unavailable")}
        <div class="devi-action-row">
          ${actionButton("🔔 Permission माँगें", "notifRequest", "primary")}
          ${actionButton("Notification settings खोलें", "notifOpenSettings")}
          ${actionButton("↻ Refresh", "notifRefresh")}
        </div>
        <p class="devi-small-note">Listener access सिर्फ Android system settings
        से मिलता है। यह app access के बिना notifications नहीं पढ़ती।</p>
      </section>`);
 }

 function pagePrivacy(){
   const permissions = system.permissions || {};
   const rows = [
     ["microphone", "🎙 Microphone", "Voice Live, Wake Word"],
     ["camera", "📷 Camera", "Scan page"],
     ["location", "📍 Location", "Weather और आसपास के जवाब"],
     ["notifications", "🔔 Notifications", "Notification access"]
   ];
   return pageShell("Privacy & Permissions", "Android permissions",
     `<section class="devi-settings-card">
        ${rows.map(([key, label, usage]) => `
          <div class="devi-permission-row">
            <div>
              <strong>${label}</strong>
              <small>${usage}</small>
            </div>
            <button type="button" class="devi-chip ${statusClass(permissions[key])}"
              data-permission="${key}">
              ${escapeHtml(permissions[key] || "unknown")}
            </button>
          </div>`).join("")}
      </section>
      <section class="devi-settings-card">
        <h3>Cloud / API Consent</h3>
        ${statusRow("Cloud consent", "privacyCloudConsent",
          consentLabel("cloud"), consentLabel("cloud"))}
        ${statusRow("Paid API consent", "privacyPaidConsent",
          consentLabel("paid"), consentLabel("paid"))}
        <div class="devi-action-row">
          ${actionButton("Cloud consent ON/OFF", "privacyCloudConsentToggle")}
          ${actionButton("Paid API consent ON/OFF", "privacyPaidConsentToggle")}
        </div>
        <p class="devi-small-note">Chat/voice, ज़रूरत पर image और AntiGem tool
        results Gemini API को भेजे जाते हैं। हर ON request पर असली Android
        Allow/Deny dialog दिखता है; model या JS से consent flag trusted नहीं होता।</p>
      </section>
      <section class="devi-settings-card">
        <h3>Data नियम</h3>
        <p class="devi-small-note">• Gemini API key Keystore-encrypted storage में
        रहती है और कभी JS/logs में नहीं जाती।</p>
        <p class="devi-small-note">• Chat messages Gemini API को भेजे जाते हैं;
        local history इस डिवाइस पर रहती है।</p>
        <p class="devi-small-note">• Camera/Location सिर्फ permission मिलने पर और
        संबंधित page खुलने पर उपयोग होते हैं।</p>
        <p class="devi-small-note">• कोई background upload या hidden tracking
        इस build में नहीं है।</p>
      </section>`);
 }

 function pageMemory(){
   return pageShell("Memory Settings", "Local memory और history",
     `<section class="devi-settings-card">
        ${statusRow("Native memories", "memoryNativeCount",
          system.memory ? String(system.memory.memoryCount) : "…")}
        ${statusRow("Native chat messages", "memoryChatCount",
          system.memory ? String(system.memory.chatCount) : "…")}
        ${statusRow("Mind memories (WebView)", "memoryMindCount", "…")}
        <div class="devi-action-row">
          ${actionButton("✿ Mind / Memory खोलें", "memoryOpenMind", "primary")}
          ${actionButton("Chat history साफ करें", "memoryClearChat", "danger")}
          ${actionButton("Mind memories साफ करें", "memoryClearMind", "danger")}
        </div>
        <p class="devi-small-note">ये actions पूर्ववत नहीं होते। Gemini API key और
        Settings इनसे नहीं हटतीं।</p>
      </section>`);
 }

 function pageConnectors(){
   return pageShell("Connectivity / Connectors", "Tool registry",
     `<section class="devi-settings-card">
        ${statusRow("Registered tools", "toolsTotalStatus",
          system.toolsTotal != null ? String(system.toolsTotal) : "…")}
        ${statusRow("Available now", "toolsAvailableStatus",
          system.toolsAvailable != null ? String(system.toolsAvailable) : "…",
          "Available")}
        ${statusRow("AntiGem engine", "engineStatusRow",
          system.engine ? (system.engine.status || "…") : "…",
          system.engine && system.engine.ready ? "Available" : "Unavailable")}
        ${statusRow("Engine recovery", "engineRecoveryRow",
          system.engine
            ? ("restarts: " + (system.engine.restarts || 0)
               + (system.engine.lastError ? " · " + system.engine.lastError : ""))
            : "…")}
        <div class="devi-action-row">
          ${actionButton("↻ Registry refresh", "toolsRefresh", "primary")}
          ${actionButton("AI & API Settings", "toolsOpenAi")}
        </div>
        <p class="devi-small-note">हर tool का status live permissions और
        connection से बनता है। Unavailable tools AI को उपलब्ध नहीं बताए जाते।</p>
      </section>
      <section class="devi-settings-card">
        <h3>Tool Registry</h3>
        <div id="deviToolList"></div>
      </section>`);
 }

 /* ---------------------------- rendering ---------------------------- */

 const PAGES = {
   "": pageRoot,
   "battery": pageBattery,
   "advanced": pageAdvanced,
   "advanced/language": pageAdvancedLanguage,
   "advanced/storage": pageAdvancedStorage,
   "advanced/about": pageAdvancedAbout,
   "pc": pagePc,
   "home": pageHome,
   "ai": pageAi,
   "ai/gemini": pageAiGemini,
   "ai/gemini/key": pageAiKey,
   "ai/gemini/test": pageAiTest,
   "ai/models": pageAiModels,
   "ai/providers": pageAiProviders,
   "model": pageModel,
   "voice": pageVoice,
   "voice/voices": pageVoiceVoices,
   "voice/playback": pageVoicePlayback,
   "weather": pageWeather,
   "weather/location": pageWeatherLocation,
   "weather/provider": pageWeatherProvider,
   "notifications": pageNotifications,
   "privacy": pagePrivacy,
   "memory": pageMemory,
   "connectors": pageConnectors
 };

 function currentPath(){
   return stack.length ? stack[stack.length - 1] : "";
 }

 function go(path){
   if(!path || path === currentPath()) return;
   stack.push(path);
   render();
 }

 function back(){
   if(stack.length === 0){
     window.goHome();
     return;
   }
   stack.pop();
   render();
 }

 function render(){
   if(!settingsOpen) return;
   const content = document.getElementById("content");
   if(!content) return;

   const builder = PAGES[currentPath()] || PAGES[""];
   content.innerHTML = builder();

   bindCommon();
   bindPage(currentPath());
   refresh();

   if(noteText) setNote(noteText, noteError);
   try{ window.scrollTo(0,0); }catch(error){}
 }

 function bindCommon(){
   document.querySelectorAll("[data-settings-go]").forEach(button=>{
     button.onclick = ()=> go(button.dataset.settingsGo);
   });
   document.querySelectorAll("[data-settings-back]").forEach(button=>{
     button.onclick = back;
   });
   document.querySelectorAll("[data-settings-home]").forEach(button=>{
     button.onclick = ()=> window.goHome();
   });
   document.querySelectorAll("[data-permission]").forEach(button=>{
     button.onclick = ()=> bridgeCall(
       "requestAppPermission", button.dataset.permission);
   });
 }

 function bindPage(path){
   if(el("batteryRequest")){
     el("batteryRequest").onclick = ()=> bridgeCall("requestBatteryExemption");
   }
   if(el("batteryAppSettings")){
     el("batteryAppSettings").onclick = ()=> bridgeCall("openAppSettings","app");
   }
   if(el("batteryRefresh")){
     el("batteryRefresh").onclick = ()=>{ requestSystem(); setNote("Status refresh हो रहा है।", false); };
   }

   if(el("advLanguageToggle")){
     el("advLanguageToggle").onclick = ()=>{
       const toggle = document.getElementById("languageToggle");
       if(toggle) toggle.click();
     };
   }
   if(el("advClearChat")){
     el("advClearChat").onclick = ()=>{
       bridgeCall("clearLocalChatHistory");
       setNote("Chat history साफ करने की request भेजी गई।", false);
     };
   }
   if(el("advStorageRefresh")){
     el("advStorageRefresh").onclick = requestSystem;
   }

   if(el("pcOpenConnectors")){
     el("pcOpenConnectors").onclick = ()=> go("connectors");
   }

   if(el("settingsPersona")){
     const select = el("settingsPersona");
     select.onchange = ()=>{
       try{ localStorage.setItem("devi-persona-mode", select.value); }catch(error){}
       const home = document.getElementById("personaMode");
       if(home){
         home.value = select.value;
         home.dispatchEvent(new Event("change"));
       }
       setNote("Persona सेव हो गया: " + select.value, false);
     };
   }
   if(el("homeResetCapsule")){
     el("homeResetCapsule").onclick = ()=>{
       try{ localStorage.removeItem("devi-home-capsule-y"); }catch(error){}
       const capsule = document.getElementById("deviHomeCapsule");
       if(capsule) capsule.style.setProperty("--devi-home-panel-y","0px");
       setNote("Capsule position reset हो गई।", false);
     };
   }
   if(el("homeOpenHome")){
     el("homeOpenHome").onclick = ()=> window.goHome();
   }

   ["aiCloudConsentToggle","privacyCloudConsentToggle"].forEach(id=>{
     if(el(id)) el(id).onclick = ()=> bridgeCall(
       "setConsentFlag", "cloud", !consentOn("cloud"));
   });
   ["aiPaidConsentToggle","privacyPaidConsentToggle"].forEach(id=>{
     if(el(id)) el(id).onclick = ()=> bridgeCall(
       "setConsentFlag", "paid", !consentOn("paid"));
   });

   if(el("geminiDisconnect")){
     el("geminiDisconnect").onclick = ()=> bridgeCall("clearGeminiKey");
   }
   if(el("geminiShowKey")){
     el("geminiShowKey").onclick = ()=>{
       const input = el("geminiKeyInput");
       if(input) input.type = input.type === "password" ? "text" : "password";
     };
   }
   if(el("geminiSaveKey")){
     el("geminiSaveKey").onclick = ()=>{
       const input = el("geminiKeyInput");
       const value = input ? input.value.trim() : "";
       if(!value){
         setNote("पहले API key लिखें।", true);
         return;
       }
       pendingSave = true;
       setNote("API key सेव हो रही है · Gemini test अपने आप शुरू होगा…", false);
       if(bridgeCall("saveGeminiKey", value) === null){
         pendingSave = false;
         setNote("Android bridge उपलब्ध नहीं है; key सेव नहीं हुई।", true);
       }
     };
   }
   if(el("geminiTestKey")){
     el("geminiTestKey").onclick = ()=>{
       setText("geminiChatStatus", "Testing · शुरुआत…", "Testing");
       setText("geminiTestStatus", "Testing · शुरुआत…", "Pending");
       setNote("Gemini test शुरू · fast single request…", false);
       bridgeCall("testGemini");
     };
   }
   if(el("aiTestRefresh")){
     el("aiTestRefresh").onclick = requestState;
   }
   if(el("geminiRefreshModels")){
     el("geminiRefreshModels").onclick = ()=> bridgeCall("refreshGeminiModels");
   }
   if(el("modelOpenAi")){
     el("modelOpenAi").onclick = ()=> go("ai");
   }

   if(el("geminiRefreshVoices")){
     el("geminiRefreshVoices").onclick = ()=> bridgeCall("refreshGeminiVoices");
   }
   if(el("geminiPreviewVoice")){
     el("geminiPreviewVoice").onclick = ()=>{
       if(!selectedVoice){
         setNote("पहले voice चुनें।", true);
         return;
       }
       setNote("Preview तैयार हो रही है…", false);
       bridgeCall("previewGeminiVoice", selectedVoice);
     };
   }
   if(el("geminiStopVoice")){
     el("geminiStopVoice").onclick = ()=> bridgeCall("stopGeminiVoicePreview");
   }
   document.querySelectorAll("[data-voice-lang]").forEach(button=>{
     button.onclick = ()=>{
       voiceLanguage = button.dataset.voiceLang || "";
       document.querySelectorAll("[data-voice-lang]").forEach(chip=>{
         chip.classList.toggle("selected", chip === button);
       });
       renderVoices();
     };
   });

   if(el("autoVoiceToggle")){
     el("autoVoiceToggle").onclick = ()=> bridgeCall(
       "setAutoVoiceEnabled", !autoVoice);
   }
   if(el("androidTtsFallbackToggle")){
     el("androidTtsFallbackToggle").onclick = ()=> bridgeCall(
       "setAndroidTtsFallbackEnabled", !androidTtsFallback);
   }

   ["voicePlay","voicePause","voiceResume","voiceStop"].forEach(id=>{
     if(!el(id)) return;
     el(id).onclick = ()=>{
       const action = id.replace("voice","").toLowerCase();
       bridgeCall("controlVoicePlayback", action);
       setText("voicePlaybackState", "Playback स्थिति: " + action, "Pending");
     };
   });

   if(el("weatherRequestLocation")){
     el("weatherRequestLocation").onclick = ()=>{
       bridgeCall("requestAppPermission", "location");
       setNote("Location permission माँगी जा रही है…", false);
     };
   }
   if(el("weatherAppSettings")){
     el("weatherAppSettings").onclick = ()=> bridgeCall("openAppSettings","location");
   }
   if(el("weatherSaveCity")){
     el("weatherSaveCity").onclick = async ()=>{
       const input = el("weatherCityInput");
       const city = input ? input.value.trim() : "";
       if(!city){
         setText("weatherCityStatus", "पहले city का नाम लिखें।", "Unavailable");
         return;
       }
       setText("weatherCityStatus", "City ढूँढी जा रही है…", "Pending");
       try{
         if(typeof window.DEVI_GEOCODE_CITY !== "function"){
           throw new Error("Geocoding helper उपलब्ध नहीं");
         }
         const place = await window.DEVI_GEOCODE_CITY(city);
         bridgeCall("setManualWeatherCity", place.name,
           String(place.latitude), String(place.longitude));
         setText("weatherCityStatus",
           "सेव: " + place.name + " (" + place.country + ")", "Available");
       }catch(error){
         setText("weatherCityStatus",
           error.message || "City नहीं मिली", "Unavailable");
       }
     };
   }
   if(el("weatherClearCity")){
     el("weatherClearCity").onclick = ()=>{
       bridgeCall("setManualWeatherCity", "", "", "");
       setText("weatherCityStatus", "Manual city हटा दी गई।", "Pending");
     };
   }
   if(el("weatherTestConnection")){
     el("weatherTestConnection").onclick = async ()=>{
       setText("weatherTestStatus", "Open-Meteo test चल रहा है…", "Pending");
       try{
         if(typeof window.DEVI_TEST_WEATHER !== "function"){
           throw new Error("Weather helper उपलब्ध नहीं");
         }
         const result = await window.DEVI_TEST_WEATHER();
         setText("weatherTestStatus",
           "Success · " + result, "Available");
       }catch(error){
         setText("weatherTestStatus",
           "Fail · " + (error.message || "network error"), "Unavailable");
       }
     };
   }
   if(el("weatherOpenPage")){
     el("weatherOpenPage").onclick = ()=> window.openPage("Weather");
   }
   if(el("weatherRefresh")){
     el("weatherRefresh").onclick = ()=>{
       requestSystem();
       setNote("Weather status refresh हो रहा है।", false);
     };
   }

   if(el("notifRequest")){
     el("notifRequest").onclick = ()=> bridgeCall(
       "requestAppPermission","notifications");
   }
   if(el("notifOpenSettings")){
     el("notifOpenSettings").onclick = ()=> bridgeCall(
       "openAppSettings","notification");
   }
   if(el("notifRefresh")){
     el("notifRefresh").onclick = requestSystem;
   }

   if(el("memoryOpenMind")){
     el("memoryOpenMind").onclick = ()=> window.openPage("Mind");
   }
   if(el("memoryClearChat")){
     el("memoryClearChat").onclick = ()=>{
       bridgeCall("clearLocalChatHistory");
       setNote("Chat history साफ करने की request भेजी गई।", false);
     };
   }
   if(el("memoryClearMind")){
     el("memoryClearMind").onclick = ()=>{
       try{ localStorage.removeItem("devi-local-mind-memory-v1"); }catch(error){}
       setText("memoryMindCount", "0");
       setNote("Mind memories साफ हो गईं।", false);
     };
   }

   if(el("toolsRefresh")){
     el("toolsRefresh").onclick = ()=>{
       requestState();
       requestSystem();
       setNote("Tool registry refresh हो रही है।", false);
     };
   }
   if(el("toolsOpenAi")){
     el("toolsOpenAi").onclick = ()=> go("ai");
   }
 }

 /* ----------------------------- state ------------------------------ */

 function voiceMatchesLanguage(voice){
   if(!voiceLanguage) return true;
   const lang = String(voice.language || "").toLowerCase();
   return !lang || lang.indexOf(voiceLanguage) === 0
     || lang.indexOf("multi") >= 0;
 }

 function renderVoices(){
   const list = el("geminiVoices");
   const note = el("geminiVoiceNote");
   if(!list) return;

   const visible = lastVoices.filter(voiceMatchesLanguage);
   list.replaceChildren();

   visible.forEach(voice=>{
     const button = document.createElement("button");
     button.type = "button";
     button.className = "devi-model-option"
       + (voice.id === selectedVoice ? " selected" : "");

     const title = document.createElement("strong");
     title.textContent = (voice.id === selectedVoice ? "✓ " : "")
       + (voice.name || voice.id);
     button.appendChild(title);

     const detail = document.createElement("small");
     detail.textContent = [voice.detail || "", voice.type || ""]
       .filter(Boolean).join(" · ");
     button.appendChild(detail);

     button.onclick = ()=>{
       bridgeCall("saveGeminiVoice", voice.id);
       selectedVoice = voice.id;
       renderVoices();
     };
     list.appendChild(button);
   });

   if(!visible.length){
     const empty = document.createElement("div");
     empty.className = "devi-status-line status-pending";
     empty.textContent = "इस भाषा में कोई voice नहीं मिली। All चुनें या Voices refresh करें।";
     list.appendChild(empty);
   }

   if(note){
     note.textContent = (list.dataset.source === "live"
       ? "Live Voice Library"
       : "Documented prebuilt voice list (live catalog unavailable)")
       + " · " + visible.length + " voices दिख रही हैं";
   }
 }

 function renderModels(){
   const list = el("geminiModels");
   if(!list) return;
   list.replaceChildren();

   const models = state.models || [];
   models.forEach(model=>{
     const button = document.createElement("button");
     button.type = "button";
     button.className = "devi-model-option"
       + (model.id === state.model ? " selected" : "");

     const title = document.createElement("strong");
     title.textContent = (model.id === state.model ? "✓ " : "")
       + (model.name || model.id);
     button.appendChild(title);

     const meta = document.createElement("small");
     meta.textContent = [
       model.capabilities || "Capability unknown",
       model.access || "Access unknown",
       model.tier || ""
     ].filter(Boolean).join(" · ");
     button.appendChild(meta);

     button.title = model.id;
     button.onclick = ()=> bridgeCall("selectGeminiModel", model.id);
     list.appendChild(button);
   });

   if(!list.children.length){
     const empty = document.createElement("div");
     empty.className = "devi-status-line status-pending";
     empty.textContent = "कोई compatible text model नहीं मिला। Key सेव करके Models refresh करें।";
     list.appendChild(empty);
   }
 }

 function refresh(){
   if(!settingsOpen) return;

   setText("batteryStatus",
     (system.battery && system.battery.status) || "Unknown · status refresh करें",
     (system.battery && system.battery.status) || "Unknown");

   if(el("advChatCount")){
     setText("advChatCount", system.memory
       ? String(system.memory.chatCount) : "…");
     setText("advMemoryCount", system.memory
       ? String(system.memory.memoryCount) : "…");
   }

   setText("aiKeyState", state.keySaved ? "Saved · encrypted" : "Not saved",
     state.keySaved ? "Available" : "Unavailable");
   setText("aiChatStatus", state.chatStatus || "…", state.chatStatus);
   setText("aiVoiceStatus", state.voiceStatus || "…", state.voiceStatus);
   if(el("aiInternet")){
     setText("aiInternet", system.internet === true ? "Available" : "Unavailable",
       system.internet === true ? "Available" : "Unavailable");
   }

   ["aiCloudConsent","privacyCloudConsent"].forEach(id=>{
     setText(id, consentLabel("cloud"), consentLabel("cloud"));
   });
   ["aiPaidConsent","privacyPaidConsent"].forEach(id=>{
     setText(id, consentLabel("paid"), consentLabel("paid"));
   });
   setText("geminiKeyState2",
     state.keySaved ? "API key encrypted storage में सेव है।"
       : "API key सेव नहीं है।",
     state.keySaved ? "Available" : "Unavailable");
   setText("geminiChatStatus", state.chatStatus || "…", state.chatStatus);
   setText("geminiTestStatus", geminiTestText(), geminiTestTone());
   setText("geminiVoiceStatus", state.voiceStatus || "…", state.voiceStatus);
   setText("geminiModelState", state.model || "कोई model चुना नहीं",
     state.model ? "Available" : "Pending");

   const keyState = el("geminiKeyState");
   if(keyState){
     keyState.textContent = state.keySaved
       ? "API key इस फोन के encrypted storage में सेव है।"
       : "API key सेव नहीं है।";
   }
   const input = el("geminiKeyInput");
   if(input){
     if(pendingSave && state.keySaved){
       input.value = "";
       pendingSave = false;
     }
     input.placeholder = state.keySaved
       ? "नई key डालें (पुरानी बदलने के लिए)"
       : "Gemini API key";
   }

   lastVoices = state.voices || lastVoices;
   selectedVoice = state.selectedVoice || selectedVoice || "";
   autoVoice = state.autoVoice !== false;
   androidTtsFallback = state.androidTtsFallback === true;

   setText("voiceTtsStatus", state.voiceStatus || "…", state.voiceStatus);
   setText("voiceSelectedStatus", selectedVoice || "Default", "Available");
   setText("voiceAutoStatus", autoVoice ? "ON" : "OFF",
     autoVoice ? "Available" : "Pending");
   setText("voiceFallbackStatus", androidTtsFallback ? "ON" : "OFF",
     androidTtsFallback ? "Available" : "Pending");

   const voiceList = el("geminiVoices");
   if(voiceList){
     voiceList.dataset.source = state.voiceSource || "documented";
     renderVoices();
   }
   setText("geminiVoiceTestStatus", "Gemini TTS: "
     + (state.voiceStatus || "…"), state.voiceStatus);

   renderModels();

   const permission = (system.permissions && system.permissions.location)
     || "unknown";
   setText("weatherPermissionStatus", permission,
     permission === "granted" ? "Available" : "Unavailable");
   setText("weatherInternetStatus",
     system.internet === true ? "Available" : "Unavailable",
     system.internet === true ? "Available" : "Unavailable");
   const manualCity = (system.weather && system.weather.manualCity) || "";
   setText("weatherCityValue", manualCity || "सेट नहीं",
     manualCity ? "Available" : "Pending");

   const notifPermission = (system.permissions
     && system.permissions.notifications) || "unknown";
   setText("notifPermissionStatus", notifPermission,
     notifPermission === "granted" ? "Available" : "Unavailable");
   const listener = system.notifications
     && system.notifications.listenerAccess;
   setText("notifListenerStatus",
     listener ? "Available · granted" : "Unavailable · not granted",
     listener ? "Available" : "Unavailable");

   setText("memoryNativeCount", system.memory
     ? String(system.memory.memoryCount) : "…");
   setText("memoryChatCount", system.memory
     ? String(system.memory.chatCount) : "…");
   if(el("memoryMindCount")){
     let count = 0;
     try{
       const items = JSON.parse(
         localStorage.getItem("devi-local-mind-memory-v1") || "[]");
       count = Array.isArray(items) ? items.length : 0;
     }catch(error){}
     setText("memoryMindCount", String(count));
   }

   setText("toolsTotalStatus", system.toolsTotal != null
     ? String(system.toolsTotal) : "…");
   setText("toolsAvailableStatus", system.toolsAvailable != null
     ? String(system.toolsAvailable) : "…", "Available");
   setText("engineStatusRow",
     system.engine ? (system.engine.status || "…") : "…",
     system.engine && system.engine.ready ? "Available" : "Unavailable");
   setText("engineRecoveryRow",
     system.engine
       ? ("restarts: " + (system.engine.restarts || 0)
          + (system.engine.lastError ? " · " + system.engine.lastError : ""))
       : "…");
   if(el("deviToolList") && window.DEVI_TOOLS){
     window.DEVI_TOOLS.renderInto(el("deviToolList"));
   }
 }

 function applyState(data){
   if(!data) return;
   state = Object.assign({}, state, data);
   if(window.DEVI_TOOLS) window.DEVI_TOOLS.setState(data);
   if(settingsOpen) refresh();
 }

 function requestState(){
   if(bridgeCall("requestGeminiState") === null){
     applyState({
       keySaved:false,
       chatStatus:"Pending · Android bridge unavailable",
       voiceStatus:"Pending · Android bridge unavailable",
       models:[], voices:[]
     });
   }
 }

 function requestSystem(){
   const raw = bridgeCall("systemStatusJson");
   if(typeof raw === "string"){
     try{ system = JSON.parse(raw) || {}; }catch(error){ system = {}; }
   }
   const registryRaw = bridgeCall("toolRegistryJson");
   if(typeof registryRaw === "string" && window.DEVI_TOOLS){
     try{ window.DEVI_TOOLS.setState(JSON.parse(registryRaw)); }catch(error){}
   }
   if(settingsOpen) refresh();
 }

 window.deviGeminiEvent = function(payload){
   let data;
   try{
     data = typeof payload === "string" ? JSON.parse(payload) : payload;
   }catch(error){
     return;
   }
   if(!data) return;

   if(data.type === "state"){
     applyState(data);
     if(typeof data.note === "string" && data.note.length){
       setNote(data.note, data.noteError === true);
     }
   }else if(data.type === "message"){
     if(data.error) pendingSave = false;
     setNote(data.text, data.error);
   }
 };

 window.deviToolResult = function(payload){
   let data;
   try{
     data = typeof payload === "string" ? JSON.parse(payload) : payload;
   }catch(error){
     return;
   }
   if(!data) return;
   setNote((data.ok ? "✅ " : "⚠️ ") + (data.result || "Tool result"),
     !data.ok);
 };

 window.DEVI_RENDER_SETTINGS = function(){
   settingsOpen = true;
   stack = [];
   render();
   requestState();
   requestSystem();
 };

 window.DEVI_SETTINGS_BACK = function(){
   if(!settingsOpen) return false;
   if(stack.length > 0){
     stack.pop();
     render();
     return true;
   }
   settingsOpen = false;
   return false;
 };

 window.addEventListener("devi-home-restored", ()=>{
   settingsOpen = false;
   stack = [];
 });

 // Testability hook: returns the exact HTML for a settings path without
 // touching the live DOM. Used by heartbeat/web-tests.
 window.DEVI_SETTINGS_HTML = function(path){
   const builder = PAGES[path] || PAGES[""];
   return builder();
 };

 window.DEVI_SETTINGS_PATHS = function(){
   return Object.keys(PAGES);
 };

})();
