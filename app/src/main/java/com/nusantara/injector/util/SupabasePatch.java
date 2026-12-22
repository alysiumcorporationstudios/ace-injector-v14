package com.nusantara.injector.util;

import android.content.Context;

import com.nusantara.injector.account.AccountManager;

import org.json.JSONObject;

/**
 * The ONLY profile write allowed by the server contract: display_name.
 * Everything else on profiles (plan, expiry, email) is server-managed.
 */
public final class SupabasePatch {

    public interface Callback {
        void done(boolean ok, String message);
    }

    private SupabasePatch() {}

    /** PATCH /rest/v1/profiles?id=eq.<uid> {display_name}. */
    public static void patchDisplayName(Context context, String newName, Callback callback) {
        new Thread(() -> {
            try {
                String uid = AccountManager.userId(context);
                if (uid == null || uid.isEmpty()) {
                    post(callback, false, "Not signed in");
                    return;
                }
                JSONObject body = new JSONObject().put("display_name", newName);
                AceApi.patch("/rest/v1/profiles?id=eq." + AceApi.enc(uid), body, context);
                post(callback, true, "Saved");
            } catch (Throwable e) {
                post(callback, false, e.getMessage() == null ? "Request failed" : e.getMessage());
            }
        }, "profile-patch").start();
    }

    private static void post(final Callback cb, final boolean ok, final String msg) {
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        main.post(() -> {
            if (cb != null) cb.done(ok, msg);
        });
    }
}
