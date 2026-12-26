package com.nusantara.mdevz.tunnel;

import com.nusantara.mdevz.logger.SkStatus;
import com.trilead.ssh2.ProxyData;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import javax.net.ssl.HandshakeCompletedEvent;
import javax.net.ssl.HandshakeCompletedListener;
import javax.net.ssl.SSLSocket;

public class SSLTunnelProxy implements ProxyData {

  private String stunnelServer;
  private int stunnelPort = 443;
  private String stunnelHostSNI;
  private Socket mSocket;

  public SSLTunnelProxy(String server, int port, String hostSni) {
    this.stunnelServer = server;
    this.stunnelPort = port;
    this.stunnelHostSNI = hostSni;
  }

  class HandshakeTunnelCompletedListener implements HandshakeCompletedListener {
    private final String val$host;
    private final int val$port;
    private final SSLSocket val$sslSocket;

    HandshakeTunnelCompletedListener(String str, int i, SSLSocket sSLSocket) {
      this.val$host = str;
      this.val$port = i;
      this.val$sslSocket = sSLSocket;
    }

    public void handshakeCompleted(HandshakeCompletedEvent handshakeCompletedEvent) {
      SkStatus.logWarning(new StringBuffer().append("Enable Protocols : ")
          .append(Arrays.toString(val$sslSocket.getSupportedProtocols())).toString());
      SkStatus.logInfo("Protocol : " + handshakeCompletedEvent.getSession().getProtocol());
      SkStatus.logInfo("CipherSuite : " + handshakeCompletedEvent.getSession().getCipherSuite());
      SkStatus.logInfo(new StringBuffer().append("<b>Established ")
          .append(handshakeCompletedEvent.getSession().getProtocol()).append(" connection ")
          .append(" using ").append(handshakeCompletedEvent.getCipherSuite()).append("</b>")
          .toString());
    }
  }

  @Override
  public Socket openConnection(String hostname, int port, int connectTimeout, int readTimeout)
      throws IOException {
    int cTimeout = connectTimeout > 0 ? connectTimeout : 10000;
    int rTimeout = readTimeout > 0 ? readTimeout : 15000;

    // 1) ONE single TCP connection (KPN pattern). NO dummy HTTPS request. NO abandoned socket.
    Socket raw = new Socket();
    com.trilead.ssh2.transport.TransportManager.applySocketBufferTuning(raw);
    raw.connect(new InetSocketAddress(stunnelServer, stunnelPort), cTimeout);
    raw.setSoTimeout(rTimeout);

    // 2) TLS layered ON TOP of that same connected socket.
    SSLSocket ssl;
    try {
      TLSSocketFactory tsf = new TLSSocketFactory();
      ssl = (SSLSocket) tsf.createSocket(raw, stunnelServer, stunnelPort, true);
    } catch (IOException ioe) {
      throw ioe;
    } catch (Exception e) {
      throw new IOException("Could not wrap TLS: " + e.toString());
    }

    // FIX: set the SNI properly via SSLParameters.setServerNames(SNIHostName). The old
    // reflection `setHostname` does not exist on modern Android/JDK and was silently swallowed.
    String sniHost = (stunnelHostSNI != null && !stunnelHostSNI.isEmpty()) ? stunnelHostSNI
        : hostname;
    TunnelSniHelper.applySni(ssl, sniHost);

    try {
      ssl.setEnabledProtocols(new String[] { "TLSv1.2", "TLSv1.3" });
    } catch (IllegalArgumentException e) {
      ssl.setEnabledProtocols(new String[] { "TLSv1.2" });
    }

    ssl.addHandshakeCompletedListener(
        new HandshakeTunnelCompletedListener(stunnelServer, stunnelPort, ssl));
    ssl.startHandshake();
    ssl.setKeepAlive(true);
    ssl.setTcpNoDelay(true);
    mSocket = ssl;

    return ssl;
  }

  @Override
  public void close() {
    try {
      if (mSocket != null) {
        mSocket.close();
      }
    } catch (IOException e) {
    }
  }
}