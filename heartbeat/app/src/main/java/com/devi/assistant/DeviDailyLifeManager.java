package com.devi.assistant;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONObject;
import java.util.Map;

/** One-shot and recurring local reminders, persisted for reboot restoration. */
public final class DeviDailyLifeManager {
    private final Context context; private final SharedPreferences store;
    public DeviDailyLifeManager(Context c) { context=c.getApplicationContext(); store=context.getSharedPreferences("devi_routines",Context.MODE_PRIVATE); }
    public boolean scheduleReminder(int id,String title,long when) { return schedule(id,title,when,0L); }
    public boolean scheduleRecurringReminder(int id,String title,long firstAt,long intervalMillis) {
        if(intervalMillis<60000L) return false; return schedule(id,title,firstAt,intervalMillis);
    }
    private boolean schedule(int id,String title,long when,long interval) {
        if(title==null||title.trim().isEmpty()||when<=System.currentTimeMillis()) return false;
        AlarmManager am=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE); if(am==null) return false;
        if(Build.VERSION.SDK_INT>=31&&!am.canScheduleExactAlarms()) return false;
        try { store.edit().putString("routine_"+id,new JSONObject().put("id",id).put("title",title.trim()).put("at",when).put("interval",interval).toString()).apply(); }
        catch(Exception e){return false;}
        scheduleAlarm(id,title,when,interval); return true;
    }
    private void scheduleAlarm(int id,String title,long when,long interval) {
        AlarmManager am=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE); if(am==null)return;
        Intent i=new Intent(context,DeviReminderReceiver.class).putExtra("id",id).putExtra("title",title).putExtra("interval",interval);
        PendingIntent pi=PendingIntent.getBroadcast(context,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        if(Build.VERSION.SDK_INT>=23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi); else am.setExact(AlarmManager.RTC_WAKEUP,when,pi);
    }
    public void cancelReminder(int id) {
        AlarmManager am=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE);
        Intent i=new Intent(context,DeviReminderReceiver.class); PendingIntent pi=PendingIntent.getBroadcast(context,id,i,PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
        if(pi!=null){if(am!=null)am.cancel(pi);pi.cancel();} store.edit().remove("routine_"+id).apply();
    }
    public void restoreAll() {
        for(Map.Entry<String,?> e:store.getAll().entrySet()) if(e.getKey().startsWith("routine_")&&e.getValue() instanceof String) {
            try { JSONObject o=new JSONObject((String)e.getValue()); long at=o.getLong("at"), interval=o.optLong("interval",0L); int id=o.getInt("id");
                if(interval>0) while(at<=System.currentTimeMillis()) at+=interval;
                if(at>System.currentTimeMillis()) schedule(id,o.getString("title"),at,interval); else store.edit().remove(e.getKey()).apply();
            } catch(Exception ignored) { store.edit().remove(e.getKey()).apply(); }
        }
    }
}
