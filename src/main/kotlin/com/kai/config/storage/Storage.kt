package com.kai.config.storage

import com.google.gson.annotations.Expose
import com.kai.features.mining.VanguardCorpseTracker
import com.kai.features.slayer.SlayerProfitTracker
import com.kai.features.slayer.SlayerRngMeterProfit

/**
 * Data collected while playing, saved in storage.json. Use
 * [com.kai.data.ProfileStorageData.profileSpecific] or
 * [com.kai.data.ProfileStorageData.playerSpecific] instead of reading this directly.
 */
class Storage {
    /** Player UUID -> data of that Minecraft account. */
    @Expose
    val players: MutableMap<String, PlayerSpecificStorage> = mutableMapOf()
}

/** Data shared by all SkyBlock profiles of one Minecraft account. */
class PlayerSpecificStorage {
    @Expose
    var currentProfile: String? = null

    /** Internal name of the Fame Rank (NEW_PLAYER, SETTLER...), read from the Community Shop. */
    @Expose
    var fameRank: String? = null

    /** Profile name (lowercase) -> data of that SkyBlock profile. */
    @Expose
    val profiles: MutableMap<String, ProfileSpecificStorage> = mutableMapOf()

    /** The crafts planned with /crafthelper, with what was ticked. */
    @Expose
    var craftProjects: MutableList<com.kai.features.qol.CraftHelper.Project> = mutableListOf()
}

/**
 * Data of one SkyBlock profile. Add fields here for features that need to remember things per profile,
 * for example `@Expose var totalKills: Int = 0`.
 */
/** Bits of one profile: the ones in the purse, the ones waiting in the Booster Cookie, and when the cookie runs out. */
class BitsStorage {
    @Expose
    var bits: Int = 0

    @Expose
    var bitsAvailable: Int = 0

    /** Epoch millis when the Booster Cookie buff ends, 0 when unknown or none. */
    @Expose
    var boosterCookieExpiryTime: Long = 0

    /** Museum milestone level, +1% bits per level. */
    @Expose
    var museumMilestone: Int? = null
}

class ProfileSpecificStorage {
    @Expose
    val bits: BitsStorage = BitsStorage()

    /** Slayer profit tracker per slayer tier, keyed by the quest name, like "Tarantula Broodfather IV". */
    @Expose
    val slayerProfitTrackers: MutableMap<String, SlayerProfitTracker.Data> = mutableMapOf()

    /** Boss drops learned from the chat that the bundled list did not have yet: slayer name -> item ids. */
    @Expose
    val learnedSlayerDrops: MutableMap<String, MutableSet<String>> = mutableMapOf()

    /** What the slayer RNG Meter profit learned from playing: meter gain and spawn cost per slayer tier. */
    @Expose
    val slayerRngMeter: SlayerRngMeterProfit.Data = SlayerRngMeterProfit.Data()

    /** Items in the Forge and when they finish, for the chat message. */
    @Expose
    val forgeSlots: MutableMap<String, com.kai.features.mining.ForgeNotifier.Slot> = mutableMapOf()

    @Expose
    val ghostTracker: com.kai.features.mining.GhostTracker.Data = com.kai.features.mining.GhostTracker.Data()

    /** Corpse keys seen in each Ender Chest page, backpack and in the sacks, for the mineshaft info. */
    @Expose
    val corpseKeys: MutableMap<String, MutableMap<String, Int>> = mutableMapOf()

    @Expose
    val crystalNucleusTracker: com.kai.features.mining.CrystalNucleusTracker.Data = com.kai.features.mining.CrystalNucleusTracker.Data()

    /** The pet out, for features that depend on it. */
    @Expose
    var currentPet: com.kai.data.CurrentPet.Pet = com.kai.data.CurrentPet.Pet()

    /** HOTM Powder Buff and the attribute shards that add powder, for the real powder of chests. */
    @Expose
    val powderBonuses: com.kai.features.mining.ActualPowder.Data = com.kai.features.mining.ActualPowder.Data()

    /** Museum ids (items and armor sets) donated to the museum, learned from the museum menus. */
    @Expose
    val museumDonated: MutableSet<String> = mutableSetOf()

    /** Whether the museum menus were opened on this profile, so what is not donated is known. */
    @Expose
    var museumVisited: Boolean = false

    /** Your BIN auctions, for the undercut warnings. */
    @Expose
    val ownAuctions: MutableList<com.kai.features.trading.AuctionUndercut.Auction> = mutableListOf()

    /** Your bazaar orders, for the undercut warnings. */
    @Expose
    val bazaarOrders: MutableList<com.kai.features.trading.BazaarOrders.Order> = mutableListOf()

    /** Coins traded on the bazaar today (UTC), for the daily limit. */
    @Expose
    var bazaarDaily: com.kai.features.trading.BazaarDailyLimit.Data = com.kai.features.trading.BazaarDailyLimit.Data()

    /** Fast travel warp ("hub", "castle"...) -> whether it is unlocked, as learned by the warp menu. */
    @Expose
    val fastTravel: MutableMap<String, Boolean> = mutableMapOf()

    @Expose
    val fishingTrackers: MutableMap<String, com.kai.features.fishing.FishingProfitTracker.Data> = mutableMapOf()

    @Expose
    val experimentsProfitTracker: com.kai.features.experiments.ExperimentsProfitTracker.Data = com.kai.features.experiments.ExperimentsProfitTracker.Data()

    @Expose
    val dianaProfitTracker: com.kai.features.diana.DianaProfitTracker.Data = com.kai.features.diana.DianaProfitTracker.Data()

    /** The Diana tracker of the current mayor term, and the SkyBlock year of its election. */
    @Expose
    val dianaMayorTracker: com.kai.features.diana.DianaProfitTracker.Data = com.kai.features.diana.DianaProfitTracker.Data()

    @Expose
    var dianaMayorYear: Int = 0

    /**
     * Rare mobs and their main drops in the current mayor term, for !drops: "<ENTRY>_MOBS", "<ENTRY>_MOBS_LS",
     * "<ENTRY>_DROPS" and "<ENTRY>_DROPS_LS" (ShameTracker.Entry names; _LS is lootshare).
     */
    @Expose
    val dianaEventDrops: MutableMap<String, Int> = mutableMapOf()

    /** Mobs dug out in the current mayor term: "TOTAL" and each rare mob by name. */
    @Expose
    val dianaMayorMobs: MutableMap<String, Int> = mutableMapOf()

    /** Summaries of the finished Diana events, saved when the next one starts. */
    @Expose
    val dianaPastEvents: MutableList<com.kai.features.diana.DianaPastEvents.PastEvent> = mutableListOf()

    /** Commission goals read in the Commissions menu: "dwarven:Mithril Miner" -> 350. */
    @Expose
    val commissionGoals: MutableMap<String, Int> = mutableMapOf()

    /** Fastest kill time of each rare Diana mob in milliseconds, by mob name. */
    @Expose
    val rareMobBestMs: MutableMap<String, Long> = mutableMapOf()

    /** Shame Tracker: rare Diana mobs since their best drop, by ShameTracker.Entry name. */
    @Expose
    val shameOwn: MutableMap<String, Int> = mutableMapOf()

    @Expose
    val shameLootShare: MutableMap<String, Int> = mutableMapOf()

    /** Magic Find of the last drop message of each rare Diana drop, by ShameTracker.Entry name (for !chances). */
    @Expose
    val dianaLastMagicFind: MutableMap<String, Int> = mutableMapOf()

    /** Rarity of the Griffin pet out (GriffinPet.Rarity name), empty when none or unknown. */
    @Expose
    var dianaGriffinRarity: String = ""

    /** Own Diana mobs dug out:"TOTAL", "<MOB>" counts and "SINCE_<MOB>" (mobs since that rare mob). */
    @Expose
    val dianaMobCounts: MutableMap<String, Int> = mutableMapOf()

    /** When Ubik's Cube can be played again, in epoch millis (0: unknown). */
    @Expose
    var ubikReadyAt: Long = 0

    @Expose
    val vanguardCorpseTracker: VanguardCorpseTracker.Data = VanguardCorpseTracker.Data()

    /** Old name from when only Tarantula was tracked. Its data is moved into [slayerProfitTrackers] when read. */
    @Expose
    val tarantulaProfitTrackers: MutableMap<String, SlayerProfitTracker.Data> = mutableMapOf()
}
