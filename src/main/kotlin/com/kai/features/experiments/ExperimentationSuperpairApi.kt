package com.kai.features.experiments

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.mixin.AbstractContainerScreenAccessor
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import com.kai.events.render.ReplaceItemEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getInternalName
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.ItemStack

/**
 * The Superpairs data and its highlights, ported from SkyHanni's ExperimentationSuperpairApi, SuperpairHighlight and
 * SuperPairsItemVisibility.
 */
@KaiModule
object ExperimentationSuperpairApi {
    data class SuperpairItem(val slotId: Int, val reward: String, val damage: String)
    data class FoundData(
        val item: SuperpairItem? = null,
        val first: SuperpairItem? = null,
        val second: SuperpairItem? = null,
    )

    enum class FoundType {
        NORMAL,
        POWERUP,
        MATCH,
        PAIR,
    }

    private val config get() = Kai.config.experiments.superpairs

    private val guardianPetInternalNamePattern = Regex("GUARDIAN;\\d")

    /** "?", "Click any button!", "Click a second button!", "Next button is instantly rewarded!" */
    private val unknownSuperpairsClickPattern = Regex("(?:\\?|(?:Click a(?: seco)?n[dy]|Next) button(?: is instantly rewarded)?!?)")

    private val powerupLorePattern = Regex("(?i).*powerup.*")
    private val remainingClicksPattern = Regex("Remaining Clicks: (?<clicks>\\d+)")

    private const val CLICKS_SLOT = 4

    private val superpairsSlotMap: MutableMap<Int, ItemStack> = mutableMapOf()
    private var lastClickedSlot = -1
    private var currentFoundData = mapOf<FoundType, List<FoundData>>()

    // True from the second consecutive "Remaining Clicks: 0" reading onward, skipping the
    // round-end reveal of leftover cards while still processing the genuine final click.
    // Resets if clicks are seen above 0 again (e.g. a +Clicks powerup).
    private var frozen = false

    fun found(type: FoundType): List<FoundData> = currentFoundData[type].orEmpty()

    init {
        ExperimentsTaskStarted.listen { reset() }
    }

    @HandleEvent
    fun onInventoryClose(event: InventoryCloseEvent) = reset()

    private fun reset() {
        superpairsSlotMap.clear()
        currentFoundData = emptyMap()
        lastClickedSlot = -1
        frozen = false
    }

    @HandleEvent
    fun onSlotClick(event: SlotClickEvent) {
        if (!ExperimentationTableApi.inSuperpairs) return
        val tier = ExperimentationTableApi.currentExperimentTier ?: return
        if (event.slotId !in tier.slotRange) return
        lastClickedSlot = event.slotId
        // Like SkyHanni: send it as a middle click, so Hypixel still counts it but the card never sticks to the cursor
        // and you can keep clicking across the grid
        val input = event.input
        if (input == net.minecraft.world.inventory.ContainerInput.PICKUP || input == net.minecraft.world.inventory.ContainerInput.QUICK_MOVE) {
            event.makePickblock()
        }
    }

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = readInventory(event.cleanInventoryName, event.items)

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) = readInventory(event.cleanInventoryName, event.items)

    private fun readInventory(inventoryName: String, items: Map<Int, ItemStack>) {
        if (!ExperimentationTableApi.inSuperpairs) return
        if (ExperimentationTableApi.expOverInventoryPattern.matches(inventoryName)) return
        val tier = ExperimentationTableApi.currentExperimentTier ?: return

        val remainingClicks = items[CLICKS_SLOT]?.let { clicksItem ->
            remainingClicksPattern.matchEntire(cleanName(clicksItem))?.groups?.get("clicks")?.value?.toIntOrNull()
        }
        val wasFrozen = frozen
        frozen = remainingClicks == 0
        if (frozen && wasFrozen) return

        scan(items, tier)
    }

    private fun cleanName(stack: ItemStack) = stack.hoverName.string.trim()

    private fun scan(inventoryItems: Map<Int, ItemStack>, tier: ExperimentationTableApi.ExperimentationTier) {
        val revealed = mutableMapOf<Int, ItemStack>()
        val hiddenSlots = mutableListOf<Int>()
        for (slot in tier.slotRange) {
            val stack = inventoryItems[slot] ?: continue
            if (stack.isHiddenCard()) {
                hiddenSlots.add(slot)
            } else {
                revealed[slot] = stack
                superpairsSlotMap[slot] = stack
            }
        }

        val powerups = revealed.filterValues { it.isPowerup() }.map { (slot, stack) -> stack.toSuperpairItem(slot) }

        // Collected pairs stay face-up permanently. A freshly clicked card is also face-up,
        // so with an odd count per reward the last clicked slot is excluded to not pair a
        // fresh reveal with an identical already collected pair.
        val revealedCards = revealed.filterValues { !it.isPowerup() }.map { (slot, stack) -> stack.toSuperpairItem(slot) }
        val pairs = mutableListOf<FoundData>()
        for (group in revealedCards.groupBy { it.reward to it.damage }.values) {
            val cards = if (group.size % 2 == 1) group.filterNot { it.slotId == lastClickedSlot } else group
            cards.chunked(2).forEach { if (it.size == 2) pairs.add(FoundData(first = it[0], second = it[1])) }
        }

        // Face-down cards remembered from earlier reveals: full pairs are known matches,
        // leftovers are cards seen once whose partner is still unknown
        val rememberedHidden = hiddenSlots.mapNotNull { slot -> superpairsSlotMap[slot]?.toSuperpairItem(slot) }
        val matches = mutableListOf<FoundData>()
        val normals = mutableListOf<FoundData>()
        for (group in rememberedHidden.groupBy { it.reward to it.damage }.values) {
            group.chunked(2).forEach {
                if (it.size == 2) matches.add(FoundData(first = it[0], second = it[1]))
                else normals.add(FoundData(item = it[0]))
            }
        }

        currentFoundData = buildMap {
            if (pairs.isNotEmpty()) put(FoundType.PAIR, pairs.toList())
            if (matches.isNotEmpty()) put(FoundType.MATCH, matches.toList())
            if (normals.isNotEmpty()) put(FoundType.NORMAL, normals.toList())
            if (powerups.isNotEmpty()) put(FoundType.POWERUP, powerups.map { FoundData(item = it) })
        }
    }

    private fun ItemStack.isHiddenCard() = unknownSuperpairsClickPattern.matches(cleanName(this))

    private fun ItemStack.isPowerup() = getCleanLore().any { powerupLorePattern.matches(it) }

    private fun ItemStack.toSuperpairItem(slot: Int) =
        SuperpairItem(slot, convertToReward(), BuiltInRegistries.ITEM.getKey(item).toString())

    private fun ItemStack.convertToReward() = when {
        guardianPetInternalNamePattern.matches(getInternalName().orEmpty()) -> cleanName(this).split("] ").getOrElse(1) { cleanName(this) }
        cleanName(this) == "Enchanted Book" -> getCleanLore().getOrNull(2) ?: "Enchanted Book"
        else -> cleanName(this)
    }

    // <editor-fold desc="Highlights (SuperpairHighlight)">
    private fun List<FoundData>.slotIds() = flatMap { listOfNotNull(it.first?.slotId, it.second?.slotId) }

    @HandleEvent
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (!config.highlightPairs) return
        if (!ExperimentationTableApi.inSuperpairs) return
        if (event.index >= event.screen.menu.slots.size - 36) return

        when (event.index) {
            in found(FoundType.PAIR).slotIds() -> event.highlight(COLLECTED_COLOR)
            in found(FoundType.MATCH).slotIds() -> event.highlight(MATCHED_COLOR)
            in found(FoundType.NORMAL).mapNotNull { it.item?.slotId } -> event.highlight(SEEN_COLOR)
            in found(FoundType.POWERUP).mapNotNull { it.item?.slotId } -> event.highlight(POWERUP_COLOR)
        }
    }
    // </editor-fold>

    // <editor-fold desc="Item visibility (SuperPairsItemVisibility)">
    @HandleEvent
    fun onReplaceItem(event: ReplaceItemEvent) {
        if (!config.keepItemsVisible) return
        if (!ExperimentationTableApi.inSuperpairs) return
        val replacementItem = superpairsSlotMap[event.slot.index] ?: return
        if (!event.originalItem.isHiddenCard()) return
        event.replace(replacementItem)
    }

    /** Hovering a face-down card you already saw shows that item's own tooltip, not "Click a second button!". */
    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (!config.keepItemsVisible || !ExperimentationTableApi.inSuperpairs) return
        if (!event.itemStack.isHiddenCard()) return
        val screen = McCompat.currentScreen() as? AbstractContainerScreen<*> ?: return
        val hovered = (screen as AbstractContainerScreenAccessor).`kai$getHoveredSlot`() ?: return
        if (hovered.item !== event.itemStack) return
        val real = superpairsSlotMap[hovered.index] ?: return
        val lines = Screen.getTooltipFromItem(Minecraft.getInstance(), real)
        event.toolTip.clear()
        event.toolTip.addAll(lines)
    }
    // </editor-fold>

    private const val COLLECTED_COLOR = 0x6078B878
    private const val MATCHED_COLOR = 0x7090C8F0
    private const val SEEN_COLOR = 0x60E8E080
    private const val POWERUP_COLOR = 0x709868B8
}
