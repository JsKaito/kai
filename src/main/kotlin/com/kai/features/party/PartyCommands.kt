package com.kai.features.party

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.PartyApi
import com.kai.data.ServerStats
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.TickEvent
import com.kai.features.diana.DianaProfitTracker
import com.kai.features.diana.ShameTracker
import com.kai.features.fishing.FishingProfitTracker
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.DelayedRun
import com.kai.utils.SimpleTimeMark
import net.minecraft.client.Minecraft
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Party chat commands, like SkyHanni's. Anyone in the party can type them:
 * - Leader commands (run only by the leader's mod): !warp/!w, !pt, !ptw, !allinv, !pme.
 * - Everyone commands (every party member with the mod answers): !coords, !ping, !tps, !profit <name>, !shame <name>.
 * Each one can be turned off. Answers wait a moment so they come after the command in chat.
 */
@KaiModule
object PartyCommands {
    private val config get() = Kai.config.party

    // Party > [MVP+] Someone: !warp
    private val partyChatPattern = Regex("Party > (?:\\[[^]]+] )?(?<name>\\w{1,16})(?: [^:]*)?: (?<message>.*)")

    /** Leader commands waiting for /pl to say who leads (the mod started inside a party). */
    private val waitingForLeader = mutableListOf<Pair<SimpleTimeMark, () -> Unit>>()
    private var lastPartyList = SimpleTimeMark.farPast()

    /** Players to invite back when they leave (!pme), with when they asked. */
    private val inviteBack = mutableMapOf<String, SimpleTimeMark>()

    /** When the player asked for !ptw, to warp once the party is theirs. */
    private var askedTransferWarp = SimpleTimeMark.farPast()

    init {
        PartyApi.leaveListeners += ::onPlayerLeft
        PartyApi.transferListeners += ::onTransfer
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        val match = partyChatPattern.matchEntire(event.cleanMessage.trim()) ?: return
        val author = match.groups["name"]!!.value
        val words = match.groups["message"]!!.value.trim().split(Regex("\\s+"))
        val command = words.first().lowercase()
        if (!command.startsWith("!")) return
        val isMe = author.equals(PartyApi.ownName, ignoreCase = true)

        if (!config.enabled) return
        val utility = config.utility
        val profit = config.profitCommands
        val diana = config.diana
        val argument = words.getOrNull(1)

        // Commands must be typed in full ("!pro" is not "!profit"); only their arguments can be shortened
        when (command) {
            "!warp", "!w" -> if (utility.warp) asLeader { send("/p warp") }
            "!pt" -> if (utility.transfer && !isMe) asLeader { send("/p transfer $author") }
            "!ptw" -> if (utility.transferWarp) {
                if (isMe) askedTransferWarp = SimpleTimeMark.now() else asLeader { send("/p transfer $author") }
            }
            "!allinv" -> if (utility.allInvite) asLeader { send("/p settings allinvite") }
            "!pme" -> if (utility.inviteBack && !isMe) asLeader {
                inviteBack[author.lowercase()] = SimpleTimeMark.now()
                ChatUtils.chat("§e$author will be invited back when they leave.")
            }
            "!coords" -> if (utility.coords) sendCoords()
            "!ping" -> if (utility.ping) ServerStats.measurePing { ping -> send("/pc Ping: $ping ms") }
            "!tps" -> if (utility.tps) sendTps()
            "!profit" -> if (profit.profit) sendProfit(argument?.lowercase(), words.getOrNull(2)?.lowercase())
            "!burrows" -> if (diana.burrows) send("/pc ${DianaProfitTracker.burrowsSummary()}")
            "!shame" -> if (diana.shame) send("/pc ${ShameTracker.partySummary(argument)}")
            "!mobs" -> if (diana.mobs) send("/pc ${ShameTracker.mobsSummary(argument)}")
            "!drops" ->if (diana.drops) send("/pc ${ShameTracker.dropsSummary(argument)}")
            "!chances" -> if (diana.chances) {
                send("/pc ${ShameTracker.chancesSummary(lootshare = false, manualMagicFind = argument?.toIntOrNull())}")
            }
            "!lschances" -> if (diana.chances) {
                send("/pc ${ShameTracker.chancesSummary(lootshare = true, manualMagicFind = argument?.toIntOrNull())}")
            }
        }
    }

    /** Runs [action] if the player leads the party; when the leader is unknown, asks Hypixel with /pl first. */
    private fun asLeader(action: () -> Unit) {
        when {
            PartyApi.leader == null -> {
                waitingForLeader += SimpleTimeMark.now() to action
                if (lastPartyList.passedSince() > 5.seconds) {
                    lastPartyList = SimpleTimeMark.now()
                    send("/pl", delay = 0.milliseconds)
                }
            }
            PartyApi.isLeader() -> action()
        }
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (waitingForLeader.isEmpty() || PartyApi.leader == null) return
        val actions = waitingForLeader.filter { it.first.passedSince() < 5.seconds }.map { it.second }
        waitingForLeader.clear()
        if (PartyApi.isLeader()) actions.forEach { it() }
    }

    private fun onPlayerLeft(name: String) {
        val askedAt = inviteBack.remove(name.lowercase()) ?: return
        if (askedAt.passedSince() > INVITE_BACK_TIME || !PartyApi.isLeader()) return
        send("/p invite $name")
    }

    private fun onTransfer(newLeader: String) {
        if (!newLeader.equals(PartyApi.ownName, ignoreCase = true)) return
        if (askedTransferWarp.passedSince() > 20.seconds) return
        askedTransferWarp = SimpleTimeMark.farPast()
        send("/p warp", delay = 600.milliseconds)
    }

    private fun sendCoords() {
        val pos = Minecraft.getInstance().player?.blockPosition() ?: return
        send("/pc x: ${pos.x}, y: ${pos.y}, z: ${pos.z}")
    }

    private fun sendTps() {
        val tps = ServerStats.tps()
        if (tps == null) {
            // Just joined a server: wait until it is measured
            DelayedRun.runDelayed(ServerStats.secondsUntilTpsReady().seconds) { sendTps() }
            return
        }
        send("/pc TPS: ${"%.1f".format(tps)}")
    }

    /** Only trackers of activities done together: Diana (this mayor) and Fishing (this session). */
    private fun sendProfit(name: String?, mode: String?) {
        // The argument can be shortened: "d", "dia", "f", "fis"
        val usage = "Use !profit <diana, fishing [session, total]>"
        val line = when {
            name.isNullOrEmpty() -> usage
            "diana".startsWith(name) -> DianaProfitTracker.partySummary()
            "fishing".startsWith(name) -> when {
                mode == null || "session".startsWith(mode) -> FishingProfitTracker.partySummary(total = false)
                "total".startsWith(mode) -> FishingProfitTracker.partySummary(total = true)
                else -> usage
            }
            else -> usage
        }
        send("/pc $line")
    }

    private fun send(message: String, delay: Duration = ANSWER_DELAY) {
        DelayedRun.runDelayed(delay) { ChatUtils.sendMessageToServer(message) }
    }

    private val ANSWER_DELAY = 400.milliseconds
    private val INVITE_BACK_TIME = 10.minutes
}
