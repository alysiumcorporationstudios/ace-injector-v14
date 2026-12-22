package com.nusantara.injector.util;

import vpn.aceinjector.by.toxicdeemodder.R;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.PremiumPaywall;
import com.nusantara.mdevz.config.ConfigParser;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.SkStatus;

import org.json.JSONArray;
import org.json.JSONObject;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Server list loaded from the Supabase "servers" table. Tap a server to apply it.
 *  Features: favourite star (1 free / unlimited premium), pinned "Last used",
 *  status dots with status_note, NEW and EARLY ACCESS chips, network suggestion
 *  banner, and the gold star for premium-tagged servers. */
public final class ServerList {

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static boolean loading = false;

    private static final int GREEN = 0xFF3DDC84;
    private static final int ORANGE = 0xFFFFB74D;
    private static final int RED = 0xFFFF6B6B;
    private static final int GOLD = 0xFFF5B93A;
    private static final int BLUE = 0xFF5B8DEF;

    /** onApplied runs after a server is applied (use it to refresh the main screen). */
    public static void show(final Activity activity, final Runnable onApplied) {
        if (activity == null || activity.isFinishing() || loading) return;
        if (SkStatus.isTunnelActive()) {
            Toast.makeText(activity, "Disconnect first to change the server", Toast.LENGTH_SHORT).show();
            return;
        }

        loading = true;
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                JSONArray raw = fetchRows(activity);
                if (raw != null) {
                    OfflineServers.save(activity, raw);
                }
                final JSONArray list = raw != null ? raw : OfflineServers.load(activity);
                final boolean offline = raw == null;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        loading = false;
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (list == null) {
                            Toast.makeText(activity,
                                    "No servers yet — connect to the internet once to download "
                                            + "them for offline use.",
                                    Toast.LENGTH_LONG).show();
                        } else {
                            showPicker(activity, list, offline, onApplied);
                        }
                    }
                });
            }
        });
    }

    /** TCP connect time in ms, or -1 when the host does not answer. */
    static long probe(String host, int port) {
        if (host == null || host.trim().isEmpty()) {
            return -1L;
        }
        java.net.Socket socket = new java.net.Socket();
        try {
            long start = System.currentTimeMillis();
            socket.connect(new java.net.InetSocketAddress(host.trim(), port > 0 ? port : 443), 2500);
            return System.currentTimeMillis() - start;
        } catch (Throwable error) {
            return -1L;
        } finally {
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------------- picker UI ----------------

    private static void showPicker(final Activity activity, final JSONArray raw,
                                   final boolean offline, final Runnable onApplied) {
        float d = activity.getResources().getDisplayMetrics().density;
        int padH = dp(activity, 14);
        int padV = dp(activity, 12);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(box);

        if (offline) {
            TextView offlineTag = chip(activity, "⚠ Offline — showing downloaded configs", ORANGE);
            box.addView(wrap(activity, offlineTag));
        }

        // Network suggestion banner (free + premium): "Suggested for your network"
        String[] net = NetworkAutoPick.detect(activity);
        if (net != null) {
            JSONObject best = NetworkAutoPick.match(raw, net[0],
                    AccountManager.isPremium(activity));
            if (best != null) {
                LinearLayout banner = row(activity);
                TextView bannerText = text(activity,
                        activity.getString(R.string.set_suggested_banner,
                                best.optString("name", "")), 13, GOLD, true);
                banner.addView(bannerText);
                banner.setOnClickListener(v -> {
                    applyFromRow(activity, null, best, false);
                    onApplied.run();
                });
                box.addView(wrap(activity, banner));
            }
        }

        // Pinned "Last used" row
        SharedPreferences serverPrefs = serverPrefs(activity);
        String lastName = serverPrefs.getString("current_server_name", "");
        String lastId = serverPrefs.getString("current_server_id", "");
        if (!lastName.isEmpty()) {
            LinearLayout lastRow = row(activity);
            TextView lastText = text(activity,
                    "⏱ " + activity.getString(R.string.srv_last_used) + ": " + lastName,
                    13, GOLD, true);
            lastRow.addView(lastText);
            lastRow.setOnClickListener(v -> {
                JSONObject found = findById(raw, lastId, lastName);
                if (found != null) {
                    applyFromRow(activity, null, found, false);
                } else {
                    Toast.makeText(activity, "That server is no longer on the list",
                            Toast.LENGTH_LONG).show();
                }
                onApplied.run();
            });
            box.addView(wrap(activity, lastRow));
        }

        // one-time EARLY ACCESS explanation for premium members
        boolean hasEarly = false;
        for (int i = 0; i < raw.length(); i++) {
            if (isEarlyAccess(raw.optJSONObject(i))) {
                hasEarly = true;
                break;
            }
        }
        android.content.SharedPreferences tipPrefs =
                activity.getSharedPreferences("ace_features", Activity.MODE_PRIVATE);
        if (hasEarly && AccountManager.isPremium(activity)
                && !tipPrefs.getBoolean("early_access_tip_shown", false)) {
            tipPrefs.edit().putBoolean("early_access_tip_shown", true).apply();
            Toast.makeText(activity,
                    "★ EARLY ACCESS servers are brand-new servers you try before anyone "
                            + "else — a Premium exclusive.",
                    Toast.LENGTH_LONG).show();
        }

        // Favourites first
        Set<String> favs = favourites(activity);
        ArrayList<JSONObject> ordered = new ArrayList<>();
        for (int i = 0; i < raw.length(); i++) {
            JSONObject o = raw.optJSONObject(i);
            if (o == null || !supported(o)) continue;
            if (favs.contains(serverKey(o))) ordered.add(o);
        }
        for (int i = 0; i < raw.length(); i++) {
            JSONObject o = raw.optJSONObject(i);
            if (o == null || !supported(o)) continue;
            if (!favs.contains(serverKey(o))) ordered.add(o);
        }

        final AlertDialog[] ref = new AlertDialog[1];
        for (final JSONObject s : ordered) {
            box.addView(serverRow(activity, s, ref, onApplied));
        }

        // "Download configs for offline use" (reward-ad unlocked, as before)
        RewardAd.addPromoRow(activity, box, "server_list");
        LinearLayout dl = new LinearLayout(activity);
        dl.setOrientation(LinearLayout.VERTICAL);
        dl.setBackgroundResource(R.drawable.bg_btn_later);
        dl.setPadding(padH, padV, padH, padV);
        dl.setClickable(true);
        dl.setFocusable(true);
        TextView dlText = text(activity, "⬇  Download configs for offline use", 14, GREEN, true);
        dl.addView(dlText);
        TextView dlSub = text(activity, RewardAd.isUnlocked(activity)
                ? "Unlocked for another " + RewardAd.minutesLeft(activity)
                + " min. Saves every server config to this device."
                : "Watch a " + RewardAd.WATCH_SECONDS
                + "s ad to unlock offline configs for 6 hours.", 12, 0xFFB9B4CC, false);
        dl.addView(dlSub);
        dl.setOnClickListener(v -> {
            if (!RewardAd.isUnlocked(activity)) {
                RewardAd.showLocked(activity, "offline_configs", () -> {
                    boolean ok = OfflineServers.save(activity, raw);
                    Toast.makeText(activity, ok
                            ? "Unlocked. Configs downloaded and they now work offline"
                            : "Couldn't save configs (no internet?)", Toast.LENGTH_LONG).show();
                });
                return;
            }
            boolean ok = OfflineServers.save(activity, raw);
            Toast.makeText(activity, ok
                    ? "Configs downloaded, they now work offline"
                    : "Couldn't save configs (no internet?)", Toast.LENGTH_LONG).show();
        });
        box.addView(wrap(activity, dl));

        String current = serverPrefs.getString("current_server_name", "");
        String title = "Pick a server/tweak";
        String subtitle = current.isEmpty() ? "Tap a server to use it."
                : "Now on: " + current + " - tap another server to switch.";

        AlertDialog dialog = VersionChecker.buildCardDialog(activity, "🌐", title, subtitle,
                null, null, null, null, "Cancel", null, scroll, true);
        ref[0] = dialog;
        dialog.show();
    }

    /** One server row: name + chips + status line + probe latency. */
    private static View serverRow(final Activity activity, final JSONObject s,
                                  final AlertDialog[] ref, final Runnable onApplied) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout row = row(activity);

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        String name = s.optString("name", "");
        String current = serverPrefs(activity).getString("current_server_name", "");
        boolean selected = name.equals(current);
        TextView nameView = text(activity, (selected ? "✓  " : "") + name, 13,
                selected ? activity.getResources().getColor(R.color.accent_blue)
                        : activity.getResources().getColor(R.color.on_surface), true);
        top.addView(nameView, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // favourite star (free: 1, premium: unlimited)
        final String key = serverKey(s);
        boolean fav = favourites(activity).contains(key);
        TextView star = text(activity, fav ? "★" : "☆", 15, GOLD, true);
        star.setOnClickListener(v -> {
            Set<String> favs = new HashSet<>(favourites(activity));
            if (favs.contains(key)) {
                favs.remove(key);
                star.setText("☆");
                Toast.makeText(activity, R.string.srv_fav_removed, Toast.LENGTH_SHORT).show();
            } else {
                if (!AccountManager.isPremium(activity) && favs.size() >= 1) {
                    PremiumPaywall.show(activity, "Unlimited favourites", () -> {
                        favs.clear();
                        favs.add(key);
                        saveFavourites(activity, favs);
                    });
                    return;
                }
                favs.add(key);
                star.setText("★");
                Toast.makeText(activity, R.string.srv_fav_added, Toast.LENGTH_SHORT).show();
            }
            saveFavourites(activity, favs);
        });
        top.addView(star);
        ((LinearLayout.LayoutParams) star.getLayoutParams()).leftMargin = dp(activity, 8);

        row.addView(top);

        // chips line
        LinearLayout chips = new LinearLayout(activity);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        boolean chipsAdded = false;
        if ("premium".equalsIgnoreCase(s.optString("tag", "free"))) {
            chips.addView(chip(activity, "★ PREMIUM", GOLD));
            chipsAdded = true;
        }
        if (isNew(s)) {
            chips.addView(chip(activity, activity.getString(R.string.srv_chip_new), GREEN));
            chipsAdded = true;
        }
        if (isEarlyAccess(s)) {
            chips.addView(chip(activity, activity.getString(R.string.srv_chip_early), GOLD));
            chipsAdded = true;
        }
        // V2Ray rows carry a single protocol badge — never the concrete
        // protocol/host/port, which live server-side only.
        if (isV2RayRow(s)) {
            chips.addView(chip(activity, "V2RAY", BLUE));
            chipsAdded = true;
        }
        if (chipsAdded) {
            row.addView(chips);
        }

        TextView sub = text(activity, subtitle(s), 12,
                activity.getResources().getColor(R.color.on_surface_muted), false);
        sub.setTextSize(11);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(sub);

        // status line: server status first, live probe second
        final TextView status = text(activity, statusLine(s), 10, statusColor(s), false);
        status.setPadding(0, dp(activity, 1), 0, 0);
        row.addView(status);
        String note = s.optString("status_note", "");
        if (!note.isEmpty()) {
            TextView noteView = text(activity, note, 10, ORANGE, false);
            noteView.setPadding(0, 0, 0, 0);
            row.addView(noteView);
        }

        // ACE: V2Ray rows have no usable host/port (the backend carries only
        // display fields — the real endpoint lives in the server-delivered
        // config), so there is nothing to TCP-probe: the status dot comes
        // from the status column alone.
        if (!isV2RayRow(s)) {
            final String host = s.optString("host", "");
            final int port = s.optInt("port", 443);
            if ("maintenance".equalsIgnoreCase(s.optString("status", ""))) {
                status.setText(activity.getString(R.string.srv_status_maintenance));
                status.setTextColor(RED);
            } else {
                EXEC.execute(new Runnable() {
                    @Override
                    public void run() {
                        final long ms = probe(host, port);
                        if (activity.isFinishing()) return;
                        activity.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (ms < 0) {
                                    status.setText("●  offline  ·  " + statusLabel(s));
                                    status.setTextColor(ORANGE);
                                } else {
                                    status.setText("●  online  ·  " + ms + " ms  ·  "
                                            + statusLabel(s));
                                    status.setTextColor(GREEN);
                                }
                            }
                        });
                    }
                });
            }
        }

        row.setOnClickListener(v -> {
            // premium servers are locked for free members
            if ("premium".equalsIgnoreCase(s.optString("tag", "free"))
                    && !AccountManager.isPremium(activity)) {
                PremiumPaywall.show(activity, "Premium servers", null);
                return;
            }
            if (ref[0] != null) ref[0].dismiss();
            applyFromRow(activity, null, s, false);
            onApplied.run();
        });
        return wrap(activity, row);
    }

    /** Applies a raw servers-table row (used by the picker and NetworkAutoPick). */
    public static void applyFromRow(Activity activity, Runnable onApplied, JSONObject s,
                                    boolean silent) {
        if (SkStatus.isTunnelActive()) {
            Toast.makeText(activity, "Disconnect first to change the server", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            if (isV2RayRow(s)) {
                // ACE: server-delivered V2Ray — fetch the config from the
                // backend, then start the tunnel. The row's host/port/username
                // columns are placeholders and are never read.
                applyV2RayRow(activity, s, silent);
                return;
            }
            String tunnelType = s.optString("tunnel_type", "");
            ConfigParser.applyServer(activity, tunnelTypeOf(tunnelType),
                    s.optString("host", ""), s.optInt("port", 443),
                    s.optString("username", ""), s.optString("password", ""),
                    s.optString("payload", ""), s.optString("sni", ""),
                    s.optString("proxy_host", ""), s.optInt("proxy_port", 0),
                    s.optBoolean("locked", false));
            serverPrefs(activity).edit()
                    .putString("current_server_name", s.optString("name", ""))
                    .putString("current_server_id", s.optString("id", ""))
                    .putLong("last_used_at", System.currentTimeMillis())
                    .commit();
            UsageRecorder.setServerId(s.optString("id", ""));
            if (!silent) {
                Toast.makeText(activity, "Server applied: " + s.optString("name", ""),
                        Toast.LENGTH_SHORT).show();
            }
            if (onApplied != null) onApplied.run();
        } catch (Exception e) {
            Toast.makeText(activity, "Couldn't apply server: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------------- V2Ray server rows ----------------

    /** True when the row's tunnel_type is served by the V2Ray/Xray path. */
    static boolean isV2RayRow(JSONObject s) {
        String t = s.optString("tunnel_type", "").toLowerCase(java.util.Locale.US);
        return t.contains("trojan") || t.contains("vless") || t.contains("vmess")
                || t.contains("shadowsock") || t.contains("v2ray") || t.contains("xray")
                || t.equals("ss");
    }

    /**
     * ACE: server-delivered V2Ray connect flow (tap = connect):
     *   guest → sign-in sheet; premium tag → paywall; offline + no valid
     *   encrypted cache → "No internet - cannot fetch server config";
     *   RPC errors → sign-in / paywall / snackbar with the server's text.
     * On success the config lands in the Keystore-encrypted profile store and
     * the existing V2Ray runtime starts with it.
     */
    private static void applyV2RayRow(final Activity activity, JSONObject s, boolean silent) {
        com.nusantara.injector.v2ray.AceServerV2Ray.connect(activity, s,
                new com.nusantara.injector.v2ray.AceServerV2Ray.Callback() {
                    @Override
                    public void done(String kind, String message) {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if ("guest".equals(kind) || "signin".equals(kind)) {
                            Toast.makeText(activity,
                                    "Sign in to use this server", Toast.LENGTH_LONG).show();
                            try {
                                activity.startActivity(new android.content.Intent(
                                        activity,
                                        com.nusantara.injector.account.OnboardingActivity.class));
                            } catch (Exception ignored) {
                            }
                        } else if ("paywall".equals(kind)) {
                            PremiumPaywall.show(activity,
                                    message != null ? message : "Premium servers", null);
                        } else if ("error".equals(kind)) {
                            showSnackbar(activity, message);
                        } else if ("applied".equals(kind) && !silent && message != null) {
                            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    /** Snackbar on the activity content (Toast fallback for exotic themes). */
    private static void showSnackbar(Activity activity, String text) {
        try {
            com.google.android.material.snackbar.Snackbar.make(
                    activity.findViewById(android.R.id.content),
                    text != null ? text : "Request failed",
                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show();
        } catch (Throwable themeError) {
            Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
        }
    }

    // ---------------- helpers ----------------

    private static boolean supported(JSONObject s) {
        // The V2Ray/Xray types (trojan / vless / vmess / shadowsocks) are now
        // supported natively and rendered with a protocol badge; they are
        // applied through the V2Ray path in applyFromRow().
        return true;
    }

    private static JSONObject findById(JSONArray raw, String id, String name) {
        for (int i = 0; i < raw.length(); i++) {
            JSONObject o = raw.optJSONObject(i);
            if (o == null) continue;
            if (o.optString("id", "").equals(id) || o.optString("name", "").equals(name)) {
                return o;
            }
        }
        return null;
    }

    public static String serverKey(JSONObject s) {
        String id = s.optString("id", "");
        return id.isEmpty() ? s.optString("name", "") : id;
    }

    public static Set<String> favourites(Activity activity) {
        return activity.getSharedPreferences("ace_features", Activity.MODE_PRIVATE)
                .getStringSet("fav_servers", new HashSet<>());
    }

    public static void saveFavourites(Activity activity, Set<String> favs) {
        activity.getSharedPreferences("ace_features", Activity.MODE_PRIVATE)
                .edit().putStringSet("fav_servers", favs).apply();
        CloudSyncManager.pushDebounced(activity, "favourites");
    }

    private static android.content.SharedPreferences serverPrefs(Activity activity) {
        return new Settings(activity).getPrefsPrivate();
    }

    private static boolean isNew(JSONObject s) {
        long created = DeviceRegistry.parseIso(s.optString("created_at", ""));
        return created > 0 && System.currentTimeMillis() - created < 7L * 24 * 60 * 60 * 1000;
    }

    private static boolean isEarlyAccess(JSONObject s) {
        long until = DeviceRegistry.parseIso(s.optString("early_access_until", ""));
        return until > System.currentTimeMillis();
    }

    private static String statusLabel(JSONObject s) {
        switch (s.optString("status", "").toLowerCase(java.util.Locale.US)) {
            case "busy":
                return "busy";
            case "maintenance":
                return "maintenance";
            default:
                return "online";
        }
    }

    private static String statusLine(JSONObject s) {
        switch (s.optString("status", "").toLowerCase(java.util.Locale.US)) {
            case "busy":
                return "●  busy";
            case "maintenance":
                return "●  maintenance";
            default:
                return "●  online";
        }
    }

    private static int statusColor(JSONObject s) {
        switch (s.optString("status", "").toLowerCase(java.util.Locale.US)) {
            case "busy":
                return ORANGE;
            case "maintenance":
                return RED;
            default:
                return GREEN;
        }
    }

    private static String subtitle(JSONObject s) {
        String desc = s.optString("description", "");
        // ACE: V2Ray rows never surface protocol/method details — description
        // only, or the neutral fallback.
        if (isV2RayRow(s)) {
            return desc.isEmpty() ? "V2Ray server" : desc;
        }
        return desc.isEmpty() ? methodLabel(s.optString("tunnel_type", "")) : desc;
    }

    // ---------------- loading ----------------

    /** Fetches the raw Supabase rows with the user token (early access + RLS). */
    private static JSONArray fetchRows(Activity activity) {
        java.net.HttpURLConnection c = null;
        try {
            String api = StatsReporter.SUPABASE_URL + "/rest/v1/servers"
                    + "?select=*&active=eq.true&order=sort_order.asc,id.asc&limit=100";
            c = (java.net.HttpURLConnection) new java.net.URL(api).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("apikey", StatsReporter.SUPABASE_KEY);
            // the user token unlocks premium/early-access rows through RLS
            String token = AccountManager.isAuthenticated(activity)
                    ? AccountManager.accessToken(activity) : StatsReporter.SUPABASE_KEY;
            if (AccountManager.isAuthenticated(activity)) {
                com.nusantara.injector.account.SupabaseAccountClient.ensureFreshSession(activity);
                token = AccountManager.accessToken(activity);
            }
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) return null;
            return new JSONArray(readAll(c.getInputStream(), 800000));
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(java.io.InputStream in, int max) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new java.io.IOException("response too large");
        }
        in.close();
        return out.toString("UTF-8");
    }

    /** Maps the Supabase tunnel_type strings onto the app's tunnel types. */
    static int tunnelTypeOf(String t) {
        if (t == null) return Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL;
        switch (t) {
            case "ssh_direct":
                return Settings.bTUNNEL_TYPE_SSH_DIRECT;
            case "ssh_proxy":
                return Settings.bTUNNEL_TYPE_SSH_PROXY;
            case "ssh_sni":
                return Settings.bTUNNEL_TYPE_SSH_SNI;
            case "pay_ssl":
            case "websocket_ssl":
            case "ws_ssl":
            case "websocket":
            case "ws":
                return Settings.bTUNNEL_TYPE_PAY_SSL;
            case "ssl_rp":
                return Settings.bTUNNEL_TYPE_SSL_RP;
            case "slowdns":
                return Settings.bTUNNEL_TYPE_SLOWDNS;
            case "hysteria2":
            case "hy2":
                return Settings.bTUNNEL_TYPE_HYSTERIA2;
            case "ssh_udpgw":
                return Settings.bTUNNEL_TYPE_SSH_UDPGW;
            default:
                return Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL;
        }
    }

    static String methodLabel(String t) {
        if (t == null) return "SSL/TLS";
        switch (t) {
            case "ssh_direct":
                return "SSH Direct";
            case "ssh_proxy":
                return "SSH HTTP Proxy";
            case "ssh_sni":
                return "SSH SNI";
            case "pay_ssl":
            case "websocket_ssl":
            case "ws_ssl":
            case "websocket":
            case "ws":
                return "Websocket SSL";
            case "ssl_rp":
                return "Websocket SSL Proxy";
            case "slowdns":
                return "SlowDNS";
            case "hysteria2":
            case "hy2":
                return "Hysteria 2 (UDP)";
            case "ssh_udpgw":
                return "SSH UDP (UDPGW)";
            default:
                return "SSL/TLS";
        }
    }

    // ---------------- tiny UI builders ----------------

    private static LinearLayout row(Activity activity) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(activity, 12);
        int padV = dp(activity, 7);
        row.setPadding(padH, padV, padH, padV);
        row.setBackgroundResource(R.drawable.bg_btn_later);
        row.setClickable(true);
        row.setFocusable(true);
        return row;
    }

    /** Name of the server/tweak the user picked last ("" when none). */
    public static String selectedName(android.content.Context ctx) {
        try {
            return new Settings(ctx).getPrefsPrivate().getString("current_server_name", "");
        } catch (Throwable t) {
            return "";
        }
    }

    private static LinearLayout wrap(Activity activity, View child) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(activity, 1);
        wrap.setLayoutParams(lp);
        wrap.addView(child);
        return wrap;
    }

    private static TextView text(Activity activity, String s, float size, int color, boolean bold) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private static TextView chip(Activity activity, String label, int color) {
        TextView chip = text(activity, label, 9, color, true);
        chip.setBackgroundResource(R.drawable.bg_ace_input);
        chip.setPadding(dp(activity, 6), dp(activity, 1), dp(activity, 6), dp(activity, 1));
        chip.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) chip.getLayoutParams()).rightMargin = dp(activity, 6);
        return chip;
    }

    private static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }
}
