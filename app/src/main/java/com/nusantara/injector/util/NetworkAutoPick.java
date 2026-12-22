package com.nusantara.injector.util;

import android.content.Context;
import android.telephony.TelephonyManager;

import com.nusantara.injector.account.AccountManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * NETWORK AUTO-PICK: detects the SIM operator (TelephonyManager, no extra
 * permission) and matches it against each server's operators[] array.
 * South Africa MCC 655: Vodacom 01, Telkom 02, Cell C 07, MTN 10.
 *
 * Free: a "Suggested for your network" banner on the server list.
 * Premium: also a switch that auto-selects the best matching server on connect.
 */
public final class NetworkAutoPick {

    /** {"Vodacom", "65501"}-style result, or null when undetectable. */
    public static String[] detect(Context context) {
        try {
            TelephonyManager tm = (TelephonyManager) context
                    .getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null) return null;
            String name = tm.getNetworkOperatorName();
            if (name == null || name.trim().isEmpty()) name = tm.getSimOperatorName();
            String codes = tm.getNetworkOperator();
            if (codes == null || codes.length() < 5) codes = tm.getSimOperator();
            String operatorName = name == null ? "" : name.trim();
            if (operatorName.isEmpty()) {
                // fall back to MCC-MNC table (South Africa verified: 655)
                operatorName = mccName(codes);
            }
            if (operatorName.isEmpty()) return null;
            return new String[]{operatorName, codes == null ? "" : codes};
        } catch (Throwable e) {
            return null;
        }
    }

    private static String mccName(String codes) {
        if (codes == null || codes.length() < 5) return "";
        String mcc = codes.substring(0, 3);
        String mnc = codes.substring(3);
        if ("655".equals(mcc)) {
            switch (mnc) {
                case "01": return "Vodacom";
                case "02": return "Telkom";
                case "07": return "Cell C";
                case "10": return "MTN";
                default: return "";
            }
        }
        return "";
    }

    /**
     * Finds the best matching server row for this network (case-insensitive on
     * the operators[] list and the server name). Returns the row or null.
     */
    public static JSONObject match(JSONArray servers, String operatorName, boolean premiumUser) {
        if (servers == null || operatorName == null || operatorName.isEmpty()) return null;
        String needle = operatorName.toLowerCase(Locale.US);
        JSONObject best = null;
        for (int i = 0; i < servers.length(); i++) {
            JSONObject s = servers.optJSONObject(i);
            if (s == null) continue;
            if (!s.optBoolean("active", true)) continue;
            String tag = s.optString("tag", "free");
            if ("premium".equalsIgnoreCase(tag) && !premiumUser) {
                continue; // premium servers only for premium members
            }
            JSONArray ops = s.optJSONArray("operators");
            if (ops != null) {
                for (int j = 0; j < ops.length(); j++) {
                    String op = ops.optString(j, "").toLowerCase(Locale.US);
                    if (!op.isEmpty() && (needle.contains(op) || op.contains(needle))) {
                        best = s;
                        break;
                    }
                }
            }
            if (best != null) break;
            String desc = s.optString("name", "").toLowerCase(Locale.US);
            if (!needle.isEmpty() && desc.contains(needle)) {
                best = s;
                break;
            }
        }
        return best;
    }

    /**
     * Premium auto-pick: called right before connecting. Applies the suggested
     * server when the user hasn't picked one themselves yet.
     * @return the applied server name, or null
     */
    public static String autoApply(Context context, android.app.Activity activity) {
        if (!AccountManager.isPremium(context)) return null;
        if (!context.getSharedPreferences("ace_features", Context.MODE_PRIVATE)
                .getBoolean("network_auto_pick", false)) return null;
        try {
            String current = new com.nusantara.mdevz.config.Settings(context)
                    .getPrefsPrivate().getString("current_server_name", "");
            if (current != null && !current.isEmpty()) return null; // user already picked
            JSONArray servers = OfflineServers.load(context);
            if (servers == null || servers.length() == 0) return null;
            String[] net = detect(context);
            if (net == null) return null;
            JSONObject best = match(servers, net[0], true);
            if (best == null) return null;
            String t = best.optString("tunnel_type", "").toLowerCase(java.util.Locale.US);
            if (t.contains("trojan") || t.contains("vless") || t.contains("vmess")
                    || t.contains("shadowsock") || t.contains("v2ray") || t.contains("xray")
                    || "ss".equals(t)) {
                if (activity != null) {
                    com.nusantara.injector.v2ray.AceServerV2Ray.connect(activity, best, (k, m) -> {});
                }
            } else {
                android.content.SharedPreferences.Editor ed =
                        new com.nusantara.mdevz.config.Settings(context).getPrefsPrivate().edit();
                ed.putString("current_server_name", best.optString("name", ""));
                ed.putString(com.nusantara.mdevz.config.SettingsConstants.SERVIDOR_KEY, best.optString("host", ""));
                ed.putString(com.nusantara.mdevz.config.SettingsConstants.SERVIDOR_PORTA_KEY, String.valueOf(best.optInt("port", 443)));
                ed.putString(com.nusantara.mdevz.config.SettingsConstants.USUARIO_KEY, best.optString("username", ""));
                ed.putString(com.nusantara.mdevz.config.SettingsConstants.SENHA_KEY, best.optString("password", ""));
                ed.putString(com.nusantara.mdevz.config.SettingsConstants.CUSTOM_SNI, best.optString("sni", ""));
                ed.putString(com.nusantara.mdevz.config.SettingsConstants.CUSTOM_PAYLOAD_KEY, best.optString("payload", ""));
                ed.apply();
            }
            return best.optString("name", "");
        } catch (Throwable e) {
            return null;
        }
    }
}
