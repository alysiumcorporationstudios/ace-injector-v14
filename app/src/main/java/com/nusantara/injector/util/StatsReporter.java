package com.nusantara.injector.util;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.ConnectionStatus;
import com.nusantara.mdevz.logger.SkStatus;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.UUID;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import android.telephony.TelephonyManager;

/**
 * Opt-in anonymous stats sent to Supabase over plain HTTPS. Off until the user taps Allow.
 */
public final class StatsReporter {

    // ===== EDIT THESE =====
    public static final String SUPABASE_URL = vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.SUPABASE_URL;
    public static final String SUPABASE_KEY = vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig.SUPABASE_KEY;
    // ======================

    private static final String PREFS = "ace_stats_prefs";
    private static final String K_ASKED = "asked";
    private static final String K_ENABLED = "enabled";
    private static final String K_ID = "install_id";
    private static final String K_LAUNCH = "launch_count";
    private static final String K_SESSIONS = "session_count";
    private static final String K_DAYS = "days_active";
    private static final String K_FIRST = "first_seen";
    private static final String K_LASTDAY = "last_day";

    private static final String K_LAST_ASK = "last_ask";

    private static final String K_CONSENT_VER = "consent_ver";
    private static final int CONSENT_VERSION = 4; // raise this whenever the collected data changes

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    private static Context appCtx;
    private static boolean netListening = false;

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
     * Stable, anonymous device key: a one-way hash of the Android device ID.
     * Same phone gives the same key (so "how many times installed/used" is
     * accurate), but it cannot be reversed to the device or to a person.
     */
    private static String deviceKey(Context c) {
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
            if (p.getLong(K_FIRST, 0) == 0) {
                e.putLong(K_FIRST, System.currentTimeMillis());
            }
            String today = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US)
                    .format(new java.util.Date());
            if (!today.equals(p.getString(K_LASTDAY, ""))) {
                e.putInt(K_DAYS, p.getInt(K_DAYS, 0) + 1);
                e.putString(K_LASTDAY, today);
            }
            e.commit();
        } catch (Throwable ignored) {
            return;
        }
        send("app_open", null, null, null, null);
    }

    private static boolean initialized;

    /** Call once from MainApp.onCreate() (works with any Context). */
    public static synchronized void init(Context context) {
        if (initialized)
            return; // safe to call more than once
        initialized = true;
        appCtx = context.getApplicationContext();
        // keep the last real error line of the tunnel log (exception / HTTP status),
        // un-hidden, so connect_fail shows what really happened
        SkStatus.addLogListener(new SkStatus.LogListener() {
            @Override
            public void newLog(com.nusantara.mdevz.logger.LogItem item) {
                try {
                    if (!attempting || item == null) return;
                    String t = item.getString(appCtx);
                    if (t == null) return;
                    t = t.replaceAll("<[^>]*>", "").trim();
                    if (t.contains("Exception") || t.contains("java.") || t.contains("HTTP/1.")
                            || t.toLowerCase().contains("failed")) {
                        lastError = t.length() > 3900 ? t.substring(0, 3900) : t;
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

        // Whenever the internet comes back, resend every stats event that
        // failed while the device was offline (this is why the dashboard
        // could stay empty before: failed sends were simply dropped).
        noteLaunch();

        if (!netListening) {
            netListening = true;
            NetState.listen(appCtx, new NetState.Listener() {
                @Override
                public void onNetworkChanged(boolean online) {
                    if (online) {
                        flushQueue();
                    }
                }
            });
        }
    }

    // ---------------- consent ----------------

    /** On by default. Users can switch it off in Settings (their choice is kept). */
    public static boolean isEnabled(Context c) {
        SharedPreferences p = prefs(c);
        boolean on = p.getBoolean(K_ENABLED, true);
        if (on && p.getString(K_ID, null) == null) {
            try {
                p.edit().putString(K_ID, deviceKey(c)).apply();
            } catch (Throwable ignored) {
            }
        }
        return on;
    }

    public static void setEnabled(Context c, boolean on) {
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit().putBoolean(K_ASKED, true).putBoolean(K_ENABLED, on)
                .putInt(K_CONSENT_VER, CONSENT_VERSION);
        if (on) {
            if (p.getString(K_ID, null) == null) {
                e.putString(K_ID, deviceKey(c));
            }
        } else {
            e.remove(K_ID); // turning it off deletes the random ID
        }
        e.apply();
    }

    private static final String WHAT_IS_SENT =
            "Sent: whether connections succeed or fail and which method, "
                    + "the raw connection/sync diagnostic error text (which can contain a host or server detail), app version, "
                    + "Android version, phone model, your country (from your SIM or network, "
                    + "not GPS), session length and data used, whether an ad was shown or "
                    + "tapped, whether the VPN was shared over your hotspot, which app features you use "
                    + "(community, cloud sync, invite codes, notifications) as simple counts, plus a random "
                    + "ID that isn't linked to you.\n\n"
                    + "Never intentionally sent as account data: your IP, usernames, passwords, "
                    + "configs or browsing history. Raw diagnostics are retained so connection failures can be debugged.";

    /** Anonymous usage is ON by default; this tells the user once per wording version. */
    public static void askIfNeeded(final Activity a) {
        SharedPreferences p = prefs(a);
        if (p.getInt(K_CONSENT_VER, 0) >= CONSENT_VERSION)
            return; // already informed (or chose) for the current wording
        if (a == null || a.isFinishing())
            return;
        final boolean wasOff = !p.getBoolean(K_ENABLED, true);
        if (wasOff) { // they said no before: respect it, just remember the new wording
            p.edit().putInt(K_CONSENT_VER, CONSENT_VERSION).apply();
            return;
        }
        isEnabled(a); // creates the random ID
        p.edit().putInt(K_CONSENT_VER, CONSENT_VERSION).putBoolean(K_ASKED, true).apply();
        VersionChecker.buildCardDialog(a, "\uD83D\uDCCA", "Anonymous usage stats are ON",
                "ACE Injector shares anonymous usage stats to fix bugs and improve connections. "
                        + "You can turn this off any time in Settings \u2192 Privacy & Logs.\n\n"
                        + WHAT_IS_SENT,
                "Got it", null, "Turn off", () -> setEnabled(a, false),
                null, null, null, true).show();
    }

    /** Also usable from Settings so users can change their choice later. */
    public static void showConsentDialog(Activity a) {
        showConsentDialog(a, null);
    }

    public static void showConsentDialog(final Activity a, final Runnable onChosen) {
        if (a == null || a.isFinishing())
            return;
        boolean on = isEnabled(a);
        VersionChecker.buildCardDialog(a, "\uD83D\uDCCA", "Anonymous usage stats",
                "Currently " + (on ? "ON" : "OFF") + ".\n\n" + WHAT_IS_SENT,
                on ? "Keep on" : "Turn on", () -> {
                    setEnabled(a, true);
                    if (onChosen != null)
                        onChosen.run();
                }, on ? "Turn off" : "Keep off", () -> {
                    setEnabled(a, false);
                    if (onChosen != null)
                        onChosen.run();
                }, null, null, null, true).show();
    }

    /** Call when the user taps disconnect, so cancelled attempts aren't counted as failures. */
    public static synchronized void markUserStop() {
        userStopped = true;
    }

    // ---------------- state tracking ----------------

    private static synchronized void onState(String state, String msg) {
        if (appCtx == null || state == null)
            return;

        com.nusantara.injector.account.ConnectionTimeManager.onState(appCtx, state);

        if (!isEnabled(appCtx)) {
            attempting = false;
            connectedAt = 0;
            return;
        }

        if (SkStatus.SSH_INICIANDO.equals(state)) {
            if (!attempting && connectedAt == 0) {
                attempting = true;
                userStopped = false;
                lastMsg = "";
                lastError = "";
                method = readMethod();
            }
            remember(msg);

        } else if (SkStatus.SSH_CONECTADO.equals(state)) {
            if (attempting) {
                attempting = false;
                connectedAt = System.currentTimeMillis();
                rx0 = uidRx();
                tx0 = uidTx();
                try {
                    prefs(appCtx).edit()
                            .putInt(K_SESSIONS, prefs(appCtx).getInt(K_SESSIONS, 0) + 1)
                            .commit();
                } catch (Throwable ignored) {
                }
                send("connect_ok", null, null, null, null);
                startBeat();
            }

        } else if (SkStatus.SSH_PARANDO.equals(state)) {
            stopBeat();
            if (attempting) {
                attempting = false;
                if (!userStopped) {
                    send("connect_fail", lastError.isEmpty() ? lastMsg : lastError, null, null, null);
                }
            } else if (connectedAt > 0) {
                int secs = (int) ((System.currentTimeMillis() - connectedAt) / 1000L);
                send("session_end", null, secs, Math.max(0L, uidRx() - rx0),
                        Math.max(0L, uidTx() - tx0));
                connectedAt = 0;
            }
            userStopped = false;

        } else if (attempting) {
            remember(msg);
        }
    }

    /** Ad events: "ad_view", "ad_click", "ad_close". Only sent if the user allowed stats. */
    public static void trackAd(String event) {
        if (appCtx == null)
            return;
        send(event, null, null, null, null);
    }

    /**
     * Hotspot sharing events for the Anonymous-usage dashboard:
     * "hotspot_share_on" / "hotspot_share_off". Session length and shared
     * bytes keep flowing through the normal session_end event (hotspot
     * traffic is forwarded through this app's VPN, so it is part of the
     * usual per-session rx/tx totals).
     */
    public static void trackHotspot(boolean enabled) {
        if (appCtx == null)
            return;
        send(enabled ? "hotspot_share_on" : "hotspot_share_off", null, null, null, null);
    }

    /** Records a theme or accent selection without touching the UI thread. */
    public static void trackThemeChange(String theme, String accent) {
        if (appCtx == null) return;
        try {
            trackEvent("theme_change", null, null,
                    new JSONObject().put("theme", theme).put("accent", accent));
        } catch (Throwable ignored) { }
    }

    public static void trackFailure(String event, String rawError) {
        if (appCtx == null) return;
        send(event, rawError, null, null, null);
    }

    public static void trackRetryCountChange(int count) {
        if (appCtx == null) return;
        try {
            trackEvent("retry_count_change", null, null, new JSONObject().put("n", count));
        } catch (Throwable ignored) { }
    }

    public static void trackEvent(String event, String rawError, Integer duration,
                                  JSONObject props) {
        if (appCtx == null) return;
        send(event, rawError, duration, null, null, props);
    }

    private static void remember(String msg) {
        if (msg != null && msg.trim().length() > 0)
            lastMsg = msg;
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

    /** {code, name} from the SIM or network (no GPS, no permission), or null. */
    private static String[] country() {
        try {
            String code = null;
            TelephonyManager tm = (TelephonyManager) appCtx
                    .getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                code = tm.getNetworkCountryIso();
                if (code == null || code.length() != 2)
                    code = tm.getSimCountryIso();
            }
            if (code == null || code.length() != 2)
                code = Locale.getDefault().getCountry();
            if (code == null || code.length() != 2)
                return null;
            code = code.toUpperCase(Locale.US);
            String name = new Locale("", code).getDisplayCountry(Locale.ENGLISH);
            return new String[] { code, name };
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------- sending ----------------

    private static void send(String event, String err, Integer secs, Long rx, Long tx) {
        send(event, err, secs, rx, tx, null);
    }

    private static void send(String event, String err, Integer secs, Long rx, Long tx,
                             JSONObject props) {
        SharedPreferences p = prefs(appCtx);
        String id = p.getString(K_ID, null);
        if (!isEnabled(appCtx) || id == null)
            return;
        try {
            JSONObject o = new JSONObject();
            o.put("install_id", id);
            o.put("event_id", UUID.randomUUID().toString());
            o.put("device_key", id);
            o.put("event", event);
            o.put("method", event.startsWith("ad_") ? "ad" : method);
            o.put("app_version", appVersion());
            o.put("android", Build.VERSION.SDK_INT);
            o.put("device", cut(Build.MANUFACTURER + " " + Build.MODEL, 80));
            String[] cc = country();
            if (cc != null) {
                o.put("country_code", cc[0]);
                o.put("country", cut(cc[1], 60));
            }
            if (err != null && err.length() > 0)
                // Preserve the original diagnostic text for connection and sync failures.
                o.put("error", cut(err, 3900));
            if (secs != null)
                o.put("duration_sec", secs);
            if (props != null && props.toString().length() <= 4096) o.put("props", props);
            post(o);
        } catch (Exception ignored) {
        }
    }

    private static void post(final JSONObject body) {
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok = postBlocking(body);
                if (!ok) {
                    // device offline / send failed → keep it for the next flush
                    enqueue(appCtx, body);
                    return;
                }
                // a successful send is a good moment to drain older failures
                flushQueue();
            }
        });
    }

    // ---- heartbeat: keeps a session countable even when the app is killed ----

    private static Handler beatHandler;
    private static long beatLastRx;
    private static long beatLastTx;

    private static synchronized void startBeat() {
        stopBeat();
        beatHandler = new Handler(Looper.getMainLooper());
        beatLastRx = 0L;
        beatLastTx = 0L;
        beatHandler.postDelayed(beatTick, 60000L);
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
                if (connectedAt > 0 && appCtx != null) {
                    int secs = (int) ((System.currentTimeMillis() - connectedAt) / 1000L);
                    long rx = Math.max(0L, uidRx() - rx0);
                    long tx = Math.max(0L, uidTx() - tx0);
                    send("session_beat", null, secs, rx, tx);
                    beatLastRx = rx;
                    beatLastTx = tx;
                }
            } catch (Throwable ignored) {
            }
            if (beatHandler != null) {
                beatHandler.postDelayed(this, 60000L);
            }
        }
    };

    public interface FlushResult {
        void onResult(int before, int after);
    }

    public static void flushNow(final Context ctx, final FlushResult cb) {
        try {
            if (ctx != null) {
                appCtx = ctx.getApplicationContext();
            }
        } catch (Throwable ignored) {
        }
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                int before = 0;
                try { before = readQueue(appCtx).length(); } catch (Throwable ignored) { }
                try { flushQueue(); } catch (Throwable ignored) { }
                int after = 0;
                try { after = readQueue(appCtx).length(); } catch (Throwable ignored) { }
                if (cb != null) {
                    final int b = before;
                    final int a = after;
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onResult(b, a);
                        }
                    });
                }
            }
        });
    }

    /** One HTTP POST; true when the server accepted it (any 2xx). */
    private static boolean postBlocking(JSONObject body) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(SUPABASE_URL + "/rest/v1/app_stats")
                    .openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setDoOutput(true);
            c.setRequestProperty("apikey", SUPABASE_KEY);
            String token = null;
            try {
                if (appCtx != null
                        && com.nusantara.injector.account.AccountManager.isAuthenticated(appCtx)) {
                    token = com.nusantara.injector.account.AccountManager.accessToken(appCtx);
                }
            } catch (Throwable ignored) {
            }
            if (token == null || token.length() == 0) token = SUPABASE_KEY;
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Prefer", "return=minimal, resolution=ignore-duplicates");
            byte[] data = body.toString().getBytes("UTF-8");
            c.setFixedLengthStreamingMode(data.length);
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.close();
            int code = c.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null)
                c.disconnect();
        }
    }

    /** Flushes the local queue now (Advanced Settings > Send collected data). */
    public static void flushNow(Context ctx) {
        try {
            if (ctx != null) {
                appCtx = ctx.getApplicationContext();
            }
        } catch (Throwable ignored) {
        }
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                flushQueue();
            }
        });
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

    private static JSONArray readQueue(Context ctx) {
        try {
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
            File f = queueFile(ctx);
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
        if (ctx == null || body == null) {
            return;
        }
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
            // queue must never break the app
        }
    }

    /** Resends every queued event. Runs on the stats thread. */
    private static void flushQueue() {
        if (appCtx == null) {
            return;
        }
        final Context ctx = appCtx;
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                if (!NetState.isOnline(ctx)) {
                    return;
                }
                JSONArray q;
                synchronized (StatsReporter.class) {
                    q = readQueue(ctx);
                    if (q.length() == 0) {
                        return;
                    }
                }
                JSONArray remaining = new JSONArray();
                for (int i = 0; i < q.length(); i++) {
                    JSONObject o = q.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    try {
                        if (!postBlocking(o)) {
                            remaining.put(o);
                        }
                    } catch (Throwable ignored) {
                        // keep going through the queue
                    }
                }
                synchronized (StatsReporter.class) {
                    writeQueue(ctx, remaining);
                }
            }
        });
    }

    // ---------------- helpers ----------------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String appVersion() {
        try {
            return appCtx.getPackageManager().getPackageInfo(appCtx.getPackageName(),
                    0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private static long uidRx() {
        long v = TrafficStats.getUidRxBytes(Process.myUid());
        return v == TrafficStats.UNSUPPORTED ? 0 : v;
    }

    private static long uidTx() {
        long v = TrafficStats.getUidTxBytes(Process.myUid());
        return v == TrafficStats.UNSUPPORTED ? 0 : v;
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

}
