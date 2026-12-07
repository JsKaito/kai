package com.kai.data

import com.google.gson.annotations.Expose
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.TabListUpdateEvent
import com.kai.module.KaiModule
import com.kai.utils.StringUtils.removeColor

/**
 * The pet the player has out: its name, level and rarity (the color of its name). Read like SkyHanni's
 * CurrentPetApi, from Hypixel's messages and the Pet widget of the tab list, and saved per profile because the pet
 * stays out between sessions:
 * - "§cAutopet §eequipped your §7[Lvl 100] §6Scatha§e!"
 * - "§aYou summoned your §6Scatha§a!" (no level: kept from before when it is the same pet)
 * - "§aYour §6Scatha §aleveled up to level §985§a!"
 * - "You despawned your Scatha!"
 * - tab list: "§7[Lvl 100] §6Scatha"
 */
@KaiModule
object CurrentPet {
    class Pet {
        @Expose var name: String = ""
        @Expose var level: Int = 0

        /** The color code of the name: 6 = legendary, 5 = epic, d = mythic... */
        @Expose var color: Char = 'f'

        val legendary: Boolean get() = color == '6'
    }

    private val storage get() = ProfileStorageData.profileSpecific

    /** The pet out, or null when none (or not known yet). */
    val pet: Pet? get() = storage?.currentPet?.takeIf { it.name.isNotEmpty() }

    private val autopetPattern = Regex("Autopet equipped your (?:§.)*\\[Lvl (?<level>\\d+)] (?:§.)*?§(?<color>[0-9a-f])(?<name>[\\w ']+?)(?:§.)*!")
    private val summonedPattern = Regex("You summoned your (?:§.)*?§(?<color>[0-9a-f])(?<name>[\\w ']+?)(?:§.)*!")
    private val levelUpPattern = Regex("Your (?:§.)*?§[0-9a-f](?<name>[\\w ']+?) (?:§.)*leveled up to level (?:§.)*(?<level>\\d+)")
    private val despawnedPattern = Regex("^You despawned your .+!$")
    private val tabPattern = Regex("\\[Lvl (?<level>\\d+)] (?:§.)*?§(?<color>[0-9a-f])(?<name>[\\w ']+?)(?:§|$)")

    private fun set(name: String, level: Int?, color: Char) {
        val profile = storage ?: return
        val old = profile.currentPet
        val samePet = old.name == name.trim()
        profile.currentPet = Pet().also {
            it.name = name.trim()
            it.level = level ?: if (samePet) old.level else 0
            it.color = color
        }
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        val message = event.message
        val clean = event.cleanMessage.trim()
        if (despawnedPattern.matches(clean)) {
            storage?.currentPet = Pet()
            return
        }
        autopetPattern.find(message)?.let {
            set(it.groups["name"]!!.value, it.groups["level"]!!.value.toInt(), it.groups["color"]!!.value[0])
            return
        }
        summonedPattern.find(message)?.let {
            set(it.groups["name"]!!.value, null, it.groups["color"]!!.value[0])
            return
        }
        levelUpPattern.find(message)?.let { match ->
            val current = pet ?: return
            if (current.name == match.groups["name"]!!.value.trim()) current.level = match.groups["level"]!!.value.toInt()
        }
    }

    /** The Pet widget of the tab list, when the player has it enabled in /tab. */
    @HandleEvent(onlyOnSkyblock = true)
    fun onTabList(event: TabListUpdateEvent) {
        val index = event.lines.indexOfFirst { it.removeColor().trim().startsWith("Pet:") }
        if (index < 0) return
        val line = event.lines.getOrNull(index + 1) ?: return
        val match = tabPattern.find(line) ?: return
        set(match.groups["name"]!!.value, match.groups["level"]!!.value.toInt(), match.groups["color"]!!.value[0])
    }
}
