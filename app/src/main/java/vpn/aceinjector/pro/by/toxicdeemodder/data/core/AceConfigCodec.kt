package vpn.aceinjector.pro.by.toxicdeemodder.data.core

import android.util.Base64
import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.V2RayProfile
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Codec for importing and exporting `.acei` configuration files:
 * - `ACEI2:` AES-256-GCM encrypted envelopes (optional PBKDF2 password lock,
 *   expiry check, version check, lock flag, and config message)
 * - Legacy plain JSON, `ACEI:`, `ACEI1:`, `acei://`, Base64 JSON
 * - Raw Xray/V2Ray JSON configs and share-link bundles
 */
object AceConfigCodec {

    private const val ACEI2_PREFIX = "ACEI2:"
    private const val MIN_LEGACY_VERSION = 14
    private const val EXPORT_CONFIG_VERSION = 15
    private const val PBKDF2_ITERATIONS = 100_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    // Built-in derivation seeds used only when exporting/importing without a user password.
    // New exports always use ::v15; ::v14 is retained strictly so already-shared configs still open.
    private val APP_KEY_MATERIAL_V15 = "vpn.aceinjector.by.toxicdeemodder::acei2::v15".toCharArray()
    private val APP_KEY_MATERIAL_V14 = "vpn.aceinjector.by.toxicdeemodder::acei2::v14".toCharArray()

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
            val profiles: List<V2RayProfile>,
            val message: String = "",
            val expiresAtMs: Long = 0L,
            val locked: Boolean = false
        ) : ImportPayload()
    }

    sealed class DecodeResult {
        data class NeedsPassword(val hint: String = "This .acei config is password-protected.") : DecodeResult()
        data class Error(val message: String) : DecodeResult()
        data class Success(val payload: ImportPayload, val message: String) : DecodeResult()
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
        v2rayProfile: V2RayProfile? = null,
        password: String = ""
    ): String {
        val inner = JSONObject().apply {
            put("app", "ACE Injector Pro")
            put("format", "acei2")
            put("version", EXPORT_CONFIG_VERSION)
            put("app_version_code", BuildConfig.VERSION_CODE)
            put("server_name", name.trim())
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
            put("message", vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(message.trim()))
            put("expires_at", expiresAtMs)
            put("locked", locked)
            if (tunnelMethod == TunnelMethod.V2RAY && v2rayProfile != null) {
                put(
                    "v2ray_profile",
                    v2rayProfile.copy(
                        locked = locked,
                        expiresAt = expiresAtMs
                    ).toJson()
                )
            }
        }

        val hasPassword = password.isNotEmpty()
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val secretKey = deriveKey(if (hasPassword) password.toCharArray() else APP_KEY_MATERIAL_V15, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(inner.toString().toByteArray(StandardCharsets.UTF_8))

        val envelope = JSONObject().apply {
            put("v", 2)
            put("app_version_code", BuildConfig.VERSION_CODE)
            put("pwd", hasPassword)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ct", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        }
        val b64 = Base64.encodeToString(
            envelope.toString().toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )
        return "$ACEI2_PREFIX$b64"
    }

    fun decodeWithStatus(rawInput: String, password: String? = null): DecodeResult {
        val trimmed = rawInput.trim().removePrefix("\uFEFF")
        if (trimmed.isBlank()) return DecodeResult.Error("Config file is empty.")

        // 0. Encrypted ACEI2 envelope
        if (trimmed.startsWith(ACEI2_PREFIX, ignoreCase = true)) {
            val envB64 = trimmed.substringAfter(":").trim()
            val envText = decodeBase64Flexible(envB64)
            if (envText.isBlank()) return DecodeResult.Error("Corrupted ACEI2 config envelope.")
            val env = runCatching { JSONObject(envText) }.getOrNull()
                ?: return DecodeResult.Error("Invalid ACEI2 envelope JSON.")

            val envAppVer = env.optInt("app_version_code", 0)
            val envFormatVer = env.optInt("v", 0)
            if (envAppVer in 1 until MIN_LEGACY_VERSION && envFormatVer < 2) {
                return DecodeResult.Error("This config was created with an older version of ACE Injector Pro and is no longer supported.")
            }

            val requiresPassword = env.optBoolean("pwd", false)
            if (requiresPassword && password.isNullOrEmpty()) {
                return DecodeResult.NeedsPassword()
            }

            val salt = runCatching { Base64.decode(env.getString("salt"), Base64.NO_WRAP) }.getOrNull()
            val iv = runCatching { Base64.decode(env.getString("iv"), Base64.NO_WRAP) }.getOrNull()
            val ct = runCatching { Base64.decode(env.getString("ct"), Base64.NO_WRAP) }.getOrNull()
            if (salt == null || iv == null || ct == null) {
                return DecodeResult.Error("Incomplete ACEI2 encrypted payload.")
            }

            val decrypted = if (requiresPassword) {
                decryptAesGcm(password!!.toCharArray(), salt, iv, ct)
            } else {
                decryptAesGcm(APP_KEY_MATERIAL_V15, salt, iv, ct)
                    ?: decryptAesGcm(APP_KEY_MATERIAL_V14, salt, iv, ct)
            } ?: return DecodeResult.Error(
                if (requiresPassword) "Incorrect password for this .acei config." else "Unable to decrypt .acei config."
            )

            return parseJsonPayload(decrypted)
        }

        // 1. Strip optional legacy ACEI envelope prefixes (e.g. ACEI1:, ACEI:, acei://)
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
            return parseJsonPayload(jsonText)
        }

        // 3. Fallback: V2Ray share links or base64 subscription embedded in .acei
        val links = V2RayLinkParser.linksFromSubscription(unwrapped)
        if (links.isNotEmpty()) {
            val profiles = links.mapNotNull { link ->
                runCatching { V2RayLinkParser.parse(link) }.getOrNull()
            }
            if (profiles.isNotEmpty()) {
                return DecodeResult.Success(ImportPayload.V2RayBundle(profiles), "")
            }
        }

        return DecodeResult.Error("Unsupported or corrupted .acei file format.")
    }

    fun decode(rawInput: String, password: String? = null): Result<ImportPayload> =
        when (val r = decodeWithStatus(rawInput, password)) {
            is DecodeResult.Success -> Result.success(r.payload)
            is DecodeResult.NeedsPassword -> Result.failure(IllegalStateException(r.hint))
            is DecodeResult.Error -> Result.failure(IllegalArgumentException(r.message))
        }

    private fun parseJsonPayload(jsonText: String): DecodeResult {
        val o = runCatching { JSONObject(jsonText) }.getOrNull()
            ?: return DecodeResult.Error("Invalid config JSON.")

        val legacyVer = o.optInt("version", 0)
        if (legacyVer in 1 until MIN_LEGACY_VERSION && !o.has("outbounds")) {
            return DecodeResult.Error("This config was created with an older app version (v$legacyVer) and cannot be imported.")
        }

        val appVer = o.optInt("app_version_code", 0)
        if (appVer in 1 until MIN_LEGACY_VERSION && legacyVer < MIN_LEGACY_VERSION) {
            return DecodeResult.Error("This config was created with an older version of ACE Injector Pro and cannot be imported.")
        }

        val expiry = o.optLong("expires_at", o.optLong("expiry", 0L))
        if (expiry > 0L && expiry <= System.currentTimeMillis()) {
            return DecodeResult.Error("This .acei configuration file has expired.")
        }

        val msg = vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(
            o.optString("message", o.optString("note", "")).trim()
        )
        val locked = o.optBoolean("locked", false)

        // Embedded V2Ray profile inside an .acei file
        o.optJSONObject("v2ray_profile")?.let { vp ->
            val p = V2RayProfile.fromJson(vp)
            val normalized = p.copy(
                locked = locked || p.locked,
                expiresAt = if (expiry > 0L) expiry else p.expiresAt,
                configJson = p.configJson.ifBlank { V2RayLinkParser.buildConfigJson(p) }
            )
            if (normalized.isExpired) {
                return DecodeResult.Error("This V2Ray .acei profile has expired.")
            }
            return DecodeResult.Success(
                ImportPayload.V2RayBundle(listOf(normalized), message = msg, expiresAtMs = expiry, locked = normalized.locked),
                msg
            )
        }

        // Raw Xray JSON config (inbounds/outbounds)
        if (o.has("outbounds")) {
            val parsed = runCatching { V2RayLinkParser.parseXrayJson(jsonText) }.getOrElse {
                return DecodeResult.Error(it.message ?: "Invalid Xray JSON configuration.")
            }
            return DecodeResult.Success(ImportPayload.V2RayBundle(listOf(parsed)), "")
        }

        val rawMethod = o.opt("tunnel_method")
        val methodId = when (rawMethod) {
            is Number -> rawMethod.toInt()
            is String -> rawMethod.toIntOrNull() ?: TunnelMethod.fromServerType(rawMethod).id
            else -> o.optString("tunnel_type", "").takeIf { it.isNotBlank() }
                ?.let { TunnelMethod.fromServerType(it).id } ?: 0
        }

        val payload = ImportPayload.TunnelConfig(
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
            message = msg,
            expiresAtMs = expiry,
            locked = locked
        )
        return DecodeResult.Success(payload, msg)
    }

    private fun decryptAesGcm(keyChars: CharArray, salt: ByteArray, iv: ByteArray, ct: ByteArray): String? =
        runCatching {
            val key = deriveKey(keyChars, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), StandardCharsets.UTF_8)
        }.getOrNull()

    private fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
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
