package com.kai.config.features.diana

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** How the rare mobs are found and shown. What they tell you is in Alerts, and what they tell the party in Party Announcements. */
class RareMobSharingConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Waypoints on the rare mobs that you and your party find. Everything below needs it.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Scan World", desc = "Also mark rare mobs you see yourself.")
    @ConfigEditorBoolean
    var scanWorld: Boolean = true

    @Expose
    @ConfigOption(name = "Highlight Mobs", desc = "Make the rare mobs themselves glow in their color, also through walls.")
    @ConfigEditorBoolean
    var highlight: Boolean = true

    @Expose
    @ConfigOption(name = "Line To Mob", desc = "Draw a line from your crosshair to the mob.")
    @ConfigEditorBoolean
    var line: Boolean = true

    @Expose
    @ConfigOption(name = "Hide Own Waypoints", desc = "Hide the waypoint of the mobs you dig out.")
    @ConfigEditorBoolean
    var hideOwn: Boolean = true

    @Expose
    @ConfigOption(name = "Kill Time", desc = "Show how long a rare mob took to kill, and your best time.")
    @ConfigEditorBoolean
    var killTime: Boolean = true

    @Expose
    @ConfigOption(name = "Sphinx Solver", desc = "Mark the right answer to the Sphinx's question. Click it to reply.")
    @ConfigEditorBoolean
    var sphinxSolver: Boolean = true
}
