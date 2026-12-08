package com.kai.features.trading

import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.config.features.trading.BazaarConfig.SavedAmount
import com.kai.ui.TextFieldState
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import com.kai.data.BazaarMarket
import com.kai.module.KaiModule
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.parseNumber
import com.kai.utils.StringUtils.shortFormat
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen

/**
 * Help next to the bazaar signs:
 * - amount signs (custom amount of a buy order, sell offer or instant buy): the amount presets of the config, and on
 *   the other side your saved amounts of the item, all managed there (save, rename, delete).
 */
@KaiModule
object BazaarSigns {
    private val config get() = Kai.config.bazaar.signs

    private val amountPanel = BazaarPanel("bazaar_amounts")
    private val savedPanel = BazaarPanel("bazaar_saved_amounts")

    init {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractSignEditScreen) return@register
            amountPanel.clear()
            savedPanel.clear()
            naming = null
            ScreenEvents.afterExtract(screen).register { _, context, mouseX, mouseY, _ ->
                val kind = BazaarContext.signKind() ?: return@register
                val (title, rows) = content(kind) ?: return@register
                val height = amountPanel.height(rows)
                val x = screen.width / 2 + 70
                val y = ((screen.height - height) / 2).coerceAtLeast(4)
                amountPanel.draw(context, x, y, title, rows, mouseX, mouseY)
                // Your named amounts of this item, on the other side of the sign
                if (!kind.price) saved()?.let { (savedTitle, savedRows) ->
                    val width = savedPanel.width(savedTitle, savedRows).coerceAtLeast(110)
                    val savedY = ((screen.height - savedPanel.height(savedRows)) / 2).coerceAtLeast(4)
                    savedPanel.draw(context, (screen.width / 2 - 70 - width).coerceAtLeast(2), savedY, savedTitle, savedRows, mouseX, mouseY, width)
                }
            }
        }
    }

    private fun content(kind: BazaarContext.SignKind): Pair<String, List<BazaarPanel.Row>>? =
        if (kind.price) null else presets(kind)

    private fun write(value: String) {
        BazaarContext.sign()?.`kai$setFirstLine`(value)
    }

    // ---- Amount presets

    private fun presets(kind: BazaarContext.SignKind): Pair<String, List<BazaarPanel.Row>>? {
        if (!config.presets) return null
        val presets = config.presetList.split(',').mapNotNull { it.parseNumber()?.toLong()?.takeIf { n -> n > 0 } }
        // For a buy order, the amount copied (like the one a cancelled order still had) comes first
        val copied = if (kind == BazaarContext.SignKind.BUY_AMOUNT) clipboardAmount() else null
        // What the Craft Helper still needs of this product
        val helper = if (kind == BazaarContext.SignKind.SELL_AMOUNT) null else com.kai.features.qol.CraftHelper.amountFor(BazaarContext.productId)
        val amounts = (listOfNotNull(helper, copied) + presets).distinct()
        if (amounts.isEmpty()) return null
        val price = BazaarContext.productId?.let { BazaarMarket.product(it) }?.let {
            if (kind == BazaarContext.SignKind.SELL_AMOUNT) it.bestBuyOrder else it.bestSellOffer
        }
        val rows = amounts.map { amount ->
            BazaarPanel.Row(
                when (amount) {
                    helper -> "§d${amount.addSeparators()} §8(craft helper)"
                    copied -> "§b${amount.addSeparators()} §8(copied)"
                    else -> "§f${amount.addSeparators()}"
                },
                price?.let { "§8~${(it * amount).shortFormat()}" } ?: "",
            ) { _ -> write(amount.toString()) }
        }
        return "§bAmounts" to rows
    }


    // ---- Saved amounts

    private fun SavedAmount.value(): Long? = amount.trim().parseNumber()?.toLong()?.takeIf { it > 0 }

    /** Whether a saved amount is for the product of the sign (one without an item is for all). */
    private fun SavedAmount.isFor(productId: String?, productName: String?): Boolean {
        val wanted = item.trim()
        if (wanted.isEmpty()) return true
        if (productName != null && wanted.equals(productName, ignoreCase = true)) return true
        return productId != null && BazaarContext.productIdOf(wanted) == productId
    }

    /** The saved amount being named in the panel (typing goes to its name, not to the sign), and its name so far. */
    private var naming: SavedAmount? = null
    private var nameField = TextFieldState()

    private fun startNaming(entry: SavedAmount) {
        naming = entry
        nameField = TextFieldState(entry.name)
        nameField.selectAll()
    }

    private fun finishNaming(keep: Boolean) {
        val entry = naming ?: return
        naming = null
        if (keep) entry.name = nameField.text.trim()
        ConfigManager.saveConfig()
    }

    /** A key in the sign while naming: Enter saves the name, Escape leaves it as it was. True when it was used. */
    @JvmStatic
    fun keyPressed(event: KeyEvent): Boolean {
        if (naming == null) return false
        if (BazaarContext.signKind() == null) {
            naming = null
            return false
        }
        when (event.key()) {
            InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> finishNaming(keep = true)
            InputConstants.KEY_ESCAPE -> finishNaming(keep = false)
            else -> nameField.keyPressed(event.key(), event.modifiers())
        }
        return true
    }

    /** A letter typed in the sign while naming goes to the name. True when it was used. */
    @JvmStatic
    fun charTyped(event: CharacterEvent): Boolean {
        if (naming == null || BazaarContext.signKind() == null) return false
        if (event.isAllowedChatCharacter && nameField.text.length < 32) nameField.insert(event.codepointAsString())
        return true
    }

    private fun saved(): Pair<String, List<BazaarPanel.Row>>? {
        if (!config.presets) return null
        val productId = BazaarContext.productId
        val productName = BazaarContext.productName
        val rows = mutableListOf<BazaarPanel.Row>()
        for (entry in config.savedAmounts) {
            if (!entry.isFor(productId, productName)) continue
            val value = entry.value() ?: continue
            if (entry === naming) {
                val cursor = if ((System.currentTimeMillis() / 500) % 2 == 0L) "§f_" else " "
                rows += BazaarPanel.Row("§e✎ §f${nameField.text}$cursor", "§e${value.addSeparators()}")
                rows += BazaarPanel.Row("§8Type a name · Enter: save · Esc: cancel")
                continue
            }
            rows += BazaarPanel.Row(
                "§f${entry.name.ifBlank { value.addSeparators() }}",
                "§e${value.addSeparators()}",
                tooltip = "§7Click: §f${value.addSeparators()}\n§7Shift+Click: rename\n§7Ctrl+Click: delete",
            ) { shift ->
                when {
                    Minecraft.getInstance().hasControlDown() -> {
                        config.savedAmounts.remove(entry)
                        ConfigManager.saveConfig()
                    }
                    shift -> startNaming(entry)
                    else -> write(value.toString())
                }
            }
        }
        // The amount typed in the sign can be saved for this item, and named right away
        // A formula ("368-1") is saved as what it gives, like the sign calculator shows it
        val typed = BazaarContext.sign()?.`kai$lines`()?.firstOrNull()?.trim()?.let { line ->
            line.parseNumber() ?: runCatching { com.kai.utils.MathExpression.evaluate(line) }.getOrNull()
        }?.takeIf { it.isFinite() }?.toLong()?.takeIf { it > 0 }
        if (naming == null && typed != null && productName != null) {
            if (rows.isNotEmpty()) rows += BazaarPanel.Row.SEPARATOR
            rows += BazaarPanel.Row(
                "§a+ Save §f${typed.addSeparators()}",
                tooltip = "§7Saves it for §f$productName§7, then type its name.",
            ) { _ -> save(productName, typed) }
        } else if (rows.isEmpty()) {
            rows += BazaarPanel.Row("§8Type an amount to save it")
        }
        return "§b★ Saved Amounts" to rows
    }

    private fun save(productName: String, amount: Long) {
        val list = config.savedAmounts
        val entry = list.firstOrNull { it.item.equals(productName, ignoreCase = true) && it.value() == amount }
            ?: SavedAmount().apply {
                item = productName
                this.amount = amount.toString()
            }.also { list += it }
        ConfigManager.saveConfig()
        startNaming(entry)
    }

    private var clipboardAt = 0L
    private var clipboardValue: Long? = null

    /** A whole number in the clipboard (with commas or k/m), or null. Read twice a second at most. */
    private fun clipboardAmount(): Long? {
        val now = System.currentTimeMillis()
        if (now - clipboardAt < 500) return clipboardValue
        clipboardAt = now
        clipboardValue = readClipboardAmount()
        return clipboardValue
    }

    private fun readClipboardAmount(): Long? {
        val text = runCatching { Minecraft.getInstance().keyboardHandler.clipboard }.getOrNull()?.trim() ?: return null
        if (text.isEmpty() || text.length > 15) return null
        return text.parseNumber()?.toLong()?.takeIf { it > 0 }
    }
}
