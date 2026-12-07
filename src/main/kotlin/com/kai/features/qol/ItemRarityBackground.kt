package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.StringUtils.formattedText
import com.kai.utils.compat.McCompat
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/**
 * Puts the color of an item's rarity behind it, in every menu and in your inventory. The rarity is the word the item's
 * lore ends with ("LEGENDARY DUNGEON SWORD", "EPIC", "VERY SPECIAL"), like SkyHanni reads it. Pets have no such line, so
 * their rarity is the color of their name.
 */
@KaiModule
object ItemRarityBackground {
    private val config get() = Kai.config.inventory.itemRarityBackground

    /** Recombobulated items wrap the line in an obfuscated letter on each side, which stays as "a MYTHIC a" once cleaned. */
    private val rarityLinePattern = Regex("""^(?:[a-zA-Z] )?(COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|VERY SPECIAL|SPECIAL|ULTIMATE|ADMIN)\b[A-Z !+&'-]*?(?: [a-zA-Z])?$""")

    private val petNamePattern = Regex("""\[Lvl \d+]""")
    private val petColorPattern = Regex("""\[Lvl \d+]\s*(?:§[k-or])*§([0-9a-f])""")

    /** Flat pastel colors, one per rarity. */
    private val colors = mapOf(
        "COMMON" to 0xE4E4E4,
        "UNCOMMON" to 0x8CE88C,
        "RARE" to 0x8C9CF2,
        "EPIC" to 0x9A4FC8,
        "LEGENDARY" to 0xFFC266,
        "MYTHIC" to 0xFF8CEE,
        "DIVINE" to 0x8CF0F0,
        "SPECIAL" to 0xFF8C8C,
        "VERY SPECIAL" to 0xFF8C8C,
        "ULTIMATE" to 0xD66B6B,
        "ADMIN" to 0xD66B6B,
    )

    /** Minecraft color code of a name -> rarity, for pets. */
    private val petColors = mapOf(
        'f' to "COMMON",
        '7' to "COMMON",
        'a' to "UNCOMMON",
        '9' to "RARE",
        '5' to "EPIC",
        '6' to "LEGENDARY",
        'd' to "MYTHIC",
        'c' to "SPECIAL",
        '4' to "SPECIAL",
        'b' to "DIVINE",
    )

    private const val NO_RARITY = -1

    private class Info(val rgb: Int, val pet: Boolean)

    private val noRarity = Info(NO_RARITY, false)

    /** Per item stack (by identity): reading the lore of every slot every frame would be slow. */
    private val cache = WeakHashMap<ItemStack, Info>()

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (!config.enabled) return
        val stack = event.slot.item
        if (stack.isEmpty) return
        if (!config.showInHotbar && isHotbar(event)) return
        if (EquippedPetHighlight.isEquipped(event)) return
        val info = cache.getOrPut(stack) { infoOf(stack) }
        if (info.rgb == NO_RARITY) return
        if (info.pet && !config.showOnPets) return
        event.highlight(argb(info.rgb))
    }

    /** The hotbar on the HUD, called by the mixin right before each item is drawn at ([x], [y]). */
    @JvmStatic
    fun drawOnHotbar(context: GuiGraphicsExtractor, x: Int, y: Int, stack: ItemStack) {
        if (!config.enabled || !config.showInHotbar || stack.isEmpty) return
        if (McCompat.currentScreen() != null) return // the open menu draws them itself
        val info = cache.getOrPut(stack) { infoOf(stack) }
        if (info.rgb == NO_RARITY) return
        if (info.pet && !config.showOnPets) return
        context.fill(x, y, x + 16, y + 16, argb(info.rgb))
    }

    private fun argb(rgb: Int) = (((config.opacity.coerceIn(0.1f, 1f) * 255).toInt() and 0xFF) shl 24) or rgb

    private fun isHotbar(event: SlotBackgroundEvent) = event.slot.container is Inventory && event.slot.containerSlot in 0..8

    private fun infoOf(stack: ItemStack): Info {
        val lore = stack.getCleanLore()
        // Items with an NPC price (and some menus) have lines of price and value after the rarity: not only the last lines
        for (line in lore.asReversed().take(30)) {
            val match = rarityLinePattern.matchEntire(line.trim()) ?: continue
            val rgb = colors[match.groupValues[1]] ?: continue
            return Info(rgb, false)
        }
        return petInfoOf(stack) ?: noRarity
    }

    private fun petInfoOf(stack: ItemStack): Info? {
        val name = stack.hoverName.formattedText()
        if (!petNamePattern.containsMatchIn(name)) return null
        // The color right after "[Lvl N]" is the pet's. Not the last one: skinned pets end with a purple star.
        val code = petColorPattern.find(name)?.groupValues?.get(1)?.first() ?: return null
        val rarity = petColors[code] ?: return null
        return Info(colors.getValue(rarity), true)
    }
}
