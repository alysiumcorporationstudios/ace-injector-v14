package com.nusantara.mdevz.tunnel;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SNIServerName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import java.util.Collections;
import java.util.List;

/**
 * Properly sets the SNI on an SSLSocket using the modern {@code SSLParameters.setServerNames}
 * API (available since JDK 8 / Android API 24+).
 *
 * <p>The original Nusantara project code in {@link SSLProxy}, {@link SSLTunnelProxy},
 * {@link SSLRemoteProxy} and {@link NativeTLSProxy} tried to set the SNI via:</p>
 *
 * <pre>
 *   ssl.getClass().getMethod("setHostname", String.class).invoke(ssl, sniHost);
 * </pre>
 *
 * <p>That method only ever existed on the old Harmony/early-Android OpenSSLSocketImpl. It
 * does NOT exist on modern Android (Conscrypt - {@code com.android.org.conscrypt.OpenSSLSocketImpl})
 * nor on stock OpenJDK. The reflection call therefore throws
 * {@link NoSuchMethodException}, which the surrounding {@code catch (Throwable e) {}}
 * swallowed silently.</p>
 *
 * <p>As a consequence the SNI actually sent in the TLS ClientHello defaulted to whatever
 * {@link javax.net.ssl.SSLSocketFactory#createSocket(Socket, String, int, boolean) createSocket}
 * was called with - i.e. {@code stunnelServer} (the SSH server host). When the user
 * configures a "front host" pattern (TCP to host A, SNI = host B, HTTP Host = host B),
 * the wire SNI ended up being host A while the HTTP Host header was host B - the
 * mismatched SNI/Host pair is rejected by CDNs / WAFs with
 * {@code HTTP/1.1 403 Forbidden}.</p>
 *
 * <p>This helper uses the official {@code SSLParameters.setServerNames(SNIHostName)} API
 * which is supported by every JDK 8+ and every Android API 24+ device. It also falls
 * back to reflection only if the modern API throws (it never will on supported
 * platforms, but it keeps the helper defensive on very old or very weird runtimes).</p>
 */
public final class TunnelSniHelper {

    private TunnelSniHelper() { /* utility class */ }

    /**
     * Set the SNI server name on the given (still un-handshaken) SSLSocket.
     *
     * @param ssl     the SSLSocket to configure
     * @param sniHost the hostname to advertise in the TLS ClientHello SNI extension
     */
    public static void applySni(SSLSocket ssl, String sniHost) {
        if (ssl == null || sniHost == null || sniHost.isEmpty()) {
            return;
        }

        // Preferred path - works on every modern JDK and Android API 24+.
        try {
            SSLParameters params = ssl.getSSLParameters();
            List<SNIServerName> serverNames = Collections.singletonList(new SNIHostName(sniHost));
            params.setServerNames(serverNames);
            ssl.setSSLParameters(params);
            return;
        } catch (Throwable t) {
            // fall through to reflection - some embedded/old runtimes reject SNIHostName.
        }

        // Last-ditch fallback - keep the legacy reflection attempt so that the same call
        // site still works if for any reason the modern API is unavailable.
        try {
            ssl.getClass().getMethod("setHostname", String.class).invoke(ssl, sniHost);
        } catch (Throwable ignore) {
            // Cannot set SNI - the handshake will proceed with whatever host
            // createSocket() used. Out of our hands at this point.
        }
    }
}
