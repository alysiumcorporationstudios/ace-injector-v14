package com.nusantara.injector.util;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.TunnelManagerHelper;

/**
 * KILL SWITCH (Premium): when the tunnel drops unexpectedly, keep blocking
 * until it reconnects — a persistent "traffic blocked" notification with a
 * Turn off action is shown and the tunnel auto-reconnects (up to 6 attempts).
 * A link to Android's Always-on VPN + "Block connections without VPN" is
 * offered in Settings for full system-level protection.
 */
public final class KillSwitchManager {

    public static final String ACTION_TURN_OFF = "com.nusantara.injector.KILL_SWITCH_OFF";
    private static final int NOTIF_ID = 424242;
    private static final int MAX_RETRY = 6;

    private static boolean initialized;
    private static boolean blocking;
    private static boolean userStop;
    private static int retries;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private KillSwitchManager() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) {
        return p(c).getBoolean("kill_switch", false);
    }

    public static void setEnabled(Context c, boolean on) {
        p(c).edit().putBoolean("kill_switch", on).apply();
        if (!on) {
            stopBlocking(c);
        }
    }

    /** Registers the state listener once (call from MainApp.onCreate). */
    public static synchronized void init(Context context) {
        if (initialized) return;
        initialized = true;
        final Context app = context.getApplicationContext();
        final BroadcastReceiver turnOff = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                setEnabled(ctx, false);
                hideNotification(ctx);
            }
        };
        // Android 14 (targetSdk 34) requires an export flag for runtime
        // receivers of non-system broadcasts; without it this throws and
        // crashes the app at startup.
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(turnOff, new IntentFilter(ACTION_TURN_OFF),
                        Context.RECEIVER_NOT_EXPORTED);
            } else {
                app.registerReceiver(turnOff, new IntentFilter(ACTION_TURN_OFF));
            }
        } catch (Throwable ignored) {
        }

        SkStatus.addStateListener(new SkStatus.StateListener() {
            @Override
            public void updateState(String state, String msg, int localizedResId,
                    com.nusantara.mdevz.logger.ConnectionStatus level, Intent intent) {
                try {
                    onState(app, state);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /** MainActivity calls this when the user taps DISCONNECT. */
    public static synchronized void markUserStop() {
        userStop = true;
    }

    private static void onState(final Context app, String state) {
        if (!enabled(app) || !AccountManager.isPremium(app)) return;
        if (SkStatus.SSH_CONECTADO.equals(state)) {
            // reconnected: end the blockade
            stopBlocking(app);
            retries = 0;
            userStop = false;
        } else if (SkStatus.SSH_PARANDO.equals(state)) {
            MAIN.postDelayed(() -> {
                if (userStop || SkStatus.isTunnelActive()) {
                    userStop = false;
                    return;
                }
                startBlocking(app);
                retryConnect(app);
            }, 800L);
        }
    }

    private static void startBlocking(Context app) {
        if (blocking) return;
        blocking = true;
        showNotification(app);
    }

    private static void stopBlocking(Context app) {
        blocking = false;
        MAIN.removeCallbacksAndMessages(null);
        hideNotification(app);
    }

    private static void retryConnect(final Context app) {
        if (!blocking) return;
        if (retries >= MAX_RETRY) {
            return; // stays blocked until the user reconnects or turns the switch off
        }
        retries++;
        MAIN.postDelayed(() -> {
            if (!blocking || SkStatus.isTunnelActive()) return;
            try {
                TunnelManagerHelper.startSocksHttp(app);
            } catch (Throwable ignored) {
            }
            retryConnect(app);
        }, 4000L);
    }

    private static void showNotification(Context app) {
        NotificationManagerCompat mgr = new NotificationManagerCompat(app);
        if (!mgr.canPost()) return;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            android.app.NotificationChannel channel = new android.app.NotificationChannel(
                    LiveNotifications.CHANNEL_KILL_SWITCH, "Kill switch",
                    android.app.NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Kill switch status");
            android.app.NotificationManager nm = (android.app.NotificationManager) app
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(channel);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;

        Intent off = new Intent(ACTION_TURN_OFF);
        PendingIntent offPending = PendingIntent.getBroadcast(app, 11, off, flags);

        androidx.core.app.NotificationCompat.Builder b =
                new androidx.core.app.NotificationCompat.Builder(app,
                        LiveNotifications.CHANNEL_KILL_SWITCH)
                        .setSmallIcon(vpn.aceinjector.pro.by.toxicdeemodder.R.drawable.ic_nusantara)
                        .setContentTitle(app.getString(vpn.aceinjector.pro.by.toxicdeemodder.R.string.ks_active_title))
                        .setContentText(app.getString(vpn.aceinjector.pro.by.toxicdeemodder.R.string.ks_active_body))
                        .setOngoing(true)
                        .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                        .addAction(0,
                                app.getString(vpn.aceinjector.pro.by.toxicdeemodder.R.string.ks_turn_off),
                                offPending);
        try {
            androidx.core.app.NotificationManagerCompat.from(app).notify(NOTIF_ID, b.build());
        } catch (Throwable ignored) {
        }
    }

    private static void hideNotification(Context app) {
        try {
            androidx.core.app.NotificationManagerCompat.from(app).cancel(NOTIF_ID);
        } catch (Throwable ignored) {
        }
    }

    private static final class NotificationManagerCompat {
        private final Context c;
        NotificationManagerCompat(Context c) { this.c = c; }
        boolean canPost() {
            return android.os.Build.VERSION.SDK_INT < 33
                    || c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }
    }
}
