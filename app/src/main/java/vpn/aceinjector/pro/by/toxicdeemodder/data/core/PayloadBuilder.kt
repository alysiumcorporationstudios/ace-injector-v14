package vpn.aceinjector.pro.by.toxicdeemodder.data.core

import kotlin.random.Random

/**
 * Pure-Kotlin HTTP payload generator preserving ACE Injector's carrier presets
 * and injection templates.
 */
object PayloadBuilder {
    val requestMethods = listOf("GET", "POST", "PUT", "HEAD", "CONNECT", "OPTIONS", "PATCH")
    val injectMethods = listOf("Normal", "Front Inject", "Back Inject")
    val queryModes = listOf("None", "Front Query", "Back Query")
    val splitModes = listOf("None", "Normal Split", "Instant Split")

    data class Preset(val name: String, val hosts: List<String>, val method: String, val inject: String, val keepAlive: Boolean, val dualConnect: Boolean)

    val presets = listOf(
        Preset("Custom", emptyList(), "GET", "Normal", true, false),
        Preset("SA Vodacom", listOf("internet.vodacom.co.za", "cdn.vodacom.co.za"), "GET", "Front Inject", true, false),
        Preset("SA MTN", listOf("mtn.co.za", "zero.mtn.co.za", "cdn.whatsapp.net"), "GET", "Front Inject", true, true),
        Preset("SA Telkom", listOf("telkom.co.za", "secure.telkom.co.za"), "CONNECT", "Normal", true, false),
        Preset("SA CellC", listOf("cellc.co.za"), "GET", "Back Inject", true, false),
        Preset("Universal", listOf("google.com", "gstatic.com", "youtube.com"), "GET", "Normal", true, false),
        Preset("Gaming", listOf("play.googleapis.com", "pubgmobile.live.com"), "CONNECT", "Normal", true, true),
    )

    data class Options(
        val host: String,
        val requestMethod: String = "GET",
        val injectMethod: String = "Normal",
        val queryMode: String = "None",
        val splitMode: String = "None",
        val onlineHost: Boolean = true,
        val forwardHost: Boolean = false,
        val reverseProxy: Boolean = false,
        val keepAlive: Boolean = true,
        val fullHost: Boolean = false,
        val dualConnect: Boolean = false,
        val userAgent: Boolean = true,
        val randomCase: Boolean = false
    )

    fun build(opts: Options): String {
        val rawHost = opts.host.trim().ifEmpty { "example.com" }
        val host = if (opts.randomCase) randomizeCase(rawHost) else rawHost
        val target = when (opts.queryMode) {
            "Front Query" -> "$host@[host_port]"
            "Back Query" -> "[host_port]@$host"
            else -> if (opts.fullHost) "http://$host/" else "[host_port]"
        }
        val headers = buildString {
            append("Host: ").append(host).append("[crlf]")
            if (opts.onlineHost) append("X-Online-Host: ").append(host).append("[crlf]")
            if (opts.forwardHost) append("X-Forward-Host: ").append(host).append("[crlf]")
            if (opts.reverseProxy) append("X-Forwarded-For: ").append(host).append("[crlf]")
            if (opts.keepAlive) append("Connection: Keep-Alive[crlf]")
            if (opts.userAgent) append("User-Agent: [ua][crlf]")
            append("[crlf]")
        }
        val reqLine = "${opts.requestMethod} $target [protocol][crlf]$headers"
        val connectLine = "CONNECT [host_port] [protocol][crlf]"
        val base = when (opts.injectMethod) {
            "Front Inject" -> "$reqLine$connectLine[crlf]"
            "Back Inject" -> "$connectLine[crlf]$reqLine"
            else -> "$connectLine$headers"
        }
        val splitAdjusted = when (opts.splitMode) {
            "Normal Split" -> base.replaceFirst("[crlf]", "[crlf][split]")
            "Instant Split" -> base.replaceFirst("[crlf]", "[crlf][delay_split]")
            else -> base
        }
        return if (opts.dualConnect) "$splitAdjusted[crlf]CONNECT [host_port] [protocol][crlf][crlf]" else splitAdjusted
    }

    private fun randomizeCase(input: String): String =
        input.map { ch ->
            if (ch.isLetter() && Random.nextBoolean()) {
                if (ch.isUpperCase()) ch.lowercaseChar() else ch.uppercaseChar()
            } else ch
        }.joinToString("")
}
