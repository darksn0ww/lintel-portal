package io.github.darksn0ww.lintel

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** `autoUpdate` is on, but Android hasn't been told this app may install: only then is there anything to ask. */
fun needsInstallPermission(ctx: Context, cfg: Config): Boolean =
    cfg.autoUpdate && cfg.updateCheck && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !ctx.packageManager.canRequestPackageInstalls()

private fun asked(ctx: Context) = File(ctx.filesDir, "asked-install-permission")
fun alreadyAsked(ctx: Context) = asked(ctx).exists()

/** Asked once. Allowing happens on the TV's own settings screen; the app can't grant itself anything. */
@Composable
fun InstallPermissionPrompt(ctx: Context, onDone: () -> Unit) {
    val notNow = remember { FocusRequester() }
    fun done() {
        runCatching { asked(ctx).writeText("") }
        onDone()
    }
    Dialog(onDismissRequest = ::done) {
        Column(
            Modifier.width(420.dp).dialogBox().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DialogTitle("Update automatically?")
            val listedAs = remember { ctx.applicationInfo.loadLabel(ctx.packageManager).toString() }
            Txt(
                "New releases can install while the screensaver is on. To allow it, switch on \"$listedAs\" " +
                    "in the list on the next screen, then press the Home button.",
                14.sp, color = bodyColour(), lineHeight = 19.sp, shadow = false,
            )
            if (Build.MANUFACTURER.equals("TCL", ignoreCase = true)) {
                Txt(
                    "TCL TVs don't restart the Home button after an update. Only allow this if you run the watchdog.",
                    13.sp, color = warnColour(), lineHeight = 18.sp, shadow = false,
                )
            }
            DialogButtons {
                PromptButton("Not now", Modifier.focusRequester(notNow), ::done)
                PromptButton("Open settings", Modifier) {
                    openInstallSettings(ctx)
                    done()
                }
            }
        }
        // The safe choice has the focus, so a stray press of OK changes nothing.
        val touch = LocalTouchDevice.current // a finger needs no highlighted button
        LaunchedEffect(Unit) {
            delay(80)
            if (!touch) runCatching { notNow.requestFocus() }
        }
    }
}

/** Install a newer release now. Android may ask once more; without its permission, that comes first. */
@Composable
fun UpdateNowPrompt(ctx: Context, version: String, onDone: () -> Unit) {
    val cancel = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val allowed = ctx.packageManager.canRequestPackageInstalls()
    Dialog(onDismissRequest = onDone) {
        Column(
            Modifier.width(460.dp).dialogBox().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DialogTitle("Update to $version?")
            Txt(
                if (allowed) "The new release is downloaded, checked and installed. Your settings are kept."
                else "First Android needs your permission to install it. Switch it on for " +
                    "\"${ctx.applicationInfo.loadLabel(ctx.packageManager)}\", then choose Update again.",
                14.sp, color = bodyColour(), lineHeight = 19.sp, shadow = false,
            )
            if (Build.MANUFACTURER.equals("TCL", ignoreCase = true)) {
                Txt(
                    "TCL TVs may not restart the Home button after an update. The watchdog does it for you.",
                    13.sp, color = warnColour(), lineHeight = 18.sp, shadow = false,
                )
            }
            if (status.isNotEmpty()) Txt(status, 13.sp, color = warnColour(), lineHeight = 18.sp, shadow = false)
            DialogButtons {
                PromptButton("Not now", Modifier.focusRequester(cancel), onDone)
                if (!allowed) {
                    PromptButton("Open settings", Modifier) {
                        openInstallSettings(ctx)
                        onDone()
                    }
                } else {
                    PromptButton(if (busy) "Working\u2026" else "Update", Modifier) {
                        if (busy) return@PromptButton
                        busy = true
                        status = ""
                        scope.launch {
                            status = withContext(Dispatchers.IO) { AutoUpdate.updateNow(ctx.applicationContext, version) }.orEmpty()
                            busy = false
                        }
                    }
                }
            }
        }
        val touch = LocalTouchDevice.current // a finger needs no highlighted button
        LaunchedEffect(Unit) {
            delay(80)
            if (!touch) runCatching { cancel.requestFocus() }
        }
    }
}

private fun openInstallSettings(ctx: Context) {
    runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** A new wallpaper costs an Unsplash request, and a free key has only so many an hour. */
@Composable
fun ShufflePrompt(ctx: Context, onConfirm: () -> Unit, onDone: () -> Unit) {
    val cancel = remember { FocusRequester() }
    Dialog(onDismissRequest = onDone) {
        Column(
            Modifier.width(520.dp).dialogBox().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DialogTitle("New wallpaper?")
            Txt("This will use one of your limited Unsplash API calls.", 14.sp, color = bodyColour(), lineHeight = 19.sp, shadow = false)
            DialogButtons {
                PromptButton("Cancel", Modifier.focusRequester(cancel), onDone)
                PromptButton("Change it", Modifier) { onConfirm(); onDone() }
                PromptButton("Change, don't ask again", Modifier) {
                    skipShuffleWarningFromNow(ctx)
                    onConfirm()
                    onDone()
                }
            }
        }
        val touch = LocalTouchDevice.current // a finger needs no highlighted button
        LaunchedEffect(Unit) {
            delay(80)
            if (!touch) runCatching { cancel.requestFocus() }
        }
    }
}

@Composable
private fun DialogTitle(title: String) =
    if (LocalGoogle.current) Txt(title, 22.sp, FontWeight.Normal, shadow = false)
    else Txt(title, 20.sp, FontWeight.SemiBold, shadow = false)

@Composable
private fun bodyColour() = if (LocalGoogle.current) Tone.Soft else Color.White

/** A dialog's buttons: at the right in the Google look. */
@Composable
private fun DialogButtons(content: @Composable RowScope.() -> Unit) {
    if (LocalGoogle.current) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp, Alignment.End), content = content)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun PromptButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    MenuButton(onClick, modifier, flat = true) { MenuText(label, 14.sp, Modifier.padding(18.dp, 10.dp)) }
}
