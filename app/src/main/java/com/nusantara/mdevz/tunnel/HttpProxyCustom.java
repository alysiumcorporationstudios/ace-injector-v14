package com.nusantara.mdevz.tunnel;

import android.content.Context;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.TunnelUtils;
import com.trilead.ssh2.ProxyData;
import com.trilead.ssh2.crypto.Base64;
import com.trilead.ssh2.transport.ClientServerHello;
import com.trilead.ssh2.transport.TransportManager;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import vpn.aceinjector.pro.by.toxicdeemodder.R;

/**
 * By Skank3r
 */
public class HttpProxyCustom implements ProxyData {

  private final String proxyHost;
  private final String proxyPass;
  private final int proxyPort;
  private final String proxyUser;
  private final String requestPayload;
  private boolean modoDropbear = false;

  private Socket sock;
  private Context mContext;

  public HttpProxyCustom(String proxyHost, int proxyPort, Context context) {
    this(proxyHost, proxyPort, null, null, context);
  }

  public HttpProxyCustom(String proxyHost, int proxyPort, String proxyUser, String proxyPass,
      Context context) {
    this(proxyHost, proxyPort, proxyUser, proxyPass, null, false, context);
  }

  public HttpProxyCustom(String proxyHost, int proxyPort, String proxyUser, String proxyPass,
      String requestPayload, boolean modoDropbear, Context context) {
    if (proxyHost == null) {
      throw new IllegalArgumentException("proxyHost must be non-null");
    } else if (proxyPort < 0) {
      throw new IllegalArgumentException("proxyPort must be non-negative");
    } else {
      this.proxyHost = proxyHost;
      this.proxyPort = proxyPort;
      this.proxyUser = proxyUser;
      this.proxyPass = proxyPass;
      this.requestPayload = requestPayload;
      this.modoDropbear = modoDropbear;
      this.mContext = context;
    }
  }

  @Override
  public Socket openConnection(String hostname, int port, int connectTimeout, int readTimeout)
      throws IOException {
    sock = new Socket();
    TransportManager.applySocketBufferTuning(sock);

    // FIX: stage logging so it is always visible where the connection stalls
    SkStatus.logInfo("Proxy : connecting to " + this.proxyHost + ":" + this.proxyPort + " ...");
    long t0 = System.currentTimeMillis();

    InetAddress addr;
    try {
      addr = TransportManager.createInetAddress(this.proxyHost);
    } catch (java.net.UnknownHostException e) {

      throw new IOException("Proxy : connection failed");
    }
    try {
      sock.connect(new InetSocketAddress(addr, this.proxyPort), connectTimeout);
    } catch (java.net.SocketTimeoutException e) {
      throw new IOException("Proxy : TCP connect to " + this.proxyHost + ":" + this.proxyPort
          + " timed out - this network is not routing traffic to that host "
          + "(typical of zero-data / zero-rated SIM firewalls).");
    }
    SkStatus.logInfo("Proxy : connected in " + (System.currentTimeMillis() - t0) + " ms");
    sock.setSoTimeout(readTimeout);

    SkStatus.logInfo(R.string.state_proxy_running);

    String requestPayload = getRequestPayload(hostname, port);

    // anti vpn sniffer
    if (TunnelUtils.isActiveVpn(mContext)) {
      SkStatus.logInfo(
          "<strong>" + mContext.getString(R.string.error_vpn_sniffer_detected) + "</strong>");

      throw new IOException("error detected");
    }

    // SkStatus.logInfo(R.string.state_proxy_inject);

    OutputStream out = sock.getOutputStream();

    SkStatus.logInfo("Proxy : sending payload ...");

    // suporte a [split] na payload
    if (!TunnelUtils.injectSplitPayload(requestPayload, out)) {
      try {
        out.write(requestPayload.getBytes("ISO-8859-1"));
      } catch (UnsupportedEncodingException e2) {
        out.write(requestPayload.getBytes());
      }
      out.flush();
    }

    // suporta Dropbear (SSH + PAYLOAD)
    if (modoDropbear) {
      return sock;
    }

    byte[] buffer = new byte[1024];
    InputStream in = sock.getInputStream();

    // FIX: log that we are now waiting - this is the stage that silently hangs
    // when the carrier black-holes the connection
    SkStatus.logInfo("Proxy : waiting for response ...");

    int len;
    try {
      // lê primeira linha
      len = ClientServerHello.readLineRN(in, buffer);
    } catch (java.net.SocketTimeoutException e) {
      throw new IOException("Proxy : no response (timeout) - the network accepted the connection "
          + "but never answered. If you are on a zero-data SIM the carrier is dropping this tunnel.");
    }

    String httpReponseFirstLine = "";
    try {
      httpReponseFirstLine = new String(buffer, 0, len, "ISO-8859-1");
    } catch (UnsupportedEncodingException e3) {
      httpReponseFirstLine = new String(buffer, 0, len);
    }

    StringBuilder sb = new StringBuilder();
    sb.append("<strong>");
    sb.append(httpReponseFirstLine);
    sb.append("</strong>");
    SkStatus.logInfo(sb.toString());

    /*
     * FIX: honest and crash-safe HTTP status handling.
     *
     * The old code did three bad things: 1) parsed the status with substring(9,12), which crashes with StringIndexOutOfBoundsException on any non-standard first line; 2) when the carrier answered 403/407 (blocked) it faked a "200 OK" ("Auto Replace Header") and continued anyway; 3) it wrote junk bytes ("HTTP/1.0 200 Connection established\\\\") to the carrier socket and then handed the socket to the SSH layer, which then tried to read an SSH-2.0 banner out of the carrier's HTML block page - producing the confusing "SSH-2.0 / malformed identification" errors.
     */
    int status = parseHttpStatus(httpReponseFirstLine);

    if (status == 403 || status == 407) {
      throw new IOException("Blocked : the network proxy answered HTTP " + status
          + " for this tunnel request. This network (e.g. a zero-data / zero-rated SIM)"
          + " is refusing the connection - no setting change can bypass it.");
    }

    if (status == 200) {
      // drain remaining headers and hand the socket to the SSH layer
      while ((len = ClientServerHello.readLineRN(in, buffer)) != 0) {
      }
      return sock;
    }

    // unexpected status - log it clearly and still try (tolerant behaviour)
    if (status != 0) {
      SkStatus.logWarning(
          "Proxy : unexpected response status " + status + " - trying to continue anyway");
    }

    while ((len = ClientServerHello.readLineRN(in, buffer)) != 0) {
      try {
        SkStatus.logDebug(new String(buffer, 0, len, "ISO-8859-1"));
      } catch (UnsupportedEncodingException e3) {
        // ignore
      }
    }

    return sock;
  }

  /**
   * FIX: safe HTTP status parser. Accepts "HTTP/1.1 403 Forbidden", "HTTP/1.0 200 Connection established" etc. Returns 0 when unknown.
   */
  private static int parseHttpStatus(String firstLine) {
    if (firstLine == null)
      return 0;
    String[] parts = firstLine.trim().split("\\s+");
    if (parts.length >= 2) {
      try {
        return Integer.parseInt(parts[1]);
      } catch (NumberFormatException e) {
        return 0;
      }
    }
    return 0;
  }

  private String getRequestPayload(String hostname, int port) {
    String payload = this.requestPayload;

    if (payload != null) {
      payload = TunnelUtils.formatCustomPayload(hostname, port, payload);
    } else {
      StringBuffer sb = new StringBuffer();

      sb.append("CONNECT ");
      sb.append(hostname);
      sb.append(':');
      sb.append(port);
      sb.append(" HTTP/1.0\r\n");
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
      sb.append("\r\n");

      payload = sb.toString();
    }

    return payload;
  }

  public void close() {
    if (sock == null)
      return;

    try {
      sock.close();
    } catch (IOException e) {
      /* failed */ }
  }

}
