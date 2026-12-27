package vpn.aceinjector.pro.by.toxicdeemodder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nusantara.injector.util.LiveNotifications
import com.nusantara.injector.util.NotificationPollService
import com.nusantara.injector.util.NotificationsRepo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.Announcement
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.DeviceInfo
import vpn.aceinjector.pro.by.toxicdeemodder.util.AppIconOption
import vpn.aceinjector.pro.by.toxicdeemodder.util.DeviceAlertEvaluator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V15CommunityAnnouncementsIconsDevicesTest {

    @Test
    fun announcement_parsesImageAndDynamicButtons() {
        val json = JSONObject()
            .put("id", 42L)
            .put("title", "v15.1 Maintenance")
            .put("body", "Servers upgrading tonight.")
            .put("image_url", "https://cdn.example.com/banner.png")
            .put("badge", "UPDATE")
            .put("primary_button_label", "Got it")
            .put("visit_url", "https://t.me/AceInjectorVPN")
            .put("visit_button_label", "Open Telegram")
            .put("show_ok", true)
            .put("show_close", true)
            .put("target_plan", "premium")

        val ann = Announcement.fromJson(json)
        assertNotNull(ann)
        ann!!
        assertEquals(42L, ann.id)
        assertEquals("UPDATE", ann.badge)
        assertTrue(ann.hasValidImageUrl)
        assertTrue(ann.hasValidVisitUrl)
        assertEquals("Got it", ann.okLabel)
        assertEquals("Open Telegram", ann.visitLabel)
        assertTrue(ann.isEligible(isPremium = true, versionCode = 100, dismissedIds = emptySet(), nowMs = 1000L))
        assertFalse(ann.isEligible(isPremium = false, versionCode = 100, dismissedIds = emptySet(), nowMs = 1000L))
        assertFalse(ann.isEligible(isPremium = true, versionCode = 100, dismissedIds = setOf("42"), nowMs = 1000L))
    }

    @Test
    fun announcement_closeOnlyAndUnsafeUrlRejected() {
        val json = JSONObject()
            .put("id", 7L)
            .put("title", "Notice")
            .put("body", "Read carefully.")
            .put("image_url", "http://insecure.example.com/img.png")
            .put("visit_url", "javascript:alert(1)")
            .put("show_ok", false)
            .put("show_close", true)

        val ann = Announcement.fromJson(json)!!
        assertFalse(ann.hasValidImageUrl)
        assertFalse(ann.hasValidVisitUrl)
        assertFalse(ann.showOk)
        assertTrue(ann.showClose)
        assertNull(Announcement.fromJson(JSONObject().put("id", 1L).put("title", "").put("body", "")))
    }

    @Test
    fun appIcons_haveFourDistinctAliasesAndThreePremiumOnly() {
        val entries = AppIconOption.entries
        assertEquals(4, entries.size)
        assertEquals(4, entries.map { it.aliasSuffix }.toSet().size)
        assertFalse(AppIconOption.DEFAULT.isPremiumOnly)
        assertEquals(3, entries.count { it.isPremiumOnly })
        assertEquals(AppIconOption.GOLD, AppIconOption.fromId("gold"))
        assertEquals(AppIconOption.DEFAULT, AppIconOption.fromId("unknown_id"))
    }

    @Test
    fun deviceAlertEvaluator_seedsSilentlyThenAlertsPremiumOnly() {
        val mine = DeviceInfo(id = "dev-1", name = "Pixel 9", model = "", lastSeen = "now", isCurrent = true)
        val intruder = DeviceInfo(id = "dev-2", name = "Galaxy S24", model = "", lastSeen = "just now", isCurrent = false)

        // First run: baseline not seeded yet -> no false alarm
        val seed = DeviceAlertEvaluator.evaluate(
            isPremium = true,
            alertEnabled = true,
            baselineSeeded = false,
            knownDeviceIds = emptySet(),
            serverDevices = listOf(mine),
            currentDeviceId = "dev-1"
        )
        assertNull(seed.newlyAddedDevice)
        assertFalse(seed.currentDeviceRevoked)
        assertEquals(setOf("dev-1"), seed.updatedKnownIds)
        assertTrue(seed.shouldPersistBaseline)

        // Second run: intruder added, Premium + enabled -> alert fires
        val alert = DeviceAlertEvaluator.evaluate(
            isPremium = true,
            alertEnabled = true,
            baselineSeeded = true,
            knownDeviceIds = setOf("dev-1"),
            serverDevices = listOf(mine, intruder),
            currentDeviceId = "dev-1"
        )
        assertEquals("dev-2", alert.newlyAddedDevice?.id)
        assertFalse(alert.updatedKnownIds.contains("dev-2"))

        // Same scenario when Free user -> no alert
        val freeResult = DeviceAlertEvaluator.evaluate(
            isPremium = false,
            alertEnabled = true,
            baselineSeeded = true,
            knownDeviceIds = setOf("dev-1"),
            serverDevices = listOf(mine, intruder),
            currentDeviceId = "dev-1"
        )
        assertNull(freeResult.newlyAddedDevice)

        // Same scenario when alert toggle disabled -> no alert
        val disabledResult = DeviceAlertEvaluator.evaluate(
            isPremium = true,
            alertEnabled = false,
            baselineSeeded = true,
            knownDeviceIds = setOf("dev-1"),
            serverDevices = listOf(mine, intruder),
            currentDeviceId = "dev-1"
        )
        assertNull(disabledResult.newlyAddedDevice)

        // Current device removed remotely -> revoked = true
        val revoked = DeviceAlertEvaluator.evaluate(
            isPremium = true,
            alertEnabled = true,
            baselineSeeded = true,
            knownDeviceIds = setOf("dev-1", "dev-2"),
            serverDevices = listOf(intruder),
            currentDeviceId = "dev-1"
        )
        assertTrue(revoked.currentDeviceRevoked)
        assertNull(revoked.newlyAddedDevice)
    }

    @Test
    fun communityNotifications_routeToCommunityChannelAndDefaultOn() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        assertEquals(LiveNotifications.CHANNEL_COMMUNITY, NotificationPollService.channelFor("community"))
        assertTrue(NotificationsRepo.channelOn(ctx, "community"))
    }
}
