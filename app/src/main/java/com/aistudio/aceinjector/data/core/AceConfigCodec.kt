package com.aistudio.aceinjector.data.core

import android.util.Base64
import com.aistudio.aceinjector.data.model.TunnelMethod
import com.aistudio.aceinjector.data.model.V2RayProfile
import org.json.JSONObject
import java.nio.charset.StandardCharsets

/**
 * Codec for importing and exporting `.acei` configuration files across
 * plain JSON, Base64-wrapped JSON, `ACEI:` envelopes, raw Xray JSON configs,
 * and embedded V2Ray/Xray share-link bundles.
 */
object AceConfigCodec {

    sealed class ImportPayload {
        data class TunnelConfig(
            val name: String,
            val tunnelMethod: Int,
            val sshHost: String,
            val sshPort: Int,
            val sshUser: String,
            val sshPass: String,
            val payload: String,
            val customPayload: Boolean,
            val proxyHost: String,
            val proxyPort: Int,
            val sniHost: String,
            val udpgwAddr: String,
            val hy2Endpoint: String,
            val slowDnsServer: String,
            val slowDnsPubKey: String,
            val slowDnsNs: String,
            val message: String,
            val expiresAtMs: Long,
            val locked: Boolean
        ) : ImportPayload()

        data class V2RayBundle(
            val profiles: List<V2RayProfile>
        ) : ImportPayload()
    }

    fun encodeAcei(
        name: String,
        tunnelMethod: TunnelMethod,
        sshHost: String,
        sshPort: Int,
        sshUser: String,
        sshPass: String,
        payload: String,
        customPayload: Boolean,
        proxyHost: String,
        proxyPort: Int,
        sniHost: String,
        udpgwAddr: String,
        hy2Endpoint: String,
        slowDnsServer: String,
        slowDnsPubKey: String,
        slowDnsNs: String,
        message: String,
        expiresAtMs: Long,
        locked: Boolean,
        v2rayProfile: V2RayProfile? = null
    ): String {
        val obj = JSONObject().apply {
            put("app", "ACE Injector")
            put("format", "acei")
            put("version", 14)
            put("server_name", name)
            put("tunnel_method", tunnelMethod.id)
            put("ssh_host", sshHost)
            put("ssh_port", sshPort)
            put("ssh_user", sshUser)
            put("ssh_pass", sshPass)
            put("payload", payload)
            put("custom_payload", customPayload)
            put("proxy_host", proxyHost)
            put("proxy_port", proxyPort)
            put("sni_host", sniHost)
            put("udpgw_addr", udpgwAddr)
            put("hy2_endpoint", hy2Endpoint)
            put("slowdns_server", slowDnsServer)
            put("slowdns_pubkey", slowDnsPubKey)
            put("slowdns_ns", slowDnsNs)
            put("message", message)
            put("expires_at", expiresAtMs)
            put("locked", locked)
            if (v2rayProfile != null) {
                put("v2ray_profile", v2rayProfile.toJson())
            }
        }
        return obj.toString(2)
    }

    fun decode(rawInput: String): Result<ImportPayload> = runCatching {
        val trimmed = rawInput.trim().removePrefix("\uFEFF")
        if (trimmed.isBlank()) error("Config file is empty.")

        // 1. Strip optional ACEI envelope prefixes (e.g. ACEI1:, ACEI:, acei://)
        val unwrapped = when {
            trimmed.startsWith("ACEI1:", ignoreCase = true) -> trimmed.substringAfter(":")
            trimmed.startsWith("ACEI:", ignoreCase = true) -> trimmed.substringAfter(":")
            trimmed.startsWith("acei://", ignoreCase = true) -> trimmed.substringAfter("://")
            else -> trimmed
        }.trim()

        // 2. Try parsing JSON directly or after Base64 decoding
        val jsonText = when {
            unwrapped.startsWith("{") -> unwrapped
            else -> decodeBase64Flexible(unwrapped).takeIf { it.trimStart().startsWith("{") }
        }

        if (jsonText != null) {
            val o = JSONObject(jsonText)

            // Embedded V2Ray profile inside an .acei file
            o.optJSONObject("v2ray_profile")?.let { vp ->
                val p = V2RayProfile.fromJson(vp)
                val normalized = p.copy(
                    configJson = p.configJson.ifBlank { V2RayLinkParser.buildConfigJson(p) }
                )
                return@runCatching ImportPayload.V2RayBundle(listOf(normalized))
            }

            // Raw Xray JSON config (inbounds/outbounds)
            if (o.has("outbounds")) {
                val parsed = V2RayLinkParser.parseXrayJson(jsonText)
                return@runCatching ImportPayload.V2RayBundle(listOf(parsed))
            }

            val expiry = o.optLong("expires_at", o.optLong("expiry", 0L))
            if (expiry > 0L && expiry <= System.currentTimeMillis()) {
                error("This .acei configuration file has expired.")
            }

            val rawMethod = o.opt("tunnel_method")
            val methodId = when (rawMethod) {
                is Number -> rawMethod.toInt()
                is String -> rawMethod.toIntOrNull() ?: TunnelMethod.fromServerType(rawMethod).id
                else -> o.optString("tunnel_type", "").takeIf { it.isNotBlank() }
                    ?.let { TunnelMethod.fromServerType(it).id } ?: 0
            }

            return@runCatching ImportPayload.TunnelConfig(
                name = o.optString("server_name", o.optString("name", "Imported .acei")),
                tunnelMethod = methodId.coerceIn(0, TunnelMethod.entries.lastIndex),
                sshHost = o.optString("ssh_host", o.optString("host", "")),
                sshPort = o.optInt("ssh_port", o.optInt("port", 22)).coerceIn(1, 65535),
                sshUser = o.optString("ssh_user", o.optString("username", "")),
                sshPass = o.optString("ssh_pass", o.optString("password", "")),
                payload = o.optString("payload", ""),
                customPayload = o.optBoolean("custom_payload", o.optString("payload", "").isNotBlank()),
                proxyHost = o.optString("proxy_host", ""),
                proxyPort = o.optInt("proxy_port", 8080).coerceIn(1, 65535),
                sniHost = o.optString("sni_host", o.optString("sni", "")),
                udpgwAddr = o.optString("udpgw_addr", "127.0.0.1:7300"),
                hy2Endpoint = o.optString("hy2_endpoint", ""),
                slowDnsServer = o.optString("slowdns_server", ""),
                slowDnsPubKey = o.optString("slowdns_pubkey", ""),
                slowDnsNs = o.optString("slowdns_ns", ""),
                message = o.optString("message", o.optString("note", "")),
                expiresAtMs = expiry,
                locked = o.optBoolean("locked", false)
            )
        }

        // 3. Fallback: V2Ray share links or base64 subscription embedded in .acei
        val links = V2RayLinkParser.linksFromSubscription(unwrapped)
        if (links.isNotEmpty()) {
            val profiles = links.mapNotNull { link ->
                runCatching { V2RayLinkParser.parse(link) }.getOrNull()
            }
            if (profiles.isNotEmpty()) {
                return@runCatching ImportPayload.V2RayBundle(profiles)
            }
        }

        error("Unsupported or corrupted .acei file format.")
    }

    private fun decodeBase64Flexible(raw: String): String {
        val cleaned = raw.replace(Regex("\\s+"), "").replace('-', '+').replace('_', '/')
        val padded = when (cleaned.length % 4) {
            2 -> "$cleaned=="
            3 -> "$cleaned="
            else -> cleaned
        }
        return runCatching {
            String(Base64.decode(padded, Base64.DEFAULT), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }
}
