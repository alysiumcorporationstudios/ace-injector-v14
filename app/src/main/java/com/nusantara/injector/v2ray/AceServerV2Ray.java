package com.nusantara.injector.v2ray;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumPaywall;
import com.nusantara.injector.util.AceApi;
import com.nusantara.injector.util.DeviceRegistry;
import com.nusantara.injector.util.UsageRecorder;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.ConnectionStatus;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.v2ray.V2RayProfile;
import com.nusantara.mdevz.v2ray.V2RayProfileStore;

import org.json.JSONObject;

/**
 * ACE: server-delivered V2Ray servers. The servers table carries only the
 * display row (id, name, tag, status, …) — never a config. Tapping a V2Ray
 * server fetches the full Xray config TEMPLATE as TEXT from the
 * {@code get_server_v2ray_config} RPC, stores it ONLY in the app's
 * Keystore-encrypted SecurePreferences profile store (the same store the SSH
 * method uses for passwords) so auto-reconnect works without a new fetch, and
 * starts the existing V2Ray runtime with it (the placeholders
 * $SOCKS5_LISTEN_HOST/$SOCKS5_LISTEN_PORT/$HTTP_LISTEN_HOST/$HTTP_LISTEN_PORT
 * are replaced as text at start time by V2RayConfigBuilder.buildRuntime).
 *
 * Security rules:
 *  - the config is never cached in plain text (no files, no logs, no prefs
 *    outside the Keystore-encrypted store);
 *  - the bridge wipes the copy the runtime holds (MMKV) once the core stops;
 *  - guests cannot fetch (SIGN_IN_REQUIRED routes to the sign-in sheet);
 *  - premium-tagged servers route PREMIUM_REQUIRED to the paywall;
 *  - a profile whose expires_at passed cannot start again;
 *  - sign-out wipes every server-delivered profile;
 *  - logs carry the server id and result only — never the config.
 */
public final class AceServerV2Ray {

    public interface Callback {
        /** kind: "guest" | "paywall" | "signin" | "error" | "applied" */
        void done(String kind, String message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** In-memory copy of the active server-delivered profile (cleared on
     *  disconnect; dies with the process — never written to plain storage). */
    private static volatile V2RayProfile currentServerProfile = null;
    /** Handler ticking the expiry watcher while a server profile is active. */
    private static final Handler EXPIRY = new Handler(Looper.getMainLooper());
    private static Runnable expiryTick = null;

    private AceServerV2Ray() {}

    /** The active server-delivered profile, or null (local tunnel types). */
    public static V2RayProfile currentServerProfile() {
        return currentServerProfile;
    }

    /** Clears the in-memory config copy (called on disconnect / stop-all). */
    public static void clearInMemory() {
        currentServerProfile = null;
    }

    // ------------------------------------------------------------------
    // Connect flow (tap on a V2Ray server row)
    // ------------------------------------------------------------------

    /**
     * Full flow for tapping a V2Ray server: sign-in check → offline check →
     * RPC fetch → encrypted apply → start the tunnel. Callback runs on the
     * main thread with a UI kind ("guest", "paywall", "signin", "error",
     * "applied").
     */
    public static void connect(final Activity activity, final JSONObject serverRow,
                               final Callback callback) {
        final String serverId = serverRow.optString("id", "");
        final String name = serverRow.optString("name", "");
        final String tag = serverRow.optString("tag", "free");

        // a) Guests cannot use V2Ray servers — sign-in sheet.
        if (!AccountManager.isAuthenticated(activity)) {
            post(callback, "guest", "Sign in to use this server");
            return;
        }
        // Premium-tagged servers: paywall (the RPC would also refuse).
        if ("premium".equalsIgnoreCase(tag) && !AccountManager.isPremium(activity)) {
            post(callback, "paywall", "Premium servers");
            return;
        }

        // 4) OFFLINE: with a valid encrypted cache the cached profile still
        //    connects; without one the fetch cannot happen.
        if (!hasActiveNetwork(activity)) {
            V2RayProfile cached = cachedProfileFor(activity, serverId);
            if (cached != null && !cached.isExpired()) {
                applyAndStart(activity, cached, name, serverId);
                post(callback, "applied", "Server applied (offline cache): " + name);
            } else {
                post(callback, "error", "No internet - cannot fetch server config");
            }
            return;
        }

        // Connecting state while the RPC is in flight (drives the
        // notification + home-screen label through SkStatus).
        SkStatus.updateStateString(SkStatus.SSH_INICIANDO,
                "Fetching server config for " + name + "...");

        final JSONObject body = new JSONObject();
        try {
            body.put("p_server_id", serverId);
        } catch (Exception ignored) {
        }
        AceApi.rpcAsync(activity, "get_server_v2ray_config", body,
                new AceApi.Callback() {
                    @Override
                    public void done(boolean ok, Object result, AceApi.ApiError error) {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (!ok || !(result instanceof JSONObject)) {
                            handleRpcError(activity, serverId, name,
                                    error != null ? error : new AceApi.ApiError(null,
                                            "Request failed"), callback);
                            return;
                        }
                        JSONObject resp = (JSONObject) result;
                        String configText = resp.optString("config", "");
                        boolean locked = resp.optBoolean("locked", true);
                        long expiresAt = DeviceRegistry.parseIso(
                                resp.optString("expires_at", ""));

                        // The config arrives as TEXT (placeholders may be
                        // unquoted) — sanity-check it without parsing.
                        if (configText.trim().isEmpty()
                                || !configText.contains("outbounds")) {
                            post(callback, "error",
                                    "Server is not configured");
                            SkStatus.logError("<strong>Failed: server sent no usable "
                                    + "config — not retrying</strong>");
                            SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO,
                                    "Disconnected");
                            return;
                        }

                        V2RayProfile p = new V2RayProfile();
                        p.name = name;
                        p.protocol = guessProtocol(configText);
                        p.configJson = configText;
                        p.fromServer = true;
                        p.serverId = serverId;
                        p.locked = locked;
                        p.expiresAt = expiresAt;

                        applyAndStart(activity, p, name, serverId);
                        post(callback, "applied", "Server applied: " + name);
                    }
                });
    }

    /** Routes RPC failures to the right UI (sign-in / paywall / snackbar). */
    private static void handleRpcError(Activity activity, String serverId, String name,
                                       AceApi.ApiError error, Callback callback) {
        if (AceApi.CODE_SIGN_IN_REQUIRED.equals(error.code)) {
            post(callback, "signin", "Sign in to use this server");
            return;
        }
        if (AceApi.CODE_PREMIUM_REQUIRED.equals(error.code)) {
            post(callback, "paywall", "Premium servers");
            return;
        }
        String msg = AceApi.CODE_RATE_LIMIT.equals(error.code)
                ? "Too many requests — try again in a minute" : error.getMessage();
        // Network-level failure with a valid cache: use the cached profile.
        if (!hasActiveNetwork(activity) && msg != null
                && (msg.contains("Unable to resolve") || msg.contains("timeout")
                    || msg.contains("connect") || msg.contains("Network"))) {
            V2RayProfile cached = cachedProfileFor(activity, serverId);
            if (cached != null && !cached.isExpired()) {
                applyAndStart(activity, cached, name, serverId);
                post(callback, "applied", "Server applied (offline cache): " + name);
                return;
            }
            post(callback, "error", "No internet - cannot fetch server config");
            return;
        }
        SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO, "Disconnected");
        post(callback, "error", msg == null || msg.trim().isEmpty()
                ? "Couldn't fetch the server config" : msg);
    }

    /** Saves the profile (encrypted store) and starts the tunnel like the
     *  main connect button does. */
    private static void applyAndStart(Activity activity, V2RayProfile p,
                                      String name, String serverId) {
        // Reuse the stored profile for this server: a fresh random id on every tap
        // used to pile up one encrypted copy per connect.
        V2RayProfile existing = cachedProfileFor(activity, serverId);
        if (existing != null && existing != p) p.id = existing.id;
        String id = V2RayProfileStore.save(activity, p);
        V2RayProfileStore.setActive(activity, id);
        currentServerProfile = p;

        new Settings(activity).getPrefsPrivate().edit()
                .putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_V2RAY)
                .commit();
        new Settings(activity).getPrefsPrivate().edit()
                .putString("current_server_name", name)
                .putString("current_server_id", serverId)
                .putLong("last_used_at", System.currentTimeMillis())
                .commit();
        UsageRecorder.setServerId(serverId);
        SkStatus.logInfo("<strong>Server config fetched (kept encrypted)</strong>");
        installExpiryWatcher(activity.getApplicationContext());

        // Same start path as the main Connect button (LaunchVpn checks the
        // VPN permission, then starts MainService → the copied V2Ray runtime).
        try {
            Intent intent = new Intent(activity, com.nusantara.mdevz.LaunchVpn.class);
            intent.setAction(Intent.ACTION_MAIN);
            if (new Settings(activity).getHideLog()) {
                intent.putExtra(com.nusantara.mdevz.LaunchVpn.EXTRA_HIDELOG, true);
            }
            activity.startActivity(intent);
        } catch (Exception e) {
            SkStatus.logError("<strong>Failed to start: "
                    + (e.getMessage() != null ? e.getMessage() : "start failed")
                    + "</strong>");
        }
    }

    // ------------------------------------------------------------------
    // Offline cache + lookups
    // ------------------------------------------------------------------

    /** True when the device has an active (any-transport) network. */
    private static boolean hasActiveNetwork(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            android.net.Network n = cm.getActiveNetwork();
            return n != null;
        } catch (Throwable t) {
            return true; // assume online rather than blocking the flow
        }
    }

    /** The cached server-delivered profile for a server id, or null. */
    public static V2RayProfile cachedProfileFor(Context context, String serverId) {
        if (serverId == null || serverId.isEmpty()) return null;
        for (V2RayProfile p : V2RayProfileStore.list(context)) {
            if (p.isServerManaged() && serverId.equals(p.serverId)) return p;
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Expiry (5)
    // ------------------------------------------------------------------

    /**
     * Watches the active server profile's expires_at: when it passes while
     * connected, the tunnel is stopped gracefully with
     * "Server config expired" and the server list is refreshed on next open.
     * The watcher runs until the profile changes or disconnects.
     */
    public static synchronized void installExpiryWatcher(Context appContext) {
        final Context app = appContext.getApplicationContext();
        if (expiryTick != null) EXPIRY.removeCallbacks(expiryTick);
        final long watchStart = System.currentTimeMillis();
        expiryTick = new Runnable() {
            @Override
            public void run() {
                expiryTick = null;
                V2RayProfile p = currentServerProfile;
                if (p == null) return;
                // the tunnel may still be connecting (fetch, handshake, probe): give it
                // 90 s before treating "not active" as a disconnect
                if (!SkStatus.isTunnelActive()
                        && System.currentTimeMillis() - watchStart < 90_000L) {
                    EXPIRY.postDelayed(this, 5_000L);
                    expiryTick = this;
                    return;
                }
                if (!SkStatus.isTunnelActive()) {
                    currentServerProfile = null;
                    return;
                }
                if (p.isExpired()) {
                    SkStatus.logError("<strong><font color='#e8960c'>Server config "
                            + "expired</font></strong>");
                    SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO,
                            "Server config expired");
                    currentServerProfile = null;
                    // graceful stop through the app's normal disconnect path
                    try {
                        app.sendBroadcast(new Intent(
                                com.nusantara.mdevz.MainReceiver.ACTION_SERVICE_STOP));
                    } catch (Throwable ignored) {
                    }
                    toast(app, "Server config expired");
                    return;
                }
                EXPIRY.postDelayed(this, 5_000L);
                expiryTick = this;
            }
        };
        EXPIRY.postDelayed(expiryTick, 5_000L);
    }

    // ------------------------------------------------------------------
    // Sign-out wipe (2e)
    // ------------------------------------------------------------------

    /**
     * Removes every server-delivered profile (the encrypted reconnect cache)
     * and clears the in-memory copy. Called on sign-out and on account wipes.
     * Local profiles are untouched.
     */
    public static synchronized void wipeServerProfiles(Context context) {
        try {
            boolean activeWasServer = false;
            String activeId = V2RayProfileStore.activeId(context);
            for (V2RayProfile p : V2RayProfileStore.list(context)) {
                if (p.isServerManaged()) {
                    if (p.id.equals(activeId)) activeWasServer = true;
                    V2RayProfileStore.delete(context, p.id);
                }
            }
            if (activeWasServer) {
                new Settings(context).getPrefsPrivate().edit()
                        .putInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL)
                        .commit();
            }
            new Settings(context).getPrefsPrivate().edit()
                    .remove("current_server_id").commit();
        } catch (Throwable ignored) {
        }
        currentServerProfile = null;
        if (expiryTick != null) {
            EXPIRY.removeCallbacks(expiryTick);
            expiryTick = null;
        }
    }

    /** True when the active V2Ray profile is server-delivered (used by UI). */
    public static boolean activeProfileIsServerManaged(Context context) {
        V2RayProfile p = currentServerProfile;
        if (p != null) return p.isServerManaged();
        V2RayProfile active = V2RayProfileStore.getActive(context);
        return active != null && active.isServerManaged();
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    /** First proxy protocol found in the config text (no address/detail). */
    private static String guessProtocol(String configText) {
        String t = configText.toLowerCase(java.util.Locale.US);
        int vless = t.indexOf("\"protocol\": \"vless\"");
        if (vless < 0) vless = t.indexOf("\"protocol\":\"vless\"");
        int vmess = t.indexOf("\"protocol\": \"vmess\"");
        if (vmess < 0) vmess = t.indexOf("\"protocol\":\"vmess\"");
        int trojan = t.indexOf("\"protocol\": \"trojan\"");
        if (trojan < 0) trojan = t.indexOf("\"protocol\":\"trojan\"");
        int ss = t.indexOf("\"protocol\": \"shadowsocks\"");
        if (ss < 0) ss = t.indexOf("\"protocol\":\"shadowsocks\"");
        int best = minNonNegative(vless, vmess, trojan, ss);
        if (best == vless) return V2RayProfile.PROTOCOL_VLESS;
        if (best == vmess) return V2RayProfile.PROTOCOL_VMESS;
        if (best == trojan) return V2RayProfile.PROTOCOL_TROJAN;
        if (best == ss) return V2RayProfile.PROTOCOL_SHADOWSOCKS;
        return V2RayProfile.PROTOCOL_TROJAN;
    }

    private static int minNonNegative(int... values) {
        int best = Integer.MAX_VALUE;
        for (int v : values) {
            if (v >= 0 && v < best) best = v;
        }
        return best;
    }

    private static void post(final Callback cb, final String kind, final String message) {
        if (cb == null) return;
        MAIN.post(() -> cb.done(kind, message));
    }

    private static void toast(Context app, String msg) {
        try {
            android.widget.Toast.makeText(app, msg, android.widget.Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }
}
