package com.kai.features.qol.warpmenu

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.DelayedRun
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft

/**
 * The warp menu, like Fancy Warp Menu: Hypixel's Fast Travel menu is never shown; [WarpMenuScreen], a
 * map of every island, opens instead. It also learns which warps are unlocked, from the lore of the Fast Travel menu
 * and from Hypixel's answer to every /warp.
 */
@KaiModule
object WarpMenu {
    private val config get() = Kai.config.qol.warpMenu

    init {
        // Clicks on the map, before anything else can take them
        com.kai.ui.ScreenMouse.register(object : com.kai.ui.ScreenMouse.Handler {
            override fun onButton(screen: net.minecraft.client.gui.screens.Screen, x: Double, y: Double, button: Int, pressed: Boolean): Boolean {
                if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false
                return when (screen) {
                    is WarpMenuScreen -> !pressed || screen.click(x, y)
                    is RiftMapScreen -> !pressed || screen.click(x, y)
                    else -> false
                }
            }
        })
    }

    /** Until when the next Fast Travel menu is left alone (the "Hypixel menu" button). */
    private var normalMenuUntil = 0L

    /** The last /warp sent from the map, to know which warp Hypixel's answer is about. */
    private var lastWarp: String? = null
    private var lastWarpAt = 0L

    private val warpInLore = Regex("/warp ([a-z_]+)")
    private val lockedLore = Regex("not unlocked|haven't unlocked|\\blocked\\b", RegexOption.IGNORE_CASE)
    private val clickLore = Regex("click to (warp|travel)", RegexOption.IGNORE_CASE)

    /** Builds the islands in the background as soon as SkyBlock is joined, so the map is ready when it opens. */
    @HandleEvent(onlyOnSkyblock = true)
    fun onSecond(event: com.kai.events.minecraft.SecondPassedEvent) {
        if (config.enabled) WarpIslands.prepare()
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onOpen(event: InventoryOpenEvent) {
        if (event.cleanInventoryName.trim() != "Fast Travel") return
        learn(event.items.values)
        if (!config.enabled || System.currentTimeMillis() < normalMenuUntil) return
        // Close Hypixel's menu (telling the server) and show the map
        DelayedRun.runNextTick {
            val player = Minecraft.getInstance().player ?: return@runNextTick
            player.closeContainer()
            McCompat.setScreen(WarpMenuScreen())
        }
    }

    /**
     * A menu was just opened (on the game thread, before it is ever drawn): Porhtal's menu (his eyes, in the Rift) is
     * covered right away by the Rift's map, with no option of its own (it comes with the warp map). The menu stays
     * open behind the map, which clicks its items.
     */
    @JvmStatic
    fun menuOpened(title: String) {
        if (!config.enabled || !com.kai.utils.SkyBlockUtils.inSkyBlock) return
        if (title.replace(Regex("§."), "").trim() != "Porhtal") return
        val screen = McCompat.currentScreen() as? net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*> ?: return
        McCompat.setScreen(RiftMapScreen(screen))
    }

    /** The Fast Travel menu the map took the place of: its items still come, to learn the warps from them. */
    private var replacedMenu = -1

    /**
     * Hypixel is opening a menu (on the game thread): the Fast Travel menu is not shown at all, the map opens in its
     * place right away and the server is told the menu was closed. True when it was replaced.
     */
    @JvmStatic
    fun replaceMenu(title: String, containerId: Int): Boolean {
        if (!config.enabled || !com.kai.utils.SkyBlockUtils.inSkyBlock) return false
        if (title.replace(Regex("§."), "").trim() != "Fast Travel") return false
        if (System.currentTimeMillis() < normalMenuUntil) return false
        val minecraft = Minecraft.getInstance()
        val connection = minecraft.connection ?: return false
        connection.send(net.minecraft.network.protocol.game.ServerboundContainerClosePacket(containerId))
        replacedMenu = containerId
        // The menu open before (like the SkyBlock Menu) is closed by the server too
        minecraft.player?.let { it.containerMenu = it.inventoryMenu }
        McCompat.setScreen(WarpMenuScreen())
        return true
    }

    /** The items of a menu arrived (on the game thread): the ones of the replaced Fast Travel menu are read. */
    @JvmStatic
    fun menuItems(containerId: Int, items: List<net.minecraft.world.item.ItemStack>) {
        if (containerId == replacedMenu) learn(items)
    }

    /** Reads which warps the Fast Travel menu says are unlocked or locked. */
    private fun learn(items: Collection<net.minecraft.world.item.ItemStack>) {
        val unlocked = ProfileStorageData.profileSpecific?.fastTravel ?: return
        for (stack in items) {
            if (stack.isEmpty) continue
            val lore = stack.getCleanLore()
            val commands = lore.flatMap { line -> warpInLore.findAll(line).map { it.groupValues[1] } }.distinct()
            if (commands.isEmpty()) continue
            val text = lore.joinToString("\n")
            val state = when {
                clickLore.containsMatchIn(text) -> true
                lockedLore.containsMatchIn(text) -> false
                else -> null
            } ?: continue
            commands.forEach { unlocked[it] = state }
        }
    }

    /** Whether [warp] is unlocked: true, false, or null when not known yet. */
    fun unlocked(warp: Warp): Boolean? = ProfileStorageData.profileSpecific?.fastTravel?.get(warp.command)

    fun visible(warp: Warp): Boolean = !config.hideLocked || unlocked(warp) != false

    fun warp(warp: Warp) {
        McCompat.setScreen(null)
        lastWarp = warp.command
        lastWarpAt = System.currentTimeMillis()
        ChatUtils.sendMessageToServer("/warp ${warp.command}")
    }

    /** Opens Hypixel's own Fast Travel menu, without the map taking its place. */
    fun openNormalMenu() {
        normalMenuUntil = System.currentTimeMillis() + 3_000
        McCompat.setScreen(null)
        ChatUtils.sendMessageToServer("/warp")
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        val command = lastWarp ?: return
        if (System.currentTimeMillis() - lastWarpAt > 5_000) return
        val unlocked = ProfileStorageData.profileSpecific?.fastTravel ?: return
        when (event.cleanMessage.trim()) {
            "Warping..." -> unlocked[command] = true
            "You haven't unlocked this fast travel destination!",
            "You need to have visited this island at least once before fast traveling to it!",
            -> unlocked[command] = false
            "Unknown destination! Check the Fast Travel menu to view options!" ->
                ChatUtils.chat("§cThe warp §e/warp $command§c does not exist anymore. Tell the Kai developer!")
            else -> return
        }
        lastWarp = null
    }
}
