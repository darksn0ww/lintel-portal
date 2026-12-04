package io.github.darksn0ww.lintel

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api

// What a touchscreen needs that a remote doesn't: buttons where the remote has keys.

/** True on a device with a touchscreen and no TV launcher (a Portal): there is no remote, so buttons are shown. */
val LocalTouchDevice = staticCompositionLocalOf { false }

/**
 * The package whose app was just opened, so its tile can say so while the app starts. Not static:
 * it changes with each tap, and only the tiles read it, so only they are drawn again.
 */
val LocalOpening = compositionLocalOf<String?> { null }

/** A TV (Google TV, Android TV or Fire TV): its behaviour stays as it always was. */
fun isTv(pm: PackageManager): Boolean = onFireTv || pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

/** Not a TV and has a touchscreen, such as a Facebook Portal. A TV with neither feature is still treated as a TV. */
fun isTouchDevice(pm: PackageManager): Boolean = !isTv(pm) && pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)

/** How to open [pkg]: its TV launcher entry, or on a device that isn't a TV its ordinary one. */
fun launchIntentFor(pm: PackageManager, pkg: String): Intent? =
    pm.getLeanbackLaunchIntentForPackage(pkg) ?: if (isTv(pm)) null else pm.getLaunchIntentForPackage(pkg)

/** A way back from a full screen. */
@Composable
fun BackBar(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.padding(top = 10.dp, bottom = 6.dp)) {
        MenuButton(onBack) { MenuText("\u2039  Back", 15.sp, Modifier.padding(18.dp, 9.dp)) }
    }
}

/** "Done" next to a heading while favourites are being changed: as big as Back, so a finger finds it. */
@Composable
fun DoneChip(onClick: () -> Unit) {
    MenuButton(onClick) { MenuText("Done", 15.sp, Modifier.padding(22.dp, 9.dp)) }
}

/** Move left, remove, move right, under a favourite while they are being rearranged; null where it can't go. */
class TileEdit(val left: (() -> Unit)?, val right: (() -> Unit)?, val remove: () -> Unit)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EditChips(edit: TileEdit, modifier: Modifier = Modifier) {
    Row(modifier.wrapContentWidth(unbounded = true), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        listOf(Triple("\u25C0", "Move left", edit.left), Triple("\u2715", "Remove", edit.remove), Triple("\u25B6", "Move right", edit.right)).forEach { (label, name, act) ->
            // The first can't go left nor the last right: a gap keeps the others where they were.
            if (act == null) { Spacer(Modifier.size(44.dp)); return@forEach }
            Surface(
                onClick = act,
                modifier = Modifier.size(44.dp).semantics { contentDescription = name },
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                colors = ClickableSurfaceDefaults.colors(containerColor = Color(0x66FFFFFF), focusedContainerColor = Color.White),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Txt(label, 16.sp, FontWeight.Bold, shadow = false) }
            }
        }
    }
}

/** Over a tile whose app is starting, so a slow start doesn't look like a tap that did nothing. */
@Composable
fun OpeningCover(text: String = "Opening\u2026") {
    Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
        Txt(text, 13.sp, FontWeight.SemiBold, shadow = false)
    }
}
