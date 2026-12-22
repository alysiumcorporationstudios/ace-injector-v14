package com.nusantara.injector.util;

import android.content.Context;

import androidx.appcompat.app.AppCompatActivity;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Premium app-font switcher. The chosen font is applied per activity by
 * overlaying a fontFamily style onto the current theme, so every screen keeps
 * its day/night theme and only the typeface changes.
 */
public final class FontSetting {
    private static final String PREFS = "ace_fonts";
    private static final String KEY = "app_font";

    private FontSetting() {}

    /** Applies the saved font onto the activity theme. Call before setContentView. */
    public static void apply(AppCompatActivity activity) {
        try {
            int style = styleFor(current(activity));
            if (style != 0) {
                activity.getTheme().applyStyle(style, true);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Saved font value: "" = default, or one of the res/font names. */
    public static String current(Context context) {
        try {
            return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY, "");
        } catch (Throwable t) {
            return "";
        }
    }

    public static void set(Context context, String value) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY, value == null ? "" : value).commit();
        } catch (Throwable ignored) {
        }
    }

    private static int styleFor(String font) {
        if ("poppins".equals(font)) return R.style.FontPoppins;
        if ("montserrat".equals(font)) return R.style.FontMontserrat;
        if ("ubuntu".equals(font)) return R.style.FontUbuntu;
        if ("merriweather".equals(font)) return R.style.FontMerriweather;
        if ("quicksand".equals(font)) return R.style.FontQuicksand;
        if ("comicneue".equals(font)) return R.style.FontComicNeue;
        return 0;
    }
}
