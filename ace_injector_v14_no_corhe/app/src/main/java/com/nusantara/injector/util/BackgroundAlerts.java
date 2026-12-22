package com.nusantara.injector.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;

import androidx.appcompat.app.AlertDialog;

/**
 * Makes sure background notifications can actually reach the user:
 * 1) re-asks for POST_NOTIFICATIONS (Android 13+) at most every 3 days,
 * 2) once, on phones with aggressive battery savers, explains how to allow
 *    background activity for this app.
 */
public final class BackgroundAlerts {

    private static final String PREFS = "ace_features";
    private static final String K_LAST_PERM_ASK = "notif_perm_last_ask";
    private static final String K_BATTERY_HINT = "battery_hint_shown";
    private static final long THREE_DAYS = 3L * 24 * 60 * 60 * 1000;

    private BackgroundAlerts() {
    }

    public static void ensure(final Activity a) {
        if (a == null || a.isFinishing()) return;
        SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        if (Build.VERSION.SDK_INT >= 33
                && a.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != PackageManager.PERMISSION_GRANTED) {
            long last = p.getLong(K_LAST_PERM_ASK, 0L);
            if (System.currentTimeMillis() - last > THREE_DAYS) {
                p.edit().putLong(K_LAST_PERM_ASK, System.currentTimeMillis()).apply();
                try {
                    a.requestPermissions(
                            new String[] { "android.permission.POST_NOTIFICATIONS" }, 101);
                } catch (Throwable ignored) {
                }
            }
            return; // one dialog at a time
        }

        if (!p.getBoolean(K_BATTERY_HINT, false) && aggressiveVendor() && !ignoringBattery(a)) {
            p.edit().putBoolean(K_BATTERY_HINT, true).apply();
            try {
                new AlertDialog.Builder(a)
                        .setTitle("Get alerts when the app is closed")
                        .setMessage("Your phone may stop ACE Injector in the background. "
                                + "To receive new server and account alerts, open App info > "
                                + "Battery and choose \"No restrictions\" (or allow background activity).")
                        .setPositiveButton("Open settings", (d, w) -> {
                            try {
                                a.startActivity(new Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:" + a.getPackageName())));
                            } catch (Throwable ignored) {
                            }
                        })
                        .setNegativeButton("Later", null)
                        .show();
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean aggressiveVendor() {
        String m = (Build.MANUFACTURER == null ? "" : Build.MANUFACTURER).toLowerCase();
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")
                || m.contains("oppo") || m.contains("realme") || m.contains("oneplus")
                || m.contains("vivo") || m.contains("huawei") || m.contains("honor")
                || m.contains("samsung") || m.contains("tecno") || m.contains("infinix");
    }

    private static boolean ignoringBattery(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
                return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
