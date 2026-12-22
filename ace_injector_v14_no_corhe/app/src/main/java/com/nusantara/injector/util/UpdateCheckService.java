package com.nusantara.injector.util;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class UpdateCheckService extends Service {

    private static final String VERSION_URL = "https://raw.githubusercontent.com/alysiumcorporationstudios/ACE-versions/main/version.json";
    private static final String TAG = "UpdateCheckService";
    private static final String CHANNEL_ID = "ace_update_channel";
    private static final int NOTIF_ID = 1001;
    private static final long INTERVAL_MS = 6 * 60 * 60 * 1000;

    // Same pref file and keys as VersionChecker
    private static final String PREF_NAME = "ace_update_prefs";
    private static final String KEY_PENDING = "update_pending";
    private static final String KEY_CODE = "pending_version_code";
    private static final String KEY_NAME = "pending_version_name";
    private static final String KEY_MSG = "pending_message";
    private static final String KEY_URL = "pending_apk_url";

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        checkInBackground();
        return START_NOT_STICKY;
    }

    private void checkInBackground() {
        new Thread(() -> {
            try {
                if (!isConnected()) {
                    return;
                }

                String urlWithCacheBuster = VERSION_URL + "?t=" + System.currentTimeMillis();
                URL url = new URL(urlWithCacheBuster);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                conn.setUseCaches(false);
                conn.setRequestProperty("Cache-Control", "no-cache");

                if (conn.getResponseCode() != 200) {
                    return;
                }

                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null)
                    sb.append(line);
                reader.close();

                JSONObject json = new JSONObject(sb.toString());
                int latestCode = json.getInt("versionCode");
                String latestName = json.getString("versionName");
                String message = json.optString("updateMessage", "New update available!");
                String apkUrl = json.getString("apkUrl");

                int currentCode = getCurrentVersionCode();

                if (latestCode > currentCode) {
                    // Save the force-update flag so the app forces it on next launch
                    savePending(latestCode, latestName, message, apkUrl);

                    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
                    int lastNotified = prefs.getInt("last_notified_version", 0);
                    if (latestCode != lastNotified) {
                        prefs.edit().putInt("last_notified_version", latestCode).apply();
                        showNotification(latestName, message, apkUrl);
                    }
                } else {
                    // Up to date, so clear the flag and any old notification
                    clearPending();
                    NotificationManager nm = (NotificationManager) getSystemService(
                            Context.NOTIFICATION_SERVICE);
                    if (nm != null)
                        nm.cancel(NOTIF_ID);
                }

            } catch (Exception e) {
                Log.e(TAG, "BG check failed", e);
            } finally {
                scheduleNext();
                stopSelf();
            }
        }).start();
    }

    private void savePending(int code, String name, String msg, String apkUrl) {
        getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PENDING, true)
                .putInt(KEY_CODE, code)
                .putString(KEY_NAME, name)
                .putString(KEY_MSG, msg)
                .putString(KEY_URL, apkUrl)
                .apply();
    }

    private void clearPending() {
        getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_PENDING)
                .remove(KEY_CODE)
                .remove(KEY_NAME)
                .remove(KEY_MSG)
                .remove(KEY_URL)
                .apply();
    }

    private void showNotification(String verName, String msg, String apkUrl) {
        createChannel();

        Intent updateIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl));
        updateIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pendingUpdate = PendingIntent.getActivity(this, 0, updateIntent,
                getPendingIntentFlag());

        Intent appIntent = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pendingApp;
        if (appIntent != null) {
            pendingApp = PendingIntent.getActivity(this, 1, appIntent, getPendingIntentFlag());
        } else {
            pendingApp = pendingUpdate;
        }

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }

        builder.setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("ACE Update v" + verName + " Available").setContentText(msg)
                .setStyle(new Notification.BigTextStyle().bigText(msg)).setAutoCancel(true)
                .setContentIntent(pendingApp)
                .setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE);

        builder.addAction(android.R.drawable.stat_sys_download_done, "UPDATE", pendingUpdate);

        NotificationManager nm = (NotificationManager) getSystemService(
                Context.NOTIFICATION_SERVICE);
        if (nm != null)
            nm.notify(NOTIF_ID, builder.build());
    }

    private static int getPendingIntentFlag() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        } else {
            return PendingIntent.FLAG_UPDATE_CURRENT;
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "App Updates",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Notifies when new version is available");
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null)
                nm.createNotificationChannel(channel);
        }
    }

    private int getCurrentVersionCode() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private boolean isConnected() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(
                Context.CONNECTIVITY_SERVICE);
        if (cm == null)
            return false;
        NetworkInfo info = cm.getActiveNetworkInfo();
        return info != null && info.isConnected();
    }

    // Inexact alarm: no SCHEDULE_EXACT_ALARM permission needed
    public static void schedule(Context context) {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            Intent i = new Intent(context, UpdateCheckService.class);
            PendingIntent pi = PendingIntent.getService(context, 0, i, getPendingIntentFlag());

            long next = SystemClock.elapsedRealtime() + INTERVAL_MS;
            if (am != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, next, pi);
                } else {
                    am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, next, pi);
                }
                Log.d(TAG, "Next check scheduled in 6 hours (inexact)");
            }
        } catch (Exception e) {
            Log.e(TAG, "Schedule failed", e);
            try {
                AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                Intent i = new Intent(context, UpdateCheckService.class);
                PendingIntent pi = PendingIntent.getService(context, 0, i, getPendingIntentFlag());
                if (am != null) {
                    am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                            SystemClock.elapsedRealtime() + INTERVAL_MS, pi);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void scheduleNext() {
        schedule(this);
    }

    public static void cancel(Context context) {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            Intent i = new Intent(context, UpdateCheckService.class);
            PendingIntent pi = PendingIntent.getService(context, 0, i, getPendingIntentFlag());
            if (am != null)
                am.cancel(pi);
        } catch (Exception ignored) {
        }
    }
}