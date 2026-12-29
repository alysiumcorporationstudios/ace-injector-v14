package vpn.aceinjector.pro.by.toxicdeemodder.data.remote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.nusantara.injector.util.AceApi
import com.nusantara.injector.util.NetState
import com.nusantara.injector.util.StatsReporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline-first feature flags + remote config.
 *
 * Startup always reads built-in defaults, then the last good cache, without waiting
 * for the network. Refreshes run in the background and never block UI or VPN connect.
 */
object RemoteConfig {
    private const val TAG = "ACE_REMOTE_CONFIG"
    const val CACHE_FILE = "ace_remote_config.json"
    const val PREFS_CACHE_KEY = "remote_config_cache_json"
    const val PREFS_FETCHED_AT_KEY = "remote_config_fetched_at_ms"
    const val REFRESH_DEBOUNCE_MS = 2L * 60L * 1000L
    const val REFRESH_INTERVAL_MS = 6L * 60L * 60L * 1000L
    private const val WORK_NAME = "ace_remote_config_refresh"

    const val KEY_FREE_START_MINUTES = "free_start_minutes"
    const val KEY_REWARD_MINUTES = "reward_minutes"
    const val KEY_FALLBACK_CLAIM_MINUTES = "fallback_claim_minutes"
    const val KEY_FALLBACK_COOLDOWN_HOURS = "fallback_cooldown_hours"
    const val KEY_FALLBACK_MAX_PER_DAY = "fallback_max_per_day"
    const val KEY_AD_NETWORK_ORDER = "ad_network_order"
    const val KEY_STARTIO_ENABLED = "startio_enabled"
    const val KEY_UNITY_ENABLED = "unity_enabled"
    const val KEY_MAINTENANCE = "maintenance"
    const val KEY_REWARD_MULTIPLIER = "reward_multiplier"
    const val KEY_WELCOME_GIFT_MINUTES = "welcome_gift_minutes"
    const val KEY_WELCOME_GIFT_ENABLED = "welcome_gift_enabled"
    const val KEY_GAMING_FREE_UNLIMITED = "gaming_free_unlimited"
    const val KEY_GAMING_AD_COOLDOWN_MINUTES = "gaming_ad_cooldown_minutes"
    const val KEY_GAMING_AD_INTERVAL_MINUTES = "gaming_ad_interval_minutes"

    const val FLAG_WALKTHROUGH_TOUR = "walkthrough_tour"
    const val FLAG_REMOTE_CONFIG_DEMO = "remote_config_demo"
    const val FLAG_GAMING_MODE = "gaming_mode"

    data class Maintenance(
        val enabled: Boolean = false,
        val blockConnect: Boolean = false,
        val message: String = "",
        val title: String = "",
        val endsAtMs: Long = 0L,
        val linkUrl: String = "",
        val linkLabel: String = ""
    ) {
        fun isActive(nowMs: Long = System.currentTimeMillis()): Boolean {
            if (!enabled) return false
            if (endsAtMs > 0L && nowMs >= endsAtMs) return false
            return true
        }

        fun signature(): String = listOf(title, message, blockConnect, endsAtMs, linkUrl, linkLabel).joinToString("|")
    }

    private val DEFAULTS: Map<String, Any> = mapOf(
        KEY_FREE_START_MINUTES to 30,
        KEY_REWARD_MINUTES to 60,
        KEY_FALLBACK_CLAIM_MINUTES to 30,
        KEY_FALLBACK_COOLDOWN_HOURS to 2,
        KEY_FALLBACK_MAX_PER_DAY to 3,
        KEY_AD_NETWORK_ORDER to listOf("startio", "unity"),
        KEY_STARTIO_ENABLED to true,
        KEY_UNITY_ENABLED to true,
        KEY_MAINTENANCE to JSONObject()
            .put("enabled", false)
            .put("block_connect", false)
            .put("message", ""),
        KEY_REWARD_MULTIPLIER to 1,
        KEY_WELCOME_GIFT_MINUTES to 360,
        KEY_WELCOME_GIFT_ENABLED to true,
        KEY_GAMING_FREE_UNLIMITED to true,
        KEY_GAMING_AD_COOLDOWN_MINUTES to 10,
        KEY_GAMING_AD_INTERVAL_MINUTES to 0
    )

    private val LOCK = Any()
    private val refreshInFlight = AtomicBoolean(false)
    private val seenThisSession = ConcurrentHashMap.newKeySet<String>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var appContext: Context? = null
    @Volatile private var flags: List<JSONObject> = emptyList()
    @Volatile private var configRows: List<JSONObject> = emptyList()
    @Volatile private var lastFetchAttemptMs: Long = 0L
    @Volatile private var cacheLoaded: Boolean = false

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    @JvmStatic
    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        loadCacheSync(appCtx)
        schedulePeriodicRefresh(appCtx)
        if (NetState.isOnline(appCtx)) {
            refreshAsync(appCtx, force = false, ignoreConnectivityCheck = false)
        }
        mainHandler.postDelayed(object : Runnable {
            override fun run() {
                val ctx = appContext ?: return
                if (NetState.isOnline(ctx)) {
                    refreshIfDue(ctx)
                }
                mainHandler.postDelayed(this, REFRESH_INTERVAL_MS)
            }
        }, REFRESH_INTERVAL_MS)
    }

    @JvmStatic
    fun loadCacheSync(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        val raw = readCacheRaw(appCtx) ?: return
        applyValidatedCache(raw, persist = false)
        cacheLoaded = true
    }

    @JvmStatic
    @JvmOverloads
    fun isEnabled(key: String, defaultIfMissing: Boolean = false): Boolean {
        val ctx = appContext
        val row = flags.firstOrNull { it.optString("key") == key }
        val decision = RemoteConfigEvaluator.evaluateFlag(row, currentDevice(ctx), defaultIfMissing)
        return decision.enabled
    }

    @JvmStatic
    fun payload(key: String): JSONObject {
        val row = flags.firstOrNull { it.optString("key") == key } ?: return JSONObject()
        return row.optJSONObject("payload") ?: JSONObject()
    }

    @JvmStatic
    fun markFeatureSeen(key: String, enabled: Boolean) {
        val sessionKey = "$key:${if (enabled) "on" else "off"}"
        if (!seenThisSession.add(sessionKey)) return
        runCatching {
            val props = JSONObject()
                .put("flag", key)
                .put("variant", if (enabled) "on" else "off")
            StatsReporter.trackEvent("feature_seen", null, null, props)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun getInt(key: String, defaultValue: Int = defaultInt(key)): Int {
        val value = resolvedValue(key) ?: return defaultValue
        return when (value) {
            is Number -> value.toInt()
            is String -> value.toIntOrNull() ?: defaultValue
            is Boolean -> if (value) 1 else 0
            else -> defaultValue
        }
    }

    @JvmStatic
    @JvmOverloads
    fun getLong(key: String, defaultValue: Long = getInt(key).toLong()): Long {
        val value = resolvedValue(key) ?: return defaultValue
        return when (value) {
            is Number -> value.toLong()
            is String -> value.toLongOrNull() ?: defaultValue
            else -> defaultValue
        }
    }

    @JvmStatic
    @JvmOverloads
    fun getBoolean(key: String, defaultValue: Boolean = defaultBoolean(key)): Boolean {
        val value = resolvedValue(key) ?: return defaultValue
        return when (value) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value.equals("true", true) || value == "1"
            else -> defaultValue
        }
    }

    @JvmStatic
    @JvmOverloads
    fun getString(key: String, defaultValue: String = ""): String {
        val value = resolvedValue(key) ?: return defaultValue
        return value.toString()
    }

    @JvmStatic
    fun getStringList(key: String, defaultValue: List<String> = defaultStringList(key)): List<String> {
        val value = resolvedValue(key) ?: return defaultValue
        return when (value) {
            is JSONArray -> (0 until value.length()).mapNotNull { i ->
                value.optString(i, "").trim().takeIf { s -> s.isNotEmpty() }
            }
            is Collection<*> -> value.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            is String -> value.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            else -> defaultValue
        }.ifEmpty { defaultValue }
    }

    @JvmStatic
    fun getJson(key: String): JSONObject {
        val value = resolvedValue(key)
        return when (value) {
            is JSONObject -> value
            is String -> runCatching { JSONObject(value) }.getOrDefault(JSONObject())
            else -> (DEFAULTS[key] as? JSONObject) ?: JSONObject()
        }
    }

    @JvmStatic
    fun freeStartMinutes(): Int = getInt(KEY_FREE_START_MINUTES, 30).coerceAtLeast(1)

    @JvmStatic
    fun freeStartMs(): Long = freeStartMinutes() * 60L * 1000L

    @JvmStatic
    fun rewardMinutes(): Int {
        val base = getInt(KEY_REWARD_MINUTES, 60).coerceAtLeast(1)
        val multiplier = getDouble(KEY_REWARD_MULTIPLIER, 1.0).coerceAtLeast(0.0)
        return (base * multiplier).toInt().coerceAtLeast(1)
    }

    @JvmStatic
    fun fallbackClaimMinutes(): Int = getInt(KEY_FALLBACK_CLAIM_MINUTES, 30).coerceAtLeast(1)

    @JvmStatic
    fun welcomeGiftMinutes(): Int = getInt(KEY_WELCOME_GIFT_MINUTES, 360).coerceAtLeast(0)

    @JvmStatic
    fun welcomeGiftEnabled(): Boolean = getBoolean(KEY_WELCOME_GIFT_ENABLED, true)

    @JvmStatic
    fun gamingFreeUnlimited(): Boolean = getBoolean(KEY_GAMING_FREE_UNLIMITED, true)

    @JvmStatic
    fun gamingAdCooldownMinutes(): Int = getInt(KEY_GAMING_AD_COOLDOWN_MINUTES, 10).coerceAtLeast(0)

    @JvmStatic
    fun gamingAdIntervalMinutes(): Int = getInt(KEY_GAMING_AD_INTERVAL_MINUTES, 0).coerceAtLeast(0)

    @JvmStatic
    fun gamingModeEnabled(): Boolean = isEnabled(FLAG_GAMING_MODE, defaultIfMissing = true)

    @JvmStatic
    fun fallbackCooldownMs(): Long =
        getInt(KEY_FALLBACK_COOLDOWN_HOURS, 2).coerceAtLeast(0) * 60L * 60L * 1000L

    @JvmStatic
    fun fallbackMaxPerDay(): Int = getInt(KEY_FALLBACK_MAX_PER_DAY, 3).coerceAtLeast(0)

    @JvmStatic
    fun startIoEnabled(): Boolean = getBoolean(KEY_STARTIO_ENABLED, true)

    @JvmStatic
    fun unityEnabled(): Boolean = getBoolean(KEY_UNITY_ENABLED, true)

    @JvmStatic
    fun adNetworkOrder(): List<String> {
        val order = getStringList(KEY_AD_NETWORK_ORDER, listOf("startio", "unity"))
            .map { it.lowercase() }
            .filter { it == "startio" || it == "unity" }
            .distinct()
        return order.ifEmpty { listOf("startio", "unity") }
    }

    @JvmStatic
    fun maintenance(): Maintenance {
        val json = getJson(KEY_MAINTENANCE)
        return Maintenance(
            enabled = json.optBoolean("enabled", false),
            blockConnect = json.optBoolean("block_connect", false),
            message = json.optString("message", ""),
            title = json.optString("title", ""),
            endsAtMs = parseEndsAt(json),
            linkUrl = json.optString("link_url", "").trim(),
            linkLabel = json.optString("link_label", "").trim()
        )
    }

    private fun parseEndsAt(json: JSONObject): Long {
        if (!json.has("ends_at") || json.isNull("ends_at")) return 0L
        val raw = json.opt("ends_at") ?: return 0L
        when (raw) {
            is Number -> {
                val value = raw.toLong()
                return if (value in 1L until 10_000_000_000L) value * 1000L else value
            }
            is String -> {
                val text = raw.trim()
                text.toLongOrNull()?.let { value ->
                    return if (value in 1L until 10_000_000_000L) value * 1000L else value
                }
                val patterns = arrayOf(
                    "yyyy-MM-dd'T'HH:mm:ssX",
                    "yyyy-MM-dd'T'HH:mm:ss'Z'",
                    "yyyy-MM-dd HH:mm:ss",
                    "yyyy-MM-dd"
                )
                for (pattern in patterns) {
                    val parsed = runCatching {
                        java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                        }.parse(text)?.time
                    }.getOrNull()
                    if (parsed != null && parsed > 0L) return parsed
                }
            }
        }
        return 0L
    }

    @JvmStatic
    fun getDouble(key: String, defaultValue: Double): Double {
        val value = resolvedValue(key) ?: return defaultValue
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull() ?: defaultValue
            else -> defaultValue
        }
    }

    @JvmStatic
    fun refreshIfDue(context: Context) {
        val last = context.applicationContext
            .getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(PREFS_FETCHED_AT_KEY, 0L)
        if (System.currentTimeMillis() - last >= REFRESH_INTERVAL_MS) {
            refreshAsync(context, force = false, ignoreConnectivityCheck = false)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun refreshAsync(
        context: Context,
        force: Boolean = false,
        ignoreConnectivityCheck: Boolean = false
    ) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (!ignoreConnectivityCheck && !NetState.isOnline(appCtx)) return
        val now = System.currentTimeMillis()
        if (!force && lastFetchAttemptMs > 0L && now - lastFetchAttemptMs in 0 until REFRESH_DEBOUNCE_MS) {
            return
        }
        if (!refreshInFlight.compareAndSet(false, true)) return
        lastFetchAttemptMs = now
        Thread({
            try {
                refreshBlocking(appCtx)
            } finally {
                refreshInFlight.set(false)
            }
        }, "ace-remote-config").start()
    }

    @JvmStatic
    fun refreshBlocking(context: Context): Boolean {
        val appCtx = context.applicationContext
        appContext = appCtx
        val base = BuildConfig.SUPABASE_URL.trimEnd('/')
        val key = BuildConfig.SUPABASE_KEY
        if (!base.startsWith("https://") || key.isBlank()) return false
        return try {
            val flagsArr = AceApi.get("/rest/v1/feature_flags?select=*", appCtx)
            val configArr = AceApi.get("/rest/v1/remote_config?select=*&active=eq.true", appCtx)
            val envelope = JSONObject()
                .put("fetched_at_ms", System.currentTimeMillis())
                .put("flags", flagsArr)
                .put("config", configArr)
            val raw = envelope.toString()
            if (!applyValidatedCache(raw, persist = true)) {
                Log.w(TAG, "Rejected remote config payload; keeping last good cache")
                false
            } else {
                true
            }
        } catch (err: Throwable) {
            Log.w(TAG, "Remote config refresh failed: ${err.message}")
            false
        }
    }

    internal fun applyValidatedCache(raw: String, persist: Boolean): Boolean {
        val parsed = validateCacheJson(raw) ?: return false
        synchronized(LOCK) {
            flags = parsed.first
            configRows = parsed.second
            cacheLoaded = true
        }
        if (persist) {
            val ctx = appContext
            if (ctx != null) {
                writeCache(ctx, raw)
            }
        }
        _revision.value = _revision.value + 1
        return true
    }

    internal fun validateCacheJson(raw: String): Pair<List<JSONObject>, List<JSONObject>>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        val flagsArr = obj.optJSONArray("flags") ?: return null
        val configArr = obj.optJSONArray("config") ?: return null
        val flagRows = RemoteConfigEvaluator.jsonArrayToObjects(flagsArr)
        val cfgRows = RemoteConfigEvaluator.jsonArrayToObjects(configArr)
        if (flagRows.any { !it.optString("key").matches(Regex("^[a-z0-9_]+$")) && it.has("key") }) {
            return null
        }
        return flagRows to cfgRows
    }

    internal fun replaceCacheForTesting(flagsJson: String, configJson: String) {
        val envelope = JSONObject()
            .put("flags", JSONArray(flagsJson))
            .put("config", JSONArray(configJson))
        applyValidatedCache(envelope.toString(), persist = false)
    }

    internal fun resetForTesting() {
        flags = emptyList()
        configRows = emptyList()
        lastFetchAttemptMs = 0L
        cacheLoaded = false
        seenThisSession.clear()
        _revision.value = 0
    }

    internal fun currentFlagsForTesting(): List<JSONObject> = flags
    internal fun currentConfigForTesting(): List<JSONObject> = configRows
    internal fun cacheLoadedForTesting(): Boolean = cacheLoaded

    private fun resolvedValue(key: String): Any? {
        val ctx = appContext
        val device = currentDevice(ctx)
        val row = RemoteConfigEvaluator.pickConfigRow(configRows, key, device)
        if (row != null && row.has("value") && !row.isNull("value")) {
            return unwrapJson(row.get("value"))
        }
        return DEFAULTS[key]
    }

    private fun unwrapJson(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        else -> value
    }

    private fun currentDevice(context: Context?): RemoteConfigEvaluator.DeviceTarget {
        val ctx = context ?: appContext
        val installId = if (ctx != null) StatsReporter.installId(ctx) else "unknown"
        val deviceKey = if (ctx != null) StatsReporter.deviceKey(ctx) else installId
        val country = if (ctx != null) StatsReporter.countryCode(ctx) else ""
        val countryName = if (ctx != null) StatsReporter.countryName(ctx) else ""
        val carrier = if (ctx != null) StatsReporter.carrierName(ctx) else ""
        val premium = if (ctx != null) {
            runCatching { PremiumEntitlementManager.isPremiumEffective(ctx) }.getOrDefault(false)
        } else {
            false
        }
        return RemoteConfigEvaluator.DeviceTarget(
            installId = installId,
            deviceKey = deviceKey,
            countryCode = country,
            countryName = countryName,
            carrier = carrier,
            plan = if (premium) "premium" else "free",
            versionCode = BuildConfig.VERSION_CODE,
            nowMs = System.currentTimeMillis()
        )
    }

    private fun defaultInt(key: String): Int = (DEFAULTS[key] as? Number)?.toInt() ?: 0
    private fun defaultBoolean(key: String): Boolean = DEFAULTS[key] as? Boolean ?: false
    @Suppress("UNCHECKED_CAST")
    private fun defaultStringList(key: String): List<String> =
        (DEFAULTS[key] as? List<String>) ?: emptyList()

    private fun readCacheRaw(context: Context): String? {
        val file = File(context.filesDir, CACHE_FILE)
        if (file.exists()) {
            val text = runCatching { file.readText() }.getOrNull()
            if (!text.isNullOrBlank() && validateCacheJson(text) != null) return text
        }
        val prefs = context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val fromPrefs = prefs.getString(PREFS_CACHE_KEY, null)
        if (!fromPrefs.isNullOrBlank() && validateCacheJson(fromPrefs) != null) return fromPrefs
        return null
    }

    private fun writeCache(context: Context, raw: String) {
        runCatching {
            File(context.filesDir, CACHE_FILE).writeText(raw)
        }
        runCatching {
            context.getSharedPreferences(AcePreferences.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(PREFS_CACHE_KEY, raw)
                .putLong(PREFS_FETCHED_AT_KEY, System.currentTimeMillis())
                .apply()
        }
    }

    private fun schedulePeriodicRefresh(context: Context) {
        runCatching {
            val request = PeriodicWorkRequestBuilder<RemoteConfigRefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }.onFailure { err ->
            Log.w(TAG, "Could not schedule remote config worker: ${err.message}")
        }
    }
}
