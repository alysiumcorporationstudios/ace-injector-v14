package vpn.aceinjector.pro.by.toxicdeemodder

import android.content.Context
import android.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.nusantara.injector.account.ConnectionTimeManager
import com.nusantara.mdevz.config.Settings
import com.nusantara.mdevz.config.SettingsConstants
import com.nusantara.mdevz.logger.ConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.RealEngineBridge
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ConnectionState
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AppSettingsSnapshot
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.RichTextFormatter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConnectionAndRichTextTest {

    @Test
    fun `version metadata matches v16`() {
        assertEquals("16.0", BuildConfig.VERSION_NAME)
        assertEquals(20261231, BuildConfig.VERSION_CODE)
        assertEquals("vpn.aceinjector.pro.by.toxicdeemodder", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `dns and udp forward default to enabled for all users`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val prefs = AcePreferences(ctx)
        val settings = prefs.loadSettings()
        assertTrue(settings.dnsForward)
        assertTrue(settings.udpForward)
    }

    @Test
    fun `v15 migration enables legacy disabled dns and udp once then respects user toggle`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val raw = ctx.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        raw.edit().clear()
            .putBoolean("dns_forward", false)
            .putBoolean("udp_forward", false)
            .commit()

        val prefs = AcePreferences(ctx)
        prefs.migrateNetworkingDefaultsIfNeeded()
        assertTrue(prefs.loadSettings().dnsForward)
        assertTrue(prefs.loadSettings().udpForward)

        // User explicitly turns UDP off afterward — re-running migration must NOT overwrite
        prefs.update { putBoolean("udp_forward", false) }
        prefs.migrateNetworkingDefaultsIfNeeded()
        assertFalse(prefs.loadSettings().udpForward)
        assertTrue(prefs.loadSettings().dnsForward)
    }

    @Test
    fun `free time and rewarded ad amounts use v15 30m and 1h constants`() {
        assertEquals(30L * 60L * 1000L, AppSettingsSnapshot.FREE_LIMIT_MS)
        assertEquals(60L * 60L * 1000L, AppSettingsSnapshot.REWARD_MS)
        assertEquals(30L * 60L * 1000L, ConnectionTimeManager.FREE_LIMIT_MS)
        assertEquals(60L * 60L * 1000L, ConnectionTimeManager.HOUR_MS)
    }

    @Test
    fun `migrateFromV14IfNeeded copies settings servers and remaining time even when v15 already has keys`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val v14 = ctx.getSharedPreferences("ace_injector_v14_prefs", Context.MODE_PRIVATE)
        val v15 = ctx.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)

        val offlineServersJson = """[{"id":"srv-1","name":"SG Fast"}]"""
        val favServers = setOf("srv-1", "srv-2")
        val remainingMs = 24L * 60L * 1000L

        v14.edit().clear()
            .putBoolean("speed_boost_enabled", true)
            .putInt("ssh_port", 443)
            .putLong("remaining_free_ms", remainingMs)
            .putFloat("sample_float", 1.5f)
            .putString("ssh_host", "legacy-v14.example.com")
            .putString("current_server_id", "srv-1")
            .putString("current_server_name", "SG Fast")
            .putString("saved_offline_tweaks_json", offlineServersJson)
            .putStringSet("fav_servers", favServers)
            .commit()

        v15.edit().clear()
            .putString("ssh_host", "new-v15.example.com")
            .commit()

        AcePreferences.migrateFromV14IfNeeded(ctx)

        assertTrue(v15.getBoolean("migrated_from_v14", false))
        assertTrue(v15.getBoolean("speed_boost_enabled", false))
        assertEquals(443, v15.getInt("ssh_port", 0))
        assertEquals(remainingMs, v15.getLong("remaining_free_ms", 0L))
        assertEquals(1.5f, v15.getFloat("sample_float", 0f), 0.0001f)
        assertEquals("srv-1", v15.getString("current_server_id", ""))
        assertEquals("SG Fast", v15.getString("current_server_name", ""))
        assertEquals(offlineServersJson, v15.getString("saved_offline_tweaks_json", ""))
        assertEquals(favServers, v15.getStringSet("fav_servers", emptySet()))

        // Existing v15 key must not be overwritten.
        assertEquals("new-v15.example.com", v15.getString("ssh_host", ""))
        // Legacy v14 file must remain untouched.
        assertEquals("legacy-v14.example.com", v14.getString("ssh_host", ""))
        assertEquals(remainingMs, v14.getLong("remaining_free_ms", 0L))
    }

    @Test
    fun `RealEngineBridge syncSettings writes dns, udp, and string filterApps safely`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = AcePreferences(ctx)
        prefs.update {
            putString("ssh_host", "vpn.example.com")
            putInt("ssh_port", 443)
            putString("ssh_user", "alice")
            putString("sni_host", "m.example.com")
            putBoolean("dns_forward", true)
            putBoolean("udp_forward", true)
            putStringSet("split_apps", setOf("com.app.one", "com.app.two"))
        }

        val snap = prefs.loadSettings()
        RealEngineBridge.syncSettings(ctx, snap, "secret123", activeProfile = null)

        val pub = PreferenceManager.getDefaultSharedPreferences(ctx)
        assertTrue(pub.getBoolean(SettingsConstants.DNSFORWARD_KEY, false))
        assertTrue(pub.getBoolean(SettingsConstants.UDPFORWARD_KEY, false))
        assertEquals("127.0.0.1:7300", pub.getString(SettingsConstants.UDPRESOLVER_KEY, null))

        // Must be stored as newline-delimited String, NOT StringSet (prevents ClassCastException crash)
        val filterStr = pub.getString(SettingsConstants.FILTER_APPS_LIST, "")
        assertTrue(filterStr!!.contains("com.app.one"))
        assertTrue(filterStr.contains("com.app.two"))

        val coreSettings = Settings(ctx)
        assertTrue(coreSettings.vpnDnsForward)
        assertTrue(coreSettings.vpnUdpForward)
        assertEquals(2, coreSettings.filterApps.size)
    }

    @Test
    fun `Settings DNS resolver setters write to matching keys`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val coreSettings = Settings(ctx)
        coreSettings.setVpnDnsResolver1("1.1.1.1")
        coreSettings.setVpnDnsResolver2("1.0.0.1")
        assertEquals("1.1.1.1", coreSettings.vpnDnsResolver1)
        assertEquals("1.0.0.1", coreSettings.vpnDnsResolver2)
    }

    @Test
    fun `RealEngineBridge maps all statuses and tunnel methods`() {
        assertEquals(ConnectionState.CONNECTED, RealEngineBridge.mapStatus(ConnectionStatus.LEVEL_CONNECTED))
        assertEquals(ConnectionState.CONNECTING, RealEngineBridge.mapStatus(ConnectionStatus.LEVEL_START))
        assertEquals(ConnectionState.AUTHENTICATING, RealEngineBridge.mapStatus(ConnectionStatus.LEVEL_AUTH_FAILED))
        assertEquals(ConnectionState.PREPARING, RealEngineBridge.mapStatus(ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT))
        assertEquals(ConnectionState.DISCONNECTED, RealEngineBridge.mapStatus(ConnectionStatus.LEVEL_NOTCONNECTED))
        assertEquals(ConnectionState.DISCONNECTED, RealEngineBridge.mapStatus(null))

        val mappedCoreTypes = TunnelMethod.entries.map { RealEngineBridge.toCoreTunnelType(it) }.toSet()
        assertEquals(TunnelMethod.entries.size, mappedCoreTypes.size)
    }

    @Test
    fun `RichTextFormatter parses markdown safely for ASPIRE AI`() {
        val md = """
            # Fix Slow Speeds
            - Enable **DNS forwarding** and `UDP forwarding`
            ```
            GET /ws HTTP/1.1
            ```
            See [Docs](https://example.com) and [Bad](javascript:alert(1))
        """.trimIndent()

        val result = RichTextFormatter.parseMarkdown(md)
        val plain = result.text
        assertTrue(plain.contains("Fix Slow Speeds"))
        assertTrue(plain.contains("• Enable DNS forwarding and UDP forwarding"))
        assertTrue(plain.contains("GET /ws HTTP/1.1"))
        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("```"))
        assertTrue(result.spanStyles.isNotEmpty())

        val linkUrls = result.getLinkAnnotations(0, result.length).map { it.item.toString() }
        assertTrue(linkUrls.any { it.contains("https://example.com") })
        assertFalse(linkUrls.any { it.contains("javascript:") })
    }

    @Test
    fun `RichTextFormatter parses safe HTML and strips scripts for config messages`() {
        val html = """
            <b>ACE Injector Pro</b><br>
            <font color="#ff006e">Fast Node</font><br>
            <a href="https://t.me/AceInjectorVPN">Join Telegram</a>
            <a href="javascript:alert(1)">Bad</a>
            <script>alert('xss')</script>
        """.trimIndent()

        val result = RichTextFormatter.parseSafeHtml(html)
        val plain = result.text
        assertTrue(plain.contains("ACE Injector Pro"))
        assertTrue(plain.contains("Fast Node"))
        assertTrue(plain.contains("Join Telegram"))
        assertFalse(plain.contains("alert('xss')"))
        assertTrue(result.spanStyles.isNotEmpty())

        val links = result.getLinkAnnotations(0, result.length).map { it.item.toString() }
        assertTrue(links.any { it.contains("https://t.me/AceInjectorVPN") })
        assertFalse(links.any { it.contains("javascript:") })
    }

    @Test
    fun `RichTextFormatter renders malformed centered config notes and autolinks`() {
        val html = """<big><big><h3 style="text-align:center";><font color="#ff0000">T</font>est</h3><h5 style="text-align:center";>Join https://t.me/ACEINJECTORVPN</h5></big></big>"""
        val result = RichTextFormatter.parseSafeHtml(html)
        assertTrue(result.text.contains("Test"))
        assertFalse(result.text.contains("<h3"))
        assertFalse(result.text.contains("style="))
        val links = result.getLinkAnnotations(0, result.length).map { it.item.toString() }
        assertTrue(links.any { it.contains("https://t.me/ACEINJECTORVPN") })
    }

    @Test
    fun `plain text notes stay plain`() {
        val plain = "Fast node for Vodacom users"
        val result = RichTextFormatter.parseSafeHtml(plain)
        assertEquals(plain, result.text)
    }
}
