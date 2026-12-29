package com.nusantara.injector.account;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

/** Local session cache. Server entitlement remains authoritative and is refreshed after login/redeem. */
public final class AccountManager {
    private static final String PREFS = "ace_account";
    private static final String K_ONBOARDED = "onboarded";
    private static final String K_GUEST = "guest";
    private static final String K_ACCESS = "access_token";
    private static final String K_REFRESH = "refresh_token";
    private static final String K_PKCE = "pkce_verifier";
    private static final String K_USER = "user_id";
    private static final String K_EMAIL = "email";
    private static final String K_NAME = "display_name";
    private static final String K_PLAN = "plan";
    private static final String K_EXPIRY = "plan_expires_at";
    private static final String K_PREMIUM_SINCE = "premium_since";
    private static final String K_REFERRAL = "referral_code";
    private static final String K_CREATED = "created_at";
    private static final String K_USERNAME = "username";
    // Offline-grace verification (the server stays the authority)
    private static final String K_VER_AT = "ent_verified_at";
    private static final String K_VER_EL = "ent_verified_el";
    private static final String K_ENT_SIG = "ent_sig";
    private static final String K_SEEN = "ent_last_seen";
    private static final String K_MIGRATED = "ent_migrated";

    /** How long Premium keeps working without a successful online check. */
    public static final long OFFLINE_GRACE_MS = 7L * 24 * 60 * 60 * 1000;
    private static final long CLOCK_TOLERANCE_MS = 10L * 60 * 1000;

    private AccountManager() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isOnboarded(Context c) { return p(c).getBoolean(K_ONBOARDED, false); }
    public static void setOnboarded(Context c, boolean value) { p(c).edit().putBoolean(K_ONBOARDED, value).apply(); }
    public static boolean isGuest(Context c) { return p(c).getBoolean(K_GUEST, false); }
    public static boolean isAuthenticated(Context c) { return !p(c).getString(K_ACCESS, "").isEmpty(); }
    /**
     * Premium = the server said premium, the plan has not expired, and the last
     * successful online check is not older than the offline grace period (7
     * days). The cache is signed with a Keystore key and protected against the
     * clock being moved back.
     */
    public static boolean isPremium(Context c) {
        if (c == null) return false;
        return vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
                .isPremiumEffective(c);
    }

    /** Raw stored plan value without entitlement enforcement (used by PremiumEntitlementManager). */
    public static String rawPlan(Context c) { return p(c).getString(K_PLAN, "free"); }
    /** Raw stored plan expiry timestamp without entitlement enforcement. */
    public static long rawExpiry(Context c) { return p(c).getLong(K_EXPIRY, 0L); }
    /** Elapsed realtime captured at last verification in ace_account (0 if none). */
    public static long verifiedElapsed(Context c) { return p(c).getLong(K_VER_EL, -1L); }

    /** Verifies the Keystore HMAC signature over the stored ace_account entitlement tuple. */
    public static boolean hasValidEntitlementSignature(Context c) {
        SharedPreferences sp = p(c);
        long at = sp.getLong(K_VER_AT, 0L);
        if (at == 0L) return true;
        String plan = sp.getString(K_PLAN, "free");
        long expiry = sp.getLong(K_EXPIRY, 0L);
        long el = sp.getLong(K_VER_EL, 0L);
        String expected = EntitlementGuard.sign(ent(sp.getString(K_USER, ""), plan, expiry, at, el));
        return expected.isEmpty() || expected.equals(sp.getString(K_ENT_SIG, ""));
    }

    /** True when the plan says premium but the offline grace ran out or the cache is not trusted. */
    public static boolean needsOnlineRefresh(Context c) {
        SharedPreferences sp = p(c);
        if (!"premium".equals(sp.getString(K_PLAN, "free"))) return false;
        long expiry = sp.getLong(K_EXPIRY, 0L);
        if (expiry != 0L && expiry <= System.currentTimeMillis()) return false;
        return !isPremium(c);
    }

    /** When the plan was last confirmed by the server (0 = never). */
    public static long verifiedAt(Context c) { return p(c).getLong(K_VER_AT, 0L); }

    private static String ent(String user, String plan, long expiry, long at, long el) {
        return user + "|" + plan + "|" + expiry + "|" + at + "|" + el;
    }

    private static boolean entitlementTrusted(Context c, SharedPreferences sp, String plan,
                                              long expiry, long now) {
        long at = sp.getLong(K_VER_AT, 0L);
        long el = sp.getLong(K_VER_EL, 0L);
        if (at == 0L) {
            // Accounts that were already premium before this update: trust the
            // saved plan once, then require a normal server check from now on.
            if (!sp.getBoolean(K_MIGRATED, false)) {
                sp.edit().putBoolean(K_MIGRATED, true).apply();
                stampVerified(sp, sp.getString(K_USER, ""), plan, expiry);
                return true;
            }
            return false;
        }
        String expected = EntitlementGuard.sign(
                ent(sp.getString(K_USER, ""), plan, expiry, at, el));
        if (!expected.isEmpty() && !expected.equals(sp.getString(K_ENT_SIG, ""))) return false;

        long ageWall = now - at;
        if (ageWall < -CLOCK_TOLERANCE_MS) return false;            // clock moved back
        long seen = sp.getLong(K_SEEN, 0L);
        if (now < seen - CLOCK_TOLERANCE_MS) return false;          // clock moved back
        if (now > seen + 60000L) sp.edit().putLong(K_SEEN, now).apply();

        long nowEl = SystemClock.elapsedRealtime();
        long age = ageWall;
        if (nowEl >= el) {                                          // no reboot since the check
            long ageEl = nowEl - el;
            if (Math.abs(ageWall - ageEl) > CLOCK_TOLERANCE_MS) return false;
            age = ageEl;
        }
        return age <= OFFLINE_GRACE_MS;
    }

    private static void stampVerified(SharedPreferences sp, String user, String plan, long expiry) {
        long now = System.currentTimeMillis();
        long el = SystemClock.elapsedRealtime();
        sp.edit().putLong(K_VER_AT, now).putLong(K_VER_EL, el).putLong(K_SEEN, now)
                .putString(K_ENT_SIG, EntitlementGuard.sign(ent(user, plan, expiry, now, el)))
                .apply();
    }

    public static String accessToken(Context c) { return p(c).getString(K_ACCESS, ""); }
    public static String refreshToken(Context c) { return p(c).getString(K_REFRESH, ""); }

    public static void storePkceVerifier(Context c, String verifier) {
        p(c).edit().putString(K_PKCE, verifier == null ? "" : verifier).apply();
    }
    public static String pkceVerifier(Context c) { return p(c).getString(K_PKCE, ""); }
    public static void clearPkceVerifier(Context c) { p(c).edit().remove(K_PKCE).apply(); }

    public static String userId(Context c) { return p(c).getString(K_USER, ""); }
    public static String email(Context c) { return p(c).getString(K_EMAIL, ""); }
    public static String displayName(Context c) { return p(c).getString(K_NAME, "Guest"); }
    public static String plan(Context c) { return isPremium(c) ? "premium" : "free"; }
    public static long expiry(Context c) { return p(c).getLong(K_EXPIRY, 0L); }

    /** ISO timestamp of when premium started (0 = unknown). */
    public static long premiumSince(Context c) { return p(c).getLong(K_PREMIUM_SINCE, 0L); }
    /** The user's referral code from the profile (""). */
    public static String referralCode(Context c) { return p(c).getString(K_REFERRAL, ""); }
    /** ISO timestamp of account creation (0 = unknown). */
    public static long createdAt(Context c) { return p(c).getLong(K_CREATED, 0L); }
    /** Public community username (falls back to the Google display name). */
    public static String username(Context c) {
        String u = p(c).getString(K_USERNAME, "");
        return u.isEmpty() ? displayName(c) : u;
    }
    public static void setUsername(Context c, String name) {
        p(c).edit().putString(K_USERNAME, name == null ? "" : name).apply();
    }

    public static void setGuest(Context c) {
        p(c).edit().clear().putBoolean(K_ONBOARDED, true).putBoolean(K_GUEST, true)
                .putString(K_NAME, "Guest").putString(K_PLAN, "free").apply();
        try {
            vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
                    .clearOnLogoutOrAccountSwitch(c);
        } catch (Throwable ignored) {
        }
    }

    public static void saveSession(Context c, String access, String refresh, String user,
                                   String mail, String name) {
        SharedPreferences sp = p(c);
        boolean sameUser = user != null && !user.isEmpty() && user.equals(sp.getString(K_USER, ""));
        SharedPreferences.Editor e = sp.edit().putBoolean(K_ONBOARDED, true).putBoolean(K_GUEST, false)
                .putString(K_ACCESS, access == null ? "" : access)
                .putString(K_REFRESH, refresh == null ? "" : refresh)
                .putString(K_USER, user == null ? "" : user)
                .putString(K_EMAIL, mail == null ? "" : mail)
                .putString(K_NAME, name == null || name.isEmpty() ? "Account" : name);
        if (!sameUser) {
            // different (or first) user: start from free until the server confirms
            e.putString(K_PLAN, "free").putLong(K_EXPIRY, 0L)
                    .remove(K_VER_AT).remove(K_VER_EL).remove(K_ENT_SIG);
        }
        e.apply();
        if (!sameUser) {
            try {
                vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
                        .clearOnLogoutOrAccountSwitch(c);
            } catch (Throwable ignored) {
            }
        }
    }

    /** Called only with plan data the SERVER just returned; it also restarts the offline grace. */
    public static void setEntitlement(Context c, String plan, long expiry) {
        setEntitlementFromServer(c, plan, expiry, System.currentTimeMillis(), true);
    }

    /** Stores server-verified entitlement with authoritative server timestamp and premium_enabled flag. */
    public static void setEntitlementFromServer(Context c, String plan, long expiry,
                                                long serverNowMs, boolean premiumEnabled) {
        String pl = plan == null ? "free" : plan;
        SharedPreferences sp = p(c);
        sp.edit().putString(K_PLAN, pl).putLong(K_EXPIRY, expiry).apply();
        if ("premium".equals(pl)) {
            stampVerified(sp, sp.getString(K_USER, ""), pl, expiry);
        } else {
            sp.edit().remove(K_VER_AT).remove(K_VER_EL).remove(K_ENT_SIG).apply();
        }
        vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
                .recordServerEntitlement(c, pl, expiry, serverNowMs, premiumEnabled,
                        SystemClock.elapsedRealtime());
    }

    /** Stores profile extras loaded from the server (premium_since, referral, created). */
    public static void setProfileExtras(Context c, long premiumSince, String referral,
                                        long createdAt, String username) {
        p(c).edit().putLong(K_PREMIUM_SINCE, premiumSince)
                .putString(K_REFERRAL, referral == null ? "" : referral)
                .putLong(K_CREATED, createdAt)
                .putString(K_USERNAME, username == null ? "" : username).apply();
    }

    /** Renames the signed-in profile display name (also used as community username seed). */
    public static void setDisplayName(Context c, String name) {
        p(c).edit().putString(K_NAME, name == null || name.isEmpty() ? "Account" : name).apply();
    }

    public static void logout(Context c) {
        try {
            com.nusantara.injector.util.FeatureStats.track("sign_out");
        } catch (Throwable ignored) {
        }
        boolean onboarded = isOnboarded(c);
        p(c).edit().clear().putBoolean(K_ONBOARDED, onboarded).apply();
        try {
            vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
                    .clearOnLogoutOrAccountSwitch(c);
        } catch (Throwable ignored) {
        }
    }
}
