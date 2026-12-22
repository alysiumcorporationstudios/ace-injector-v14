package com.nusantara.injector.util;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Local usage history, recorded for everyone (free users get history waiting
 * after they upgrade). Works fully offline.
 *
 * Tables:
 *   usage_daily(day, rx_bytes, tx_bytes, seconds, connections)
 *   usage_server_daily(day, server_id, rx_bytes, tx_bytes, seconds)
 */
public final class UsageStore extends SQLiteOpenHelper {
    public static class DayRow {
        public String day;
        public long rx, tx, seconds;
        public int connections;
        public String deviceId = "";
    }

    public static class ServerRow {
        public String day, serverId, serverName;
        public long rx, tx, seconds;
    }

    private static final String DB = "ace_usage.db";
    private static UsageStore instance;

    public static synchronized UsageStore get(Context c) {
        if (instance == null) {
            instance = new UsageStore(c.getApplicationContext());
        }
        return instance;
    }

    private UsageStore(Context c) {
        super(c, DB, null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE usage_daily(day TEXT PRIMARY KEY, rx_bytes INTEGER DEFAULT 0,"
                + "tx_bytes INTEGER DEFAULT 0, seconds INTEGER DEFAULT 0, connections INTEGER DEFAULT 0)");
        db.execSQL("CREATE TABLE usage_server_daily(day TEXT, server_id TEXT,"
                + "rx_bytes INTEGER DEFAULT 0, tx_bytes INTEGER DEFAULT 0, seconds INTEGER DEFAULT 0,"
                + "PRIMARY KEY(day, server_id))");
        db.execSQL("CREATE INDEX idx_usd_server ON usage_server_daily(server_id)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
    }

    /** Local date key: yyyy-MM-dd in the device timezone. */
    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static String dayOffset(int days) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, days);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }

    /** Adds deltas to today's local row (and the per-server row when known). */
    public void addDelta(long rx, long tx, int seconds, String serverId, boolean newSession) {
        if (rx <= 0 && tx <= 0 && seconds <= 0 && !newSession) return;
        SQLiteDatabase db = getWritableDatabase();
        String day = today();
        synchronized (this) {
            // INSERT OR IGNORE keeps compatibility with old Android SQLite builds
            db.execSQL("INSERT OR IGNORE INTO usage_daily(day, rx_bytes, tx_bytes, seconds,"
                    + " connections) VALUES(?,0,0,0,0)", new Object[]{day});
            db.execSQL("UPDATE usage_daily SET rx_bytes = rx_bytes + ?, tx_bytes = tx_bytes + ?,"
                    + " seconds = seconds + ?, connections = connections + ? WHERE day = ?",
                    new Object[]{Math.max(0, rx), Math.max(0, tx), Math.max(0, seconds),
                            newSession ? 1 : 0, day});
            if (serverId != null && !serverId.isEmpty()) {
                db.execSQL("INSERT OR IGNORE INTO usage_server_daily(day, server_id,"
                        + " rx_bytes, tx_bytes, seconds) VALUES(?,?,0,0,0)",
                        new Object[]{day, serverId});
                db.execSQL("UPDATE usage_server_daily SET rx_bytes = rx_bytes + ?,"
                        + " tx_bytes = tx_bytes + ?, seconds = seconds + ? WHERE day = ? AND server_id = ?",
                        new Object[]{Math.max(0, rx), Math.max(0, tx), Math.max(0, seconds), day, serverId});
            }
        }
    }

    /** Combined (rx, tx) totals over an inclusive day range. */
    public long[] totals(String fromDay, String toDay) {
        SQLiteDatabase db = getReadableDatabase();
        synchronized (this) {
            Cursor c = db.rawQuery("SELECT SUM(rx_bytes), SUM(tx_bytes) FROM usage_daily"
                    + " WHERE day >= ? AND day <= ?", new String[]{fromDay, toDay});
            long rx = 0, tx = 0;
            if (c.moveToFirst()) {
                rx = c.getLong(0);
                tx = c.getLong(1);
            }
            c.close();
            return new long[]{rx, tx};
        }
    }

    public long totalSeconds(String fromDay, String toDay) {
        SQLiteDatabase db = getReadableDatabase();
        synchronized (this) {
            Cursor c = db.rawQuery("SELECT SUM(seconds) FROM usage_daily WHERE day >= ? AND day <= ?",
                    new String[]{fromDay, toDay});
            long v = 0;
            if (c.moveToFirst()) v = c.getLong(0);
            c.close();
            return v;
        }
    }

    public int sessionCount(String fromDay, String toDay) {
        SQLiteDatabase db = getReadableDatabase();
        synchronized (this) {
            Cursor c = db.rawQuery("SELECT SUM(connections) FROM usage_daily WHERE day >= ? AND day <= ?",
                    new String[]{fromDay, toDay});
            int v = 0;
            if (c.moveToFirst()) v = c.getInt(0);
            c.close();
            return v;
        }
    }

    /** Rows in the range, oldest first. */
    public java.util.List<DayRow> days(String fromDay, String toDay) {
        java.util.List<DayRow> out = new java.util.ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        synchronized (this) {
            Cursor c = db.rawQuery("SELECT day, rx_bytes, tx_bytes, seconds, connections"
                    + " FROM usage_daily WHERE day >= ? AND day <= ? ORDER BY day ASC",
                    new String[]{fromDay, toDay});
            while (c.moveToNext()) {
                DayRow r = new DayRow();
                r.day = c.getString(0);
                r.rx = c.getLong(1);
                r.tx = c.getLong(2);
                r.seconds = c.getLong(3);
                r.connections = c.getInt(4);
                out.add(r);
            }
            c.close();
        }
        return out;
    }

    /** First day ever recorded, or today when the table is empty. */
    public String firstDay() {
        SQLiteDatabase db = getReadableDatabase();
        synchronized (this) {
            Cursor c = db.rawQuery("SELECT MIN(day) FROM usage_daily", null);
            String v = null;
            if (c.moveToFirst()) v = c.getString(0);
            c.close();
            return v == null ? today() : v;
        }
    }

    /** Aggregated per-server totals in the range, biggest first. */
    public java.util.List<ServerRow> topServers(String fromDay, String toDay, int limit) {
        java.util.List<ServerRow> out = new java.util.ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        synchronized (this) {
            Cursor c = db.rawQuery("SELECT server_id, SUM(rx_bytes), SUM(tx_bytes), SUM(seconds)"
                    + " FROM usage_server_daily WHERE day >= ? AND day <= ?"
                    + " GROUP BY server_id ORDER BY SUM(rx_bytes)+SUM(tx_bytes) DESC LIMIT ?",
                    new String[]{fromDay, toDay, String.valueOf(limit)});
            while (c.moveToNext()) {
                ServerRow r = new ServerRow();
                r.serverId = c.getString(0);
                r.day = "";
                r.rx = c.getLong(1);
                r.tx = c.getLong(2);
                r.seconds = c.getLong(3);
                out.add(r);
            }
            c.close();
        }
        return out;
    }

    /** Maps server_id -> last known name (from the offline server cache). */
    public static Map<String, String> serverNames(Context ctx) {
        Map<String, String> names = new HashMap<>();
        try {
            JSONArray raw = OfflineServers.load(ctx);
            if (raw != null) {
                for (int i = 0; i < raw.length(); i++) {
                    JSONObject o = raw.optJSONObject(i);
                    if (o != null) names.put(o.optString("id", ""), o.optString("name", ""));
                }
            }
        } catch (Throwable ignored) {
        }
        return names;
    }

    /** Merges cloud rows (all devices) into the local tables. Cloud device rows only
     *  merge when this row's device is ours (device_id IS this device), so we keep
     *  cloud per-day totals for the current device only. */
    public void mergeCloud(JSONArray rows, String thisDeviceId) {
        if (rows == null) return;
        SQLiteDatabase db = getWritableDatabase();
        synchronized (this) {
            for (int i = 0; i < rows.length(); i++) {
                JSONObject o = rows.optJSONObject(i);
                if (o == null) continue;
                String day = o.optString("day", "");
                String device = o.optString("device_id", "");
                if (day.isEmpty()) continue;
                long rx = o.optLong("rx_bytes", 0);
                long tx = o.optLong("tx_bytes", 0);
                long secs = o.optLong("seconds", 0);
                int conns = o.optInt("connections", 0);
                // Only this device's cloud rows change local numbers; other devices
                // appear in the Per-device card straight from the cloud query.
                if (!device.equals(thisDeviceId)) continue;
                db.execSQL("INSERT OR IGNORE INTO usage_daily(day, rx_bytes, tx_bytes, seconds,"
                        + " connections) VALUES(?,0,0,0,0)", new Object[]{day});
                // take the max of local vs cloud (merge-duplicates keeps both equal)
                db.execSQL("UPDATE usage_daily SET rx_bytes = MAX(rx_bytes, ?),"
                        + " tx_bytes = MAX(tx_bytes, ?), seconds = MAX(seconds, ?),"
                        + " connections = MAX(connections, ?) WHERE day = ?",
                        new Object[]{rx, tx, secs, conns, day});
            }
        }
    }

    /** Last 7 days as cloud-shaped rows for the premium sync. */
    public JSONArray cloudRows(String thisDeviceId) {
        JSONArray out = new JSONArray();
        SQLiteDatabase db = getReadableDatabase();
        String from = dayOffset(-6);
        synchronized (this) {
            Cursor c = db.rawQuery("SELECT day, rx_bytes, tx_bytes, seconds, connections"
                    + " FROM usage_daily WHERE day >= ? ORDER BY day ASC", new String[]{from});
            while (c.moveToNext()) {
                try {
                    JSONObject o = new JSONObject();
                    o.put("device_id", thisDeviceId);
                    o.put("day", c.getString(0));
                    o.put("rx_bytes", c.getLong(1));
                    o.put("tx_bytes", c.getLong(2));
                    o.put("seconds", c.getLong(3));
                    o.put("connections", c.getInt(4));
                    out.put(o);
                } catch (Throwable ignored) {
                }
            }
            c.close();
        }
        return out;
    }

    /** Deletes everything local. */
    public void clearAll() {
        SQLiteDatabase db = getWritableDatabase();
        synchronized (this) {
            db.execSQL("DELETE FROM usage_daily");
            db.execSQL("DELETE FROM usage_server_daily");
        }
    }

    // ---------- formatting ----------

    /** "1.4 MB" / "2.35 GB" with 1 decimal. */
    public static String bytes(long v) {
        double b = Math.max(0, v);
        if (b < 1024) return (int) b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", b / 1048576.0);
        return String.format(Locale.US, "%.1f GB", b / 1073741824.0);
    }

    /** "2h 15m" style duration. */
    public static String duration(long seconds) {
        long s = Math.max(0, seconds);
        long h = s / 3600, m = (s % 3600) / 60;
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m";
        return s + "s";
    }
}
