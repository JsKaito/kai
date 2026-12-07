package com.kai.config.features.diana

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorKeybind
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/**
 * Like SkyHanni's Diana burrow options: how the burrows are found and shown. The titles are in Alerts, and what is
 * told to the party in Party Announcements.
 */
class BurrowHelperConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Show waypoints on Griffin burrows.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Guess Next Burrow", desc = "Guess the next burrow when you use the spade.")
    @ConfigEditorBoolean
    var guessFromSpade: Boolean = true

    @Expose
    @ConfigOption(name = "Guess From Arrow", desc = "Guess the next burrow from the particle arrow.")
    @ConfigEditorBoolean
    var guessFromArrow: Boolean = true

    @Expose
    @ConfigOption(name = "Multi Guesses", desc = "Keep old guesses when a new one appears.")
    @ConfigEditorBoolean
    var multiGuesses: Boolean = true

    @Expose
    @ConfigOption(name = "Nearby Detection", desc = "Show burrows near you with their type.")
    @ConfigEditorBoolean
    var nearbyBurrows: Boolean = true

    @Expose
    @ConfigOption(name = "Group Nearby Burrows", desc = "Go for close burrows first, and warp when it is faster.")
    @ConfigEditorBoolean
    var groupNearbyBurrows: Boolean = true

    @Expose
    @ConfigOption(name = "Chain Ends Last", desc = "Leave the last burrow of a chain for the end.")
    @ConfigEditorBoolean
    var chainEndsLast: Boolean = true

    @Expose
    @ConfigOption(name = "Line To Next", desc = "Draw a line from your crosshair to the next burrow.")
    @ConfigEditorBoolean
    var lineToNearest: Boolean = true

    @Expose
    @ConfigOption(name = "Avoid Dead Mob Hitbox", desc = "While a dead mob blocks clicks, only fill the part of the burrow you can hit.")
    @ConfigEditorBoolean
    var avoidDeadMobHitbox: Boolean = false

    @Expose
    @ConfigOption(name = "Text Scale", desc = "Size of the waypoint text.")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 2.5f, minStep = 0.05f)
    var textScale: Float = 1f

    @Expose
    @ConfigOption(name = "Warp Helper", desc = "Suggest the closest warp when it saves walking.")
    @Accordion
    val warp: WarpHelper = WarpHelper()

    class WarpHelper {
        @Expose
        @ConfigOption(name = "Enabled", desc = "Show the closest warp when it saves walking.")
        @ConfigEditorBoolean
        var enabled: Boolean = true

        @Expose
        @ConfigOption(name = "Warps", desc = "Warps the warp helper can suggest.")
        @Accordion
        val warps: WarpsConfig = WarpsConfig()

        @Expose
        @ConfigOption(name = "Warp Key", desc = "Key to use the suggested warp.")
        @ConfigEditorKeybind(defaultKey = -1)
        var key: Int = -1

        @Expose
        @ConfigOption(name = "Distance Saved", desc = "How many blocks a warp must save to be suggested.")
        @ConfigEditorSlider(minValue = 10f, maxValue = 100f, minStep = 1f)
        var distanceDifference: Float = 30f

    }

    @Expose
    @ConfigOption(name = "Waypoint Customization", desc = "Colors and style of the burrow waypoints.")
    @Accordion
    val customization: Customization = Customization()

    class Customization {
        @Expose
        @ConfigOption(name = "Start Color", desc = "Color of start burrows.")
        @ConfigEditorDropdown
        var startColor: WaypointColor = WaypointColor.GREEN

        @Expose
        @ConfigOption(name = "Mob Color", desc = "Color of mob burrows.")
        @ConfigEditorDropdown
        var mobColor: WaypointColor = WaypointColor.RED

        @Expose
        @ConfigOption(name = "Treasure Color", desc = "Color of treasure burrows.")
        @ConfigEditorDropdown
        var treasureColor: WaypointColor = WaypointColor.GOLD

        @Expose
        @ConfigOption(name = "Guess Color", desc = "Color of guessed burrows.")
        @ConfigEditorDropdown
        var guessColor: WaypointColor = WaypointColor.AQUA

        @Expose
        @ConfigOption(name = "Waypoint Style", desc = "How the waypoints are drawn.")
        @ConfigEditorDropdown
        var style: WaypointStyle = WaypointStyle.FULL
    }

    enum class WaypointStyle(private val displayName: String) {
        FULL("Full Block"),
        OUTLINE("Block Outline"),
        ;

        override fun toString() = displayName
    }

    /** Colors as ARGB, with their chat color code for the text. */
    enum class WaypointColor(private val displayName: String, val argb: Int, val code: String) {
        GREEN("§aGreen", 0xFF55FF55.toInt(), "§a"),
        RED("§cRed", 0xFFFF5555.toInt(), "§c"),
        GOLD("§6Gold", 0xFFFFAA00.toInt(), "§6"),
        YELLOW("§eYellow", 0xFFFFFF55.toInt(), "§e"),
        AQUA("§bAqua", 0xFF55FFFF.toInt(), "§b"),
        BLUE("§9Blue", 0xFF5555FF.toInt(), "§9"),
        LIGHT_PURPLE("§dPink", 0xFFFF55FF.toInt(), "§d"),
        DARK_PURPLE("§5Purple", 0xFFAA00AA.toInt(), "§5"),
        WHITE("§fWhite", 0xFFFFFFFF.toInt(), "§f"),
        GRAY("§7Gray", 0xFFAAAAAA.toInt(), "§7"),
        ;

        override fun toString() = displayName
    }
}
