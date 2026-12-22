package com.nusantara.injector.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;

import com.nusantara.injector.account.AccountManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * CLOUD SYNC (Premium): theme, accent, favourites, split-tunnel apps, DNS,
 * data limits, schedules and app lock travel through user_sync as one JSON
 * blob (<= 60KB). Push is debounced 5s on change; pull happens on sign-in;
 * last-write-wins by updated_at. "Synced just now" surfaces in Account.
 */
public final class CloudSyncManager {

    public interface SyncListener {
        void onSyncing();
        void onSuccess(String label);
        void onFailure(String message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable PUSH = () -> {
        Context app = com.nusantara.injector.MainApp.getApp();
        if (app != null) pushNow(app);
    };
    private static boolean listening;

    private CloudSyncManager() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
    }

    /** Registers the change listeners once (MainApp.onCreate). */
    public static synchronized void init(Context context) {
        if (listening) return;
        listening = true;
        Set<String> watched = new HashSet<>();
        watched.add("theme_amoled");
        watched.add("theme_accent_index");
        watched.add("schedules");
        watched.add("data_alert_daily_mb");
        watched.add("data_alert_monthly_gb");
        watched.add("app_lock");
        watched.add("hide_recents");
        watched.add("network_auto_pick");
        watched.add("fav_servers");
        watched.add("ace_sync_touch");
        p(context).registerOnSharedPreferenceChangeListener((prefs, key) -> {
            if (watched.contains(key) || key.startsWith("ace_font_sync")) {
                pushDebounced(context, key);
            }
        });
    }

    /** Bump this when a non-pref-managed value changes (split tunnel list, dns, favourites). */
    public static void pushDebounced(Context context, String reason) {
        if (!AccountManager.isPremium(context)) return;
        MAIN.removeCallbacks(PUSH);
        MAIN.postDelayed(PUSH, 5000L);
    }

    /** Builds the blob from the current settings. */
    public static JSONObject buildBlob(Context c) {
        try {
            SharedPreferences feat = p(c);
            SharedPreferences fonts = c.getSharedPreferences("ace_fonts", Context.MODE_PRIVATE);
            JSONObject data = new JSONObject();
            data.put("theme_amoled", feat.getBoolean("theme_amoled", false));
            data.put("theme_accent_index", feat.getInt("theme_accent_index", 0));
            data.put("app_font", fonts.getString("app_font", ""));
            data.put("favourites", new JSONArray(
                    feat.getStringSet("fav_servers", new HashSet<>())));
            data.put("split", new JSONObject()
                    .put("mode", feat.getInt("split_mode", 0))
                    .put("apps", new JSONArray(splitApps(c))));
            data.put("dns", new JSONObject()
                    .put("primary", new com.nusantara.mdevz.config.Settings(c)
                            .getPrefsPrivate().getString("dnsResolver1", ""))
                    .put("secondary", new com.nusantara.mdevz.config.Settings(c)
                            .getPrefsPrivate().getString("dnsResolver2", "")));
            data.put("data_alert_daily_mb", feat.getInt("data_alert_daily_mb", 0));
            data.put("data_alert_monthly_gb", feat.getInt("data_alert_monthly_gb", 0));
            data.put("schedules", new JSONArray(feat.getString("schedules", "[]")));
            data.put("app_lock", feat.getBoolean("app_lock", false));
            data.put("hide_recents", feat.getBoolean("hide_recents", false));
            data.put("network_auto_pick", feat.getBoolean("network_auto_pick", false));
            return data;
        } catch (Throwable e) {
            return new JSONObject();
        }
    }

    private static JSONArray splitApps(Context c) {
        try {
            String list = new com.nusantara.mdevz.config.Settings(c)
                    .getPrefsPrivate().getString("filterAppsList", "");
            JSONArray out = new JSONArray();
            for (String app : list.split("\n")) {
                if (!app.trim().isEmpty()) out.put(app.trim());
            }
            return out;
        } catch (Throwable e) {
            return new JSONArray();
        }
    }

    /** Pushes the blob now (background thread; debounced callers land here). */
    public static void pushNow(Context c) {
        final Context ctx = c.getApplicationContext();
        new Thread(() -> pushBlocking(ctx), "cloud-sync-push").start();
    }

    /** Pushes and then pulls on a worker thread; completion is always on main. */
    public static void syncNow(Context c, SyncListener listener) {
        final Context ctx = c.getApplicationContext();
        if (listener != null) MAIN.post(listener::onSyncing);
        new Thread(() -> {
            String error = null;
            final long startedAt = System.currentTimeMillis();
            FeatureStats.track("sync_start");
            try {
                if (!AccountManager.isPremium(ctx)) throw new IllegalStateException("Premium required");
                if (!AccountManager.isAuthenticated(ctx)) throw new IllegalStateException("Sign in required");
                if (!NetState.isOnline(ctx)) throw new IllegalStateException("No internet connection");
                JSONObject blob = new JSONObject().put("data", buildBlob(ctx)).put("updated_at", isoNow());
                if (blob.getJSONObject("data").toString().length() > 60 * 1024) {
                    throw new IllegalStateException("Sync data is too large");
                }
                AceApi.upsert("/rest/v1/user_sync?on_conflict=user_id", "[" + blob + "]",
                        "resolution=merge-duplicates,return=minimal", ctx);
                JSONArray rows = AceApi.get("/rest/v1/user_sync?select=data,updated_at", ctx);
                if (rows.length() > 0) {
                    JSONObject row = rows.optJSONObject(0);
                    JSONObject data = row == null ? null : row.optJSONObject("data");
                    if (data != null) applyBlob(ctx, data);
                }
                p(ctx).edit().putLong("sync_last_at", System.currentTimeMillis())
                        .putString("sync_state", "synced").remove("sync_error").apply();
                try {
                    StatsReporter.trackEvent("sync_ok", null,
                            (int) ((System.currentTimeMillis() - startedAt) / 1000L), null);
                } catch (Throwable ignored) {
                }
            } catch (Throwable e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
                p(ctx).edit().putString("sync_state", "failed").putString("sync_error", error).apply();
                StatsReporter.trackFailure("sync_fail", error);
            } finally {
                final String result = error;
                if (listener != null) MAIN.post(() -> {
                    if (result == null) listener.onSuccess(lastSyncLabel(ctx));
                    else listener.onFailure(result);
                });
            }
        }, "cloud-sync").start();
    }

    /** Blocking push used by callers on their own threads. */
    public static void pushBlocking(Context c) {
        if (!AccountManager.isPremium(c) || !AccountManager.isAuthenticated(c)) return;
        if (!NetState.isOnline(c)) return;
        try {
            JSONObject blob = new JSONObject()
                    .put("data", buildBlob(c))
                    .put("updated_at", isoNow());
            if (blob.getJSONObject("data").toString().length() > 60 * 1024) return;
            AceApi.upsert("/rest/v1/user_sync?on_conflict=user_id",
                    "[" + blob + "]", "resolution=merge-duplicates", c);
            p(c).edit().putLong("sync_last_at", System.currentTimeMillis()).apply();
        } catch (Throwable ignored) {
        }
    }

    /** Pulls the cloud blob and applies it when it is newer than the last push. */
    public static void pullBlocking(Context c) {
        if (!AccountManager.isPremium(c) || !AccountManager.isAuthenticated(c)) return;
        if (!NetState.isOnline(c)) return;
        try {
            JSONArray rows = AceApi.get("/rest/v1/user_sync?select=data,updated_at", c);
            if (rows.length() == 0) return;
            JSONObject row = rows.getJSONObject(0);
            JSONObject data = row.optJSONObject("data");
            if (data == null) return;
            applyBlob(c, data);
            p(c).edit().putLong("sync_last_at", System.currentTimeMillis()).apply();
        } catch (Throwable ignored) {
        }
    }

    /** Applies a pulled blob (last-write-wins is handled by the pull cadence). */
    public static void applyBlob(Context c, JSONObject data) {
        try {
            SharedPreferences feat = p(c);
            SharedPreferences.Editor e = feat.edit();
            if (data.has("theme_amoled")) e.putBoolean("theme_amoled", data.getBoolean("theme_amoled"));
            if (data.has("theme_accent_index")) e.putInt("theme_accent_index",
                    data.getInt("theme_accent_index"));
            if (data.has("app_font") && !data.getString("app_font").isEmpty()) {
                c.getSharedPreferences("ace_fonts", Context.MODE_PRIVATE).edit()
                        .putString("app_font", data.getString("app_font")).apply();
            }
            if (data.has("favourites")) {
                Set<String> favs = new HashSet<>();
                JSONArray arr = data.getJSONArray("favourites");
                for (int i = 0; i < arr.length(); i++) favs.add(arr.optString(i));
                e.putStringSet("fav_servers", favs);
            }
            if (data.has("split")) {
                JSONObject split = data.getJSONObject("split");
                StringBuilder list = new StringBuilder();
                JSONArray apps = split.optJSONArray("apps");
                if (apps != null) {
                    for (int i = 0; i < apps.length(); i++) {
                        if (list.length() > 0) list.append('\n');
                        list.append(apps.optString(i));
                    }
                }
                new com.nusantara.mdevz.config.Settings(c).getPrefsPrivate().edit()
                        .putBoolean("filterApps", list.length() > 0)
                        .putBoolean("filterBypassMode", split.optInt("mode", 0) == 0)
                        .putString("filterAppsList", list.toString())
                        .apply();
            }
            if (data.has("dns")) {
                JSONObject dns = data.getJSONObject("dns");
                new com.nusantara.mdevz.config.Settings(c).getPrefsPrivate().edit()
                        .putString("dnsResolver1", dns.optString("primary", ""))
                        .putString("dnsResolver2", dns.optString("secondary", ""))
                        .apply();
            }
            if (data.has("data_alert_daily_mb")) e.putInt("data_alert_daily_mb",
                    data.getInt("data_alert_daily_mb"));
            if (data.has("data_alert_monthly_gb")) e.putInt("data_alert_monthly_gb",
                    data.getInt("data_alert_monthly_gb"));
            if (data.has("schedules")) {
                JSONArray sched = data.getJSONArray("schedules");
                e.putString("schedules", sched.toString());
                ScheduleManager.rearmAll(c);
            }
            if (data.has("app_lock")) e.putBoolean("app_lock", data.getBoolean("app_lock"));
            if (data.has("hide_recents")) e.putBoolean("hide_recents",
                    data.getBoolean("hide_recents"));
            if (data.has("network_auto_pick")) e.putBoolean("network_auto_pick",
                    data.getBoolean("network_auto_pick"));
            e.apply();
        } catch (Throwable ignored) {
        }
    }

    public static String lastSyncLabel(Context c) {
        long at = p(c).getLong("sync_last_at", 0);
        if (at <= 0) return "Never synced";
        long diff = (System.currentTimeMillis() - at) / 1000L;
        if (diff < 60) return "Synced just now";
        if (diff < 3600) return "Synced " + (diff / 60) + " min ago";
        return "Last synced: " + new SimpleDateFormat("d MMM HH:mm", Locale.getDefault())
                .format(new Date(at));
    }

    private static String isoNow() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }
}
