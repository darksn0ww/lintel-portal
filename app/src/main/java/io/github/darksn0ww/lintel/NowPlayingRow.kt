@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package io.github.darksn0ww.lintel

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

// "Now playing", drawn like the player of a Pixel phone in the Google TV style and like an
// iPhone's otherwise. Each has a card among the widgets and a wider one for a row of its own.

private val Ink = Color(0xFF1F1F1F)

/** How far into the track playback is now, or null when the app doesn't say enough to show it. */
fun positionAt(position: Long, updated: Long, speed: Float, playing: Boolean, duration: Long, now: Long): Long? {
    if (duration <= 0 || position < 0) return null
    val moved = if (playing && updated > 0) ((now - updated) * speed).toLong() else 0
    return (position + moved).coerceIn(0, duration)
}

/** 3:07, or 1:02:09 past an hour. */
fun trackTime(ms: Long): String {
    val s = ms / 1000
    val tail = "%02d".format(s % 60)
    return if (s >= 3600) "${s / 3600}:${"%02d".format(s / 60 % 60)}:$tail" else "${s / 60}:$tail"
}

/** The position, looked at again every [every] ms while playing. */
@Composable
private fun position(now: NowPlaying, every: Long): Long? {
    var clock by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(now.playing, now.position, now.updated) {
        do {
            clock = SystemClock.elapsedRealtime()
            delay(every)
        } while (now.playing)
    }
    return positionAt(now.position, now.updated, now.speed, now.playing, now.duration, clock)
}

/** The art's average colour. */
private fun averageOf(art: Bitmap?): Color? {
    if (art == null) return null
    val c = runCatching { Bitmap.createScaledBitmap(art, 1, 1, true).getPixel(0, 0) }.getOrNull() ?: return null
    return Color(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c))
}

private fun Color.darker(by: Float) = Color(red * by, green * by, blue * by)

/** Where the remote goes between the artwork and the three controls. */
private class PlayerFocus {
    val open = FocusRequester()
    val previous = FocusRequester()
    val play = FocusRequester()
    val next = FocusRequester()

    fun openModifier() = Modifier.focusRequester(open).focusProperties { down = play }
    fun previousModifier() = Modifier.focusRequester(previous).focusProperties { up = open; right = play }
    fun playModifier() = Modifier.focusRequester(play).focusProperties { up = open; left = previous; right = next }
    fun nextModifier() = Modifier.focusRequester(next).focusProperties { up = open; left = play }
}

private fun togglePlay(now: NowPlaying) {
    runCatching { with(now.controller.transportControls) { if (now.playing) pause() else play() } }
}

private fun skipBack(now: NowPlaying) {
    runCatching { now.controller.transportControls.skipToPrevious() }
}

private fun skipOn(now: NowPlaying) {
    runCatching { now.controller.transportControls.skipToNext() }
}

/** The row used when "Now playing" isn't among the widgets. */
@Composable
fun NowPlayingRow(now: NowPlaying, onOpen: () -> Unit) {
    Column(Modifier.padding(top = 2.dp)) {
        Txt("Now playing", if (LocalGoogle.current) 15.sp else 16.sp, FontWeight.Bold, modifier = Modifier.padding(start = if (LocalGoogle.current) 48.dp else 52.dp))
        val place = Modifier.padding(horizontal = 48.dp, vertical = 12.dp).width(460.dp).height(88.dp)
        if (LocalGoogle.current) PixelPlayer(now, place, true, onOpen) else ApplePlayer(now, place, true, onOpen)
    }
}

/**
 * Among the widgets. The remote lands on "previous" when it moves onto the card; opening the app
 * is one press up from there.
 */
@Composable
fun NowPlayingCard(now: NowPlaying, modifier: Modifier, onOpen: () -> Unit) {
    if (LocalGoogle.current) PixelPlayer(now, modifier, false, onOpen) else ApplePlayer(now, modifier, false, onOpen)
}

// ---------- Google TV style ----------

@Composable
private fun PixelPlayer(now: NowPlaying, modifier: Modifier, row: Boolean, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val art = remember(now.art) { now.art?.asImageBitmap() }
    val average = remember(now.art) { averageOf(now.art) }
    val app = remember(now.pkg) {
        runCatching {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(now.pkg, 0)).toString() to
                pm.getApplicationIcon(now.pkg).toBitmap(48, 48).asImageBitmap()
        }.getOrNull()
    }
    val tint = average?.darker(0.45f)
    val pale = average?.let { lerp(it, Color.White, 0.75f) } ?: Color(0xFFA8C7FA)
    val glyph = average?.darker(0.3f) ?: Color(0xFF062E6F)
    val focus = remember { PlayerFocus() }
    var opening by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (opening) 1.06f else 1f, label = "grow")
    val skin = widgetSkin()
    val shape = skin?.shape ?: RoundedCornerShape(28.dp)
    BoxWithConstraints(
        modifier
            .graphicsLayer { scaleX = grow; scaleY = grow }
            .then(if (skin != null) Modifier.packShadow(skin.shadow, skin.glow, shape) else Modifier)
            .clip(shape)
            .background(Color(0xFF303134))
            .then(if (skin?.ring != null && !opening) Modifier.border(skin.ringWidth, skin.ring, shape) else Modifier)
            .then(if (opening) Modifier.border(3.dp, Color.White, shape) else Modifier)
            .focusProperties { enter = { focus.previous } }
            .focusGroup(),
    ) {
        val w = maxWidth
        if (art != null && tint != null) {
            Image(art, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(0f to tint.copy(alpha = 0.95f), 0.55f to tint.copy(alpha = 0.84f), 1f to tint.copy(alpha = 0.5f)),
                ),
            )
        }
        // The ring is drawn again over the picture, which would otherwise hide it.
        if (opening) Box(Modifier.matchParentSize().border(3.dp, Color.White, shape))
        val playSize = if (row) 38.dp else 44.dp
        val playX = w - 14.dp - playSize
        val playY = if (row) 8.dp else 34.dp
        val textWidth = playX - 26.dp
        if (!row && app != null) {
            Row(Modifier.offset(15.dp, 11.dp).width(textWidth), verticalAlignment = Alignment.CenterVertically) {
                Image(app.second, null, Modifier.size(16.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(6.dp))
                Txt(app.first, 12.sp, alpha = 0.85f, maxLines = 1, shadow = false)
            }
        }
        Column(Modifier.offset(16.dp, if (row) 9.dp else 37.dp).width(textWidth)) {
            Txt(now.title, 15.sp, FontWeight.Bold, maxLines = 1, shadow = false)
            Txt(now.subtitle.ifEmpty { " " }, 12.sp, alpha = 0.82f, maxLines = 1, shadow = false)
        }
        // Opening the app: an unseen button over the name; the whole card shows that it has the focus.
        Surface(
            onClick = onOpen,
            modifier = focus.openModifier().size(playX - 10.dp, if (row) 52.dp else 76.dp).onFocusChanged { opening = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent, focusedContainerColor = Color.Transparent, pressedContainerColor = Color.Transparent,
            ),
        ) {}

        // Rounded square while playing, a circle while paused, as on the phone.
        val corner by animateDpAsState(if (now.playing) 14.dp else playSize / 2, label = "corner")
        val playShape = RoundedCornerShape(corner)
        Surface(
            onClick = { togglePlay(now) },
            modifier = Modifier.offset(playX, playY).then(focus.playModifier()).size(playSize),
            shape = ClickableSurfaceDefaults.shape(playShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
            colors = ClickableSurfaceDefaults.colors(containerColor = pale, focusedContainerColor = pale, pressedContainerColor = pale),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(BorderStroke(2.dp, Color.White), inset = 3.dp, shape = playShape),
            ),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now.playing) "Pause" else "Play",
                    Modifier.size(24.dp), colorFilter = ColorFilter.tint(glyph),
                )
            }
        }

        val line = if (row) 68.dp else 103.dp
        PixelControl(Icons.Rounded.SkipPrevious, "Previous", Modifier.offset(12.dp, line - 16.dp).then(focus.previousModifier())) { skipBack(now) }
        PixelControl(Icons.Rounded.SkipNext, "Next", Modifier.offset(w - 44.dp, line - 16.dp).then(focus.nextModifier())) { skipOn(now) }
        val at = position(now, 500)
        if (at != null) {
            Squiggle(at.toFloat() / now.duration, now.playing, Modifier.offset(52.dp, line - 10.dp).size(w - 104.dp, 20.dp))
        }
    }
}

@Composable
private fun PixelControl(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier.size(32.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color(0xFFE3EEFF)),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Image(icon, label, Modifier.size(20.dp), colorFilter = ColorFilter.tint(if (focused) Ink else Color.White))
        }
    }
}

/** The Pixel's progress line: a moving wave as far as playback has got, flat while paused. */
@Composable
private fun Squiggle(fraction: Float, playing: Boolean, modifier: Modifier) {
    val height by animateFloatAsState(if (playing) 2.5f else 0f, tween(300), label = "wave")
    var shift by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        var drawn = 0L
        while (playing) {
            withFrameNanos { now ->
                // About 30 times a second is smooth enough, and easier on a slow TV.
                if (drawn == 0L) drawn = now
                else if (now - drawn >= 32_000_000L) {
                    shift = (shift + 8f * (now - drawn) / 1e9f) % 20f
                    drawn = now
                }
            }
        }
    }
    // Reading the shift only while drawing redraws the line without rebuilding anything.
    Canvas(modifier) {
        val middle = size.height / 2
        val stroke = 3.dp.toPx()
        val thumb = size.width * fraction.coerceIn(0f, 1f)
        val length = 20.dp.toPx()
        val wave = Path()
        var x = 0f
        while (true) {
            val y = middle + height.dp.toPx() * sin((x - shift.dp.toPx()) / length * 2 * PI.toFloat())
            if (x == 0f) wave.moveTo(x, y) else wave.lineTo(x, y)
            if (x >= thumb) break
            x = minOf(x + 2.dp.toPx(), thumb)
        }
        drawPath(wave, Color.White, style = Stroke(stroke, cap = StrokeCap.Round))
        val rest = thumb + 7.dp.toPx()
        if (rest < size.width) {
            drawLine(Color.White.copy(alpha = 0.32f), Offset(rest, middle), Offset(size.width, middle), stroke, StrokeCap.Round)
        }
        drawRoundRect(
            Color.White, Offset(thumb - 2.dp.toPx(), middle - 7.dp.toPx()), Size(4.dp.toPx(), 14.dp.toPx()), CornerRadius(2.dp.toPx()),
        )
    }
}

// ---------- Apple TV style ----------

@Composable
private fun ApplePlayer(now: NowPlaying, modifier: Modifier, row: Boolean, onOpen: () -> Unit) {
    val art = remember(now.art) { now.art?.asImageBitmap() }
    val average = remember(now.art) { averageOf(now.art) }
    val focus = remember { PlayerFocus() }
    val skin = widgetSkin()
    val shape = skin?.shape ?: RoundedCornerShape(if (row) 20.dp else 24.dp)
    BoxWithConstraints(
        modifier.then(if (skin != null) Modifier.packShadow(skin.shadow, skin.glow, shape) else Modifier).clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(average?.darker(0.55f) ?: Color(0xFF2C2C2E), average?.darker(0.35f) ?: Color(0xFF1C1C1E)),
                ),
            )
            .border(if (skin?.ring != null) skin.ringWidth else 1.dp, skin?.ring ?: Color.White.copy(alpha = 0.10f), shape)
            .focusProperties { enter = { focus.previous } }
            .focusGroup(),
    ) {
        val w = maxWidth
        val at = position(now, 1_000)
        if (row) {
            AppleArt(art, 64.dp, Modifier.offset(12.dp, 12.dp).then(focus.openModifier()), onOpen)
            Column(Modifier.offset(90.dp, 17.dp).width(190.dp)) {
                Txt(now.title, 13.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
                Txt(now.subtitle.ifEmpty { " " }, 12.sp, alpha = 0.68f, maxLines = 1, shadow = false)
            }
            if (at != null) AppleBar(at.toFloat() / now.duration, Modifier.offset(90.dp, 62.dp).size(190.dp, 4.dp))
            AppleControls(now, focus, centre = 376.dp, apart = 50.dp, middle = 44.dp)
        } else {
            // Art and title, then the bar with both times, then the controls: as the iPhone's small player.
            Column(Modifier.fillMaxSize().padding(12.dp, 12.dp, 12.dp, 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleArt(art, 52.dp, focus.openModifier(), onOpen)
                    Column(Modifier.padding(start = 8.dp)) {
                        Txt(now.title, 13.sp, FontWeight.SemiBold, maxLines = 2, shadow = false)
                        Txt(now.subtitle.ifEmpty { " " }, 12.sp, alpha = 0.68f, maxLines = 1, shadow = false)
                    }
                }
                NowPlayingScrubber(now, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    AppleControl(Icons.Rounded.FastRewind, "Previous", 26.dp, focus.previousModifier(), hit = DpSize(44.dp, 44.dp)) { skipBack(now) }
                    AppleControl(
                        if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now.playing) "Pause" else "Play", 32.dp,
                        focus.playModifier(), hit = DpSize(44.dp, 44.dp),
                    ) { togglePlay(now) }
                    AppleControl(Icons.Rounded.FastForward, "Next", 26.dp, focus.nextModifier(), hit = DpSize(44.dp, 44.dp)) { skipOn(now) }
                }
            }
        }
    }
}

@Composable
private fun AppleArt(art: ImageBitmap?, size: Dp, modifier: Modifier, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Surface(
        onClick = onOpen,
        modifier = modifier.size(size),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF3A3A3C), focusedContainerColor = Color(0xFF3A3A3C)),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.5.dp, Color.White), inset = 2.dp, shape = shape),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (art != null) Image(art, "Open the app", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Image(Icons.Rounded.MusicNote, "Open the app", Modifier.size(size / 2), colorFilter = ColorFilter.tint(Color.White))
        }
    }
}

@Composable
private fun AppleBar(fraction: Float, modifier: Modifier) {
    Canvas(modifier) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(Color.White.copy(alpha = 0.26f), cornerRadius = round)
        drawRoundRect(Color.White.copy(alpha = 0.92f), size = Size(size.width * fraction.coerceIn(0f, 1f), size.height), cornerRadius = round)
    }
}

/** Three plain symbols; only the one with the focus has anything behind it. */
@Composable
private fun AppleControls(now: NowPlaying, focus: PlayerFocus, centre: Dp, apart: Dp, middle: Dp) {
    fun place(x: Dp) = Modifier.offset(x - 23.dp, middle - 22.dp)
    AppleControl(Icons.Rounded.FastRewind, "Previous", 26.dp, place(centre - apart).then(focus.previousModifier())) { skipBack(now) }
    AppleControl(
        if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now.playing) "Pause" else "Play", 32.dp,
        place(centre).then(focus.playModifier()),
    ) { togglePlay(now) }
    AppleControl(Icons.Rounded.FastForward, "Next", 26.dp, place(centre + apart).then(focus.nextModifier())) { skipOn(now) }
}

@Composable
private fun AppleControl(
    icon: ImageVector, label: String, size: Dp, modifier: Modifier, hit: DpSize = DpSize(46.dp, 44.dp), onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier.size(hit).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(11.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.White),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Image(icon, label, Modifier.size(size), colorFilter = ColorFilter.tint(if (focused) Color(0xFF1C1C1E) else Color.White))
        }
    }
}

/**
 * The bar with the time gone and the time left. Where the app lets others seek, dragging along it
 * scrubs and a tap does nothing, so a stray touch near the controls can't jump the track.
 */
@Composable
fun NowPlayingScrubber(now: NowPlaying, modifier: Modifier = Modifier) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val latest by androidx.compose.runtime.rememberUpdatedState(now)
    val at = position(now, 1_000) ?: return
    val fraction = dragged ?: (at.toFloat() / now.duration)
    val shown = (fraction * now.duration).toLong()
    val dragging = dragged != null
    Column(
        modifier.pointerInput(now.seekable) {
            if (!now.seekable) return@pointerInput
            var f = 0f
            detectHorizontalDragGestures(
                onDragStart = { f = (it.x / size.width).coerceIn(0f, 1f); dragged = f },
                onDragEnd = {
                    val track = latest
                    runCatching { track.controller.transportControls.seekTo((f * track.duration).toLong()) }
                    dragged = null
                },
                onDragCancel = { dragged = null },
                onHorizontalDrag = { change, _ -> f = (change.position.x / size.width).coerceIn(0f, 1f); dragged = f },
            )
        },
    ) {
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val thick = (if (dragging) 8.dp else 4.dp).toPx()
            val top = (size.height - thick) / 2
            val round = CornerRadius(thick / 2)
            drawRoundRect(Color.White.copy(alpha = 0.26f), Offset(0f, top), Size(size.width, thick), round)
            drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(0f, top), Size(size.width * fraction.coerceIn(0f, 1f), thick), round)
            if (dragging) drawCircle(Color.White, 7.dp.toPx(), Offset(size.width * fraction.coerceIn(0f, 1f), size.height / 2))
        }
        Box(Modifier.fillMaxWidth()) {
            Txt(trackTime(shown), 12.sp, FontWeight.Medium, alpha = 0.7f, maxLines = 1, shadow = false)
            Txt(
                "\u2212" + trackTime(now.duration - shown), 12.sp, FontWeight.Medium, Modifier.align(Alignment.TopEnd),
                alpha = 0.7f, maxLines = 1, shadow = false,
            )
        }
    }
}
