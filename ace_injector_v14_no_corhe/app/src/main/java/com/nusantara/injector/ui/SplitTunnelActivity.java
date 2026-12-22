package com.nusantara.injector.ui;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.CloudSyncManager;
import com.nusantara.injector.util.FontSetting;
import com.nusantara.mdevz.config.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.nusantara.injector.util.AceUi;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * SPLIT TUNNELING (Premium): app picker with search and app icons, two modes
 * ("selected apps bypass VPN" / "only selected apps use VPN"). Saves to the
 * tunnel's existing filter keys (filterApps / filterAppsList /
 * filterBypassMode), excludes this app itself and prompts to reconnect.
 */
public class SplitTunnelActivity extends com.nusantara.injector.activities.BaseActivity {

    private int mode = 0; // 0 = bypass, 1 = only selected
    private final Set<String> selected = new HashSet<>();
    private LinearLayout appList;
    private TextView count;
    private List<AppInfo> apps = new ArrayList<>();
    private String query = "";

    private static class AppInfo {
        String label, packageName;
        Drawable icon;
    }

    @SuppressLint("SdCardPath")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FontSetting.apply(this);
        ThemeBars.apply(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(AceUi.bg(this));
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(20);
        header.setPadding(pad, pad, pad, dp(6));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = text("‹", 22, AceUi.txt(this), true);
        back.setBackgroundResource(R.drawable.tok_chip_bg);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(v -> finish());

        TextView title = text(getString(R.string.split_title), 18, AceUi.txt(this), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = dp(12);
        title.setLayoutParams(tl);
        header.addView(title);

        // mode selector
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.VERTICAL);
        modeRow.setBackgroundResource(R.drawable.tok_card);
        modeRow.setPadding(pad, dp(12), pad, dp(12));
        root.addView(modeRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final TextView modeBypass = modeBtn(R.string.split_mode_bypass);
        final TextView modeOnly = modeBtn(R.string.split_mode_only);
        LinearLayout modeBtnRow = new LinearLayout(this);
        modeBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        modeBtnRow.addView(modeBypass, half());
        modeBtnRow.addView(modeOnly, half());
        modeRow.addView(modeBtnRow);

        Settings config = new Settings(this);
        mode = config.getPrefsPrivate().getBoolean("filterBypassMode", false) ? 0 : 1;
        // NOTE: filterBypassMode=true means "selected apps are excluded (bypass)"
        updateModeButtons(modeBypass, modeOnly);

        String saved = config.getPrefsPrivate().getString("filterAppsList", "");
        for (String p : saved.split("\n")) {
            if (!p.trim().isEmpty()) selected.add(p.trim());
        }

        // search
        EditText search = new EditText(this);
        search.setHint(R.string.split_search_hint);
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.tok_input);
        search.setTextColor(AceUi.txt(this));
        search.setHintTextColor(AceUi.mut(this));
        search.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        slp.topMargin = dp(10);
        search.setLayoutParams(slp);
        modeRow.addView(search);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString().toLowerCase(java.util.Locale.US);
                renderApps();
            }
        });

        count = text("", 12, AceUi.accent(this), true);
        count.setPadding(0, dp(8), 0, 0);
        modeRow.addView(count);

        // app list
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        appList = new LinearLayout(this);
        appList.setOrientation(LinearLayout.VERTICAL);
        appList.setPadding(pad, dp(4), pad, dp(100));
        scroll.addView(appList, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        loadApps();
        renderApps();

        // save button
        android.widget.Button save = new android.widget.Button(this);
        save.setText(R.string.split_saved);
        save.setAllCaps(false);
        save.setTextColor(AceUi.onAccent(this));
        save.setBackgroundResource(R.drawable.bg_ace_button);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        root.addView(save, flp);
        save.setOnClickListener(v -> persist());
    }

    private LinearLayout.LayoutParams half() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(6);
        return lp;
    }

    private TextView modeBtn(int label) {
        TextView b = text(getString(label), 12.5f, AceUi.mut(this), true);
        b.setBackgroundResource(R.drawable.tok_chip_bg);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), dp(12), dp(10), dp(12));
        return b;
    }

    private void updateModeButtons(TextView bypass, TextView only) {
        bypass.setAlpha(mode == 0 ? 1f : 0.55f);
        only.setAlpha(mode == 1 ? 1f : 0.55f);
        bypass.setTextColor(mode == 0 ? AceUi.accent(this) : AceUi.mut(this));
        only.setTextColor(mode == 1 ? AceUi.accent(this) : AceUi.mut(this));
        bypass.setOnClickListener(v -> {
            mode = 0;
            updateModeButtons(bypass, only);
        });
        only.setOnClickListener(v -> {
            mode = 1;
            updateModeButtons(bypass, only);
        });
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        List<AppInfo> result = new ArrayList<>();
        try {
            List<ApplicationInfo> installed = pm.getInstalledApplications(0);
            for (ApplicationInfo info : installed) {
                if (pm.getLaunchIntentForPackage(info.packageName) == null) continue;
                if (getPackageName().equals(info.packageName)) continue; // exclude self
                AppInfo a = new AppInfo();
                a.packageName = info.packageName;
                a.label = String.valueOf(info.loadLabel(pm));
                a.icon = info.loadIcon(pm);
                result.add(a);
            }
        } catch (Throwable ignored) {
        }
        Collections.sort(result, (x, y) -> x.label.compareToIgnoreCase(y.label));
        apps = result;
    }

    private void renderApps() {
        appList.removeAllViews();
        int shown = 0;
        for (final AppInfo app : apps) {
            if (!query.isEmpty() && !app.label.toLowerCase(java.util.Locale.US).contains(query)
                    && !app.packageName.contains(query)) {
                continue;
            }
            shown++;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.tok_card);
            int pad = dp(12);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
            lp.topMargin = dp(8);
            row.setLayoutParams(lp);

            ImageView icon = new ImageView(this);
            icon.setImageDrawable(app.icon);
            row.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
            ((LinearLayout.LayoutParams) icon.getLayoutParams()).rightMargin = dp(12);

            TextView label = text(app.label, 14, AceUi.txt(this), false);
            label.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(label);

            boolean on = selected.contains(app.packageName);
            TextView check = text(on ? "✓" : "", 16, AceUi.success(this), true);
            check.setBackgroundResource(R.drawable.tok_chip_bg);
            check.setGravity(Gravity.CENTER);
            row.addView(check, new LinearLayout.LayoutParams(dp(30), dp(30)));

            row.setOnClickListener(v -> {
                if (selected.contains(app.packageName)) {
                    selected.remove(app.packageName);
                    check.setText("");
                } else {
                    selected.add(app.packageName);
                    check.setText("✓");
                }
                count.setText(getString(R.string.split_selected_count, selected.size()));
            });
            appList.addView(row);
        }
        if (shown == 0) {
            appList.addView(text("No apps match", 13, AceUi.mut(this), false));
        }
        count.setText(getString(R.string.split_selected_count, selected.size()));
    }

    /** Persists to the tunnel's existing filter keys and prompts to reconnect. */
    private void persist() {
        Settings config = new Settings(this);
        StringBuilder list = new StringBuilder();
        for (String p : selected) {
            if (list.length() > 0) list.append('\n');
            list.append(p);
        }
        config.getPrefsPrivate().edit()
                .putBoolean("filterApps", !selected.isEmpty())
                .putBoolean("filterBypassMode", mode == 0)
                .putString("filterAppsList", list.toString())
                .apply();
        CloudSyncManager.pushDebounced(this, "split");
        Toast.makeText(this, R.string.split_saved, Toast.LENGTH_LONG).show();
        promptReconnect();
    }

    private void promptReconnect() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.split_prompt_reconnect)
                .setPositiveButton(android.R.string.ok, (d, w) -> finish())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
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
