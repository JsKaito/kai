package com.kai.ui.anim

import com.kai.api.event.HandleEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.SimpleTimeMark
import com.kai.utils.compat.McCompat
import com.kai.utils.DelayedRun
import net.minecraft.sounds.SoundEvents
import kotlin.time.Duration.Companion.milliseconds
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * A rare drop flying at the screen like a Totem of Undying, with its name in the middle of the screen and a short
 * the rare drop fanfare. Shared by the Diana and slayer drops.
 */
@KaiModule
object DropAnimation {
    private var title = ""
    private var titleShownAt = SimpleTimeMark.farPast()

    /** The real item, so it looks the same as in the inventory (heads keep their texture). */
    fun findInInventory(id: String): ItemStack? {
        val inventory = Minecraft.getInstance().player?.inventory ?: return null
        return (0 until inventory.containerSize).map(inventory::getItem).firstOrNull { it.getInternalName() == id }?.copyWithCount(1)
    }

    /** The rare drop animation with the settings of General. [enabled]: this feature's own switch. */
    fun showRare(id: String, name: String, enabled: Boolean = true) {
        val settings = com.kai.Kai.config.rngAnimations.animations.rareDrops
        if (!enabled) return
        show(id, name, settings.animation, settings.sound, settings.volume)
    }

    /** Shows the item of [id] (a book when it is not in the inventory) with [name] under it. */
    fun show(id: String, name: String, animation: Boolean, sound: Boolean, volume: Float) {
        val stack = findInInventory(id) ?: ItemStack(Items.ENCHANTED_BOOK)
        Minecraft.getInstance().execute {
            if (animation) {
                McCompat.displayItemActivation(stack)
                title = name
                titleShownAt = SimpleTimeMark.now()
            }
            if (sound) playSound(volume)
        }
    }

    /** The name, big under the middle of the screen while the item flies, fading out at the end. */
    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        val elapsed = titleShownAt.passedSince().inWholeMilliseconds
        if (elapsed >= TITLE_MS) return
        val context = event.context
        val font = Minecraft.getInstance().font
        val alpha = (((TITLE_MS - elapsed) / FADE_MS.toFloat()).coerceIn(0f, 1f) * 255).toInt().coerceAtLeast(8)
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(context.guiWidth() / 2f, context.guiHeight() / 2f + 30f)
        pose.scale(TITLE_SCALE, TITLE_SCALE)
        context.text(font, title, -font.width(title) / 2, 0, (alpha shl 24) or 0xFFFFFF, true)
        pose.popMatrix()
    }

    /** The rare drop fanfare, the same as the reveal of Diana and slayer drops plays. */
    private fun playSound(volume: Float) = DropReveal.fanfare(volume.coerceIn(0.1f, 1f))


    private const val TITLE_MS = 2500L
    private const val FADE_MS = 500L
    private const val TITLE_SCALE = 2.5f
}
