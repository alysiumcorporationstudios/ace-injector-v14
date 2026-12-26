package vpn.aceinjector.pro.by.toxicdeemodder

import android.app.Activity
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.nusantara.injector.v2ray.AceV2RayBridge
import com.nusantara.mdevz.config.Settings
import com.nusantara.mdevz.config.SettingsConstants
import com.nusantara.mdevz.v2ray.V2RayConfigBuilder
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAdsShowOptions
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import vpn.aceinjector.pro.by.toxicdeemodder.ads.AdsSdkBackend
import vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpeedBoostAndBannerRefreshTest {

    private class FakeAdsBackend : AdsSdkBackend {
        var sdkInitialized = false
        var initCalls = 0
        var lastConsentGranted: Boolean? = null
        var lastInitListener: IUnityAdsInitializationListener? = null
        val loadCalls = mutableMapOf<String, Int>()

        override fun isInitialized(): Boolean = sdkInitialized

        override fun applyPrivacyConsent(context: Context, granted: Boolean) {
            lastConsentGranted = granted
        }

        override fun initialize(
            context: Context,
            gameId: String,
            testMode: Boolean,
            listener: IUnityAdsInitializationListener
        ) {
            initCalls++
            lastInitListener = listener
        }

        override fun load(placementId: String, listener: IUnityAdsLoadListener) {
            loadCalls[placementId] = (loadCalls[placementId] ?: 0) + 1
        }

        override fun show(
            activity: Activity,
            placementId: String,
            options: UnityAdsShowOptions,
            listener: IUnityAdsShowListener
        ) = Unit
    }

    private lateinit var context: Context
    private lateinit var fake: FakeAdsBackend

    private val sampleVlessConfig: String
        get() = """
            {
              "log": { "loglevel": "warning" },
              "inbounds": [
                {
                  "tag": "socks-in",
                  "port": 10808,
                  "listen": "127.0.0.1",
                  "protocol": "socks",
                  "settings": { "auth": "noauth", "udp": true }
                }
              ],
              "outbounds": [
                {
                  "tag": "proxy",
                  "protocol": "vless",
                  "settings": {
                    "vnext": [
                      {
                        "address": "example.com",
                        "port": 443,
                        "users": [{ "id": "11111111-1111-1111-1111-111111111111", "encryption": "none" }]
                      }
                    ]
                  },
                  "streamSettings": {
                    "network": "ws",
                    "security": "tls",
                    "sockopt": {
                      "dialerProxy": "fragment-out"
                    }
                  },
                  "mux": {
                    "enabled": true,
                    "concurrency": 4
                  }
                },
                {
                  "tag": "direct",
                  "protocol": "freedom"
                }
              ],
              "routing": {
                "domainStrategy": "IPIfNonMatch",
                "rules": [
                  {
                    "type": "field",
                    "ip": ["geoip:private"],
                    "outboundTag": "direct"
                  }
                ]
              }
            }
        """.trimIndent()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fake = FakeAdsBackend()
        UnityAdsManager.resetForTesting(fake)
        context.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @After
    fun tearDown() {
        UnityAdsManager.resetForTesting(null)
    }

    @Test
    fun `applySpeedBoost disabled leaves config unchanged`() {
        val out = AceV2RayBridge.applySpeedBoost(sampleVlessConfig, false, SettingsConstants.MUX_MODE_DEFAULT)
        assertEquals(sampleVlessConfig, out)
    }

    @Test
    fun `global mux override applies even when speed boost is off`() {
        val off = JSONObject(
            AceV2RayBridge.applySpeedBoost(sampleVlessConfig, false, SettingsConstants.MUX_MODE_OFF)
        ).getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux")
        assertFalse(off.optBoolean("enabled"))

        val on = JSONObject(
            AceV2RayBridge.applySpeedBoost(sampleVlessConfig, false, SettingsConstants.MUX_MODE_ON)
        )
        val mux = on.getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux")
        assertTrue(mux.optBoolean("enabled"))
        assertEquals(8, mux.optInt("concurrency"))
        val rules = on.optJSONObject("routing")?.optJSONArray("rules")
        val quicCount = if (rules == null) 0 else (0 until rules.length()).count {
            val r = rules.getJSONObject(it)
            r.optString("network") == "udp" &&
                r.optString("port") == "443" &&
                r.optString("outboundTag") == "block"
        }
        assertEquals("MUX-only override must not inject the QUIC block rule", 0, quicCount)
    }

    @Test
    fun `mux on does not override vision flow configs`() {
        val vision = sampleVlessConfig.replace(
            """"users": [{ "id": "11111111-1111-1111-1111-111111111111", "encryption": "none" }]""",
            """"users": [{ "id": "11111111-1111-1111-1111-111111111111", "encryption": "none", "flow": "xtls-rprx-vision" }]"""
        )
        val boosted = JSONObject(
            AceV2RayBridge.applySpeedBoost(vision, true, SettingsConstants.MUX_MODE_ON)
        )
        val mux = boosted.getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux")
        assertTrue(mux.optBoolean("enabled"))
        assertEquals(4, mux.optInt("concurrency"))
    }

    @Test
    fun `quic block rule is moved to the front when already present later`() {
        val fixture = JSONObject(sampleVlessConfig)
        val fixtureRules = fixture.getJSONObject("routing").getJSONArray("rules")
        fixtureRules.put(
            JSONObject()
                .put("type", "field")
                .put("network", "udp")
                .put("port", "443")
                .put("outboundTag", "block")
        )
        assertEquals(2, fixtureRules.length())
        assertEquals("direct", fixtureRules.getJSONObject(0).optString("outboundTag"))
        assertEquals("udp", fixtureRules.getJSONObject(1).optString("network"))
        assertEquals("443", fixtureRules.getJSONObject(1).optString("port"))

        val boosted = JSONObject(
            AceV2RayBridge.applySpeedBoost(fixture.toString(), true, SettingsConstants.MUX_MODE_DEFAULT)
        )
        val rules = boosted.getJSONObject("routing").getJSONArray("rules")
        assertEquals("udp", rules.getJSONObject(0).optString("network"))
        assertEquals("443", rules.getJSONObject(0).optString("port"))
        assertEquals("block", rules.getJSONObject(0).optString("outboundTag"))
        val quicRuleCount = (0 until rules.length()).count {
            val r = rules.getJSONObject(it)
            r.optString("network") == "udp" &&
                r.optString("port") == "443" &&
                r.optString("outboundTag") == "block" &&
                !r.has("ip")
        }
        assertEquals(1, quicRuleCount)
    }

    @Test
    fun `speed boost preserves a proxy outbound tagged block`() {
        val colliding = JSONObject(sampleVlessConfig)
        colliding.getJSONArray("outbounds").getJSONObject(0).put("tag", "block")
        val boosted = JSONObject(
            AceV2RayBridge.applySpeedBoost(colliding.toString(), true, SettingsConstants.MUX_MODE_DEFAULT)
        )
        val proxy = boosted.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vless", proxy.optString("protocol"))
        assertEquals("block", proxy.optString("tag"))

        val blackhole = (0 until boosted.getJSONArray("outbounds").length()).map {
            boosted.getJSONArray("outbounds").getJSONObject(it)
        }.first { it.optString("protocol") == "blackhole" }
        assertEquals("ace-quic-block", blackhole.optString("tag"))
        assertEquals(
            "ace-quic-block",
            boosted.getJSONObject("routing").getJSONArray("rules").getJSONObject(0).optString("outboundTag")
        )
    }

    @Test
    fun `constrained udp 443 rules are preserved beside the unconditional quic block`() {
        val fixture = JSONObject(sampleVlessConfig)
        val fixtureRules = fixture.getJSONObject("routing").getJSONArray("rules")
        fixtureRules.put(
            JSONObject()
                .put("type", "field")
                .put("network", "udp")
                .put("port", "443")
                .put("ip", org.json.JSONArray().put("203.0.113.1"))
                .put("outboundTag", "block")
        )
        val boosted = JSONObject(
            AceV2RayBridge.applySpeedBoost(fixture.toString(), true, SettingsConstants.MUX_MODE_DEFAULT)
        )
        val rules = boosted.getJSONObject("routing").getJSONArray("rules")
        assertEquals("udp", rules.getJSONObject(0).optString("network"))
        assertEquals("443", rules.getJSONObject(0).optString("port"))
        assertFalse(rules.getJSONObject(0).has("ip"))
        val constrainedKept = (0 until rules.length()).any {
            val r = rules.getJSONObject(it)
            r.optString("network") == "udp" &&
                r.optString("port") == "443" &&
                r.has("ip")
        }
        assertTrue(constrainedKept)
    }

    @Test
    fun `applySpeedBoost adds block outbound and prepends QUIC udp 443 rule idempotently`() {
        val once = AceV2RayBridge.applySpeedBoost(sampleVlessConfig, true, SettingsConstants.MUX_MODE_DEFAULT)
        val twice = AceV2RayBridge.applySpeedBoost(once, true, SettingsConstants.MUX_MODE_DEFAULT)

        val root = JSONObject(twice)
        val outbounds = root.getJSONArray("outbounds")
        val blockCount = (0 until outbounds.length()).count {
            val ob = outbounds.getJSONObject(it)
            ob.optString("tag") == "block" && ob.optString("protocol") == "blackhole"
        }
        assertEquals("Expected exactly one block blackhole outbound", 1, blockCount)

        val rules: JSONArray = root.getJSONObject("routing").getJSONArray("rules")
        val quicRule = rules.getJSONObject(0)
        assertEquals("field", quicRule.optString("type"))
        assertEquals("udp", quicRule.optString("network"))
        assertEquals("443", quicRule.optString("port"))
        assertEquals("block", quicRule.optString("outboundTag"))

        val quicRuleCount = (0 until rules.length()).count {
            val r = rules.getJSONObject(it)
            r.optString("network") == "udp" &&
                r.optString("port") == "443" &&
                r.optString("outboundTag") == "block"
        }
        assertEquals("QUIC block rule must not be duplicated", 1, quicRuleCount)
        assertEquals("Existing routing rule must be preserved after QUIC rule", 2, rules.length())
    }

    @Test
    fun `applySpeedBoost injects sockopt tuning without overwriting dialerProxy`() {
        val boosted = AceV2RayBridge.applySpeedBoost(sampleVlessConfig, true, SettingsConstants.MUX_MODE_DEFAULT)
        val root = JSONObject(boosted)
        val sockopt = root.getJSONArray("outbounds")
            .getJSONObject(0)
            .getJSONObject("streamSettings")
            .getJSONObject("sockopt")

        assertEquals("fragment-out", sockopt.optString("dialerProxy"))
        assertTrue(sockopt.optBoolean("tcpFastOpen"))
        assertEquals(60, sockopt.optInt("tcpKeepAliveIdle"))
    }

    @Test
    fun `applySpeedBoost respects global mux override modes`() {
        val defaultMux = JSONObject(
            AceV2RayBridge.applySpeedBoost(sampleVlessConfig, true, SettingsConstants.MUX_MODE_DEFAULT)
        ).getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux")
        assertTrue(defaultMux.optBoolean("enabled"))
        assertEquals(4, defaultMux.optInt("concurrency"))

        val offMux = JSONObject(
            AceV2RayBridge.applySpeedBoost(sampleVlessConfig, true, SettingsConstants.MUX_MODE_OFF)
        ).getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux")
        assertFalse(offMux.optBoolean("enabled"))

        val onMux = JSONObject(
            AceV2RayBridge.applySpeedBoost(sampleVlessConfig, true, SettingsConstants.MUX_MODE_ON)
        ).getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux")
        assertTrue(onMux.optBoolean("enabled"))
        assertEquals(8, onMux.optInt("concurrency"))
    }

    @Test
    fun `boosted config stays valid and survives V2RayConfigBuilder sanitizers`() {
        val boosted = AceV2RayBridge.applySpeedBoost(sampleVlessConfig, true, SettingsConstants.MUX_MODE_ON)
        V2RayConfigBuilder.validate(boosted)

        val rebuilt = V2RayConfigBuilder.buildRuntime(boosted, 10808, 10809, 0)
        val root = JSONObject(rebuilt)
        val proxy = root.getJSONArray("outbounds").getJSONObject(0)
        val sockopt = proxy.getJSONObject("streamSettings").getJSONObject("sockopt")
        val mux = proxy.getJSONObject("mux")

        assertEquals("fragment-out", sockopt.optString("dialerProxy"))
        assertTrue(sockopt.optBoolean("tcpFastOpen"))
        assertEquals(60, sockopt.optInt("tcpKeepAliveIdle"))
        assertTrue(mux.optBoolean("enabled"))
        assertEquals(8, mux.optInt("concurrency"))

        val firstRule = root.getJSONObject("routing").getJSONArray("rules").getJSONObject(0)
        assertEquals("udp", firstRule.optString("network"))
        assertEquals("443", firstRule.optString("port"))
        assertEquals("block", firstRule.optString("outboundTag"))
    }

    @Test
    fun `settings stores speed boost mux mode and enforces SSH buffer floor`() {
        val settings = Settings(context)
        settings.setSpeedBoostEnabled(false)
        assertFalse(settings.isSpeedBoostEnabled)
        assertEquals(16, settings.effectiveSshSendBufferKb)
        assertEquals(32, settings.effectiveSshRecvBufferKb)
        assertEquals(SettingsConstants.MUX_MODE_DEFAULT, settings.globalMuxMode)

        settings.setSpeedBoostEnabled(true)
        settings.setGlobalMuxMode(SettingsConstants.MUX_MODE_OFF)
        assertTrue(settings.isSpeedBoostEnabled)
        assertEquals(SettingsConstants.MUX_MODE_OFF, settings.globalMuxMode)
        assertEquals(SettingsConstants.SPEED_BOOST_SEND_BUFFER_KB, settings.effectiveSshSendBufferKb)
        assertEquals(SettingsConstants.SPEED_BOOST_RECV_BUFFER_KB, settings.effectiveSshRecvBufferKb)

        // Higher user-defined custom values must be preserved.
        settings.prefsPrivate.edit()
            .putInt(SettingsConstants.SSH_SEND_BUFFER_KB, 96)
            .putInt(SettingsConstants.SSH_RECV_BUFFER_KB, 256)
            .commit()
        assertEquals(96, settings.effectiveSshSendBufferKb)
        assertEquals(256, settings.effectiveSshRecvBufferKb)
    }

    @Test
    fun `schedulePostConnectRefresh delays init and bumps bannerRefreshTick when ready`() {
        context.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("ad_consent_granted", true).commit()

        val initialTick = UnityAdsManager.state.value.bannerRefreshTick
        UnityAdsManager.schedulePostConnectRefresh(context, 1_500L)

        // Has not fired yet before the 1.5s route-settlement delay.
        shadowOf(Looper.getMainLooper()).idleFor(1_000L, TimeUnit.MILLISECONDS)
        assertEquals(0, fake.initCalls)

        // Fires at 1.5s and passes stored privacy consent.
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)
        assertEquals(1, fake.initCalls)
        assertEquals(true, fake.lastConsentGranted)

        // Init completing bumps bannerRefreshTick so AceInlineBannerCard reloads.
        fake.sdkInitialized = true
        assertNotNull(fake.lastInitListener)
        fake.lastInitListener?.onInitializationComplete()
        assertEquals(initialTick + 1, UnityAdsManager.state.value.bannerRefreshTick)

        // Subsequent post-connect refresh while already initialized bumps bannerRefreshTick again.
        UnityAdsManager.schedulePostConnectRefresh(context, 1_500L)
        shadowOf(Looper.getMainLooper()).idleFor(1_600L, TimeUnit.MILLISECONDS)
        assertEquals(initialTick + 2, UnityAdsManager.state.value.bannerRefreshTick)
    }
}
