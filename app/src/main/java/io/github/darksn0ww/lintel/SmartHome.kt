package io.github.darksn0ww.lintel

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.floor

/** A switch or light the panel may turn on and off. */
data class HaDevice(val name: String, val entity: String)

data class VacuumState(val state: String, val battery: Int?)
data class DeviceState(val device: HaDevice, val on: Boolean?) // null: unavailable
/** [stamp] changes when the picture does. */
data class VacuumMap(val entity: String, val stamp: String)
data class PanelState(
    val vacuum: VacuumState? = null,
    val devices: List<DeviceState> = emptyList(),
    val problem: String? = null,
    val map: VacuumMap? = null,
    val floor: String? = null,
    val care: List<Pair<String, String>> = emptyList(), // name to what is left, e.g. "245 h"
    val selectedFloor: String? = null, // the map the vacuum has loaded, which room cleaning works on
    val emptying: Boolean? = null, // whether the dock is emptying the dustbin; null if it can't
)

/**
 * The switch that empties [vacuum]'s dustbin into its dock, as Home Assistant's Roborock
 * integration names it. Only docks that can empty have one.
 */
fun emptySwitch(vacuum: String) = "switch.${vacuum.substringAfter('.')}_dock_dust_emptying"

data class VacuumRoom(val id: Int, val name: String)

/**
 * Rooms on the [floor] the vacuum has loaded, from the answer to `roborock.get_maps`. Empty if
 * that floor can't be told apart: the numbers mean different rooms on different maps.
 */
fun roomsFrom(response: JSONObject, vacuum: String, floor: String?): List<VacuumRoom> {
    val maps = response.optJSONObject(vacuum)?.optJSONArray("maps") ?: return emptyList()
    val all = (0 until maps.length()).mapNotNull { maps.optJSONObject(it) }
    val map = all.firstOrNull { floor != null && it.optString("name").equals(floor, true) }
        ?: all.singleOrNull() ?: return emptyList()
    val rooms = map.optJSONObject("rooms") ?: return emptyList()
    return rooms.keys().asSequence().mapNotNull { key -> key.toIntOrNull()?.let { VacuumRoom(it, rooms.getString(key)) } }
        .sortedBy { it.id }.toList()
}

/**
 * Why rooms can't be offered, if they can't. Room numbers belong to the map the vacuum has
 * [selected]; if it is docked on another floor ([shown]), they would mean the wrong rooms.
 */
fun roomsBlocked(shown: String?, selected: String?): String? =
    if (selected == null || shown.equals(selected, ignoreCase = true)) null
    else "$selected is selected, but the vacuum is docked ${shown ?: "elsewhere"}. Change the map in the Roborock app first."

/** The next half degree up or down from [current], kept within the thermostat's range. */
fun nextTarget(current: Double, up: Boolean, min: Double, max: Double): Double {
    val next = if (up) floor(current * 2 + 0.001) / 2 + 0.5 else ceil(current * 2 - 0.001) / 2 - 0.5
    return next.coerceIn(min, max)
}

/** The map to draw, and the floor it is of if known. */
data class ShownMap(val map: HaEntity?, val floor: String?)

private fun HaEntity.isOf(floor: String) = attributes.optString("friendly_name").endsWith(floor, true)

/**
 * While the vacuum is docked, the dock's floor ([dockMap]) if that is named. Otherwise the floor the
 * vacuum has [selected], else whichever map changed last. [floors] are the names it can select.
 */
fun mapToShow(maps: List<HaEntity>, selected: String?, floors: List<String>, dockMap: String, docked: Boolean): ShownMap {
    val dock = if (docked) maps.firstOrNull { it.id == dockMap } else null
    if (dock != null) return ShownMap(dock, floors.firstOrNull { dock.isOf(it) })
    val shown = maps.firstOrNull { selected != null && it.isOf(selected) } ?: maps.maxByOrNull { it.state }
    return ShownMap(shown, selected)
}

/** The smart home panel's reads and commands. It only ever touches entities listed in the config. */
class SmartHome(private val cfg: HaConfig) {
    private val ha = HomeAssistant(cfg.url, cfg.token)
    @Volatile private var cannotEmpty = false // asked once; most docks can't

    /** Blocking; never throws for network or Home Assistant errors. */
    fun read(): PanelState {
        var problem: String? = null
        fun entity(id: String): HaEntity? = try {
            ha.state(id)
        } catch (e: HaException) {
            if (e.message != "entity not found") throw e
            problem = "$id not found"
            null
        }
        return try {
            val vacuum = if (cfg.vacuum.isBlank()) null else entity(cfg.vacuum)?.let { v ->
                val battery = if (cfg.battery.isBlank()) v.number("battery_level") else entity(cfg.battery)?.state?.toDoubleOrNull()
                VacuumState(v.state, battery?.toInt())
            }
            val devices = cfg.devices.map { d ->
                DeviceState(d, entity(d.entity)?.takeIf { it.available }?.let { it.state == "on" })
            }
            val select = if (cfg.mapSelect.isBlank()) null else entity(cfg.mapSelect)
            val options = select?.attributes?.optJSONArray("options")
            val floors = options?.let { o -> (0 until o.length()).map { o.getString(it) } }.orEmpty()
            val maps = cfg.maps.mapNotNull { entity(it) }.filter { it.available }
            val (shown, floor) = mapToShow(maps, select?.state, floors, cfg.dockMap, vacuum?.state == "docked")
            val care = cfg.care.mapNotNull { c ->
                val e = entity(c.entity)?.takeIf { it.available } ?: return@mapNotNull null
                val number = e.state.toDoubleOrNull()?.let { Math.round(it).toString() } ?: e.state
                c.name to "$number ${e.attributes.optString("unit_of_measurement")}".trim()
            }
            val bin = if (vacuum == null || cannotEmpty) null else ha.find(emptySwitch(cfg.vacuum)).also { cannotEmpty = it == null }
            PanelState(
                vacuum, devices, problem, shown?.let { VacuumMap(it.id, it.state) }, floor, care, select?.state,
                emptying = bin?.takeIf { it.available }?.let { it.state == "on" },
            )
        } catch (e: HaException) {
            PanelState(devices = cfg.devices.map { DeviceState(it, null) }, problem = e.message)
        }
    }

    /** Blocking. Null if it can't be fetched. */
    fun mapImage(map: VacuumMap): ByteArray? = try {
        ha.image(map.entity)
    } catch (e: HaException) {
        null
    }

    /** [action] is `start`, `pause` or `return_to_base`. Returns what went wrong, if anything. */
    fun vacuum(action: String): String? {
        require(action in setOf("start", "pause", "return_to_base"))
        return send("vacuum", action, cfg.vacuum)
    }

    /** Starts or stops the dock emptying the dustbin. Returns what went wrong, if anything. */
    fun emptyBin(start: Boolean): String? =
        send("switch", if (start) "turn_on" else "turn_off", emptySwitch(cfg.vacuum))

    /** Blocking. The rooms that can be cleaned on [floor]; empty for vacuums that can't list any. */
    fun rooms(floor: String?): List<VacuumRoom> = try {
        roomsFrom(ha.ask("roborock", "get_maps", cfg.vacuum), cfg.vacuum, floor)
    } catch (e: HaException) {
        emptyList()
    }

    /** Cleans just these rooms of the loaded map (Roborock). Returns what went wrong, if anything. */
    fun cleanRooms(ids: List<Int>): String? {
        require(ids.isNotEmpty())
        val params = JSONArray().put(JSONObject().put("segments", JSONArray(ids)).put("repeat", 1))
        return attempt {
            ha.call("vacuum", "send_command", JSONObject().put("entity_id", cfg.vacuum).put("command", "app_segment_clean").put("params", params))
        }
    }

    /** Only the configured thermostat, only if heating control is on, only within its range. */
    fun setTemperature(target: Double, min: Double, max: Double): String? {
        if (!cfg.heatingControl || cfg.climate.isBlank() || target < min || target > max) return "not allowed"
        return attempt {
            ha.call("climate", "set_temperature", JSONObject().put("entity_id", cfg.climate).put("temperature", target))
        }
    }

    private fun attempt(run: () -> Unit): String? = try {
        run()
        null
    } catch (e: HaException) {
        e.message
    }

    fun set(device: HaDevice, on: Boolean): String? {
        val domain = device.entity.substringBefore('.')
        // Nothing like locks, covers or alarms can be driven from the TV, even if listed.
        if (device !in cfg.devices || domain !in setOf("light", "switch", "fan", "input_boolean")) return "not allowed"
        return send(domain, if (on) "turn_on" else "turn_off", device.entity)
    }

    private fun send(domain: String, service: String, entity: String): String? = try {
        ha.call(domain, service, entity)
        null
    } catch (e: HaException) {
        e.message
    }
}
