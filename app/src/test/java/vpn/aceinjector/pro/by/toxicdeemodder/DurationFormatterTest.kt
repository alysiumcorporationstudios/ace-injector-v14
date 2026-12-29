package vpn.aceinjector.pro.by.toxicdeemodder

import org.junit.Assert.assertEquals
import org.junit.Test
import vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter
import vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits

class DurationFormatterTest {

    @Test
    fun formatMinutes_matchesRewardExamples() {
        assertEquals("1 hour", DurationFormatter.formatMinutes(60))
        assertEquals("1 hr 30 min", DurationFormatter.formatMinutes(90))
        assertEquals("2 hours", DurationFormatter.formatMinutes(120))
        assertEquals("30 min", DurationFormatter.formatMinutes(30))
        assertEquals("1 min", DurationFormatter.formatMinutes(1))
        assertEquals("45 min", DurationFormatter.formatMinutes(45))
        assertEquals("0 min", DurationFormatter.formatMinutes(0))
        assertEquals("0 min", DurationFormatter.formatMinutes(-5))
    }

    @Test
    fun plusAndCompactLabels() {
        assertEquals("+1 hour", DurationFormatter.plusMinutes(60))
        assertEquals("+1 hr 30 min", DurationFormatter.plusMinutes(90))
        assertEquals("+2 hours", DurationFormatter.plusMinutes(120))
        assertEquals("+1 hr", DurationFormatter.compactPlus(60))
        assertEquals("+1 hr 30 min", DurationFormatter.compactPlus(90))
        assertEquals("+30 min", DurationFormatter.compactPlus(30))
    }

    @Test
    fun noteCap_limitsStoredLength() {
        val huge = "n".repeat(NoteLimits.MAX_NOTE_CHARS + 250)
        assertEquals(NoteLimits.MAX_NOTE_CHARS, NoteLimits.cap(huge).length)
        assertEquals("short", NoteLimits.cap("short"))
        assertEquals("", NoteLimits.cap(null))
    }
}
