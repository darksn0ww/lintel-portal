package io.github.darksn0ww.lintel

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * When the second calendar's tile may show: on the [days] listed, from [from] until [to] (which, if earlier
 * than [from], is after midnight, still counting as the day it started).
 */
data class Schedule(val days: Set<DayOfWeek>, val from: LocalTime, val to: LocalTime) {
    fun active(now: LocalDateTime): Boolean {
        val t = now.toLocalTime()
        return when {
            from < to -> now.dayOfWeek in days && t >= from && t < to
            else -> (now.dayOfWeek in days && t >= from) || (now.dayOfWeek.minus(1) in days && t < to)
        }
    }

    fun toJson(): JSONObject = JSONObject().put("days", JSONArray(days.sorted().map { it.name.take(3).lowercase() }))
        .put("from", from.toString()).put("to", to.toString())

    companion object {
        /** Null unless there is at least one day and a start that differs from the end. */
        fun from(j: JSONObject?): Schedule? {
            val days = j?.optJSONArray("days").let { a -> a?.let { (0 until it.length()).map { i -> it.optString(i) } }.orEmpty() }.mapNotNull { d -> DayOfWeek.values().firstOrNull { it.name.take(3).equals(d.trim().take(3), true) } }.toSet()
            val from = runCatching { LocalTime.parse(j?.optString("from")) }.getOrNull()
            val to = runCatching { LocalTime.parse(j?.optString("to")) }.getOrNull()
            return if (days.isEmpty() || from == null || to == null || from == to) null else Schedule(days, from, to)
        }
    }
}

/**
 * The second calendar's tile. It shows [schedule] allowing (null: always) and, if [entity] (a person, or a
 * switch) is given, only while that says you are at home, or wherever it tracks.
 */
data class AlternateCalendar(val name: String, val calendars: List<String>, val entity: String = "", val schedule: Schedule? = null)

/**
 * The tile from its settings, or null when it is off or can't show: no calendars, a schedule with no days
 * or hours, or (as before there was a schedule) no location entity.
 */
fun alternateFrom(w: JSONObject): AlternateCalendar? {
    val mode = w.optString("mode").takeIf { it in listOf("off", "always", "schedule") }.orEmpty()
    if (mode == "off") return null
    val calendars = w.optJSONArray("calendars")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
    val entity = w.optString("entity")
    val scheduled = mode == "schedule" || (mode.isEmpty() && w.has("schedule"))
    val schedule = if (scheduled) Schedule.from(w.optJSONObject("schedule")) ?: return null else null
    // "Always" with nothing to go by is a mistake in a file written before modes; with a mode chosen it is fine.
    if (mode.isEmpty() && schedule == null && entity.isBlank()) return null
    return AlternateCalendar(w.optString("name").ifBlank { "Other" }, calendars, entity, schedule).takeIf { calendars.isNotEmpty() }
}

/**
 * Whether the alternate calendar may show, from readings of its Home Assistant entity. Only "home" (a
 * person) or "on" (a switch) counts as home. Anything else, including no answer at all, is believed
 * once there has been no "home" reading for [grace]: a stray reading from a phone's location doesn't
 * make the calendar come and go, but nor does it stay up for long when Home Assistant can't be asked
 * or the screen has been asleep.
 */
class Presence(private val grace: Long = 3 * 60_000L) {
    private var lastHome: Long? = null

    /** [state] is the entity's state, or null if it couldn't be read; [now] is elapsed real time. */
    fun update(state: String?, now: Long): Boolean {
        if (state == "home" || state == "on") lastHome = now
        return home(now)
    }

    /** As of [now], with no new reading. */
    fun home(now: Long): Boolean {
        val seen = lastHome ?: return false
        if (now - seen < grace && now >= seen) return true
        lastHome = null
        return false
    }
}

/**
 * The dimmed screen's "Up next": what hasn't ended yet and starts within [days] days (today
 * counts as the first), yours and, while you are at the chosen location, its, in order. True marks an event from the alternate calendar.
 */
fun agenda(events: List<CalEvent>, alt: List<CalEvent>?, now: ZonedDateTime, days: Long = 3): List<Pair<CalEvent, Boolean>> {
    val until = now.toLocalDate().plusDays(days).atStartOfDay(now.zone)
    return (events.map { it to false } + alt.orEmpty().map { it to true })
        .filter { (e, _) -> e.end.isAfter(now) && e.start.isBefore(until) }
        .sortedWith(compareBy<Pair<CalEvent, Boolean>>({ it.first.start }, { !it.first.allDay }))
}
