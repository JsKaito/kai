package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Features of the inventory and of the chests you open. */
class InventoryConfig {
    @Expose
    @ConfigOption(name = "Inventory Buttons", desc = "Buttons above and below your inventory that run a command.")
    @Accordion
    val inventoryButtons: InventoryButtonsConfig = InventoryButtonsConfig()

    @Expose
    @ConfigOption(name = "Equipment", desc = "Your equipment to the right of your inventory.")
    @Accordion
    val equipment: EquipmentDisplayConfig = EquipmentDisplayConfig()

    @Expose
    @ConfigOption(name = "Item Prices", desc = "Show item prices in tooltips.")
    @Accordion
    val itemPrices: ItemPricesConfig = ItemPricesConfig()

    @Expose
    @ConfigOption(name = "Tooltips", desc = "Scrollable tooltips and missing enchantments.")
    @Accordion
    val tooltips: TooltipsConfig = TooltipsConfig()

    @Expose
    @ConfigOption(name = "Enchantment Colors", desc = "Color enchantments by their level.")
    @Accordion
    val enchantColors: EnchantColorsConfig = EnchantColorsConfig()

    @Expose
    @ConfigOption(name = "Item Protection", desc = "Stop items from being dropped, sold or salvaged by mistake.")
    @Accordion
    val itemProtection: ItemProtectionConfig = ItemProtectionConfig()

    @Expose
    @ConfigOption(name = "Slot Locking", desc = "Lock inventory slots and link them to the hotbar.")
    @Accordion
    val slotLocking: SlotLockingConfig = SlotLockingConfig()

    @Expose
    @ConfigOption(name = "Item Rarity Background", desc = "Show the rarity color behind items.")
    @Accordion
    val itemRarityBackground: ItemRarityBackgroundConfig = ItemRarityBackgroundConfig()

    @Expose
    @ConfigOption(name = "Pets Menu", desc = "Equipped pet, pet levels and Pet Candy.")
    @Accordion
    val equippedPet: EquippedPetConfig = EquippedPetConfig()

    @Expose
    @ConfigOption(name = "Chest Value", desc = "Show the value of the items in a chest.")
    @Accordion
    val chestValue: ChestValueConfig = ChestValueConfig()
}
