package com.nusantara.mdevz.tunnel;

import com.nusantara.mdevz.logger.SkStatus;
import com.trilead.ssh2.ProxyData;
import com.trilead.ssh2.transport.ClientServerHello;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.net.Socket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Native TLS engine (additive class - existing proxies are untouched). Used only when the "Native TLS Engine" toggle is enabled in Settings. - payload == null -> pure TLS wrap (like SSLTunnelProxy / stunnel). - payload != null -> TLS + WebSocket upgrade (like SSLProxy).
 */
public class NativeTLSProxy implements ProxyData {
  private String stunnelServer;
  private int stunnelPort;
  private String stunnelHostSNI;
  private String requestPayload;
  private Socket mSocket;

  public NativeTLSProxy(String server, int port, String sni, String payload) {
    this.stunnelServer = server;
    this.stunnelPort = port;
    this.stunnelHostSNI = sni;
    this.requestPayload = payload;
  }

  @Override
  public Socket openConnection(String hostname, int port, int connectTimeout, int readTimeout)
      throws IOException {
    int cTimeout = connectTimeout > 0 ? connectTimeout : 10000;
    int rTimeout = readTimeout > 0 ? readTimeout : 15000;

    Socket raw = new Socket();
    com.trilead.ssh2.transport.TransportManager.applySocketBufferTuning(raw);
    raw.connect(new InetSocketAddress(stunnelServer, stunnelPort), cTimeout);
    raw.setSoTimeout(rTimeout);

    // Native Android TLS (no custom factory, no forced TLSv1)
    SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
    SSLSocket ssl = (SSLSocket) factory.createSocket(raw, stunnelServer, stunnelPort, true);

    // FIX: set the SNI properly via SSLParameters.setServerNames(SNIHostName). The old
    // reflection `setHostname` does not exist on modern Android/JDK and was silently swallowed.
    String sni = (stunnelHostSNI != null && !stunnelHostSNI.isEmpty()) ? stunnelHostSNI : hostname;
    TunnelSniHelper.applySni(ssl, sni);

    // Modern protocols with safe fallback
    try {
      ssl.setEnabledProtocols(new String[] { "TLSv1.2", "TLSv1.3" });
    } catch (IllegalArgumentException e) {
      ssl.setEnabledProtocols(new String[] { "TLSv1.2" });
    }

    ssl.startHandshake();
    SkStatus.logInfo("<strong>Native TLS : " + ssl.getSession().getProtocol() + " | "
        + ssl.getSession().getCipherSuite() + "</strong>");

    ssl.setKeepAlive(true);
    ssl.setTcpNoDelay(true);
    mSocket = ssl;

    // WebSocket upgrade only if a payload exists
    if (requestPayload != null && !requestPayload.isEmpty()) {
      String request = TunnelUtils.formatCustomPayload(hostname, port, requestPayload);
      OutputStream out = ssl.getOutputStream();
      if (!TunnelUtils.splitsni(request, out)) {
        try {
          out.write(request.getBytes("ISO-8859-1"));
        } catch (UnsupportedEncodingException e) {
          out.write(request.getBytes());
        }
        out.flush();
      }

      byte[] buffer = new byte[1024];
      InputStream in = ssl.getInputStream();
      int len = ClientServerHello.readLineRN(in, buffer);
      String firstLine;
      try {
        firstLine = new String(buffer, 0, len, "ISO-8859-1");
      } catch (UnsupportedEncodingException e) {
        firstLine = new String(buffer, 0, len);
      }
      SkStatus.logInfo("<strong>" + firstLine + "</strong>");

      if (!firstLine.contains("101")) {
        throw new IOException("WebSocket upgrade failed : " + firstLine);
      }
      // drain remaining headers
      while ((len = ClientServerHello.readLineRN(in, buffer)) != 0) {
      }
    }

    return mSocket;
  }

  @Override
  public void close() {
    if (mSocket != null) {
      try {
        mSocket.close();
      } catch (IOException e) {
      }
    }
  }
}