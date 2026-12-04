@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package io.github.darksn0ww.lintel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.SurfaceView
import android.view.TextureView
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

@Composable
fun CameraTile(cam: Camera, feed: CameraFeed, modifier: Modifier, onClick: () -> Unit) {
    Tile(cam.name, onClick, modifier) {
        Box(Modifier.fillMaxSize().background(Color(0xFF111111)))
        // The view keeps showing the last frame after the player stops.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { c -> TextureView(c).also { feed.attach(it) } },
                onRelease = { feed.detach(it) },
                modifier = Modifier.videoShape(feed.aspect),
            )
            feed.still?.let { Image(it, null, Modifier.videoShape(feed.aspect), contentScale = ContentScale.FillBounds) }
        }
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(if (LocalGoogle.current) CircleShape else RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
            Spacer(Modifier.width(5.dp))
            Txt(cam.name, 12.sp, FontWeight.SemiBold, shadow = false)
        }
    }
}

// ---------- Camera stills & live video ----------

/** One camera's still-picture player. Lives outside the list so scrolling doesn't rebuild it. */
class CameraFeed(private val ctx: Context) {
    var player = mutedPlayer(ctx)
        private set
    private var view: TextureView? = null
    var aspect by mutableStateOf(16f / 9f)
    var still by mutableStateOf<ImageBitmap?>(null) // a picture from Home Assistant, drawn over the video view
    var hasFrame = false
    var shotAt = 0L
    /** True while the tile is on screen; there is no point connecting otherwise. */
    var visible = false

    fun attach(to: TextureView) {
        view = to
        player.setVideoTextureView(to)
    }

    fun detach(from: TextureView) {
        player.clearVideoTextureView(from)
        if (view === from) view = null
        hasFrame = still != null // a Home Assistant picture outlives the view
    }

    /**
     * Media3's RTSP client sometimes leaves its 30-second keep-alive running after a stream is
     * closed, and only releasing the player ends it. The tile keeps showing its last picture.
     */
    fun renewPlayer() {
        player.release()
        player = mutedPlayer(ctx)
        view?.let { player.setVideoTextureView(it) }
    }
}

private fun VideoSize.aspect(): Float? =
    if (width > 0 && height > 0) width * pixelWidthHeightRatio / height else null

/** Largest box of this shape that fits, so 4:3 cameras get black bars instead of stretching. */
private fun Modifier.videoShape(aspect: Float) =
    if (aspect < 16f / 9f) fillMaxHeight().aspectRatio(aspect, matchHeightConstraintsFirst = true)
    else fillMaxWidth().aspectRatio(aspect)

/** A camera's own RTSP link, or Home Assistant's HLS stream (always http or https). */
fun videoSource(link: String): MediaSource =
    if (link.startsWith("http", ignoreCase = true)) {
        HlsMediaSource.Factory(DefaultHttpDataSource.Factory()).createMediaSource(MediaItem.fromUri(link))
    } else {
        RtspMediaSource.Factory().setForceUseRtpTcp(true).createMediaSource(MediaItem.fromUri(link))
    }

/** Where to play [cam] from now; null if Home Assistant won't say. Blocking. */
fun videoLink(cam: Camera, fullSize: Boolean, home: HomeAssistant?): String? =
    if (!cam.fromHomeAssistant) {
        if (fullSize) cam.hdStreamUrl else cam.streamUrl
    } else {
        runCatching { home!!.liveStream(cam.entity) }.getOrNull()
    }

// A player's own thread can be stuck connecting to a camera that doesn't answer, and removing its
// picture waits for that thread. Without a limit the whole screen froze for two seconds each time.
private fun mutedPlayer(ctx: Context) = ExoPlayer.Builder(ctx).setDetachSurfaceTimeoutMs(150).setReleaseTimeoutMs(150).build().apply {
    volume = 0f
    // UniFi's Opus audio track breaks Media3's RTP Opus reader.
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
    playWhenReady = true
}

/**
 * Live video in every tile redrew the whole screen ~30 times a second, so tiles show stills:
 * one camera at a time connects, draws a frame into its tile and disconnects.
 */
@Composable
fun rememberCameraFeeds(cams: List<Camera>, everySeconds: Int, paused: Boolean, ha: HaConfig?): List<CameraFeed> {
    val home = remember(ha) { ha?.takeIf { it.connected }?.let { HomeAssistant(it.url, it.token) } }
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val feeds = remember(cams) { cams.map { CameraFeed(ctx) } }
    DisposableEffect(feeds, owner) {
        // Off screen (an app or the screensaver) is when a fresh set of players goes unnoticed.
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) feeds.forEach { it.renewPlayer() }
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            feeds.forEach { it.player.release() }
        }
    }
    LaunchedEffect(feeds, everySeconds, paused, owner, home) {
        if (paused) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(500)
                val now = SystemClock.elapsedRealtime()
                val i = feeds.indices.firstOrNull { n ->
                    val f = feeds[n]
                    // Retry quickly while a tile is blank, otherwise on the normal interval.
                    f.visible && now - f.shotAt >= if (f.hasFrame) everySeconds * 1000L else 2_000L
                } ?: continue
                if (!stillFrom(home, cams[i], feeds[i])) {
                    if (cams[i].fromHomeAssistant) {
                        // No link to fall back on: keep the last picture and try again.
                        feeds[i].shotAt = SystemClock.elapsedRealtime()
                        Diag.record("Camera ${i + 1}", "failed: no picture from Home Assistant")
                    } else {
                        feeds[i].still = null // fall back to the camera itself
                        grabFrame(cams[i], feeds[i], "Camera ${i + 1}")
                    }
                }
            }
        }
    }
    return feeds
}

/** A picture from Home Assistant: far less work for the TV than opening a video stream. */
private suspend fun stillFrom(home: HomeAssistant?, cam: Camera, feed: CameraFeed): Boolean {
    if (home == null || cam.entity.isBlank()) return false
    val picture = withContext(Dispatchers.IO) { snapshotOf(home, cam.entity) } ?: return false
    feed.still = picture.asImageBitmap()
    feed.aspect = picture.width.toFloat() / picture.height
    feed.hasFrame = true
    feed.shotAt = SystemClock.elapsedRealtime()
    return true
}

/** Blocking. Null if Home Assistant can't supply one. */
fun snapshotOf(home: HomeAssistant, entity: String): Bitmap? = runCatching {
    val bytes = home.snapshot(entity)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()

/** The machine and port behind a camera's own link; null for anything else (HLS loads on its own thread). */
fun rtspAddress(link: String): Pair<String, Int>? {
    if (!link.trim().startsWith("rtsp", ignoreCase = true)) return null
    val uri = runCatching { URI(encodedLogin(link.trim())) }.getOrNull() ?: return null
    val host = uri.host ?: return null
    return host to (if (uri.port > 0) uri.port else 554)
}

/** Asked first, away from the player, so that a camera that is off never ties the player up. */
private suspend fun answers(link: String): Boolean {
    val (host, port) = rtspAddress(link) ?: return true
    return withContext(Dispatchers.IO) {
        runCatching { Socket().use { it.connect(InetSocketAddress(host, port), 2_000) } }.isSuccess
    }
}

private suspend fun grabFrame(cam: Camera, feed: CameraFeed, area: String) {
    if (!answers(cam.streamUrl)) {
        Diag.record(area, "failed: no answer from the camera")
        feed.shotAt = SystemClock.elapsedRealtime()
        return
    }
    val result = CompletableDeferred<Boolean>()
    val player = feed.player // renewed if the dashboard goes off screen part-way through
    val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() { result.complete(true) }
        override fun onVideoSizeChanged(videoSize: VideoSize) { videoSize.aspect()?.let { feed.aspect = it } }
        override fun onPlayerError(error: PlaybackException) {
            Diag.record(area, "failed: ${error.errorCodeName}")
            result.complete(false)
        }
    }
    player.addListener(listener)
    try {
        player.setMediaSource(videoSource(cam.streamUrl))
        player.prepare()
        val shown = withTimeoutOrNull(8_000) { result.await() }
        if (shown == null) Diag.record(area, "failed: no picture within 8 seconds")
        if (shown == true) {
            Diag.ok(area)
            delay(300)
            feed.hasFrame = true
        }
    } finally {
        feed.shotAt = SystemClock.elapsedRealtime()
        // A renewed player has already released this one.
        if (player === feed.player) {
            player.removeListener(listener)
            player.stop()
        }
    }
}

@Composable
fun LiveVideo(cam: Camera, ha: HaConfig?, still: ImageBitmap?, modifier: Modifier) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val player = remember { mutedPlayer(ctx) }
    var errors by remember { mutableIntStateOf(0) }
    var aspect by remember { mutableStateOf(16f / 9f) }
    var attempt by remember { mutableIntStateOf(0) }
    var showing by remember { mutableStateOf(false) }
    DisposableEffect(player, owner) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) { videoSize.aspect()?.let { aspect = it } }
            override fun onRenderedFirstFrame() { showing = true }
            override fun onPlayerError(error: PlaybackException) {
                Diag.record("Full screen camera", "failed: ${error.errorCodeName}")
                errors++
            }
        }
        val obs = LifecycleEventObserver { _, e ->
            // Starting again is the effect below's job, so nothing begins while off screen.
            if (e == Lifecycle.Event.ON_STOP) {
                player.stop()
                showing = false // so the still shows again while it restarts
            }
        }
        player.addListener(listener)
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            player.removeListener(listener)
            player.stop()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    // Asked for again after an error: Home Assistant's address runs out.
    // Cancelled when the screen goes, so a slow reply can't start video behind another app.
    LaunchedEffect(attempt, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val home = ha?.takeIf { it.connected }?.let { HomeAssistant(it.url, it.token) }
            val link = withContext(Dispatchers.IO) { videoLink(cam, fullSize = true, home) }
            if (link == null) {
                Diag.record("Full screen camera", "failed: no live video from Home Assistant")
                delay(5_000)
                attempt++
            } else if (!answers(link)) {
                Diag.record("Full screen camera", "failed: no answer from the camera")
                delay(5_000)
                attempt++
            } else {
                player.setMediaSource(videoSource(link))
                player.prepare()
            }
        }
    }
    LaunchedEffect(errors) {
        if (errors > 0) { delay(3_000); attempt++ }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { c -> SurfaceView(c).also { player.setVideoSurfaceView(it) } },
            modifier = Modifier.videoShape(aspect),
        )
        // Home Assistant can take ten seconds to start a stream: show the last picture meanwhile.
        if (!showing) {
            still?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            val google = LocalGoogle.current
            Txt(
                "Connecting…", 16.sp,
                modifier = Modifier.background(
                    if (google) Color(0xB31E2025) else Color.Black.copy(alpha = 0.55f), if (google) CircleShape else RoundedCornerShape(8.dp),
                ).padding(horizontal = if (google) 16.dp else 10.dp, vertical = if (google) 6.dp else 4.dp),
                shadow = false,
            )
        }
    }
}

@Composable
fun FullCamera(cams: List<Camera>, index: Int, ha: HaConfig?, still: ImageBitmap?, onChange: (Int) -> Unit, onClose: () -> Unit) {
    val fr = remember { FocusRequester() }
    BackHandler { onClose() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(fr)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { onChange((index - 1 + cams.size) % cams.size); true }
                    Key.DirectionRight -> { onChange((index + 1) % cams.size); true }
                    Key.DirectionCenter, Key.Enter -> { onClose(); true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        key(index) { LiveVideo(cams[index], ha, still, Modifier.fillMaxSize()) }
        // The Google look puts words over video in pills.
        val google = LocalGoogle.current
        val pill = if (google) Modifier.background(Color(0xB31E2025), CircleShape).padding(horizontal = 16.dp, vertical = 6.dp) else Modifier
        if (LocalTouchDevice.current) {
            // No remote: Back, and arrows at the sides, in place of its keys. On dark pills, as the
            // camera's own date and time are often printed in the same corner.
            val glass = Color(0xE61C1C1E) // the cards' colour: anything lighter is lost on a bright picture
            Row(Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                MenuButton(onClose, apple = glass) { MenuText("\u2039  Back", 15.sp, Modifier.padding(18.dp, 9.dp)) }
                Spacer(Modifier.width(12.dp))
                Txt(
                    cams[index].name, 17.sp, FontWeight.SemiBold,
                    Modifier.background(glass, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp), shadow = false,
                )
            }
            if (cams.size > 1) {
                CameraArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous camera", Modifier.align(Alignment.CenterStart)) {
                    onChange((index - 1 + cams.size) % cams.size)
                }
                CameraArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next camera", Modifier.align(Alignment.CenterEnd)) {
                    onChange((index + 1) % cams.size)
                }
            }
        } else {
            Txt(
                cams[index].name, if (google) 20.sp else 24.sp, if (google) FontWeight.Medium else FontWeight.SemiBold,
                Modifier.align(Alignment.TopStart).padding(if (google) 28.dp else 40.dp).then(pill), shadow = !google,
            )
            if (cams.size > 1) {
                Txt(
                    "◀  ▶  switch camera    ·    Back to close", 13.sp, alpha = if (google) 0.85f else 0.6f,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (google) 24.dp else 28.dp).then(pill),
                    shadow = !google,
                )
            }
        }
    }
    LaunchedEffect(Unit) { fr.requestFocus() }
}

/** A round arrow at the side of a full-screen camera, for a finger to change camera with. */
@Composable
private fun CameraArrow(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.padding(horizontal = 20.dp).size(52.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xCC1C1C1E), focusedContainerColor = Color(0xFF3A3A3C)),
    ) {
        Image(icon, label, Modifier.align(Alignment.Center).size(34.dp), colorFilter = ColorFilter.tint(Color.White))
    }
}
