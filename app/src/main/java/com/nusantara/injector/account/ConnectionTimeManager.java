package com.nusantara.injector.account;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.TunnelManagerHelper;

/**
 * Free users receive three hours total; time is consumed only during verified
 * tunnel sessions. Reward ads stack extra hours on top, so the balance can grow
 * past the base limit. Premium users are never timed.
 */
public final class ConnectionTimeManager {
    private static final String PREFS = "ace_connection_time";
    private static final String REMAINING = "remaining_ms";
    private static final String STARTED = "session_started_ms";
    public static final long FREE_LIMIT_MS = 30L * 60L * 1000L;
    public static final long HOUR_MS = 60L * 60L * 1000L;
    /** Low-time warning thresholds (once per balance, reset when time is added). */
    private static final long WARN_15_MS = 5L * 60L * 1000L;
    private static final long WARN_5_MS = 60L * 1000L;
    private static final String WARNED_15 = "warned_15";
    private static final String WARNED_5 = "warned_5";
    private static final String WARNED_0 = "warned_0";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRY_CHECK = new Runnable() {
        @Override public void run() {
            Context app = com.nusantara.injector.MainApp.getApp();
            if (app != null) enforceExpiry(app);
        }
    };
    private ConnectionTimeManager() {}
    private static SharedPreferences p(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** Settles elapsed time and returns what is left (Long.MAX_VALUE for premium). */
    private static boolean gamingUnlimited(Context c) {
        try {
            if (!vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.gamingFreeUnlimited()) return false;
            return c.getSharedPreferences(
                    vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences.PREFS_NAME,
                    Context.MODE_PRIVATE)
                    .getBoolean("gaming_mode", false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static synchronized long remaining(Context c) {
        if (AccountManager.isPremium(c) || gamingUnlimited(c)) return Long.MAX_VALUE;
        long left = p(c).getLong(REMAINING, freeLimitMs()), start = p(c).getLong(STARTED, 0L);
        if (start > 0) {
            left = Math.max(0L, left - (System.currentTimeMillis() - start));
            p(c).edit().putLong(REMAINING, left).putLong(STARTED, System.currentTimeMillis()).apply();
        }
        checkWarnings(c, left);
        return left;
    }

    /**
     * One-shot low-balance alerts: 15 minutes, 5 minutes and "time's up".
     * Flags reset whenever the balance climbs back above 15 minutes.
     */
    private static void checkWarnings(Context c, long left) {
        SharedPreferences sp = p(c);
        if (left > WARN_15_MS) {
            if (sp.getBoolean(WARNED_15, false) || sp.getBoolean(WARNED_5, false)
                    || sp.getBoolean(WARNED_0, false)) {
                sp.edit().remove(WARNED_15).remove(WARNED_5).remove(WARNED_0).apply();
            }
            return;
        }
        if (left <= 0L) {
            if (!sp.getBoolean(WARNED_0, false)) {
                sp.edit().putBoolean(WARNED_0, true).apply();
                com.nusantara.injector.util.LiveNotifications.postTimeAlert(c,
                        "Free time finished",
                        "Your free connection time is used up. Watch a video to add "
                                + vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.formatMinutes(rewardMinutes())
                                + " or go premium for unlimited.");
            }
            return;
        }
        if (left <= WARN_5_MS) {
            if (!sp.getBoolean(WARNED_5, false)) {
                sp.edit().putBoolean(WARNED_5, true).apply();
                com.nusantara.injector.util.LiveNotifications.postTimeAlert(c,
                        "1 minute of free time left",
                        "Your free connection time is almost finished. Watch an ad to add "
                                + vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.formatMinutes(rewardMinutes())
                                + ".");
            }
            return;
        }
        if (left <= WARN_15_MS && !sp.getBoolean(WARNED_15, false)) {
            sp.edit().putBoolean(WARNED_15, true).apply();
            com.nusantara.injector.util.LiveNotifications.postTimeAlert(c,
                    "5 minutes of free time left",
                    "Your free connection time is running low. Premium removes the limit.");
        }
    }

    public static synchronized boolean canConnect(Context c) {
        return AccountManager.isPremium(c) || gamingUnlimited(c) || remaining(c) > 0;
    }

    public static synchronized void onState(Context c, String state) {
        if (AccountManager.isPremium(c) || gamingUnlimited(c)) return;
        if (SkStatus.SSH_CONECTADO.equals(state)) {
            if (p(c).getLong(STARTED, 0L) == 0L) {
                p(c).edit().putLong(STARTED, System.currentTimeMillis()).apply();
                scheduleExpiryCheck(c);
            }
        } else if (SkStatus.SSH_PARANDO.equals(state)) {
            MAIN.removeCallbacks(EXPIRY_CHECK);
            remaining(c);
            p(c).edit().putLong(STARTED, 0L).apply();
        }
    }

    /** Schedules a check the moment the free balance is predicted to run out mid-session. */
    private static void scheduleExpiryCheck(Context c) {
        MAIN.removeCallbacks(EXPIRY_CHECK);
        long left = remaining(c);
        if (left <= 0L) return;
        MAIN.postDelayed(EXPIRY_CHECK, left + 1000L);
    }

    /** Stops an active free session when the balance reaches zero. */
    public static synchronized void enforceExpiry(Context c) {
        if (AccountManager.isPremium(c) || gamingUnlimited(c)) return;
        if (p(c).getLong(STARTED, 0L) == 0L) return;
        if (!SkStatus.isTunnelActive()) return;
        if (remaining(c) <= 0L) {
            p(c).edit().putLong(STARTED, 0L).putLong(REMAINING, 0L).apply();
            try { TunnelManagerHelper.stopSocksHttp(c); } catch (Throwable ignored) { }
        } else {
            scheduleExpiryCheck(c);
        }
    }

    /**
     * Reward: one extra hour (60 minutes), stacked on top of the current balance.
     * The caller guarantees a reward ad was actually watched.
     */
    public static synchronized void addHour(Context c) {
        addMinutes(c, rewardMinutes());
    }

    /** Sets the remaining free-time balance. Used by the first-install welcome gift. */
    public static synchronized void setRemainingMs(Context c, long remainingMs) {
        if (AccountManager.isPremium(c)) return;
        p(c).edit().putLong(REMAINING, Math.max(0L, remainingMs)).apply();
    }

    private static long freeLimitMs() {
        try {
            return vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.freeStartMs();
        } catch (Throwable ignored) {
            return FREE_LIMIT_MS;
        }
    }

    private static int rewardMinutes() {
        try {
            return vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.rewardMinutes();
        } catch (Throwable ignored) {
            return 60;
        }
    }

    /**
     * Credits an arbitrary number of minutes without triggering low-time warnings.
     * Used for normal rewarded ads (+60m) and the network-unavailable fallback (+30m).
     */
    public static synchronized void addMinutes(Context c, int minutes) {
        if (AccountManager.isPremium(c) || gamingUnlimited(c) || minutes <= 0) return;
        // settle without checkWarnings: crediting time must not fire a low-time alert
        long left = p(c).getLong(REMAINING, freeLimitMs()), start = p(c).getLong(STARTED, 0L);
        if (start > 0) {
            left = Math.max(0L, left - (System.currentTimeMillis() - start));
        }
        if (left <= 0L) left = 0L;
        long addMs = minutes * 60L * 1000L;
        p(c).edit().putLong(REMAINING, left + addMs)
                .putLong(STARTED, start == 0L ? 0L : System.currentTimeMillis())
                .remove(WARNED_0).remove(WARNED_5).remove(WARNED_15).apply();
        // keep the consumed-time accounting consistent while a session is running
        if (p(c).getLong(STARTED, 0L) > 0L) scheduleExpiryCheck(c);
    }

    public static String label(Context c) {
        if (AccountManager.isPremium(c)) return "Unlimited";
        long s = remaining(c) / 1000L;
        if (s <= 0L) return "No time left";
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        if (h > 0) return h + "h " + m + "m left";
        if (m > 0) return m + "m left";
        return sec + "s left";
    }
}
