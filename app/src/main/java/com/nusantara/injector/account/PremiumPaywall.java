package com.nusantara.injector.account;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import vpn.aceinjector.pro.by.toxicdeemodder.MainActivity;

/**
 * Bridges ported backend paywall triggers (premium server tap, device limit,
 * monthly wrap, unlimited favourites) into the Compose Premium flow.
 */
public final class PremiumPaywall {
    public interface HandlerCallback {
        void onShowPaywall(Activity activity, String feature, Runnable onDismissOrGranted);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile HandlerCallback callback;

    private PremiumPaywall() {}

    public static void setHandler(HandlerCallback cb) {
        callback = cb;
    }

    public static void show(final Activity activity, final String feature, final Runnable after) {
        MAIN.post(() -> {
            HandlerCallback cb = callback;
            if (cb != null) {
                cb.onShowPaywall(activity, feature == null ? "Premium" : feature, after);
                return;
            }
            if (activity != null) {
                try {
                    Intent i = new Intent(activity, MainActivity.class);
                    i.putExtra("ace_open_route", "premium");
                    i.putExtra("ace_paywall_feature", feature == null ? "Premium" : feature);
                    i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    activity.startActivity(i);
                } catch (Throwable ignored) {}
            }
        });
    }

    public static void show(Context context, String feature, Runnable after) {
        if (context instanceof Activity) {
            show((Activity) context, feature, after);
        } else if (context != null) {
            MAIN.post(() -> {
                HandlerCallback cb = callback;
                if (cb != null) {
                    cb.onShowPaywall(null, feature == null ? "Premium" : feature, after);
                    return;
                }
                try {
                    Intent i = new Intent(context, MainActivity.class);
                    i.putExtra("ace_open_route", "premium");
                    i.putExtra("ace_paywall_feature", feature == null ? "Premium" : feature);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    context.startActivity(i);
                } catch (Throwable ignored) {}
            });
        }
    }
}
