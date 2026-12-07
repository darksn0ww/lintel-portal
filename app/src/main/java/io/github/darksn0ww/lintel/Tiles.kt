@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package io.github.darksn0ww.lintel

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsInputHdmi
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import coil.compose.AsyncImage
import java.io.File

/** Rows keep the focused tile at least [inset] from both screen edges, in both directions. */
private class RowScroll(private val inset: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val before = offset - inset
        val after = offset + size + inset - containerSize
        return when {
            before >= -1f && after <= 1f -> 0f
            before < 0f -> before
            else -> after
        }
    }
}

// ---------- Rows & tiles ----------

@Composable
fun TileRow(
    title: String, modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(),
    spacing: Dp = 26.dp,
    /** The space either side of the row; round icons need less, being narrower than their column. */
    edge: Dp = RowInset,
    /** Keep the tight spacing, for the Google TV style's Smart home page. */
    tight: Boolean = false,
    /** Round icons: the focused one's ring stands well above it, so they sit lower under the heading. */
    round: Boolean = false,
    /** Beside the heading, such as a Done button. */
    trailing: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val google = LocalGoogle.current
    // In the Google TV style a heading sits clearly nearer to its own row than to what is above it.
    val roomy = google && title.isNotEmpty() && !tight
    Column(modifier.padding(top = if (roomy) 12.dp else 2.dp)) {
        if (title.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            if (google) Txt(title, 15.sp, FontWeight.Bold, modifier = Modifier.padding(start = if (roomy) 48.dp else 52.dp))
            else Txt(title, 16.sp, FontWeight.Bold, modifier = Modifier.padding(start = 52.dp))
            if (trailing != null) { Spacer(Modifier.width(16.dp)); trailing() }
        }
        val inset = with(LocalDensity.current) { RowInset.toPx() }
        val rowScroll = remember(inset) { RowScroll(inset) }
        CompositionLocalProvider(LocalBringIntoViewSpec provides rowScroll) {
            LazyRow(
                state = state,
                // No focusRestorer(): with this Compose version, removing a card that a row remembered (an
                // app uninstalled, something finished in "Continue watching"), or the whole row as changing
                // page does, crashes the app.
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = edge, end = edge,
                    top = if (roomy && round) 20.dp else if (roomy) 12.dp else if (google) 8.dp else 12.dp,
                    bottom = if (roomy) 0.dp else if (google) 8.dp else 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                content = content,
            )
        }
    }
}

/** The home-screen wobble while apps are being rearranged. */
@Composable
internal fun Modifier.wobble(index: Int): Modifier {
    // Animations switched off in the system settings: no wobble.
    val still = android.provider.Settings.Global.getFloat(
        androidx.compose.ui.platform.LocalContext.current.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
    ) == 0f
    if (still) return this
    val angle = rememberInfiniteTransition(label = "wobble").animateFloat(
        initialValue = -1.6f, targetValue = 1.6f,
        animationSpec = infiniteRepeatable(tween(130 + index % 3 * 15, easing = LinearEasing), RepeatMode.Reverse),
        label = "angle",
    )
    return graphicsLayer { rotationZ = if (index % 2 == 0) angle.value else -angle.value }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun Tile(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null, jiggle: Int? = null,
    edit: TileEdit? = null, busy: Boolean = false, labelAlways: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val google = LocalGoogle.current
    val shape = if (google) RoundedCornerShape(20.dp) else TileShape
    Column(Modifier.width(TileW), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.size(TileW, TileH).onFocusChanged { focused = it.isFocused }
                .then(if (jiggle != null) Modifier.wobble(jiggle) else Modifier),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (google) 1.08f else 1.12f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0x40FFFFFF),
                focusedContainerColor = Color(0x66FFFFFF),
                contentColor = Color.White,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = if (google) Border(BorderStroke(2.dp, Color.White), shape = shape)
                else Border(BorderStroke(1.5.dp, Color.White.copy(alpha = 0.55f)), shape = shape),
            ),
        ) {
            content()
            if (busy) OpeningCover()
        }
        Spacer(Modifier.height(if (google) 6.dp else 12.dp))
        if (edit != null) EditChips(edit)
        else Txt(if (focused || labelAlways) label else " ", if (google) 12.sp else 14.sp, FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun AppTile(
    app: AppEntry, modifier: Modifier = Modifier, jiggle: Int? = null, badge: String? = null,
    onLongClick: (() -> Unit)? = null, edit: TileEdit? = null, labelAlways: Boolean = false, onClick: () -> Unit,
) {
    val busy = LocalOpening.current == app.pkg
    val style = LocalPack.current
    if (style.pack != null) {
        PackedAppTile(app, style, style.pack, LocalGoogle.current, modifier, jiggle, badge, onLongClick, edit, busy, labelAlways, onClick)
        return
    }
    if (LocalGoogle.current) {
        RoundAppTile(app, modifier, jiggle, badge, onLongClick, edit, busy, onClick)
        return
    }
    // The arrow says "All apps" on itself, so it needs no caption under it.
    Tile(if (app.pkg == ALL_APPS_TILE) "" else app.label, onClick, modifier, onLongClick, jiggle, edit, busy, labelAlways) {
        if (app.pkg == WALLPAPER_TILE) {
            IconFace(Icons.Outlined.Shuffle, 40.dp)
        } else if (app.pkg == UPDATE_TILE) {
            IconFace(Icons.Outlined.SystemUpdate, 38.dp, app.label)
        } else if (app.pkg == ALL_APPS_TILE) {
            IconFace(Icons.AutoMirrored.Filled.ArrowForward, 36.dp, app.label)
        } else if (app.pkg == SETTINGS_TILE) {
            IconFace(Icons.Outlined.Settings, 40.dp)
        } else if (app.pkg == SETUP_TILE) {
            IconFace(Icons.Outlined.PhoneIphone, 40.dp)
        } else if (app.banner != null) {
            Image(app.banner, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3A3A42), Color(0xFF1C1C21)))),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                app.icon?.let { Image(it, null, Modifier.size(46.dp)) }
                Spacer(Modifier.height(6.dp))
                Txt(app.label, 12.sp, FontWeight.Medium, maxLines = 1, shadow = false)
            }
        }
        if (badge != null) {
            Box(
                Modifier.align(Alignment.TopStart).padding(6.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 7.dp, vertical = 1.dp),
            ) { Txt(badge, 13.sp, FontWeight.Bold, shadow = false) }
        }
    }
}

private fun tileIcon(pkg: String): ImageVector? = when (pkg) {
    WALLPAPER_TILE -> Icons.Outlined.Shuffle
    UPDATE_TILE -> Icons.Outlined.SystemUpdate
    SETTINGS_TILE -> Icons.Outlined.Settings
    SETUP_TILE -> Icons.Outlined.PhoneIphone
    ALL_APPS_TILE -> Icons.AutoMirrored.Filled.ArrowForward
    else -> null
}

/** Google TV style: a round icon with its name underneath while it has the focus. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RoundAppTile(
    app: AppEntry, modifier: Modifier, jiggle: Int?, badge: String?, onLongClick: (() -> Unit)?,
    edit: TileEdit?, busy: Boolean, onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(78.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.size(64.dp).onFocusChanged { focused = it.isFocused }
                .then(if (jiggle != null) Modifier.wobble(jiggle) else Modifier),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF303134), focusedContainerColor = Color(0xFF3C4043)),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(BorderStroke(2.dp, Color.White), inset = 3.dp, shape = CircleShape),
            ),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val symbol = tileIcon(app.pkg)
                when {
                    symbol != null -> Image(symbol, app.label, Modifier.size(30.dp), colorFilter = ColorFilter.tint(Color.White))
                    app.icon != null -> Image(app.icon, app.label, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                    app.banner != null -> Image(app.banner, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else -> Txt(app.label.take(1).uppercase(), 26.sp, FontWeight.Medium, shadow = false)
                }
                if (badge != null) {
                    Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 7.dp, vertical = 1.dp)) {
                        Txt(badge, 13.sp, FontWeight.Bold, shadow = false)
                    }
                }
                if (busy) OpeningCover("\u2026")
            }
        }
        // The focused icon grows and its ring stands out from it: the name has to clear both.
        Spacer(Modifier.height(16.dp))
        if (edit != null) EditChips(edit, Modifier.height(10.dp).wrapContentHeight(Alignment.Top, unbounded = true))
        else Txt(
            if (focused) app.label else " ", 12.sp, FontWeight.Medium,
            // Takes less height than its line, so icon and name sit midway between the headings.
            Modifier.height(10.dp).wrapContentHeight(Alignment.Top, unbounded = true)
                .wrapContentWidth(unbounded = true).widthIn(max = 140.dp), maxLines = 1, shadow = false,
        )
    }
}

@Composable
fun RecentTile(r: Recent, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val app = remember(r.pkg) {
        runCatching {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(r.pkg, 0)).toString()
        }.getOrDefault("")
    }
    Tile(r.title, onClick, modifier) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF34343C), Color(0xFF18181D)))))
        if (r.art.isNotEmpty()) {
            val model: Any = if (r.art.startsWith("/")) java.io.File(r.art) else r.art
            AsyncImage(model, r.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Txt(r.title, 12.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
            Txt(listOf(r.subtitle, app).filter { it.isNotEmpty() }.joinToString(" · "), 12.sp, FontWeight.Medium, alpha = 0.7f, maxLines = 1, shadow = false)
            if (r.duration > 0) {
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f))) {
                    Box(Modifier.fillMaxWidth(r.progress).fillMaxHeight().background(Color.White))
                }
            }
        }
    }
}

/** A white symbol, with an optional name under it, for tiles that have no artwork of their own. */
@Composable
private fun IconFace(icon: ImageVector, size: Dp, name: String? = null) {
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2E3440), Color(0xFF1A1D24)))),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(icon, null, Modifier.size(size), colorFilter = ColorFilter.tint(Color.White))
        if (name != null) {
            Spacer(Modifier.height(6.dp))
            Txt(name, 13.sp, FontWeight.Medium, maxLines = 1, shadow = false)
        }
    }
}

@Composable
fun InputTile(input: InputEntry, onClick: () -> Unit) {
    Tile(input.label, onClick) { IconFace(inputKind(input.label).icon, 38.dp, input.label) }
}
