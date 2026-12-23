package com.nusantara.injector.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;

import androidx.appcompat.app.AppCompatActivity;

/**
 * APP LOCK (Premium): BiometricPrompt with device-credential fallback when
 * returning to the app after N seconds in the background, plus FLAG_SECURE so
 * the app preview is hidden in recents.
 *
 * Uses the platform BiometricPrompt (API 28+) with a device-credential
 * fallback; below API 28 it falls back to KeyguardManager's confirm-credential
 * screen. Every BaseActivity participates automatically.
 */
public final class AppLockManager {

    private static final int LOCK_TIMEOUT_MS = 10_000;
    private static long pausedAt;
    private static boolean unlockedThisSession;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AppLockManager() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) {
        return com.nusantara.injector.account.AccountManager.isPremium(c)
                && p(c).getBoolean("app_lock", false);
    }

    public static boolean hideInRecents(Context c) {
        return p(c).getBoolean("hide_recents", false);
    }

    public static void setEnabled(Context c, boolean on) {
        p(c).edit().putBoolean("app_lock", on).apply();
        if (on) unlockedThisSession = false;
    }

    /** BaseActivity.onCreate: FLAG_SECURE when the hide-in-recents switch is on. */
    public static void applyWindowFlags(Activity activity) {
        try {
            if (hideInRecents(activity)) {
                activity.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Throwable ignored) {
        }
    }

    /** BaseActivity.onResume: decide whether to show the lock overlay. */
    public static void onResume(final AppCompatActivity activity) {
        if (!enabled(activity)) return;
        long away = pausedAt == 0 ? 0 : System.currentTimeMillis() - pausedAt;
        if (unlockedThisSession && away < LOCK_TIMEOUT_MS) return;
        showLock(activity);
    }

    /** BaseActivity.onPause. */
    public static void onPause() {
        pausedAt = System.currentTimeMillis();
        MAIN.removeCallbacksAndMessages(null);
    }

    /** Shows the biometric prompt / credential screen. */
    private static void showLock(final AppCompatActivity activity) {
        if (activity.isFinishing()) return;
        if (hasCredentials(activity)) {
            unlockedThisSession = false;
            if (Build.VERSION.SDK_INT >= 28) {
                try {
                    android.hardware.biometrics.BiometricPrompt prompt =
                            new android.hardware.biometrics.BiometricPrompt.Builder(activity)
                                    .setTitle(activity.getString(
                                            vpn.aceinjector.pro.by.toxicdeemodder.R.string.lock_unlock_title))
                                    .setSubtitle(activity.getString(
                                            vpn.aceinjector.pro.by.toxicdeemodder.R.string.lock_unlock_subtitle))
                                    .setDeviceCredentialAllowed(true)
                                    .build();
                    prompt.authenticate(new android.os.CancellationSignal(),
                            activity.getMainExecutor(),
                            new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                                @Override
                                public void onAuthenticationSucceeded(
                                        android.hardware.biometrics.BiometricPrompt.AuthenticationResult result) {
                                    unlockedThisSession = true;
                                }

                                @Override
                                public void onAuthenticationError(int code, CharSequence errString) {
                                    if (code != 5) { // 5 = user cancelled, keep locked
                                        activity.finish();
                                    }
                                }
                            });
                    return;
                } catch (Throwable ignored) {
                }
            }
            // legacy credential screen
            try {
                android.app.KeyguardManager km = (android.app.KeyguardManager) activity
                        .getSystemService(Context.KEYGUARD_SERVICE);
                Intent intent = km.createConfirmDeviceCredentialIntent(
                        activity.getString(vpn.aceinjector.pro.by.toxicdeemodder.R.string.lock_unlock_title),
                        activity.getString(vpn.aceinjector.pro.by.toxicdeemodder.R.string.lock_unlock_subtitle));
                activity.startActivityForResult(intent, 9001);
            } catch (Throwable ignored) {
            }
        } else {
            // no screen lock set up: explain once
            if (!p(activity).getBoolean("lock_hint_shown", false)) {
                p(activity).edit().putBoolean("lock_hint_shown", true).apply();
                android.widget.Toast.makeText(activity,
                        vpn.aceinjector.pro.by.toxicdeemodder.R.string.lock_no_credentials,
                        android.widget.Toast.LENGTH_LONG).show();
            }
        }
    }

    /** BaseActivity.onActivityResult(9001): unlock on RESULT_OK. */
    public static boolean handleCredentialResult(AppCompatActivity activity,
                                                 int requestCode, int resultCode) {
        if (requestCode == 9001) {
            unlockedThisSession = resultCode == Activity.RESULT_OK;
            if (!unlockedThisSession) activity.finish();
            return true;
        }
        return false;
    }

    private static boolean hasCredentials(Context c) {
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager) c
                    .getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardSecure();
        } catch (Throwable e) {
            return false;
        }
    }
}
