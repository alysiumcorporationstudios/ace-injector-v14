package com.nusantara.injector.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.telephony.TelephonyManager;
import android.util.Log;

import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.ConnectionStatus;
import com.nusantara.mdevz.logger.SkStatus;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Anonymous usage stats sent to Supabase over HTTPS.
 * ON by default (opt-out anytime in Settings -> Notifications & Logs).
 * Turning it off immediately stops sending and clears the offline retry queue.
 */
public final class StatsReporter {

    private static final String TAG = "ACE_STATS";

    // ===== CONFIG (from BuildConfig / env) =====
    public static final String SUPABASE_URL = vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.SUPABASE_URL;
    public static final String SUPABASE_KEY = vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.SUPABASE_KEY;
    // ===========================================

    private static final String PREFS = "ace_stats_prefs";
    private static final String K_ASKED = "asked";
    private static final String K_ENABLED = "enabled";
    private static final String K_ID = "install_id";
    private static final String K_LAUNCH = "launch_count";
    private static final String K_SESSIONS = "session_count";
    private static final String K_DAYS = "days_active";
    private static final String K_FIRST = "first_seen";
    private static final String K_LASTDAY = "last_day";
    private static final String K_CONSENT_VER = "consent_ver";
    private static final int CONSENT_VERSION = 5;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Pattern VALID_EVENT = Pattern.compile("^[a-z0-9_]+$");
    private static final long[] BACKOFF_MS = { 5_000L, 15_000L, 45_000L, 120_000L, 300_000L };
    private static final long NET_DEBOUNCE_MS = 2_500L;

    private static final Pattern SECRET_KV_PATTERN = Pattern.compile(
            "(?i)(password|passwd|pass|pwd|token|access_token|refresh_token|authorization|apikey|api_key|secret|bearer)\\s*[:=]\\s*[^\\s,;&}\"']+"
    );
    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)bearer\\s+[A-Za-z0-9._~+/=-]+");
    private static final Pattern JWT_PATTERN = Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}");

    private static Context appCtx;
    private static boolean initialized;
    private static boolean netListening;
    private static boolean wasOnline;

    // flush coordination
    private static boolean flushing;
    private static boolean flushRequested;
    private static int backoffStep;
    private static final Runnable DEBOUNCED_FLUSH = new Runnable() {
        @Override
        public void run() {
            scheduleFlush();
        }
    };
    private static final Runnable BACKOFF_FLUSH = new Runnable() {
        @Override
        public void run() {
            scheduleFlush();
        }
    };

    // connection tracking
    private static boolean attempting;
    private static boolean userStopped;
    private static long connectedAt;
    private static long rx0, tx0;
    private static String method = "unknown";
    private static String lastMsg = "";
    private static volatile String lastError = "";

    private StatsReporter() {
    }

    /**
     * Stable, anonymous device key: a one-way SHA-256 hash of ANDROID_ID scoped
     * to this package. Cannot be reversed to the device or a person.
     */
    private static String deriveDeviceKey(Context c) {
        try {
            String androidId = android.provider.Settings.Secure.getString(
                    c.getContentResolver(),
                    android.provider.Settings.Secure.ANDROID_ID);
            if (androidId != null && androidId.length() > 0) {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] h = md.digest((androidId + "|" + c.getPackageName() + "|ace")
                        .getBytes("UTF-8"));
                StringBuilder sb = new StringBuilder("d");
                for (int i = 0; i < 16; i++) {
                    sb.append(String.format(Locale.US, "%02x", h[i]));
                }
                return sb.toString();
            }
        } catch (Throwable ignored) {
        }
        return "r" + UUID.randomUUID().toString().replace("-", "");
    }

    /** Counts this launch, the first day seen and distinct active days. */
    private static synchronized void noteLaunch() {
        try {
            SharedPreferences p = prefs(appCtx);
            SharedPreferences.Editor e = p.edit();
            e.putInt(K_LAUNCH, p.getInt(K_LAUNCH, 0) + 1);
            if (p.getLong(K_FIRST, 0L) == 0L) {
                e.putLong(K_FIRST, System.currentTimeMillis());
            }
            String today = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US)
                    .format(new java.util.Date());
            if (!today.equals(p.getString(K_LASTDAY, ""))) {
                e.putInt(K_DAYS, p.getInt(K_DAYS, 0) + 1);
                e.putString(K_LASTDAY, today);
            }
            e.commit();
        } catch (Throwable t) {
            Log.w(TAG, "noteLaunch failed: " + t.getMessage());
            return;
        }
        send("app_open", null, null, null, null, null, null, null, null);
    }

    /** Call once from Application.onCreate() (safe to call multiple times). */
    public static synchronized void init(Context context) {
        if (initialized || context == null) return;
        initialized = true;
        appCtx = context.getApplicationContext();

        // Keep the last real tunnel error line so connect_fail captures useful diagnostics.
        SkStatus.addLogListener(new SkStatus.LogListener() {
            @Override
            public void newLog(com.nusantara.mdevz.logger.LogItem item) {
                try {
                    if (!attempting || item == null) return;
                    String t = item.getString(appCtx);
                    if (t == null) return;
                    t = t.replaceAll("<[^>]*>", "").trim();
                    if (t.contains("Exception") || t.contains("java.") || t.contains("HTTP/1.")
                            || t.toLowerCase(Locale.US).contains("failed")) {
                        String safe = sanitizeError(t);
                        lastError = cut(safe, 3900);
                    }
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void onClear() {
            }
        });

        SkStatus.addStateListener(new SkStatus.StateListener() {
            @Override
            public void updateState(String state, String msg, int localizedResId,
                    ConnectionStatus level, Intent intent) {
                onState(state, msg);
            }
        });

        // Ensure install_id exists BEFORE noteLaunch() so the very first app_open is never dropped.
        boolean enabled = isEnabled(appCtx);
        if (enabled) {
            noteLaunch();
        }

        if (!netListening) {
            netListening = true;
            wasOnline = NetState.isOnline(appCtx);
            NetState.listen(appCtx, new NetState.Listener() {
                @Override
                public void onNetworkChanged(boolean online) {
                    boolean cameBackOnline = online && !wasOnline;
                    wasOnline = online;
                    if (cameBackOnline && isEnabled(appCtx)) {
                        MAIN.removeCallbacks(DEBOUNCED_FLUSH);
                        MAIN.postDelayed(DEBOUNCED_FLUSH, NET_DEBOUNCE_MS);
                    }
                }
            });
        }

        // Flush any previously queued events on startup when online.
        if (enabled && NetState.isOnline(appCtx)) {
            scheduleFlush();
        }
    }

    // ---------------- consent / opt-out ----------------

    /** ON by default. Users can switch it off in Settings -> Notifications & Logs. */
    /**
     * Stable install identifier already used for app_stats.install_id / device_key.
     * Reuses the stored value when present; otherwise derives the same device key
     * without minting a second identifier.
     */
    public static String installId(Context c) {
        if (c == null) return "";
        try {
            SharedPreferences p = prefs(c);
            String id = p.getString(K_ID, null);
            if (id != null && id.length() > 0) return id;
        } catch (Throwable ignored) {
        }
        return deriveDeviceKey(c);
    }

    /** Same value as {@link #installId(Context)}; kept for callers that speak in device-key terms. */
    public static String deviceKey(Context c) {
        return installId(c);
    }

    /** SIM/network country ISO code (never IP), or empty. */
    public static String countryCode(Context c) {
        Context previous = appCtx;
        if (c != null) appCtx = c.getApplicationContext();
        try {
            String[] cc = country();
            return cc == null ? "" : cc[0];
        } finally {
            appCtx = previous;
        }
    }

    /** English country name matching {@link #countryCode(Context)}, or empty. */
    public static String countryName(Context c) {
        Context previous = appCtx;
        if (c != null) appCtx = c.getApplicationContext();
        try {
            String[] cc = country();
            return cc == null ? "" : cc[1];
        } finally {
            appCtx = previous;
        }
    }

    /** Network/SIM operator name used by stats, or empty. */
    public static String carrierName(Context c) {
        return carrierNameInternal(c);
    }

    public static boolean isEnabled(Context c) {
        if (c == null) return false;
        SharedPreferences p = prefs(c);
        boolean on = p.getBoolean(K_ENABLED, true);
        if (on && p.getString(K_ID, null) == null) {
            try {
                p.edit().putString(K_ID, deriveDeviceKey(c)).commit();
            } catch (Throwable ignored) {
            }
        }
        return on;
    }

    public static void setEnabled(Context c, boolean on) {
        if (c == null) return;
        Context ctx = c.getApplicationContext();
        SharedPreferences p = prefs(ctx);
        SharedPreferences.Editor e = p.edit()
                .putBoolean(K_ASKED, true)
                .putBoolean(K_ENABLED, on)
                .putInt(K_CONSENT_VER, CONSENT_VERSION);
        if (on) {
            if (p.getString(K_ID, null) == null) {
                e.putString(K_ID, deriveDeviceKey(ctx));
            }
        } else {
            e.remove(K_ID);
        }
        e.apply();

        if (!on) {
            synchronized (StatsReporter.class) {
                stopBeat();
                attempting = false;
                connectedAt = 0L;
                rx0 = 0L;
                tx0 = 0L;
                userStopped = false;
                flushRequested = false;
                backoffStep = 0;
                MAIN.removeCallbacks(DEBOUNCED_FLUSH);
                MAIN.removeCallbacks(BACKOFF_FLUSH);
                clearQueue(ctx);
            }
        }
    }

    /**
     * Returns true when the one-time "Anonymous usage stats are ON" notice should be shown.
     * Respects users who already turned stats off (never shows the notice to them).
     */
    public static boolean shouldShowNotice(Context c) {
        if (c == null) return false;
        SharedPreferences p = prefs(c);
        if (p.getInt(K_CONSENT_VER, 0) >= CONSENT_VERSION) return false;
        boolean wasOff = !p.getBoolean(K_ENABLED, true);
        if (wasOff) {
            p.edit().putInt(K_CONSENT_VER, CONSENT_VERSION).apply();
            return false;
        }
        return true;
    }

    /** Marks the one-time notice as seen. Call ONLY after the dialog is actually displayed. */
    public static void markNoticeShown(Context c) {
        if (c == null) return;
        SharedPreferences p = prefs(c);
        p.edit()
                .putInt(K_CONSENT_VER, CONSENT_VERSION)
                .putBoolean(K_ASKED, true)
                .apply();
    }

    private static final String WHAT_IS_SENT =
            "Sent: whether connections succeed or fail and which method, "
                    + "redacted connection error text, app version, Android version, phone model, "
                    + "your country (from SIM or network, never IP), carrier, network type, language, timezone, "
                    + "session length and data used, ad events, and simple feature counts, plus an anonymous hash ID.\n\n"
                    + "Never sent: phone numbers, IMEI, exact location, IP addresses, passwords, tokens, or account emails.";

    /** Legacy Java helper kept for compatibility; Compose UI uses shouldShowNotice/markNoticeShown. */
    public static void askIfNeeded(final Activity a) {
        if (a == null || a.isFinishing() || !shouldShowNotice(a)) return;
        isEnabled(a);
        markNoticeShown(a);
        VersionChecker.buildCardDialog(a, "\uD83D\uDCCA", "Anonymous usage stats are ON",
                "ACE Injector Pro shares anonymous usage stats to fix bugs and improve connections. "
                        + "You can turn this off any time in Settings \u2192 Notifications & Logs.\n\n"
                        + WHAT_IS_SENT,
                "Got it", null, "Turn off", () -> setEnabled(a, false),
                null, null, null, true).show();
    }

    public static void showConsentDialog(Activity a) {
        showConsentDialog(a, null);
    }

    public static void showConsentDialog(final Activity a, final Runnable onChosen) {
        if (a == null || a.isFinishing()) return;
        boolean on = isEnabled(a);
        VersionChecker.buildCardDialog(a, "\uD83D\uDCCA", "Anonymous usage stats",
                "Currently " + (on ? "ON" : "OFF") + ".\n\n" + WHAT_IS_SENT,
                on ? "Keep on" : "Turn on", () -> {
                    setEnabled(a, true);
                    if (onChosen != null) onChosen.run();
                }, on ? "Turn off" : "Keep off", () -> {
                    setEnabled(a, false);
                    if (onChosen != null) onChosen.run();
                }, null, null, null, true).show();
    }

    /** Call when the user taps disconnect, so cancelled attempts aren't counted as failures. */
    public static synchronized void markUserStop() {
        userStopped = true;
    }

    // ---------------- state tracking ----------------

    private static synchronized void onState(String state, String msg) {
        if (appCtx == null || state == null) return;

        com.nusantara.injector.account.ConnectionTimeManager.onState(appCtx, state);

        if (!isEnabled(appCtx)) {
            stopBeat();
            attempting = false;
            connectedAt = 0L;
            rx0 = 0L;
            tx0 = 0L;
            return;
        }

        boolean isStart = SkStatus.SSH_INICIANDO.equals(state)
                || (SkStatus.SSH_CONECTANDO.equals(state) && !attempting && connectedAt == 0L);

        if (isStart) {
            if (!attempting && connectedAt == 0L) {
                attempting = true;
                userStopped = false;
                lastMsg = "";
                lastError = "";
                method = readMethod();
            } else if (attempting) {
                method = readMethod();
            }
            remember(msg);

        } else if (SkStatus.SSH_CONECTADO.equals(state)) {
            // Only start a new session when not already connected (auto-reconnects inside a session
            // do not count as new sessions or double-send connect_ok).
            if (connectedAt == 0L) {
                attempting = false;
                connectedAt = System.currentTimeMillis();
                method = readMethod();
                rx0 = cumulativeRx();
                tx0 = cumulativeTx();
                try {
                    prefs(appCtx).edit()
                            .putInt(K_SESSIONS, prefs(appCtx).getInt(K_SESSIONS, 0) + 1)
                            .commit();
                } catch (Throwable ignored) {
                }
                send("connect_ok", null, null, null, null, null, null, null, null);
                startBeat();
            }

        } else if (SkStatus.SSH_PARANDO.equals(state) || SkStatus.SSH_DESCONECTADO.equals(state)) {
            stopBeat();
            if (attempting) {
                attempting = false;
                boolean cancelled = userStopped;
                String failErr = lastError.isEmpty() ? lastMsg : lastError;
                userStopped = false;
                lastError = "";
                lastMsg = "";
                if (!cancelled) {
                    send("connect_fail", failErr, null, null, null, null, null, null, null);
                }
            } else if (connectedAt > 0L) {
                // Capture totals BEFORE resetting counters/flags so PARANDO -> DESCONECTADO emits once.
                long endRx = cumulativeRx();
                long endTx = cumulativeTx();
                long sessionRx = Math.max(0L, endRx - rx0);
                long sessionTx = Math.max(0L, endTx - tx0);
                int secs = (int) Math.max(0L, (System.currentTimeMillis() - connectedAt) / 1000L);
                connectedAt = 0L;
                rx0 = 0L;
                tx0 = 0L;
                userStopped = false;
                send("session_end", null, secs, sessionRx, sessionTx, null, null, null, null);
            } else {
                userStopped = false;
            }

        } else if (attempting) {
            remember(msg);
        }
    }

    // ---------------- typed event APIs ----------------

    /** Legacy ad helper (retained for existing callers). */
    public static void trackAd(String event) {
        if (appCtx == null) return;
        send(event, null, null, null, null, null, null, null, null);
    }

    /** Ad lifecycle events: ad_view, ad_click, ad_close, reward_earned, ad_fallback_used. */
    public static void trackAdEvent(String event, String network, String format,
                                    String placement, Integer rewardSec) {
        if (appCtx == null || !isEnabled(appCtx)) return;
        try {
            JSONObject props = new JSONObject();
            if (network != null && !network.isEmpty()) props.put("network", network);
            if (format != null && !format.isEmpty()) props.put("format", format);
            send(event, null, null, null, null, placement, null, rewardSec, props);
        } catch (Throwable ignored) {
        }
    }

    /** Ad failure events: ad_load_fail, ad_show_fail. Sent once per attempt. */
    public static void trackAdFailure(String event, String network, String format,
                                      String placement, String errorCode, String errorMessage,
                                      long loadMs, int attempt) {
        if (appCtx == null || !isEnabled(appCtx)) return;
        try {
            String safeMsg = errorMessage == null ? "" : cut(sanitizeError(errorMessage), 200);
            JSONObject props = new JSONObject();
            if (network != null && !network.isEmpty()) props.put("network", network);
            if (format != null && !format.isEmpty()) props.put("format", format);
            if (errorCode != null && !errorCode.isEmpty()) props.put("error_code", cut(errorCode, 80));
            props.put("error_message", safeMsg);
            props.put("load_ms", Math.max(0L, loadMs));
            props.put("attempt", Math.max(1, attempt));
            send(event, safeMsg, null, null, null, placement, null, null, props);
        } catch (Throwable ignored) {
        }
    }

    /** Free-time fallback claim event (30 minutes granted when ads are unavailable). */
    public static void trackFreeTimeClaimed(String placement, int rewardMinutes, String reason) {
        if (appCtx == null || !isEnabled(appCtx)) return;
        try {
            JSONObject props = new JSONObject();
            props.put("reason", reason == null ? "ads_unavailable" : cut(reason, 80));
            send("free_time_claimed", null, null, null, null,
                    placement, null, Math.max(0, rewardMinutes * 60), props);
        } catch (Throwable ignored) {
        }
    }

    public static void trackHotspot(boolean enabled) {
        if (appCtx == null) return;
        send(enabled ? "hotspot_share_on" : "hotspot_share_off",
                null, null, null, null, null, null, null, null);
    }

    public static void trackThemeChange(String theme, String accent) {
        if (appCtx == null) return;
        try {
            trackEvent("theme_change", null, null,
                    new JSONObject().put("theme", theme).put("accent", accent));
        } catch (Throwable ignored) {
        }
    }

    public static void trackFailure(String event, String rawError) {
        if (appCtx == null) return;
        send(event, rawError, null, null, null, null, null, null, null);
    }

    public static void trackRetryCountChange(int count) {
        if (appCtx == null) return;
        try {
            trackEvent("retry_count_change", null, null, new JSONObject().put("n", count));
        } catch (Throwable ignored) {
        }
    }

    public static void trackEvent(String event, String rawError, Integer duration,
                                  JSONObject props) {
        if (appCtx == null) return;
        send(event, rawError, duration, null, null, null, null, null, props);
    }

    // ---------------- context helpers ----------------

    private static void remember(String msg) {
        if (msg != null && msg.trim().length() > 0) {
            lastMsg = sanitizeError(msg.trim());
        }
    }

    private static String sanitizeError(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String out = JWT_PATTERN.matcher(raw).replaceAll("[REDACTED_TOKEN]");
        out = BEARER_PATTERN.matcher(out).replaceAll("Bearer [REDACTED]");
        out = SECRET_KV_PATTERN.matcher(out).replaceAll("$1=[REDACTED]");
        if (SUPABASE_KEY != null && SUPABASE_KEY.length() >= 12) {
            out = out.replace(SUPABASE_KEY, "[REDACTED_KEY]");
        }
        return out;
    }

    private static String readMethod() {
        try {
            int t = new Settings(appCtx).getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
                    Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL);
            return methodName(t);
        } catch (Exception e) {
            return "unknown";
        }
    }

    private static String methodName(int t) {
        switch (t) {
            case Settings.bTUNNEL_TYPE_SSH_DIRECT:
                return "ssh_direct";
            case Settings.bTUNNEL_TYPE_SSH_UDPGW:
                return "ssh_udpgw";
            case Settings.bTUNNEL_TYPE_SSH_PROXY:
                return "ssh_proxy";
            case Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL:
                return "ssh_ssl";
            case Settings.bTUNNEL_TYPE_PAY_SSL:
                return "ws_ssl";
            case Settings.bTUNNEL_TYPE_SSL_RP:
                return "ws_ssl_proxy";
            case Settings.bTUNNEL_TYPE_SSH_SNI:
                return "ssh_sni";
            case Settings.bTUNNEL_TYPE_SLOWDNS:
                return "slowdns";
            case Settings.bTUNNEL_TYPE_V2RAY:
                return "v2ray";
            case Settings.bTUNNEL_TYPE_HYSTERIA2:
                return "hysteria2";
            default:
                return "type_" + t;
        }
    }

    public static boolean isVpnActive() {
        try {
            return SkStatus.isTunnelActive()
                    || com.nusantara.injector.v2ray.AceV2RayBridge.isRunning();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Normalized tunnel category for props: SSH, SSL, SlowDNS, V2Ray, Hysteria2, or none. */
    public static String currentTunnelMethodLabel(Context ctx) {
        if (!isVpnActive()) return "none";
        try {
            Context c = ctx != null ? ctx : appCtx;
            if (c == null) return "none";
            int t = new Settings(c).getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
                    Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL);
            switch (t) {
                case Settings.bTUNNEL_TYPE_SSH_DIRECT:
                case Settings.bTUNNEL_TYPE_SSH_UDPGW:
                case Settings.bTUNNEL_TYPE_SSH_PROXY:
                case Settings.bTUNNEL_TYPE_SSH_SNI:
                    return "SSH";
                case Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL:
                case Settings.bTUNNEL_TYPE_PAY_SSL:
                case Settings.bTUNNEL_TYPE_SSL_RP:
                    return "SSL";
                case Settings.bTUNNEL_TYPE_SLOWDNS:
                    return "SlowDNS";
                case Settings.bTUNNEL_TYPE_V2RAY:
                    return "V2Ray";
                case Settings.bTUNNEL_TYPE_HYSTERIA2:
                    return "Hysteria2";
                default:
                    return "SSH";
            }
        } catch (Throwable ignored) {
            return "none";
        }
    }

    /** Underlying non-VPN network type: wifi, mobile, or none. */
    private static String underlyingNetworkType(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "none";
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                Network[] networks = cm.getAllNetworks();
                boolean hasWifi = false;
                boolean hasMobile = false;
                for (Network net : networks) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                    if (caps == null) continue;
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                        hasWifi = true;
                    } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        hasMobile = true;
                    }
                }
                if (hasWifi) return "wifi";
                if (hasMobile) return "mobile";
                return "none";
            }
            @SuppressWarnings("deprecation")
            android.net.NetworkInfo wifi = cm.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
            if (wifi != null && wifi.isConnected()) return "wifi";
            @SuppressWarnings("deprecation")
            android.net.NetworkInfo mobile = cm.getNetworkInfo(ConnectivityManager.TYPE_MOBILE);
            if (mobile != null && mobile.isConnected()) return "mobile";
        } catch (Throwable ignored) {
        }
        return "none";
    }

    private static String carrierNameInternal(Context ctx) {
        try {
            TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null) return "";
            String op = tm.getNetworkOperatorName();
            if (op == null || op.trim().isEmpty()) {
                op = tm.getSimOperatorName();
            }
            return op == null ? "" : cut(op.trim(), 60);
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** {code, name} from the SIM or network (no GPS, no IP), or null. */
    private static String[] country() {
        try {
            String code = null;
            TelephonyManager tm = (TelephonyManager) appCtx
                    .getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                code = tm.getNetworkCountryIso();
                if (code == null || code.length() != 2) {
                    code = tm.getSimCountryIso();
                }
            }
            if (code == null || code.length() != 2) {
                code = Locale.getDefault().getCountry();
            }
            if (code == null || code.length() != 2) {
                return null;
            }
            code = code.toUpperCase(Locale.US);
            String name = new Locale("", code).getDisplayCountry(Locale.ENGLISH);
            return new String[] { code, name };
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------- sending ----------------

    private static void send(String rawEvent, String err, Integer secs, Long rx, Long tx,
                             String placement, String variant, Integer rewardSec,
                             JSONObject extraProps) {
        if (appCtx == null || rawEvent == null) return;
        // Check enabled BEFORE reading install_id so the first app_open is never dropped.
        if (!isEnabled(appCtx)) return;
        String event = rawEvent.trim().toLowerCase(Locale.US);
        if (!VALID_EVENT.matcher(event).matches()) {
            Log.w(TAG, "Skipping invalid event name: " + rawEvent);
            return;
        }

        SharedPreferences p = prefs(appCtx);
        String id = p.getString(K_ID, null);
        if (id == null) return;

        try {
            JSONObject o = new JSONObject();
            // Allowed public.app_stats columns ONLY:
            o.put("install_id", id);
            o.put("event_id", UUID.randomUUID().toString());
            o.put("device_key", id);
            o.put("event", event);
            o.put("method", event.startsWith("ad_") || "reward_earned".equals(event)
                    || "free_time_claimed".equals(event) ? "ad" : method);
            o.put("app_version", appVersion());
            o.put("android", Build.VERSION.SDK_INT);
            o.put("device", cut(Build.MANUFACTURER + " " + Build.MODEL, 80));

            int launches = p.getInt(K_LAUNCH, 0);
            int sessions = p.getInt(K_SESSIONS, 0);
            int days = p.getInt(K_DAYS, 0);
            long firstSeen = p.getLong(K_FIRST, 0L);
            if (launches > 0) o.put("launch_count", launches);
            if (sessions > 0) o.put("session_count", sessions);
            if (days > 0) o.put("days_active", days);
            if (firstSeen > 0L) o.put("first_seen", firstSeen);

            String[] cc = country();
            if (cc != null) {
                o.put("country_code", cc[0]);
                o.put("country", cut(cc[1], 60));
            }
            if (err != null && err.length() > 0) {
                o.put("error", cut(sanitizeError(err), 3900));
            }
            if (secs != null) o.put("duration_sec", Math.max(0, secs));
            if (rx != null) o.put("rx_bytes", Math.max(0L, rx));
            if (tx != null) o.put("tx_bytes", Math.max(0L, tx));
            if (placement != null && !placement.isEmpty()) o.put("placement", cut(placement, 64));
            if (variant != null && !variant.isEmpty()) o.put("variant", cut(variant, 64));
            if (rewardSec != null) o.put("reward_sec", Math.max(0, rewardSec));

            JSONObject props = new JSONObject();
            if (extraProps != null) {
                Iterator<String> keys = extraProps.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    props.put(k, extraProps.opt(k));
                }
            }
            // Extra context on every event (no phone number, IMEI, exact location, IP, or email).
            String carrier = carrierNameInternal(appCtx);
            if (!carrier.isEmpty()) props.put("carrier", carrier);
            props.put("network_type", underlyingNetworkType(appCtx));
            props.put("vpn_connected", isVpnActive());
            props.put("tunnel_method", currentTunnelMethodLabel(appCtx));
            String lang = Locale.getDefault().getLanguage();
            if (lang != null && !lang.isEmpty()) props.put("language", cut(lang, 16));
            String tz = TimeZone.getDefault().getID();
            if (tz != null && !tz.isEmpty()) props.put("timezone", cut(tz, 64));

            if (props.toString().length() <= 4096) {
                o.put("props", props);
            }

            post(o);
        } catch (Exception e) {
            Log.w(TAG, "Failed to build event " + event + ": " + e.getMessage());
        }
    }

    private static void post(final JSONObject body) {
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                if (!isEnabled(appCtx)) return;
                boolean ok = postBlocking(body);
                if (!ok) {
                    enqueue(appCtx, body);
                    scheduleBackoff();
                    return;
                }
                backoffStep = 0;
                MAIN.removeCallbacks(BACKOFF_FLUSH);
                scheduleFlush();
            }
        });
    }

    // ---- heartbeat: keeps a session countable even when the app is killed ----

    private static Handler beatHandler;

    private static synchronized void startBeat() {
        stopBeat();
        beatHandler = new Handler(Looper.getMainLooper());
        beatHandler.postDelayed(beatTick, 60_000L);
    }

    private static synchronized void stopBeat() {
        if (beatHandler != null) {
            beatHandler.removeCallbacksAndMessages(null);
            beatHandler = null;
        }
    }

    private static final Runnable beatTick = new Runnable() {
        @Override
        public void run() {
            try {
                if (connectedAt > 0L && appCtx != null && isEnabled(appCtx)) {
                    int secs = (int) Math.max(0L, (System.currentTimeMillis() - connectedAt) / 1000L);
                    long rx = Math.max(0L, cumulativeRx() - rx0);
                    long tx = Math.max(0L, cumulativeTx() - tx0);
                    send("session_beat", null, secs, rx, tx, null, null, null, null);
                }
            } catch (Throwable ignored) {
            }
            if (beatHandler != null) {
                beatHandler.postDelayed(this, 60_000L);
            }
        }
    };

    public interface FlushResult {
        void onResult(int before, int after);
    }

    public static void flushNow(final Context ctx, final FlushResult cb) {
        if (ctx != null) appCtx = ctx.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                int before = 0;
                try { before = readQueue(appCtx).length(); } catch (Throwable ignored) { }
                try { runFlushPass(); } catch (Throwable ignored) { }
                int after = 0;
                try { after = readQueue(appCtx).length(); } catch (Throwable ignored) { }
                if (cb != null) {
                    final int b = before;
                    final int a = after;
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onResult(b, a);
                        }
                    });
                }
            }
        });
    }

    public static void flushNow(Context ctx) {
        if (ctx != null) appCtx = ctx.getApplicationContext();
        scheduleFlush();
    }

    private static void scheduleFlush() {
        if (appCtx == null || !isEnabled(appCtx)) return;
        synchronized (StatsReporter.class) {
            if (flushing) {
                flushRequested = true;
                return;
            }
            flushing = true;
        }
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean keepGoing = true;
                    while (keepGoing) {
                        runFlushPass();
                        synchronized (StatsReporter.class) {
                            if (flushRequested && isEnabled(appCtx)) {
                                flushRequested = false;
                            } else {
                                flushing = false;
                                keepGoing = false;
                            }
                        }
                    }
                } catch (Throwable t) {
                    synchronized (StatsReporter.class) {
                        flushing = false;
                        flushRequested = false;
                    }
                }
            }
        });
    }

    private static void scheduleBackoff() {
        if (appCtx == null || !isEnabled(appCtx)) return;
        long delay;
        synchronized (StatsReporter.class) {
            int idx = Math.min(backoffStep, BACKOFF_MS.length - 1);
            delay = BACKOFF_MS[idx];
            if (backoffStep < BACKOFF_MS.length - 1) backoffStep++;
        }
        MAIN.removeCallbacks(BACKOFF_FLUSH);
        MAIN.postDelayed(BACKOFF_FLUSH, delay);
    }

    /**
     * One HTTP POST; true when accepted (2xx or HTTP 409 Postgres code 23505 duplicate event_id).
     * Retries once with only the public key if a signed-in request returns HTTP 401.
     */
    private static boolean postBlocking(JSONObject body) {
        if (appCtx == null || !isEnabled(appCtx)) return false;
        if (SUPABASE_URL == null || SUPABASE_URL.isEmpty()
                || SUPABASE_KEY == null || SUPABASE_KEY.isEmpty()) {
            return false;
        }

        String eventName = body.optString("event", "?");
        String userToken = null;
        try {
            if (com.nusantara.injector.account.AccountManager.isAuthenticated(appCtx)) {
                String t = com.nusantara.injector.account.AccountManager.accessToken(appCtx);
                if (t != null && t.length() > 0) userToken = t;
            }
        } catch (Throwable ignored) {
        }

        int code = executePost(body, userToken != null ? userToken : SUPABASE_KEY, eventName);
        if (code == 401 && userToken != null) {
            // Expired session token — retry once using only the public anon key.
            code = executePost(body, SUPABASE_KEY, eventName);
        }
        return code >= 200 && code < 300 || code == -409;
    }

    /** Returns HTTP status code, or -409 sentinel when 409 contains Postgres 23505, or -1 on error. */
    private static int executePost(JSONObject body, String bearerToken, String eventName) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(SUPABASE_URL + "/rest/v1/app_stats")
                    .openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15_000);
            c.setReadTimeout(15_000);
            c.setDoOutput(true);
            c.setRequestProperty("apikey", SUPABASE_KEY);
            c.setRequestProperty("Authorization", "Bearer " + bearerToken);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Prefer", "return=minimal");
            byte[] data = body.toString().getBytes("UTF-8");
            c.setFixedLengthStreamingMode(data.length);
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.close();
            int code = c.getResponseCode();
            if (code == 409) {
                String errBody = readErrorBody(c);
                if (errBody.contains("23505")) {
                    Log.i(TAG, "event=" + eventName + " status=409(23505_dup_ok)");
                    return -409;
                }
            }
            if (code >= 200 && code < 300) {
                Log.i(TAG, "event=" + eventName + " status=" + code);
            } else {
                Log.w(TAG, "event=" + eventName + " status=" + code);
            }
            return code;
        } catch (Exception e) {
            Log.w(TAG, "event=" + eventName + " status=err(" + e.getClass().getSimpleName() + ")");
            return -1;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readErrorBody(HttpURLConnection c) {
        InputStream es = null;
        try {
            es = c.getErrorStream();
            if (es == null) return "";
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[1024];
            int n;
            int total = 0;
            while ((n = es.read(b)) != -1 && total < 4096) {
                buf.write(b, 0, n);
                total += n;
            }
            return buf.toString("UTF-8");
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (es != null) {
                try { es.close(); } catch (Throwable ignored) { }
            }
        }
    }

    /** Number of events waiting in the local queue. */
    public static int pendingCount(Context ctx) {
        try {
            return readQueue(ctx != null ? ctx : appCtx).length();
        } catch (Throwable t) {
            return 0;
        }
    }

    // ---------------- offline queue ----------------

    private static final int QUEUE_MAX = 100;

    private static File queueFile(Context ctx) {
        return new File(ctx.getFilesDir(), "stats_queue.json");
    }

    private static void clearQueue(Context ctx) {
        try {
            File f = queueFile(ctx);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {
        }
    }

    private static JSONArray readQueue(Context ctx) {
        try {
            if (ctx == null) return new JSONArray();
            File f = queueFile(ctx);
            if (!f.exists() || f.length() == 0 || f.length() > 1024 * 1024) {
                return new JSONArray();
            }
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) != -1) {
                buf.write(b, 0, n);
            }
            in.close();
            return new JSONArray(buf.toString("UTF-8"));
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    private static void writeQueue(Context ctx, JSONArray q) {
        try {
            if (ctx == null) return;
            File f = queueFile(ctx);
            if (q == null || q.length() == 0) {
                if (f.exists()) f.delete();
                return;
            }
            FileOutputStream out = new FileOutputStream(f);
            try {
                out.write(q.toString().getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void enqueue(Context ctx, JSONObject body) {
        if (ctx == null || body == null || !isEnabled(ctx)) return;
        try {
            synchronized (StatsReporter.class) {
                JSONArray q = readQueue(ctx);
                q.put(body);
                while (q.length() > QUEUE_MAX) {
                    JSONArray nq = new JSONArray();
                    for (int i = q.length() - QUEUE_MAX; i < q.length(); i++) {
                        nq.put(q.opt(i));
                    }
                    q = nq;
                }
                writeQueue(ctx, q);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Drains queued events in order (keeping each event's original event_id and app_version).
     * Stops immediately on first failure and preserves any events added mid-flush.
     */
    private static void runFlushPass() {
        final Context ctx = appCtx;
        if (ctx == null || !isEnabled(ctx) || !NetState.isOnline(ctx)) return;

        JSONArray snapshot;
        synchronized (StatsReporter.class) {
            snapshot = readQueue(ctx);
            if (snapshot.length() == 0) return;
        }

        Set<String> sentIds = new HashSet<String>();
        boolean failed = false;
        for (int i = 0; i < snapshot.length(); i++) {
            if (!isEnabled(ctx)) {
                synchronized (StatsReporter.class) {
                    clearQueue(ctx);
                }
                return;
            }
            if (!NetState.isOnline(ctx)) {
                failed = true;
                break;
            }
            JSONObject o = snapshot.optJSONObject(i);
            if (o == null) continue;
            if (postBlocking(o)) {
                String eid = o.optString("event_id", "");
                if (!eid.isEmpty()) sentIds.add(eid);
            } else {
                failed = true;
                break; // stop this pass immediately on failure
            }
        }

        if (!sentIds.isEmpty()) {
            synchronized (StatsReporter.class) {
                JSONArray live = readQueue(ctx);
                JSONArray keep = new JSONArray();
                for (int i = 0; i < live.length(); i++) {
                    JSONObject o = live.optJSONObject(i);
                    if (o == null) continue;
                    String eid = o.optString("event_id", "");
                    if (eid.isEmpty() || !sentIds.contains(eid)) {
                        keep.put(o);
                    }
                }
                writeQueue(ctx, keep);
            }
        }

        if (failed) {
            scheduleBackoff();
        } else {
            backoffStep = 0;
            MAIN.removeCallbacks(BACKOFF_FLUSH);
        }
    }

    // ---------------- helpers ----------------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String appVersion() {
        String v = vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.VERSION_NAME;
        return (v != null && v.length() > 0) ? v : "15.0";
    }

    private static long cumulativeRx() {
        try {
            return Math.max(0L, TrafficMonitor.cumulativeDown());
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static long cumulativeTx() {
        try {
            return Math.max(0L, TrafficMonitor.cumulativeUp());
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }
}
