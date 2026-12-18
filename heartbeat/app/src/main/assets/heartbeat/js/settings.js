/* DEVI Settings page: single in-app settings surface.
   All Gemini key handling stays in the native Keystore-backed bridge. */
(function(){
 "use strict";

 let pendingSave = false;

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

 function statusClass(status){
   const value = String(status || "").toLowerCase();
   if(value.indexOf("connected") === 0 || value.indexOf("ready") === 0
      || value.indexOf("granted") === 0 || value.indexOf("available") === 0){
     return "status-connected";
   }
   if(value.indexOf("pending") === 0 || value.indexOf("configured") === 0){
     return "status-pending";
   }
   return "status-error";
 }

 function setStatus(id, prefix, status){
   const node = el(id);
   if(!node) return;
   node.textContent = prefix + (status || "Unknown");
   node.className = "devi-status-line " + statusClass(status);
 }

 function renderModels(models, selected){
   const list = el("geminiModels");
   if(!list) return;
   list.replaceChildren();

   (models || []).forEach(model=>{
     const button = document.createElement("button");
     button.type = "button";
     button.className = "devi-model-option"
       + (model.id === selected ? " selected" : "");
     button.textContent = (model.id === selected ? "✓ " : "")
       + (model.name || model.id);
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

 function runFeatureAction(action){
   if(!action || action === "none") return;
   if(action === "chat"){ window.openPage("Chat"); return; }
   if(action === "scan"){ window.openPage("Scan"); return; }
   if(action === "mind"){ window.openPage("Mind"); return; }
   if(action === "voice"){ bridgeCall("startLiveVoice"); return; }
   if(action === "home"){ window.goHome(); return; }
   if(action === "settings"){ window.scrollTo(0,0); return; }
   if(action === "gemini"){
     const input = el("geminiKeyInput");
     if(input) input.focus();
     return;
   }
   if(action.indexOf("permission:") === 0){
     bridgeCall("requestAppPermission", action.split(":")[1]);
   }
 }

 function renderFeatures(features){
   const list = el("featureStatusList");
   if(!list) return;
   list.replaceChildren();

   (features || []).forEach(feature=>{
     const row = document.createElement("div");
     row.className = "devi-feature-status-row";

     const name = document.createElement("strong");
     name.textContent = feature.name || "Feature";
     row.appendChild(name);

     const state = document.createElement("span");
     state.className = "devi-status-line " + statusClass(feature.status);
     state.textContent = feature.status || "Unknown";
     row.appendChild(state);

     const action = document.createElement("button");
     action.type = "button";
     action.className = "devi-feature-action";
     const hasAction = feature.action && feature.action !== "none";
     action.textContent = hasAction ? "खोलें" : "उपलब्ध नहीं";
     action.disabled = !hasAction;
     action.onclick = ()=> runFeatureAction(feature.action);
     row.appendChild(action);

     list.appendChild(row);
   });
 }

 function renderPermissions(permissions){
   const node = el("permissionStatus");
   if(!node) return;
   const data = permissions || {};
   const parts = [
     "Mic: " + (data.microphone || "unknown"),
     "Camera: " + (data.camera || "unknown"),
     "Location: " + (data.location || "unknown"),
     "Notifications: " + (data.notifications || "unknown")
   ];
   node.textContent = parts.join(" · ");
   node.className = "devi-status-line "
     + ((data.microphone === "granted" && data.location === "granted")
        ? "status-connected" : "status-pending");
 }

 function applyState(data){
   if(!data) return;

   const keyState = el("geminiKeyState");
   if(keyState){
     keyState.textContent = data.keySaved
       ? "API key इस फोन के encrypted storage में सेव है।"
       : "API key सेव नहीं है।";
   }

   const input = el("geminiKeyInput");
   if(input){
     if(pendingSave && data.keySaved){
       input.value = "";
       pendingSave = false;
     }
     input.placeholder = data.keySaved
       ? "नई key डालें (पुरानी बदलने के लिए)"
       : "Gemini API key";
   }

   setStatus("geminiChatStatus", "Chat: ", data.chatStatus);
   setStatus("geminiVoiceStatus", "Live Voice: ", data.voiceStatus);

   const note = el("geminiModelNote");
   if(note){
     note.textContent = data.note || (data.model
       ? "Selected model: " + data.model
       : "कोई model चुना नहीं गया।");
     note.className = "devi-status-line "
       + (data.model ? "status-connected" : "status-pending");
   }

   renderModels(data.models, data.model);
   renderFeatures(data.features);
   renderPermissions(data.permissions);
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
   }else if(data.type === "message"){
     if(data.error) pendingSave = false;
     const note = el("geminiModelNote");
     if(note){
       note.textContent = data.text || "";
       note.className = "devi-status-line "
         + (data.error ? "status-error" : "status-connected");
     }
   }
 };

 function requestState(){
   if(bridgeCall("requestGeminiState") === null){
     applyState({
       keySaved:false,
       chatStatus:"Pending · Android bridge unavailable",
       voiceStatus:"Pending · Android bridge unavailable",
       permissions:{},
       features:[],
       models:[]
     });
   }
 }

 window.DEVI_RENDER_SETTINGS = function(){
   const content = document.getElementById("content");
   if(!content) return;

   content.innerHTML = `
    <div class="devi-mobile-page devi-settings-page">
      <div class="page-navigation">
        <button class="page-nav-btn" id="settingsBack">← वापस</button>
        <button class="page-nav-btn" id="settingsHome">⌂ Home</button>
      </div>

      <section class="card devi-settings-card">
        <h2>Gemini AI</h2>
        <p class="description" id="geminiKeyState">Key status लोड हो रहा है…</p>
        <input id="geminiKeyInput" class="devi-settings-input"
          type="password" placeholder="Gemini API key"
          autocomplete="off" autocapitalize="off" spellcheck="false">
        <div class="quick-actions">
          <button type="button" id="geminiShowKey">👁 दिखाएँ</button>
          <button type="button" id="geminiSaveKey">सेव करें</button>
          <button type="button" id="geminiTestKey">टेस्ट करें</button>
        </div>
        <div class="devi-status-line" id="geminiChatStatus">Chat: …</div>
        <div class="devi-status-line" id="geminiVoiceStatus">Live Voice: …</div>
        <h3>Text chat models</h3>
        <div id="geminiModels" class="devi-model-list"></div>
        <div class="quick-actions">
          <button type="button" id="geminiRefreshModels">↻ Models</button>
          <button type="button" id="geminiDisconnect">✕ Key हटाएँ</button>
        </div>
        <div class="devi-status-line" id="geminiModelNote"></div>
      </section>

      <section class="card devi-settings-card">
        <h2>Feature Status</h2>
        <div id="featureStatusList"></div>
        <button type="button" id="featuresRefresh">↻ Status refresh</button>
      </section>

      <section class="card devi-settings-card">
        <h2>Permissions</h2>
        <div class="quick-actions">
          <button type="button" data-permission="microphone">🎙 Mic</button>
          <button type="button" data-permission="camera">📷 Camera</button>
          <button type="button" data-permission="location">📍 Location</button>
          <button type="button" data-permission="notifications">🔔 Notifications</button>
        </div>
        <div id="permissionStatus" class="devi-status-line"></div>
      </section>
    </div>`;

   el("settingsBack").onclick = ()=> window.goHome();
   el("settingsHome").onclick = ()=> window.goHome();

   el("geminiShowKey").onclick = ()=>{
     const input = el("geminiKeyInput");
     input.type = input.type === "password" ? "text" : "password";
   };

   el("geminiSaveKey").onclick = ()=>{
     const input = el("geminiKeyInput");
     const value = input ? input.value.trim() : "";
     if(!value){
       const note = el("geminiModelNote");
       if(note) note.textContent = "पहले API key लिखें।";
       return;
     }
     pendingSave = true;
     if(bridgeCall("saveGeminiKey", value) === null){
       pendingSave = false;
       const note = el("geminiModelNote");
       if(note){
         note.textContent = "Android bridge उपलब्ध नहीं है; key सेव नहीं हुई।";
         note.className = "devi-status-line status-error";
       }
     }
   };

   el("geminiTestKey").onclick = ()=>{
     setStatus("geminiChatStatus", "Chat: ", "Pending · Testing…");
     bridgeCall("testGemini");
   };

   el("geminiRefreshModels").onclick = ()=>{
     bridgeCall("refreshGeminiModels");
   };

   el("geminiDisconnect").onclick = ()=>{
     bridgeCall("clearGeminiKey");
   };

   el("featuresRefresh").onclick = requestState;

   document.querySelectorAll("[data-permission]").forEach(button=>{
     button.onclick = ()=> bridgeCall(
       "requestAppPermission", button.dataset.permission);
   });

   requestState();
 };

})();
