package com.nusantara.injector.v2ray

/**
 * ACE: single consumer of the Xray core's outbound traffic counters.
 *
 * Why this exists (the "0 Bs" bug): the core's
 * `CoreServiceManager.queryAllOutboundTrafficStats()` returns DELTAS — the
 * counters reset on every query — and on some devices
 * `TrafficStats.getUidRxBytes(uid)` never moves for the Go core's sockets,
 * so the app's "Data In / Data Out" notification and the home-screen counter
 * both stayed at 0 B for the V2Ray tunnel type.
 *
 * The copied runtime's speed-notification ticker is already the one poller
 * while the core runs; after each query it publishes the aggregated deltas
 * here (a single marked hook in the copied NotificationManager — kept in
 * Kotlin so the copied code can always resolve it). Consumers
 * ([com.nusantara.injector.util.TrafficMonitor] for the notification + home
 * screen, UsageRecorder for data usage) read the accumulated session totals
 * through TrafficMonitor's core source instead of TrafficStats.
 *
 * Only byte counts cross this object — no tags, no addresses, no config.
 */
object AceStatsHub {

    @Volatile private var active = false
    @Volatile private var downTotal = 0L
    @Volatile private var upTotal = 0L

    /** Called when a V2Ray core session starts; totals restart from zero. */
    @JvmStatic
    @Synchronized
    fun reset() {
        downTotal = 0L
        upTotal = 0L
        active = true
    }

    /** Called when the V2Ray core session ends (totals stay readable). */
    @JvmStatic
    fun stop() {
        active = false
    }

    /** True while a V2Ray core session is feeding counters. */
    @JvmStatic
    fun isActive(): Boolean = active

    /**
     * Called by the copied runtime's stats ticker after each query.
     * Deltas may arrive in any order; negative garbage is clamped to 0.
     */
    @JvmStatic
    @Synchronized
    fun publish(uplinkDelta: Long, downlinkDelta: Long) {
        if (!active) return
        if (uplinkDelta > 0) upTotal += uplinkDelta
        if (downlinkDelta > 0) downTotal += downlinkDelta
    }

    /** Cumulative session downlink bytes (0 while no session). */
    @JvmStatic
    fun downTotal(): Long = downTotal

    /** Cumulative session uplink bytes (0 while no session). */
    @JvmStatic
    fun upTotal(): Long = upTotal
}
