package com.kai.data

import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.minecraft.ScoreboardUpdateEvent
import com.kai.events.skyblock.BitsUpdateEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import net.minecraft.world.item.ItemStack
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Bits, ported from SkyHanni's BitsApi: the bits in the purse (from the scoreboard and the Community Shop), the bits
 * available to claim from the Booster Cookie (SkyBlock Menu and the cookie menu), the Fame Rank and the cookie buff time.
 *
 * Every bit gained that is not a cookie claim lowers the available bits, because they were already counted in them.
 */
@KaiModule
object BitsApi {
    private val profileStorage get() = ProfileStorageData.profileSpecific?.bits
    private val playerStorage get() = ProfileStorageData.playerSpecific

    var bits: Int
        get() = profileStorage?.bits ?: 0
        private set(value) {
            profileStorage?.bits = value
        }

    var bitsAvailable: Int
        get() = profileStorage?.bitsAvailable ?: 0
        private set(value) {
            profileStorage?.bitsAvailable = value
        }

    var fameRank: FameRanks.FameRank?
        get() = playerStorage?.fameRank?.let(FameRanks::getByInternalName)
        private set(value) {
            if (value != null) playerStorage?.fameRank = value.internalName
        }

    /** When the Booster Cookie buff ends, or null when unknown. */
    var cookieBuffTime: SimpleTimeMark?
        get() = profileStorage?.boosterCookieExpiryTime?.takeIf { it != 0L }?.let { SimpleTimeMark(it) }
        private set(value) {
            profileStorage?.boosterCookieExpiryTime = value?.toMillis() ?: 0
        }

    private const val DEFAULT_COOKIE_BITS = 4800

    // Scoreboard
    private val bitsScoreboardPattern = Regex("""^Bits: (?<amount>[\d,.]+).*$""")

    // Chat
    private val bitsFromFameRankUpChatPattern =
        Regex("""You gained (?<amount>[\d,]+) Bits Available compounded from all your previously eaten cookies.*""")
    private val fameRankUpPattern = Regex("""\s*FAME RANK UP (?<rank>.+)""")
    private val boosterCookieAte = Regex("""You consumed a Booster Cookie!.*""")

    // Menus
    private val bitsAvailableMenuPattern = Regex("""\s*Bits Available: (?<toClaim>[\d,]+).*""")
    private val bitsPurseMenuPattern = Regex("""Bits Purse: (?<amount>[\d,.]+).*""")
    private val fameRankSBMenuPattern = Regex("""Your rank: (?<rank>.+)""")
    private val fameRankCommunityShopPattern = Regex("""Fame Rank: (?<rank>.+)""")
    private val cookieDurationPattern = Regex("""\s*Duration: (?<time>.+)""")
    private val noCookieActivePattern = Regex("""\s*Status: Not active!.*""")
    private val noCookieActiveCookieMenuPattern = Regex("""You do not currently have a|Booster Cookie active!""")
    private val museumMilestonePattern = Regex("""Milestone: (?<milestone>\d+)/\d+""")

    private val skyblockMenuName = "SkyBlock Menu"
    private val fameRankGuiNamePattern = Regex("""Community Shop|Booster Cookie""")
    private val fameRankGuiStackPattern = Regex("""Community Shop|Fame Rank""")
    private val museumGuiNamePattern = Regex("""Your Museum""")

    private fun cleanName(stack: ItemStack) = stack.hoverName.string.trim()

    private fun parseInt(text: String) = text.replace(",", "").substringBefore('.').toIntOrNull()

    @HandleEvent
    fun onScoreboardChange(event: ScoreboardUpdateEvent) {
        if (!isEnabled()) return
        for (line in event.added) {
            val message = line.replace(Regex("§."), "").trim()
            val match = bitsScoreboardPattern.matchEntire(message) ?: continue
            updateBits(parseInt(match.groups["amount"]!!.value) ?: continue)
        }
    }

    private fun updateBits(amount: Int, modifyAvailable: Boolean = true) {
        val diff = amount - bits
        if (diff == 0) return
        if (diff > 0) {
            if (modifyAvailable) bitsAvailable -= diff
            bits = amount
        } else {
            bits = amount
        }
        BitsUpdateEvent(bits, bitsAvailable, diff).post()
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!isEnabled()) return
        val message = event.cleanMessage.trim()

        bitsFromFameRankUpChatPattern.matchEntire(message)?.let {
            bitsAvailable += parseInt(it.groups["amount"]!!.value) ?: return
            return
        }
        fameRankUpPattern.matchEntire(message)?.let {
            FameRanks.getByName(it.groups["rank"]!!.value.trim())?.let { rank -> fameRank = rank }
            return
        }
        if (boosterCookieAte.matches(message)) {
            bitsAvailable += bitsPerCookie()
            cookieBuffTime = (cookieBuffTime ?: SimpleTimeMark.now()) + 4.days
        }
    }

    fun bitsPerCookie(): Int = (DEFAULT_COOKIE_BITS * bitsMultiplier()).toInt()

    fun bitsMultiplier(): Double {
        val museumBonus = profileStorage?.museumMilestone?.let { 1 + it * 0.01 } ?: 1.0 // Adds 1% per level
        return museumBonus * (fameRank?.bitsMultiplier ?: 1.0)
    }

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) = readMenu(event)

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = readMenu(event)

    private fun readMenu(event: InventoryEvent) {
        if (!isEnabled()) return
        val stacks = event.items.values
        val name = event.cleanInventoryName
        when {
            name == skyblockMenuName -> handleSkyBlockMenu(stacks)
            fameRankGuiNamePattern.matches(name) -> handleFameRankGui(stacks)
            museumGuiNamePattern.matches(name) -> handleMuseumGui(stacks)
        }
    }

    private fun handleSkyBlockMenu(stacks: Collection<ItemStack>) {
        val cookieStack = stacks.lastOrNull { cleanName(it) == "Booster Cookie" }

        // Without the cookie in the menu, the player has no bits to claim
        if (cookieStack == null) {
            bitsAvailable = 0
            cookieBuffTime = SimpleTimeMark.farPast()
            return
        }

        val lore = cookieStack.getCleanLore()
        lore.firstNotNullOfOrNull { bitsAvailableMenuPattern.matchEntire(it) }?.let {
            val amount = parseInt(it.groups["toClaim"]!!.value) ?: return@let
            if (bitsAvailable != amount) bitsAvailable = amount
        }
        lore.firstNotNullOfOrNull { cookieDurationPattern.matchEntire(it) }?.let {
            cookieBuffTime = SimpleTimeMark.now() + parseDuration(it.groups["time"]!!.value)
        }
        if (lore.any { noCookieActivePattern.matches(it) }) {
            val cookieTime = cookieBuffTime
            if (cookieTime == null || cookieTime.isInFuture()) cookieBuffTime = SimpleTimeMark.farPast()
        }
    }

    private fun handleFameRankGui(stacks: Collection<ItemStack>) {
        processFameRankStacks(stacks)
        processBitsStacks(stacks)
        processCookieStacks(stacks)
    }

    private fun processFameRankStacks(stacks: Collection<ItemStack>) {
        val stack = stacks.firstOrNull { fameRankGuiStackPattern.matches(cleanName(it)) } ?: return
        for (line in stack.getCleanLore()) {
            val rank = (fameRankCommunityShopPattern.matchEntire(line) ?: fameRankSBMenuPattern.matchEntire(line))
                ?.groups?.get("rank")?.value ?: continue
            FameRanks.getByName(rank.trim())?.let { fameRank = it }
            return
        }
    }

    private fun processBitsStacks(stacks: Collection<ItemStack>) {
        val stack = stacks.firstOrNull { cleanName(it) == "Bits" } ?: return
        var foundAvailable = false
        var foundBits = false
        for (line in stack.getCleanLore()) {
            if (!foundBits) bitsPurseMenuPattern.matchEntire(line)?.let {
                foundBits = true
                updateBits(parseInt(it.groups["amount"]!!.value) ?: return@let, modifyAvailable = false)
            }
            if (!foundAvailable) bitsAvailableMenuPattern.matchEntire(line)?.let {
                foundAvailable = true
                val amount = parseInt(it.groups["toClaim"]!!.value) ?: return@let
                if (amount != bitsAvailable) bitsAvailable = amount
            }
            if (foundBits && foundAvailable) break
        }
    }

    private fun processCookieStacks(stacks: Collection<ItemStack>) {
        val stack = stacks.firstOrNull { cleanName(it) == "Booster Cookie" } ?: return
        val lore = stack.getCleanLore()
        for ((index, line) in lore.withIndex()) {
            cookieDurationPattern.matchEntire(line)?.let {
                cookieBuffTime = SimpleTimeMark.now() + parseDuration(it.groups["time"]!!.value)
                return
            }
            if (noCookieActiveCookieMenuPattern.containsMatchIn(line)) {
                val next = lore.getOrNull(index + 1)
                if (next != null && noCookieActiveCookieMenuPattern.containsMatchIn(next)) cookieBuffTime = SimpleTimeMark.farPast()
                return
            }
        }
    }

    private fun handleMuseumGui(stacks: Collection<ItemStack>) {
        val stack = stacks.firstOrNull { cleanName(it) == "Museum Rewards" } ?: return
        stack.getCleanLore().firstNotNullOfOrNull { museumMilestonePattern.find(it) }?.let {
            profileStorage?.museumMilestone = it.groups["milestone"]!!.value.toIntOrNull()
        }
    }

    /** "140d 8h 35m 36s" */
    private fun parseDuration(text: String): Duration {
        fun part(unit: Char) = Regex("""(\d+)$unit""").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return part('d').days + part('h').hours + part('m').minutes + part('s').seconds
    }

    fun isEnabled() = SkyBlockUtils.inSkyBlock && profileStorage != null
}
