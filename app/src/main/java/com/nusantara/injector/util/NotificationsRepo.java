package com.nusantara.injector.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.nusantara.injector.account.AccountManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/**
 * Notifications inbox state: server rows (GET /rest/v1/notifications), local
 * cache, unread rules and the background-poll cursor.
 *
 * Unread = id greater than the locally stored lastSeenId, minus the local set
 * of read ids. Guests see broadcast rows only; signed-in users also get
 * account notifications (the row set itself already follows the token).
 */
public final class NotificationsRepo {

    public static class Item {
        public long id;
        public String type, title, body, url;
        public boolean premiumOnly;
        public long createdAt;
        public JSONObject raw;
    }

    private NotificationsRepo() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
    }

    /** Fetches the newest 50 rows (blocking; call off the main thread). */
    public static java.util.List<Item> fetch(Context context) throws Exception {
        JSONArray rows = AceApi.get(
                "/rest/v1/notifications?select=*&order=id.desc&limit=50", context);
        java.util.List<Item> out = new java.util.ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject o = rows.optJSONObject(i);
            if (o == null) continue;
            Item item = new Item();
            item.id = o.optLong("id", 0);
            item.type = o.optString("type", "update");
            item.title = o.optString("title", "");
            item.body = o.optString("body", "");
            item.url = o.optString("url", "");
            item.premiumOnly = o.optBoolean("premium_only", false);
            item.createdAt = DeviceRegistry.parseIso(o.optString("created_at", ""));
            item.raw = o;
            out.add(item);
        }
        // cache offline copy
        p(context).edit().putString("notif_cache", rows.toString()).apply();
        return out;
    }

    /** Cached rows for offline opens. */
    public static java.util.List<Item> cached(Context context) {
        java.util.List<Item> out = new java.util.ArrayList<>();
        try {
            JSONArray rows = new JSONArray(
                    p(context).getString("notif_cache", "[]"));
            for (int i = 0; i < rows.length(); i++) {
                JSONObject o = rows.optJSONObject(i);
                if (o == null) continue;
                Item item = new Item();
                item.id = o.optLong("id", 0);
                item.type = o.optString("type", "update");
                item.title = o.optString("title", "");
                item.body = o.optString("body", "");
                item.url = o.optString("url", "");
                item.premiumOnly = o.optBoolean("premium_only", false);
                item.createdAt = DeviceRegistry.parseIso(o.optString("created_at", ""));
                item.raw = o;
                out.add(item);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** Filters what the current user may see. */
    public static java.util.List<Item> visible(Context context, java.util.List<Item> items) {
        boolean signedIn = AccountManager.isAuthenticated(context);
        boolean premium = AccountManager.isPremium(context);
        Set<String> hidden = p(context).getStringSet("notif_hidden", new HashSet<>());
        java.util.List<Item> out = new java.util.ArrayList<>();
        for (Item i : items) {
            if (!signedIn && "account".equals(i.type)) continue;
            if (i.premiumOnly && !premium) continue;
            if (hidden.contains(String.valueOf(i.id))) continue;
            out.add(i);
        }
        return out;
    }

    public static int unreadCount(Context context, java.util.List<Item> items) {
        long lastSeen = p(context).getLong("notif_last_seen", 0);
        Set<String> read = p(context).getStringSet("notif_read", new HashSet<>());
        int n = 0;
        for (Item i : items) {
            if (i.id > lastSeen && !read.contains(String.valueOf(i.id))) n++;
        }
        return n;
    }

    public static void markSeen(Context context, long id) {
        long cur = p(context).getLong("notif_last_seen", 0);
        if (id > cur) p(context).edit().putLong("notif_last_seen", id).apply();
    }

    public static void markRead(Context context, long id) {
        Set<String> read = new HashSet<>(p(context).getStringSet("notif_read", new HashSet<>()));
        read.add(String.valueOf(id));
        p(context).edit().putStringSet("notif_read", read).apply();
        markSeen(context, id);
    }

    /** Per-user clear: hides these items on this device only; nothing is deleted on the server. */
    public static void hideAll(Context context, java.util.List<Item> items) {
        Set<String> hidden = new HashSet<>(p(context).getStringSet("notif_hidden", new HashSet<>()));
        for (Item i : items) hidden.add(String.valueOf(i.id));
        p(context).edit().putStringSet("notif_hidden", hidden).apply();
        markAllRead(context, items);
    }

    public static void markAllRead(Context context, java.util.List<Item> items) {
        Set<String> read = new HashSet<>(p(context).getStringSet("notif_read", new HashSet<>()));
        long max = 0;
        for (Item i : items) {
            read.add(String.valueOf(i.id));
            max = Math.max(max, i.id);
        }
        p(context).edit().putStringSet("notif_read", read).apply();
        markSeen(context, max);
    }

    public static void hide(Context context, long id) {
        Set<String> hidden = new HashSet<>(p(context).getStringSet("notif_hidden", new HashSet<>()));
        hidden.add(String.valueOf(id));
        p(context).edit().putStringSet("notif_hidden", hidden).apply();
    }

    // ---------------- background poll cursor ----------------

    /**
     * On the very first run the cursor is set to the newest id so users are
     * not spammed with old rows.
     */
    public static void initCursorIfFirstRun(Context context) {
        SharedPreferences prefs = p(context);
        if (prefs.getBoolean("notif_cursor_init", false)) return;
        prefs.edit().putBoolean("notif_cursor_init", true).apply();
        new Thread(() -> {
            try {
                JSONArray rows = AceApi.get(
                        "/rest/v1/notifications?select=id&order=id.desc&limit=1", context);
                long newest = rows.length() > 0 ? rows.getJSONObject(0).optLong("id", 0) : 0;
                prefs.edit().putLong("notif_last_notified", newest).apply();
            } catch (Throwable ignored) {
            }
        }, "notif-init").start();
    }

    /** True once the background cursor has been given a real starting value. */
    public static boolean cursorReady(Context context) {
        return p(context).contains("notif_last_notified");
    }

    public static long lastNotifiedId(Context context) {
        return p(context).getLong("notif_last_notified", 0);
    }

    public static void setLastNotifiedId(Context context, long id) {
        p(context).edit().putLong("notif_last_notified", id).apply();
    }

    public static boolean communityCursorReady(Context context) {
        return p(context).contains("community_last_notified");
    }

    public static long lastNotifiedCommunityId(Context context) {
        return p(context).getLong("community_last_notified", 0);
    }

    public static void setLastNotifiedCommunityId(Context context, long id) {
        p(context).edit().putLong("community_last_notified", id).apply();
    }

    /** Channel switches (Settings → Notification channels). */
    public static boolean channelOn(Context context, String type) {
        SharedPreferences prefs = p(context);
        switch (type) {
            case "account":
                return prefs.getBoolean("notif_ch_account", true);
            case "promo":
                return prefs.getBoolean("notif_ch_offers", true);
            case "server":
            case "alert":
                return prefs.getBoolean("notif_ch_servers", true);
            case "community":
            default:
                return prefs.getBoolean("notif_ch_updates", true);
        }
    }
}
