package com.nusantara.injector.account;

import android.app.Activity;
import android.graphics.Color;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.nusantara.injector.util.AceUi;
import com.nusantara.injector.util.PolarBilling;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * THE reusable premium paywall bottom sheet. Every locked feature opens this
 * same sheet: perk list, Free vs Premium comparison, and the Polar subscribe
 * button (guests are routed to Google sign-in first). One gold accent, one
 * source of truth — add a new locked feature without building a new paywall.
 */
public final class PremiumPaywall {
    private PremiumPaywall() {}

    /** Perk rows shown inside the sheet. */
    private static final String[][] PERKS = {
            {"Unlimited connection time", "Free plan: 3 hours total"},
            {"Premium servers", "Early access + every free server"},
            {"No ads anywhere", "Banner, interstitial and reward ads off"},
            {"All tunnel settings", "Kill switch, split tunneling, DNS presets"},
            {"Usage statistics", "Data usage history with charts"},
            {"Monthly Wrap", "A private calendar-based connection recap with shareable visuals"},
            {"Scheduled connects", "Up to 5 automatic connect times"},
            {"Connection retries", "Up to 10 connection retries (Free: 3), adjustable"},
            {"App lock + cloud sync", "Biometric lock and settings backup"},
            {"Community posting", "Share feedback, vote for features"},
    };

    /** Comparison rows: label, free column, premium column. */
    private static final String[][] COMPARE = {
            {"Connection time", "3 hours", "Unlimited"},
            {"Servers", "Free only", "All + early access"},
            {"Ads", "Shown", "Removed"},
            {"Data usage stats", "Today only", "Full history"},
            {"Cloud sync", "—", "All devices"},
            {"Community posting", "Read only", "Post + vote"},
    };

    /**
     * Shows the unified paywall for a locked feature.
     * @param onDismiss optional callback when the sheet closes
     */
    public static void show(final Activity activity, String featureName, final Runnable onDismiss) {
        if (activity == null || activity.isFinishing()) return;
        if (AccountManager.isPremium(activity)) {
            if (onDismiss != null) onDismiss.run();
            return;
        }
        com.nusantara.injector.util.FeatureStats.track("premium_view_paywall", "feature", featureName == null ? "" : featureName);
        final View veil = BlurOverlay.show(activity);
        View root = LayoutInflater.from(activity).inflate(R.layout.sheet_premium_paywall, null);
        final BottomSheetDialog dialog = new BottomSheetDialog(activity);
        dialog.setContentView(root);
        stripSheetBackdrop(dialog, root);

        ImageView icon = root.findViewById(R.id.paywall_icon);
        icon.setImageResource(R.drawable.ic_pref_star);
        TextView title = root.findViewById(R.id.paywall_title);
        // short feature names get the "… is a Premium feature" wrapper;
        // long caller-provided sentences (e.g. community prompts) show as-is
        if (featureName == null || featureName.isEmpty()) {
            title.setText(R.string.ace_premium_hero_title);
        } else if (featureName.trim().split("\\s+").length <= 4) {
            title.setText(activity.getString(R.string.ace_paywall_title, featureName));
        } else {
            title.setText(featureName);
        }
        TextView body = root.findViewById(R.id.paywall_body);
        body.setText(R.string.ace_paywall_pitch);
        root.findViewById(R.id.paywall_reward_card).setVisibility(View.GONE);

        // perk list
        LinearLayout perks = root.findViewById(R.id.paywall_features);
        for (String[] perk : PERKS) {
            perks.addView(perkRow(activity, perk[0], perk[1]));
        }
        perks.setVisibility(View.VISIBLE);

        // comparison table
        LinearLayout compare = root.findViewById(R.id.paywall_compare);
        compare.addView(compareHeader(activity));
        for (String[] row : COMPARE) {
            compare.addView(compareRow(activity, row[0], row[1], row[2]));
        }
        compare.setVisibility(View.VISIBLE);

        // subscribe button: guests must sign in with Google first
        Button subscribe = root.findViewById(R.id.paywall_subscribe);
        TextView subscribeNote = root.findViewById(R.id.paywall_subscribe_note);
        if (AccountManager.isAuthenticated(activity)) {
            subscribe.setOnClickListener(v -> {
                dialog.dismiss();
                PolarBilling.openCheckout(activity);
            });
        } else {
            subscribe.setText(R.string.ace_sign_in_google_to_subscribe);
            subscribe.setOnClickListener(v -> {
                dialog.dismiss();
                activity.startActivity(new android.content.Intent(activity,
                        OnboardingActivity.class));
            });
        }
        subscribe.setVisibility(View.VISIBLE);
        subscribeNote.setVisibility(View.VISIBLE);

        Button primary = root.findViewById(R.id.paywall_primary);
        primary.setText(R.string.ace_redeem_button);
        primary.setOnClickListener(v -> {
            dialog.dismiss();
            activity.startActivity(new android.content.Intent(activity, AccountActivity.class));
        });
        Button secondary = root.findViewById(R.id.paywall_secondary);
        secondary.setVisibility(View.GONE);
        root.findViewById(R.id.paywall_dismiss).setOnClickListener(v -> dialog.dismiss());

        dialog.setOnDismissListener(d -> {
            BlurOverlay.hide(activity, veil);
            if (onDismiss != null) onDismiss.run();
        });
        dialog.show();
    }

    private static LinearLayout perkRow(Activity a, String title, String detail) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(a, 7);
        row.setLayoutParams(lp);

        ImageView check = new ImageView(a);
        check.setImageResource(R.drawable.ic_pref_star);
        check.setColorFilter(AceUi.gold(a));
        int s = dp(a, 16);
        check.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        row.addView(check);

        LinearLayout text = new LinearLayout(a);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(a, 10);
        text.setLayoutParams(tlp);

        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(AceUi.txt(a));
        t.setTextSize(13.5f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        text.addView(t);

        TextView d = new TextView(a);
        d.setText(detail);
        d.setTextColor(AceUi.mut(a));
        d.setTextSize(11.5f);
        text.addView(d);

        row.addView(text);
        return row;
    }

    private static LinearLayout compareHeader(Activity a) {
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.addView(compareCell(a, "", 0, 1f, true));
        head.addView(compareCell(a, "FREE", 0, 0.42f, true));
        head.addView(compareCell(a, "PREMIUM", 0, 0.58f, true));
        return head;
    }

    private static LinearLayout compareRow(Activity a, String label, String free, String premium) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(compareCell(a, label, dp(a, 8), 1f, false));
        row.addView(compareCell(a, free, dp(a, 8), 0.42f, false));
        TextView p = compareCell(a, premium, dp(a, 8), 0.58f, false);
        p.setTextColor(AceUi.gold(a));
        p.setTypeface(null, android.graphics.Typeface.BOLD);
        row.addView(p);
        return row;
    }

    private static TextView compareCell(Activity a, String text, int top, float weight,
                                        boolean header) {
        TextView cell = new TextView(a);
        cell.setText(text);
        cell.setTextSize(header ? 10.5f : 12f);
        cell.setTextColor(header ? AceUi.mut(a) : AceUi.txt(a));
        cell.setTypeface(null, header ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        cell.setPadding(0, top, dp(a, 6), 0);
        cell.setSingleLine(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
        cell.setLayoutParams(lp);
        return cell;
    }

    private static void stripSheetBackdrop(BottomSheetDialog dialog, View sheetRoot) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        }
        View parent = sheetRoot.getParent() instanceof View ? (View) sheetRoot.getParent() : null;
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);
    }

    private static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }
}
