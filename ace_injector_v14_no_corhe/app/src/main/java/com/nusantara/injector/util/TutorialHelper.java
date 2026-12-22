package com.nusantara.injector.util;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.preference.PreferenceManager;
import android.view.Window;
import android.widget.Button;
import android.widget.TextView;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * TutorialHelper - Works with android.support lib 25.+ and SDK 34 / min 31 / Java 21
 * No AndroidX, no external library needed
 */
public class TutorialHelper {

    public static void show(final Activity act, final String prefKey, final String[] titles, final String[] descs) {
        // Check if already shown
        if (PreferenceManager.getDefaultSharedPreferences(act).getBoolean(prefKey, false)) {
            return;
        }
        // Wait for layout to be ready - prevents crash on app open
        act.findViewById(android.R.id.content).postDelayed(new Runnable() {
            @Override
            public void run() {
                showStep(act, prefKey, titles, descs, 0);
            }
        }, 800);
    }

    private static void showStep(final Activity act, final String prefKey, final String[] titles, final String[] descs, final int index) {
        if (index >= titles.length) {
            // Finish tutorial - save pref
            PreferenceManager.getDefaultSharedPreferences(act).edit().putBoolean(prefKey, true).apply();
            return;
        }

        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(R.layout.dialog_tutorial);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(AceColors.hex_cc000000));
            d.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT);
        }
        d.setCancelable(false);

        TextView tvTitle = d.findViewById(R.id.tvTutTitle);
        TextView tvDesc = d.findViewById(R.id.tvTutDesc);
        Button btnNext = d.findViewById(R.id.btnTutNext);
        Button btnSkip = d.findViewById(R.id.btnTutSkip);

        tvTitle.setText(titles[index]);
        tvDesc.setText(descs[index]);
        btnNext.setText(index == titles.length - 1 ? "GOT IT" : "NEXT");

        btnNext.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                d.dismiss();
                new Handler().postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        showStep(act, prefKey, titles, descs, index + 1);
                    }
                }, 300);
            }
        });

        btnSkip.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                d.dismiss();
                PreferenceManager.getDefaultSharedPreferences(act).edit().putBoolean(prefKey, true).apply();
            }
        });

        try {
            d.show();
        } catch (Exception e) {
            e.printStackTrace();
            PreferenceManager.getDefaultSharedPreferences(act).edit().putBoolean(prefKey, true).apply();
        }
    }
}
