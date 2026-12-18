
(function(){
 const content = document.getElementById("content");
 const title = document.getElementById("pageTitle");

 if(!content) return;

 // Home nodes are moved in and out of #content, never cloned or re-rendered.
 // Moving a node keeps every listener attached by the chat, attachment and
 // voice modules intact.
 const homeNodes = Array.from(content.childNodes);
 let homeAttached = true;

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

 window.goHome = function(){
   restoreHome();
   setHomeState(true);
   title.textContent = "Devi";
   window.dispatchEvent(new Event("devi-home-restored"));
 };

 window.goBack = function(){
   window.goHome();
 };

 window.openPage = function(name){
   if(!name || name === "Home"){
     window.goHome();
     return;
   }

   detachHome();
   setHomeState(false);
   // Chat-only layout is a dedicated Chat page state, never the app default.
   document.body.classList.toggle("heartbeat-chat-only", name === "Chat");

   title.textContent = name;
   if(window.DEVI_OPEN_SPECIAL_PAGE && window.DEVI_OPEN_SPECIAL_PAGE(name)) return;

   // Unknown pages return to the approved Home instead of a broken screen.
   window.goHome();
 };

})();
