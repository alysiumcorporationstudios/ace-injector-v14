package com.nusantara.injector.ui;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.nusantara.injector.account.ThemeBars;
import com.nusantara.injector.util.AceUi;
import com.nusantara.injector.util.DeviceRegistry;
import com.nusantara.injector.util.FontSetting;
import com.nusantara.injector.util.NotificationsRepo;

import java.util.ArrayList;
import java.util.List;


import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Notifications inbox: newest first, grouped Today / Yesterday / Earlier, glass
 * cards with a type colour, unread dot and relative time. Tap marks read and
 * opens https links; swipe hides locally; "Mark all read" in the toolbar.
 */
public class NotificationsActivity extends com.nusantara.injector.activities.BaseActivity {

    /** Type dot palette — named colour resources (same values in both modes). */
    private static final int[] TYPE_COLORS = {
            R.color.ace_type_update,
            R.color.ace_type_account,
            R.color.ace_type_promo,
            R.color.ace_type_alert,
            R.color.ace_type_server,
    };

    private LinearLayout rows;
    private final List<NotificationsRepo.Item> items = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FontSetting.apply(this);
        ThemeBars.apply(this);
        com.nusantara.injector.util.FeatureStats.track("notifications_open");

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

        TextView title = text(getString(R.string.notif_title), 18, AceUi.txt(this), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = dp(12);
        title.setLayoutParams(tl);
        header.addView(title);

        TextView markAll = text(getString(R.string.notif_mark_all), 13, AceUi.accent(this), true);
        markAll.setOnClickListener(v -> {
            NotificationsRepo.markAllRead(this, items);
            render();
            Toast.makeText(this, R.string.notif_empty, Toast.LENGTH_SHORT).show();
        });
        header.addView(markAll);

        TextView clearAll = text(getString(R.string.notif_clear), 13, AceUi.accent(this), true);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.leftMargin = dp(14);
        clearAll.setLayoutParams(cl);
        clearAll.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.notif_clear)
                .setMessage(R.string.notif_clear_confirm)
                .setPositiveButton(R.string.notif_clear, (d, w) -> {
                    NotificationsRepo.hideAll(this, new java.util.ArrayList<>(items));
                    items.clear();
                    render();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
        header.addView(clearAll);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(pad, dp(4), pad, dp(24));
        scroll.addView(rows, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // pull-to-refresh: fling down while at the very top
        final GestureDetector fling = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                        if (scroll.getScrollY() <= 0 && vy < -2200) {
                            load(true);
                            return true;
                        }
                        return false;
                    }
                });
        scroll.setOnTouchListener((v, event) -> {
            fling.onTouchEvent(event);
            return false;
        });

        // shimmer skeleton first
        for (int i = 0; i < 4; i++) {
            View s = new View(this);
            s.setBackgroundResource(R.drawable.tok_card);
            s.setAlpha(0.45f);
            AceUi.shimmer(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(76));
            lp.topMargin = dp(10);
            rows.addView(s, lp);
        }

        load(false);
    }

    private void load(boolean refreshing) {
        new Thread(() -> {
            List<NotificationsRepo.Item> fetched = new ArrayList<>();
            try {
                fetched = NotificationsRepo.visible(this, NotificationsRepo.fetch(this));
            } catch (Throwable e) {
                fetched = NotificationsRepo.visible(this, NotificationsRepo.cached(this));
            }
            final List<NotificationsRepo.Item> result = fetched;
            main.post(() -> {
                items.clear();
                items.addAll(result);
                render();
            });
        }, "notif-load").start();
    }

    @SuppressLint({"ClickableViewAccessibility", "SetTextI18n"})
    private void render() {
        rows.removeAllViews();
        if (items.isEmpty()) {
            rows.addView(emptyView());
            return;
        }
        String today = dayKey(0);
        String yesterday = dayKey(-1);
        String group = "";
        int index = 0;
        for (final NotificationsRepo.Item item : items) {
            String key = dayKey(item.createdAt);
            if (!key.equals(group)) {
                group = key;
                TextView header = text(groupLabel(key, today, yesterday), 12.5f,
                        AceUi.mut(this), true);
                header.setPadding(0, dp(14), 0, dp(2));
                rows.addView(header);
            }
            rows.addView(itemCard(item, index++));
        }
        AceUi.enter(rows, 0);
    }

    private View itemCard(final NotificationsRepo.Item item, int index) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.tok_card);
        int pad = dp(14);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        card.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        // type colour dot
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(typeColor(item.type));
        View dotView = new View(this);
        dotView.setBackground(dot);
        top.addView(dotView, new LinearLayout.LayoutParams(dp(10), dp(10)));
        ((LinearLayout.LayoutParams) dotView.getLayoutParams()).rightMargin = dp(8);

        TextView title = text(item.title.isEmpty() ? "ACE Injector" : item.title, 14,
                AceUi.txt(this), true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(title);

        // premium chip
        if (item.premiumOnly) {
            TextView chip = text("★", 12, AceUi.accent(this), true);
            chip.setBackgroundResource(R.drawable.bg_ace_badge_gold);
            chip.setPadding(dp(8), dp(2), dp(8), dp(2));
            chip.setOnClickListener(v ->
                    com.nusantara.injector.account.PremiumPaywall.show(this, null, null));
            top.addView(chip);
        }

        // unread dot
        long lastSeen = getSharedPreferences("ace_features", MODE_PRIVATE)
                .getLong("notif_last_seen", 0);
        if (item.id > lastSeen) {
            GradientDrawable unread = new GradientDrawable();
            unread.setShape(GradientDrawable.OVAL);
            unread.setColor(AceUi.accent(this));
            View u = new View(this);
            u.setBackground(unread);
            top.addView(u, new LinearLayout.LayoutParams(dp(8), dp(8)));
            ((LinearLayout.LayoutParams) u.getLayoutParams()).leftMargin = dp(8);
        }
        card.addView(top);

        TextView body = text(item.body, 13, AceUi.txt(this), false);
        body.setPadding(0, dp(6), 0, 0);
        card.addView(body);

        TextView time = text(relTime(item.createdAt), 11, AceUi.mut(this), false);
        time.setPadding(0, dp(8), 0, 0);
        card.addView(time);

        // tap: mark read, open https link
        card.setOnClickListener(v -> {
            NotificationsRepo.markRead(this, item.id);
            render();
            if (item.url != null && item.url.startsWith("https://")) {
                try {
                    startActivity(new android.content.Intent(
                            android.content.Intent.ACTION_VIEW, Uri.parse(item.url)));
                } catch (Throwable ignored) {
                }
            }
        });

        // swipe (horizontal fling) hides the item locally
        final GestureDetector hide = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                        if (Math.abs(vx) > Math.abs(vy) && Math.abs(vx) > 1800) {
                            NotificationsRepo.hide(NotificationsActivity.this, item.id);
                            Toast.makeText(NotificationsActivity.this,
                                    R.string.notif_sw_hide, Toast.LENGTH_SHORT).show();
                            load(false);
                            return true;
                        }
                        return false;
                    }
                });
        card.setOnTouchListener((v, event) -> {
            hide.onTouchEvent(event);
            return false;
        });

        AceUi.enter(card, Math.min(index, 8));
        return card;
    }

    private View emptyView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(0, dp(90), 0, 0);
        TextView icon = text("🔔", 40, AceUi.txt(this), false);
        icon.setGravity(Gravity.CENTER);
        box.addView(icon);
        TextView empty = text(getString(R.string.notif_empty), 16, AceUi.txt(this), true);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, dp(12), 0, 0);
        box.addView(empty);
        TextView sub = text(getString(R.string.notif_empty_sub), 13, AceUi.mut(this), false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(dp(30), dp(6), dp(30), 0);
        box.addView(sub);
        return box;
    }

    private String relTime(long millis) {
        if (millis <= 0) return "";
        long diff = System.currentTimeMillis() - millis;
        long min = diff / 60000L;
        if (min < 1) return "just now";
        if (min < 60) return min + " min ago";
        long h = min / 60;
        if (h < 24) return h + "h ago";
        long days = h / 24;
        if (days < 30) return days + "d ago";
        return new java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
                .format(new java.util.Date(millis));
    }

    private int typeColor(String type) {
        switch (type) {
            case "account":
                return dot(TYPE_COLORS[1]);
            case "promo":
                return dot(TYPE_COLORS[2]);
            case "alert":
                return dot(TYPE_COLORS[3]);
            case "server":
                return dot(TYPE_COLORS[4]);
            default:
                return dot(TYPE_COLORS[0]);
        }
    }

    private int dot(int res) {
        return androidx.core.content.ContextCompat.getColor(this, res);
    }

    private String dayKey(long millis) {
        if (millis <= 0) return "earlier";
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd",
                java.util.Locale.US);
        return f.format(new java.util.Date(millis));
    }

    private String dayKey(int offset) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.add(java.util.Calendar.DAY_OF_YEAR, offset);
        return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                .format(cal.getTime());
    }

    private String groupLabel(String key, String today, String yesterday) {
        if (key.equals(today)) return "Today";
        if (key.equals(yesterday)) return "Yesterday";
        return "Earlier";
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
