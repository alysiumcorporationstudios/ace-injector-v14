package com.nusantara.injector.activities;

import androidx.appcompat.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.appcompat.widget.Toolbar;
import androidx.appcompat.app.AppCompatActivity;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.nusantara.injector.util.BootReceiver;
import com.nusantara.injector.util.StatsReporter;
import com.nusantara.injector.account.AccountActivity;
import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumActivity;
import com.nusantara.mdevz.util.securepreferences.SecurePreferences;
import com.nusantara.mdevz.util.securepreferences.model.SecurityConfig;

import java.io.File;

import com.nusantara.injector.util.AceColors;
import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Advanced settings: storage, config reset, battery and background behaviour.
 * Built programmatically so it never depends on layout resources.
 */
public class AdvancedActivity extends BaseActivity {

    private static final String PREF_RUN_BG = "run_in_background";
    private static final SecurityConfig CFG = new SecurityConfig.Builder("fubgf777gf6").build();

    private float d;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        d = getResources().getDisplayMetrics().density;
        setTitle("Advanced Settings");

        setContentView(R.layout.activity_advanced);

        Toolbar mToolbar = (Toolbar) findViewById(R.id.toolbar_main);
        setSupportActionBar(mToolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Advanced Settings");
        }

        LinearLayout body = (LinearLayout) findViewById(R.id.advanced_content);
        int pad = (int) (14 * d);
        body.setPadding(pad, pad, pad, pad);

        LinearLayout account = section(body, "Account");
        account.addView(row("Account & plan", "View your profile, premium status, and redeem access codes",
                false, v -> startActivity(new Intent(AdvancedActivity.this, AccountActivity.class))));

        buildStatsSection(section(body, "Anonymous usage"));

        LinearLayout storage = section(body, "Storage");
        storage.addView(row("Clear app cache", "Temporary files only - nothing you configured is removed",
                false, v -> clearCache()));
        storage.addView(row("Reset imported config", "Wipes the imported server/host/UUID settings, keeps app preferences",
                false, v -> confirmResetConfig()));

        LinearLayout tunnel = section(body, "Tunnel controls");
        tunnel.addView(row("App filters and tunnel options",
                "Choose apps to include or exclude from the VPN; changes apply on the next connection",
                true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!AccountManager.isPremium(AdvancedActivity.this)) {
                            com.nusantara.injector.account.PremiumGate.showPaywall(
                                    AdvancedActivity.this, "App filters & tunnel options");
                            return;
                        }
                        Intent intent = new Intent(AdvancedActivity.this, ConfigGeralActivity.class);
                        intent.setAction(ConfigGeralActivity.OPEN_SETTINGS_ADVANCED);
                        startActivity(intent);
                    }
                }));

        LinearLayout perf = section(body, "Performance");
        perf.addView(row(batteryTitle(), "Stop Android from killing the tunnel in the background",
                false, v -> requestIgnoreBattery()));
        perf.addView(switchRow("Run in background",
                "Auto-restart the tunnel after a reboot or an app update",
                isBootReceiverEnabled(), (button, checked) -> setRunInBackground(checked)));

        LinearLayout system = section(body, "System");
        system.addView(row("Open app system settings", "Permissions, notifications and data usage",
                false, v -> {
                    try {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    } catch (Throwable t) {
                        Toast.makeText(AdvancedActivity.this, "Not available on this device",
                                Toast.LENGTH_SHORT).show();
                    }
                }));
    }

    private void buildStatsSection(LinearLayout card) {
        card.addView(switchRow("Share anonymous usage stats",
                "On by default. Helps fix connection problems and improve the app.",
                StatsReporter.isEnabled(this),
                (button, checked) -> StatsReporter.setEnabled(AdvancedActivity.this, checked)));
        final TextView info = new TextView(this);
        info.setTextSize(12);
        info.setTextColor(getResources().getColor(R.color.on_surface_muted));
        info.setPadding((int) (16 * d), 0, (int) (16 * d), (int) (4 * d));
        card.addView(info);
        card.addView(row("Send collected data now", "Upload waiting events immediately",
                false, v -> {
            int before = StatsReporter.pendingCount(this);
            if (before == 0) {
                Toast.makeText(this, "Nothing waiting to send", Toast.LENGTH_SHORT).show();
                return;
            }
            info.setText("Sending " + before + " events...");
            StatsReporter.flushNow(this, (b, a) -> {
                refreshStats(info);
                if (a == 0) {
                    info.setText(b + " events sent. Queue is empty.");
                } else {
                    info.setText(a + " of " + b + " still queued. It needs data and a reachable server, tap again when online.");
                }
            });
        }));
        refreshStats(info);
    }

    private void refreshStats(final TextView info) {
        int n = StatsReporter.pendingCount(this);
        info.setText(n > 0
                ? n + " events waiting. They also upload automatically after a connection."
                : "Nothing waiting. Events upload automatically once a connection is up.");
    }

    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }

    // ------------------------------------------------------------------ UI

    /** A rounded card with a small caps header, like the Appearance screen. */
    private LinearLayout section(LinearLayout body, String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getResources().getColor(R.color.surface));
        bg.setCornerRadius(20 * d);
        card.setBackground(bg);
        card.setPadding(0, (int) (6 * d), 0, (int) (8 * d));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, (int) (12 * d));
        card.setLayoutParams(lp);

        TextView t = new TextView(this);
        t.setText(title.toUpperCase());
        t.setTextSize(12);
        t.setTypeface(null, Typeface.BOLD);
        t.setLetterSpacing(0.08f);
        t.setTextColor(getResources().getColor(R.color.on_surface_muted));
        t.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (4 * d));
        card.addView(t);
        body.addView(card);
        return card;
    }

    private void ripple(View v) {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            v.setForeground(androidx.core.content.ContextCompat.getDrawable(this, tv.resourceId));
        }
    }

    /** Premium rows carry a gold star badge instead of a text tag. */
    private LinearLayout row(String title, String subtitle, boolean premium,
                             View.OnClickListener click) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(getResources().getColor(R.color.on_surface));
        titleRow.addView(t, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (premium) {
            android.widget.ImageView star = new android.widget.ImageView(this);
            android.graphics.drawable.Drawable badge = androidx.core.content.ContextCompat
                    .getDrawable(this, R.drawable.ic_premium_badge);
            if (badge != null) {
                star.setImageDrawable(badge);
                titleRow.addView(star, new LinearLayout.LayoutParams(
                        (int) (16 * d), (int) (16 * d)));
            }
        }
        box.addView(titleRow);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(13);
        s.setTextColor(getResources().getColor(R.color.on_surface_muted));
        s.setPadding(0, (int) (2 * d), 0, 0);
        box.addView(s);

        box.setClickable(true);
        box.setFocusable(true);
        ripple(box);
        box.setOnClickListener(click);
        return box;
    }

    private LinearLayout switchRow(String title, String subtitle, boolean checked,
                                   final CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(getResources().getColor(R.color.on_surface));
        texts.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(13);
        s.setTextColor(getResources().getColor(R.color.on_surface_muted));
        s.setPadding(0, (int) (2 * d), 0, 0);
        texts.addView(s);
        box.addView(texts);

        final androidx.appcompat.widget.SwitchCompat sw = (androidx.appcompat.widget.SwitchCompat)
                getLayoutInflater().inflate(R.layout.pref_widget_switch, box, false);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(listener);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = (int) (12 * d);
        box.addView(sw, slp);

        box.setClickable(true);
        box.setFocusable(true);
        ripple(box);
        box.setOnClickListener(v -> sw.toggle());
        return box;
    }

    // ------------------------------------------------------------------ actions

    private void clearCache() {
        long freed = 0;
        try {
            File cache = getCacheDir();
            freed += wipe(cache);
            if (Build.VERSION.SDK_INT >= 21) {
                freed += wipe(getCodeCacheDir());
            }
            freed += wipe(getExternalCacheDir());
        } catch (Throwable ignored) {
        }
        Toast.makeText(this, "Cache cleared (" + (freed / 1024) + " KB freed)",
                Toast.LENGTH_LONG).show();
    }

    private static long wipe(File dir) {
        if (dir == null || !dir.exists()) return 0;
        long total = 0;
        File[] children = dir.listFiles();
        if (children == null) return 0;
        for (File f : children) {
            total += f.isDirectory() ? wipe(f) : f.length();
            try {
                f.delete();
            } catch (Throwable ignored) {
            }
        }
        return total;
    }

    private void confirmResetConfig() {
        new AlertDialog.Builder(this)
                .setTitle("Reset imported config?")
                .setMessage("This removes the imported server, port, UUID/password and method "
                        + "settings. App preferences such as theme and DNS options are kept.")
                .setPositiveButton("Reset", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        resetConfigOnly();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void resetConfigOnly() {
        try {
            SecurePreferences sp = SecurePreferences.getInstance(this, "SecureData", CFG);
            sp.edit().clear().commit();
            Toast.makeText(this, "Imported config cleared", Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Couldn't reset the config: " + t.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private String batteryTitle() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (Build.VERSION.SDK_INT >= 23 && pm != null
                    && pm.isIgnoringBatteryOptimizations(getPackageName())) {
                return "Battery optimization: allowed";
            }
        } catch (Throwable ignored) {
        }
        return "Allow background battery use";
    }

    private void requestIgnoreBattery() {
        if (Build.VERSION.SDK_INT < 23) {
            Toast.makeText(this, "Not needed on this Android version", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable t2) {
                Toast.makeText(this, "Open Battery settings manually", Toast.LENGTH_LONG).show();
            }
        }
    }

    private boolean isBootReceiverEnabled() {
        try {
            int state = getPackageManager().getComponentEnabledSetting(
                    new ComponentName(this, BootReceiver.class));
            return state != android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        } catch (Throwable t) {
            return true;
        }
    }

    private void setRunInBackground(boolean enabled) {
        try {
            getSharedPreferences("ace_advanced", MODE_PRIVATE).edit()
                    .putBoolean(PREF_RUN_BG, enabled).commit();
        } catch (Throwable ignored) {
        }
        try {
            getPackageManager().setComponentEnabledSetting(
                    new ComponentName(this, BootReceiver.class),
                    enabled
                            ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP);
            Toast.makeText(this, enabled ? "Tunnel will restart in the background"
                    : "Background auto-restart disabled", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Couldn't change that setting", Toast.LENGTH_SHORT).show();
        }
    }
}
