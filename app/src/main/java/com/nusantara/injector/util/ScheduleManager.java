package com.nusantara.injector.util;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.TunnelManagerHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/**
 * SCHEDULED CONNECTS (Premium, up to 5): days of week + connect time +
 * optional disconnect time, applied with the last used server via AlarmManager.
 * Handles Android 12+ exact-alarm permission and explains battery limits.
 */
public final class ScheduleManager {

    public static final String ACTION_CONNECT = "com.nusantara.injector.SCHEDULE_CONNECT";
    public static final String ACTION_DISCONNECT = "com.nusantara.injector.SCHEDULE_DISCONNECT";

    private ScheduleManager() {}

    private static android.content.SharedPreferences p(Context c) {
        return c.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
    }

    /** Stored schedules as a JSON array. */
    public static JSONArray load(Context c) {
        try {
            return new JSONArray(p(c).getString("schedules", "[]"));
        } catch (Throwable e) {
            return new JSONArray();
        }
    }

    public static void save(Context c, JSONArray schedules) {
        p(c).edit().putString("schedules", schedules.toString()).apply();
        rearmAll(c);
        CloudSyncManager.pushDebounced(c, "schedules");
    }

    /** Disables every stored schedule and cancels its AlarmManager alarms. */
    public static void disableAllAndCancel(Context c) {
        JSONArray schedules = load(c);
        for (int i = 0; i < schedules.length(); i++) {
            JSONObject s = schedules.optJSONObject(i);
            if (s != null) {
                try {
                    s.put("enabled", false);
                } catch (Throwable ignored) {
                }
            }
        }
        p(c).edit().putString("schedules", schedules.toString()).apply();
        cancelAll(c);
    }

    /** Cancels connect/disconnect alarms for up to 5 schedules. */
    public static void cancelAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        for (int i = 0; i < 5; i++) {
            cancelAlarm(c, am, ACTION_CONNECT, 5000 + i);
            cancelAlarm(c, am, ACTION_DISCONNECT, 6000 + i);
        }
    }

    private static void cancelAlarm(Context c, AlarmManager am, String action, int requestCode) {
        Intent intent = new Intent(c, ScheduleReceiver.class).setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(c, requestCode, intent, flags);
        try {
            am.cancel(pi);
        } catch (Throwable ignored) {
        }
    }

    /** Receivers re-arm themselves after firing (next week's occurrence). */
    public static void rearmAll(Context c) {
        JSONArray schedules = load(c);
        // one recurring alarm per schedule (keyed by index)
        for (int i = 0; i < schedules.length() && i < 5; i++) {
            JSONObject s = schedules.optJSONObject(i);
            if (s == null) continue;
            if (!s.optBoolean("enabled", true)) continue;
            scheduleNextConnect(c, i, s);
            if (s.optString("disconnect", "").length() == 5) {
                scheduleNextDisconnect(c, i, s);
            }
        }
    }

    private static void scheduleNextConnect(Context c, int index, JSONObject s) {
        long at = nextOccurrence(s.optString("connect", "08:00"), s);
        if (at <= 0) return;
        setAlarm(c, at, ACTION_CONNECT, 5000 + index);
    }

    private static void scheduleNextDisconnect(Context c, int index, JSONObject s) {
        long at = nextOccurrence(s.optString("disconnect", ""), s);
        if (at <= 0) return;
        setAlarm(c, at, ACTION_DISCONNECT, 6000 + index);
    }

    private static void setAlarm(Context c, long at, String action, int requestCode) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(c, ScheduleReceiver.class).setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(c, requestCode, intent, flags);
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (SecurityException e) {
            // exact alarms not granted on Android 12+ — fall back to inexact
            try {
                am.set(AlarmManager.RTC_WAKEUP, at, pi);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    /** Next matching day-of-week occurrence for an "HH:mm" time. */
    private static long nextOccurrence(String hhmm, JSONObject s) {
        if (hhmm == null || !hhmm.matches("\\d{2}:\\d{2}")) return 0;
        JSONArray days = s.optJSONArray("days");
        Calendar cal = Calendar.getInstance();
        String[] parts = hhmm.split(":");
        for (int attempt = 0; attempt < 8; attempt++) {
            cal.set(Calendar.HOUR_OF_DAY, Integer.parseInt(parts[0]));
            cal.set(Calendar.MINUTE, Integer.parseInt(parts[1]));
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            // Calendar: SUNDAY=1..SATURDAY=7; stored days use ISO MON=1..SUN=7
            int isoDow = cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY ? 7
                    : cal.get(Calendar.DAY_OF_WEEK) - 1;
            boolean dayEnabled = false;
            if (days == null || days.length() == 0) {
                dayEnabled = true; // empty = every day
            } else {
                for (int j = 0; j < days.length(); j++) {
                    if (days.optInt(j, -1) == isoDow) dayEnabled = true;
                }
            }
            if (dayEnabled && cal.getTimeInMillis() > System.currentTimeMillis()) {
                return cal.getTimeInMillis();
            }
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return 0;
    }

    /** True when Android 12+ blocks exact alarms. */
    public static boolean exactAlarmsBlocked(Context c) {
        return Build.VERSION.SDK_INT >= 31
                && ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)) != null
                && !((AlarmManager) c.getSystemService(Context.ALARM_SERVICE))
                .canScheduleExactAlarms();
    }

    /** Fired by ScheduleReceiver: connect or disconnect with the last used server. */
    public static void fire(Context c, boolean connect) {
        if (!AccountManager.isPremium(c)) return;
        if (connect) {
            if (SkStatus.isTunnelActive()) return;
            if (!hasVpnConsent(c)) {
                // The system VPN permission was never granted: starting the
                // service now would silently fail. Post a tappable notice
                // that opens LaunchVpn — one tap grants the permission and
                // connects with the last used server.
                postConsentNotice(c);
                rearmAll(c);
                return;
            }
            String server = p(c).getString("current_server_name", "your last server");
            LiveNotifications.postTo(c, LiveNotifications.CHANNEL_SCHEDULES,
                    c.getString(vpn.aceinjector.pro.by.toxicdeemodder.R.string.sched_channel),
                    c.getString(vpn.aceinjector.pro.by.toxicdeemodder.R.string.sched_fired, server),
                    null, vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class);
            try {
                TunnelManagerHelper.startSocksHttp(c);
            } catch (Throwable ignored) {
            }
        } else {
            if (SkStatus.isTunnelActive()) {
                try {
                    TunnelManagerHelper.stopSocksHttp(c);
                } catch (Throwable ignored) {
                }
            }
        }
        rearmAll(c);
    }

    /** True when the system VPN permission has already been granted. */
    private static boolean hasVpnConsent(Context c) {
        try {
            return android.net.VpnService.prepare(c) == null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Posts a "scheduled connect needs the VPN permission" notice that opens LaunchVpn. */
    private static void postConsentNotice(Context c) {
        try {
            android.app.NotificationManager manager =
                    (android.app.NotificationManager) c.getSystemService(
                            Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            String channel = LiveNotifications.CHANNEL_SCHEDULES;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.app.NotificationChannel ch = new android.app.NotificationChannel(
                        channel,
                        c.getString(vpn.aceinjector.pro.by.toxicdeemodder.R.string.sched_channel),
                        android.app.NotificationManager.IMPORTANCE_HIGH);
                manager.createNotificationChannel(ch);
            }
            android.content.Intent open = new android.content.Intent(c,
                    com.nusantara.mdevz.LaunchVpn.class)
                    .setAction(Intent.ACTION_MAIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pending = PendingIntent.getActivity(c, 771001, open, flags);
            String body = c.getString(
                    vpn.aceinjector.pro.by.toxicdeemodder.R.string.sched_needs_permission);
            androidx.core.app.NotificationCompat.Builder builder =
                    new androidx.core.app.NotificationCompat.Builder(c, channel)
                            .setSmallIcon(vpn.aceinjector.pro.by.toxicdeemodder.R.drawable.ic_nusantara)
                            .setContentTitle(c.getString(
                                    vpn.aceinjector.pro.by.toxicdeemodder.R.string.sched_channel))
                            .setContentText(body)
                            .setStyle(new androidx.core.app.NotificationCompat.BigTextStyle()
                                    .bigText(body))
                            .setAutoCancel(true)
                            .setContentIntent(pending);
            manager.notify(771002, builder.build());
        } catch (Throwable ignored) {
        }
    }
}
