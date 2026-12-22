package com.aistudio.aceinjector.data.remote

import android.net.Uri
import android.util.Base64
import com.aistudio.aceinjector.BuildConfig
import com.aistudio.aceinjector.data.model.CommunityPost
import com.aistudio.aceinjector.data.model.DeviceInfo
import com.aistudio.aceinjector.data.model.DnsPreset
import com.aistudio.aceinjector.data.model.NotificationItem
import com.aistudio.aceinjector.data.model.ServerEntry
import com.aistudio.aceinjector.data.storage.AcePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Clean OkHttp client for ACE Injector's Supabase REST endpoints and ASPIRE AI
 * streaming endpoint. Reads SUPABASE_URL and SUPABASE_KEY from BuildConfig
 * (seeded with the project's default URL and publishable key).
 */
class SupabaseClient(private val prefs: AcePreferences) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val baseUrl: String get() = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey: String get() = BuildConfig.SUPABASE_KEY

    val isConfigured: Boolean
        get() = baseUrl.startsWith("https://") && apiKey.isNotBlank()

    fun buildGoogleAuthUrl(): String? {
        if (!isConfigured) return null
        val verifier = randomVerifier()
        prefs.storePkceVerifier(verifier)
        val challenge = sha256Base64Url(verifier)
        return "$baseUrl/auth/v1/authorize?provider=google" +
            "&code_challenge=$challenge&code_challenge_method=S256" +
            "&redirect_to=${Uri.encode("aceinjector://auth/callback")}"
    }

    suspend fun completeOAuthCallback(callbackUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase credentials are not configured.")
            val fragment = callbackUri.fragment
            val fragUri = fragment?.let { Uri.parse("https://callback.local/?$it") }
            var access = fragUri?.getQueryParameter("access_token")
            var refresh = fragUri?.getQueryParameter("refresh_token").orEmpty()
            var userObj: JSONObject? = null

            if (access.isNullOrBlank()) {
                val code = callbackUri.getQueryParameter("code")
                    ?: error("Google sign-in was cancelled.")
                val verifier = prefs.consumePkceVerifier()
                if (verifier.isBlank()) error("Missing PKCE verifier — please try signing in again.")
                val body = JSONObject().put("auth_code", code).put("code_verifier", verifier)
                val req = Request.Builder()
                    .url("$baseUrl/auth/v1/token?grant_type=pkce")
                    .header("apikey", apiKey)
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val txt = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Auth failed (${resp.code})")
                    val json = JSONObject(txt)
                    access = json.optString("access_token")
                    refresh = json.optString("refresh_token")
                    userObj = json.optJSONObject("user")
                }
            }
            val token = access?.takeIf { it.isNotBlank() } ?: error("No session token returned.")
            if (userObj == null) {
                val req = Request.Builder()
                    .url("$baseUrl/auth/v1/user")
                    .header("apikey", apiKey)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        userObj = JSONObject(resp.body?.string().orEmpty())
                    }
                }
            }
            val uid = userObj?.optString("id").orEmpty()
            val email = userObj?.optString("email").orEmpty()
            val meta = userObj?.optJSONObject("user_metadata")
            val name = meta?.optString("full_name")?.takeIf { it.isNotBlank() }
                ?: meta?.optString("name")?.takeIf { it.isNotBlank() }
                ?: email.substringBefore("@")
            prefs.saveSession(token, refresh, uid, email, name)
            refreshPlan()
            "Signed in as ${email.ifBlank { name }}"
        }
    }

    suspend fun refreshPlan(): Result<Pair<String, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase not configured")
            val token = prefs.accessToken()
            val uid = prefs.loadAccount().userId
            if (token.isBlank() || uid.isBlank()) error("Sign in required")
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/profiles?id=eq.$uid&select=plan,plan_expires_at,username,referral_code")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Plan check failed (${resp.code})")
                val arr = JSONArray(resp.body?.string().orEmpty())
                if (arr.length() == 0) return@use "free" to 0L
                val row = arr.getJSONObject(0)
                val plan = row.optString("plan", "free")
                val exp = parseIsoMs(row.optString("plan_expires_at", ""))
                prefs.updatePlan(plan, exp)
                val uname = row.optString("username", "")
                val ref = row.optString("referral_code", "")
                prefs.update {
                    if (uname.isNotBlank()) putString("public_username", uname)
                    if (ref.isNotBlank()) putString("referral_code", ref)
                }
                plan to exp
            }
        }
    }

    suspend fun redeemCode(code: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Configure SUPABASE_URL and SUPABASE_KEY in Secrets to redeem codes.")
            val token = prefs.accessToken()
            if (token.isBlank()) error("Please sign in with Google first.")
            val body = JSONObject().put("input_code", code.trim())
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/redeem_premium_code")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer $token")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(txt).optString("message") }.getOrNull()
                    error(msg?.takeIf { it.isNotBlank() } ?: "Code rejected (${resp.code})")
                }
                refreshPlan()
                "Premium code redeemed!"
            }
        }
    }

    suspend fun fetchServers(): Result<List<ServerEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val token = prefs.accessToken().ifBlank { apiKey }
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/servers?select=*&active=eq.true&order=sort_order.asc,id.asc&limit=100")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val arr = JSONArray(resp.body?.string().orEmpty())
                val list = (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { ServerEntry.fromJson(it) }
                }
                prefs.saveOfflineServers(list)
                list
            }
        }
    }

    suspend fun fetchDnsPresets(): Result<List<DnsPreset>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/dns_presets?select=*&order=sort_order.asc")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer ${prefs.accessToken().ifBlank { apiKey }}")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val arr = JSONArray(resp.body?.string().orEmpty())
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    DnsPreset(
                        id = o.optString("id", o.optString("name")),
                        name = o.optString("name", "DNS"),
                        kind = o.optString("kind", "fast"),
                        primary = o.optString("primary_dns", o.optString("primary", "1.1.1.1")),
                        secondary = o.optString("secondary_dns", o.optString("secondary", "1.0.0.1")),
                        description = o.optString("description", "")
                    )
                }
            }
        }
    }

    suspend fun fetchNotifications(): Result<List<NotificationItem>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/notifications?select=*&order=created_at.desc&limit=50")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer ${prefs.accessToken().ifBlank { apiKey }}")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val readIds = prefs.readNotifIds()
                val hiddenIds = prefs.hiddenNotifIds()
                val arr = JSONArray(resp.body?.string().orEmpty())
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("id", i.toString())
                    if (id in hiddenIds) return@mapNotNull null
                    NotificationItem(
                        id = id,
                        title = o.optString("title", "Notification"),
                        body = o.optString("body", o.optString("message", "")),
                        type = o.optString("type", "update"),
                        link = o.optString("link", ""),
                        createdAtMs = parseIsoMs(o.optString("created_at", "")).takeIf { it > 0 } ?: System.currentTimeMillis(),
                        isRead = id in readIds
                    )
                }
            }
        }
    }

    suspend fun fetchCommunityFeed(category: String?): Result<List<CommunityPost>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val body = JSONObject().apply {
                put("p_category", if (category.isNullOrBlank()) JSONObject.NULL else category)
                put("p_before_id", JSONObject.NULL)
                put("p_limit", 40)
            }
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/get_feedback_feed")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer ${prefs.accessToken().ifBlank { apiKey }}")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val arr = JSONArray(resp.body?.string().orEmpty())
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    CommunityPost(
                        id = o.optLong("id", i.toLong()),
                        username = o.optString("username", "User").ifBlank { "User" },
                        category = o.optString("category", "feedback"),
                        message = o.optString("message", ""),
                        status = o.optString("status", "").takeUnless { it == "null" }.orEmpty(),
                        adminReply = o.optString("admin_reply", "").takeUnless { it == "null" }.orEmpty(),
                        helpfulCount = o.optInt("helpful_count", 0),
                        notHelpfulCount = o.optInt("not_helpful_count", 0),
                        myVote = o.optInt("my_vote", 0),
                        createdAt = o.optString("created_at", ""),
                        joinedAt = o.optString("joined_at", ""),
                        isMine = o.optBoolean("is_mine", false),
                        isPremiumAuthor = !o.isNull("premium_since") && o.optString("premium_since", "").isNotBlank()
                    )
                }
            }
        }
    }

    suspend fun postCommunityFeedback(category: String, message: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val token = prefs.accessToken().ifBlank { error("Sign in required") }
            val body = JSONObject().put("category", category).put("message", message.trim())
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/feedback_posts")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer $token")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Post failed (${resp.code})")
            }
        }
    }

    suspend fun voteFeedback(postId: Long, vote: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val token = prefs.accessToken().ifBlank { error("Sign in required") }
            val body = JSONObject().put("p_post_id", postId).put("p_vote", vote)
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/vote_feedback")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer $token")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Vote failed (${resp.code})")
            }
        }
    }

    suspend fun fetchDevices(): Result<List<DeviceInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConfigured) error("Supabase backend not configured")
            val token = prefs.accessToken().ifBlank { error("Sign in required") }
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/user_devices?select=*&order=last_seen.desc")
                .header("apikey", apiKey)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val arr = JSONArray(resp.body?.string().orEmpty())
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    DeviceInfo(
                        id = o.optString("id"),
                        name = o.optString("device_name", "Android Device"),
                        model = o.optString("device_model", ""),
                        lastSeen = o.optString("last_seen", "")
                    )
                }
            }
        }
    }

    suspend fun streamAspireAi(
        prompt: String,
        onChunk: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("message", prompt)
                .put("prompt", prompt)
            val req = Request.Builder()
                .url(BuildConfig.ASPIRE_AI_URL)
                .header("Accept", "text/event-stream")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            val accumulated = StringBuilder()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("ASPIRE AI responded with HTTP ${resp.code}")
                val reader = BufferedReader(InputStreamReader(resp.body?.byteStream() ?: error("Empty stream")))
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val current = line.orEmpty()
                    val data = if (current.startsWith("data:")) current.removePrefix("data:").trim() else current
                    if (data.isBlank() || data == "[DONE]") continue
                    val piece = runCatching {
                        val obj = JSONObject(data)
                        obj.optString("token", obj.optString("delta", obj.optString("text", obj.optString("content", ""))))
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

    private fun randomVerifier(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
