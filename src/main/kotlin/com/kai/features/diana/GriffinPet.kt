package com.kai.features.diana

import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.data.TabListData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.TabListUpdateEvent
import com.kai.module.KaiModule

/**
 * The rarity of the Griffin pet the player has out, which decides the Diana drop chances. Read from Hypixel's pet
 * messages (the pet's name is colored by its rarity) and the Pet widget of the tab list, and saved per profile
 * because the pet stays out between sessions.
 */
@KaiModule
object GriffinPet {
    enum class Rarity(val color: Char, val display: String) {
        COMMON('f', "Common"),
        UNCOMMON('a', "Uncommon"),
        RARE('9', "Rare"),
        EPIC('5', "Epic"),
        LEGENDARY('6', "Legendary"),
        MYTHIC('d', "Mythic"),
    }

    private val storage get() = ProfileStorageData.profileSpecific

    /** The Griffin's rarity, null when no Griffin is out or it is not known yet. */
    val rarity: Rarity? get() = storage?.dianaGriffinRarity?.let { name -> Rarity.entries.firstOrNull { it.name == name } }

    private fun set(rarity: Rarity?) {
        storage?.dianaGriffinRarity = rarity?.name ?: ""
    }

    // §aYou summoned your §6Griffin§a!   §cAutopet §eequipped your §7[Lvl 100] §6Griffin§e! §a§lVIEW RULE
    private val summonedPattern = Regex("You summoned your (?<pet>[\\w ]+?)!")
    private val autopetPattern = Regex("Autopet equipped your (?:\\[Lvl \\d+] )?(?<pet>[\\w ]+?)!")
    private val despawnedPattern = Regex("You despawned your .+!")

    /** The color code right before the word Griffin: the rarity color of the pet name. */
    private val coloredGriffin = Regex("§([0-9a-f])Griffin")

    private fun rarityOf(coloredText: String): Rarity? {
        val code = coloredGriffin.find(coloredText)?.groupValues?.get(1)?.first() ?: return null
        return Rarity.entries.firstOrNull { it.color == code }
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        val clean = event.cleanMessage.trim()
        if (despawnedPattern.matches(clean)) {
            set(null)
            return
        }
        val pet = (summonedPattern.find(clean) ?: autopetPattern.find(clean))?.groups?.get("pet")?.value ?: return
        if (pet.trim() != "Griffin") {
            set(null)
            return
        }
        set(rarityOf(event.message))
    }

    /** The Pet widget of the tab list (if enabled in /tab): " [Lvl 100] Griffin". */
    @HandleEvent
    fun onTabList(event: TabListUpdateEvent) {
        val line = TabListData.lines.firstOrNull { it.contains("Griffin") && it.contains("[Lvl") } ?: return
        rarityOf(line)?.let(::set)
    }
}
