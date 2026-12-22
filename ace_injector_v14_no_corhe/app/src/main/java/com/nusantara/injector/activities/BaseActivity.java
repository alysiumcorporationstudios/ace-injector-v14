package com.nusantara.injector.activities;

import android.os.Bundle;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.app.NotificationManager;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import static android.content.pm.PackageManager.GET_META_DATA;

import com.nusantara.injector.preference.SettingsPreference;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.injector.preference.LocaleHelper;

import androidx.core.app.NotificationCompat;
import androidx.appcompat.app.AlertDialog;

import android.media.RingtoneManager;
import android.media.Ringtone;
import android.net.Uri;
import android.content.DialogInterface;
import android.content.Intent;
import org.json.JSONObject;
import android.content.pm.PackageInfo;
import com.nusantara.injector.util.Utils;
import org.json.JSONException;

import android.app.Notification;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.app.NotificationChannel;

/**
 * Created by Pankaj on 03-11-2017.
 */
public abstract class BaseActivity extends AppCompatActivity {

    public static int mTheme = 0;

    private ConnectivityManager connMgr;

    private NotificationManager mNotificationManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setModoNoturnoLocal();

        connMgr = (ConnectivityManager)
                getSystemService(Context.CONNECTIVITY_SERVICE);

        mNotificationManager = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);

        resetTitles();

        // premium app font: overlay the saved typeface onto this activity's theme
        com.nusantara.injector.util.FontSetting.apply(this);
        // premium AMOLED black overlay (guarded — must never block startup)
        try {
            com.nusantara.injector.util.AceTheme.applyOverlays(this);
        } catch (Throwable ignored) {
        }
        // premium hide-in-recents (FLAG_SECURE)
        try {
            com.nusantara.injector.util.AppLockManager.applyWindowFlags(this);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // premium app lock: biometric/credential unlock after a pause
        try {
            com.nusantara.injector.util.AppLockManager.onResume(this);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            com.nusantara.injector.util.AppLockManager.onPause();
            // record usage and sync when the app leaves the foreground
            com.nusantara.injector.util.UsageRecorder.onBackground(this);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (com.nusantara.injector.util.AppLockManager.handleCredentialResult(this,
                requestCode, resultCode)) {
            return;
        }
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.setLocale(base));
    }

    public void setModoNoturnoLocal() {

        // System / Light / Dark for everyone (AceTheme resolves "system")
        int night_mode = com.nusantara.injector.util.AceTheme.nightMode(this);

        getDelegate().setLocalNightMode(night_mode);
    }

    protected void resetTitles() {

        try {

            ActivityInfo info = getPackageManager()
                    .getActivityInfo(getComponentName(), GET_META_DATA);

            if (info.labelRes != 0) {
                setTitle(info.labelRes);
            }

        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        }
    }
}
