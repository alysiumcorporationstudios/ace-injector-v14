package com.nusantara.injector.util;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Offline server-config store.
 *
 * When the online server list loads (or the user taps "Download configs for
 * offline use"), every row of the Supabase "servers" table is written to
 * {filesDir}/downloaded_configs/servers.json. {@link ServerList} reads this
 * file back with {@link #load(Context)} whenever the device is offline, so
 * the server picker still works and tapping a cached server applies / imports
 * it exactly like the online version.
 */
public final class OfflineServers {

    private static final String DIR_NAME = "downloaded_configs";
    private static final String FILE_NAME = "servers.json";
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    private OfflineServers() {
    }

    private static File file(Context ctx) {
        File dir = new File(ctx.getFilesDir(), DIR_NAME);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, FILE_NAME);
    }

    /** Saves the raw server rows for offline use. Returns true on success. */
    public static boolean save(Context ctx, JSONArray rows) {
        if (ctx == null || rows == null) {
            return false;
        }
        FileOutputStream out = null;
        try {
            File f = file(ctx);
            File tmp = new File(f.getParentFile(), FILE_NAME + ".tmp");
            out = new FileOutputStream(tmp);
            out.write(rows.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.close();
            out = null;
            if (!tmp.renameTo(f)) {
                tmp.delete();
                return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** Loads the raw server rows saved earlier. Returns null when nothing is cached. */
    public static JSONArray load(Context ctx) {
        if (ctx == null) {
            return null;
        }
        InputStream in = null;
        try {
            File f = file(ctx);
            if (!f.exists() || f.length() == 0 || f.length() > MAX_BYTES) {
                return null;
            }
            in = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int r = in.read(buf, off, buf.length - off);
                if (r < 0) break;
                off += r;
            }
            return new JSONArray(new String(buf, 0, off, StandardCharsets.UTF_8));
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** True when a previously downloaded copy exists on disk. */
    public static boolean hasCache(Context ctx) {
        if (ctx == null) {
            return false;
        }
        try {
            File f = file(ctx);
            return f.exists() && f.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Removes the downloaded configs (used when the user clears the app data). */
    public static void clear(Context ctx) {
        if (ctx == null) {
            return;
        }
        try {
            File f = file(ctx);
            if (f.exists()) {
                f.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Count of cached rows (best effort, for the UI). */
    public static int count(Context ctx) {
        JSONArray arr = load(ctx);
        return arr == null ? 0 : arr.length();
    }

    /** Convenience for logging/debug: JSON rows the cache holds right now. */
    public static String describe(Context ctx) {
        JSONArray arr = load(ctx);
        if (arr == null) {
            return "no cached servers";
        }
        StringBuilder sb = new StringBuilder("cached servers: ");
        for (int i = 0; i < arr.length() && i < 50; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                if (i > 0) sb.append(", ");
                sb.append(o.optString("name", "?"));
            }
        }
        return sb.toString();
    }
}
