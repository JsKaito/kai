package com.kai.features.trading

import com.kai.Kai
import com.kai.access.SignEditAccess
import com.kai.api.event.HandleEvent
import com.kai.data.BazaarMarket
import com.kai.data.EnchantData
import com.kai.data.ItemPriceApi
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.shortFormat
import com.kai.utils.compat.McCompat
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen
import java.util.Locale

/**
 * Where the player is in the bazaar, for every bazaar feature: which menu is open, which product it is about, and what a
 * sign that just opened asks for (the menu that opened it says it: "How much do you want to pay?" -> the buy order
 * price, "Order options" -> the flip price...). Also asks [BazaarMarket] for fresh prices while bazaar menus are open.
 */
@KaiModule
object BazaarContext {
    enum class Menu {
        NONE, MAIN, PRODUCT, ORDERS, INSTANT_BUY, CONFIRM_INSTANT_BUY, BUY_AMOUNT, BUY_PRICE, CONFIRM_BUY, SELL_AMOUNT,
        SELL_PRICE, CONFIRM_SELL, ORDER_OPTIONS, OTHER,
    }

    enum class SignKind(val price: Boolean, val buyOrder: Boolean) {
        BUY_AMOUNT(false, true),
        INSTANT_AMOUNT(false, true),
        SELL_AMOUNT(false, false),
        BUY_PRICE(true, true),
        SELL_PRICE(true, false),
        FLIP_PRICE(true, false),
    }

    var menu: Menu = Menu.NONE
        private set

    /** The product of the last product page (or instant buy menu) opened, kept while placing an order for it. */
    var productId: String? = null
        private set
    var productName: String? = null
        private set

    /** The menu closed last and when: a sign opening right after it belongs to it. */
    private var lastMenu = Menu.NONE
    private var lastMenuClosed = 0L

    val inBazaar: Boolean get() = menu != Menu.NONE

    // First, so the other bazaar features already know which menu opened
    @HandleEvent(onlyOnSkyblock = true, priority = HandleEvent.HIGHEST)
    fun onOpen(event: InventoryOpenEvent) = read(event)

    @HandleEvent(onlyOnSkyblock = true, priority = HandleEvent.HIGHEST)
    fun onUpdate(event: InventoryUpdatedEvent) = read(event)

    private fun read(event: InventoryEvent) {
        val title = event.cleanInventoryName.trim()
        val names = event.items.mapValues { it.value.getCleanName().trim() }
        menu = menuOf(title, names.values)
        when (menu) {
            // A long name may be cut short in the title: the product's own item (in the middle of the top row) has it whole
            Menu.PRODUCT -> setProduct(title.substringAfterLast("➜").trim().let { fromTitle ->
                val item = names[13]?.takeIf { it.isNotEmpty() }
                if (item != null && (fromTitle.endsWith("...") || fromTitle.endsWith("…") || productIdOf(fromTitle) == null) && productIdOf(item) != null) item else fromTitle
            })
            Menu.INSTANT_BUY -> {
                // A long name cuts the title short ("Enchanted Raw Chicke... ➜ Ins"), maybe before the arrow: the
                // product page opened just before has it whole
                val fromTitle = if ("➜" in title) title.substringBeforeLast("➜").trim() else title
                val cut = fromTitle.removeSuffix("...").removeSuffix("…").trim()
                val known = productName
                if (known == null || !known.startsWith(cut, ignoreCase = true) || productIdOf(fromTitle) != null) setProduct(fromTitle)
            }
            else -> {}
        }
        if (menu != Menu.NONE) BazaarMarket.need()
    }

    /** "Wheat ➜ Instant Buy", and every cut of it: Hypixel cuts a long title at about 32 characters. */
    private val instantBuyTitle = Regex(".+ ➜ I(n(s(t(a(n(t( (B(uy?)?)?)?)?)?)?)?)?)?")

    private fun menuOf(title: String, names: Collection<String>): Menu = when {
        title == "Your Bazaar Orders" || title == "Co-op Bazaar Orders" -> Menu.ORDERS
        title == "How many do you want?" -> Menu.BUY_AMOUNT
        title == "How much do you want to pay?" -> Menu.BUY_PRICE
        title == "Confirm Buy Order" -> Menu.CONFIRM_BUY
        title == "How many are you selling?" -> Menu.SELL_AMOUNT
        title == "At what price are you selling?" -> Menu.SELL_PRICE
        title == "Confirm Sell Offer" -> Menu.CONFIRM_SELL
        title == "Confirm Instant Buy" -> Menu.CONFIRM_INSTANT_BUY
        title == "Order options" -> Menu.ORDER_OPTIONS
        instantBuyTitle.matches(title) -> Menu.INSTANT_BUY
        // Its title cut before the arrow: its buttons tell it
        "Custom Amount" in names && ("Buy only one!" in names || "Fill my inventory!" in names) -> Menu.INSTANT_BUY
        title.startsWith("Bazaar ➜ ") && "Manage Orders" in names -> Menu.MAIN
        "➜" in title && "Create Buy Order" in names && "Buy Instantly" in names -> Menu.PRODUCT
        title.startsWith("Bazaar") || title.endsWith("➜ Graphs") -> Menu.OTHER
        else -> Menu.NONE
    }

    /** Always replaced, even with a product the mod has no id for, so nothing of the page before stays. */
    private fun setProduct(name: String) {
        productId = productIdOf(name)
        productName = name.removeSuffix("...").removeSuffix("…").trim().ifEmpty { null }
    }

    @HandleEvent
    fun onClose(event: InventoryCloseEvent) {
        lastMenu = menu
        lastMenuClosed = System.currentTimeMillis()
        menu = Menu.NONE
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onSecond(event: SecondPassedEvent) {
        if (inBazaar || signKind() != null) BazaarMarket.need()
    }

    /** The sign screen open now and what it asks for, decided when it opened. */
    private var signScreen: AbstractSignEditScreen? = null
    private var openSignKind: SignKind? = null

    init {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractSignEditScreen || screen === signScreen) return@register
            signScreen = screen
            // The menu may be seen as closed a moment after the sign opened, or a moment before
            val from = if (menu != Menu.NONE) menu else lastMenu.takeIf { System.currentTimeMillis() - lastMenuClosed < 2_000 }
            openSignKind = when (from) {
                Menu.BUY_AMOUNT -> SignKind.BUY_AMOUNT
                Menu.INSTANT_BUY -> SignKind.INSTANT_AMOUNT
                Menu.SELL_AMOUNT -> SignKind.SELL_AMOUNT
                Menu.BUY_PRICE -> SignKind.BUY_PRICE
                Menu.SELL_PRICE -> SignKind.SELL_PRICE
                Menu.ORDER_OPTIONS -> SignKind.FLIP_PRICE
                else -> null
            }
            if (openSignKind?.price == true) BazaarMarket.needFresh()
        }
    }

    /** What the open sign asks for, when it was opened by a bazaar menu; null for any other sign. */
    fun signKind(): SignKind? {
        if (!SkyBlockUtils.inSkyBlock) return null
        val screen = McCompat.currentScreen() as? AbstractSignEditScreen ?: return null
        return if (screen === signScreen) openSignKind else null
    }

    /** The open sign, if any. */
    fun sign(): SignEditAccess? = McCompat.currentScreen() as? SignEditAccess

    /** The product a price sign is about: the flipped order for a flip, otherwise the last product opened. */
    fun signProductId(kind: SignKind): String? =
        if (kind == SignKind.FLIP_PRICE) BazaarOrders.lastOpened?.productId else productId

    // ---- Names and numbers

    private val romanNumerals = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100)

    /** "Enchanted Coal" -> ENCHANTED_COAL; "Sharpness VII" -> ENCHANTMENT_SHARPNESS_7; null when not a bazaar product. */
    fun productIdOf(name: String): String? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        ItemPriceApi.idOfName(clean)?.let { id -> ItemPriceApi.bazaarId(id)?.let { return it } }
        // Gemstones start with their symbol in game, not in the item list
        val plain = with(com.kai.utils.StringUtils) { clean.removeItemSymbol() }
        if (plain != clean) ItemPriceApi.idOfName(plain)?.let { id -> ItemPriceApi.bazaarId(id)?.let { return it } }
        val level = roman(clean.substringAfterLast(' ')) ?: return null
        val enchant = EnchantData.byLoreName(clean.substringBeforeLast(' ')) ?: return null
        return "ENCHANTMENT_${enchant.nbtName.uppercase()}_$level"
    }

    private fun roman(text: String): Int? {
        if (text.isEmpty() || text.any { it !in romanNumerals }) return text.toIntOrNull()
        var total = 0
        for (i in text.indices) {
            val value = romanNumerals.getValue(text[i])
            val next = text.getOrNull(i + 1)?.let { romanNumerals.getValue(it) } ?: 0
            total += if (value < next) -value else value
        }
        return total
    }

    /** A price in coins: one decimal under 1000, then whole coins or short ("1.2M") when prices are rounded. */
    fun coins(value: Double): String = when {
        value < 1000 -> String.format(Locale.US, "%,.1f", value).removeSuffix(".0")
        Kai.config.inventory.itemPrices.roundPrices -> value.shortFormat()
        else -> String.format(Locale.US, "%,.0f", value)
    }

    /** A price as typed in a sign: "1234.5", "12". */
    fun signPrice(value: Double): String {
        val tenths = Math.round(value * 10) / 10.0
        return if (tenths % 1.0 == 0.0) tenths.toLong().toString() else String.format(Locale.US, "%.1f", tenths)
    }
}
