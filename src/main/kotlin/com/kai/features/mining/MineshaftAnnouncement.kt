package com.kai.features.mining

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.PartyApi
import com.kai.data.ScoreboardData
import com.kai.data.TabListData
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.module.KaiModule
import com.kai.ui.TitleDisplay
import com.kai.utils.ChatUtils
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.removeColor

/**
 * On entering a Glacite Mineshaft, like SkyOcean: its type and variant, the corpses in it and, next to each kind that
 * needs a key, how many keys you have. In chat, and optionally as a title and in party chat. Also keeps the mineshaft
 * known for [CorpseLocator] (the places its corpses can be).
 */
@KaiModule
object MineshaftAnnouncement {
    private val config get() = Kai.config.mining.mineshaft

    /** The mineshaft you are in, once the scoreboard says it. */
    var shaft: MineshaftData.Shaft? = null
        private set

    var corpses: List<MineshaftData.FrozenCorpse> = emptyList()
        private set

    private var announced = false
    private var ticks = 0

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        shaft = null
        corpses = emptyList()
        announced = false
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (ticks++ % 10 != 0) return
        if (!SkyBlockUtils.inSkyBlock || SkyBlockUtils.currentIsland != "mineshaft") return
        if (shaft == null) shaft = MineshaftData.shaftOf(ScoreboardData.cleanLines)
        corpses = MineshaftData.corpsesOf(TabListData.cleanLines.map { it.removeColor() })
        val shaft = shaft ?: return
        if (announced || corpses.isEmpty() || !config.mineshaftInfo) return
        announced = true
        val summary = MineshaftData.summary(shaft, corpses)
        val keys = MineshaftData.keysLine(corpses, CorpseKeys.counts())
        ChatUtils.chat(summary)
        keys?.let { ChatUtils.chat(it) }
        if (config.infoTitle) TitleDisplay.show(shaft.label, keys ?: summary.substringAfter("§8| ", ""), fadeInTicks = 5, stayTicks = 60, fadeOutTicks = 10, scale = 3f)
        if (config.infoParty && PartyApi.leader != null) {
            ChatUtils.sendMessageToServer("/pc " + (summary + (keys?.let { " | $it" } ?: "")).removeColor())
        }
    }
}
