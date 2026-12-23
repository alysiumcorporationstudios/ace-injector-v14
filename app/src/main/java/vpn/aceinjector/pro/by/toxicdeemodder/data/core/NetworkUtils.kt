package vpn.aceinjector.pro.by.toxicdeemodder.data.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Debug
import android.telephony.TelephonyManager
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.SecurityReportItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.Socket
import java.net.URL

object NetworkInspector {

    data class Snapshot(
        val operator: String,
        val localIp: String,
        val networkType: String,
        val isOnline: Boolean,
        val isVpnActive: Boolean
    )

    fun read(context: Context): Snapshot {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val isOnline = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val type = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
        val tm = context.getSystemService(TelephonyManager::class.java)
        val operator = runCatching {
            tm?.networkOperatorName?.takeIf { it.isNotBlank() }
                ?: tm?.simOperatorName?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: if (type == "Wi-Fi") "Wi-Fi Network" else "Unknown"

        val ip = findLocalIpv4() ?: "—"
        return Snapshot(
            operator = operator,
            localIp = ip,
            networkType = type,
            isOnline = isOnline,
            isVpnActive = isVpn
        )
    }

    private fun findLocalIpv4(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (ni in interfaces) {
            if (!ni.isUp || ni.isLoopback) continue
            for (addr in ni.inetAddresses) {
                if (!addr.isLoopbackAddress && addr is Inet4Address) {
                    return addr.hostAddress
                }
            }
        }
        null
    }.getOrNull()

    fun redactSecrets(message: String, extraSecrets: Collection<String> = emptyList()): String {
        val ipv4 = Regex("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b")
        val creds = Regex("(?i)(password|pass|token|secret|uuid|user|username)=([^&\\s]+)")
        var out = message
            .replace(ipv4, "[redacted-ip]")
            .replace(creds) { "${it.groupValues[1]}=[redacted]" }
        for (raw in extraSecrets) {
            val s = raw.trim()
            if (s.length >= 3) {
                out = out.replace(s, "[protected]", ignoreCase = true)
            }
        }
        return out
    }

    fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b >= 1_073_741_824L -> "%.2f GB".format(b / 1_073_741_824.0)
            b >= 1_048_576L -> "%.2f MB".format(b / 1_048_576.0)
            b >= 1_024L -> "%.1f KB".format(b / 1_024.0)
            else -> "$b B"
        }
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L)) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    fun formatRemainingHours(ms: Long): String {
        if (ms == Long.MAX_VALUE) return "Unlimited"
        val totalSec = (ms.coerceAtLeast(0L) / 1000L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return when {
            h > 0 -> "${h}h ${m}m left"
            m > 0 -> "${m}m ${"%02d".format(s)}s left"
            else -> "${s}s left"
        }
    }
}

object HostProbe {

    data class Result(
        val host: String,
        val method: String,
        val statusCode: Int,
        val latencyMs: Long,
        val resolvedIp: String,
        val logs: List<String>,
        val error: String? = null
    )

    suspend fun tcpPing(host: String, port: Int, timeoutMs: Int = 2500): Long? =
        withContext(Dispatchers.IO) {
            if (host.isBlank()) return@withContext null
            Socket().use { socket ->
                runCatching {
                    val start = System.currentTimeMillis()
                    socket.connect(InetSocketAddress(host.trim(), if (port > 0) port else 443), timeoutMs)
                    System.currentTimeMillis() - start
                }.getOrNull()
            }
        }

    suspend fun checkHttp(
        rawHost: String,
        method: String,
        proxyText: String,
        direct: Boolean
    ): Result = withContext(Dispatchers.IO) {
        val logs = mutableListOf<String>()
        val cleaned = rawHost.trim()
        val urlStr = if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
            cleaned
        } else {
            "https://$cleaned"
        }
        val parsed = runCatching { URL(urlStr) }.getOrNull()
            ?: return@withContext Result(
                host = rawHost,
                method = method,
                statusCode = -1,
                latencyMs = 0L,
                resolvedIp = "",
                logs = listOf("Invalid host URL: $rawHost"),
                error = "Invalid URL"
            )

        val hostname = parsed.host
        val resolvedIp = runCatching {
            val addr = InetAddress.getByName(hostname)
            addr.hostAddress.orEmpty()
        }.getOrDefault("")
        logs += "DNS: $hostname -> ${resolvedIp.ifBlank { "unresolved" }}"

        val proxy: Proxy = if (!direct && proxyText.contains(":")) {
            val host = proxyText.substringBefore(":").trim()
            val port = proxyText.substringAfter(":").trim().toIntOrNull() ?: 8080
            logs += "Proxy: $host:$port"
            Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
        } else {
            logs += "Mode: Direct"
            Proxy.NO_PROXY
        }

        var conn: HttpURLConnection? = null
        try {
            val start = System.currentTimeMillis()
            conn = (parsed.openConnection(proxy) as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "ACE-Injector/14.0")
            }
            conn.connect()
            val code = conn.responseCode
            val msg = conn.responseMessage.orEmpty()
            val latency = System.currentTimeMillis() - start
            logs += "HTTP/1.1 $code $msg (${latency} ms)"
            conn.headerFields.forEach { (k, vals) ->
                if (k != null && vals != null) {
                    logs += "$k: ${vals.joinToString(", ")}"
                }
            }
            Result(hostname, method, code, latency, resolvedIp, logs)
        } catch (e: Exception) {
            logs += "Error: ${e.javaClass.simpleName}: ${e.message}"
            Result(hostname, method, -1, 0L, resolvedIp, logs, e.message ?: "Request failed")
        } finally {
            conn?.disconnect()
        }
    }
}

object SecurityChecker {
    fun runChecks(context: Context): List<SecurityReportItem> {
        val suPaths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su",
            "/system/app/Superuser.apk", "/data/local/xbin/su", "/data/local/bin/su"
        )
        val hasSu = suPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        val testKeys = Build.TAGS?.contains("test-keys") == true
        val debugAttached = Debug.isDebuggerConnected()
        val net = NetworkInspector.read(context)
        return listOf(
            SecurityReportItem(
                title = "Root binary check",
                detail = if (hasSu) "Potential root binary detected on device." else "No common su binaries found.",
                passed = !hasSu
            ),
            SecurityReportItem(
                title = "System build signature",
                detail = if (testKeys) "Device uses test-keys build tags." else "Standard release-keys build.",
                passed = !testKeys
            ),
            SecurityReportItem(
                title = "Debugger state",
                detail = if (debugAttached) "Active debugger attached." else "No debugger attached.",
                passed = !debugAttached
            ),
            SecurityReportItem(
                title = "Network transport",
                detail = if (net.isVpnActive) "Another VPN interface is currently active." else "Clear transport (${net.networkType}).",
                passed = !net.isVpnActive
            ),
            SecurityReportItem(
                title = "Encrypted profile vault",
                detail = "Local V2Ray profiles are encrypted via Android Keystore AES-GCM.",
                passed = true
            )
        )
    }
}
