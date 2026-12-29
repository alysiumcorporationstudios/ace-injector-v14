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
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager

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
            vpn.aceinjector.pro.by.toxicdeemodder.data.account.WelcomeGift.captureCandidate(this)
        }.onFailure { android.util.Log.e("ACE_INIT", "Welcome gift install detection failed", it) }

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
        runCatching { vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.init(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "RemoteConfig init failed", it) }
        runCatching { vpn.aceinjector.pro.by.toxicdeemodder.data.account.WelcomeGift.grantIfEligible(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "Welcome gift grant failed", it) }
        runCatching { vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.onAppStart(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "AppUpdater startup cleanup failed", it) }
        runCatching { NotificationPollService.schedule(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "NotificationPollService schedule failed", it) }

        // Offline entitlement enforcement & 15-minute WorkManager periodic check (no exact alarms)
        runCatching { PremiumEntitlementManager.checkAndEnforce(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "Offline entitlement check failed", it) }
        runCatching { PremiumEntitlementManager.schedulePeriodicWork(this) }
            .onFailure { android.util.Log.e("ACE_INIT", "Entitlement WorkManager schedule failed", it) }

        // Start.io primary ad network initialization (skipped for Premium users)
        runCatching {
            vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager.initStartIoAtStartup(this)
        }.onFailure { android.util.Log.e("ACE_INIT", "Start.io init failed", it) }

        // Bind connection timer & entitlement verification to live SkStatus transitions
        SkStatus.addStateListener { state, _, _, _, _ ->
            runCatching { ConnectionTimeManager.onState(applicationContext, state) }
                .onFailure { android.util.Log.e("ACE_INIT", "ConnectionTimeManager state failed", it) }
            if (state == SkStatus.SSH_CONECTADO) {
                runCatching { PremiumEntitlementManager.checkAndEnforce(applicationContext) }
                    .onFailure { android.util.Log.e("ACE_INIT", "SSH_CONECTADO offline entitlement check failed", it) }
                runCatching {
                    PremiumEntitlementManager.verifyOnlineAsync(
                        applicationContext,
                        force = false,
                        ignoreConnectivityCheck = true
                    )
                }.onFailure { android.util.Log.e("ACE_INIT", "SSH_CONECTADO online entitlement verify failed", it) }
                runCatching {
                    vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.refreshAsync(
                        applicationContext,
                        force = false,
                        ignoreConnectivityCheck = true
                    )
                }.onFailure { android.util.Log.e("ACE_INIT", "SSH_CONECTADO remote config refresh failed", it) }
            }
        }

        // Refresh entitlement & cloud state whenever network comes up
        runCatching {
            NetState.listen(this) { online ->
                if (online) {
                    runCatching {
                        PremiumEntitlementManager.verifyOnlineAsync(
                            applicationContext,
                            force = false,
                            ignoreConnectivityCheck = false
                        )
                    }.onFailure { android.util.Log.e("ACE_INIT", "Online entitlement verify failed", it) }
                    runCatching {
                        vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.refreshAsync(
                            applicationContext,
                            force = false,
                            ignoreConnectivityCheck = false
                        )
                    }.onFailure { android.util.Log.e("ACE_INIT", "Online remote config refresh failed", it) }
                    if (AccountManager.isAuthenticated(applicationContext)) {
                        runCatching { CloudSyncManager.pushDebounced(applicationContext, "online") }
                            .onFailure { android.util.Log.e("ACE_INIT", "CloudSync push failed", it) }
                    }
                }
            }
        }.onFailure { android.util.Log.e("ACE_INIT", "NetState listener failed", it) }

        // Startup server entitlement verification (checks profiles + app_flags.premium_enabled)
        runCatching {
            PremiumEntitlementManager.verifyOnlineAsync(
                this,
                force = false,
                ignoreConnectivityCheck = false
            )
        }.onFailure { android.util.Log.e("ACE_INIT", "Startup entitlement verify failed", it) }
    }
}
