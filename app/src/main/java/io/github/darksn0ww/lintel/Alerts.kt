@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package io.github.darksn0ww.lintel

import kotlin.math.roundToInt
import java.time.LocalTime
import androidx.media3.common.VideoSize
import android.view.animation.LinearInterpolator
import android.view.animation.DecelerateInterpolator
import android.text.TextUtils
import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Typeface
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.concurrent.thread

/** Show [camera] (a name from `cameras`) when [entity] turns on, or, for an `event` entity, fires. */
data class Alert(
    val entity: String, val camera: String, val name: String = "", val seconds: Int = 20,
    val motion: String = "", // a second sensor, for motion too; blank (the usual) for the doorbell only
) {
    /** What to watch: each sensor, and whether it is the motion one. */
    val sensors: List<Pair<String, Boolean>>
        get() = listOf(entity to false) + if (motion.isBlank() || motion == entity) emptyList() else listOf(motion to true)
}

/** True when [now] shows that something happened since [before]. Coming back online doesn't count. */
fun alertFired(before: HaEntity?, now: HaEntity): Boolean {
    if (before == null || before.state == "unavailable" || !now.available) return false
    // An event entity's state is when it last fired, and "unknown" until it ever has.
    return if (now.id.startsWith("event.")) now.state != before.state
    else before.available && now.state == "on" && before.state != "on"
}

/** The pop-up picture's width and height in dp for a camera of this shape: at most 340 by 255. */
fun popupPictureSize(aspect: Float): Pair<Int, Int> {
    val shape = aspect.coerceIn(0.75f, 2.4f) // very tall or very wide would leave no room for the words
    val height = (340 / shape).roundToInt()
    return if (height <= 255) 340 to height else (255 * shape).roundToInt() to 255
}

/** The camera in a corner of the screen, over whatever is playing. It takes no focus. */
class CameraPopup(private val service: AccessibilityService) {
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var view: View? = null
    @Volatile private var live = false // video has taken over from the still
    private var player: ExoPlayer? = null
    private val hide = Runnable { dismiss() }
    val showing get() = view != null

    /** Main thread only. */
    fun show(title: String, camera: Camera, seconds: Int, home: HomeAssistant? = null) {
        dismiss(fade = false)
        live = false
        val dp = service.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        // Drawn outside the app's screens, so it asks which look is chosen for itself.
        val google = Config.load(service).theme == GOOGLE_THEME
        // The same font, card colour, corners and edge as the home screen's widgets.
        fun label(text: String, size: Float, color: Int, font: Int = R.font.inter_medium) = TextView(service).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            typeface = if (!google) service.resources.getFont(font)
            else Typeface.create(Typeface.create("google-sans", Typeface.NORMAL), if (font == R.font.inter_semibold) 700 else 500, false)
        }
        fun rounded(radius: Int, color: Int) = GradientDrawable().apply { cornerRadius = radius * dp; setColor(color) }

        val video = TextureView(service)
        // Home Assistant's picture shows at once and stays unless live video takes over.
        val still = ImageView(service).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        // The picture takes the camera's own shape, so nothing is stretched or boxed in.
        val picture = FrameLayout(service).apply {
            background = rounded(if (google) 20 else 14, 0xFF000000.toInt())
            clipToOutline = true // rounds the video and the still too
            addView(video)
            addView(still)
        }
        fun shape(width: Int, height: Int) {
            if (width <= 0 || height <= 0) return
            val (w, h) = popupPictureSize(width.toFloat() / height)
            if (picture.layoutParams.width == px(w) && picture.layoutParams.height == px(h)) return
            picture.layoutParams = picture.layoutParams.apply { this.width = px(w); this.height = px(h) }
        }

        // Like a widget: a small grey caption in capitals, then the thing that matters.
        val header = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(7), px(4), px(7), px(10))
            addView(LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    View(service).apply { background = rounded(3, if (google) 0xFFF28B82.toInt() else 0xFFFF453A.toInt()) },
                    LinearLayout.LayoutParams(px(6), px(6)).apply { rightMargin = px(6) },
                )
                addView(
                    label(
                        "${if (google) camera.name else camera.name.uppercase()}  \u00b7  ${LocalTime.now().format(HHmm)}", 12f,
                        if (google) 0xFFC4C7C5.toInt() else 0x99FFFFFF.toInt(),
                        R.font.inter_semibold,
                    ),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                )
                // The remote button that closes it, drawn as a small key.
                addView(LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(11, if (google) 0xFF33353A.toInt() else 0x1FFFFFFF)
                    setPadding(px(8), px(4), px(10), px(4))
                    addView(
                        ImageView(service).apply { setImageResource(R.drawable.ic_back) },
                        LinearLayout.LayoutParams(px(13), px(13)).apply { rightMargin = px(5) },
                    )
                    addView(label("Back to close", 11f, 0xE6FFFFFF.toInt(), R.font.inter_semibold))
                })
            })
            val heading = label(title, if (google) 20f else 18f, Color.WHITE, if (google) R.font.inter_medium else R.font.inter_semibold)
            addView(heading.apply { setPadding(0, px(5), 0, 0) })
        }
        // How long it has left.
        val remaining = View(service).apply {
            background = rounded(2, if (google) 0xFFA8C7FA.toInt() else 0x99FFFFFF.toInt())
            pivotX = 0f
        }
        val (firstW, firstH) = popupPictureSize(16f / 9f)
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(10), px(10), px(10), px(10))
            // Solid, unlike the widgets: it sits over text and video rather than a wallpaper.
            background = rounded(if (google) 28 else 24, if (google) 0xFF282A2F.toInt() else 0xFF1C1C1E.toInt())
                .apply { setStroke(px(1), 0x1AFFFFFF) }
            elevation = 14 * dp
            // The card is as wide as the picture; the header and bar fit themselves to that.
            addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(picture, LinearLayout.LayoutParams(px(firstW), px(firstH)))
            addView(remaining, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(3)).apply {
                setMargins(px(6), px(9), px(6), 0)
            })
        }
        // Room around the card for its shadow and for sliding in.
        val box = FrameLayout(service).apply {
            setPadding(px(20), px(16), px(20), px(24))
            clipToPadding = false
            addView(card, FrameLayout.LayoutParams(px(firstW + 20), FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, // TextureView needs it
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = px(8)
            y = px(10)
        }
        runCatching { service.getSystemService(WindowManager::class.java).addView(box, params) }
            .onFailure { Log.w(TAG, "Couldn't draw the pop-up: ${it.javaClass.simpleName}"); Diag.failed("Camera pop-up", it); return }
        view = box
        fun fit(width: Int, height: Int) {
            shape(width, height)
            if (width <= 0 || height <= 0) return
            val cardWidth = px(popupPictureSize(width.toFloat() / height).first + 20)
            if (card.layoutParams.width != cardWidth) card.layoutParams = card.layoutParams.apply { this.width = cardWidth }
        }
        card.alpha = 0f
        card.translationX = 20 * dp
        card.animate().alpha(1f).translationX(0f).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
        remaining.animate().scaleX(0f).setDuration(seconds * 1000L).setInterpolator(LinearInterpolator()).start()

        player = ExoPlayer.Builder(service).setDetachSurfaceTimeoutMs(150).setReleaseTimeoutMs(150).build().apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            setVideoTextureView(video)
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    fit((videoSize.width * videoSize.pixelWidthHeightRatio).toInt(), videoSize.height)
                }

                override fun onRenderedFirstFrame() {
                    live = true
                    still.animate().alpha(0f).setDuration(200).start()
                }

                override fun onPlayerError(error: PlaybackException) {
                    // Some TVs can't decode a second video while something else plays.
                    Log.w(TAG, "Camera video failed: ${error.errorCodeName}")
                    Diag.record("Camera pop-up", "failed: ${error.errorCodeName}")
                }
            })
            playWhenReady = true
            if (!camera.fromHomeAssistant) {
                setMediaSource(videoSource(camera.streamUrl))
                prepare()
            }
        }
        if (camera.fromHomeAssistant) startFromHomeAssistant(home, camera, box)
        handler.postDelayed(hide, seconds * 1000L)
        if (home != null && camera.entity.isNotBlank()) refresh(home, camera.entity, box, still, ::fit)
    }

    /** Home Assistant has to be asked where the video is, which mustn't hold up the pop-up. */
    private fun startFromHomeAssistant(home: HomeAssistant?, camera: Camera, shownIn: View) {
        thread(name = "alert-stream", isDaemon = true) {
            val link = videoLink(camera, fullSize = false, home)
            handler.post {
                if (view !== shownIn) return@post
                if (link == null) Diag.record("Camera pop-up", "failed: no live video from Home Assistant")
                else player?.run { setMediaSource(videoSource(link)); prepare() }
            }
        }
    }

    /** Keeps the still current for as long as this pop-up is up without video. */
    private fun refresh(home: HomeAssistant, entity: String, shownIn: View, still: ImageView, fit: (Int, Int) -> Unit) {
        thread(name = "alert-still", isDaemon = true) {
            while (view === shownIn && !live) {
                val picture = snapshotOf(home, entity)
                handler.post {
                    if (view === shownIn && picture != null && !live) {
                        fit(picture.width, picture.height)
                        still.setImageBitmap(picture)
                    }
                }
                Thread.sleep(2_000)
            }
        }
    }

    fun dismiss(fade: Boolean = true) {
        handler.removeCallbacks(hide)
        val old = view ?: return
        val oldPlayer = player
        view = null // no longer "showing", so the next Back goes where it should
        player = null
        fun remove() {
            oldPlayer?.release()
            runCatching { service.getSystemService(WindowManager::class.java).removeView(old) }
        }
        if (fade) old.animate().alpha(0f).setDuration(180).withEndAction(::remove).start() else remove()
    }

    companion object { const val TAG = "DashboardAlert" }
}

/**
 * Asks Home Assistant about the alert entities every couple of seconds while the screen is on.
 * Does nothing at all unless `alerts` is set.
 */
class AlertWatcher(private val service: AccessibilityService, private val popup: CameraPopup) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var thread: Thread? = null

    fun start() {
        if (thread != null) return
        thread = Thread(::watch, "alerts").apply { isDaemon = true; start() }
    }

    fun stop() {
        thread?.interrupt()
        thread = null
        main.post { popup.dismiss() }
    }

    private fun watch() {
        val last = mutableMapOf<String, HaEntity>()
        val shownAt = mutableMapOf<String, Long>()
        var config = Config()
        var readAt = 0L
        var client: HomeAssistant? = null
        try {
            while (thread === Thread.currentThread()) {
                if (SystemClock.elapsedRealtime() - readAt > 30_000 || readAt == 0L) {
                    config = runCatching { Config.load(service.applicationContext) }.getOrDefault(config)
                    readAt = SystemClock.elapsedRealtime()
                    val ha = config.homeAssistant?.takeIf { it.connected && config.alerts.isNotEmpty() }
                    client = ha?.let { HomeAssistant(it.url, it.token) }
                }
                val ha = client
                if (ha == null || !service.getSystemService(PowerManager::class.java).isInteractive) {
                    last.clear() // what happened while asleep isn't news
                    Thread.sleep(10_000)
                    continue
                }
                // Each sensor is read once, so that one used by two pop-ups is seen by both. Anything
                // unexpected is dropped: this runs inside the Home button service.
                val changed = config.alerts.flatMap { a -> a.sensors.map { it.first } }.distinct().associateWith { sensor ->
                    val now = runCatching { ha.state(sensor) }.getOrNull()
                    now != null && alertFired(last.put(sensor, now), now)
                }
                for (alert in config.alerts) {
                    for ((sensor, isMotion) in alert.sensors) {
                        val fired = changed[sensor] == true
                        val recently = SystemClock.elapsedRealtime() - (shownAt[sensor] ?: -60_000L) < 30_000
                        if (!fired || recently) continue
                        val camera = config.cameras.firstOrNull { it.name.equals(alert.camera, true) } ?: continue
                        shownAt[sensor] = SystemClock.elapsedRealtime()
                        val home = client
                        val title = if (isMotion) "Motion" else alert.name.ifBlank { camera.name }
                        // Motion never takes the place of a pop-up already up, such as the doorbell's.
                        main.post { if (!isMotion || !popup.showing) popup.show(title, camera, alert.seconds, home) }
                    }
                }
                Thread.sleep(2_000)
            }
        } catch (e: InterruptedException) {
            // stopped
        }
    }
}

/**
 * Shows a pop-up on request, to try one out:
 * `adb shell am broadcast -n io.github.darksn0ww.lintel/.TestAlertReceiver --es camera Front`.
 * Only adb and the system can send it (see the manifest).
 */
class TestAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        show?.invoke(intent.getStringExtra("camera").orEmpty())
    }

    companion object {
        @Volatile var show: ((String) -> Unit)? = null
    }
}
