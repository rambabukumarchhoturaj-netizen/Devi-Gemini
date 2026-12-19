/* DEVI Tool Registry viewer.
   Renders the live registry that the native side exposes. Nothing is shown as
   available unless the native registry says so. */
(function(){
 "use strict";

 const CATEGORY_ICONS = {
   AI: "✦", Voice: "🎙", Camera: "📷", Location: "📍", Weather: "☀",
   Memory: "✿", UI: "▤", Notifications: "🔔", Battery: "🔋",
   Connector: "🔌", Tool: "🧰", Files: "📎", Engine: "⚙", Terminal: "▸"
 };

 const TEST_ACTIONS = {
   "ui.navigation": {action:"open_page", params:{page:"Chat"}},
   "battery.optimization": {action:"status", params:{}},
   "notifications.access": {action:"status", params:{}},
   "memory.local": {action:"list_memory", params:{}},
   "ai.model_catalog": {action:"list_models", params:{}},
   "engine.antigem": {action:"status", params:{}},
   "files.workspace": {action:"list", params:{path:""}},
   "projects.workspace": {action:"list_projects", params:{}},
   "terminal.shell": {action:"run_command", params:{command:"echo devi-shell-ok", timeoutMs:5000}}
 };

 let tools = [];
 let context = "";

 function bridge(){
   return window.HeartbeatChat || null;
 }

 function statusClass(status){
   const value = String(status || "").toLowerCase();
   if(value.indexOf("available") === 0) return "status-connected";
   if(value.indexOf("pending") === 0) return "status-pending";
   return "status-error";
 }

 function setState(data){
   if(!data) return;
   if(Array.isArray(data.tools)) tools = data.tools;
   if(typeof data.toolContext === "string") context = data.toolContext;
   else if(typeof data.context === "string") context = data.context;
 }

 function runTest(tool){
   const test = TEST_ACTIONS[tool.id];
   const api = bridge();
   if(!test || !api || typeof api.runToolAction !== "function") return;
   api.runToolAction(tool.id, test.action, JSON.stringify(test.params));
 }

 function renderInto(node){
   if(!node) return;
   node.replaceChildren();

   if(!tools.length){
     const empty = document.createElement("div");
     empty.className = "devi-status-line status-pending";
     empty.textContent = "Registry लोड नहीं हुई। Status refresh दबाएँ।";
     node.appendChild(empty);
     return;
   }

   const groups = {};
   tools.forEach(tool=>{
     const key = tool.category || "Other";
     (groups[key] = groups[key] || []).push(tool);
   });

   Object.keys(groups).sort().forEach(category=>{
     const heading = document.createElement("h3");
     heading.className = "devi-tool-group-title";
     heading.textContent = (CATEGORY_ICONS[category] || "◆") + " " + category;
     node.appendChild(heading);

     groups[category].forEach(tool=>{
       const row = document.createElement("div");
       row.className = "devi-tool-row" + (tool.available ? "" : " is-off");

       const head = document.createElement("div");
       head.className = "devi-tool-head";

       const name = document.createElement("strong");
       name.textContent = tool.name || tool.id;
       head.appendChild(name);

       const badge = document.createElement("span");
       badge.className = "devi-status-line " + statusClass(tool.status);
       badge.textContent = tool.status || "Unknown";
       head.appendChild(badge);
       row.appendChild(head);

       const id = document.createElement("small");
       id.className = "devi-tool-id";
       id.textContent = tool.id + " · v" + (tool.version || "1.0");
       row.appendChild(id);

       const detail = document.createElement("small");
       detail.className = "devi-tool-meta";
       detail.textContent = [
         tool.connection ? "Connection: " + tool.connection : "",
         Array.isArray(tool.permissions) && tool.permissions.length
           ? "Permissions: " + tool.permissions.join(", ")
           : "Permissions: none",
         Array.isArray(tool.actions) && tool.actions.length
           ? "Actions: " + tool.actions.join(", ")
           : "Actions: none"
       ].filter(Boolean).join(" · ");
       row.appendChild(detail);

       if(tool.available && TEST_ACTIONS[tool.id]){
         const test = document.createElement("button");
         test.type = "button";
         test.className = "devi-feature-action";
         test.textContent = "Test";
         test.onclick = ()=> runTest(tool);
         row.appendChild(test);
       }

       node.appendChild(row);
     });
   });

   if(context){
     const details = document.createElement("details");
     details.className = "devi-tool-context";
     const summary = document.createElement("summary");
     summary.textContent = "AI को दिया जाने वाला tool context";
     const pre = document.createElement("pre");
     pre.textContent = context;
     details.append(summary, pre);
     node.appendChild(details);
   }
 }

 window.DEVI_TOOLS = {setState, renderInto};
})();
