package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.BitsApi
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.skyblock.BitsUpdateEvent
import com.kai.module.KaiModule
import com.kai.ui.TitleDisplay
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.formattedText
import com.kai.utils.StringUtils.removeColor
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.sounds.SoundEvents

/**
 * What SkyHanni does with bits: the warning when no bits are left to claim (NoBitsWarning), the chat message for the
 * bits you gain, and what a Booster Cookie gives in its tooltip (BitsPerCookieVisual).
 */
@KaiModule
object BitsFeatures {
    private val config get() = Kai.config.qol.bits

    @HandleEvent
    fun onBitsUpdate(event: BitsUpdateEvent) {
        if (!event.isGain) return
        if (config.enableWarning && event.bitsAvailable == 0) {
            ChatUtils.chat("§bNo Bits Available! §eBuy booster cookies with /bz booster cookie.")
            TitleDisplay.show("§bNo Bits Available")
            if (config.notificationSound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.2f, 1f)
        }
        if (config.bitsGainChatMessage && event.difference >= 300) {
            ChatUtils.chat("You have gained §b${event.difference.addSeparators()} §rBits.")
        }
    }

    private var lastSeenBitsLine = ""

    private val bitsLinePattern = Regex("""\s*Bits:\s*[\d,.]+.*""")

    /**
     * Called for every line of the vanilla sidebar with its text: the Bits line gets " / <bits available>" after the
     * bits, so the scoreboard looks exactly as always with that one addition.
     */
    @JvmStatic
    fun scoreboardLine(line: MutableComponent): MutableComponent {
        if (!config.scoreboardAvailable || !SkyBlockUtils.inSkyBlock) return line
        val text = line.string.removeColor()
        if (text.contains("Bits", ignoreCase = true) && text != lastSeenBitsLine) {
            lastSeenBitsLine = text
            Kai.logger.info("Scoreboard line with Bits: '$text' matches=${bitsLinePattern.matches(text)}")
        }
        if (!bitsLinePattern.matches(text)) return line
        val available = BitsApi.bitsAvailable.coerceAtLeast(0).addSeparators()
        return line.append(
            Component.literal(" / ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(available).withStyle(ChatFormatting.DARK_AQUA)),
        )
    }

    private val wrongCookiePattern = Regex("""(?:§r)*§[de]Booster Cookie""")
    private val amountPattern = Regex("""(?:Booster Cookie x|Amount: )(?<amount>\d+).*""")

    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (!SkyBlockUtils.inSkyBlock || !config.showBitsOnCookie) return
        if (event.itemStack.getInternalName() != "BOOSTER_COOKIE") return
        if (wrongCookiePattern.matches(event.itemStack.hoverName.formattedText())) return
        val toolTip = event.toolTip
        val strings = toolTip.map { it.string }
        var cookieAmount = 1
        var loreIndex = 0
        for ((index, line) in strings.withIndex()) {
            val match = amountPattern.matchEntire(line) ?: continue
            cookieAmount = match.groups["amount"]!!.value.toInt()
            loreIndex = index
            break
        }
        val gain = BitsApi.bitsPerCookie() * cookieAmount
        var index = loreIndex + 1
        fun add(text: String) = toolTip.add(index++.coerceIn(0, toolTip.size), Component.literal(text))
        add("")
        add("§8‣ §7Gain §b${gain.addSeparators()} Bits")
    }
}
