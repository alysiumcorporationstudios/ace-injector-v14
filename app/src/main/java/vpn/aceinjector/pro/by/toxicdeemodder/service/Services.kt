package vpn.aceinjector.pro.by.toxicdeemodder.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import vpn.aceinjector.pro.by.toxicdeemodder.R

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
 * Delegates scheduled connect/disconnect alarms to the real ScheduleReceiver.
 */
class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        com.nusantara.injector.util.ScheduleReceiver().onReceive(context, intent)
    }
}
