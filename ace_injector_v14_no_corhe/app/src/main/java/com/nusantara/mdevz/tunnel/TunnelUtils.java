package com.nusantara.mdevz.tunnel;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import java.util.LinkedHashMap;
import java.io.UnsupportedEncodingException;
import java.util.regex.Pattern;
import java.io.OutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Enumeration;
import java.net.NetworkInterface;
import java.net.InetAddress;
import java.net.SocketException;
import java.net.Inet4Address;
import java.util.regex.Matcher;
import java.util.Set;
import java.net.URL;
import java.net.URLConnection;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import com.trilead.ssh2.transport.TransportManager;
import java.io.InputStream;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.util.*;

public class TunnelUtils {
  public static Map<String, CharSequence> BBCODES_LIST;

  // FIX: Realistic Browser User-Agents to prevent 403 Forbidden from WAF/CDN
  private static final String[] USER_AGENTS = {
      "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/116.0.0.0 Mobile Safari/537.36",
      "Mozilla/5.0 (Linux; Android 12; SM-G991B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/115.0.0.0 Mobile Safari/537.36",
      "Mozilla/5.0 (Linux; Android 11; Redmi Note 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Mobile Safari/537.36",
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/116.0.0.0 Safari/537.36" };

  private static String getRandomUserAgent() {
    return USER_AGENTS[new Random().nextInt(USER_AGENTS.length)];
  }

  public static String formatCustomPayload(String host, int port, String payload) {
    // FIX: use java.util.LinkedHashMap (JDK-pure) instead of androidx.core.util.ArrayMap.
    // Behavior is identical for our use case (iteration order = insertion order) but this lets
    // the class be unit-tested on stock JDK without an Android runtime.
    BBCODES_LIST = new LinkedHashMap<>();

    BBCODES_LIST.put("[method]", "CONNECT");
    BBCODES_LIST.put("[host]", host);
    BBCODES_LIST.put("[port]", Integer.toString(port));
    BBCODES_LIST.put("[host_port]", String.format("%s:%d", host, port));
    BBCODES_LIST.put("[protocol]", "HTTP/1.1"); // Changed from HTTP/1.0 to HTTP/1.1 for better compatibility
    BBCODES_LIST.put("[ssh]", String.format("%s:%d", host, port));

    BBCODES_LIST.put("[crlf]", "\r\n");
    BBCODES_LIST.put("[cr]", "\r");
    BBCODES_LIST.put("[lf]", "\n");
    BBCODES_LIST.put("[lfcr]", "\n\r");

    // para corrigir bugs
    BBCODES_LIST.put("\\n", "\n");
    BBCODES_LIST.put("\\r", "\r");

    // FIX: Replaced System.getProperty("http.agent") [Dalvik] with a real Browser UA
    BBCODES_LIST.put("[ua]", getRandomUserAgent());

    if (!payload.isEmpty()) {
      for (String key : BBCODES_LIST.keySet()) {
        String lowerKey = key.toLowerCase();
        payload = payload.replace(lowerKey, BBCODES_LIST.get(key));
        // Also replace original case just in case
        payload = payload.replace(key, BBCODES_LIST.get(key));
      }

      // add rotate e random
      payload = parseRandom(parseRotate(payload));
    }

    return payload;
  }

  public static boolean injectSplitPayload(String requestPayload, OutputStream out)
      throws IOException {
    if (requestPayload.contains("[delay_split]")) {
      String[] split = requestPayload.split(Pattern.quote("[delay_split]"));

      for (int n = 0; n < split.length; n++) {
        String str = split[n];

        if (!injectSimpleSplit(str, out)) {
          try {
            out.write(str.getBytes("ISO-8859-1"));
          } catch (UnsupportedEncodingException e2) {
            out.write(str.getBytes());
          }
          out.flush();
        }

        if (!splitsni(str, out)) {
          try {
            out.write(str.getBytes("ISO-8859-1"));
          } catch (UnsupportedEncodingException e2) {
            out.write(str.getBytes());
          }
          out.flush();
        }
        // cria delay
        try {
          if (n != (split.length - 1))
            Thread.sleep(1000);
        } catch (InterruptedException e) {
        }
      }

      return true;
    } else if (injectSimpleSplit(requestPayload, out)) {
      return true;
    }

    return false;
  }

  private static boolean injectSimpleSplit(String requestPayload, OutputStream out)
      throws IOException {
    if (requestPayload.contains("[split]")) {
      String[] split2 = requestPayload.split(Pattern.quote("[split]"));

      for (int i = 0; i < split2.length; i++) {
        try {
          out.write(split2[i].getBytes("ISO-8859-1"));
        } catch (UnsupportedEncodingException e2) {
          out.write(split2[i].getBytes());
        }
        out.flush();
      }

      return true;
    }

    return false;
  }

  public static boolean splitsni(String requestsni, OutputStream out) throws IOException {
    if (requestsni.contains("[sni_split]")) {
      String[] split = requestsni.split(Pattern.quote("[sni_split]"));

      for (int n = 0; n < split.length; n++) {
        String str = split[n];

        if (!splitsni(str, out)) {
          try {
            out.write(str.getBytes("ISO-8859-1"));
          } catch (UnsupportedEncodingException e2) {
            out.write(str.getBytes());
          }
          out.flush();
        }

        if (!splitsni(str, out)) {
          try {
            out.write(str.getBytes("ISO-8859-1"));
          } catch (UnsupportedEncodingException e2) {
            out.write(str.getBytes());
          }
          out.flush();
        }
        // cria delay
        try {
          if (n != (split.length - 1))
            Thread.sleep(1000);
        } catch (InterruptedException e) {
        }
      }

      return true;
    } else if (injectSimpleSplit(requestsni, out)) {
      return true;
    }

    return false;
  }

  /**
   * Rotate
   */

  private static Map<Integer, Integer> lastRotateList = new LinkedHashMap<>();
  private static String lastPayload = "";

  public static String parseRotate(String payload) {
    Matcher match = Pattern.compile("\\[rotate=(.*?)\\]").matcher(payload);

    // limpa dados quando a payload fôr alterada
    if (!lastPayload.equals(payload)) {
      restartRotateAndRandom();
      lastPayload = payload;
    }

    int i = 0;
    while (match.find()) {
      String group = match.group(1);

      String[] split = group.split(";");
      if (split.length <= 0)
        continue;

      int split_key;
      if (lastRotateList.containsKey(i)) {
        split_key = lastRotateList.get(i) + 1;
        if (split_key >= split.length) {
          split_key = 0;
        }
      } else {
        split_key = 0;
      }

      String host = split[split_key];

      payload = payload.replace(match.group(0), host);

      lastRotateList.put(i, split_key);

      i++;
    }

    return payload;
  }

  /**
   * Random
   */

  public static String parseRandom(String payload) {
    Matcher match = Pattern.compile("\\[random=(.*?)\\]").matcher(payload);

    int i = 0;
    while (match.find()) {
      String group = match.group(1);

      String[] split = group.split(";");
      if (split.length <= 0)
        continue;

      Random r = new Random();
      int split_key = r.nextInt(split.length);

      if (split_key >= split.length || split_key < 0) {
        split_key = 0;
      }

      String host = split[split_key];

      payload = payload.replace(match.group(0), host);

      i++;
    }

    return payload;
  }

  public static void restartRotateAndRandom() {
    lastRotateList.clear();
  }

  public static boolean isNetworkOnline(Context context) {
    ConnectivityManager manager = (ConnectivityManager) context
        .getSystemService(context.CONNECTIVITY_SERVICE);
    NetworkInfo networkInfo = manager.getActiveNetworkInfo();

    return (networkInfo != null && networkInfo.isConnectedOrConnecting());
  }

  public static String getLocalIpAddress() {
    try {
      for (Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces(); en
          .hasMoreElements();) {
        NetworkInterface intf = en.nextElement();
        for (Enumeration<InetAddress> enumIpAddr = intf.getInetAddresses(); enumIpAddr
            .hasMoreElements();) {
          InetAddress inetAddress = enumIpAddr.nextElement();
          if (!inetAddress.isLoopbackAddress() && inetAddress instanceof Inet4Address) {
            String sAddr = inetAddress.getHostAddress();

            return sAddr.toString();
          }
        }
      }
    } catch (SocketException ex) {
      return "ERROR Obtaining IP";
    }
    return "No IP Available";
  }

  public static boolean isActiveVpn(Context mContext) {
    ConnectivityManager cm = (ConnectivityManager) mContext
        .getSystemService(Context.CONNECTIVITY_SERVICE);

    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
      Network network = cm.getActiveNetwork();
      NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);

      return (capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN));
    } else {
      NetworkInfo info = cm.getNetworkInfo(ConnectivityManager.TYPE_VPN);

      return (info != null && info.isConnectedOrConnecting());
    }
  }
}