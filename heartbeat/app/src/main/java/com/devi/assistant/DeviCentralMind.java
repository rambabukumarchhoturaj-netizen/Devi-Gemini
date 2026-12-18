package com.devi.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

/** Local-first router. A LOCAL_LLM route is used only when the user explicitly enables a local endpoint. */
public final class DeviCentralMind {
    public enum Route { LOCAL_RULE, LOCAL_LLM, CLOUD, BLOCKED }
    public static final class Decision {
        public final Route route; public final String reason; public final String localAnswer;
        Decision(Route r, String why, String answer) { route=r; reason=why; localAnswer=answer; }
    }
    private final Context context; private final SharedPreferences prefs;
    public DeviCentralMind(Context c) { context=c.getApplicationContext(); prefs=context.getSharedPreferences("devi_settings", Context.MODE_PRIVATE); }
    public Decision decide(String input, boolean hasImage, int provider) {
        String q=input==null?"":input.trim().toLowerCase(Locale.ROOT);
        if (!hasImage && (q.equals("नमस्ते")||q.equals("हेलो")||q.equals("hello")||q.equals("hi")||q.equals("हाय")))
            return new Decision(Route.LOCAL_RULE,"स्थानीय अभिवादन","नमस्ते! मैं यहाँ हूँ। बताइए, कैसे मदद करूँ?");
        if (!hasImage && (q.equals("समय")||q.equals("अभी कितने बजे हैं")||q.equals("time"))) {
            String v=java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date());
            return new Decision(Route.LOCAL_RULE,"स्थानीय डिवाइस समय","अभी "+v+" बजे हैं।");
        }
        if (containsSensitiveContent(q)) return new Decision(Route.BLOCKED,"संभावित निजी/संवेदनशील जानकारी; Cloud पर नहीं भेजा गया",null);
        if (!hasImage && prefs.getBoolean("local_model_enabled",false))
            return new Decision(Route.LOCAL_LLM,"उपयोगकर्ता द्वारा सक्षम स्थानीय Gemma/Qwen-compatible runtime",null);
        if (!prefs.getBoolean("cloud_use_consent",false)) return new Decision(Route.BLOCKED,"Cloud/API consent नहीं दिया गया",null);
        if (!prefs.getBoolean("paid_api_consent",false)) return new Decision(Route.BLOCKED,"Paid API consent नहीं दिया गया",null);
        return new Decision(Route.CLOUD,"अलग Cloud और Paid API consent के बाद configured provider",null);
    }
    private boolean containsSensitiveContent(String q) {
        String[] terms={"password","पासवर्ड","otp","ओटीपी","api key","apikey","secret","token","cvv","credit card","bank account","account number","आधार नंबर","pan number"};
        for(String t:terms) if(q.contains(t)) return true; return false;
    }
    public String getArchitectureStatus() {
        return "Central Mind: Local Rules + वैकल्पिक localhost Gemma/Qwen Runtime + सहमति-आधारित Cloud Router";
    }
}
