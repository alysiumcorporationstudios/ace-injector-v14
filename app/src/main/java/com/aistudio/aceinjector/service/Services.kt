package com.aistudio.aceinjector.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aistudio.aceinjector.R

object NotificationHelper {
    const val CHANNEL_STATUS = "ace_status"
    const val CHANNEL_ALERTS = "ace_alerts"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_STATUS, context.getString(R.string.notification_channel_service), NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.notification_channel_alerts), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun postAlert(context: Context, id: Int, title: String, body: String): Boolean {
        if (!canPost(context)) return false
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build()
        return runCatching {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        }.getOrDefault(false)
    }

    fun previewSound(context: Context, soundKey: String) {
        val resId = when (soundKey) {
            "drop" -> R.raw.ace_notify_drop
            "ping" -> R.raw.ace_notify_ping
            else -> R.raw.ace_notify_chime
        }
        runCatching {
            MediaPlayer.create(context, resId)?.apply {
                setOnCompletionListener { mp -> mp.release() }
                start()
            }
        }
    }
}

/**
 * VPN service stub prepared for native Xray/SSH/Hysteria2 core integration.
 * The imported repository (`ace_injector_v14_no_corhe`) intentionally omits
 * libv2ray.aar and native tunnel binaries; this service preserves Android
 * VpnService manifest wiring and foreground notification plumbing.
 */
class AceVpnService : VpnService() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationHelper.ensureChannels(this)
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_STATUS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Tunnel session active (no-core build)")
            .setOngoing(true)
            .build()
        startForeground(1001, notification)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    companion object {
        const val ACTION_STOP = "com.aistudio.aceinjector.STOP_VPN"
    }
}

class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        NotificationHelper.postAlert(
            context,
            2040,
            "Scheduled connect",
            "ACE Injector schedule triggered. Open the app to connect if VPN permission is needed."
        )
    }
}
