package com.nusantara.injector.v2ray;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.VpnService;
import android.os.Build;

import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.CountDownLatch;

import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.ConnectionStatus;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.injector.util.TrafficMonitor;
import com.nusantara.mdevz.util.securepreferences.SecurePreferences;
import com.v2ray.ang.AppConfig;
import com.v2ray.ang.core.CoreNativeManager;
import com.v2ray.ang.core.CoreServiceManager;
import com.v2ray.ang.core.LauncherManager;
import com.v2ray.ang.dto.entities.ProfileItem;
import com.v2ray.ang.enums.EConfigType;
import com.v2ray.ang.handler.MmkvManager;
import com.v2ray.ang.handler.SettingsManager;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig;

/**
 * ACE: THIN ADAPTER between Ace Injector and the copied v2rayNG 2.4.4 runtime
 * (third_party/v2rayng/ — see README there for tag, commit, SHA-256 and
 * licences). Everything here only translates between our app and upstream
 * code; the VpnService, tun2socks (hev-socks5-tunnel), core launcher, config
 * pipeline and link parsers are the copied upstream implementations.
 *
 * Responsibilities:
 *  - one-time init of the upstream storage/settings layer (MMKV) per process;
 *  - publish our editor's runtime Xray JSON as a v2rayNG "custom config"
 *    profile (run as-is by the upstream custom-config path) and start/stop
 *    the upstream service;
 *  - map upstream state broadcasts onto SkStatus so the app-wide mechanisms
 *    (kill switch, free-time meter, usage recorder, auto-reconnect, UI)
 *    keep working unchanged;
 *  - map OUR split-tunneling / DNS preferences onto the upstream settings
 *    keys consumed by the copied CoreVpnService / CoreConfigManager;
 *  - expose a config test (upstream measureOutboundDelay) for the editor.
 *
 * Security: never logs passwords, UUIDs or full configs; error text goes
 * through SkStatus which redacts credentials when redaction is enabled.
 */
public final class AceV2RayBridge {

    /** Port the copied runtime expects the SOCKS inbound on (hev tunnel upstream). */
    public static final int SOCKS_PORT = 10808;
    /** Local HTTP inbound port handed to the runtime config (proxy sharing). */
    public static final int HTTP_PORT = 10809;

    private static final String ACE_PROFILE_GUID = "ace-active-v2ray-profile";

    private static final AtomicReference<CountDownLatch> startLatchRef =
            new AtomicReference<>(new CountDownLatch(1));
    private static final AtomicBoolean startSucceeded = new AtomicBoolean(false);
    /** True between start() publishing a profile and the core's started/failed message. */
    private static final AtomicBoolean startingNow = new AtomicBoolean(false);
    private static volatile String lastStartFailure = null;
    /** Name of the profile being started (notification + log texts, no credentials). */
    private static volatile String activeRemarks = "V2Ray profile";
    /** "<protocol>/<transport>" summary of the running outbound, e.g. "vmess/ws+tls". */
    private static volatile String activeTransport = "";
    private static boolean initialized = false;
    private static volatile Context appContext = null;

    // ACE: connectivity-probe state ("Connected" only after the 204 probe).
    private static final int PROBE_PENDING = 0, PROBE_OK = 1, PROBE_NO_INTERNET = 2;
    private static final java.util.concurrent.atomic.AtomicInteger probeGeneration =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static volatile int probeState = PROBE_PENDING;
    private static volatile String noInternetReason = null;
    private static volatile AceCoreLogPipe coreLogPipe = null;
    /** True when the "Failed: ..." line was already logged for this attempt. */
    private static volatile boolean failureLogged = false;

    private AceV2RayBridge() {
    }

    // ------------------------------------------------------------------
    // Init (call from MainApp.onCreate — runs in every process)
    // ------------------------------------------------------------------

    public static synchronized void init(Context app) {
        final Context ctx = app.getApplicationContext();
        appContext = ctx;
        // ACE: upstream init — MMKV storage + default settings. Idempotent.
        MmkvManager.INSTANCE.initialize(ctx);
        SettingsManager.INSTANCE.initApp(ctx);

        // ACE: geo data files (geoip.dat / geosite.dat) — copy the bundled
        // copies to the core's asset dir on first start / app update.
        try {
            AceGeoDataManager.ensureOnAppStart(ctx);
        } catch (Throwable ignored) {
        }

        if (initialized) return;
        initialized = true;

        final BroadcastReceiver state = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                handleCoreMessage(context, intent);
            }
        };
        final IntentFilter filter = new IntentFilter(AppConfig.BROADCAST_ACTION_ACTIVITY);
        if (Build.VERSION.SDK_INT >= 33) {
            ctx.registerReceiver(state, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            ctx.registerReceiver(state, filter);
        }
    }

    // ------------------------------------------------------------------
    // Start / stop
    // ------------------------------------------------------------------

    /**
     * Starts the copied v2rayNG VPN service with the given runtime Xray JSON
     * (placeholders already replaced by V2RayConfigBuilder.buildRuntime).
     * Blocks until the core reports started/failed (up to {@code timeoutMs}).
     *
     * @return true when the core started, false otherwise (reason via
     *         {@link #lastStartFailure()}).
     */
    public static boolean start(Context context, String runtimeJson, String remarks, long timeoutMs) {
        if (Build.VERSION.SDK_INT < 24) {
            lastStartFailure = "V2Ray needs Android 7.0 (API 24) or newer";
            return false;
        }
        if (runtimeJson == null || runtimeJson.trim().isEmpty()) {
            lastStartFailure = "empty V2Ray configuration";
            return false;
        }

        // ACE: fail fast (no 20 s hang) when the VPN permission is missing.
        // The upstream UI always runs VpnService.prepare() before starting the
        // service; our tunnel thread cannot show the dialog, so require it here
        // (LaunchVpn requests it before this code runs).
        try {
            if (VpnService.prepare(context.getApplicationContext()) != null) {
                lastStartFailure = "VPN permission not granted — press Connect and approve the dialog";
                return false;
            }
        } catch (Exception ignored) {
            // No VPN support on this device: let the copied service report it.
        }

        // ACE: a core that is still up (quick reconnect / profile switch) must be
        // fully stopped first, otherwise its late "stopped" broadcast would release
        // the NEW start's latch as a failure and wipe the profile we just published.
        if (isRunning()) {
            stop(context);
            long until = System.currentTimeMillis() + 5000;
            try {
                while (isRunning() && System.currentTimeMillis() < until) {
                    Thread.sleep(100);
                }
                Thread.sleep(400); // let the old core's final broadcast arrive
            } catch (InterruptedException e) {
                lastStartFailure = "interrupted while stopping the previous V2Ray session";
                Thread.currentThread().interrupt();
                return false;
            }
        }

        activeRemarks = (remarks == null || remarks.trim().isEmpty())
                ? "V2Ray profile" : remarks.trim();
        activeTransport = summarizeTransport(runtimeJson);

        // Reset the wait state for this attempt.
        startSucceeded.set(false);
        lastStartFailure = null;
        failureLogged = false;
        probeState = PROBE_PENDING;
        noInternetReason = null;
        stopCoreLogPipe();
        probeGeneration.incrementAndGet();
        final CountDownLatch latch = new CountDownLatch(1);
        startLatchRef.set(latch);
        startingNow.set(true);

        // ACE: geo routing rules ("geoip:..." / "geosite:...") need the geo
        // .dat files in the core's asset dir. Missing files used to surface
        // as a raw Xray error ("illegal ip rule: geoip:private > failed to
        // open geoip.dat") — fail fast with the user-facing text instead.
        String geoProblem = AceGeoDataManager.precheckForConfig(context, runtimeJson);
        if (geoProblem != null) {
            lastStartFailure = geoProblem;
            startingNow.set(false);
            return false;
        }

        // ACE: point the core's error log at a file we can tail (loglevel
        // stays as authored — "warning" by default) so core-side failures
        // become visible in the app log screen.
        runtimeJson = withCoreErrorLogFile(context, runtimeJson);

        try {
            // One VPN at a time: our own (SSH/HTTP) VPN service must not be up.
            stopOwnVpnService(context);

            // Publish the profile into the upstream MMKV storage as a
            // "custom config" profile — upstream runs this JSON as-is.
            ProfileItem item = ProfileItem.Companion.create(EConfigType.CUSTOM);
            item.setRemarks(remarks == null || remarks.trim().isEmpty() ? "V2Ray profile" : remarks);
            item.setSubscriptionId("");
            final String guid = MmkvManager.INSTANCE.encodeServerConfig(ACE_PROFILE_GUID, item);
            MmkvManager.INSTANCE.encodeServerRaw(guid, runtimeJson);
            MmkvManager.INSTANCE.setSelectServer(guid);

            seedAceSettings(context);

            // ACE: upstream launcher — picks VPN mode (default) and starts the
            // copied CoreVpnService in the :daemon process (foreground +
            // notification + TUN + hev-socks5-tunnel + Xray core).
            LauncherManager.INSTANCE.startService(context, guid);
        } catch (Throwable e) {
            // Throwable (not Exception): on a 32-bit device the copied core's
            // native library (arm64-v8a only) fails to load with an
            // UnsatisfiedLinkError, which must become a friendly message too.
            lastStartFailure = friendly(e instanceof Exception ? (Exception) e
                    : new Exception(e.getClass().getSimpleName()
                        + (e.getMessage() != null ? (": " + e.getMessage()) : "")));
            if (e instanceof UnsatisfiedLinkError) {
                lastStartFailure = "the V2Ray core ships for arm64-v8a devices only";
            }
            startingNow.set(false);
            return false;
        }

        try {
            // ACE: watchdog — the service must report started within the budget.
            // On timeout stop it so no half-started core/VPN stays up.
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                lastStartFailure = "the V2Ray service did not report started within "
                        + (timeoutMs / 1000) + " s";
                startingNow.set(false);
                try {
                    LauncherManager.INSTANCE.stopService(context.getApplicationContext());
                } catch (Exception ignored) {
                }
                return false;
            }
        } catch (InterruptedException e) {
            startingNow.set(false);
            lastStartFailure = "interrupted while starting the V2Ray service";
            Thread.currentThread().interrupt();
            return false;
        }
        return startSucceeded.get();
    }

    /** Stops the copied v2rayNG service (async; state broadcast follows). */
    public static void stop(Context context) {
        startingNow.set(false); // a deliberate stop: its broadcast must be handled normally
        try {
            LauncherManager.INSTANCE.stopService(context.getApplicationContext());
        } catch (Exception ignored) {
        }
    }

    /**
     * ACE: removes the runtime config this bridge published into the copied
     * runtime's MMKV store. The config may live in memory + MMKV only while
     * the core runs (server-delivered configs must never persist); the
     * reconnect copy stays in the app's Keystore-encrypted profile store.
     */
    private static void wipePublishedProfile() {
        try {
            MmkvManager.INSTANCE.removeServer(ACE_PROFILE_GUID);
        } catch (Throwable ignored) {
        }
    }

    /** True when the copied core is running. */
    public static boolean isRunning() {
        try {
            return CoreServiceManager.INSTANCE.isRunning();
        } catch (Throwable t) {
            // The core controller touches native libraries; if they are not
            // loaded in this process the answer is simply "not running".
            return false;
        }
    }

    public static String lastStartFailure() {
        return lastStartFailure;
    }

    /**
     * Editor "Test" path: asks the copied core to load the config and measure
     * a real request through the outbound. Throws with a redacted core error.
     */
    public static long testConfig(String runtimeJson) throws Exception {
        try {
            return CoreNativeManager.INSTANCE.measureOutboundDelay(
                    runtimeJson, AppConfig.DELAY_TEST_URL);
        } catch (UnsatisfiedLinkError e) {
            throw new Exception("the V2Ray core ships for arm64-v8a devices only");
        }
    }

    // ------------------------------------------------------------------
    // Settings mapping (our prefs -> upstream MMKV settings)
    // ------------------------------------------------------------------

    /**
     * ACE hook: maps our split tunneling, DNS choice and data-counter switch
     * onto the upstream settings keys. Marked, no copied logic is changed.
     */
    private static void seedAceSettings(Context context) {
        try {
            // Data usage counters: let the upstream custom-config path inject
            // the stats/policy block so per-outbound counters exist.
            MmkvManager.INSTANCE.encodeSettings(AppConfig.PREF_SPEED_ENABLED, true);

            // Split tunneling (ACE): our filter prefs -> upstream per-app proxy.
            // SplitTunnelActivity stores these in the SecurePreferences file
            // (the same store the tunnel reads them back from).
            SecurePreferences prefs = new Settings(context).getPrefsPrivate();
            boolean filterEnabled = prefs.getBoolean(Settings.FILTER_APPS, false);
            boolean bypassMode = prefs.getBoolean(Settings.FILTER_BYPASS_MODE, false);
            String appsList = "";
            try {
                appsList = prefs.getString(Settings.FILTER_APPS_LIST, "");
            } catch (ClassCastException legacySet) {
                try {
                    Set<String> legacy = prefs.getStringSet(Settings.FILTER_APPS_LIST, null);
                    if (legacy != null && !legacy.isEmpty()) {
                        StringBuilder sb = new StringBuilder();
                        for (String pkg : legacy) {
                            if (pkg == null || pkg.trim().isEmpty()) continue;
                            if (sb.length() > 0) sb.append('\n');
                            sb.append(pkg.trim());
                        }
                        appsList = sb.toString();
                    }
                    prefs.edit().putString(Settings.FILTER_APPS_LIST, appsList).apply();
                } catch (Throwable ignored) {
                    appsList = "";
                }
            }
            MmkvManager.INSTANCE.encodeSettings(AppConfig.PREF_PER_APP_PROXY, filterEnabled);
            MmkvManager.INSTANCE.encodeSettings(AppConfig.PREF_BYPASS_APPS, bypassMode);
            Set<String> set = new HashSet<>();
            if (appsList != null) {
                for (String pkg : appsList.split("\n")) {
                    if (pkg != null && !pkg.trim().isEmpty()) set.add(pkg.trim());
                }
            }
            MmkvManager.INSTANCE.encodeSettings(AppConfig.PREF_PER_APP_PROXY_SET, set);

            // DNS choice (ACE): our resolvers -> upstream VPN DNS (pure IPs only).
            // Compose writes DNS into default prefs; older/cloud paths may still
            // keep a copy in SecurePreferences. Read both so Speed Boost fallback
            // never overrides a user-configured resolver.
            Settings aceSettings = new Settings(context);
            SharedPreferences defaultPrefs = android.preference.PreferenceManager
                    .getDefaultSharedPreferences(context);
            String dns1 = firstConfiguredDns(
                    prefs.getString(Settings.DNSRESOLVER_KEY1, ""),
                    defaultPrefs.getString(Settings.DNSRESOLVER_KEY1, ""));
            String dns2 = firstConfiguredDns(
                    prefs.getString(Settings.DNSRESOLVER_KEY2, ""),
                    defaultPrefs.getString(Settings.DNSRESOLVER_KEY2, ""));
            StringBuilder dns = new StringBuilder();
            if (isIp(dns1)) dns.append(dns1.trim());
            if (isIp(dns2)) {
                if (dns.length() > 0) dns.append(',');
                dns.append(dns2.trim());
            }
            boolean speedBoost = aceSettings.isSpeedBoostEnabled();
            if (dns.length() > 0) {
                MmkvManager.INSTANCE.encodeSettings(AppConfig.PREF_VPN_DNS, dns.toString());
            } else if (speedBoost) {
                MmkvManager.INSTANCE.encodeSettings(AppConfig.PREF_VPN_DNS, "1.1.1.1,8.8.8.8");
            }

            // Mobile-optimized TUN MTU mirrored through MMKV so CoreVpnService
            // immediately sees the right MTU. Only force 1380 while Speed Boost
            // is on; when it is turned off, restore the default only if we were
            // the ones who previously wrote 1380.
            if (speedBoost) {
                MmkvManager.INSTANCE.encodeSettings(
                        AppConfig.PREF_VPN_MTU,
                        String.valueOf(Settings.SPEED_BOOST_MTU)
                );
            } else {
                String currentMtu = MmkvManager.INSTANCE.decodeSettingsString(AppConfig.PREF_VPN_MTU);
                if (currentMtu != null
                        && String.valueOf(Settings.SPEED_BOOST_MTU).equals(currentMtu.trim())) {
                    MmkvManager.INSTANCE.encodeSettings(
                            AppConfig.PREF_VPN_MTU,
                            String.valueOf(AppConfig.VPN_MTU)
                    );
                }
            }
        } catch (Exception ignored) {
            // Seeding is best-effort; upstream defaults apply otherwise.
        }
    }

    private static String firstConfiguredDns(String primary, String fallback) {
        if (primary != null && !primary.trim().isEmpty()) return primary.trim();
        if (fallback != null && !fallback.trim().isEmpty()) return fallback.trim();
        return "";
    }

    private static boolean isIp(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (t.isEmpty() || !t.matches("[0-9a-fA-F.:]+")) return false;
        int dots = 0, colons = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '.') dots++;
            else if (c == ':') colons++;
        }
        return dots == 3 || (dots == 0 && colons >= 2);
    }

    // ------------------------------------------------------------------
    // State translation
    // ------------------------------------------------------------------

    /**
     * ACE hook: upstream state broadcasts -> SkStatus. Everything app-wide
     * (kill switch, free-time meter, usage recorder, UI) listens on SkStatus,
     * so no copied logic needs to know about them. For the V2Ray tunnel type
     * the app state is driven ONLY by these upstream messages.
     */
    private static void handleCoreMessage(Context context, Intent intent) {
        if (intent == null) return;
        int key = intent.getIntExtra("key", 0);
        Object content = intent.getSerializableExtra("content");
        String msg = content instanceof String ? (String) content : "";
        switch (key) {
            case AppConfig.MSG_STATE_START_SUCCESS: {
                // Copied CoreVpnService order: TUN established (setupVpnService)
                // happens BEFORE the core loop starts, so by this message both
                // are up. NOT "Connected" yet — a real request through the
                // tunnel has to succeed first (204 probe below).
                startSucceeded.set(true);
                startingNow.set(false);
                lastStartFailure = null;
                countDownLatch();
                final int gen = probeGeneration.incrementAndGet();
                // ACE: live traffic counters — the core's stats become the
                // source for the app's Data In/Out notification + home screen
                // (TrafficStats reads 0 for the Go core's sockets on some
                // devices — the reported "0 Bs" bug).
                AceStatsHub.reset();
                TrafficMonitor.setCoreSource(new TrafficMonitor.CoreSource() {
                    @Override public long downTotal() { return AceStatsHub.downTotal(); }
                    @Override public long upTotal() { return AceStatsHub.upTotal(); }
                });
                SkStatus.logInfo("<strong>Core started</strong>");
                SkStatus.logInfo("<strong>TUN established</strong>");
                SkStatus.logInfo("Verifying connectivity through the tunnel...");
                SkStatus.updateStateString(SkStatus.SSH_CONECTANDO,
                        "Connecting to " + activeRemarks);
                startCoreLogPipe();
                runConnectivityProbe(gen);
                break;
            }
            case AppConfig.MSG_STATE_START_FAILURE: {
                lastStartFailure = friendlyText(msg);
                startSucceeded.set(false);
                startingNow.set(false);
                stopCoreLogPipe();
                probeGeneration.incrementAndGet(); // cancel a probe in flight
                AceStatsHub.stop();
                TrafficMonitor.setCoreSource(null);
                countDownLatch();
                if (!failureLogged) {
                    // ACE: exactly one "Failed:" line per attempt — the tunnel
                    // thread skips its own line when this was already logged.
                    failureLogged = true;
                    SkStatus.logError("<strong>Failed: " + lastStartFailure
                            + " — not retrying</strong>");
                }
                SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO, "Disconnected");
                break;
            }
            case AppConfig.MSG_STATE_STOP_SUCCESS: {
                if (startingNow.get()) break; // stale stop from the previous session
                stopCoreLogPipe();
                probeGeneration.incrementAndGet();
                AceStatsHub.stop();
                TrafficMonitor.setCoreSource(null);
                // ACE: the runtime config must not outlive the session —
                // remove it from the copied runtime's MMKV store (the config
                // lives in memory + MMKV only while the core runs; the
                // Keystore-encrypted profile store holds the reconnect copy).
                wipePublishedProfile();
                // ACE: server-delivered config leaves memory on disconnect.
                AceServerV2Ray.clearInMemory();
                countDownLatch();
                SkStatus.logInfo("<strong>Disconnected</strong>");
                SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO, "Disconnected");
                break;
            }
            case AppConfig.MSG_STATE_RUNNING: {
                // Periodic "core is alive" signal from the copied stats ticker.
                // Keep the verified verdict: a RUNNING tick must not flip a
                // probe-pending or no-internet session back to plain Connected.
                if (probeState == PROBE_PENDING) {
                    SkStatus.updateStateString(SkStatus.SSH_CONECTANDO,
                            "Connecting to " + activeRemarks);
                } else if (probeState == PROBE_NO_INTERNET) {
                    SkStatus.updateStateString(SkStatus.SSH_CONECTADO,
                            "Connected - no internet: " + noInternetReason);
                } else {
                    SkStatus.updateStateString(SkStatus.SSH_CONECTADO,
                            "Connected - " + activeRemarks);
                }
                break;
            }
            case AppConfig.MSG_STATE_NOT_RUNNING: {
                if (startingNow.get()) break; // stale message from the previous session
                stopCoreLogPipe();
                probeGeneration.incrementAndGet();
                AceStatsHub.stop();
                TrafficMonitor.setCoreSource(null);
                wipePublishedProfile();
                AceServerV2Ray.clearInMemory();
                SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO, "Disconnected");
                break;
            }
            default:
                break;
        }
    }

    // ------------------------------------------------------------------
    // Connectivity probe (ACE)
    // ------------------------------------------------------------------

    /**
     * ACE: "Connected" is claimed ONLY after a real HTTP request succeeded
     * through the tunnel: GET connectivitycheck.gstatic.com/generate_204 via
     * the local SOCKS port (8 s timeout, retry once). On failure the VPN
     * stays up for 10 s, then the status switches to
     * "Connected - no internet: <reason>" (orange) — no reconnect loops.
     */
    private static void runConnectivityProbe(final int gen) {
        new Thread(() -> {
            AceTunnelProbe.Result result =
                    AceTunnelProbe.probe(SOCKS_PORT, AceTunnelProbe.TIMEOUT_MS);
            if (!result.ok && stillCurrent(gen)) {
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    return;
                }
                if (!stillCurrent(gen)) return;
                // second target: some servers/carriers block gstatic but not Cloudflare
                result = AceTunnelProbe.probe(SOCKS_PORT, AceTunnelProbe.TIMEOUT_MS,
                        "cp.cloudflare.com", 80, "/generate_204");
            }
            if (result.ok) {
                if (!stillCurrent(gen)) return;
                probeState = PROBE_OK;
                noInternetReason = null;
                String via = activeTransport.isEmpty() ? "V2Ray/Xray" : activeTransport;
                SkStatus.logInfo("<strong><font color='#9abeba'>Connected via " + via
                        + "</font></strong>");
                SkStatus.updateStateString(SkStatus.SSH_CONECTADO,
                        "Connected - " + activeRemarks);
                schedulePostConnectAdRefresh();
                return;
            }
            // Failure path: keep the VPN up for 10 s (slow handshakes / captive
            // portals), then report — never loop reconnects from here.
            final String reason = failureReason(result);
            for (int i = 0; i < 10 && stillCurrent(gen); i++) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
            if (!stillCurrent(gen)) return;
            probeState = PROBE_NO_INTERNET;
            noInternetReason = reason;
            SkStatus.logError("<strong><font color='#e8960c'>Connected - no internet: "
                    + reason + "</font></strong>");
            SkStatus.updateStateString(SkStatus.SSH_CONECTADO,
                    "Connected - no internet: " + reason);

            // Recovery: a slow server or a late handshake used to leave the app stuck on
            // "no internet" forever even once traffic flowed. Re-check every 15 s for 10 min.
            for (int round = 0; round < 40; round++) {
                for (int i = 0; i < 15 && stillCurrent(gen); i++) {
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (!stillCurrent(gen)) return;
                AceTunnelProbe.Result again = round % 2 == 0
                        ? AceTunnelProbe.probe(SOCKS_PORT, AceTunnelProbe.TIMEOUT_MS)
                        : AceTunnelProbe.probe(SOCKS_PORT, AceTunnelProbe.TIMEOUT_MS,
                                "cp.cloudflare.com", 80, "/generate_204");
                if (again.ok) {
                    probeState = PROBE_OK;
                    noInternetReason = null;
                    String via2 = activeTransport.isEmpty() ? "V2Ray/Xray" : activeTransport;
                    SkStatus.logInfo("<strong><font color='#9abeba'>Internet is working again via "
                            + via2 + "</font></strong>");
                    SkStatus.updateStateString(SkStatus.SSH_CONECTADO,
                            "Connected - " + activeRemarks);
                    schedulePostConnectAdRefresh();
                    return;
                }
            }
        }, "ace-v2ray-probe").start();
    }

    /** True when gen is the current probe generation and the core still runs. */
    private static boolean stillCurrent(int gen) {
        return probeGeneration.get() == gen && isRunning();
    }

    /** Probe failure reason: prefer the plain words mapped from the core log. */
    private static String failureReason(AceTunnelProbe.Result result) {
        AceCoreLogPipe pipe = coreLogPipe;
        String hint = pipe != null ? pipe.getReasonHint() : null;
        if (hint != null && !hint.isEmpty()) return hint;
        return result.reason.isEmpty() ? "unknown reason" : result.reason;
    }

    // ------------------------------------------------------------------
    // Core log pipe (ACE)
    // ------------------------------------------------------------------

    /** Tails the core error log file into the app log screen while running. */
    private static void startCoreLogPipe() {
        stopCoreLogPipe();
        try {
            Context ctx = appContext;
            if (ctx != null) {
                coreLogPipe = AceCoreLogPipe.start(
                        new File(ctx.getFilesDir(), "xray_error.log"));
            }
        } catch (Throwable ignored) {
            coreLogPipe = null;
        }
    }

    private static void stopCoreLogPipe() {
        AceCoreLogPipe pipe = coreLogPipe;
        coreLogPipe = null;
        if (pipe != null) pipe.stop();
    }

    /**
     * ACE: injects the error-log file path into the runtime JSON's log block
     * (the copied custom-config path passes the JSON through unchanged, so
     * the core writes its log there). The access log is never enabled: it
     * would hold every visited address. Also guarantees the stats/policy
     * system block the copied runtime needs to count traffic — server
     * templates usually ship without one and would keep the data counters
     * at 0 B even though the core runs fine.
     */
    private static String withCoreErrorLogFile(Context context, String runtimeJson) {
        try {
            JSONObject root = new JSONObject(runtimeJson);
            File f = new File(context.getApplicationContext().getFilesDir(),
                    "xray_error.log");
            // fresh log per session: the file used to grow forever and the pipe missed
            // handshake errors written before the "started" message
            try {
                new java.io.FileOutputStream(f, false).close();
            } catch (Exception ignored) {
            }
            JSONObject log = root.optJSONObject("log");
            if (log == null) {
                log = new JSONObject();
                root.put("log", log);
            }
            log.put("error", f.getAbsolutePath());
            log.put("access", "");

            // ACE: stats + policy.system — only ADD what is missing, never
            // override what the config author set.
            if (!root.has("stats")) root.put("stats", new JSONObject());
            JSONObject policy = root.optJSONObject("policy");
            if (policy == null) {
                policy = new JSONObject();
                root.put("policy", policy);
            }
            JSONObject system = policy.optJSONObject("system");
            if (system == null) {
                system = new JSONObject();
                policy.put("system", system);
            }
            if (!system.has("statsOutboundUplink")) {
                system.put("statsOutboundUplink", true);
            }
            if (!system.has("statsOutboundDownlink")) {
                system.put("statsOutboundDownlink", true);
            }

            // ACE Speed Boost (Turbo Mode): applies identically to both local
            // profiles and server-delivered V2Ray configs.
            Settings aceSettings = new Settings(context);
            boolean speedBoost = aceSettings.isSpeedBoostEnabled();
            String muxMode = aceSettings.getGlobalMuxMode();
            boolean muxOverride = !Settings.MUX_MODE_DEFAULT.equalsIgnoreCase(muxMode);
            if (speedBoost || muxOverride) {
                applySpeedBoostToRoot(root, speedBoost, muxMode);
                if (speedBoost) {
                    SkStatus.logInfo("Speed Boost (Turbo Mode): QUIC block, TCP Fast Open, MTU "
                            + Settings.SPEED_BOOST_MTU + ", MUX=" + muxMode);
                } else {
                    SkStatus.logInfo("Global MUX override: " + muxMode);
                }
            }
            return root.toString();
        } catch (Exception e) {
            // Start without the pipe rather than failing the connection.
            return runtimeJson;
        }
    }

    /**
     * Applies global Speed Boost (Turbo Mode) optimizations to an Xray runtime JSON:
     *  1. Ensures a "block" (blackhole) outbound exists and prepends a UDP/443 QUIC block rule
     *     so apps like YouTube and Chrome fall back immediately to TCP instead of stalling.
     *  2. Adds tcpFastOpen=true and tcpKeepAliveIdle=60 to streamSettings.sockopt on the primary
     *     proxy outbound without overwriting existing keys such as dialerProxy.
     *  3. Applies global MUX override ("off" -> enabled=false, "on" -> enabled=true/concurrency=8,
     *     "default" -> leave config unchanged). MUX override is independent of Speed Boost.
     *     Vision-flow outbounds keep their authored mux setting because mux is incompatible
     *     with XTLS Vision.
     */
    public static String applySpeedBoost(String runtimeJson, boolean speedBoostEnabled, String globalMuxMode) {
        if (runtimeJson == null || runtimeJson.trim().isEmpty()) {
            return runtimeJson;
        }
        String mode = globalMuxMode == null ? Settings.MUX_MODE_DEFAULT : globalMuxMode.trim();
        boolean muxOverride = Settings.MUX_MODE_OFF.equalsIgnoreCase(mode)
                || Settings.MUX_MODE_ON.equalsIgnoreCase(mode);
        if (!speedBoostEnabled && !muxOverride) {
            return runtimeJson;
        }
        try {
            JSONObject root = new JSONObject(runtimeJson);
            applySpeedBoostToRoot(root, speedBoostEnabled, mode);
            return root.toString();
        } catch (Exception e) {
            return runtimeJson;
        }
    }

    private static void applySpeedBoostToRoot(JSONObject root, boolean speedBoostEnabled, String globalMuxMode)
            throws org.json.JSONException {
        if (root == null) return;

        org.json.JSONArray outbounds = root.optJSONArray("outbounds");
        if (outbounds == null) {
            outbounds = new org.json.JSONArray();
            root.put("outbounds", outbounds);
        }
        JSONObject primaryProxy = findPrimaryProxy(outbounds);

        if (speedBoostEnabled) {
            // 1. Ensure a blackhole outbound exists. Never rewrite an authored
            // proxy that happens to use the tag "block".
            String blockTag = ensureQuicBlockOutbound(outbounds);

            // Prepend an unconditional UDP/443 QUIC block rule (idempotent, always first).
            JSONObject routing = root.optJSONObject("routing");
            if (routing == null) {
                routing = new JSONObject();
                root.put("routing", routing);
            }
            org.json.JSONArray existingRules = routing.optJSONArray("rules");
            JSONObject quicRule = null;
            org.json.JSONArray remaining = new org.json.JSONArray();
            if (existingRules != null) {
                for (int i = 0; i < existingRules.length(); i++) {
                    JSONObject r = existingRules.optJSONObject(i);
                    if (r != null && isUnconditionalQuicBlockRule(r, blockTag)) {
                        if (quicRule == null) {
                            quicRule = r;
                            quicRule.put("outboundTag", blockTag);
                        }
                        continue;
                    }
                    remaining.put(existingRules.get(i));
                }
            }
            if (quicRule == null) {
                quicRule = new JSONObject();
                quicRule.put("type", "field");
                quicRule.put("network", "udp");
                quicRule.put("port", "443");
                quicRule.put("outboundTag", blockTag);
            }
            org.json.JSONArray newRules = new org.json.JSONArray();
            newRules.put(quicRule);
            for (int i = 0; i < remaining.length(); i++) {
                newRules.put(remaining.get(i));
            }
            routing.put("rules", newRules);

            if (primaryProxy != null) {
                // 2. TCP sockopt tuning (preserve existing fields like dialerProxy).
                JSONObject stream = primaryProxy.optJSONObject("streamSettings");
                if (stream == null) {
                    stream = new JSONObject();
                    primaryProxy.put("streamSettings", stream);
                }
                JSONObject sockopt = stream.optJSONObject("sockopt");
                if (sockopt == null) {
                    sockopt = new JSONObject();
                    stream.put("sockopt", sockopt);
                }
                sockopt.put("tcpFastOpen", true);
                sockopt.put("tcpKeepAliveIdle", 60);
            }
        }

        // 3. Global MUX override applies even when Speed Boost is off.
        if (primaryProxy != null) {
            applyMuxOverride(primaryProxy, globalMuxMode);
        }
    }

    private static JSONObject findPrimaryProxy(org.json.JSONArray outbounds) {
        if (outbounds == null) return null;
        for (int i = 0; i < outbounds.length(); i++) {
            JSONObject ob = outbounds.optJSONObject(i);
            if (ob == null) continue;
            String proto = ob.optString("protocol", "");
            if (proto.matches("(?i)vmess|vless|trojan|shadowsocks")) {
                return ob;
            }
        }
        return null;
    }

    private static String ensureQuicBlockOutbound(org.json.JSONArray outbounds)
            throws org.json.JSONException {
        boolean blockTagTaken = false;
        for (int i = 0; i < outbounds.length(); i++) {
            JSONObject ob = outbounds.optJSONObject(i);
            if (ob == null) continue;
            String tag = ob.optString("tag", "");
            if ("block".equalsIgnoreCase(tag)) {
                if ("blackhole".equalsIgnoreCase(ob.optString("protocol", ""))) {
                    return "block";
                }
                blockTagTaken = true;
            }
        }
        String tag = blockTagTaken ? uniqueOutboundTag(outbounds, "ace-quic-block") : "block";
        JSONObject block = new JSONObject();
        block.put("protocol", "blackhole");
        block.put("tag", tag);
        block.put("settings", new JSONObject().put("response", new JSONObject().put("type", "none")));
        outbounds.put(block);
        return tag;
    }

    private static String uniqueOutboundTag(org.json.JSONArray outbounds, String base) {
        if (!hasOutboundTag(outbounds, base)) return base;
        for (int i = 2; i < 100; i++) {
            String candidate = base + "-" + i;
            if (!hasOutboundTag(outbounds, candidate)) return candidate;
        }
        return base + "-" + System.currentTimeMillis();
    }

    private static boolean hasOutboundTag(org.json.JSONArray outbounds, String tag) {
        for (int i = 0; i < outbounds.length(); i++) {
            JSONObject ob = outbounds.optJSONObject(i);
            if (ob != null && tag.equalsIgnoreCase(ob.optString("tag", ""))) return true;
        }
        return false;
    }

    private static boolean isUnconditionalQuicBlockRule(JSONObject rule, String blockTag) {
        if (rule == null) return false;
        if (!"udp".equalsIgnoreCase(rule.optString("network", ""))) return false;
        if (!blockTag.equalsIgnoreCase(rule.optString("outboundTag", ""))) return false;
        String port = rule.optString("port", "").trim();
        if (!"443".equals(port)) return false;
        String[] constraints = {
                "ip", "domain", "source", "sourcePort", "user", "inboundTag",
                "protocol", "attrs", "header", "balancerTag", "resolver"
        };
        for (String key : constraints) {
            if (!rule.has(key) || rule.isNull(key)) continue;
            Object value = rule.opt(key);
            if (value instanceof org.json.JSONArray && ((org.json.JSONArray) value).length() == 0) {
                continue;
            }
            if (value instanceof String && ((String) value).trim().isEmpty()) {
                continue;
            }
            return false;
        }
        return true;
    }

    private static void applyMuxOverride(JSONObject primaryProxy, String globalMuxMode)
            throws org.json.JSONException {
        String mode = globalMuxMode == null ? Settings.MUX_MODE_DEFAULT : globalMuxMode.trim();
        if (Settings.MUX_MODE_OFF.equalsIgnoreCase(mode)) {
            JSONObject mux = primaryProxy.optJSONObject("mux");
            if (mux == null) {
                mux = new JSONObject();
                primaryProxy.put("mux", mux);
            }
            mux.put("enabled", false);
        } else if (Settings.MUX_MODE_ON.equalsIgnoreCase(mode)) {
            if (hasVisionFlow(primaryProxy)) {
                // XTLS Vision is incompatible with mux; keep the authored setting.
                return;
            }
            JSONObject mux = primaryProxy.optJSONObject("mux");
            if (mux == null) {
                mux = new JSONObject();
                primaryProxy.put("mux", mux);
            }
            mux.put("enabled", true);
            mux.put("concurrency", 8);
        }
    }

    private static boolean hasVisionFlow(JSONObject outbound) {
        if (outbound == null) return false;
        JSONObject settings = outbound.optJSONObject("settings");
        if (settings == null) return false;
        org.json.JSONArray vnext = settings.optJSONArray("vnext");
        if (vnext != null) {
            for (int i = 0; i < vnext.length(); i++) {
                JSONObject server = vnext.optJSONObject(i);
                if (server == null) continue;
                org.json.JSONArray users = server.optJSONArray("users");
                if (users == null) continue;
                for (int u = 0; u < users.length(); u++) {
                    JSONObject user = users.optJSONObject(u);
                    if (user != null && user.optString("flow", "").toLowerCase().contains("vision")) {
                        return true;
                    }
                }
            }
        }
        org.json.JSONArray servers = settings.optJSONArray("servers");
        if (servers != null) {
            for (int i = 0; i < servers.length(); i++) {
                JSONObject server = servers.optJSONObject(i);
                if (server != null && server.optString("flow", "").toLowerCase().contains("vision")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void schedulePostConnectAdRefresh() {
        try {
            Context ctx = appContext;
            if (ctx != null) {
                vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager
                        .schedulePostConnectRefresh(ctx, 1500L);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Extracts a short "protocol/transport" summary (e.g. "vmess/ws+tls") from
     * the runtime JSON for the "Connected via ..." log line. Never logs the
     * config itself.
     */
    private static String summarizeTransport(String runtimeJson) {
        try {
            JSONObject root = new JSONObject(runtimeJson);
            org.json.JSONArray outbounds = root.optJSONArray("outbounds");
            if (outbounds == null) return "";
            for (int i = 0; i < outbounds.length(); i++) {
                JSONObject ob = outbounds.optJSONObject(i);
                if (ob == null) continue;
                String protocol = ob.optString("protocol", "");
                if (!protocol.matches("(?i)vmess|vless|trojan|shadowsocks")) continue;
                JSONObject ss = ob.optJSONObject("streamSettings");
                String network = ss == null ? "tcp" : ss.optString("network", "tcp");
                String security = ss == null ? "none" : ss.optString("security", "none");
                String t = protocol.toLowerCase() + "/" + network;
                if (security != null && !"none".equalsIgnoreCase(security)) t += "+" + security;
                return t;
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /**
     * ACE hook: notification text for the V2Ray tunnel type, used by
     * MainService.updateState instead of the generic SSH state strings.
     */
    public static String notificationStateText(ConnectionStatus level) {
        switch (level) {
            case LEVEL_CONNECTED:
                if (probeState == PROBE_NO_INTERNET && noInternetReason != null) {
                    return "Connected - no internet: " + noInternetReason;
                }
                return "Connected - " + activeRemarks;
            case LEVEL_NOTCONNECTED:
            case LEVEL_NONETWORK:
                return "Disconnected";
            default:
                return "Connecting to " + activeRemarks;
        }
    }

    /** True when the bridge already logged the "Failed:" line for this attempt. */
    public static boolean wasFailureLogged() {
        return failureLogged;
    }

    private static void countDownLatch() {
        CountDownLatch l = startLatchRef.get();
        if (l != null) l.countDown();
    }

    /** Our own (non-V2Ray) VPN service must be stopped before the V2Ray VPN starts. */
    private static void stopOwnVpnService(Context context) {
        try {
            context.getApplicationContext().stopService(
                    new Intent(context.getApplicationContext(),
                            com.nusantara.mdevz.tunnel.vpn.TunnelVpnService.class));
        } catch (Exception ignored) {
        }
    }

    private static String friendly(Exception e) {
        String m = e.getMessage();
        if (m == null || m.trim().isEmpty()) m = e.getClass().getSimpleName();
        return friendlyText(m);
    }

    /** Strips the most common noisy prefixes from core errors; SkStatus redacts the rest. */
    private static String friendlyText(String msg) {
        if (msg == null) return "unknown error";
        String m = msg.trim();
        int idx = m.indexOf("\":");
        if (idx >= 0 && idx + 2 < m.length()) m = m.substring(idx + 2).trim();
        if (m.isEmpty()) m = "unknown error";
        return m;
    }
}
