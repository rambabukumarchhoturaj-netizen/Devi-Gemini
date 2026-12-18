(function(){
 "use strict";
 const old = document.querySelector(".edge-light");
 if(old) old.remove();

 const wrap = document.createElement("div");
 wrap.className = "edge-light";
 wrap.setAttribute("aria-hidden","true");
 wrap.innerHTML = `
 <svg viewBox="0 0 100 100" preserveAspectRatio="none">
  <defs>
   <linearGradient id="deviEdgeGradient" x1="0%" y1="0%" x2="100%" y2="100%">
    <stop offset="0%" stop-color="#00d9ff"/>
    <stop offset="48%" stop-color="#7861ff"/>
    <stop offset="76%" stop-color="#ff38bd"/>
    <stop offset="100%" stop-color="#00d9ff"/>
   </linearGradient>
  </defs>
  <path class="devi-edge-track"
   d="M 14 2 H 86 Q 98 2 98 14 V 86 Q 98 98 86 98 H 14 Q 2 98 2 86 V 14 Q 2 2 14 2 Z"/>
 </svg>`;
 document.body.appendChild(wrap);

 window.DEVI_EDGE_PREFS = {
  enabled:true, autoLive:true, brightness:85, speed:3, inset:4
 };
 try {
  const saved = JSON.parse(localStorage.getItem("deviEdgePrefs") || "{}");
  Object.assign(window.DEVI_EDGE_PREFS, saved);
 } catch(e) {}

 window.applyDeviEdgePrefs = function(){
  const p = window.DEVI_EDGE_PREFS;
  document.documentElement.style.setProperty(
   "--devi-edge-inset", Math.max(2,Math.min(18,Number(p.inset)||4))+"px"
  );
  document.documentElement.style.setProperty(
   "--devi-edge-speed", Math.max(.8,Math.min(8,Number(p.speed)||3))+"s"
  );
  document.documentElement.style.setProperty(
   "--devi-edge-brightness",
   String(Math.max(20,Math.min(100,Number(p.brightness)||85))/100)
  );
  try { localStorage.setItem("deviEdgePrefs",JSON.stringify(p)); } catch(e){}
 };

 window.setDeviActive = function(active,force){
  const p = window.DEVI_EDGE_PREFS;
  const allowed = !!p.enabled && (!!force || !!p.autoLive);
  document.body.classList.toggle("ai-active",!!active && allowed);
 };

 window.applyDeviEdgePrefs();
 console.log("Devi perimeter SVG Edge Light ready");
})();
