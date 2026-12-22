package com.nusantara.injector.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.nusantara.injector.account.AccountManager;
import com.nusantara.injector.account.SupabaseAccountClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Shared Supabase REST core for every new feature (servers, notifications,
 * community, usage, cloud sync, devices, referrals).
 *
 * Contract: every request sends the apikey header plus
 * Authorization: Bearer <user access token when signed in, else the anon key>.
 * Tokens are refreshed through {@link SupabaseAccountClient#ensureFreshSession}
 * before any authenticated call.
 *
 * RPC errors arrive as {"message":"CODE: text"}; the CODE prefix is surfaced
 * through {@link ApiError#code} so callers can route SIGN_IN_REQUIRED to the
 * Google sign-in sheet and PREMIUM_REQUIRED to the paywall.
 */
public final class AceApi {
    public static final String CODE_SIGN_IN_REQUIRED = "SIGN_IN_REQUIRED";
    public static final String CODE_PREMIUM_REQUIRED = "PREMIUM_REQUIRED";
    public static final String CODE_RATE_LIMIT = "RATE_LIMIT";
    public static final String CODE_ALREADY_REDEEMED = "ALREADY_REDEEMED";
    public static final String CODE_CODE_REVOKED = "CODE_REVOKED";
    public static final String CODE_INVALID_CODE = "INVALID_CODE";
    public static final String CODE_OWN_CODE = "OWN_CODE";
    public static final String CODE_ALREADY_USED = "ALREADY_USED";
    public static final String CODE_TOO_LATE = "TOO_LATE";
    public static final String CODE_LIMIT_REACHED = "LIMIT_REACHED";

    /** Error carrying a machine-readable RPC code prefix. */
    public static class ApiError extends Exception {
        public final String code;
        public ApiError(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    public interface Callback {
        void done(boolean ok, Object result, ApiError error);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /**
     * When set (e.g. "Community"), every request logs the HTTP status and the
     * raw response body under that tag so feed/screen bugs can be diagnosed
     * from logcat. Null (the default) disables logging.
     */
    public static volatile String debugTag;

    private AceApi() {}

    public static String base() { return StatsReporter.SUPABASE_URL; }
    public static String key() { return StatsReporter.SUPABASE_KEY; }

    /** Runs ensureFreshSession when a user session exists; safe to call often. */
    public static void freshSession(Context context) {
        try {
            if (AccountManager.isAuthenticated(context)) {
                SupabaseAccountClient.ensureFreshSession(context);
            }
        } catch (Throwable ignored) {
        }
    }

    /** GET a table (POSTgREST). Returns JSONArray. Blocking — run off the main thread. */
    public static JSONArray get(String path, Context context) throws Exception {
        return (JSONArray) request("GET", base() + path, null, false, context);
    }

    /** POST an RPC function. Returns the parsed body. Blocking. */
    public static Object rpc(String function, JSONObject body, Context context) throws Exception {
        try {
            Object result = request("POST", base() + "/rest/v1/rpc/" + function, body, false,
                    context);
            FeatureStats.onRpc(function, body, result, null);
            return result;
        } catch (Exception e) {
            FeatureStats.onRpc(function, body, null, e);
            throw e;
        }
    }

    /** Upsert rows (Prefer: resolution=merge-duplicates,return=minimal). Blocking. */
    public static void upsert(String path, String body, String extraPrefer, Context context)
            throws Exception {
        String prefer = (extraPrefer == null || extraPrefer.isEmpty())
                ? "resolution=merge-duplicates,return=minimal" : extraPrefer;
        request("POST", base() + path, body == null ? null : new JSONArray(body), true, context,
                prefer);
    }

    /** POST/PUT raw JSON to a table endpoint. Blocking. */
    public static Object send(String method, String url, String body, String extraPrefer,
                              Context context) throws Exception {
        return request(method, url, body == null ? null : new JSONObject(body),
                extraPrefer != null, context, extraPrefer);
    }

    /** DELETE a table endpoint. Blocking. */
    public static void delete(String path, Context context) throws Exception {
        request("DELETE", base() + path, null, false, context);
    }

    /** PATCH a table endpoint. Blocking. */
    public static void patch(String path, JSONObject body, Context context) throws Exception {
        request("PATCH", base() + path, body, false, context);
    }

    private static Object request(String method, String url, Object body, boolean mergeDuplicates,
                                  Context context) throws Exception {
        return request(method, url, body, mergeDuplicates, context,
                mergeDuplicates ? "resolution=merge-duplicates" : null);
    }

    private static Object request(String method, String url, Object body, boolean mergeDuplicates,
                                  Context context, String extraPrefer) throws Exception {
        freshSession(context);
        String token = AccountManager.isAuthenticated(context)
                ? AccountManager.accessToken(context) : key();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestProperty("apikey", key());
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "application/json");
            if (extraPrefer != null) {
                c.setRequestProperty("Prefer", extraPrefer);
            }
            if (body != null) {
                c.setDoOutput(true);
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            String text = in == null ? "" : readAll(in);
            String tag = debugTag;
            if (tag != null) {
                String preview;
                // ACE: the server-config RPC response IS the Xray config —
                // only the size reaches logcat, never the body.
                if (url.contains("/rpc/get_server_v2ray_config")) {
                    preview = "(config response withheld, " + text.length() + " bytes)";
                } else {
                    preview = text.length() > 600 ? text.substring(0, 600) + "…" : text;
                }
                android.util.Log.i(tag, "HTTP " + code + " " + method + " " + url
                        + " body=" + preview);
            }
            if (code < 200 || code >= 300) {
                throw errorFor(code, text);
            }
            if (text.isEmpty()) {
                return new JSONObject();
            }
            String t = text.trim();
            if (t.startsWith("[")) {
                return new JSONArray(t);
            }
            if (t.startsWith("{")) {
                return new JSONObject(t);
            }
            // Scalar body (RPCs like submit_feedback return bigint/bool): wrap
            // it so callers always receive JSON — otherwise the parse throws,
            // the callback reports failure and the UI never refreshes even
            // though the row was saved on the server.
            try {
                return new JSONObject().put("value", t);
            } catch (Throwable e) {
                return new JSONObject();
            }
        } finally {
            c.disconnect();
        }
    }

    /** Parses "CODE: text" RPC error bodies into an ApiError. */
    public static ApiError errorFor(int httpCode, String body) {
        String message = body == null || body.trim().isEmpty()
                ? ("HTTP " + httpCode) : body.trim();
        String code = null;
        try {
            JSONObject o = new JSONObject(message);
            String m = o.optString("message", o.optString("msg", ""));
            if (!m.isEmpty()) message = m;
        } catch (Throwable ignored) {
        }
        int sep = message.indexOf(':');
        if (sep > 0 && sep <= 24) {
            String prefix = message.substring(0, sep).trim();
            boolean known = prefix.equals(CODE_SIGN_IN_REQUIRED)
                    || prefix.equals(CODE_PREMIUM_REQUIRED) || prefix.equals(CODE_RATE_LIMIT)
                    || prefix.equals(CODE_ALREADY_REDEEMED) || prefix.equals(CODE_CODE_REVOKED)
                    || prefix.equals(CODE_INVALID_CODE) || prefix.equals(CODE_OWN_CODE)
                    || prefix.equals(CODE_ALREADY_USED) || prefix.equals(CODE_TOO_LATE)
                    || prefix.equals(CODE_LIMIT_REACHED);
            if (known) {
                code = prefix;
                message = message.substring(sep + 1).trim();
            }
        }
        message = message.replace("{", "").replace("}", "").replace("\"", "");
        return new ApiError(code, message.isEmpty() ? "Request failed" : message);
    }

    // ---------- async wrappers (callbacks on the main thread) ----------

    public static void rpcAsync(final Context context, final String function,
                                final JSONObject body, final Callback callback) {
        new Thread(() -> {
            try {
                Object result = rpc(function, body, context);
                post(callback, true, result, null);
            } catch (ApiError e) {
                post(callback, false, null, e);
            } catch (Throwable e) {
                post(callback, false, null, new ApiError(null,
                        e.getMessage() == null ? "Request failed" : e.getMessage()));
            }
        }, "aceapi-" + function).start();
    }

    public static void getAsync(final Context context, final String path,
                                final Callback callback) {
        new Thread(() -> {
            try {
                Object result = get(path, context);
                post(callback, true, result, null);
            } catch (ApiError e) {
                post(callback, false, null, e);
            } catch (Throwable e) {
                post(callback, false, null, new ApiError(null,
                        e.getMessage() == null ? "Request failed" : e.getMessage()));
            }
        }, "aceapi-get").start();
    }

    public static void sendAsync(final Context context, final String method, final String url,
                                 final String body, final String extraPrefer,
                                 final Callback callback) {
        new Thread(() -> {
            try {
                Object result = send(method, url, body, extraPrefer, context);
                post(callback, true, result, null);
            } catch (ApiError e) {
                post(callback, false, null, e);
            } catch (Throwable e) {
                post(callback, false, null, new ApiError(null,
                        e.getMessage() == null ? "Request failed" : e.getMessage()));
            }
        }, "aceapi-send").start();
    }

    public static void deleteAsync(final Context context, final String path,
                                   final Callback callback) {
        new Thread(() -> {
            try {
                delete(path, context);
                post(callback, true, new JSONObject(), null);
            } catch (ApiError e) {
                post(callback, false, null, e);
            } catch (Throwable e) {
                post(callback, false, null, new ApiError(null,
                        e.getMessage() == null ? "Request failed" : e.getMessage()));
            }
        }, "aceapi-del").start();
    }

    private static void post(final Callback cb, final boolean ok, final Object result,
                             final ApiError error) {
        if (cb == null) return;
        MAIN.post(() -> cb.done(ok, result, error));
    }

    /** URL-encode a query value. */
    public static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Throwable e) {
            return "";
        }
    }

    private static String readAll(InputStream in) throws Exception {
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                out.append(line);
            }
        }
        return out.toString();
    }
}
