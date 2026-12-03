package io.github.darksn0ww.lintel

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.OffsetDateTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** [message] is short enough for a widget and never contains the token or the address. */
class HaException(message: String) : IOException(message)

data class HaEntity(
    val id: String,
    val state: String,
    val attributes: JSONObject,
    val updated: Long, // epoch millis of `last_reported`: when the value was last confirmed, changed or not
) {
    val available get() = state != "unavailable" && state != "unknown"
    fun number(attribute: String): Double? = attributes.optDouble(attribute).takeIf { !it.isNaN() }
}

/** Minimal Home Assistant REST client, signed in with a long-lived access token. */
class HomeAssistant(baseUrl: String, private val token: String) {
    private val base = baseUrl.trim().trimEnd('/')

    private val http = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    /** Blocking; call off the main thread. */
    fun state(entityId: String): HaEntity {
        val body = send("$base/api/states/${checked(entityId)}", null).decodeToString()
        return runCatching { parseEntity(body) }.getOrElse { throw HaException("bad response") }
    }

    /** Like [state], but null if there is no such entity: for something only some homes have. */
    fun find(entityId: String): HaEntity? {
        val body = try {
            exchange("$base/api/states/${checked(entityId)}", null).decodeToString()
        } catch (e: HaException) {
            if (e.message == "entity not found") return null
            throw e
        }
        return runCatching { parseEntity(body) }.getOrElse { throw HaException("bad response") }
    }

    /**
     * The entities that are settings of a device rather than things to switch (a camera's privacy
     * mode, a vacuum's child lock), or are hidden. Null if Home Assistant won't say. Only its
     * WebSocket API tells; an ordinary user may ask. Blocking.
     */
    fun settingsEntities(): Set<String>? =
        socket(JSONObject().put("type", "config/entity_registry/list_for_display"))
            ?.let { runCatching { settingsIn(it.getJSONObject("result")) }.getOrNull() }

    /**
     * The address of a camera's live video, as Home Assistant streams it (HLS). It holds a key of
     * its own that runs out, so ask again each time rather than keeping it. Blocking.
     */
    fun liveStream(entityId: String): String {
        if (!entityId.matches(Regex("camera\\.[a-z0-9_]+"))) throw HaException("not a camera entity")
        val reply = socket(JSONObject().put("type", "camera/stream").put("entity_id", entityId).put("format", "hls"))
            ?: throw HaException("offline")
        // Only a path on Home Assistant itself is followed.
        val path = reply.optJSONObject("result")?.optString("url").orEmpty()
        if (!path.startsWith("/") || path.startsWith("//")) throw HaException("no live video")
        return base + path
    }

    /** One command over the WebSocket, signed in first. Its reply, or null. Blocking. */
    private fun socket(command: JSONObject): JSONObject? {
        val answer = CompletableFuture<JSONObject?>()
        val socket = try {
            http.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).readTimeout(15, TimeUnit.SECONDS).build().newWebSocket(
                Request.Builder().url("$base/api/websocket").build(),
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        runCatching {
                            val message = JSONObject(text)
                            when (message.optString("type")) {
                                "auth_required" -> webSocket.send(JSONObject().put("type", "auth").put("access_token", token.trim()).toString())
                                "auth_ok" -> webSocket.send(command.put("id", 1).toString())
                                "result" -> answer.complete(message)
                                else -> answer.complete(null)
                            }
                        }.onFailure { answer.complete(null) }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        answer.complete(null)
                    }
                },
            )
        } catch (e: IllegalArgumentException) {
            return null
        }
        return try {
            // Starting a stream can take Home Assistant a while.
            answer.get(15, TimeUnit.SECONDS)
        } catch (e: Exception) {
            null
        } finally {
            socket.cancel()
        }
    }

    /** Every entity as ID to friendly name, sorted by ID, for the phone settings page to offer. */
    fun entityNames(): List<Pair<String, String>> {
        val body = send("$base/api/states", null).decodeToString()
        return runCatching {
            val a = JSONArray(body)
            (0 until a.length()).map {
                val e = a.getJSONObject(it)
                e.getString("entity_id") to e.optJSONObject("attributes")?.optString("friendly_name").orEmpty()
            }.sortedBy { it.first }
        }.getOrElse { throw HaException("bad response") }
    }

    /** A still from a `camera` entity, scaled down by Home Assistant where it can. */
    fun snapshot(entityId: String): ByteArray {
        if (!entityId.matches(Regex("camera\\.[a-z0-9_]+"))) throw HaException("not a camera entity")
        return send("$base/api/camera_proxy/$entityId?width=640&height=360", null)
    }

    /** The picture behind an `image` entity. */
    fun image(entityId: String): ByteArray = send("$base/api/image_proxy/${checked(entityId)}", null)

    /** Runs a service on one entity, e.g. `switch.turn_on`. Blocking. */
    fun call(domain: String, service: String, entityId: String) {
        send("$base/api/services/$domain/$service", JSONObject().put("entity_id", entityId).toString())
    }

    /** Runs a service with [data]; the caller names the entities in it. */
    fun call(domain: String, service: String, data: JSONObject) {
        send("$base/api/services/$domain/$service", data.toString())
    }

    /** For services that answer back, e.g. `roborock.get_maps`. */
    fun ask(domain: String, service: String, entityId: String): JSONObject {
        val body = send("$base/api/services/$domain/$service?return_response", JSONObject().put("entity_id", entityId).toString())
        return runCatching { JSONObject(body.decodeToString()).getJSONObject("service_response") }
            .getOrElse { throw HaException("bad response") }
    }

    /** An ID goes into the address, so anything that isn't one (`a/../b`, say) never leaves the TV. */
    private fun checked(entityId: String): String =
        entityId.takeIf { it.matches(Regex("[a-z0-9_]+\\.[a-z0-9_]+")) } ?: throw HaException("entity not found")

    private fun send(url: String, json: String?): ByteArray =
        try {
            exchange(url, json).also { Diag.ok("Home Assistant") }
        } catch (e: HaException) {
            Diag.failed("Home Assistant", e)
            throw e
        }

    private fun exchange(url: String, json: String?): ByteArray =
        try {
            val request = Request.Builder().url(url)
                .header("Authorization", "Bearer ${token.trim()}")
                .apply { if (json != null) post(json.toRequestBody("application/json".toMediaType())) }
                .build()
            http.newCall(request).execute().use { r ->
                when {
                    r.code == 401 -> throw HaException("token rejected")
                    r.code == 404 -> throw HaException("entity not found")
                    !r.isSuccessful -> throw HaException("HTTP ${r.code}")
                    else -> r.body!!.bytes()
                }
            }
        } catch (e: HaException) {
            throw e
        } catch (e: IOException) {
            throw HaException("offline")
        } catch (e: IllegalArgumentException) {
            throw HaException("bad URL or token")
        }
}

/** From the entity registry's short form: `ec` marks a configuration or diagnostic entity, `hb` a hidden one. */
fun settingsIn(registry: JSONObject): Set<String> {
    val entities = registry.getJSONArray("entities")
    return (0 until entities.length()).map { entities.getJSONObject(it) }
        .filter { it.has("ec") || it.optBoolean("hb") }.map { it.getString("ei") }.toSet()
}

fun parseEntity(json: String): HaEntity {
    val j = JSONObject(json)
    return HaEntity(
        id = j.getString("entity_id"),
        state = j.getString("state"),
        attributes = j.optJSONObject("attributes") ?: JSONObject(),
        // Older Home Assistant versions have no last_reported.
        updated = OffsetDateTime.parse(j.optString("last_reported").ifBlank { j.getString("last_updated") })
            .toInstant().toEpochMilli(),
    )
}
