package vpn.aceinjector.pro.by.toxicdeemodder

import android.content.Context
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.WalkthroughController
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.buildAceWalkthroughSteps

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WalkthroughTourTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun buildSteps_freeIncludesBoostCard_premiumSkipsIt_noDuplicateIds() {
        val freeSteps = buildAceWalkthroughSteps(isPremium = false)
        val premiumSteps = buildAceWalkthroughSteps(isPremium = true)

        assertTrue(freeSteps.any { it.id == "home_boost_card" })
        assertFalse(premiumSteps.any { it.id == "home_boost_card" })
        assertEquals(freeSteps.size - 1, premiumSteps.size)
        assertEquals(freeSteps.map { it.id }.toSet().size, freeSteps.size)
        assertEquals("home_connect_button", freeSteps.first().id)
        assertEquals("nav_settings", freeSteps.last().id)
    }

    @Test
    fun controller_stepsForwardBackAndFinishesCleanly() {
        val controller = WalkthroughController()
        val steps = buildAceWalkthroughSteps(isPremium = true).take(3)

        assertFalse(controller.isActive)
        controller.start(steps)
        assertTrue(controller.isActive)
        assertEquals(0, controller.currentIndex)
        assertEquals(steps[0].id, controller.currentStep?.id)

        // Back at step 0 stays at 0
        controller.back()
        assertEquals(0, controller.currentIndex)

        assertFalse(controller.next())
        assertEquals(1, controller.currentIndex)
        controller.back()
        assertEquals(0, controller.currentIndex)

        assertFalse(controller.next())
        assertFalse(controller.next())
        assertEquals(2, controller.currentIndex)

        // Finishing last step returns true and deactivates tour
        assertTrue(controller.next())
        assertFalse(controller.isActive)
        assertNull(controller.currentStep)
    }

    @Test
    fun controller_dismissAndTargetRegistrationWork() {
        val controller = WalkthroughController()
        controller.registerTarget("empty", Rect.Zero)
        assertNull(controller.targetBounds("empty"))

        val rect = Rect(10f, 20f, 200f, 100f)
        controller.registerTarget("home_connect_button", rect)
        assertNotNull(controller.targetBounds("home_connect_button"))
        assertEquals(rect, controller.targetBounds("home_connect_button"))

        controller.start(buildAceWalkthroughSteps(isPremium = false))
        assertTrue(controller.isActive)
        controller.dismiss()
        assertFalse(controller.isActive)
    }

    @Test
    fun preferences_walkthroughSeenPersistsAndSurvivesResetDefaults() {
        val prefs = AcePreferences(context)
        assertFalse(prefs.hasSeenWalkthrough())
        assertFalse(prefs.loadSettings().walkthroughSeen)

        prefs.markWalkthroughSeen()
        assertTrue(prefs.hasSeenWalkthrough())
        assertTrue(prefs.loadSettings().walkthroughSeen)

        prefs.resetDefaults()
        assertTrue(prefs.hasSeenWalkthrough())
        assertTrue(prefs.loadSettings().walkthroughSeen)
    }
}
