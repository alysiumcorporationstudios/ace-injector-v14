package vpn.aceinjector.pro.by.toxicdeemodder.util

object NoteLimits {
    const val MAX_NOTE_CHARS = 5_000
    const val COLLAPSED_VISIBLE_CHARS = 600
    const val COLLAPSED_MAX_LINES = 8

    @JvmStatic
    fun cap(raw: String?): String {
        val text = raw.orEmpty()
        return if (text.length <= MAX_NOTE_CHARS) text else text.take(MAX_NOTE_CHARS)
    }
}
