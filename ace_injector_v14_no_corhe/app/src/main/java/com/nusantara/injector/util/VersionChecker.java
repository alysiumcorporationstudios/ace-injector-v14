package com.nusantara.injector.util;

import androidx.appcompat.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.Executors;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import vpn.aceinjector.by.toxicdeemodder.R;

public class VersionChecker {

    private static final String VERSION_URL = "https://raw.githubusercontent.com/alysiumcorporationstudios/ACE-versions/main/version.json";
    private static final String TAG = "VersionChecker";

    // Saved pref keys
    private static final String PREF_NAME = "ace_update_prefs";
    private static final String KEY_PENDING = "update_pending";
    private static final String KEY_CODE = "pending_version_code";
    private static final String KEY_NAME = "pending_version_name";
    private static final String KEY_MSG = "pending_message";
    private static final String KEY_URL = "pending_apk_url";

    private static boolean dialogShowing = false;

    public static void check(Context context) {
        checkWithProgress(context, false);
    }

    public static void checkWithProgress(Context context, boolean showLoading) {
        int currentCode = getCurrentVersionCode(context);
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);

        // A saved flag only counts while the installed version is still older.
        final boolean hasPending = prefs.getBoolean(KEY_PENDING, false);
        final boolean wasPending = hasPending && currentCode < prefs.getInt(KEY_CODE, 0);
        if (hasPending && !wasPending) {
            clearPending(context); // user already updated
        }

        // Offline: the saved flag is all we have, so keep enforcing it
        if (!isConnected(context)) {
            if (wasPending) {
                showSavedUpdate(context, prefs);
            } else if (showLoading) {
                Toast.makeText(context, "No internet connection", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        // Online: the server decides, so a stale saved flag can't block you
        ProgressDialog progressDialog = null;
        if (showLoading) {
            progressDialog = new ProgressDialog(context);
            progressDialog.setMessage("Checking for update...");
            progressDialog.setCancelable(false);
            progressDialog.show();
        }

        ProgressDialog finalDialog = progressDialog;
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                String urlWithCacheBuster = VERSION_URL + "?t=" + System.currentTimeMillis();
                Log.d(TAG, "Checking: " + urlWithCacheBuster);

                URL url = new URL(urlWithCacheBuster);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                conn.setUseCaches(false);
                conn.setRequestProperty("Cache-Control", "no-cache");
                conn.setRequestProperty("Pragma", "no-cache");
                conn.setRequestProperty("User-Agent", "ACE-Injector-Updater");

                int responseCode = conn.getResponseCode();
                Log.d(TAG, "Response code: " + responseCode);

                if (responseCode != 200) {
                    throw new Exception("HTTP " + responseCode);
                }

                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null)
                    sb.append(line);
                reader.close();

                String jsonStr = sb.toString();
                Log.d(TAG, "JSON: " + jsonStr);

                JSONObject json = new JSONObject(jsonStr);
                int latestCode = json.getInt("versionCode");
                String latestName = json.getString("versionName");
                String message = json.optString("updateMessage", "New update available!");
                String apkUrl = json.getString("apkUrl");
                boolean forceUpdate = json.optBoolean("forceUpdate", false);

                Log.d(TAG, "Current: " + currentCode + " Latest: " + latestCode);

                new Handler(Looper.getMainLooper()).post(() -> {
                    if (finalDialog != null && finalDialog.isShowing())
                        finalDialog.dismiss();

                    if (latestCode > currentCode) {
                        // Newer version exists: save it. Once detected, it stays forced.
                        savePending(context, latestCode, latestName, message, apkUrl);
                        showDialog(context, latestName, message, apkUrl, forceUpdate || wasPending);
                        UpdateCheckService.schedule(context);
                    } else {
                        // Server says there's no newer version: lift any old block
                        clearPending(context);
                        if (showLoading) {
                            Toast.makeText(context,
                                    "You are on the latest version (v" + currentCode + ")",
                                    Toast.LENGTH_SHORT).show();
                        }
                        Log.d(TAG, "Up to date");
                    }
                });

            } catch (Exception e) {
                Log.e(TAG, "Check failed", e);
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (finalDialog != null && finalDialog.isShowing())
                        finalDialog.dismiss();
                    if (wasPending) {
                        showSavedUpdate(context, prefs); // couldn't verify, so keep enforcing
                    } else if (showLoading) {
                        Toast.makeText(context, "Failed to check update: " + e.getMessage(),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    /**
     * Card-style dialog, same look as the Telegram dialog. Not shown yet: call .show(). A null button text hides that button. content is an optional view added as a list.
     */
    static AlertDialog buildCardDialog(Context context, String icon, String title, String message,
            String primaryText, Runnable onPrimary, String secondaryText, Runnable onSecondary,
            String laterText, Runnable onLater, View content, boolean cancelable) {

        View view = LayoutInflater.from(context).inflate(R.layout.dialog_telegram_promo, null);
        final AlertDialog dialog = new AlertDialog.Builder(context).setView(view).create();
        dialog.setCancelable(cancelable);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        if (icon != null)
            ((TextView) view.findViewById(R.id.dlg_icon)).setText(icon);
        ((TextView) view.findViewById(R.id.dlg_title)).setText(title);

        TextView msg = (TextView) view.findViewById(R.id.dlg_message);
        if (message == null || message.length() == 0) {
            msg.setVisibility(View.GONE);
        } else {
            msg.setText(message);
        }

        bindCardButton(dialog, (TextView) view.findViewById(R.id.btn_official_channel), primaryText,
                onPrimary);
        bindCardButton(dialog, (TextView) view.findViewById(R.id.btn_chat_group), secondaryText,
                onSecondary);
        bindCardButton(dialog, (TextView) view.findViewById(R.id.btn_later), laterText, onLater);
        if (primaryText == null && secondaryText == null) {
            view.findViewById(R.id.dlg_buttons).setVisibility(View.GONE);
        }

        if (content != null) {
            ScrollView scroll = (ScrollView) view.findViewById(R.id.dlg_scroll);
            LinearLayout box = (LinearLayout) view.findViewById(R.id.dlg_content);
            box.addView(content);
            float d = context.getResources().getDisplayMetrics().density;
            content.measure(
                    View.MeasureSpec.makeMeasureSpec((int) (260 * d), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            scroll.getLayoutParams().height = Math.min(content.getMeasuredHeight(),
                    (int) (280 * d));
            scroll.setVisibility(View.VISIBLE);
        }
        return dialog;
    }

    private static void bindCardButton(final AlertDialog dialog, TextView button, String text,
            final Runnable action) {
        if (text == null) {
            button.setVisibility(View.GONE);
            return;
        }
        button.setText(text);
        button.setOnClickListener(v -> {
            dialog.dismiss();
            if (action != null)
                action.run();
        });
    }

    private static void showSavedUpdate(Context context, SharedPreferences prefs) {
        showDialog(context, prefs.getString(KEY_NAME, ""),
                prefs.getString(KEY_MSG, "New update available!"), prefs.getString(KEY_URL, ""),
                true);
    }

    private static void savePending(Context context, int code, String name, String msg,
            String apkUrl) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_PENDING, true).putInt(KEY_CODE, code).putString(KEY_NAME, name)
                .putString(KEY_MSG, msg).putString(KEY_URL, apkUrl).apply();
    }

    private static void clearPending(Context context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().remove(KEY_PENDING)
                .remove(KEY_CODE).remove(KEY_NAME).remove(KEY_MSG).remove(KEY_URL).apply();
    }

    private static int getCurrentVersionCode(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo info = pm.getPackageInfo(context.getPackageName(), 0);
            return info.versionCode;
        } catch (Exception e) {
            Log.e(TAG, "Failed to get version", e);
            return 0;
        }
    }

    private static void showDialog(Context context, String verName, String msg, String apkUrl,
            boolean force) {
        if (dialogShowing)
            return;
        dialogShowing = true;

        AlertDialog d = buildCardDialog(context, "\uD83D\uDE80", "Update Available",
                "Version " + verName + "\n\n" + msg, "UPDATE", () -> {
                    try {
                        context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)));
                    } catch (Exception e) {
                        Toast.makeText(context, "Can't open link: " + apkUrl, Toast.LENGTH_LONG)
                                .show();
                    }
                    if (force)
                        System.exit(0);
                }, null, null, force ? null : "LATER", null, null, !force);
        d.setOnDismissListener(x -> dialogShowing = false);
        try {
            d.show();
        } catch (Exception e) {
            dialogShowing = false;
        }
    }

    private static boolean isConnected(Context context) {
        ConnectivityManager cm = (ConnectivityManager) context
                .getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null)
            return false;
        NetworkInfo info = cm.getActiveNetworkInfo();
        return info != null && info.isConnected();
    }
}