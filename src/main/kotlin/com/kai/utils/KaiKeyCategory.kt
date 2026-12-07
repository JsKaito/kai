package com.kai.utils

import net.minecraft.client.KeyMapping
import net.minecraft.resources.Identifier

/** The one key category of the mod: Minecraft refuses to register the same category twice. */
object KaiKeyCategory {
    val main: KeyMapping.Category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("kai", "main"))
}
