package com.nusantara.injector;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import androidx.preference.PreferenceManager;

import com.nusantara.mdevz.config.Settings;
import com.nusantara.mdevz.logger.SkStatus;

import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.net.Socket;

import vpn.aceinjector.by.toxicdeemodder.R;

public class InjectorService extends Service {

  private static final String CHANNEL_ID = "nusantara_injector_service";
  private static final String CHANNEL_NAME = "Nusantara Injector";

  private static final int NOTIFICATION_ID = 2;

  private static boolean mNotificationAlwaysVisible = false;

  private NotificationManager notificationManager;
  private Settings mConfig;
  private SharedPreferences mPref;

  private Thread mThread;
  private Handler mHandler;

  private static Socket output = null;
  private Socket input;
  private ServerSocket listen_socket;

  @Override
  public void onCreate() {
    super.onCreate();

    mConfig = new Settings(this);
    mHandler = new Handler(Looper.getMainLooper());

    mPref = PreferenceManager.getDefaultSharedPreferences(this);

    notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);

    createNotificationChannel();
  }

  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {

    String action = null;

    if (intent != null) {
      action = intent.getAction();
    }

    if ("START".equals(action)) {

      startInjection();

    } else if ("STOP".equals(action)) {

      stopInjection();
    }

    return START_STICKY;
  }

  private void startInjection() {

    if (mThread != null && mThread.isAlive()) {
      return;
    }

    /*
     * Android requires a foreground notification when this service performs long-running background work.
     */
    showNotification("Injection service is running", "Nusantara Injector",
        mNotificationAlwaysVisible, System.currentTimeMillis());

    mThread = new Thread(ssl, "InjectorServiceThread");
    mThread.start();
  }

  private void stopInjection() {

    if (mThread != null) {
      mThread.interrupt();
      mThread = null;
    }

    closeSockets();

    try {
      stopForeground(true);
    } catch (Exception ignored) {
    }

    stopSelf();
  }

  private final Runnable http = new Runnable() {

    @Override
    public void run() {

      try {

        int portaLocal = Integer.parseInt(mConfig.getPrivString(Settings.PORTA_LOCAL_KEY));

        listen_socket = new ServerSocket(portaLocal);
        listen_socket.setReuseAddress(true);

        while (!Thread.currentThread().isInterrupted()) {

          input = listen_socket.accept();

          if (input != null) {
            input.setSoTimeout(0);
            input.setKeepAlive(true);
          }

          if (output != null) {
            try {
              output.setKeepAlive(true);
            } catch (Exception ignored) {
            }
          }

          /*
           * The old code had:
           *
           * if (output == null) { output.close(); }
           *
           * which causes a NullPointerException.
           */

          if (output != null && output.isConnected()) {

            /*
             * Your HTTP tunnel implementation goes here.
             *
             * Example:
             *
             * HTTPThread sc1 = new HTTPThread( InjectorService.this, input, output, true );
             *
             * HTTPThread sc2 = new HTTPThread( InjectorService.this, output, input, false );
             *
             * sc1.start(); sc2.start();
             */
          }
        }

      } catch (Exception e) {

        if (mConfig != null && mConfig.getModoDebug()) {
          SkStatus.logException("InjectorService", e);
        }

      } finally {

        closeServerSocket();
      }
    }
  };

  private final Runnable ssl = new Runnable() {

    @Override
    public void run() {

      /*
       * The service notification is started before this thread, so Android does not kill the service while it is running.
       */

      try {

        // Your SSL/injection implementation goes here.

      } catch (Exception e) {

        if (mConfig != null && mConfig.getModoDebug()) {
          SkStatus.logException("InjectorService", e);
        }
      }
    }
  };

  private void createNotificationChannel() {

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

      NotificationChannel channel = new NotificationChannel(CHANNEL_ID, CHANNEL_NAME,
          NotificationManager.IMPORTANCE_LOW);

      channel.setDescription("Nusantara Injector service");

      channel.enableLights(false);
      channel.enableVibration(false);
      channel.setShowBadge(false);

      if (notificationManager != null) {
        notificationManager.createNotificationChannel(channel);
      }
    }
  }

  private void showNotification(String content, String title, boolean lowPriority, long when) {

    if (notificationManager == null) {
      notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    }

    Notification.Builder builder;

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

      builder = new Notification.Builder(this, CHANNEL_ID);

    } else {

      builder = new Notification.Builder(this);
    }

    builder.setContentTitle(title == null || title.isEmpty() ? "Nusantara Injector" : title);

    builder.setContentText(content == null ? "" : content);

    builder.setOnlyAlertOnce(true);
    builder.setOngoing(true);
    builder.setSmallIcon(R.drawable.ic_nusantara1);

    if (when != 0) {
      builder.setWhen(when);
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
      jbNotificationExtras(lowPriority, builder);
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      lpNotificationExtras(builder);
    }

    if (title != null && !title.isEmpty()) {
      builder.setTicker(title);
    }

    Notification notification = buildNotification(builder);

    notificationManager.notify(NOTIFICATION_ID, notification);

    /*
     * Android 8+ and newer require the service to become foreground quickly after being started.
     */
    startForeground(NOTIFICATION_ID, notification);
  }

  private Notification buildNotification(Notification.Builder builder) {

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
      return builder.build();
    }

    return builder.getNotification();
  }

  private void lpNotificationExtras(Notification.Builder builder) {

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {

      builder.setCategory(Notification.CATEGORY_SERVICE);
      builder.setLocalOnly(true);
    }
  }

  private void jbNotificationExtras(boolean lowPriority, Notification.Builder builder) {

    if (!lowPriority) {
      return;
    }

    try {

      Class<?>[] priorityParams = new Class<?>[1];
      priorityParams[0] = Integer.TYPE;

      Method priorityMethod = builder.getClass().getMethod("setPriority", priorityParams);

      priorityMethod.invoke(builder, -2);

    } catch (Exception ignored) {
    }

    try {

      Class<?>[] chronoParams = new Class<?>[1];
      chronoParams[0] = Boolean.TYPE;

      Method chronoMethod = builder.getClass().getMethod("setUsesChronometer", chronoParams);

      chronoMethod.invoke(builder, true);

    } catch (Exception ignored) {
    }
  }

  private void closeSockets() {

    if (input != null) {

      try {
        input.close();
      } catch (Exception ignored) {
      }

      input = null;
    }

    if (output != null) {

      try {
        output.close();
      } catch (Exception ignored) {
      }

      output = null;
    }

    closeServerSocket();
  }

  private void closeServerSocket() {

    if (listen_socket != null) {

      try {
        listen_socket.close();
      } catch (Exception ignored) {
      }

      listen_socket = null;
    }
  }

  @Override
  public void onDestroy() {

    stopInjection();

    if (mHandler != null) {
      mHandler.removeCallbacksAndMessages(null);
    }

    super.onDestroy();
  }
}