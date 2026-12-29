package com.nusantara.injector.util;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Usage counts for the newer features (community, invite codes, devices,
 * sync...). Everything goes through {@link StatsReporter}, which is ON by
 * default and respects the user's Settings toggle to opt out. Never throws
 * and never blocks.
 */
public final class FeatureStats {

    private static final Set<Long> SEEN_POSTS = Collections.synchronizedSet(new HashSet<Long>());

    private FeatureStats() {
    }

    public static void track(String event) {
        try {
            StatsReporter.trackEvent(event, null, null, null);
        } catch (Throwable ignored) {
        }
    }

    public static void track(String event, String key, Object value) {
        try {
            StatsReporter.trackEvent(event, null, null, new JSONObject().put(key, value));
        } catch (Throwable ignored) {
        }
    }

    public static void trackError(String event, String rawError) {
        try {
            StatsReporter.trackEvent(event, rawError, null, null);
        } catch (Throwable ignored) {
        }
    }

    /** Called by AceApi.rpc after every RPC; err == null means success. */
    static void onRpc(String fn, JSONObject body, Object result, Throwable err) {
        try {
            if (fn == null) return;
            boolean ok = err == null;
            String raw = ok ? null : (err.getMessage() == null ? err.toString() : err.getMessage());
            switch (fn) {
                case "get_feedback_feed":
                    if (!ok) return;
                    boolean firstPage = body == null || body.isNull("p_before_id");
                    if (firstPage) track("community_view");
                    JSONArray rows = result instanceof JSONArray ? (JSONArray) result
                            : result instanceof JSONObject
                                    ? ((JSONObject) result).optJSONArray("data") : null;
                    if (rows != null) {
                        for (int i = 0; i < rows.length(); i++) {
                            JSONObject o = rows.optJSONObject(i);
                            if (o == null) continue;
                            long id = o.optLong("id", 0L);
                            if (id > 0 && SEEN_POSTS.add(id)) track("community_post_view", "post_id", id);
                        }
                    }
                    break;
                case "submit_feedback":
                    if (ok) track("community_post_create");
                    break;
                case "vote_feedback":
                    if (ok) track("community_vote", "post_id",
                            body == null ? 0L : body.optLong("p_post_id", 0L));
                    break;
                case "delete_my_feedback":
                    if (ok) track("community_post_delete");
                    break;
                case "create_invite_code":
                    if (ok) track("invite_code_created");
                    break;
                case "revoke_invite_code":
                    if (ok) track("invite_code_revoked");
                    break;
                case "apply_referral":
                    if (ok) track("invite_redeem_ok"); else trackError("invite_redeem_fail", raw);
                    break;
                case "register_device":
                    if (ok) track("device_register");
                    else if (raw != null && raw.toLowerCase().contains("limit")) track("device_limit_hit");
                    break;
                case "remove_device":
                    if (ok) track("device_remove");
                    break;
                default:
                    break;
            }
        } catch (Throwable ignored) {
        }
    }
}
