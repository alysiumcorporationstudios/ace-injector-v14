package com.nusantara.injector;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import androidx.appcompat.app.AppCompatDelegate;

import com.nusantara.injector.preference.LocaleHelper;
import com.nusantara.injector.preference.SettingsPreference;
import com.nusantara.injector.util.StatsReporter;
import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.SupabaseAccountClient;
import com.nusantara.injector.util.Utils;
import com.nusantara.mdevz.MainCore;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.SkStatus;

public class MainApp extends Application {

  private static final String TAG = MainApp.class.getSimpleName();
  public static final String PREFS_GERAL = "GERAL";

  private static MainApp mApp;

  @Override
  public void onCreate() {
    super.onCreate();
    com.nusantara.injector.util.TrafficMonitor.appContext = this;
    com.nusantara.injector.util.NotificationPollService.schedule(this);
    registerForegroundNotificationPoller();

    MainActivity.enforceOriginalPackage(this);

    mApp = this;

    MainCore.init(this);

    // Anonymous-usage stats: registered at application level so tunnel
    // sessions started outside MainActivity (boot receiver, service restart)
    // are tracked too, and so the offline send-queue is flushed as soon as
    // the internet returns.
    StatsReporter.init(this);
    if (AccountManager.isAuthenticated(this)) {
      SupabaseAccountClient.loadProfile(this, null);
    }

    // v2 feature init: usage recorder, kill switch, cloud sync listeners,
    // notification cursor and device registration (signed-in users only).
    // Each one is guarded: a failure in a NEW feature must never block the
    // app from starting.
    tryInit("usage-recorder", () -> com.nusantara.injector.util.UsageRecorder.init(this));
    // ACE: V2Ray runtime adapter init — MMKV storage, upstream default
    // settings and the state receiver that maps the copied v2rayNG service's
    // broadcasts onto SkStatus. Must run in every process that may touch the
    // runtime (this Application class does).
    tryInit("v2ray-bridge", () -> com.nusantara.injector.v2ray.AceV2RayBridge.init(this));
    tryInit("kill-switch", () -> com.nusantara.injector.util.KillSwitchManager.init(this));
    tryInit("cloud-sync", () -> com.nusantara.injector.util.CloudSyncManager.init(this));
    tryInit("notif-cursor", () -> com.nusantara.injector.util.NotificationsRepo.initCursorIfFirstRun(this));
    tryInit("device-register", () -> com.nusantara.injector.util.DeviceRegistry.register(this,
            (ok, limitReached, devices) -> {
              if (limitReached) {
                // no activity yet: park the flag, MainActivity shows the sheet
                getSharedPreferences("ace_features", MODE_PRIVATE).edit()
                        .putBoolean("devices_limit_pending", true).apply();
              } else if (ok && AccountManager.isPremium(this)) {
                new Thread(() -> com.nusantara.injector.util.CloudSyncManager
                        .pullBlocking(this), "cloud-pull").start();
              }
            }));

    // Re-confirm the plan with the server whenever the internet comes back, so
    // the offline grace period restarts and expired plans are cleared promptly.
    tryInit("entitlement-refresh", () ->
            com.nusantara.injector.util.NetState.listen(this, online -> {
      try {
        if (!online) return;
        if (!AccountManager.isAuthenticated(this)) return;
        long age = System.currentTimeMillis() - AccountManager.verifiedAt(this);
        if (AccountManager.needsOnlineRefresh(this) || age > 6L * 60 * 60 * 1000) {
          SupabaseAccountClient.refreshPlan(this, null);
        }
      } catch (Throwable ignored) {
      }
    }));

    setModoNoturno(this);

    // AUTO-RECONNECT (Premium): when the internet comes back and the tunnel
    // had been active, reconnect with the last used server
    tryInit("auto-reconnect", () ->
            com.nusantara.injector.util.NetState.listen(this, online -> {
      try {
        if (!online) return;
        if (!AccountManager.isPremium(this)) return;
        if (!getSharedPreferences("ace_features", MODE_PRIVATE)
                .getBoolean("auto_reconnect", false)) return;
        if (!getSharedPreferences("ace_features", MODE_PRIVATE)
                .getBoolean("was_connected", false)) return;
        if (com.nusantara.mdevz.logger.SkStatus.isTunnelActive()) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
          try {
            if (!com.nusantara.mdevz.logger.SkStatus.isTunnelActive()) {
              com.nusantara.mdevz.tunnel.TunnelManagerHelper.startSocksHttp(this);
            }
          } catch (Throwable ignored) {
          }
        }, 4000);
      } catch (Throwable ignored) {
      }
    }));
  }

  /**
   * While any screen of the app is visible, check for new notifications every
   * 60 seconds (the 15 minute background job covers the closed-app case). The
   * saved cursor makes sure the job and this poller never show the same one twice.
   */
  private void registerForegroundNotificationPoller() {
    final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    final Runnable tick = new Runnable() {
      @Override
      public void run() {
        try {
          com.nusantara.injector.util.NotificationPollService.checkNew(MainApp.this);
        } catch (Throwable ignored) {
        }
        handler.postDelayed(this, 20000L);
      }
    };
    registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
      private int started = 0;

      @Override public void onActivityStarted(android.app.Activity a) {
        if (++started == 1) {
          handler.removeCallbacks(tick);
          handler.postDelayed(tick, 3000L);
        }
      }

      @Override public void onActivityStopped(android.app.Activity a) {
        if (--started <= 0) {
          started = 0;
          handler.removeCallbacks(tick);
        }
      }

      @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
      @Override public void onActivityResumed(android.app.Activity a) { }
      @Override public void onActivityPaused(android.app.Activity a) { }
      @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
      @Override public void onActivityDestroyed(android.app.Activity a) { }
    });
  }

  private void setModoNoturno(Context context) {
    // System / Light / Dark — premium AMOLED overlay applies per activity
    try {
      com.nusantara.injector.util.AceTheme.applyNightMode(context);
    } catch (Throwable ignored) {
    }
  }

  /** Runs a startup initializer, swallowing any failure (logged only). */
  private void tryInit(String what, Runnable init) {
    try {
      init.run();
    } catch (Throwable t) {
      android.util.Log.e(TAG, "startup init failed: " + what, t);
    }
  }

  @Override
  protected void attachBaseContext(Context base) {
    super.attachBaseContext(base);
  }

  @Override
  public void onConfigurationChanged(Configuration newConfig) {
    super.onConfigurationChanged(newConfig);
  }


  public static MainApp getApp() {
    return mApp;
  }
}
