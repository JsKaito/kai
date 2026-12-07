package com.kai.features.qol

import com.google.gson.JsonParser
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.render.SlotForegroundEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getExtraAttributes
import com.kai.utils.SkyBlockUtils
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/**
 * In the pets menu (and any menu with pets), every pet shows its level where the amount of an item goes (like Skyblocker's pet level slot
 * text), and a small diamond in its top right corner when it was given Pet Candy (like SkyHanni's Pet Candy Display).
 */
@KaiModule
object PetsMenuOverlay {
    private val config get() = Kai.config.inventory.equippedPet

    private val levelPattern = Regex("^(?:⭐ ?)?\\[Lvl (\\d+)]")
    private val candyLorePattern = Regex("\\((\\d+)/10\\) Pet Candy Used")

    private const val CANDY_COLOR = 0xFFE5484D.toInt()
    private const val OUTLINE_COLOR = 0xFF1A1A1A.toInt()

    /** Pets that level up to 200. */
    private val MAX_200 = listOf("Golden Dragon", "Jade Dragon", "Rose Dragon")

    private class PetData(val level: Int?, val candy: Int?)

    /** Per item stack (by identity), so the name and lore are not read every frame. */
    private val cache = WeakHashMap<ItemStack, PetData>()

    @HandleEvent
    fun onSlotForeground(event: SlotForegroundEvent) {
        if (!SkyBlockUtils.inSkyBlock || !(config.showLevel || config.candyIndicator)) return
        // Any pet of a menu (its name starts with [Lvl N]): the pets menu whatever its title, and also the auction house
        if (!event.inMenu) return
        val stack = event.stack
        if (stack.isEmpty) return
        val pet = cache.getOrPut(stack) { read(stack) }
        val x = event.slot.x
        val y = event.slot.y

        if (config.showLevel && pet.level != null) drawLevel(event.context, pet.level.toString(), x, y)
        if (config.candyIndicator && pet.candy != null) {
            if (pet.candy > 0) drawDiamond(event.context, x + 9, y, CANDY_COLOR)
        }
    }

    private fun read(stack: ItemStack): PetData {
        val level = levelPattern.find(stack.getCleanName())?.groupValues?.get(1)?.toIntOrNull() ?: return PetData(null, null)
        val petInfo = stack.getExtraAttributes().getStringOr("petInfo", "")
        val candy = runCatching { JsonParser.parseString(petInfo).asJsonObject.get("candyUsed")?.asInt }.getOrNull()
            ?: stack.getCleanLore().firstNotNullOfOrNull { candyLorePattern.find(it)?.groupValues?.get(1)?.toIntOrNull() }
            ?: 0
        // A pet at its max level (100, or 200 for the dragons that go that far) shows no number
        val name = stack.getCleanName()
        val max = if (MAX_200.any { it in name }) 200 else 100
        return PetData(level.takeIf { it < max }, candy)
    }

    /** Bottom right of the slot, like the amount of a stack; scaled down when it is wider than the slot. */
    private fun drawLevel(context: GuiGraphicsExtractor, text: String, x: Int, y: Int) {
        val font = Minecraft.getInstance().font
        val width = font.width(text)
        val pose = context.pose()
        pose.pushMatrix()
        if (width > 16) {
            val scale = 16f / width
            pose.translate(x.toFloat(), y + 16f - font.lineHeight * scale + 1)
            pose.scale(scale, scale)
            context.text(font, text, 0, 0, -1, true)
        } else {
            context.text(font, text, x + 17 - width, y + 9, -1, true)
        }
        pose.popMatrix()
    }

    /** A 7 pixels tall diamond with a dark border, its left corner at [x]. */
    private fun drawDiamond(context: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        val center = x + 3
        for (row in 0 until 7) {
            val half = 3 - kotlin.math.abs(row - 3)
            context.fill(center - half, y + row, center + half + 1, y + row + 1, OUTLINE_COLOR)
            if (row in 1..5) {
                val inner = half - 1
                if (inner >= 0) context.fill(center - inner, y + row, center + inner + 1, y + row + 1, color)
            }
        }
    }
}
