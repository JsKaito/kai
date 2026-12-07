package com.kai.features.fishing

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.module.KaiModule
import com.kai.ui.TitleDisplay
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.SkyBlockUtils
import net.minecraft.client.Minecraft
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.decoration.ArmorStand

/**
 * Warns when a fish bites. Hypixel puts an armor stand over the bobber: a yellow countdown ("3.0", "1.2") and then
 * a red "!!!" when the rod has to be reeled in (SkyHanni's Fishing Hook Display reads the same). Looked for around
 * the bobber every tick.
 * - Title in the middle of the screen (text in the config) and a note block sound, each optional.
 * - "Bobber Stuck": a bobber that floats normally stays at the surface; one held under the water (caught in seagrass
 *   or kelp) for a moment, without moving, can't get a bite. A title and a low sound say so, once per cast.
 */
@KaiModule
object FishingHookAlert {
    private val config get() = Kai.config.fishing.hook

    private val timerPattern = Regex("\\d+(?:\\.\\d+)?|!{3}")

    /** The text of the armor stand over the bobber, or null when there is none. */
    private var timer: String? = null
    private var alerted = false

    /** The bobber being watched for getting stuck, where it was last tick and since how many ticks it hasn't moved. */
    private var stuckBobber: Int = -1
    private var lastBobberPos: net.minecraft.world.phys.Vec3? = null
    private var stillTicks = 0
    private var stuckAlerted = false

    @HandleEvent
    fun onTick(event: TickEvent) {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player
        val bobber = player?.fishing
        if (bobber == null || !SkyBlockUtils.inSkyBlock) {
            timer = null
            alerted = false
            stuckBobber = -1
            return
        }
        checkStuck(bobber)
        val stand = bobber.level().getEntitiesOfClass(ArmorStand::class.java, bobber.boundingBox.inflate(2.0))
            .mapNotNull { entity -> entity.customName?.string?.trim()?.takeIf { timerPattern.matches(it) }?.let { entity to it } }
            .minByOrNull { it.first.distanceToSqr(bobber) }
        timer = stand?.second
        if (timer == "!!!" && !alerted) {
            alerted = true
            bite()
        }
    }

    private fun checkStuck(bobber: net.minecraft.world.entity.projectile.FishingHook) {
        if (bobber.id != stuckBobber) {
            stuckBobber = bobber.id
            lastBobberPos = null
            stillTicks = 0
            stuckAlerted = false
        }
        val pos = bobber.position()
        val moved = lastBobberPos?.let { !BobberStuckRule.isStill(it.distanceToSqr(pos)) } ?: true
        lastBobberPos = pos
        stillTicks = if (moved) 0 else stillTicks + 1
        if (stuckAlerted || !config.bobberStuck || stillTicks < BobberStuckRule.STUCK_TICKS || timer == "!!!") return
        val level = bobber.level()
        val here = net.minecraft.core.BlockPos.containing(pos)
        // Under the surface: there is still water (or lava) over it
        val above = net.minecraft.core.BlockPos.containing(pos.x, pos.y + 0.7, pos.z)
        val submerged = !level.getFluidState(here).isEmpty && !level.getFluidState(above).isEmpty
        val inPlant = level.getBlockState(here).block in plants || level.getBlockState(here.above()).block in plants
        if (!BobberStuckRule.isStuck(stillTicks, timer, submerged, inPlant)) return
        stuckAlerted = true
        TitleDisplay.show("§c§lBobber Stuck", fadeInTicks = 0, stayTicks = 20, fadeOutTicks = 5)
        if (config.bobberStuckSound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_BASS.value(), 1.5f, 0.5f)
    }

    private val plants = setOf(
        net.minecraft.world.level.block.Blocks.SEAGRASS,
        net.minecraft.world.level.block.Blocks.TALL_SEAGRASS,
        net.minecraft.world.level.block.Blocks.KELP,
        net.minecraft.world.level.block.Blocks.KELP_PLANT,
    )

    private fun bite() {
        if (config.title) TitleDisplay.show(config.titleText.replace("&", "§"), fadeInTicks = 0, stayTicks = 20, fadeOutTicks = 5)
        if (config.sound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 1f)
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        timer = null
        alerted = false
        stuckBobber = -1
    }
}
