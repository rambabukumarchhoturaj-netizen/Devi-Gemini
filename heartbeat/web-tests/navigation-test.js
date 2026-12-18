// Phase 1 regression harness: runs the real navigation.js against a tiny DOM.
const fs = require("fs");
const vm = require("vm");
const path = process.argv[2] || require("path").join(__dirname, "..", "app", "src", "main", "assets", "heartbeat");
const navPath = path + "/js/navigation.js";

class ClassList {
  constructor(el){ this.el = el; this.set = new Set(); }
  sync(){ this.el.className = [...this.set].join(" "); }
  add(...c){ c.forEach(x => this.set.add(x)); this.sync(); }
  remove(...c){ c.forEach(x => this.set.delete(x)); this.sync(); }
  toggle(c, force){
    if(force === undefined){ this.set.has(c) ? this.set.delete(c) : this.set.add(c); }
    else if(force) this.set.add(c);
    else this.set.delete(c);
    this.sync();
    return this.set.has(c);
  }
  contains(c){ return this.set.has(c); }
}

class Element {
  constructor(tag){
    this.tagName = String(tag).toUpperCase();
    this.childNodes = [];
    this.parentNode = null;
    this.id = "";
    this._className = "";
    this.classList = new ClassList(this);
    this.listeners = {};
    this.dataset = {};
    this._text = "";
    this._html = "";
    const props = {};
    this.style = {
      props,
      setProperty(k, v){ props[k] = String(v); },
      getPropertyValue(k){ return props[k] || ""; }
    };
  }
  get className(){
    return this.classList
      ? [...this.classList.set].join(" ")
      : this._className;
  }
  set className(value){
    if(this.classList){
      this.classList.set = new Set(String(value).split(/\s+/).filter(Boolean));
    }else{
      this._className = String(value);
    }
  }
  get children(){ return this.childNodes.filter(n => n instanceof Element); }
  appendChild(node){
    if(node.parentNode) node.parentNode.removeChild(node);
    node.parentNode = this;
    this.childNodes.push(node);
    return node;
  }
  removeChild(node){
    const i = this.childNodes.indexOf(node);
    if(i >= 0) this.childNodes.splice(i, 1);
    node.parentNode = null;
    return node;
  }
  replaceChildren(...nodes){
    [...this.childNodes].forEach(n => this.removeChild(n));
    nodes.forEach(n => this.appendChild(n));
  }
  set innerHTML(v){ this.replaceChildren(); this._html = String(v); }
  get innerHTML(){ return this._html; }
  set textContent(v){ this.replaceChildren(); this._text = String(v); }
  get textContent(){ return this._text + this.children.map(c => c.textContent).join(""); }
  querySelector(sel){
    for(const child of this.children){
      if(sel.startsWith("#") && child.id === sel.slice(1)) return child;
      if(sel.startsWith(".") && child.classList.contains(sel.slice(1))) return child;
      if(!sel.startsWith("#") && !sel.startsWith(".") && child.tagName === sel.toUpperCase()) return child;
      const nested = child.querySelector(sel);
      if(nested) return nested;
    }
    return null;
  }
  setAttribute(name, value){ (this.attributes = this.attributes || {})[name] = String(value); if(name === "hidden") this.hidden = true; }
  getAttribute(name){ return (this.attributes && this.attributes[name]) || null; }
  removeAttribute(name){ if(this.attributes) delete this.attributes[name]; if(name === "hidden") this.hidden = false; }
  hasAttribute(name){ return !!(this.attributes && name in this.attributes); }
  addEventListener(type, fn){ (this.listeners[type] = this.listeners[type] || []).push(fn); }
  dispatchEvent(event){ (this.listeners[event.type] || []).forEach(fn => fn(event)); return true; }
  getBoundingClientRect(){ return { top:0, bottom:100, left:0, right:0 }; }
  setPointerCapture(){}
}

const body = new Element("body");
const app = body.appendChild(new Element("div"));
app.className = "app";

const header = app.appendChild(new Element("header"));
const sidebar = app.appendChild(new Element("aside"));
sidebar.id = "sidebar";

const content = app.appendChild(new Element("main"));
content.id = "content";

const freeCard = content.appendChild(new Element("section"));
freeCard.className = "free-card";
const greeting = content.appendChild(new Element("div"));
greeting.className = "greeting";
const heart = content.appendChild(new Element("section"));
heart.className = "heart-area";
const capsule = content.appendChild(new Element("section"));
capsule.id = "deviHomeCapsule";
capsule.className = "devi-home-capsule";

const chatPanel = content.appendChild(new Element("section"));
chatPanel.className = "chat-preview";
chatPanel.id = "chatPanel";
const messages = chatPanel.appendChild(new Element("div"));
messages.id = "messages";
const composer = chatPanel.appendChild(new Element("div"));
composer.id = "deviComposer";
const chatInput = composer.appendChild(new Element("textarea"));
chatInput.id = "chatInput";
const attachBtn = composer.appendChild(new Element("button"));
attachBtn.id = "attachBtn";
const micBtn = composer.appendChild(new Element("button"));
micBtn.id = "composerMicBtn";
const sendBtn = composer.appendChild(new Element("button"));
sendBtn.id = "sendBtn";

const nav = app.appendChild(new Element("nav"));
nav.className = "bottom-nav";
for(let i = 0; i < 5; i++) nav.appendChild(new Element("button"));

const pageTitle = header.appendChild(new Element("strong"));
pageTitle.id = "pageTitle";

// Sentinel listeners: these must survive every Home <-> page move.
const hits = { input:0, send:0, mic:0, attach:0 };
chatInput.addEventListener("input", () => hits.input++);
sendBtn.addEventListener("click", () => hits.send++);
micBtn.addEventListener("click", () => hits.mic++);
attachBtn.addEventListener("click", () => hits.attach++);

const document = {
  body,
  getElementById(id){
    return body.querySelector("#" + id);
  },
  createElement(tag){ return new Element(tag); },
  querySelector(sel){ return body.querySelector(sel); },
  addEventListener(type, fn){ body.addEventListener(type, fn); }
};

const window = {
  closeSidebar(){},
  toggleSidebar(){},
  addEventListener(type, fn){ body.addEventListener("window:" + type, fn); },
  dispatchEvent(event){ body.dispatchEvent({ type:"window:" + event.type }); },
  scrollTo(){}
};

const originalHome = [...content.childNodes];
const originalChatPanel = chatPanel;

const context = { document, window, Event, console };
vm.runInNewContext(fs.readFileSync(navPath, "utf8"), context);

const results = [];
function check(name, condition, detail){
  results.push({ name, pass: !!condition, detail: detail || "" });
}

check("initial body is Home mode", body.classList.contains("devi-home-active"));
check("initial body is not chat-only", !body.classList.contains("heartbeat-chat-only"));
check("initial Home children intact",
  content.childNodes.length === originalHome.length &&
  originalHome.every((n, i) => content.childNodes[i] === n));

window.DEVI_OPEN_SPECIAL_PAGE = function(name){
  if(name === "Chat"){
    content.innerHTML = "";
    const screen = document.createElement("div");
    screen.className = "devi-chat-screen";
    content.appendChild(screen);
    const pageBody = document.createElement("div");
    pageBody.className = "devi-chat-page-body";
    screen.appendChild(pageBody);
    pageBody.appendChild(chatPanel);
    return true;
  }
  if(["Scan", "Voice", "Mind"].includes(name)){
    content.innerHTML = "";
    const page = document.createElement("div");
    page.className = "devi-mobile-page";
    content.appendChild(page);
    return true;
  }
  return false;
};

function open(name){ window.openPage(name); }
function home(){ window.goHome(); }

// Home -> Chat -> Home
open("Chat");
check("Chat: Home mode off", !body.classList.contains("devi-home-active"));
check("Chat: chat-only on", body.classList.contains("heartbeat-chat-only"));
check("Chat: chat panel moved, same node", document.getElementById("chatPanel") === originalChatPanel);
check("Chat: input/send/mic/attach alive on same nodes",
  document.getElementById("chatInput") === chatInput &&
  document.getElementById("sendBtn") === sendBtn &&
  document.getElementById("composerMicBtn") === micBtn &&
  document.getElementById("attachBtn") === attachBtn);
home();
check("Chat -> Home: Home mode on", body.classList.contains("devi-home-active"));
check("Chat -> Home: chat-only off", !body.classList.contains("heartbeat-chat-only"));
check("Chat -> Home: exact original node order restored",
  content.childNodes.length === originalHome.length &&
  originalHome.every((n, i) => content.childNodes[i] === n));
check("Chat -> Home: chat panel same node", document.getElementById("chatPanel") === originalChatPanel);

// Home -> Scan -> Home
open("Scan");
check("Scan: Home mode off", !body.classList.contains("devi-home-active"));
check("Scan: chat-only off", !body.classList.contains("heartbeat-chat-only"));
home();
check("Scan -> Home restored",
  originalHome.every((n, i) => content.childNodes[i] === n));

// Home -> Voice -> Home
open("Voice");
home();
check("Voice -> Home restored",
  originalHome.every((n, i) => content.childNodes[i] === n));

// Home -> Mind -> Home
open("Mind");
home();
check("Mind -> Home restored",
  originalHome.every((n, i) => content.childNodes[i] === n));

// Chat -> Voice -> Home (chat panel parked between pages)
open("Chat");
open("Voice");
check("Chat -> Voice: chat-only off", !body.classList.contains("heartbeat-chat-only"));
home();
check("Chat -> Voice -> Home: chat panel same node",
  document.getElementById("chatPanel") === originalChatPanel);
check("Chat -> Voice -> Home: order restored",
  originalHome.every((n, i) => content.childNodes[i] === n));

// Repeated cycles
for(let i = 0; i < 5; i++){ open("Chat"); home(); }
check("5x Home/Chat cycles preserve node identity",
  originalHome.every((n, i) => content.childNodes[i] === n));

// No inline visibility styles on the bottom nav (single CSS source of truth)
const navProps = Object.keys(nav.style.props);
check("bottom nav has no inline visibility styles",
  navProps.length === 0, "props=" + navProps.join(","));
check("bottom nav is visible on Home", nav.hidden === false);
open("Scan");
check("bottom nav hidden on inner page", nav.hidden === true);
check("bottom nav aria-hidden on inner page",
  nav.getAttribute("aria-hidden") === "true");
window.goBack();
check("back returns to Home and shows bottom nav",
  body.classList.contains("devi-home-active") && nav.hidden === false);

// Listeners attached once must still fire after repeated moves.
chatInput.dispatchEvent({ type:"input" });
sendBtn.dispatchEvent({ type:"click" });
micBtn.dispatchEvent({ type:"click" });
attachBtn.dispatchEvent({ type:"click" });
check("chat control listeners survive repeated Home/Chat cycles",
  hits.input === 1 && hits.send === 1 && hits.mic === 1 && hits.attach === 1,
  JSON.stringify(hits));

let failed = 0;
for(const r of results){
  if(!r.pass) failed++;
  console.log((r.pass ? "PASS" : "FAIL") + "  " + r.name + (r.detail ? "  [" + r.detail + "]" : ""));
}
console.log("\n" + (results.length - failed) + "/" + results.length + " passed");
process.exit(failed ? 1 : 0);
