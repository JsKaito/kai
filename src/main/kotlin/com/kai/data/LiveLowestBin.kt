package com.kai.data

import com.google.gson.JsonObject
import com.kai.Kai
import com.kai.features.trading.AuctionUndercut
import com.kai.utils.ApiUtils
import net.minecraft.client.Minecraft
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The lowest BIN of an item right now, from Hypixel's official auctions API only: every page asked at the same moment,
 * minus the auctions that ended in the last minute (sold BINs stay in the pages until Hypixel's next refresh). Your own
 * auctions don't count. Blocking.
 */
object LiveLowestBin {
    private const val PAGE_URL = "https://api.hypixel.net/v2/skyblock/auctions?page=%d"
    private const val ENDED_URL = "https://api.hypixel.net/v2/skyblock/auctions_ended"

    private val pool = Executors.newFixedThreadPool(12) { Thread(it, "Kai-LiveLowestBin").apply { isDaemon = true } }

    /** One BIN for sale: its auction id and the price of one item. */
    private class Listing(val uuid: String, val unitPrice: Double)

    /** The matching BINs of Hypixel's pages, and when Hypixel made those pages. */
    private class Snapshot(val listings: List<Listing>, val updatedAt: Long)

    /** The lowest BIN for [count] of [item]: its price, 0 when nobody sells it, null when Hypixel didn't answer. */
    fun find(item: AuctionUndercut.Auction, count: Int): Long? {
        val me = Minecraft.getInstance().user.profileId.toString().replace("-", "")
        val ended = pool.submit(Callable { endedIds() })
        val hypixel = hypixel(item, me) ?: return null
        val gone = runCatching { ended.get(20, TimeUnit.SECONDS) }.getOrNull().orEmpty()
        val best = hypixel.listings.filter { it.uuid !in gone }.minByOrNull { it.unitPrice } ?: return 0
        return Math.round(best.unitPrice * count)
    }

    private fun sameTier(item: AuctionUndercut.Auction, tier: String?): Boolean =
        item.tier.isEmpty() || tier == null || tier == item.tier.replace(' ', '_')

    private fun endedIds(): Set<String> {
        val ended = ApiUtils.getJson(ENDED_URL)?.asJsonObject?.getAsJsonArray("auctions") ?: return emptySet()
        return ended.mapNotNull { it.asJsonObject.get("auction_id")?.asString?.replace("-", "") }.toSet()
    }

    /** Every page of the official API at once; null when it could not be read. */
    private fun hypixel(item: AuctionUndercut.Auction, me: String): Snapshot? {
        val search = searchName(item)?.lowercase() ?: return null
        val first = ApiUtils.getJson(PAGE_URL.format(0))?.asJsonObject ?: return null
        val pages = first.get("totalPages")?.asInt ?: 1
        val rest = (1 until pages).map { page -> pool.submit(Callable { ApiUtils.getJson(PAGE_URL.format(page))?.asJsonObject }) }
        val result = mutableListOf<Listing>()
        result += listings(first, item, search, me)
        for (future in rest) {
            val page = runCatching { future.get(20, TimeUnit.SECONDS) }.getOrNull() ?: continue
            result += listings(page, item, search, me)
        }
        return Snapshot(result, first.get("lastUpdated")?.asLong ?: 0L)
    }

    /** The name the item has in the auctions (pets: "Golden Dragon"), to skip the others before reading their data. */
    private fun searchName(item: AuctionUndercut.Auction): String? =
        if (item.tag.startsWith("PET_")) {
            item.tag.removePrefix("PET_").split('_').joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) }
        } else {
            ItemPriceApi.nameOfId(item.tag)?.replace(Regex("§."), "")?.trim()
        }

    private fun listings(page: JsonObject, item: AuctionUndercut.Auction, search: String, me: String): List<Listing> {
        val auctions = page.getAsJsonArray("auctions") ?: return emptyList()
        val now = System.currentTimeMillis()
        val result = mutableListOf<Listing>()
        for (entry in auctions) {
            val auction = entry.asJsonObject
            if (auction.get("bin")?.asBoolean != true || auction.get("claimed")?.asBoolean == true) continue
            if ((auction.get("end")?.asLong ?: 0) < now) continue
            if (auction.get("auctioneer")?.asString == me) continue
            val name = auction.get("item_name")?.asString ?: continue
            if (!name.lowercase().contains(search)) continue
            if (!sameTier(item, auction.get("tier")?.asString)) continue
            val count = matchingCount(auction.get("item_bytes")?.asString ?: continue, item) ?: continue
            val price = auction.get("starting_bid")?.asDouble ?: continue
            result += Listing(auction.get("uuid")?.asString?.replace("-", "") ?: "", price / count)
        }
        return result
    }

    /** How many items the auction has, when its item is really [item] (read from its data); null otherwise. */
    private fun matchingCount(bytes: String, item: AuctionUndercut.Auction): Int? = try {
        val root = NbtIo.readCompressed(ByteArrayInputStream(Base64.getDecoder().decode(bytes)), NbtAccounter.unlimitedHeap())
        val stack = root.getListOrEmpty("i").getCompoundOrEmpty(0)
        val extra = stack.getCompoundOrEmpty("tag").getCompoundOrEmpty("ExtraAttributes")
        val id = extra.getStringOr("id", "")
        val same = if (item.tag.startsWith("PET_")) {
            id == "PET" && extra.getStringOr("petInfo", "").contains("\"type\":\"${item.tag.removePrefix("PET_")}\"")
        } else {
            id == item.tag
        }
        if (same) stack.getByteOr("Count", 1.toByte()).toInt().coerceAtLeast(1) else null
    } catch (e: Exception) {
        Kai.logger.debug("Could not read an auction's item", e)
        null
    }
}
