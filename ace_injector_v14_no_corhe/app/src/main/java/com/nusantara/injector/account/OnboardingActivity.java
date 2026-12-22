package com.nusantara.injector.account;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ViewFlipper;

import androidx.core.content.ContextCompat;

import com.nusantara.injector.MainActivity;
import com.nusantara.injector.security.SecurityIntegrityChecker;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * First-time launcher: Welcome > Privacy > Security. Built on the
 * activity_onboarding.xml layout with page transitions and a live
 * environment report on the security page.
 */
public class OnboardingActivity extends androidx.appcompat.app.AppCompatActivity {
    private static final int REQUEST_NOTIFICATIONS = 41;
    private static final int REQUEST_STORAGE = 42;
    private static final int PAGES = 3;
    private boolean notifAsked;

    private ViewFlipper flipper;
    private ImageView hero;
    private TextView step;
    private final int[] heroes = {R.drawable.ic_pref_star, R.drawable.ic_lock,
            R.drawable.ic_security_check};
    private final int[] heroTints = {R.color.ace_gold, R.color.ace_accent, R.color.ace_green};

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        com.nusantara.injector.util.FontSetting.apply(this);
        ThemeBars.apply(this);
        setContentView(R.layout.activity_onboarding);

        flipper = findViewById(R.id.onboarding_flipper);
        hero = findViewById(R.id.onboarding_hero);
        step = findViewById(R.id.onboarding_step);
        flipper.setInAnimation(AnimationUtils.loadAnimation(this, android.R.anim.slide_in_left));
        flipper.setOutAnimation(AnimationUtils.loadAnimation(this, android.R.anim.slide_out_right));

        findViewById(R.id.onboarding_permissions).setOnClickListener(v -> requestPermissionsGuide());
        findViewById(R.id.onboarding_guest).setOnClickListener(v -> {
            AccountManager.setGuest(this);
            openMain();
        });
        findViewById(R.id.onboarding_google).setOnClickListener(v -> signIn());
        findViewById(R.id.onboarding_next).setOnClickListener(v -> nextPage());

        renderPage();
        handleCallback(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleCallback(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionUi();
    }

    /** Human readable names of the permissions the guide asks for that are still missing. */
    private java.util.List<String> missingPermissions() {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            out.add("Notifications");
        }
        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) out.add("Files access");
        } else if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                || (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)) {
            out.add("Storage");
        }
        return out;
    }

    private void refreshPermissionUi() {
        java.util.List<String> missing = missingPermissions();
        TextView grant = findViewById(R.id.onboarding_permissions);
        if (grant != null) {
            grant.setText(missing.isEmpty()
                    ? "\u2713 All permissions granted"
                    : "Grant permissions (" + missing.size() + " left)");
        }
        Button next = findViewById(R.id.onboarding_next);
        if (next != null) {
            boolean locked = gateActive() && flipper.getDisplayedChild() == 1 && !missing.isEmpty();
            next.setAlpha(locked ? 0.45f : 1f);
        }
    }

    private void nextPage() {
        int current = flipper.getDisplayedChild();
        if (current == 1 && gateActive()) {
            java.util.List<String> missing = missingPermissions();
            if (!missing.isEmpty()) {
                Toast.makeText(this, "Please allow all permissions to continue: "
                        + android.text.TextUtils.join(", ", missing), Toast.LENGTH_LONG).show();
                requestPermissionsGuide();
                return;
            }
        }
        if (current < PAGES - 1) {
            flipper.setDisplayedChild(current + 1);
            renderPage();
        } else {
            AccountManager.setGuest(this);
            openMain();
        }
    }

    private void renderPage() {
        int page = flipper.getDisplayedChild();
        step.setText(getString(R.string.ace_onboarding_step, page + 1));
        hero.setImageResource(heroes[page]);
        hero.setColorFilter(ContextCompat.getColor(this, heroTints[page]));
        hero.setScaleX(0.85f);
        hero.setScaleY(0.85f);
        hero.animate().scaleX(1f).scaleY(1f).setDuration(320).start();

        // dots
        int[] dots = {R.id.dot_0, R.id.dot_1, R.id.dot_2};
        for (int i = 0; i < dots.length; i++) {
            findViewById(dots[i]).setBackgroundResource(
                    i == page ? R.drawable.bg_ace_button : R.drawable.bg_ace_chip);
        }

        // button label: last page switches to continue-as-guest wording
        Button next = findViewById(R.id.onboarding_next);
        next.setText(page == PAGES - 1
                ? R.string.ace_continue_as_guest
                : R.string.start);

        if (page == 2) renderSecurity();
        refreshPermissionUi();
    }

    private void renderSecurity() {
        SecurityIntegrityChecker.Report report = SecurityIntegrityChecker.check(this);
        TextView summary = findViewById(R.id.onboarding_security_summary);
        summary.setText(report.summary);
        LinearLayout rows = findViewById(R.id.onboarding_security_rows);
        rows.removeAllViews();
        rows.addView(pillarView(getString(R.string.ace_pillar_protected_title),
                report.rooted ? "Root access was detected. Avoid entering sensitive credentials on a modified device."
                        : "No root signal detected.", R.drawable.ic_pref_shield, report.rooted));
        rows.addView(pillarView("Environment",
                report.emulator ? "This looks like an emulator or test environment."
                        : "This looks like a physical production device.",
                R.drawable.ic_pref_gauge, report.emulator));
        rows.addView(pillarView("App integrity",
                (report.debugger || report.debuggable)
                        ? "Debugging indicators are active. Security-sensitive features stay limited."
                        : "The installed app is not marked debuggable.",
                R.drawable.ic_pref_terminal, report.debugger || report.debuggable));
    }

    private View pillarView(String title, String body, int iconRes, boolean warning) {
        LinearLayout box = (LinearLayout) getLayoutInflater().inflate(R.layout.view_ace_pillar, null);
        ImageView icon = box.findViewById(R.id.pillar_icon);
        icon.setImageResource(iconRes);
        icon.setColorFilter(ContextCompat.getColor(this,
                warning ? R.color.ace_gold : R.color.ace_green));
        TextView t = box.findViewById(R.id.pillar_title);
        t.setText(title);
        TextView b = box.findViewById(R.id.pillar_body);
        b.setText(body);
        return box;
    }

    private void handleCallback(Intent intent) {
        Uri data = intent == null ? null : intent.getData();
        if (data != null && "aceinjector".equals(data.getScheme())) {
            SupabaseAccountClient.completeOAuth(this, data, (ok, message) -> {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                if (ok) {
                    // cloud sync: pull this account's settings right after sign-in
                    new Thread(() -> com.nusantara.injector.util.CloudSyncManager
                            .pullBlocking(this), "cloud-pull-signin").start();
                    openMain();
                }
            });
        }
    }

    private void signIn() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(SupabaseAccountClient.googleAuthorizeUrl(this))));
        } catch (Throwable e) {
            Toast.makeText(this, "Unable to open Google sign-in", Toast.LENGTH_LONG).show();
        }
    }

    private void requestPermissionsGuide() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            if (notifAsked && !shouldShowRequestPermissionRationale(
                    Manifest.permission.POST_NOTIFICATIONS)) {
                // denied with "don't ask again": the system dialog won't show, open settings
                try {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                } catch (Throwable ignored) { }
                return;
            }
            notifAsked = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATIONS);
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Throwable t) {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                    } catch (Throwable ignored) { }
                }
                return;
            }
        } else if (!missingPermissions().isEmpty()) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_STORAGE);
            return;
        }
        Toast.makeText(this, "All permissions are granted", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshPermissionUi();
        // keep walking the user through whatever is still missing
        if (!missingPermissions().isEmpty() && requestCode == REQUEST_NOTIFICATIONS
                && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            requestPermissionsGuide();
        }
    }

    /** Permissions are mandatory only the very first time through onboarding. */
    private boolean gateActive() {
        return !getSharedPreferences("ace_features", MODE_PRIVATE).getBoolean("onboarding_done", false);
    }

    private void openMain() {
        getSharedPreferences("ace_features", MODE_PRIVATE).edit().putBoolean("onboarding_done", true).apply();
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        finish();
    }
}
