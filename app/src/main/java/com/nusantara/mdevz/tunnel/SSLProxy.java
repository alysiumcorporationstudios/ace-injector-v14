package com.nusantara.mdevz.tunnel;

import com.nusantara.mdevz.logger.SkStatus;
import com.trilead.ssh2.ProxyData;
import com.trilead.ssh2.crypto.Base64;
import com.trilead.ssh2.transport.ClientServerHello;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import javax.net.ssl.HandshakeCompletedEvent;
import javax.net.ssl.HandshakeCompletedListener;
import javax.net.ssl.SSLSocket;

public class SSLProxy implements ProxyData {

  private String proxyUser;
  private String proxyPass;
  private String requestsni;
  private String stunnelServer;
  private int stunnelPort = 443;
  private String stunnelHostSNI;
  private Socket mSocket;

  public SSLProxy(String server, int port, String sni, String requestsni) {
    this.stunnelServer = server;
    this.stunnelPort = port;
    this.stunnelHostSNI = sni;
    this.proxyUser = null;
    this.proxyPass = null;
    this.requestsni = requestsni;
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

    // FIX: set the SNI properly using SSLParameters.setServerNames(SNIHostName).
    // The old code used `ssl.getClass().getMethod("setHostname", String.class)` via reflection,
    // but that method does NOT exist on modern Android (Conscrypt) nor stock JDK - the
    // NoSuchMethodException was silently swallowed by an empty catch, and the SNI override
    // was lost. As a result the wire SNI defaulted to `stunnelServer` (the SSH server) while
    // the HTTP Host header was the user's custom SNI -> SNI/Host mismatch -> HTTP 403 from CDN.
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

    // 3) Send the WebSocket payload over the TLS socket
    String request = getRequestPayload(hostname, port);
    OutputStream out = ssl.getOutputStream();
    if (!TunnelUtils.splitsni(request, out)) {
      try {
        out.write(request.getBytes("ISO-8859-1"));
      } catch (UnsupportedEncodingException e) {
        out.write(request.getBytes());
      }
      out.flush();
    }

    // 4) Read the upgrade response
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

    if (!firstLine.startsWith("HTTP/") || !firstLine.contains("101")) {
      throw new IOException("WebSocket connection failed. Server response: " + firstLine);
    }

    // drain remaining headers
    while ((len = ClientServerHello.readLineRN(in, buffer)) != 0) {
    }

    return ssl;
  }

  private String getRequestPayload(String sni, int port) {
    String payload = this.requestsni;
    if (payload != null) {
      payload = TunnelUtils.formatCustomPayload(sni, port, payload);
    } else {
      StringBuffer sb = new StringBuffer();
      sb.append("CONNECT ");
      sb.append(sni);
      sb.append(':');
      sb.append(port);
      sb.append(" HTTP/1.1\r\n");
      if (!(this.proxyUser == null || this.proxyPass == null)) {
        char[] encoded;
        String credentials = this.proxyUser + ":" + this.proxyPass;
        try {
          encoded = Base64.encode(credentials.getBytes("ISO-8859-1"));
        } catch (UnsupportedEncodingException e) {
          encoded = Base64.encode(credentials.getBytes());
        }
        sb.append("Proxy-Authorization: Basic ");
        sb.append(encoded);
        sb.append("\r\n");
      }
      sb.append("Upgrade: websocket\r\n");
      sb.append("Connection: Upgrade\r\n");
      sb.append("\r\n");
      payload = sb.toString();
    }
    return payload;
  }

  @Override
  public void close() {
    if (mSocket == null)
      return;
    try {
      mSocket.close();
    } catch (IOException e) {
      /* failed */
    }
  }
}