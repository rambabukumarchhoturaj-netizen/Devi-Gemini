(function(){
 "use strict";

 const el = id => document.getElementById(id);
 let recognition = null;
 let dictating = false;
 let finalText = "";
 let baseText = "";

 function updateComposer(){
  const field = el("chatInput");
  const action = el("sendBtn");
  const mic = el("composerMicBtn");
  if(!field || !action) return;

  const hasText = field.value.trim().length > 0;
  action.classList.toggle("send-mode", hasText);
  action.classList.toggle("live-mode", !hasText);
  action.setAttribute("aria-label", hasText ? "Send" : "Live");
  action.title = hasText ? "Send message" : "Live Voice";

  if(mic){
   mic.classList.toggle("dictating", dictating);
   mic.setAttribute("aria-pressed", String(dictating));
   mic.title = dictating ? "बोलना रोकें" : "बोलकर लिखें";
  }
 }

 function stopDictation(){
  dictating = false;
  updateComposer();
  if(recognition){
   try{ recognition.stop(); }catch(e){}
  }
 }

 function startDictation(){
  const SpeechRecognition =
   window.SpeechRecognition || window.webkitSpeechRecognition;

  if(!SpeechRecognition){
   alert("इस ब्राउज़र में Speech-to-Text उपलब्ध नहीं है। Chrome में हिंदी Voice Typing जाँचें।");
   return;
  }

  if(dictating){
   stopDictation();
   return;
  }

  const field = el("chatInput");
  if(!field) return;

  baseText = field.value.trim();
  finalText = "";

  recognition = new SpeechRecognition();
  recognition.lang = "hi-IN";
  recognition.continuous = true;
  recognition.interimResults = true;

  dictating = true;
  updateComposer();

  recognition.onresult = event => {
   let interim = "";

   for(let i = event.resultIndex; i < event.results.length; i++){
    const transcript = event.results[i][0].transcript.trim();
    if(event.results[i].isFinal){
     finalText = (finalText + " " + transcript).trim();
    }else{
     interim = (interim + " " + transcript).trim();
    }
   }

   field.value = [baseText, finalText, interim]
    .filter(Boolean).join(" ").trim();

   field.dispatchEvent(new Event("input", {bubbles:true}));
   updateComposer();
  };

  recognition.onerror = event => {
   console.warn("Dictation error:", event.error);
   if(event.error === "not-allowed" || event.error === "service-not-allowed"){
    dictating = false;
    updateComposer();
    alert("माइक्रोफोन की अनुमति नहीं मिली। ब्राउज़र में Microphone permission जाँचें।");
   }
  };

  recognition.onend = () => {
   if(dictating && recognition){
    updateComposer();
    window.setTimeout(() => {
     if(!dictating || !recognition) return;
     try{ recognition.start(); }
     catch(e){ console.warn("Dictation restart:", e); }
    }, 250);
   }else{
    updateComposer();
   }
  };

  try{
   recognition.start();
  }catch(error){
   dictating = false;
   updateComposer();
   alert("माइक्रोफोन शुरू नहीं हुआ: " + error.message);
  }
 }

 function sendCurrent(){
  const field = el("chatInput");
  if(!field || !field.value.trim()) return;

  if(dictating) stopDictation();

  if(typeof window.sendMessage === "function"){
   window.sendMessage();
   window.setTimeout(updateComposer, 50);
  }else{
   console.error("sendMessage function नहीं मिली।");
  }
 }

 document.addEventListener("input", event => {
  if(event.target && event.target.id === "chatInput"){
   updateComposer();
  }
 }, true);

 document.addEventListener("click", event => {
  const target = event.target;
  if(!target || !target.closest) return;

  const mic = target.closest("#composerMicBtn");
  if(mic){
   event.preventDefault();
   event.stopImmediatePropagation();
   if(dictating) stopDictation();
   else startDictation();
   return;
  }

  const send = target.closest("#sendBtn");
  if(send){
   event.preventDefault();
   event.stopImmediatePropagation();
   const field = el("chatInput");
   if(field && field.value.trim()){
    sendCurrent();
   }else if(window.HeartbeatChat &&
     typeof window.HeartbeatChat.startLiveVoice === "function"){
    window.HeartbeatChat.startLiveVoice();
   }else{
    alert("Live Voice इंजन अभी कनेक्ट नहीं है।");
   }
  }
 }, true);

 document.addEventListener("keydown", event => {
  if(event.target && event.target.id === "chatInput" &&
     event.key === "Enter" && (event.ctrlKey || event.metaKey)){
   event.preventDefault();
   event.stopImmediatePropagation();
   sendCurrent();
  }
 }, true);

 updateComposer();
 console.log("Devi compact icon composer + continuous dictation initialized");
})();

// DEVI AUTOGROW MESSAGE BOX - FINAL
(() => {
  function resizeMessageBox(box) {
    if (!box || box.tagName !== "TEXTAREA") return;

    box.style.height = "48px";
    box.style.overflowY = "hidden";

    const maxHeight = 280;
    const wanted = Math.max(48, box.scrollHeight);
    const finalHeight = Math.min(wanted, maxHeight);

    box.style.height = finalHeight + "px";
    box.style.overflowY = wanted > maxHeight ? "auto" : "hidden";
  }

  document.addEventListener("input", event => {
    if (event.target && event.target.id === "chatInput") {
      resizeMessageBox(event.target);
    }
  }, true);

  document.addEventListener("devi-home-restored", () => {
    resizeMessageBox(document.getElementById("chatInput"));
  });

  window.addEventListener("resize", () => {
    resizeMessageBox(document.getElementById("chatInput"));
  });

  resizeMessageBox(document.getElementById("chatInput"));
})();
