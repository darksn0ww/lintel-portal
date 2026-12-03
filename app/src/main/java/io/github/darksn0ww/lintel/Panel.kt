package io.github.darksn0ww.lintel

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Power
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val Grey = Color(0xFF2C2C2E)
private val SideColor = Color(0xFF1C1C1E)
private val Glass = Color(0x1FFFFFFF) // a tile that is off
private val Round = Color(0x33FFFFFF) // a button or badge on glass
private val Dim = Color(0xFFC7C7CC)
private val Ink = Color(0xFF1C1C1E) // text on a white tile
private val Backdrop = listOf(Color(0xFF3B3F63), Color(0xFF2A2740), Color(0xFF17151F))
private val Amber = Color(0xFFFF9F0A)
private val Cool = Color(0xFF64D2FF)

private fun tint(h: Heating, idle: Color) = if (h.active) Amber else if (h.cooling) Cool else idle

private class PanelModel(
    val cfg: HaConfig,
    val state: PanelState?,
    val map: ImageBitmap?,
    val heating: Heating?,
    val stale: String?,
    val problem: String?,
    val start: () -> Unit,
    val pause: () -> Unit,
    val dock: () -> Unit,
    val toggle: (HaDevice) -> Unit,
    val target: Double?, // the temperature just asked for, until the thermostat reports it
    val adjust: ((up: Boolean) -> Unit)?, // null while heating can't be changed from here
    val chooseRooms: (() -> Unit)?,
    val emptyBin: () -> Unit,
) {
    val emptying = state?.emptying
    fun on(d: HaDevice) = state?.devices?.firstOrNull { it.device == d }?.on
    val lightsOn = cfg.devices.count { on(it) == true && it.entity.startsWith("light.") }
    val vacuum = state?.vacuum?.state?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }
}

/** What the smart home shows and does, kept up to date while it is on screen. */
@Composable
private fun rememberPanelModel(cfg: HaConfig, heating: HeatingState?, onHeatingChanged: () -> Unit): PanelModel {
    val home = remember(cfg) { SmartHome(cfg) }
    var state by remember { mutableStateOf<PanelState?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    val scope = rememberCoroutineScope()
    val map = state?.map
    LaunchedEffect(map) {
        if (map == null) return@LaunchedEffect
        picture = withContext(Dispatchers.IO) {
            home.mapImage(map)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.trimmed()?.asImageBitmap() }
        } ?: picture
    }
    // Only while on screen: not behind another app or the screensaver.
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(home, reload, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                state = withContext(Dispatchers.IO) { home.read() }
                delay(4_000)
            }
        }
    }
    fun command(run: () -> String?) {
        scope.launch {
            failed = withContext(Dispatchers.IO) { run() }
            delay(800) // give Home Assistant a moment to see the change
            reload++
        }
    }

    val reading = heating as? HeatingState.Reading
    var target by remember { mutableStateOf<Double?>(null) }
    var rooms by remember { mutableStateOf<List<VacuumRoom>?>(null) } // set while choosing rooms
    val current = reading?.heating
    // Presses are gathered up, and only the temperature you settle on is sent.
    LaunchedEffect(target) {
        val wanted = target ?: return@LaunchedEffect
        val h = current ?: return@LaunchedEffect
        delay(900)
        failed = withContext(Dispatchers.IO) { home.setTemperature(wanted, h.min, h.max) }
        if (failed == null) {
            delay(2_000)
            onHeatingChanged()
            delay(30_000) // give up waiting for it to be reported back
        }
        target = null
    }
    LaunchedEffect(current?.target) { if (current?.target == target) target = null }
    // A range (heat and cool) needs two numbers, and "off" has none: neither is adjusted here.
    val adjustable = cfg.heatingControl && source(cfg) && current?.target != null && current.upperTarget == null &&
        reading.problem == null
    val model = PanelModel(
        cfg, state, picture, reading?.heating, reading?.problem, failed ?: state?.problem,
        start = { command { home.vacuum("start") } },
        pause = { command { home.vacuum("pause") } },
        dock = { command { home.vacuum("return_to_base") } },
        emptyBin = {
            val emptying = state?.emptying == true
            // The dock can only empty a vacuum that is sitting in it.
            if (!emptying && state?.vacuum?.state != "docked") failed = "Send the vacuum to its dock before emptying it"
            else command { home.emptyBin(start = !emptying) }
        },
        toggle = { d -> state?.devices?.firstOrNull { it.device == d }?.on?.let { on -> command { home.set(d, !on) } } },
        target = target,
        adjust = if (!adjustable) null else ({ up ->
            val h = current!!
            target = nextTarget(target ?: h.target!!, up, h.min, h.max)
        }),
        chooseRooms = if (cfg.vacuum.isBlank()) null else ({
            val blocked = roomsBlocked(state?.floor, state?.selectedFloor)
            if (blocked != null) failed = blocked else scope.launch {
                val found = withContext(Dispatchers.IO) { home.rooms(state?.selectedFloor) }
                if (found.isEmpty()) failed = "no rooms to choose from" else rooms = found
            }
        }),
    )
    rooms?.let { found ->
        RoomPicker(found, state?.selectedFloor, onClose = { rooms = null }) { ids ->
            rooms = null
            command { home.cleanRooms(ids) }
        }
    }
    return model
}

/**
 * A column on the right that expands to the whole screen. A dialog, so the remote stays inside it.
 * Back shrinks an expanded panel first, then closes it. Heating is read-only unless
 * `heatingControl` is on. [onHeatingChanged] asks for a fresh heating reading.
 *
 * On a touchscreen (a Portal) it is drawn over the home screen instead: a dialog there is kept clear
 * of the bars at the top and bottom, so the expanded panel wouldn't reach the edges, and there is no
 * remote to keep inside it. It has a close button, a tap beside the side panel closes it, and Back works too.
 */
@Composable
fun SmartHomePanel(cfg: HaConfig, heating: HeatingState?, onHeatingChanged: () -> Unit, onClose: () -> Unit) {
    val touch = LocalTouchDevice.current
    var expanded by remember { mutableStateOf(false) }
    val sideSize = remember { FocusRequester() }
    val fullSize = remember { FocusRequester() }
    // Both layouts are kept, so expanding only fades between them. Building one mid-animation
    // stalled it. The full screen is built just after the panel opens, so opening stays quick.
    var warm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(600)
        warm = true
    }

    val model = rememberPanelModel(cfg, heating, onHeatingChanged)
    fun resize() {
        expanded = !expanded
    }
    fun back() = if (expanded) resize() else onClose()

    @Composable
    fun Panel() {
        // Expanding grows the panel's background out to the edges while the contents cross over.
        // One filled rectangle and two fades, all in the draw phase: anything more drops frames.
        val progress = animateFloatAsState(if (expanded) 1f else 0f, tween(360, easing = FastOutSlowInEasing), label = "size")
        Box(
            Modifier.fillMaxSize().drawBehind {
                val p = progress.value
                val inset = 12.dp.toPx() * (1 - p)
                val left = (size.width - 408.dp.toPx()) * (1 - p)
                drawRoundRect(
                    Brush.linearGradient(Backdrop, Offset(left, inset), Offset(size.width, size.height)), Offset(left, inset),
                    Size(size.width - left - inset, size.height - 2 * inset), CornerRadius(30.dp.toPx() * (1 - p)),
                )
            },
        ) {
            // A finger can't press Back on a Portal: a tap beside the side panel closes it.
            Layer(shown = !expanded, alpha = { (1 - progress.value * 2).coerceIn(0f, 1f) }, panelWidth = 408.dp, onOutside = onClose) {
                SidePanel(model, Modifier.focusRequester(sideSize), ::resize, onClose)
            }
            if (warm || expanded) {
                Layer(shown = expanded, alpha = { (progress.value * 2 - 1).coerceIn(0f, 1f) }) {
                    FullHome(model, Modifier.focusRequester(fullSize), ::resize, onClose)
                }
            }
        }
    }

    if (touch) {
        BackHandler { back() }
        // Above the rest of the home screen, which it dims as a dialog would.
        Box(Modifier.fillMaxSize().zIndex(10f).background(Color(0x99000000))) { Panel() }
        return
    }
    Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Panel()
        // Always start on expand / shrink, never on a control: a second press of OK on the heating
        // card must not start the vacuum or switch something.
        LaunchedEffect(expanded) {
            delay(80)
            runCatching { (if (expanded) fullSize else sideSize).requestFocus() }
        }
    }
}

/** False inside the hidden layout. Read by every button: lists don't pass a parent's focus rule on. */
private val LocalReachable = compositionLocalOf { true }

/**
 * One of the two layouts. While not [shown] neither the remote nor a finger can reach it: the shown one
 * is kept on top and takes every touch, so a tap never lands on a button that has faded out. A tap
 * outside the [panelWidth] at the right goes to [onOutside].
 */
@Composable
private fun Layer(
    shown: Boolean, alpha: () -> Float, panelWidth: Dp? = null, onOutside: () -> Unit = {}, content: @Composable () -> Unit,
) {
    val outside by rememberUpdatedState(onOutside)
    Box(
        Modifier.fillMaxSize().zIndex(if (shown) 1f else 0f)
            .then(
                if (!shown) Modifier else Modifier.pointerInput(panelWidth) {
                    detectTapGestures { at -> if (panelWidth != null && at.x < size.width - panelWidth.toPx()) outside() }
                },
            )
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                this.alpha = alpha()
            },
        contentAlignment = Alignment.CenterEnd,
    ) { CompositionLocalProvider(LocalReachable provides shown, content = content) }
}

/** On a touchscreen a button is at least [touch] across, so a finger finds it; the remote keeps [tv]. */
@Composable
private fun sized(tv: Dp, touch: Dp = 46.dp) = if (LocalTouchDevice.current) maxOf(tv, touch) else tv

// ---------- Side panel ----------

@Composable
private fun SidePanel(m: PanelModel, sizing: Modifier, onExpand: () -> Unit, onClose: () -> Unit) {
    val touch = LocalTouchDevice.current
    Column(
        Modifier.padding(12.dp).width(396.dp).fillMaxHeight().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt("Home", 24.sp, FontWeight.Bold, shadow = false)
                summary(m).takeIf { it.isNotEmpty() }?.let { Txt(it, 12.sp, FontWeight.Medium, color = Dim, maxLines = 1, shadow = false) }
            }
            RoundButton(Icons.Filled.OpenInFull, "Expand to full screen", sizing, sized(36.dp), Round, onExpand)
            // The remote has Back; a finger needs a button.
            if (touch) {
                Spacer(Modifier.width(10.dp))
                RoundButton(Icons.Filled.Close, "Close", Modifier, sized(36.dp), Round, onClose)
            }
        }

        m.heating?.let { h ->
            Row(
                Modifier.fillMaxWidth().height(76.dp).background(Glass, RoundedCornerShape(20.dp)).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Dial(h, 54.dp, 5.dp) { Txt(deg(h.current), 13.sp, FontWeight.Bold, shadow = false) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Txt(h.zone, 14.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
                    Txt(heatingLine(h), 12.sp, FontWeight.SemiBold, color = tint(h, Dim), maxLines = 1, shadow = false)
                    val extra = listOfNotNull(
                        h.nextAt?.let { "Next ${clockTime(it)} → ${deg(h.nextTarget)}" },
                        h.humidity?.let { "${it.roundToInt()}% humidity" },
                    ).joinToString(" · ")
                    Txt(m.target?.let { "Setting ${deg(it)}…" } ?: m.stale?.let { "Stale · $it" } ?: extra, 11.sp, color = Dim, maxLines = 1, shadow = false)
                }
                m.adjust?.let { adjust ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoundButton(Icons.Filled.Remove, "Cooler", Modifier, sized(34.dp, 42.dp), Round) { adjust(false) }
                        RoundButton(Icons.Filled.Add, "Warmer", Modifier, sized(34.dp, 42.dp), Round) { adjust(true) }
                    }
                }
            }
        }

        if (m.cfg.vacuum.isNotBlank()) {
            // Without lights or plugs the vacuum gets the rest of the panel.
            val size = if (m.cfg.devices.isEmpty()) Modifier.weight(1f) else Modifier.height(180.dp)
            Column(size.fillMaxWidth().background(Glass, RoundedCornerShape(20.dp)).padding(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt("Robot", 14.sp, FontWeight.SemiBold, Modifier.weight(1f), shadow = false)
                    VacuumStatus(m)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxSize()) {
                    MapTile(m.map, Color(0x40000000), Modifier.weight(1f).fillMaxHeight())
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                        // With a dock that empties, four buttons: two by two, as four don't fit in a column.
                        val emptying = m.emptying
                        val round = if (emptying == null) sized(36.dp, 50.dp) else sized(46.dp, 50.dp)
                        val buttons: List<@Composable () -> Unit> = listOfNotNull(
                            { RoundButton(Icons.Filled.PlayArrow, "Start cleaning", Modifier, round, Color(0xFF0A84FF), m.start) },
                            { RoundButton(Icons.Filled.Pause, "Pause", Modifier, round, Round, m.pause) },
                            { RoundButton(Icons.Filled.Home, "Return to dock", Modifier, round, Round, m.dock) },
                            if (emptying == null) null else ({
                                RoundButton(
                                    Icons.Filled.Delete, if (emptying) "Stop emptying" else "Empty dustbin", Modifier, round,
                                    if (emptying) Color(0xFF30A14E) else Round, m.emptyBin,
                                )
                            }),
                        )
                        buttons.chunked(if (emptying == null) 1 else 2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { it() } }
                        }
                    }
                }
            }
        }

        if (m.cfg.devices.isNotEmpty()) {
            DeviceGrid(m, Modifier.fillMaxWidth().weight(1f))
        }

        m.problem?.let { Problem(it) }
    }
}

/** Two tiles across, as in Apple's Home app. */
@Composable
private fun DeviceGrid(m: PanelModel, modifier: Modifier, columns: Int = 2) {
    LazyColumn(modifier, contentPadding = PaddingValues(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(m.cfg.devices.chunked(columns)) { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { d -> DeviceTile(d, m.on(d), Modifier.weight(1f).height(sized(54.dp, 64.dp))) { m.toggle(d) } }
                repeat(columns - pair.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------- Full screen ----------

@Composable
private fun FullHome(m: PanelModel, sizing: Modifier, onShrink: () -> Unit, onClose: () -> Unit) {
    // A touchscreen gets the columns shared out across the whole width and bigger controls; the TV
    // keeps the layout its remote was tuned on.
    val touch = LocalTouchDevice.current
    Column(Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = if (touch) 20.dp else 24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("Home", 34.sp, FontWeight.Bold, Modifier.weight(1f), shadow = false)
            RoundButton(Icons.Filled.CloseFullscreen, "Shrink to side panel", sizing, sized(36.dp), Round, onShrink)
            if (touch) {
                Spacer(Modifier.width(12.dp))
                RoundButton(Icons.Filled.Close, "Close", Modifier, sized(36.dp), Round, onClose)
            }
        }
        Spacer(Modifier.height(10.dp))
        // What's going on, at a glance.
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            m.heating?.let { Chip(Icons.Filled.Thermostat, Color(0xFFFF9F0A), "Climate", deg(it.current)) }
            if (m.cfg.devices.isNotEmpty()) {
                val on = m.cfg.devices.count { m.on(it) == true }
                Chip(Icons.Filled.Lightbulb, Color(0xFFFFCC00), "Lights & plugs", if (on == 0) "All off" else "$on on")
            }
            m.vacuum?.let { Chip(Icons.Filled.CleaningServices, Color(0xFF64D2FF), "Robot", it) }
        }
        Spacer(Modifier.height(16.dp))
        // A weight, not the full height, so a problem line below still has room.
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            m.heating?.let { h ->
                Section("Climate", if (touch) Modifier.weight(1f) else Modifier.width(228.dp)) {
                    Column(
                        Modifier.fillMaxSize().background(Glass, RoundedCornerShape(24.dp)).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Txt(h.zone, if (touch) 17.sp else 15.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
                        // On a touchscreen the dial sits in the middle of the card, not at the top.
                        if (touch) Spacer(Modifier.weight(1f)) else Spacer(Modifier.height(8.dp))
                        Dial(h, if (touch) 196.dp else 164.dp, if (touch) 17.dp else 15.dp) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (h.active || h.cooling) {
                                    Txt(if (h.cooling) "COOLING" else "HEATING", 11.sp, FontWeight.Bold, color = tint(h, Dim), shadow = false)
                                }
                                Txt(deg(h.current), if (touch) 42.sp else 36.sp, FontWeight.SemiBold, shadow = false)
                                Txt(setting(h), if (touch) 14.sp else 12.sp, FontWeight.Medium, color = Dim, shadow = false)
                            }
                        }
                        m.adjust?.let { adjust ->
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                RoundButton(Icons.Filled.Remove, "Cooler", Modifier, sized(38.dp, 50.dp), Round) { adjust(false) }
                                Txt(deg(m.target ?: h.target), 20.sp, FontWeight.SemiBold, shadow = false)
                                RoundButton(Icons.Filled.Add, "Warmer", Modifier, sized(38.dp, 50.dp), Round) { adjust(true) }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        h.nextAt?.let { Line("Next", "${clockTime(it)} → ${deg(h.nextTarget)}") }
                        h.humidity?.let { Line("Humidity", "${it.roundToInt()}%") }
                        m.stale?.let { Line("Stale", it) }
                    }
                }
            }
            if (m.cfg.vacuum.isNotBlank()) {
                Section("Robot", if (touch) Modifier.weight(1.3f) else Modifier.width(300.dp), trailing = { VacuumStatus(m) }) {
                    Column(Modifier.fillMaxSize().background(Glass, RoundedCornerShape(24.dp)).padding(12.dp)) {
                        MapTile(m.map, Color(0x40000000), Modifier.fillMaxWidth().weight(1f))
                        Spacer(Modifier.height(10.dp))
                        m.chooseRooms?.let {
                            PillButton("Clean rooms…", Modifier.fillMaxWidth(), Round, it)
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton("Start", Modifier.weight(1f), Color(0xFF0A64D6), m.start)
                            PillButton("Pause", Modifier.weight(1f), Round, m.pause)
                            PillButton("Dock", Modifier.weight(1f), Round, m.dock)
                            m.emptying?.let {
                                PillButton(if (it) "Stop" else "Empty", Modifier.weight(1f), Round, m.emptyBin)
                            }
                        }
                    }
                }
            }
            if (m.cfg.devices.isNotEmpty()) {
                // With no climate or robot beside them, the lights have the room for three across.
                val alone = m.heating == null && m.cfg.vacuum.isBlank()
                Section("Lights & plugs", Modifier.weight(if (touch) 1.2f else 1f)) {
                    DeviceGrid(m, Modifier.fillMaxSize(), columns = if (touch && alone) 3 else 2)
                }
            } else if (m.state?.care?.isNotEmpty() == true) {
                Section("Robot care", Modifier.weight(1f)) {
                    val care = m.state.care
                    // On a touchscreen the cards share out the column's height instead of bunching at the top.
                    val fill = touch && care.size <= 6
                    Column(if (fill) Modifier.fillMaxSize() else Modifier, verticalArrangement = Arrangement.spacedBy(if (touch) 10.dp else 8.dp)) {
                        care.forEach { (name, left) ->
                            Column(
                                (if (fill) Modifier.weight(1f) else Modifier).fillMaxWidth().background(Glass, RoundedCornerShape(20.dp))
                                    .padding(if (touch) 18.dp else 14.dp, 10.dp),
                                verticalArrangement = if (fill) Arrangement.Center else Arrangement.Top,
                            ) {
                                Txt(name, if (touch) 14.sp else 12.sp, FontWeight.Medium, color = Dim, maxLines = 1, shadow = false)
                                Txt(left, if (touch) 26.sp else 20.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
                            }
                        }
                    }
                }
            }
        }
        m.problem?.let {
            Spacer(Modifier.height(8.dp))
            Problem(it)
        }
    }
}

/** A rounded label with an icon, along the top of the full screen. */
@Composable
private fun Chip(icon: ImageVector, color: Color, title: String, value: String) {
    Row(
        Modifier.background(Glass, RoundedCornerShape(26.dp)).padding(start = 8.dp, end = 16.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val touch = LocalTouchDevice.current
        Box(Modifier.size(if (touch) 34.dp else 30.dp).background(Round, CircleShape), contentAlignment = Alignment.Center) {
            Image(icon, null, Modifier.size(if (touch) 19.dp else 17.dp), colorFilter = ColorFilter.tint(color))
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Txt(title, if (touch) 13.sp else 12.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
            Txt(value, if (touch) 12.sp else 11.sp, FontWeight.Medium, color = Dim, maxLines = 1, shadow = false)
        }
    }
}

private fun summary(m: PanelModel) = listOfNotNull(
    m.lightsOn.takeIf { it > 0 }?.let { lights(it) },
    m.vacuum?.let { "Robot ${it.lowercase()}" },
).joinToString(" · ")

// ---------- Google TV style: the smart home as a page ----------

private val GoogleTile = Color(0xFF303134)
private val GoogleSoft = Color(0xFFC4C7C5)

/** The Google TV style's Smart home tab: tiles after Google's Home app. [show] is what, in order. */
@Composable
fun SmartPage(cfg: HaConfig, heating: HeatingState?, show: List<String>, onHeatingChanged: () -> Unit) {
    val m = rememberPanelModel(cfg, heating, onHeatingChanged)
    Column(Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Heating and vacuum sit side by side; lights and plugs run underneath, in the chosen order.
        val cards = show.filter { it == "heating" && m.heating != null || it == "vacuum" && m.cfg.vacuum.isNotBlank() }
        val lights = "lights" in show && m.cfg.devices.isNotEmpty()
        val lightsFirst = lights && show.indexOf("lights") == 0
        if (lightsFirst) GoogleDevices(m)
        if (cards.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                cards.forEach { if (it == "heating") GoogleClimate(m) else GoogleVacuum(m) }
            }
        }
        if (lights && !lightsFirst) GoogleDevices(m)
        m.problem?.let { Problem(it) }
    }
}

@Composable
private fun GoogleClimate(m: PanelModel) {
    val h = m.heating ?: return
    Column(Modifier.width(280.dp).height(196.dp).background(GoogleTile, RoundedCornerShape(28.dp)).padding(18.dp)) {
        Txt(h.zone, 14.sp, FontWeight.Medium, color = GoogleSoft, maxLines = 1, shadow = false)
        Txt(deg(h.current), 46.sp, FontWeight.Normal, lineHeight = 52.sp, shadow = false)
        Txt(heatingLine(h), 13.sp, color = if (h.active) Tone.Warm else tint(h, GoogleSoft), maxLines = 1, shadow = false)
        h.humidity?.let { Txt("${it.roundToInt()}% humidity", 12.sp, color = GoogleSoft, shadow = false) }
        Spacer(Modifier.weight(1f))
        m.adjust?.let { adjust ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RoundButton(Icons.Filled.Remove, "Cooler", Modifier, 40.dp, Round) { adjust(false) }
                Txt(deg(m.target ?: h.target), 20.sp, FontWeight.Medium, shadow = false)
                RoundButton(Icons.Filled.Add, "Warmer", Modifier, 40.dp, Round) { adjust(true) }
            }
        }
    }
}

@Composable
private fun GoogleVacuum(m: PanelModel) {
    Row(Modifier.width(570.dp).height(196.dp).background(GoogleTile, RoundedCornerShape(28.dp)).padding(12.dp)) {
        MapTile(m.map, Color(0x40000000), Modifier.width(300.dp).fillMaxHeight())
        Spacer(Modifier.width(14.dp))
        Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Txt("Robot vacuum", 14.sp, FontWeight.Medium, color = GoogleSoft, shadow = false)
            VacuumStatus(m)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundButton(Icons.Filled.PlayArrow, "Start cleaning", Modifier, 42.dp, Color(0xFF0B57D0), m.start)
                RoundButton(Icons.Filled.Pause, "Pause", Modifier, 42.dp, Round, m.pause)
                RoundButton(Icons.Filled.Home, "Return to dock", Modifier, 42.dp, Round, m.dock)
                m.emptying?.let {
                    RoundButton(Icons.Filled.Delete, if (it) "Stop emptying" else "Empty dustbin", Modifier, 42.dp, if (it) Color(0xFF30A14E) else Round, m.emptyBin)
                }
            }
            m.chooseRooms?.let { PillButton("Clean rooms…", Modifier.fillMaxWidth(), Round, it) }
        }
    }
}

/** Four across: filled with colour when on. */
@Composable
private fun GoogleDevices(m: PanelModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        m.cfg.devices.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { d ->
                    val on = m.on(d)
                    val light = d.entity.startsWith("light.")
                    val fill = if (on != true) GoogleTile else if (light) Color(0xFFFFDF99) else Color(0xFFA8C7FA)
                    val text = if (on == true) Color(0xFF1F1F1F) else Color.White
                    PanelSurface({ m.toggle(d) }, Modifier.weight(1f).height(64.dp), RoundedCornerShape(24.dp), fill) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(if (light) Icons.Filled.Lightbulb else Icons.Filled.Power, null, Modifier.size(22.dp), colorFilter = ColorFilter.tint(text))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Txt(d.name, 13.sp, FontWeight.Medium, color = text, maxLines = 1, shadow = false)
                                Txt(when (on) { true -> "On"; false -> "Off"; null -> "Offline" }, 12.sp, color = text, maxLines = 1, shadow = false)
                            }
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------- Rooms ----------

/** Only the thermostat read through Home Assistant can be changed. */
private fun source(cfg: HaConfig) = cfg.climate.isNotBlank()

/** Tick the rooms, then start. Nothing is sent until you press "Clean". */
@Composable
private fun RoomPicker(rooms: List<VacuumRoom>, floor: String?, onClose: () -> Unit, onClean: (List<Int>) -> Unit) {
    var chosen by remember { mutableStateOf(emptySet<Int>()) }
    val first = remember { FocusRequester() }
    val touch = LocalTouchDevice.current
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.width(380.dp).dialogBox().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Txt(
                listOfNotNull("Clean rooms", floor).joinToString(" · "),
                if (LocalGoogle.current) 22.sp else 18.sp, if (LocalGoogle.current) FontWeight.Normal else FontWeight.SemiBold, shadow = false,
            )
            LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(rooms) { i, room ->
                    val on = room.id in chosen
                    PillButton(
                        (if (on) "✓  " else "     ") + room.name,
                        Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                        if (on) chosenColour() else if (LocalGoogle.current) Tone.Button else Grey,
                    ) { chosen = if (on) chosen - room.id else chosen + room.id }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Cancel", Modifier.weight(1f), if (LocalGoogle.current) Tone.Button else Color(0xFF3A3A3C), onClose)
                val count = chosen.size
                PillButton(
                    if (count == 0) "Pick a room" else "Clean $count room${if (count == 1) "" else "s"}",
                    Modifier.weight(1.4f), if (count == 0) (if (LocalGoogle.current) Tone.Button else Grey) else chosenColour(),
                ) { if (count > 0) onClean(chosen.sorted()) }
            }
        }
        LaunchedEffect(Unit) {
            delay(80)
            if (!touch) runCatching { first.requestFocus() } // a finger needs no highlighted room
        }
    }
}

// ---------- Pieces ----------

@Composable
private fun chosenColour() = if (LocalGoogle.current) Color(0xFF0B57D0) else Color(0xFF0A64D6)

private fun lights(n: Int) = if (n == 1) "1 light on" else "$n lights on"

private fun setting(h: Heating): String {
    if (h.auto) return "Auto"
    if (h.target == null) return "Off"
    return "Set to ${deg(h.target)}" + h.upperTarget?.let { "–${deg(it)}" }.orEmpty()
}

private fun heatingLine(h: Heating) = when {
    h.target != null && h.active -> "Heating to ${deg(h.target)}"
    h.target != null && h.cooling -> "Cooling to ${deg(h.upperTarget ?: h.target)}"
    else -> setting(h)
} + if (h.boost) " · boost" else ""

/** A read-only gauge over the thermostat's own range. */
@Composable
private fun Dial(h: Heating, size: Dp, stroke: Dp, content: @Composable () -> Unit) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = stroke.toPx()
            val arc = Size(this.size.width - width, this.size.height - width)
            val corner = Offset(width / 2, width / 2)
            val style = Stroke(width, cap = StrokeCap.Round)
            drawArc(Color(0x33FFFFFF), 135f, 270f, false, corner, arc, style = style)
            val part = (((h.current ?: h.min) - h.min) / (h.max - h.min)).toFloat().coerceIn(0f, 1f)
            drawArc(tint(h, Color(0xFF8E8E93)), 135f, 270f * part, false, corner, arc, style = style)
        }
        content()
    }
}

@Composable
private fun VacuumStatus(m: PanelModel) {
    val battery = m.state?.vacuum?.battery?.let { "$it%" }
    val doing = if (m.emptying == true) "Emptying" else m.vacuum ?: "…"
    val text = listOfNotNull(doing, battery, m.state?.floor).joinToString(" · ")
    Txt(text, if (LocalTouchDevice.current) 13.sp else 12.sp, FontWeight.Medium, color = Dim, maxLines = 1, shadow = false)
}

@Composable
private fun MapTile(map: ImageBitmap?, color: Color, modifier: Modifier) {
    Box(modifier.background(color, RoundedCornerShape(16.dp)).padding(6.dp), contentAlignment = Alignment.Center) {
        if (map != null) Image(map, "Vacuum map", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Txt("No map", 12.sp, color = Dim, shadow = false)
    }
}

@Composable
private fun Section(
    title: String, modifier: Modifier, trailing: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxHeight()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("$title  ›", if (LocalTouchDevice.current) 18.sp else 16.sp, FontWeight.Bold, Modifier.weight(1f), shadow = false)
            trailing()
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val size = if (LocalTouchDevice.current) 15.sp else 13.sp
        Txt(label, size, modifier = Modifier.weight(1f), color = Dim, shadow = false)
        Txt(value, size, FontWeight.SemiBold, maxLines = 1, shadow = false)
    }
}

@Composable
private fun Problem(text: String) =
    Txt(text.replaceFirstChar { it.uppercase() }, 12.sp, color = if (LocalGoogle.current) Tone.Warm else Amber, maxLines = 2, shadow = false)

private val Color.pale get() = alpha > 0.9f && 0.299f * red + 0.587f * green + 0.114f * blue > 0.6f

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PanelSurface(
    onClick: () -> Unit, modifier: Modifier, shape: Shape, color: Color, content: @Composable BoxScope.() -> Unit,
) {
    val reachable = LocalReachable.current
    val google = LocalGoogle.current
    Surface(
        onClick = onClick,
        modifier = modifier.focusProperties { canFocus = reachable },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        colors = ClickableSurfaceDefaults.colors(
            // A pale tile (something that is on) keeps its colour, so its dark text stays readable.
            containerColor = color,
            focusedContainerColor = if (color.pale) color else if (google) Color(0xFF4A4D55) else Color(0xFF636366),
            contentColor = Color.White, focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            // A white ring would vanish around a tile that is on, which is white itself.
            focusedBorder = Border(
                BorderStroke(3.dp, if (color == Color.White) Color(0xFF0A84FF) else if (google) Tone.Accent else Color.White), shape = shape,
            ),
        ),
        content = content,
    )
}

@Composable
private fun RoundButton(
    icon: ImageVector, label: String, modifier: Modifier, size: Dp,
    color: Color = Color(0xFF48484A), onClick: () -> Unit,
) {
    PanelSurface(onClick, modifier.size(size), CircleShape, color) {
        Image(icon, label, Modifier.align(Alignment.Center).size(size * 0.46f), colorFilter = ColorFilter.tint(Color.White))
    }
}

@Composable
private fun PillButton(label: String, modifier: Modifier, color: Color, onClick: () -> Unit) {
    val height = sized(44.dp, 50.dp)
    PanelSurface(onClick, modifier.height(height), RoundedCornerShape(height / 2), color) {
        Txt(label, if (LocalTouchDevice.current) 15.sp else 14.sp, if (LocalGoogle.current) FontWeight.Medium else FontWeight.SemiBold, Modifier.align(Alignment.Center), shadow = false)
    }
}

/** White when on, glass when off, with a round badge: Apple's Home tile. */
@Composable
private fun DeviceTile(d: HaDevice, on: Boolean?, modifier: Modifier, onClick: () -> Unit) {
    val lit = on == true
    val light = d.entity.startsWith("light.")
    val text = if (lit) Ink else Color.White
    PanelSurface(onClick, modifier, RoundedCornerShape(18.dp), if (lit) Color.White else Glass) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).background(
                    if (!lit) Round else if (light) Color(0xFFFFCC00) else Color(0xFF32ADE6), CircleShape,
                ),
                contentAlignment = Alignment.Center,
            ) { Image(if (light) Icons.Filled.Lightbulb else Icons.Filled.Power, null, Modifier.size(19.dp), colorFilter = ColorFilter.tint(Color.White)) }
            Spacer(Modifier.width(8.dp))
            Column {
                Txt(d.name, 12.sp, FontWeight.SemiBold, color = text, maxLines = 1, shadow = false)
                Txt(
                    when (on) { true -> "On"; false -> "Off"; null -> "No response" }, 11.sp, FontWeight.Medium,
                    color = if (lit) Color(0xFF636366) else Dim, maxLines = 1, shadow = false,
                )
            }
        }
    }
}

/** Roborock maps sit in a wide transparent border; cut to what is drawn. */
private fun Bitmap.trimmed(): Bitmap {
    val row = IntArray(width)
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        for (x in 0 until width) {
            if (row[x] ushr 24 == 0) continue
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = y
        }
    }
    return if (right < 0) this else Bitmap.createBitmap(this, left, top, right - left + 1, bottom - top + 1)
}
