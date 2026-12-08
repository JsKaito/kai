package com.kai.features.qol

import com.kai.data.ItemPriceApi
import com.kai.module.KaiModule
import com.kai.utils.ApiUtils
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

/**
 * Like SkyHanni's /gfs tab completion: type "/gfs ench" and the chat suggests the sack items that contain it
 * ("ENCHANTED_COAL"...). The item names use underscores so they are one word; when the command is sent they turn back
 * into spaces, like SkyHanni does, and Hypixel gets the normal "/gfs <item> <amount>". Also for /getfromsacks.
 *
 * The items that fit in sacks come from the sacks list of the NEU repository; their names from the official
 * Hypixel item list that [ItemPriceApi] already downloads.
 */
@KaiModule
object GetFromSacksCommand {
    private const val SACKS_URL = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/sacks.json"
    private val COMMANDS = listOf("gfs", "getfromsacks")

    /** Ids of every item a sack can hold (NEU writes them like "INK_SACK-3"; Hypixel's list "INK_SACK:3"). */
    @Volatile
    private var sackIds: List<String> = emptyList()

    init {
        Thread({ download() }, "Kai-sacks").apply { isDaemon = true }.start()
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            for (name in COMMANDS) {
                dispatcher.register(
                    LiteralArgumentBuilder.literal<FabricClientCommandSource>(name).then(
                        RequiredArgumentBuilder.argument<FabricClientCommandSource, String>("item", StringArgumentType.greedyString())
                            .suggests { _, builder ->
                                // Only the word being typed is completed
                                val lastSpace = builder.remaining.lastIndexOf(' ')
                                val query = builder.remaining.substring(lastSpace + 1)
                                val shown = builder.createOffset(builder.start + lastSpace + 1)
                                for (option in options().keys) {
                                    if (option.contains(query, ignoreCase = true)) shown.suggest(option)
                                }
                                shown.buildFuture()
                            }
                            .executes { context ->
                                send(StringArgumentType.getString(context, "item"))
                                1
                            },
                    ),
                )
            }
        }
    }

    private fun download() {
        val sacks = ApiUtils.getJson(SACKS_URL)?.asJsonObject?.getAsJsonObject("sacks") ?: return
        sackIds = sacks.entrySet().flatMap { (_, sack) ->
            sack.asJsonObject.getAsJsonArray("contents")?.map { it.asString }.orEmpty()
        }.distinct()
    }

    /** Suggestion ("ENCHANTED_COAL") -> its name with spaces ("ENCHANTED COAL"); the id when the name is not known. */
    @Volatile
    private var optionsSource: List<String>? = null
    private var optionsNames: Any? = null
    private var optionsCache: Map<String, String> = emptyMap()

    /** Whether the item called [name] fits in a sack; true while the sack list is not downloaded yet. */
    fun fitsInSack(name: String): Boolean {
        val ids = sackIds
        if (ids.isEmpty()) return true
        val id = ItemPriceApi.idOfName(name) ?: name.trim().uppercase().replace(' ', '_')
        return ids.any { it.replace('-', ':') == id }
    }

    /** The suggestions for the item, for [TabCompletion]. */
    fun suggestions(): List<String> = options().keys.sorted()

    private fun options(): Map<String, String> {
        val ids = sackIds
        val names = ItemPriceApi.skyblockItems
        if (ids !== optionsSource || names !== optionsNames) {
            optionsCache = buildOptions(ids)
            optionsSource = ids
            optionsNames = names
        }
        return optionsCache
    }

    private fun buildOptions(sackIds: List<String>): Map<String, String> = sackIds.associate { rawId ->
        val id = rawId.replace('-', ':')
        val name = (ItemPriceApi.nameOfId(id) ?: id.replace('_', ' ')).uppercase()
            .filter { it.isLetterOrDigit() || it in " '_-:" }
        name.replace(' ', '_') to name
    }

    /** "ENCHANTED_COAL 64" is sent as "/gfs ENCHANTED COAL 64"; anything else goes as typed. */
    private fun send(arguments: String) {
        // Without the symbol in front of gemstones, which /gfs does not know
        val clean = with(com.kai.utils.StringUtils) { arguments.removeItemSymbol() }
        val words = clean.split(' ')
        var item = clean
        if (words.size >= 2) {
            val raw = words.dropLast(1).joinToString(" ")
            val real = raw.replace('_', ' ')
            if (real != raw && real.uppercase() in options().values) item = "$real ${words.last()}"
        }
        // Straight to the server: sending it as a command would run this same client command again, forever
        val connection = Minecraft.getInstance().player?.connection ?: return
        connection.send(ServerboundChatCommandPacket("gfs $item"))
    }
}
