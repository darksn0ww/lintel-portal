@file:OptIn(ExperimentalTvMaterial3Api::class)

package io.github.darksn0ww.lintel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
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
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// The Google TV style's widgets, after the ones on a Pixel phone: soft tonal colours, very round
// shapes and a scalloped clock face.

/**
 * Google Sans where the TV has it (Google's devices do); otherwise the system font. Each weight is
 * named: a family made from one typeface would draw everything at that one weight.
 */
val GoogleSans = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
        .map { Font(DeviceFontFamilyName("google-sans"), weight = it) },
)

/** How tall these widgets are. */
val PixelH = 128.dp

// The widgets' colours. An icon pack that themes widgets swaps them for its own: its ink for the
// pale words and chips, and a contrasting colour for the words on those chips.
private val Blue: Color @Composable get() = widgetSkin()?.ink ?: Color(0xFFA8C7FA)
private val BlueDeep: Color @Composable get() = widgetSkin()?.let { it.ring ?: it.ink } ?: Color(0xFF0B57D0)
private val Ink: Color @Composable get() = widgetSkin()?.let { if (it.ink.luminance() > 0.5f) Color(0xFF1C1C1C) else Color.White } ?: Color(0xFF062E6F)
private val Pale: Color @Composable get() = widgetSkin()?.ink ?: Color(0xFFD3E3FD)
private val Sky = Color(0xFF284777)
private val SkyPill: Color @Composable get() = widgetSkin()?.ink?.copy(alpha = 0.18f) ?: Color(0xFF3B5C92)
private val Surface1 = Color(0xFF1E1F23)
private val Soft: Color @Composable get() = widgetSkin()?.ink?.copy(alpha = 0.75f) ?: Color(0xFFC4C7C5)
private val CardShapeP = RoundedCornerShape(28.dp)

private val MonthName = DateTimeFormatter.ofPattern("MMMM")
private val DayShort = DateTimeFormatter.ofPattern("EEE")

/** A circle with twelve soft scallops, Pixel's "cookie". */
private val Cookie = GenericShape { size, _ ->
    val steps = 240
    val radius = minOf(size.width, size.height) / 2
    for (i in 0..steps) {
        val angle = 2 * PI * i / steps
        val r = radius * (0.955f + 0.045f * cos(12 * angle).toFloat())
        val x = size.width / 2 + r * cos(angle).toFloat()
        val y = size.height / 2 + r * sin(angle).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
private fun PixelCard(
    onClick: (() -> Unit)?, modifier: Modifier, color: Color, shape: Shape = CardShapeP, ring: Color = Color.White,
    content: @Composable BoxScope.() -> Unit,
) {
    val skin = widgetSkin()
    val dressed = if (shape == Cookie) shape else skin?.shape ?: shape // the clock keeps its scalloped face
    Surface(
        onClick = onClick ?: {},
        modifier = if (skin != null) modifier.packShadow(skin.shadow, skin.glow, dressed) else modifier,
        shape = ClickableSurfaceDefaults.shape(dressed),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (skin != null) Color.Transparent else color,
            focusedContainerColor = if (skin != null) Color.Transparent else color,
            contentColor = Color.White, focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (skin?.ring != null) Border(BorderStroke(skin.ringWidth, skin.ring), shape = dressed) else Border.None,
            focusedBorder = Border(BorderStroke(3.dp, ring), shape = dressed),
        ),
    ) {
        if (skin == null) Box(Modifier.fillMaxSize(), content = content)
        else CompositionLocalProvider(LocalInk provides skin.ink) {
            Box(Modifier.fillMaxSize().clip(dressed).background(skin.fill), content = content)
        }
    }
}

@Composable
private fun minuteNow() = produceState(LocalDateTime.now().withSecond(0).withNano(0)) {
    while (true) {
        value = LocalDateTime.now().withSecond(0).withNano(0)
        delay(2_000)
    }
}

/** An analogue clock on a scalloped face, with the date. Select it for the screensaver. */
@Composable
fun PixelClock(modifier: Modifier, onClick: () -> Unit) {
    val now by minuteNow()
    // Blue round the pale face: a white ring would hardly show.
    val hourHand = if (widgetSkin() != null) Pale else Ink // on a pack's own colour, the pale one shows
    val minuteHand = BlueDeep
    val pale = Pale
    PixelCard(onClick, modifier, Pale, Cookie, ring = BlueDeep) {
        Canvas(Modifier.fillMaxSize()) {
            val centre = Offset(size.width / 2, size.height / 2)
            val radius = size.minDimension / 2
            fun hand(turn: Float, length: Float, width: Float, color: Color) {
                val a = 2 * PI * turn - PI / 2
                val end = Offset(centre.x + radius * length * cos(a).toFloat(), centre.y + radius * length * sin(a).toFloat())
                drawLine(color, centre, end, width.dp.toPx(), StrokeCap.Round)
            }
            hand((now.hour % 12 + now.minute / 60f) / 12f, 0.44f, 9f, hourHand)
            hand(now.minute / 60f, 0.68f, 6f, minuteHand)
            drawCircle(pale, 3.dp.toPx(), centre)
        }
        Txt(
            "${now.format(DayShort)} ${now.dayOfMonth}", 12.sp, FontWeight.Bold,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).background(Blue, CircleShape).padding(8.dp, 2.dp),
            color = Ink, shadow = false,
        )
    }
}

/** The temperature large, then the next days as capsules. */
@Composable
fun PixelWeather(w: Weather?, place: String, onClick: () -> Unit, modifier: Modifier) {
    PixelCard(onClick, modifier, Sky) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(w?.let { "${it.temp}°" } ?: "--°", 30.sp, FontWeight.Medium, color = Pale, lineHeight = 36.sp, shadow = false)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Txt(place.ifBlank { "Weather" }, 12.sp, FontWeight.Medium, color = Pale, maxLines = 1, shadow = false)
                    w?.let {
                        Txt("${weatherLabel(it.code)} · H ${it.hi}° L ${it.lo}°", 12.sp, color = Blue, maxLines = 1, shadow = false)
                    }
                }
                w?.let { WIcon(it.code, it.isDay, 26.dp) }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                w?.days?.take(5)?.forEachIndexed { i, d ->
                    val today = i == 0
                    val text = if (today) Ink else Pale
                    Column(
                        Modifier.width(42.dp).background(if (today) Blue else SkyPill, RoundedCornerShape(21.dp)).padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Txt("${d.hi}°", 12.sp, FontWeight.Bold, color = text, shadow = false)
                        Spacer(Modifier.height(2.dp))
                        WIcon(d.code, true, 15.dp)
                        Spacer(Modifier.height(2.dp))
                        Txt(if (today) "Now" else d.date.format(DayShort), 12.sp, FontWeight.Medium, color = text, shadow = false)
                    }
                }
            }
        }
    }
}

/** What's coming up as rounded chips in each calendar's colour, or the month when there are no calendars. */
@Composable
fun PixelCalendar(events: List<CalEvent>, hasCalendars: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val now by minuteNow()
    val today = now.toLocalDate()
    PixelCard(onClick, modifier, Surface1) {
        Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt(today.format(DayShort), 14.sp, FontWeight.Medium, color = Blue, shadow = false)
                Spacer(Modifier.height(3.dp))
                Box(Modifier.size(44.dp).background(Blue, CircleShape), contentAlignment = Alignment.Center) {
                    Txt("${today.dayOfMonth}", 20.sp, FontWeight.Medium, color = Ink, shadow = false)
                }
                Spacer(Modifier.height(3.dp))
                Txt(today.format(MonthName), 12.sp, color = Soft, maxLines = 1, shadow = false)
            }
            Spacer(Modifier.width(12.dp))
            if (hasCalendars) Agenda(events, Modifier.weight(1f))
            else MonthGrid(today, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** The alternate calendar, in the pill style; only while its schedule and location allow. It opens the calendar. */
@Composable
fun PixelAlt(name: String, events: List<CalEvent>, onClick: () -> Unit, modifier: Modifier) {
    PixelCard(onClick, modifier, Surface1) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Txt(name, 14.sp, FontWeight.Medium, color = Blue, maxLines = 1, shadow = false)
            Spacer(Modifier.height(6.dp))
            if (events.none { it.end.isAfter(ZonedDateTime.now()) }) Txt("Nothing coming up", 13.sp, color = Soft, shadow = false)
            else Agenda(events, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Agenda(events: List<CalEvent>, modifier: Modifier) {
    val now = ZonedDateTime.now()
    val next = events.filter { it.end.isAfter(now) }.take(3)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (next.isEmpty()) Txt("Nothing coming up", 13.sp, color = Soft, shadow = false)
        next.forEach { e ->
            val color = Color(e.color)
            Row(
                Modifier.fillMaxWidth().weight(1f, fill = false).background(color.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(color, CircleShape))
                Spacer(Modifier.width(8.dp))
                Column {
                    Txt(e.title, 12.sp, FontWeight.Medium, maxLines = 1, shadow = false)
                    Txt(eventTime(e, now), 12.sp, color = Soft, maxLines = 1, shadow = false)
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(today: LocalDate, modifier: Modifier) {
    val first = today.withDayOfMonth(1)
    val cells = List(first.dayOfWeek.value - 1) { 0 } + (1..today.lengthOfMonth()).toList()
    Column(modifier, verticalArrangement = Arrangement.SpaceBetween) {
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (i in 0 until 7) {
                    val day = week.getOrNull(i) ?: 0
                    Box(
                        Modifier.size(17.dp).then(if (day == today.dayOfMonth) Modifier.background(Blue, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (day > 0) Txt("$day", 12.sp, color = if (day == today.dayOfMonth) Ink else Soft, shadow = false)
                    }
                }
            }
        }
    }
}

/** Heating in the same style, warmer while it is on. [onClick] opens the controls, or links tado. */
@Composable
fun PixelHeating(state: HeatingState?, onClick: (() -> Unit)?, modifier: Modifier) {
    val h = (state as? HeatingState.Reading)?.heating
    val warm = h?.active == true
    PixelCard(onClick, modifier, if (warm) Color(0xFF5B3A1E) else Color(0xFF233A36)) {
        val accent = if (warm) Color(0xFFFFB77C) else Color(0xFF9FD8CB)
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            when {
                state is HeatingState.Linking -> {
                    Txt("login.tado.com/oauth2/device", 12.sp, color = accent, shadow = false)
                    Spacer(Modifier.height(10.dp))
                    Txt(state.code, 20.sp, FontWeight.Bold, maxLines = 1, shadow = false)
                }
                state is HeatingState.NotLinked -> Txt("Link tado", 18.sp, FontWeight.Medium, color = accent, shadow = false)
                h == null -> Txt(if (state == null) "Smart home" else "Heating", 18.sp, FontWeight.Medium, color = accent, shadow = false)
                else -> {
                    Txt(h.zone, 12.sp, FontWeight.Medium, color = accent, maxLines = 1, shadow = false)
                    Txt(h.current?.let { deg(it) } ?: "--°", 30.sp, FontWeight.Medium, lineHeight = 34.sp, shadow = false)
                    Spacer(Modifier.weight(1f))
                    val doing = when {
                        h.auto -> "Auto"
                        h.target == null -> "Off"
                        h.active -> "Heating to ${deg(h.target)}"
                        h.cooling -> "Cooling"
                        else -> "Set to ${deg(h.target)}"
                    }
                    Txt(doing, 12.sp, FontWeight.Medium, Modifier.background(Color(0x33FFFFFF), CircleShape).padding(8.dp, 2.dp), maxLines = 1, shadow = false)
                    h.humidity?.let {
                        Spacer(Modifier.height(3.dp))
                        Txt("${it.roundToInt()}% humidity", 12.sp, color = accent, shadow = false)
                    }
                }
            }
        }
    }
}
