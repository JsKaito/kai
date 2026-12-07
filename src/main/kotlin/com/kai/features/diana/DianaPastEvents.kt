package com.kai.features.diana

import com.google.gson.annotations.Expose
import com.kai.config.ConfigManager
import com.kai.config.storage.ProfileSpecificStorage
import com.kai.data.ProfileStorageData

/**
 * The summary of every Diana event (a mayor term, one SkyBlock year) played with the mod. It is saved when the next
 * event starts, from the data the Diana Profit Tracker kept for that event, and shown in the "Check Past Events" screen.
 */
object DianaPastEvents {
    class SavedItem {
        @Expose var name: String = ""
        @Expose var amount: Long = 0
    }

    class PastEvent {
        /** The SkyBlock year of the election of that mayor. */
        @Expose var year: Int = 0
        @Expose var playtimeSeconds: Long = 0
        @Expose var burrows: Long = 0

        /** Profit at the prices of the day the event was saved. */
        @Expose var profit: Long = 0
        @Expose var items: MutableMap<String, SavedItem> = mutableMapOf()

        /** Mobs dug out: "TOTAL" and each rare one by name. */
        @Expose var mobs: MutableMap<String, Int> = mutableMapOf()
    }

    /** An event ready to show, past or the one in progress. */
    class Summary(
        val year: Int,
        val current: Boolean,
        val playtimeSeconds: Long,
        val burrows: Long,
        val profit: Long,
        val items: Map<String, SavedItem>,
        val mobs: Map<String, Int>,
        val saved: PastEvent? = null,
    ) {
        private val hours get() = playtimeSeconds / 3600.0
        val profitPerHour: Double get() = if (playtimeSeconds > 0) profit / hours else 0.0
        val burrowsPerHour: Long get() = if (playtimeSeconds > 0) (burrows / hours).toLong() else 0
        val totalMobs: Int get() = mobs["TOTAL"] ?: 0
        val mobsPerHour: Long get() = if (playtimeSeconds > 0) (totalMobs / hours).toLong() else 0
        fun count(id: String): Long = items[id]?.amount ?: 0
        val chimeras get() = count(CHIMERA)
        val wools get() = count(WOOL)
    }

    const val CHIMERA = "ULTIMATE_CHIMERA;1"
    const val WOOL = "SHIMMERING_WOOL"

    /** Saves the finished event of [year] before its data is cleared; empty events (never played) are skipped. */
    fun archive(storage: ProfileSpecificStorage, year: Int, data: DianaProfitTracker.Data, profit: Double) {
        if (data.uptimeSeconds <= 0 && data.burrowsDug <= 0) return
        if (storage.dianaPastEvents.any { it.year == year }) return
        storage.dianaPastEvents += PastEvent().also { event ->
            event.year = year
            event.playtimeSeconds = data.uptimeSeconds
            event.burrows = data.burrowsDug
            event.profit = profit.toLong()
            for ((id, item) in data.items) {
                event.items[id] = SavedItem().also { it.name = item.name; it.amount = item.amount }
            }
            event.mobs.putAll(storage.dianaMayorMobs)
        }
        ConfigManager.saveStorage()
    }

    /** The past events and the current one, newest first; null while the profile is not loaded. */
    fun summaries(): List<Summary>? {
        val storage = ProfileStorageData.profileSpecific ?: return null
        val live = DianaProfitTracker.mayorData() ?: return null
        val past = storage.dianaPastEvents.map { event ->
            Summary(event.year, false, event.playtimeSeconds, event.burrows, event.profit, event.items, event.mobs, event)
        }
        val current = Summary(
            storage.dianaMayorYear,
            true,
            live.uptimeSeconds,
            live.burrowsDug,
            DianaProfitTracker.profit.profit(live).toLong(),
            live.items.mapValues { (_, item) -> SavedItem().also { it.name = item.name; it.amount = item.amount } },
            storage.dianaMayorMobs.toMap(),
        )
        return (past + current).sortedByDescending { it.year }
    }

    fun delete(event: PastEvent) {
        ProfileStorageData.profileSpecific?.dianaPastEvents?.remove(event)
        ConfigManager.saveStorage()
    }
}
