package io.github.darksn0ww.lintel

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import android.util.Log
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.LocalDateTime

/** How long without the remote before the dim screen takes over, while something plays. */
const val MUSIC_SCREEN_AFTER = 2 * 60_000L

/** Keys that control playback or sound, which should work without waking the screen. */
private val PLAYBACK_KEYS = setOf(
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
    KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_STOP,
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND,
    KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
)

/**
 * What was ticked for the music screen. `true` (as the first version saved it) means everything,
 * including lights and plugs added later.
 */
fun statusChoices(config: JSONObject): List<String> {
    val list = config.optJSONArray("musicScreenStatus")
        ?: return if (config.optBoolean("musicScreenStatus")) listOf(ALL_STATUS) else emptyList()
    return (0 until list.length()).map { list.optString(it) }.filter { it.isNotBlank() }
}

const val ALL_STATUS = "all"

/** One short line for each thing ticked. Anything not set up, or not answering, is left out. */
fun statusLines(chosen: List<String>, heating: Heating?, home: PanelState?): List<Pair<String, String>> {
    fun wanted(key: String) = ALL_STATUS in chosen || key in chosen
    val lines = mutableListOf<Pair<String, String>>()
    heating?.takeIf { wanted("heating") }?.let { h ->
        val doing = when {
            h.auto -> "Auto"
            h.target == null -> "Off"
            h.active -> "Heating to ${deg(h.target)}"
            h.cooling -> "Cooling to ${deg(h.upperTarget ?: h.target)}"
            else -> "Set to ${deg(h.target)}"
        }
        lines += h.zone to listOfNotNull(h.current?.let { deg(it) }, doing).joinToString(" · ")
    }
    home?.vacuum?.takeIf { wanted("vacuum") }?.let { v ->
        val state = v.state.replace('_', ' ').replaceFirstChar { it.uppercase() }
        lines += "Vacuum" to listOfNotNull(state, v.battery?.let { "$it%" }).joinToString(" · ")
    }
    home?.devices.orEmpty().filter { wanted(it.device.entity) }.forEach { d ->
        d.on?.let { lines += d.device.name to if (it) "On" else "Off" }
    }
    return lines
}

/**
 * The dashboard's own screensaver for music: dim album art, clock, date and weather. Google's
 * screensaver costs a small TV so much memory that Android can close the music app to make room.
 */
@Composable
fun MusicScreen(track: NowPlaying, weather: Weather?, place: String, status: List<Pair<String, String>>, onWake: () -> Unit) {
    val focus = remember { FocusRequester() }
    val wakeNow by rememberUpdatedState(onWake) // the tap handler below is set up once
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            val t = LocalDateTime.now()
            value = t.withSecond(0).withNano(0)
            delay(1000L - t.nano / 1_000_000)
        }
    }
    // Everything moves a little each minute, so nothing sits on the same pixels for hours.
    val shiftX = ((now.minute % 5) - 2) * 6
    val shiftY = ((now.minute / 5 % 3) - 1) * 6

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e ->
                if (e.key.nativeKeyCode in PLAYBACK_KEYS) return@onPreviewKeyEvent false
                // The whole press is used up, so waking never also selects something.
                if (e.type == KeyEventType.KeyUp) onWake()
                true
            }
            .pointerInput(Unit) { detectTapGestures { wakeNow() } } // a touch wakes it too
            .focusRequester(focus)
            .focusable()
            .offset(shiftX.dp, shiftY.dp)
            .padding(64.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart).width(320.dp)) {
            val art = remember(track.art) { track.art?.asImageBitmap() }
            Box(
                Modifier.size(300.dp).clip(RoundedCornerShape(if (LocalGoogle.current) 40.dp else 22.dp)).background(Color(0xFF141416)).alpha(0.6f),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
                else Image(Icons.Filled.MusicNote, null, Modifier.size(96.dp), colorFilter = ColorFilter.tint(Color.White))
                // Drawn over the small one once it arrives; if it can't be loaded, the small one stays.
                if (track.artUri.isNotEmpty()) {
                    AsyncImage(
                        track.artUri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High,
                        onSuccess = { Log.i("DashboardArt", "cover loaded at ${it.result.drawable.intrinsicWidth}px") },
                        onError = { Log.i("DashboardArt", "cover didn't load; showing the small one") },
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Txt(track.title, 20.sp, if (LocalGoogle.current) FontWeight.Medium else FontWeight.SemiBold, alpha = 0.65f, maxLines = 1, shadow = false)
            Txt(
                listOfNotNull(track.subtitle.ifEmpty { null }, if (track.playing) null else "Paused").joinToString(" · "),
                15.sp, alpha = 0.55f, maxLines = 1, shadow = false,
            )
        }
        Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
            val google = LocalGoogle.current
            status.forEach { (label, value) ->
                // The Google look: dim tonal chips. Kept faint, as nothing here should be bright.
                Column(
                    if (google) Modifier.background(Color(0xFF14161A), RoundedCornerShape(20.dp)).padding(14.dp, 6.dp) else Modifier,
                    horizontalAlignment = Alignment.End,
                ) {
                    Txt(if (google) label else label.uppercase(), 12.sp, FontWeight.SemiBold, alpha = 0.55f, maxLines = 1, shadow = false)
                    Txt(value, 17.sp, FontWeight.Medium, alpha = 0.55f, maxLines = 1, shadow = false)
                }
                Spacer(Modifier.height(if (google) 8.dp else 10.dp))
            }
        }
        Column(Modifier.align(Alignment.BottomEnd), horizontalAlignment = Alignment.End) {
            weather?.let { w ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.alpha(0.55f)) { WIcon(w.code, w.isDay, 26.dp) }
                    Spacer(Modifier.width(10.dp))
                    Txt("${w.temp}°  ${weatherLabel(w.code)}", 20.sp, FontWeight.Medium, alpha = 0.55f, shadow = false)
                }
                if (place.isNotBlank()) Txt(place, 13.sp, alpha = 0.55f, maxLines = 1, shadow = false)
                Spacer(Modifier.height(10.dp))
            }
            Txt("${now.format(WeekdayFmt)} ${now.format(DayMonthFmt)}", 18.sp, FontWeight.Medium, alpha = 0.55f, shadow = false)
            Row(verticalAlignment = Alignment.Bottom) {
                // The Google look: a lighter clock in a pale tint, as on a Pixel's lock screen. The tint
                // is no brighter than the white it replaces.
                val google = LocalGoogle.current
                Txt(
                    now.format(ClockDigits), 88.sp, if (google) FontWeight.Normal else FontWeight.Medium, alpha = 0.7f,
                    color = if (google) Tone.Accent else Color.White, lineHeight = 96.sp, maxLines = 1, shadow = false,
                )
                if (twelveHour) Txt(" ${amPm(now)}", 24.sp, FontWeight.Medium, alpha = 0.5f, shadow = false)
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focus.requestFocus() }
    }
}
