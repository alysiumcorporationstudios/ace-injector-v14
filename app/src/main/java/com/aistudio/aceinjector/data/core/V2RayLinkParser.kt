package com.aistudio.aceinjector.data.core

import android.util.Base64
import com.aistudio.aceinjector.data.model.V2RayProfile
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin V2Ray share-link parser and exporter ported from ACE Injector's
 * V2RayLinkImporter.java. Supports trojan://, vless://, vmess://, and ss://.
 */
object V2RayLinkParser {

    class LinkException(message: String) : Exception(message)

    fun protocolOf(text: String?): String? {
        val t = text?.trim()?.lowercase() ?: return null
        return when {
            t.startsWith("trojan://") -> V2RayProfile.PROTOCOL_TROJAN
            t.startsWith("vless://") -> V2RayProfile.PROTOCOL_VLESS
            t.startsWith("vmess://") -> V2RayProfile.PROTOCOL_VMESS
            t.startsWith("ss://") -> V2RayProfile.PROTOCOL_SHADOWSOCKS
            else -> null
        }
    }

    fun extractLinks(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val regex = Regex("(?i)(vmess|vless|trojan|ss)://[^\\s\"'<>]+")
        return regex.findAll(text).map { it.value }.toList()
    }

    fun linksFromSubscription(body: String?): List<String> {
        val direct = extractLinks(body)
        if (direct.isNotEmpty()) return direct
        val decoded = decodeBase64((body ?: "").replace(Regex("\\s+"), ""))
        return extractLinks(decoded)
    }

    fun parse(rawLink: String): V2RayProfile {
        val link = rawLink.trim().lineSequence().firstOrNull()?.trim().orEmpty()
        val proto = protocolOf(link)
            ?: throw LinkException("Not a trojan://, vless://, vmess://, or ss:// link")
        return try {
            val profile = when (proto) {
                V2RayProfile.PROTOCOL_TROJAN, V2RayProfile.PROTOCOL_VLESS -> parseUserInfoLink(link, proto)
                V2RayProfile.PROTOCOL_VMESS -> parseVmess(link)
                V2RayProfile.PROTOCOL_SHADOWSOCKS -> parseShadowsocks(link)
                else -> throw LinkException("Unsupported protocol")
            }
            profile.copy(configJson = buildConfigJson(profile))
        } catch (e: LinkException) {
            throw e
        } catch (e: Exception) {
            throw LinkException("Malformed $proto link (${e.javaClass.simpleName})")
        }
    }

    private fun parseUserInfoLink(link: String, protocol: String): V2RayProfile {
        val body = link.substringAfter("://")
        val fragment = if (body.contains("#")) urlDecode(body.substringAfter("#")) else ""
        val withoutFrag = body.substringBefore("#")
        val queryStr = if (withoutFrag.contains("?")) withoutFrag.substringAfter("?") else ""
        val authority = withoutFrag.substringBefore("?")
        if (!authority.contains("@")) throw LinkException("Missing credentials in $protocol link")
        val userInfo = urlDecode(authority.substringBeforeLast("@"))
        val hostPort = authority.substringAfterLast("@")
        val (host, port) = splitHostPort(hostPort, 443)
        val q = parseQuery(queryStr)
        val net = (q["type"] ?: "tcp").lowercase()
        val sec = (q["security"] ?: if (protocol == V2RayProfile.PROTOCOL_TROJAN) "tls" else "none").lowercase()
        return V2RayProfile(
            name = fragment.ifBlank { "$host:$port" },
            protocol = protocol,
            address = bareHost(host),
            port = port,
            secret = userInfo,
            network = net,
            wsPath = q["path"].orEmpty(),
            wsHost = q["host"].orEmpty(),
            grpcService = q["servicename"] ?: q["serviceName"].orEmpty(),
            grpcMode = q["mode"] ?: "gun",
            tcpHeaderType = q["headertype"] ?: q["headerType"] ?: "none",
            security = sec,
            sni = q["sni"] ?: q["peer"].orEmpty(),
            allowInsecure = q["allowinsecure"] == "1" || q["allowinsecure"] == "true" || q["insecure"] == "1",
            alpn = q["alpn"].orEmpty(),
            fingerprint = q["fp"].orEmpty(),
            pbk = q["pbk"].orEmpty(),
            sid = q["sid"].orEmpty(),
            spx = q["spx"].orEmpty(),
            encryption = q["encryption"].orEmpty(),
            flow = q["flow"].orEmpty()
        )
    }

    private fun parseVmess(link: String): V2RayProfile {
        val encoded = link.removePrefix("vmess://").removePrefix("VMESS://").substringBefore("#").trim()
        val jsonText = decodeBase64(encoded)
        if (jsonText.isBlank()) throw LinkException("Invalid base64 in vmess:// link")
        val o = JSONObject(jsonText)
        val host = bareHost(o.optString("add", ""))
        val port = o.optString("port", "443").toIntOrNull() ?: o.optInt("port", 443)
        val rawPath = o.optString("path", "").substringBefore("#")
        val tls = o.optString("tls", "").lowercase()
        val sec = if (tls == "tls" || tls == "reality") tls else "none"
        return V2RayProfile(
            name = o.optString("ps", o.optString("remark", "$host:$port")).ifBlank { "$host:$port" },
            protocol = V2RayProfile.PROTOCOL_VMESS,
            address = host,
            port = port,
            secret = o.optString("id", ""),
            alterId = o.optString("aid", "0").toIntOrNull() ?: o.optInt("aid", 0),
            encryption = o.optString("scy", "auto"),
            network = o.optString("net", "tcp").lowercase(),
            wsPath = rawPath,
            wsHost = o.optString("host", ""),
            tcpHeaderType = o.optString("type", "none"),
            security = sec,
            sni = o.optString("sni", ""),
            alpn = o.optString("alpn", ""),
            fingerprint = o.optString("fp", "")
        )
    }

    private fun parseShadowsocks(link: String): V2RayProfile {
        val raw = link.substringAfter("://")
        val name = if (raw.contains("#")) urlDecode(raw.substringAfter("#")) else ""
        val main = raw.substringBefore("#").substringBefore("?")
        val (method, password, host, port) = if (main.contains("@")) {
            val userPart = main.substringBeforeLast("@")
            val hostPort = main.substringAfterLast("@")
            val decodedUser = if (userPart.contains(":")) urlDecode(userPart) else decodeBase64(userPart)
            if (!decodedUser.contains(":")) throw LinkException("Invalid Shadowsocks user info")
            val (h, p) = splitHostPort(hostPort, 8388)
            Quad(decodedUser.substringBefore(":"), decodedUser.substringAfter(":"), h, p)
        } else {
            val decoded = decodeBase64(main)
            if (!decoded.contains("@") || !decoded.contains(":")) {
                throw LinkException("Invalid legacy Shadowsocks link")
            }
            val userPart = decoded.substringBeforeLast("@")
            val hostPort = decoded.substringAfterLast("@")
            val (h, p) = splitHostPort(hostPort, 8388)
            Quad(userPart.substringBefore(":"), userPart.substringAfter(":"), h, p)
        }
        return V2RayProfile(
            name = name.ifBlank { "$host:$port" },
            protocol = V2RayProfile.PROTOCOL_SHADOWSOCKS,
            address = bareHost(host),
            port = port,
            secret = password,
            encryption = method.ifBlank { "aes-256-gcm" },
            network = "tcp",
            security = "none"
        )
    }

    fun export(profile: V2RayProfile): String {
        if (profile.locked || profile.fromServer) {
            throw LinkException("Locked or server-managed profiles cannot be exported.")
        }
        val tag = urlEncode(profile.name.ifBlank { profile.address })
        val hostFormatted = if (profile.address.contains(":")) "[${bareHost(profile.address)}]" else profile.address
        return when (profile.protocol) {
            V2RayProfile.PROTOCOL_TROJAN, V2RayProfile.PROTOCOL_VLESS -> {
                val params = mutableListOf<String>()
                params += "type=${urlEncode(profile.network)}"
                params += "security=${urlEncode(profile.security)}"
                if (profile.sni.isNotBlank()) params += "sni=${urlEncode(profile.sni)}"
                if (profile.wsHost.isNotBlank()) params += "host=${urlEncode(profile.wsHost)}"
                if (profile.wsPath.isNotBlank()) params += "path=${urlEncode(profile.wsPath)}"
                if (profile.grpcService.isNotBlank()) params += "serviceName=${urlEncode(profile.grpcService)}"
                if (profile.fingerprint.isNotBlank()) params += "fp=${urlEncode(profile.fingerprint)}"
                if (profile.alpn.isNotBlank()) params += "alpn=${urlEncode(profile.alpn)}"
                if (profile.pbk.isNotBlank()) params += "pbk=${urlEncode(profile.pbk)}"
                if (profile.sid.isNotBlank()) params += "sid=${urlEncode(profile.sid)}"
                if (profile.flow.isNotBlank()) params += "flow=${urlEncode(profile.flow)}"
                if (profile.encryption.isNotBlank()) params += "encryption=${urlEncode(profile.encryption)}"
                if (profile.allowInsecure) params += "allowInsecure=1"
                "${profile.protocol}://${urlEncode(profile.secret)}@$hostFormatted:${profile.port}?${params.joinToString("&")}#$tag"
            }
            V2RayProfile.PROTOCOL_VMESS -> {
                val json = JSONObject().apply {
                    put("v", "2")
                    put("ps", profile.name)
                    put("add", profile.address)
                    put("port", profile.port.toString())
                    put("id", profile.secret)
                    put("aid", profile.alterId.toString())
                    put("scy", profile.encryption.ifBlank { "auto" })
                    put("net", profile.network)
                    put("type", profile.tcpHeaderType)
                    put("host", profile.wsHost)
                    put("path", profile.wsPath)
                    put("tls", if (profile.security == "none") "" else profile.security)
                    put("sni", profile.sni)
                    put("alpn", profile.alpn)
                    put("fp", profile.fingerprint)
                }
                val encoded = Base64.encodeToString(
                    json.toString().toByteArray(StandardCharsets.UTF_8),
                    Base64.NO_WRAP
                )
                "vmess://$encoded"
            }
            V2RayProfile.PROTOCOL_SHADOWSOCKS -> {
                val creds = "${profile.encryption.ifBlank { "aes-256-gcm" }}:${profile.secret}"
                val encoded = Base64.encodeToString(
                    creds.toByteArray(StandardCharsets.UTF_8),
                    Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
                )
                "ss://$encoded@$hostFormatted:${profile.port}#$tag"
            }
            else -> throw LinkException("Unsupported protocol")
        }
    }

    fun buildConfigJson(p: V2RayProfile): String {
        val root = JSONObject()
        root.put("log", JSONObject().put("loglevel", p.logLevel.ifBlank { "warning" }))
        val inbound = JSONObject()
            .put("tag", "socks")
            .put("port", 10808)
            .put("listen", "127.0.0.1")
            .put("protocol", "socks")
            .put("settings", JSONObject().put("auth", "noauth").put("udp", true))
        if (p.sniffingEnabled) {
            inbound.put(
                "sniffing",
                JSONObject()
                    .put("enabled", true)
                    .put("destOverride", JSONArray(listOf("http", "tls", "quic")))
            )
        }
        root.put("inbounds", JSONArray().put(inbound))

        val stream = JSONObject()
            .put("network", p.network.ifBlank { "tcp" })
            .put("security", p.security.ifBlank { "none" })

        if (p.security == "tls") {
            stream.put(
                "tlsSettings",
                JSONObject().apply {
                    put("serverName", p.sni.ifBlank { p.address })
                    put("allowInsecure", p.allowInsecure)
                    if (p.fingerprint.isNotBlank()) put("fingerprint", p.fingerprint)
                    if (p.alpn.isNotBlank()) {
                        put("alpn", JSONArray(p.alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }))
                    }
                }
            )
        } else if (p.security == "reality") {
            stream.put(
                "realitySettings",
                JSONObject().apply {
                    put("serverName", p.sni.ifBlank { p.address })
                    put("publicKey", p.pbk)
                    put("shortId", p.sid)
                    put("spiderX", p.spx)
                    if (p.fingerprint.isNotBlank()) put("fingerprint", p.fingerprint)
                }
            )
        }

        when (p.network) {
            "ws" -> stream.put(
                "wsSettings",
                JSONObject().apply {
                    put("path", p.wsPath.ifBlank { "/" })
                    if (p.wsHost.isNotBlank()) {
                        put("headers", JSONObject().put("Host", p.wsHost))
                    }
                }
            )
            "grpc" -> stream.put(
                "grpcSettings",
                JSONObject()
                    .put("serviceName", p.grpcService)
                    .put("multiMode", p.grpcMode == "multi")
            )
        }

        val outboundSettings = when (p.protocol) {
            V2RayProfile.PROTOCOL_VLESS -> JSONObject().put(
                "vnext",
                JSONArray().put(
                    JSONObject()
                        .put("address", p.address)
                        .put("port", p.port)
                        .put(
                            "users",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", p.secret)
                                    .put("encryption", p.encryption.ifBlank { "none" })
                                    .apply { if (p.flow.isNotBlank()) put("flow", p.flow) }
                            )
                        )
                )
            )
            V2RayProfile.PROTOCOL_VMESS -> JSONObject().put(
                "vnext",
                JSONArray().put(
                    JSONObject()
                        .put("address", p.address)
                        .put("port", p.port)
                        .put(
                            "users",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", p.secret)
                                    .put("alterId", p.alterId)
                                    .put("security", p.encryption.ifBlank { "auto" })
                            )
                        )
                )
            )
            V2RayProfile.PROTOCOL_SHADOWSOCKS -> JSONObject().put(
                "servers",
                JSONArray().put(
                    JSONObject()
                        .put("address", p.address)
                        .put("port", p.port)
                        .put("method", p.encryption.ifBlank { "aes-256-gcm" })
                        .put("password", p.secret)
                )
            )
            else -> JSONObject().put(
                "servers",
                JSONArray().put(
                    JSONObject()
                        .put("address", p.address)
                        .put("port", p.port)
                        .put("password", p.secret)
                )
            )
        }

        val outbound = JSONObject()
            .put("tag", "proxy")
            .put("protocol", p.protocol)
            .put("settings", outboundSettings)
            .put("streamSettings", stream)
            .put(
                "mux",
                JSONObject()
                    .put("enabled", p.muxEnabled)
                    .put("concurrency", p.muxConcurrency)
            )

        root.put(
            "outbounds",
            JSONArray()
                .put(outbound)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
        )

        if (p.dnsServers.isNotBlank()) {
            val servers = p.dnsServers.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            root.put("dns", JSONObject().put("servers", JSONArray(servers)))
        }
        return root.toString(2)
    }

    private fun splitHostPort(hostPort: String, defaultPort: Int): Pair<String, Int> {
        return if (hostPort.startsWith("[")) {
            val endBracket = hostPort.indexOf(']')
            if (endBracket < 0) return hostPort to defaultPort
            val host = hostPort.substring(1, endBracket)
            val rest = hostPort.substring(endBracket + 1)
            val port = if (rest.startsWith(":")) rest.drop(1).toIntOrNull() ?: defaultPort else defaultPort
            host to port
        } else {
            val host = hostPort.substringBeforeLast(":")
            val portStr = if (hostPort.contains(":")) hostPort.substringAfterLast(":") else ""
            host to (portStr.toIntOrNull() ?: defaultPort)
        }
    }

    private fun bareHost(host: String): String {
        val h = host.trim()
        return if (h.startsWith("[") && h.endsWith("]") && h.length > 2) {
            h.substring(1, h.length - 1)
        } else h
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else urlDecode(pair.substring(0, idx)).lowercase() to urlDecode(pair.substring(idx + 1))
        }.toMap()
    }

    private fun decodeBase64(raw: String): String {
        val cleaned = raw.trim().replace('-', '+').replace('_', '/')
        val padded = when (cleaned.length % 4) {
            2 -> "$cleaned=="
            3 -> "$cleaned="
            else -> cleaned
        }
        return runCatching {
            String(Base64.decode(padded, Base64.DEFAULT), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }

    private fun urlDecode(s: String): String = runCatching {
        URLDecoder.decode(s, "UTF-8")
    }.getOrDefault(s)

    private fun urlEncode(s: String): String = runCatching {
        URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }.getOrDefault(s)

    private data class Quad(val method: String, val password: String, val host: String, val port: Int)
}
