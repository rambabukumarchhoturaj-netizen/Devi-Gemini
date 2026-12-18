(function(){
"use strict";

const content = document.getElementById("content");
const chatPanel = content ? content.querySelector(".chat-preview") : null;
let activeStream = null;
let activeMicStream = null;
let currentCamera = "environment";

function stopCamera(){
  if(activeStream){
    activeStream.getTracks().forEach(track=>track.stop());
    activeStream = null;
  }
  if(activeMicStream){
    activeMicStream.getTracks().forEach(track=>track.stop());
    activeMicStream = null;
  }
  const video = document.getElementById("deviScanVideo");
  if(video) video.srcObject = null;
}

function pageShell(title, description){
  content.innerHTML = `
    <div class="devi-mobile-page">
      <div class="devi-page-header">
        <button type="button" class="devi-page-back" id="mobilePageBack"
          aria-label="वापस">←</button>
        <div class="devi-page-heading">
          <strong>${title}</strong>
          ${description ? `<small>${description}</small>` : ""}
        </div>
        <button type="button" class="devi-page-home" id="mobilePageHome"
          aria-label="Home">⌂</button>
      </div>
      <div class="devi-page-scroll" id="deviMobilePageBody"></div>
    </div>`;
  document.getElementById("mobilePageBack").onclick = window.goBack;
  document.getElementById("mobilePageHome").onclick = window.goHome;
  return document.getElementById("deviMobilePageBody");
}

function renderChat(){
  stopCamera();

  content.innerHTML = `
    <div class="devi-mobile-page devi-chat-screen">
      <div class="devi-chat-topbar">
        <button type="button" id="mobilePageBack" aria-label="Back" title="Back">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M19 12H5M12 19l-7-7 7-7"/>
          </svg>
        </button>
        <button type="button" id="mobilePageHome" aria-label="Home" title="Home">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z"/>
          </svg>
        </button>
      </div>
      <div id="deviChatPageBody" class="devi-chat-page-body"></div>
    </div>`;

  document.getElementById("mobilePageBack").onclick = window.goBack;
  document.getElementById("mobilePageHome").onclick = window.goHome;

  const body = document.getElementById("deviChatPageBody");

  if(chatPanel){
    chatPanel.classList.add("devi-chat-page-panel");
    body.appendChild(chatPanel);
  }else{
    body.textContent = "Chat interface उपलब्ध नहीं है।";
  }
}

function renderVoice(){
  stopCamera();
  const body = pageShell("Voice Assistant", "माइक्रोफोन जाँचें। Gemini AI से बातचीत शुरू करें।");
  body.innerHTML = `
    <section class="devi-feature-card devi-voice-card">
      <div class="devi-feature-symbol">🎙</div>
      <h3>Devi Voice</h3>
      <p id="deviVoiceStatus" aria-live="polite">बातचीत शुरू करने के लिए माइक्रोफोन जाँचें।</p>
      <button type="button" class="devi-primary-action" id="deviVoiceCheck">माइक्रोफोन जाँचें</button>
    </section>`;
  document.getElementById("deviVoiceCheck").onclick = async ()=>{
    const status = document.getElementById("deviVoiceStatus");
    if(window.HeartbeatChat
       && typeof window.HeartbeatChat.startLiveVoice === "function"){
      status.textContent = "Gemini Live Voice शुरू हो रहा है… बोलिए।";
      window.HeartbeatChat.startLiveVoice();
      return;
    }
    if(!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia){
      status.textContent = "इस ब्राउज़र में माइक्रोफोन सुविधा उपलब्ध नहीं है।";
      return;
    }
    try{
      const stream = await navigator.mediaDevices.getUserMedia({audio:true});
      stream.getTracks().forEach(track=>track.stop());
      status.textContent = "माइक्रोफोन अनुमति मिल गई। AI Voice Engine जुड़ने पर बातचीत शुरू हो सकेगी।";
    }catch(error){
      status.textContent = "माइक्रोफोन अनुमति नहीं मिली। ब्राउज़र की Site Permissions में अनुमति दें।";
    }
  };
}

async function startCamera(){
  const status = document.getElementById("deviScanStatus");
  const video = document.getElementById("deviScanVideo");
  const stage = document.getElementById("deviScanStage");
  const startButton = document.getElementById("deviCameraStart");

  if(!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia){
    status.textContent = "इस ब्राउज़र में Camera API उपलब्ध नहीं है।";
    return;
  }

  if(stage) stage.classList.remove("is-scanning");
  stopCamera();

  try{
    activeStream = await navigator.mediaDevices.getUserMedia({
      audio:false,
      video:{facingMode:{ideal:currentCamera}}
    });

    video.srcObject = activeStream;
    await video.play();

    if(stage) stage.classList.add("camera-active");
    if(startButton) startButton.hidden = true;

    status.textContent = currentCamera === "environment"
      ? "Back Camera चालू है।"
      : "Front Camera चालू है।";
  }catch(error){
    activeStream = null;
    if(stage) stage.classList.remove("camera-active","is-scanning");
    if(startButton) startButton.hidden = false;
    status.textContent = "कैमरा नहीं खुला। Camera Permission जाँचें या दूसरा कैमरा चुनें।";
  }
}

function renderScan(){
  stopCamera();

  content.innerHTML = `
    <div class="devi-mobile-page devi-scan-screen">
      <div class="devi-scan-topbar">
        <button type="button" id="mobilePageBack" aria-label="Back" title="Back">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M19 12H5M12 19l-7-7 7-7"/>
          </svg>
        </button>

        <button type="button" id="deviCameraSwitch" aria-label="Switch camera" title="Front / Back">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M7 7h13l-3-3M20 7l-3 3M17 17H4l3 3M4 17l3-3"/>
            <path d="M8 10h8v4H8z"/>
          </svg>
        </button>

        <button type="button" id="mobilePageHome" aria-label="Home" title="Home">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z"/>
          </svg>
        </button>
      </div>

      <div class="devi-scan-stage" id="deviScanStage">
        <video id="deviScanVideo" class="devi-scan-video" autoplay playsinline muted></video>

        <div class="devi-scan-overlay" aria-hidden="true"></div>

        <div class="devi-scan-start-wrap">
          <button type="button" class="devi-scan-start" id="deviCameraStart" aria-label="Start camera">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M4 7h3l2-3h6l2 3h3a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z"/>
              <circle cx="12" cy="13" r="4"/>
            </svg>
            <span>कैमरा चालू करें</span>
          </button>
        </div>

        <img id="deviScanResult" class="devi-scan-result" alt="Captured scan" hidden>

        <p id="deviScanStatus" class="devi-scan-status" aria-live="polite">
          कैमरा चालू करने के लिए बटन दबाएँ।
        </p>

        <div class="devi-scan-action-dock">
          <button type="button" id="deviScanRun" class="devi-scan-run">Scan शुरू करें</button>
          <button type="button" id="deviCameraCapture" class="devi-scan-capture" aria-label="Capture" title="Capture">
            <span></span>
          </button>
          <button type="button" id="deviScanRetake" class="devi-scan-retake" hidden>दोबारा लें</button>
        </div>

        <canvas id="deviScanCanvas" class="devi-scan-canvas" hidden></canvas>
      </div>
    </div>`;

  document.getElementById("mobilePageBack").onclick = window.goBack;
  document.getElementById("mobilePageHome").onclick = window.goHome;

  document.getElementById("deviCameraStart").onclick = startCamera;

  document.getElementById("deviCameraSwitch").onclick = async ()=>{
    currentCamera = currentCamera === "environment" ? "user" : "environment";
    await startCamera();
  };

  document.getElementById("deviScanRun").onclick = ()=>{
    const stage = document.getElementById("deviScanStage");
    const status = document.getElementById("deviScanStatus");

    if(!activeStream){
      status.textContent = "पहले कैमरा चालू करें।";
      return;
    }

    const scanning = stage.classList.toggle("is-scanning");
    document.getElementById("deviScanRun").textContent =
      scanning ? "Scan रोकें" : "Scan शुरू करें";

    status.textContent = scanning
      ? "स्कैनिंग चल रही है…"
      : "स्कैनिंग रोक दी गई।";
  };

  document.getElementById("deviCameraCapture").onclick = ()=>{
    const video = document.getElementById("deviScanVideo");
    const canvas = document.getElementById("deviScanCanvas");
    const result = document.getElementById("deviScanResult");
    const stage = document.getElementById("deviScanStage");

    if(!activeStream || !video.videoWidth){
      document.getElementById("deviScanStatus").textContent = "पहले कैमरा चालू करें।";
      return;
    }

    stage.classList.remove("is-scanning");
    document.getElementById("deviScanRun").textContent = "Scan शुरू करें";

    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    canvas.getContext("2d").drawImage(video,0,0);

    result.src = canvas.toDataURL("image/jpeg",0.88);
    result.hidden = false;
    document.getElementById("deviScanRetake").hidden = false;
    document.getElementById("deviScanStatus").textContent = "फोटो Capture हो गई।";
  };

  document.getElementById("deviScanRetake").onclick = ()=>{
    document.getElementById("deviScanResult").hidden = true;
    document.getElementById("deviScanRetake").hidden = true;
    document.getElementById("deviScanStatus").textContent = "दोबारा Capture कर सकते हैं।";
  };
}


function renderLiveCamera(){
  stopCamera();

  content.innerHTML = `
    <div class="devi-mobile-page devi-live-camera-screen">
      <div class="devi-scan-topbar devi-live-topbar">
        <button type="button" id="deviLiveBack" aria-label="Back">←</button>
        <strong>Devi Live AI</strong>
        <button type="button" id="deviLiveSwitch" aria-label="Switch camera" title="Front / Back">↻</button>
      </div>

      <div class="devi-scan-stage devi-live-stage" id="deviScanStage">
        <video id="deviScanVideo" class="devi-scan-video" autoplay playsinline muted></video>
        <div class="devi-scan-overlay" aria-hidden="true"></div>

        <button type="button" class="devi-scan-start" id="deviCameraStart">
          ◉ कैमरा चालू करें
        </button>

        <p id="deviScanStatus" class="devi-scan-status" aria-live="polite">
          Live Preview के लिए कैमरा चालू करें।
        </p>
      </div>

      <section class="devi-live-conversation">
        <div class="devi-live-label">Live बातचीत</div>
        <div class="devi-live-placeholder" id="deviLiveMessages">
          <span class="devi-live-dot"></span>
          Live AI Backend अभी कनेक्ट नहीं है। यह स्क्रीन फिलहाल Camera और Mic परीक्षण के लिए है।
        </div>
        <div class="devi-live-controls">
          <button type="button" id="deviLiveMic" class="devi-live-mic">🎙 Mic चालू करें</button>
          <button type="button" id="deviLiveStop" class="devi-live-stop">■ Stop Live</button>
        </div>
      </section>
    </div>`;

  document.getElementById("deviLiveBack").onclick = ()=>{
    stopCamera();
    window.goBack();
  };

  document.getElementById("deviCameraStart").onclick = startCamera;

  document.getElementById("deviLiveSwitch").onclick = async ()=>{
    currentCamera = currentCamera === "environment" ? "user" : "environment";
    await startCamera();
  };

  document.getElementById("deviLiveMic").onclick = async ()=>{
    const button = document.getElementById("deviLiveMic");
    const status = document.getElementById("deviScanStatus");

    if(activeMicStream){
      activeMicStream.getTracks().forEach(track=>track.stop());
      activeMicStream = null;
      button.textContent = "🎙 Mic चालू करें";
      status.textContent = "Mic बंद है।";
      return;
    }

    if(!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia){
      status.textContent = "इस ब्राउज़र में Mic सुविधा उपलब्ध नहीं है।";
      return;
    }

    button.disabled = true;
    status.textContent = "Mic Permission माँगी जा रही है…";

    try{
      activeMicStream = await navigator.mediaDevices.getUserMedia({
        audio:true,
        video:false
      });
      button.textContent = "Mic बंद करें";
      status.textContent = "Mic चालू है। Live AI Backend अभी जुड़ा नहीं है।";
    }catch(error){
      activeMicStream = null;
      status.textContent = "Mic नहीं खुला। Browser Mic Permission जाँचें।";
    }finally{
      button.disabled = false;
    }
  };

  document.getElementById("deviLiveStop").onclick = ()=>{
    stopCamera();
    window.goBack();
  };
}

const MEMORY_KEY = "devi-local-mind-memory-v1";

function readMemories(){
  try{
    const value = JSON.parse(localStorage.getItem(MEMORY_KEY) || "[]");
    return Array.isArray(value) ? value : [];
  }catch(error){ return []; }
}

function renderMind(){
  stopCamera();
  const body = pageShell("Mind / Memory", "अपनी पसंद, निर्देश और उपयोगी जानकारी यहाँ सेव करें। यह जानकारी इसी डिवाइस के ब्राउज़र में रहेगी।");
  body.innerHTML = `
    <section class="devi-feature-card">
      <label for="deviMemoryInput">नई Memory या निर्देश</label>
      <textarea id="deviMemoryInput" rows="4" placeholder="उदाहरण: मुझे जवाब हिंदी में पसंद हैं।"></textarea>
      <button class="devi-primary-action" id="deviMemorySave">Memory सेव करें</button>
      <p id="deviMemoryStatus" aria-live="polite"></p>
    </section>
    <section class="devi-feature-card">
      <h3>सेव की गई Memories</h3>
      <div id="deviMemoryList"></div>
    </section>`;

  const list = document.getElementById("deviMemoryList");
  function refresh(){
    list.replaceChildren();
    const items = readMemories();
    if(!items.length){
      list.textContent = "अभी कोई Memory सेव नहीं है।";
      return;
    }
    items.forEach((item,index)=>{
      const row = document.createElement("div");
      row.className = "devi-memory-item";
      const text = document.createElement("p");
      text.textContent = item.text;
      const remove = document.createElement("button");
      remove.className = "devi-secondary-action";
      remove.textContent = "हटाएँ";
      remove.onclick = ()=>{
        const updated = readMemories();
        updated.splice(index,1);
        localStorage.setItem(MEMORY_KEY,JSON.stringify(updated));
        refresh();
      };
      row.append(text,remove);
      list.appendChild(row);
    });
  }

  document.getElementById("deviMemorySave").onclick = ()=>{
    const input = document.getElementById("deviMemoryInput");
    const value = input.value.trim();
    const status = document.getElementById("deviMemoryStatus");
    if(!value){
      status.textContent = "पहले कुछ जानकारी लिखें।";
      return;
    }
    const items = readMemories();
    items.unshift({text:value,createdAt:new Date().toISOString()});
    try{
      localStorage.setItem(MEMORY_KEY,JSON.stringify(items));
      input.value = "";
      status.textContent = "Memory इस डिवाइस पर सेव हो गई।";
      refresh();
    }catch(error){
      status.textContent = "Memory सेव नहीं हो पाई। डिवाइस में जगह जाँचें।";
    }
  };
  refresh();
}

function deviSystemStatus(){
  try{
    const api = window.HeartbeatChat;
    if(api && typeof api.systemStatusJson === "function"){
      return JSON.parse(api.systemStatusJson() || "{}") || {};
    }
  }catch(error){}
  return {};
}

function deviSetLine(id, text, ok){
  const node = document.getElementById(id);
  if(!node) return;
  node.textContent = text;
  node.className = "devi-status-line "
    + (ok === true ? "status-connected"
      : ok === false ? "status-error" : "status-pending");
}

function renderWeather(){
  stopCamera();
  const body = pageShell("मौसम", "Location, permission और Open-Meteo");

  body.innerHTML = `
    <section class="devi-weather-page">
      <div class="devi-weather-toolbar">
        <span id="deviWeatherUpdated">मौसम की जानकारी प्राप्त की जा रही है...</span>
        <button type="button" id="deviWeatherRefresh">↻ Refresh</button>
      </div>

      <section class="devi-settings-card">
        <h3>Weather setup</h3>
        <div class="devi-status-row">
          <span>Location permission</span>
          <strong id="deviWeatherPermission" class="devi-status-line">…</strong>
        </div>
        <div class="devi-status-row">
          <span>GPS / Location API</span>
          <strong id="deviWeatherGps" class="devi-status-line">…</strong>
        </div>
        <div class="devi-status-row">
          <span>Location source</span>
          <strong id="deviWeatherLocation" class="devi-status-line">…</strong>
        </div>
        <div class="devi-status-row">
          <span>Weather provider</span>
          <strong id="deviWeatherProvider" class="devi-status-line">Open-Meteo</strong>
        </div>
        <div class="devi-status-row">
          <span>Last updated</span>
          <strong id="deviWeatherLastUpdated" class="devi-status-line">…</strong>
        </div>
        <div class="devi-action-row">
          <button type="button" id="deviWeatherPermissionBtn"
            class="devi-action-button primary">📍 Permission माँगें</button>
          <button type="button" id="deviWeatherSettingsBtn"
            class="devi-action-button">App settings</button>
          <button type="button" id="deviWeatherTest"
            class="devi-action-button">🔍 Test connection</button>
        </div>
        <div class="devi-status-line" id="deviWeatherTestStatus"></div>
      </section>

      <section class="devi-settings-card">
        <h3>Manual city</h3>
        <p class="devi-small-note">Permission न मिले तो भी मौसम देखा जा सकता है।</p>
        <input id="deviWeatherCityInput" class="devi-settings-input" type="text"
          placeholder="जैसे: Jaipur" autocomplete="off">
        <div class="devi-action-row">
          <button type="button" id="deviWeatherCitySave"
            class="devi-action-button primary">City सेट करें</button>
          <button type="button" id="deviWeatherCityClear"
            class="devi-action-button">City हटाएँ</button>
        </div>
        <div class="devi-status-line" id="deviWeatherCityStatus"></div>
      </section>

      <section class="devi-weather-current">
        <div class="devi-weather-current-label">अभी का मौसम</div>
        <div class="devi-weather-temperature" id="deviWeatherTemp">--°</div>
        <div class="devi-weather-condition" id="deviWeatherCondition">लोड हो रहा है...</div>
        <div class="devi-weather-feels" id="deviWeatherFeels"></div>
      </section>
      <section class="devi-weather-sun">
        <article><span>🌅 सूर्योदय</span><strong id="deviSunrise">--</strong></article>
        <article><span>🌇 सूर्यास्त</span><strong id="deviSunset">--</strong></article>
      </section>
      <h3>आज की विस्तृत जानकारी</h3>
      <section class="devi-weather-metrics" id="deviWeatherMetrics">
        <article>💧 नमी<strong>--</strong></article>
        <article>🌬 हवा<strong>--</strong></article>
        <article>🌧 बारिश<strong>--</strong></article>
        <article>🌡 वायुदाब<strong>--</strong></article>
        <article>👁 दृश्यता<strong>--</strong></article>
        <article>☀ UV Index<strong>--</strong></article>
      </section>
      <h3>घंटेवार मौसम</h3>
      <div class="devi-weather-hourly" id="deviWeatherHourly">
        <p>जानकारी लोड हो रही है...</p>
      </div>
      <h3>अगले 7 दिन</h3>
      <div class="devi-weather-week" id="deviWeatherWeek">
        <p>जानकारी लोड हो रही है...</p>
      </div>
      <p class="devi-weather-source" id="deviWeatherSource">
        मौसम डेटा: Open-Meteo
      </p>
      <a class="devi-weather-google" href="https://www.google.com/search?q=weather"
         target="_blank" rel="noopener noreferrer">
        Google पर मौसम देखें ↗
      </a>
      <p class="devi-weather-note">
        पूर्वानुमान उपलब्ध मौसम डेटा पर आधारित है। लोकेशन अनुमति या manual city
        और इंटरनेट जरूरी हैं।
      </p>
    </section>`;

  const refresh = document.getElementById("deviWeatherRefresh");
  const status = document.getElementById("deviWeatherUpdated");
  const cityInput = document.getElementById("deviWeatherCityInput");

  function refreshSetup(){
    const system = deviSystemStatus();
    const permission = (system.permissions && system.permissions.location)
      || "unknown";
    deviSetLine("deviWeatherPermission", permission,
      permission === "granted");
    deviSetLine("deviWeatherGps",
      navigator.geolocation ? "Available · device geolocation API"
        : "Unavailable · API missing",
      !!navigator.geolocation);

    const manualCity = system.weather && system.weather.manualCity;
    const last = window.DEVI_WEATHER_LOCATION;
    const label = manualCity
      ? "Manual · " + manualCity
      : (last && last.label ? last.label : "Device location");
    deviSetLine("deviWeatherLocation", label, !!manualCity || !!last);
    if(cityInput && manualCity) cityInput.value = manualCity;
  }

  async function load(){
    refresh.disabled = true;
    status.textContent = "मौसम अपडेट हो रहा है...";
    refreshSetup();
    try{
      const data = await window.DEVI_LOAD_WEATHER();
      const cur = data.current;
      const daily = data.daily;
      const hourly = data.hourly;
      const condition = window.DEVI_WEATHER_CONDITION || (code=>"मौसम");
      const fmtTime = value => value ? new Date(value).toLocaleTimeString("hi-IN",{
        hour:"2-digit",minute:"2-digit"
      }) : "--";
      const fmtDay = value => value ? new Date(value + "T12:00:00").toLocaleDateString("hi-IN",{
        weekday:"short",day:"numeric",month:"short"
      }) : "--";

      document.getElementById("deviWeatherTemp").textContent =
        Math.round(cur.temperature_2m) + "°C";
      document.getElementById("deviWeatherCondition").textContent =
        condition(cur.weather_code);
      document.getElementById("deviWeatherFeels").textContent =
        "महसूस हो रहा है " + cur.apparent_temperature + "°C";

      document.getElementById("deviSunrise").textContent =
        fmtTime(daily.sunrise[0]);
      document.getElementById("deviSunset").textContent =
        fmtTime(daily.sunset[0]);

      const metrics = [
        ["💧 नमी",cur.relative_humidity_2m + "%"],
        ["🌬 हवा",cur.wind_speed_10m + " km/h"],
        ["🌧 बारिश",cur.precipitation + " mm"],
        ["🌡 वायुदाब",cur.surface_pressure + " hPa"],
        ["👁 दृश्यता", (cur.visibility / 1000).toFixed(1) + " km"],
        ["☀ UV Index",daily.uv_index_max[0]]
      ];
      document.getElementById("deviWeatherMetrics").innerHTML =
        metrics.map(([label,value])=>
          `<article>${label}<strong>${value}</strong></article>`).join("");

      const now = new Date();
      let first = hourly.time.findIndex(t=>new Date(t) >= now);
      if(first < 0) first = 0;
      const hourItems = [];
      for(let i=first; i<Math.min(first+12,hourly.time.length); i++){
        hourItems.push(`<article>
          <span>${fmtTime(hourly.time[i])}</span>
          <strong>${Math.round(hourly.temperature_2m[i])}°</strong>
          <small>${condition(hourly.weather_code[i])}</small>
          <small>🌧 ${hourly.precipitation_probability[i] ?? "--"}%</small>
        </article>`);
      }
      document.getElementById("deviWeatherHourly").innerHTML =
        hourItems.join("") || "<p>घंटेवार जानकारी उपलब्ध नहीं</p>";

      const weekItems = daily.time.map((day,i)=>`<article>
        <span>${fmtDay(day)}</span>
        <strong>${condition(daily.weather_code[i])}</strong>
        <span>${Math.round(daily.temperature_2m_max[i])}° / ${Math.round(daily.temperature_2m_min[i])}°</span>
        <small>🌧 ${daily.precipitation_probability_max[i] ?? "--"}%</small>
        <small>🌅 ${fmtTime(daily.sunrise[i])} · 🌇 ${fmtTime(daily.sunset[i])}</small>
      </article>`);
      document.getElementById("deviWeatherWeek").innerHTML = weekItems.join("");

      const updated = new Date(data.updatedAt).toLocaleTimeString("hi-IN",{
        hour:"2-digit",minute:"2-digit"
      });
      status.textContent = "अपडेट: " + updated;
      deviSetLine("deviWeatherLastUpdated", updated, true);
      deviSetLine("deviWeatherLocation",
        data.locationLabel || "Location", true);
      document.getElementById("deviWeatherSource").textContent =
        "स्रोत: Open-Meteo • स्थान: " + (data.locationLabel || "Location")
        + " • समय क्षेत्र: " + (data.timezone || "स्थानीय");
      document.getElementById("deviWeatherCityStatus").textContent = "";
    }catch(error){
      const message = error.message || "मौसम डेटा उपलब्ध नहीं";
      status.textContent = message;
      document.getElementById("deviWeatherCondition").textContent =
        "मौसम लोड नहीं हो पाया";
      document.getElementById("deviWeatherWeek").innerHTML =
        "<p>इंटरनेट और लोकेशन अनुमति जाँचें, manual city सेट करें, फिर Refresh दबाएँ।</p>";
      deviSetLine("deviWeatherLastUpdated", "Failed", false);
    }finally{
      refresh.disabled = false;
      refreshSetup();
    }
  }

  refresh.onclick = load;

  document.getElementById("deviWeatherPermissionBtn").onclick = ()=>{
    const api = window.HeartbeatChat;
    if(api && typeof api.requestAppPermission === "function"){
      api.requestAppPermission("location");
      deviSetLine("deviWeatherPermission", "Permission माँगी जा रही है…", null);
      setTimeout(()=>{ refreshSetup(); load(); }, 1500);
    }else{
      deviSetLine("deviWeatherPermission",
        "Android bridge उपलब्ध नहीं; browser permission जाँचें", false);
    }
  };

  document.getElementById("deviWeatherSettingsBtn").onclick = ()=>{
    const api = window.HeartbeatChat;
    if(api && typeof api.openAppSettings === "function"){
      api.openAppSettings("location");
    }
  };

  document.getElementById("deviWeatherTest").onclick = async ()=>{
    const node = document.getElementById("deviWeatherTestStatus");
    node.className = "devi-status-line status-pending";
    node.textContent = "Open-Meteo test चल रहा है…";
    try{
      const detail = await window.DEVI_TEST_WEATHER();
      node.className = "devi-status-line status-connected";
      node.textContent = "Success · " + detail;
    }catch(error){
      node.className = "devi-status-line status-error";
      node.textContent = "Fail · " + (error.message || "network error");
    }
  };

  document.getElementById("deviWeatherCitySave").onclick = async ()=>{
    const name = cityInput.value.trim();
    const node = document.getElementById("deviWeatherCityStatus");
    if(!name){
      node.className = "devi-status-line status-error";
      node.textContent = "पहले city का नाम लिखें।";
      return;
    }
    node.className = "devi-status-line status-pending";
    node.textContent = "City ढूँढी जा रही है…";
    try{
      const place = await window.DEVI_GEOCODE_CITY(name);
      const api = window.HeartbeatChat;
      if(api && typeof api.setManualWeatherCity === "function"){
        api.setManualWeatherCity(place.name,
          String(place.latitude), String(place.longitude));
      }
      node.className = "devi-status-line status-connected";
      node.textContent = "सेव: " + place.name
        + (place.country ? " (" + place.country + ")" : "");
      await load();
    }catch(error){
      node.className = "devi-status-line status-error";
      node.textContent = error.message || "City नहीं मिली";
    }
  };

  document.getElementById("deviWeatherCityClear").onclick = async ()=>{
    const api = window.HeartbeatChat;
    if(api && typeof api.setManualWeatherCity === "function"){
      api.setManualWeatherCity("", "", "");
    }
    if(cityInput) cityInput.value = "";
    const node = document.getElementById("deviWeatherCityStatus");
    node.className = "devi-status-line status-pending";
    node.textContent = "Manual city हटा दी गई; अब device location use होगी।";
    await load();
  };

  refreshSetup();

  // First time the Weather page opens without location permission: explain
  // and request it once. Manual city stays available in the same page.
  const setupStatus = deviSystemStatus();
  const locationGranted = setupStatus.permissions
    && setupStatus.permissions.location === "granted";
  const hasManualCity = setupStatus.weather
    && setupStatus.weather.manualCity;
  let permissionAskedBefore = false;
  try{
    permissionAskedBefore =
      localStorage.getItem("devi-weather-permission-asked") === "1";
  }catch(error){}

  if(locationGranted || hasManualCity){
    load();
  }else if(!permissionAskedBefore){
    try{
      localStorage.setItem("devi-weather-permission-asked", "1");
    }catch(error){}
    deviSetLine("deviWeatherPermission",
      "पहली बार permission माँगी जा रही है — मौसम के लिए location चाहिए",
      null);
    setTimeout(()=>{
      const button = document.getElementById("deviWeatherPermissionBtn");
      if(button) button.click();
    }, 700);
  }else{
    load();
  }
}

function renderPendingFeature(name){
  const body = pageShell(name, "यह फीचर अभी Pending है।");
  body.innerHTML = `
    <section class="devi-feature-card">
      <div class="devi-feature-symbol">✦</div>
      <h3>${name}</h3>
      <p>यह सुविधा अभी पूरी नहीं हुई है। इसे Connected बताकर नहीं दिखाया जाएगा।</p>
      <button type="button" class="devi-primary-action" id="pendingOpenChat">Devi Chat खोलें</button>
    </section>`;
  document.getElementById("pendingOpenChat").onclick =
    ()=> window.openPage("Chat");
}

// Home Capsule: drag from anywhere while preserving normal button taps.
function setupDeviHomeCapsuleDrag(){
  const panel = document.getElementById("deviHomeCapsule");
  if(!panel || panel.dataset.dragReady === "1") return;
  panel.dataset.dragReady = "1";

  const storageKey = "devi-home-capsule-y";
  let offset = 0;
  try{
    const parsed = Number(localStorage.getItem(storageKey));
    if(Number.isFinite(parsed)) offset = parsed;
  }catch(error){}

  const applyOffset = value=>{
    offset = value;
    panel.style.setProperty("--devi-home-panel-y", offset + "px");
  };
  applyOffset(offset);

  let pointerId = null;
  let startX = 0;
  let startY = 0;
  let startOffset = 0;
  let dragging = false;
  let suppressNextClick = false;

  panel.addEventListener("pointerdown", event=>{
    if(event.pointerType === "mouse" && event.button !== 0) return;
    if(event.target.closest("input,textarea,select,[contenteditable='true']")) return;
    if(pointerId !== null) return;

    pointerId = event.pointerId;
    startX = event.clientX;
    startY = event.clientY;
    startOffset = offset;
    dragging = false;
  });

  window.addEventListener("pointermove", event=>{
    if(pointerId !== event.pointerId) return;

    const dx = event.clientX - startX;
    const dy = event.clientY - startY;

    if(!dragging){
      if(Math.abs(dx) > 12 && Math.abs(dx) > Math.abs(dy) * 1.2){
        pointerId = null;
        return;
      }
      if(Math.abs(dy) < 7 || Math.abs(dy) < Math.abs(dx) * 1.2) return;

      dragging = true;
      panel.classList.add("is-dragging");
      try{ panel.setPointerCapture(event.pointerId); }catch(error){}
    }

    const rect = panel.getBoundingClientRect();
    const nav = document.querySelector(".bottom-nav");
    const navTop = nav ? nav.getBoundingClientRect().top : window.innerHeight - 90;
    const minOffset = 8 - (rect.top - offset);
    const maxOffset = Math.max(minOffset, navTop - 10 - (rect.bottom - offset));
    const requested = startOffset + dy;

    applyOffset(Math.max(minOffset, Math.min(maxOffset, requested)));
    event.preventDefault();
  }, {passive:false});

  function finishDrag(event){
    if(pointerId !== event.pointerId) return;

    if(dragging){
      suppressNextClick = true;
      try{ localStorage.setItem(storageKey, String(Math.round(offset))); }catch(error){}
    }

    pointerId = null;
    dragging = false;
    panel.classList.remove("is-dragging");
  }

  window.addEventListener("pointerup", finishDrag);
  window.addEventListener("pointercancel", finishDrag);

  panel.addEventListener("click", event=>{
    if(!suppressNextClick) return;
    suppressNextClick = false;
    event.preventDefault();
    event.stopPropagation();
    event.stopImmediatePropagation();
  }, true);
}

setupDeviHomeCapsuleDrag();
window.addEventListener("devi-home-restored", setupDeviHomeCapsuleDrag);

window.DEVI_OPEN_SPECIAL_PAGE = function(name){
  if(!content) return false;
  if(name === "Chat"){ renderChat(); return true; }
  if(name === "Voice"){ renderVoice(); return true; }
  if(name === "Scan"){ renderScan(); return true; }
  if(name === "Mind" || name === "Yaadein"){ renderMind(); return true; }
  if(name === "Live"){ renderLiveCamera(); return true; }
  if(name === "Settings" && window.DEVI_RENDER_SETTINGS){
    window.DEVI_RENDER_SETTINGS();
    return true;
  }
  if(name === "Gaane" || name === "Padhai" || name === "Journal"){
    renderPendingFeature(name);
    return true;
  }
  if(name === "Weather" || name === "Mausam"){ renderWeather(); return true; }
  return false;
};

window.addEventListener("pagehide",stopCamera);
})();
