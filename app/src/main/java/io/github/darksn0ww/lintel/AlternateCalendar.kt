package io.github.darksn0ww.lintel

import java.time.ZonedDateTime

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
