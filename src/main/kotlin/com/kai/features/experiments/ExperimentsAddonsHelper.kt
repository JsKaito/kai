package com.kai.features.experiments

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.minecraft.PlaySoundEvent
import com.kai.events.render.ReplaceItemEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.module.KaiModule
import com.kai.utils.SimpleTimeMark
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.ItemStack

/**
 * The Chronomatron and Ultrasequencer helper, ported from SkyHanni's ExperimentsAddonsHelper: it reads the pattern Hypixel
 * shows, highlights the next clicks and stops wrong clicks.
 */
@KaiModule
object ExperimentsAddonsHelper {
    private enum class HelperPhase {
        READ,
        REPLICATE,
    }

    private const val ROUND_STATUS_SLOT = 4
    private const val PHASE_STATUS_SLOT = 49

    private val config get() = Kai.config.experiments.addons
    private val hypixelChronomatronData: MutableList<String> = mutableListOf()
    private val userChronomatronProgress: MutableList<String> = mutableListOf()
    private val hypixelUltrasequencerData: MutableList<Int> = mutableListOf()
    private val userUltrasequencerProgress: MutableList<Int> = mutableListOf()
    private val ultrasequencerDyeMap: MutableMap<Int, ItemStack> = mutableMapOf()

    private var chronHasBeenEmpty: Boolean = true
    private var lastChronomatronSound: SimpleTimeMark = SimpleTimeMark.farPast()
    private var currentAddonPhase: HelperPhase? = null
    private var chronomatronSequenceIndex: Int = 0
    var currentChronomatronRound: Int = 0
        private set
    var currentUltraSequencerRound: Int = 0
        private set

    // <editor-fold desc="Patterns">
    private val roundItemPattern = Regex("Round: (?<round>\\d+)")
    private val replicatePhaseItemPattern = Regex("Timer: \\d+s")
    private val readPhaseItemPattern = Regex("Remember the pattern!")

    /** minecraft:stained_hardened_clay, minecraft:orange_terracotta */
    private val nextChronomatronItemPattern = Regex("(?:minecraft:)?(?:stained_hardened_clay|\\w+_terracotta)")
    // </editor-fold>

    @HandleEvent
    fun onInventoryClose(event: InventoryCloseEvent) {
        hypixelChronomatronData.clear()
        userChronomatronProgress.clear()
        hypixelUltrasequencerData.clear()
        userUltrasequencerProgress.clear()
        currentChronomatronRound = 0
        currentUltraSequencerRound = 0
        chronomatronSequenceIndex = 0
        lastChronomatronSound = SimpleTimeMark.farPast()
        currentAddonPhase = null
        chronHasBeenEmpty = true
    }

    private fun cleanName(stack: ItemStack?) = stack?.hoverName?.string?.trim().orEmpty()

    private val lorenzColors = setOf(
        "BLACK", "DARK_BLUE", "DARK_GREEN", "DARK_AQUA", "DARK_RED", "DARK_PURPLE", "GOLD", "GRAY", "DARK_GRAY", "BLUE",
        "GREEN", "AQUA", "RED", "LIGHT_PURPLE", "YELLOW", "WHITE",
    )

    /** The color an item stands for, by its name (SkyHanni's getLorenzColorOrNull). */
    private fun ItemStack.getColorOrNull(): String? = when (val name = cleanName(this)) {
        "Green" -> "DARK_GREEN"
        "Lime" -> "GREEN"
        "Pink" -> "LIGHT_PURPLE"
        "Cyan" -> "DARK_AQUA"
        "Orange" -> "GOLD"
        "Purple" -> "DARK_PURPLE"
        else -> name.uppercase().takeIf { it in lorenzColors }
    }

    private fun slotsInChest(slot: net.minecraft.world.inventory.Slot, screen: net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>) =
        slot.index < screen.menu.slots.size - 36

    // <editor-fold desc="Next click highlighting">
    private fun canHighlight() = config.enabled && config.highlightNextClick && currentAddonPhase == HelperPhase.REPLICATE &&
        ExperimentationTableApi.inAddon

    /** Behind the items, so numbers and counts stay in front (SkyHanni draws them in the background). */
    /**
     * Chronomatron and Ultrasequencer items show no tooltip (their names only get in the way); Superpairs keeps them,
     * but not its glass panes ("Click any button!"), nor the panes of the other experiment menus.
     */
    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (hidesTooltip(event.itemStack)) event.clear()
    }

    /**
     * Whether the tooltip of [stack] is not shown at all (the menu skips it, so lines other mods add, like the mod name,
     * do not leave a box behind).
     */
    @JvmStatic
    fun hidesTooltip(stack: ItemStack): Boolean {
        // Only while playing ("Superpairs (Metaphysical)"…): never in the Stakes menus where the tier is picked, the
        // table, the rewards, or anywhere else (the experiment type is still remembered after leaving it)
        if (!config.hideItemNames) return false
        val title = com.kai.data.InventoryData.openInventoryName?.let { com.kai.utils.StringUtils.run { it.removeColor() } }?.trim() ?: return false
        if (!gameTitle.matches(title)) return false
        // The game's buttons and fillers: colored glass, terracotta, wool, concrete and dyes. Information items (clicks
        // won, round, timer) and the Superpairs cards and rewards keep their tooltip
        val path = BuiltInRegistries.ITEM.getKey(stack.item).path
        // In Superpairs the revealed cards and the rewards are dyes, books…: only the glass of the hidden cards is a button
        val materials = if (title.startsWith("Superpairs")) SUPERPAIRS_BUTTONS else BUTTON_MATERIALS
        val button = materials.any { path.endsWith(it) }
        // Unrevealed cards: "Click any button!", "Click a second button!"…
        val prompt = stack.hoverName.string.let { it.startsWith("Click") && it.contains("button") }
        return button || prompt
    }

    private val gameTitle = Regex("""(?:Superpairs|Chronomatron|Ultrasequencer) \(.+\)""")

    private val BUTTON_MATERIALS = listOf("glass_pane", "glass", "terracotta", "wool", "concrete", "dye")

    private val SUPERPAIRS_BUTTONS = listOf("glass_pane", "glass")

    @HandleEvent
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (!canHighlight() || !slotsInChest(event.slot, event.screen)) return
        if (ExperimentationTableApi.inUltrasequencer && currentUltraSequencerRound >= 1) tryHighlightUltrasequencer(event)
        if (ExperimentationTableApi.inChronomatron && currentChronomatronRound >= 1) tryHighlightChronomatron(event)
    }

    /**
     * The slots still to click, in click order. SkyHanni also asks for a name here, but while you repeat the pattern
     * Hypixel can leave the dyes without one, and then nothing would be marked: the slots are already known from the
     * reading phase.
     */
    private fun ultrasequencerRemaining(): List<Int> =
        hypixelUltrasequencerData.drop(userUltrasequencerProgress.size)

    private fun tryHighlightUltrasequencer(event: SlotBackgroundEvent) {
        val remaining = ultrasequencerRemaining()
        when (remaining.indexOf(event.index)) {
            0 -> event.highlight(NEXT_COLOR)
            1 -> event.highlight(CHRONOMATRON_SECOND_COLOR)
        }
    }

    private fun tryHighlightChronomatron(event: SlotBackgroundEvent) {
        val nextColor = hypixelChronomatronData.getOrNull(userChronomatronProgress.size)
        val nextNextColor = hypixelChronomatronData.getOrNull(userChronomatronProgress.size + 1)
        val color = event.slot.item.getColorOrNull() ?: return
        if (color != nextColor && color != nextNextColor) return
        event.highlight(if (color == nextColor) NEXT_COLOR else CHRONOMATRON_SECOND_COLOR)
    }
    // </editor-fold>

    // <editor-fold desc="Slot click stuff">
    @HandleEvent
    fun onSlotClick(event: SlotClickEvent) {
        if (!config.enabled) return
        if (event.slot == null || event.item == null || !ExperimentationTableApi.inAddon) return
        if (currentAddonPhase != HelperPhase.REPLICATE) return
        // The experiment is still remembered after leaving it: only clicks in its own menu
        val title = com.kai.data.InventoryData.openInventoryName?.let { com.kai.utils.StringUtils.run { it.removeColor() } }?.trim()
        if (title == null || !gameTitle.matches(title)) return
        if (event.slot?.container is net.minecraft.world.entity.player.Inventory) return
        event.handleChronomatronClick()
        event.handleUltrasequencerClick()
    }

    private fun SlotClickEvent.handleChronomatronClick() {
        if (!ExperimentationTableApi.inChronomatron || slot == null) return
        if (userChronomatronProgress.size == hypixelChronomatronData.size) return
        val clickedColor = item?.getColorOrNull()?.takeIf {
            it == hypixelChronomatronData[userChronomatronProgress.size]
        } ?: run {
            if (config.preventMisclicks) cancel()
            return
        }
        userChronomatronProgress.add(clickedColor)
        makePickblock()
    }

    private fun SlotClickEvent.handleUltrasequencerClick() {
        if (!ExperimentationTableApi.inUltrasequencer || slot == null) return
        if (userUltrasequencerProgress.size == hypixelUltrasequencerData.size) return
        val clickedSlot = slotId.takeIf {
            val expectedSlot = hypixelUltrasequencerData[userUltrasequencerProgress.size]
            it == expectedSlot
        } ?: run {
            if (config.preventMisclicks) cancel()
            return
        }
        userUltrasequencerProgress.add(clickedSlot)
        makePickblock()
    }
    // </editor-fold>

    // <editor-fold desc="Item replacing">
    @HandleEvent
    fun onReplaceItem(event: ReplaceItemEvent) {
        if (!canHighlight()) return
        if (!slotsInChest(event.slot, event.screen)) return
        if (ExperimentationTableApi.inChronomatron) event.replaceChronomatronItem()
        if (ExperimentationTableApi.inUltrasequencer) event.replaceUltrasequencerItems()
    }

    private fun ReplaceItemEvent.replaceChronomatronItem() {
        val nextClickColor = hypixelChronomatronData.getOrNull(userChronomatronProgress.size) ?: return
        originalItem.getColorOrNull()?.takeIf { it == nextClickColor } ?: return
        val newItem = originalItem.copy()
        newItem.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)
        replace(newItem)
    }

    private fun ReplaceItemEvent.replaceUltrasequencerItems() {
        val newItem = ultrasequencerDyeMap[hypixelUltrasequencerData.indexOfFirst { it == slot.index } + 1] ?: return
        replace(newItem)
    }
    // </editor-fold>

    // <editor-fold desc="Inventory Update reading logic">
    @HandleEvent
    fun onPlaySound(event: PlaySoundEvent) {
        if (!ExperimentationTableApi.inChronomatron) return
        // This sound indicates when the player has finished a round in chronomatron
        if (event.soundName != "entity.player.levelup" || event.pitch != 1.7619047f || event.volume != 0.7f) return
        lastChronomatronSound = SimpleTimeMark.now()
    }

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = readInventory(event.items)

    /** SkyHanni posts an update right after the menu opens too: the first dyes of Ultrasequencer are already there. */
    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) = readInventory(event.items)

    private fun readInventory(items: Map<Int, ItemStack>) {
        if (!ExperimentationTableApi.inAddon) return

        val oldAddonPhase = currentAddonPhase
        currentAddonPhase = readPhaseOrNull(items) ?: return

        if (ExperimentationTableApi.inChronomatron) readNextChronomatron(items, oldAddonPhase)
        if (ExperimentationTableApi.inUltrasequencer) readUltrasequencer(items)
    }

    private fun readPhaseOrNull(items: Map<Int, ItemStack>): HelperPhase? {
        val phaseItemName = items[PHASE_STATUS_SLOT]?.let(::cleanName) ?: return null
        return when {
            replicatePhaseItemPattern.matches(phaseItemName) -> HelperPhase.REPLICATE
            readPhaseItemPattern.matches(phaseItemName) -> HelperPhase.READ
            else -> null
        }
    }

    private fun readChronomatronRoundOrNull(items: Map<Int, ItemStack>): Int? {
        val roundItemName = items[ROUND_STATUS_SLOT]?.let(::cleanName) ?: return null
        return roundItemPattern.matchEntire(roundItemName)?.groups?.get("round")?.value?.toIntOrNull()
    }

    private fun readNextChronomatron(items: Map<Int, ItemStack>, oldPhase: HelperPhase?) {
        currentChronomatronRound = readChronomatronRoundOrNull(items) ?: return
        val hypixelSizeNow = hypixelChronomatronData.size
        val userSizeNow = userChronomatronProgress.size

        val activeColors = items.values.filter {
            nextChronomatronItemPattern.matches(BuiltInRegistries.ITEM.getKey(it.item).path)
        }.mapNotNull { it.getColorOrNull() }.distinct()

        chronHasBeenEmpty = if (activeColors.isEmpty()) true
        else if (!chronHasBeenEmpty) return
        else false

        val clickedColor = activeColors.firstOrNull { itemColor ->
            val expectedColor = hypixelChronomatronData.getOrNull(chronomatronSequenceIndex)
            expectedColor == null || itemColor == expectedColor
        } ?: return

        val shouldReadLastReplicate = oldPhase == HelperPhase.READ || hypixelSizeNow < currentChronomatronRound
        val isReadingReady = oldPhase == null || oldPhase == HelperPhase.READ
        val shouldNotReadYet = when (currentAddonPhase) {
            HelperPhase.REPLICATE -> !shouldReadLastReplicate
            HelperPhase.READ -> !isReadingReady
            // User hasn't progressed enough or the last sound was too long ago
            else -> userSizeNow < hypixelSizeNow || lastChronomatronSound.isFarPast() && chronomatronSequenceIndex != 0
        }
        if (shouldNotReadYet) return

        // Only record if we're exactly at the next slot, otherwise increment the index
        if (chronomatronSequenceIndex == hypixelSizeNow) {
            hypixelChronomatronData.add(clickedColor)
            lastChronomatronSound = SimpleTimeMark.farPast()
            chronomatronSequenceIndex = 0
            userChronomatronProgress.clear()
        } else chronomatronSequenceIndex++
    }

    private class UltraSequencerSlot(val sequenceNumber: Int, val slotIndex: Int, val itemStack: ItemStack)

    private fun readUltrasequencer(items: Map<Int, ItemStack>) {
        val orderedUltrasequencerSlots = items.filter {
            cleanName(it.value).isNotEmpty()
        }.mapNotNull { (slot, stack) ->
            val sequenceNumber = cleanName(stack).toIntOrNull() ?: return@mapNotNull null
            currentUltraSequencerRound = maxOf(currentUltraSequencerRound, sequenceNumber)
            if (sequenceNumber !in ultrasequencerDyeMap) ultrasequencerDyeMap[sequenceNumber] = stack
            UltraSequencerSlot(sequenceNumber, slot, stack)
        }.sortedBy { it.sequenceNumber }

        val isOld = currentUltraSequencerRound != orderedUltrasequencerSlots.size
        val alreadyKnown = hypixelChronomatronData.size == orderedUltrasequencerSlots.size
        if (isOld || alreadyKnown) return

        hypixelUltrasequencerData.clear()
        userUltrasequencerProgress.clear()
        hypixelUltrasequencerData.addAll(orderedUltrasequencerSlots.map { it.slotIndex })
    }
    // </editor-fold>

    private const val NEXT_COLOR = 0xA078D878.toInt()

    /** Chronomatron's second click is yellowish, the Ultrasequencer one stays light green. */
    private const val CHRONOMATRON_SECOND_COLOR = 0x70E8DC70
}
