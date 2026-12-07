package com.kai.data

import com.kai.api.event.HandleEvent
import com.kai.config.ConfigManager
import com.kai.config.storage.PlayerSpecificStorage
import com.kai.config.storage.ProfileSpecificStorage
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.ClientShutdownEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.minecraft.ServerDisconnectEvent
import com.kai.events.minecraft.TabListUpdateEvent
import com.kai.events.skyblock.ProfileJoinEvent
import com.kai.features.slayer.SlayerProfitTracker
import com.kai.module.KaiModule
import com.kai.utils.SkyBlockUtils
import com.kai.utils.RegexUtils.firstMatcher
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.client.Minecraft

/**
 * Detects the current SkyBlock profile and gives access to the data saved for it.
 *
 * Features read and write [profileSpecific] (one per SkyBlock profile) or [playerSpecific] (one per Minecraft
 * account). Changes are saved to storage.json every minute, on disconnect and when the game closes.
 */
@KaiModule
object ProfileStorageData {
    private val profileJoinPattern by RepoPattern.pattern(
        "data.profile.chat.join",
        "§aYou are playing on profile: §e(?<name>[\\w ]+?)(?: §b\\(Co-op\\))?",
    )
    private val profileChangePattern by RepoPattern.pattern(
        "data.profile.chat.change",
        "§aYour profile was changed to: §e(?<name>[\\w ]+?)(?: §b\\(Co-op\\))?",
    )
    private val profileTabPattern by RepoPattern.pattern(
        "data.profile.tab",
        "Profile: (?<name>[\\w]+).*",
    )

    /** The current SkyBlock profile name in lowercase, or null if not known yet. */
    var profileName: String? = null
        private set

    /** Data of the current Minecraft account, or null when no player is loaded. */
    val playerSpecific: PlayerSpecificStorage?
        get() {
            val uuid = Minecraft.getInstance().user.profileId.toString()
            return ConfigManager.storage.players.getOrPut(uuid) { PlayerSpecificStorage() }
        }

    /** Data of the current SkyBlock profile, or null when the profile is not known yet. */
    val profileSpecific: ProfileSpecificStorage?
        get() {
            val name = profileName ?: return null
            return playerSpecific?.profiles?.getOrPut(name) { ProfileSpecificStorage() }
        }

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onChat(event: ChatMessageEvent) {
        val name = profileJoinPattern.matchMatcher(event.message) { group("name") }
            ?: profileChangePattern.matchMatcher(event.message) { group("name") }
            ?: return
        setProfile(name)
    }

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onTabList(event: TabListUpdateEvent) {
        var name = profileTabPattern.firstMatcher(TabListData.cleanLines) { group("name") } ?: return
        // Like SkyHanni: Hypixel shows the profile name reversed in the Rift's tab list
        if (SkyBlockUtils.currentIsland == RIFT) {
            name = name.reversed()
            joinReversedProfile(name.trim().lowercase())
        }
        setProfile(name)
    }

    private const val RIFT = "rift"

    /**
     * Older versions read the reversed name in the Rift as another profile and saved Rift data there: it is moved
     * into the real profile once.
     */
    private fun joinReversedProfile(name: String) {
        val reversed = name.reversed()
        if (reversed == name) return
        val profiles = playerSpecific?.profiles ?: return
        val wrong = profiles.remove(reversed) ?: return
        val right = profiles.getOrPut(name) { ProfileSpecificStorage() }
        right.ubikReadyAt = maxOf(right.ubikReadyAt, wrong.ubikReadyAt)
        for ((key, data) in wrong.slayerProfitTrackers) {
            right.slayerProfitTrackers.getOrPut(key) { SlayerProfitTracker.Data() }.addAll(data)
        }
        ConfigManager.saveStorage()
    }

    private fun setProfile(name: String) {
        val clean = name.trim().lowercase()
        if (clean == profileName) return
        profileName = clean
        playerSpecific?.currentProfile = clean
        ProfileJoinEvent(clean).post()
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (event.repeatSeconds(60)) ConfigManager.saveStorage()
    }

    @HandleEvent
    fun onDisconnect(event: ServerDisconnectEvent) {
        profileName = null
        ConfigManager.saveStorage()
    }

    @HandleEvent
    fun onShutdown(event: ClientShutdownEvent) {
        ConfigManager.saveStorage()
        ConfigManager.saveConfig()
    }
}
