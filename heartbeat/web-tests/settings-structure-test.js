// Settings structure test: renders every nested settings page without a
// browser and checks the shared 3D page contract. Run:
//   node heartbeat/web-tests/settings-structure-test.js
const fs = require("fs");
const vm = require("vm");
const path = require("path");

const base = path.join(__dirname, "..", "app", "src", "main", "assets",
  "heartbeat", "js");

function stubElement(){
  return {
    id: "",
    className: "",
    type: "",
    textContent: "",
    innerHTML: "",
    value: "",
    placeholder: "",
    dataset: {},
    style: {setProperty(){}},
    classList: {add(){}, remove(){}, toggle(){}, contains(){return false;}},
    appendChild(){},
    replaceChildren(){},
    addEventListener(){},
    setAttribute(){},
    removeAttribute(){},
    querySelector(){ return null; },
    querySelectorAll(){ return []; }
  };
}

const window = {
  addEventListener(){},
  scrollTo(){},
  HeartbeatChat: null
};

const context = {
  window,
  document: {
    documentElement: {getAttribute(){ return "hi"; }},
    body: stubElement(),
    getElementById(){ return null; },
    querySelector(){ return null; },
    querySelectorAll(){ return []; },
    createElement(){ return stubElement(); }
  },
  localStorage: {
    store: {},
    getItem(key){ return this.store[key] || null; },
    setItem(key, value){ this.store[key] = String(value); },
    removeItem(key){ delete this.store[key]; }
  },
  console,
  setTimeout,
  JSON,
  Math,
  String,
  Number,
  Array,
  Object,
  Date
};
context.globalThis = context;
window.localStorage = context.localStorage;

vm.createContext(context);
vm.runInContext(
  fs.readFileSync(path.join(base, "settings.js"), "utf8"), context);

const paths = window.DEVI_SETTINGS_PATHS();
const results = [];
function check(name, pass, detail){
  results.push({name, pass:!!pass, detail:detail || ""});
}

check("settings exposes nested pages", paths.length >= 25,
  paths.length + " paths");

const root = window.DEVI_SETTINGS_HTML("");
const sectionTiles = (root.match(/data-settings-go=/g) || []).length;
check("root page lists 13 settings sections", sectionTiles === 13,
  sectionTiles + " tiles");

const REQUIRED = [
  ["devi-page-header", "page header"],
  ["data-settings-back", "back button"],
  ["data-settings-home", "home button"],
  ['id="settingsNote"', "status note slot"],
  ["devi-page-scroll", "scroll container"]
];

for(const pagePath of paths){
  const html = window.DEVI_SETTINGS_HTML(pagePath);
  const label = pagePath || "(root)";

  REQUIRED.forEach(([token, name])=>{
    check(label + " has " + name, html.indexOf(token) >= 0);
  });

  check(label + " has no undefined/NaN",
    !/\bundefined\b/.test(html) && !/\bNaN\b/.test(html));

  for(const tag of ["div", "section", "button", "span", "strong", "small"]){
    const open = (html.match(new RegExp("<" + tag + "[\\s>]", "g")) || []).length;
    const close = (html.match(new RegExp("</" + tag + ">", "g")) || []).length;
    check(label + " balanced <" + tag + ">", open === close,
      open + " open / " + close + " close");
  }
}

const sections = ["battery", "advanced", "pc", "home", "ai", "model", "voice",
  "weather", "notifications", "privacy", "memory", "connectors", "device"];
sections.forEach(section=>{
  check("section page exists: " + section, paths.indexOf(section) >= 0);
});

let failed = 0;
for(const r of results){
  if(!r.pass) failed++;
  if(!r.pass) console.log("FAIL  " + r.name + (r.detail ? " [" + r.detail + "]" : ""));
}
console.log((results.length - failed) + "/" + results.length + " passed");
process.exit(failed ? 1 : 0);
