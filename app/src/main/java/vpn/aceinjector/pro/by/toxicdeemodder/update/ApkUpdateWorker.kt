package vpn.aceinjector.pro.by.toxicdeemodder.update

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class ApkUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val versionCode = inputData.getInt(KEY_VERSION_CODE, 0)
        val url = inputData.getString(KEY_URL).orEmpty()
        val sha256 = inputData.getString(KEY_SHA256).orEmpty()
        val sizeBytes = inputData.getLong(KEY_SIZE, 0L)
        val versionName = inputData.getString(KEY_VERSION_NAME).orEmpty()
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val message = inputData.getString(KEY_MESSAGE).orEmpty()
        val force = inputData.getBoolean(KEY_FORCE, false)
        if (versionCode <= 0 || url.isBlank()) return Result.failure()

        val dest = AppUpdater.apkFile(applicationContext, versionCode)
        val part = AppUpdater.partialFile(applicationContext, versionCode)
        if (dest.exists() &&
            AppUpdater.looksLikeApk(dest) &&
            AppUpdater.sha256Matches(dest, sha256) &&
            AppUpdater.sizeMatches(dest, sizeBytes.takeIf { it > 0L })
        ) {
            AppUpdater.markReady(applicationContext, dest, versionCode, versionName, title, message, force)
            return Result.success()
        }

        AppUpdater.showProgressNotification(applicationContext, versionName, 0, part.length(), sizeBytes)
        return try {
            download(url, part, versionName, sizeBytes)
            if (!AppUpdater.looksLikeApk(part)) {
                Log.w(TAG, "Downloaded file is not an APK; rejecting")
                part.delete()
                AppUpdater.cancelProgressNotification(applicationContext)
                return Result.failure()
            }
            if (!AppUpdater.sizeMatches(part, sizeBytes.takeIf { it > 0L })) {
                Log.w(TAG, "APK size mismatch; rejecting")
                part.delete()
                AppUpdater.cancelProgressNotification(applicationContext)
                return Result.failure()
            }
            if (!AppUpdater.sha256Matches(part, sha256)) {
                Log.w(TAG, "APK SHA-256 mismatch; rejecting")
                part.delete()
                AppUpdater.cancelProgressNotification(applicationContext)
                return Result.failure()
            }
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
            AppUpdater.cleanupOldApks(applicationContext, keepVersionCode = versionCode)
            AppUpdater.markReady(applicationContext, dest, versionCode, versionName, title, message, force)
            Result.success()
        } catch (err: Throwable) {
            Log.w(TAG, "APK download failed: ${err.message}")
            AppUpdater.showProgressNotification(
                applicationContext,
                versionName,
                -1,
                part.length(),
                sizeBytes
            )
            Result.retry()
        }
    }

    private suspend fun download(url: String, part: java.io.File, versionName: String, expectedSize: Long) {
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
        val existing = if (part.exists()) part.length() else 0L
        val requestBuilder = Request.Builder().url(url).get()
        if (existing > 0L) {
            requestBuilder.header("Range", "bytes=$existing-")
        }
        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                error("HTTP ${response.code}")
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("text/html") || contentType.contains("application/json") ||
                contentType.contains("text/plain")
            ) {
                error("URL did not return an APK ($contentType)")
            }
            val body = response.body ?: error("Empty body")
            val append = response.code == 206 && existing > 0L
            if (!append && part.exists()) part.delete()
            val total = when {
                expectedSize > 0L -> expectedSize
                body.contentLength() > 0L && append -> existing + body.contentLength()
                body.contentLength() > 0L -> body.contentLength()
                else -> 0L
            }
            var written = if (append) existing else 0L
            var lastNotified = 0L
            FileOutputStream(part, append).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        written += n
                        val now = System.currentTimeMillis()
                        if (now - lastNotified >= 400L) {
                            lastNotified = now
                            val percent = if (total > 0L) ((written * 100L) / total).toInt().coerceIn(0, 100) else 0
                            setProgress(
                                workDataOf(
                                    KEY_PROGRESS_BYTES to written,
                                    KEY_PROGRESS_TOTAL to total,
                                    KEY_PROGRESS_PERCENT to percent
                                )
                            )
                            AppUpdater.showProgressNotification(
                                applicationContext,
                                versionName,
                                percent,
                                written,
                                total
                            )
                        }
                    }
                }
            }
            val percent = if (total > 0L) 100 else 0
            setProgress(
                workDataOf(
                    KEY_PROGRESS_BYTES to written,
                    KEY_PROGRESS_TOTAL to total,
                    KEY_PROGRESS_PERCENT to percent
                )
            )
        }
    }

    companion object {
        private const val TAG = "ACE_UPDATER"
        const val KEY_VERSION_CODE = "version_code"
        const val KEY_URL = "download_url"
        const val KEY_SHA256 = "apk_sha256"
        const val KEY_SIZE = "apk_size_bytes"
        const val KEY_VERSION_NAME = "version_name"
        const val KEY_TITLE = "title"
        const val KEY_MESSAGE = "message"
        const val KEY_FORCE = "force"
        const val KEY_PROGRESS_BYTES = "progress_bytes"
        const val KEY_PROGRESS_TOTAL = "progress_total"
        const val KEY_PROGRESS_PERCENT = "progress_percent"
    }
}
