package io.github.darksn0ww.lintel

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
 * What the screen shows when nothing has been touched for a while and no music is playing: the time
 * large, then the weather, what is coming up and how the home is, all dimmed over the wallpaper.
 * Everything moves a little each minute, so nothing sits on the same pixels for hours.
 */
@Composable
fun AmbientScreen(
    weather: Weather?, place: String, events: List<CalEvent>, status: List<Pair<String, String>>,
    alt: List<CalEvent>?, altName: String, // the alternate calendar, only while its schedule and location allow
    playing: NowPlaying?, // music in the background, if any
    onWeather: () -> Unit, onCalendar: () -> Unit, onPlaying: (NowPlaying) -> Unit, // these open what was touched
    onWake: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    // The newest of each: the gesture handlers below are set up once and would otherwise keep the first.
    val wake by rememberUpdatedState(onWake)
    val openWeather by rememberUpdatedState(onWeather)
    val openCalendar by rememberUpdatedState(onCalendar)
    val openPlaying by rememberUpdatedState(onPlaying)
    val latest by rememberUpdatedState(playing)
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            val t = LocalDateTime.now()
            value = t.withSecond(0).withNano(0)
            delay(1000L - t.nano / 1_000_000)
        }
    }
    val shiftX = ((now.minute % 5) - 2) * 6
    val shiftY = ((now.minute / 5 % 3) - 1) * 6
    val google = LocalGoogle.current
    val card = RoundedCornerShape(if (google) 28.dp else 20.dp)
    val soft = Color(0x1AFFFFFF)

    Box(
        Modifier
            .fillMaxSize()
            // Over the wallpaper, dark enough that it is a night light and not a lamp.
            .background(Color(0xD9000000))
            .onPreviewKeyEvent { e ->
                // Play, pause, skip and volume work without waking it, as on the music screen.
                if (e.key.nativeKeyCode in PLAYBACK_KEYS) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyUp) wake()
                true
            }
            .pointerInput(Unit) { detectTapGestures { wake() } }
            .focusRequester(focus)
            .focusable()
            .offset(shiftX.dp, shiftY.dp)
            .padding(horizontal = 64.dp, vertical = 48.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart).width(480.dp)) {
            Txt("${now.format(WeekdayFmt)} ${now.format(DayMonthFmt)}", 22.sp, FontWeight.Medium, alpha = 0.6f, shadow = false)
            Row(verticalAlignment = Alignment.Bottom) {
                Txt(now.format(ClockDigits), 120.sp, FontWeight.Medium, alpha = 0.85f, lineHeight = 124.sp, maxLines = 1, shadow = false)
                if (twelveHour) Txt(" ${amPm(now)}", 28.sp, FontWeight.Medium, alpha = 0.55f, shadow = false)
            }
            weather?.let { w ->
              Column(Modifier.pointerInput(Unit) { detectTapGestures { openWeather() } }) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(end = 12.dp)) { WIcon(w.code, w.isDay, 30.dp) }
                    Txt("${w.temp}°  ${weatherLabel(w.code)}", 24.sp, FontWeight.Medium, alpha = 0.7f, shadow = false)
                }
                Txt(
                    listOfNotNull(
                        place.takeIf { it.isNotBlank() }, "H ${w.hi}°  L ${w.lo}°",
                        w.days.firstOrNull()?.takeIf { it.sunrise != null && it.sunset != null }
                            ?.let { "Sunrise ${it.sunrise!!.format(HHmm)}  Sunset ${it.sunset!!.format(HHmm)}" },
                    ).joinToString("   ·   "),
                    15.sp, alpha = 0.55f, maxLines = 1, modifier = Modifier.padding(top = 4.dp), shadow = false,
                )
                // The days ahead, small and quiet.
                Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    w.days.drop(1).take(5).forEach { d ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Txt(d.date.format(DowFmt), 13.sp, FontWeight.Medium, alpha = 0.55f, shadow = false)
                            Box(Modifier.padding(vertical = 4.dp)) { WIcon(d.code, true, 22.dp) }
                            Txt("${d.hi}° ${d.lo}°", 13.sp, alpha = 0.5f, maxLines = 1, shadow = false)
                        }
                    }
                }
              }
            }
        }
        Column(Modifier.align(Alignment.CenterEnd).width(300.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val zoned = ZonedDateTime.now()
            // Everything over the next three days, yours and, while you are at the chosen location, its.
            val all = agenda(events, alt, zoned)
            val room = if (playing != null) 3 else 6
            val next = all.take(room)
            playing?.let { p ->
                Column(Modifier.fillMaxWidth().background(soft, card).padding(14.dp, 14.dp, 14.dp, 8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures { latest?.let(openPlaying) } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val art = remember(p.art) { p.art?.asImageBitmap() }
                        if (art != null) Image(
                            art, null, Modifier.size(80.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop,
                            alpha = 0.85f,
                        )
                        Column(Modifier.padding(start = if (art != null) 12.dp else 4.dp)) {
                            Txt("Now playing", 12.sp, FontWeight.SemiBold, alpha = 0.55f, shadow = false)
                            Txt(p.title, 16.sp, FontWeight.Medium, alpha = 0.85f, maxLines = 2, shadow = false)
                            if (p.subtitle.isNotBlank()) Txt(p.subtitle, 13.sp, alpha = 0.6f, maxLines = 1, shadow = false)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    NowPlayingScrubber(p, Modifier.fillMaxWidth())
                    // Controls that leave the screensaver as it is; the symbols follow the look, as on the home screen.
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        AmbientControl(if (google) Icons.Rounded.SkipPrevious else Icons.Rounded.FastRewind, "Previous") {
                            runCatching { p.controller.transportControls.skipToPrevious() }
                        }
                        AmbientControl(if (p.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (p.playing) "Pause" else "Play") {
                            runCatching { with(p.controller.transportControls) { if (p.playing) pause() else play() } }
                        }
                        AmbientControl(if (google) Icons.Rounded.SkipNext else Icons.Rounded.FastForward, "Next") {
                            runCatching { p.controller.transportControls.skipToNext() }
                        }
                    }
                }
            }
            if (next.isNotEmpty()) Column(
                Modifier.fillMaxWidth().background(soft, card).pointerInput(Unit) { detectTapGestures { openCalendar() } }
                    .padding(16.dp, 12.dp),
            ) {
                Txt("Up next", 12.sp, FontWeight.SemiBold, alpha = 0.55f, shadow = false)
                next.forEach { (e, isAlt) ->
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Box(Modifier.padding(top = 5.dp, end = 10.dp).width(8.dp).height(8.dp).background(Color(e.color), RoundedCornerShape(4.dp)))
                        Column {
                            Txt(e.title, 15.sp, FontWeight.Medium, alpha = 0.75f, maxLines = 1, shadow = false)
                            Txt(
                                eventTime(e, zoned) + if (isAlt && altName.isNotBlank()) "  ·  $altName" else "",
                                13.sp, alpha = 0.55f, maxLines = 1, shadow = false,
                            )
                        }
                    }
                }
                if (all.size > next.size) {
                    Spacer(Modifier.height(8.dp))
                    Txt("+${all.size - next.size} more", 13.sp, alpha = 0.55f, shadow = false)
                }
            }
            if (status.isNotEmpty()) Column(Modifier.fillMaxWidth().background(soft, card).padding(16.dp, 12.dp)) {
                Txt("At home", 12.sp, FontWeight.SemiBold, alpha = 0.55f, shadow = false)
                status.forEach { (label, value) ->
                    Spacer(Modifier.height(8.dp))
                    Txt(label, 13.sp, alpha = 0.55f, maxLines = 1, shadow = false)
                    Txt(value, 16.sp, FontWeight.Medium, alpha = 0.7f, maxLines = 1, shadow = false)
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focus.requestFocus() }
    }
}

@Composable
private fun AmbientControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onTap: () -> Unit) {
    // The newest action: play turns into pause once the music starts, without a new pointer handler.
    val tap by rememberUpdatedState(onTap)
    Box(
        Modifier.size(64.dp, 48.dp).semantics(mergeDescendants = true) { role = Role.Button }.pointerInput(Unit) { detectTapGestures { tap() } },
        contentAlignment = Alignment.Center,
    ) {
        Image(icon, label, Modifier.size(32.dp), colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.75f)))
    }
}
