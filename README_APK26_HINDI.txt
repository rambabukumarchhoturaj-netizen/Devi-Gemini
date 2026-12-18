DEVI APK 26 - SOURCE PROJECT

महत्वपूर्ण:
1. यह प्रोजेक्ट पुराने workflow की तरह Java/XML फाइलें build के समय cat > से overwrite नहीं करता।
2. GitHub repository में ये फाइलें वास्तविक paths पर रखें।
3. पुरानी MainActivity.java और Manifest को पूरा replace करें।
4. पुरानी DeviAccessibilityService.java को भी इस प्रोजेक्ट वाली फाइल से replace करें।
5. पुराने workflow को .github/workflows/build.yml से replace करें।
6. GitHub Actions में Build Devi Android APK 26 चलाएँ।
7. Artifact Devi-APK-26 डाउनलोड करें।

API सेटिंग:
- OpenRouter provider के लिए OpenRouter API key डालें।
- Gemini provider के लिए Google AI Studio से Gemini API key डालें।
- मॉडल खाली छोड़ने पर टेक्स्ट के लिए OpenRouter openai/gpt-oss-20b,
  फोटो के लिए OpenRouter google/gemini-2.5-flash और Gemini के लिए
  gemini-2.5-flash चुना जाएगा।
- OpenRouter पर फोटो भेजने के लिए ऐसा मॉडल चुनें जो image input सपोर्ट करता हो।

कैमरा:
- Camera बटन या Camera Live बटन कैमरा ऐप का capture screen खोलता है।
- फोन के कैमरा ऐप से ली गई thumbnail फोटो ऐप में आती है।
- Gallery से भी फोटो चुनी जा सकती है।
- फोटो के साथ सवाल भेजने पर चुने गए provider को image भेजी जाती है।

Voice:
- Voice Live Android Speech Recognition इस्तेमाल करता है।
- यह Speech Recognition सेवा/इंटरनेट और फोन में उपलब्ध voice engine पर निर्भर है।
- यह लगातार raw audio streaming नहीं है; एक वाक्य पहचानकर जवाब देता है।
- Android माइक्रोफोन अनुमति माँगेगा।

Accessibility:
- APK में Devi Accessibility Service घोषित है।
- इसे उपयोगकर्ता को Settings > Accessibility में जाकर स्वयं चालू करना होगा।
- Service जोड़ने से अपने आप सभी ऐप्स पर असीमित नियंत्रण नहीं मिलता।
- केवल स्पष्ट उपयोगकर्ता अनुमति और Android द्वारा उपलब्ध कराए गए controls/actions के जरिए काम किया जा सकता है।

सुरक्षा:
- API keys ऐप के private SharedPreferences में सेव होती हैं, लेकिन यह encrypted vault नहीं है।
- किसी दूसरे व्यक्ति को APK/फोन देने से पहले keys हटाएँ।
- Production release के लिए API key proxy/backend अधिक सुरक्षित रहेगा।
