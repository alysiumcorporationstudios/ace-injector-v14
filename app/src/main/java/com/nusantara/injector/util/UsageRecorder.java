package com.nusantara.injector.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.net.TrafficStats;

import com.nusantara.injector.account.AccountManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Records VPN data usage for everyone (free users build history too):
 * TrafficStats deltas every 30 seconds while connected and a final settle on
 * disconnect. Premium members also sync the last 7 days to Supabase.
 * Also fires the Settings → Data alerts warnings at 80% and 100%.
 */
public final class UsageRecorder {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long TICK_MS = 30_000L;

    private static boolean initialized;
    private static boolean recording;
    private static long rx0, tx0;
    private static long startedAt;
    private static String currentServerId = "";
    private static String lastAlertKey = "";

    private UsageRecorder() {}

    /** Registers the state listener once (call from MainApp.onCreate). */
    public static synchronized void init(Context context) {
        if (initialized) return;
        initialized = true;
        final Context app = context.getApplicationContext();
        com.nusantara.mdevz.logger.SkStatus.addStateListener(
                new com.nusantara.mdevz.logger.SkStatus.StateListener() {
                    @Override
                    public void updateState(String state, String msg, int localizedResId,
                            com.nusantara.mdevz.logger.ConnectionStatus level,
                            android.content.Intent intent) {
                        onState(app, state);
                    }
                });
    }

    /** Keeps the recording tied to the applied server (called by ServerList.apply). */
    public static void setServerId(String serverId) {
        currentServerId = serverId == null ? "" : serverId;
    }

    public static synchronized void onState(Context app, String state) {
        String s = com.nusantara.mdevz.logger.SkStatus.SSH_CONECTADO;
        String stopping = com.nusantara.mdevz.logger.SkStatus.SSH_PARANDO;
        String disconnected = com.nusantara.mdevz.logger.SkStatus.SSH_DESCONECTADO;
        if (s.equals(state) && !recording) {
            recording = true;
            rx0 = uidRx();
            tx0 = uidTx();
            startedAt = System.currentTimeMillis();
            app.getSharedPreferences("ace_features", Context.MODE_PRIVATE)
                    .edit().putBoolean("was_connected", true).apply();
            tick(app);
        } else if ((stopping.equals(state) || disconnected.equals(state)) && recording) {
            settle(app);
            recording = false;
            MAIN.removeCallbacksAndMessages(null);
            app.getSharedPreferences("ace_features", Context.MODE_PRIVATE)
                    .edit().putBoolean("was_connected", false).apply();
            syncIfPremium(app);
            checkAlerts(app);
        }
    }

    /** Called when the app goes to background (MainActivity.onPause etc.). */
    public static void onBackground(Context app) {
        if (recording) {
            settle(app);
            syncIfPremium(app);
        }
    }

    private static void tick(final Context app) {
        MAIN.postDelayed(() -> {
            if (!recording) return;
            settle(app);
            checkAlerts(app);
            tick(app);
        }, TICK_MS);
    }

    /** Adds the delta since the last settle into the store. */
    private static void settle(Context app) {
        long rx = uidRx() - rx0;
        long tx = uidTx() - tx0;
        rx0 = uidRx();
        tx0 = uidTx();
        if (rx <= 0 && tx <= 0) return;
        UsageStore.get(app).addDelta(rx, tx, 0, currentServerId, false);
    }

    /**
     * ACE: cumulative byte sources. For the V2Ray tunnel type the Xray core's
     * own counters (via TrafficMonitor's core source / AceStatsHub) are the
     * truth — TrafficStats.getUidRxBytes never moves for the Go core's sockets
     * on some devices. Every other tunnel type falls back to TrafficStats and
     * behaves exactly as before.
     */
    private static long uidRx() {
        return com.nusantara.injector.util.TrafficMonitor.cumulativeDown();
    }

    private static long uidTx() {
        return com.nusantara.injector.util.TrafficMonitor.cumulativeUp();
    }

    // ---------------- data alerts (premium) ----------------

    private static void checkAlerts(Context app) {
        if (!AccountManager.isPremium(app)) return;
        SharedPreferences p = app.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
        int dailyMb = p.getInt("data_alert_daily_mb", 0);
        int monthlyGb = p.getInt("data_alert_monthly_gb", 0);
        String today = UsageStore.today();
        String month = today.substring(0, 7);

        if (dailyMb > 0) {
            long[] t = UsageStore.get(app).totals(today, today);
            long usedMb = (t[0] + t[1]) / 1048576L;
            fire(app, "d" + today + "_80", usedMb * 100 / dailyMb >= 80,
                    "Daily data alert", usedMb + " MB of your " + dailyMb + " MB daily limit used");
            fire(app, "d" + today + "_100", usedMb >= dailyMb,
                    "Daily limit reached", "You've used " + usedMb + " MB today");
        }
        if (monthlyGb > 0) {
            long[] t = UsageStore.get(app).totals(month + "-01", month + "-31");
            long usedMb = (t[0] + t[1]) / 1048576L;
            fire(app, "m" + month + "_80", usedMb * 100 / (monthlyGb * 1024L) >= 80,
                    "Monthly data alert", usedMb + " MB of your " + monthlyGb + " GB monthly limit used");
            fire(app, "m" + month + "_100", usedMb >= monthlyGb * 1024L,
                    "Monthly limit reached", "You've used " + usedMb + " MB this month");
        }
    }

    private static void fire(Context app, String key, boolean hit, String title, String body) {
        if (!hit) return;
        SharedPreferences p = app.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
        if (key.equals(p.getString("last_alert", ""))) return;
        p.edit().putString("last_alert", key).apply();
        LiveNotifications.post(app, title, body, null);
    }

    // ---------------- premium cloud sync ----------------

    /** Pushes the last 7 days for premium members; silent for everyone else. */
    public static void syncIfPremium(Context app) {
        if (!AccountManager.isPremium(app) || !AccountManager.isAuthenticated(app)) return;
        if (!NetState.isOnline(app)) return;
        final Context ctx = app.getApplicationContext();
        new Thread(() -> {
            try {
                String deviceId = DeviceRegistry.deviceId(ctx);
                JSONArray rows = UsageStore.get(ctx).cloudRows(deviceId);
                if (rows.length() == 0) return;
                AceApi.upsert("/rest/v1/usage_daily?on_conflict=user_id,device_id,day",
                        rows.toString(), "resolution=merge-duplicates", ctx);
            } catch (Throwable ignored) {
                // offline or table not migrated yet; retried on the next disconnect
            }
        }, "usage-sync").start();
    }

    /** Pulls all-device rows for premium members (DataUsageActivity). */
    public static void pullCloud(Context ctx, AceApi.Callback callback) {
        AceApi.getAsync(ctx, "/rest/v1/usage_daily?select=device_id,day,rx_bytes,tx_bytes,"
                + "seconds,connections&order=day.desc&limit=400", callback);
    }
}
