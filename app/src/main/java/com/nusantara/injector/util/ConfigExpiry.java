package com.nusantara.injector.util;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nusantara.mdevz.config.Settings;

/**
 * Shows the imported config's message with a live countdown, and a clear
 * "CONFIG EXPIRED" field once the validity date has passed.
 */
public final class ConfigExpiry {

    private static final String KEY_MSG = "config_author_msg";
    private static final String KEY_EXP = "config_expiry";
    private static final String KEY_SHOWN = "config_expiry_dialog_shown";

    private ConfigExpiry() {
    }

    /** Config descriptions may be HTML (or plain text with \n): show both properly. */
    static CharSequence render(String msg) {
        String m = msg == null ? "" : msg.trim();
        m = m.replace("\\r\\n", "<br>").replace("\\n", "<br>");
        if (!m.matches("(?s).*<\\s*[a-zA-Z/][^>]*>.*")) {
            m = m.replace("\r\n", "<br>").replace("\n", "<br>");
        }
        android.text.Spanned sp = android.os.Build.VERSION.SDK_INT >= 24
                ? android.text.Html.fromHtml(m, android.text.Html.FROM_HTML_MODE_LEGACY)
                : android.text.Html.fromHtml(m);
        // trim trailing blank lines left by <p>/<br>
        int end = sp.length();
        while (end > 0 && Character.isWhitespace(sp.charAt(end - 1))) end--;
        return sp.subSequence(0, end);
    }

    public static long expiryOf(Context ctx) {
        try {
            String raw = new Settings(ctx).getPrefsPrivate().getString(KEY_EXP, "0");
            return raw == null ? 0L : Long.parseLong(raw.trim());
        } catch (Throwable t) {
            return 0L;
        }
    }

    public static boolean isExpired(Context ctx) {
        long exp = expiryOf(ctx);
        return exp > 0 && System.currentTimeMillis() > exp;
    }

    /** "2d 04:15:33" style countdown text. */
    public static String countdown(long millisLeft) {
        if (millisLeft <= 0) return "expired";
        long s = millisLeft / 1000;
        long days = s / 86400;
        long h = (s % 86400) / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        sb.append(String.format(java.util.Locale.US, "%02d:%02d:%02d", h, m, sec));
        return sb.toString();
    }

    /** Shows the card once per app session when a config with a message/expiry is loaded. */
    public static void showIfConfigured(final Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        final SharedPreferences prefs;
        String msg;
        long exp;
        try {
            prefs = new Settings(activity).getPrefsPrivate();
            msg = prefs.getString(KEY_MSG, "");
            exp = expiryOf(activity);
        } catch (Throwable t) {
            return;
        }
        boolean hasMessage = msg != null && msg.trim().length() > 0;
        if (!hasMessage && exp <= 0) return;
        if (prefs.getBoolean(KEY_SHOWN, false) && !isExpired(activity)) return;
        try {
            prefs.edit().putBoolean(KEY_SHOWN, true).commit();
        } catch (Throwable ignored) {
        }

        float d = activity.getResources().getDisplayMetrics().density;
        int pad = (int) (20 * d);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        final TextView timer = new TextView(activity);
        timer.setTextSize(20);
        timer.setTypeface(null, Typeface.BOLD);
        timer.setGravity(Gravity.CENTER);
        timer.setPadding(pad, (int) (16 * d), pad, (int) (16 * d));

        final boolean expired = exp > 0 && System.currentTimeMillis() > exp;
        GradientDrawable header = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                expired
                        ? new int[] { AceColors.hex_ff7f1d1d, AceColors.hex_ffdc2626 }
                        : new int[] { AceColors.hex_ff026600, AceColors.hex_ff04a300 });
        timer.setBackground(header);
        timer.setTextColor(Color.WHITE);
        timer.setText(exp <= 0 ? "CONFIG LOADED" : (expired ? "CONFIG EXPIRED" : "CONFIG ACTIVE"));
        root.addView(timer);

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, (int) (14 * d), pad, (int) (8 * d));

        final TextView tvLeft = new TextView(activity);
        tvLeft.setTextSize(13);
        tvLeft.setGravity(Gravity.CENTER);
        tvLeft.setPadding(0, 0, 0, (int) (10 * d));
        if (exp > 0) {
            boolean soon = !expired && (exp - System.currentTimeMillis()) < 86400000L;
            tvLeft.setTextColor(expired ? AceColors.hex_ffdc2626
                    : (soon ? 0xFFD97706 : AceColors.hex_ff04a300));
            tvLeft.setTypeface(null, Typeface.BOLD);
            tvLeft.setText(expired
                    ? "Expired on " + new java.text.SimpleDateFormat("dd MMM yyyy, HH:mm",
                        java.util.Locale.US).format(new java.util.Date(exp))
                    : (soon ? "Expires soon - " : "Time left: ")
                        + countdown(exp - System.currentTimeMillis()));
        } else {
            tvLeft.setVisibility(View.GONE);
        }
        content.addView(tvLeft);

        final CharSequence rendered = hasMessage ? render(msg) : "";
        if (exp > 0) {
            TextView until = new TextView(activity);
            until.setTextSize(11);
            until.setTextColor(0xFF6B7280);
            until.setGravity(Gravity.CENTER);
            until.setPadding(0, 0, 0, (int) (8 * d));
            until.setText((expired ? "Valid until " : "Valid until ")
                    + new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm",
                        java.util.Locale.US).format(new java.util.Date(exp)));
            content.addView(until);
        }

        // The message scrolls inside a height-capped box so a long description can
        // never push the OK button off the screen.
        final int maxH = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.38f);
        if (hasMessage) {
            android.widget.ScrollView sv = new android.widget.ScrollView(activity) {
                @Override
                protected void onMeasure(int w, int hSpec) {
                    super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(maxH,
                            View.MeasureSpec.AT_MOST));
                }
            };
            sv.setVerticalScrollBarEnabled(true);
            sv.setScrollbarFadingEnabled(false);
            GradientDrawable box = new GradientDrawable();
            box.setColor(0xFFF3F8F3);
            box.setCornerRadius(12 * d);
            box.setStroke((int) d, 0xFFD6E6D6);
            sv.setBackground(box);
            TextView tvMsg = new TextView(activity);
            tvMsg.setText(rendered);
            tvMsg.setTextColor(0xFF1F2937);
            tvMsg.setLinkTextColor(AceColors.hex_ff04a300);
            tvMsg.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            tvMsg.setTextSize(14);
            tvMsg.setLineSpacing(3 * d, 1f);
            tvMsg.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
            sv.addView(tvMsg);
            content.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        }
        root.addView(content);

        final AlertDialog[] ref = new AlertDialog[1];
        TextView ok = new TextView(activity);
        ok.setText("OK");
        ok.setGravity(Gravity.CENTER);
        ok.setTextSize(14);
        ok.setTypeface(null, Typeface.BOLD);
        ok.setTextColor(Color.WHITE);
        ok.setPadding(0, (int) (12 * d), 0, (int) (12 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(12 * d);
        bg.setColor(expired ? AceColors.hex_ffdc2626 : AceColors.hex_ff04d000);
        ok.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(pad, 0, pad, (int) (14 * d));
        ok.setLayoutParams(lp);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ref[0].dismiss();
            }
        });
        root.addView(ok);

        ref[0] = new AlertDialog.Builder(activity).setView(root).create();
        ref[0].show();
        if (ref[0].getWindow() != null) {
            ref[0].getWindow().setLayout((int) (activity.getResources().getDisplayMetrics()
                    .widthPixels * 0.92f), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        // live 1s countdown while the card is open
        if (exp > 0 && !expired) {
            final Handler h = new Handler(Looper.getMainLooper());
            final Runnable tick = new Runnable() {
                @Override
                public void run() {
                    long left = exp - System.currentTimeMillis();
                    if (left <= 0) {
                        tvLeft.setText("Expired on " + new java.text.SimpleDateFormat(
                                "dd MMM yyyy, HH:mm", java.util.Locale.US)
                                .format(new java.util.Date(exp)));
                        tvLeft.setTextColor(AceColors.hex_ffdc2626);
                        timer.setText("CONFIG EXPIRED");
                        return;
                    }
                    tvLeft.setText("Time left: " + countdown(left));
                    h.postDelayed(this, 1000);
                }
            };
            h.postDelayed(tick, 1000);
        }
    }
}
