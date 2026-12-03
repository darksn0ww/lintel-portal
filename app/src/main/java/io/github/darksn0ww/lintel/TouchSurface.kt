@file:OptIn(ExperimentalTvMaterial3Api::class)

package io.github.darksn0ww.lintel

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.tv.material3.ClickableSurfaceBorder
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceScale
import androidx.tv.material3.ClickableSurfaceShape
import androidx.tv.material3.ExperimentalTvMaterial3Api

/**
 * The TV library's button, which answers the remote but not a finger, with a tap (and a long press)
 * added so that a device with a touchscreen, such as a Facebook Portal, works too.
 */
@Composable
fun Surface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: ClickableSurfaceShape = ClickableSurfaceDefaults.shape(),
    colors: ClickableSurfaceColors = ClickableSurfaceDefaults.colors(),
    scale: ClickableSurfaceScale = ClickableSurfaceDefaults.scale(),
    border: ClickableSurfaceBorder = ClickableSurfaceDefaults.border(),
    content: @Composable BoxScope.() -> Unit,
) {
    val tap by rememberUpdatedState(onClick)
    val hold by rememberUpdatedState(onLongClick)
    val holds = onLongClick != null
    androidx.tv.material3.Surface(
        onClick = onClick,
        // Without a long press of its own, a slow tap is still a tap.
        modifier = modifier.pointerInput(holds) {
            detectTapGestures(onTap = { tap() }, onLongPress = if (holds) ({ hold?.invoke() }) else null)
        },
        onLongClick = onLongClick,
        shape = shape, colors = colors, scale = scale, border = border,
        content = content,
    )
}
