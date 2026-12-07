package com.kai.events.hypixel

import com.kai.api.event.KaiEvent
import net.hypixel.data.type.ServerType

/**
 * Posted when the Hypixel Mod API reports a new server location, for example joining SkyBlock or warping to
 * another island. [mode] is the island id on SkyBlock, like "hub" or "dynamic" (private island).
 */
class HypixelServerChangeEvent(
    val serverName: String,
    val serverType: ServerType?,
    val lobbyName: String?,
    val mode: String?,
    val map: String?,
) : KaiEvent()
