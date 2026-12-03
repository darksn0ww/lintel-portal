@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package io.github.darksn0ww.lintel

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.time.LocalDateTime

// The "Google TV style" look: tabs along the top, a large area about whatever is focused, round
// app icons. It rearranges the same rows and screens as the other look.

/** True when the Google TV style is chosen. */
val LocalGoogle = staticCompositionLocalOf { false }

const val GOOGLE_THEME = "googletv"

private val Pill = Color(0x66303134)
private val Soft = Color(0xFFBDC1C6)

/** Art for the focused "Continue watching" card, fading into the background on the top right. */
@Composable
fun HeroBackdrop(hero: () -> Recent?) {
    val item = hero()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x990E0E0F), Color(0xF20E0E0F)))))
        if (item != null && item.art.isNotEmpty()) {
            Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.68f).fillMaxHeight(0.72f)) {
                val model: Any = if (item.art.startsWith("/")) java.io.File(item.art) else item.art
                AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xFF0E0E0F), Color(0x330E0E0F), Color(0x660E0E0F)))))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x330E0E0F), 0.6f to Color(0x550E0E0F), 1f to Color(0xFF0E0E0F))))
            }
        }
    }
}

@Composable
fun GoogleHeader(
    page: String, pages: List<Pair<String, String>>, onPage: (String) -> Unit, tabFocus: (String) -> FocusRequester,
    onSetup: () -> Unit, onShuffle: (() -> Unit)?, onAmbient: (() -> Unit)?,
) {
    // To the minute, so the header is only redrawn when the time shown changes.
    val now by produceState(LocalDateTime.now().withSecond(0).withNano(0)) {
        while (true) {
            value = LocalDateTime.now().withSecond(0).withNano(0)
            delay(5_000)
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 16.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.background(Pill, CircleShape).padding(3.dp)
                    // Coming up from the page must not change it, so the current tab takes the focus.
                    .focusProperties { enter = { tabFocus(page) } }.focusGroup(),
            ) {
                // As on Google TV, moving along the tabs is enough to change page.
                pages.forEach { (key, label) ->
                    Tab(
                        label, Modifier.focusRequester(tabFocus(key)).onFocusChanged { if (it.isFocused) onPage(key) },
                        selected = page == key,
                        // A touch also moves the highlight, which otherwise stays on the tab that last had it.
                    ) { onPage(key); runCatching { tabFocus(key).requestFocus() } }
                }
            }
            Spacer(Modifier.width(12.dp))
            Row(Modifier.background(Pill, CircleShape).padding(3.dp)) {
                IconButton(Icons.Outlined.PhoneIphone, "Settings from phone", onSetup)
                onShuffle?.let { IconButton(Icons.Outlined.Shuffle, "New wallpaper", it) }
                onAmbient?.let { IconButton(Icons.Outlined.Landscape, "Screensaver", it) }
            }
            Spacer(Modifier.weight(1f))
            Txt(now.format(ClockDigits) + (if (twelveHour) " ${amPm(now)}" else ""), 17.sp, FontWeight.Medium, shadow = false)
            Txt("  |  Lintel", 15.sp, color = Soft, shadow = false)
        }
    }
}

@Composable
private fun Tab(label: String, modifier: Modifier = Modifier, selected: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0x40FFFFFF) else Color.Transparent,
            focusedContainerColor = Color(0xFFE3EEFF),
        ),
    ) {
        Txt(
            label, 14.sp, FontWeight.Medium, Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
            color = if (focused) Color(0xFF1F1F1F) else Color.White, maxLines = 1, shadow = false,
        )
    }
}

/** An icon that says what it is while it has the focus. */
@Composable
private fun IconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier.height(34.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color(0xFFE3EEFF)),
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(icon, label, Modifier.size(18.dp), colorFilter = ColorFilter.tint(if (focused) Color(0xFF1F1F1F) else Color.White))
            if (focused) {
                Spacer(Modifier.width(6.dp))
                Txt(label, 13.sp, FontWeight.Medium, color = Color(0xFF1F1F1F), maxLines = 1, shadow = false)
            }
        }
    }
}

// ---------- Colours shared by menus and screens, so that each follows the chosen look ----------

/** The Google look's tones, after Material You in the dark. */
object Tone {
    val Screen = Color(0xFF111318)
    val Card = Color(0xFF1E2025)
    val CardHigh = Color(0xFF282A2F)
    val Button = Color(0xFF33353A)
    val Accent = Color(0xFFA8C7FA)
    val OnAccent = Color(0xFF062E6F)
    val Soft = Color(0xFFC4C7C5)
    val Warm = Color(0xFFFFB77C) // warnings, and heating that is on
    val Good = Color(0xFF81C995)
}

/** The colour of a warning in either look. */
@Composable
fun warnColour(): Color = if (LocalGoogle.current) Tone.Warm else Color(0xFFFF9F0A)

/** A question box: its colour and corners. */
@Composable
fun Modifier.dialogBox(): Modifier =
    if (LocalGoogle.current) background(Tone.CardHigh, RoundedCornerShape(28.dp))
    else background(Color(0xFF1C1C1E), RoundedCornerShape(24.dp))

/** Full screens such as the PIN pad. */
@Composable
fun screenColour(): Color = if (LocalGoogle.current) Tone.Screen else Color(0xFF111A2B)

/** A button in a menu; [apple] is its colour and [appleCorner] its shape in the other look. */
@Composable
fun MenuButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, apple: Color = Color(0xFF3A3A3C), appleCorner: Dp = 20.dp,
    /** In the Google look, words alone until focused, as a dialog's buttons are. */
    flat: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val google = LocalGoogle.current
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(if (google) CircleShape else RoundedCornerShape(appleCorner)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (!google) apple else if (flat) Color.Transparent else Tone.Button,
            focusedContainerColor = if (google) Tone.Accent else Color.White,
            contentColor = if (google && flat) Tone.Accent else Color.White,
            focusedContentColor = if (google) Tone.OnAccent else Color.Black,
        ),
        content = content,
    )
}

/** Words on a [MenuButton]: they take its colour, and the look's font. */
@Composable
fun MenuText(label: String, size: TextUnit, modifier: Modifier = Modifier) = androidx.tv.material3.Text(
    label, modifier, fontSize = size, fontWeight = if (LocalGoogle.current) FontWeight.Medium else FontWeight.SemiBold,
    fontFamily = if (LocalGoogle.current) GoogleSans else null,
)
