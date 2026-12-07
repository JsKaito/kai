package com.kai.features.trading

import com.kai.Kai
import com.kai.access.SignEditAccess
import com.kai.config.ConfigManager
import com.kai.config.features.gui.GuiConfig
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.ScreenMouse
import com.kai.ui.Theme
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import com.kai.api.event.HandleEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getSkyBlockId
import com.kai.utils.compat.McCompat
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.parseNumber
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen
import java.util.concurrent.Executors

/**
 * "lbin" in the price sign of a new auction: when the sign is sent, the mod asks for the lowest BIN of the item at that
 * moment ([com.kai.data.LiveLowestBin]: every page of Hypixel's API), writes it minus 1 coin and sends it. The sign stays open while it asks (and when it
 * can't get a price, so another one can be typed).
 */
@KaiModule
object AuctionLbin {
    private const val enabled = true

    private val createTitles = setOf("Create BIN Auction", "Create Auction")

    /** Hypixel's slot of the item being auctioned in the create menu. */
    private const val ITEM_SLOT = 13

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Kai-AuctionLbin").apply { isDaemon = true } }

    /** The item and amount of the price button clicked last, and when: its sign opens right after. */
    private var item: AuctionUndercut.Auction? = null
    private var count = 1
    private var clickedAt = 0L

    /** The price sign open now, the one waiting for Coflnet, and what is shown under it. */
    private var sign: AbstractSignEditScreen? = null
    private var asking: AbstractSignEditScreen? = null
    private var status: String? = null

    init {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractSignEditScreen || screen === sign) return@register
            if (!enabled || item == null || System.currentTimeMillis() - clickedAt > 5_000) return@register
            sign = screen
            status = null
            warnedPrice = null
            ScreenEvents.afterExtract(screen).register { _, context, mouseX, mouseY, _ ->
                if (sign !== screen) return@register
                val font = Minecraft.getInstance().font
                val text = status ?: "§7Type §elbin§7 to undercut the lowest BIN"
                context.text(font, text, (screen.width - font.width(text.replace(Regex("§."), ""))) / 2, screen.height / 2 + 72, -1, true)
                drawButton(screen, context, mouseX, mouseY)
            }
            ScreenEvents.remove(screen).register { _ ->
                drag = null
                if (sign === screen) sign = null
                if (asking === screen) asking = null
            }
        }
    }

    /** A click on the price button of the create menu: the sign that comes next is the price sign of its item. */
    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotClick(event: SlotClickEvent) {
        if (!enabled) return
        val screen = McCompat.currentScreen() as? AbstractContainerScreen<*> ?: return
        if (screen.title.string.replace(Regex("§."), "").trim() !in createTitles) return
        val name = event.item?.getCleanName()?.trim() ?: return
        if (!name.contains("Price", ignoreCase = true) && !name.contains("Starting Bid", ignoreCase = true)) return
        val stack = screen.menu.slots.getOrNull(ITEM_SLOT)?.item?.takeIf { it.getSkyBlockId() != null } ?: return
        item = AuctionUndercut.itemOf(stack)
        count = stack.count.coerceAtLeast(1)
        clickedAt = System.currentTimeMillis()
    }

    /**
     * The sign is about to be sent (Done or Escape). With "lbin" in it, it is held open while the live price is asked;
     * true when it was held.
     */
    @JvmStatic
    fun holdDone(screen: AbstractSignEditScreen): Boolean {
        if (!enabled || screen !== sign) return false
        val access = screen as SignEditAccess
        val typed = access.`kai$lines`().firstOrNull()?.trim().orEmpty()
        if (!typed.equals("lbin", ignoreCase = true)) return belowNpc(typed.parseNumber()?.toLong())
        if (asking === screen) return true
        val wanted = item
        if (wanted == null) {
            status = "§cThe price of this item can't be looked up"
            return true
        }
        asking = screen
        status = "§eChecking every live BIN on Hypixel…"
        val amount = count
        worker.execute {
            val lowest = runCatching { com.kai.data.LiveLowestBin.find(wanted, amount) }.getOrNull()
            Minecraft.getInstance().execute { answer(screen, lowest) }
        }
        return true
    }

    // ---------------------------------------------------------------- button

    private const val BUTTON_ID = "auction_lbin_button"
    private const val BUTTON_LABEL = "Undercut Lowest BIN"
    private const val BUTTON_HEIGHT = 16

    private val layout: GuiConfig.PanelLayout
        get() = Kai.config.gui.panels.getOrPut(BUTTON_ID) { GuiConfig.PanelLayout() }

    /** While moving the button with right-click: the mouse and the offset when it started. */
    private var drag: IntArray? = null

    private fun buttonWidth() = Minecraft.getInstance().font.width(BUTTON_LABEL) + 12

    /** The button's top left corner: under the sign's hint, or where the user moved it. */
    private fun buttonPos(screen: Screen): Pair<Int, Int> {
        val (mx, my) = ScreenMouse.position()
        val (dx, dy) = drag?.let { (sx, sy, ox, oy) -> ox + (mx.toInt() - sx) to oy + (my.toInt() - sy) } ?: (layout.dx to layout.dy)
        val x = ((screen.width - buttonWidth()) / 2 + dx).coerceIn(0, (screen.width - buttonWidth()).coerceAtLeast(0))
        val y = (screen.height / 2 + 86 + dy).coerceIn(0, (screen.height - BUTTON_HEIGHT).coerceAtLeast(0))
        return x to y
    }

    private fun overButton(screen: Screen, x: Double, y: Double): Boolean {
        val (bx, by) = buttonPos(screen)
        return x >= bx && x < bx + buttonWidth() && y >= by && y < by + BUTTON_HEIGHT
    }

    private fun drawButton(screen: Screen, context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val (x, y) = buttonPos(screen)
        val w = buttonWidth()
        val hovered = drag == null && overButton(screen, mouseX.toDouble(), mouseY.toDouble())
        val busy = asking === screen
        context.roundedRect(x, y, w, BUTTON_HEIGHT, 3, if (hovered) Theme.SURFACE_HOVER else Theme.WINDOW)
        context.roundedOutline(x, y, w, BUTTON_HEIGHT, 3, if (hovered || drag != null) Theme.accent else Theme.BORDER_STRONG)
        context.drawText(if (busy) "§7$BUTTON_LABEL" else "§e$BUTTON_LABEL", x + 6, y + 4)
        if (hovered) {
            val tip = "§7Hold right-click and drag to move"
            val font = Minecraft.getInstance().font
            context.text(font, tip, (screen.width - font.width(tip.replace(Regex("§."), ""))) / 2, y + BUTTON_HEIGHT + 3, -1, true)
        }
    }

    /** The button: writes "lbin" in the sign and sends it, so the live lowest BIN - 1 goes in. */
    private fun press(screen: AbstractSignEditScreen) {
        val access = screen as SignEditAccess
        access.`kai$setFirstLine`("lbin")
        access.`kai$done`()
    }

    init {
        ScreenMouse.register(object : ScreenMouse.Handler {
            override fun onButton(screen: Screen, x: Double, y: Double, button: Int, pressed: Boolean): Boolean {
                val current = sign
                if (!enabled || current == null || screen !== current) return false
                if (!pressed) {
                    val start = drag ?: return true
                    drag = null
                    val (sx, sy, ox, oy) = start
                    layout.dx = ox + (x.toInt() - sx)
                    layout.dy = oy + (y.toInt() - sy)
                    ConfigManager.saveConfig()
                    return true
                }
                if (!overButton(screen, x, y)) return false
                when (button) {
                    InputConstants.MOUSE_BUTTON_LEFT -> press(current)
                    InputConstants.MOUSE_BUTTON_RIGHT -> drag = intArrayOf(x.toInt(), y.toInt(), layout.dx, layout.dy)
                }
                return true
            }
        })
    }

    /** The price the NPC warning was shown for: pressing Done again with it lists it anyway. */
    private var warnedPrice: Long? = null

    /**
     * Whether [price] (of the whole stack) is below what an NPC pays for it: then the sign is held once with a warning,
     * and Done again lists it anyway.
     */
    private fun belowNpc(price: Long?): Boolean {
        if (price == null || price <= 0 || !Kai.config.auctionHouse.warnBelowNpc) return false
        val npc = item?.tag?.let { com.kai.data.ItemPriceApi.npcPrice(it) } ?: return false
        val total = npc * count
        if (price >= total || warnedPrice == price) return false
        warnedPrice = price
        status = "§cAn NPC pays §6${total.toLong().addSeparators()}§c for this. Press Done again to list it anyway."
        return true
    }

    private fun answer(screen: AbstractSignEditScreen, lowest: Long?) {
        if (asking === screen) asking = null
        when {
            lowest == null -> status = "§cCouldn't get the lowest BIN, try again"
            lowest <= 1 -> status = "§cNobody is selling this item right now"
            McCompat.currentScreen() !== screen -> return
            else -> {
                val price = lowest - 1
                status = null
                val access = screen as SignEditAccess
                access.`kai$setFirstLine`(price.toString())
                if (belowNpc(price)) return
                access.`kai$done`()
            }
        }
    }
}
