package com.nusantara.injector.util;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

/**
 * Restarts the background update check after reboot or app update.
 */
public class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "BootReceiver";
    private static final long FIRST_CHECK_DELAY_MS = 60 * 1000; // 1 minute

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        Log.d(TAG, "Received: " + action);

        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            try {
                AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                Intent i = new Intent(context, UpdateCheckService.class);
                int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                        ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                        : PendingIntent.FLAG_UPDATE_CURRENT;
                PendingIntent pi = PendingIntent.getService(context, 0, i, flags);

                long when = SystemClock.elapsedRealtime() + FIRST_CHECK_DELAY_MS;
                if (am != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, when, pi);
                    } else {
                        am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, when, pi);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to schedule first check", e);
                // Fallback: normal 6-hour schedule
                UpdateCheckService.schedule(context);
            }

            // AUTO-RECONNECT (Premium): reconnect after boot when enabled,
            // and re-arm any scheduled connects
            try {
                ScheduleManager.rearmAll(context);
                if (com.nusantara.injector.account.AccountManager.isPremium(context)
                        && context.getSharedPreferences("ace_features", Context.MODE_PRIVATE)
                        .getBoolean("auto_reconnect", false)) {
                    AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                    Intent connect = new Intent(context, ScheduleReceiver.class)
                            .setAction(ScheduleManager.ACTION_CONNECT);
                    int flags = Build.VERSION.SDK_INT >= 23
                            ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                            : PendingIntent.FLAG_UPDATE_CURRENT;
                    PendingIntent pi = PendingIntent.getBroadcast(context, 777, connect, flags);
                    long when = SystemClock.elapsedRealtime() + 30_000L;
                    if (am != null) {
                        am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, when, pi);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }
}