package com.nusantara.injector.account;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.nusantara.injector.security.SecurityIntegrityChecker;
import com.nusantara.injector.util.RewardAd;

import com.nusantara.injector.util.AceColors;
import vpn.aceinjector.by.toxicdeemodder.R;

import java.util.Locale;

/**
 * Central premium entry point: bottom-sheet paywalls with a blurred backdrop,
 * used by the free-time cutoff, locked settings and the ASPIRE AI gate.
 */
public final class PremiumGate {
    public static final String WHATSAPP_NUMBER = "+27833634491";
    public static final String EMAIL = "realtoxicdeemodder@gmail.com";

    private PremiumGate() {}

    /**
     * The BottomSheetDialog container paints an opaque background behind our
     * rounded sheet, which shows up as messy square corners at the top edge.
     * Strip the window and container background so only the rounded sheet
     * itself (bg_ace_sheet) is visible over the blur veil.
     */
    private static void stripSheetBackdrop(BottomSheetDialog dialog, View sheetRoot) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        }
        View parent = sheetRoot.getParent() instanceof View ? (View) sheetRoot.getParent() : null;
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);
    }

    /** Paywall for a locked premium feature (e.g. "ASPIRE AI").
     *  Delegates to the ONE reusable PremiumPaywall sheet. */
    public static void showPaywall(final Activity activity, String featureName) {
        PremiumPaywall.show(activity, featureName, null);
    }

    /** Paywall with a dismiss callback (e.g. leave the locked screen when dismissed). */
    public static void showPaywall(final Activity activity, String featureName, Runnable onDismiss) {
        PremiumPaywall.show(activity, featureName, onDismiss);
    }

    /** Free time is finished: reward-ad row + premium upsell. */
    public static void showTimeUp(final Activity activity, final Runnable afterReward) {
        if (isUnlockedAndRoute(activity)) return;
        inflatePaywall(activity,
                activity.getString(R.string.ace_paywall_time_title),
                activity.getString(R.string.ace_timeup_body),
                true, afterReward);
    }

    private static boolean isUnlockedAndRoute(Activity activity) {
        if (AccountManager.isPremium(activity)) return true;
        return false;
    }

    private static void inflatePaywall(final Activity activity, String title, String body,
                                       final boolean rewardMode, final Runnable afterReward) {
        final View veil = BlurOverlay.show(activity);
        View root = LayoutInflater.from(activity).inflate(R.layout.sheet_premium_paywall, null);
        final BottomSheetDialog dialog = new BottomSheetDialog(activity);
        dialog.setContentView(root);
        stripSheetBackdrop(dialog, root);

        ImageView icon = root.findViewById(R.id.paywall_icon);
        icon.setImageResource(rewardMode ? R.drawable.ic_pref_clock : R.drawable.ic_lock);

        TextView titleView = root.findViewById(R.id.paywall_title);
        titleView.setText(title);
        TextView bodyView = root.findViewById(R.id.paywall_body);
        bodyView.setText(body);

        View rewardCard = root.findViewById(R.id.paywall_reward_card);
        rewardCard.setVisibility(rewardMode ? View.VISIBLE : View.GONE);

        Button primary = root.findViewById(R.id.paywall_primary);
        Button secondary = root.findViewById(R.id.paywall_secondary);
        TextView dismiss = root.findViewById(R.id.paywall_dismiss);

        if (rewardMode) {
            // database ad, same source as the server list
            try {
                if (rewardCard.getParent() instanceof android.view.ViewGroup) {
                    android.view.ViewGroup holder = (android.view.ViewGroup) rewardCard.getParent();
                    RewardAd.addDbAdCard(activity, holder, "timer_extra",
                            holder.indexOfChild(rewardCard) + 1);
                }
            } catch (Throwable ignored) { }
            primary.setText(R.string.ace_watch_ad_extra);
            primary.setOnClickListener(v -> {
                RewardAd.showLocked(activity, "timer_extra", () -> {
                    Toast.makeText(activity, R.string.ace_reward_success, Toast.LENGTH_LONG).show();
                    if (afterReward != null) afterReward.run();
                });
            });
            secondary.setText(R.string.ace_go_unlimited);
            secondary.setOnClickListener(v -> {
                dialog.dismiss();
                activity.startActivity(new Intent(activity, PremiumActivity.class));
            });
        } else {
            primary.setText(AccountManager.isAuthenticated(activity)
                    ? R.string.ace_redeem_button : R.string.ace_sign_in_google);
            primary.setOnClickListener(v -> {
                dialog.dismiss();
                if (AccountManager.isAuthenticated(activity)) {
                    activity.startActivity(new Intent(activity, AccountActivity.class));
                } else {
                    activity.startActivity(new Intent(activity, OnboardingActivity.class));
                }
            });
            secondary.setText(R.string.ace_go_unlimited);
            secondary.setOnClickListener(v -> {
                dialog.dismiss();
                activity.startActivity(new Intent(activity, PremiumActivity.class));
            });
        }

        dismiss.setOnClickListener(v -> dialog.dismiss());

        dialog.setOnDismissListener(d -> BlurOverlay.hide(activity, veil));
        dialog.show();
    }

    /** Live environment report as a bottom sheet (also reachable from the main menu). */
    public static void showSecurityReport(final Activity activity) {
        View root = LayoutInflater.from(activity).inflate(R.layout.sheet_security_check, null);
        final BottomSheetDialog dialog = new BottomSheetDialog(activity);
        dialog.setContentView(root);
        stripSheetBackdrop(dialog, root);

        SecurityIntegrityChecker.Report report = SecurityIntegrityChecker.check(activity);
        LinearLayout rows = root.findViewById(R.id.security_rows);
        addSecurityRow(activity, rows, R.drawable.ic_pref_shield,
                activity.getString(R.string.ace_pillar_protected_title),
                report.rooted ? "Root access was detected on this device."
                        : "No root signal detected.",
                report.rooted);
        addSecurityRow(activity, rows, R.drawable.ic_pref_gauge,
                "Environment",
                report.emulator ? "This looks like an emulator or test environment."
                        : "Physical production device.",
                report.emulator);
        addSecurityRow(activity, rows, R.drawable.ic_pref_terminal,
                "Debug mode",
                (report.debugger || report.debuggable)
                        ? "Debugging indicators are active. Security-sensitive features stay limited."
                        : "The installed app is not marked debuggable.",
                report.debugger || report.debuggable);
        addSecurityRow(activity, rows, R.drawable.ic_security_check,
                "Overall",
                report.isClean() ? "Environment looks clean and protected."
                        : "One or more signals need review.",
                !report.isClean());

        Button close = root.findViewById(R.id.security_close);
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private static void addSecurityRow(Activity activity, LinearLayout parent, int iconRes,
                                       String title, String body, boolean warning) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_ace_card);
        int pad = dp(activity, 14);
        row.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(activity, 8);
        row.setLayoutParams(lp);

        ImageView icon = new ImageView(activity);
        icon.setImageResource(iconRes);
        icon.setBackgroundResource(R.drawable.bg_ace_chip);
        int iconSize = dp(activity, 40);
        row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));
        icon.setPadding(dp(activity, 9), dp(activity, 9), dp(activity, 9), dp(activity, 9));
        icon.setColorFilter((int) (warning ? AceColors.hex_ffffcd50
                : AceColors.hex_ff3ddc84));

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textLp.leftMargin = dp(activity, 12);
        text.setLayoutParams(textLp);

        TextView t = new TextView(activity);
        t.setText(title);
        t.setTextColor(androidx.core.content.ContextCompat.getColor(activity, R.color.on_surface));
        t.setTextSize(14);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        text.addView(t);

        TextView b = new TextView(activity);
        b.setText(body);
        b.setTextColor(androidx.core.content.ContextCompat.getColor(activity, R.color.on_surface_muted));
        b.setTextSize(12);
        b.setPadding(0, dp(activity, 3), 0, 0);
        text.addView(b);

        row.addView(text);
        parent.addView(row);
    }

    public static void openWhatsApp(Context context) {
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://wa.me/" + WHATSAPP_NUMBER.replace("+", ""))));
        } catch (Throwable e) {
            Toast.makeText(context, "WhatsApp is not installed", Toast.LENGTH_SHORT).show();
        }
    }

    public static void openEmail(Context context) {
        try {
            Intent mail = new Intent(Intent.ACTION_SENDTO);
            mail.setData(Uri.parse("mailto:" + EMAIL));
            context.startActivity(Intent.createChooser(mail, "Contact Toxic Dee Modder"));
        } catch (Throwable e) {
            Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show();
        }
    }

    /** Formats the premium expiry for the plan cards. */
    public static String expiryLabel(Context context) {
        long expiry = AccountManager.expiry(context);
        if (expiry <= 0L) return context.getString(R.string.ace_premium_lifetime);
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault());
        return context.getString(R.string.ace_premium_until, f.format(new java.util.Date(expiry)));
    }

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }
}
