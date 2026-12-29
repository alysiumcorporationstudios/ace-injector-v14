package com.nusantara.mdevz;

import android.annotation.TargetApi;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import androidx.annotation.RequiresApi;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import android.telephony.TelephonyManager;
import android.util.Log;
import com.nusantara.mdevz.aidl.IUltraSSHServiceInternal;
import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.ConnectionStatus;
import com.nusantara.mdevz.logger.SkStatus;
import com.nusantara.mdevz.tunnel.DNSTunnelThread;
import com.nusantara.mdevz.tunnel.TunnelManagerThread;
import com.nusantara.mdevz.tunnel.TunnelUtils;
import com.nusantara.mdevz.util.DummyActivity;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Date;
import vpn.aceinjector.pro.by.toxicdeemodder.R;

public class MainService extends Service implements SkStatus.StateListener {
  private static final String TAG = MainService.class.getSimpleName();
  public static final String START_SERVICE = "com.nusantara.injector:startTunnel";

  private static final int PRIORITY_MIN = -2;
  private static final int PRIORITY_DEFAULT = 0;
  private static final int PRIORITY_MAX = 2;
  public static boolean isRunning = false;
  private NotificationManager mNotificationManager;

  private Handler mHandler;
  private Settings mPrefs;
  private Thread mTunnelThread;
  private TunnelManagerThread mTunnelManager;
  private ConnectivityManager connMgr;
  private DNSTunnelThread mDnsThread;
  private static SharedPreferences sp;
  private MainReceiver mConnectivityReceiver;
  private final IBinder mBinder = new IUltraSSHServiceInternal.Stub() {

    @Override
    public void stopVPN() {
      MainService.this.stopTunnel();
    }

  };

  @Override
  public void onCreate() {
    Log.i(TAG, "onCreate");

    super.onCreate();
    sp = new Settings(this).getPrefsPrivate();
    mPrefs = new Settings(this);
    mHandler = new Handler();

    connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
    mNotificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager.startServiceTicker(this);
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    Log.i(TAG, "onStartCommand");

    startTunnelBroadcast();

    SkStatus.addStateListener(this);

    if (intent != null && START_SERVICE.equals(intent.getAction()))
      return START_NOT_STICKY;

    String stateMsg = getString(SkStatus.getLocalizedState(SkStatus.getLastState()));
    showNotification(stateMsg, NOTIFICATION_CHANNEL_NEWSTATUS_ID, 0, ConnectionStatus.LEVEL_START,
        null);

    new Thread(new Runnable() {
      @Override
      public void run() {
        startTunnel();
      }
    }).start();

    return Service.START_NOT_STICKY;
  }

  /**
   * Tunnel
   */

  public static SharedPreferences getSharedPrefs() {
    return sp;
  }

  public synchronized void startTunnel() {

    // ACE: V2Ray must not show SSH texts. Its state is driven by the copied
    // v2rayNG service broadcasts via AceV2RayBridge (MainService.updateState).
    int tunnelTypeStart = mPrefs.getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
        Settings.bTUNNEL_TYPE_SSH_DIRECT);
    if (tunnelTypeStart == Settings.bTUNNEL_TYPE_V2RAY) {
      SkStatus.updateStateString(SkStatus.SSH_INICIANDO, "Starting V2Ray service...");
    } else if (tunnelTypeStart == Settings.bTUNNEL_TYPE_HYSTERIA2) {
      SkStatus.updateStateString(SkStatus.SSH_INICIANDO, "Starting Hysteria 2...");
    } else {
      SkStatus.updateStateString(SkStatus.SSH_INICIANDO, getString(R.string.starting_service_ssh));
    }
    TelephonyManager telephonyManager = ((TelephonyManager) getApplicationContext()
        .getSystemService(Context.TELEPHONY_SERVICE));
    String simOperatorName = telephonyManager.getSimOperatorName();
    String RegionSim = telephonyManager.getSimCountryIso();

    SkStatus.logInfo(String.format("Operator : " + "<strong>" + simOperatorName + "("
        + RegionSim.toUpperCase() + ")" + "</strong>"));
    networkStateChange(this, true);

    SkStatus.logInfo(String.format("Ip Local : %s", getIpPublic()));

    try {
      SharedPreferences prefs = mPrefs.getPrefsPrivate();
      int tunnelType = prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);

      if (tunnelType == Settings.bTUNNEL_TYPE_HYSTERIA2) {
        // The Hysteria client is a child process of this app: keep it (and its
        // UDP socket) out of the VPN so it can reach the server.
        mPrefs.setBypass(true);
      }

      if (tunnelType == Settings.bTUNNEL_TYPE_SLOWDNS) {
        mPrefs.setBypass(true);
        mDnsThread = new DNSTunnelThread(this);
        mDnsThread.start();
      }

      mTunnelManager = new TunnelManagerThread(mHandler, this);
      mTunnelManager.setOnStopClienteListener(new TunnelManagerThread.OnStopCliente() {
        @Override
        public void onStop() {
          endTunnelService();
        }
      });

      mTunnelThread = new Thread(mTunnelManager);
      mTunnelThread.start();

    } catch (Exception e) {
      SkStatus.logException(e);
      endTunnelService();
    }
  }

  public synchronized void stopTunnel() {
    try {
      com.nusantara.injector.util.TrafficNotification.hide();
    } catch (Throwable ignored) {
    }
    SharedPreferences prefs = mPrefs.getPrefsPrivate();
    int tunnelType = prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);

    if (tunnelType == Settings.bTUNNEL_TYPE_HYSTERIA2) {
      mPrefs.setBypass(false);
    }

    if (tunnelType == Settings.bTUNNEL_TYPE_SLOWDNS) {
      mPrefs.setBypass(false);
      if (mDnsThread != null) {
        mDnsThread.interrupt();
      }
      mDnsThread = null;
    }

    if (mTunnelManager != null) {
      mTunnelManager.stopAll();

      networkStateChange(this, true);

      if (mTunnelThread != null) {

        mTunnelThread.interrupt();

        // ACE: "stopped Tunnel Thread" must not appear for the V2Ray tunnel
        // type (the copied service logs its own lifecycle via the bridge).
        if (mPrefs.getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
            Settings.bTUNNEL_TYPE_SSH_DIRECT) != Settings.bTUNNEL_TYPE_V2RAY) {
          SkStatus.logInfo("stopped Tunnel Thread");
        }
      }

      mTunnelManager = null;
    }
  }

  protected String getIpPublic() {

    final android.net.NetworkInfo network = connMgr.getActiveNetworkInfo();

    if (network != null && network.isConnectedOrConnecting()) {
      return TunnelUtils.getLocalIpAddress();
    } else {
      return "Unavailable";
    }
  }

  @Override
  public IBinder onBind(Intent intent) {
    return mBinder;
  }

  @Override
  public void onDestroy() {
    Log.i(TAG, "onDestroy");

    super.onDestroy();

    stopTunnel();

    stopTunnelBroadcast();

    SkStatus.removeStateListener(this);

    vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager.stopServiceTicker();
  }

  @Override
  public void onTaskRemoved(Intent rootIntent) {
    Log.d(TAG, "task removed");
    Intent intent = new Intent(this, DummyActivity.class);
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    startActivity(intent);
  }

  /*
   * (non-Javadoc)
   * 
   * @see android.app.Service#onLowMemory()
   */
  @Override
  public void onLowMemory() {
    super.onLowMemory();

    SkStatus.logWarning("Low Connection");
  }

  public void endTunnelService() {
    mHandler.post(new Runnable() {
      @Override
      public void run() {
        stopForeground(true);

        stopSelf();
        SkStatus.removeStateListener(MainService.this);
      }
    });
  }

  /**
   * Notificação
   */

  private void register_connectivity_receiver() {
    this.mConnectivityReceiver = new MainReceiver();
    IntentFilter filter = new IntentFilter();
    filter.addAction("android.intent.action.SCREEN_ON");
    filter.addAction("android.intent.action.SCREEN_OFF");
    registerReceiver(this.mConnectivityReceiver, filter);
  }

  private void unregister_connectivity_receiver() {
    unregisterReceiver(this.mConnectivityReceiver);
  }

  public static final String NOTIFICATION_CHANNEL_BG_ID = "openvpn_bg";
  public static final String NOTIFICATION_CHANNEL_NEWSTATUS_ID = "openvpn_newstat";
  public static final String NOTIFICATION_CHANNEL_USERREQ_ID = "openvpn_userreq";

  private boolean connectedSoundPlayed = false;
  private String type = "Direct Connection";
  private Notification.Builder mNotifyBuilder = null;
  private String lastChannel;

  private void showNotification(final String msg, final String channel, long when,
      final ConnectionStatus status, Intent intent) {
    SharedPreferences prefs = mPrefs.getPrefsPrivate();
    int icon = getIconByConnectionStatus(status);
    int tunnelType = prefs.getInt(Settings.TUNNELTYPE_KEY, Settings.bTUNNEL_TYPE_SSH_DIRECT);
    if (tunnelType == Settings.bTUNNEL_TYPE_SSH_PROXY) {
      type = "Secure Shell ( Websocket )";
    } else if (tunnelType == Settings.bTUNNEL_TYPE_SSH_SSLTUNNEL) {
      type = "Secure Shell ( SSL )";
    } else if (tunnelType == Settings.bTUNNEL_TYPE_SSL_RP) {
      type = "Secure Shell ( Websocket SSL Proxy )";
    } else if (tunnelType == Settings.bTUNNEL_TYPE_PAY_SSL) {
      type = "Secure Shell ( Websocket SSL )";
    } else if (tunnelType == Settings.bTUNNEL_TYPE_SLOWDNS) {
      type = "Secure Shell ( DNSTT )" + getString(R.string.app_name);
    } else if (tunnelType == Settings.bTUNNEL_TYPE_HYSTERIA2) {
      type = "Hysteria 2 (UDP)";
    } else if (tunnelType == Settings.bTUNNEL_TYPE_SSH_UDPGW) {
      type = "Secure Shell ( UDP )";
    } else if (tunnelType == Settings.bTUNNEL_TYPE_SSH_SNI) {
      type = "Secure Shell ( SNI )";
    } else if (tunnelType == Settings.bTUNNEL_TYPE_SSH_DIRECT) {
      type = "Secure Shell ( Direct )";
    } else if (tunnelType == Settings.bTUNNEL_TYPE_V2RAY) {
      // ACE: the V2Ray tunnel type used to fall through to the generic
      // "Websocket" title — the reported "Websocket connecting..." bug.
      type = "V2Ray (Xray)";
    } else {
      type = "Websocket";
    }
    if (mNotifyBuilder == null) {
      mNotifyBuilder = new Notification.Builder(this)

          .setContentTitle(type).setOnlyAlertOnce(true).setOngoing(true)
          .setWhen(new Date().getTime());
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
        addVpnActionsToNotification(mNotifyBuilder);
      }

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
        lpNotificationExtras(mNotifyBuilder, Notification.CATEGORY_SERVICE);
    }

    int priority = PRIORITY_DEFAULT;
    if (channel.equals(NOTIFICATION_CHANNEL_BG_ID))
      priority = PRIORITY_MIN;
    else if (channel.equals(NOTIFICATION_CHANNEL_USERREQ_ID))
      priority = PRIORITY_MAX;

    mNotifyBuilder.setSmallIcon(icon);
    mNotifyBuilder.setContentText(msg);

    if (status == ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT) {
      // Some state producers do not have an activity Intent (notably the
      // initial service state). PendingIntent.getActivity() rejects null and
      // used to crash the service while building its foreground notification.
      if (intent == null) {
        intent = new Intent(this, vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
      }
      int pendingIntentFlags = 0;
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        pendingIntentFlags = PendingIntent.FLAG_IMMUTABLE;
      }
      PendingIntent pIntent = PendingIntent.getActivity(this, 0, intent, pendingIntentFlags);
      mNotifyBuilder.setContentIntent(pIntent);
    } else {
      mNotifyBuilder.setContentIntent(getGraphPendingIntent(this));
    }

    if (when != 0)
      mNotifyBuilder.setWhen(when);

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
      jbNotificationExtras(priority, mNotifyBuilder);
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      mNotifyBuilder.setChannelId(channel);
    }

    String tickerText = msg;
    if (tickerText != null && !tickerText.equals(""))
      mNotifyBuilder.setTicker(tickerText);

    Notification notification = mNotifyBuilder.build();

    int notificationId = channel.hashCode();

    startForeground(notificationId, notification);

    mNotificationManager.notify(notificationId, notification);

    if (lastChannel != null && !channel.equals(lastChannel)) {
      mNotificationManager.cancel(lastChannel.hashCode());
    }
    lastChannel = channel;
  }

  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  private void lpNotificationExtras(Notification.Builder nbuilder, String category) {
    nbuilder.setCategory(category);
    nbuilder.setLocalOnly(true);
  }

  @TargetApi(Build.VERSION_CODES.JELLY_BEAN)
  private void jbNotificationExtras(int priority, Notification.Builder nbuilder) {
    try {
      if (priority != 0) {
        Method setpriority = nbuilder.getClass().getMethod("setPriority", int.class);
        setpriority.invoke(nbuilder, priority);

        Method setUsesChronometer = nbuilder.getClass().getMethod("setUsesChronometer",
            boolean.class);
        setUsesChronometer.invoke(nbuilder, true);
      }
    } catch (NoSuchMethodException | IllegalArgumentException | InvocationTargetException
        | IllegalAccessException e) {
      SkStatus.logException(e);
    }
  }

  @RequiresApi(api = Build.VERSION_CODES.JELLY_BEAN)
  private void addVpnActionsToNotification(Notification.Builder nbuilder) {

    Intent reconnectVPN = new Intent(this, MainReceiver.class);
    reconnectVPN.setAction(MainReceiver.ACTION_SERVICE_RESTART);

    Intent disconnectVPN = new Intent(this, MainReceiver.class);
    disconnectVPN.setAction(MainReceiver.ACTION_SERVICE_STOP);

    int broadcastFlags = PendingIntent.FLAG_CANCEL_CURRENT;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      broadcastFlags |= PendingIntent.FLAG_IMMUTABLE;
    }

    PendingIntent reconnectPendingIntent = PendingIntent.getBroadcast(this, 0, reconnectVPN,
        broadcastFlags);
    nbuilder.addAction(R.drawable.ic_autorenew, getString(R.string.reconnect),
        reconnectPendingIntent);

    PendingIntent disconnectPendingIntent = PendingIntent.getBroadcast(this, 0, disconnectVPN,
        broadcastFlags);
    nbuilder.addAction(R.drawable.ic_power_standby, getString(R.string.stop),
        disconnectPendingIntent);
  }

  private int getIconByConnectionStatus(ConnectionStatus level) {
    switch (level) {
      case LEVEL_CONNECTED:
        return R.drawable.ic_nusantara1;
      case LEVEL_AUTH_FAILED:
      case LEVEL_NONETWORK:
      case LEVEL_NOTCONNECTED:
      case LEVEL_CONNECTING_NO_SERVER_REPLY_YET:
      case LEVEL_CONNECTING_SERVER_REPLIED:
      case UNKNOWN_LEVEL:
      default:
        return R.drawable.ic_nusantara1;
    }
  }

  // Usado também pelo tunnel VPN
  public static PendingIntent getGraphPendingIntent(Context context) {
    // The old string-based component pointed at SocksHttpMainActivity, which
    // is not part of this package. Use the real launcher activity so the
    // foreground notification is both safe to build and safe to open.
    Intent intent = new Intent(context, vpn.aceinjector.pro.by.toxicdeemodder.MainActivity.class);
    intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);

    int flags = 0;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      flags = PendingIntent.FLAG_IMMUTABLE;
    }

    PendingIntent startLW = PendingIntent.getActivity(context, 0, intent, flags);
    return startLW;
  }

  /**
   * SkStatus.StateListener
   */

  @Override
  public void updateState(String state, String msg, int resid, ConnectionStatus level,
      Intent intent) {

    // free-plan time accounting: runs even when no UI listener is attached
    try { com.nusantara.injector.account.ConnectionTimeManager.onState(getApplicationContext(), state); } catch (Throwable ignored) {}

    if (mTunnelThread == null)
      return;

    String channel = NOTIFICATION_CHANNEL_BG_ID;
    if (level.equals(ConnectionStatus.LEVEL_CONNECTED)) {
      channel = NOTIFICATION_CHANNEL_USERREQ_ID;
      if (!connectedSoundPlayed) {
        connectedSoundPlayed = true;
        try {
          com.nusantara.injector.util.NotifSound.play(this);
        } catch (Throwable ignored) {
        }
        if (mPrefs.getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
            Settings.bTUNNEL_TYPE_SSH_DIRECT) != Settings.bTUNNEL_TYPE_V2RAY) {
          try {
            vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager
                .schedulePostConnectRefresh(getApplicationContext());
          } catch (Throwable ignored) {
          }
        }
      }
    } else {
      connectedSoundPlayed = false;
    }

    String stateMsg;
    // ACE: for the V2Ray tunnel type the notification text comes from the
    // copied service's state ("Connecting to <profile>" -> "Connected -
    // <profile>") instead of the generic SSH state strings.
    if (mPrefs.getPrefsPrivate().getInt(Settings.TUNNELTYPE_KEY,
        Settings.bTUNNEL_TYPE_SSH_DIRECT) == Settings.bTUNNEL_TYPE_V2RAY) {
      stateMsg = com.nusantara.injector.v2ray.AceV2RayBridge.notificationStateText(level);
    } else {
      stateMsg = getString(SkStatus.getLocalizedState(SkStatus.getLastState()));
    }
    showNotification(stateMsg, channel, 0, level, null);
  }

  /**
   * Tunnel Broadcast
   */

  private ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
    @Override
    public void onAvailable(Network net) {
      SkStatus.logDebug("Available Network");
    }

    @Override
    public void onLost(Network net) {
      SkStatus.logDebug("Lost Network");
    }

    @Override
    public void onUnavailable() {
      SkStatus.logDebug("Unavailable Network");
    }
  };

  public static final String TUNNEL_SSH_RESTART_SERVICE = MainService.class.getName()
      + "::restartservicebroadcast",
      TUNNEL_SSH_STOP_SERVICE = MainService.class.getName() + "::stopservicebroadcast";

  private void startTunnelBroadcast() {
    if (Build.VERSION.SDK_INT >= 24) {
      connMgr.registerDefaultNetworkCallback(networkCallback);
    }

    IntentFilter broadcastFilter = new IntentFilter();
    broadcastFilter.addAction(TUNNEL_SSH_STOP_SERVICE);
    broadcastFilter.addAction(TUNNEL_SSH_RESTART_SERVICE);

    LocalBroadcastManager.getInstance(this).registerReceiver(mTunnelSSHBroadcastReceiver,
        broadcastFilter);
  }

  private void stopTunnelBroadcast() {
    LocalBroadcastManager.getInstance(this).unregisterReceiver(mTunnelSSHBroadcastReceiver);

    if (Build.VERSION.SDK_INT >= 24)
      connMgr.unregisterNetworkCallback(networkCallback);
  }

  private BroadcastReceiver mTunnelSSHBroadcastReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent) {
      final String action = intent.getAction();

      if (action == null) {
        return;
      }

      if (action.equals(TUNNEL_SSH_RESTART_SERVICE)) {
        new Thread(new Runnable() {
          @Override
          public void run() {
            if (mTunnelManager != null) {
              mTunnelManager.reconnectSSH();
            }
          }
        }).start();
      }

      else if (action.equals(TUNNEL_SSH_STOP_SERVICE)) {
        endTunnelService();
      }
    }
  };

  private static String lastStateMsg;

  protected void networkStateChange(Context context, boolean showStatusRepetido) {
    String netstatestring;

    try {
      NetworkInfo networkInfo = connMgr.getActiveNetworkInfo();

      if (networkInfo == null) {
        netstatestring = "not connected";
      } else {
        String subtype = networkInfo.getSubtypeName();
        if (subtype == null)
          subtype = "";
        String extrainfo = networkInfo.getExtraInfo();
        if (extrainfo == null)
          extrainfo = "";

        netstatestring = String.format("%2$s %4$s to %1$s %3$s", networkInfo.getTypeName(),
            networkInfo.getDetailedState(), extrainfo, subtype);
      }

    } catch (Exception e) {
      netstatestring = e.getMessage();
    }

    if (showStatusRepetido || !netstatestring.equals(lastStateMsg))
      SkStatus.logInfo(netstatestring);

    lastStateMsg = netstatestring;
  }
}