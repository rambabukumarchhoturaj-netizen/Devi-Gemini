
document.getElementById("settingsBtn").onclick = ()=>{
  if(window.openPage) window.openPage("Settings");
};

document.querySelectorAll(".bottom-nav button").forEach(b=>{
 b.addEventListener("click", ()=>{
   openPage(b.dataset.page);
 });
});

function updateClock(){
 const now = new Date();

 const clock = document.getElementById("clock");
 const today = document.getElementById("today");
 const day = document.getElementById("day");

 if(clock){
   clock.textContent = now.toLocaleTimeString("hi-IN", {
     hour:"2-digit", minute:"2-digit", second:"2-digit"
   });
 }

 if(today){
   today.textContent = now.toLocaleDateString("hi-IN", {
     day:"numeric", month:"long", year:"numeric"
   });
 }

 if(day){
   day.textContent = now.toLocaleDateString("hi-IN", {
     weekday:"long"
   });
 }

 const hour = now.getHours();
 let greeting = "नमस्ते!";
 let context = "आपका दिन शुभ हो";

 if(hour >= 4 && hour < 12){
   greeting = "सुप्रभात!";
   context = "नई सुबह, नई शुरुआत";
 }else if(hour >= 12 && hour < 17){
   greeting = "नमस्कार!";
   context = "आपका दोपहर का समय";
 }else if(hour >= 17 && hour < 21){
   greeting = "शुभ संध्या!";
   context = "शाम का समय";
 }else{
   greeting = "शुभ रात्रि!";
   context = "रात का समय";
 }

 const gt = document.getElementById("greetingTitle");
 const gc = document.getElementById("greetingContext");

 if(gt) gt.textContent = greeting;
 if(gc) gc.textContent = context;
}

updateClock();
setInterval(updateClock, 1000);

// Devi Weather: reusable current, hourly and 7-day forecast loader.
// A saved manual city wins over device location, so weather still works when
// location permission is denied.
function deviManualWeatherPlace(){
  try{
    const api = window.HeartbeatChat;
    if(!api || typeof api.systemStatusJson !== "function") return null;
    const status = JSON.parse(api.systemStatusJson() || "{}");
    const weather = status.weather || {};
    if(!weather.manualCity || !weather.manualLat || !weather.manualLon) return null;
    const latitude = Number(weather.manualLat);
    const longitude = Number(weather.manualLon);
    if(!Number.isFinite(latitude) || !Number.isFinite(longitude)) return null;
    return {name:weather.manualCity, latitude, longitude, manual:true};
  }catch(error){
    return null;
  }
}

function deviLocationErrorMessage(error){
  const code = error && error.code;
  if(code === 1){
    return "Location permission नहीं मिली। Settings → Weather & Location में permission दें, या manual city सेट करें।";
  }
  if(code === 2){
    return "GPS / Location service बंद है। फोन की location चालू करें या manual city सेट करें।";
  }
  if(code === 3){
    return "Location का जवाब नहीं मिला (timeout)। दोबारा कोशिश करें या manual city सेट करें।";
  }
  return "Location उपलब्ध नहीं हुई। Permission जाँचें या manual city सेट करें।";
}

window.DEVI_LOAD_WEATHER = async function(){
  const manual = deviManualWeatherPlace();
  let lat;
  let lon;
  let locationLabel;

  if(manual){
    lat = manual.latitude;
    lon = manual.longitude;
    locationLabel = "Manual city: " + manual.name;
  }else{
    if(!navigator.geolocation) throw new Error("इस ब्राउज़र में लोकेशन सुविधा उपलब्ध नहीं");

    let position;
    try{
      position = await new Promise((resolve,reject)=>{
        navigator.geolocation.getCurrentPosition(resolve,reject,{
          enableHighAccuracy:false,
          timeout:20000,
          maximumAge:600000
        });
      });
    }catch(error){
      throw new Error(deviLocationErrorMessage(error));
    }

    lat = position.coords.latitude;
    lon = position.coords.longitude;
    locationLabel = "आपकी लोकेशन";
  }

  const params = new URLSearchParams({
    latitude:String(lat),
    longitude:String(lon),
    timezone:"auto",
    forecast_days:"7",
    current:[
      "temperature_2m","relative_humidity_2m","apparent_temperature",
      "is_day","precipitation","weather_code","wind_speed_10m",
      "wind_direction_10m","surface_pressure","visibility"
    ].join(","),
    hourly:[
      "temperature_2m","precipitation_probability",
      "weather_code","wind_speed_10m"
    ].join(","),
    daily:[
      "weather_code","temperature_2m_max","temperature_2m_min",
      "sunrise","sunset","uv_index_max","precipitation_probability_max"
    ].join(",")
  });

  const response = await fetch("https://api.open-meteo.com/v1/forecast?" + params);
  if(!response.ok) throw new Error("मौसम सर्वर से जानकारी नहीं मिली");

  const data = await response.json();
  if(!data.current || !data.daily || !data.hourly) {
    throw new Error("मौसम की पूरी जानकारी उपलब्ध नहीं");
  }

  data.deviceLocation = {latitude:lat, longitude:lon};
  data.locationLabel = locationLabel;
  data.updatedAt = new Date().toISOString();
  window.DEVI_WEATHER_DATA = data;
  window.DEVI_WEATHER_LOCATION = {
    label:locationLabel, latitude:lat, longitude:lon,
    manual:!!manual
  };
  return data;
};

window.DEVI_GEOCODE_CITY = async function(name){
  const query = String(name || "").trim();
  if(!query) throw new Error("City का नाम खाली है");

  const url = "https://geocoding-api.open-meteo.com/v1/search?name="
    + encodeURIComponent(query) + "&count=1&language=hi&format=json";
  const response = await fetch(url);
  if(!response.ok) throw new Error("Geocoding server error " + response.status);

  const data = await response.json();
  if(!data.results || !data.results.length){
    throw new Error("यह city नहीं मिली: " + query);
  }

  const place = data.results[0];
  return {
    name:place.name,
    country:place.country || place.admin1 || "",
    latitude:place.latitude,
    longitude:place.longitude
  };
};

window.DEVI_TEST_WEATHER = async function(){
  const url = "https://api.open-meteo.com/v1/forecast"
    + "?latitude=26.9124&longitude=75.7873&current=temperature_2m&timezone=auto";
  const response = await fetch(url);
  if(!response.ok) throw new Error("HTTP " + response.status);

  const data = await response.json();
  if(!data.current || typeof data.current.temperature_2m !== "number"){
    throw new Error("Unexpected response");
  }
  return "Open-Meteo जवाब दे रहा है (test point "
    + Math.round(data.current.temperature_2m) + "°C)";
};

function deviWeatherCondition(code){
  const conditions = {
    0:"साफ आसमान",1:"मुख्यतः साफ",2:"आंशिक बादल",3:"बादल",
    45:"कोहरा",48:"कोहरा",51:"हल्की बूंदाबांदी",
    53:"बूंदाबांदी",55:"तेज बूंदाबांदी",
    61:"हल्की बारिश",63:"बारिश",65:"तेज बारिश",
    71:"हल्की बर्फबारी",73:"बर्फबारी",75:"भारी बर्फबारी",
    80:"बारिश की संभावना",81:"बारिश",82:"तेज बारिश",
    95:"गरज के साथ बारिश",96:"ओलों के साथ तूफान",99:"तेज तूफान"
  };
  return conditions[code] || "मौसम की स्थिति";
}
window.DEVI_WEATHER_CONDITION = deviWeatherCondition;

async function updateWeather(){
  const element = document.getElementById("weather");
  const meta = document.getElementById("weatherMeta");
  if(!element) return;

  element.textContent = "मौसम लोड हो रहा है...";
  try{
    const data = await window.DEVI_LOAD_WEATHER();
    const current = data.current;
    element.textContent = current.temperature_2m + "°C " +
      deviWeatherCondition(current.weather_code);
    if(meta) meta.textContent =
      "आपकी लोकेशन • अपडेट: " +
      new Date(data.updatedAt).toLocaleTimeString("hi-IN",{
        hour:"2-digit",minute:"2-digit"
      });
  }catch(error){
    element.textContent = "मौसम उपलब्ध नहीं";
    if(meta) meta.textContent = error.message || "लोकेशन अनुमति और इंटरनेट जाँचें";
  }
}

document.addEventListener("click",event=>{
  if(event.target.closest("#weatherCard")){
    if(window.openPage) window.openPage("Weather");
  }
});
document.addEventListener("keydown",event=>{
  if((event.key === "Enter" || event.key === " ") &&
     event.target.closest("#weatherCard")){
    event.preventDefault();
    if(window.openPage) window.openPage("Weather");
  }
});

updateWeather();
window.setInterval(updateWeather,15 * 60 * 1000);

// Refresh clock and date when returning Home
window.addEventListener("devi-home-restored", updateClock);
window.addEventListener("devi-home-restored", updateWeather);

// Full calendar with month and year navigation
(function(){
 const card = document.getElementById("calendarCard");
 if(!card) return;

 let shown = new Date();
 const modal = document.createElement("div");
 modal.id = "deviCalendarModal";
 modal.className = "devi-calendar-modal";
 modal.hidden = true;
 modal.innerHTML = `
  <section class="devi-calendar-panel" role="dialog" aria-modal="true" aria-label="Calendar">
   <div class="calendar-top">
    <strong>पूरा कैलेंडर</strong>
    <button type="button" id="calendarClose" aria-label="बंद करें">✕</button>
   </div>
   <div class="calendar-nav">
    <button type="button" id="calendarPrevYear" aria-label="पिछला साल">«</button>
    <button type="button" id="calendarPrevMonth" aria-label="पिछला महीना">‹</button>
    <strong id="calendarHeading"></strong>
    <button type="button" id="calendarNextMonth" aria-label="अगला महीना">›</button>
    <button type="button" id="calendarNextYear" aria-label="अगला साल">»</button>
   </div>
   <div class="calendar-grid" id="calendarGrid"></div>
  </section>`;
 document.body.appendChild(modal);

 const heading = modal.querySelector("#calendarHeading");
 const grid = modal.querySelector("#calendarGrid");
 const monthNames = ["जनवरी","फ़रवरी","मार्च","अप्रैल","मई","जून","जुलाई","अगस्त","सितंबर","अक्टूबर","नवंबर","दिसंबर"];
 const weekdays = ["सोम","मंगल","बुध","गुरु","शुक्र","शनि","रवि"];

 function render(){
  const year = shown.getFullYear();
  const month = shown.getMonth();
  heading.textContent = monthNames[month] + " " + year;
  grid.replaceChildren();

  weekdays.forEach(day=>{
   const cell = document.createElement("div");
   cell.className = "calendar-weekday";
   cell.textContent = day;
   grid.appendChild(cell);
  });

  const firstDay = new Date(year, month, 1);
  const offset = (firstDay.getDay() + 6) % 7;
  const days = new Date(year, month + 1, 0).getDate();

  for(let i=0;i<offset;i++){
   const blank = document.createElement("div");
   blank.className = "calendar-empty";
   grid.appendChild(blank);
  }

  const today = new Date();
  for(let day=1;day<=days;day++){
   const cell = document.createElement("div");
   cell.className = "calendar-day";
   cell.textContent = day;
   if(day === today.getDate() && month === today.getMonth() && year === today.getFullYear()){
    cell.classList.add("calendar-today");
   }
   grid.appendChild(cell);
  }
 }

 function openCalendar(){
  shown = new Date();
  render();
  modal.hidden = false;
 }
 function closeCalendar(){ modal.hidden = true; }

 // Hardware back closes the calendar overlay before leaving the page.
 window.DEVI_CLOSE_OVERLAY = function(){
  if(!modal.hidden){
   closeCalendar();
   return true;
  }
  return false;
 };

 card.addEventListener("click", openCalendar);
 card.addEventListener("keydown", e=>{
  if(e.key === "Enter" || e.key === " "){
   e.preventDefault();
   openCalendar();
  }
 });

 modal.querySelector("#calendarClose").addEventListener("click", closeCalendar);
 modal.addEventListener("click", e=>{ if(e.target === modal) closeCalendar(); });
 modal.querySelector("#calendarPrevMonth").addEventListener("click", ()=>{
  shown.setMonth(shown.getMonth()-1); render();
 });
 modal.querySelector("#calendarNextMonth").addEventListener("click", ()=>{
  shown.setMonth(shown.getMonth()+1); render();
 });
 modal.querySelector("#calendarPrevYear").addEventListener("click", ()=>{
  shown.setFullYear(shown.getFullYear()-1); render();
 });
 modal.querySelector("#calendarNextYear").addEventListener("click", ()=>{
  shown.setFullYear(shown.getFullYear()+1); render();
 });
 document.addEventListener("keydown", e=>{ if(e.key === "Escape") closeCalendar(); });
})();

// Selectable conversation persona. This changes the UI preference only;
// actual AI response behavior requires a connected Devi engine.
(function(){
 const select = document.getElementById("personaMode");
 const note = document.getElementById("personaNote");
 if(!select) return;

 const descriptions = {
  Care:"सहयोगी और ध्यान रखने वाला अंदाज़",
  Friend:"दोस्ताना और सहज बातचीत",
  Teacher:"सीखने और समझाने वाला अंदाज़",
  Assistant:"काम और रोज़मर्रा की मदद"
 };

 try{
  const saved = localStorage.getItem("devi-persona-mode");
  if(saved && descriptions[saved]) select.value = saved;
 }catch(e){}

 function update(){
  if(note) note.textContent = descriptions[select.value] +
   " • AI इंजन जुड़ने पर व्यवहार लागू होगा";
  try{ localStorage.setItem("devi-persona-mode", select.value); }catch(e){}
 }
 select.addEventListener("change", update);
 update();
})();

// Heartbeat local chat adapter
let heartbeatPendingBubble = null;
let heartbeatBusy = false;

function heartbeatAppendMessage(className, text) {
 const messages = document.getElementById("messages");
 if(!messages) return null;
 const bubble = document.createElement("div");
 bubble.className = className;
 bubble.textContent = text;
 messages.appendChild(bubble);
 messages.scrollTop = messages.scrollHeight;
 return bubble;
}

function sendMessage(){
 const input = document.getElementById("chatInput");
 if(!input || heartbeatBusy) return;

 const value = input.value.trim();
 if(!value) return;

 heartbeatAppendMessage("user-msg", value);
 input.value = "";
 heartbeatPendingBubble = heartbeatAppendMessage(
   "assistant-msg", "स्थानीय Gemma से जवाब आ रहा है…"
 );
 heartbeatBusy = true;

 if(window.HeartbeatChat &&
    typeof window.HeartbeatChat.sendMessage === "function"){
   window.HeartbeatChat.sendMessage(value);
 }else{
   window.deviChatError("Android chat bridge उपलब्ध नहीं है।");
 }
}

window.deviAppendMessage = function(text, assistant){
 const messages = document.getElementById("messages");
 if(!messages) return;
 const bubble = document.createElement("div");
 bubble.className = assistant ? "assistant-msg" : "user-msg";
 bubble.textContent = text || "";
 messages.appendChild(bubble);
 messages.scrollTop = messages.scrollHeight;
};

window.deviChatStarted = function(id){
 if(heartbeatPendingBubble){
   heartbeatPendingBubble.dataset.executionId = String(id);
 }
};

window.deviChatNotice = function(message){
 if(heartbeatPendingBubble){
   heartbeatPendingBubble.textContent =
     message || "कृपया प्रतीक्षा करें…";
 }
};

window.deviChatError = function(message){
 if(heartbeatPendingBubble){
   heartbeatPendingBubble.textContent =
     message || "स्थानीय chat शुरू नहीं हो सकी।";
 }
 heartbeatPendingBubble = null;
 heartbeatBusy = false;
};

window.deviChatResult = function(id, stdout, stderr, exitCode, errorCode, errorMessage){
 if(!heartbeatPendingBubble ||
    heartbeatPendingBubble.dataset.executionId !== String(id)){
   return;
 }

 let answer = "स्थानीय Heartbeat runtime से जवाब नहीं मिला।";
 try{
   const payload = JSON.parse(stdout || "");
   if(payload && payload.ok === true &&
      typeof payload.response === "string" &&
      payload.executable === false &&
      payload.executed === false){
     answer = payload.response;
   }else if(payload && typeof payload.error === "string"){
     answer = payload.error;
   }
 }catch(e){
   answer = "Heartbeat का जवाब पढ़ा नहीं जा सका।";
 }

 if(exitCode !== 0 && answer === "स्थानीय Heartbeat runtime से जवाब नहीं मिला।"){
   answer = "स्थानीय मॉडल से संपर्क नहीं हो पाया।";
 }

 heartbeatPendingBubble.textContent = answer;
 heartbeatPendingBubble = null;
 heartbeatBusy = false;
 const messages = document.getElementById("messages");
 if(messages) messages.scrollTop = messages.scrollHeight;
};

document.getElementById("sendBtn").onclick = sendMessage;
window.sendMessage = sendMessage;

window.deviVoicePlaybackEvent = function(payload){
 let data;
 try{ data = typeof payload === "string" ? JSON.parse(payload) : payload; }
 catch(error){ return; }

 const bar = document.getElementById("deviVoiceBar");
 const label = document.getElementById("deviVoiceState");
 const toggle = document.getElementById("deviVoicePlayPause");
 if(!bar || !label || !toggle) return;

 bar.hidden = false;
 label.textContent = data.detail || data.state || "Gemini Voice";
 label.className = "devi-voice-state "
   + (data.state === "error" ? "status-error" : "");

 if(data.state === "paused"){
   toggle.textContent = "▶";
   toggle.dataset.action = "resume";
   toggle.setAttribute("aria-label", "Resume voice");
 }else if(data.state === "playing" || data.state === "generating"){
   toggle.textContent = "⏸";
   toggle.dataset.action = "pause";
   toggle.setAttribute("aria-label", "Pause voice");
 }else if(data.state === "error"){
   toggle.textContent = "↻";
   toggle.dataset.action = "replay";
   toggle.setAttribute("aria-label", "Retry voice");
 }else{
   toggle.textContent = "▶";
   toggle.dataset.action = "replay";
   toggle.setAttribute("aria-label", "Play voice");
 }
};

function voiceControl(action){
 if(window.HeartbeatChat
    && typeof window.HeartbeatChat.controlVoicePlayback === "function"){
   window.HeartbeatChat.controlVoicePlayback(action);
 }
}

document.getElementById("deviVoicePlayPause").onclick = event=>{
 voiceControl(event.currentTarget.dataset.action || "pause");
};

document.getElementById("deviVoiceStop").onclick = ()=> voiceControl("stop");
