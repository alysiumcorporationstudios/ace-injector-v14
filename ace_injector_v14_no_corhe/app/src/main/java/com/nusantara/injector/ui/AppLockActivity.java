package com.nusantara.injector.ui;

import com.nusantara.injector.util.AceUi;

import vpn.aceinjector.by.toxicdeemodder.R;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.AppLockManager;
import com.nusantara.injector.util.CloudSyncManager;
import com.nusantara.injector.util.FontSetting;

/**
 * APP LOCK (Premium): biometric unlock (device-credential fallback) when
 * returning to the app after 10 seconds away, plus a switch that hides app
 * content in the recents preview (FLAG_SECURE, takes effect after restart).
 */
public class AppLockActivity extends com.nusantara.injector.activities.BaseActivity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FontSetting.apply(this);
        ThemeBars.apply(this);
        android.content.SharedPreferences prefs =
                getSharedPreferences("ace_features", MODE_PRIVATE);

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

        TextView title = text(getString(R.string.set_app_lock_title), 18, AceUi.txt(this), true);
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

        // biometric switch
        LinearLayout lockRow = new LinearLayout(this);
        lockRow.setOrientation(LinearLayout.HORIZONTAL);
        lockRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView lockLabel = text(getString(R.string.set_app_lock_title), 15, AceUi.txt(this), true);
        lockLabel.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lockRow.addView(lockLabel);
        Switch lockSwitch = new Switch(this);
        lockSwitch.setChecked(AppLockManager.enabled(this));
        lockSwitch.getTrackDrawable().setTintList(android.content.res.ColorStateList
                .valueOf(lockSwitch.isChecked() ? AceUi.success(this)
                        : AceUi.strk(this)));
        lockRow.addView(lockSwitch);
        card.addView(lockRow);

        TextView lockHint = text(getString(R.string.lock_no_credentials)
                + " — the app re-locks after 10 seconds in the background.",
                12, AceUi.mut(this), false);
        lockHint.setPadding(0, dp(6), 0, 0);
        card.addView(lockHint);

        lockSwitch.setOnCheckedChangeListener((btn, on) -> {
            if (on && !hasScreenLock()) {
                btn.setChecked(false);
                Toast.makeText(this, R.string.lock_no_credentials, Toast.LENGTH_LONG).show();
                return;
            }
            AppLockManager.setEnabled(this, on);
            CloudSyncManager.pushDebounced(this, "app_lock");
        });

        // hide in recents
        LinearLayout hideRow = new LinearLayout(this);
        hideRow.setOrientation(LinearLayout.HORIZONTAL);
        hideRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(20);
        hideRow.setLayoutParams(hlp);
        TextView hideLabel = text(getString(R.string.set_hide_recents_title), 15, AceUi.txt(this), true);
        hideLabel.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hideRow.addView(hideLabel);
        Switch hideSwitch = new Switch(this);
        hideSwitch.setChecked(prefs.getBoolean("hide_recents", false));
        hideSwitch.getTrackDrawable().setTintList(android.content.res.ColorStateList
                .valueOf(hideSwitch.isChecked() ? AceUi.success(this)
                        : AceUi.strk(this)));
        hideRow.addView(hideSwitch);
        card.addView(hideRow);

        TextView hideHint = text(getString(R.string.set_hide_recents_summary)
                + " — takes effect the next time the app starts.",
                12, AceUi.mut(this), false);
        hideHint.setPadding(0, dp(6), 0, 0);
        card.addView(hideHint);

        hideSwitch.setOnCheckedChangeListener((btn, on) -> {
            prefs.edit().putBoolean("hide_recents", on).apply();
            CloudSyncManager.pushDebounced(this, "hide_recents");
        });
    }

    private boolean hasScreenLock() {
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager)
                    getSystemService(KEYGUARD_SERVICE);
            return km != null && km.isKeyguardSecure();
        } catch (Throwable e) {
            return false;
        }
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
