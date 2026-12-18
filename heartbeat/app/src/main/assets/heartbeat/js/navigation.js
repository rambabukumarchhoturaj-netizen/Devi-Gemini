
(function(){
 const content = document.getElementById("content");
 const title = document.getElementById("pageTitle");
 const sidebar = document.getElementById("sidebar");

 if(!content || !sidebar) return;

 document.body.classList.add("devi-home-active");

 // Home Capsule controls visibility of the bottom navigation.
 function syncHomeNavigation(){
   const isHome = !!content.querySelector("#deviHomeCapsule");
   const nav = document.querySelector(".bottom-nav");
   document.body.classList.toggle("devi-home-active", isHome);
   if(nav){
     nav.hidden = !isHome;
     nav.style.setProperty("display", isHome ? "flex" : "none", "important");
     nav.style.setProperty("visibility", isHome ? "visible" : "hidden", "important");
     nav.style.setProperty("opacity", isHome ? "1" : "0", "important");
     nav.style.setProperty("pointer-events", isHome ? "auto" : "none", "important");
   }
 }

 const homeNavigationObserver = new MutationObserver(syncHomeNavigation);
 homeNavigationObserver.observe(content, {childList:true, subtree:true});
 syncHomeNavigation();

 const originalHome = content.innerHTML.replace(/<section class="chat-preview">[\s\S]*?<\/section>/, "");
 let history = [];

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
   document.body.classList.add("devi-home-active");
   const bottomNavHome = document.querySelector(".bottom-nav");
   if(bottomNavHome){
     bottomNavHome.hidden = false;
     bottomNavHome.style.setProperty("display", "flex", "important");
     bottomNavHome.style.setProperty("visibility", "visible", "important");
     bottomNavHome.style.setProperty("opacity", "1", "important");
   }
   content.innerHTML = originalHome;
   title.textContent = "Devi";
   window.dispatchEvent(new Event("devi-home-restored"));
 };

 window.openPage = function(name, fromBack){
   window.closeSidebar();

   if(name === "Home"){
     window.goHome();
     return;
   }

   document.body.classList.remove("devi-home-active");
   const bottomNavPage = document.querySelector(".bottom-nav");
   if(bottomNavPage){
     bottomNavPage.hidden = true;
     bottomNavPage.style.setProperty("display", "none", "important");
     bottomNavPage.style.setProperty("visibility", "hidden", "important");
     bottomNavPage.style.setProperty("opacity", "0", "important");
   }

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
