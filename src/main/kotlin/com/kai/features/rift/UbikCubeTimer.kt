package com.kai.features.rift

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.core.gui.GuiEditManager
import com.kai.data.ProfileStorageData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import com.kai.utils.TimeUtils
import com.kai.utils.repopatterns.RepoPattern
import com.google.common.collect.ArrayListMultimap
import com.kai.ui.OverlayLine
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ResolvableProfile
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

/**
 * Like SkyHanni's Ubik's Cube reminder: a timer until Split or Steal can be played again (every 2 hours), and a
 * chat reminder every 2 minutes while it is ready and not played.
 *
 * The cooldown starts when the "Split or Steal" menu opens, and is corrected by Hypixel's
 * "SPLIT! You need to wait 1h 23m 45s before you can play again." It is saved per profile.
 */
@KaiModule
object UbikCubeTimer {
    private val config get() = Kai.config.rift.ubikCube
    private val storage get() = ProfileStorageData.profileSpecific

    /**
     * REGEX-TEST: SPLIT! You need to wait 1h 23m 45s before you can play again.
     * REGEX-TEST: STEAL! You need to wait 12m before you can play again.
     */
    private val cooldownPattern by RepoPattern.pattern(
        "rift.ubik.cooldown",
        "\\w+! You need to wait (?<time>.+) before you can play again\\.",
    )

    private val durationPartPattern = Regex("(\\d+)\\s*([hms])")
    private var lastReminder = SimpleTimeMark.farPast()

    private const val COOLDOWN_MILLIS = 2 * 3_600_000L

    private fun anyEnabled() = config.timer || config.reminder

    private fun setReadyIn(millis: Long) {
        storage?.ubikReadyAt = System.currentTimeMillis() + millis
        lastReminder = SimpleTimeMark.farPast()
    }

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) {
        if (anyEnabled() && event.cleanInventoryName == "Split or Steal") setReadyIn(COOLDOWN_MILLIS)
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!anyEnabled()) return
        cooldownPattern.matchMatcher(event.cleanMessage.trim()) {
            val millis = durationPartPattern.findAll(group("time")).sumOf { match ->
                match.groupValues[1].toLong() * when (match.groupValues[2]) {
                    "h" -> 3_600_000L
                    "m" -> 60_000L
                    else -> 1_000L
                }
            }
            if (millis > 0) setReadyIn(millis)
        }
    }

    /** Millis until it is ready; 0 or less when ready (or never played with the mod). */
    private fun millisLeft(): Long? = storage?.let { it.ubikReadyAt - System.currentTimeMillis() }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (!config.reminder || !SkyBlockUtils.inSkyBlock) return
        val left = millisLeft() ?: return
        if (left > 0 || lastReminder.passedSince() < 2.minutes) return
        lastReminder = SimpleTimeMark.now()
        ChatUtils.chat("§aUbik's Cube is ready in the Rift!")
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) = render(event.context)

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) = render(event.context)

    private fun render(context: GuiGraphicsExtractor) {
        if (!config.timer || !SkyBlockUtils.inSkyBlock) return
        val left = millisLeft() ?: return
        val time = when {
            left <= 0 -> "§aReady!"
            config.onlyWhenReady && !GuiEditManager.isEditorOpen() -> return
            else -> "§e${TimeUtils.formatSeconds(left / 1000 + 1)}"
        }
        config.position.renderLines(context, listOf(OverlayLine(time, itemIcon = cube)), "Ubik's Cube")
    }
}

/** Ubik's Cube as Hypixel shows it: a player head with its texture (from the NEU item repo), like SkyHanni's timer. */
private val cube: ItemStack by lazy {
    val properties = ArrayListMultimap.create<String, Property>()
    properties.put("textures", Property("textures", "ewogICJ0aW1lc3RhbXAiIDogMTczMTQyODAxMDM3NywKICAicHJvZmlsZUlkIiA6ICI1OTgyOWY1ZGY3MmM0ZmFlOTBmOGVhYmM0MjFjMzJkYiIsCiAgInByb2ZpbGVOYW1lIiA6ICJQZXBwZXJEcmlua2VyIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzMyMDU0NGQxNmNmMDg4NzY5MTJjY2EwODhiZDg1NWMzYzNiZTMxM2NiMDg3ZTg1MzhhMTVhMmExNzc1MzJlYTciCiAgICB9CiAgfQp9"))
    val profile = GameProfile(UUID.fromString("77f0968b-a50b-3784-8d78-a219fd64d254"), "", PropertyMap(properties))
    ItemStack(Items.PLAYER_HEAD).apply { set(DataComponents.PROFILE, ResolvableProfile.createResolved(profile)) }
}
