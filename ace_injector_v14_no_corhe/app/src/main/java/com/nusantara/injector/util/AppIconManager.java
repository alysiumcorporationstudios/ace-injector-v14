package com.nusantara.injector.util;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumGate;

import vpn.aceinjector.by.toxicdeemodder.R;

/** Premium launcher-icon changer: one enabled activity-alias at a time. */
public final class AppIconManager {
    private static final String PREFS = "ace_features";
    private static final String KEY = "app_icon";
    private static final String PKG = "com.nusantara.injector.";

    private static final String[] IDS = {"default", "purple", "green", "blue"};
    private static final String[] LABELS = {"Original", "Purple", "Green", "Blue"};
    private static final String[] ALIASES = {"IconDefault", "IconPurple", "IconGreen", "IconBlue"};
    private static final int[] DRAWABLES = {R.drawable.ic_nusantara, R.drawable.ic_launcher_purple,
            R.drawable.ic_launcher_green, R.drawable.ic_launcher_blue};

    private AppIconManager() {
    }

    public static int current(Context c) {
        String id = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "default");
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 0;
    }

    public static String currentLabel(Context c) {
        return LABELS[current(c)];
    }

    /** Enables the chosen alias first, then disables the others. */
    public static void apply(Context c, int index) {
        PackageManager pm = c.getPackageManager();
        for (int i = 0; i < ALIASES.length; i++) {
            if (i == index) {
                pm.setComponentEnabledSetting(new ComponentName(c.getPackageName(), PKG + ALIASES[i]),
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            }
        }
        for (int i = 0; i < ALIASES.length; i++) {
            if (i != index) {
                pm.setComponentEnabledSetting(new ComponentName(c.getPackageName(), PKG + ALIASES[i]),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            }
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, IDS[index]).apply();
    }

    /** Called on app start: a user whose premium ended goes back to the original icon. */
    public static void enforce(Context c) {
        try {
            if (current(c) != 0 && !AccountManager.isPremium(c)) apply(c, 0);
        } catch (Throwable ignored) {
        }
    }

    public static void showPicker(final Activity a, final Runnable onChanged) {
        if (!AccountManager.isPremium(a)) {
            PremiumGate.showPaywall(a, "App icon changer");
            return;
        }
        final float d = a.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * d);
        root.setPadding(pad, pad, pad, (int) (6 * d));
        TextView hint = new TextView(a);
        hint.setText("Pick how Ace Injector looks on your home screen. Some launchers take a "
                + "few seconds to refresh.");
        hint.setTextSize(12);
        hint.setPadding(0, 0, 0, (int) (12 * d));
        root.addView(hint);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        root.addView(row, new LinearLayout.LayoutParams(-1, -2));

        final AlertDialog[] ref = new AlertDialog[1];
        int cur = current(a);
        for (int i = 0; i < IDS.length; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding((int) (4 * d), (int) (8 * d), (int) (4 * d), (int) (8 * d));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(14 * d);
            if (i == cur) bg.setStroke((int) (2 * d), 0xFF04D000);
            else bg.setStroke((int) d, 0x33888888);
            cell.setBackground(bg);
            ImageView iv = new ImageView(a);
            iv.setImageResource(DRAWABLES[i]);
            cell.addView(iv, new LinearLayout.LayoutParams((int) (52 * d), (int) (52 * d)));
            TextView t = new TextView(a);
            t.setText(LABELS[i]);
            t.setTextSize(11);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, (int) (4 * d), 0, 0);
            cell.addView(t);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins((int) (3 * d), 0, (int) (3 * d), 0);
            row.addView(cell, lp);
            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    apply(a, idx);
                    android.widget.Toast.makeText(a, "Icon changed to " + LABELS[idx],
                            android.widget.Toast.LENGTH_SHORT).show();
                    if (ref[0] != null) ref[0].dismiss();
                    if (onChanged != null) onChanged.run();
                }
            });
        }
        ref[0] = new AlertDialog.Builder(a, R.style.AppAlertDialog)
                .setTitle("App icon").setView(root).setNegativeButton("Close", null).show();
    }
}
