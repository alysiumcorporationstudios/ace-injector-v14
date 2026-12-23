package com.nusantara.injector.security;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Debug;

import com.scottyab.rootbeer.RootBeer;

import java.io.File;

public final class SecurityIntegrityChecker {
    public static final String EXPECTED_PACKAGE = "vpn.aceinjector.pro.by.toxicdeemodder";
    public static final String EXPECTED_LABEL = "ACE Injector Pro";

    public static final class IntegrityResult {
        public final boolean valid;
        public final String reason;

        IntegrityResult(boolean valid, String reason) {
            this.valid = valid;
            this.reason = reason;
        }
    }

    public static final class Report {
        public final boolean rooted;
        public final boolean emulator;
        public final boolean debugger;
        public final boolean debuggable;
        public final boolean suspicious;
        public final boolean tampered;
        public final String summary;
        Report(boolean rooted, boolean emulator, boolean debugger, boolean debuggable, boolean suspicious, boolean tampered, String summary) {
            this.rooted = rooted; this.emulator = emulator; this.debugger = debugger;
            this.debuggable = debuggable; this.suspicious = suspicious; this.tampered = tampered; this.summary = summary;
        }
        public boolean isClean() { return !rooted && !emulator && !debugger && !debuggable && !suspicious && !tampered; }
    }

    private SecurityIntegrityChecker() {}

    /**
     * Verifies the APK package ID and visible app label have not been cloned or repackaged.
     * Does not fail on the legitimate debugConfig-signed build used for testing/release here.
     */
    public static IntegrityResult verifyIntegrity(Context context) {
        if (context == null) {
            return new IntegrityResult(true, "");
        }
        String pkg = context.getPackageName();
        if (pkg == null || !EXPECTED_PACKAGE.equals(pkg)) {
            return new IntegrityResult(false, "App package has been modified (" + pkg + ").");
        }
        try {
            ApplicationInfo appInfo = context.getApplicationInfo();
            CharSequence labelSeq = appInfo.loadLabel(context.getPackageManager());
            if (labelSeq != null) {
                String label = labelSeq.toString().trim();
                if (!label.isEmpty() && !EXPECTED_LABEL.equalsIgnoreCase(label)) {
                    return new IntegrityResult(false, "App name has been modified (" + label + ").");
                }
            }
        } catch (Throwable ignored) {
            // Keep running if PackageManager lookup is unavailable during startup
        }
        return new IntegrityResult(true, "");
    }

    public static Report check(Context context) {
        boolean rooted = false;
        try { rooted = new RootBeer(context).isRooted(); } catch (Throwable ignored) { }
        boolean emulator = Build.FINGERPRINT.startsWith("generic") || Build.FINGERPRINT.startsWith("unknown")
                || Build.MODEL.contains("google_sdk") || Build.MODEL.contains("Emulator")
                || Build.HARDWARE.contains("goldfish") || Build.HARDWARE.contains("ranchu");
        boolean debugger = Debug.isDebuggerConnected() || Debug.waitingForDebugger();
        boolean debuggable = (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        boolean suspicious = hasSuBinary() || hasTestKeys();
        IntegrityResult integrity = verifyIntegrity(context);
        boolean tampered = !integrity.valid;
        String summary;
        if (tampered) {
            summary = "Tamper alert: " + integrity.reason;
        } else if (isSignal(rooted, emulator, debugger, debuggable, suspicious)) {
            summary = "Review required: one or more environment signals were detected.";
        } else {
            summary = "Environment looks consistent with a protected production device.";
        }
        return new Report(rooted, emulator, debugger, debuggable, suspicious, tampered, summary);
    }

    private static boolean isSignal(boolean... values) { for (boolean v : values) if (v) return true; return false; }
    private static boolean hasSuBinary() {
        String[] paths = {"/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/local/xbin/su", "/data/local/bin/su"};
        for (String path : paths) if (new File(path).exists()) return true;
        return false;
    }
    private static boolean hasTestKeys() { return Build.TAGS != null && Build.TAGS.contains("test-keys"); }
}
