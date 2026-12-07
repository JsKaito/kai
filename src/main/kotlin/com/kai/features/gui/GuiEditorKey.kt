package com.kai.features.gui

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.core.gui.GuiEditManager
import com.kai.events.minecraft.TickEvent
import com.kai.module.KaiModule
import com.kai.utils.compat.McCompat
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import com.mojang.blaze3d.platform.InputConstants

/** Opens the GUI editor with the key picked in GUI settings, without going through the menu. */
@KaiModule
object GuiEditorKey {
    private val mapping: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping(
            "key.kai.gui_editor",
            -1,
            com.kai.utils.KaiKeyCategory.main,
        ),
    )

    private var appliedKey = Int.MIN_VALUE

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (Minecraft.getInstance().player == null) return
        // The key comes from the config; the game's key mapping only does the press detection
        val key = Kai.config.gui.openKey
        if (appliedKey != key) {
            appliedKey = key
            mapping.setKey(McCompat.keyOf(key))
            KeyMapping.resetMapping()
        }
        while (mapping.consumeClick()) {
            if (McCompat.currentScreen() == null) GuiEditManager.openEditor()
        }
        pollInScreen(key)
    }

    private var wasDown = false

    private fun isDown(key: Int): Boolean {
        //? if >=26.3 {
        return InputConstants.isKeyDown(key)
        //?} else {
        /*return InputConstants.isKeyDown(Minecraft.getInstance().window, key)
        *///?}
    }

    /** The game's key mapping does not fire while a menu is open, so inside chests and menus the key is polled. */
    private fun pollInScreen(key: Int) {
        val screen = McCompat.currentScreen()
        val down = screen != null && key > 0 && isDown(key)
        val pressed = down && !wasDown
        wasDown = down
        if (!pressed) return
        // Not while typing, and not in the screens of the mod itself
        if (screen is ChatScreen || screen.focused is EditBox) return
        if (screen.javaClass.name.startsWith("com.kai")) return
        GuiEditManager.openEditor()
    }
}
