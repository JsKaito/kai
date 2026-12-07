package com.kai.data

import com.google.gson.annotations.Expose
import com.google.gson.annotations.SerializedName
import com.kai.api.event.HandleEvent
import com.kai.data.repo.RepoManager
import com.kai.events.RepositoryReloadEvent
import com.kai.module.KaiModule

/** The Fame Ranks of the Community Shop and the bits multiplier of each, from constants/FameRank.json. */
@KaiModule
object FameRanks {
    class Json {
        @Expose
        @SerializedName("fame_rank")
        val fameRank: Map<String, Entry> = emptyMap()

        class Entry {
            @Expose
            val name: String = ""

            @Expose
            @SerializedName("fame_required")
            val fameRequired: Int = 0

            @Expose
            @SerializedName("bits_multiplier")
            val bitsMultiplier: Double = 1.0

            @Expose
            val votes: Int = 0
        }
    }

    data class FameRank(val name: String, val fameRequired: Int, val bitsMultiplier: Double, val votes: Int, val internalName: String)

    var fameRanksMap: Map<String, FameRank> = load()
        private set

    private fun load(): Map<String, FameRank> =
        RepoManager.getConstant<Json>("FameRank")?.fameRank.orEmpty().map { (internalName, rank) ->
            FameRank(rank.name, rank.fameRequired, rank.bitsMultiplier, rank.votes, internalName)
        }.associateBy(FameRank::internalName)

    fun getByName(name: String) = fameRanksMap.values.find { it.name.equals(name, true) }

    fun getByInternalName(internalName: String) = fameRanksMap[internalName]

    @HandleEvent
    fun onRepoReload(event: RepositoryReloadEvent) {
        fameRanksMap = load()
    }
}
