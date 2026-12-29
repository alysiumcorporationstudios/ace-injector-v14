package vpn.aceinjector.pro.by.toxicdeemodder.data.remote

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Pure targeting / rollout helpers for feature flags and remote_config rows.
 * Safe to unit-test without Android framework state.
 */
object RemoteConfigEvaluator {

    data class DeviceTarget(
        val installId: String,
        val deviceKey: String,
        val countryCode: String,
        val countryName: String,
        val carrier: String,
        val plan: String,
        val versionCode: Int,
        val nowMs: Long
    )

    data class FlagDecision(
        val enabled: Boolean,
        val payload: JSONObject,
        val present: Boolean
    )

    @JvmStatic
    fun rolloutBucket(installId: String, key: String): Int {
        val material = "${installId.trim()}:${key.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        val value = ((digest[0].toInt() and 0xff) shl 24) or
            ((digest[1].toInt() and 0xff) shl 16) or
            ((digest[2].toInt() and 0xff) shl 8) or
            (digest[3].toInt() and 0xff)
        val unsigned = value.toLong() and 0xffffffffL
        return (unsigned % 100L).toInt()
    }

    @JvmStatic
    fun inRollout(installId: String, key: String, rolloutPercent: Int): Boolean {
        val percent = rolloutPercent.coerceIn(0, 100)
        if (percent <= 0) return false
        if (percent >= 100) return true
        return rolloutBucket(installId, key) < percent
    }

    @JvmStatic
    fun evaluateFlag(
        row: JSONObject?,
        device: DeviceTarget,
        defaultIfMissing: Boolean
    ): FlagDecision {
        if (row == null) {
            return FlagDecision(defaultIfMissing, JSONObject(), present = false)
        }
        val payload = row.optJSONObject("payload") ?: JSONObject()
        val enabled = row.optBoolean("enabled", false)
        if (!enabled) {
            return FlagDecision(false, payload, present = true)
        }
        val deviceKey = device.deviceKey.ifBlank { device.installId }
        if (containsIgnoreCase(stringList(row, "block_device_keys"), deviceKey) ||
            containsIgnoreCase(stringList(row, "block_device_keys"), device.installId)
        ) {
            return FlagDecision(false, payload, present = true)
        }
        if (containsIgnoreCase(stringList(row, "allow_device_keys"), deviceKey) ||
            containsIgnoreCase(stringList(row, "allow_device_keys"), device.installId)
        ) {
            return FlagDecision(true, payload, present = true)
        }
        if (!matchesCommonTargeting(row, device)) {
            return FlagDecision(false, payload, present = true)
        }
        val key = row.optString("key", "")
        val percent = row.optInt("rollout_percent", 0)
        val on = inRollout(device.installId.ifBlank { deviceKey }, key, percent)
        return FlagDecision(on, payload, present = true)
    }

    @JvmStatic
    fun pickConfigRow(rows: List<JSONObject>, key: String, device: DeviceTarget): JSONObject? {
        return rows
            .filter { it.optString("key") == key && it.optBoolean("active", true) }
            .filter { matchesConfigTargeting(it, device) }
            .maxWithOrNull(compareBy<JSONObject> { it.optInt("priority", 0) }.thenBy { it.optLong("id", 0L) })
    }

    @JvmStatic
    fun matchesConfigTargeting(row: JSONObject, device: DeviceTarget): Boolean {
        if (!matchesCommonTargeting(row, device)) return false
        val percent = if (row.has("rollout_percent") && !row.isNull("rollout_percent")) {
            row.optInt("rollout_percent", 100)
        } else {
            100
        }
        val key = row.optString("key", "")
        return inRollout(device.installId.ifBlank { device.deviceKey }, key, percent)
    }

    @JvmStatic
    fun matchesCommonTargeting(row: JSONObject, device: DeviceTarget): Boolean {
        if (!matchesStringList(row, "countries", device.countryCode, device.countryName)) return false
        if (!matchesStringList(row, "carriers", device.carrier)) return false
        if (!matchesStringList(row, "plans", device.plan)) return false
        if (row.has("min_version_code") && !row.isNull("min_version_code")) {
            if (device.versionCode < row.optInt("min_version_code")) return false
        }
        if (row.has("max_version_code") && !row.isNull("max_version_code")) {
            if (device.versionCode > row.optInt("max_version_code")) return false
        }
        val starts = parseTimestampMs(row.optString("starts_at", ""))
        if (starts > 0L && device.nowMs < starts) return false
        val ends = parseTimestampMs(row.optString("ends_at", ""))
        if (ends > 0L && device.nowMs > ends) return false
        return true
    }

    @JvmStatic
    fun parseTimestampMs(raw: String?): Long {
        val iso = raw?.trim().orEmpty()
        if (iso.isEmpty() || iso == "null") return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                sdf.parse(iso)?.time ?: 0L
            }.getOrDefault(0L)
            if (parsed > 0L) return parsed
        }
        return iso.toLongOrNull() ?: 0L
    }

    @JvmStatic
    fun stringList(row: JSONObject, field: String): List<String> {
        if (!row.has(field) || row.isNull(field)) return emptyList()
        val arr = row.optJSONArray(field) ?: return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val value = arr.optString(i, "").trim()
            if (value.isNotEmpty()) out.add(value)
        }
        return out
    }

    private fun matchesStringList(row: JSONObject, field: String, vararg candidates: String): Boolean {
        val allowed = stringList(row, field)
        if (allowed.isEmpty()) return true
        return candidates.any { candidate ->
            candidate.isNotBlank() && allowed.any { it.equals(candidate.trim(), ignoreCase = true) }
        }
    }

    private fun containsIgnoreCase(values: List<String>, needle: String): Boolean {
        if (needle.isBlank()) return false
        return values.any { it.equals(needle, ignoreCase = true) }
    }

    @JvmStatic
    fun jsonArrayToObjects(arr: JSONArray?): List<JSONObject> {
        if (arr == null) return emptyList()
        val out = ArrayList<JSONObject>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { out.add(it) }
        }
        return out
    }
}
