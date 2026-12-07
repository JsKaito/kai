package com.kai.features.trading

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.ConfigManager
import com.kai.config.features.trading.BazaarConfig.Alert
import com.kai.config.features.trading.BazaarConfig.AlertType
import com.kai.data.BazaarMarket
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.module.KaiModule
import com.kai.ui.ScreenKeys
import com.kai.ui.TextFieldState
import com.kai.ui.TitleDisplay
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.MathExpression
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.sounds.SoundEvents

/**
 * Bazaar price alerts, like BtrBz's: each alert of the config watches a product's instant buy price (the lowest sell
 * offer) or instant sell price (the highest buy order). Alerts are made and deleted on the product's page in the bazaar,
 * in the panel next to it. A reached alert says so (chat, title, sound) and waits in the inbox, `/kaibz alerts`, until it is
 * dismissed; then it turns off, or watches again when it repeats. Pending alerts are recalled when joining SkyBlock.
 */
@KaiModule
object BazaarAlerts {
    private val config get() = Kai.config.bazaar.alerts
    private val alerts: List<Alert> get() = config.list

    private var wasInSkyBlock = false

    init {
        BazaarMarket.keepFresh { alerts.any { it.enabled && !it.pending && it.item.isNotBlank() } }
        BazaarMarket.onUpdate { check() }
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                literal("kaibz")
                    .executes { run(::list) }
                    .then(literal("alerts").executes { run(::list) })
                    .then(literal("dismissall").executes { run(::dismissAll) })
                    .then(
                        literal("dismiss").then(
                            RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>("number", IntegerArgumentType.integer(1))
                                .executes { context -> run { dismiss(IntegerArgumentType.getInteger(context, "number")) } },
                        ),
                    )
                    .then(literal("config").executes { run { ConfigManager.openConfigGui("Bazaar") } }),
            )
        }
    }

    private fun literal(name: String): LiteralArgumentBuilder<FabricClientCommandSource> = LiteralArgumentBuilder.literal(name)

    private fun run(block: () -> Unit): Int {
        // Commands run while the chat closes: act on the next tick
        Minecraft.getInstance().execute(block)
        return 1
    }

    fun pendingCount(): Int = alerts.count { it.pending }

    // ---- Checking

    private fun target(alert: Alert): Double? = runCatching { MathExpression.evaluate(alert.price) }.getOrNull()?.takeIf { it > 0 }
    private fun amount(alert: Alert): Long? = runCatching { MathExpression.evaluate(alert.amount) }.getOrNull()?.toLong()?.takeIf { it > 0 }

    /** The value the alert compares, or null when it is not reached (or can not be checked). */
    private fun reached(alert: Alert): Double? {
        val id = BazaarContext.productIdOf(alert.item) ?: return null
        val product = BazaarMarket.product(id) ?: return null
        val target = target(alert) ?: return null
        return when (alert.type) {
            AlertType.BUY_BELOW -> product.bestSellOffer?.takeIf { it <= target }
            AlertType.BUY_ABOVE -> product.bestSellOffer?.takeIf { it >= target }
            AlertType.SELL_BELOW -> product.bestBuyOrder?.takeIf { it <= target }
            AlertType.SELL_ABOVE -> product.bestBuyOrder?.takeIf { it >= target }
            AlertType.BUY_LIQUIDITY -> {
                val needed = amount(alert) ?: return null
                product.sellOffers.filter { it.price <= target }.sumOf { it.amount }.takeIf { it >= needed }?.toDouble()
            }
            AlertType.SELL_LIQUIDITY -> {
                val needed = amount(alert) ?: return null
                product.buyOrders.filter { it.price >= target }.sumOf { it.amount }.takeIf { it >= needed }?.toDouble()
            }
        }
    }

    private fun check() {
        var changed = false
        for (alert in alerts) {
            if (!alert.enabled || alert.pending || alert.item.isBlank()) continue
            val value = reached(alert) ?: continue
            alert.pending = true
            alert.reachedAt = System.currentTimeMillis()
            alert.reachedValue = value
            changed = true
            announce(alert)
        }
        if (changed) ConfigManager.saveConfig()
    }

    private fun describe(alert: Alert): String {
        val value = if (alert.type.liquidity) "${alert.reachedValue.toLong().addSeparators()} items" else "${BazaarContext.coins(alert.reachedValue)} coins"
        return when (alert.type) {
            AlertType.BUY_BELOW, AlertType.BUY_ABOVE -> "instant buy price is §6$value"
            AlertType.SELL_BELOW, AlertType.SELL_ABOVE -> "instant sell price is §6$value"
            AlertType.BUY_LIQUIDITY -> "§6$value §acan be bought at ≤ ${alert.price.trim()}"
            AlertType.SELL_LIQUIDITY -> "§6$value §acan be sold at ≥ ${alert.price.trim()}"
        }
    }

    private fun announce(alert: Alert) {
        val name = alert.item.trim()
        if (config.chat) {
            val index = alerts.indexOf(alert) + 1
            ChatUtils.chat(
                Component.literal("§aPrice alert: §f$name§a's ${describe(alert)}§a!")
                    .append(openButton(name))
                    .append(button(" §7[Dismiss]", "/kaibz dismiss $index", "§7Click to dismiss this alert")),
            )
        }
        if (config.title) TitleDisplay.show("§a$name", "§7Price alert reached", scale = 3f)
        if (config.sound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2f, 1f)
    }

    private fun openButton(name: String) = button(" §e[Open]", "/bz $name", "§eClick to open $name in the bazaar")

    private fun button(text: String, command: String, hover: String): Component = Component.literal(text).withStyle {
        it.withClickEvent(ClickEvent.RunCommand(command)).withHoverEvent(HoverEvent.ShowText(Component.literal(hover)))
    }

    // ---- Inbox

    private fun list() {
        if (alerts.isEmpty()) {
            ChatUtils.chat(
                Component.literal("§7You have no price alerts. Add one from a product's page in the bazaar."),
            )
            return
        }
        val pending = alerts.withIndex().filter { it.value.pending }
        ChatUtils.chat(if (pending.isEmpty()) "§7No price alert waiting." else "§6${pending.size} price alert${if (pending.size == 1) "" else "s"} reached:")
        for ((i, alert) in pending) {
            val ago = (System.currentTimeMillis() - alert.reachedAt) / 60_000
            ChatUtils.chat(
                Component.literal(" §8${i + 1}. §f${alert.item.trim()}§a: ${describe(alert)} §8(${ago}m ago)")
                    .append(openButton(alert.item.trim()))
                    .append(button(" §7[Dismiss]", "/kaibz dismiss ${i + 1}", "§7Click to dismiss this alert")),
                prefix = false,
            )
        }
        val watching = alerts.withIndex().filter { it.value.enabled && !it.value.pending }
        if (watching.isNotEmpty()) {
            ChatUtils.chat("§7Watching:", prefix = false)
            for ((i, alert) in watching) {
                val problem = when {
                    BazaarContext.productIdOf(alert.item) == null -> " §c(unknown item)"
                    target(alert) == null -> " §c(invalid price)"
                    alert.type.liquidity && amount(alert) == null -> " §c(invalid amount)"
                    else -> ""
                }
                ChatUtils.chat(" §8${i + 1}. §f${alert.title()}$problem", prefix = false)
            }
        }
        val footer = Component.literal(" ")
        if (pending.size > 1) footer.append(button("§7[Dismiss all] ", "/kaibz dismissall", "§7Click to dismiss every reached alert"))
        footer.append("§8Add or delete alerts from a product's page in the bazaar.")
        ChatUtils.chat(footer, prefix = false)
    }

    private fun dismiss(number: Int) {
        val alert = alerts.getOrNull(number - 1)
        if (alert == null || !alert.pending) {
            ChatUtils.chat("§7There is no reached alert number $number.")
            return
        }
        clear(alert)
        ConfigManager.saveConfig()
        ChatUtils.chat(if (alert.enabled) "§7Dismissed: §f${alert.item.trim()} §7(watching again)" else "§7Dismissed: §f${alert.item.trim()}")
    }

    private fun dismissAll() {
        val pending = alerts.filter { it.pending }
        pending.forEach(::clear)
        ConfigManager.saveConfig()
        ChatUtils.chat("§7Dismissed ${pending.size} alert${if (pending.size == 1) "" else "s"}.")
    }

    private fun clear(alert: Alert) {
        alert.pending = false
        if (!alert.repeat) alert.enabled = false
    }

    // ---- Making alerts on a product's page (rows of the panel next to the bazaar)

    private val panelTypes = listOf(AlertType.BUY_BELOW, AlertType.BUY_ABOVE, AlertType.SELL_BELOW, AlertType.SELL_ABOVE)

    /** The product whose alert is being made, choosing its type, or typing its price. */
    private var makingFor: String? = null
    private var choosing = false
    private var typing: AlertType? = null
    private var priceField = TextFieldState()

    private fun cancelMaking() {
        makingFor = null
        choosing = false
        typing = null
    }

    private fun label(type: AlertType) = when (type) {
        AlertType.BUY_BELOW -> "Instant buy ≤"
        AlertType.BUY_ABOVE -> "Instant buy ≥"
        AlertType.SELL_BELOW -> "Instant sell ≤"
        AlertType.SELL_ABOVE -> "Instant sell ≥"
        else -> type.toString()
    }

    /** The price the alert of [type] compares now, for the product. */
    private fun current(type: AlertType, product: BazaarMarket.Product?): Double? = when (type) {
        AlertType.BUY_BELOW, AlertType.BUY_ABOVE -> product?.bestSellOffer
        else -> product?.bestBuyOrder
    }

    /** The price alerts of a product page: its alerts (click deletes one) and the way to add one. */
    fun panelRows(productName: String, productId: String?): List<BazaarPanel.Row> {
        if (makingFor != null && makingFor != productName) cancelMaking()
        val product = productId?.let { BazaarMarket.product(it) }
        val rows = mutableListOf<BazaarPanel.Row>()
        rows += BazaarPanel.Row("§6Price Alerts")
        for (alert in alerts.filter { it.item.trim().equals(productName, ignoreCase = true) }) {
            val state = when {
                alert.pending -> "§6reached"
                !alert.enabled -> "§8off"
                else -> "§7watching"
            }
            rows += BazaarPanel.Row(
                "§f${label(alert.type)} §e${alert.price.trim()}",
                state,
                tooltip = "§7Click: delete",
            ) { _ ->
                config.list.remove(alert)
                ConfigManager.saveConfig()
            }
        }
        val type = typing
        when {
            type != null -> {
                val cursor = if ((System.currentTimeMillis() / 500) % 2 == 0L) "§f_" else " "
                rows += BazaarPanel.Row("§e✎ §f${label(type)} ${priceField.text}$cursor")
                rows += BazaarPanel.Row("§8Type a price · Enter: save · Esc: cancel")
            }
            choosing -> {
                for (option in panelTypes) {
                    val now = current(option, product)
                    rows += BazaarPanel.Row(
                        "§f${label(option)}",
                        now?.let { "§8now ${BazaarContext.coins(it)}" } ?: "",
                    ) { _ ->
                        choosing = false
                        typing = option
                        priceField = TextFieldState(now?.let { BazaarContext.signPrice(it) } ?: "")
                        priceField.selectAll()
                    }
                }
                rows += BazaarPanel.Row("§8Cancel") { _ -> cancelMaking() }
            }
            else -> rows += BazaarPanel.Row("§a+ Price alert", tooltip = "§7Warns you when this product reaches a price") { _ ->
                makingFor = productName
                choosing = true
            }
        }
        return rows
    }

    private fun saveTyped() {
        val type = typing ?: return
        val name = makingFor ?: return
        val price = priceField.text.trim()
        if (runCatching { MathExpression.evaluate(price) }.getOrNull()?.takeIf { it > 0 } == null) return
        config.list += Alert().also {
            it.item = name
            it.type = type
            it.price = price
        }
        ConfigManager.saveConfig()
        cancelMaking()
    }

    init {
        ScreenKeys.register(object : ScreenKeys.Handler {
            override fun onKey(screen: Screen, event: KeyEvent): Boolean {
                if (typing == null) return false
                if (screen !is AbstractContainerScreen<*> || BazaarContext.menu != BazaarContext.Menu.PRODUCT) {
                    cancelMaking()
                    return false
                }
                when (event.key()) {
                    InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> saveTyped()
                    InputConstants.KEY_ESCAPE -> cancelMaking()
                    else -> priceField.keyPressed(event.key(), event.modifiers())
                }
                return true
            }

            override fun onChar(screen: Screen, event: CharacterEvent): Boolean {
                if (typing == null || screen !is AbstractContainerScreen<*>) return false
                val text = event.codepointAsString()
                if (text.all { it.isDigit() || it in ".,kKmMbB" } && priceField.text.length < 16) priceField.insert(text)
                return true
            }
        })
    }

    @HandleEvent
    fun onSecond(event: SecondPassedEvent) {
        val inSkyBlock = SkyBlockUtils.inSkyBlock
        if (inSkyBlock && !wasInSkyBlock && config.reminder) {
            val pending = pendingCount()
            if (pending > 0) {
                ChatUtils.chat(
                    Component.literal("§6You have $pending bazaar price alert${if (pending == 1) "" else "s"} reached. ")
                        .append(button("§e[Show]", "/kaibz alerts", "§eClick to see them")),
                )
            }
        }
        wasInSkyBlock = inSkyBlock
    }
}
