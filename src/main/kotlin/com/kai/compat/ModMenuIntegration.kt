package com.kai.compat

import com.kai.config.gui.ConfigScreen
import com.terraformersmc.modmenu.api.ConfigScreenFactory
import com.terraformersmc.modmenu.api.ModMenuApi
import net.minecraft.client.gui.screens.Screen

/**
 * Adds the config button to Kai in Mod Menu (Mods -> Kai), like SkyHanni's ConfigModMenuInterop.
 * Closing the config returns to Mod Menu.
 */
class ModMenuIntegration : ModMenuApi {
    override fun getModConfigScreenFactory(): ConfigScreenFactory<*> =
        ConfigScreenFactory<Screen> { parent -> ConfigScreen(parent = parent) }
}
