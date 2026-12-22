package com.nusantara.injector.util;

import android.net.TrafficStats;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import java.util.Locale;

/**
 * Shows data used (in/out) and live speed while the VPN is connected.
 * The session baseline is static, so it survives Activity recreation.
 */
public class TrafficMonitor {

    /** Set by the app so idle (screen off) traffic is not counted as usage. */
    public static android.content.Context appContext;
    private static volatile boolean idlePaused = false;

    public static void setIdlePaused(boolean paused) {
        idlePaused = paused;
    }

    private static boolean shouldSkipIdle() {
        if (idlePaused) {
            return true;
        }
        android.content.Context context = appContext;
        if (context == null) {
            return false;
        }
        try {
            android.os.PowerManager power =
                    (android.os.PowerManager) context.getSystemService(android.content.Context.POWER_SERVICE);
            boolean screenOff = power != null && !power.isInteractive();
            boolean smart = androidx.preference.PreferenceManager
                    .getDefaultSharedPreferences(context)
                    .getBoolean("smart_data_saving", true);
            return screenOff && smart;
        } catch (Throwable ignored) {
            return false;
        }
    }


    public interface Listener {
        void onUpdate(String downTotal, String upTotal, String downSpeed, String upSpeed);
    }

    /**
     * ACE: pluggable cumulative byte source. For the V2Ray tunnel type the
     * session numbers come from the Xray core's own counters (AceStatsHub) —
     * TrafficStats.getUidRxBytes never moves for the Go core's sockets on
     * some devices, which kept the notification and home screen at 0 B.
     * Every other tunnel type leaves this null and keeps TrafficStats.
     */
    public interface CoreSource {
        long downTotal();
        long upTotal();
    }

    private static volatile CoreSource coreSource;

    /** Installs (or removes) the core-backed session source. */
    public static void setCoreSource(CoreSource source) {
        coreSource = source;
    }

    private static boolean sessionActive = false;
    private static long baseRx, baseTx;

    private static final int uid = Process.myUid();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Listener listener;

    private long lastRx, lastTx, lastTime;
    private boolean ticking = false;

    public TrafficMonitor(Listener listener) {
        this.listener = listener;
    }

    /**
     * Opens the shared byte-counting session (once per connect, no matter how
     * many UIs / notifications read it). The home screen and the live traffic
     * notification both display the numbers from this single baseline.
     */
    public static synchronized void beginSession() {
        if (!sessionActive) {
            baseRx = cumulativeDown();
            baseTx = cumulativeUp();
            sessionActive = true;
        }
    }

    /** Bytes received during the current session (0 when no session). */
    public static synchronized long sessionDownTotal() {
        return sessionActive ? Math.max(0, cumulativeDown() - baseRx) : 0;
    }

    /** Bytes sent during the current session (0 when no session). */
    public static synchronized long sessionUpTotal() {
        return sessionActive ? Math.max(0, cumulativeUp() - baseTx) : 0;
    }

    /** Cumulative downlink bytes since connect — core counters when active. */
    public static long cumulativeDown() {
        CoreSource s = coreSource;
        return s != null ? s.downTotal() : rx();
    }

    /** Cumulative uplink bytes since connect — core counters when active. */
    public static long cumulativeUp() {
        CoreSource s = coreSource;
        return s != null ? s.upTotal() : tx();
    }

    /** Ends the session and resets the shared counters. */
    public static synchronized void endSession() {
        sessionActive = false;
        baseRx = 0;
        baseTx = 0;
    }

    /** Call when the VPN becomes connected. Safe to call again after the Activity is recreated. */
    public void start() {
        beginSession();
        lastRx = rx();
        lastTx = tx();
        lastTime = System.currentTimeMillis();
        if (!ticking) {
            ticking = true;
            handler.post(tick);
        }
    }

    /** Call when the VPN disconnects. Ends the session and resets the counters. */
    public void stop() {
        endSession();
        detach();
        listener.onUpdate(format(0), format(0), format(0) + "/s", format(0) + "/s");
    }

    /** Call in onDestroy. Stops updating the UI but keeps the session running. */
    public void detach() {
        ticking = false;
        handler.removeCallbacks(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!ticking) return;

            long nowRx = cumulativeDown();
            long nowTx = cumulativeUp();
            long now = System.currentTimeMillis();
            long dt = Math.max(1, now - lastTime);

            // Smart data saving: while the screen is off the tunnel still keeps
            // itself alive, but those idle bytes are not counted as usage.
            if (shouldSkipIdle()) {
                baseRx += Math.max(0, nowRx - lastRx);
                baseTx += Math.max(0, nowTx - lastTx);
                lastRx = nowRx;
                lastTx = nowTx;
                lastTime = now;
                handler.postDelayed(this, 1000);
                return;
            }

            long downSpeed = Math.max(0, (nowRx - lastRx) * 1000 / dt);
            long upSpeed = Math.max(0, (nowTx - lastTx) * 1000 / dt);

            listener.onUpdate(
                    format(Math.max(0, nowRx - baseRx)),
                    format(Math.max(0, nowTx - baseTx)),
                    format(downSpeed) + "/s",
                    format(upSpeed) + "/s");

            lastRx = nowRx;
            lastTx = nowTx;
            lastTime = now;
            handler.postDelayed(this, 1000);
        }
    };

    private static long rx() {
        long v = TrafficStats.getUidRxBytes(uid);
        return v == TrafficStats.UNSUPPORTED ? TrafficStats.getTotalRxBytes() : v;
    }

    private static long tx() {
        long v = TrafficStats.getUidTxBytes(uid);
        return v == TrafficStats.UNSUPPORTED ? TrafficStats.getTotalTxBytes() : v;
    }

    public static String format(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }
}