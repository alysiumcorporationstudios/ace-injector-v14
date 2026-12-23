package com.nusantara.injector.util;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.nusantara.injector.account.AccountManager;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

import vpn.aceinjector.pro.by.toxicdeemodder.R;

/**
 * Polar subscription links. Checkout is opened in the external browser with
 * the signed-in Google email pre-filled; the plan itself changes only via the
 * Polar webhook on the server, which the app picks up through refreshPlan().
 */
public final class PolarBilling {
    private static final String CHECKOUT_URL =
            "https://buy.polar.sh/polar_cl_SuVck63UilY9gF9GoJDhKGsfVFGRea4in5Khx3TclEf";
    private static final String PORTAL_URL =
            "https://polar.sh/alysium-corp-studio-za-inc/portal";

    private PolarBilling() {}

    /** Opens the Polar checkout pre-filled with the signed-in email address. */
    public static void openCheckout(Activity activity) {
        FeatureStats.track("premium_checkout_click");
        String url = CHECKOUT_URL;
        try {
            String email = AccountManager.email(activity);
            if (email != null && email.trim().length() > 0) {
                url += "?customer_email=" + URLEncoder.encode(email.trim(), "UTF-8");
            }
        } catch (UnsupportedEncodingException ignored) {
        }
        open(activity, url);
    }

    /** Polar customer portal (cancel / update card). Premium members only. */
    public static void openPortal(Activity activity) {
        open(activity, PORTAL_URL);
    }

    private static void open(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable e) {
            Toast.makeText(activity, R.string.ace_no_browser, Toast.LENGTH_SHORT).show();
        }
    }
}
