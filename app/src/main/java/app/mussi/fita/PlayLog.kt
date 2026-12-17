package app.mussi.fita

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * When each game was played, ported from D-Slot (PlaySessions): the game's
 * id with each session's start and end in wall-clock time, the newest
 * [MAX] kept in sessions.json. The Stats page draws a game's last seven
 * days from it, and Screenshots finds the pictures taken while it played.
 */
object PlayLog {
    const val FILE = "sessions.json"
    const val MAX = 3000
    /** A screenshot this soon after a session ended is still that game's. */
    const val GRACE_MS = 60_000L

    data class Session(val game:String, val start:Long, val end:Long)

    private val lock = Any()

    fun decode(text:String):List<Session> = try {
        val array = JSONArray(text)
        (0 until array.length()).mapNotNull { i ->
            array.optJSONObject(i)?.let { Session(it.optString("g"), it.optLong("s"), it.optLong("e")) }
                ?.takeIf { it.game.isNotBlank() && it.end >= it.start }
        }
    } catch(_:Exception) { emptyList() }

    fun encode(sessions:List<Session>):String = JSONArray().apply {
        sessions.forEach { put(JSONObject().put("g", it.game).put("s", it.start).put("e", it.end)) }
    }.toString()

    fun all(dir:File):List<Session> = synchronized(lock) {
        val file = File(dir, FILE)
        if(file.isFile) decode(file.readText()) else emptyList()
    }

    fun add(dir:File, session:Session) = synchronized(lock) {
        val file = File(dir, FILE)
        val next = ((if(file.isFile) decode(file.readText()) else emptyList()) + session).takeLast(MAX)
        val temp = File(dir, "$FILE.tmp")
        temp.writeText(encode(next))
        if(!temp.renameTo(file)) { file.writeText(encode(next)); temp.delete() }
    }

    /** The game a picture taken at [at] belongs to, or null. */
    fun gameAt(sessions:List<Session>, at:Long):String? =
        sessions.lastOrNull { at >= it.start && at <= it.end + GRACE_MS }?.game

    /** Milliseconds of [game] played on each of the seven days ending
     *  [today], oldest first; a session over midnight split between days. */
    fun week(sessions:List<Session>, game:String, today:LocalDate, zone:ZoneId):LongArray {
        val days = LongArray(7)
        val first = today.minusDays(6)
        for(s in sessions) {
            if(s.game != game) continue
            var day = Instant.ofEpochMilli(s.start).atZone(zone).toLocalDate()
            var from = s.start
            while(from < s.end) {
                val nextDay = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val to = minOf(s.end, nextDay)
                val slot = (day.toEpochDay() - first.toEpochDay()).toInt()
                if(slot in 0..6) days[slot] += to - from
                from = to
                day = day.plusDays(1)
            }
        }
        return days
    }
}
