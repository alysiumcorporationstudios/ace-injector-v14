package com.nusantara.injector.v2ray;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * ACE: connectivity probe through the running tunnel.
 *
 * After the copied v2rayNG service reports "core started AND TUN up" the app
 * must NOT say "Connected" yet — both can be up while the remote server
 * rejects the WebSocket path / TLS / the user id, which would leave the user
 * connected to a dead tunnel with no internet. This probe sends a real HTTP
 * request THROUGH the tunnel (local SOCKS inbound → Xray core → server) and
 * only a HTTP 204 counts as "Connected".
 *
 * Implementation: minimal SOCKS5 client against 127.0.0.1:&lt;socks port&gt;,
 * CONNECT to the target as a DOMAIN NAME (so the core also resolves DNS
 * through the tunnel — the probe covers the full path the TUN traffic takes),
 * then a plain HTTP/1.1 GET for the connectivity check URL.
 *
 * Pure java.net — no Android classes — so the JVM test harness can run it
 * against a stub server.
 */
public final class AceTunnelProbe {

    /** Probe target (the same URL Android itself uses for captive checks). */
    public static final String CHECK_HOST = "connectivitycheck.gstatic.com";
    public static final int CHECK_PORT = 80;
    public static final String CHECK_PATH = "/generate_204";

    /** Default per-attempt timeout (requirement: 8 s, retry once). */
    public static final int TIMEOUT_MS = 8000;

    /** Probe outcome: ok=true means a HTTP 204 came back through the tunnel. */
    public static final class Result {
        public final boolean ok;
        /** Plain-word failure reason, empty on success. */
        public final String reason;
        /** HTTP status line returned by the probe ("" when none). */
        public final String statusLine;

        Result(boolean ok, String reason, String statusLine) {
            this.ok = ok;
            this.reason = reason == null ? "" : reason;
            this.statusLine = statusLine == null ? "" : statusLine;
        }
    }

    private AceTunnelProbe() {
    }

    /** Probe with the default Android connectivity-check target. */
    public static Result probe(int socksPort, int timeoutMs) {
        return probe(socksPort, timeoutMs, CHECK_HOST, CHECK_PORT, CHECK_PATH);
    }

    /**
     * One probe attempt.
     *
     * @param socksPort local SOCKS5 inbound of the running core
     * @param timeoutMs connect + read timeout for this attempt
     */
    public static Result probe(int socksPort, int timeoutMs,
                               String host, int port, String httpPath) {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress("127.0.0.1", socksPort), timeoutMs);
            socket.setSoTimeout(timeoutMs);
            InputStream in = socket.getInputStream();
            OutputStream out = socket.getOutputStream();

            // SOCKS5 greeting: version 5, no auth.
            out.write(new byte[]{0x05, 0x01, 0x00});
            out.flush();
            byte[] greeting = readFully(in, 2);
            if (greeting == null || greeting[0] != 0x05) {
                return new Result(false, "the local SOCKS port is not answering "
                        + "with a SOCKS5 handshake", "");
            }

            // CONNECT request with the target as a domain name (ATYP=0x03):
            // the core resolves DNS itself, through the tunnel.
            byte[] hostBytes = host.getBytes(StandardCharsets.US_ASCII);
            byte[] req = new byte[7 + hostBytes.length];
            req[0] = 0x05;
            req[1] = 0x01;               // CONNECT
            req[2] = 0x00;               // reserved
            req[3] = 0x03;               // ATYP = domain
            req[4] = (byte) hostBytes.length;
            System.arraycopy(hostBytes, 0, req, 5, hostBytes.length);
            req[5 + hostBytes.length] = (byte) ((port >> 8) & 0xFF);
            req[6 + hostBytes.length] = (byte) (port & 0xFF);
            out.write(req);
            out.flush();

            byte[] reply = readFully(in, 4);
            if (reply == null) {
                return new Result(false, "no SOCKS5 reply from the core - "
                        + "server unreachable or blocked", "");
            }
            if (reply[1] != 0x00) {
                return new Result(false, "SOCKS5 proxy refused the connection "
                        + "(reply code " + (reply[1] & 0xFF) + ")", "");
            }
            // Skip the bound address in the reply (variable length).
            int skip;
            switch (reply[3]) {
                case 0x01: skip = 4 + 2; break;          // IPv4 + port
                case 0x03: {                             // len + host + port
                    byte[] l = readFully(in, 1);
                    if (l == null) {
                        return new Result(false, "truncated SOCKS5 reply from the core", "");
                    }
                    skip = (l[0] & 0xFF) + 2;
                    break;
                }
                case 0x04: skip = 16 + 2; break;         // IPv6 + port
                default:   skip = 0;
            }
            if (skip > 0 && !drain(in, skip)) {
                return new Result(false, "truncated SOCKS5 reply from the core", "");
            }

            // Plain HTTP GET — a captive-portal-safe http:// target.
            String request = "GET http://" + host + httpPath + " HTTP/1.1\r\n"
                    + "Host: " + host + "\r\n"
                    + "User-Agent: AceInjector/1 (connectivity probe)\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(request.getBytes(StandardCharsets.US_ASCII));
            out.flush();

            String status = readStatusLine(in);
            if (status == null) {
                return new Result(false,
                        "no HTTP response - server unreachable or blocked", "");
            }
            String trimmed = status.trim();
            // 204 is the clean answer. Any 2xx/3xx also proves data made the round
            // trip through the tunnel (some servers/carriers rewrite the reply), so it
            // counts as working; only 4xx/5xx or no reply means "no internet".
            try {
                int code = Integer.parseInt(statusCodeOf(trimmed));
                if (code == 204 || (code >= 200 && code < 400)) {
                    return new Result(true, "", trimmed);
                }
            } catch (NumberFormatException ignored) {
            }
            return new Result(false,
                    "expected HTTP 204, got " + statusCodeOf(trimmed), trimmed);
        } catch (SocketTimeoutException e) {
            return new Result(false, "connection timed out - server unreachable or blocked", "");
        } catch (IOException e) {
            String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return new Result(false, "cannot reach the tunnel SOCKS port (" + m + ")", "");
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * Extracts the numeric status code from a status line like
     * "HTTP/1.1 404 Not Found" (second token); falls back to the first token.
     */
    private static String statusCodeOf(String status) {
        String[] parts = status.split("\\s+");
        if (parts.length >= 2 && parts[0].toUpperCase().startsWith("HTTP/")) {
            return parts[1];
        }
        return parts.length > 0 ? parts[0] : status;
    }

    /** Reads exactly len bytes; null on EOF/timeout. */
    private static byte[] readFully(InputStream in, int len) throws IOException {
        byte[] buf = new byte[len];
        int got = 0;
        while (got < len) {
            int n = in.read(buf, got, len - got);
            if (n < 0) return null;
            got += n;
        }
        return buf;
    }

    private static boolean drain(InputStream in, int count) throws IOException {
        for (int i = 0; i < count; i++) {
            if (in.read() < 0) return false;
        }
        return true;
    }

    /** Reads the HTTP status line (up to CRLF, max 256 bytes). */
    private static String readStatusLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = in.read()) >= 0) {
            if (b == '\n') break;
            if (b != '\r') sb.append((char) b);
            if (sb.length() > 256) break;
        }
        String s = sb.toString().trim();
        return s.isEmpty() ? null : s;
    }
}
