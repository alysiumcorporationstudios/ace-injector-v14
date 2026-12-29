package vpn.aceinjector.pro.by.toxicdeemodder.data.remote

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class RemoteConfigRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val ok = RemoteConfig.refreshBlocking(applicationContext)
        return if (ok) Result.success() else Result.retry()
    }
}
