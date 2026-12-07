package com.kai.features.experiments

import com.kai.api.event.HandleEvent
import com.kai.data.InventoryData
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.module.KaiModule
import com.kai.utils.StringUtils.removeColor

/** What experiment of the Experimentation Table is open, after SkyHanni's ExperimentationTableApi. */
@KaiModule
object ExperimentationTableApi {
    /**
     * Superpairs (Metaphysical), Chronomatron (Metaphysical), Ultrasequencer (Metaphysical), Experimentation Table,
     * Experiment Over, Superpairs Rewards, "Superpairs ➜ Stakes"
     */
    private val inventoriesPattern =
        Regex("""(?:Superpairs|Chronomatron|Ultrasequencer) ?(?:\(.+\)|➜ Stakes|Rewards)|Experiment(?:ation Tabl| [Oo]v)er?""")

    private val currentTypeAndTierPattern = Regex("""(?<type>Superpairs|Chronomatron|Ultrasequencer) \((?<tier>.*)\)""")

    val expOverInventoryPattern = Regex("Experiment [Oo]ver|Superpairs Rewards")

    enum class ExperimentationTaskType {
        CHRONOMATRON,
        ULTRASEQUENCER,
        SUPERPAIRS,
        ;

        companion object {
            fun fromStringOrNull(string: String) = entries.firstOrNull { it.name.equals(string, ignoreCase = true) }
        }
    }

    enum class ExperimentationTier(
        private val displayName: String,
        overInclusiveSlotRange: IntRange, // Filtered 'later' to remove side spaces
        private val sideSpace: Int = 1,
    ) {
        NONE("", 0..0, sideSpace = 0),
        BEGINNER("Beginner", 18..35),
        HIGH("High", 10..43, sideSpace = 2),
        GRAND("Grand", 10..43, sideSpace = 2),
        SUPREME("Supreme", 9..44),
        TRANSCENDENT("Transcendent", 9..44),
        METAPHYSICAL("Metaphysical", 9..44),
        ;

        val slotRange = overInclusiveSlotRange.filter {
            (it % 9) !in when (sideSpace) {
                1 -> listOf(0, 8)
                2 -> listOf(0, 1, 7, 8)
                else -> emptyList()
            }
        }

        override fun toString() = displayName

        companion object {
            fun byNameOrNull(name: String): ExperimentationTier? = entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) }
        }
    }

    var currentExperimentType: ExperimentationTaskType? = null
        private set
    var currentExperimentTier: ExperimentationTier? = null
        private set

    val inTable get() = InventoryData.openInventoryName?.removeColor()?.let { inventoriesPattern.matches(it) } == true
    val isActive get() = currentExperimentTier != null
    val inChronomatron get() = currentExperimentType == ExperimentationTaskType.CHRONOMATRON
    val inUltrasequencer get() = currentExperimentType == ExperimentationTaskType.ULTRASEQUENCER
    val inAddon get() = inChronomatron || inUltrasequencer
    val inSuperpairs get() = inTable && isActive && currentExperimentType == ExperimentationTaskType.SUPERPAIRS

    private fun reset() {
        currentExperimentType = null
        currentExperimentTier = null
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) = reset()

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onInventoryOpen(event: InventoryOpenEvent) = tryUpdateCurrentActivity(event)

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = tryUpdateCurrentActivity(event)

    private fun tryUpdateCurrentActivity(event: InventoryEvent) {
        if (!inTable) return
        val name = event.cleanInventoryName
        if (name == "Experimentation Table") {
            reset()
            return
        }
        val match = currentTypeAndTierPattern.matchEntire(name) ?: return
        val type = ExperimentationTaskType.fromStringOrNull(match.groups["type"]!!.value) ?: return
        val tier = ExperimentationTier.byNameOrNull(match.groups["tier"]!!.value) ?: return
        if (type == currentExperimentType && tier == currentExperimentTier) return
        currentExperimentType = type
        currentExperimentTier = tier
        ExperimentsTaskStarted.notifyStarted()
    }
}

/** Listeners of "a new experiment started" (SkyHanni's TableTaskStartedEvent). */
object ExperimentsTaskStarted {
    private val listeners = mutableListOf<() -> Unit>()

    fun listen(block: () -> Unit) {
        listeners += block
    }

    fun notifyStarted() = listeners.forEach { it() }
}
