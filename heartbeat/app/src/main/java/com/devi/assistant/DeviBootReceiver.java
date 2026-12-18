package com.devi.assistant;
import android.content.BroadcastReceiver; import android.content.Context; import android.content.Intent;
public final class DeviBootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){ if(intent!=null&&(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())||"android.intent.action.MY_PACKAGE_REPLACED".equals(intent.getAction()))) new DeviDailyLifeManager(context).restoreAll(); }
}
