package com.nusantara.injector.util;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.OnboardingActivity;
import com.nusantara.injector.account.PremiumPaywall;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Device registration: a stable UUID per install plus "<manufacturer> <model>".
 * Signed-in users call register_device after sign-in and on every app start.
 * DEVICE_LIMIT opens the management sheet (remove a device, then re-register).
 * Guests are never blocked.
 */
public final class DeviceRegistry {
    public static class Device {
        public String id, name, lastSeen;
        public boolean thisDevice;
    }

    public interface RegisterResult {
        void done(boolean ok, boolean limitReached, Device[] devices);
    }

    private DeviceRegistry() {}

    public static String deviceId(Context c) {
        SharedPreferences p = c.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
        String id = p.getString("device_uuid", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            p.edit().putString("device_uuid", id).apply();
        }
        return id;
    }

    public static String deviceName() {
        return android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL;
    }

    /** Registers this device after sign-in / on app start. Guests: no-op. */
    public static void register(Context context, final RegisterResult callback) {
        if (!AccountManager.isAuthenticated(context)) return;
        JSONObject body = new JSONObject();
        try {
            body.put("p_device_id", deviceId(context));
            body.put("p_name", deviceName());
        } catch (Throwable ignored) {
        }
        AceApi.rpcAsync(context, "register_device", body, (ok, result, error) -> {
            if (ok) {
                JSONObject r = (JSONObject) result;
                boolean limit = !r.optBoolean("ok", true)
                        && "DEVICE_LIMIT".equals(r.optString("code", ""));
                callback.done(true, limit, parseDevices(r.optJSONArray("devices"),
                        deviceId(context)));
            } else {
                callback.done(false, false, null);
            }
        });
    }

    /** Removes another registered device (then the caller re-registers this one). */
    public static void remove(Context context, String deviceId, AceApi.Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("p_device_id", deviceId);
        } catch (Throwable ignored) {
        }
        AceApi.rpcAsync(context, "remove_device", body, callback);
    }

    private static Device[] parseDevices(JSONArray arr, String mine) {
        if (arr == null) return new Device[0];
        Device[] out = new Device[arr.length()];
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            Device d = new Device();
            if (o == null) continue;
            d.id = o.optString("device_id", "");
            d.name = o.optString("name", "Device");
            d.lastSeen = o.optString("last_seen", "");
            d.thisDevice = d.id.equals(mine);
            out[i] = d;
        }
        return out;
    }

    // ---------------- bottom sheets ----------------

    /**
     * DEVICE_LIMIT sheet: the registered devices with Remove buttons and an
     * upgrade path. After a removal this device re-registers automatically.
     */
    public static void showLimitSheet(final Activity activity) {
        showDeviceSheet(activity, true);
    }

    /** "My devices" card sheet (Account screen). */
    public static void showDeviceSheet(final Activity activity, boolean limitMode) {
        View root = LayoutInflater.from(activity).inflate(R.layout.sheet_devices, null);
        final BottomSheetDialog dialog = new BottomSheetDialog(activity);
        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        }
        View parent = root.getParent() instanceof View ? (View) root.getParent() : null;
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);

        TextView body = root.findViewById(R.id.devices_body);
        body.setText(limitMode
                ? activity.getString(R.string.devices_limit_body)
                : activity.getString(R.string.devices_title));
        LinearLayout rows = root.findViewById(R.id.devices_rows);
        TextView empty = root.findViewById(R.id.devices_empty);
        Button upgrade = root.findViewById(R.id.devices_upgrade);
        upgrade.setVisibility(limitMode ? View.VISIBLE : View.GONE);
        upgrade.setOnClickListener(v -> {
            dialog.dismiss();
            PremiumPaywall.show(activity, "More devices", null);
        });
        root.findViewById(R.id.devices_close).setOnClickListener(v -> dialog.dismiss());

        // skeleton rows while loading
        for (int i = 0; i < 2; i++) {
            rows.addView(skeleton(activity));
        }

        refreshRows(activity, rows, empty, dialog);
        dialog.show();
    }

    private static void refreshRows(final Activity activity, final LinearLayout rows,
                                    final TextView empty, final BottomSheetDialog dialog) {
        JSONObject body = new JSONObject();
        try {
            body.put("p_device_id", deviceId(activity));
            body.put("p_name", deviceName());
        } catch (Throwable ignored) {
        }
        AceApi.rpcAsync(activity, "register_device", body, (ok, result, error) -> {
            // The sheet may be dismissed (or the activity recreated) while the
            // request is in flight — touching the views then would crash with
            // an NPE (the remove-device crash of 2026-12-03).
            try {
                if (activity.isFinishing() || activity.isDestroyed()
                        || dialog == null || !dialog.isShowing()) {
                    return;
                }
                rows.removeAllViews();
                if (!ok) {
                    empty.setText(error == null ? "Couldn't load devices" : error.getMessage());
                    empty.setVisibility(View.VISIBLE);
                    return;
                }
                Device[] devices = parseDevices(((JSONObject) result).optJSONArray("devices"),
                        deviceId(activity));
                if (devices.length == 0) {
                    empty.setVisibility(View.VISIBLE);
                    return;
                }
                empty.setVisibility(View.GONE);
                for (final Device d : devices) {
                    rows.addView(deviceRow(activity, d, rows, empty, dialog));
                }
            } catch (Throwable viewGone) {
                // a dead sheet must never take the app down
            }
        });
    }

    private static View deviceRow(final Activity activity, final Device d,
                                  final LinearLayout rows, final TextView empty,
                                  final BottomSheetDialog dialog) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_ace_card);
        int pad = dp(activity, 12);
        row.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(activity, 8);
        row.setLayoutParams(lp);

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = new TextView(activity);
        name.setText(d.name + (d.thisDevice ? "  ·  " + activity.getString(R.string.devices_this_device) : ""));
        name.setTextColor(activity.getResources().getColor(R.color.on_surface));
        name.setTextSize(14);
        name.setTypeface(null, android.graphics.Typeface.BOLD);
        text.addView(name);

        TextView seen = new TextView(activity);
        seen.setText(activity.getString(R.string.devices_last_seen, relTime(d.lastSeen)));
        seen.setTextColor(activity.getResources().getColor(R.color.ace_muted));
        seen.setTextSize(12);
        text.addView(seen);

        row.addView(text);

        if (!d.thisDevice) {
            Button remove = new Button(activity);
            remove.setText(R.string.devices_remove);
            remove.setAllCaps(false);
            remove.setTextColor(activity.getResources().getColor(R.color.ace_red));
            remove.setBackgroundResource(R.drawable.bg_ace_chip);
            remove.setOnClickListener(v -> {
                remove.setEnabled(false);
                remove(activity, d.id, (ok, result, error) -> {
                    if (ok) {
                        Toast.makeText(activity, R.string.devices_removed, Toast.LENGTH_SHORT).show();
                        // retry registering this device after freeing a slot —
                        // the SAME sheet views (the old code looked devices_empty
                        // up in the activity layout, which has no such id → NPE)
                        refreshRows(activity, rows, empty, dialog);
                    } else {
                        remove.setEnabled(true);
                        Toast.makeText(activity, error == null ? "Remove failed"
                                : error.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
            });
            row.addView(remove);
        }
        return row;
    }

    private static View skeleton(Activity activity) {
        View v = new View(activity);
        v.setBackgroundResource(R.drawable.bg_ace_card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 54));
        lp.topMargin = dp(activity, 8);
        v.setLayoutParams(lp);
        v.setAlpha(0.5f);
        return v;
    }

    /** "3h ago" style relative time from an ISO timestamp. */
    public static String relTime(String iso) {
        long ms = parseIso(iso);
        if (ms <= 0) return "unknown";
        long diff = System.currentTimeMillis() - ms;
        long min = diff / 60000L;
        if (min < 1) return "just now";
        if (min < 60) return min + " min ago";
        long h = min / 60;
        if (h < 24) return h + "h ago";
        long days = h / 24;
        if (days < 30) return days + "d ago";
        return new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new Date(ms));
    }

    public static long parseIso(String iso) {
        String v = iso == null ? "" : iso.trim();
        if (v.isEmpty()) return 0L;
        // Supabase timestamps carry 1-6 fractional digits ("…:15.236063+00:00").
        // SimpleDateFormat .SSS only reads exactly 3, so normalise the fraction
        // to 3 digits first; anything unparsable afterwards returns 0 and the
        // caller shows the row with a blank date instead of dropping it.
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\.(\\d+)").matcher(v);
        if (m.find()) {
            String frac = m.group(1);
            StringBuilder norm = new StringBuilder(frac.substring(0, Math.min(3, frac.length())));
            while (norm.length() < 3) norm.append('0');
            v = v.substring(0, m.start() + 1) + norm + v.substring(m.end());
        }
        String[] formats = {"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd'T'HH:mm:ss"};
        for (String f : formats) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(f, Locale.US);
                sdf.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                sdf.setLenient(false);
                Date d = sdf.parse(v);
                if (d != null) return d.getTime();
            } catch (Throwable ignored) {
            }
        }
        return 0L;
    }

    private static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }
}
