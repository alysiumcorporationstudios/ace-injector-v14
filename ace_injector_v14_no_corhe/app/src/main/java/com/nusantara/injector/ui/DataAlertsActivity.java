package com.nusantara.injector.ui;

import com.nusantara.injector.util.AceUi;

import vpn.aceinjector.by.toxicdeemodder.R;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.CloudSyncManager;
import com.nusantara.injector.util.FontSetting;

/**
 * DATA ALERTS (Premium): daily (MB) and monthly (GB) limit sliders; warnings
 * fire at 80% and 100% of either limit (UsageRecorder.checkAlerts).
 */
public class DataAlertsActivity extends com.nusantara.injector.activities.BaseActivity {

    private android.content.SharedPreferences prefs;
    private TextView dailyValue, monthlyValue;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FontSetting.apply(this);
        ThemeBars.apply(this);
        prefs = getSharedPreferences("ace_features", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(AceUi.bg(this));
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(20);
        header.setPadding(pad, pad, pad, dp(10));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = text("‹", 22, AceUi.txt(this), true);
        back.setBackgroundResource(R.drawable.tok_chip_bg);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(v -> finish());

        TextView title = text(getString(R.string.set_data_alerts_title), 18, AceUi.txt(this), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = dp(12);
        title.setLayoutParams(tl);
        header.addView(title);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.tok_card);
        card.setPadding(pad, dp(16), pad, dp(16));
        root.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dailyValue = text(dailyLabel(prefs.getInt("data_alert_daily_mb", 0)), 15, AceUi.txt(this), true);
        card.addView(dailyValue);
        TextView dailyHint = text("Daily limit — 0 = off. You get a notification at 80% and 100%.",
                12, AceUi.mut(this), false);
        card.addView(dailyHint);
        SeekBar daily = slider(prefs.getInt("data_alert_daily_mb", 0), 2048, 128);
        daily.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                dailyValue.setText(dailyLabel(value));
            }

            @Override public void onStartTrackingTouch(SeekBar bar) { }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.edit().putInt("data_alert_daily_mb", bar.getProgress()).apply();
                CloudSyncManager.pushDebounced(DataAlertsActivity.this, "daily");
            }
        });
        card.addView(daily);

        monthlyValue = text(monthlyLabel(prefs.getInt("data_alert_monthly_gb", 0)), 15,
                AceUi.txt(this), true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(22);
        monthlyValue.setLayoutParams(mlp);
        card.addView(monthlyValue);
        TextView monthlyHint = text("Monthly limit — 0 = off.", 12, AceUi.mut(this), false);
        card.addView(monthlyHint);
        SeekBar monthly = slider(prefs.getInt("data_alert_monthly_gb", 0), 100, 5);
        monthly.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                monthlyValue.setText(monthlyLabel(value));
            }

            @Override public void onStartTrackingTouch(SeekBar bar) { }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.edit().putInt("data_alert_monthly_gb", bar.getProgress()).apply();
                CloudSyncManager.pushDebounced(DataAlertsActivity.this, "monthly");
            }
        });
        card.addView(monthly);
    }

    private SeekBar slider(int value, int max, int step) {
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(Math.min(max, value));
        bar.setKeyProgressIncrement(step);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        bar.setLayoutParams(lp);
        bar.getProgressDrawable().setTint(AceUi.accent(this));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(AceUi.accent(this)));
        return bar;
    }

    private String dailyLabel(int mb) {
        return mb == 0 ? "Daily limit: off" : "Daily limit: " + mb + " MB";
    }

    private String monthlyLabel(int gb) {
        return gb == 0 ? "Monthly limit: off" : "Monthly limit: " + gb + " GB";
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
