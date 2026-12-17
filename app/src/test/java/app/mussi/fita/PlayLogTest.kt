package app.mussi.fita

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PlayLogTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(date:String, hour:Int, minute:Int = 0) =
        LocalDate.parse(date).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test fun aWeekOfPlaySplitsAtMidnight() {
        val sessions = listOf(
            PlayLog.Session("gba:Golden Sun", at("2026-12-16", 23), at("2026-12-17", 1)),
            PlayLog.Session("gba:Golden Sun", at("2026-12-11", 10), at("2026-12-11", 10, 30)),
            PlayLog.Session("gba:Golden Sun", at("2026-12-01", 10), at("2026-12-01", 11)),
            PlayLog.Session("snes:Orbit", at("2026-12-17", 9), at("2026-12-17", 10)))
        val hour = 3_600_000L
        assertArrayEquals(longArrayOf(hour / 2, 0, 0, 0, 0, hour, hour),
            PlayLog.week(sessions, "gba:Golden Sun", LocalDate.parse("2026-12-17"), zone))
        assertEquals("snes:Orbit", PlayLog.gameAt(sessions, at("2026-12-17", 9, 30)))
        assertNull(PlayLog.gameAt(sessions, at("2026-12-17", 12)))
        assertEquals(sessions, PlayLog.decode(PlayLog.encode(sessions)))
    }
}
