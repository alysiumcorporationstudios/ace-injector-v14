package com.nusantara.injector.account;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.nusantara.injector.activities.ConfigGeralActivity;
import com.nusantara.injector.util.FontSetting;
import com.nusantara.injector.util.PolarBilling;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Account & Plan: profile, plan status, redeem-code entry, Polar subscription
 * (checkout + auto-activation polling) and session controls. Built on the
 * activity_account.xml layout.
 */
public class AccountActivity extends androidx.appcompat.app.AppCompatActivity {
    private EditText codeInput;
    private final Handler pollHandler = new Handler(Looper.getMainLooper());
    private Runnable pollRunner;
    private int pollCount;
    private boolean checkoutOpened;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FontSetting.apply(this);
        ThemeBars.apply(this);
        setContentView(R.layout.activity_account);
        findViewById(R.id.account_back).setOnClickListener(v -> finish());
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        // plan state is changed server-side (Polar webhook); sync it on return
        refreshPlan(false);
        if (checkoutOpened && !AccountManager.isPremium(this)) {
            startPolling();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPolling();
    }

    private void render() {
        boolean premium = AccountManager.isPremium(this);
        boolean authenticated = AccountManager.isAuthenticated(this);

        // profile
        TextView avatar = findViewById(R.id.account_avatar);
        String name = AccountManager.displayName(this);
        avatar.setText(name == null || name.isEmpty() ? "A" : name.substring(0, 1).toUpperCase());
        TextView nameView = findViewById(R.id.account_name);
        nameView.setText(name);
        TextView email = findViewById(R.id.account_email);
        String mail = AccountManager.email(this);
        if (authenticated && mail != null && !mail.isEmpty()) {
            email.setText(mail);
        } else {
            email.setText(R.string.ace_guest_session);
        }

        // plan card — shows "Premium until <date>" / "Lifetime" / free time left
        TextView plan = findViewById(R.id.account_plan);
        plan.setText(premium ? R.string.ace_plan_premium : R.string.ace_plan_free);
        TextView planDetail = findViewById(R.id.account_plan_detail);
        if (premium) {
            String detail = PremiumGate.expiryLabel(this);
            long since = AccountManager.premiumSince(this);
            if (since > 0) {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                        "d MMM yyyy", java.util.Locale.getDefault());
                detail += "  ·  member since " + f.format(new java.util.Date(since));
            }
            long verified = AccountManager.verifiedAt(this);
            if (verified > 0) {
                java.text.SimpleDateFormat vf = new java.text.SimpleDateFormat(
                        "d MMM yyyy", java.util.Locale.getDefault());
                detail += "\nPremium verified " + vf.format(new java.util.Date(verified));
            }
            planDetail.setText(detail);
        } else if (AccountManager.needsOnlineRefresh(this)) {
            planDetail.setText("Connect to the internet once to refresh your Premium.");
        } else {
            planDetail.setText(getString(R.string.ace_still_free_time,
                    ConnectionTimeManager.label(this)));
        }
        TextView freeTime = findViewById(R.id.account_free_time);
        if (premium) {
            freeTime.setText(R.string.ace_plan_premium);
        } else {
            freeTime.setText(ConnectionTimeManager.label(this));
        }

        // cloud sync status (premium)
        TextView syncStatus = findViewById(R.id.account_sync_status);
        if (premium) {
            syncStatus.setText(com.nusantara.injector.util.CloudSyncManager
                    .lastSyncLabel(this));
            syncStatus.setVisibility(View.VISIBLE);
        } else {
            syncStatus.setVisibility(View.GONE);
        }

        // my devices card (signed-in only)
        LinearLayout devicesCard = findViewById(R.id.account_devices_card);
        Button devicesOpen = findViewById(R.id.account_devices_open);
        if (authenticated) {
            devicesCard.setVisibility(View.VISIBLE);
            devicesOpen.setOnClickListener(v ->
                    com.nusantara.injector.util.DeviceRegistry.showDeviceSheet(this, false));
        } else {
            devicesCard.setVisibility(View.GONE);
        }

        // referrals card (signed-in only)
        LinearLayout referralsCard = findViewById(R.id.account_referrals_card);
        if (authenticated) {
            referralsCard.setVisibility(View.VISIBLE);
            setupReferrals();
        } else {
            referralsCard.setVisibility(View.GONE);
        }

        // Polar subscription card: hidden for premium; guests get sign-in first
        LinearLayout subscribeCard = findViewById(R.id.account_subscribe_card);
        Button subscribe = findViewById(R.id.account_subscribe);
        TextView manage = findViewById(R.id.account_manage_subscription);
        subscribeCard.setVisibility(premium ? View.GONE : View.VISIBLE);
        manage.setVisibility(premium ? View.VISIBLE : View.GONE);
        if (premium) {
            manage.setOnClickListener(v -> PolarBilling.openPortal(this));
        } else if (authenticated) {
            subscribe.setText(R.string.ace_subscribe_button);
            subscribe.setOnClickListener(v -> {
                checkoutOpened = true;
                PolarBilling.openCheckout(this);
            });
        } else {
            subscribe.setText(R.string.ace_subscribe_guest);
            subscribe.setOnClickListener(v ->
                    startActivity(new Intent(this, OnboardingActivity.class)));
        }
        findViewById(R.id.account_paid_refresh).setOnClickListener(v -> refreshPlan(true));

        // redeem / sign-in sections
        LinearLayout redeemSection = findViewById(R.id.account_redeem_section);
        LinearLayout signinSection = findViewById(R.id.account_signin_section);
        redeemSection.setVisibility(authenticated ? View.VISIBLE : View.GONE);
        signinSection.setVisibility(authenticated ? View.GONE : View.VISIBLE);

        codeInput = findViewById(R.id.account_code_input);
        Button redeem = findViewById(R.id.account_redeem);
        redeem.setOnClickListener(v -> tryRedeem());

        findViewById(R.id.account_signin).setOnClickListener(v ->
                startActivity(new Intent(this, OnboardingActivity.class)));
        findViewById(R.id.account_view_benefits).setOnClickListener(v -> {
            // perks comparison via the ONE paywall sheet for free users;
            // premium members get the full benefits screen
            if (AccountManager.isPremium(this)) {
                startActivity(new Intent(this, PremiumActivity.class));
            } else {
                PremiumPaywall.show(this, null, null);
            }
        });
        findViewById(R.id.account_preferences).setOnClickListener(v -> {
            Intent i = new Intent(this, ConfigGeralActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        });

        Button logout = findViewById(R.id.account_logout);
        logout.setVisibility(authenticated ? View.VISIBLE : View.GONE);
        logout.setOnClickListener(v -> {
            // ACE: server-delivered V2Ray configs (the encrypted reconnect
            // cache) are wiped on sign-out — they are tied to the account.
            try {
                com.nusantara.injector.v2ray.AceServerV2Ray.wipeServerProfiles(this);
            } catch (Throwable ignored) {
            }
            AccountManager.logout(this);
            Toast.makeText(this, "Logged out", Toast.LENGTH_SHORT).show();
            render();
        });
    }

    /** Invite Friends: list active/redeemed/revoked codes and redeem a friend code. */
    private void setupReferrals() {
        TextView codeView = findViewById(R.id.referrals_code);
        TextView invited = findViewById(R.id.referrals_invited);
        Button copy = findViewById(R.id.referrals_copy);
        Button share = findViewById(R.id.referrals_share);
        Button generate = findViewById(R.id.referrals_generate);
        final String[] activeCode = {""};
        codeView.setText("Invite Friends");
        invited.setText("Loading codes…");

        com.nusantara.injector.util.AceApi.getAsync(this,
                "/rest/v1/invite_codes?select=code,status,redeemed_at,revoked_at,created_at&order=created_at.desc",
                (ok, result, error) -> {
                    if (!ok || !(result instanceof org.json.JSONArray)) {
                        invited.setText(error == null ? "Could not load invite codes" : error.getMessage());
                        return;
                    }
                    org.json.JSONArray rows = (org.json.JSONArray) result;
                    int used = 0;
                    String latest = "";
                    LinearLayout card = findViewById(R.id.account_referrals_card);
                    View oldList = card.findViewWithTag("invite_code_list");
                    if (oldList != null) card.removeView(oldList);
                    LinearLayout list = new LinearLayout(this);
                    list.setTag("invite_code_list");
                    list.setOrientation(LinearLayout.VERTICAL);
                    int insertAt = card.indexOfChild(findViewById(R.id.referrals_apply_section));
                    for (int i = 0; i < rows.length(); i++) {
                        org.json.JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        String status = row.optString("status", "active").toLowerCase(java.util.Locale.US);
                        String value = row.optString("code", "");
                        if (!"revoked".equals(status)) used++;
                        if (latest.isEmpty() && "active".equals(status)) latest = value;
                        LinearLayout line = new LinearLayout(this);
                        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
                        line.setPadding(0, 8, 0, 8);
                        TextView label = new TextView(this);
                        label.setText(value + "  •  " + ("redeemed".equals(status) ?
                                "Redeemed " + row.optString("redeemed_at", "") :
                                ("revoked".equals(status) ? "Revoked" : "Active")));
                        label.setTextColor("active".equals(status)
                                ? androidx.core.content.ContextCompat.getColor(this, R.color.ace_green)
                                : ("revoked".equals(status)
                                ? androidx.core.content.ContextCompat.getColor(this, R.color.ace_red)
                                : androidx.core.content.ContextCompat.getColor(this, R.color.ace_muted)));
                        line.addView(label, new LinearLayout.LayoutParams(0,
                                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                        if ("active".equals(status)) {
                            Button rowShare = new Button(this);
                            rowShare.setText("Share"); rowShare.setAllCaps(false);
                            rowShare.setOnClickListener(v -> {
                                Intent shareIntent = new Intent(Intent.ACTION_SEND).setType("text/plain")
                                        .putExtra(Intent.EXTRA_TEXT, "Use my ACE Injector invite code: " + value);
                                startActivity(Intent.createChooser(shareIntent, "Share invite code"));
                                com.nusantara.injector.util.FeatureStats.track("invite_code_shared");
                            });
                            line.addView(rowShare);
                            Button revoke = new Button(this);
                            revoke.setText("Revoke"); revoke.setAllCaps(false);
                            revoke.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this)
                                    .setMessage("Revoke this code? Friends will no longer be able to use it.")
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .setPositiveButton("Revoke", (d, w) -> revokeInvite(value))
                                    .show());
                            line.addView(revoke);
                        }
                        list.addView(line);
                    }
                    card.addView(list, Math.max(0, insertAt));
                    activeCode[0] = latest;
                    invited.setText(used + " / 10 codes used");
                    codeView.setText(latest.isEmpty() ? "No active code — tap Copy to generate" : latest);
                    copy.setEnabled(used < 10);
                    generate.setEnabled(used < 10);
                });

        generate.setOnClickListener(v -> createInviteCode());

        copy.setOnClickListener(v -> {
            if (!activeCode[0].isEmpty()) {
                android.content.ClipboardManager clip = (android.content.ClipboardManager)
                        getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                clip.setPrimaryClip(android.content.ClipData.newPlainText("invite", activeCode[0]));
                Toast.makeText(this, "Invite code copied", Toast.LENGTH_SHORT).show();
                return;
            }
            com.nusantara.injector.util.AceApi.rpcAsync(this, "create_invite_code", null,
                    (ok, result, error) -> {
                        if (!ok) { Toast.makeText(this, inviteError(error), Toast.LENGTH_LONG).show(); return; }
                        org.json.JSONObject row = result instanceof org.json.JSONObject
                                ? (org.json.JSONObject) result : new org.json.JSONObject();
                        activeCode[0] = row.optString("code", "");
                        codeView.setText(activeCode[0]);
                        invited.setText(row.optInt("used", 0) + " / " + row.optInt("limit", 10) + " codes used");
                        Toast.makeText(this, "Invite code created", Toast.LENGTH_SHORT).show();
                    });
        });
        share.setOnClickListener(v -> {
            if (activeCode[0].isEmpty()) return;
            Intent shareIntent = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "Use my ACE Injector invite code: " + activeCode[0]);
            startActivity(Intent.createChooser(shareIntent, "Share invite code"));
            com.nusantara.injector.util.FeatureStats.track("invite_code_shared");
        });

        LinearLayout applySection = findViewById(R.id.referrals_apply_section);
        long created = AccountManager.createdAt(this);
        boolean eligible = created > 0 && System.currentTimeMillis() - created < 7L * 24 * 60 * 60 * 1000;
        applySection.setVisibility(eligible ? View.VISIBLE : View.GONE);
        EditText input = findViewById(R.id.referrals_input);
        Button apply = findViewById(R.id.referrals_apply);
        apply.setOnClickListener(v -> {
            String entered = input.getText().toString().trim();
            if (entered.isEmpty()) return;
            apply.setEnabled(false);
            org.json.JSONObject body = new org.json.JSONObject();
            try { body.put("p_code", entered); } catch (Throwable ignored) { }
            com.nusantara.injector.util.AceApi.rpcAsync(this, "apply_referral", body, (success, result, error) -> {
                apply.setEnabled(true);
                if (success) {
                    Toast.makeText(this, "+3 days Premium added", Toast.LENGTH_LONG).show();
                    input.setText("");
                    refreshPlan(false);
                    render();
                } else Toast.makeText(this, inviteError(error), Toast.LENGTH_LONG).show();
            });
        });
    }

    private void revokeInvite(String code) {
        org.json.JSONObject body = new org.json.JSONObject();
        try { body.put("p_code", code); } catch (Throwable ignored) { }
        com.nusantara.injector.util.AceApi.rpcAsync(this, "revoke_invite_code", body,
                (ok, result, error) -> {
                    if (ok) { Toast.makeText(this, "Invite code revoked", Toast.LENGTH_SHORT).show(); render(); }
                    else Toast.makeText(this, inviteError(error), Toast.LENGTH_LONG).show();
                });
    }

    private void createInviteCode() {
        com.nusantara.injector.util.AceApi.rpcAsync(this, "create_invite_code", null,
                (ok, result, error) -> {
                    if (!ok) {
                        Toast.makeText(this, inviteError(error), Toast.LENGTH_LONG).show();
                        return;
                    }
                    Toast.makeText(this, "Invite code created", Toast.LENGTH_SHORT).show();
                    render();
                });
    }

    private String inviteError(com.nusantara.injector.util.AceApi.ApiError error) {
        if (error == null) return "Invite request failed";
        String code = error.code;
        if ("ALREADY_REDEEMED".equals(code)) return "This code has already been redeemed";
        if ("CODE_REVOKED".equals(code)) return "This code is no longer valid";
        if ("INVALID_CODE".equals(code)) return "Invalid invite code";
        if ("OWN_CODE".equals(code)) return "You can't use your own code";
        if ("ALREADY_USED".equals(code)) return "You already used an invite code";
        if ("TOO_LATE".equals(code)) return "Invite codes only work in your first 7 days";
        if ("LIMIT_REACHED".equals(code)) return "You've reached 10 codes. Revoke an unused code to free a slot (revoked codes don't count)";
        if ("SIGN_IN_REQUIRED".equals(code)) return "Please sign in with Google first";
        return error.getMessage();
    }

    /** Small confetti burst on a successful referral. */
    private void confetti() {
        try {
            android.widget.FrameLayout content = findViewById(android.R.id.content);
            com.nusantara.injector.view.ConfettiView confetti =
                    new com.nusantara.injector.view.ConfettiView(this);
            content.addView(confetti, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
            confetti.start();
            new Handler(Looper.getMainLooper()).postDelayed(confetti::stop, 2600);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Re-reads plan state from the server. When announcing (manual refresh or
     * checkout return) the result is surfaced as a toast.
     */
    private void refreshPlan(final boolean announce) {
        if (!AccountManager.isAuthenticated(this)) {
            return;
        }
        SupabaseAccountClient.refreshPlan(this, (ok, msg) -> {
            render();
            if (AccountManager.isPremium(this)) {
                stopPolling();
                if (announce || checkoutOpened) {
                    checkoutOpened = false;
                    Toast.makeText(this, R.string.ace_premium_activated, Toast.LENGTH_LONG).show();
                }
            } else if (!ok && announce) {
                Toast.makeText(this, R.string.ace_plan_refresh_failed, Toast.LENGTH_LONG).show();
            }
        });
    }

    /** After checkout: poll every 5 seconds for up to 2 minutes until premium shows up. */
    private void startPolling() {
        stopPolling();
        pollCount = 0;
        pollRunner = new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (AccountManager.isPremium(AccountActivity.this) || pollCount >= 24) {
                    stopPolling();
                    return;
                }
                pollCount++;
                SupabaseAccountClient.refreshPlan(AccountActivity.this, (ok, msg) -> {
                    if (ok && AccountManager.isPremium(AccountActivity.this)) {
                        stopPolling();
                        checkoutOpened = false;
                        Toast.makeText(AccountActivity.this,
                                R.string.ace_premium_activated, Toast.LENGTH_LONG).show();
                        render();
                    }
                });
                pollHandler.postDelayed(this, 5000L);
            }
        };
        pollHandler.postDelayed(pollRunner, 5000L);
    }

    private void stopPolling() {
        if (pollRunner != null) {
            pollHandler.removeCallbacks(pollRunner);
        }
        pollRunner = null;
    }

    private void tryRedeem() {
        if (codeInput == null) return;
        String code = codeInput.getText().toString().trim();
        if (code.isEmpty()) {
            Toast.makeText(this, "Enter a code", Toast.LENGTH_SHORT).show();
            return;
        }
        Button redeem = findViewById(R.id.account_redeem);
        redeem.setEnabled(false);
        SupabaseAccountClient.redeem(this, code, (ok, msg) -> {
            redeem.setEnabled(true);
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            if (ok) render();
        });
    }
}
