@file:OptIn(ExperimentalTvMaterial3Api::class)

package io.github.darksn0ww.lintel

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api

// Icon packs: a look for the app tiles (and, if asked, the widgets) that is applied at run time to
// each app's own icon or banner. No app artwork is bundled; a pack only chooses shape, plate,
// padding, tint, shadow and glow around what the installed app already provides.

/** How a pack treats the app's own picture. */
enum class Art { AS_IS, MONO, DUO }

enum class Shadow { NONE, SOFT, RAISED, HARD }

class IconPack(
    val id: String,
    val name: String,
    /** Behind the picture; null lets the picture fill the tile. */
    val plate: Color?,
    /** How much of the tile the picture takes when there is a plate. */
    val inner: Float,
    /** Corner radius of the wide tile. The round look always uses a circle. */
    val radius: Dp,
    val ring: Color? = null,
    val ringWidth: Dp = 0.dp,
    /** Ring and glow take the Neon accent. */
    val neon: Boolean = false,
    val shadow: Shadow = Shadow.SOFT,
    val gloss: Boolean = false,
    val tilt: Boolean = false,
    val art: Art = Art.AS_IS,
    val duo: Boolean = false,
    val focusScale: Float = 1.1f,
    // Widgets
    val widgetFill: Color,
    val widgetInk: Color = Color.White,
    val widgetRadius: Dp = 24.dp,
    val widgetRing: Color? = null,
)

val SUNSET = listOf("#FF5FA2", "#6A4DFF")
const val DEFAULT_NEON = "#4DD6FF"

/** Presets offered for the Duotone pack: name to the two colours. */
val DUOTONE_PRESETS = listOf(
    "Sunset" to SUNSET,
    "Ocean" to listOf("#00D4AA", "#0066FF"),
    "Ember" to listOf("#FFB347", "#FF3D3D"),
    "Forest" to listOf("#9BE15D", "#00A38A"),
    "Slate" to listOf("#E9ECF2", "#4A5266"),
)

val ICON_PACKS = listOf(
    IconPack("google", "Google TV", null, 1f, 12.dp, shadow = Shadow.SOFT, focusScale = 1.05f,
        widgetFill = Color(0xFF2A2F38), widgetRadius = 12.dp),
    IconPack("apple", "Apple TV", null, 1f, 18.dp, shadow = Shadow.RAISED, gloss = true, focusScale = 1.12f,
        widgetFill = Color(0xFF343944), widgetRadius = 22.dp),
    IconPack("glass", "Frosted glass", Color(0x1CFFFFFF), 0.62f, 20.dp, Color(0x3AFFFFFF), 1.dp, shadow = Shadow.NONE, // a shadow shows through the clear fill as a dark inner box
        widgetFill = Color(0x26FFFFFF), widgetRadius = 22.dp, widgetRing = Color(0x3AFFFFFF)),
    IconPack("mono", "Mono", Color(0xFF1E222B), 0.56f, 40.dp, Color(0xFF3A4152), 2.dp, shadow = Shadow.NONE, art = Art.MONO,
        widgetFill = Color(0xFF1E222B), widgetRadius = 32.dp, widgetRing = Color(0xFF3A4152)),
    IconPack("neon", "Neon outline", Color(0xFF0B0D14), 0.58f, 18.dp, null, 2.dp, neon = true, shadow = Shadow.NONE,
        widgetFill = Color(0xFF0B0D14), widgetRadius = 16.dp),
    IconPack("sticker", "Sticker", Color.White, 0.64f, 20.dp, Color(0xFF1C1C1C), 4.dp, shadow = Shadow.HARD, tilt = true,
        widgetFill = Color.White, widgetInk = Color(0xFF1C1C1C), widgetRadius = 20.dp, widgetRing = Color(0xFF1C1C1C)),
    IconPack("clay", "Soft clay", Color(0xFFE6E9F0), 0.60f, 24.dp, Color(0xCCFFFFFF), 1.dp, shadow = Shadow.RAISED,
        widgetFill = Color(0xFFE6E9F0), widgetInk = Color(0xFF2C3342), widgetRadius = 26.dp),
    IconPack("duo", "Duotone", null, 0.62f, 16.dp, shadow = Shadow.SOFT, art = Art.DUO, duo = true,
        widgetFill = Color(0xFF6A4DFF), widgetRadius = 18.dp),
)

fun iconPackById(id: String): IconPack? = ICON_PACKS.firstOrNull { it.id == id }

/** "#RRGGBB" to a colour, or null for anything else. */
fun hexColour(s: String): Color? {
    if (!Regex("#[0-9a-fA-F]{6}").matches(s)) return null
    return Color(android.graphics.Color.parseColor(s))
}

/** The chosen pack and its colours, as set in the config. */
class PackStyle(
    val pack: IconPack? = null,
    val widgets: Boolean = true,
    val neon: Color? = null,
    val duoFrom: Color = Color(0xFFFF5FA2),
    val duoTo: Color = Color(0xFF6A4DFF),
) {
    companion object {
        fun of(c: Config) = PackStyle(
            pack = iconPackById(c.iconPack),
            widgets = c.themeWidgets,
            neon = hexColour(c.neonAccent),
            duoFrom = hexColour(c.duotone.getOrElse(0) { "" }) ?: Color(0xFFFF5FA2),
            duoTo = hexColour(c.duotone.getOrElse(1) { "" }) ?: Color(0xFF6A4DFF),
        )
    }
}

val LocalPack = staticCompositionLocalOf { PackStyle() }

/** The words' colour inside a themed widget; white everywhere else. */
val LocalInk = staticCompositionLocalOf { Color.White }

/** How a widget is dressed by the pack. */
class WidgetSkin(
    val shape: Shape, val fill: Brush, val ink: Color, val ring: Color?, val ringWidth: Dp,
    val glow: Color?, val shadow: Shadow,
)

/** The pack's dress for widgets, or null while there is no pack or widgets are left alone. */
@Composable
fun widgetSkin(): WidgetSkin? {
    val style = LocalPack.current
    val pack = style.pack ?: return null
    if (!style.widgets) return null
    val accent = style.neon ?: hexColour(DEFAULT_NEON)!!
    val fill = if (pack.duo) Brush.linearGradient(listOf(style.duoFrom, style.duoTo)) else Brush.linearGradient(listOf(pack.widgetFill, pack.widgetFill))
    return WidgetSkin(
        RoundedCornerShape(pack.widgetRadius), fill,
        if (pack.neon) accent else pack.widgetInk,
        if (pack.neon) accent else pack.widgetRing, if (pack.neon) 2.dp else if (pack.widgetRing != null) pack.ringWidth.coerceAtLeast(1.dp) else 0.dp,
        if (pack.neon) accent else null, if (pack.neon) Shadow.NONE else pack.shadow,
    )
}

/** Shadow, glow or hard offset shadow around [shape]. */
fun Modifier.packShadow(shadow: Shadow, glow: Color?, shape: Shape, hardColor: Color = Color(0xFF1C1C1C)): Modifier = when {
    glow != null -> shadow(14.dp, shape, ambientColor = glow, spotColor = glow)
    shadow == Shadow.SOFT -> shadow(6.dp, shape)
    shadow == Shadow.RAISED -> shadow(14.dp, shape)
    shadow == Shadow.HARD -> drawBehind {
        val r = (shape as? RoundedCornerShape)?.topStart?.toPx(size, this) ?: size.minDimension / 2
        drawRoundRect(hardColor, Offset(5.dp.toPx(), 5.dp.toPx()), size, CornerRadius(r))
    }
    else -> this
}

private fun Bitmap.dominant(): Color {
    val c = runCatching { Bitmap.createScaledBitmap(this, 1, 1, true).getPixel(0, 0) }.getOrDefault(0)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c, hsv)
    // Lift it so it glows on the dark plate.
    hsv[1] = hsv[1].coerceAtLeast(0.55f)
    hsv[2] = hsv[2].coerceAtLeast(0.9f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private val Grey = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
private val GreyLight = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    0.43f, 0.43f, 0.43f, 0f, 0f,
    0.43f, 0.43f, 0.43f, 0f, 0f,
    0.43f, 0.43f, 0.43f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)))

private fun symbolFor(pkg: String) = when (pkg) {
    WALLPAPER_TILE -> Icons.Outlined.Shuffle
    UPDATE_TILE -> Icons.Outlined.SystemUpdate
    ALL_APPS_TILE -> Icons.AutoMirrored.Filled.ArrowForward
    SETTINGS_TILE -> Icons.Outlined.Settings
    SETUP_TILE -> Icons.Outlined.PhoneIphone
    else -> null
}

/** An app tile in the chosen pack: wide in the Apple TV look, round in the Google TV one. */
@Composable
fun PackedAppTile(
    app: AppEntry, style: PackStyle, pack: IconPack, round: Boolean, modifier: Modifier, jiggle: Int?, badge: String?,
    onLongClick: (() -> Unit)?, edit: TileEdit?, busy: Boolean, labelAlways: Boolean, onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val w = if (round) 78.dp else TileW
    val tile = if (round) androidx.compose.ui.unit.DpSize(64.dp, 64.dp) else androidx.compose.ui.unit.DpSize(TileW, TileH)
    val shape: Shape = if (round) CircleShape else RoundedCornerShape(pack.radius)
    val symbol = symbolFor(app.pkg)
    val bitmap = remember(app.pkg, app.icon, app.banner) { app.icon ?: app.banner }
    val accent = if (pack.neon) style.neon ?: remember(app.pkg) { app.icon?.asAndroidBitmap()?.dominant() } ?: hexColour(DEFAULT_NEON)!! else Color.White
    val ringColour = if (pack.neon) accent else pack.ring
    val fills = pack.plate == null && !pack.duo && symbol == null
    val plate: Brush? = when {
        pack.duo -> Brush.linearGradient(listOf(style.duoFrom, style.duoTo))
        pack.plate != null -> Brush.linearGradient(listOf(pack.plate, pack.plate))
        symbol != null -> Brush.verticalGradient(listOf(Color(0xFF2E3440), Color(0xFF1A1D24)))
        else -> null
    }
    val tilt = if (pack.tilt) (if ((app.pkg.hashCode() and 1) == 0) -3f else 3f) else 0f
    val ink = if (pack.plate != null && pack.plate.alpha > 0.5f && pack.plate.luminance() > 0.6f) Color(0xFF1C1C1C) else Color.White
    Column(Modifier.width(w), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
                .packShadow(pack.shadow, if (pack.neon) accent else null, shape)
                .size(tile.width, tile.height)
                .graphicsLayer { rotationZ = tilt }
                .onFocusChanged { focused = it.isFocused }
                .then(if (jiggle != null) Modifier.wobble(jiggle) else Modifier),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = pack.focusScale),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent, focusedContainerColor = Color.Transparent,
                contentColor = Color.White, focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = if (ringColour != null && pack.ringWidth > 0.dp) Border(BorderStroke(pack.ringWidth, ringColour), shape = shape) else Border.None,
                focusedBorder = Border(BorderStroke(2.dp, Color.White), inset = if (round) 3.dp else 0.dp, shape = shape),
            ),
        ) {
            Box(Modifier.fillMaxSize().clip(shape).then(if (plate != null) Modifier.background(plate) else Modifier), contentAlignment = Alignment.Center) {
                val artModifier = if (fills) Modifier.fillMaxSize() else Modifier.fillMaxSize(pack.inner.takeIf { symbol == null } ?: 0.48f)
                when {
                    symbol != null -> Image(symbol, app.label, artModifier, colorFilter = ColorFilter.tint(if (pack.neon) accent else ink))
                    bitmap != null -> {
                        val wideBanner = !round && fills && app.banner != null
                        Image(
                            if (wideBanner) app.banner!! else bitmap, app.label,
                            artModifier.clip(if (fills) shape else if (round) CircleShape else RoundedCornerShape(10.dp)),
                            contentScale = if (fills) ContentScale.Crop else ContentScale.Fit,
                            colorFilter = when (pack.art) { Art.MONO -> Grey; Art.DUO -> GreyLight; else -> null },
                        )
                    }
                    else -> Txt(app.label.take(1).uppercase(), if (round) 26.sp else 30.sp, FontWeight.Medium, color = if (pack.neon) accent else ink, shadow = false)
                }
                if (pack.gloss) Box(
                    Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0x44FFFFFF), Color.Transparent, Color(0x33000000)))),
                )
                if (badge != null) {
                    Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 7.dp, vertical = 1.dp)) {
                        Txt(badge, 13.sp, FontWeight.Bold, shadow = false)
                    }
                }
                if (busy) OpeningCover(if (round) "\u2026" else "Opening\u2026")
            }
        }
        if (round) {
            // The focused icon grows and its ring stands out from it: the name has to clear both.
            Spacer(Modifier.height(16.dp))
            if (edit != null) EditChips(edit, Modifier.height(10.dp).wrapContentHeight(Alignment.Top, unbounded = true))
            else Txt(
                if (focused || labelAlways || app.pkg == ALL_APPS_TILE) app.label else " ", 12.sp, FontWeight.Medium,
                Modifier.height(10.dp).wrapContentHeight(Alignment.Top, unbounded = true)
                    .wrapContentWidth(unbounded = true).widthIn(max = if (labelAlways) 96.dp else 140.dp), alpha = if (focused) 1f else 0.8f, maxLines = 1, shadow = false,
            )
        } else {
            Spacer(Modifier.height(12.dp))
            if (edit != null) EditChips(edit)
            else Txt(if (focused || labelAlways || app.pkg == ALL_APPS_TILE) app.label else " ", 14.sp, FontWeight.Medium, maxLines = 1)
        }
    }
}
