package com.kai.config.features.trading

import com.google.gson.annotations.Expose
import com.kai.config.core.ObjectListEntry
import com.kai.config.core.ObjectListOption
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Everything about the bazaar, in the order you use it: your orders, placing new ones, watching prices, the rest. */
class BazaarConfig {
    @Expose
    @ConfigOption(name = "Order Tracking", desc = "Warn when your orders are undercut.")
    @Accordion
    val tracking: Tracking = Tracking()

    @Expose
    @ConfigOption(name = "Orders Menu", desc = "Extra information in your bazaar orders.")
    @Accordion
    val ordersMenu: OrdersMenu = OrdersMenu()

    @Expose
    @ConfigOption(name = "Orders HUD", desc = "Your orders and their status on screen.")
    @Accordion
    val hud: Hud = Hud()

    @Expose
    @ConfigOption(name = "Order Protection", desc = "Stop orders at a price you probably didn't mean.")
    @Accordion
    val protection: Protection = Protection()

    @Expose
    @ConfigOption(name = "Amount Signs", desc = "Amount buttons next to the bazaar amount signs.")
    @Accordion
    val signs: Signs = Signs()

    @Expose
    @ConfigOption(name = "Price Alerts", desc = "How you are warned when a price alert is reached. Make alerts on a product's page in the bazaar.")
    @Accordion
    val alerts: Alerts = Alerts()

    /** Bookmarked from the page of each product in the bazaar. */
    @Expose
    val bookmarks: Bookmarks = Bookmarks()

    @Expose
    @ConfigOption(name = "Product Pages", desc = "Open a product on a price website.")
    @Accordion
    val links: Links = Links()

    @Expose
    @ConfigOption(name = "Bazaar Chat", desc = "Cleaner bazaar messages with useful buttons.")
    @Accordion
    val chat: Chat = Chat()

    @Expose
    @ConfigOption(name = "Daily Limit & Tax", desc = "Your bazaar tax and daily limit.")
    @Accordion
    val dailyLimit: DailyLimit = DailyLimit()

    @Expose
    @ConfigOption(name = "Essence Prices", desc = "Show what essence costs in coins.")
    @Accordion
    val essence: Essence = Essence()

    class Tracking {
        @Expose
        @ConfigOption(
            name = "Undercut Alert",
            desc = "Warn in chat when your buy order is outbid or your sell offer is undercut.",
        )
        @ConfigEditorBoolean
        var undercutAlert: Boolean = true

        @Expose
        @ConfigOption(name = "Matched Alert", desc = "Also warn when someone matches your price.")
        @ConfigEditorBoolean
        var matchedAlert: Boolean = false

    }

    class OrdersMenu {
        @Expose
        @ConfigOption(
            name = "Status In Description",
            desc = "Show if each order is the best price, matched or undercut, and how much is ahead of it.",
        )
        @ConfigEditorBoolean
        var statusLore: Boolean = true

        @Expose
        @ConfigOption(
            name = "Estimated Fill Time",
            desc = "Show how long each order may take to fill.",
        )
        @ConfigEditorBoolean
        var fillTime: Boolean = true

        @Expose
        @ConfigOption(name = "Claimable Indicator", desc = "Mark Manage Orders when there is something to claim.")
        @ConfigEditorBoolean
        var claimable: Boolean = true
    }

    class Hud {
        @Expose
        @ConfigOption(name = "Enabled", desc = "Show your orders and their status on screen.")
        @ConfigEditorBoolean
        var enabled: Boolean = true

        @Expose
        @ConfigOption(name = "Show Outside Bazaar", desc = "Also show it when you are not in the Bazaar.")
        @ConfigEditorBoolean
        var outsideBazaar: Boolean = false

        @Expose
        @ConfigOption(name = "Show In Menus", desc = "With Show Outside Bazaar on, also show it while another menu is open.")
        @ConfigEditorBoolean
        var inMenus: Boolean = false

        @Expose
        @ConfigOption(name = "Order Value", desc = "Show the coins in your orders.")
        @ConfigEditorBoolean
        var orderValue: Boolean = true

        @Expose
        @ConfigOption(name = "Daily Limit", desc = "Show today's traded coins against your daily limit.")
        @ConfigEditorBoolean
        var dailyLimit: Boolean = false

        @Expose
        @ConfigLink(owner = Hud::class, field = "enabled")
        val position: Position = Position(160, 26)
    }

    class Protection {
        @Expose
        @ConfigOption(
            name = "Enabled",
            desc = "Block orders at a suspicious price.",
        )
        @ConfigEditorBoolean
        var enabled: Boolean = true

        @Expose
        @ConfigOption(
            name = "Block No-Margin Orders",
            desc = "Block a buy order at or above the lowest sell offer, or a sell offer at or below the highest buy " +
                "order: its margin is minimal or none, and an instant buy or sell would be better.",
        )
        @ConfigEditorBoolean
        var blockInstant: Boolean = true

        @Expose
        @ConfigOption(
            name = "Block Big Undercuts",
            desc = "Block a price that beats the best order by too much.",
        )
        @ConfigEditorBoolean
        var blockBigUndercut: Boolean = true

        @Expose
        @ConfigOption(name = "Max Undercut", desc = "How much, in %, an order may beat the best one.")
        @ConfigEditorSlider(minValue = 1f, maxValue = 50f, minStep = 1f)
        var maxUndercut: Float = 15f

        @Expose
        @ConfigOption(
            name = "Block Below NPC Price",
            desc = "Block a sell offer or an instant sell that pays less than selling the item to an NPC.",
        )
        @ConfigEditorBoolean
        var blockBelowNpc: Boolean = true

    }

    class Signs {

        @Expose
        @ConfigOption(
            name = "Amount Presets",
            desc = "Show amount buttons next to the amount sign.",
        )
        @ConfigEditorBoolean
        var presets: Boolean = true

        @Expose
        @ConfigOption(
            name = "Presets",
            desc = "Amounts, separated by commas.",
        )
        @ConfigEditorText
        var presetList: String = "64, 160, 320, 640, 1k, 2240, 4480, 10k, 71680"

        /** Named amounts of some items, saved, renamed and deleted from the amount sign. */
        @Expose
        @com.kai.config.core.NotInPresets
        var savedAmounts: MutableList<SavedAmount> = mutableListOf()
    }

    class SavedAmount : ObjectListEntry {
        @Expose
        @ConfigOption(name = "Name", desc = "What the amount is for.")
        @ConfigEditorText
        var name: String = ""

        @Expose
        @ConfigOption(name = "Item", desc = "The bazaar item it is for.")
        @ConfigEditorText
        var item: String = ""

        @Expose
        @ConfigOption(name = "Amount", desc = "The amount.")
        @ConfigEditorText
        var amount: String = ""

        @Expose
        var enabled: Boolean = true

        override val hasToggle: Boolean get() = true
        override var toggled: Boolean
            get() = enabled
            set(value) {
                enabled = value
            }

        override fun title(): String {
            val label = name.ifBlank { "New amount" }
            val what = item.ifBlank { "any item" }
            return if (amount.isBlank()) label else "$label: $amount · $what"
        }
    }

    class Alerts {
        /** Made, listed and deleted from the bazaar page of each product. */
        @Expose
        @com.kai.config.core.NotInPresets
        var list: MutableList<Alert> = mutableListOf()

        @Expose
        @ConfigOption(name = "Chat Message", desc = "Say in chat when an alert is reached.")
        @ConfigEditorBoolean
        var chat: Boolean = true

        @Expose
        @ConfigOption(name = "Title", desc = "Show a title when an alert is reached.")
        @ConfigEditorBoolean
        var title: Boolean = false

        @Expose
        @ConfigOption(name = "Sound", desc = "Play a sound when an alert is reached.")
        @ConfigEditorBoolean
        var sound: Boolean = true

        @Expose
        @ConfigOption(name = "Reminder", desc = "Remind you of your reached alerts when you join SkyBlock.")
        @ConfigEditorBoolean
        var reminder: Boolean = true
    }

    enum class AlertType(private val displayName: String) {
        BUY_BELOW("Instant buy price ≤"),
        BUY_ABOVE("Instant buy price ≥"),
        SELL_BELOW("Instant sell price ≤"),
        SELL_ABOVE("Instant sell price ≥"),
        BUY_LIQUIDITY("Can instant buy Amount at ≤ price"),
        SELL_LIQUIDITY("Can instant sell Amount at ≥ price"),
        ;

        val liquidity: Boolean get() = this == BUY_LIQUIDITY || this == SELL_LIQUIDITY

        override fun toString() = displayName
    }

    class Alert : ObjectListEntry {
        @Expose
        @ConfigOption(name = "Item", desc = "The product, as the bazaar calls it.")
        @ConfigEditorText
        var item: String = ""

        @Expose
        @ConfigOption(
            name = "Watch",
            desc = "The price or the amount to watch.",
        )
        @ConfigEditorDropdown
        var type: AlertType = AlertType.BUY_BELOW

        @Expose
        @ConfigOption(name = "Price", desc = "Coins per item.")
        @ConfigEditorText
        var price: String = ""

        @Expose
        @ConfigOption(name = "Amount", desc = "How many items must be available.")
        @ConfigEditorText
        var amount: String = ""

        @Expose
        @ConfigOption(name = "Repeat", desc = "Watch again after you dismiss it.")
        @ConfigEditorBoolean
        var repeat: Boolean = false

        @Expose
        var enabled: Boolean = true

        /** Reached and waiting to be dismissed. */
        @Expose
        var pending: Boolean = false

        @Expose
        var reachedAt: Long = 0

        /** The price when it was reached. */
        @Expose
        var reachedValue: Double = 0.0

        override val hasToggle: Boolean get() = true
        override var toggled: Boolean
            get() = enabled
            set(value) {
                enabled = value
                if (value) pending = false
            }

        override fun title(): String {
            if (item.isBlank()) return "New alert"
            val name = item.trim()
            val p = price.trim().ifEmpty { "?" }
            val a = amount.trim().ifEmpty { "?" }
            return when (type) {
                AlertType.BUY_BELOW -> "$name: instant buy ≤ $p"
                AlertType.BUY_ABOVE -> "$name: instant buy ≥ $p"
                AlertType.SELL_BELOW -> "$name: instant sell ≤ $p"
                AlertType.SELL_ABOVE -> "$name: instant sell ≥ $p"
                AlertType.BUY_LIQUIDITY -> "$name: $a buyable at ≤ $p"
                AlertType.SELL_LIQUIDITY -> "$name: $a sellable at ≥ $p"
            }
        }

        override fun subtitle(): String = when {
            pending -> "§6reached"
            !enabled -> "§8off"
            else -> ""
        }
    }

    class Bookmarks {
        @Expose
        @ConfigOption(
            name = "Enabled",
            desc = "Show your bookmarks next to every bazaar menu.",
        )
        @ConfigEditorBoolean
        var enabled: Boolean = true

        @Expose
        @com.kai.config.core.NotInPresets
        @ObjectListOption(name = "Bookmarks", desc = "Your bookmarked products.", addText = "Add Bookmark")
        var list: MutableList<Bookmark> = mutableListOf()
    }

    class Bookmark : ObjectListEntry {
        @Expose
        @ConfigOption(name = "Item", desc = "The product, as the bazaar calls it.")
        @ConfigEditorText
        var item: String = ""

        override fun title(): String = item.ifBlank { "New bookmark" }
    }

    enum class Site(private val displayName: String, val url: String) {
        SKYBLOCK_BZ("Skyblock.bz", "https://skyblock.bz/product/%s"),
        COFLNET("Coflnet", "https://sky.coflnet.com/item/%s?range=day"),
        SKYBLOCK_FINANCE("Skyblock.Finance", "https://skyblock.finance/items/%s"),
        ;

        override fun toString() = displayName
    }

    class Links {
        @Expose
        @ConfigOption(
            name = "Enabled",
            desc = "Ctrl+Shift+Click a bazaar item to open its page on the site below.",
        )
        @ConfigEditorBoolean
        var enabled: Boolean = true

        @Expose
        @ConfigOption(name = "Site", desc = "Website the pages open on.")
        @ConfigEditorDropdown
        var site: Site = Site.SKYBLOCK_BZ
    }

    class Chat {
        @Expose
        @ConfigOption(
            name = "Hide Progress Messages",
            desc = "Hide the messages the bazaar sends while it handles an order.",
        )
        @ConfigEditorBoolean
        var hideTransient: Boolean = true

        @Expose
        @ConfigOption(name = "Filled Order Shortcut", desc = "Add a button that opens your orders to the messages of filled orders.")
        @ConfigEditorBoolean
        var filledShortcut: Boolean = true

        @Expose
        @ConfigOption(name = "Back To Bazaar", desc = "Add a button that opens the bazaar to the messages of new orders.")
        @ConfigEditorBoolean
        var backToBazaar: Boolean = true
    }

    class DailyLimit {
        @Expose
        @ConfigOption(
            name = "Daily Limit",
            desc = "Your daily limit in coins.",
        )
        @ConfigEditorText
        var limit: String = "15b"

        @Expose
        @ConfigOption(
            name = "Bazaar Tax",
            desc = "Your tax on sales, in %.",
        )
        @ConfigEditorText
        var tax: String = "1.25"

        /** The tax as a fraction (0.0125); 1.25% when what was typed is not a number. */
        fun taxRate(): Double = (tax.trim().replace(',', '.').removeSuffix("%").toDoubleOrNull()?.takeIf { it in 0.0..10.0 } ?: 1.25) / 100.0
    }

    class Essence {
        @Expose
        @ConfigOption(
            name = "Enabled",
            desc = "Show what essence costs in coins on the bazaar.",
        )
        @ConfigEditorBoolean
        var enabled: Boolean = true
    }
}
