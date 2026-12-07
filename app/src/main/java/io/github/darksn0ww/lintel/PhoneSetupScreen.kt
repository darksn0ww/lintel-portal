package io.github.darksn0ww.lintel

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URLEncoder

private const val OPEN_FOR = 10 * 60_000L

/** The TV's address on the home network. */
private fun homeAddress(): InetAddress? = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
        .flatMap { it.inetAddresses.toList() }
        .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
}.getOrNull()

private fun startServer(ctx: Context, address: InetAddress, token: String): SetupServer {
    val stored = File(ctx.filesDir, "config.json")
    fun read() = runCatching { JSONObject(stored.readText()) }.getOrDefault(JSONObject())
    fun write(config: JSONObject) {
        // The same check as for settings sent by the setup script: only a readable file replaces the old one.
        val incoming = File(ctx.cacheDir, "phone-config.json")
        incoming.writeText(config.toString(2))
        val ok = Config.accept(incoming, stored)
        incoming.delete()
        if (!ok) throw Refused("Those settings couldn't be read")
    }
    fun entities(): JSONArray {
        val ha = read().optJSONObject("homeAssistant") ?: return JSONArray()
        val home = HomeAssistant(ha.optString("url"), ha.optString("token"))
        val found = home.entityNames()
        val settings = home.settingsEntities()
        // "setting" is left out altogether if Home Assistant wouldn't say, so the page can warn.
        return JSONArray(found.map { (id, name) ->
            JSONObject().put("id", id).put("name", name).apply { if (settings != null) put("setting", id in settings) }
        })
    }
    fun configFavourites() = read().optJSONArray("favourites")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
    fun apps(): JSONArray {
        val own = listOf(WALLPAPER_TILE to "New wallpaper", SETUP_TILE to "Settings from phone")
        return JSONArray((Apps.load(ctx).all.map { it.pkg to it.label }.sortedBy { it.second.lowercase() } + own).map { (pkg, label) ->
            JSONObject().put("pkg", pkg).put("label", label)
        })
    }
    return SetupServer(address) { host ->
        SetupApp(
            token, host, { ctx.assets.open("setup.html").use { it.readBytes() } }, ::read, ::write, ::entities,
            diagnostics = { diagnosticReport(read(), aboutThisTv(ctx), recentExits(ctx)) },
            apps = ::apps,
            favourites = { Favourites.load(ctx, configFavourites()) },
            keepFavourites = { list -> Favourites.save(ctx, list, list) },
            places = { town ->
                placesFrom(Net.get("https://geocoding-api.open-meteo.com/v1/search?count=5&name=" + URLEncoder.encode(town, "UTF-8")))
            },
        )
    }
}

private fun qrCode(text: String): Bitmap {
    val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)
    val pixels = IntArray(bits.width * bits.height) { i ->
        if (bits[i % bits.width, i / bits.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, bits.width, bits.height, Bitmap.Config.ARGB_8888)
}

/** Open only while this is showing: Back, Home, the screensaver or ten minutes without a save closes it. */
@Composable
fun PhoneSetupScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val view = LocalView.current
    val owner = LocalLifecycleOwner.current
    val focus = remember { FocusRequester() }
    var address by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val server = remember { mutableStateOf<SetupServer?>(null) }

    BackHandler(onBack = onClose)
    DisposableEffect(Unit) {
        val token = newToken()
        val started = runCatching { startServer(ctx, homeAddress()!!, token) }.getOrNull()
        server.value = started
        if (started == null) failed = true else address = "http://${started.host}/#$token"
        view.keepScreenOn = true
        val stop = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) onClose() }
        owner.lifecycle.addObserver(stop)
        onDispose {
            owner.lifecycle.removeObserver(stop)
            view.keepScreenOn = false
            started?.close()
        }
    }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focus.requestFocus() }
        var until = System.currentTimeMillis() + OPEN_FOR
        var saves = 0
        while (System.currentTimeMillis() < until) {
            val now = server.value?.saves ?: 0
            // Someone is still working through it: the setup guide saves at each step.
            if (now != saves) {
                saves = now
                until = System.currentTimeMillis() + OPEN_FOR
            }
            saved = now > 0
            delay(1_000)
        }
        onClose()
    }

    val touch = LocalTouchDevice.current
    // A touchscreen has no Back key, so give it a button.
    Column(Modifier.fillMaxSize().background(screenColour())) {
    if (touch) BackBar(onClose, Modifier.padding(start = 60.dp))
    Row(
        Modifier.weight(1f).fillMaxWidth().focusRequester(focus).focusable().padding(60.dp, if (touch) 20.dp else 60.dp, 60.dp, 60.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(48.dp),
    ) {
        val code = remember(address) { address?.let { qrCode(it).asImageBitmap() } }
        if (code != null) {
            // Not smoothed: scaled up, each square has to stay sharp for the camera.
            Image(code, "Code to scan", Modifier.size(300.dp)
                .clip(RoundedCornerShape(if (LocalGoogle.current) 28.dp else 0.dp)).background(Color.White)
                .padding(if (LocalGoogle.current) 18.dp else 6.dp), filterQuality = FilterQuality.None)
        }
        Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Txt("Settings from your phone", 28.sp, if (LocalGoogle.current) FontWeight.Normal else FontWeight.Bold, shadow = false)
            if (failed) {
                Txt("Couldn't start. Is this device on your home network?", 16.sp, color = warnColour(), shadow = false)
            } else {
                Txt("Scan the code with your phone's camera. Your phone needs to be on the same Wi-Fi.", 16.sp, lineHeight = 22.sp, shadow = false)
                Txt(address?.substringBefore('#').orEmpty(), 14.sp, alpha = 0.6f, shadow = false)
                Txt("Something not working? Choose Report a problem at the bottom of the page.", 14.sp, alpha = 0.8f, lineHeight = 19.sp, shadow = false)
                if (saved) Txt(
                    if (touch) "Saved ✓  When you've finished on your phone, tap Back." else "Saved ✓  When you've finished on your phone, press Back.", 18.sp,
                    if (LocalGoogle.current) FontWeight.Medium else FontWeight.SemiBold,
                    color = if (LocalGoogle.current) Tone.Good else Color(0xFF30D158), shadow = false,
                )
                Txt(
                    "The connection isn't encrypted, so only use it on a network you trust. It closes when you leave this screen.",
                    13.sp, alpha = 0.7f, lineHeight = 18.sp, shadow = false,
                )
            }
        }
    }
    }
}
