package vpn.aceinjector.pro.by.toxicdeemodder.data.gaming

import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerEntry
import kotlin.math.abs

data class GamingProbeStats(
    val pingMs: Long? = null,
    val jitterMs: Long? = null,
    val packetLossPercent: Int = 0,
    val samples: Int = 0,
    val quality: String = "—"
)

object GamingMode {
    fun isPlainSshDirect(server: ServerEntry): Boolean {
        if (server.isV2Ray) return false
        return server.tunnelType.equals("ssh_direct", ignoreCase = true)
    }

    fun qualityLabel(pingMs: Long?, jitterMs: Long?, lossPercent: Int): String {
        if (pingMs == null) return "—"
        val jitter = jitterMs ?: 0L
        return when {
            pingMs <= 80 && jitter <= 15 && lossPercent <= 1 -> "Excellent"
            pingMs <= 140 && jitter <= 30 && lossPercent <= 3 -> "Good"
            pingMs <= 220 && jitter <= 50 && lossPercent <= 8 -> "Fair"
            else -> "Laggy"
        }
    }

    fun jitterFrom(samples: List<Long>): Long? {
        if (samples.size < 2) return null
        var total = 0L
        for (i in 1 until samples.size) {
            total += abs(samples[i] - samples[i - 1])
        }
        return total / (samples.size - 1)
    }

    fun lossPercent(successes: Int, failures: Int): Int {
        val total = successes + failures
        if (total <= 0) return 0
        return ((failures * 100.0) / total).toInt().coerceIn(0, 100)
    }

    fun pickLowestPing(servers: List<ServerEntry>): ServerEntry? =
        servers.filter { isPlainSshDirect(it) && it.latencyMs != null && it.latencyMs >= 0L }
            .minByOrNull { it.latencyMs ?: Long.MAX_VALUE }
}
