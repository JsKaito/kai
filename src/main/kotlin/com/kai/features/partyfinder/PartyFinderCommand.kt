package com.kai.features.partyfinder

import com.kai.module.KaiModule
import com.kai.utils.DelayedRun
import com.kai.utils.compat.McCompat
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

/** /kapf opens the Diana party finder of SBO. */
@KaiModule
object PartyFinderCommand {
    init {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                LiteralArgumentBuilder.literal<FabricClientCommandSource>("kapf").executes {
                    // The chat screen closes after a command, so the screen opens on the next tick
                    DelayedRun.runNextTick { McCompat.setScreen(PartyFinderScreen()) }
                    1
                },
            )
        }
    }
}
