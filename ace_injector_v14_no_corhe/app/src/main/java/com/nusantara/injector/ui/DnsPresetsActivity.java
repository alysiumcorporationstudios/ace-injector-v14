package com.nusantara.injector.ui;


import vpn.aceinjector.by.toxicdeemodder.R;
import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumPaywall;
import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.AceApi;
import com.nusantara.injector.util.AceUi;
import com.nusantara.injector.util.CloudSyncManager;
import com.nusantara.injector.util.FontSetting;
import com.nusantara.mdevz.config.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * DNS (Premium): presets from the dns_presets table (fast / adblock / privacy /
 * family kind icons), a "Server default" option and a validated custom field.
 * Applying writes the tunnel's dnsResolver1/2 prefs; reconnect activates.
 */
public class DnsPresetsActivity extends com.nusantara.injector.activities.BaseActivity {

    private LinearLayout rows;
    private EditText custom;
    private String currentDns;

    @SuppressLint("SetTextI18n")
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

        TextView title = text(getString(R.string.dns_title), 18, AceUi.txt(this), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = dp(12);
        title.setLayoutParams(tl);
        header.addView(title);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(pad, dp(6), pad, dp(24));
        scroll.addView(rows, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Settings config = new Settings(this);
        currentDns = config.getPrefsPrivate().getString("dnsResolver1", "8.8.8.8");

        // skeleton loaders
        for (int i = 0; i < 3; i++) {
            View s = new View(this);
            s.setBackgroundResource(R.drawable.tok_card);
            s.setAlpha(0.45f);
            AceUi.shimmer(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(70));
            lp.topMargin = dp(10);
            rows.addView(s, lp);
        }

        fetchPresets();

        // custom DNS
        LinearLayout customCard = card();
        TextView customTitle = text(getString(R.string.dns_custom_title), 14, AceUi.txt(this), true);
        customCard.addView(customTitle);
        custom = new EditText(this);
        custom.setHint(R.string.dns_custom_hint);
        custom.setSingleLine(true);
        custom.setBackgroundResource(R.drawable.tok_input);
        custom.setTextColor(AceUi.txt(this));
        custom.setHintTextColor(AceUi.mut(this));
        custom.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        clp.topMargin = dp(10);
        custom.setLayoutParams(clp);
        customCard.addView(custom);
        Button apply = new Button(this);
        apply.setText(R.string.referrals_apply);
        apply.setAllCaps(false);
        apply.setTextColor(AceUi.onAccent(this));
        apply.setBackgroundResource(R.drawable.bg_ace_button);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        alp.topMargin = dp(10);
        apply.setLayoutParams(alp);
        apply.setOnClickListener(v -> applyCustom());
        customCard.addView(apply);
        rows.addView(customCard);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.tok_card);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }

    private void fetchPresets() {
        AceApi.getAsync(this, "/rest/v1/dns_presets?select=*&order=sort_order.asc",
                (ok, result, error) -> {
                    if (!ok || !(result instanceof JSONArray)) {
                        showLocalFallback();
                        return;
                    }
                    rows.removeAllViews();
                    JSONArray presets = (JSONArray) result;
                    for (int i = 0; i < presets.length(); i++) {
                        JSONObject preset = presets.optJSONObject(i);
                        if (preset != null) {
                            rows.addView(presetCard(preset));
                        }
                    }
                    if (presets.length() == 0) showLocalFallback();
                });
    }

    /** Offline fallback: the built-in presets everyone expects. */
    private void showLocalFallback() {
        rows.removeAllViews();
        try {
            JSONArray fallback = new JSONArray()
                    .put(new JSONObject().put("name", "Cloudflare").put("kind", "fast")
                            .put("primary_dns", "1.1.1.1").put("secondary_dns", "1.0.0.1")
                            .put("description", "Fast general purpose DNS")
                            .put("premium_only", false))
                    .put(new JSONObject().put("name", "AdGuard DNS").put("kind", "adblock")
                            .put("primary_dns", "94.140.14.14").put("secondary_dns", "94.140.15.15")
                            .put("description", "Blocks ads and trackers")
                            .put("premium_only", false))
                    .put(new JSONObject().put("name", "Quad9").put("kind", "privacy")
                            .put("primary_dns", "9.9.9.9").put("secondary_dns", "149.112.112.112")
                            .put("description", "Blocks malicious domains")
                            .put("premium_only", false))
                    .put(new JSONObject().put("name", "CleanBrowsing Family").put("kind", "family")
                            .put("primary_dns", "185.228.168.168")
                            .put("secondary_dns", "185.228.169.168")
                            .put("description", "Family-safe filtering")
                            .put("premium_only", false));
            for (int i = 0; i < fallback.length(); i++) {
                rows.addView(presetCard(fallback.getJSONObject(i)));
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressLint("SetTextI18n")
    private View presetCard(final JSONObject preset) {
        LinearLayout card = card();
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView kind = text(kindIcon(preset.optString("kind", "fast")) + "  "
                + kindLabel(preset.optString("kind", "fast")), 16, AceUi.accent(this), false);
        top.addView(kind);
        ((LinearLayout.LayoutParams) kind.getLayoutParams()).rightMargin = dp(10);

        TextView name = text(preset.optString("name", "DNS"), 15, AceUi.txt(this), true);
        name.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(name);
        card.addView(top);

        TextView desc = text(preset.optString("description", ""), 12.5f, AceUi.mut(this), false);
        desc.setPadding(0, dp(6), 0, 0);
        card.addView(desc);

        TextView ips = text(preset.optString("primary_dns", "") + "  ·  "
                + preset.optString("secondary_dns", ""), 12, AceUi.mut(this), false);
        ips.setPadding(0, dp(4), 0, 0);
        card.addView(ips);

        boolean active = currentDns.equals(preset.optString("primary_dns", ""));
        Button apply = new Button(this);
        apply.setText(active ? "✓ " + getString(R.string.dns_applied) : getString(R.string.referrals_apply));
        apply.setAllCaps(false);
        apply.setTextColor(active ? AceUi.success(this) : AceUi.txt(this));
        apply.setBackgroundResource(R.drawable.tok_chip_bg);
        apply.setOnClickListener(v -> {
            applyDns(preset.optString("primary_dns", ""), preset.optString("secondary_dns", ""));
            currentDns = preset.optString("primary_dns", "");
            fetchPresets();
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        alp.topMargin = dp(10);
        apply.setLayoutParams(alp);
        card.addView(apply);
        return card;
    }

    private String kindIcon(String kind) {
        switch (kind) {
            case "adblock":
                return "🛡";
            case "privacy":
                return "🔒";
            case "family":
                return "👪";
            default:
                return "⚡";
        }
    }

    private String kindLabel(String kind) {
        switch (kind) {
            case "adblock":
                return getString(R.string.dns_kind_adblock);
            case "privacy":
                return getString(R.string.dns_kind_privacy);
            case "family":
                return getString(R.string.dns_kind_family);
            default:
                return getString(R.string.dns_kind_fast);
        }
    }

    private void applyCustom() {
        String ip = custom.getText().toString().trim();
        if (!ip.matches("(\\d{1,3}\\.){3}\\d{1,3}")) {
            Toast.makeText(this, R.string.dns_invalid, Toast.LENGTH_LONG).show();
            return;
        }
        for (String part : ip.split("\\.")) {
            if (Integer.parseInt(part) > 255) {
                Toast.makeText(this, R.string.dns_invalid, Toast.LENGTH_LONG).show();
                return;
            }
        }
        applyDns(ip, "");
        currentDns = ip;
    }

    /** "Server default" resets to the app's stock 8.8.8.8. */
    private void applyDns(String primary, String secondary) {
        com.nusantara.injector.util.FeatureStats.track("dns_preset_set", "dns", primary == null ? "" : primary);
        Settings config = new Settings(this);
        config.getPrefsPrivate().edit()
                .putString("dnsResolver1", primary)
                .putString("dnsResolver2", secondary)
                // the tunnel only uses the resolvers when DNS forwarding is on, so a
                // preset that left it off was silently ignored
                .putBoolean("dnsForward", primary != null && primary.length() > 0)
                .apply();
        CloudSyncManager.pushDebounced(this, "dns");
        Toast.makeText(this, R.string.dns_applied, Toast.LENGTH_LONG).show();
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
