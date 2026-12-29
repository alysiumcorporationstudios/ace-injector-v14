package vpn.aceinjector.pro.by.toxicdeemodder.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.nusantara.injector.util.StatsReporter
import org.json.JSONObject
import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig
import vpn.aceinjector.pro.by.toxicdeemodder.MainActivity
import vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfigEvaluator
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Sideloaded APK updater. Downloads a full APK into app-private cache, verifies
 * optional SHA-256 / size, then asks the user to install through the system
 * package installer. Never installs silently and never loads dynamic code.
 */
object AppUpdater {
    private const val TAG = "ACE_UPDATER"
    const val CHANNEL_ID = "ace_update_channel"
    const val NOTIF_ID = 1001
    const val PREF_ALLOW_METERED = "update_allow_metered"
    const val PREF_READY_PATH = "update_ready_apk_path"
    const val PREF_READY_CODE = "update_ready_version_code"
    const val PREF_READY_NAME = "update_ready_version_name"
    const val PREF_READY_TITLE = "update_ready_title"
    const val PREF_READY_MESSAGE = "update_ready_message"
    const val PREF_FORCE = "update_ready_force"
    const val EXTRA_INSTALL_UPDATE = "ace_install_update"
    private const val WORK_NAME = "ace_apk_update_download"
    private const val UPDATE_DIR = "updates"

    data class UpdateDecision(
        val updateAvailable: Boolean,
        val updateBlocked: Boolean,
        val inRollout: Boolean
    )

    @JvmStatic
    fun decide(
        currentVersionCode: Int,
        remoteVersionCode: Int,
        minVersionCode: Int,
        forceUpdate: Boolean,
        rolloutPercent: Int,
        installId: String,
        latestVersion: String = "",
        currentVersionName: String = BuildConfig.VERSION_NAME,
        minVersion: String = ""
    ): UpdateDecision {
        val higherCode = remoteVersionCode > 0 && remoteVersionCode > currentVersionCode
        val higherName = latestVersion.isNotBlank() && compareSemVer(latestVersion, currentVersionName) > 0
        val belowMinCode = minVersionCode > 0 && minVersionCode > currentVersionCode
        val belowMinName = minVersion.isNotBlank() && compareSemVer(minVersion, currentVersionName) > 0
        val newer = higherCode || higherName || belowMinCode || belowMinName
        val inRollout = RemoteConfigEvaluator.inRollout(
            installId.ifBlank { "unknown" },
            "app_update",
            rolloutPercent.coerceIn(0, 100)
        )
        val mandatory = belowMinCode || belowMinName || forceUpdate
        val rolledOut = newer && (mandatory || inRollout)
        return UpdateDecision(
            updateAvailable = rolledOut,
            updateBlocked = rolledOut && mandatory,
            inRollout = inRollout
        )
    }

    @JvmStatic
    fun sha256Matches(file: File, expectedHex: String?): Boolean {
        val expected = expectedHex?.trim()?.lowercase(Locale.US).orEmpty()
        if (expected.isEmpty()) return true
        if (!file.exists() || !file.isFile) return false
        val actual = sha256Hex(file)
        return actual.equals(expected, ignoreCase = true)
    }

    @JvmStatic
    fun sizeMatches(file: File, expectedBytes: Long?): Boolean {
        if (expectedBytes == null || expectedBytes <= 0L) return true
        return file.exists() && file.length() == expectedBytes
    }

    @JvmStatic
    fun looksLikeApk(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        FileInputStream(file).use { input ->
            val header = ByteArray(4)
            if (input.read(header) != 4) return false
            return header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
        }
    }

    @JvmStatic
    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { b -> "%02x".format(b) }
    }

    @JvmStatic
    fun compareSemVer(a: String, b: String): Int {
        val partsA = a.replace(Regex("[^0-9.]"), "").split(".").filter { it.isNotBlank() }.map { it.toIntOrNull() ?: 0 }
        val partsB = b.replace(Regex("[^0-9.]"), "").split(".").filter { it.isNotBlank() }.map { it.toIntOrNull() ?: 0 }
        val max = maxOf(partsA.size, partsB.size)
        for (i in 0 until max) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun apkDir(context: Context): File = File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }

    fun apkFile(context: Context, versionCode: Int): File =
        File(apkDir(context), "ace-injector-v15-$versionCode.apk")

    fun partialFile(context: Context, versionCode: Int): File =
        File(apkDir(context), "ace-injector-v15-$versionCode.apk.part")

    @JvmStatic
    fun cleanupOldApks(context: Context, keepVersionCode: Int = 0) {
        val dir = apkDir(context)
        dir.listFiles()?.forEach { file ->
            val keep = keepVersionCode > 0 && file.name.contains("-$keepVersionCode.")
            if (!keep) {
                runCatching { file.delete() }
            }
        }
        val prefs = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val readyCode = prefs.getInt(PREF_READY_CODE, 0)
        if (readyCode > 0 && readyCode <= BuildConfig.VERSION_CODE) {
            prefs.edit()
                .remove(PREF_READY_PATH)
                .remove(PREF_READY_CODE)
                .remove(PREF_READY_NAME)
                .remove(PREF_READY_TITLE)
                .remove(PREF_READY_MESSAGE)
                .remove(PREF_FORCE)
                .apply()
        }
    }

    @JvmStatic
    fun onAppStart(context: Context) {
        cleanupOldApks(context)
        ensureChannel(context)
    }

    @JvmStatic
    fun enqueueDownload(
        context: Context,
        versionCode: Int,
        downloadUrl: String,
        sha256: String?,
        sizeBytes: Long,
        versionName: String,
        title: String,
        message: String,
        force: Boolean
    ) {
        if (downloadUrl.isBlank() || versionCode <= BuildConfig.VERSION_CODE) return
        val appCtx = context.applicationContext
        val allowMetered = appCtx.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_ALLOW_METERED, true)
        val networkType = if (allowMetered) NetworkType.CONNECTED else NetworkType.UNMETERED
        val request = OneTimeWorkRequestBuilder<ApkUpdateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(networkType).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(
                workDataOf(
                    ApkUpdateWorker.KEY_VERSION_CODE to versionCode,
                    ApkUpdateWorker.KEY_URL to downloadUrl,
                    ApkUpdateWorker.KEY_SHA256 to (sha256 ?: ""),
                    ApkUpdateWorker.KEY_SIZE to sizeBytes,
                    ApkUpdateWorker.KEY_VERSION_NAME to versionName,
                    ApkUpdateWorker.KEY_TITLE to title,
                    ApkUpdateWorker.KEY_MESSAGE to message,
                    ApkUpdateWorker.KEY_FORCE to force
                )
            )
            .build()
        WorkManager.getInstance(appCtx).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    @JvmStatic
    fun markReady(
        context: Context,
        apk: File,
        versionCode: Int,
        versionName: String,
        title: String,
        message: String,
        force: Boolean
    ) {
        context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(PREF_READY_PATH, apk.absolutePath)
            .putInt(PREF_READY_CODE, versionCode)
            .putString(PREF_READY_NAME, versionName)
            .putString(PREF_READY_TITLE, title)
            .putString(PREF_READY_MESSAGE, message)
            .putBoolean(PREF_FORCE, force)
            .apply()
        showReadyNotification(context, versionName, message)
    }

    @JvmStatic
    fun readyApk(context: Context): File? {
        val prefs = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val path = prefs.getString(PREF_READY_PATH, null) ?: return null
        val file = File(path)
        return if (file.exists()) file else null
    }

    @JvmStatic
    fun isUpdateReady(context: Context): Boolean {
        val prefs = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val code = prefs.getInt(PREF_READY_CODE, 0)
        return code > BuildConfig.VERSION_CODE && readyApk(context) != null
    }

    @JvmStatic
    fun installReadyApk(context: Context): Boolean {
        val apk = readyApk(context) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settings = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settings) }
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            Log.w(TAG, "Could not launch installer: ${it.message}")
            false
        }
    }

    fun showReadyNotification(context: Context, versionName: String, message: String) {
        ensureChannel(context)
        val launch = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_INSTALL_UPDATE, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context,
            42,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Update ready – install now?")
            .setContentText(message.ifBlank { "ACE Injector Pro v$versionName is ready to install." })
            .setStyle(Notification.BigTextStyle().bigText(message.ifBlank { "ACE Injector Pro v$versionName is ready to install." }))
            .setAutoCancel(true)
            .setContentIntent(pending)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(NOTIF_ID, builder.build())
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, "App Updates", NotificationManager.IMPORTANCE_HIGH)
        channel.description = "Notifies when a verified ACE Injector update is ready to install"
        nm.createNotificationChannel(channel)
    }

    @JvmStatic
    fun parseVersionRow(row: JSONObject, installId: String): ParsedVersion {
        val latestVer = row.optString("latest_version", BuildConfig.VERSION_NAME).trim()
        val minVer = row.optString("min_version", "").trim()
        val remoteCode = row.optInt("version_code", 0)
        val minCode = row.optInt("min_version_code", 0)
        val force = row.optBoolean("force_update", false)
        val rollout = if (row.has("rollout_percent") && !row.isNull("rollout_percent")) {
            row.optInt("rollout_percent", 100)
        } else {
            100
        }
        val decision = decide(
            currentVersionCode = BuildConfig.VERSION_CODE,
            remoteVersionCode = remoteCode,
            minVersionCode = minCode,
            forceUpdate = force,
            rolloutPercent = rollout,
            installId = installId,
            latestVersion = latestVer,
            currentVersionName = BuildConfig.VERSION_NAME,
            minVersion = minVer
        )
        return ParsedVersion(
            latestVersion = latestVer.ifBlank { BuildConfig.VERSION_NAME },
            minVersion = minVer,
            versionCode = remoteCode,
            minVersionCode = minCode,
            forceUpdate = force,
            title = row.optString("title", "Update Required").ifBlank { "Update Required" },
            message = row.optString(
                "message",
                "A newer version of ACE Injector Pro is available. Please update to continue using the app."
            ).ifBlank { "A newer version of ACE Injector Pro is available. Please update to continue using the app." },
            downloadUrl = row.optString("download_url", "").trim(),
            apkSha256 = row.optString("apk_sha256", "").trim(),
            apkSizeBytes = row.optLong("apk_size_bytes", 0L),
            releaseNotes = row.optString("release_notes", "").trim(),
            rolloutPercent = rollout,
            updateAvailable = decision.updateAvailable,
            updateBlocked = decision.updateBlocked
        )
    }

    data class ParsedVersion(
        val latestVersion: String,
        val minVersion: String,
        val versionCode: Int,
        val minVersionCode: Int,
        val forceUpdate: Boolean,
        val title: String,
        val message: String,
        val downloadUrl: String,
        val apkSha256: String,
        val apkSizeBytes: Long,
        val releaseNotes: String,
        val rolloutPercent: Int,
        val updateAvailable: Boolean,
        val updateBlocked: Boolean
    )

    @JvmStatic
    fun currentInstallId(context: Context): String = StatsReporter.installId(context)

    /** Background check used by UpdateCheckService. Extends the existing updater path. */
    @JvmStatic
    fun checkFromSupabaseBlocking(context: Context): ParsedVersion? {
        return try {
            val arr = com.nusantara.injector.util.AceApi.get(
                "/rest/v1/app_versions?select=*&platform=eq.android&limit=1",
                context
            )
            val row = arr.optJSONObject(0) ?: return null
            val parsed = parseVersionRow(row, currentInstallId(context))
            if (parsed.updateAvailable) {
                enqueueDownload(
                    context = context,
                    versionCode = parsed.versionCode,
                    downloadUrl = parsed.downloadUrl,
                    sha256 = parsed.apkSha256,
                    sizeBytes = parsed.apkSizeBytes,
                    versionName = parsed.latestVersion,
                    title = parsed.title,
                    message = parsed.releaseNotes.ifBlank { parsed.message },
                    force = parsed.updateBlocked
                )
            } else {
                cleanupOldApks(context)
            }
            parsed
        } catch (err: Throwable) {
            Log.w(TAG, "Supabase update check failed: ${err.message}")
            null
        }
    }
}
