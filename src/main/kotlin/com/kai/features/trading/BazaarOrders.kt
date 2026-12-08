package com.kai.features.trading

import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.BazaarMarket
import com.kai.data.ProfileStorageData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.render.ReplaceItemEvent
import com.kai.utils.DelayedRun
import kotlin.time.Duration.Companion.milliseconds
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.render.ContainerRenderEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.events.render.SlotForegroundEvent
import com.kai.module.KaiModule
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.parseNumber
import com.kai.utils.StringUtils.shortFormat
import com.kai.utils.compat.McCompat
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.world.item.ItemStack
import kotlin.math.abs
import kotlin.math.round

/**
 * Your bazaar orders, the way BtrBz tracks them:
 * - TOP: yours is the best price (and the only order at it)
 * - MATCHED: someone else has an order at your same price
 * - UNDERCUT: someone has a better price (a higher buy order, or a cheaper sell offer)
 * plus filled and expired orders, which wait to be claimed.
 *
 * Orders are read from "Your Bazaar Orders" / "Co-op Bazaar Orders" (also the ones of your co-op; name, type, price, amount, how much is filled) and
 * from the bazaar chat (setup, filled, claimed, cancelled, flipped). Each [BazaarMarket] update compares them with the
 * order book: the chat warns when one gets undercut; the orders menu colors them and their descriptions show the status,
 * the orders and items ahead and an estimated fill time; the Orders HUD lists them on screen.
 */
@KaiModule
object BazaarOrders {
    private val config get() = Kai.config.bazaar

    private const val EPSILON = 0.05

    enum class Status { UNKNOWN, TOP, MATCHED, UNDERCUT }

    class Order {
        @Expose var name: String = ""
        @Expose var productId: String = ""

        /** True for a buy order, false for a sell offer. */
        @Expose var buy: Boolean = true
        @Expose var price: Double = 0.0
        @Expose var amount: Int = 0
        @Expose var filledAmount: Int = 0
        @Expose var filled: Boolean = false
        @Expose var expired: Boolean = false
        @Expose var status: Status = Status.UNKNOWN
        @Expose var undercutBy: Double = 0.0
        @Expose var ordersAhead: Int = 0
        @Expose var itemsAhead: Long = 0

        /** Other orders at the same price (and their items), when matched. */
        @Expose var ordersMatched: Int = 0
        @Expose var itemsMatched: Long = 0
        @Expose var notified: Status = Status.UNKNOWN

        /** Items or coins of it are waiting to be claimed (a green dot), until they are claimed. */
        @Expose var toClaim: Boolean = false

        /** Checked since the game started: what it was before is known, so a change of it is news. */
        var checkedLive: Boolean = false

        val typeName: String get() = if (buy) "Buy Order" else "Sell Offer"
        val open: Boolean get() = !filled && !expired
        val remaining: Int get() = (amount - filledAmount).coerceAtLeast(0)
    }

    val orders: MutableList<Order>? get() = ProfileStorageData.profileSpecific?.bazaarOrders

    /** The order whose "Order options" were opened last (to flip or cancel it). */
    var lastOpened: Order? = null
        private set

    /** The orders of the open orders menu, by slot, for the colors. */
    private var slotOrders: Map<Int, Order> = emptyMap()

    /** The item of the order clicked last in the orders menu, and the last order cancelled (name and item). */
    private var lastOpenedStack: ItemStack? = null
    private var lastCancelled: Pair<String, ItemStack>? = null

    /**
     * The exact price of the order confirmed last (buy or not, price, when). The setup message only gives the total,
     * rounded to whole coins: 4x at 15,000,000.1 says 60,000,000, which would make the order 15,000,000 and look
     * undercut by itself.
     */
    private var confirmed: Triple<Boolean, Double, Long>? = null

    /** The empty slot left of the "Go Back" arrow of the orders menu, where the last cancelled order is shown. */
    private var reopenSlot = -1

    private val pricePattern = Regex("^Price per unit: ([\\d,.]+) coins")
    private val amountPattern = Regex("^(?:Order|Offer) amount: ([\\d,]+)x")
    private val filledLorePattern = Regex("^Filled: ([\\d,.kKmM]+)/")
    private val setupPattern = Regex("^\\[Bazaar] (Buy Order|Sell Offer) Setup! ([\\d,]+)x (.+) for ([\\d,.]+) coins")
    private val filledPattern = Regex("^\\[Bazaar] Your (Buy Order|Sell Offer) for ([\\d,]+)x (.+) was filled!")
    private val claimedBoughtPattern = Regex("^\\[Bazaar] Claimed ([\\d,]+)x (.+) worth [\\d,.]+ coins bought for")
    private val claimedSoldPattern = Regex("^\\[Bazaar] Claimed [\\d,.]+ coins from selling ([\\d,]+)x (.+) at")
    private val cancelledCoinsPattern = Regex("^\\[Bazaar] Cancelled! Refunded ([\\d,.]+) coins from cancelling")
    private val cancelledItemsPattern = Regex("^\\[Bazaar] Cancelled! Refunded ([\\d,]+)x (.+) from cancelling")
    private val flippedPattern = Regex("^\\[Bazaar] Order Flipped! ([\\d,]+)x (.+) for ([\\d,.]+) coins of total expected profit")

    init {
        BazaarMarket.keepFresh { orders?.any { it.open } == true && (config.tracking.undercutAlert || config.hud.enabled) }
        BazaarMarket.onUpdate { checkAll() }
    }

    // ---- Reading your orders

    @HandleEvent(onlyOnSkyblock = true)
    fun onInventoryOpen(event: InventoryOpenEvent) = readMenu(event, opened = true)

    @HandleEvent(onlyOnSkyblock = true)
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = readMenu(event, opened = false)

    private fun readMenu(event: InventoryEvent, opened: Boolean) {
        if (BazaarContext.menu != BazaarContext.Menu.ORDERS) {
            slotOrders = emptyMap()
            return
        }
        val list = orders ?: return
        val seen = mutableListOf<Order>()
        val bySlot = HashMap<Int, Order>()
        for ((slot, stack) in event.items) {
            val read = orderOf(stack) ?: continue
            val order = list.firstOrNull { it.sameAs(read) }?.also {
                it.filledAmount = read.filledAmount
                it.filled = read.filled
                it.expired = read.expired
                it.toClaim = read.toClaim
            } ?: read
            seen += order
            bySlot[slot] = order
        }
        slotOrders = bySlot
        reopenSlot = event.items.entries.firstOrNull { it.value.getCleanName().trim() == "Go Back" }?.key
            ?.let { it - 1 }?.takeIf { free(event.items[it] ?: ItemStack.EMPTY) } ?: -1
        // Once the whole menu is there (its "Go Back" arrow), it shows every order: the ones missing were claimed or
        // cancelled, also after a click in it (an update)
        val complete = event.items.values.any { it.getCleanName().trim() == "Go Back" }
        if (!opened && !complete && seen.isEmpty()) return
        val kept = if (complete || opened) seen else (list.filter { old -> seen.none { it === old } } + seen)
        list.clear()
        list += kept.distinct()
        checkAll()
    }

    /** An order of the orders menu: "BUY Enchanted Coal" with its price, amount and how much is filled. */
    fun orderOf(stack: ItemStack): Order? {
        val title = stack.getCleanName().trim()
        val buy = when {
            title.startsWith("BUY ") -> true
            title.startsWith("SELL ") -> false
            else -> return null
        }
        val lore = stack.getCleanLore().map { it.trim() }
        val price = lore.firstNotNullOfOrNull { pricePattern.find(it) }?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
            ?: return null
        val amount = lore.firstNotNullOfOrNull { amountPattern.find(it) }?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            ?: return null
        val order = newOrder(title.substringAfter(' ').trim(), buy, price, amount) ?: return null
        order.expired = lore.any { it == "Expired!" }
        order.filled = lore.any { it.startsWith("Filled:") && it.endsWith("100%!") }
        order.filledAmount = if (order.filled) {
            amount
        } else {
            lore.firstNotNullOfOrNull { filledLorePattern.find(it) }?.groupValues?.get(1)?.parseNumber()?.toInt() ?: 0
        }
        order.toClaim = lore.any { it.contains("to claim", ignoreCase = true) }
        return order
    }

    private fun newOrder(name: String, buy: Boolean, price: Double, amount: Int): Order? {
        val product = BazaarContext.productIdOf(name) ?: return null
        return Order().apply {
            this.name = name
            productId = product
            this.buy = buy
            this.price = price
            this.amount = amount
        }
    }

    private fun Order.sameAs(other: Order) =
        productId == other.productId && buy == other.buy && abs(price - other.price) < EPSILON && amount == other.amount

    /** Remembers which order was clicked in the orders menu: its "Order options" come next. */
    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotClick(event: SlotClickEvent) {
        when (BazaarContext.menu) {
            BazaarContext.Menu.ORDERS -> {
                // The last cancelled order, left of the arrow: opens its product
                val cancelled = lastCancelled?.takeIf { !it.second.isEmpty }
                if (event.slotId == reopenSlot && cancelled != null && free(event.item ?: ItemStack.EMPTY)) {
                    event.cancel()
                    ChatUtils.sendMessageToServer("/bz ${with(com.kai.utils.StringUtils) { cancelled.first.removeItemSymbol() }}")
                    return
                }
                val stack = event.item ?: return
                val read = orderOf(stack) ?: return
                lastOpened = orders?.firstOrNull { it.sameAs(read) } ?: read
                lastOpenedStack = stack.copy()
            }
            BazaarContext.Menu.CONFIRM_BUY, BazaarContext.Menu.CONFIRM_SELL -> {
                val stack = event.item ?: return
                val buy = when (stack.getCleanName().trim()) {
                    "Buy Order" -> true
                    "Sell Offer" -> false
                    else -> return
                }
                val price = stack.getCleanLore().firstNotNullOfOrNull { pricePattern.find(it.trim()) }?.groupValues?.get(1)
                    ?.replace(",", "")?.toDoubleOrNull() ?: return
                confirmed = Triple(buy, price, System.currentTimeMillis())
            }
            BazaarContext.Menu.ORDER_OPTIONS -> {
                // Ctrl+Click on Cancel Order copies what the buy order still had to fill
                if (event.item?.getCleanName()?.trim() != "Cancel Order") return
                val left = leftToFill() ?: return
                if (!net.minecraft.client.Minecraft.getInstance().hasControlDown()) return
                net.minecraft.client.Minecraft.getInstance().keyboardHandler.clipboard = left.toString()
                ChatUtils.chat("Copied §b${left.addSeparators()}§e, the amount the order still had to fill.")
            }
            else -> {}
        }
    }

    /** What the buy order whose options are open still has to fill. */
    private fun leftToFill(): Int? {
        // Hypixel's own count in Cancel Order ("from 2,931x missing items"): the saved order can be behind it
        val cancel = com.kai.data.InventoryData.openInventoryItems.values.firstOrNull { it.getCleanName().trim() == "Cancel Order" }
        val lore = cancel?.getCleanLore()?.joinToString(" ") { it.trim() }
        Regex("""from ([\d,]+)x missing items""").find(lore.orEmpty())?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            ?.let { return it.takeIf { left -> left > 0 } }
        return lastOpened?.takeIf { it.buy && it.remaining > 0 }?.remaining
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        val message = event.cleanMessage.trim()
        if (!message.startsWith("[Bazaar]")) return
        val list = orders ?: return
        setupPattern.find(message)?.let { match ->
            val amount = match.groupValues[2].replace(",", "").toIntOrNull() ?: return
            val total = match.groupValues[4].replace(",", "").toDoubleOrNull() ?: return
            if (amount <= 0) return
            // The message gives the total, rounded: the exact price is the one just confirmed, when it fits
            val buy = match.groupValues[1] == "Buy Order"
            val approx = round(total / amount * 10) / 10
            val price = confirmed?.takeIf { (side, exact, at) ->
                side == buy && System.currentTimeMillis() - at < 60_000 && abs(exact * amount - total) <= 1.0
            }?.second ?: approx
            confirmed = null
            newOrder(match.groupValues[3].trim(), buy, price, amount)?.let {
                list += it
                checkAll()
            }
            return
        }
        filledPattern.find(message)?.let { match ->
            val buy = match.groupValues[1] == "Buy Order"
            val amount = match.groupValues[2].replace(",", "").toIntOrNull()
            val product = BazaarContext.productIdOf(match.groupValues[3].trim()) ?: return
            val order = list.firstOrNull { it.open && it.productId == product && it.buy == buy && it.amount == amount }
                ?: list.firstOrNull { it.open && it.productId == product && it.buy == buy }
                ?: return
            order.filled = true
            order.filledAmount = order.amount
            order.toClaim = true
            return
        }
        claimedBoughtPattern.find(message)?.let { claimed(list, true, it.groupValues[2]) }
        claimedSoldPattern.find(message)?.let { claimed(list, false, it.groupValues[2]) }
        cancelledItemsPattern.find(message)?.let { match ->
            cancelled(list, match.groupValues[2].trim(), buy = false)
            return
        }
        cancelledCoinsPattern.find(message)?.let {
            cancelled(list, lastOpened?.takeIf { it.buy }?.name, buy = true)
            return
        }
        flippedPattern.find(message)?.let { match ->
            val amount = match.groupValues[1].replace(",", "").toIntOrNull() ?: return
            val name = match.groupValues[2].trim()
            val product = BazaarContext.productIdOf(name) ?: return
            // The filled buy order became a sell offer at the price typed in the flip sign
            val flipped = lastOpened?.takeIf { it.buy && it.productId == product }
                ?: list.firstOrNull { it.buy && it.productId == product && !it.open }
            flipped?.let { old -> list.removeIf { it === old } }
            val price = BazaarMarket.product(product)?.bestSellOffer ?: return
            newOrder(name, false, price, amount)?.let {
                list += it
                checkAll()
            }
        }
    }

    /** A claim of a filled order: it is gone from the menu. */
    private fun claimed(list: MutableList<Order>, buy: Boolean, name: String) {
        val product = BazaarContext.productIdOf(name.trim()) ?: return
        val order = list.firstOrNull { it.productId == product && it.buy == buy && !it.open }
            ?: list.firstOrNull { it.productId == product && it.buy == buy && it.filledAmount > 0 }
            ?: return
        if (!order.open) list.remove(order) else order.toClaim = false
    }

    /** A cancelled order: gone from your orders, and shown left of the arrow of the orders menu. */
    private fun cancelled(list: MutableList<Order>, name: String?, buy: Boolean) {
        val order = lastOpened
        // The order whose options were opened, or else the open order of that item and side
        val stored = order?.let { o -> list.firstOrNull { it === o } ?: list.firstOrNull { it.sameAs(o) } }
            ?.takeIf { name == null || it.name.equals(name, ignoreCase = true) }
            ?: name?.let { n -> list.firstOrNull { it.open && it.buy == buy && it.name.equals(n, ignoreCase = true) } }
        stored?.let { s -> list.removeIf { it === s } }
        val product = name ?: order?.name ?: return
        lastCancelled = product to (lastOpenedStack?.takeIf { order != null && order.name.equals(product, ignoreCase = true) } ?: ItemStack.EMPTY)
    }

    // ---- Checking the order book

    private fun checkAll() {
        val list = orders?.toList() ?: return
        for (order in list) {
            if (!order.open) continue
            val product = BazaarMarket.product(order.productId) ?: continue
            update(order, if (order.buy) product.buyOrders else product.sellOffers, list)
        }
    }

    /**
     * Like BtrBz: compares the order with the best price level of its side. A better level is an undercut, the same
     * price with more orders in it is a match. Your own orders only leave a level out when the level really holds
     * them (as many orders and at least their items): an order the mod still remembers but that is gone (claimed,
     * cancelled or filled without the mod seeing it) never hides an undercut or a match.
     */
    private fun update(order: Order, book: List<BazaarMarket.Level>, all: List<Order>) {
        fun mineAt(level: BazaarMarket.Level, includeSelf: Boolean): Int {
            val mine = all.filter {
                (includeSelf || it !== order) && it.open && it.productId == order.productId && it.buy == order.buy && abs(it.price - level.price) < EPSILON
            }.distinctBy { System.identityHashCode(it) }
            // Remembered orders that do not fit in the level are not all really there: count none of them
            return if (mine.size <= level.orders && mine.sumOf { it.remaining.toLong() } <= level.amount) mine.size else 0
        }
        // Price levels better than yours, with how many orders and items each has
        var ordersAhead = 0
        var itemsAhead = 0L
        var best: Double? = null
        var othersAtMine = 0
        var itemsAtMine = 0L
        for (level in book) {
            val better = if (order.buy) level.price > order.price + EPSILON else level.price < order.price - EPSILON
            when {
                better -> {
                    // A level made only of your own orders of the same item is not an undercut
                    val mine = mineAt(level, includeSelf = false)
                    val others = level.orders - mine
                    if (others <= 0) continue
                    if (best == null) best = level.price
                    ordersAhead += others
                    itemsAhead += if (mine == 0) level.amount else (level.amount * others / level.orders.coerceAtLeast(1))
                }
                abs(level.price - order.price) < EPSILON -> {
                    if (best == null) best = level.price
                    othersAtMine = level.orders - mineAt(level, includeSelf = true).coerceAtLeast(1)
                    // Their share of the items at your price, for the matched alert
                    if (othersAtMine > 0) itemsAtMine = level.amount * othersAtMine / level.orders.coerceAtLeast(1)
                }
                else -> break
            }
        }
        order.ordersAhead = ordersAhead
        order.itemsAhead = itemsAhead
        order.ordersMatched = othersAtMine.coerceAtLeast(0)
        order.itemsMatched = itemsAtMine
        order.status = when {
            best == null -> Status.TOP
            ordersAhead > 0 -> Status.UNDERCUT
            othersAtMine > 0 -> Status.MATCHED
            else -> Status.TOP
        }
        order.undercutBy = if (order.status == Status.UNDERCUT && best != null) abs(best - order.price) else 0.0
        // The first check of an order (just set up, or after starting the game) only learns where it stands: an
        // order placed behind others, or undercut while you were away, is no news of this moment
        if (!order.checkedLive) {
            order.checkedLive = true
            if (order.status == Status.TOP) {
                order.notified = Status.UNKNOWN
                alerted.remove(order.key())
            } else {
                order.notified = order.status
                alerted[order.key()] = order.status
            }
            return
        }
        notify(order)
    }

    /** What was last said in chat about each order, kept also when an order is read again from the menu. */
    private val alerted = HashMap<String, Status>()

    private fun Order.key() = "$productId|$buy|$price|$amount"

    /**
     * Chat alerts, without sound: once when an order gets undercut (or matched), never again until it is the best
     * again (undercut again at another price says nothing), and once when it is. Of several orders of the same item
     * and side, only one is told about.
     */
    private fun notify(order: Order) {
        if (order.notified == Status.UNKNOWN) alerted[order.key()]?.let { order.notified = it }
        val status = order.status
        val tracking = config.tracking
        if (status == Status.UNKNOWN) return
        if (status == Status.TOP) {
            val was = order.notified
            order.notified = Status.UNKNOWN
            alerted.remove(order.key())
            if (was == Status.UNKNOWN || !tracking.undercutAlert) return
            val best = if (order.buy) "best order" else "best offer"
            alert(order, "§aYour ${order.typeName} for §6${order.amount.addSeparators()}x ${order.name} §a(${coins(order.price)}) has regained $best")
            return
        }
        // Already told: an order undercut again, or undercut after being matched, says nothing new
        if (order.notified == Status.UNDERCUT || order.notified == status) return
        if (!tracking.undercutAlert) return
        if (status == Status.MATCHED && !tracking.matchedAlert) return
        val sameItem = orders.orEmpty().any {
            it !== order && it.open && it.productId == order.productId && it.buy == order.buy && abs(it.price - order.price) < EPSILON &&
                it.notified == status
        }
        order.notified = status
        alerted[order.key()] = status
        if (sameItem) return
        val text = when (status) {
            Status.UNDERCUT -> {
                "§cYour ${order.typeName} for §6${order.amount.addSeparators()}x ${order.name.trim()} §cwas " +
                    "undercut by §e${coins(order.undercutBy)} §7(${order.itemsAhead.addSeparators()} items in ${order.ordersAhead} " +
                    "order${if (order.ordersAhead == 1) "" else "s"})"
            }
            else -> "§eYour ${order.typeName} for §6${order.amount.addSeparators()}x ${order.name.trim()} §ewas matched" +
                if (order.ordersMatched > 0) " §7(${order.itemsMatched.addSeparators()} items in ${order.ordersMatched} " +
                    "order${if (order.ordersMatched == 1) "" else "s"})" else ""
        }
        alert(order, text)
    }

    /** A chat alert about an order, with [Open] for your orders. */
    private fun alert(order: Order, text: String) {
        val open = Component.literal(" §e[Open]").withStyle {
            it.withClickEvent(ClickEvent.RunCommand("/managebazaarorders"))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("§eClick to open your bazaar orders")))
        }
        ChatUtils.chat(Component.literal(text).append(open))
    }

    /** Minutes until the order is filled: the items ahead of it and its own remaining items, at last week's pace. */
    fun fillMinutes(order: Order): Double? {
        val product = BazaarMarket.product(order.productId) ?: return null
        return BazaarMarket.fillMinutes(product, order.buy, order.itemsAhead + order.remaining)
    }

    // ---- Orders menu: descriptions and colors

    @HandleEvent(onlyOnSkyblock = true)
    fun onToolTip(event: ToolTipEvent) {
        (McCompat.currentScreen() as? com.kai.mixin.AbstractContainerScreenAccessor)?.`kai$getHoveredSlot`()
            ?.let { reopenStack(it) }?.let {
                val name = lastCancelled?.first ?: return
                event.clear()
                event.addLine("§e$name")
                event.addLine("§8The order you just cancelled")
                event.addLine("")
                event.addLine("§eClick to open it in the bazaar")
                return
            }
        if (BazaarContext.menu == BazaarContext.Menu.ORDER_OPTIONS) {
            if (event.itemStack.getCleanName().trim() != "Cancel Order") return
            val left = leftToFill() ?: return
            event.addLine("")
            event.addLine("§bCtrl+Click to copy §e${left.addSeparators()}§b (left to fill)")
            return
        }
        if (BazaarContext.menu != BazaarContext.Menu.ORDERS) return
        orderOf(event.itemStack)?.let { read ->
            // What the whole order costs (or pays), under its price per unit
            val index = event.toolTip.indexOfFirst { it.string.replace(Regex("§."), "").trim().startsWith("Price per unit:") }
            if (index >= 0) {
                val total = String.format(java.util.Locale.US, "%,.1f", read.price * read.amount).removeSuffix(".0")
                event.insertLine(index + 1, "§7Order price: §6$total coins")
            }
        }
        val menu = config.ordersMenu
        if (!menu.statusLore && !menu.fillTime) return
        val probe = orderOf(event.itemStack) ?: return
        val order = orders?.firstOrNull { it.sameAs(probe) } ?: return
        if (!order.open) return
        event.addLine("")
        if (menu.statusLore) {
            when (order.status) {
                Status.UNKNOWN -> event.addLine("§8Checking the order book…")
                Status.TOP -> event.addLine("§a§lTOP ${if (order.buy) "ORDER" else "OFFER"}")
                Status.MATCHED -> event.addLine("§e§lMATCHED")
                Status.UNDERCUT -> {
                    event.addLine("§c§lUNDERCUT §cby §e${coins(order.undercutBy)} coins")
                    event.addLine(
                        "§7Ahead: §e${order.ordersAhead} order${if (order.ordersAhead == 1) "" else "s"} §7(§e${order.itemsAhead.addSeparators()} items§7)",
                    )
                }
            }
        }
        if (menu.fillTime && order.status != Status.UNKNOWN) {
            val minutes = fillMinutes(order)
            event.addLine(
                if (minutes == null) "§7Estimated fill: §8no recent trades"
                else "§7Estimated fill: §b~${BazaarMarket.formatMinutes(minutes)} §8(last week's pace)",
            )
        }
    }

    private fun colorOf(order: Order): Int? = when {
        order.filled -> 0x80FFAA00.toInt()
        order.expired -> 0x80555555.toInt()
        order.status == Status.TOP -> 0x6055FF55
        order.status == Status.MATCHED -> 0x70FFFF55
        order.status == Status.UNDERCUT -> 0x70FF5555
        else -> null
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotBackground(event: SlotBackgroundEvent) {
        when (BazaarContext.menu) {
            BazaarContext.Menu.ORDERS -> {
                if (!config.ordersMenu.statusLore || event.slot.container is net.minecraft.world.entity.player.Inventory) return
                val order = slotOrders[event.index] ?: return
                colorOf(order)?.let { event.highlight(it) }
            }
            BazaarContext.Menu.MAIN -> if (config.ordersMenu.claimable && hasClaimable(event.slot.item)) event.highlight(0x80FFAA00.toInt())
            else -> {}
        }
    }

    /** The slot left of the arrow is free: empty or a glass pane, never one of Hypixel's buttons. */
    private fun free(stack: ItemStack): Boolean =
        stack.isEmpty || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.item).path.endsWith("glass_pane")

    /** The order cancelled just now, in place of the glass left of the arrow, until the orders are left. */
    private fun reopenStack(slot: net.minecraft.world.inventory.Slot): ItemStack? {
        if (BazaarContext.menu != BazaarContext.Menu.ORDERS || slot.index != reopenSlot) return null
        if (slot.container is net.minecraft.world.entity.player.Inventory || !free(slot.item)) return null
        return lastCancelled?.second?.takeIf { !it.isEmpty }
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onReplace(event: ReplaceItemEvent) {
        reopenStack(event.slot)?.let { event.replace(it) }
    }

    /** The cancelled order is forgotten once you go to another menu or close the bazaar. */
    @HandleEvent(onlyOnSkyblock = true)
    fun onAnyOpen(event: InventoryOpenEvent) {
        val menu = BazaarContext.menu
        if (menu != BazaarContext.Menu.ORDERS && menu != BazaarContext.Menu.ORDER_OPTIONS) lastCancelled = null
    }

    @HandleEvent
    fun onClose(event: InventoryCloseEvent) {
        DelayedRun.runDelayed(500.milliseconds) {
            if (McCompat.currentScreen() !is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>) lastCancelled = null
        }
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotForeground(event: SlotForegroundEvent) {
        // A green dot on orders with something to claim
        if (BazaarContext.menu == BazaarContext.Menu.ORDERS && event.inMenu && config.ordersMenu.statusLore) {
            if (slotOrders[event.slot.index]?.toClaim == true) claimDot(event.context, event.slot.x + 11, event.slot.y)
            return
        }
        if (BazaarContext.menu != BazaarContext.Menu.MAIN || !config.ordersMenu.claimable || !event.inMenu) return
        if (!hasClaimable(event.stack)) return
        val font = net.minecraft.client.Minecraft.getInstance().font
        event.context.text(font, "§6§l!", event.slot.x + 12, event.slot.y - 1, -1, true)
    }

    /** A small round green dot of 5x5 pixels at [x], [y]. */
    private fun claimDot(context: GuiGraphicsExtractor, x: Int, y: Int) {
        context.fill(x + 1, y, x + 4, y + 5, 0xFF1E7A1E.toInt())
        context.fill(x, y + 1, x + 5, y + 4, 0xFF1E7A1E.toInt())
        context.fill(x + 1, y + 1, x + 4, y + 4, 0xFF55FF55.toInt())
    }

    private fun hasClaimable(stack: ItemStack): Boolean {
        if (stack.isEmpty || stack.getCleanName().trim() != "Manage Orders") return false
        return stack.getCleanLore().any { it.contains("to claim", ignoreCase = true) }
    }

    // ---- Orders HUD

    /** Coins in your open buy orders, and what your open sell offers will pay after tax. */
    fun orderValue(): Pair<Double, Double> {
        val list = orders ?: return 0.0 to 0.0
        val tax = config.dailyLimit.taxRate()
        val buys = list.filter { it.open && it.buy }.sumOf { it.price * it.remaining }
        val sells = list.filter { it.open && !it.buy }.sumOf { it.price * it.remaining * (1 - tax) }
        return buys to sells
    }

    private fun hudLines(): List<OverlayLine> {
        val hud = config.hud
        val lines = mutableListOf<OverlayLine>()
        val list = orders.orEmpty()
        val sorted = list.sortedWith(compareBy({ rank(it) }, { it.name }))
        for (order in sorted) {
            val side = if (order.buy) "§aB" else "§6S"
            val state = when {
                order.filled -> "§6Filled"
                order.expired -> "§8Expired"
                order.status == Status.TOP -> "§aBest"
                order.status == Status.MATCHED -> "§eMatched"
                order.status == Status.UNDERCUT -> "§c-${coins(order.undercutBy)}"
                else -> "§8…"
            }
            lines += OverlayLine(
                "$side ${if (order.toClaim) "§a● " else ""}§f${order.name}",
                cells = listOf(OverlayCell("§7${order.remaining.addSeparators()}x"), OverlayCell("§e${coins(order.price)}"), OverlayCell(state)),
            )
        }
        if (hud.orderValue && orders.orEmpty().any { it.open }) {
            val (buys, sells) = orderValue()
            lines += OverlayLine("", spacer = true)
            if (buys > 0) lines += OverlayLine("§7In buy orders", cells = listOf(OverlayCell("§6${buys.shortFormat()}")))
            if (sells > 0) lines += OverlayLine("§7Sell offers pay", cells = listOf(OverlayCell("§6${sells.shortFormat()}")))
        }
        if (hud.dailyLimit) BazaarDailyLimit.hudLine()?.let { lines += it }
        run {
            val pending = BazaarAlerts.pendingCount()
            if (pending > 0) lines += OverlayLine("§6$pending price alert${if (pending == 1) "" else "s"} reached §7(/kaibz alerts)")
        }
        return lines
    }

    private fun rank(order: Order): Int = when {
        order.filled -> 0
        order.status == Status.UNDERCUT && order.open -> 1
        order.status == Status.MATCHED && order.open -> 2
        order.expired -> 4
        else -> 3
    }

    private fun renderHud(context: GuiGraphicsExtractor) {
        val hud = config.hud
        if (!hud.enabled || !SkyBlockUtils.inSkyBlock) return
        val lines = hudLines()
        if (lines.none { !it.spacer }) return
        hud.position.renderLines(context, lines, "Bazaar Orders", title = "§lBazaar Orders")
    }

    @HandleEvent
    fun onGuiRender(event: GuiRenderEvent) {
        // Always, also with the chat or another screen open; menus draw it themselves (below)
        if (!config.hud.outsideBazaar) return
        if (McCompat.currentScreen() !is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>) renderHud(event.context)
    }

    @HandleEvent
    fun onContainerRender(event: ContainerRenderEvent) {
        if (BazaarContext.inBazaar || (config.hud.outsideBazaar && config.hud.inMenus)) renderHud(event.context)
    }

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) {
        if (config.hud.outsideBazaar && config.hud.inMenus) renderHud(event.context)
    }

    private fun coins(value: Double) = BazaarContext.coins(value)
}
