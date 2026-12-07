package com.kai.commands

import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.config.core.gui.GuiEditManager
import com.kai.data.repo.RepoManager
import com.kai.features.qol.MagicFind
import com.kai.module.KaiModule
import com.kai.module.ModuleLoader
import com.kai.test.command.LagProfiler
import com.kai.utils.ChatUtils
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.client.Minecraft

/**
 * Registers /kai (alias /ka):
 * - /kai [search]: open the config
 * - /kai gui: move overlays
 * - /kai classic: open the original MoulConfig menu
 * - /kai reload: reload config and modules
 * - /kai repo: download and reload the repository
 * - /kai lag: measure what the mod costs per frame
 */
@KaiModule
object Commands {
    private val ALIASES = listOf("ka", "kai")

    init {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            val root = dispatcher.register(
                literal(Kai.MOD_ID)
                    .executes { run { ConfigManager.openConfigGui() } }
                    .then(literal("gui").executes { run { GuiEditManager.openEditor() } })
                    .then(literal("classic").executes { run { ConfigManager.openClassicConfigGui() } })
                    .then(literal("reload").executes { run(::reload) })
                    .then(literal("repo").executes { run { RepoManager.reload(download = true) } })
                    .then(literal("lag").executes { run(LagProfiler::toggle) })
                    .then(
                        RequiredArgumentBuilder.argument<FabricClientCommandSource, String>(
                            "search",
                            StringArgumentType.greedyString(),
                        ).executes { context ->
                            run { ConfigManager.openConfigGui(StringArgumentType.getString(context, "search")) }
                        },
                    ),
            )
            val calculator = dispatcher.register(
                literal("kaimf")
                    .executes { run { MagicFind.calculate("") } }
                    .then(
                        RequiredArgumentBuilder.argument<FabricClientCommandSource, String>(
                            "values",
                            StringArgumentType.greedyString(),
                        ).executes { context ->
                            run { MagicFind.calculate(StringArgumentType.getString(context, "values")) }
                        },
                    ),
            )
            // /pw is /p warp
            dispatcher.register(literal("pw").executes { run { ChatUtils.sendMessageToServer("/p warp") } })
            // /pt <player> is /p transfer <player>
            dispatcher.register(
                literal("pt").then(
                    RequiredArgumentBuilder.argument<FabricClientCommandSource, String>(
                        "player",
                        StringArgumentType.word(),
                    ).executes { context ->
                        run { ChatUtils.sendMessageToServer("/p transfer ${StringArgumentType.getString(context, "player")}") }
                    },
                ),
            )
            // Your coordinates in party chat, like the !coords party command
            dispatcher.register(
                literal("sendcoords").executes {
                    run {
                        Minecraft.getInstance().player?.blockPosition()?.let {
                            ChatUtils.sendMessageToServer("/pc x: ${it.x}, y: ${it.y}, z: ${it.z}")
                        }
                    }
                },
            )
            dispatcher.register(literal("magicfind").redirect(calculator).executes(calculator.command))
            for (alias in ALIASES) dispatcher.register(literal(alias).redirect(root).executes(root.command))
        }
    }

    private fun literal(name: String): LiteralArgumentBuilder<FabricClientCommandSource> =
        LiteralArgumentBuilder.literal(name)

    private inline fun run(block: () -> Unit): Int {
        block()
        return 1
    }

    private fun reload() {
        ConfigManager.load()
        ModuleLoader.reload()
        RepoManager.reload(download = false)
        com.kai.data.ItemPriceApi.refresh()
        ChatUtils.chat("Reloaded config, repository and ${ModuleLoader.modules.size} modules")
    }
}
