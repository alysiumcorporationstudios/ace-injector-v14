package vpn.aceinjector.pro.by.toxicdeemodder.util

/**
 * Formats free-time amounts from RemoteConfig minutes into short UI labels.
 *
 * Examples: 60 -> "1 hour", 90 -> "1 hr 30 min", 120 -> "2 hours", 30 -> "30 min".
 */
object DurationFormatter {

    @JvmStatic
    fun formatMinutes(totalMinutes: Int): String {
        val minutes = totalMinutes.coerceAtLeast(0)
        val hours = minutes / 60
        val mins = minutes % 60
        return when {
            hours > 0 && mins > 0 -> "$hours hr $mins min"
            hours == 1 -> "1 hour"
            hours > 1 -> "$hours hours"
            mins == 1 -> "1 min"
            else -> "$mins min"
        }
    }

    @JvmStatic
    fun plusMinutes(totalMinutes: Int): String = "+${formatMinutes(totalMinutes)}"

    /** Compact button label: 60 -> "+1 hr", 90 -> "+1 hr 30 min". */
    @JvmStatic
    fun compactPlus(totalMinutes: Int): String {
        val minutes = totalMinutes.coerceAtLeast(0)
        val hours = minutes / 60
        val mins = minutes % 60
        return when {
            hours > 0 && mins > 0 -> "+$hours hr $mins min"
            hours > 0 -> "+$hours hr"
            else -> "+$minutes min"
        }
    }
}
