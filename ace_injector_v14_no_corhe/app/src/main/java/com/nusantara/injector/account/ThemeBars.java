package com.nusantara.injector.account;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * Edge-to-edge system bars for the new ACE screens (and the account screens).
 * Both bars are transparent; the window content is inset by the real
 * system-bar sizes so nothing hides under them. Icon appearance follows the
 * ACTIVE in-app theme (Light = dark icons, Dark = light icons), read from the
 * resources configuration — AppCompatDelegate.setDefaultNightMode updates it
 * for the in-app Light / Dark / System setting, so the PHONE's dark mode on
 * its own never decides the colours here.
 */
public final class ThemeBars {
    private ThemeBars() {}

    public static void apply(Activity activity) {
        Window w = activity.getWindow();
        // transparent bars; the window background (?attr/bg) shows through
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        WindowCompat.setDecorFitsSystemWindows(w, false);

        boolean light = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO;
        try {
            WindowInsetsControllerCompat c =
                    WindowCompat.getInsetsController(w, w.getDecorView());
            c.setAppearanceLightStatusBars(light);
            c.setAppearanceLightNavigationBars(light);
        } catch (Throwable t) {
            // fallback below API 23: keep the plain (light-icon) appearance
            View decor = w.getDecorView();
            int flags = decor.getSystemUiVisibility();
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            decor.setSystemUiVisibility(flags);
        }

        // inset the window content by the real bar sizes so the first row and
        // the last item stay clear of the transparent bars
        View content = activity.findViewById(android.R.id.content);
        if (content instanceof ViewGroup) {
            final ViewGroup root = (ViewGroup) content;
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                androidx.core.graphics.Insets bars =
                        androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets, v)
                                .getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
                v.setPadding(0, bars.top, 0, bars.bottom);
                return insets;
            });
            root.post(root::requestApplyInsets);
        }
    }
}
