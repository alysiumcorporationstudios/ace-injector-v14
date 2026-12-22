package com.nusantara.mdevz.v2ray;

import android.content.Context;

import com.nusantara.mdevz.config.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Local V2Ray profile storage. The entire profile JSON (including the
 * password/UUID) is written into the app's Keystore-encrypted SecurePreferences
 * store ("SecureData") — passwords/UUIDs never touch plain storage, files or
 * logs. Nothing here talks to the network.
 */
public final class V2RayProfileStore {

    private static final String KEY_PROFILES = "v2ray_profiles";
    private static final String KEY_ACTIVE = "v2ray_active_profile";

    private V2RayProfileStore() {}

    private static Settings settings(Context c) {
        return new Settings(c.getApplicationContext());
    }

    public static synchronized List<V2RayProfile> list(Context c) {
        List<V2RayProfile> out = new ArrayList<>();
        try {
            String raw = settings(c).getPrefsPrivate().getString(KEY_PROFILES, null);
            if (raw == null || raw.length() == 0) return out;
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                try {
                    out.add(V2RayProfile.fromJson(arr.getJSONObject(i)));
                } catch (Exception rowEx) {
                    // one corrupt row must not kill the whole list
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static synchronized V2RayProfile get(Context c, String id) {
        if (id == null) return null;
        for (V2RayProfile p : list(c)) {
            if (id.equals(p.id)) return p;
        }
        return null;
    }

    public static synchronized V2RayProfile getActive(Context c) {
        String id = settings(c).getPrefsPrivate().getString(KEY_ACTIVE, null);
        V2RayProfile p = get(c, id);
        if (p != null) return p;
        // Fall back to the first profile so a fresh install with one profile
        // still connects out of the box.
        List<V2RayProfile> all = list(c);
        return all.isEmpty() ? null : all.get(0);
    }

    /** Saves (insert or update). Returns the stored profile id. */
    public static synchronized String save(Context c, V2RayProfile p) {
        try {
            List<V2RayProfile> all = list(c);
            boolean replaced = false;
            for (int i = 0; i < all.size(); i++) {
                if (all.get(i).id.equals(p.id)) {
                    all.set(i, p);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) all.add(p);

            JSONArray arr = new JSONArray();
            for (V2RayProfile item : all) {
                arr.put(item.toJson());
            }
            settings(c).getPrefsPrivate().edit()
                    .putString(KEY_PROFILES, arr.toString())
                    .commit();

            // First profile automatically becomes the active tunnel profile.
            String activeId = settings(c).getPrefsPrivate().getString(KEY_ACTIVE, null);
            if (activeId == null || activeId.length() == 0) {
                setActive(c, p.id);
            }
            return p.id;
        } catch (Exception e) {
            return p.id;
        }
    }

    public static synchronized void delete(Context c, String id) {
        try {
            List<V2RayProfile> all = list(c);
            JSONArray arr = new JSONArray();
            for (V2RayProfile item : all) {
                if (!item.id.equals(id)) arr.put(item.toJson());
            }
            Settings s = settings(c);
            s.getPrefsPrivate().edit().putString(KEY_PROFILES, arr.toString()).commit();
            if (id != null && id.equals(s.getPrefsPrivate().getString(KEY_ACTIVE, null))) {
                String next = arr.length() > 0 ? arr.getJSONObject(0).optString("id", null) : null;
                if (next == null) {
                    s.getPrefsPrivate().edit().remove(KEY_ACTIVE).commit();
                } else {
                    s.getPrefsPrivate().edit().putString(KEY_ACTIVE, next).commit();
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static synchronized void setActive(Context c, String id) {
        settings(c).getPrefsPrivate().edit().putString(KEY_ACTIVE, id).commit();
    }

    /** Id of the active profile, or null. */
    public static synchronized String activeId(Context c) {
        return settings(c).getPrefsPrivate().getString(KEY_ACTIVE, null);
    }

    /** Convenience: duplicate a profile, returns the new copy. */
    public static synchronized V2RayProfile duplicate(Context c, V2RayProfile src) {
        try {
            V2RayProfile copy = V2RayProfile.fromJson(src.toJson());
            copy.id = java.util.UUID.randomUUID().toString();
            copy.name = src.name + " (copy)";
            copy.createdAt = System.currentTimeMillis();
            save(c, copy);
            return copy;
        } catch (Exception e) {
            V2RayProfile fallback = new V2RayProfile();
            fallback.name = (src.name == null ? "profile" : src.name) + " (copy)";
            return fallback;
        }
    }
}
