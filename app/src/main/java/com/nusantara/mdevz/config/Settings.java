package com.nusantara.mdevz.config;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import com.nusantara.mdevz.util.securepreferences.SecurePreferences;
import com.nusantara.mdevz.util.securepreferences.model.SecurityConfig;

/**
 * Configurações
 */

public class Settings implements SettingsConstants {
  private Context mContext;
  private SharedPreferences mPrefs;
  private SecurePreferences mPrefsPrivate;

  private static String PINGER;

  private static SecurityConfig minimumConfig = new SecurityConfig.Builder("fubgf777gf6").build();

  public boolean sshCompression() {
    return mPrefs.getBoolean(SSH_COMPRESSION, true);
  }

  public Settings(Context context) {
    mContext = context;

    mPrefs = PreferenceManager.getDefaultSharedPreferences(mContext);
    mPrefsPrivate = SecurePreferences.getInstance(mContext, "SecureData", minimumConfig);
  }

  public String getPrivString(String key) {
    String defaultStr = "";

    switch (key) {
      case PORTA_LOCAL_KEY:
        defaultStr = "1080";
        break;
    }

    return mPrefsPrivate.getString(key, defaultStr);
  }

  public SecurePreferences getPrefsPrivate() {
    return mPrefsPrivate;
  }

  /**
   * Config File
   */

  public String getMensagemConfigExportar() {
    return mPrefs.getString(CONFIG_MENSAGEM_EXPORTAR_KEY, "");
  }

  public void setMensagemConfigExportar(String str) {
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putString(CONFIG_MENSAGEM_EXPORTAR_KEY, str);
    editor.commit();
  }

  /**
   * Geral
   */

  public String getIdioma() {
    return mPrefs.getString(IDIOMA_KEY, "default");
  }

  public void setIdioma(String str) {
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putString(IDIOMA_KEY, str);
    editor.commit();
  }

  public String getModoNoturno() {
    return mPrefs.getString(MODO_NOTURNO_KEY, "off");
  }

  public void setModoNoturno(String str) {
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putString(MODO_NOTURNO_KEY, str);
    editor.commit();
  }

  public boolean getModoDebug() {
    return mPrefs.getBoolean(MODO_DEBUG_KEY, false);
  }

  public void setModoDebug(boolean is) {
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putBoolean(MODO_DEBUG_KEY, is);
    editor.commit();
  }

  public int getMaximoThreadsSocks() {
    String n = mPrefs.getString(MAXIMO_THREADS_KEY, "8th");
    if (n == null || n.isEmpty()) {
      n = "8th";
    }
    return Integer.parseInt(n.replace("th", ""));
  }

  public boolean getHideLog() {
    return mPrefs.getBoolean(HIDE_LOG_KEY, false);
  }

  public boolean getAutoClearLog() {
    return mPrefs.getBoolean(AUTO_CLEAR_LOGS_KEY, false);
  }

  public boolean getIsFilterApps() {
    return mPrefs.getBoolean(FILTER_APPS, false);
  }

  public boolean getIsFilterBypassMode() {
    return mPrefs.getBoolean(FILTER_BYPASS_MODE, false);
  }

  public String[] getFilterApps() {
    String txt = "";
    try {
      txt = mPrefs.getString(FILTER_APPS_LIST, "");
    } catch (ClassCastException legacySet) {
      try {
        java.util.Set<String> set = mPrefs.getStringSet(FILTER_APPS_LIST, null);
        if (set != null && !set.isEmpty()) {
          StringBuilder sb = new StringBuilder();
          for (String pkg : set) {
            if (pkg == null || pkg.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(pkg.trim());
          }
          txt = sb.toString();
        }
        mPrefs.edit().putString(FILTER_APPS_LIST, txt).apply();
      } catch (Throwable ignored) {
        txt = "";
      }
    }
    if (txt == null || txt.isEmpty()) {
      return new String[] {};
    } else {
      return txt.split("\n");
    }
  }

  public boolean getIsTetheringSubnet() {
    return mPrefs.getBoolean(TETHERING_SUBNET, false);
  }

  public boolean getIsDisabledDelaySSH() {
    return mPrefs.getBoolean(DISABLE_DELAY_KEY, false);
  }

  public boolean getBypass() {
    return mPrefs.getBoolean(BYPASS_KEY, false);
  }

  public void setBypass(boolean use) {
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putBoolean(BYPASS_KEY, use);
    editor.commit();
  }

  /**
   * Vpn Settings
   */

  public boolean getVpnDnsForward() {
    // FORWARD DNS is enabled by default for everyone (Premium users may still
    // toggle it; the resolver fields stay Premium)
    return mPrefs.getBoolean(DNSFORWARD_KEY, true);
  }

  public void setVpnDnsForward(boolean use) {
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putBoolean(DNSFORWARD_KEY, use);
    editor.commit();
  }

  public String getVpnDnsResolver2() {
    return mPrefs.getString(DNSRESOLVER_KEY2, "8.8.4.4");
  }

  public String getVpnDnsResolver1() {
    return mPrefs.getString(DNSRESOLVER_KEY1, "8.8.8.8");
  }

  public void setVpnDnsResolver2(String str) {
    if (str == null || str.isEmpty()) {
      str = "8.8.4.4";
    }
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putString(DNSRESOLVER_KEY2, str);
    editor.commit();
  }

  public void setVpnDnsResolver1(String str) {
    if (str == null || str.isEmpty()) {
      str = "8.8.8.8";
    }
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putString(DNSRESOLVER_KEY1, str);
    editor.commit();
  }

  public boolean getVpnUdpForward() {
    // FORWARD UDP is enabled by default for everyone (Premium users may still
    // toggle it; the resolver field stays Premium)
    return mPrefs.getBoolean(UDPFORWARD_KEY, true);
  }

  public void setVpnUdpForward(boolean use) {
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putBoolean(UDPFORWARD_KEY, use);
    editor.commit();
  }

  public String getVpnUdpResolver() {
    return mPrefs.getString(UDPRESOLVER_KEY, "127.0.0.1:7300");
  }

  public void setVpnUdpResolver(String str) {
    if (str == null || str.isEmpty()) {
      str = "127.0.0.1:7300";
    }
    SharedPreferences.Editor editor = mPrefs.edit();
    editor.putString(UDPRESOLVER_KEY, str);
    editor.commit();
  }

  /**
   * SSH Settings
   */

  public String getSSHKeypath() {
    return mPrefs.getString(KEYPATH_KEY, "");
  }

  public int getSSHPinger() {
    String ping = mPrefs.getString(PINGER_KEY, "3");
    if (ping == null || ping.isEmpty()) {
      ping = "3";
    }
    return Integer.parseInt(ping);
  }

  public boolean setAutoPing() {
    return mPrefs.getBoolean(AUTO_PINGER, true);
  }

  public String setPinger() {
    return mPrefs.getString(PINGER, "");

  }

  /**
   * Advanced Connection Tweaks
   */
  public boolean isObfuscationEnabled() {
    return mPrefs.getBoolean(OBFUSCATION_ENABLED, false);
  }

  public boolean isNativeTLSEnabled() {
    return mPrefs.getBoolean(NATIVE_TLS_ENABLED, false);
  }

  public boolean isSlowNetworkMode() {
    return mPrefs.getBoolean(SLOW_NETWORK_MODE, false);
  }

  /**
   * Global Speed Boost (Turbo Mode) & MUX override.
   * Stored in SecurePreferences (primary) and mirrored to default prefs so both
   * Compose UI and tunnel services share one consistent source of truth.
   */
  public boolean isSpeedBoostEnabled() {
    if (mPrefsPrivate.contains(SPEED_BOOST_KEY)) {
      return mPrefsPrivate.getBoolean(SPEED_BOOST_KEY, false);
    }
    return mPrefs.getBoolean(SPEED_BOOST_KEY, false);
  }

  public void setSpeedBoostEnabled(boolean enabled) {
    mPrefsPrivate.edit().putBoolean(SPEED_BOOST_KEY, enabled).apply();
    mPrefs.edit().putBoolean(SPEED_BOOST_KEY, enabled).apply();
  }

  public String getGlobalMuxMode() {
    String raw = mPrefsPrivate.contains(GLOBAL_MUX_MODE_KEY)
        ? mPrefsPrivate.getString(GLOBAL_MUX_MODE_KEY, MUX_MODE_DEFAULT)
        : mPrefs.getString(GLOBAL_MUX_MODE_KEY, MUX_MODE_DEFAULT);
    if (MUX_MODE_OFF.equalsIgnoreCase(raw)) return MUX_MODE_OFF;
    if (MUX_MODE_ON.equalsIgnoreCase(raw)) return MUX_MODE_ON;
    return MUX_MODE_DEFAULT;
  }

  public void setGlobalMuxMode(String mode) {
    String normalized = MUX_MODE_DEFAULT;
    if (MUX_MODE_OFF.equalsIgnoreCase(mode)) normalized = MUX_MODE_OFF;
    else if (MUX_MODE_ON.equalsIgnoreCase(mode)) normalized = MUX_MODE_ON;
    mPrefsPrivate.edit().putString(GLOBAL_MUX_MODE_KEY, normalized).apply();
    mPrefs.edit().putString(GLOBAL_MUX_MODE_KEY, normalized).apply();
  }

  public int getEffectiveSshSendBufferKb() {
    int configured = mPrefsPrivate.contains(SSH_SEND_BUFFER_KB)
        ? safeInt(mPrefsPrivate, SSH_SEND_BUFFER_KB, 16)
        : safeInt(mPrefs, SSH_SEND_BUFFER_KB, 16);
    if (isSpeedBoostEnabled()) {
      return Math.min(1024, Math.max(configured, SPEED_BOOST_SEND_BUFFER_KB));
    }
    return Math.min(1024, Math.max(0, configured));
  }

  public int getEffectiveSshRecvBufferKb() {
    int configured = mPrefsPrivate.contains(SSH_RECV_BUFFER_KB)
        ? safeInt(mPrefsPrivate, SSH_RECV_BUFFER_KB, 32)
        : safeInt(mPrefs, SSH_RECV_BUFFER_KB, 32);
    if (isSpeedBoostEnabled()) {
      return Math.min(1024, Math.max(configured, SPEED_BOOST_RECV_BUFFER_KB));
    }
    return Math.min(1024, Math.max(0, configured));
  }

  private static int safeInt(SharedPreferences sp, String key, int fallback) {
    try {
      return sp.getInt(key, fallback);
    } catch (ClassCastException e) {
      try {
        return Integer.parseInt(sp.getString(key, String.valueOf(fallback)));
      } catch (Exception ignored) {
        return fallback;
      }
    }
  }

  /**
   * Utils
   */

  public static void setDefaultConfig(Context context) {
    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
    SharedPreferences.Editor editor = prefs.edit();
    editor.putString(PINGER, "clients3.google.com");
    editor.putBoolean(AUTO_PINGER, true);
    editor.putBoolean(SSH_COMPRESSION, true);
    editor.putBoolean(DNSFORWARD_KEY, false);
    editor.putString(DNSRESOLVER_KEY1, "8.8.8.8");
    editor.putString(DNSRESOLVER_KEY2, "8.8.4.4");
    editor.putBoolean(UDPFORWARD_KEY, false);
    editor.putString(UDPRESOLVER_KEY, "127.0.0.1:7300");
    editor.putString(MODO_NOTURNO_KEY, "off");
    editor.putString(PINGER_KEY, "3");
    editor.putString(MAXIMO_THREADS_KEY, "8th");
    editor.remove(MODO_DEBUG_KEY);
    editor.remove(HIDE_LOG_KEY);
    editor.remove(AUTO_CLEAR_LOGS_KEY);
    editor.remove(FILTER_APPS);
    editor.remove(FILTER_BYPASS_MODE);
    editor.remove(FILTER_APPS_LIST);
    editor.remove(TETHERING_SUBNET);
    editor.remove(DISABLE_DELAY_KEY);

    editor.putBoolean(OBFUSCATION_ENABLED, false);
    editor.putBoolean(NATIVE_TLS_ENABLED, false);
    editor.putBoolean(SLOW_NETWORK_MODE, false);

    editor.commit();
  }

  public static void clearSettings(Context context) {
    SharedPreferences priv = SecurePreferences.getInstance(context, "SecureData", minimumConfig);
    SharedPreferences.Editor edit = priv.edit();
    edit.clear();
    edit.commit();
  }

}
