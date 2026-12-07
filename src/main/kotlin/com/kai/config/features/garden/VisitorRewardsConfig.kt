package com.kai.config.features.garden

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Rare rewards of Garden visitors, after SkyHanni's Visitor Reward Warning. */
class VisitorRewardsConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Warn when you open a visitor whose offer has one of the rewards below.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Title", desc = "Show a title with the reward.")
    @ConfigEditorBoolean
    var title: Boolean = true

    @Expose
    @ConfigOption(name = "Sound", desc = "Play a sound with the warning.")
    @ConfigEditorBoolean
    var sound: Boolean = true

    @Expose
    @ConfigOption(name = "Block Refusing", desc = "Don't let you refuse a visitor with one of these rewards. Hold Ctrl to refuse anyway.")
    @ConfigEditorBoolean
    var blockRefusing: Boolean = true

    @Expose
    @ConfigOption(name = "Rewards", desc = "The rewards to warn about. Drag to sort, or hide the ones you don't want.")
    @ConfigEditorDraggableList
    var rewards: MutableList<VisitorReward> = VisitorReward.defaults.toMutableList()
}

/** Rare drops of Garden visitors (the list of SkyHanni's VisitorReward). [display] is the name in the offer, colored. */
enum class VisitorReward(val display: String) {
    FLOWERING_BOUQUET("§9Flowering Bouquet"),
    OVERGROWN_GRASS("§9Overgrown Grass"),
    GREEN_BANDANA("§9Green Bandana"),
    DEDICATION("§9Dedication IV"),
    MUSIC_RUNE("§9Music Rune I"),
    SPACE_HELMET("§cSpace Helmet"),
    CULTIVATING("§9Cultivating I"),
    REPLENISH("§9Replenish I"),
    DELICATE("§9Delicate V"),
    COPPER_DYE("§8Copper Dye"),
    JUNGLE_KEY("§5Jungle Key"),
    FRUIT_BOWL("§9Fruit Bowl"),
    HARVEST_HARBINGER("§9Harvest Harbinger V"),
    HYPERCHARGE_CHIP("§9Hypercharge Chip"),
    QUICKDRAW_CHIP("§9Quickdraw Chip"),
    FARMING_EXP_BOOST_EPIC("§5Farming Exp Boost"),
    UNFULFILLED_JERRYSEED("§aUnfulfilled Jerryseed"),
    VOTER_BADGE("§fVoter's Badge"),
    VOTER_BADGE_VIP("§aVIP Voter's Badge"),
    VOTER_BADGE_ELITE("§9Elite Voter's Badge"),
    VOTER_BADGE_SUPREME("§5Supreme Voter's Badge"),
    DYE_WILD_STRAWBERRY("§dWild Strawberry Dye"),
    VELVET_TOP_HAT("§9Velvet Top Hat"),
    CASHMERE_JACKET("§9Cashmere Jacket"),
    SATIN_TROUSERS("§9Satin Trousers"),
    OXFORD_SHOES("§9Oxford Shoes"),
    CARNIVAL_TICKET("§aCarnival Ticket"),
    VISITORS_GRATITUDE("§fVisitors' Gratitude"),
    FARMING_CONTEST_DISPLAY("§aFarming Contest Display"),
    ASTRONAUT_PERSONALITY("§fAstronaut Minion Skin"),
    FAST_FOOD_BARN_SKIN("§6Fast Food Barn Skin"),
    JELLY_GREENHOUSE_SKIN("§6Jelly Garden Greenhouse Skin"),
    ;

    /** The name without colors, as it is matched in the offer. */
    val cleanName: String get() = display.replace(Regex("§."), "")

    override fun toString() = display

    companion object {
        /** SkyHanni's default warnings. */
        val defaults = listOf(
            OVERGROWN_GRASS, GREEN_BANDANA, DEDICATION, MUSIC_RUNE, SPACE_HELMET, CULTIVATING, REPLENISH, COPPER_DYE,
            FARMING_EXP_BOOST_EPIC, DYE_WILD_STRAWBERRY,
        )
    }
}
