package vpn.aceinjector.pro.by.toxicdeemodder.data.account

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Periodic WorkManager job (15-minute interval, no exact alarms) that enforces
 * offline Premium entitlement rules and refreshes from Supabase when due (6h) and online.
 */
class EntitlementCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        PremiumEntitlementManager.checkAndEnforce(applicationContext)
        PremiumEntitlementManager.verifyOnlineIfDue(applicationContext)
        runCatching {
            vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.refreshIfDue(applicationContext)
        }
        return Result.success()
    }
}
