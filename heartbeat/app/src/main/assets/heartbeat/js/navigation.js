
(function(){
 const content = document.getElementById("content");
 const title = document.getElementById("pageTitle");
 const sidebar = document.getElementById("sidebar");

 if(!content || !sidebar) return;

 // Home nodes are moved in and out of #content, never cloned or re-rendered.
 // Moving a node keeps every listener attached by the chat, attachment and
 // voice modules intact.
 const homeNodes = Array.from(content.childNodes);
 let homeAttached = true;
 let history = [];

 // Single source of truth for Home mode: the body class drives the capsule,
 // the bottom navigation and the chat-only layout through CSS only.
 function setHomeState(isHome){
   document.body.classList.toggle("devi-home-active", isHome);
   if(isHome) document.body.classList.remove("heartbeat-chat-only");
 }

 function detachHome(){
   if(!homeAttached) return;
   homeNodes.forEach(node => {
     if(node.parentNode) node.parentNode.removeChild(node);
   });
   homeAttached = false;
 }

 function restoreHome(){
   if(homeAttached) return;
   content.replaceChildren();
   homeNodes.forEach(node => content.appendChild(node));
   homeAttached = true;
 }

 setHomeState(true);

 const overlay = document.createElement("div");
 overlay.id = "sidebarOverlay";
 overlay.className = "sidebar-overlay";
 document.body.appendChild(overlay);

 window.closeSidebar = function(){
   sidebar.classList.remove("open");
   overlay.classList.remove("visible");
 };

 window.toggleSidebar = function(){
   const opening = !sidebar.classList.contains("open");
   sidebar.classList.toggle("open", opening);
   overlay.classList.toggle("visible", opening);
 };

 overlay.addEventListener("click", window.closeSidebar);

 document.addEventListener("keydown", e=>{
   if(e.key === "Escape") window.closeSidebar();
 });

 window.goHome = function(){
   history = [];
   window.closeSidebar();
   restoreHome();
   setHomeState(true);
   title.textContent = "Devi";
   window.dispatchEvent(new Event("devi-home-restored"));
 };

 window.openPage = function(name, fromBack){
   window.closeSidebar();

   if(name === "Home"){
     window.goHome();
     return;
   }

   detachHome();
   setHomeState(false);
   // Chat-only layout is a dedicated Chat page state, never the app default.
   document.body.classList.toggle("heartbeat-chat-only", name === "Chat");

   if(!fromBack){
     history.push(name);
   }

   title.textContent = name;
   if(window.DEVI_OPEN_SPECIAL_PAGE && window.DEVI_OPEN_SPECIAL_PAGE(name)) return;

   content.innerHTML = `
    <div class="page-navigation">
      <button class="page-nav-btn" id="pageBack">← वापस</button>
      <button class="page-nav-btn" id="pageHome">⌂ Home</button>
    </div>
    <section class="card">
      <h2></h2>
      <p class="description"></p>
    </section>
    <section class="grid" id="pageItems"></section>
   `;

   content.querySelector("h2").textContent = name;
   content.querySelector(".description").textContent =
      "Devi AI के " + name + " सेक्शन में आपका स्वागत है।";

   document.getElementById("pageBack").onclick = window.goBack;
   document.getElementById("pageHome").onclick = window.goHome;

   const list = document.getElementById("pageItems");
   const sections = window.DEVI_SECTIONS[name] || [];

   sections.forEach(item=>{
     const b = document.createElement("button");
     b.className = "setting-card";
     b.textContent = "✦  " + item + "   ›";
     b.onclick = ()=>window.openPage(item);
     list.appendChild(b);
   });

   window.scrollTo(0,0);
 };

 window.goBack = function(){
   if(history.length > 1){
     history.pop();
     window.openPage(history[history.length-1], true);
   }else{
     window.goHome();
   }
 };

})();
