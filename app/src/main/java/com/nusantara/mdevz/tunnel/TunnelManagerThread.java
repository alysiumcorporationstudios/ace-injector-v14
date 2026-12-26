package com.nusantara.mdevz.tunnel;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.ProxyInfo;
import android.os.Build;
import android.os.Handler;
import android.preference.PreferenceManager;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import android.util.Log;
import android.widget.Toast;
import com.nusantara.mdevz.config.PasswordCache;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.vpn.TunnelState;
import com.nusantara.mdevz.tunnel.vpn.TunnelVpnManager;
import com.nusantara.mdevz.tunnel.vpn.TunnelVpnService;
import com.nusantara.mdevz.tunnel.vpn.TunnelVpnSettings;
import com.nusantara.mdevz.tunnel.vpn.VpnUtils;
import com.trilead.ssh2.Connection;
import com.trilead.ssh2.ConnectionMonitor;
import com.trilead.ssh2.DebugLogger;
import com.trilead.ssh2.DynamicPortForwarder;
import com.trilead.ssh2.InteractiveCallback;
import com.trilead.ssh2.KnownHosts;
import com.trilead.ssh2.ProxyData;
import com.trilead.ssh2.ServerHostKeyVerifier;
import com.trilead.ssh2.transport.TransportManager;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import vpn.aceinjector.pro.by.toxicdeemodder.R;

public class TunnelManagerThread implements Runnable, ConnectionMonitor, InteractiveCallback,
    ServerHostKeyVerifier, DebugLogger {
  private static final String TAG = TunnelManagerThread.class.getSimpleName();

  private OnStopCliente mListener;
  private Context mContext;
  private Handler mHandler;
  private Settings mConfig;
  private boolean mRunning = false, mStopping = false, mStarting = false;

  private CountDownLatch mTunnelThreadStopSignal;
  // private ConnectivityManager mCmgr;
  private Pinger pinger;

  public interface OnStopCliente {
    void onStop();
  }

  public TunnelManagerThread(Handler handler, Context context) {
    mContext = context;
    mHandler = handler;

    mConfig = new Settings(context);
  }

  public void setOnStopClienteListener(OnStopCliente listener) {
    mListener = listener;
  }

  @Override
  public void run() {

    mStarting = true;
    mTunnelThreadStopSignal = new CountDownLatch(1);

    // SkStatus.logInfo("<strong>" + mContext.getString(R.string.starting_service_ssh) + "</strong>");

    // ACE: V2Ray runs a SINGLE attempt — the copied v2rayNG service owns the
    // connection state (start/stop/failed via AceV2RayBridge) and must not be
    // driven by this SSH retry loop.
    final boolean isV2Ray = isV2RayType();

    int tries = 0;
    final int retryLimit = retryLimit();
    while (!mStopping) {
      try {
        if (!TunnelUtils.isNetworkOnline(mContext)) {
          SkStatus.updateStateString(SkStatus.SSH_AGUARDANDO_REDE,
              mContext.getString(R.string.state_nonetwork));

          SkStatus.logInfo(R.string.state_nonetwork);

          try {
            Thread.sleep(5000);
          } catch (InterruptedException e2) {
            stopAll();
            break;
          }
        } else {
          if (tries > 0)
            SkStatus.logInfo(
                "<strong>" + mContext.getString(R.string.state_reconnecting) + "</strong>");

          try {
            Thread.sleep(500);
          } catch (InterruptedException e2) {
            stopAll();
            break;
          }

          startClienteSSH();
          break;
        }
      } catch (Exception e) {
        String rawReason = e.getMessage() != null && !e.getMessage().trim().isEmpty()
            ? e.getMessage().trim() : e.getClass().getSimpleName();
        String reason = SkStatus.isConfigProtected() ? SkStatus.redactSensitive(rawReason) : rawReason;

        if (isV2Ray && !retryable(rawReason)) {
          if (!com.nusantara.injector.v2ray.AceV2RayBridge.wasFailureLogged()) {
            SkStatus.logError("<strong>Failed: " + reason + " — not retrying</strong>");
          }
          SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO, "Disconnected");
          closeSSH();
          break;
        }

        if (isHysteria2Type()) {
          // always show the core's real reason (it was hidden before)
          SkStatus.logError("<strong>Hysteria 2 failed: " + reason + "</strong>");
          if (!retryable(rawReason)
              || rawReason.toLowerCase(java.util.Locale.US).contains("wrong udp password")) {
            SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO, "Disconnected");
            closeSSH();
            break;
          }
        }

        SkStatus.logError("<strong>" + mContext.getString(R.string.state_disconnected)
            + "</strong> (" + reason + ")");
        closeSSH();

        tries++;
        if (tries > retryLimit) {
          SkStatus.logError("<strong>Failed: " + reason
              + " — stopped after " + retryLimit + " retries, not retrying</strong>");
          SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO, "Disconnected");
          break;
        }

        try {
          Thread.sleep(Math.min(15000L, 2000L * tries));
        } catch (InterruptedException e2) {
          stopAll();
          break;
        }
      }
    }

    mStarting = false;

    if (!mStopping) {
      try {
        mTunnelThreadStopSignal.await();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }

    if (mListener != null) {
      mListener.onStop();
    }
  }

  private int retryLimit() {
    try {
      if (!com.nusantara.injector.account.AccountManager.isPremium(mContext)) return 3;
      android.content.SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(mContext);
      int saved = 10;
      try {
        saved = Integer.parseInt(prefs.getString("retry_count", "10"));
      } catch (Throwable legacyOrInvalid) {
        try { saved = prefs.getInt("retry_count", 10); } catch (Throwable ignored) { }
      }
      return Math.max(1, Math.min(20, saved));
    } catch (Throwable ignored) {
      return 3;
    }
  }

  private boolean retryable(String reason) {
    if (reason == null) return true;
    String s = reason.toLowerCase(java.util.Locale.US);
    return !(s.contains("bad credential") || s.contains("authentication failed")
        || s.contains("auth failed") || s.contains("expired account")
        || s.contains("invalid config") || s.contains("417")
        || s.contains("200 ok") || s.contains("front mismatch"));
  }

  public void stopAll() {
    if (mStopping)
      return;

    // ACE: V2Ray disconnect must not show SSH texts ("Stopping SSH service").
    final boolean isV2Ray = isV2RayType();
    String stoppingMsg = isV2Ray
        ? "Stopping V2Ray service..."
        : isHysteria2Type() ? "Stopping Hysteria 2..."
        : mContext.getString(R.string.stopping_service_ssh);
    SkStatus.updateStateString(SkStatus.SSH_PARANDO, stoppingMsg);
    SkStatus.logInfo("<strong>" + stoppingMsg + "</strong>");

    new Thread(new Runnable() {
      @Override
      public void run() {
        mStopping = true;

        if (mTunnelThreadStopSignal != null)
          mTunnelThreadStopSignal.countDown();

        closeSSH();

        try {
          Thread.sleep(1000);
        } catch (InterruptedException e) {
        }

        SkStatus.updateStateString(SkStatus.SSH_DESCONECTADO,
            mContext.getString(R.string.state_disconnected));

        mRunning = false;
        mStarting = false;
        mReconnecting = false;
      }
    }).start();
  }

  /** Hysteria 2 (UDP/QUIC) client */
  private Hysteria2Client hy2;

  private boolean isHysteria2Type() {
    return mConfig.getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
        Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_HYSTERIA2;
  }

  protected void startClienteHysteria2() throws Exception {
    SharedPreferences prefs = mConfig.getPrefsPrivate();
    String bad = Hysteria2Client.validate(prefs);
    if (bad != null) {
      throw new Exception("invalid config: " + bad);
    }
    int localPort = Integer.parseInt(mConfig.getPrivString(Settings.PORTA_LOCAL_KEY));

    SkStatus.updateStateString(SkStatus.SSH_CONECTANDO, "Connecting to Hysteria 2 server...");
    SkStatus.logInfo("<strong>Starting Hysteria 2 (UDP/QUIC)</strong>");

    hy2 = new Hysteria2Client(mContext);
    hy2.setExitListener(new Hysteria2Client.ExitListener() {
      @Override
      public void onExit(String reason) {
        if (mStopping) return;
        SkStatus.logError("<strong>Hysteria 2 stopped: " + reason + "</strong>");
        stopAll();
      }
    });
    hy2.start(prefs, localPort, 20_000L);

    mConnected = true;
    SkStatus.updateStateString(SkStatus.SSH_CONECTADO, "Hysteria 2 connection established");
    try {
      com.nusantara.injector.util.TrafficNotification.show(mContext);
    } catch (Throwable ignored) {
    }
    startTunnelVpnService();
  }

  /** V2Ray / Xray client */
  private String v2raySocksAddr;
  private String v2rayServerIp;

  /** ACE: true when the selected tunnel type is V2Ray / Xray. */
  private boolean isV2RayType() {
    return mConfig.getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
        Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_V2RAY;
  }

  /**
   * V2Ray / Xray client.
   *
   * ACE: the runtime is the copied v2rayNG implementation
   * (third_party/v2rayng — see the README there for tag/commit/licence).
   * This method now only: builds the runtime Xray JSON from the active
   * profile (existing editor pipeline, placeholders replaced, payload
   * proxy relay wired when the profile uses one), hands it to
   * AceV2RayBridge as a v2rayNG "custom config" profile and waits for the
   * copied CoreVpnService (TUN + hev-socks5-tunnel + Xray core, running in
   * its own copied code path) to report started/failed via its state
   * broadcasts ("Core started", "TUN established", "Connected via ..." come
   * from the bridge, not from this SSH state machine). No local core, no
   * own VpnService glue — the old V2RayEngine/XrayCore/hev path was removed.
   */
  protected void startClienteV2Ray() throws Exception {
    com.nusantara.mdevz.v2ray.V2RayProfile profile =
        com.nusantara.mdevz.v2ray.V2RayProfileStore.getActive(mContext);
    if (profile == null) {
      throw new Exception("no active V2Ray profile — create one in Tunnel Types");
    }

    // ACE: server-delivered configs never reconnect past their expiry —
    // a fresh fetch (tap the server again) is required instead.
    if (profile.isServerManaged()) {
      if (profile.isExpired()) {
        throw new Exception("Server config expired — tap the server to fetch a fresh one");
      }
      if (profile.configJson == null || profile.configJson.trim().isEmpty()) {
        throw new Exception("no server config stored — tap the server to fetch it again");
      }
    }

    // ACE: connection state from here on comes from the copied service's
    // broadcasts (bridge). "Connecting to <profile>" is the only local text.
    SkStatus.updateStateString(SkStatus.SSH_CONECTANDO, "Connecting to " + profile.name);
    SkStatus.logInfo("<strong>Starting V2Ray core</strong>");

    // Optional payload proxy (ACE feature): a local relay performs the
    // payload/CONNECT handshake in front of the main outbound.
    int relayPort = 0;
    if (profile.usesPayloadProxy()) {
      relayPort = com.nusantara.mdevz.v2ray.PayloadRelay.start(
          profile.proxyHost, profile.proxyPort,
          profile.address, profile.port, profile.payload);
      if (relayPort <= 0) {
        throw new Exception("payload proxy failed to start"
            + (com.nusantara.mdevz.v2ray.PayloadRelay.lastError() != null
                ? (": " + com.nusantara.mdevz.v2ray.PayloadRelay.lastError()) : ""));
      }
    }

    final String runtimeJson;
    try {
      runtimeJson = com.nusantara.mdevz.v2ray.V2RayConfigBuilder.buildRuntime(
          profile.configJson,
          com.nusantara.injector.v2ray.AceV2RayBridge.SOCKS_PORT,
          com.nusantara.injector.v2ray.AceV2RayBridge.HTTP_PORT,
          relayPort);
    } catch (com.nusantara.mdevz.v2ray.V2RayConfigBuilder.InvalidConfigException ice) {
      com.nusantara.mdevz.v2ray.PayloadRelay.stop();
      throw new Exception("invalid V2Ray configuration: " + ice.getMessage());
    }

    // ACE: 20 s budget — the copied service reports started/failed via its
    // broadcasts; on timeout the bridge stops the service and this throws.
    boolean started = com.nusantara.injector.v2ray.AceV2RayBridge.start(
        mContext, runtimeJson, profile.name, 20_000L);
    if (!started) {
      com.nusantara.mdevz.v2ray.PayloadRelay.stop();
      String reason = com.nusantara.injector.v2ray.AceV2RayBridge.lastStartFailure();
      throw new Exception(reason != null ? reason : "V2Ray service failed to start");
    }

    v2raySocksAddr = "127.0.0.1:" + com.nusantara.injector.v2ray.AceV2RayBridge.SOCKS_PORT;
    mConnected = true;
  }

  /**
   * ACE: removed — the old V2Ray reconnect loop (infinite while + stopAll)
   * is dead weight now that the copied service owns the state; the copied
   * NetworkMonitor already restarts the core on network changes.
   */

  /** Forwarder */
  protected void startForwarder(int portaLocal) throws Exception {
    if (!mConnected) {
      throw new Exception();
    }

    startForwarderSocks(portaLocal);

    startTunnelVpnService();

    new Thread(new Runnable() {
      @Override
      public void run() {
        while (true) {
          if (!mConnected)
            break;

          try {
            Thread.sleep(1000);
          } catch (InterruptedException e) {
            break;
          }

          if (lastPingLatency < 300) {
            // SkStatus.logInfo(
            // String.format(
            // "Time it take <font color=\"green\">%dms</font>", lastPingLatency));
            break;
          } else if (lastPingLatency > 300) {
            // SkStatus.logInfo(
            // String.format(
            // "time it take <font color=\"red\">%dms</font>", lastPingLatency));
            break;
          }
        }
      }
    }).start();

    String PING = mConfig.setPinger();

    if (mConfig.setAutoPing()) {

      try {
        Thread.sleep(1000);
      } catch (InterruptedException e) {
      }

      if (!PING.equals("")) {
        pinger = new Pinger(mConnection, PING);
        pinger.start();
      }
    }
  }

  private synchronized void interruptPinger() {
    if (pinger != null && pinger.isAlive()) {
      // SkStatus.logInfo("stopping pinger");

      pinger.interrupt();
    }
  }

  protected void stopForwarder() {
    stopTunnelVpnService();
    interruptPinger();
    stopForwarderSocks();
  }

  /** Cliente SSH */
  private static final int AUTH_TRIES = 1;

  private static final int RECONNECT_TRIES = 1;

  private Connection mConnection;

  private boolean mConnected = false;

  protected void startClienteSSH() throws Exception {
    mStopping = false;
    mRunning = true;

    // V2Ray / Xray method: no SSH at all — the Xray core provides the local
    // SOCKS5 inbound that the VPN tun2socks glue points at.
    if (mConfig.getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
        Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_V2RAY) {
      startClienteV2Ray();
      return;
    }

    // Hysteria 2 (UDP/QUIC): the official client runs as a local SOCKS5 and
    // the same tun2socks VPN used by the SSH methods points at it.
    if (isHysteria2Type()) {
      try {
        startClienteHysteria2();
      } catch (Exception e) {
        mConnected = false;
        throw e;
      }
      return;
    }

    String servidor = mConfig.getPrivString(Settings.SERVIDOR_KEY);
    int porta = Integer.parseInt(mConfig.getPrivString(Settings.SERVIDOR_PORTA_KEY));
    String usuario = mConfig.getPrivString(Settings.USUARIO_KEY);

    String _senha = mConfig.getPrivString(Settings.SENHA_KEY);
    String senha = _senha.isEmpty() ? PasswordCache.getAuthPassword(null, false) : _senha;

    String keyPath = mConfig.getSSHKeypath();
    int portaLocal = Integer.parseInt(mConfig.getPrivString(Settings.PORTA_LOCAL_KEY));

    try {

      conectar(servidor, porta);

      for (int i = 0; i < AUTH_TRIES; i++) {
        if (mStopping) {
          return;
        }

        try {
          autenticar(usuario, senha, keyPath);

          break;
        } catch (IOException e) {
          if (i + 1 >= AUTH_TRIES) {
            throw new IOException("Failed to Authenticate");
          } else {
            try {
              Thread.sleep(1000);
            } catch (InterruptedException e2) {
              return;
            }
          }
        }
      }

      SkStatus.updateStateString(SkStatus.SSH_CONECTADO, "SSH connection established");

      // live up/down notification for every method, not just the Xray ones
      try {
        com.nusantara.injector.util.TrafficNotification.show(mContext);
      } catch (Throwable ignored) {
      }
      // SkStatus.logInfo("<strong>" + mContext.getString(R.string.state_connected) + "</strong>");

      if (mConfig.getSSHPinger() > 0) {
        startPinger(mConfig.getSSHPinger());
      }

      startForwarder(portaLocal);

    } catch (Exception e) {
      mConnected = false;

      throw e;
    }
  }

  public synchronized void closeSSH() {
    stopForwarder();
    stopPinger();

    if (hy2 != null) {
      hy2.stop();
      hy2 = null;
    }

    // V2Ray (ACE): stop the copied v2rayNG service + the payload relay.
    if (mConfig.getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
        Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_V2RAY) {
      com.nusantara.injector.v2ray.AceV2RayBridge.stop(mContext);
      com.nusantara.mdevz.v2ray.PayloadRelay.stop();
    }

    if (mConnection != null) {
      SkStatus.logDebug("Stopping SSH");
      mConnection.close();
    }
  }

  protected void conectar(String servidor, int porta) throws Exception {
    if (!mStarting) {
      throw new Exception();
    }

    SharedPreferences prefs = mConfig.getPrefsPrivate();

    // aqui deve conectar
    try {

      mConnection = new Connection(servidor, porta);

      if (mConfig.getModoDebug() && !prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)) {
        // Desativado, pois estava enchendo o Logger
        // mConnection.enableDebugging(true, this);
        mHandler.post(new Runnable() {
          @Override
          public void run() {
            Toast.makeText(mContext, "Debug mode enabled", Toast.LENGTH_SHORT).show();
          }
        });
      }

      // delay sleep

      // Apply SSH/proxy socket buffers before any outbound socket is opened.
      int sendKb = clampSshBufferKb(mConfig.getEffectiveSshSendBufferKb());
      int recvKb = clampSshBufferKb(mConfig.getEffectiveSshRecvBufferKb());
      com.trilead.ssh2.transport.TransportManager.preferredSendBufferBytes = sendKb * 1024;
      com.trilead.ssh2.transport.TransportManager.preferredRecvBufferBytes = recvKb * 1024;
      if (mConfig.isSpeedBoostEnabled()) {
        SkStatus.logInfo("Speed Boost (Turbo Mode): SSH socket buffers "
            + sendKb + " KB send / " + recvKb + " KB recv");
      }

      // proxy
      addProxy(prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false),
          prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT),
          (!prefs.getBoolean(Settings.PROXY_USAR_DEFAULT_PAYLOAD, true)
              ? mConfig.getPrivString(Settings.CUSTOM_PAYLOAD_KEY)
              : null),
          mConfig.getPrivString(Settings.CUSTOM_SNI), mConnection);

      // monitora a conexão
      mConnection.addConnectionMonitor(this);

      if (Build.VERSION.SDK_INT >= 23) {
        ConnectivityManager cm = (ConnectivityManager) mContext
            .getSystemService(Context.CONNECTIVITY_SERVICE);
        ProxyInfo proxy = cm.getDefaultProxy();
        if (proxy != null) {
          SkStatus.logInfo("<strong>Proxy on the Network : </strong> "
              + String.format("%s:%d", proxy.getHost(), proxy.getPort()));
        }
      }

      SkStatus.updateStateString(SkStatus.SSH_CONECTANDO,
          mContext.getString(R.string.state_connecting));
      // SkStatus.logInfo(R.string.state_connecting);

      // NEW: Slow Network Mode toggle (extended timeouts)
      if (mConfig.isSlowNetworkMode()) {
        SkStatus.logWarning("<strong><font color='#9abeba'>Slow Network Mode : ON</font></strong>");
      }
      int connectTimeout = mConfig.isSlowNetworkMode() ? 10 * 1000 : 3 * 1000;
      int kexTimeout = mConfig.isSlowNetworkMode() ? 15 * 1000 : 4 * 1000;
      mConnection.connect(this, connectTimeout, kexTimeout);

      mConnected = true;

    } catch (Exception e) {

      StringWriter sw = new StringWriter();
      e.printStackTrace(new PrintWriter(sw));

      Throwable rootCause = e.getCause() != null ? e.getCause() : e;
      String cause = rootCause.toString();
      if (useProxy && cause.contains("Key exchange was not finished")) {
        SkStatus.logError("Proxy : " + "<font color=\"red\">" + cause + "</font>");
      } else {
        SkStatus.logError("SSH : " + "<font color=\"red\">" + cause + "</font>");
      }

      throw new Exception(e);
    }
  }

  /** Autenticação */
  private static final String AUTH_PUBLICKEY = "publickey", AUTH_PASSWORD = "password",
      AUTH_KEYBOARDINTERACTIVE = "keyboard-interactive";

  protected void autenticar(String usuario, String senha, String keyPath) throws IOException {
    if (!mConnected) {
      throw new IOException();
    }

    SkStatus.updateStateString(SkStatus.SSH_AUTENTICANDO, mContext.getString(R.string.state_auth));

    try {
      if (mConnection.isAuthMethodAvailable(usuario, AUTH_PASSWORD)) {

        // SkStatus.logInfo("Authenticating with password");

        if (mConnection.authenticateWithPassword(usuario, senha)) {
          SkStatus
              .logInfo("<strong>" + mContext.getString(R.string.state_auth_success) + "</strong>");
        }
      }
    } catch (IllegalStateException e) {
      Log.e(TAG, "Connection went away while we were trying to authenticate", e);
    } catch (Exception e) {
      Log.e(TAG, "Problem during handleAuthentication()", e);
    }

    try {
      if (mConnection.isAuthMethodAvailable(usuario, AUTH_PUBLICKEY) && keyPath != null
          && !keyPath.isEmpty()) {
        File f = new File(keyPath);
        if (f.exists()) {
          if (senha.equals(""))
            senha = null;

          SkStatus.logInfo("Authenticating with public key");

          if (mConnection.authenticateWithPublicKey(usuario, f, senha)) {
            SkStatus.logInfo(
                "<strong>" + mContext.getString(R.string.state_auth_success) + "</strong>");
          }
        }
      }
    } catch (Exception e) {
      Log.d(TAG, "Host does not support 'Public key' authentication.");
    }

    /*
     * try { if (mConnection.authenticateWithNone(mSettings.usuario)) { Log.d(TAG, "Authenticate with none"); return true; } } catch (Exception e) { Log.d(TAG, "Host does not support 'none' authentication."); }
     * 
     * // TODO: Need verification
     * 
     * try { if (mConnection.isAuthMethodAvailable(mSettings.usuario, AUTH_KEYBOARDINTERACTIVE)) { if (mConnection.authenticateWithKeyboardInteractive( mSettings.usuario, this)) return true; } } catch (Exception e) { Log.d(TAG, "Host does not support 'Keyboard-Interactive' authentication."); }
     */

    if (!mConnection.isAuthenticationComplete()) {
      SkStatus.logInfo("<font color=\"red\">Inccorect Username & Password</font>");

      throw new IOException("Unable to authenticate with the data provided");
    }
  }

  // XXX: Is it right?
  @Override
  public String[] replyToChallenge(String name, String instruction, int numPrompts, String[] prompt,
      boolean[] echo) throws Exception {
    String[] responses = new String[numPrompts];
    for (int i = 0; i < numPrompts; i++) {
      // request response from user for each prompt
      if (prompt[i].toLowerCase().contains("password"))
        responses[i] = mConfig.getPrivString(Settings.SENHA_KEY);
    }
    return responses;
  }

  /** ServerHostKeyVerifier Fingerprint */
  @Override
  public boolean verifyServerHostKey(String hostname, int port, String serverHostKeyAlgorithm,
      byte[] serverHostKey) throws Exception {

    String fingerPrint = KnownHosts.createHexFingerprint(serverHostKeyAlgorithm, serverHostKey);
    // int fingerPrintStatus = SSHConstants.FINGER_PRINT_CHANGED;

    SkStatus.logInfo("Finger Print : " + fingerPrint);

    // Log.d(TAG, "Finger Print Type: " + "");

    return true;
  }

  /** Proxy */
  private boolean useProxy = false;

  protected void addProxy(boolean isProteger, int mTunnelType, String mCustomPayload,
      String mCustomSNI, Connection conn) throws Exception {
    // NEW: read advanced toggles
    boolean isObfuscation = mConfig.isObfuscationEnabled();
    boolean isNativeTLS = mConfig.isNativeTLSEnabled();

    // NEW: apply obfuscation to the payload BEFORE it reaches the proxies
    if (isObfuscation) {
      mCustomPayload = applyObfuscation(mCustomPayload, mCustomSNI, mTunnelType);
      SkStatus.logWarning("<strong><font color='#9abeba'>Payload Obfuscation : ON</font></strong>");
    }
    if (isNativeTLS) {
      SkStatus.logWarning("<strong><font color='#9abeba'>Native TLS Engine : ON</font></strong>");
    }

    if (mTunnelType != 0) {
      useProxy = true;
      switch (mTunnelType) {
        case Settings.bTUNNEL_TYPE_SSH_UDPGW:
          // SSH UDP (UDPGW): plain SSH, no payload. UDP rides BadVPN-udpgw
          // through the SSH tunnel (see startTunnelVpnService).
          SkStatus.logWarning("<strong><font color='#9abeba'>SSH + UDPGW Method</font></strong>");
          useProxy = false;
          break;
        case Settings.bTUNNEL_TYPE_SSH_DIRECT:
          SkStatus.logWarning("<strong><font color='#9abeba'>Direct SSH Method</font></strong>");
          if (mCustomPayload != null) {
            try {
              ProxyData proxyData = new HttpProxyCustom(
                  mConfig.getPrivString(Settings.SERVIDOR_KEY),
                  Integer.parseInt(mConfig.getPrivString(Settings.SERVIDOR_PORTA_KEY)), null, null,
                  mCustomPayload, true, mContext);
              conn.setProxyData(proxyData);
            } catch (Exception e) {
              throw new Exception(mContext.getString(R.string.error_proxy_invalid));
            }
          } else {
            useProxy = false;
          }
          break;
        case Settings.bTUNNEL_TYPE_SSH_PROXY:
          SkStatus
              .logWarning("<strong><font color='#9abeba'>Websocket Proxy Method</font></strong>");
          String customPayload = mCustomPayload;
          if (customPayload != null && customPayload.isEmpty()) {
            customPayload = null;
          }
          String servidor = mConfig.getPrivString(Settings.PROXY_IP_KEY);
          int porta = Integer.parseInt(mConfig.getPrivString(Settings.PROXY_PORTA_KEY));
          try {
            ProxyData proxyData = new HttpProxyCustom(servidor, porta, null, null, customPayload,
                false, mContext);
            if (!isProteger)
              conn.setProxyData(proxyData);
          } catch (Exception e) {
            SkStatus.logError(R.string.error_proxy_invalid);
            throw new Exception(mContext.getString(R.string.error_proxy_invalid));
          }
          break;
        case Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL:
          SkStatus.logWarning("<strong><font color='#9abeba'>SSL/Stunnel Method</font></strong>");
          String customSNI = mCustomSNI;
          if (customSNI != null && customSNI.isEmpty()) {
            customSNI = null;
          }
          String sshServer = mConfig.getPrivString(Settings.SERVIDOR_KEY);
          int sshPort = Integer.parseInt(mConfig.getPrivString(Settings.SERVIDOR_PORTA_KEY));
          try {
            if (isNativeTLS) {
              ProxyData sslTypeData = new NativeTLSProxy(sshServer, sshPort, customSNI, null);
              conn.setProxyData(sslTypeData);
            } else {
              ProxyData sslTypeData = new SSLTunnelProxy(sshServer, sshPort, customSNI);
              conn.setProxyData(sslTypeData);
            }
          } catch (Exception e) {
            SkStatus.logInfo(e.getMessage());
          }
          break;
        case Settings.bTUNNEL_TYPE_SSH_SNI:
          SkStatus.logWarning("<strong><font color='#9abeba'>SSH SNI Method</font></strong>");
          String sshSni = mCustomSNI;
          if (sshSni != null) {
            sshSni = sshSni.trim();
          }
          if (sshSni == null || sshSni.isEmpty()) {
            throw new IOException("SSH SNI is required");
          }
          String sshSniServer = mConfig.getPrivString(Settings.SERVIDOR_KEY);
          int sshSniPort = Integer.parseInt(mConfig.getPrivString(Settings.SERVIDOR_PORTA_KEY));
          try {
            if (isNativeTLS) {
              ProxyData sslTypeData = new NativeTLSProxy(sshSniServer, sshSniPort, sshSni, null);
              conn.setProxyData(sslTypeData);
            } else {
              ProxyData sslTypeData = new SSLTunnelProxy(sshSniServer, sshSniPort, sshSni);
              conn.setProxyData(sslTypeData);
            }
          } catch (Exception e) {
            SkStatus.logInfo(e.getMessage());
            throw e;
          }
          break;
        case Settings.bTUNNEL_TYPE_PAY_SSL:
          SkStatus.logWarning("<strong><font color='#9abeba'>Websocket SSL Method</font></strong>");
          String customSNI2 = mCustomSNI;
          if (customSNI2 != null && customSNI2.isEmpty()) {
            customSNI2 = null;
          }
          String customPayload2 = mCustomPayload;
          if (customPayload2 != null && customPayload2.isEmpty()) {
            customPayload2 = null;
          }
          String sshServer2 = mConfig.getPrivString(Settings.SERVIDOR_KEY);
          int sshPort2 = Integer.parseInt(mConfig.getPrivString(Settings.SERVIDOR_PORTA_KEY));
          try {
            if (isNativeTLS) {
              NativeTLSProxy sslTun = new NativeTLSProxy(sshServer2, sshPort2, customSNI2,
                  customPayload2);
              conn.setProxyData(sslTun);
            } else {
              SSLProxy sslTun = new SSLProxy(sshServer2, sshPort2, customSNI2, customPayload2);
              conn.setProxyData(sslTun);
            }
          } catch (Exception e) {
            SkStatus.logInfo(e.getMessage());
          }
          break;
        case Settings.bTUNNEL_TYPE_SLOWDNS:
          SkStatus.logWarning("<strong><font color='#9abeba'>SlowDNS Method</font></strong>");
          String servidor2 = mConfig.getPrivString(Settings.SERVIDOR_KEY);
          int porta2 = Integer.parseInt(mConfig.getPrivString(Settings.SERVIDOR_PORTA_KEY));
          if (mCustomPayload != null) {
            try {
              ProxyData proxyData = new HttpProxyCustom(servidor2, porta2, null, null,
                  mCustomPayload, false, mContext);
              conn.setProxyData(proxyData);
              if (!mCustomPayload.isEmpty() && !isProteger)
                SkStatus
                    .logInfo("Payload : " + "<font color='#9abeba'>" + mCustomPayload + "</font>");
            } catch (Exception e) {
              throw new Exception(mContext.getString(R.string.error_proxy_invalid));
            }
          } else {
            useProxy = false;
          }
          break;
        case Settings.bTUNNEL_TYPE_SSL_RP:
          SkStatus.logWarning(
              "<strong><font color='#9abeba'>Websocket SSL Proxy Method</font></strong>");
          String customSNI3 = mCustomSNI;
          if (customSNI3 != null && customSNI3.isEmpty()) {
            customSNI3 = null;
          }
          String customPayload3 = mCustomPayload;
          if (customPayload3 != null && customPayload3.isEmpty()) {
            customPayload3 = null;
          }
          String sshServer3 = mConfig.getPrivString(Settings.PROXY_IP_KEY);
          int sshPort3 = Integer.parseInt(mConfig.getPrivString(Settings.PROXY_PORTA_KEY));
          try {
            if (isNativeTLS) {
              NativeTLSProxy sslTun = new NativeTLSProxy(sshServer3, sshPort3, customSNI3,
                  customPayload3);
              conn.setProxyData(sslTun);
            } else {
              SSLRemoteProxy sslTun = new SSLRemoteProxy(sshServer3, sshPort3, customSNI3,
                  customPayload3);
              conn.setProxyData(sslTun);
            }
          } catch (Exception e) {
            SkStatus.logInfo(e.getMessage());
          }
          break;
        default:
          useProxy = false;
      }
    }
  }

  /** NEW: Payload Obfuscation helper */
  private String applyObfuscation(String payload, String sni, int tunnelType) {
    String ua = "User-Agent: Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/116.0.0.0 Mobile Safari/537.36";
    String extra = "[crlf]Accept-Language: en-US,en;q=0.9";

    if (payload == null || payload.isEmpty()) {
      // Only build a default obfuscated payload for types that ALWAYS use a web proxy.
      // Never invent a payload for Direct SSH / SlowDNS (it would break them).
      if (tunnelType == Settings.bTUNNEL_TYPE_PAY_SSL || tunnelType == Settings.bTUNNEL_TYPE_SSL_RP
          || tunnelType == Settings.bTUNNEL_TYPE_SSH_PROXY) {
        String host = (sni != null && !sni.isEmpty()) ? sni
            : mConfig.getPrivString(Settings.SERVIDOR_KEY);
        return "GET / HTTP/1.1[crlf]Host: " + host
            + "[crlf]Upgrade: websocket[crlf]Connection: Upgrade"
            + "[crlf]Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ=="
            + "[crlf]Sec-WebSocket-Version: 13[crlf]" + ua + extra + "[crlf][crlf]";
      }
      return payload;
    }

    // Inject browser headers into an existing custom payload (if missing)
    if (!payload.toLowerCase().contains("user-agent")) {
      if (payload.contains("[crlf][crlf]")) {
        payload = payload.replace("[crlf][crlf]", "[crlf]" + ua + extra + "[crlf][crlf]");
      } else {
        payload = payload + "[crlf]" + ua + extra + "[crlf][crlf]";
      }
    }
    return payload;
  }

  /** Socks5 Forwarder */
  private DynamicPortForwarder dpf;

  private synchronized void startForwarderSocks(int portaLocal) throws Exception {
    if (!mConnected) {
      throw new Exception();
    }

    // SkStatus.logInfo("starting socks local");
    SkStatus.logDebug(String.format("socks local listen : %d", portaLocal));

    try {

      int nThreads = mConfig.getMaximoThreadsSocks();

      if (nThreads > 0) {
        dpf = mConnection.createDynamicPortForwarder(portaLocal, nThreads);

        SkStatus.logDebug("socks local number threads : " + Integer.toString(nThreads));
      } else {
        dpf = mConnection.createDynamicPortForwarder(portaLocal);
      }

    } catch (Exception e) {
      SkStatus.logError("Socks Local : " + e.getCause().toString());

      throw new Exception();
    }
  }

  private synchronized void stopForwarderSocks() {
    if (dpf != null) {
      try {
        dpf.close();
      } catch (IOException e) {
      }
      dpf = null;
    }
  }

  /** Pinger */
  private Thread thPing;

  private long lastPingLatency = -1;

  private void startPinger(final int timePing) throws Exception {
    if (!mConnected) {
      throw new Exception();
    }

    // SkStatus.logInfo("starting pinger");

    thPing = new Thread() {
      @Override
      public void run() {
        while (mConnected) {
          try {
            makePinger();
          } catch (InterruptedException e) {
            break;
          }
        }
        // SkStatus.logDebug("pinger stopped");
      }

      private synchronized void makePinger() throws InterruptedException {
        try {
          if (mConnection != null) {
            long ping = mConnection.ping();
            if (lastPingLatency < 0) {
              lastPingLatency = ping;
            }
          } else
            throw new InterruptedException();
        } catch (Exception e) {
          Log.e(TAG, "ping error", e);
        }

        if (timePing == 0)
          return;

        if (timePing > 0)
          sleep(timePing * 1000);
        else {
          // SkStatus.logError("ping invalid");
          throw new InterruptedException();
        }
      }
    };

    // inicia
    thPing.start();
  }

  private synchronized void stopPinger() {
    if (thPing != null && thPing.isAlive()) {
      // SkStatus.logInfo("stopping pinger");

      thPing.interrupt();
      thPing = null;
    }
  }

  /** Connection Monitor */
  @Override
  public void connectionLost(Throwable reason) {
    if (mStarting || mStopping || mReconnecting) {
      return;
    }

    SkStatus.logError("<strong>" + mContext.getString(R.string.log_conection_lost) + "</strong>");

    if (reason != null) {
      if (reason.getMessage().contains("There was a problem during connect")) {
        return;
      } else if (reason.getMessage().contains("Closed due to user request")) {
        return;
      } else if (reason.getMessage().contains("The connect timeout expired")) {
        stopAll();
        return;
      }
    } else {
      stopAll();
      return;
    }

    reconnectSSH();
  }

  public boolean mReconnecting = false;

  public void reconnectSSH() {
    // ACE: V2Ray must never be touched by the SSH reconnect machinery
    // (screen on/off used to stop the V2Ray service here and loop). The
    // copied NetworkMonitor handles network changes inside the runtime.
    if (isV2RayType() || isHysteria2Type()) {
      // Hysteria 2 reconnects QUIC by itself; restarting it on screen on/off
      // would only drop the VPN.
      return;
    }
    if (mStarting || mStopping || mReconnecting) {
      return;
    }

    mReconnecting = true;

    closeSSH();

    SkStatus.updateStateString(SkStatus.SSH_RECONECTANDO, "Reconnecting..");

    try {
      Thread.sleep(1000);
    } catch (InterruptedException e) {
      mReconnecting = false;
      return;
    }

    for (int i = 0; i < RECONNECT_TRIES; i++) {
      if (mStopping) {
        mReconnecting = false;
        return;
      }

      int sleepTime = 1;
      if (!TunnelUtils.isNetworkOnline(mContext)) {
        SkStatus.updateStateString(SkStatus.SSH_AGUARDANDO_REDE, "Waiting for network..");

        SkStatus.logInfo(R.string.state_nonetwork);
      } else {
        sleepTime = 1;
        mStarting = true;
        SkStatus.updateStateString(SkStatus.SSH_RECONECTANDO, "Reconnecting..");

        SkStatus
            .logInfo("<strong>" + mContext.getString(R.string.state_reconnecting) + "</strong>");

        try {
          startClienteSSH();

          mStarting = false;
          mReconnecting = false;
          // mConnected = true;

          return;
        } catch (Exception e) {
          SkStatus
              .logInfo("<strong>" + mContext.getString(R.string.state_disconnected) + "</strong>");
        }

        mStarting = false;
      }

      try {
        Thread.sleep(sleepTime * 1000);
        i--;
      } catch (InterruptedException e2) {
        mReconnecting = false;
        return;
      }
    }

    mReconnecting = false;

    stopAll();
  }

  @Override
  public void onReceiveInfo(int id, String msg) {
    if (id == SERVER_BANNER) {
      SkStatus.logInfo(
          "<strong>" + mContext.getString(R.string.log_server_banner) + "</strong> " + msg);
    }
  }

  /** Debug Logger */
  /** Debug Logger */
  @Override
  public void log(int level, String className, String message) {
    SkStatus.logDebug(String.format("%s: %s", className, message));
  }

  /** Vpn Tunnel */
  String serverAddr;

  protected void startTunnelVpnService() throws IOException {
    if (!mConnected) {
      throw new IOException();
    }
    SharedPreferences mPref = PreferenceManager.getDefaultSharedPreferences(mContext);
    SkStatus.logInfo("Starting Tunnel Service");
    SharedPreferences prefs = mConfig.getPrefsPrivate();

    // Broadcast
    IntentFilter broadcastFilter = new IntentFilter(
        TunnelVpnService.TUNNEL_VPN_DISCONNECT_BROADCAST);
    broadcastFilter.addAction(TunnelVpnService.TUNNEL_VPN_START_BROADCAST);
    // Inicia Broadcast
    LocalBroadcastManager.getInstance(mContext).registerReceiver(m_vpnTunnelBroadcastReceiver,
        broadcastFilter);

    String m_socksServerAddress = String.format("127.0.0.1:%s",
        mConfig.getPrivString(Settings.PORTA_LOCAL_KEY));
    boolean m_dnsForward = mConfig.getVpnDnsForward();
    String m_udpResolver = mConfig.getVpnUdpForward() ? mConfig.getVpnUdpResolver() : null;
    if (prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT)
        == Settings.bTUNNEL_TYPE_SSH_UDPGW) {
      // This method always forwards UDP to the configured udpgw address
      // (default 127.0.0.1:7300, resolved on the SSH server side).
      String gw = mConfig.getVpnUdpResolver();
      m_udpResolver = (gw == null || gw.trim().isEmpty()) ? "127.0.0.1:7300" : gw.trim();
      SkStatus.logInfo(prefs.getBoolean(Settings.CONFIG_PROTEGER_KEY, false)
          ? "UDPGW enabled" : "UDPGW enabled: " + m_udpResolver);
    }

    // ACE: the useHevTunnel flag belonged to the removed custom V2Ray glue;
    // the copied v2rayNG runtime brings up its own TUN. The flag stays false
    // so TunnelVpnSettings keeps its parcel format for the other methods.
    boolean m_useHevTunnel = false;
    String servidorIP = mConfig.getPrivString(Settings.SERVIDOR_KEY);
    final boolean hy2Mode = isHysteria2Type();
    if (hy2Mode) {
      servidorIP = mConfig.getPrivString(Settings.HY2_SERVER_KEY);
      // plain SOCKS DNS (pdnsd over TCP) works through Hysteria; UDPGW does not exist here
      m_dnsForward = true;
      m_udpResolver = null;
    }

    if (prefs.getInt(Settings.TUNNELTYPE_KEY,
        Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_SSH_PROXY) {
      try {
        servidorIP = mConfig.getPrivString(Settings.PROXY_IP_KEY);
      } catch (Exception e) {
        SkStatus.logError(R.string.error_proxy_invalid);

        throw new IOException(mContext.getString(R.string.error_proxy_invalid));
      }
    }

    // ACE: the V2Ray branch that pointed our own VPN service at the local
    // SOCKS inbound was removed — the copied v2rayNG CoreVpnService provides
    // the VPN itself for the V2Ray method.

    try {
      InetAddress servidorAddr = TransportManager.createInetAddress(servidorIP);
      serverAddr = servidorIP = servidorAddr.getHostAddress();
    } catch (UnknownHostException e) {
      throw new IOException(mContext.getString(R.string.error_server_ip_invalid));
    }

    String[] m_excludeIps = { servidorIP };

    String[] m_dnsResolvers = null;
    if (m_dnsForward) {
      String r1 = mConfig.getVpnDnsResolver1();
      String r2 = mConfig.getVpnDnsResolver2();
      String dns1 = (r1 != null && !r1.trim().isEmpty()) ? r1.trim() : "8.8.8.8";
      String dns2 = (r2 != null && !r2.trim().isEmpty()) ? r2.trim() : (dns1.equals("8.8.8.8") ? "8.8.4.4" : "8.8.8.8");
      m_dnsResolvers = new String[] { dns1, dns2 };
    } else {
      List<String> lista = VpnUtils.getNetworkDnsServer(mContext);
      String dns1 = (lista != null && lista.size() > 0 && lista.get(0) != null && !lista.get(0).trim().isEmpty())
          ? lista.get(0).trim() : "8.8.8.8";
      String dns2 = (lista != null && lista.size() > 1 && lista.get(1) != null && !lista.get(1).trim().isEmpty())
          ? lista.get(1).trim() : (dns1.equals("8.8.8.8") ? "8.8.4.4" : "8.8.8.8");
      m_dnsResolvers = new String[] { dns1, dns2 };
    }

    if (isServiceVpnRunning()) {
      Log.d(TAG, "already running service");

      TunnelVpnManager tunnelManager = TunnelState.getTunnelState().getTunnelManager();

      if (tunnelManager != null) {
        tunnelManager.restartTunnel(m_socksServerAddress);
      }

      return;
    }
    Intent startTunnelVpn = new Intent(mContext, TunnelVpnService.class);
    startTunnelVpn.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

    TunnelVpnSettings settings = new TunnelVpnSettings(m_socksServerAddress, m_dnsForward,
        m_dnsResolvers,
        (m_dnsForward && m_udpResolver == null || !m_dnsForward && m_udpResolver != null),
        m_udpResolver, m_excludeIps, mConfig.getIsFilterApps(), mConfig.getIsFilterBypassMode(),
        mConfig.getFilterApps(), mConfig.getIsTetheringSubnet(), mConfig.getBypass());
    settings.mUseHevTunnel = m_useHevTunnel;
    startTunnelVpn.putExtra(TunnelVpnManager.VPN_SETTINGS, settings);

    try {
      ContextCompat.startForegroundService(mContext, startTunnelVpn);
    } catch (Throwable t) {
      try {
        if (mContext.startService(startTunnelVpn) == null) {
          SkStatus.logInfo("failed to start tunnel vpn service");
          throw new IOException("Vpn Service failed to start");
        }
      } catch (Throwable t2) {
        throw new IOException("Vpn Service failed to start: " + t2.getMessage(), t2);
      }
    }

    TunnelState.getTunnelState().setStartingTunnelManager();
  }

  public static boolean isServiceVpnRunning() {
    TunnelState tunnelState = TunnelState.getTunnelState();
    return tunnelState.getStartingTunnelManager() || tunnelState.getTunnelManager() != null;
  }

  protected synchronized void stopTunnelVpnService() {
    if (!isServiceVpnRunning()) {
      return;
    }

    // Use signalStopService to asynchronously stop the service.
    // 1. VpnService doesn't respond to stopService calls
    // 2. The UI will not block while waiting for stopService to return
    // This scheme assumes that the UI will monitor that the service is
    // running while the Activity is not bound to it. This is the state
    // while the tunnel is shutting down.
    SkStatus.logInfo("Stopping Tunnel Service");

    TunnelVpnManager currentTunnelManager = TunnelState.getTunnelState().getTunnelManager();

    if (currentTunnelManager != null) {
      currentTunnelManager.signalStopService();
    }

    /*
     * if (mThreadLocation != null && mThreadLocation.isAlive()) { mThreadLocation.interrupt(); } mThreadLocation = null;
     */

    // Parando Broadcast
    LocalBroadcastManager.getInstance(mContext).unregisterReceiver(m_vpnTunnelBroadcastReceiver);
  }

  private static int clampSshBufferKb(int kb) {
    if (kb <= 0) return 0;
    return Math.min(kb, 1024);
  }

  // private Thread mThreadLocation;

  // Local BroadcastReceiver
  private BroadcastReceiver m_vpnTunnelBroadcastReceiver = new BroadcastReceiver() {
    @Override
    public synchronized void onReceive(Context context, Intent intent) {
      final String action = intent.getAction();

      if (TunnelVpnService.TUNNEL_VPN_START_BROADCAST.equals(action)) {
        boolean startSuccess = intent
            .getBooleanExtra(TunnelVpnService.TUNNEL_VPN_START_SUCCESS_EXTRA, true);

        if (!startSuccess) {
          stopAll();
        }

      } else if (TunnelVpnService.TUNNEL_VPN_DISCONNECT_BROADCAST.equals(action)) {
        stopAll();
      }
    }
  };

}
