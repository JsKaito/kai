package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.ui.OverlayLine
import com.kai.utils.SkyBlockUtils
import com.kai.utils.TimeUtils
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * The time until the next Dark Auction, which starts every hour at minute 55 (in every time zone with whole hours).
 * For a few minutes after it starts it shows that it is on.
 */
@KaiModule
object DarkAuctionTimer {
    private val config get() = Kai.config.qol.darkAuction

    private const val HOUR = 3_600_000L
    private const val START = 55 * 60_000L

    /** How long it shows "Now" after it starts. */
    private const val RUNNING = 3 * 60_000L

    private val icon by lazy { ItemStack(Items.NETHER_BRICK) }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) = render(event.context)

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) = render(event.context)

    private fun render(context: GuiGraphicsExtractor) {
        if (!config.enabled || !SkyBlockUtils.inSkyBlock) return
        // Minutes past the hour in UTC: the same in every time zone that is a whole number of hours off
        val intoHour = System.currentTimeMillis() % HOUR
        val sinceStart = (intoHour - START + HOUR) % HOUR
        val text = if (sinceStart < RUNNING) {
            "§5Dark Auction: §aNow!"
        } else {
            val left = HOUR - sinceStart
            "§5Dark Auction: §e${TimeUtils.formatSeconds(left / 1000 + 1)}"
        }
        config.position.renderLines(context, listOf(OverlayLine(text, itemIcon = icon)), "Dark Auction")
    }
}
