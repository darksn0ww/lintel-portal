package io.github.darksn0ww.lintel

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.Image
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt


// ---------- Calendar ----------

/** Whether [e] touches [day], including all-day and multi-day events. */
fun occursOn(e: CalEvent, day: LocalDate): Boolean {
    val from = day.atStartOfDay(e.start.zone)
    val to = day.plusDays(1).atStartOfDay(e.start.zone)
    return e.start.isBefore(to) && (e.end.isAfter(from) || e.start == from)
}

/** Whole weeks covering today and the following 29 days. */
fun calendarWeeks(today: LocalDate, firstDayOfWeek: java.time.DayOfWeek): List<List<LocalDate>> {
    val start = today.minusDays(((today.dayOfWeek.value - firstDayOfWeek.value + 7) % 7).toLong())
    val last = today.plusDays(29)
    return generateSequence(start) { it.plusDays(7) }.takeWhile { !it.isAfter(last) }
        .map { week -> (0L..6L).map { week.plusDays(it) } }.toList()
}

/** Month grid with event dots on the left, the selected day's events on the right. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CalendarScreen(events: List<CalEvent>, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val today = remember { LocalDate.now() }
    val last = today.plusDays(29)
    val weeks = remember(today) { calendarWeeks(today, WeekFields.of(Locale.getDefault()).firstDayOfWeek) }
    var selected by remember { mutableStateOf(today) }
    val google = LocalGoogle.current
    val todayFocus = remember { FocusRequester() }
    val touch = LocalTouchDevice.current
    LaunchedEffect(Unit) {
        delay(80)
        // A finger needs no highlighted day: the chosen one is shaded anyway.
        if (!touch) runCatching { todayFocus.requestFocus() }
    }

    Column(Modifier.fillMaxSize().background(if (google) Tone.Screen else Color(0xFF0E0E10))) {
    // Lined up with the month below it, as on the weather screen.
    if (touch) BackBar(onClose, Modifier.padding(start = if (google) 28.dp else 40.dp))
    Row(
        Modifier.weight(1f)
            .padding(horizontal = if (google) 28.dp else 40.dp, vertical = if (google) 12.dp else 18.dp),
    ) {
        // In the Google look the month sits on a card of its own.
        val card = if (google) Modifier.fillMaxHeight().background(Tone.Card, RoundedCornerShape(28.dp)).padding(12.dp, 10.dp) else Modifier
        Column(card.width(520.dp)) {
            Txt(
                selected.format(MonthYearFmt), 24.sp, if (google) FontWeight.Normal else FontWeight.SemiBold,
                // Over the first column's numbers, not against the card's edge.
                Modifier.padding(start = if (google) 24.dp else 0.dp), shadow = false,
            )
            // It only ever looks 30 days ahead, so there is no other month to turn to.
            if (touch) Txt("The next 30 days", 12.sp, alpha = 0.55f, shadow = false, modifier = Modifier.padding(start = if (google) 24.dp else 0.dp))
            // The dots are colours only, so say whose each one is.
            val key = events.filter { it.calendar.isNotBlank() }.distinctBy { it.color }.take(4)
            if (key.size > 1) Row(
                Modifier.padding(top = 4.dp, start = if (google) 24.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                key.forEach { e ->
                    Box(Modifier.size(8.dp).background(Color(e.color), CircleShape))
                    Txt(e.calendar, 12.sp, alpha = 0.7f, maxLines = 1, modifier = Modifier.padding(start = 5.dp).widthIn(max = 110.dp), shadow = false)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row {
                weeks.first().forEach { d ->
                    Box(Modifier.width(74.dp), contentAlignment = Alignment.Center) {
                        if (google) Txt(d.format(DowFmt), 12.sp, FontWeight.Medium, color = Tone.Soft, shadow = false)
                        else Txt(d.format(DowFmt).uppercase(), 12.sp, FontWeight.SemiBold, alpha = 0.55f, shadow = false)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            weeks.forEach { week ->
                Row(Modifier.height(if (weeks.size > 5) 66.dp else 74.dp)) {  // six weeks must still fit
                    week.forEach { day ->
                        val inRange = !day.isBefore(today) && !day.isAfter(last)
                        val dots = if (inRange) events.filter { occursOn(it, day) }.map { it.color }.take(4) else emptyList()
                        val cell: @Composable () -> Unit = {
                            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    Modifier.size(30.dp).background(
                                        if (day != today) Color.Transparent else if (google) Tone.Accent else IosRed, CircleShape,
                                    ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Txt(
                                        day.dayOfMonth.toString(), 16.sp, FontWeight.SemiBold,
                                        color = if (google && day == today) Tone.OnAccent else Color.White,
                                        alpha = if (inRange) 1f else 0.4f, shadow = false,
                                    )
                                }
                                if (day.dayOfMonth == 1) Txt(day.format(ShortMonthFmt), 12.sp, FontWeight.SemiBold, alpha = 0.6f, shadow = false)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    dots.forEach { Box(Modifier.size(6.dp).background(Color(it), CircleShape)) }
                                }
                            }
                        }
                        val size = Modifier.width(74.dp).fillMaxHeight().padding(2.dp)
                        if (!inRange) {
                            Box(size) { cell() }
                        } else {
                            val shape = RoundedCornerShape(if (google) 24.dp else 12.dp)
                            Surface(
                                onClick = { selected = day },
                                modifier = (if (day == today) size.focusRequester(todayFocus) else size)
                                    .onFocusChanged { if (it.isFocused) selected = day },
                                shape = ClickableSurfaceDefaults.shape(shape),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = if (day != selected) Color.Transparent else if (google) Tone.CardHigh else Color(0xFF2C2C2E),
                                    focusedContainerColor = if (google) Color(0xFF3B4663) else Color(0xFF48484A),
                                    contentColor = Color.White, focusedContentColor = Color.White,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    focusedBorder = Border(BorderStroke(2.dp, if (google) Tone.Accent else Color.White.copy(alpha = 0.7f)), shape = shape),
                                ),
                            ) { cell() }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(if (google) 16.dp else 28.dp))
        Column(Modifier.fillMaxSize()) {
            val title = when (selected) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                else -> selected.format(LongDayFmt)
            }
            Txt(title, if (google) 24.sp else 20.sp, if (google) FontWeight.Normal else FontWeight.SemiBold, maxLines = 1, shadow = false)
            Spacer(Modifier.height(12.dp))
            val day = events.filter { occursOn(it, selected) }
            if (day.isEmpty()) {
                if (google) Txt("No events", 15.sp, color = Tone.Soft, shadow = false)
                else Txt("No events", 15.sp, FontWeight.Medium, alpha = 0.5f, shadow = false)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(day) { EventDetail(it, selected) }
            }
        }
    }
    }
}

private fun timeRange(e: CalEvent, day: LocalDate): String {
    if (e.allDay) return "All day"
    val spans = e.start.toLocalDate() != e.end.toLocalDate()
    fun at(t: ZonedDateTime) = if (t.toLocalDate() == day && !spans) t.format(HHmm) else "${t.format(DowFmt)} ${t.format(HHmm)}"
    return "${at(e.start)} – ${at(e.end)}"
}

@Composable
private fun EventDetail(e: CalEvent, day: LocalDate) =
    // The Google look fills each card with its calendar's colour, as its widget does, with a dot.
    FocusCard(
        Modifier.fillMaxWidth(), if (LocalGoogle.current) Color(e.color).copy(alpha = 0.28f) else Color(0xFF1C1C1E),
        if (LocalGoogle.current) 22.dp else 14.dp,
    ) {
        Row(Modifier.padding(12.dp)) {
            if (LocalGoogle.current) Box(Modifier.padding(top = 5.dp).size(10.dp).background(Color(e.color), CircleShape))
            else Box(Modifier.padding(top = 3.dp).width(4.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(Color(e.color)))
            Spacer(Modifier.width(10.dp))
            Column {
                val google = LocalGoogle.current
                Txt(e.title, 15.sp, if (google) FontWeight.Medium else FontWeight.SemiBold, maxLines = 2, shadow = false)
                Txt(timeRange(e, day), 12.sp, FontWeight.Medium, alpha = 0.7f, shadow = false)
                if (e.location.isNotBlank()) Txt(e.location, 12.sp, alpha = 0.7f, maxLines = 2, shadow = false)
                if (e.notes.isNotBlank()) Txt(e.notes, if (google) 12.sp else 12.sp, alpha = if (google) 0.7f else 0.55f, maxLines = 4, shadow = false)
                if (e.calendar.isNotBlank()) Txt(e.calendar, if (google) 12.sp else 12.sp, FontWeight.Medium, alpha = if (google) 0.7f else 0.6f, maxLines = 1, shadow = false)
            }
        }
    }

/** A card the remote can land on, so lists can be scrolled. */
@Composable
private fun FocusCard(modifier: Modifier, color: Color, corner: Dp, content: @Composable ColumnScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // The Google look rings the focused card, as it does the focused day.
    val ring = if (focused && LocalGoogle.current) Modifier.border(2.dp, Tone.Accent, RoundedCornerShape(corner)) else Modifier
    Column(
        modifier.clip(RoundedCornerShape(corner))
            .background(if (focused) Color.White.copy(alpha = 0.22f) else color)
            .then(ring)
            .focusable(interactionSource = source),
        content = content,
    )
}

// ---------- Weather ----------

private val Panel = Color.Black.copy(alpha = 0.32f) // dark enough for 4.5:1 text on the lightest sky

private fun compass(degrees: Int) = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[((degrees + 22) / 45) % 8]

private fun uvLabel(uv: Int) = when {
    uv <= 2 -> "Low"
    uv <= 5 -> "Moderate"
    uv <= 7 -> "High"
    uv <= 10 -> "Very high"
    else -> "Extreme"
}

data class WeatherTile(val label: String, val value: String, val note: String)

/** The six detail tiles for day [index]; today shows conditions as they are now. */
fun dayTiles(w: Weather, index: Int): List<WeatherTile> {
    val d = w.days.getOrNull(index)
    val today = index == 0
    return listOf(
        if (today) WeatherTile("FEELS LIKE", "${w.feels}°", "Now")
        else WeatherTile("FEELS LIKE", "${d?.feelsHi ?: 0}°", "Low ${d?.feelsLo ?: 0}°"),
        if (today) WeatherTile("HUMIDITY", "${w.humidity}%", "Now")
        else WeatherTile("HUMIDITY", "${d?.humidity ?: 0}%", "Average"),
        if (today) WeatherTile("WIND", "${w.wind} ${w.windUnit}", "From ${compass(w.windDirection)}")
        else WeatherTile("WIND", "${d?.wind ?: 0} ${w.windUnit}", "Up to, from ${compass(d?.windDirection ?: 0)}"),
        WeatherTile("UV INDEX", "${d?.uv ?: 0}", uvLabel(d?.uv ?: 0)),
        WeatherTile("SUNRISE", d?.sunrise?.format(HHmm) ?: "--", "Sunset ${d?.sunset?.format(HHmm) ?: "--"}"),
        WeatherTile("RAINFALL", "${((d?.rainMm ?: 0.0) * 10).roundToInt() / 10.0} mm", "${d?.rain ?: 0}% chance"),
    )
}

/**
 * The twelve slots of the hourly strip. Today: the next twelve hours. Another day: the whole of it
 * two hours at a time, each showing the higher chance of rain of its two so a shower isn't missed.
 */
fun stripHours(w: Weather, day: Int, now: LocalDateTime): List<Hour> {
    val date = w.days.getOrNull(day)?.date
    if (day == 0 || date == null) return w.hours.filter { it.time.isAfter(now.minusHours(1)) }.take(12)
    val hours = w.hours.filter { it.time.toLocalDate() == date }
    return hours.filter { it.time.hour % 2 == 0 }.map { first ->
        val next = hours.firstOrNull { it.time.hour == first.time.hour + 1 }
        first.copy(rain = maxOf(first.rain, next?.rain ?: 0))
    }
}

/** Current conditions; choose one of ten days to see its hours and details. */
@Composable
fun WeatherScreen(w: Weather, place: String, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    var chosen by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { first.requestFocus() }
    }
    val now = remember { LocalDateTime.now() }
    val hours = stripHours(w, chosen, now)
    // The Google look is Google's weather app: tonal cards with very round corners, hours in capsules.
    val google = LocalGoogle.current
    val panel = if (google) Color(0xCC1B2B47) else Panel
    val big = RoundedCornerShape(if (google) 28.dp else 16.dp)
    val backdrop = if (!google) weatherBrush(w.code, w.isDay) else Brush.verticalGradient(
        if (!w.isDay) listOf(Color(0xFF0B1020), Color(0xFF1A2744))
        else if (w.code <= 2) listOf(Color(0xFF1E4F8F), Color(0xFF3E6FA8))
        else listOf(Color(0xFF2C3647), Color(0xFF47546A)),
    )

    Column(Modifier.fillMaxSize().background(backdrop).padding(
        start = if (google) 28.dp else 40.dp, end = if (google) 28.dp else 40.dp, bottom = if (google) 8.dp else 12.dp,
        // Back sits at the same height as on the calendar screen.
        top = if (LocalTouchDevice.current) 0.dp else if (google) 8.dp else 12.dp,
    )) {
        if (LocalTouchDevice.current) BackBar(onClose)
        if (google) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("${w.temp}°", 64.sp, FontWeight.Normal, color = Color(0xFFD3E3FD), lineHeight = 70.sp, shadow = false)
            Spacer(Modifier.width(12.dp))
            WIcon(w.code, w.isDay, 48.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Txt(weatherLabel(w.code), 22.sp, FontWeight.Medium, maxLines = 1, shadow = false)
                Txt("Feels like ${w.feels}°", 14.sp, color = Tone.Accent, shadow = false)
            }
            Column(horizontalAlignment = Alignment.End) {
                Txt(place.ifBlank { "Weather" }, 18.sp, FontWeight.Medium, maxLines = 1, shadow = false)
                Txt("High ${w.hi}° · Low ${w.lo}°", 14.sp, color = Tone.Accent, shadow = false)
            }
        }
        else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(place.ifBlank { "Weather" }, 24.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
                Txt("${weatherLabel(w.code)} · H:${w.hi}° L:${w.lo}°", 15.sp, FontWeight.Medium, shadow = false)
            }
            WIcon(w.code, w.isDay, 36.dp)
            Spacer(Modifier.width(14.dp))
            Txt("${w.temp}°", 60.sp, FontWeight.Medium, lineHeight = 66.sp, shadow = false)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().clip(big).background(panel).padding(horizontal = if (google) 8.dp else 0.dp, vertical = 8.dp)) {
            hours.forEachIndexed { i, h ->
                val current = google && i == 0 && chosen == 0
                val ink = if (current) Tone.OnAccent else Color.White
                Column(
                    Modifier.weight(1f).padding(horizontal = if (google) 3.dp else 0.dp)
                        .background(
                            if (current) Tone.Accent else if (google) Color(0xFF2B4268) else Color.Transparent,
                            RoundedCornerShape(30.dp),
                        )
                        .padding(vertical = if (google) 6.dp else 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Txt(
                        if (i == 0 && chosen == 0) "Now" else h.time.format(HHmm),
                        if (google) 12.sp else 12.sp, if (google) FontWeight.Medium else FontWeight.SemiBold, color = ink, shadow = false,
                    )
                    Spacer(Modifier.height(5.dp))
                    if (current) Image(weatherIcon(h.code, h.isDay), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(ink))
                    else WIcon(h.code, h.isDay, 20.dp)
                    Spacer(Modifier.height(2.dp))
                    Txt(
                        if (h.rain >= 10) "${h.rain}%" else " ", 12.sp, FontWeight.SemiBold,
                        color = if (current) ink else Color(0xFF9AD7FF), shadow = false,
                    )
                    Txt("${h.temp}°", 15.sp, if (google) FontWeight.Medium else FontWeight.SemiBold, color = ink, shadow = false)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(460.dp).fillMaxHeight().clip(big).background(panel)
                    .padding(if (google) 14.dp else 8.dp, if (google) 12.dp else 8.dp),
            ) {
                if (google) Txt("10-day forecast", 13.sp, FontWeight.Medium, Modifier.padding(start = 8.dp), color = Tone.Accent, shadow = false)
                else Txt("10-DAY FORECAST", 12.sp, FontWeight.SemiBold, Modifier.padding(start = 6.dp, bottom = 4.dp), alpha = 0.8f, shadow = false)
                val low = w.days.minOfOrNull { it.lo } ?: 0
                val span = ((w.days.maxOfOrNull { it.hi } ?: 1) - low).coerceAtLeast(1)
                w.days.forEachIndexed { i, d ->
                    Row(
                        Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(if (google) 20.dp else 8.dp))
                            .background(
                                if (i != chosen) Color.Transparent else if (google) Color(0xFF3E5F94) else Color.White.copy(alpha = 0.10f),
                            )
                            .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                            .onFocusChanged { if (it.isFocused) chosen = i }
                            .pointerInput(Unit) { detectTapGestures { chosen = i } }
                            .focusable()
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Txt(if (i == 0) "Today" else d.date.format(DowFmt), 13.sp, if (google) FontWeight.Medium else FontWeight.SemiBold, Modifier.width(52.dp), shadow = false)
                        WIcon(d.code, true, 16.dp)
                        Txt(if (d.rain >= 10) "${d.rain}%" else "", 12.sp, FontWeight.SemiBold, Modifier.width(36.dp).padding(start = 6.dp), color = Color(0xFF9AD7FF), shadow = false)
                        Txt("${d.lo}°", 13.sp, FontWeight.Medium, Modifier.width(32.dp), alpha = 0.95f, shadow = false)
                        BoxWithConstraints(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.25f))) {
                            val from = (d.lo - low).toFloat() / span
                            val width = ((d.hi - d.lo).toFloat() / span).coerceAtLeast(0.04f)
                            Box(
                                Modifier.offset(x = maxWidth * from).width(maxWidth * width).fillMaxHeight().clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(
                                            if (google) listOf(Tone.Accent, Color(0xFFFFB77C)) else listOf(Color(0xFF64D2FF), Color(0xFFFF9F0A)),
                                        ),
                                    ),
                            )
                        }
                        Txt("${d.hi}°", 13.sp, if (google) FontWeight.Medium else FontWeight.SemiBold, Modifier.padding(start = 10.dp).width(28.dp), shadow = false)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val date = w.days.getOrNull(chosen)?.date
                Txt(
                    if (chosen == 0 || date == null) "Today" else date.format(LongDayFmt),
                    16.sp, if (google) FontWeight.Medium else FontWeight.SemiBold, maxLines = 1, shadow = false,
                )
                val tiles = dayTiles(w, chosen)
                tiles.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (label, value, note) ->
                            Column(
                                Modifier.weight(1f).fillMaxHeight().clip(big).background(panel)
                                    .padding(if (google) 18.dp else 14.dp, if (google) 6.dp else 8.dp),
                            ) {
                                if (google) Txt(
                                    // "FEELS LIKE" reads as "Feels like" here; UV keeps its capitals.
                                    label.lowercase().replaceFirstChar { it.uppercase() }.replace("Uv ", "UV "),
                                    12.sp, FontWeight.Medium, color = Tone.Accent, shadow = false,
                                ) else Txt(label, 12.sp, FontWeight.SemiBold, alpha = 0.8f, shadow = false)
                                Txt(value, if (google) 28.sp else 24.sp, if (google) FontWeight.Normal else FontWeight.Medium, maxLines = 1, shadow = false)
                                if (note.isNotEmpty()) Txt(note, 12.sp, FontWeight.Medium, alpha = 0.8f, maxLines = 1, shadow = false)
                            }
                        }
                    }
                }
            }
        }
    }
}
