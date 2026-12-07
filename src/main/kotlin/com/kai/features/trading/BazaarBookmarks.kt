package com.kai.features.trading

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.ConfigManager
import com.kai.config.features.trading.BazaarConfig.Bookmark
import com.kai.data.BazaarMarket
import com.kai.data.ItemPriceApi
import com.kai.events.inventory.SlotClickEvent
import com.kai.mixin.AbstractContainerScreenAccessor
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.SkyBlockUtils
import com.kai.utils.compat.McCompat
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ConfirmLinkScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack
import java.net.URI

/**
 * Bookmarks and product pages, like BtrBz's:
 * - next to every bazaar menu, a panel with your bookmarked products (click one to open it; Shift+Click removes it).
 *   On a product page the panel also bookmarks that product, and opens its page on the chosen price website.
 * - Ctrl+Shift+Click on a bazaar item, in any menu or your inventory, opens its page on that website.
 */
@KaiModule
object BazaarBookmarks {
    private val config get() = Kai.config.bazaar

    private val panel = BazaarPanel("bazaar_bookmarks").apply {
        // Dragging a bookmark moves it in the list
        onReorder = { from, to ->
            val list = config.bookmarks.list
            if (from in list.indices && to in list.indices) {
                list.add(to, list.removeAt(from))
                ConfigManager.saveConfig()
            }
        }
    }

    init {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractContainerScreen<*>) return@register
            panel.clear()
            ScreenEvents.afterExtract(screen).register { _, context, mouseX, mouseY, _ ->
                val rows = rows()
                if (rows.isEmpty()) {
                    panel.clear()
                    return@register
                }
                val access = screen as AbstractContainerScreenAccessor
                val title = "§b★ Bookmarks"
                val width = panel.width(title, rows).coerceAtLeast(110)
                var x = access.`kai$getLeftPos`() + access.`kai$getImageWidth`() + 4
                if (x + width > screen.width - 2) x = (access.`kai$getLeftPos`() - width - 4).coerceAtLeast(2)
                panel.draw(context, x, access.`kai$getTopPos`(), title, rows, mouseX, mouseY, width)
            }
        }
    }

    private fun bookmarked(name: String): Bookmark? = config.bookmarks.list.firstOrNull { it.item.trim().equals(name, ignoreCase = true) }

    private fun rows(): List<BazaarPanel.Row> {
        if (!SkyBlockUtils.inSkyBlock || !BazaarContext.inBazaar) return emptyList()
        val bookmarks = config.bookmarks
        val rows = mutableListOf<BazaarPanel.Row>()
        val onProduct = BazaarContext.menu == BazaarContext.Menu.PRODUCT
        val product = BazaarContext.productName
        if (onProduct && product != null) {
            val existing = bookmarked(product)
            rows += if (existing != null) {
                BazaarPanel.Row("§e★ §7Remove bookmark") { _ ->
                    config.bookmarks.list.remove(existing)
                    ConfigManager.saveConfig()
                }
            } else {
                BazaarPanel.Row("§7☆ Bookmark this") { _ ->
                    config.bookmarks.list += Bookmark().also { it.item = product }
                    ConfigManager.saveConfig()
                }
            }
            val id = BazaarContext.productId
            if (config.links.enabled && id != null) {
                rows += BazaarPanel.Row("§7Open on §b${config.links.site}", tooltip = "§7Opens this product's page in your browser") { _ -> openLink(id) }
            }
            rows += BazaarPanel.Row.SEPARATOR
            rows += BazaarAlerts.panelRows(product, id)
        }
        if (bookmarks.list.any { it.item.isNotBlank() }) {
            if (rows.isNotEmpty()) rows += BazaarPanel.Row.SEPARATOR
            for ((index, bookmark) in bookmarks.list.withIndex()) {
                val name = bookmark.item.trim()
                if (name.isEmpty()) continue
                val price = BazaarContext.productIdOf(name)?.let { BazaarMarket.product(it) }?.bestSellOffer
                rows += BazaarPanel.Row(
                    "§f$name",
                    price?.let { "§6${BazaarContext.coins(it)}" } ?: "",
                    tooltip = "§7Instant buy: §6${price?.let { BazaarContext.coins(it) } ?: "?"}\n§eClick: open\n§eShift+Click: remove\n§eDrag: move",
                    order = index,
                ) { shift ->
                    if (shift) {
                        config.bookmarks.list.remove(bookmark)
                        ConfigManager.saveConfig()
                    } else {
                        ChatUtils.sendMessageToServer("/bz $name")
                    }
                }
            }
        }
        return rows
    }

    // ---- Product pages

    /** Ctrl+Shift+Click on a bazaar item opens its page. */
    @HandleEvent(onlyOnSkyblock = true)
    fun onClick(event: SlotClickEvent) {
        if (!config.links.enabled) return
        val mc = Minecraft.getInstance()
        if (!mc.hasControlDown() || !mc.hasShiftDown()) return
        val stack = event.item?.takeIf { !it.isEmpty } ?: return
        val id = productOf(stack) ?: return
        event.cancel()
        openLink(id)
    }

    private fun productOf(stack: ItemStack): String? {
        stack.getInternalName()?.let { ItemPriceApi.bazaarId(it) }?.let { return it }
        if (!BazaarContext.inBazaar) return null
        // Bazaar menu items have no SkyBlock id: their name says the product ("BUY Enchanted Coal" in the orders menu)
        val name = stack.getCleanName().trim().removePrefix("BUY ").removePrefix("SELL ")
        return BazaarContext.productIdOf(name)
    }

    private fun openLink(productId: String) {
        val url = config.links.site.url.format(productId)
        val screen = McCompat.currentScreen()
        Minecraft.getInstance().execute { ConfirmLinkScreen.confirmLinkNow(screen, URI(url)) }
    }
}
