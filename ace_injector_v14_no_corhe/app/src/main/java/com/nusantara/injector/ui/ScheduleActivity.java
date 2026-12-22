package com.nusantara.injector.ui;


import vpn.aceinjector.by.toxicdeemodder.R;
import android.annotation.SuppressLint;
import android.app.TimePickerDialog;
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

import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.AceUi;
import com.nusantara.injector.util.FontSetting;
import com.nusantara.injector.util.ScheduleManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

/**
 * Scheduled connects (Premium): up to 5 schedules of days + connect time +
 * optional disconnect time, using the last used server. Shows the exact-alarm
 * and battery-optimisation hints when relevant.
 */
public class ScheduleActivity extends com.nusantara.injector.activities.BaseActivity {

    private LinearLayout rows;
    private JSONArray schedules;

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
        header.setPadding(pad, pad, pad, dp(8));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = text("‹", 22, AceUi.txt(this), true);
        back.setBackgroundResource(R.drawable.tok_chip_bg);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(v -> finish());

        TextView title = text(getString(R.string.sched_title), 18, AceUi.txt(this), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = dp(12);
        title.setLayoutParams(tl);
        header.addView(title);

        if (ScheduleManager.exactAlarmsBlocked(this)) {
            TextView hint = text(getString(R.string.sched_exact_hint), 12, AceUi.accent(this), false);
            hint.setPadding(pad, dp(4), pad, 0);
            root.addView(hint);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(pad, dp(8), pad, dp(24));
        scroll.addView(rows, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button add = new Button(this);
        add.setText(R.string.sched_add);
        add.setAllCaps(false);
        add.setTextColor(AceUi.onAccent(this));
        add.setBackgroundResource(R.drawable.bg_ace_button);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        root.addView(add, alp);
        add.setOnClickListener(v -> {
            schedules = ScheduleManager.load(this);
            if (schedules.length() >= 5) {
                Toast.makeText(this, R.string.sched_limit, Toast.LENGTH_LONG).show();
                return;
            }
            addScheduleSheet();
        });

        TextView battery = text(getString(R.string.sched_battery_hint), 11.5f, AceUi.mut(this), false);
        battery.setPadding(pad, dp(10), pad, 0);
        root.addView(battery);

        render();
    }

    @SuppressLint({"SetTextI18n", "DefaultLocale"})
    private void render() {
        rows.removeAllViews();
        schedules = ScheduleManager.load(this);
        if (schedules.length() == 0) {
            TextView empty = text(getString(R.string.sched_saved) + " — none yet.\n"
                    + getString(R.string.set_schedules_summary), 13, AceUi.mut(this), false);
            empty.setPadding(0, dp(16), 0, 0);
            rows.addView(empty);
            return;
        }
        for (int i = 0; i < schedules.length(); i++) {
            final int idx = i;
            JSONObject s = schedules.optJSONObject(i);
            if (s == null) continue;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.tok_card);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(10);
            card.setLayoutParams(lp);

            // connect/disconnect times
            LinearLayout times = new LinearLayout(this);
            times.setOrientation(LinearLayout.HORIZONTAL);
            times.setGravity(Gravity.CENTER_VERTICAL);
            TextView connect = text(String.format(Locale.US, "⏰ %s → %s",
                    s.optString("connect", ""),
                    s.optString("disconnect", "").isEmpty()
                            ? "—" : s.optString("disconnect", "")),
                    14, AceUi.txt(this), true);
            connect.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            times.addView(connect);
            TextView delete = text("🗑", 16, AceUi.danger(this), false);
            delete.setOnClickListener(v -> {
                JSONArray next = new JSONArray();
                for (int j = 0; j < schedules.length(); j++) {
                    if (j != idx) next.put(schedules.opt(j));
                }
                ScheduleManager.save(this, next);
                Toast.makeText(this, R.string.sched_deleted, Toast.LENGTH_SHORT).show();
                render();
            });
            times.addView(delete);
            card.addView(times);

            // day chips
            LinearLayout days = new LinearLayout(this);
            days.setOrientation(LinearLayout.HORIZONTAL);
            days.setPadding(0, dp(10), 0, 0);
            JSONArray enabled = s.optJSONArray("days");
            String[] labels = {getString(R.string.sched_day_mon), getString(R.string.sched_day_tue),
                    getString(R.string.sched_day_wed), getString(R.string.sched_day_thu),
                    getString(R.string.sched_day_fri), getString(R.string.sched_day_sat),
                    getString(R.string.sched_day_sun)};
            for (int d = 0; d < 7; d++) {
                boolean on = false;
                if (enabled != null && enabled.length() == 0) on = true;
                if (enabled != null) {
                    for (int j = 0; j < enabled.length(); j++) {
                        if (enabled.optInt(j, -1) == d + 1) on = true;
                    }
                }
                TextView chip = dayChip(labels[d]);
                chip.setActivated(on);
                chip.setPadding(dp(9), dp(5), dp(9), dp(5));
                days.addView(chip);
                ((LinearLayout.LayoutParams) chip.getLayoutParams()).rightMargin = dp(5);
            }
            card.addView(days);

            // uses last server note
            TextView server = text("Connects with: " + getSharedPreferences(
                    "ace_features", MODE_PRIVATE)
                    .getString("current_server_name", "last used server"),
                    12, AceUi.mut(this), false);
            server.setPadding(0, dp(10), 0, 0);
            card.addView(server);

            card.setOnClickListener(v -> editScheduleSheet(idx, s));
            rows.addView(card);
        }
        AceUi.enter(rows, 0);
    }

    private void addScheduleSheet() {
        JSONObject s = new JSONObject();
        try {
            s.put("connect", "08:00");
            s.put("disconnect", "");
            s.put("days", new JSONArray(new int[]{0, 1, 2, 3, 4})); // Mon-Fri default
        } catch (Throwable ignored) {
        }
        editScheduleSheet(-1, s);
    }

    private void editScheduleSheet(final int editingIndex, final JSONObject schedule) {
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundResource(R.drawable.tok_sheet);
        int pad = dp(22);
        sheet.setPadding(pad, dp(18), pad, dp(24));

        TextView title = text(editingIndex >= 0 ? getString(R.string.sched_title)
                : getString(R.string.sched_add), 17, AceUi.txt(this), true);
        sheet.addView(title);

        // connect time picker
        TextView connectTime = text(getString(R.string.sched_connect_time) + ": "
                + schedule.optString("connect", "08:00"), 14, AceUi.txt(this), false);
        connectTime.setPadding(0, dp(14), 0, 0);
        sheet.addView(connectTime);
        connectTime.setOnClickListener(v -> pickTime(schedule.optString("connect", "08:00"),
                (hhmm) -> {
                    try {
                        schedule.put("connect", hhmm);
                    } catch (Throwable ignored) {
                    }
                    connectTime.setText(getString(R.string.sched_connect_time) + ": " + hhmm);
                }));

        // disconnect time picker
        TextView disconnectTime = text(getString(R.string.sched_disconnect_time) + ": "
                + (schedule.optString("disconnect", "").isEmpty()
                ? "—" : schedule.optString("disconnect", "")), 14, AceUi.txt(this), false);
        disconnectTime.setPadding(0, dp(10), 0, 0);
        sheet.addView(disconnectTime);
        disconnectTime.setOnClickListener(v -> pickTime(
                schedule.optString("disconnect", "18:00"), (hhmm) -> {
                    try {
                        schedule.put("disconnect", hhmm);
                    } catch (Throwable ignored) {
                    }
                    disconnectTime.setText(getString(R.string.sched_disconnect_time)
                            + ": " + hhmm);
                }));

        // day toggles
        TextView daysLabel = text(getString(R.string.sched_days), 13, AceUi.mut(this), true);
        daysLabel.setPadding(0, dp(16), 0, 0);
        sheet.addView(daysLabel);
        LinearLayout dayRow = new LinearLayout(this);
        dayRow.setOrientation(LinearLayout.HORIZONTAL);
        dayRow.setPadding(0, dp(8), 0, 0);
        String[] labels = {getString(R.string.sched_day_mon), getString(R.string.sched_day_tue),
                getString(R.string.sched_day_wed), getString(R.string.sched_day_thu),
                getString(R.string.sched_day_fri), getString(R.string.sched_day_sat),
                getString(R.string.sched_day_sun)};
        final boolean[] on = new boolean[7];
        JSONArray enabled = schedule.optJSONArray("days");
        if (enabled == null || enabled.length() == 0) {
            for (int d = 0; d < 7; d++) on[d] = true;
        } else {
            for (int j = 0; j < enabled.length(); j++) {
                int d = enabled.optInt(j, 1) - 1;
                if (d >= 0 && d < 7) on[d] = true;
            }
        }
        final TextView[] chips = new TextView[7];
        for (int d = 0; d < 7; d++) {
            final int day = d;
            TextView chip = dayChip(labels[d]);
            chip.setActivated(on[d]);
            chip.setPadding(dp(10), dp(7), dp(10), dp(7));
            chip.setOnClickListener(v -> {
                on[day] = !on[day];
                chip.setActivated(on[day]);
            });
            dayRow.addView(chip);
            ((LinearLayout.LayoutParams) chip.getLayoutParams()).rightMargin = dp(5);
            chips[d] = chip;
        }
        sheet.addView(dayRow);

        Button save = new Button(this);
        save.setText(R.string.sched_saved);
        save.setAllCaps(false);
        save.setTextColor(AceUi.onAccent(this));
        save.setBackgroundResource(R.drawable.bg_ace_button);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        slp.topMargin = dp(18);
        save.setLayoutParams(slp);
        save.setOnClickListener(v -> {
            JSONArray days = new JSONArray();
            for (int d = 0; d < 7; d++) {
                if (on[d]) days.put(d + 1);
            }
            try {
                schedule.put("days", days);
            } catch (Throwable ignored) {
            }
            JSONArray all = ScheduleManager.load(this);
            try {
                if (editingIndex >= 0 && editingIndex < all.length()) {
                    all.put(editingIndex, schedule);
                } else {
                    all.put(schedule);
                }
            } catch (Throwable ignored) {
            }
            ScheduleManager.save(this, all);
            Toast.makeText(this, R.string.sched_saved, Toast.LENGTH_SHORT).show();
            render();
            // the fired alarm can only connect silently if the system VPN
            // permission is already granted — ask for it right here, in the
            // foreground, instead of failing later
            ensureVpnConsent();
        });
        sheet.addView(save);

        com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        dialog.setContentView(sheet);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        }
        View parent = sheet.getParent() instanceof View ? (View) sheet.getParent() : null;
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);
        dialog.show();
    }

    private void pickTime(String current, TimePicked callback) {
        String[] parts = current.split(":");
        int h = 8, m = 0;
        try {
            h = Integer.parseInt(parts[0]);
            m = Integer.parseInt(parts[1]);
        } catch (Throwable ignored) {
        }
        Calendar now = Calendar.getInstance();
        new TimePickerDialog(this, (view, hourOfDay, minute) ->
                callback.picked(String.format(Locale.US, "%02d:%02d", hourOfDay, minute)),
                h, m, true).show();
    }

    private interface TimePicked {
        void picked(String hhmm);
    }

    /** Asks for the system VPN permission now, if it isn't granted yet. */
    private void ensureVpnConsent() {
        try {
            android.content.Intent intent = android.net.VpnService.prepare(this);
            if (intent != null) {
                Toast.makeText(this, R.string.sched_consent_toast, Toast.LENGTH_LONG).show();
                startActivityForResult(intent, 9001);
            }
        } catch (Throwable ignored) {
        }
    }

    /** THE day chip: tok_chip_bg selector + chipText ColorStateList. */
    private TextView dayChip(String label) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(11);
        chip.setPadding(dp(9), dp(5), dp(9), dp(5));
        chip.setBackgroundResource(R.drawable.tok_chip_bg);
        chip.setTextColor(AceUi.chipText(this));
        chip.setTypeface(null, Typeface.BOLD);
        return chip;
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
