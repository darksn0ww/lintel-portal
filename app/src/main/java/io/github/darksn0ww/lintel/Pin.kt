@file:OptIn(ExperimentalTvMaterial3Api::class)

package io.github.darksn0ww.lintel

import androidx.compose.foundation.shape.CircleShape
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.delay
import java.io.File
import java.security.MessageDigest

/**
 * An optional four-digit PIN in front of "Settings from phone". It keeps people in the room out;
 * it is not protection against someone on the network, and four digits are not a password.
 */
class PinStore(private val file: File) {
    private fun hash(salt: String, pin: String) =
        MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

    private fun saved() = runCatching { file.readText().trim() }.getOrDefault("")

    /** Nothing decided yet: ask whether to have one. */
    val undecided get() = saved().isEmpty()
    val isSet get() = ':' in saved()

    fun set(pin: String) {
        val salt = newToken()
        file.writeText("$salt:${hash(salt, pin)}")
    }

    fun neverAsk() = file.writeText("off")

    fun matches(pin: String): Boolean {
        val (salt, wanted) = saved().split(':').takeIf { it.size == 2 } ?: return false
        return MessageDigest.isEqual(hash(salt, pin).toByteArray(), wanted.toByteArray())
    }

    fun forget() {
        file.delete()
    }

    companion object {
        fun of(ctx: Context) = PinStore(File(ctx.filesDir, "settings-pin"))
    }
}

/** For a forgotten PIN: `adb shell am broadcast -n io.github.darksn0ww.lintel/.ResetPinReceiver`. adb and system only. */
class ResetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = PinStore.of(context).forget()
}

private const val DIGITS = 4
private const val TRIES = 5
private const val LOCKED_FOR = 60_000L
/**
 * Wrong tries and the lockout. Kept while the app runs, so leaving the screen and coming back
 * doesn't give a fresh set of guesses.
 */
class PinAttempts(private val now: () -> Long) {
    private var wrong = 0
    private var lockedUntil = 0L

    val locked get() = now() < lockedUntil

    /** Counts a wrong try; true if that one locks it. */
    fun failed(): Boolean {
        if (++wrong < TRIES) return false
        wrong = 0
        lockedUntil = now() + LOCKED_FOR
        return true
    }

    fun passed() {
        wrong = 0
    }
}

private val attempts = PinAttempts(SystemClock::elapsedRealtime)

/**
 * Stands in front of [content]: lets it through at once if you chose never to ask, asks for the
 * PIN if there is one, and the first time offers to choose one.
 */
@Composable
fun PinGate(onClose: () -> Unit, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { PinStore.of(ctx) }
    var open by remember { mutableStateOf(!store.undecided && !store.isSet) }
    if (open) {
        content()
        return
    }
    val choosing = remember { !store.isSet }
    var typed by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") } // the new PIN, while it is typed a second time
    var stopAsking by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)

    fun enter(digit: Int) {
        if (attempts.locked) {
            note = "Too many wrong tries. Wait a minute."
            return
        }
        typed += digit
        if (typed.length < DIGITS) return
        val pin = typed
        typed = ""
        when {
            !choosing -> if (store.matches(pin)) {
                attempts.passed()
                if (stopAsking) store.neverAsk()
                open = true
            } else if (attempts.failed()) {
                note = "Too many wrong tries. Wait a minute."
            } else {
                note = "That isn't the PIN"
            }
            first.isEmpty() -> {
                first = pin
                note = ""
            }
            pin == first -> {
                store.set(pin)
                open = true
            }
            else -> {
                first = ""
                note = "Those didn't match. Start again."
            }
        }
    }

    // Number buttons on the remote work too.
    val numberKeys = Modifier.onPreviewKeyEvent { e ->
        val digit = e.key.nativeKeyCode - KeyEvent.KEYCODE_0
        if (digit !in 0..9) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) enter(digit)
        true
    }

    // A touchscreen has no Back key, so give it a button.
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().background(screenColour()).then(numberKeys),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val google = LocalGoogle.current
        val gap = if (google) 16.dp else 10.dp
        Txt(
            when {
                !choosing -> "Enter your PIN"
                first.isEmpty() -> "Choose a PIN for settings"
                else -> "Type it again"
            },
            24.sp, if (google) FontWeight.Normal else FontWeight.Bold, shadow = false,
        )
        Spacer(8.dp)
        if (google) {
            // Filled dots, large for the digits typed and small for those still to come.
            Row(Modifier.height(34.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                (1..DIGITS).forEach {
                    val done = it <= typed.length
                    Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (done) 14.dp else 8.dp).background(if (done) Tone.Accent else Color(0xFF5F6368), CircleShape))
                    }
                }
            }
        } else {
            Txt((1..DIGITS).joinToString("  ") { if (it <= typed.length) "●" else "○" }, 26.sp, shadow = false)
        }
        Txt(note.ifEmpty { " " }, 13.sp, color = warnColour(), shadow = false)
        Spacer(8.dp)
        listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(-1, 0, -2)).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { n ->
                    // Round keys in the Google look.
                    val modifier = Modifier.size(if (google) 60.dp else 64.dp, if (google) 60.dp else 44.dp).then(if (n == 1) Modifier.focusRequester(focus) else Modifier)
                    when (n) {
                        -1 -> Spacer(if (google) 60.dp else 64.dp)
                        -2 -> PadButton("⌫", modifier) { typed = typed.dropLast(1) }
                        else -> PadButton("$n", modifier) { enter(n) }
                    }
                }
            }
            Spacer(if (google) 8.dp else 10.dp)
        }
        if (choosing) {
            PadButton("Never ask", Modifier.width(212.dp).height(40.dp)) {
                store.neverAsk()
                open = true
            }
        } else {
            PadButton(
                (if (stopAsking) "✓  " else "") + "Don't ask again after this", Modifier.width(260.dp).height(40.dp),
            ) { stopAsking = !stopAsking }
        }
    }
    val touch = LocalTouchDevice.current // a finger needs no highlighted key
    LaunchedEffect(Unit) {
        delay(80)
        if (!touch) runCatching { focus.requestFocus() }
    }
    if (LocalTouchDevice.current) BackBar(onClose, Modifier.align(Alignment.TopStart).padding(start = 40.dp))
    }
}

@Composable
private fun Spacer(size: Dp) = androidx.compose.foundation.layout.Spacer(Modifier.size(size))

@Composable
private fun PadButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    MenuButton(onClick, modifier, apple = Color(0xFF2C2C2E), appleCorner = 14.dp) {
        // Digits are larger on the round keys; the wider buttons keep their size.
        val size = if (LocalGoogle.current && label.length == 1) 22.sp else 17.sp
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MenuText(label, size) }
    }
}
