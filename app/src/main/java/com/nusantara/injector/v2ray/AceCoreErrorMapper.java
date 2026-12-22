package com.nusantara.injector.v2ray;

/**
 * ACE: maps the most common Xray core error log lines to plain words the
 * user can act on. Pure string matching on the lower-cased line — no Android
 * dependencies, so the JVM test harness can exercise it directly.
 *
 * Used by the core log pipe (to record a reason hint while the tunnel is up)
 * and by the connectivity probe path (as the "Connected - no internet: …"
 * reason when the probe fails).
 */
public final class AceCoreErrorMapper {

    private AceCoreErrorMapper() {
    }

    /**
     * Returns the plain-word reason for a recognised failure line, or null
     * when the line is not a recognised failure.
     */
    public static String mapToPlainWords(String line) {
        if (line == null || line.isEmpty()) return null;
        String l = line.toLowerCase();

        // WebSocket upgrade rejected by the server (wrong path / Host header)
        if (l.contains("bad status 404") || l.contains("bad status 400")
                || l.contains("bad status 403") || l.contains("bad status 405")
                || l.contains("websocket: bad handshake")
                || (l.contains("websocket") && l.contains("rejected"))) {
            return "Server rejected the WebSocket path/Host - check path and Host header";
        }
        // Account rejected
        if (l.contains("invalid user") || l.contains("user not found")
                || (l.contains("user ") && l.contains("not found"))
                || l.contains("authentication failed")
                || l.contains("incorrect auth")) {
            return "ID rejected - check UUID/account";
        }
        // TLS layer failures
        if (l.contains("tls: handshake failure") || l.contains("tls handshake")
                || l.contains("x509") || l.contains("certificate")
                || l.contains("tls: first record") || l.contains("bad record mac")
                || (l.contains("handshake timeout") && l.contains("tls"))
                || l.contains("sslv3") || l.contains("no available alpn")) {
            return "TLS failed - check the SNI (the core no longer supports \"allow insecure\")";
        }
        // REALITY failures (auth happens inside the TLS handshake)
        if (l.contains("reality") && (l.contains("auth") || l.contains("verify"))) {
            return "REALITY authentication failed - check public key/short ID/SNI";
        }
        // DNS failures (the tunnel server's name could not be resolved)
        if (l.contains("server misbehaving") || l.contains("dns") && l.contains("fail")
                || l.contains("lookup ") && l.contains("no such host")) {
            return "Could not resolve the server name - check the address or your DNS";
        }
        // Network-level failures
        if (l.contains("no route to host") || l.contains("host is unreachable")
                || l.contains("ehostunreach") || l.contains("network unreachable")) {
            return "Server unreachable (no route to host) - the server address may be down or IPv6 only";
        }
        if (l.contains("i/o timeout") || l.contains("connection refused")
                || l.contains("no such host") || l.contains("network is unreachable")
                || l.contains("context deadline exceeded")
                || l.contains("connection reset by peer")
                || l.contains("broken pipe")) {
            return "Server unreachable or blocked";
        }
        // Shadowsocks cipher mismatch
        if (l.contains("cipher") && (l.contains("mismatch") || l.contains("failed"))) {
            return "Shadowsocks method mismatch - check the encryption method";
        }
        return null;
    }
}
