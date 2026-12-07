package com.kai.features.diana.burrows

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.features.diana.DianaApi
import com.kai.module.KaiModule
import com.kai.ui.TitleDisplay
import com.kai.utils.ChatUtils
import com.kai.utils.SimpleTimeMark
import com.kai.utils.compat.McCompat
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import kotlin.time.Duration.Companion.seconds

/**
 * Like SkyHanni's burrow warp helper: when a warp point is much closer to the target burrow than the player is,
 * shows "Warp to X" and warps with the key (set in Controls). Warps that turn out locked are skipped.
 */
@KaiModule
object BurrowWarpHelper {
    private val config get() = Kai.config.diana.burrows

    /** Hub warps with their spot and extra blocks it costs to walk from there (SkyHanni's data). */
    private enum class WarpPoint(val command: String, val displayName: String, val pos: Vec3, val extra: Int) {
        HUB("hub", "Hub", Vec3(0.5, 77.0, -0.5), 0),
        CASTLE("castle", "Castle", Vec3(-250.0, 130.0, 45.0), 10),
        CRYPT("crypt", "Crypt", Vec3(-160.5, 62.0, -106.5), 15),
        DA("da", "DA", Vec3(91.5, 75.0, 173.5), 2),
        MUSEUM("museum", "Museum", Vec3(29.0, 72.0, 1.0), 2),
        WIZARD("wizard", "Wizard", Vec3(44.5, 119.0, 93.5), 0),
        STONKS("stonks", "Stonks", Vec3(-36.5, 70.0, -81.5), 5),
        TAYLOR("taylor", "Taylor", Vec3(29.5, 73.0, -41.5), 2),
        ;

        var unlocked = true

        /** Turned on in the config and not found locked. */
        val usable: Boolean
            get() = unlocked && Kai.config.diana.burrows.warp.warps.let { warps ->
                when (this) {
                    HUB -> warps.hub
                    CASTLE -> warps.castle
                    CRYPT -> warps.crypt
                    DA -> warps.darkAuction
                    MUSEUM -> warps.museum
                    WIZARD -> warps.wizard
                    STONKS -> warps.stonks
                    TAYLOR -> warps.taylor
                }
            }
        fun distance(to: Vec3) = pos.distanceTo(to) + extra
    }

    private val warpKey: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping(
            "key.kai.burrow_warp",
            -1,
            com.kai.utils.KaiKeyCategory.main,
        ),
    )

    /** Warps worth using in a route: their spot and the extra blocks from there. */
    fun allowedWarps(): List<Pair<Vec3, Int>> = WarpPoint.entries.filter { it.usable }.map { it.pos to it.extra }

    /** Whether a warp is suggested right now. */
    fun hasWarp() = current != null

    private var appliedKey = Int.MIN_VALUE
    private var current: WarpPoint? = null
    private var lastWarp: WarpPoint? = null
    private var lastWarpTime = SimpleTimeMark.farPast()

    @HandleEvent
    fun onTick(event: TickEvent) {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        // The key comes from the config; the game's key mapping only does the press detection
        if (appliedKey != config.warp.key) {
            appliedKey = config.warp.key
            warpKey.setKey(McCompat.keyOf(appliedKey))
            KeyMapping.resetMapping()
        }
        while (warpKey.consumeClick()) warp()
        // A title in the middle of the screen while a warp saves enough walking
        current?.let { if (config.warp.enabled) TitleDisplay.show("§eWarp to §b§l${it.displayName}", null, 0, 2, 0) }
        if (event.tick % 10 != 0) return
        current = null
        if (!config.enabled || !config.warp.enabled || !DianaApi.isDoingDiana() || BurrowHelper.mobAlive) return
        val target = BurrowHelper.target?.current?.center() ?: return
        val warp = WarpPoint.entries.filter { it.usable }.minByOrNull { it.distance(target) } ?: return
        val saved = player.position().distanceTo(target) - warp.distance(target)
        if (saved > config.warp.distanceDifference) current = warp
    }

    private fun warp() {
        if (McCompat.currentScreen() != null) return
        val warp = current ?: return
        if (lastWarpTime.passedSince() < 1.seconds) return
        lastWarpTime = SimpleTimeMark.now()
        lastWarp = warp
        ChatUtils.sendMessageToServer("/warp ${warp.command}")
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (event.cleanMessage.trim() != "You haven't unlocked this fast travel destination!") return
        if (lastWarpTime.passedSince() > 1.seconds) return
        val warp = lastWarp ?: return
        warp.unlocked = false
        current = null
        lastWarp = null
        ChatUtils.chat("${warp.displayName} warp is not unlocked, skipping it.")
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        current = null
    }

}
