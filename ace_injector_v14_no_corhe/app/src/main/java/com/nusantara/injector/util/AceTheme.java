package com.nusantara.injector.util;

import vpn.aceinjector.by.toxicdeemodder.R;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.Window;

import androidx.appcompat.app.AppCompatDelegate;

import com.nusantara.injector.account.ThemeBars;
import com.nusantara.mdevz.config.Settings;

/**
 * Theme controls: System / Light / Dark for everyone; AMOLED black and the
 * accent colour are Premium. The accent drives the new ACE surfaces.
 */
public final class AceTheme {
    public static final int[] ACCENT_COLORS = {
            0xFF694CFF, // original ACE accent (Default)
            0xFFF5B93A, // gold
            0xFF5B8DEF, // blue
            0xFF3DDC84, // green
            0xFFFF6B6B, // red
            0xFFB18CFF, // purple
            0xFF4DD0E1, // cyan
    };
    public static final String[] ACCENT_NAMES = {"Default", "Gold", "Blue", "Green", "Red",
            "Purple", "Cyan"};

    private AceTheme() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
    }

    /** Resolves the saved mode ("system"|"on"|"off") to an AppCompatDelegate mode. */
    public static int nightMode(Context c) {
        String mode = new Settings(c).getModoNoturno();
        if ("on".equals(mode)) return AppCompatDelegate.MODE_NIGHT_YES;
        if ("off".equals(mode)) return AppCompatDelegate.MODE_NIGHT_NO;
        return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }

    public static void applyNightMode(Context c) {
        AppCompatDelegate.setDefaultNightMode(nightMode(c));
    }

    /** True when the AMOLED black overlay is on (Premium). */
    public static boolean isAmoled(Context c) {
        return com.nusantara.injector.account.AccountManager.isPremium(c)
                && p(c).getBoolean("theme_amoled", false);
    }

    public static void setAmoled(Context c, boolean on) {
        p(c).edit().putBoolean("theme_amoled", on).apply();
        CloudSyncManager.pushDebounced(c, "amoled");
    }

    public static void setAccent(Context c, int index) {
        p(c).edit().putInt("theme_accent_index", index)
                .putBoolean("accent_user_chosen", true)
                .putString("theme_accent_value", index == 0 ? "default" : String.valueOf(index))
                .apply();
        CloudSyncManager.pushDebounced(c, "accent");
    }

    /** Premium accent colour for ACE surfaces. */
    public static int accent(Context c) {
        if (!com.nusantara.injector.account.AccountManager.isPremium(c)) return ACCENT_COLORS[0];
        int index = accentIndex(c);
        return ACCENT_COLORS[Math.max(0, Math.min(ACCENT_COLORS.length - 1, index))];
    }

    private static int accentIndex(Context c) {
        SharedPreferences prefs = p(c);
        int index = prefs.getInt("theme_accent_index", 0);
        if (!prefs.getBoolean("accent_user_chosen", false)) {
            // Before Default was added, index 0 was implicit gold and the
            // remaining entries were shifted one position to the left.
            if (index == 0) {
                prefs.edit().putString("theme_accent_value", "default").apply();
            } else if (index <= 5) {
                index += 1;
                prefs.edit().putInt("theme_accent_index", index)
                        .putString("theme_accent_value", String.valueOf(index)).apply();
            }
        }
        return Math.max(0, Math.min(ACCENT_COLORS.length - 1, index));
    }

    /** Overlay style per accent index. Every choice — including the default
     *  gold — has an overlay, so picking an accent always visibly retints the
     *  app (toolbar, status bar, controls) with ONE consistent colour. */
    private static final int[] ACCENT_STYLES = {
            0,
            R.style.AccentGold,
            R.style.AccentBlue,
            R.style.AccentGreen,
            R.style.AccentRed,
            R.style.AccentPurple,
            R.style.AccentCyan,
    };

    /** Applies the accent + AMOLED overlays to a theme before setContentView. */
    public static void applyOverlays(Activity activity) {
        try {
            // accent (Premium): retint the whole app via an overlay style
            if (com.nusantara.injector.account.AccountManager.isPremium(activity)) {
                int index = accentIndex(activity);
                if (index >= 0 && index < ACCENT_STYLES.length
                        && ACCENT_STYLES[index] != 0) {
                    activity.getTheme().applyStyle(ACCENT_STYLES[index], true);
                }
            }
            if (isAmoled(activity)) {
                activity.getTheme().applyStyle(R.style.AmoledOverlay, true);
            }
        } catch (Throwable ignored) {
        }
    }
}
