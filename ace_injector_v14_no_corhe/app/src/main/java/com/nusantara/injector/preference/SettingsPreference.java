package com.nusantara.injector.preference;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import androidx.preference.TwoStatePreference;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.nusantara.injector.LauncherActivity;
import com.nusantara.injector.MainApp;

import vpn.aceinjector.by.toxicdeemodder.R;
import com.nusantara.injector.util.BufferSizeDialog;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.config.SettingsConstants;
import com.nusantara.mdevz.logger.ConnectionStatus;
import com.nusantara.mdevz.logger.SkStatus;

import com.nusantara.injector.util.StatsReporter;

public class SettingsPreference extends PreferenceFragmentCompat
    implements Preference.OnPreferenceChangeListener, SettingsConstants, SkStatus.StateListener {

  private Handler mHandler;
  private SharedPreferences mPref;

  public static final String SSHSERVER_PREFERENCE_KEY = "screenSSHSettings";
  public static final String SLOWDNS_PREFERENCE_KEY = "screenSlowSettings";
  /** Premium app-font ListPreference (res/font typefaces). */
  public static final String APP_FONT_KEY = "app_font";

  // Nothing is greyed out any more: every setting stays visible and usable while
  // the tunnel runs, which is what the owner asked for. The ones that only take
  // effect on the next connect are labelled as such instead.
  private String[] settings_disabled_keys = {};

  @Override
  public void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mHandler = new Handler();
  }

  @Override
  public void onResume() {
    super.onResume();
    SkStatus.addStateListener(this);
  }

  @Override
  public void onPause() {
    super.onPause();
    SkStatus.removeStateListener(this);
  }
  @Override
  public void onViewCreated(android.view.View view, android.os.Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    PrefCards.attach(this);
  }


  @Override
  public void onCreatePreferences(Bundle bundle, String root_key) {

    setPreferencesFromResource(R.xml.app_preferences, root_key);
    setupStatsPreference();
    setupHotspotPreference();
    setupAdvancedEntry();
    setupStabilityPreferences();
    setupFeatureEntries();

    mPref = getPreferenceManager().getDefaultSharedPreferences(getContext());

    final Preference buffer = findPreference("buffer_size");

    if (buffer != null) {
      buffer.setSummary(
          new StringBuffer().append("Send: ").append(mPref.getString("buffer_send", "16384"))
              .append(" | Receive: ").append(mPref.getString("buffer_receive", "32768")));

      buffer.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference preference) {
          new BufferSizeDialog(getActivity(), buffer).show();

          return true;
        }
      });
    }

    Preference udpForwardPreference = findPreference(UDPFORWARD_KEY);

    if (udpForwardPreference != null) {
      udpForwardPreference.setOnPreferenceChangeListener(this);
    }

    // premium-gated DNS & Forwarding + app font: every change flows through
    // onPreferenceChange, where non-members hit the paywall instead
    String[] gatedKeys = {UDPFORWARD_KEY, UDPRESOLVER_KEY, DNSFORWARD_KEY,
            DNSRESOLVER_KEY1, DNSRESOLVER_KEY2, APP_FONT_KEY,
            "theme_amoled", "theme_accent", "retry_count"};
    for (String key : gatedKeys) {
      Preference gated = findPreference(key);
      if (gated != null) {
        gated.setOnPreferenceChangeListener(this);
      }
    }

    ListPreference accent = (ListPreference) findPreference("theme_accent");
    if (accent != null) {
      SettingsAdvancedPreference.setListPreferenceSummary(accent, accent.getValue());
    }

    ListPreference appFont = (ListPreference) findPreference(APP_FONT_KEY);
    if (appFont != null) {
      SettingsAdvancedPreference.setListPreferenceSummary(appFont, appFont.getValue());
    }

    ListPreference modoNoturno = (ListPreference) findPreference(MODO_NOTURNO_KEY);

    if (modoNoturno != null) {
      modoNoturno.setOnPreferenceChangeListener(this);

      SettingsAdvancedPreference.setListPreferenceSummary(modoNoturno, modoNoturno.getValue());
    }

    decoratePremiumEntries();

    setRunningTunnel(SkStatus.isTunnelActive());
  }

  /** New ACE feature entries: navigation screens + premium-gated toggles. */
  private void setupFeatureEntries() {
    open("open_usage", com.nusantara.injector.ui.DataUsageActivity.class, null);
    open("open_notifications", com.nusantara.injector.ui.NotificationsActivity.class, null);
    open("open_community", com.nusantara.injector.ui.CommunityActivity.class, null);
    final Preference wrap = findPreference("monthly_wrap_enabled");
    if (wrap != null) {
      wrap.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
        @Override public boolean onPreferenceChange(Preference preference, Object newValue) {
          if (getActivity() == null) return false;
          if (!com.nusantara.injector.account.AccountManager.isPremium(getActivity())) {
            com.nusantara.injector.account.PremiumPaywall.show(getActivity(), "Monthly Wrap", null);
            return false;
          }
          if (Boolean.TRUE.equals(newValue)) {
            com.nusantara.injector.util.MonthlyWrapManager.requestEnable(getActivity(), () -> {
              if (wrap instanceof androidx.preference.SwitchPreferenceCompat) {
                ((androidx.preference.SwitchPreferenceCompat) wrap).setChecked(true);
              }
              startActivity(new Intent(getActivity(), com.nusantara.injector.ui.MonthlyWrapActivity.class));
            });
            return false;
          }
          com.nusantara.injector.util.MonthlyWrapManager.setEnabled(getActivity(), false);
          return true;
        }
      });
      wrap.setOnPreferenceClickListener(p -> {
        if (com.nusantara.injector.util.MonthlyWrapManager.enabled(getActivity())) {
          startActivity(new Intent(getActivity(), com.nusantara.injector.ui.MonthlyWrapActivity.class));
        }
        return false;
      });
    }

    // premium screens: free users get the paywall first
    open("open_split_tunnel", com.nusantara.injector.ui.SplitTunnelActivity.class,
            "Split tunneling");
    open("open_dns_presets", com.nusantara.injector.ui.DnsPresetsActivity.class,
            "DNS presets");
    open("open_schedules", com.nusantara.injector.ui.ScheduleActivity.class,
            "Scheduled connects");
    open("open_data_alerts", com.nusantara.injector.ui.DataAlertsActivity.class,
            "Data alerts");
    open("open_app_lock", com.nusantara.injector.ui.AppLockActivity.class, "App lock");

    // premium notification sound picker (3 bundled sounds, preview on tap)
    final Preference notifSound = findPreference("notif_sound");
    if (notifSound != null) {
      notifSound.setSummary("Now: " + com.nusantara.injector.util.NotifSound.NAMES[
              com.nusantara.injector.util.NotifSound.selected(requireContext())] + "  (Premium)");
      notifSound.setOnPreferenceClickListener(p -> {
        if (getActivity() != null) com.nusantara.injector.util.NotifSound.showPicker(getActivity());
        return true;
      });
    }

    // background delivery help: battery optimisation + OEM auto-start
    final Preference bgFix = findPreference("bg_notifications_fix");
    if (bgFix != null) {
      bgFix.setOnPreferenceClickListener(p -> {
        if (getActivity() == null) return true;
        new androidx.appcompat.app.AlertDialog.Builder(getActivity())
            .setTitle("Background notifications")
            .setMessage("Some phones (Xiaomi/Redmi, Oppo, Vivo, Samsung) stop apps in the "
                + "background. For notifications while the app is closed:\n\n"
                + "1. Allow auto-start for ACE Injector.\n"
                + "2. Set battery use to Unrestricted / No restrictions.\n"
                + "3. Keep Battery saver (in the app) off.")
            .setPositiveButton("Auto-start", (d, w) -> openAutoStart())
            .setNeutralButton("Battery", (d, w) -> {
              try {
                startActivity(new android.content.Intent(
                    android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
              } catch (Throwable t) {
                openAppDetails();
              }
            })
            .setNegativeButton("Close", null)
            .show();
        return true;
      });
    }

    // premium launcher icon changer
    final Preference appIcon = findPreference("app_icon");
    if (appIcon != null) {
      appIcon.setSummary("Now: " + com.nusantara.injector.util.AppIconManager
              .currentLabel(requireContext()) + "  (Premium)");
      appIcon.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference preference) {
          if (getActivity() == null) return true;
          com.nusantara.injector.util.AppIconManager.showPicker(getActivity(), new Runnable() {
            @Override public void run() {
              appIcon.setSummary("Now: " + com.nusantara.injector.util.AppIconManager
                      .currentLabel(requireContext()) + "  (Premium)");
            }
          });
          return true;
        }
      });
    }

    // premium toggles
    gatePremiumToggle("kill_switch", "Kill switch");
    gatePremiumToggle("auto_reconnect", "Auto-reconnect");
    gatePremiumToggle("auto_connect_launch", "Auto-connect on launch");
    gatePremiumToggle("network_auto_pick", "Network auto-pick");
    gatePremiumToggle("theme_amoled", "AMOLED black theme");

    // always-on VPN system settings link (kill switch companion)
    Preference alwaysOn = findPreference("open_kill_switch_info");
    if (alwaysOn != null) {
      alwaysOn.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference preference) {
          try {
            startActivity(new Intent("android.settings.VPN_SETTINGS")
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
          } catch (Throwable e) {
            android.widget.Toast.makeText(getActivity(),
                    "VPN settings not found on this device",
                    android.widget.Toast.LENGTH_SHORT).show();
          }
          return true;
        }
      });
    }

    // cloud sync: push now
    Preference sync = findPreference("cloud_sync");
    if (sync != null) {
      try {
        sync.setSummary(com.nusantara.injector.util.CloudSyncManager.lastSyncLabel(getActivity()));
      } catch (Throwable ignored) {
      }
      sync.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference preference) {
          if (getActivity() == null) return true;
          if (!com.nusantara.injector.account.AccountManager.isPremium(getActivity())) {
            com.nusantara.injector.account.PremiumPaywall.show(getActivity(),
                    "Cloud sync", null);
            return true;
          }
          final android.app.Activity activity = getActivity();
          final Preference row = preference;
          row.setSummary("Syncing…");
          com.nusantara.injector.util.CloudSyncManager.syncNow(activity,
                  new com.nusantara.injector.util.CloudSyncManager.SyncListener() {
            @Override public void onSyncing() { }
            @Override public void onSuccess(String label) {
              // the result lives in the row itself (a short toast was easy to miss
              // and left "Syncing…" as the last thing the user saw)
              row.setSummary(label);
              if (isAdded()) android.widget.Toast.makeText(activity, label,
                      android.widget.Toast.LENGTH_LONG).show();
            }
            @Override public void onFailure(String message) {
              row.setSummary("Sync failed: " + message + "  (tap to retry)");
              if (isAdded()) android.widget.Toast.makeText(activity, "Sync failed: " + message,
                      android.widget.Toast.LENGTH_LONG).show();
            }
          });
          return true;
        }
      });
    }
  }

  /** Opens an activity on tap; premiumName != null gates it behind the paywall. */
  private void open(String key, final Class<?> target, final String premiumName) {
    Preference p = findPreference(key);
    if (p == null) return;
    p.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
      @Override
      public boolean onPreferenceClick(Preference preference) {
        if (getActivity() == null) return true;
        if (premiumName != null
                && !com.nusantara.injector.account.AccountManager.isPremium(getActivity())) {
          com.nusantara.injector.account.PremiumPaywall.show(getActivity(), premiumName, null);
          return true;
        }
        try {
          startActivity(new Intent(getActivity(), target));
        } catch (Throwable e) {
          android.widget.Toast.makeText(getActivity(), "Could not open: " + e.getMessage(),
                  android.widget.Toast.LENGTH_LONG).show();
        }
        return true;
      }
    });
  }

  private void openAutoStart() {
    String[][] targets = {
        {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
        {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
        {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
        {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"}};
    for (String[] t : targets) {
      try {
        android.content.Intent i = new android.content.Intent();
        i.setClassName(t[0], t[1]);
        startActivity(i);
        return;
      } catch (Throwable ignored) {
      }
    }
    openAppDetails();
  }

  private void openAppDetails() {
    try {
      android.content.Intent i = new android.content.Intent(
          android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
          android.net.Uri.parse("package:" + requireContext().getPackageName()));
      startActivity(i);
    } catch (Throwable ignored) {
    }
  }

  /** Marks premium-only rows with a small gold star badge instead of text tags. */
  private void decoratePremiumEntries() {
    String[] premiumKeys = {"app_icon", "notif_sound", "tetherSubnet", "hotspot_open_settings", "smart_data_saving",
            "battery_saver", "open_advanced", "udpForward", "udpResolver", "dnsForward",
            "dnsResolver1", "dnsResolver2", APP_FONT_KEY};
    for (String key : premiumKeys) {
      Preference p = findPreference(key);
      if (p == null || p.getIcon() == null || getContext() == null) {
        continue;
      }
      android.content.Context ctx = getContext();
      float d = ctx.getResources().getDisplayMetrics().density;
      android.graphics.drawable.Drawable base = p.getIcon();
      int w = Math.max(base.getIntrinsicWidth(), (int) (24 * d));
      int h = Math.max(base.getIntrinsicHeight(), (int) (24 * d));
      android.graphics.drawable.Drawable star = androidx.core.content.ContextCompat
              .getDrawable(ctx, R.drawable.ic_premium_badge);
      if (star == null) {
        continue;
      }
      android.graphics.drawable.LayerDrawable badge = new android.graphics.drawable.LayerDrawable(
              new android.graphics.drawable.Drawable[]{base, star});
      int size = (int) (11 * d);
      badge.setLayerSize(1, size, size);
      badge.setLayerInset(1, Math.max(0, w - size), 0, 0, Math.max(0, h - size));
      p.setIcon(badge);
    }
  }
  
  private void setupStatsPreference() {
    final Preference statsPref = findPreference("stats_info");
    if (statsPref == null) return;
    refreshStatsTitle(statsPref);
    statsPref.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference p) {
            StatsReporter.showConsentDialog(getActivity(), new Runnable() {
                @Override
                public void run() {
                    refreshStatsTitle(statsPref);
                }
            });
            return true;
        }
    });
}

private void refreshStatsTitle(Preference p) {
    p.setTitle("Anonymous usage stats: "
            + (StatsReporter.isEnabled(getActivity()) ? "ON" : "OFF"));
}

/** Hotspot (VPN sharing) preference: opens the system tethering screen. Premium only. */
private void setupHotspotPreference() {
    final Preference hs = findPreference("hotspot_open_settings");
    if (hs == null) return;
    hs.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference preference) {
            if (getActivity() != null && !com.nusantara.injector.account.AccountManager.isPremium(getActivity())) {
                com.nusantara.injector.account.PremiumGate.showPaywall(getActivity(),
                        "Share VPN as a hotspot");
                return true;
            }
            try {
                // direct component first (most devices)
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.setClassName("com.android.settings", "com.android.settings.TetherSettings");
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Throwable directFailed) {
                try {
                    startActivity(new Intent("android.settings.TETHER_SETTINGS")
                            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    try {
                        startActivity(new Intent("android.settings.WIRELESS_SETTINGS")
                                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable ignored) {
                        android.widget.Toast.makeText(getActivity(),
                                "Hotspot settings not found on this device",
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                }
            }
            return true;
        }
    });

    // Track the toggle in Anonymous usage (hotspot_share_on / hotspot_share_off)
    final androidx.preference.TwoStatePreference tether =
            (androidx.preference.TwoStatePreference) findPreference(TETHERING_SUBNET);
    if (tether != null) {
        tether.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                if (getActivity() != null && !com.nusantara.injector.account.AccountManager.isPremium(getActivity())) {
                    com.nusantara.injector.account.PremiumGate.showPaywall(getActivity(),
                            "Share VPN as a hotspot");
                    return false;
                }
                StatsReporter.trackHotspot(Boolean.TRUE.equals(newValue));
                return true;
            }
        });
    }
}

  /** The Advanced screen had no entry anywhere, so it was unreachable. */
  private void setupAdvancedEntry() {
    final Preference advanced = findPreference("open_advanced");
    if (advanced == null) return;
    advanced.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
      @Override
      public boolean onPreferenceClick(Preference preference) {
        try {
          startActivity(new Intent(getActivity(),
                  com.nusantara.injector.activities.AdvancedActivity.class));
        } catch (Throwable error) {
          android.widget.Toast.makeText(getActivity(),
                  "Advanced settings could not be opened: " + error.getMessage(),
                  android.widget.Toast.LENGTH_LONG).show();
        }
        return true;
      }
    });

    // Plan & billing entries
    Preference upgrade = findPreference("upgrade_premium");
    if (upgrade != null) {
      upgrade.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference preference) {
          if (com.nusantara.injector.account.AccountManager.isPremium(getActivity())) {
            startActivity(new Intent(getActivity(),
                    com.nusantara.injector.account.PremiumActivity.class));
          } else {
            com.nusantara.injector.account.PremiumGate.showPaywall(getActivity(), "ACE Premium");
          }
          return true;
        }
      });
    }
    Preference account = findPreference("open_account");
    if (account != null) {
      account.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference preference) {
          startActivity(new Intent(getActivity(),
                  com.nusantara.injector.account.AccountActivity.class));
          return true;
        }
      });
    }
  }

  private void onChangeUseVpn(boolean use_vpn) {

    Preference udpResolverPreference = findPreference(UDPRESOLVER_KEY);

    Preference dnsResolverPreference = findPreference(DNSRESOLVER_KEY1);

    Preference dnsResolverPreference2 = findPreference(DNSRESOLVER_KEY2);

    for (String key : settings_disabled_keys) {
      Preference preference = getPreferenceManager().findPreference(key);

      if (preference != null) {
        preference.setEnabled(use_vpn);
      }
    }

    if (use_vpn) {

      boolean isUdpForward = mPref.getBoolean(UDPFORWARD_KEY, false);

      boolean isDnsForward = mPref.getBoolean(DNSFORWARD_KEY, false);

      if (udpResolverPreference != null) {
        udpResolverPreference.setEnabled(isUdpForward);
      }

      if (dnsResolverPreference != null) {
        dnsResolverPreference.setEnabled(isDnsForward);
      }

      if (dnsResolverPreference2 != null) {
        dnsResolverPreference2.setEnabled(isDnsForward);
      }

    } else {

      String[] list = { UDPFORWARD_KEY, UDPRESOLVER_KEY, DNSRESOLVER_KEY1, DNSRESOLVER_KEY2,
          DNSFORWARD_KEY };

      for (String key : list) {

        Preference preference = getPreferenceManager().findPreference(key);

        if (preference != null) {
          preference.setEnabled(false);
        }
      }
    }
  }

  private void setRunningTunnel(boolean isRunning) {

    if (isRunning) {

      for (String key : settings_disabled_keys) {

        Preference preference = getPreferenceManager().findPreference(key);

        if (preference != null) {
          preference.setEnabled(false);
        }
      }

    } else {
      onChangeUseVpn(true);
    }
  }

  @Override
  public boolean onPreferenceChange(Preference pref, Object newValue) {

    if (pref == null || pref.getKey() == null) {
      return true;
    }

    // premium gate for the DNS & Forwarding controls and the app font.
    // The toggles are usable by everyone: switching a network feature OFF is
    // always allowed, but turning it ON (and editing resolvers / the app
    // font) stays Premium-only.
    if (isPremiumGatedKey(pref.getKey()) && getActivity() != null
            && !com.nusantara.injector.account.AccountManager.isPremium(getActivity())) {
      boolean switchingOff = Boolean.FALSE.equals(newValue)
              && !APP_FONT_KEY.equals(pref.getKey());
      if (!switchingOff) {
        com.nusantara.injector.account.PremiumGate.showPaywall(getActivity(),
                gatedFeatureName(pref.getKey()));
        return false;
      }
    }

    switch (pref.getKey()) {

      case "retry_count": {
        int count = 10;
        try { count = Math.max(1, Math.min(20, Integer.parseInt(String.valueOf(newValue)))); }
        catch (Throwable ignored) { }
        final int selected = count;
        mPref.edit().putString("retry_count", String.valueOf(selected)).apply();
        StatsReporter.trackRetryCountChange(selected);
        return true;
      }

      case APP_FONT_KEY: {

        final String font = newValue instanceof String ? (String) newValue : "";

        if (font.equals(com.nusantara.injector.util.FontSetting.current(MainApp.getApp()))) {
          return false;
        }

        mHandler.postDelayed(new Runnable() {

          @Override
          public void run() {

            Context context = MainApp.getApp();

            com.nusantara.injector.util.FontSetting.set(context, font);

            Intent startActivity = new Intent(context, LauncherActivity.class);

            int pendingIntentId = 123457;

            int pendingFlags = PendingIntent.FLAG_CANCEL_CURRENT;
            if (android.os.Build.VERSION.SDK_INT >= 23) {
              pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pendingIntent = PendingIntent.getActivity(context, pendingIntentId,
                startActivity, pendingFlags);

            AlarmManager mgr = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

            if (mgr != null) {
              mgr.set(AlarmManager.RTC, System.currentTimeMillis() + 500, pendingIntent);
            }

            System.exit(0);
          }
        }, 300);

        if (getActivity() != null) {
          getActivity().finish();
        }

        return true;
      }

      case "theme_amoled": {
        final boolean on = (Boolean) newValue;
        mHandler.postDelayed(new Runnable() {
          @Override
          public void run() {
            com.nusantara.injector.util.AceTheme.setAmoled(MainApp.getApp(), on);
            crossFadeRestart();
          }
        }, 60);
        return true;
      }

      case "theme_accent": {
        final String index = newValue instanceof String ? (String) newValue : "0";
        mHandler.postDelayed(new Runnable() {
          @Override
          public void run() {
            try {
              com.nusantara.injector.util.AceTheme.setAccent(MainApp.getApp(),
                      Integer.parseInt(index));
              com.nusantara.injector.util.StatsReporter.trackThemeChange(
                      "accent", "0".equals(index) ? "default" : index);
            } catch (Throwable ignored) {
            }
            crossFadeRestart();
          }
        }, 60);
        return true;
      }

      case UDPFORWARD_KEY:

        boolean isUdpForward = (Boolean) newValue;

        Preference udpResolverPreference = findPreference(UDPRESOLVER_KEY);

        if (udpResolverPreference != null) {
          udpResolverPreference.setEnabled(isUdpForward);
        }

        break;

      case DNSFORWARD_KEY:

        boolean isDnsForward = (Boolean) newValue;

        Preference dnsResolverPreference = findPreference(DNSRESOLVER_KEY1);

        if (dnsResolverPreference != null) {
          dnsResolverPreference.setEnabled(isDnsForward);
        }

        Preference dnsResolverPreference2 = findPreference(DNSRESOLVER_KEY2);

        if (dnsResolverPreference2 != null) {
          dnsResolverPreference2.setEnabled(isDnsForward);
        }

        break;

      case MODO_NOTURNO_KEY:

        final String enableModoNoturno = (String) newValue;

        if (enableModoNoturno.equals(mPref.getString(MODO_NOTURNO_KEY, "off"))) {

          return false;
        }

        mHandler.postDelayed(new Runnable() {

          @Override
          public void run() {

            Context context = MainApp.getApp();

            new Settings(context).setModoNoturno(enableModoNoturno);
            // apply the new Light/Dark/System choice app-wide right away (the
            // restart below recreates every activity under the new mode)
            try {
              com.nusantara.injector.util.AceTheme.applyNightMode(context);
            } catch (Throwable ignored) {
            }

            Intent startActivity = new Intent(context, LauncherActivity.class);

            int pendingIntentId = 123456;

            int pendingFlags = PendingIntent.FLAG_CANCEL_CURRENT;
            if (android.os.Build.VERSION.SDK_INT >= 23) {
              pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pendingIntent = PendingIntent.getActivity(context, pendingIntentId,
                startActivity, pendingFlags);

            AlarmManager mgr = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

            if (mgr != null) {
              mgr.set(AlarmManager.RTC, System.currentTimeMillis() + 500, pendingIntent);
            }

            System.exit(0);
          }
        }, 300);

        if (getActivity() != null) {
          getActivity().finish();
        }

        return false;
    }

    return true;
  }

  /** Smooth cross-fade restart of the current settings screen. */
  private void crossFadeRestart() {
    if (getActivity() == null || getActivity().isFinishing()) return;
    getActivity().recreate();
    getActivity().overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
  }

  @Override
  public void updateState(String state, String logMessage, int localizedResId,
      ConnectionStatus level, Intent intent) {

    mHandler.post(new Runnable() {

      @Override
      public void run() {
        setRunningTunnel(SkStatus.isTunnelActive());
      }
    });
  }

  /** Data saving and server notification controls. */
  private void setupStabilityPreferences() {
    Preference test = findPreference("notify_test");
    if (test != null) {
      test.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
        @Override
        public boolean onPreferenceClick(Preference preference) {
          if (getActivity() == null) {
            return true;
          }
          boolean shown = com.nusantara.injector.util.LiveNotifications.post(getActivity(),
                  "ACE Injector", "Test notification. Server alerts are working.", null);
          android.widget.Toast.makeText(getActivity(),
                  shown ? "Test notification sent"
                        : "Notification permission is off - enable it in system settings",
                  android.widget.Toast.LENGTH_LONG).show();
          return true;
        }
      });
    }

    Preference live = findPreference("live_notifications");
    if (live != null) {
      live.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
        @Override
        public boolean onPreferenceChange(Preference preference, Object newValue) {
          if (getActivity() != null) {
            if (Boolean.TRUE.equals(newValue)) {
              com.nusantara.injector.util.NotificationPollService.schedule(getActivity());
            } else {
              com.nusantara.injector.util.NotificationPollService.cancel(getActivity());
            }
          }
          return true;
        }
      });
    }

    // Premium-only stability toggles: free users get the paywall instead of a state change.
    gatePremiumToggle("smart_data_saving", "Smart data saving");
    gatePremiumToggle("battery_saver", "Battery saver");
  }

  /** Wires a premium-only change listener onto a toggle preference. */
  private void gatePremiumToggle(String key, final String featureName) {
    Preference p = findPreference(key);
    if (p == null) return;
    p.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
      @Override
      public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (getActivity() != null
                && !com.nusantara.injector.account.AccountManager.isPremium(getActivity())) {
          com.nusantara.injector.account.PremiumGate.showPaywall(getActivity(), featureName);
          return false;
        }
        return true;
      }
    });
  }

  /** True for settings only premium members may change. */
    private boolean isPremiumGatedKey(String key) {
    return UDPFORWARD_KEY.equals(key) || UDPRESOLVER_KEY.equals(key)
            || DNSFORWARD_KEY.equals(key) || DNSRESOLVER_KEY1.equals(key)
            || DNSRESOLVER_KEY2.equals(key) || APP_FONT_KEY.equals(key)
            || "retry_count".equals(key);
  }

  /** Human-readable feature name for the paywall title. */
  private String gatedFeatureName(String key) {
    if (UDPFORWARD_KEY.equals(key) || UDPRESOLVER_KEY.equals(key)) {
      return "UDP forwarding";
    }
    if (DNSFORWARD_KEY.equals(key)) {
      return "DNS forwarding";
    }
    if (DNSRESOLVER_KEY1.equals(key) || DNSRESOLVER_KEY2.equals(key)) {
      return "Custom DNS resolvers";
    }
    return "App font";
  }
}
