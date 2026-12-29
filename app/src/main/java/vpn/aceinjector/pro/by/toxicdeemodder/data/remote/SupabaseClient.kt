package vpn.aceinjector.pro.by.toxicdeemodder.data.remote

import android.content.Context
import android.net.Uri
import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.AccountProfile
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.Announcement
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.CommunityPost
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.DeviceInfo
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.DnsPreset
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.NotificationItem
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerEntry
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import com.nusantara.injector.account.AccountManager
import com.nusantara.injector.account.SupabaseAccountClient
import com.nusantara.injector.util.AceApi
import com.nusantara.injector.util.DeviceRegistry
import com.nusantara.injector.util.NotificationsRepo
import com.nusantara.injector.util.OfflineServers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Live Supabase adapter delegating directly to the ported Java backend
 * (`SupabaseAccountClient`, `AccountManager`, `AceApi`, `NotificationsRepo`,
 * `DeviceRegistry`, and `OfflineServers`) matching the exact deployed schema
 * in `supabase_schema.sql` and `supabase_migration_v2.sql`.
 */
class SupabaseClient(
    private val context: Context,
    private val prefs: AcePreferences
) {
    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val baseUrl: String get() = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey: String get() = BuildConfig.SUPABASE_KEY

    val isConfigured: Boolean
        get() = baseUrl.startsWith("https://") && apiKey.isNotBlank()

    fun currentAccount(): AccountProfile {
        val authed = AccountManager.isAuthenticated(context)
        val premiumEffective = PremiumEntitlementManager.isPremiumEffective(context)
        val expiry = AccountManager.expiry(context)
        return AccountProfile(
            isAuthenticated = authed,
            isGuest = !authed && AccountManager.isGuest(context),
            userId = AccountManager.userId(context),
            email = AccountManager.email(context),
            displayName = AccountManager.displayName(context).ifBlank { "Guest session" },
            username = AccountManager.username(context),
            plan = if (premiumEffective) "premium" else "free",
            planExpiresAtMs = expiry,
            referralCode = AccountManager.referralCode(context),
            premiumEffective = premiumEffective
        )
    }

    fun buildGoogleAuthUrl(): String? {
        if (!isConfigured) return null
        return SupabaseAccountClient.googleAuthorizeUrl(context)
    }

    suspend fun completeOAuthCallback(callbackUri: Uri): Result<String> =
        suspendCancellableCoroutine { cont ->
            SupabaseAccountClient.completeOAuth(context, callbackUri) { ok, message ->
                if (ok) {
                    // Register current device against live `devices` table
                    runCatching { DeviceRegistry.register(context, null) }
                    val profile = currentAccount()
                    prefs.saveSession(
                        AccountManager.accessToken(context),
                        AccountManager.refreshToken(context),
                        profile.userId,
                        profile.email,
                        profile.displayName
                    )
                    prefs.updatePlan(profile.plan, profile.planExpiresAtMs)
                    if (cont.isActive) cont.resume(Result.success(message ?: "Signed in"))
                } else {
                    if (cont.isActive) cont.resume(Result.failure(Exception(message ?: "Sign-in failed")))
                }
            }
        }

    suspend fun refreshPlan(): Result<Pair<String, Long>> =
        suspendCancellableCoroutine { cont ->
            if (!AccountManager.isAuthenticated(context)) {
                cont.resume(Result.failure(Exception("Sign in required")))
                return@suspendCancellableCoroutine
            }
            SupabaseAccountClient.refreshPlan(context) { ok, message ->
                if (ok) {
                    PremiumEntitlementManager.verifyOnlineAsync(context, force = true)
                }
                val effective = PremiumEntitlementManager.checkAndEnforce(context)
                val plan = if (effective) "premium" else "free"
                val exp = AccountManager.expiry(context)
                prefs.updatePlan(plan, exp)
                if (ok) {
                    if (cont.isActive) cont.resume(Result.success(plan to exp))
                } else {
                    if (cont.isActive) cont.resume(Result.failure(Exception(message ?: "Couldn't check your plan")))
                }
            }
        }

    suspend fun loadProfile(): Result<AccountProfile> =
        suspendCancellableCoroutine { cont ->
            if (!AccountManager.isAuthenticated(context)) {
                cont.resume(Result.success(currentAccount()))
                return@suspendCancellableCoroutine
            }
            SupabaseAccountClient.loadProfile(context) { ok, message ->
                if (ok) {
                    PremiumEntitlementManager.verifyOnlineAsync(context, force = true)
                }
                PremiumEntitlementManager.checkAndEnforce(context)
                val acct = currentAccount()
                prefs.updatePlan(acct.plan, acct.planExpiresAtMs)
                if (ok) {
                    if (cont.isActive) cont.resume(Result.success(acct))
                } else {
                    if (cont.isActive) cont.resume(Result.failure(Exception(message ?: "Could not load profile")))
                }
            }
        }

    suspend fun redeemCode(code: String): Result<String> =
        suspendCancellableCoroutine { cont ->
            SupabaseAccountClient.redeem(context, code.trim()) { ok, message ->
                val acct = currentAccount()
                prefs.updatePlan(acct.plan, acct.planExpiresAtMs)
                if (ok) {
                    if (cont.isActive) cont.resume(Result.success(message ?: "Premium code redeemed"))
                } else {
                    if (cont.isActive) cont.resume(Result.failure(Exception(message ?: "Code rejected")))
                }
            }
        }

    suspend fun logout() {
        withContext(Dispatchers.Main) {
            AccountManager.logout(context)
            prefs.logout()
        }
    }

    suspend fun fetchServers(): Result<List<ServerEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            if (AccountManager.isAuthenticated(context)) {
                SupabaseAccountClient.ensureFreshSession(context)
            }
            val arr = AceApi.get("/rest/v1/servers?select=*&active=eq.true&order=sort_order.asc,id.asc&limit=100", context)
            OfflineServers.save(context, arr)
            val list = (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { ServerEntry.fromJson(it) }
            }
            prefs.saveOfflineServers(list)
            list
        }.recoverCatching { err ->
            val raw = OfflineServers.load(context)
            if (raw != null && raw.length() > 0) {
                val list = (0 until raw.length()).mapNotNull { i ->
                    raw.optJSONObject(i)?.let { ServerEntry.fromJson(it) }
                }
                prefs.saveOfflineServers(list)
                list
            } else {
                throw err
            }
        }
    }

    suspend fun fetchDnsPresets(): Result<List<DnsPreset>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val arr = AceApi.get("/rest/v1/dns_presets?select=*&order=sort_order.asc", context)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                DnsPreset(
                    id = o.optString("id", o.optString("name")),
                    name = o.optString("name", "DNS"),
                    kind = o.optString("kind", "fast"),
                    primary = o.optString("primary_dns", "1.1.1.1"),
                    secondary = o.optString("secondary_dns", "1.0.0.1"),
                    description = o.optString("description", "")
                )
            }
        }
    }

    data class AppVersionInfo(
        val latestVersion: String,
        val minVersion: String,
        val versionCode: Int,
        val minVersionCode: Int,
        val forceUpdate: Boolean,
        val title: String,
        val message: String,
        val downloadUrl: String,
        val updateAvailable: Boolean,
        val updateBlocked: Boolean
    )

    suspend fun fetchAppVersion(): Result<AppVersionInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val arr = AceApi.get("/rest/v1/app_versions?select=*&platform=eq.android&limit=1", context)
            val o = arr.optJSONObject(0) ?: return@runCatching null
            val latestVer = o.optString("latest_version", BuildConfig.VERSION_NAME).trim()
            val minVer = o.optString("min_version", "").trim()
            val remoteCode = o.optInt("version_code", 0)
            val minCode = o.optInt("min_version_code", 0)
            val force = o.optBoolean("force_update", true)
            val isHigher = (remoteCode > 0 && remoteCode > BuildConfig.VERSION_CODE) ||
                compareSemVer(latestVer, BuildConfig.VERSION_NAME) > 0
            val belowMin = (minCode > 0 && minCode > BuildConfig.VERSION_CODE) ||
                (minVer.isNotBlank() && compareSemVer(minVer, BuildConfig.VERSION_NAME) > 0)
            val blocked = belowMin || (isHigher && force)
            AppVersionInfo(
                latestVersion = latestVer.ifBlank { BuildConfig.VERSION_NAME },
                minVersion = minVer,
                versionCode = remoteCode,
                minVersionCode = minCode,
                forceUpdate = force,
                title = o.optString("title", "Update Required").ifBlank { "Update Required" },
                message = o.optString(
                    "message",
                    "A newer version of ACE Injector Pro is available. Please update to continue using the app."
                ).ifBlank { "A newer version of ACE Injector Pro is available. Please update to continue using the app." },
                downloadUrl = o.optString(
                    "download_url",
                    "https://ace-injector-ssh-v2r-dns-proxy-vpn.en.uptodown.com/android"
                ).ifBlank { "https://ace-injector-ssh-v2r-dns-proxy-vpn.en.uptodown.com/android" },
                updateAvailable = isHigher || belowMin,
                updateBlocked = blocked
            )
        }
    }

    private fun compareSemVer(a: String, b: String): Int {
        val partsA = a.replace(Regex("[^0-9.]"), "").split(".").filter { it.isNotBlank() }.map { it.toIntOrNull() ?: 0 }
        val partsB = b.replace(Regex("[^0-9.]"), "").split(".").filter { it.isNotBlank() }.map { it.toIntOrNull() ?: 0 }
        val max = maxOf(partsA.size, partsB.size)
        for (i in 0 until max) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    suspend fun fetchNotifications(): Result<List<NotificationItem>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val items = NotificationsRepo.fetch(context)
            val readIds = prefs.readNotifIds()
            val hiddenIds = prefs.hiddenNotifIds()
            items.mapNotNull { item ->
                val idStr = item.id.toString()
                if (idStr in hiddenIds) return@mapNotNull null
                NotificationItem(
                    id = idStr,
                    title = item.title.ifBlank { "Notification" },
                    body = item.body,
                    type = item.type.ifBlank { "update" },
                    link = item.url.orEmpty(),
                    createdAtMs = if (item.createdAt > 0L) item.createdAt else System.currentTimeMillis(),
                    isRead = idStr in readIds
                )
            }
        }
    }

    /** Pulls active server-pushed announcements from `public.announcements`. */
    suspend fun fetchActiveAnnouncements(): Result<List<Announcement>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val arr = AceApi.get(
                "/rest/v1/announcements?select=*&active=eq.true&order=priority.desc,id.desc&limit=10",
                context
            )
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { Announcement.fromJson(it, ::parseIsoMs) }
            }
        }
    }

    /** Exact live schema: `get_feedback_feed(p_limit, p_before_id, p_category)` -> `body`, `up`, `down`, `is_premium`, `my_vote`, `is_mine`. */
    suspend fun fetchCommunityFeed(category: String?): Result<List<CommunityPost>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val body = JSONObject().apply {
                put("p_limit", 40)
                put("p_before_id", JSONObject.NULL)
                put("p_category", if (category.isNullOrBlank()) JSONObject.NULL else category)
            }
            val result = AceApi.rpc("get_feedback_feed", body, context)
            val arr = result as? JSONArray ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                CommunityPost(
                    id = o.optLong("id", i.toLong()),
                    username = o.optString("username", "User").ifBlank { "User" },
                    category = o.optString("category", "feedback"),
                    message = o.optString("body", ""),
                    status = o.optString("status", "").takeUnless { it == "null" }.orEmpty(),
                    adminReply = o.optString("admin_reply", "").takeUnless { it == "null" }.orEmpty(),
                    helpfulCount = o.optInt("up", 0),
                    notHelpfulCount = o.optInt("down", 0),
                    myVote = o.optInt("my_vote", 0),
                    createdAt = o.optString("created_at", ""),
                    joinedAt = o.optString("joined_at", ""),
                    isMine = o.optBoolean("is_mine", false),
                    isPremiumAuthor = o.optBoolean("is_premium", false) ||
                        (!o.isNull("premium_since") && o.optString("premium_since", "").isNotBlank()),
                    viewsCount = o.optInt("views_count", o.optInt("views", 0))
                )
            }
        }
    }

    /** Exact live schema: `submit_feedback(p_body, p_category)` (Premium-gated server-side). */
    suspend fun postCommunityFeedback(category: String, message: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!AccountManager.isAuthenticated(context)) error("Sign in required")
            val body = JSONObject()
                .put("p_body", message.trim())
                .put("p_category", category.ifBlank { "general" })
            AceApi.rpc("submit_feedback", body, context)
            Unit
        }
    }

    /** Exact live schema: `vote_feedback(p_post_id, p_value)` -> `{up, down, my_vote}`. */
    suspend fun voteFeedback(postId: Long, vote: Int): Result<Triple<Int, Int, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!AccountManager.isAuthenticated(context)) error("Sign in required")
            val body = JSONObject()
                .put("p_post_id", postId)
                .put("p_value", vote)
            val res = AceApi.rpc("vote_feedback", body, context)
            val o = res as? JSONObject ?: JSONObject()
            Triple(o.optInt("up", 0), o.optInt("down", 0), o.optInt("my_vote", 0))
        }
    }

    suspend fun deleteFeedback(postId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!AccountManager.isAuthenticated(context)) error("Sign in required")
            val body = JSONObject().put("p_post_id", postId)
            AceApi.rpc("delete_my_feedback", body, context)
            Unit
        }
    }

    /** Records a unique view on a community post via `record_feedback_view(p_post_id, p_viewer_key)`. */
    suspend fun recordCommunityView(postId: Long): Result<Int?> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val uid = AccountManager.userId(context).takeIf { !it.isNullOrBlank() }
            val viewerKey = if (uid != null) {
                "u:$uid"
            } else {
                val androidId = android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    android.provider.Settings.Secure.ANDROID_ID
                ).orEmpty().ifBlank { "device" }
                "g:$androidId"
            }
            val body = JSONObject()
                .put("p_post_id", postId)
                .put("p_viewer_key", viewerKey)
            val res = AceApi.rpc("record_feedback_view", body, context)
            when (res) {
                is Number -> res.toInt()
                is JSONObject -> if (res.has("views_count")) res.optInt("views_count") else null
                else -> res?.toString()?.trim()?.toIntOrNull()
            }
        }
    }

    /** Exact live schema: `public.devices` (`user_id`, `device_id`, `name`, `last_seen`). */
    suspend fun fetchDevices(): Result<List<DeviceInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!AccountManager.isAuthenticated(context)) error("Sign in required")
            val currentId = DeviceRegistry.deviceId(context)
            val arr = AceApi.get("/rest/v1/devices?select=device_id,name,last_seen&order=last_seen.desc", context)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val devId = o.optString("device_id", "")
                DeviceInfo(
                    id = devId,
                    name = o.optString("name", "Android Device"),
                    model = "",
                    lastSeen = DeviceRegistry.relTime(o.optString("last_seen", "")),
                    isCurrent = devId == currentId
                )
            }
        }
    }

    fun currentDeviceId(): String = DeviceRegistry.deviceId(context)

    suspend fun removeDevice(deviceId: String): Result<Unit> =
        suspendCancellableCoroutine { cont ->
            DeviceRegistry.remove(context, deviceId) { ok, _, err ->
                if (ok) {
                    if (cont.isActive) cont.resume(Result.success(Unit))
                } else {
                    if (cont.isActive) cont.resume(Result.failure(Exception(err?.message ?: "Could not remove device")))
                }
            }
        }

    suspend fun ensureReferralCode(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val res = AceApi.rpc("ensure_referral_code", JSONObject(), context)
            val code = when (res) {
                is JSONObject -> res.optString("code", res.optString("referral_code", ""))
                else -> res?.toString().orEmpty().trim('"')
            }
            code
        }
    }

    suspend fun applyReferralCode(code: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            AceApi.rpc("apply_referral", JSONObject().put("p_code", code.trim()), context)
            "Referral code applied!"
        }
    }

    suspend fun streamAspireAi(
        prompt: String,
        onChunk: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = AccountManager.userId(context).takeIf { !it.isNullOrBlank() }
                ?: ("ace-guest-" + android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    android.provider.Settings.Secure.ANDROID_ID
                ).orEmpty().ifBlank { "device" })
            val payload = JSONObject()
                .put("user_id", uid)
                .put("goal", prompt)
                .put("max_steps", 4)
                .put("context", "ACE Injector Android VPN app support (SSH, SSL, WebSocket, SlowDNS, UDPGW, Hysteria2, V2Ray/Xray xhttp).")
                .put("supports_questions", false)
            val req = Request.Builder()
                .url(BuildConfig.ASPIRE_AI_URL)
                .header("Accept", "text/event-stream, application/json")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            val accumulated = StringBuilder()
            streamClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = runCatching { resp.body?.string().orEmpty().take(180) }.getOrDefault("")
                    error("ASPIRE AI responded with HTTP ${resp.code}${if (errBody.isNotBlank()) ": $errBody" else ""}")
                }
                val body = resp.body ?: error("Empty response from ASPIRE AI")
                val reader = BufferedReader(InputStreamReader(body.byteStream()))
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val current = line.orEmpty()
                    if (current.isBlank() || current.startsWith("event:") || current.startsWith(":")) continue
                    val data = if (current.startsWith("data:")) current.removePrefix("data:").trim() else current.trim()
                    if (data.isBlank() || data == "[DONE]") continue
                    val piece = runCatching {
                        val obj = JSONObject(data)
                        obj.optString("token")
                            .ifBlank { obj.optString("delta") }
                            .ifBlank { obj.optString("text") }
                            .ifBlank { obj.optString("content") }
                            .ifBlank { obj.optString("final_answer") }
                            .ifBlank { obj.optString("answer") }
                            .ifBlank { obj.optString("output") }
                            .ifBlank { obj.optString("message") }
                            .ifBlank { obj.optString("response") }
                    }.getOrElse { data }
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        withContext(Dispatchers.Main) { onChunk(accumulated.toString()) }
                    }
                }
            }
            accumulated.toString().ifBlank { "No response received from ASPIRE AI." }
        }
    }

    private fun parseIsoMs(iso: String): Long {
        if (iso.isBlank() || iso == "null") return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (p in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(p, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                return sdf.parse(iso)?.time ?: 0L
            }
        }
        return 0L
    }
}
