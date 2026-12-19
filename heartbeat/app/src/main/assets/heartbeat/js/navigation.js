/* DEVI navigation: Home is the only screen with the six primary buttons.
   Every inner page lives on a real back stack and owns its header. */
(function(){
 "use strict";

 const content = document.getElementById("content");
 const title = document.getElementById("pageTitle");
 const nav = document.querySelector(".bottom-nav");
 if(!content) return;

 // Home nodes are moved in and out of #content, never cloned, so every
 // listener created by chat, attachments and voice modules stays attached.
 const homeNodes = Array.from(content.childNodes);
 let homeAttached = true;

 // Inner page stack. Top of the stack is the page currently rendered.
 const stack = [];

 function setHomeState(isHome){
   document.body.classList.toggle("devi-home-active", isHome);
   document.body.classList.toggle("devi-inner-page", !isHome);
   if(isHome) document.body.classList.remove("heartbeat-chat-only");

   // Home buttons are removed from the layout AND from accessibility on
   // inner pages, so they can never be reached by mistake.
   if(nav){
     if(isHome){
       nav.removeAttribute("hidden");
       nav.removeAttribute("aria-hidden");
     }else{
       nav.setAttribute("hidden", "");
       nav.setAttribute("aria-hidden", "true");
     }
   }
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

 function scrollTop(){
   try{ window.scrollTo(0, 0); }catch(error){}
   try{
     if(document.scrollingElement) document.scrollingElement.scrollTop = 0;
     if(document.documentElement) document.documentElement.scrollTop = 0;
     if(document.body) document.body.scrollTop = 0;
   }catch(error){}
 }

 // Renders one inner page. Returns false for an unknown page so the caller
 // can fall back to Home instead of leaving a blank screen.
 function renderPage(name){
   detachHome();
   setHomeState(false);
   document.body.classList.toggle("heartbeat-chat-only", name === "Chat");
   if(title) title.textContent = name;

   if(window.DEVI_OPEN_SPECIAL_PAGE && window.DEVI_OPEN_SPECIAL_PAGE(name)){
     scrollTop();
     return true;
   }
   return false;
 }

 window.goHome = function(){
   stack.length = 0;
   restoreHome();
   setHomeState(true);
   if(title) title.textContent = "Devi";
   scrollTop();
   window.dispatchEvent(new Event("devi-home-restored"));
 };

 window.openPage = function(name){
   if(!name || name === "Home"){
     window.goHome();
     return;
   }
   if(stack[stack.length - 1] === name) return;
   if(renderPage(name)){
     stack.push(name);
   }else{
     window.goHome();
   }
 };

 window.goBack = function(){
   stack.pop();
   const previous = stack[stack.length - 1];
   if(!previous){
     window.goHome();
     return;
   }
   renderPage(previous);
 };

 // Native hardware back press calls this. Nested surfaces (settings stack,
 // calendar overlay) get the first chance, then the page stack.
 window.deviHandleBack = function(){
   if(window.DEVI_CLOSE_OVERLAY && window.DEVI_CLOSE_OVERLAY()) return true;
   if(window.DEVI_SETTINGS_BACK && window.DEVI_SETTINGS_BACK()) return true;
   if(stack.length > 0){
     window.goBack();
     return true;
   }
   return false;
 };

 window.DEVI_PAGE_STACK = function(){
   return stack.slice();
 };

 setHomeState(true);
})();
