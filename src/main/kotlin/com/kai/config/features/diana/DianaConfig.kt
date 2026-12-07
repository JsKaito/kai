package com.kai.config.features.diana

import com.google.gson.annotations.Expose
import com.kai.features.diana.PastEventsScreen
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class DianaConfig {
    @Expose
    @ConfigOption(name = "Burrows", desc = "Find and show Griffin burrows.")
    @Accordion
    val burrows: BurrowHelperConfig = BurrowHelperConfig()

    @Expose
    @ConfigOption(name = "Rare Mobs", desc = "Find and show rare Diana mobs.")
    @Accordion
    val rareMobSharing: RareMobSharingConfig = RareMobSharingConfig()

    @Expose
    @ConfigOption(name = "Alerts", desc = "Titles, warnings and sounds.")
    @Accordion
    val alerts: AlertsConfig = AlertsConfig()

    @Expose
    @ConfigOption(name = "Party Announcements", desc = "What the mod tells your party.")
    @Accordion
    val partyAnnouncements: PartyAnnouncementsConfig = PartyAnnouncementsConfig()

    @Expose
    @ConfigOption(name = "Diana Profit Tracker", desc = "Track the loot of your Griffin burrows.")
    @Accordion
    val profitTracker: DianaProfitTrackerConfig = DianaProfitTrackerConfig()

    @Expose
    @ConfigOption(name = "Shame Tracker", desc = "Count your rare mobs since each best drop.")
    @Accordion
    val shameTracker: ShameTrackerConfig = ShameTrackerConfig()

    @ConfigOption(name = "Check Past Events", desc = "Open a summary of every Diana event you played.")
    @ConfigEditorButton(buttonText = "Open")
    val pastEvents: Runnable = Runnable { PastEventsScreen.open() }
}
