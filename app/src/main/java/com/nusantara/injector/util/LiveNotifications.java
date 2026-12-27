package com.nusantara.injector.util;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.preference.PreferenceManager;

import vpn.aceinjector.pro.by.toxicdeemodder.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;

/**
 * Server-driven notifications without Firebase.
 *
 * The owner publishes a row in the ads table with placement=notification; this
 * poller (15 minute job) turns new rows into system notifications, so users are
 * reached without opening the app.
 */
public final class LiveNotifications {

    public static final String CHANNEL_ID = "ace_events";
    public static final String TIME_CHANNEL_ID = "ace_time";
    public static final String CHANNEL_UPDATES = "ace_updates";
    public static final String CHANNEL_ACCOUNT = "ace_account";
    public static final String CHANNEL_SERVERS = "ace_servers";
    public static final String CHANNEL_OFFERS = "ace_offers";
    public static final String CHANNEL_KILL_SWITCH = "ace_kill_switch";
    public static final String CHANNEL_SCHEDULES = "ace_schedules";
    public static final String CHANNEL_COMMUNITY = "ace_community";
    private static final String SEEN_KEY = "notify_seen_ids";
    private static final int MAX_SEEN = 120;

    private LiveNotifications() {
    }

    public static boolean enabled(Context context) {
        if (context == null) {
            return false;
        }
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean("live_notifications", true);
    }

    /** Returns how many notifications were posted. */
    public static int poll(Context context) {
        if (context == null || !enabled(context)) {
            return 0;
        }
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (prefs.getBoolean("battery_saver", false)) {
            return 0;
        }

        int posted = 0;
        HttpURLConnection connection = null;
        try {
            String query = "/rest/v1/ads?select=id,title,body,url&placement=eq.notification"
                    + "&active=eq.true&order=sort_order.asc&limit=5";
            URL url = new URL(StatsReporter.SUPABASE_URL + query);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestProperty("apikey", StatsReporter.SUPABASE_KEY);
            connection.setRequestProperty("Accept", "application/json");
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);

            InputStream in = connection.getInputStream();
            StringBuilder text = new StringBuilder();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                text.append(line);
            }
            reader.close();

            JSONArray rows = new JSONArray(text.toString());
            Set<String> seen = new HashSet<>(prefs.getStringSet(SEEN_KEY, new HashSet<String>()));
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                String id = row.optString("id", "");
                String title = row.optString("title", "");
                String body = row.optString("body", "");
                String link = row.optString("url", "");
                if (id.isEmpty() || seen.contains(id)) {
                    continue;
                }
                if (title.isEmpty() && body.isEmpty()) {
                    continue;
                }
                post(context, title.isEmpty() ? "ACE Injector" : title, body, link);
                seen.add(id);
                posted++;
            }
            if (posted > 0) {
                while (seen.size() > MAX_SEEN) {
                    String first = seen.iterator().next();
                    seen.remove(first);
                }
                prefs.edit().putStringSet(SEEN_KEY, seen).apply();
            }
        } catch (Throwable ignored) {
            // Offline or the table has no notification rows yet; nothing to do.
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
        return posted;
    }

    /** POST_NOTIFICATIONS gate: notifications silently no-op without it on Android 13+. */
    private static boolean canPost(Context context) {
        return Build.VERSION.SDK_INT < 33
                || context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Posts an announcement to a named channel, opening the given activity (or a link). */
    public static boolean postTo(Context context, String channelId, String title, String body,
                                 String link, Class<?> target) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || !canPost(context)) {
            return false;
        }
        final String baseChannel = channelId;
        channelId = NotifSound.ensureChannel(context, manager, baseChannel,
                channelLabel(baseChannel), NotificationManager.IMPORTANCE_DEFAULT,
                "ACE Injector " + channelLabel(baseChannel));

        android.content.Intent open;
        if (link != null && link.startsWith("https://")) {
            open = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
        } else {
            open = new android.content.Intent(context,
                    target == null ? vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class : target);
            if (link != null && link.startsWith("aceinjector://community")) {
                open.putExtra("ace_open_route", "community");
            }
        }
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pending = PendingIntent.getActivity(
                context, (int) (System.currentTimeMillis() % 100000), open, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSound(NotifSound.currentUri(context))
                .setSmallIcon(R.drawable.ic_nusantara)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pending);
        manager.notify((int) (System.currentTimeMillis() % 100000), builder.build());
        return true;
    }

    private static String channelLabel(String id) {
        if (CHANNEL_ACCOUNT.equals(id)) return "Account";
        if (CHANNEL_SERVERS.equals(id)) return "Servers";
        if (CHANNEL_OFFERS.equals(id)) return "Offers";
        if (CHANNEL_UPDATES.equals(id)) return "Updates";
        if (CHANNEL_KILL_SWITCH.equals(id)) return "Kill switch";
        if (CHANNEL_SCHEDULES.equals(id)) return "Schedules";
        if (CHANNEL_COMMUNITY.equals(id)) return "Community";
        return "ACE Injector news";
    }

    /**
     * Posts an announcement. Returns false when the notification could not be
     * shown (notification permission denied on Android 13+), so callers can
     * tell the user why "nothing happened".
     */
    public static boolean post(Context context, String title, String body, String link) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || !canPost(context)) {
            return false;
        }
        final String newsChannel = NotifSound.ensureChannel(context, manager, CHANNEL_ID,
                "ACE Injector news", NotificationManager.IMPORTANCE_DEFAULT,
                "Announcements from ACE Injector");

        Intent open;
        if (link != null && link.startsWith("http")) {
            open = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
        } else {
            open = new Intent(context, vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class);
        }
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pending = PendingIntent.getActivity(
                context, (int) (System.currentTimeMillis() % 10000), open, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, newsChannel)
                .setSound(NotifSound.currentUri(context))
                .setSmallIcon(R.drawable.ic_nusantara)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pending);
        manager.notify((int) (System.currentTimeMillis() % 100000), builder.build());
        return true;
    }

    /**
     * Free-time countdown alerts (15 min / 5 min / time's up) on their own
     * channel; tapping opens the app so the user can watch a reward ad.
     */
    public static boolean postTimeAlert(Context context, String title, String body) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || !canPost(context)) {
            return false;
        }
        final String timeChannel = NotifSound.ensureChannel(context, manager, TIME_CHANNEL_ID,
                "Connection time alerts", NotificationManager.IMPORTANCE_HIGH,
                "Warnings when the free connection time is almost finished");

        Intent open = new Intent(context, vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pending = PendingIntent.getActivity(
                context, (int) (System.currentTimeMillis() % 10000), open, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, timeChannel)
                .setSound(NotifSound.currentUri(context))
                .setSmallIcon(R.drawable.ic_nusantara)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pending);
        manager.notify(900001, builder.build());
        return true;
    }
}
