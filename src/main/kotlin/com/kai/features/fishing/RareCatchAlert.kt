package com.kai.features.fishing

import com.google.gson.JsonObject
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.PartyApi
import com.kai.data.repo.RepoManager
import com.kai.events.RepositoryReloadEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.ui.TitleDisplay
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SkyBlockUtils
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.sounds.SoundEvents

/**
 * Like SkyHanni's rare catches: an alert on screen when you fish up a rare sea creature (the ones marked "rare" in
 * constants/SeaCreatures.json, like Thunder, Yeti or Nessie), and optionally a message to your party.
 */
@KaiModule
object RareCatchAlert {
    private val config get() = Kai.config.fishing.rareCatches

    private class Creature(val name: String, val color: String)

    /** Chat message of the catch -> creature, only rare ones. */
    private var rareCreatures = mapOf<String, Creature>()

    init {
        load()
    }

    @HandleEvent
    fun onRepoReload(event: RepositoryReloadEvent) = load()

    private fun load() {
        val json = RepoManager.getConstant<JsonObject>("SeaCreatures") ?: return
        val result = mutableMapOf<String, Creature>()
        for ((_, island) in json.entrySet()) {
            val creatures = island.asJsonObject.getAsJsonObject("sea_creatures") ?: continue
            val islandColor = island.asJsonObject.get("chat_color")?.asString ?: "§b"
            for ((name, data) in creatures.entrySet()) {
                val obj = data.asJsonObject
                if (obj.get("rare")?.asBoolean != true) continue
                val message = obj.get("chat_message")?.asString ?: continue
                result[message] = Creature(name, rarityColor(obj.get("rarity")?.asString) ?: islandColor)
            }
        }
        rareCreatures = result
    }

    private fun rarityColor(rarity: String?) = when (rarity) {
        "COMMON" -> "§f"
        "UNCOMMON" -> "§a"
        "RARE" -> "§9"
        "EPIC" -> "§5"
        "LEGENDARY" -> "§6"
        "MYTHIC" -> "§d"
        else -> null
    }

    /** REGEX-TEST: CAUGHT! You cocooned a Lord Jawbus! */
    private val cocoonPattern by RepoPattern.pattern("fishing.cocoon", "CAUGHT! You cocooned an? (?<name>[^!]+)!")

    /** Like SkyHanni's cocoon warning, for the rare creatures: "CAUGHT! You cocooned a Lord Jawbus!" */
    private fun onCocoon(name: String) {
        val creature = rareCreatures.values.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return
        if (config.cocoonTitle) {
            TitleDisplay.show("§c${creature.color}§l${creature.name} §chas been cocooned!")
            if (config.playSound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.4f, 1f)
        }
        if (config.cocoonShareInParty && PartyApi.leader != null) {
            ChatUtils.sendMessageToServer("/pc ${creature.name} has been cocooned!")
        }
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!SkyBlockUtils.inSkyBlock) return
        cocoonPattern.matchMatcher(event.cleanMessage.trim()) {
            onCocoon(group("name"))
            return
        }
        val creature = rareCreatures[event.cleanMessage.trim()] ?: return

        if (config.alertOwnCatches) {
            val text = "${creature.color}§l${creature.name}!"
            TitleDisplay.show(text)
            if (config.playSound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.4f, 1f)
        }
        if (config.announceRareInParty && PartyApi.leader != null) {
            val article = if (creature.name.first().lowercaseChar() in "aeiou") "an" else "a"
            ChatUtils.sendMessageToServer("/pc I caught $article ${creature.name}!")
        }
    }
}
