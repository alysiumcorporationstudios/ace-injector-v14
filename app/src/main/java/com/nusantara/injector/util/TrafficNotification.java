package com.nusantara.injector.util;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import vpn.aceinjector.pro.by.toxicdeemodder.MainActivity;
import vpn.aceinjector.pro.by.toxicdeemodder.R;

/**
 * Live "Data In / Data Out" notification.
 *
 * - Shown only while the tunnel is verified-connected; removed on disconnect.
 * - Updated once per second from a Handler on the main looper (the VPN service
 *   keeps the process alive, so no AlarmManager / background scheduling is
 *   involved — this is deliberately the same lightweight mechanism the home
 *   screen counter uses).
 * - Reads the exact same session counters as the home screen
 *   ({@link TrafficMonitor}), so both displays always agree.
 * - Uses the framework Notification.Builder exactly like MainService does
 *   (the bundled support-lib 25.4.0 has no channel-aware NotificationCompat).
 * - Never throws: on Android 13+ without the POST_NOTIFICATIONS permission the
 *   notification is silently skipped and the app keeps working.
 */
public final class TrafficNotification {

    private static final String CHANNEL_ID = "ace_traffic_channel";
    private static final int NOTIFICATION_ID = 20261;

    private static final long UPDATE_INTERVAL_MS = 1000;

    private static boolean showing = false;
    private static Handler handler;
    private static Runnable tick;
    private static long lastRx, lastTx, lastTime;
    private static String lastDownSpeed = "0 B/s";
    private static String lastUpSpeed = "0 B/s";

    private TrafficNotification() {
    }

    /** Shows the notification and starts the 1-second refresh loop. */
    public static synchronized void show(Context ctx) {
        try {
            final Context app = ctx.getApplicationContext();
            if (showing) {
                return; // already running
            }

            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm =
                        (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                    NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                            app.getString(R.string.traffic_notification_channel),
                            NotificationManager.IMPORTANCE_LOW);
                    ch.setDescription(app.getString(R.string.traffic_notification_channel_desc));
                    ch.setShowBadge(false);
                    nm.createNotificationChannel(ch);
                }
            }

            TrafficMonitor.beginSession();
            lastRx = TrafficMonitor.sessionDownTotal();
            lastTx = TrafficMonitor.sessionUpTotal();
            lastTime = System.currentTimeMillis();
            lastDownSpeed = TrafficMonitor.format(0) + "/s";
            lastUpSpeed = TrafficMonitor.format(0) + "/s";

            post(app, build(app));

            showing = true;
            handler = new Handler(Looper.getMainLooper());
            tick = new Runnable() {
                @Override
                public void run() {
                    if (!showing) {
                        return;
                    }
                    try {
                        long down = TrafficMonitor.sessionDownTotal();
                        long up = TrafficMonitor.sessionUpTotal();
                        long now = System.currentTimeMillis();
                        long dt = Math.max(1, now - lastTime);

                        long dSpeed = Math.max(0, (down - lastRx) * 1000 / dt);
                        long uSpeed = Math.max(0, (up - lastTx) * 1000 / dt);
                        lastDownSpeed = TrafficMonitor.format(dSpeed) + "/s";
                        lastUpSpeed = TrafficMonitor.format(uSpeed) + "/s";

                        post(app, build(app));

                        lastRx = down;
                        lastTx = up;
                        lastTime = now;
                    } catch (Throwable ignored) {
                        // never kill the tunnel from a UI refresh
                    }
                    if (showing && handler != null) {
                        handler.postDelayed(this, UPDATE_INTERVAL_MS);
                    }
                }
            };
            handler.postDelayed(tick, UPDATE_INTERVAL_MS);
        } catch (Throwable ignored) {
            showing = false;
        }
    }

    /** Removes the notification and stops the refresh loop. */
    public static synchronized void hide() {
        showing = false;
        try {
            if (handler != null && tick != null) {
                handler.removeCallbacks(tick);
            }
        } catch (Throwable ignored) {
        }
        handler = null;
        tick = null;
        try {
            Context app = MainAppHolder.app();
            if (app != null) {
                NotificationManager nm =
                        (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    nm.cancel(NOTIFICATION_ID);
                }
            }
        } catch (Throwable ignored) {
            // app context may be gone during shutdown
        }
    }

    /** True while the live notification is on screen. */
    public static synchronized boolean isShowing() {
        return showing;
    }

    // ------------------------------------------------------------------

    private static Notification build(Context app) {
        long down = TrafficMonitor.sessionDownTotal();
        long up = TrafficMonitor.sessionUpTotal();

        String oneLine = "\u2193 " + TrafficMonitor.format(down) + " (" + lastDownSpeed
                + ")   \u2191 " + TrafficMonitor.format(up) + " (" + lastUpSpeed + ")";

        Intent open = new Intent(app, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent contentIntent = PendingIntent.getActivity(app, 0, open, piFlags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(app, CHANNEL_ID);
        } else {
            b = new Notification.Builder(app);
            b.setPriority(Notification.PRIORITY_LOW);
        }

        b.setSmallIcon(R.drawable.ic_nusantara)
                .setContentTitle(app.getString(R.string.traffic_notification_title))
                .setContentText(oneLine)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_PROGRESS);

        String detail = app.getString(R.string.traffic_notification_in) + " \u2193 "
                + TrafficMonitor.format(down) + " (" + lastDownSpeed + ")\n"
                + app.getString(R.string.traffic_notification_out) + " \u2191 "
                + TrafficMonitor.format(up) + " (" + lastUpSpeed + ")";
        b.setStyle(new Notification.BigTextStyle().bigText(oneLine + "\n" + detail));

        return b.build();
    }

    private static void post(Context app, Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && app.checkSelfPermission(
                            "android.permission.POST_NOTIFICATIONS")
                            != PackageManager.PERMISSION_GRANTED) {
                return; // permission not granted — home screen still shows stats
            }
            NotificationManager nm =
                    (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIFICATION_ID, n);
            }
        } catch (Throwable ignored) {
            // notifications must never break the tunnel
        }
    }

    /** Small holder so hide() can cancel without a caller-supplied context. */
    private static final class MainAppHolder {
        static Context app() {
            try {
                return com.nusantara.injector.MainApp.getApp();
            } catch (Throwable t) {
                return null;
            }
        }
    }
}
