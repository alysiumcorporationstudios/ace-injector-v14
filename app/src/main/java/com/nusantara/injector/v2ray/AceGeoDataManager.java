package com.nusantara.injector.v2ray;

import android.content.Context;
import android.content.SharedPreferences;

import com.v2ray.ang.handler.SettingsManager;
import com.v2ray.ang.util.LogUtil;
import com.v2ray.ang.util.Utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig;

/**
 * ACE: geo data file management for the copied v2rayNG runtime.
 *
 * The Xray core resolves "geoip:xx" / "geosite:xx" routing rules against
 * geoip.dat / geosite.dat in the app assets dir
 * ({@code /data/user/0/<pkg>/app_assets/} — the path the core is given via
 * Libv2ray.initCoreEnv by the copied CoreNativeManager). Without them a
 * config using those rules fails with
 * "illegal ip rule: geoip:private > failed to open geoip.dat ...".
 *
 * The two files (+ the small geoip-only-cn-private.dat the core bridge aar
 * already ships) are bundled in the APK assets (provenance + SHA-256:
 * third_party/v2rayng/README.md). This manager copies them to the app assets
 * dir on first start and on every app update (version-gated), and answers
 * whether a given config JSON needs them.
 *
 * App-side asset plumbing only — no tunnel/core logic is implemented here;
 * the first-start copy itself reuses the copied upstream routine
 * (SettingsManager.initAssets), which is exactly what upstream v2rayNG runs
 * at startup for the same files.
 */
public final class AceGeoDataManager {

    /** Marker pref: last app version for which the geo files were (re)copied. */
    private static final String PREF_GEO_ASSETS_VERSION = "ace_geo_assets_version";

    private AceGeoDataManager() {
    }

    /**
     * First start / app update: copy the bundled geo files to the app assets
     * dir the core reads. Idempotent; safe to call from every process.
     */
    public static synchronized void ensureOnAppStart(Context context) {
        try {
            final Context ctx = context.getApplicationContext();
            final SharedPreferences prefs = prefs(ctx);
            final int lastVersion = prefs.getInt(PREF_GEO_ASSETS_VERSION, 0);
            final boolean updated = lastVersion != BuildConfig.VERSION_CODE;

            // First start: let the copied upstream routine copy every bundled
            // geo file that is missing (upstream behaviour at app startup).
            SettingsManager.INSTANCE.initAssets(ctx, ctx.getAssets());

            // App update: overwrite, so new data ships with new app versions.
            if (updated) {
                for (String name : new String[]{
                        "geoip.dat", "geosite.dat", "geoip-only-cn-private.dat"}) {
                    copyBundled(ctx, name, true);
                }
                prefs.edit().putInt(PREF_GEO_ASSETS_VERSION, BuildConfig.VERSION_CODE).apply();
                LogUtil.INSTANCE.i(com.v2ray.ang.AppConfig.TAG,
                        "ACE geo assets ready (version " + BuildConfig.VERSION_CODE + ")");
            }
        } catch (Throwable t) {
            // Never block startup on asset plumbing.
            LogUtil.INSTANCE.e(com.v2ray.ang.AppConfig.TAG, "ACE geo asset init failed", t);
        }
    }

    /** True when both geoip.dat and geosite.dat exist in the core's asset dir. */
    public static boolean hasGeoDataFiles(Context context) {
        try {
            File dir = new File(Utils.INSTANCE.userAssetPath(context.getApplicationContext()));
            return new File(dir, "geoip.dat").isFile()
                    && new File(dir, "geosite.dat").isFile();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * True when the config JSON references geo rules ("geoip:" / "geosite:")
     * that the core resolves through the .dat files. Plain string scan on
     * purpose: rule values are quoted strings in the JSON and never contain
     * credentials.
     */
    public static boolean configNeedsGeoFiles(String runtimeJson) {
        return runtimeJson != null
                && (runtimeJson.contains("geoip:") || runtimeJson.contains("geosite:"));
    }

    /**
     * Start-time guard (ACE): make sure the geo files the config needs are in
     * place. Returns null when everything is fine, otherwise the user-facing
     * failure text ("Missing geoip.dat - tap to fix") — shown instead of a
     * raw Xray "failed to open geoip.dat" error.
     */
    public static String precheckForConfig(Context context, String runtimeJson) {
        if (!configNeedsGeoFiles(runtimeJson)) {
            return null;
        }
        // Best effort copy now (covers a cleared data dir between app starts).
        try {
            SettingsManager.INSTANCE.initAssets(context.getApplicationContext(),
                    context.getApplicationContext().getAssets());
            copyBundled(context, "geoip.dat", false);
            copyBundled(context, "geosite.dat", false);
        } catch (Throwable ignored) {
        }
        if (!hasGeoDataFiles(context)) {
            return "Missing geoip.dat - tap to fix";
        }
        return null;
    }

    /** Copies one bundled APK asset into the core's asset dir. */
    private static void copyBundled(Context context, String name, boolean force)
            throws Exception {
        final Context ctx = context.getApplicationContext();
        File target = new File(Utils.INSTANCE.userAssetPath(ctx), name);
        if (!force && target.isFile() && target.length() > 0) {
            return;
        }
        // Check the asset actually ships in the APK before opening it.
        String[] listed = ctx.getAssets().list("");
        boolean ships = false;
        if (listed != null) {
            for (String a : listed) {
                if (name.equals(a)) {
                    ships = true;
                    break;
                }
            }
        }
        if (!ships) {
            return;
        }
        File tmp = new File(target.getParentFile(), name + ".ace-tmp");
        try (InputStream in = ctx.getAssets().open(name);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
        if (!tmp.renameTo(target)) {
            // Fall back to a direct write when the rename cannot replace.
            try (InputStream in = ctx.getAssets().open(name);
                 OutputStream out = new FileOutputStream(target)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
            tmp.delete();
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("ace_features", Context.MODE_PRIVATE);
    }
}
