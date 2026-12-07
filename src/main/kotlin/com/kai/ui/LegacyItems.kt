package com.kai.ui

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items

/**
 * Turns the Minecraft 1.8 material names of the Hypixel item list ("INK_SACK" with damage 4) into modern items
 * (lapis lazuli). Covers the materials SkyBlock items use; anything unknown becomes paper.
 */
object LegacyItems {
    private val colors = listOf(
        "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
        "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black",
    )
    private val dyes = listOf(
        "ink_sac", "red_dye", "green_dye", "cocoa_beans", "lapis_lazuli", "purple_dye", "cyan_dye", "light_gray_dye",
        "gray_dye", "pink_dye", "lime_dye", "yellow_dye", "light_blue_dye", "magenta_dye", "orange_dye", "bone_meal",
    )
    private val woods = listOf("oak", "spruce", "birch", "jungle", "acacia", "dark_oak")

    /** Materials whose damage picks the item. */
    private val byDamage: Map<String, (Int) -> String?> = mapOf(
        "INK_SACK" to { d -> dyes.getOrNull(d) },
        "WOOL" to { d -> colors.getOrNull(d)?.let { "${it}_wool" } },
        "CARPET" to { d -> colors.getOrNull(d)?.let { "${it}_carpet" } },
        "STAINED_GLASS" to { d -> colors.getOrNull(d)?.let { "${it}_stained_glass" } },
        "STAINED_GLASS_PANE" to { d -> colors.getOrNull(d)?.let { "${it}_stained_glass_pane" } },
        "STAINED_CLAY" to { d -> colors.getOrNull(d)?.let { "${it}_terracotta" } },
        "BANNER" to { d -> colors.getOrNull(15 - d)?.let { "${it}_banner" } },
        "LOG" to { d -> woods.getOrNull(d % 4)?.let { "${it}_log" } },
        "LOG_2" to { d -> woods.getOrNull(4 + d % 2)?.let { "${it}_log" } },
        "WOOD" to { d -> woods.getOrNull(d)?.let { "${it}_planks" } },
        "SAPLING" to { d -> woods.getOrNull(d)?.let { "${it}_sapling" } },
        "LEAVES" to { d -> woods.getOrNull(d % 4)?.let { "${it}_leaves" } },
        "LEAVES_2" to { d -> woods.getOrNull(4 + d % 2)?.let { "${it}_leaves" } },
        "WOOD_STEP" to { d -> woods.getOrNull(d % 8)?.let { "${it}_slab" } },
        "RAW_FISH" to { d -> listOf("cod", "salmon", "tropical_fish", "pufferfish").getOrNull(d) },
        "COOKED_FISH" to { d -> listOf("cooked_cod", "cooked_salmon").getOrNull(d) },
        "RED_ROSE" to { d ->
            listOf("poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy").getOrNull(d)
        },
        "DOUBLE_PLANT" to { d -> listOf("sunflower", "lilac", "tall_grass", "large_fern", "rose_bush", "peony").getOrNull(d) },
        "STONE" to { d ->
            listOf("stone", "granite", "polished_granite", "diorite", "polished_diorite", "andesite", "polished_andesite").getOrNull(d)
        },
        "DIRT" to { d -> listOf("dirt", "coarse_dirt", "podzol").getOrNull(d) },
        "SAND" to { d -> if (d == 1) "red_sand" else "sand" },
        "SANDSTONE" to { d -> listOf("sandstone", "chiseled_sandstone", "cut_sandstone").getOrNull(d) },
        "RED_SANDSTONE" to { d -> listOf("red_sandstone", "chiseled_red_sandstone", "cut_red_sandstone").getOrNull(d) },
        "SMOOTH_BRICK" to { d -> listOf("stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", "chiseled_stone_bricks").getOrNull(d) },
        "PRISMARINE" to { d -> listOf("prismarine", "prismarine_bricks", "dark_prismarine").getOrNull(d) },
        "QUARTZ_BLOCK" to { d -> listOf("quartz_block", "chiseled_quartz_block", "quartz_pillar").getOrNull(d) },
        "SPONGE" to { d -> if (d == 1) "wet_sponge" else "sponge" },
        "COAL" to { d -> if (d == 1) "charcoal" else "coal" },
        "GOLDEN_APPLE" to { d -> if (d == 1) "enchanted_golden_apple" else "golden_apple" },
        "SKULL_ITEM" to { d -> listOf("skeleton_skull", "wither_skeleton_skull", "zombie_head", "player_head", "creeper_head").getOrNull(d) },
        "LONG_GRASS" to { d -> if (d == 2) "fern" else "short_grass" },
        "MONSTER_EGG" to { _ -> "pig_spawn_egg" },
        "STEP" to { d -> listOf("smooth_stone_slab", "sandstone_slab", "oak_slab", "cobblestone_slab", "brick_slab", "stone_brick_slab", "nether_brick_slab", "quartz_slab").getOrNull(d % 8) },
    )

    private val renamed = mapOf(
        "WOOD_SWORD" to "wooden_sword", "WOOD_PICKAXE" to "wooden_pickaxe", "WOOD_AXE" to "wooden_axe",
        "WOOD_SPADE" to "wooden_shovel", "WOOD_HOE" to "wooden_hoe",
        "GOLD_SWORD" to "golden_sword", "GOLD_PICKAXE" to "golden_pickaxe", "GOLD_AXE" to "golden_axe",
        "GOLD_SPADE" to "golden_shovel", "GOLD_HOE" to "golden_hoe",
        "IRON_SPADE" to "iron_shovel", "STONE_SPADE" to "stone_shovel", "DIAMOND_SPADE" to "diamond_shovel",
        "GOLD_HELMET" to "golden_helmet", "GOLD_CHESTPLATE" to "golden_chestplate",
        "GOLD_LEGGINGS" to "golden_leggings", "GOLD_BOOTS" to "golden_boots",
        "EXP_BOTTLE" to "experience_bottle", "SULPHUR" to "gunpowder", "SNOW_BALL" to "snowball",
        "FIREWORK" to "firework_rocket", "FIREWORK_CHARGE" to "firework_star", "WATCH" to "clock",
        "RAW_BEEF" to "beef", "PORK" to "porkchop", "GRILLED_PORK" to "cooked_porkchop", "RAW_CHICKEN" to "chicken",
        "MUSHROOM_SOUP" to "mushroom_stew", "NETHER_STALK" to "nether_wart", "CARROT_ITEM" to "carrot",
        "POTATO_ITEM" to "potato", "EYE_OF_ENDER" to "ender_eye", "ENDER_PORTAL_FRAME" to "end_portal_frame",
        "WEB" to "cobweb", "IRON_FENCE" to "iron_bars", "THIN_GLASS" to "glass_pane",
        "ENCHANTMENT_TABLE" to "enchanting_table", "WORKBENCH" to "crafting_table", "LEASH" to "lead",
        "BOAT" to "oak_boat", "SPECKLED_MELON" to "glistering_melon_slice", "MELON" to "melon_slice",
        "MELON_BLOCK" to "melon", "CLAY_BRICK" to "brick", "NETHER_BRICK_ITEM" to "nether_brick",
        "SEEDS" to "wheat_seeds", "HUGE_MUSHROOM_1" to "brown_mushroom_block", "HUGE_MUSHROOM_2" to "red_mushroom_block",
        "GOLD_RECORD" to "music_disc_13", "GREEN_RECORD" to "music_disc_cat", "RECORD_3" to "music_disc_blocks",
        "RECORD_4" to "music_disc_chirp", "RECORD_5" to "music_disc_far", "RECORD_6" to "music_disc_mall",
        "RECORD_7" to "music_disc_mellohi", "RECORD_8" to "music_disc_stal", "RECORD_9" to "music_disc_strad",
        "RECORD_10" to "music_disc_ward", "RECORD_11" to "music_disc_11", "RECORD_12" to "music_disc_wait",
        "BOOK_AND_QUILL" to "writable_book", "STORAGE_MINECART" to "chest_minecart",
        "POWERED_MINECART" to "furnace_minecart", "EXPLOSIVE_MINECART" to "tnt_minecart",
        "HOPPER_MINECART" to "hopper_minecart", "CARROT_STICK" to "carrot_on_a_stick",
        "REDSTONE_COMPARATOR" to "comparator", "DIODE" to "repeater", "FIREBALL" to "fire_charge", "BED" to "red_bed",
        "CAULDRON_ITEM" to "cauldron", "BREWING_STAND_ITEM" to "brewing_stand", "FLOWER_POT_ITEM" to "flower_pot",
        "SIGN" to "oak_sign", "WOOD_DOOR" to "oak_door", "WOODEN_DOOR" to "oak_door", "IRON_DOOR" to "iron_door",
        "EMPTY_MAP" to "map", "PISTON_BASE" to "piston", "PISTON_STICKY_BASE" to "sticky_piston",
        "MOB_SPAWNER" to "spawner", "ENDER_STONE" to "end_stone", "QUARTZ_ORE" to "nether_quartz_ore",
        "GOLD_BARDING" to "golden_horse_armor", "IRON_BARDING" to "iron_horse_armor",
        "DIAMOND_BARDING" to "diamond_horse_armor", "SMOOTH_STAIRS" to "stone_brick_stairs",
        "WOOD_STAIRS" to "oak_stairs", "COBBLE_WALL" to "cobblestone_wall", "FENCE" to "oak_fence",
        "FENCE_GATE" to "oak_fence_gate", "TRAP_DOOR" to "oak_trapdoor", "WOOD_BUTTON" to "oak_button",
        "STONE_PLATE" to "stone_pressure_plate", "WOOD_PLATE" to "oak_pressure_plate",
        "GOLD_PLATE" to "light_weighted_pressure_plate", "IRON_PLATE" to "heavy_weighted_pressure_plate",
        "NETHER_FENCE" to "nether_brick_fence", "MYCEL" to "mycelium", "WATER_LILY" to "lily_pad",
        "HARD_CLAY" to "terracotta", "RAILS" to "rail", "YELLOW_FLOWER" to "dandelion", "SNOW" to "snow",
        "SKULL" to "skeleton_skull", "CAKE" to "cake", "GOLD_INGOT" to "gold_ingot", "GOLD_NUGGET" to "gold_nugget",
        "GOLD_BLOCK" to "gold_block", "GOLD_ORE" to "gold_ore", "COMMAND" to "command_block",
        "NETHER_WARTS" to "nether_wart", "SUGAR_CANE_BLOCK" to "sugar_cane", "CROPS" to "wheat",
        "DEAD_BUSH" to "dead_bush", "VINE" to "vine", "ENCHANTED_BOOK" to "enchanted_book",
        "SLIME_BALL" to "slime_ball", "RABBIT_FOOT" to "rabbit_foot", "PRISMARINE_SHARD" to "prismarine_shard",
        "TRIPWIRE_HOOK" to "tripwire_hook", "REDSTONE_TORCH_ON" to "redstone_torch", "REDSTONE_LAMP_OFF" to "redstone_lamp",
        "BURNING_FURNACE" to "furnace", "GLOWING_REDSTONE_ORE" to "redstone_ore",
        "DAYLIGHT_DETECTOR" to "daylight_detector", "SILVER_BLOCK" to "iron_block",
    )

    fun of(material: String, damage: Int): Item {
        val name = byDamage[material]?.invoke(damage) ?: renamed[material] ?: material.lowercase()
        val identifier = Identifier.tryParse("minecraft:$name") ?: return Items.PAPER
        return BuiltInRegistries.ITEM.getOptional(identifier).orElse(null)?.takeIf { it != Items.AIR } ?: Items.PAPER
    }
}
