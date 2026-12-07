package com.kai.features.partyfinder

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.kai.Kai
import com.kai.utils.ApiUtils
import com.kai.utils.ChatUtils
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.file.Files
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletionStage
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Client of the Party Finder of Skyblock Overhaul (SBO): lists its Diana parties and asks to join one, like /sbopf does.
 * It is SBO's own service (https://api.skyblockoverhaul.com), so the mod identifies itself as Kai and the
 * server can say no. Listing needs no login; joining does: the key of the account is made with a Mojang login
 * (the session token only goes to Mojang, the server gets a hash), exactly like the SBO mod does, and saved.
 */
object SboPartyFinder {
    private const val API = "https://api.skyblockoverhaul.com"
    private const val WS = "wss://api.skyblockoverhaul.com/pf/ws"
    private const val PARTY_TYPE = "diana"
    private val scheduler = Executors.newSingleThreadScheduledExecutor { Thread(it, "Kai-pf").apply { isDaemon = true } }

    class Member(val name: String, val role: String?, val stats: Map<String, JsonElement>)

    class Party(
        val id: String,
        val size: Int,
        val note: String,
        val reqs: Map<String, JsonElement>,
        val wantedRoles: List<String>,
        val members: List<Member>,
    ) {
        val leader: Member? get() = members.firstOrNull()
        val openRoles: List<String>
            get() {
                val open = wantedRoles.toMutableList()
                members.forEach { m -> m.role?.let { open.remove(it) } }
                return open
            }
        val full get() = members.size >= size
    }

    // ---------------------------------------------------------------- key

    private val keyFile get() = FabricLoader.getInstance().configDir.resolve("kai").resolve("sbo-key.txt")

    @Volatile
    private var key: String? = null

    private fun savedKey(): String? {
        key?.let { return it }
        val read = runCatching { Files.readString(keyFile).trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        key = read
        return read
    }

    private fun saveKey(value: String?) {
        key = value
        runCatching {
            if (value == null) Files.deleteIfExists(keyFile)
            else {
                Files.createDirectories(keyFile.parent)
                Files.writeString(keyFile, value)
            }
        }
    }

    private fun accountUuid(): String = Minecraft.getInstance().user.profileId.toString().replace("-", "")

    private fun version(): String =
        ("Kai-" + Kai.VERSION).replace(Regex("[^A-Za-z0-9.+_-]"), "").take(32)

    private fun request(path: String, post: Boolean, body: String = "{}", withKey: String? = null, uuid: String): JsonObject {
        val builder = HttpRequest.newBuilder(URI.create(API + path))
            .timeout(Duration.ofSeconds(20))
            .header("X-SBO-Version", version())
            .header("x-sbo-uuid", uuid)
        withKey?.let { builder.header("x-sbo-key", it) }
        if (post) builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)) else builder.GET()
        val response = ApiUtils.httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        return runCatching { JsonParser.parseString(response.body()).asJsonObject }.getOrElse {
            error("Unexpected answer (HTTP ${response.statusCode()})")
        }
    }

    private fun JsonObject.errorText(): String {
        val e = getAsJsonObject("error") ?: return "unknown error"
        return e.get("message")?.asString?.takeIf { it.isNotBlank() } ?: e.get("code")?.asString ?: "unknown error"
    }

    private fun JsonObject.ok() = get("success")?.takeIf { it.isJsonPrimitive }?.asBoolean == true

    /** The key of the account, made with a Mojang login the first time. Blocking: call it from a thread. */
    private fun ensureKey(uuid: String): String {
        savedKey()?.let { return it }
        val start = request("/auth/mojang/start", true, uuid = uuid)
        check(start.ok()) { start.errorText() }
        val serverId = start.getAsJsonObject("data").get("serverId").asString
        val user = Minecraft.getInstance().user
        Minecraft.getInstance().services().sessionService().joinServer(user.profileId, user.accessToken, serverId)
        val body = JsonObject().apply {
            addProperty("name", user.name)
            addProperty("serverId", serverId)
        }
        val finish = request("/auth/mojang/finish", true, body.toString(), uuid = uuid)
        check(finish.ok()) { finish.errorText() }
        val data = finish.getAsJsonObject("data")
        val newKey = data.get("key").asString
        // Never keep a key of another account
        check(data.get("uuid")?.asString?.replace("-", "") == uuid) { "The server gave a key of another account" }
        saveKey(newKey)
        return newKey
    }

    // ---------------------------------------------------------------- parties

    /** Diana parties, newest first. Calls [onDone] on the game thread. */
    fun loadParties(onDone: (List<Party>?, String?) -> Unit) {
        scheduler.execute {
            val uuid = runCatching { accountUuid() }.getOrDefault("")
            val result = runCatching {
                val answer = request("/pf/parties?partyType=$PARTY_TYPE", false, uuid = uuid)
                check(answer.ok()) { answer.errorText() }
                answer.getAsJsonObject("data").getAsJsonArray("parties").map { parse(it.asJsonObject) }
                    .sortedByDescending { it.id }
            }
            onGame { result.fold({ onDone(it, null) }, { onDone(null, it.message ?: "Could not load the parties") }) }
        }
    }

    private fun parse(json: JsonObject): Party {
        val members = (json.getAsJsonArray("members") ?: JsonArray()).map { m ->
            val o = m.asJsonObject
            Member(
                o.get("name")?.asString.orEmpty(),
                o.get("role")?.takeIf { !it.isJsonNull }?.asString,
                o.getAsJsonObject("stats")?.entrySet()?.associate { it.key to it.value } ?: emptyMap(),
            )
        }
        return Party(
            id = json.get("id").asString,
            size = json.get("partySize")?.asInt ?: 6,
            note = json.get("note")?.asString.orEmpty(),
            reqs = json.getAsJsonObject("reqs")?.entrySet()?.associate { it.key to it.value } ?: emptyMap(),
            wantedRoles = json.getAsJsonObject("roles")?.getAsJsonArray("wanted")?.map { it.asString } ?: emptyList(),
            members = members,
        )
    }

    // ---------------------------------------------------------------- join

    /** Asks the leader of [party] for an invite. The answers come as chat messages. */
    fun join(party: Party, role: String?) {
        val leader = party.leader?.name ?: "the leader"
        tell("§eAsking $leader for an invite...")
        scheduler.execute {
            try {
                val uuid = accountUuid()
                val currentKey = ensureKey(uuid)
                connectAndJoin(party, role, currentKey, uuid, leader)
            } catch (e: Exception) {
                Kai.logger.warn("SBO party finder: join failed", e)
                tell("§cCould not join: ${e.message}")
            }
        }
    }

    private fun connectAndJoin(party: Party, role: String?, currentKey: String, uuid: String, leader: String) {
        val requestId = UUID.randomUUID().toString()
        val listener = object : WebSocket.Listener {
            private val text = StringBuilder()

            override fun onText(ws: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                text.append(data)
                if (last) {
                    handle(ws, text.toString())
                    text.setLength(0)
                }
                ws.request(1)
                return null
            }

            private fun handle(ws: WebSocket, raw: String) {
                val message = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return
                if (message.get("requestId")?.asString != requestId || message.get("type")?.asString != "join_result") return
                when (message.get("status")?.asString) {
                    "sent" -> tell("§eJoin request sent to $leader, waiting for the answer...")
                    "invited" -> {
                        tell("§aYou were invited! Accept the party invite from $leader.")
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done")
                    }
                    "declined" -> {
                        tell("§c$leader declined.")
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done")
                    }
                    "leader_offline" -> {
                        tell("§c$leader is not online in the party finder right now.")
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done")
                    }
                    else -> {
                        val problems = message.getAsJsonArray("problems")
                        val reason = if (problems != null && problems.size() > 0) {
                            problems.joinToString("; ") { p ->
                                val o = p.asJsonObject
                                "${o.get("name")?.asString ?: o.get("stat")?.asString}: you have ${o.get("have")?.asString ?: "none"}, needs ${o.get("need")?.asString}"
                            }
                        } else {
                            message.getAsJsonObject("error")?.get("message")?.asString ?: "unknown reason"
                        }
                        tell("§cCould not join: $reason")
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done")
                    }
                }
            }

            override fun onError(ws: WebSocket, error: Throwable) {
                tell("§cParty finder connection failed: ${error.message}")
            }
        }
        val ws = ApiUtils.httpClient.newWebSocketBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .header("x-sbo-key", currentKey)
            .header("x-sbo-uuid", uuid)
            .header("X-SBO-Version", version())
            .buildAsync(URI.create(WS), listener)
            .whenComplete { _, error ->
                // A refused key (replaced or of another account) is dropped so the next try logs in again
                if (error != null) {
                    if (error.cause?.message?.contains("401") == true) saveKey(null)
                    tell("§cCould not connect to the party finder: ${error.cause?.message ?: error.message}")
                }
            }
            .join()
        val join = JsonObject().apply {
            addProperty("type", "join")
            addProperty("requestId", requestId)
            addProperty("partyId", party.id)
            role?.let { addProperty("role", it) }
        }
        ws.sendText(join.toString(), true).join()
        // The leader has a couple of minutes to answer; the socket is kept alive with pings meanwhile
        val ping = scheduler.scheduleAtFixedRate({
            if (!ws.isOutputClosed) ws.sendText("{\"type\":\"ping\"}", true)
        }, 30, 30, TimeUnit.SECONDS)
        scheduler.schedule({
            ping.cancel(false)
            if (!ws.isOutputClosed) ws.sendClose(WebSocket.NORMAL_CLOSURE, "timeout")
        }, 2, TimeUnit.MINUTES)
    }

    private fun tell(text: String) = onGame { ChatUtils.chat(text) }

    private fun onGame(block: () -> Unit) = Minecraft.getInstance().execute(block)
}
