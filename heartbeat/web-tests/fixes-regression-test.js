// Regression checks for DEVI 3.6.2 fixes: inner-page scrolling, master
// Cloud/API OFF switch, Device Info page, free loopback Local AI UI and
// streaming voice latency. Run: node heartbeat/web-tests/fixes-regression-test.js
const fs = require("fs");
const path = require("path");

const root = path.join(__dirname, "..", "app", "src", "main");
const read = rel => fs.readFileSync(path.join(root, rel), "utf8");

const css = read("assets/heartbeat/css/style.css");
const settings = read("assets/heartbeat/js/settings.js");
const nav = read("assets/heartbeat/js/navigation.js");
const manifest = read("AndroidManifest.xml");
const main = read("java/com/devi/assistant/MainActivity.java");
const gemini = read("java/com/devi/assistant/DeviGeminiClient.java");
const chunker = read("java/com/devi/assistant/GeminiSpeechChunker.java");
const voice = read("java/com/devi/assistant/DeviVoiceSessionService.java");
const wake = read("java/com/devi/assistant/DeviWakeWordService.java");

let passed = 0;
const failures = [];
function check(name, condition, detail){
  if(condition){ passed++; return; }
  failures.push(name + (detail ? " [" + detail + "]" : ""));
}

// Inner page scroll: document/html scrolls, body is never a second scroll trap.
check("html is vertical scroll root",
  /html\s*\{[^}]*overflow-y:\s*auto/s.test(css));
check("body overflow-y is visible",
  /body\s*\{[^}]*overflow-y:\s*visible/s.test(css));
check("inner page body is not own scroll container",
  !/body\.devi-inner-page\s*\{[^}]*overflow-y:\s*auto/s.test(css)
    && /body\.devi-inner-page\s*\{[^}]*overflow-y:\s*visible/s.test(css));
check("inner page containers have no max-height trap",
  /body\.devi-inner-page \.devi-mobile-page,\s*body\.devi-inner-page \.devi-page-scroll\s*\{[^}]*max-height:\s*none/s.test(css));
check("page scroll keeps touch pan-y",
  /\.devi-page-scroll\s*\{[^}]*touch-action:\s*pan-y/s.test(css));
check("settings navigation resets scroll on new page",
  /scrollingElement\.scrollTop = 0/.test(settings)
    && /scrollingElement\.scrollTop = 0/.test(nav));

// Cloud/API master switch.
check("master switch bridge exists", main.includes("public void setCloudApiEnabled(boolean enabled)"));
check("master switch clears both consents on OFF",
  /putBoolean\("cloud_api_enabled", false\)[\s\S]{0,250}putBoolean\("cloud_use_consent", false\)[\s\S]{0,150}putBoolean\("paid_api_consent", false\)/.test(main));
check("master switch persisted and gated", main.includes("prefs.getBoolean(\"cloud_api_enabled\", true)")
  && main.includes("private boolean cloudApiActive()"));
check("cloud orchestrator blocks when master OFF",
  (main.match(/!cloudApiActive\(\)/g) || []).length >= 4);
check("voice and wake services respect master switch",
  (voice.match(/cloud_api_enabled/g) || []).length >= 3
    && (wake.match(/cloud_api_enabled/g) || []).length >= 3);
check("settings exposes master toggle buttons",
  settings.includes("rootCloudToggle") && settings.includes("aiCloudMasterToggle")
    && settings.includes("privacyCloudMasterToggle")
    && settings.includes("setCloudApiEnabled"));

// Device info + permissions.
check("device info bridge returns JSON", main.includes("public String deviceInfoJson()")
  && main.includes("private String buildDeviceInfoJson()"));
check("device info reads real Android sources",
  ["Build.MANUFACTURER", "Build.MODEL", "StatFs", "BatteryManager",
   "ConnectivityManager", "ActivityManager", "KeyguardManager"].every(token => main.includes(token)));
check("manifest disables backup and call receiver export",
  manifest.includes("android:allowBackup=\"false\"")
    && /DeviCallAwarenessReceiver[\s\S]{0,120}android:exported="false"/.test(manifest));
check("settings has device page and permission buttons",
  settings.includes('"device": pageDevice')
    && settings.includes('data-permission="microphone"')
    && settings.includes('data-permission="camera"')
    && settings.includes('data-permission="location"')
    && settings.includes('data-permission="notifications"')
    && settings.includes('data-permission="phone_state"')
    && settings.includes('data-permission="battery"')
    && settings.includes('data-permission="accessibility"')
    && settings.includes('data-permission="notification_listener"'));
check("device page shows complete info groups",
  ["Phone / Device", "Android / OS", "Display", "Hardware", "Memory & Storage",
   "Battery", "Network", "App Info", "Permissions & Access", "Security & Privacy"]
    .every(group => settings.includes(group)));

// Free / no-API-key local model UI + loopback enforcement.
check("settings has local AI page",
  settings.includes('"ai/local": pageAiLocal')
    && settings.includes("setLocalModelEnabled")
    && settings.includes("saveLocalModelEndpoint")
    && settings.includes("saveLocalModelName")
    && settings.includes("saveLocalMindToken")
    && settings.includes("testLocalModel")
    && settings.includes("refreshLocalModels"));
check("local endpoint stays loopback-only",
  read("java/com/devi/assistant/DeviLocalModelClient.java").includes("isLoopbackHost")
    && read("java/com/devi/assistant/DeviLocalModelClient.java").includes("/v1/chat/completions"));
check("local AI page is honest about hosted OpenCode models",
  settings.includes("OpenCode free model") && settings.includes("127.0.0.1"));

// Voice latency.
check("tts model discovery cached across chunks",
  gemini.includes("cachedTtsModel") && gemini.includes("primeTtsModel"));
check("streaming speech splitter exists",
  chunker.includes("splitForStreaming"));
check("first streaming chunk is short in speakAnswer",
  main.includes("splitForStreaming(clean, 140, 700)")
    && main.includes("GeminiSpeechChunker.splitForStreaming(clean, 140, 700)"));
check("local/cloud-off answers use Android device TTS immediately",
  main.includes("if (!cloudApiActive() || !geminiVoiceReady())")
    && main.includes("tts.speak(clean, TextToSpeech.QUEUE_FLUSH"));
check("voice preview priming only with active cloud",
  main.includes("if (!key.isEmpty() && cloudApiActive())"));

// Version.
check("version bumped to 3.6.2-gemini vc43",
  read("assets/heartbeat/js/settings.js").includes("3.6.2-gemini (43)")
    && main.includes("3.6.2-gemini (43)"));

if(failures.length){
  failures.forEach(f => console.log("FAIL  " + f));
  console.log((passed) + "/" + (passed + failures.length) + " passed");
  process.exit(1);
}
console.log((passed) + "/" + passed + " passed");
