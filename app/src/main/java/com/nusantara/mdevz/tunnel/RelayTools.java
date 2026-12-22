package com.nusantara.mdevz.tunnel;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Low-level helpers shared by all 3 protocol clients:
 *
 * <ul>
 *   <li>{@link #openTlsSocket(String, int, String, boolean)} — opens a raw
 *       TCP socket, then wraps it as an SSL socket with the user's SNI
 *       set via {@code SSLParameters.setServerNames(SNIHostName)}, the
 *       same approach that fixed the 403 bug in Task 2 of the SSH path.</li>
 *   <li>{@link #pump(InputStream, OutputStream)} — the byte pump used to
 *       relay between two streams. Returns the number of bytes moved.</li>
 *   <li>{@link #closeQuietly} helper} — never throw on close.</li>
 * </ul>
 *
 * <p>Pure Java, JDK 8+/Android API 24+. No Android imports so this class
 * is fully unit-testable on a plain JVM.
 */
public final class RelayTools {

    private RelayTools() {}

    /**
     * Open a TLS socket to {@code host:port} with the given {@code sni}.
     *
     * <p>If {@code allowInsecure} is true, uses an all-trusting
     * {@link X509TrustManager} — useful for self-signed test servers. The
     * user can flip this on in the per-method settings screen.
     */
    public static SSLSocket openTlsSocket(String host, int port, String sni,
                                          boolean allowInsecure) throws Exception {
        SSLContext ctx = SSLContext.getInstance("TLS");
        if (allowInsecure) {
            ctx.init(null, new TrustManager[]{ new InsecureTrustManager() },
                     new java.security.SecureRandom());
        } else {
            ctx.init(null, null, new java.security.SecureRandom());
        }
        SSLSocketFactory factory = ctx.getSocketFactory();
        // First connect a plain TCP socket with a generous timeout so the
        // carrier's silent-drop doesn't hang the app forever.
        Socket raw = new Socket();
        raw.setSoTimeout(0);   // disable read timeout — relay should block
        raw.setTcpNoDelay(true);
        raw.connect(new java.net.InetSocketAddress(host, port), 20_000);

        SSLSocket ssl = (SSLSocket) factory.createSocket(raw, host, port, true);
        // Set SNI properly (NOT via the old setHostname(String) reflection
        // trick that broke before). This is the canonical JDK 8+ / Android
        // API 24+ way and survives all modern TLS stacks (Conscrypt,
        // BoringSSL, OpenJDK).
        SSLParameters p = ssl.getSSLParameters();
        p.setServerNames(Collections.singletonList(
            new javax.net.ssl.SNIHostName(sni == null || sni.isEmpty() ? host : sni)));
        // Negotiate HTTP/2-friendly ALPN where possible — harmless if the
        // server doesn't support it. Some carriers' DPIs rate limit raw
        // http/1.1 patterns harder than h2.
        p.setApplicationProtocols(new String[]{"h2", "http/1.1"});
        ssl.setSSLParameters(p);
        ssl.startHandshake();
        return ssl;
    }

    /**
     * Open a plain (unencrypted) TCP socket. Used when the method has no
     * without TLS).
     */
    public static Socket openPlainSocket(String host, int port) throws Exception {
        Socket s = new Socket();
        s.setTcpNoDelay(true);
        s.setSoTimeout(0);
        s.connect(new java.net.InetSocketAddress(host, port), 20_000);
        return s;
    }

    /**
     * Pump bytes from {@code in} to {@code out} until EOF or error.
     * Returns the number of bytes moved.
     */
    public static long pump(InputStream in, OutputStream out) {
        AtomicLong total = new AtomicLong(0);
        byte[] buf = new byte[16 * 1024];
        int n;
        try {
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                out.flush();
                total.addAndGet(n);
            }
        } catch (Exception e) {
            // EOF or peer reset — stop the pump silently
        } finally {
            try { out.flush(); } catch (Exception ignored) {}
        }
        return total.get();
    }

    /**
     * Bidirectional relay between two streams. Spawns two pump threads,
     * blocks until EITHER side hits EOF, then closes both ends.
     */
    public static void relayBidirectional(Socket a, Socket b) {
        if (a == null || b == null) {
            closeQuietly(a);
            closeQuietly(b);
            return;
        }
        Thread t1 = new Thread(() -> {
            try (InputStream in = a.getInputStream();
                 OutputStream out = b.getOutputStream()) {
                pump(in, out);
            } catch (Exception ignored) {}
            closeQuietly(b);
        }, "relay-a->b");
        Thread t2 = new Thread(() -> {
            try (InputStream in = b.getInputStream();
                 OutputStream out = a.getOutputStream()) {
                pump(in, out);
            } catch (Exception ignored) {}
            closeQuietly(a);
        }, "relay-b->a");
        t1.setDaemon(true);
        t2.setDaemon(true);
        t1.start();
        t2.start();
        try { t1.join(); } catch (InterruptedException ignored) {}
        try { t2.join(500); } catch (InterruptedException ignored) {}
    }

    public static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try { c.close(); } catch (Exception ignored) {}
    }

    public static void closeQuietly(Socket s) {
        if (s == null) return;
        try { s.close(); } catch (Exception ignored) {}
    }

    /**
     * Parse a UUID string (canonical 8-4-4-4-12 hex OR bare 32 hex) into
     * 16 raw bytes. Throws if the input is not a valid UUID.
     */
    public static byte[] uuidToBytes(String uuid) {
        if (uuid == null) throw new IllegalArgumentException("uuid is null");
        String t = uuid.trim().replace("-", "");
        if (t.length() != 32 || !t.matches("(?i)^[0-9a-f]{32}$")) {
            throw new IllegalArgumentException("not a valid UUID: " + uuid);
        }
        byte[] out = new byte[16];
        for (int i = 0; i < 16; i++) {
            out[i] = (byte) Integer.parseInt(t.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    /** Big-endian 16-bit encode. */
    public static byte[] u16be(int v) {
        return new byte[]{ (byte) (v >>> 8), (byte) v };
    }

    /** Big-endian 64-bit encode. */
    public static byte[] u64be(long v) {
        byte[] out = new byte[8];
        for (int i = 7; i >= 0; i--) {
            out[i] = (byte) (v & 0xFF);
            v >>>= 8;
        }
        return out;
    }

    public static byte[] u64le(long v) {
        byte[] out = new byte[8];
        for (int i = 0; i < 8; i++) {
            out[i] = (byte) (v & 0xFF);
            v >>>= 8;
        }
        return out;
    }

    /**
     * Address payload: [type=1] + 4 bytes IPv4, [type=3] + 1-byte len +
     * domain bytes, or [type=2] + 16 bytes IPv6.
     *
     * <p>Followed everywhere by a 2-byte big-endian port.
     *
     * <p>Returns the bytes for the address+port chunk; the caller must
     * prepend the 1-byte type and append the 2-byte port.
     *
     * <p>For simplicity this implementation always sends DOMAIN (type=3)
     * all accept this.
     */
    public static byte[] encodeAddress(String host, int port) {
        byte[] hostBytes;
        byte type;
        byte[] ip4 = tryParseIpv4(host);
        if (ip4 != null) {
            type = 0x01;
            hostBytes = ip4;
        } else {
            byte[] ip6 = tryParseIpv6(host);
            if (ip6 != null) {
                type = 0x03;  // 0x03 = IPv6 in this encoding (SOCKS5 uses 0x04)
                hostBytes = ip6;
            } else {
                type = 0x03;  // DOMAIN
                byte[] d = host.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                hostBytes = new byte[d.length + 1];
                hostBytes[0] = (byte) d.length;
                System.arraycopy(d, 0, hostBytes, 1, d.length);
            }
        }
        byte[] out = new byte[1 + hostBytes.length + 2];
        out[0] = type;
        System.arraycopy(hostBytes, 0, out, 1, hostBytes.length);
        // 2-byte BE port
        out[1 + hostBytes.length]     = (byte) (port >>> 8);
        out[1 + hostBytes.length + 1] = (byte) port;
        return out;
    }

    private static byte[] tryParseIpv4(String s) {
        try {
            InetAddress a = InetAddress.getByName(s);
            if (a instanceof java.net.Inet4Address && s.equals(a.getHostAddress())) {
                return a.getAddress();
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static byte[] tryParseIpv6(String s) {
        try {
            InetAddress a = InetAddress.getByName(s);
            if (a instanceof java.net.Inet6Address) {
                return a.getAddress();
            }
        } catch (Exception ignored) {}
        return null;
    }

    /**
     * All-trusting manager — only used when the user enables allowInsecure
     * on a per-method basis. NEVER the default.
     */
    private static final class InsecureTrustManager implements X509TrustManager {
        @Override public void checkClientTrusted(X509Certificate[] c, String s) {}
        @Override public void checkServerTrusted(X509Certificate[] c, String s) {}
        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }
}
