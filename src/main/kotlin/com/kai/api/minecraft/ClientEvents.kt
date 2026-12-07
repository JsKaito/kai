package com.kai.api.minecraft

import com.kai.events.chat.ActionBarUpdateEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.ClientShutdownEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.minecraft.ServerDisconnectEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.module.KaiModule
import com.kai.utils.StringUtils.formattedText
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.network.chat.Component

/**
 * Turns Fabric callbacks into mod events. Fabric callbacks are registered in `init`, which runs once when the
 * object is first loaded, so reloading modules never registers them twice.
 */
@KaiModule
object ClientEvents {
    var totalTicks: Int = 0
        private set

    private var lastActionBar = ""

    init {
        ClientTickEvents.END_CLIENT_TICK.register {
            totalTicks++
            TickEvent(totalTicks).post()
            if (totalTicks % 20 == 0) SecondPassedEvent(totalTicks / 20).post()
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            ServerDisconnectEvent().post()
        }
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, _ ->
            WorldChangeEvent().post()
        }
        ClientLifecycleEvents.CLIENT_STOPPING.register {
            ClientShutdownEvent().post()
        }
        ClientReceiveMessageEvents.ALLOW_GAME.register(::onGameMessage)
        // Runs right after ALLOW_GAME for the same message: swaps in the text a feature set as its replacement
        ClientReceiveMessageEvents.MODIFY_GAME.register { message, actionBar ->
            val replaced = pendingReplacement
            pendingReplacement = null
            if (!actionBar && replaced != null && replaced.first === message) replaced.second else message
        }
    }

    /** A message and the text to show instead, from [onGameMessage] to MODIFY_GAME. */
    private var pendingReplacement: Pair<Component, Component>? = null

    /** Returns false to hide the message. */
    private fun onGameMessage(message: Component, actionBar: Boolean): Boolean {
        if (actionBar) {
            val text = message.formattedText()
            if (text != lastActionBar) {
                lastActionBar = text
                ActionBarUpdateEvent(message).post()
            }
            return true
        }
        val event = ChatMessageEvent(message)
        val cancelled = event.post()
        pendingReplacement = event.replacement?.let { message to it }
        return !cancelled
    }
}
