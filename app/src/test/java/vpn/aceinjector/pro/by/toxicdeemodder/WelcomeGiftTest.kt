package vpn.aceinjector.pro.by.toxicdeemodder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.WelcomeGift
import vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WelcomeGiftTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ace_connection_time", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ace_account", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, RemoteConfig.CACHE_FILE).delete()
        RemoteConfig.resetForTesting()
        RemoteConfig.loadCacheSync(context)
    }

    @Test
    fun freshInstall_isDetectedWhenNoPriorStateExists() {
        val snapshot = WelcomeGift.InstallSnapshot(
            v15Keys = emptySet(),
            v14FileExists = false,
            v14Keys = emptySet(),
            timeKeys = emptySet(),
            accountKeys = emptySet()
        )
        assertTrue(WelcomeGift.isFreshInstall(snapshot))
    }

    @Test
    fun updateFromV15_isNotTreatedAsFreshInstall() {
        val snapshot = WelcomeGift.InstallSnapshot(
            v15Keys = setOf("onboarded", "remaining_free_ms", "app_open_count"),
            v14FileExists = false,
            v14Keys = emptySet(),
            timeKeys = setOf("remaining_ms"),
            accountKeys = emptySet()
        )
        assertFalse(WelcomeGift.isFreshInstall(snapshot))
    }

    @Test
    fun updateFromV14_orMigratedPrefs_isNotFresh() {
        assertFalse(
            WelcomeGift.isFreshInstall(
                WelcomeGift.InstallSnapshot(
                    v15Keys = emptySet(),
                    v14FileExists = true,
                    v14Keys = setOf("ssh_host"),
                    timeKeys = emptySet(),
                    accountKeys = emptySet()
                )
            )
        )
        assertFalse(
            WelcomeGift.isFreshInstall(
                WelcomeGift.InstallSnapshot(
                    v15Keys = setOf("migrated_from_v14"),
                    v14FileExists = false,
                    v14Keys = emptySet(),
                    timeKeys = emptySet(),
                    accountKeys = emptySet()
                )
            )
        )
    }

    @Test
    fun grantIfEligible_givesSixHoursOnceOnFreshInstall() {
        assertTrue(WelcomeGift.captureCandidate(context))
        val first = WelcomeGift.grantIfEligible(context)
        assertTrue(first.granted)
        assertEquals(360, first.minutes)
        assertEquals(
            360L * 60L * 1000L,
            context.getSharedPreferences("ace_connection_time", Context.MODE_PRIVATE).getLong("remaining_ms", 0L)
        )

        val second = WelcomeGift.grantIfEligible(context)
        assertTrue(second.granted)
        assertEquals(360, second.minutes)
        assertEquals(
            360L * 60L * 1000L,
            context.getSharedPreferences("ace_connection_time", Context.MODE_PRIVATE).getLong("remaining_ms", 0L)
        )
        assertTrue(WelcomeGift.dialogMessage(360).contains("6 hours"))
    }

    @Test
    fun grantIfEligible_skipsExistingV15Users() {
        context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("onboarded", true)
            .putLong("remaining_free_ms", 12L * 60L * 1000L)
            .commit()
        context.getSharedPreferences("ace_connection_time", Context.MODE_PRIVATE).edit()
            .putLong("remaining_ms", 12L * 60L * 1000L)
            .commit()

        assertFalse(WelcomeGift.captureCandidate(context))
        val result = WelcomeGift.grantIfEligible(context)
        assertFalse(result.granted)
        assertEquals(
            12L * 60L * 1000L,
            context.getSharedPreferences("ace_connection_time", Context.MODE_PRIVATE).getLong("remaining_ms", 0L)
        )
    }
}
