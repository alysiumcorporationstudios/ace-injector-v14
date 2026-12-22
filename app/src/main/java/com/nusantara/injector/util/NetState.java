package com.nusantara.injector.util;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/**
 * Small "is the internet up?" helper shared by the banner ad and the stats
 * reporter.
 *
 * Supports multiple listeners (each caller adds its own; system callbacks are
 * registered only once). Listeners are always notified on the main thread.
 *
 * - API 24+: registerDefaultNetworkCallback
 * - API 21-23: CONNECTIVITY_ACTION runtime receiver (still delivered there)
 * - Newly added listeners get an initial callback shortly after registration
 *   so callers always learn the current state.
 */
public final class NetState {

    public interface Listener {
        void onNetworkChanged(boolean online);
    }

    private static final List<Listener> LISTENERS = new ArrayList<>();
    private static BroadcastReceiver legacyReceiver;
    private static ConnectivityManager.NetworkCallback modernCallback;
    private static boolean systemListening = false;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private NetState() {
    }

    /** Conservative online check: an active network that can reach the internet. */
    public static boolean isOnline(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= 23) {
                Network n = cm.getActiveNetwork();
                if (n == null) {
                    return false;
                }
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                if (caps == null) {
                    return false;
                }
                // VALIDATED means the network really reached the internet;
                // without it, captive portals would look "online".
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    return true;
                }
                // Some OEMs don't report VALIDATED although traffic flows —
                // fall back to "internet capability is enough" so the banner
                // and stats still load.
                return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Adds a listener (kept until {@link #removeListener(Listener)} or
     * {@link #stop(Context)}). Registers the system callbacks on first use.
     * The listener fires immediately with the current state.
     */
    public static synchronized void listen(Context ctx, final Listener l) {
        if (l == null) {
            return;
        }
        Context app = ctx.getApplicationContext();
        if (!LISTENERS.contains(l)) {
            LISTENERS.add(l);
        }
        startSystem(app);

        // initial state, slightly delayed so UI code can finish inflating
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                fireListener(l, isOnline(app));
            }
        }, 400);
    }

    /** Removes one listener (e.g. when an activity is destroyed). */
    public static synchronized void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    /** Removes every listener and unregisters the system callbacks. */
    public static synchronized void stop(Context ctx) {
        LISTENERS.clear();
        Context app = ctx != null ? ctx.getApplicationContext() : null;
        try {
            ConnectivityManager cm = app == null ? null : (ConnectivityManager)
                    app.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (modernCallback != null && cm != null) {
                cm.unregisterNetworkCallback(modernCallback);
            }
        } catch (Throwable ignored) {
        }
        modernCallback = null;
        try {
            if (legacyReceiver != null && app != null) {
                app.unregisterReceiver(legacyReceiver);
            }
        } catch (Throwable ignored) {
        }
        legacyReceiver = null;
        systemListening = false;
    }

    private static synchronized void startSystem(final Context app) {
        if (systemListening) {
            return;
        }
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    app.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && Build.VERSION.SDK_INT >= 24) {
                modernCallback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        fireAll(app, true);
                    }

                    @Override
                    public void onLost(Network network) {
                        // another network may still be up — re-check
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                fireAll(app, isOnline(app));
                            }
                        });
                    }

                    @Override
                    public void onCapabilitiesChanged(Network network,
                            NetworkCapabilities capabilities) {
                        fireAll(app, isOnline(app));
                    }
                };
                cm.registerDefaultNetworkCallback(modernCallback);
            } else {
                legacyReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        fireAll(app, isOnline(app));
                    }
                };
                IntentFilter f = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
                app.registerReceiver(legacyReceiver, f);
            }
            systemListening = true;
        } catch (Throwable ignored) {
        }
    }

    /** Current state to every listener, on the main thread. */
    private static void fireAll(final Context app, final boolean online) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                List<Listener> snapshot;
                synchronized (NetState.class) {
                    snapshot = new ArrayList<>(LISTENERS);
                }
                for (Listener l : snapshot) {
                    fireListener(l, online);
                }
            }
        });
    }

    /** One listener, one event — on the main thread. */
    private static void fireListener(final Listener l, final boolean online) {
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onNetworkChanged(online);
                } catch (Throwable ignored) {
                    // one broken listener must not kill the others
                }
            }
        });
    }
}
