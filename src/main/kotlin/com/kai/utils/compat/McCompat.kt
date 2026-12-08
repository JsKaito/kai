package com.kai.utils.compat

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.components.PlayerTabOverlay
import net.minecraft.client.gui.screens.Screen

/**
 * Screen and HUD access that changed between Minecraft versions. 26.2 moved them from [Minecraft] to its Gui
 * (`gui.screen()`, `gui.setScreen`, `gui.hud`); 26.1 still has them on [Minecraft]. Stonecutter picks the right
 * lines for each version, so the rest of the mod calls these instead.
 */
object McCompat {
    private val minecraft get() = Minecraft.getInstance()

    /** The screen open right now, or null in game. */
    fun currentScreen(): Screen? {
        //? if >=26.2 {
        return minecraft.gui.screen()
        //?} else {
        /*return minecraft.screen
        *///?}
    }

    /** Opens [screen], or closes the open one with null. */
    fun setScreen(screen: Screen?) {
        //? if >=26.2 {
        minecraft.gui.setScreen(screen)
        //?} else {
        /*minecraft.setScreen(screen)
        *///?}
    }

    /** The keyboard key with this GLFW code. */
    fun keyOf(code: Int): com.mojang.blaze3d.platform.InputConstants.Key {
        //? if >=26.3 {
        return com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(code)
        //?} else {
        /*return com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(code)
        *///?}
    }

    /**
     * Turns the window's text input on while a screen of the mod has a text box focused. With SDL (26.3) the typed
     * letters only reach a screen while it is on; Minecraft's own EditBox does this by itself, the mod's boxes don't.
     */
    class TextInput {
        private var on = false

        fun update(owner: net.minecraft.client.gui.components.events.GuiEventListener, wanted: Boolean) {
            if (wanted == on) return
            on = wanted
            minecraft.onTextInputFocusChange(owner, wanted)
        }
    }

    /** Whether the keyboard key [code] is held; false for no key. */
    fun isKeyDown(code: Int): Boolean {
        if (code <= 0) return false
        //? if >=26.3 {
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(code)
        //?} else {
        /*return com.mojang.blaze3d.platform.InputConstants.isKeyDown(minecraft.window, code)
        *///?}
    }

    /** The name of a key for the player, "None" when there is no key. */
    fun keyName(code: Int): String = if (code <= 0) "None" else keyOf(code).displayName.string

    /** The camera the world is seen from. */
    fun camera(): net.minecraft.client.Camera {
        //? if >=26.2 {
        return minecraft.gameRenderer.mainCamera()
        //?} else {
        /*return minecraft.gameRenderer.getMainCamera()
        *///?}
    }

    /** Whether the HUD is hidden (F1). */
    fun isHudHidden(): Boolean {
        //? if >=26.2 {
        return minecraft.gui.hud.isHidden()
        //?} else {
        /*return minecraft.options.hideGui
        *///?}
    }

    /** The chat box. Adding a line to it directly does not go through the chat events, unlike sendSystemMessage. */
    fun chat(): ChatComponent {
        //? if >=26.2 {
        return minecraft.gui.hud.getChat()
        //?} else {
        /*return minecraft.gui.getChat()
        *///?}
    }

    /** The tab list overlay. */
    fun tabList(): PlayerTabOverlay {
        //? if >=26.2 {
        return minecraft.gui.hud.tabList
        //?} else {
        /*return minecraft.gui.getTabList()
        *///?}
    }

    /** The Totem of Undying animation: [stack] flies at the screen. */
    fun displayItemActivation(stack: net.minecraft.world.item.ItemStack) {
        //? if >=26.3 {
        minecraft.player?.displayItemActivation(stack)
        //?} else {
        /*minecraft.gameRenderer.displayItemActivation(stack)
        *///?}
    }
}
