/* Devi Global Language System - Hindi / English */
(function () {
  "use strict";

  const STORAGE_KEY = "devi-language";
  const translations = {
    "नमस्ते!": "Hello!",
    "आपके लिए आज का दिन": "Your day, your way",
    "आपका दिन शुभ हो": "Have a wonderful day",
    "नई सुबह, नई शुरुआत": "A new morning, a new beginning",
    "आपका दोपहर का समय": "Have a good afternoon",
    "शाम का समय": "Good evening",
    "रात का समय": "Good night",
    "सुप्रभात!": "Good morning!",
    "नमस्कार!": "Greetings!",
    "शुभ संध्या!": "Good evening!",
    "शुभ रात्रि!": "Good night!",
    "Energy": "ऊर्जा",
    "Gaane": "Music",
    "Padhai": "Study",
    "Journal": "Journal",
    "Mausam": "Weather",
    "☀ Mausam": "☀ Weather",
    "Calendar": "कैलेंडर",
    "Mode": "मोड",
    "Home": "होम",
    "Scan": "स्कैन",
    "Voice": "आवाज़",
    "Mind": "मेमोरी",
    "Chat": "चैट",
    "Settings": "सेटिंग्स",
    "Advanced": "उन्नत सेटिंग्स",
    "Optional": "वैकल्पिक",
    "Battery saver": "बैटरी बचत",
    "Connectors": "कनेक्टर्स",
    "Devi Home": "देवी होम",
    "Markets": "बाज़ार",
    "Documents": "दस्तावेज़",
    "My photos": "मेरी तस्वीरें",
    "Website / Coding": "वेबसाइट / कोडिंग",
    "Assistant": "सहायक",
    "Quick Actions": "त्वरित कार्य",
    "Assistant Home": "सहायक होम",
    "Personal": "व्यक्तिगत",
    "देवी": "Devi",
    "Voice engine": "वॉइस इंजन",
    "Secret settings": "विशेष सेटिंग्स",
    "Skills": "कौशल",
    "Sub-agents": "सब-एजेंट",
    "Email": "ईमेल",
    "Messages aur WhatsApp": "संदेश और WhatsApp",
    "Social media": "सोशल मीडिया",
    "Backup": "बैकअप",
    "Theme": "थीम",
    "Appearance": "दिखावट",
    "Behaviour": "व्यवहार",
    "Typing": "टाइपिंग",
    "Voice Guardian": "वॉइस गार्जियन",
    "Chehre": "चेहरे",
    "Emergency SOS": "आपातकालीन SOS",
    "Touch Guard": "टच सुरक्षा",
    "Screen lock": "स्क्रीन लॉक",
    "Permissions": "अनुमतियाँ",
    "Event triggers": "इवेंट ट्रिगर",
    "Friendly": "दोस्ताना",
    "Romantic": "रोमांटिक",
    "Intense": "गहन",
    "How I see my allowed data": "मेरे अनुमत डेटा की जानकारी",
    "Google Drive": "गूगल ड्राइव",
    "Gmail": "जीमेल",
    "Normal": "सामान्य",
    "Advanced Agent": "उन्नत एजेंट",
    "Voice Selection": "आवाज़ चुनें",
    "Maps / Places API": "मैप्स / स्थान API",
    "Web search": "वेब खोज",
    "Image generation": "इमेज बनाना",
    "Microphone": "माइक्रोफोन",
    "Notifications": "सूचनाएँ",
    "Camera": "कैमरा",
    "Phone calls": "फोन कॉल",
    "Contacts": "संपर्क",
    "Location": "लोकेशन",
    "Announcements": "घोषणाएँ",
    "Wi-Fi": "वाई-फाई",
    "Airplane mode": "एयरप्लेन मोड",
    "Phone silent": "फोन साइलेंट",
    "Ringer volume": "रिंगर वॉल्यूम",
    "App install": "ऐप इंस्टॉल",
    "Charger connected": "चार्जर कनेक्ट",
    "Battery low": "बैटरी कम",
    "Headphones or Bluetooth": "हेडफोन या ब्लूटूथ",
    "Installed Skills": "इंस्टॉल किए गए कौशल",
    "Skill sharing": "कौशल साझा करना",
    "Sub-agent task management": "सब-एजेंट कार्य प्रबंधन",
    "Document manager": "दस्तावेज़ प्रबंधक",
    "Email connection": "ईमेल कनेक्शन",
    "WhatsApp": "WhatsApp",
    "Auto-reply": "ऑटो जवाब",
    "Social accounts": "सोशल अकाउंट",
    "Vercel": "Vercel",
    "Notion": "Notion",
    "Telegram": "Telegram",
    "Todoist": "Todoist",
    "GitHub": "GitHub",
    "Linear": "Linear",
    "← वापस": "← Back",
    "⌂ Home": "⌂ Home",
    "आपका संदेश मिल गया। Devi AI Engine कनेक्ट होने के बाद मैं इसका जवाब दे पाऊँगी।":
      "Your message was received. I can reply once the Devi AI Engine is connected.",
    "नमस्ते! मैं देवी हूँ। आज मैं आपकी क्या मदद करूँ?":
      "Hello! I am Devi. How can I help you today?",
    "देवी से कुछ भी पूछो...": "Ask Devi anything...",
    "अपना संदेश लिखें": "Write your message",
    "फोटो और फाइल जोड़ें": "Attach photos and files",
    "Attach files": "फाइलें जोड़ें",
    "बोलकर लिखें": "Speak to type",
    "बोलना रोकें": "Stop dictation",
    "Live Voice": "लाइव आवाज़",
    "Live": "लाइव",
    "Send": "भेजें",
    "Send message": "संदेश भेजें",
    "📷 कैमरा": "📷 Camera",
    "🖼️ फोटो / गैलरी": "🖼️ Photos / Gallery",
    "📎 फाइल चुनें": "📎 Choose file",
    "माइक्रोफोन जाँचें": "Check microphone",
    "बातचीत शुरू करने के लिए माइक्रोफोन जाँचें।":
      "Check your microphone to get started.",
    "इस ब्राउज़र में माइक्रोफोन सुविधा उपलब्ध नहीं है।":
      "Microphone is not available in this browser.",
    "माइक्रोफोन अनुमति मिल गई। AI Voice Engine जुड़ने पर बातचीत शुरू हो सकेगी।":
      "Microphone permission granted. Conversation will be available when the AI Voice Engine is connected.",
    "माइक्रोफोन अनुमति नहीं मिली। ब्राउज़र की Site Permissions में अनुमति दें।":
      "Microphone permission denied. Allow it in browser site permissions.",
    "कैमरा चालू करें": "Start camera",
    "पहले कैमरा चालू करें।": "Start the camera first.",
    "कैमरा चालू करने के लिए बटन दबाएँ।": "Press the button to start the camera.",
    "Back Camera चालू है।": "Back camera is on.",
    "Front Camera चालू है।": "Front camera is on.",
    "Front / Back": "Front / Back",
    "Switch camera": "Switch camera",
    "Start camera": "Start camera",
    "Scan शुरू करें": "Start scan",
    "Scan रोकें": "Stop scan",
    "स्कैनिंग चल रही है…": "Scanning...",
    "स्कैनिंग रोक दी गई।": "Scanning stopped.",
    "फोटो Capture हो गई।": "Photo captured.",
    "दोबारा लें": "Retake",
    "Live AI से बात करें": "Talk to Live AI",
    "Live बातचीत": "Live conversation",
    "Live Preview के लिए कैमरा चालू करें।": "Start the camera for Live Preview.",
    "Live AI Backend अभी कनेक्ट नहीं है। यह स्क्रीन फिलहाल Camera और Mic परीक्षण के लिए है.":
      "Live AI backend is not connected yet. This screen is currently for camera and microphone testing.",
    "🎙 Mic चालू करें": "🎙 Turn on mic",
    "Mic बंद करें": "Turn off mic",
    "Mic बंद है।": "Mic is off.",
    "Mic Permission माँगी जा रही है…": "Requesting microphone permission...",
    "Mic चालू है। Live AI Backend अभी जुड़ा नहीं है।":
      "Mic is on. Live AI backend is not connected yet.",
    "इस ब्राउज़र में Mic सुविधा उपलब्ध नहीं है।": "Mic is not available in this browser.",
    "Mic नहीं खुला। Browser Mic Permission जाँचें।":
      "Mic could not start. Check browser microphone permission.",
    "मौसम": "Weather",
    "आपकी लोकेशन के अनुसार विस्तृत मौसम रिपोर्ट":
      "Detailed weather report for your location",
    "मौसम की जानकारी प्राप्त की जा रही है...": "Getting weather information...",
    "↻ Refresh": "↻ Refresh",
    "अभी का मौसम": "Current weather",
    "लोड हो रहा है...": "Loading...",
    "🌅 सूर्योदय": "🌅 Sunrise",
    "🌇 सूर्यास्त": "🌇 Sunset",
    "आज की विस्तृत जानकारी": "Today's details",
    "💧 नमी": "💧 Humidity",
    "🌬 हवा": "🌬 Wind",
    "🌧 बारिश": "🌧 Rain",
    "🌡 वायुदाब": "🌡 Pressure",
    "👁 दृश्यता": "👁 Visibility",
    "घंटेवार मौसम": "Hourly forecast",
    "अगले 7 दिन": "Next 7 days",
    "जानकारी लोड हो रही है...": "Loading information...",
    "मौसम डेटा: Open-Meteo": "Weather data: Open-Meteo",
    "Google पर मौसम देखें ↗": "View weather on Google ↗",
    "मौसम अपडेट हो रहा है...": "Updating weather...",
    "घंटेवार जानकारी उपलब्ध नहीं": "Hourly information unavailable",
    "मौसम लोड नहीं हो पाया": "Could not load weather",
    "इंटरनेट और लोकेशन अनुमति जाँचें, फिर Refresh दबाएँ।":
      "Check internet and location permission, then press Refresh.",
    "मुझे जवाब हिंदी में पसंद हैं।": "I prefer replies in Hindi.",
    "नई Memory या निर्देश": "New memory or instruction",
    "Memory सेव करें": "Save memory",
    "सेव की गई Memories": "Saved memories",
    "अभी कोई Memory सेव नहीं है।": "No memories saved yet.",
    "हटाएँ": "Delete",
    "पहले कुछ जानकारी लिखें।": "Please enter some information first.",
    "Memory इस डिवाइस पर सेव हो गई।": "Memory saved on this device.",
    "Memory सेव नहीं हो पाई। डिवाइस में जगह जाँचें।":
      "Could not save memory. Check device storage.",
    "अपनी पसंद, निर्देश और उपयोगी जानकारी यहाँ सेव करें। यह जानकारी इसी डिवाइस के ब्राउज़र में रहेगी।":
      "Save your preferences, instructions and useful information here. This data stays in this device's browser.",
    "Mind / Memory": "माइंड / मेमोरी",
    "Modes": "मोड",
    "अपनी गतिविधि के अनुसार Devi का UI Mode चुनें।":
      "Choose Devi's UI mode for your activity.",
    "पढ़ाई और सीखना": "Study and learning",
    "खेल और मनोरंजन": "Games and entertainment",
    "मूड और दैनिक गतिविधियाँ": "Mood and daily activities",
    "नोट्स और जर्नल": "Notes and journal",
    "रोज़मर्रा के काम": "Everyday tasks",
    "Voice Assistant": "वॉइस सहायक",
    "माइक्रोफोन अनुमति जाँचें। वास्तविक AI Voice Engine अभी कनेक्ट नहीं है।":
      "Check microphone permission. The real AI Voice Engine is not connected yet.",
    "Devi Voice": "देवी आवाज़",
    "चुना हुआ बातचीत मोड": "Selected conversation mode",
    "सहयोगी और ध्यान रखने वाला अंदाज़": "Caring and supportive style",
    "दोस्ताना और सहज बातचीत": "Friendly and natural conversation",
    "सीखने और समझाने वाला अंदाज़": "Teaching and explanatory style",
    "काम और रोज़मर्रा की मदद": "Work and everyday assistance",
    "मौसम लोड हो रहा है...": "Loading weather...",
    "मौसम उपलब्ध नहीं": "Weather unavailable",
    "लोकेशन मिलने पर मौसम अपने-आप अपडेट होगा":
      "Weather updates automatically when location is available",
    "कैलेंडर खोलने के लिए टैप करें": "Tap to open calendar",
    "पूरा कैलेंडर": "Full calendar",
    "बंद करें": "Close",
    "पिछला साल": "Previous year",
    "पिछला महीना": "Previous month",
    "अगला महीना": "Next month",
    "अगला साल": "Next year",
    "देवी ऑफलाइन": "DEVI OFFLINE",
    "देवी ऑनलाइन": "DEVI ONLINE",
    "देवी AI सहायक": "Devi AI Assistant",
    "राम का निजी • ": "Ram's Personal • "
  };

  const reverse = {};
  Object.keys(translations).forEach(hi => {
    const en = translations[hi];
    if (en !== hi && !reverse[en]) reverse[en] = hi;
  });

  let current = "hi";

  try {
    current = localStorage.getItem(STORAGE_KEY) === "en" ? "en" : "hi";
  } catch (e) {}

  function translateText(value, language) {
    const dict = language === "en" ? translations : reverse;
    const trimmed = value.trim();
    if (!trimmed) return value;

    if (dict[trimmed]) {
      return value.replace(trimmed, dict[trimmed]);
    }

    return value;
  }

  function translateNode(node) {
    if (node.nodeType === Node.TEXT_NODE) {
      const next = translateText(node.nodeValue, current);
      if (next !== node.nodeValue) node.nodeValue = next;
      return;
    }

    if (node.nodeType !== Node.ELEMENT_NODE) return;

    if (node.id === "languageToggle") return;

    ["placeholder", "title", "aria-label"].forEach(attr => {
      if (!node.hasAttribute(attr)) return;
      const oldValue = node.getAttribute(attr);
      const newValue = translateText(oldValue, current);
      if (newValue !== oldValue) node.setAttribute(attr, newValue);
    });

    node.childNodes.forEach(translateNode);
  }

  function applyLanguage(language) {
    current = language === "en" ? "en" : "hi";

    document.documentElement.lang = current;

    try {
      localStorage.setItem(STORAGE_KEY, current);
    } catch (e) {}

    translateNode(document.body);

    const button = document.getElementById("languageToggle");
    if (button) {
      button.textContent = "अ/A";
      button.title = current === "hi" ? "Switch to English" : "हिंदी में बदलें";
      button.setAttribute(
        "aria-label",
        current === "hi" ? "Switch language to English" : "भाषा हिंदी करें"
      );
    }

    window.dispatchEvent(new CustomEvent("devi-language-changed", {
      detail: { language: current }
    }));
  }

  window.DEVI_LANGUAGE = () => current;
  window.DEVI_SET_LANGUAGE = applyLanguage;

  document.addEventListener("click", event => {
    if (!event.target.closest("#languageToggle")) return;
    applyLanguage(current === "hi" ? "en" : "hi");
  });

  const observer = new MutationObserver(records => {
    records.forEach(record => {
      if (record.type === "characterData") {
        translateNode(record.target);
      } else {
        record.addedNodes.forEach(translateNode);
      }
    });
  });

  observer.observe(document.body, {
    subtree: true,
    childList: true,
    characterData: true
  });

  applyLanguage(current);
})();
