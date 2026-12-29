package com.nusantara.injector.account;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import com.nusantara.injector.util.StatsReporter;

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
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/** Small REST client so the app does not need a second Supabase SDK dependency. */
public final class SupabaseAccountClient {
    public interface Callback { void done(boolean ok, String message); }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String BASE = StatsReporter.SUPABASE_URL;
    private static final String KEY = StatsReporter.SUPABASE_KEY;
    private static final String REDIRECT = "aceinjector://auth/callback";

    private SupabaseAccountClient() {}

    /**
     * Builds the Google authorize URL. A PKCE verifier is generated and stored so
     * the callback can be completed with whichever flow the Supabase project uses:
     * implicit (token in #fragment) or PKCE (?code= query parameter).
     */
    public static String googleAuthorizeUrl(Context context) {
        String verifier = randomVerifier();
        AccountManager.storePkceVerifier(context, verifier);
        return BASE + "/auth/v1/authorize?provider=google"
                + "&code_challenge=" + sha256Base64Url(verifier)
                + "&code_challenge_method=S256"
                + "&redirect_to=" + Uri.encode(REDIRECT);
    }

    public static void completeOAuth(Context context, Uri callbackUri, Callback callback) {
        new Thread(() -> {
            try {
                String fragment = callbackUri.getFragment();
                Uri fragmentValues = fragment == null ? null
                        : Uri.parse("https://callback.local/?" + fragment);
                String access = fragmentValues == null ? null
                        : fragmentValues.getQueryParameter("access_token");
                String refresh = fragmentValues == null ? null
                        : fragmentValues.getQueryParameter("refresh_token");

                if (access == null || access.isEmpty()) {
                    // PKCE flow: exchange the auth code for a session
                    String code = callbackUri.getQueryParameter("code");
                    if (code == null || code.isEmpty()) throw new Exception("Google sign-in was cancelled");
                    String verifier = AccountManager.pkceVerifier(context);
                    if (verifier == null || verifier.isEmpty()) throw new Exception("Google sign-in was cancelled");
                    JSONObject body = new JSONObject()
                            .put("auth_code", code)
                            .put("code_verifier", verifier);
                    HttpURLConnection c = open(BASE + "/auth/v1/token?grant_type=pkce", null, "POST");
                    c.setDoOutput(true);
                    writeBody(c, body.toString());
                    JSONObject session = new JSONObject(read(c));
                    AccountManager.clearPkceVerifier(context);
                    access = session.optString("access_token", "");
                    refresh = session.optString("refresh_token", "");
                    if (access.isEmpty()) throw new Exception("No session returned");
                    JSONObject user = session.optJSONObject("user");
                    if (user == null) user = fetchUser(access);
                    saveSessionFromUser(context, access, refresh, user);
                } else {
                    JSONObject user = fetchUser(access);
                    saveSessionFromUser(context, access, refresh, user);
                }
                finish(callback, true, "Signed in");
                com.nusantara.injector.util.FeatureStats.track("sign_in");
                loadProfile(context, null);
            } catch (Throwable e) { finish(callback, false, messageFor(e)); }
        }).start();
    }

    private static JSONObject fetchUser(String access) throws Exception {
        HttpURLConnection c = open(BASE + "/auth/v1/user", access, "GET");
        return new JSONObject(read(c));
    }

    private static void saveSessionFromUser(Context context, String access, String refresh,
                                            JSONObject user) throws Exception {
        JSONObject meta = user.optJSONObject("user_metadata");
        String name = meta == null ? "Account" : meta.optString("full_name", meta.optString("name", "Account"));
        AccountManager.saveSession(context, access, refresh, user.optString("id", ""),
                user.optString("email", ""), name);
    }

    /**
     * Refreshes the session when the stored access token is missing or about to
     * expire. Supabase access tokens last about an hour; without this every
     * authenticated call would start failing until the user signs in again.
     */
    public static synchronized boolean ensureFreshSession(Context context) {
        try {
            String access = AccountManager.accessToken(context);
            if (jwtExpiresInSeconds(access) > 120) return true;
            String refresh = AccountManager.refreshToken(context);
            if (refresh == null || refresh.isEmpty()) return !access.isEmpty();
            JSONObject body = new JSONObject().put("refresh_token", refresh);
            HttpURLConnection c = open(BASE + "/auth/v1/token?grant_type=refresh_token", null, "POST");
            c.setDoOutput(true);
            writeBody(c, body.toString());
            JSONObject session = new JSONObject(read(c));
            String newAccess = session.optString("access_token", "");
            String newRefresh = session.optString("refresh_token", refresh);
            if (newAccess.isEmpty()) return !access.isEmpty();
            JSONObject user = session.optJSONObject("user");
            if (user == null) user = fetchUser(newAccess);
            saveSessionFromUser(context, newAccess, newRefresh, user);
            return true;
        } catch (Throwable e) {
            return !AccountManager.accessToken(context).isEmpty();
        }
    }

    public static void loadProfile(Context context, Callback callback) {
        new Thread(() -> {
            try {
                ensureFreshSession(context);
                String token = AccountManager.accessToken(context);
                HttpURLConnection c = open(BASE + "/rest/v1/profiles?id=eq."
                        + URLEncoder.encode(AccountManager.userId(context), "UTF-8")
                        + "&select=display_name,email,plan,plan_expires_at,premium_since,"
                        + "referral_code,created_at", token, "GET");
                long serverNowMs = c.getDate();
                if (serverNowMs <= 0L) serverNowMs = System.currentTimeMillis();
                String body = read(c);
                JSONArray rows = new JSONArray(body);
                if (rows.length() > 0) {
                    JSONObject row = rows.getJSONObject(0);
                    long expiry = 0L;
                    String expiryText = row.optString("plan_expires_at", "");
                    if (!expiryText.isEmpty() && !"null".equals(expiryText)) {
                        expiry = parseTimestamp(expiryText);
                    }
                    boolean serverFlag = context.getSharedPreferences(
                            vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences.PREFS_NAME,
                            Context.MODE_PRIVATE
                    ).getBoolean(
                            vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager.KEY_PREMIUM_ENABLED_SERVER,
                            true
                    );
                    AccountManager.setEntitlementFromServer(context, row.optString("plan", "free"), expiry, serverNowMs, serverFlag);
                    String name = row.optString("display_name", "");
                    if (!name.isEmpty()) AccountManager.setDisplayName(context, name);
                    AccountManager.setProfileExtras(context,
                            parseTimestamp(row.optString("premium_since", "")),
                            row.optString("referral_code", ""),
                            parseTimestamp(row.optString("created_at", "")),
                            name);
                    try {
                        long created = parseTimestamp(row.optString("created_at", ""));
                        android.content.SharedPreferences fp = context.getSharedPreferences(
                                "ace_features", Context.MODE_PRIVATE);
                        if (created > 0 && System.currentTimeMillis() - created < 10L * 60 * 1000
                                && !fp.getBoolean("account_created_tracked", false)) {
                            fp.edit().putBoolean("account_created_tracked", true).apply();
                            com.nusantara.injector.util.FeatureStats.track("account_created");
                        }
                    } catch (Throwable ignored) {
                    }
                }
                finish(callback, true, "Profile refreshed");
            } catch (Throwable e) { finish(callback, false, e.getMessage()); }
        }).start();
    }

    /**
     * Polar subscription support: re-reads only the plan state for the
     * signed-in user and updates the local entitlement. The plan itself is
     * changed server-side (Polar webhook / redeem RPC); the app never writes it.
     * Runs on a background thread; callback fires on the main thread.
     */
    public static void refreshPlan(Context context, Callback callback) {
        new Thread(() -> {
            try {
                if (AccountManager.accessToken(context).isEmpty()) {
                    finish(callback, false, "Not signed in");
                    return;
                }
                ensureFreshSession(context);
                String token = AccountManager.accessToken(context);
                HttpURLConnection c = open(BASE + "/rest/v1/profiles?id=eq."
                        + URLEncoder.encode(AccountManager.userId(context), "UTF-8")
                        + "&select=plan,plan_expires_at", token, "GET");
                long serverNowMs = c.getDate();
                if (serverNowMs <= 0L) serverNowMs = System.currentTimeMillis();
                String body = read(c);
                JSONArray rows = new JSONArray(body);
                if (rows.length() > 0) {
                    JSONObject row = rows.getJSONObject(0);
                    long expiry = 0L;
                    String expiryText = row.optString("plan_expires_at", "");
                    if (!expiryText.isEmpty() && !"null".equals(expiryText)) {
                        expiry = parseTimestamp(expiryText);
                    }
                    boolean serverFlag = context.getSharedPreferences(
                            vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences.PREFS_NAME,
                            Context.MODE_PRIVATE
                    ).getBoolean(
                            vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager.KEY_PREMIUM_ENABLED_SERVER,
                            true
                    );
                    AccountManager.setEntitlementFromServer(context, row.optString("plan", "free"), expiry, serverNowMs, serverFlag);
                }
                finish(callback, true, "Plan refreshed");
            } catch (Throwable e) {
                finish(callback, false, messageFor(e));
            }
        }).start();
    }

    public static void redeem(Context context, String code, Callback callback) {
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                ensureFreshSession(context);
                String body = new JSONObject().put("input_code", code).toString();
                c = open(BASE + "/rest/v1/rpc/redeem_premium_code", AccountManager.accessToken(context), "POST");
                c.setDoOutput(true);
                writeBody(c, body);
                long serverNowMs = c.getDate();
                if (serverNowMs <= 0L) serverNowMs = System.currentTimeMillis();
                String response = read(c);
                JSONObject result = new JSONObject(response);
                String expiry = result.optString("expires_at", "");
                long expiryMs = 0L;
                if (!expiry.isEmpty() && !"null".equals(expiry)) {
                    expiryMs = parseTimestamp(expiry);
                }
                AccountManager.setEntitlementFromServer(context, "premium", expiryMs, serverNowMs, true);
                finish(callback, true, "Premium activated");
                com.nusantara.injector.util.FeatureStats.track("code_redeem_ok");
            } catch (Throwable e) {
                com.nusantara.injector.util.FeatureStats.trackError("code_redeem_fail", e.getMessage());
                finish(callback, false, messageFor(e));
            }
            finally { if (c != null) c.disconnect(); }
        }).start();
    }

    private static void writeBody(HttpURLConnection c, String body) throws Exception {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream out = c.getOutputStream()) { out.write(bytes); }
    }

    private static HttpURLConnection open(String url, String token, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(12000);
        c.setReadTimeout(12000);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Authorization", "Bearer " + (token == null || token.isEmpty() ? KEY : token));
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        return c;
    }

    private static String read(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        if (in == null) throw new Exception("HTTP " + code);
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line; while ((line = r.readLine()) != null) out.append(line);
        }
        if (code < 200 || code >= 300) throw new Exception(out.length() == 0 ? "HTTP " + code : out.toString());
        return out.toString();
    }

    private static void finish(Callback cb, boolean ok, String msg) {
        if (cb != null) MAIN.post(() -> cb.done(ok, msg == null ? "" : msg));
    }
    private static String messageFor(Throwable e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? "Request failed" : m.replace("{", "").replace("}", "");
    }

    private static String randomVerifier() {
        SecureRandom random = new SecureRandom();
        byte[] bytes = new byte[48];
        random.nextBytes(bytes);
        return Base64.encodeToString(bytes,
                Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }

    private static String sha256Base64Url(String verifier) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.encodeToString(hash,
                    Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        } catch (Throwable e) {
            return "";
        }
    }

    /** Seconds until the JWT access token expires, or -1 when it cannot be parsed. */
    private static long jwtExpiresInSeconds(String token) {
        if (token == null || token.isEmpty()) return -1L;
        try {
            String[] parts = token.split("\\.");
            if (parts.length < 2) return -1L;
            byte[] payload = Base64.decode(parts[1],
                    Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
            JSONObject claims = new JSONObject(new String(payload, StandardCharsets.UTF_8));
            long exp = claims.optLong("exp", 0L);
            if (exp <= 0L) return -1L;
            return exp - System.currentTimeMillis() / 1000L;
        } catch (Throwable e) {
            return -1L;
        }
    }

    public static long parseTimestampPublic(String value) {
        return parseTimestamp(value);
    }

    private static long parseTimestamp(String value) {
        String v = value == null ? "" : value.trim();
        String[] formats = {"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'"};
        for (String format : formats) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(format, Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                java.util.Date d = f.parse(v);
                if (d != null) return d.getTime();
            } catch (Throwable ignored) { }
        }
        return 0L;
    }
}
