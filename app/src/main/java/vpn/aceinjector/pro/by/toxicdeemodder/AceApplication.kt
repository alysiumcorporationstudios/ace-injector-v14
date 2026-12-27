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

        runCatching { Thread.setDefaultUncaughtExceptionHandler(ExceptionHandler(this)) }
        NotificationHelper.ensureChannels(this)

        // Real SSH/SSL & V2Ray runtime initialization
        runCatching { MainCore.init(this) }
        runCatching { AceV2RayBridge.init(this) }

        // Real background services & telemetry
        runCatching { UsageRecorder.init(this) }
        runCatching { KillSwitchManager.init(this) }
        runCatching { CloudSyncManager.init(this) }
        runCatching { NotificationsRepo.initCursorIfFirstRun(this) }
        runCatching { StatsReporter.init(this) }
        runCatching { NotificationPollService.schedule(this) }

        // Start.io primary ad network initialization (skipped for Premium users)
        runCatching {
            vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager.initStartIoAtStartup(this)
        }

        // Bind connection timer to live SkStatus transitions
        SkStatus.addStateListener { state, _, _, _, _ ->
            runCatching { ConnectionTimeManager.onState(applicationContext, state) }
        }

        // Refresh entitlement & cloud state whenever network comes up
        runCatching {
            NetState.listen(this) { online ->
                if (online && AccountManager.isAuthenticated(applicationContext)) {
                    runCatching { SupabaseAccountClient.loadProfile(applicationContext, null) }
                    runCatching { CloudSyncManager.pushDebounced(applicationContext, "online") }
                }
            }
        }

        // Startup server entitlement verification (Keystore HMAC-signed cache)
        if (AccountManager.isAuthenticated(this)) {
            runCatching { SupabaseAccountClient.loadProfile(this, null) }
        }
    }
}
