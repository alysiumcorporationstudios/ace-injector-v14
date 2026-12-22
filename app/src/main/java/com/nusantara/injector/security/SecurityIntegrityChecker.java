package com.nusantara.injector.security;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Debug;

import com.scottyab.rootbeer.RootBeer;

import java.io.File;

public final class SecurityIntegrityChecker {
    public static final class Report {
        public final boolean rooted;
        public final boolean emulator;
        public final boolean debugger;
        public final boolean debuggable;
        public final boolean suspicious;
        public final String summary;
        Report(boolean rooted, boolean emulator, boolean debugger, boolean debuggable, boolean suspicious, String summary) {
            this.rooted = rooted; this.emulator = emulator; this.debugger = debugger;
            this.debuggable = debuggable; this.suspicious = suspicious; this.summary = summary;
        }
        public boolean isClean() { return !rooted && !emulator && !debugger && !debuggable && !suspicious; }
    }

    private SecurityIntegrityChecker() {}

    public static Report check(Context context) {
        boolean rooted = false;
        try { rooted = new RootBeer(context).isRooted(); } catch (Throwable ignored) { }
        boolean emulator = Build.FINGERPRINT.startsWith("generic") || Build.FINGERPRINT.startsWith("unknown")
                || Build.MODEL.contains("google_sdk") || Build.MODEL.contains("Emulator")
                || Build.HARDWARE.contains("goldfish") || Build.HARDWARE.contains("ranchu");
        boolean debugger = Debug.isDebuggerConnected() || Debug.waitingForDebugger();
        boolean debuggable = (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        boolean suspicious = hasSuBinary() || hasTestKeys();
        String summary = isSignal(rooted, emulator, debugger, debuggable, suspicious)
                ? "Review required: one or more environment signals were detected."
                : "Environment looks consistent with a protected production device.";
        return new Report(rooted, emulator, debugger, debuggable, suspicious, summary);
    }

    private static boolean isSignal(boolean... values) { for (boolean v : values) if (v) return true; return false; }
    private static boolean hasSuBinary() {
        String[] paths = {"/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/local/xbin/su", "/data/local/bin/su"};
        for (String path : paths) if (new File(path).exists()) return true;
        return false;
    }
    private static boolean hasTestKeys() { return Build.TAGS != null && Build.TAGS.contains("test-keys"); }
}
