package com.nusantara.mdevz.tunnel;

import android.content.Context;
import android.content.SharedPreferences;

import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.util.CustomNativeLoader;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Hysteria 2 (QUIC/UDP) client.
 *
 * Runs the official apernet/hysteria client binary (libhysteria.so, see
 * third_party/hysteria2) as a child process with a SOCKS5 inbound on
 * 127.0.0.1:<local port>. The app's own VpnService + tun2socks then point at
 * that SOCKS port exactly like the SSH methods do.
 *
 * "Connected" is only reported after the client itself logs
 * "connected to server" (QUIC handshake + authentication done) AND the local
 * SOCKS port accepts a connection. Nothing here is simulated.
 */
public final class Hysteria2Client {

    private static final String BIN = "libhysteria";

    public interface ExitListener {
        void onExit(String reason);
    }

    private final Context ctx;
    private Process proc;
    private File conf;
    private volatile boolean stopping;
    private volatile boolean hideDetails;
    private volatile String hostToHide = "";
    private volatile String lastError;
    private ExitListener exitListener;

    public Hysteria2Client(Context c) {
        ctx = c.getApplicationContext();
    }

    public void setExitListener(ExitListener l) {
        exitListener = l;
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    /** First configured problem as a user-facing sentence, or null when valid. */
    public static String validate(SharedPreferences p) {
        if (nz(p.getString(Settings.HY2_SERVER_KEY, "")).isEmpty()) return "UDP server is empty";
        String port = nz(p.getString(Settings.HY2_PORT_KEY, ""));
        if (!port.matches("^\\d{1,5}([-,]\\d{1,5})*$")) {
            return "Port must look like 443 or 20000-30000";
        }
        for (String part : port.split(",")) {
            for (String n : part.split("-")) {
                int v = Integer.parseInt(n);
                if (v < 1 || v > 65535) return "Port must be 1-65535";
            }
        }
        if (nz(p.getString(Settings.HY2_PASSWORD_KEY, "")).isEmpty()) return "UDP password is empty";
        String pin = nz(p.getString(Settings.HY2_PIN_KEY, "")).replace(":", "").replace(" ", "");
        if (!pin.isEmpty() && !pin.matches("^[0-9a-fA-F]{64}$")) {
            return "Certificate pin must be 64 hex characters (SHA-256)";
        }
        return null;
    }

    private static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String hostPart(String host) {
        return host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
    }

    private String buildYaml(SharedPreferences p, int localPort) {
        String host = nz(p.getString(Settings.HY2_SERVER_KEY, ""));
        String port = nz(p.getString(Settings.HY2_PORT_KEY, "443"));
        StringBuilder y = new StringBuilder();
        y.append("server: ").append(q(hostPart(host) + ":" + port)).append("\n");
        y.append("auth: ").append(q(nz(p.getString(Settings.HY2_PASSWORD_KEY, "")))).append("\n");

        y.append("tls:\n");
        String sni = nz(p.getString(Settings.HY2_SNI_KEY, ""));
        if (!sni.isEmpty()) y.append("  sni: ").append(q(sni)).append("\n");
        y.append("  insecure: ")
                .append("1".equals(nz(p.getString(Settings.HY2_INSECURE_KEY, "0"))) ? "true" : "false")
                .append("\n");
        String pin = nz(p.getString(Settings.HY2_PIN_KEY, "")).replace(":", "").replace(" ", "");
        if (!pin.isEmpty()) y.append("  pinSHA256: ").append(q(pin)).append("\n");

        String obfs = nz(p.getString(Settings.HY2_OBFS_KEY, ""));
        if (!obfs.isEmpty()) {
            y.append("obfs:\n  type: salamander\n  salamander:\n    password: ")
                    .append(q(obfs)).append("\n");
        }

        int mb = 0;
        try {
            mb = Integer.parseInt(nz(p.getString(Settings.HY2_RECV_KEY, "0")));
        } catch (Exception ignored) {
        }
        if (mb > 0) {
            if (mb > 256) mb = 256;
            long stream = mb * 1024L * 1024L;
            long conn = stream * 5L / 2L;
            y.append("quic:\n");
            y.append("  initStreamReceiveWindow: ").append(stream).append("\n");
            y.append("  maxStreamReceiveWindow: ").append(stream).append("\n");
            y.append("  initConnReceiveWindow: ").append(conn).append("\n");
            y.append("  maxConnReceiveWindow: ").append(conn).append("\n");
        }

        y.append("socks5:\n  listen: ").append(q("127.0.0.1:" + localPort)).append("\n");
        return y.toString();
    }

    /**
     * Starts the client and blocks until it is really connected.
     * Throws with the client's own error text on failure.
     */
    public synchronized void start(SharedPreferences prefs, int localPort, long timeoutMs)
            throws Exception {
        stopping = false;
        lastError = null;
        hideDetails = prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false);
        hostToHide = nz(prefs.getString(Settings.HY2_SERVER_KEY, ""));

        File bin = CustomNativeLoader.loadNativeBinary(ctx, BIN, new File(ctx.getFilesDir(), BIN));
        if (bin == null || !bin.exists()) {
            throw new IOException("Hysteria 2 core not found in this build (arm64 devices only)");
        }

        conf = new File(ctx.getFilesDir(), "hy2_client.yaml");
        try (FileOutputStream o = new FileOutputStream(conf)) {
            o.write(buildYaml(prefs, localPort).getBytes(StandardCharsets.UTF_8));
        }
        // config holds the password: owner-only
        conf.setReadable(false, false);
        conf.setReadable(true, true);

        ProcessBuilder pb = new ProcessBuilder(bin.getCanonicalPath(), "client", "-c",
                conf.getAbsolutePath());
        pb.directory(ctx.getFilesDir());
        pb.redirectErrorStream(true);
        proc = pb.start();
        SkStatus.logInfo(hideDetails ? "Hysteria2: core started, connecting..."
                : "Hysteria2: core started, connecting to "
                + nz(prefs.getString(Settings.HY2_SERVER_KEY, "")) + ":"
                + nz(prefs.getString(Settings.HY2_PORT_KEY, "")));

        final CountDownLatch done = new CountDownLatch(1);
        final boolean[] connected = {false};
        final Process p = proc;

        Thread reader = new Thread(new Runnable() {
            @Override
            public void run() {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                        p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        handleLine(line, connected, done);
                    }
                } catch (IOException ignored) {
                }
                int code = -1;
                try {
                    code = p.waitFor();
                } catch (InterruptedException ignored) {
                }
                if (!stopping) {
                    String why = lastError != null ? lastError : "Hysteria 2 core exited (" + code + ")";
                    if (!connected[0]) lastError = why;
                    done.countDown();
                    if (connected[0] && exitListener != null) exitListener.onExit(why);
                }
                done.countDown();
            }
        }, "hy2-reader");
        reader.setDaemon(true);
        reader.start();

        boolean finished = done.await(timeoutMs, TimeUnit.MILLISECONDS);
        if (!connected[0]) {
            String why = lastError != null ? lastError
                    : (finished ? "Hysteria 2 core stopped" : "Timed out connecting to the UDP server");
            stop();
            throw new Exception(why);
        }

        // The SOCKS inbound must really accept connections before the VPN starts.
        long end = System.currentTimeMillis() + 4000;
        boolean up = false;
        while (System.currentTimeMillis() < end && !stopping) {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", localPort), 500);
                up = true;
                break;
            } catch (IOException e) {
                Thread.sleep(150);
            }
        }
        if (!up) {
            String why = lastError != null ? lastError : "Local SOCKS port " + localPort + " did not open";
            stop();
            throw new Exception(why);
        }
    }

    private void handleLine(String line, boolean[] connected, CountDownLatch done) {
        String low = line.toLowerCase(Locale.US);
        SkStatus.logInfo("Hysteria2: " + redact(line));
        if (low.contains("connected to server")) {
            connected[0] = true;
            done.countDown();
            return;
        }
        if (low.contains("failed to initialize client") || low.contains("error")
                || low.contains("fatal")) {
            String e = extractError(line);
            if (e != null && (lastError == null || low.contains("failed to initialize"))) {
                lastError = redact(friendly(e));
            }
            if (!connected[0] && (low.contains("failed to initialize") || low.contains("fatal"))) {
                done.countDown();
            }
        }
    }

    private String redact(String l) {
        if (!hideDetails) return l;
        // locked config: never print the server host/IP
        String h = hostToHide;
        if (h != null && !h.isEmpty()) l = l.replace(h, "***");
        return l.replaceAll("\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?", "***");
    }

    private static String extractError(String line) {
        int i = line.indexOf("\"error\"");
        if (i >= 0) {
            int a = line.indexOf('"', line.indexOf(':', i) + 1);
            int b = a >= 0 ? line.indexOf('"', a + 1) : -1;
            if (a >= 0 && b > a) return line.substring(a + 1, b);
        }
        int t = line.indexOf('\t');
        return t >= 0 ? line.substring(t + 1).trim() : line.trim();
    }

    private static String friendly(String e) {
        String l = e.toLowerCase(Locale.US);
        if (l.contains("authentication") || l.contains("auth error")) {
            return "Wrong UDP password (server rejected authentication)";
        }
        if (l.contains("certificate") || l.contains("x509") || l.contains("tls")) {
            return "TLS/certificate error: " + e + " — check SNI, or pin the certificate";
        }
        if (l.contains("timeout") || l.contains("no recent network activity")) {
            return "No reply from the UDP server (blocked UDP, wrong port or server down)";
        }
        if (l.contains("address already in use")) {
            return "Local SOCKS port is busy — change the local port in settings";
        }
        return e;
    }

    public String lastError() {
        return lastError;
    }

    public synchronized void stop() {
        stopping = true;
        if (proc != null) {
            try {
                proc.destroy();
                // API 21 safe wait (Process.waitFor(timeout) needs API 26)
                for (int i = 0; i < 15; i++) {
                    try {
                        proc.exitValue();
                        break;
                    } catch (IllegalThreadStateException running) {
                        Thread.sleep(100);
                    }
                }
            } catch (Throwable ignored) {
            }
            proc = null;
        }
        if (conf != null) {
            try {
                conf.delete();
            } catch (Throwable ignored) {
            }
            conf = null;
        }
    }
}
