package com.nusantara.injector.ui;

import android.annotation.SuppressLint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumPaywall;
import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.AceApi;
import com.nusantara.injector.util.AceUi;
import com.nusantara.injector.util.DeviceRegistry;
import com.nusantara.injector.util.FontSetting;
import com.nusantara.injector.util.UsageRecorder;
import com.nusantara.injector.util.UsageStore;
import com.nusantara.injector.util.UsageStore.DayRow;
import com.nusantara.injector.util.UsageStore.ServerRow;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Data usage statistics (Premium screen; free users see the same full-height
 * content blurred with the unlock card centred on top). Everything is recorded
 * locally by UsageRecorder, so history waits for free users after they upgrade.
 * Premium members merge all devices from the cloud.
 *
 * Layout contract: the root fills the whole window with the theme background,
 * a NestedScrollView (fillViewport, clipToPadding=false) holds the content and
 * EVERY block sits on the same 16dp horizontal grid — the gradient hero card
 * included.
 */
public class DataUsageActivity extends com.nusantara.injector.activities.BaseActivity {

    private static final String[] PERIOD_KEYS = {"today", "yesterday", "week", "month",
            "lastmonth", "30", "all"};
    private static final int[] PERIOD_LABELS = {R.string.usage_period_today,
            R.string.usage_period_yesterday, R.string.usage_period_week,
            R.string.usage_period_month, R.string.usage_period_lastmonth,
            R.string.usage_period_30, R.string.usage_period_all};

    private LinearLayout content;
    private LinearLayout chartCard;
    private TextView totalText, sinceText, tooltip;
    private BarChartView chart;
    private LinearLayout summaryGrid, insightsBox, topServersBox, devicesBox;
    private HorizontalScrollView chips;
    private LinearLayout chipRow;
    private TextView[] chipViews;
    private int selectedPeriod = 0;
    private int chartRange = 7;
    private boolean premium;
    private TextView t7, t30;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FontSetting.apply(this);
        ThemeBars.apply(this);
        com.nusantara.injector.util.FeatureStats.track("usage_screen_view");
        premium = AccountManager.isPremium(this);

        // root fills the WHOLE window with the theme background; the window
        // background (?attr/bg in AppTheme) matches, so nothing flashes behind
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(AceUi.bg(this));
        setContentView(root);

        // everything scrolls on one 16dp grid
        androidx.core.widget.NestedScrollView scroll =
                new androidx.core.widget.NestedScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int margin = dp(16);
        content.setPadding(margin, dp(8), margin, dp(24));
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // header (on the same 16dp grid)
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(8), 0, dp(8));
        content.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = label("‹", 22, AceUi.txt(this));
        back.setTypeface(null, Typeface.BOLD);
        back.setBackgroundResource(R.drawable.tok_chip_bg);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(v -> finish());

        TextView title = label(getString(R.string.usage_title), 18, AceUi.txt(this));
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = dp(12);
        title.setLayoutParams(tl);
        header.addView(title);

        // gradient hero card — same 16dp side margins and rounded corners as
        // every card below it (the content column provides the margins)
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackgroundResource(R.drawable.bg_ace_premium);
        hero.setPadding(dp(20), dp(20), dp(20), dp(20));
        content.addView(hero, heroLp());

        totalText = label("0", 34, AceUi.onWhite(this));
        totalText.setTypeface(null, Typeface.BOLD);
        hero.addView(totalText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sinceText = label("", 12, AceUi.onHeroSub(this));
        sinceText.setPadding(0, dp(6), 0, 0);
        hero.addView(sinceText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // period chips — horizontal scroll on the 16dp grid, 8dp spacing
        chips = new HorizontalScrollView(this);
        chips.setHorizontalScrollBarEnabled(false);
        chips.setFillViewport(false);
        chipRow = new LinearLayout(this);
        chipRow.setPadding(0, dp(12), 0, dp(2));
        chips.addView(chipRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(chips, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        chipViews = new TextView[PERIOD_KEYS.length];
        for (int i = 0; i < PERIOD_KEYS.length; i++) {
            final int idx = i;
            TextView chip = chip(getString(PERIOD_LABELS[i]));
            chip.setOnClickListener(v -> {
                selectedPeriod = idx;
                render();
                AceUi.enter(chipRow, 0);
            });
            chipRow.addView(chip);
            ((LinearLayout.LayoutParams) chip.getLayoutParams()).rightMargin = dp(8);
            chipViews[i] = chip;
        }

        // 7/30 toggle — aligned on the same 16dp grid (start), not floating right
        LinearLayout toggle = new LinearLayout(this);
        toggle.setGravity(Gravity.START);
        toggle.setPadding(0, dp(12), 0, dp(2));
        t7 = chip(getString(R.string.usage_7d));
        t30 = chip(getString(R.string.usage_30d));
        t7.setOnClickListener(v -> {
            chartRange = 7;
            render();
        });
        t30.setOnClickListener(v -> {
            chartRange = 30;
            render();
        });
        toggle.addView(t7);
        toggle.addView(t30);
        ((LinearLayout.LayoutParams) t30.getLayoutParams()).leftMargin = dp(8);
        content.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // chart card — fills the width, fixed 220dp height
        chart = new BarChartView(this);
        chartCard = card();
        chartCard.addView(chart, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        content.addView(chartCard, rowLp());

        tooltip = label("", 12, AceUi.txt(this));
        tooltip.setPadding(0, dp(6), 0, 0);
        tooltip.setGravity(Gravity.CENTER);
        content.addView(tooltip, rowLp());

        // summary cards — 2-column grid, equal widths (weight 1) with 8dp gaps
        summaryGrid = new LinearLayout(this);
        summaryGrid.setOrientation(LinearLayout.VERTICAL);
        content.addView(summaryGrid, rowLp());

        content.addView(sectionTitle(R.string.usage_insights));
        insightsBox = card();
        content.addView(insightsBox, rowLp());

        content.addView(sectionTitle(R.string.usage_top_servers));
        topServersBox = card();
        content.addView(topServersBox, rowLp());

        content.addView(sectionTitle(R.string.usage_per_device));
        devicesBox = card();
        content.addView(devicesBox, rowLp());

        Button clear = new Button(this);
        clear.setText(R.string.usage_clear);
        clear.setAllCaps(false);
        clear.setTextColor(AceUi.danger(this));
        clear.setBackgroundResource(R.drawable.tok_chip_bg);
        clear.setOnClickListener(v -> confirmClear());
        LinearLayout.LayoutParams clp = rowLp();
        clp.topMargin = dp(16);
        content.addView(clear, clp);

        chart.setOnBarTap(() -> {
            String t = chart.tappedTooltip();
            tooltip.setText(t == null ? "" : t);
        });

        render();
        AceUi.enter(content, 0);

        if (premium) {
            syncCloud();
        } else {
            // free preview: the SAME full-height content, blurred, with the
            // unlock card centred over it — no black gaps anywhere
            content.post(this::showLockedPreview);
        }
    }

    /** Blurs the real content and centres the unlock card over it. */
    private void showLockedPreview() {
        premium = AccountManager.isPremium(this);
        if (premium) return;
        selectedPeriod = 0;
        render();
        View blur = com.nusantara.injector.account.BlurOverlay.show(this);
        if (blur == null) {
            // snapshot failed: plain scrim fallback, still full height
            View scrim = new View(this);
            scrim.setBackgroundColor(AceUi.scrim(this));
            ((ViewGroup) findViewById(android.R.id.content)).addView(scrim,
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }
        // centred unlock card (added after the blur so it sits on top)
        FrameLayout overlay = new FrameLayout(this);
        LinearLayout unlockCard = new LinearLayout(this);
        unlockCard.setOrientation(LinearLayout.VERTICAL);
        unlockCard.setBackgroundResource(R.drawable.tok_card);
        int pad = dp(18);
        unlockCard.setPadding(pad, pad, pad, pad);
        TextView locked = label(getString(R.string.usage_preview_locked), 13, AceUi.txt(this));
        unlockCard.addView(locked);
        Button unlock = new Button(this);
        unlock.setText(R.string.usage_unlock);
        unlock.setAllCaps(false);
        unlock.setTextColor(AceUi.onGold(this));
        unlock.setBackgroundResource(R.drawable.bg_ace_badge_gold);
        unlock.setTypeface(null, Typeface.BOLD);
        unlock.setOnClickListener(v ->
                PremiumPaywall.show(this, getString(R.string.set_open_usage_title), null));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        ulp.topMargin = dp(12);
        unlock.setLayoutParams(ulp);
        unlockCard.addView(unlock);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(280),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        overlay.addView(unlockCard, clp);
        ((ViewGroup) findViewById(android.R.id.content)).addView(overlay,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onResume() {
        super.onResume();
        premium = AccountManager.isPremium(this);
        render();
    }

    // ---------------- shared builders (all theme-token driven) ----------------

    /** THE chip: tok_chip_bg selector + chipText ColorStateList. */
    private TextView chip(String text) {
        TextView chip = new TextView(this);
        chip.setText(text);
        chip.setTextSize(12.5f);
        chip.setPadding(dp(16), dp(9), dp(16), dp(9));
        chip.setBackgroundResource(R.drawable.tok_chip_bg);
        chip.setTextColor(AceUi.chipText(this));
        return chip;
    }

    private LinearLayout.LayoutParams heroLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        return lp;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.tok_card);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        return card;
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        return lp;
    }

    private TextView sectionTitle(int res) {
        TextView t = label(getString(res), 14, AceUi.txt(this));
        t.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        t.setLayoutParams(lp);
        return t;
    }

    // ---------------- data range helpers ----------------

    private String[] periodRange() {
        String today = UsageStore.today();
        switch (PERIOD_KEYS[selectedPeriod]) {
            case "today":
                return new String[]{today, today};
            case "yesterday":
                return new String[]{UsageStore.dayOffset(-1), UsageStore.dayOffset(-1)};
            case "week": {
                Calendar cal = Calendar.getInstance();
                cal.set(Calendar.DAY_OF_WEEK, cal.getFirstDayOfWeek());
                String from = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
                return new String[]{from, today};
            }
            case "month":
                return new String[]{today.substring(0, 7) + "-01", today};
            case "lastmonth": {
                Calendar cal = Calendar.getInstance();
                cal.add(Calendar.MONTH, -1);
                String month = new SimpleDateFormat("yyyy-MM", Locale.US).format(cal.getTime());
                return new String[]{month + "-01", month + "-31"};
            }
            case "30":
                return new String[]{UsageStore.dayOffset(-29), today};
            default:
                return new String[]{"2000-01-01", today};
        }
    }

    private void render() {
        // chip highlight: activated drives the tok_chip_bg / chipText selectors
        for (int i = 0; i < chipViews.length; i++) {
            if (chipViews[i] == null) continue;
            boolean visibleChip = premium || i == 0;
            chipViews[i].setVisibility(visibleChip ? View.VISIBLE : View.GONE);
            chipViews[i].setActivated(i == selectedPeriod);
        }
        if (t7 != null && t30 != null) {
            t7.setActivated(chartRange == 7);
            t30.setActivated(chartRange == 30);
        }

        String[] range = periodRange();
        UsageStore store = UsageStore.get(this);
        long[] totals = store.totals(range[0], range[1]);
        long seconds = store.totalSeconds(range[0], range[1]);
        int sessions = store.sessionCount(range[0], range[1]);
        List<DayRow> rows = store.days(range[0], range[1]);
        int dayCount = Math.max(1, rows.size());

        AceUi.countUp(totalText, totals[0] + totals[1],
                v -> UsageStore.bytes(v) + " total");
        sinceText.setText(getString(R.string.usage_since, prettyDay(store.firstDay())));

        // summary cards 2-col grid
        summaryGrid.removeAllViews();
        long[] monthTotals = store.totals(
                UsageStore.today().substring(0, 7) + "-01", UsageStore.today());
        summaryGrid.addView(gridRow(
                summaryCell(R.string.usage_downloaded, UsageStore.bytes(totals[0])),
                summaryCell(R.string.usage_uploaded, UsageStore.bytes(totals[1]))));
        summaryGrid.addView(gridRow(
                summaryCell(R.string.usage_time_connected, UsageStore.duration(seconds)),
                summaryCell(R.string.usage_sessions, String.valueOf(sessions))));
        summaryGrid.addView(gridRow(
                summaryCell(R.string.usage_avg_day, UsageStore.bytes((totals[0] + totals[1]) / dayCount)),
                summaryCell(R.string.usage_avg_session,
                        sessions == 0 ? "—" : UsageStore.duration(seconds / sessions))));

        // chart: last N days
        List<BarChartView.Bar> bars = new ArrayList<>();
        List<DayRow> recent = store.days(UsageStore.dayOffset(-(chartRange - 1)),
                UsageStore.today());
        Map<String, DayRow> byDay = new HashMap<>();
        for (DayRow r : recent) {
            byDay.put(r.day, r);
        }
        for (int i = chartRange - 1; i >= 0; i--) {
            String day = UsageStore.dayOffset(-i);
            DayRow r = byDay.get(day);
            BarChartView.Bar b = new BarChartView.Bar();
            b.day = day;
            b.rx = r == null ? 0 : r.rx;
            b.tx = r == null ? 0 : r.tx;
            b.today = i == 0;
            bars.add(b);
        }
        chart.setData(bars);
        AceUi.enter(chartCard, 0);

        // insights
        insightsBox.removeAllViews();
        String busiest = "";
        long busiestBytes = -1;
        for (DayRow r : rows) {
            if (r.rx + r.tx > busiestBytes) {
                busiestBytes = r.rx + r.tx;
                busiest = prettyDay(r.day);
            }
        }
        if (busiestBytes >= 0) {
            insightsBox.addView(insightLine(getString(R.string.usage_busiest, busiest)));
        }
        int streak = streak();
        insightsBox.addView(insightLine(getString(R.string.usage_streak, streak)));
        int monthlyGb = getSharedPreferences("ace_features", MODE_PRIVATE)
                .getInt("data_alert_monthly_gb", 0);
        if (monthlyGb > 0) {
            int pct = (int) ((monthTotals[0] + monthTotals[1]) / (monthlyGb * 1024f * 1024f * 100f));
            insightsBox.addView(insightLine(getString(R.string.usage_limit_ring, Math.min(100, pct))));
            insightsBox.addView(ring(pct));
        } else {
            insightsBox.addView(insightLine(getString(R.string.usage_no_limit)));
        }
        String[] prev = prevMonth();
        long[] prevTotals = store.totals(prev[0], prev[1]);
        long cur = monthTotals[0] + monthTotals[1];
        if (prevTotals[0] + prevTotals[1] > 0 && cur > 0) {
            int change = (int) ((cur - (prevTotals[0] + prevTotals[1])) * 100f
                    / (prevTotals[0] + prevTotals[1]));
            String arrow = change >= 0 ? "▲ +" : "▼ ";
            insightsBox.addView(insightLine(getString(R.string.usage_month_compare,
                    arrow + change + "%")));
        }

        // top servers
        topServersBox.removeAllViews();
        List<ServerRow> servers = store.topServers(range[0], range[1], 5);
        Map<String, String> names = UsageStore.serverNames(this);
        long maxServer = 1;
        for (ServerRow s : servers) {
            maxServer = Math.max(maxServer, s.rx + s.tx);
        }
        if (servers.isEmpty()) {
            topServersBox.addView(muted(getString(R.string.usage_no_server_data)));
        }
        for (ServerRow s : servers) {
            String name = names.containsKey(s.serverId) && !names.get(s.serverId).isEmpty()
                    ? names.get(s.serverId) : s.serverId;
            topServersBox.addView(serverLine(name, (s.rx + s.tx) / (float) maxServer,
                    UsageStore.bytes(s.rx + s.tx)));
        }

        // per device (premium only)
        devicesBox.removeAllViews();
        if (!premium) {
            devicesBox.addView(muted(getString(R.string.usage_no_device_data)));
            return;
        }
        Map<String, long[]> perDevice = cloudPerDevice();
        if (perDevice.isEmpty()) {
            devicesBox.addView(muted(getString(R.string.usage_no_cloud_rows)));
            return;
        }
        boolean multi = perDevice.size() > 1;
        for (Map.Entry<String, long[]> e : perDevice.entrySet()) {
            String name = e.getKey().equals(DeviceRegistry.deviceId(this))
                    ? DeviceRegistry.deviceName() : "Device " + shortId(e.getKey());
            devicesBox.addView(serverLine(name + (multi ? "" : "  ·  " + getString(R.string.usage_this_device)),
                    1f, UsageStore.bytes(e.getValue()[0] + e.getValue()[1])));
        }
    }

    /** Cloud per-device totals cached from the last pull. */
    private Map<String, long[]> cloudPerDevice() {
        Map<String, long[]> out = new LinkedHashMap<>();
        try {
            String cached = getSharedPreferences("ace_features", MODE_PRIVATE)
                    .getString("usage_cloud_cache", "[]");
            JSONArray rows = new JSONArray(cached);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject o = rows.optJSONObject(i);
                if (o == null) continue;
                String device = o.optString("device_id", "");
                if (device.isEmpty()) continue;
                long[] t = out.containsKey(device) ? out.get(device) : new long[]{0, 0};
                t[0] += o.optLong("rx_bytes", 0);
                t[1] += o.optLong("tx_bytes", 0);
                out.put(device, t);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** Premium: pull every device's rows, merge ours locally and cache the cloud view. */
    private void syncCloud() {
        final UsageStore store = UsageStore.get(this);
        UsageRecorder.pullCloud(this, (ok, result, error) -> {
            if (!ok || !(result instanceof JSONArray)) return;
            JSONArray rows = (JSONArray) result;
            try {
                store.mergeCloud(rows, DeviceRegistry.deviceId(this));
                getSharedPreferences("ace_features", MODE_PRIVATE).edit()
                        .putString("usage_cloud_cache", rows.toString()).apply();
                render();
                Toast.makeText(this, R.string.usage_synced, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        });
    }

    private int streak() {
        List<DayRow> all = UsageStore.get(this).days("2000-01-01", UsageStore.today());
        java.util.Set<String> active = new java.util.HashSet<>();
        for (DayRow r : all) {
            if (r.rx + r.tx > 0) active.add(r.day);
        }
        int streak = 0;
        for (int i = 0; i < 400; i++) {
            if (active.contains(UsageStore.dayOffset(-i))) {
                streak++;
            } else if (i > 0) {
                break;
            }
        }
        return streak;
    }

    private String[] prevMonth() {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.MONTH, -1);
        String month = new SimpleDateFormat("yyyy-MM", Locale.US).format(cal.getTime());
        return new String[]{month + "-01", month + "-31"};
    }

    private void confirmClear() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.usage_clear)
                .setMessage(R.string.usage_clear_confirm)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    UsageStore.get(this).clearAll();
                    if (premium) {
                        new Thread(() -> {
                            try {
                                AceApi.delete("/rest/v1/usage_daily?device_id=eq."
                                        + AceApi.enc(DeviceRegistry.deviceId(this)), this);
                            } catch (Throwable ignored) {
                            }
                        }, "usage-clear").start();
                    }
                    render();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---------------- small builders ----------------

    private LinearLayout gridRow(View a, View b) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpA = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpA.rightMargin = dp(4);
        a.setLayoutParams(lpA);
        LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpB.leftMargin = dp(4);
        b.setLayoutParams(lpB);
        row.addView(a);
        row.addView(b);
        return row;
    }

    private View summaryCell(int titleRes, String value) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setBackgroundResource(R.drawable.tok_card);
        cell.setPadding(dp(14), dp(12), dp(14), dp(12));
        cell.setMinimumHeight(dp(78));
        TextView t = label(getString(titleRes), 11.5f, AceUi.mut(this));
        cell.addView(t);
        TextView v = label(value, 16, AceUi.txt(this));
        v.setTypeface(null, Typeface.BOLD);
        v.setPadding(0, dp(3), 0, 0);
        cell.addView(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        cell.setLayoutParams(lp);
        return cell;
    }

    private TextView insightLine(String text) {
        TextView t = label(text, 13, AceUi.txt(this));
        t.setPadding(0, dp(6), 0, 0);
        return t;
    }

    /** Simple progress ring showing the monthly limit usage. */
    private View ring(int pct) {
        android.widget.ProgressBar p = new android.widget.ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        p.setMax(100);
        p.setProgress(Math.min(100, pct));
        p.getProgressDrawable().setTint(pct >= 80 ? AceUi.danger(this) : AceUi.accent(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        lp.topMargin = dp(8);
        p.setLayoutParams(lp);
        return p;
    }

    private View serverLine(String name, float share, String bytesText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView n = label(name, 13, AceUi.txt(this));
        n.setTypeface(null, Typeface.BOLD);
        n.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(n);
        TextView b = label(bytesText, 12, AceUi.mut(this));
        top.addView(b);
        row.addView(top);

        View bar = new View(this);
        bar.setBackgroundColor(AceUi.strk(this));
        View fill = new View(this);
        fill.setBackgroundColor(AceUi.accent(this));
        android.widget.FrameLayout track = new android.widget.FrameLayout(this);
        track.addView(bar, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6)));
        android.widget.FrameLayout.LayoutParams flp = new android.widget.FrameLayout.LayoutParams(
                0, dp(6));
        flp.width = getResources().getDisplayMetrics().widthPixels
                * (int) Math.min(1f, Math.max(0.02f, share));
        track.addView(fill, flp);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        tl.topMargin = dp(6);
        track.setLayoutParams(tl);
        row.addView(track);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        row.setLayoutParams(lp);
        return row;
    }

    private TextView muted(String text) {
        TextView t = label(text, 12.5f, AceUi.mut(this));
        t.setPadding(0, dp(6), 0, dp(2));
        return t;
    }

    private TextView label(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private String prettyDay(String day) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            SimpleDateFormat out = new SimpleDateFormat("d MMM yyyy", Locale.getDefault());
            return out.format(in.parse(day));
        } catch (Throwable e) {
            return day;
        }
    }

    private String shortId(String id) {
        return id == null || id.length() < 8 ? "?" : id.substring(0, 8);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
