package io.github.darksn0ww.lintel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// How dates, times and temperatures are written, in one place.

private fun pattern(p: String) = DateTimeFormatter.ofPattern(p, Locale.UK)

/** 12-hour clock if chosen in the settings. Compose state, so what's on screen follows a change. */
internal var twelveHour by mutableStateOf(false)

private val Hours24 = pattern("HH:mm")
private val Hours12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val Digits12 = pattern("h:mm")
private val Half = DateTimeFormatter.ofPattern("a", Locale.US)

/** A time of day as chosen: "15:45" or "3:45 PM". */
internal val HHmm: DateTimeFormatter get() = if (twelveHour) Hours12 else Hours24

/** For the big clocks, which write AM or PM small beside the figures. */
internal val ClockDigits: DateTimeFormatter get() = if (twelveHour) Digits12 else Hours24
internal fun amPm(time: java.time.temporal.TemporalAccessor): String = if (twelveHour) Half.format(time) else ""
internal val WeekdayFmt = pattern("EEEE")
internal val DayMonthFmt = pattern("d MMMM")
internal val LongDayFmt = pattern("EEEE d MMMM")
internal val ShortDayFmt = pattern("EEE d MMM")
internal val DowFmt = pattern("EEE")
internal val MonthFmt = pattern("MMMM")
internal val MonthYearFmt = pattern("MMMM yyyy")
internal val ShortMonthFmt = pattern("MMM")

private fun zoned(millis: Long): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

internal fun clockTime(millis: Long): String = zoned(millis).format(HHmm)

/** The time of day, with the weekday once it isn't today. */
internal fun readingTime(millis: Long): String =
    if (zoned(millis).toLocalDate() == LocalDate.now()) clockTime(millis) else "${zoned(millis).format(DowFmt)} ${clockTime(millis)}"

/** A temperature, or "Off" when there is none. */
internal fun deg(t: Double?): String =
    if (t == null) "Off" else String.format(Locale.UK, "%.1f", t).removeSuffix(".0") + "°"
