package vpn.aceinjector.pro.by.toxicdeemodder

import android.app.Application
import vpn.aceinjector.pro.by.toxicdeemodder.service.NotificationHelper
import com.nusantara.injector.ExceptionHandler
import com.nusantara.injector.MainApp
import com.nusantara.injector.account.AccountManager
import com.nusantara.injector.account.ConnectionTimeManager
import com.nusantara.injector.account.SupabaseAccountClient
import com.nusantara.injector.security.SecurityIntegrityChecker
import com.nusantara.injector.util.CloudSyncManager
import com.nusantara.injector.util.KillSwitchManager
import com.nusantara.injector.util.NetState
import com.nusantara.injector.util.NotificationPollService
import com.nusantara.injector.util.NotificationsRepo
import com.nusantara.injector.util.StatsReporter
import com.nusantara.injector.util.TrafficMonitor
import com.nusantara.injector.util.UsageRecorder
import com.nusantara.injector.v2ray.AceV2RayBridge
import com.nusantara.mdevz.MainCore
import com.nusantara.mdevz.logger.SkStatus

class AceApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val integrity = SecurityIntegrityChecker.verifyIntegrity(this)
        if (!integrity.valid) {
            throw SecurityException("Unofficial/modified build detected: ${integrity.reason}")
        }
        MainApp.attach(this)
        TrafficMonitor.appContext = applicationContext

        runCatching {
            vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences.migrateFromV14IfNeeded(this)
        }.onFailure { android.util.Log.e("ACE_INIT", "v14->v15 prefs migration failed", it) }

        runCatching { Thread.setDefaultUncaughtExceptionHandler(ExceptionHandler(this)) }
            .onFailure { android.util.Log.e("ACE_INIT", "ExceptionHandler init failed", it) }
        NotificationHelper.ensureChannels(this)

        // Real SSH/SSL & V2Ray runtime initialization
        runCatching { MainCore.init(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "MainCore init failed", it) }
        runCatching { AceV2RayBridge.init(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "AceV2RayBridge init failed", it) }

        // Real background services & telemetry
        runCatching { UsageRecorder.init(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "UsageRecorder init failed", it) }
        runCatching { KillSwitchManager.init(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "KillSwitchManager init failed", it) }
        runCatching { CloudSyncManager.init(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "CloudSyncManager init failed", it) }
        runCatching { NotificationsRepo.initCursorIfFirstRun(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "NotificationsRepo init failed", it) }
        runCatching { StatsReporter.init(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "StatsReporter init failed", it) }
        runCatching { NotificationPollService.schedule(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "NotificationPollService schedule failed", it) }

        // Start.io primary ad network initialization (skipped for Premium users)
        runCatching {
            vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager.initStartIoAtStartup(this)
        }.onFailure { android.util.Log.e("ACE_INIT", "Start.io init failed", it) }

        // Bind connection timer to live SkStatus transitions
        SkStatus.addStateListener { state, _, _, _, _ ->
            runCatching { ConnectionTimeManager.onState(applicationContext, state) }
                .onFailure { android.util.Log.e("ACE_INIT", "ConnectionTimeManager state failed", it) }
        }

        // Refresh entitlement & cloud state whenever network comes up
        runCatching {
            NetState.listen(this) { online ->
                if (online && AccountManager.isAuthenticated(applicationContext)) {
                    runCatching { SupabaseAccountClient.loadProfile(applicationContext, null) }
                        .onFailure { android.util.Log.e("ACE_INIT", "Profile refresh failed", it) }
                    runCatching { CloudSyncManager.pushDebounced(applicationContext, "online") }
                        .onFailure { android.util.Log.e("ACE_INIT", "CloudSync push failed", it) }
                }
            }
        }.onFailure { android.util.Log.e("ACE_INIT", "NetState listener failed", it) }

        // Startup server entitlement verification (Keystore HMAC-signed cache)
        if (AccountManager.isAuthenticated(this)) {
            runCatching { SupabaseAccountClient.loadProfile(this, null) }
                .onFailure { android.util.Log.e("ACE_INIT", "Startup profile load failed", it) }
        }
    }
}
