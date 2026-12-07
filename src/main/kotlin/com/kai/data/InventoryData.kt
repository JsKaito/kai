package com.kai.data

import com.kai.utils.compat.McCompat
import com.kai.api.event.HandleEvent
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.minecraft.TickEvent
import com.kai.module.KaiModule
import com.kai.utils.SimpleTimeMark
import com.kai.utils.StringUtils.formattedText
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack

/**
 * Watches the open chest-like screen every tick and posts inventory events. Hypixel sends the items a moment
 * after the menu opens, so [InventoryOpenEvent] waits until the first items arrive (or a short timeout).
 */
@KaiModule
object InventoryData {
    /** Name of the open inventory with § color codes, or null if none is open. */
    var openInventoryName: String? = null
        private set

    /** Items of the open inventory by slot, only the chest slots. */
    var openInventoryItems: Map<Int, ItemStack> = emptyMap()
        private set

    /** When the last inventory was closed. */
    var lastClosed: SimpleTimeMark = SimpleTimeMark.farPast()
        private set

    private var openScreen: AbstractContainerScreen<*>? = null
    private var ticksOpen = 0
    private var openEventSent = false
    private var lastSignature: List<String> = emptyList()

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onTick(event: TickEvent) {
        val screen = McCompat.currentScreen() as? AbstractContainerScreen<*>
        val tracked = screen?.takeIf { it !is InventoryScreen && it !is CreativeModeInventoryScreen }

        if (tracked !== openScreen) {
            close()
            openScreen = tracked
            ticksOpen = 0
            openEventSent = false
            lastSignature = emptyList()
        }
        tracked ?: return
        poll(tick = true)
    }

    /** Container packets only change the slots; the update event is posted once per tick, like SkyHanni's lateEvent. */
    @JvmStatic
    fun onContainerPacket() {
    }

    private fun poll(tick: Boolean) {
        val tracked = openScreen ?: return
        if (tick) ticksOpen++

        val name = tracked.title.formattedText()
        val slots = tracked.menu.slots
        val size = (slots.size - PLAYER_INVENTORY_SLOTS).coerceAtLeast(0)
        val items = (0 until size).mapNotNull { index ->
            slots[index].item.takeIf { !it.isEmpty }?.let { index to it }
        }.toMap()
        val signature = items.map { (slot, item) -> "$slot:${item.item}:${item.count}:${item.hoverName.string}" }

        openInventoryName = name
        openInventoryItems = items

        if (!openEventSent) {
            if (items.isEmpty() && ticksOpen < LOAD_TIMEOUT_TICKS) return
            openEventSent = true
            lastSignature = signature
            InventoryOpenEvent(name, size, items).post()
            return
        }

        if (signature != lastSignature) {
            lastSignature = signature
            InventoryUpdatedEvent(name, size, items).post()
        }
    }

    private fun close() {
        val name = openInventoryName ?: return
        lastClosed = SimpleTimeMark.now()
        openInventoryName = null
        openInventoryItems = emptyMap()
        if (openEventSent) InventoryCloseEvent(name).post()
    }

    private const val PLAYER_INVENTORY_SLOTS = 36
    private const val LOAD_TIMEOUT_TICKS = 10
}
