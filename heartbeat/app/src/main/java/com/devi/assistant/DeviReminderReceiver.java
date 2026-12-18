package com.devi.assistant;
import android.app.*; import android.content.*; import android.os.Build;
public class DeviReminderReceiver extends BroadcastReceiver {
 private static final String CHANNEL="devi_reminders";
 @Override public void onReceive(Context context,Intent intent){
  String title=intent==null?"आपका Reminder":intent.getStringExtra("title"); if(title==null||title.trim().isEmpty())title="आपका Reminder";
  NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE); if(nm!=null){
   if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Devi Reminders",NotificationManager.IMPORTANCE_HIGH));
   Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(context,CHANNEL):new Notification.Builder(context);
   nm.notify(intent==null?9001:intent.getIntExtra("id",9001),b.setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("Devi Reminder").setContentText(title).setAutoCancel(true).build());
  }
  long interval=intent==null?0:intent.getLongExtra("interval",0L);
  if(interval>0&&intent!=null){int id=intent.getIntExtra("id",9001); long next=System.currentTimeMillis()+interval; new DeviDailyLifeManager(context).scheduleRecurringReminder(id,title,next,interval);}
  else if(intent!=null)new DeviDailyLifeManager(context).cancelReminder(intent.getIntExtra("id",9001));
 }
}
