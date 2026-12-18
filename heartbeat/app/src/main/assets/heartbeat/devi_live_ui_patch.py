from pathlib import Path
from datetime import datetime
import shutil
import sys

js_path = Path("js/mobile-pages.js")
css_path = Path("css/style.css")

js = js_path.read_text()
css = css_path.read_text()

if "function renderLiveCamera()" in js or "devi-live-camera-screen" in css:
    print("PATCH रोक दिया गया: Live UI पहले से मौजूद है।")
    sys.exit(1)

checks = [
    ("camera variable", "let activeStream = null;\nlet currentCamera = \"environment\";"),
    ("stopCamera", """function stopCamera(){
  if(activeStream){
    activeStream.getTracks().forEach(track=>track.stop());
    activeStream = null;
  }
  const video = document.getElementById("deviScanVideo");
  if(video) video.srcObject = null;
}"""),
    ("scan canvas", '        <canvas id="deviScanCanvas" class="devi-scan-canvas" hidden></canvas>\n      </div>\n    </div>`;'),
    ("scan home event", '  document.getElementById("mobilePageHome").onclick = window.goHome;\n\n  document.getElementById("deviCameraStart").onclick = startCamera;'),
    ("memory anchor", 'const MEMORY_KEY = "devi-local-mind-memory-v1";'),
    ("CSS anchor", "/* DEVI FULL SCREEN CAMERA SCAN */")
]

for name, anchor in checks:
    if anchor not in (js if name != "CSS anchor" else css):
        print("PATCH नहीं लगा। जरूरी कोड नहीं मिला:", name)
        sys.exit(1)

new_stop = """function stopCamera(){
  if(activeStream){
    activeStream.getTracks().forEach(track=>track.stop());
    activeStream = null;
  }
  if(activeMicStream){
    activeMicStream.getTracks().forEach(track=>track.stop());
    activeMicStream = null;
  }
  const video = document.getElementById("deviScanVideo");
  if(video) video.srcObject = null;
}"""

js_new = js.replace(
    'let activeStream = null;\nlet currentCamera = "environment";',
    'let activeStream = null;\nlet activeMicStream = null;\nlet currentCamera = "environment";',
    1
)

js_new = js_new.replace(
    checks[1][1],
    new_stop,
    1
)

js_new = js_new.replace(
    checks[2][1],
    '''        <canvas id="deviScanCanvas" class="devi-scan-canvas" hidden></canvas>
      </div>
      <button type="button" class="devi-scan-live-entry" id="deviOpenLive">
        <span>◉</span> Live AI से बात करें
      </button>
    </div>`;''',
    1
)

js_new = js_new.replace(
    checks[3][1],
    '''  document.getElementById("mobilePageHome").onclick = window.goHome;
  document.getElementById("deviOpenLive").onclick = renderLiveCamera;

  document.getElementById("deviCameraStart").onclick = startCamera;''',
    1
)

live_function = r'''
function renderLiveCamera(){
  stopCamera();

  content.innerHTML = `
    <div class="devi-mobile-page devi-live-camera-screen">
      <div class="devi-scan-topbar devi-live-topbar">
        <button type="button" id="deviLiveBack" aria-label="Back">←</button>
        <strong>Devi Live AI</strong>
        <button type="button" id="deviLiveSwitch" aria-label="Switch camera" title="Front / Back">↻</button>
      </div>

      <div class="devi-scan-stage devi-live-stage" id="deviScanStage">
        <video id="deviScanVideo" class="devi-scan-video" autoplay playsinline muted></video>
        <div class="devi-scan-overlay" aria-hidden="true"></div>

        <button type="button" class="devi-scan-start" id="deviCameraStart">
          ◉ कैमरा चालू करें
        </button>

        <p id="deviScanStatus" class="devi-scan-status" aria-live="polite">
          Live Preview के लिए कैमरा चालू करें।
        </p>
      </div>

      <section class="devi-live-conversation">
        <div class="devi-live-label">Live बातचीत</div>
        <div class="devi-live-placeholder" id="deviLiveMessages">
          <span class="devi-live-dot"></span>
          Live AI Backend अभी कनेक्ट नहीं है। यह स्क्रीन फिलहाल Camera और Mic परीक्षण के लिए है।
        </div>
        <div class="devi-live-controls">
          <button type="button" id="deviLiveMic" class="devi-live-mic">🎙 Mic चालू करें</button>
          <button type="button" id="deviLiveStop" class="devi-live-stop">■ Stop Live</button>
        </div>
      </section>
    </div>`;

  document.getElementById("deviLiveBack").onclick = ()=>{
    stopCamera();
    renderScan();
  };

  document.getElementById("deviCameraStart").onclick = startCamera;

  document.getElementById("deviLiveSwitch").onclick = async ()=>{
    currentCamera = currentCamera === "environment" ? "user" : "environment";
    await startCamera();
  };

  document.getElementById("deviLiveMic").onclick = async ()=>{
    const button = document.getElementById("deviLiveMic");
    const status = document.getElementById("deviScanStatus");

    if(activeMicStream){
      activeMicStream.getTracks().forEach(track=>track.stop());
      activeMicStream = null;
      button.textContent = "🎙 Mic चालू करें";
      status.textContent = "Mic बंद है।";
      return;
    }

    if(!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia){
      status.textContent = "इस ब्राउज़र में Mic सुविधा उपलब्ध नहीं है।";
      return;
    }

    button.disabled = true;
    status.textContent = "Mic Permission माँगी जा रही है…";

    try{
      activeMicStream = await navigator.mediaDevices.getUserMedia({
        audio:true,
        video:false
      });
      button.textContent = "Mic बंद करें";
      status.textContent = "Mic चालू है। Live AI Backend अभी जुड़ा नहीं है।";
    }catch(error){
      activeMicStream = null;
      status.textContent = "Mic नहीं खुला। Browser Mic Permission जाँचें।";
    }finally{
      button.disabled = false;
    }
  };

  document.getElementById("deviLiveStop").onclick = ()=>{
    stopCamera();
    renderScan();
  };
}

'''

js_new = js_new.replace(
    checks[4][1],
    live_function + checks[4][1],
    1
)

css_addition = r'''

/* DEVI LIVE CAMERA UI */
body:has(.devi-live-camera-screen) header{
  display:none!important;
}
body:has(.devi-live-camera-screen) #content{
  padding:0!important;
  margin:0!important;
}
.devi-scan-live-entry{
  flex:0 0 48px;
  display:flex;
  align-items:center;
  justify-content:center;
  gap:9px;
  width:calc(100% - 24px);
  min-height:42px;
  margin:3px 12px 5px;
  border:1px solid #45dfff88;
  border-radius:14px;
  background:linear-gradient(110deg,#123b59,#075b70);
  color:#fff;
  font:inherit;
  font-size:14px;
  font-weight:600;
}
.devi-scan-live-entry span{
  font-size:19px;
}
.devi-live-camera-screen{
  display:flex;
  flex-direction:column;
  width:100%;
  height:calc(100dvh - 82px - env(safe-area-inset-bottom));
  min-height:0;
  padding:0;
  margin:0;
  overflow:hidden;
  box-sizing:border-box;
  background:#050a13;
  color:#fff;
}
.devi-live-topbar strong{
  font-size:15px;
  font-weight:600;
}
.devi-live-stage{
  flex:1 1 52%;
  min-height:150px;
}
.devi-live-stage .devi-scan-start{
  position:absolute;
  z-index:5;
  top:50%;
  left:50%;
  transform:translate(-50%,-50%);
  white-space:nowrap;
}
.devi-live-stage.camera-active .devi-scan-start{
  display:none!important;
}
.devi-live-stage .devi-scan-status{
  bottom:10px;
}
.devi-live-conversation{
  flex:0 0 auto;
  padding:12px;
  background:#0a1422;
  border-top:1px solid #ffffff20;
}
.devi-live-label{
  margin-bottom:8px;
  font-size:14px;
  font-weight:700;
}
.devi-live-placeholder{
  display:flex;
  align-items:flex-start;
  gap:8px;
  min-height:48px;
  padding:10px;
  border:1px solid #ffffff1c;
  border-radius:12px;
  background:#ffffff0a;
  color:#cbd8e8;
  font-size:12px;
  line-height:1.5;
}
.devi-live-dot{
  flex:0 0 8px;
  width:8px;
  height:8px;
  margin-top:5px;
  border-radius:50%;
  background:#48dfff;
  box-shadow:0 0 9px #48dfff;
}
.devi-live-controls{
  display:flex;
  gap:10px;
  margin-top:10px;
}
.devi-live-controls button{
  flex:1;
  min-height:42px;
  border:1px solid #ffffff30;
  border-radius:12px;
  color:#fff;
  font:inherit;
  font-size:13px;
  font-weight:600;
}
.devi-live-mic{
  background:#123b59;
}
.devi-live-stop{
  background:#702b37;
}
.devi-live-controls button:disabled{
  opacity:.6;
}
@media(max-width:520px){
  .devi-live-conversation{padding:10px}
  .devi-live-placeholder{font-size:11px}
}
'''

css_new = css + "\n" + css_addition

# All anchors and replacements validated before backups or writes.
if js_new == js or css_new == css:
    print("PATCH रोक दिया गया: कोई बदलाव तैयार नहीं हुआ।")
    sys.exit(1)

stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
js_backup = js_path.with_name(js_path.name + ".before-live-ui-" + stamp)
css_backup = css_path.with_name(css_path.name + ".before-live-ui-" + stamp)

shutil.copy2(js_path, js_backup)
shutil.copy2(css_path, css_backup)

js_temp = js_path.with_suffix(".js.live-tmp")
css_temp = css_path.with_suffix(".css.live-tmp")
js_temp.write_text(js_new)
css_temp.write_text(css_new)
js_temp.replace(js_path)
css_temp.replace(css_path)

print("PATCH COMPLETE")
print("JS backup:", js_backup)
print("CSS backup:", css_backup)
print("Added: Scan page Live AI entry button")
print("Added: Separate Live camera preview screen")
print("Added: Front/Back camera switch")
print("Added: User-controlled Mic permission toggle")
print("Added: Stop Live stops camera and microphone")
print("Note: Real-time AI conversation backend is not connected.")
