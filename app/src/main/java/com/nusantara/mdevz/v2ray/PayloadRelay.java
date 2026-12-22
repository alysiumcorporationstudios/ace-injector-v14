package com.nusantara.mdevz.v2ray;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Local TCP relay used for the optional "Proxy + payload" feature.
 *
 * The Xray main outbound connects to this relay (plain TCP on loopback) instead
 * of the real server. For every accepted connection the relay:
 *   1. connects to the HTTP proxy (or directly to the target when no proxy),
 *   2. sends the user's payload with [host_port] and [crlf] placeholders
 *      expanded, e.g.:
 *      CONNECT [host_port] HTTP/1.1[crlf]Host: example.com:443[crlf][crlf]
 *   3. waits for the proxy's response headers,
 *   4. blind-pipes bytes both ways.
 * TLS (when configured) still happens end-to-end inside the tunnel.
 *
 * SECURITY: payloads and credentials are never logged; only connection state.
 */
public final class PayloadRelay {

    private static final AtomicBoolean running = new AtomicBoolean(false);
    private static ServerSocket server;
    private static Thread acceptThread;
    private static final Set<Socket> open = Collections.synchronizedSet(new HashSet<Socket>());
    private static volatile String lastError = null;
    private static volatile int port = -1;

    private PayloadRelay() {}

    public static boolean isRunning() {
        return running.get();
    }

    public static int port() {
        return port;
    }

    /** Error from the most recent upstream attempt, or null. */
    public static String lastError() {
        return lastError;
    }

    public static synchronized void clearError() {
        lastError = null;
    }

    /**
     * Starts the relay on a free loopback port.
     *
     * @param proxyHost nullable — when empty/blank the relay connects directly
     *                  to the target (payload-only mode).
     * @param target    host:port of the real V2Ray server.
     */
    public static synchronized int start(String proxyHost, int proxyPort,
                                         String targetHost, int targetPort,
                                         String payload) throws IOException {
        stop();
        lastError = null;

        final String pHost = proxyHost == null ? "" : proxyHost.trim();
        final String tHost = targetHost;
        final int tPort = targetPort;
        final String pl = payload == null ? "" : payload;

        server = new ServerSocket(0, 64, InetAddress.getLoopbackAddress());
        port = server.getLocalPort();
        running.set(true);

        acceptThread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (running.get()) {
                    try {
                        final Socket inbound = server.accept();
                        open.add(inbound);
                        Thread h = new Thread(new Runnable() {
                            @Override
                            public void run() {
                                handle(inbound, pHost, proxyPort, tHost, tPort, pl);
                            }
                        }, "v2relay-conn");
                        h.setDaemon(true);
                        h.start();
                    } catch (IOException e) {
                        if (running.get()) {
                            lastError = "relay accept failed";
                            break;
                        }
                    }
                }
            }
        }, "v2relay-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return port;
    }

    private static void handle(Socket inbound, String proxyHost, int proxyPort,
                               String targetHost, int targetPort, String payload) {
        Socket upstream = null;
        try {
            upstream = new Socket();
            if (proxyHost.length() > 0) {
                upstream.connect(new InetSocketAddress(proxyHost, proxyPort), 10000);
            } else {
                upstream.connect(new InetSocketAddress(targetHost, targetPort), 10000);
            }
            upstream.setTcpNoDelay(true);
            open.add(upstream);

            if (payload.trim().length() > 0) {
                boolean ok = handshake(upstream, proxyHost, targetHost, targetPort, payload);
                if (!ok) {
                    lastError = "payload handshake failed";
                    closeQuietly(inbound);
                    closeQuietly(upstream);
                    return;
                }
            }
            pipe(inbound, upstream);
        } catch (SocketTimeoutException e) {
            lastError = proxyHost.length() > 0
                    ? "proxy timed out" : "server timed out";
        } catch (IOException e) {
            String msg = e.getMessage() == null ? "connection failed" : e.getMessage();
            lastError = msg.toLowerCase(Locale.US);
        } finally {
            closeQuietly(inbound);
            closeQuietly(upstream);
            open.remove(inbound);
            if (upstream != null) open.remove(upstream);
        }
    }

    /** Sends the payload and drains the proxy response headers. */
    private static boolean handshake(Socket s, String proxyHost,
                                     String targetHost, int targetPort,
                                     String payload) throws IOException {
        String hostPort = targetHost + ":" + targetPort;
        String data = payload
                .replace("[host_port]", hostPort)
                .replace("[HOST_PORT]", hostPort)
                .replace("[crlf]", "\r\n")
                .replace("[CRLF]", "\r\n")
                .replace("[lf]", "\n")
                .replace("\\r\\n", "\r\n");
        OutputStream out = s.getOutputStream();
        out.write(data.getBytes("UTF-8"));
        out.flush();

        // Read until the end of the HTTP response headers, tolerating proxies
        // that answer with a minimal single line.
        InputStream in = s.getInputStream();
        s.setSoTimeout(10000);
        StringBuilder head = new StringBuilder();
        int c;
        try {
            while ((c = in.read()) >= 0) {
                head.append((char) c);
                String h = head.toString();
                if (h.endsWith("\r\n\r\n")) return true;
                if (h.endsWith("\n\n")) return true;
                if (head.length() > 16384) return true;
            }
        } catch (SocketTimeoutException e) {
            // Some payload servers never answer with headers before the
            // tunnel data starts; proceed so bytes can flow.
            return true;
        }
        return true;
    }

    private static void pipe(final Socket a, final Socket b) {
        Thread t1 = new Thread(new Runnable() {
            @Override
            public void run() {
                copy(a, b);
            }
        }, "v2relay-p1");
        Thread t2 = new Thread(new Runnable() {
            @Override
            public void run() {
                copy(b, a);
            }
        }, "v2relay-p2");
        t1.setDaemon(true);
        t2.setDaemon(true);
        t1.start();
        t2.start();
        try {
            t1.join();
            t2.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void copy(Socket from, Socket to) {
        byte[] buf = new byte[8192];
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (IOException ignored) {
        } finally {
            closeQuietly(to);
            closeQuietly(from);
        }
    }

    public static synchronized void stop() {
        running.set(false);
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        server = null;
        port = -1;
        synchronized (open) {
            for (Socket s : open) closeQuietly(s);
            open.clear();
        }
    }

    private static void closeQuietly(Socket s) {
        if (s == null) return;
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }
}
