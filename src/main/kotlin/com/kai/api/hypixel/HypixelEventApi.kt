package com.kai.api.hypixel

import com.kai.events.hypixel.HypixelServerChangeEvent
import com.kai.module.KaiModule
import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import kotlin.jvm.optionals.getOrNull

/**
 * Listens to the Hypixel Mod API and posts its data as mod events.
 */
@KaiModule
object HypixelEventApi {
    private val modApi: HypixelModAPI = HypixelModAPI.getInstance()

    init {
        modApi.subscribeToEventPacket(ClientboundLocationPacket::class.java)
        modApi.createHandler(ClientboundLocationPacket::class.java, ::onLocationPacket)
    }

    private fun onLocationPacket(packet: ClientboundLocationPacket) {
        HypixelServerChangeEvent(
            packet.serverName,
            packet.serverType.getOrNull(),
            packet.lobbyName.getOrNull(),
            packet.mode.getOrNull(),
            packet.map.getOrNull(),
        ).post()
    }
}
