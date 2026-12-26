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

public class SSLRemoteProxy implements ProxyData {

  private Socket mSocket;
  private String proxyPass;
  private String proxyUser;
  private String requestPayload;
  private String stunnelHostSNI;
  private int stunnelPort = 443;
  private String stunnelServer;

  public SSLRemoteProxy(String str, int i, String str2, String str3) {
    this.stunnelServer = str;
    this.stunnelPort = i;
    this.stunnelHostSNI = str2;
    this.proxyUser = null;
    this.proxyPass = null;
    this.requestPayload = str3;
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

    // 3) Send payload
    String request = getRequestPayload(hostname, hostname, port);
    OutputStream outputStream = ssl.getOutputStream();
    if (!TunnelUtils.injectSplitPayload(request, outputStream)) {
      try {
        outputStream.write(request.getBytes("ISO-8859-1"));
      } catch (UnsupportedEncodingException e) {
        outputStream.write(request.getBytes());
      }
      outputStream.flush();
    }

    // 4) Read upgrade response
    byte[] bArr = new byte[1024];
    InputStream inputStream = ssl.getInputStream();
    int readLineRN = ClientServerHello.readLineRN(inputStream, bArr);
    String firstLine;
    try {
      firstLine = new String(bArr, 0, readLineRN, "ISO-8859-1");
    } catch (UnsupportedEncodingException e2) {
      firstLine = new String(bArr, 0, readLineRN);
    }
    SkStatus.logInfo("<strong>" + firstLine + "</strong>");

    if (!firstLine.startsWith("HTTP/") || !firstLine.contains("101")) {
      throw new IOException("WebSocket connection failed. Server response: " + firstLine);
    }

    while ((readLineRN = ClientServerHello.readLineRN(inputStream, bArr)) != 0) {
    }

    return ssl;
  }

  private String getRequestPayload(String str, String str4, int i) {
    String str2 = this.requestPayload;
    if (str2 != null) {
      return TunnelUtils.formatCustomPayload(str, i, str2);
    }
    StringBuffer stringBuffer = new StringBuffer();
    stringBuffer.append("CONNECT ");
    stringBuffer.append(str);
    stringBuffer.append(':');
    stringBuffer.append(i);
    stringBuffer.append(" HTTP/1.1\r\n");
    if (!(this.proxyUser == null || this.proxyPass == null)) {
      char[] encode;
      str2 = this.proxyUser + ":" + this.proxyPass;
      try {
        encode = Base64.encode(str2.getBytes("ISO-8859-1"));
      } catch (UnsupportedEncodingException e) {
        encode = Base64.encode(str2.getBytes());
      }
      stringBuffer.append("Proxy-Authorization: Basic ");
      stringBuffer.append(encode);
      stringBuffer.append("\r\n");
    }
    stringBuffer.append("Upgrade: websocket\r\n");
    stringBuffer.append("Connection: Upgrade\r\n");
    stringBuffer.append("\r\n");
    return stringBuffer.toString();
  }

  @Override
  public void close() {
    if (this.mSocket != null) {
      try {
        this.mSocket.close();
      } catch (IOException e) {
      }
    }
  }
}