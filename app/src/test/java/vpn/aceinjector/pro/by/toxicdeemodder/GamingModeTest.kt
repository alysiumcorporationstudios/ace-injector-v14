package vpn.aceinjector.pro.by.toxicdeemodder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerEntry

class GamingModeTest {

    @Test
    fun plainSshDirect_excludesOtherTunnelTypes() {
        assertTrue(GamingMode.isPlainSshDirect(ServerEntry(id = "1", name = "A", tunnelType = "ssh_direct")))
        assertFalse(GamingMode.isPlainSshDirect(ServerEntry(id = "2", name = "B", tunnelType = "ssl_tls")))
        assertFalse(GamingMode.isPlainSshDirect(ServerEntry(id = "3", name = "C", tunnelType = "ssh_proxy")))
        assertFalse(GamingMode.isPlainSshDirect(ServerEntry(id = "4", name = "D", tunnelType = "vless")))
        assertFalse(GamingMode.isPlainSshDirect(ServerEntry(id = "5", name = "E", tunnelType = "slowdns")))
    }

    @Test
    fun qualityJitterLossAndBestServer() {
        assertEquals("Excellent", GamingMode.qualityLabel(40, 8, 0))
        assertEquals("Good", GamingMode.qualityLabel(120, 20, 2))
        assertEquals("Fair", GamingMode.qualityLabel(180, 40, 5))
        assertEquals("Laggy", GamingMode.qualityLabel(300, 80, 20))
        assertEquals(10L, GamingMode.jitterFrom(listOf(40, 50, 40)))
        assertEquals(25, GamingMode.lossPercent(3, 1))
        val best = GamingMode.pickLowestPing(
            listOf(
                ServerEntry(id = "slow", name = "Slow", tunnelType = "ssh_direct", latencyMs = 180),
                ServerEntry(id = "fast", name = "Fast", tunnelType = "ssh_direct", latencyMs = 42),
                ServerEntry(id = "ssl", name = "SSL", tunnelType = "ssl_tls", latencyMs = 10)
            )
        )
        assertEquals("fast", best?.id)
        assertNull(GamingMode.pickLowestPing(emptyList()))
    }
}
