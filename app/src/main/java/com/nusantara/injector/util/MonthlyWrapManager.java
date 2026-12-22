package com.nusantara.injector.util;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumPaywall;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** Calendar-based Monthly Wrap consent, availability and notification state. */
public final class MonthlyWrapManager {
    private static final String PREFS = "ace_monthly_wrap";
    private static final String ENABLED = "enabled";
    private static final String CONSENT = "activity_consent";
    private static final String LAST_NOTICE = "last_notice_month";

    private MonthlyWrapManager() {}

    public static boolean enabled(Context c) {
        return prefs(c).getBoolean(ENABLED, false) && prefs(c).getBoolean(CONSENT, false);
    }

    public static boolean previousMonthAvailable(Context c) {
        Calendar now = Calendar.getInstance();
        now.add(Calendar.MONTH, -1);
        String month = new SimpleDateFormat("yyyy-MM", Locale.US).format(now.getTime());
        String from = month + "-01";
        Calendar end = (Calendar) now.clone();
        end.set(Calendar.DAY_OF_MONTH, end.getActualMaximum(Calendar.DAY_OF_MONTH));
        String to = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(end.getTime());
        return UsageStore.get(c).totalSeconds(from, to) > 0
                || UsageStore.get(c).sessionCount(from, to) > 0;
    }

    /** Called on app launch; never reports a month before its calendar end. */
    public static void maybeNotify(Context c) {
        if (!AccountManager.isPremium(c) || !enabled(c)) return;
        Calendar previous = Calendar.getInstance();
        previous.add(Calendar.MONTH, -1);
        String month = new SimpleDateFormat("yyyy-MM", Locale.US).format(previous.getTime());
        SharedPreferences p = prefs(c);
        if (month.equals(p.getString(LAST_NOTICE, "")) || !previousMonthAvailable(c)) return;
        p.edit().putString(LAST_NOTICE, month).apply();
        LiveNotifications.post(c, "Your Monthly Wrap is ready",
                "See your connection time, data usage and sessions from " + month + ".",
                null);
    }

    public static void requestEnable(final Activity a, final Runnable onComplete) {
        if (a == null) return;
        if (!AccountManager.isPremium(a)) {
            PremiumPaywall.show(a, "Monthly Wrap", null);
            return;
        }
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("Monthly Wrap privacy")
                .setMessage("ACE will use your on-device connection history to create a monthly summary. "
                        + "This includes connection time, sessions, and data totals. It does not collect "
                        + "hosts, usernames, passwords, browsing history, or GPS location.")
                .setNegativeButton("Not now", null)
                .setPositiveButton("Allow Monthly Wrap", (d, w) -> {
                    prefs(a).edit().putBoolean(CONSENT, true).putBoolean(ENABLED, true).apply();
                    if (onComplete != null) onComplete.run();
                }).show();
    }

    public static void setEnabled(Context c, boolean enabled) {
        prefs(c).edit().putBoolean(ENABLED, enabled).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
