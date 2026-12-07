package com.kai.data

import com.kai.utils.ApiUtils
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Average prices of the last 5 days, from Coflnet's hourly price history (the last week of every item):
 * - auction items: the average sale price, weighted by how many sold each hour
 * - bazaar products: the average instant-buy price (sell offers) and instant-sell price (buy orders)
 *
 * Asked for one item at a time, only when its tooltip is shown, on a background thread. Results are kept for 30 minutes
 * (as long as Coflnet caches them); failures are not retried for 5 minutes. At most one request every 400 ms, well
 * below Coflnet's limit.
 */
object PriceHistory {
    private const val AUCTION_URL = "https://sky.coflnet.com/api/item/price/%s/history/week"
    private const val BAZAAR_URL = "https://sky.coflnet.com/api/bazaar/%s/history/week"
    private const val DAYS = 5L
    private const val KEEP_MS = 30 * 60 * 1000L
    private const val RETRY_MS = 5 * 60 * 1000L
    private const val REQUEST_GAP_MS = 400L

    /** [buy] = average price to buy instantly (sell offers), [sell] = to sell instantly (buy orders). Auctions: [sell] only. */
    class Average(val buy: Double?, val sell: Double?, val time: Long, val days: Double = 0.0) {
        val empty: Boolean get() = buy == null && sell == null
    }

    private val cache = ConcurrentHashMap<String, Average>()
    private val pending = ConcurrentHashMap.newKeySet<String>()

    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Kai-PriceHistory").apply { isDaemon = true }
    }

    /** The 5-day average of an auction item ([Average.sell]), or null while it loads. */
    fun auction(id: String): Average? = get("AH:$id") { loadAuction(id) }

    /** The 5-day averages of a bazaar product (its bazaar id), or null while they load. */
    fun bazaar(bazaarId: String): Average? = get("BZ:$bazaarId") { loadBazaar(bazaarId) }

    private fun get(key: String, load: () -> Average): Average? {
        val now = System.currentTimeMillis()
        val cached = cache[key]
        val fresh = cached != null && now - cached.time < (if (cached.empty) RETRY_MS else KEEP_MS)
        if (!fresh && pending.add(key)) {
            worker.execute {
                try {
                    cache[key] = load()
                    TimeUnit.MILLISECONDS.sleep(REQUEST_GAP_MS)
                } finally {
                    pending.remove(key)
                }
            }
        }
        return cached
    }

    private fun since(): LocalDateTime = LocalDateTime.now(ZoneOffset.UTC).minusDays(DAYS)

    private fun loadAuction(id: String): Average {
        val now = System.currentTimeMillis()
        val hours = ApiUtils.getJson(AUCTION_URL.format(id))?.takeIf { it.isJsonArray }?.asJsonArray
            ?: return Average(null, null, now)
        val from = since()
        var total = 0.0
        var sold = 0.0
        var earliest: LocalDateTime? = null
        for (entry in hours) {
            val hour = entry.asJsonObject
            if (!after(hour.get("time")?.asString, from)) continue
            val at = parse(hour.get("time")?.asString)
            if (at != null && (earliest == null || at.isBefore(earliest))) earliest = at
            val volume = hour.get("volume")?.asDouble ?: continue
            val avg = hour.get("avg")?.asDouble ?: continue
            if (volume <= 0 || avg <= 0) continue
            total += avg * volume
            sold += volume
        }
        return Average(null, if (sold > 0) total / sold else null, now, daysSince(earliest))
    }

    private fun loadBazaar(bazaarId: String): Average {
        val now = System.currentTimeMillis()
        val points = ApiUtils.getJson(BAZAAR_URL.format(bazaarId))?.takeIf { it.isJsonArray }?.asJsonArray
            ?: return Average(null, null, now)
        val from = since()
        val buys = mutableListOf<Double>()
        val sells = mutableListOf<Double>()
        var earliest: LocalDateTime? = null
        for (entry in points) {
            val point = entry.asJsonObject
            if (!after(point.get("timestamp")?.asString, from)) continue
            val at = parse(point.get("timestamp")?.asString)
            if (at != null && (earliest == null || at.isBefore(earliest))) earliest = at
            point.get("buy")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it > 0 }?.let(buys::add)
            point.get("sell")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it > 0 }?.let(sells::add)
        }
        return Average(buys.takeIf { it.isNotEmpty() }?.average(), sells.takeIf { it.isNotEmpty() }?.average(), now, daysSince(earliest))
    }

    private fun parse(time: String?): LocalDateTime? = try {
        time?.let { LocalDateTime.parse(it.removeSuffix("Z").substringBefore('+')) }
    } catch (_: Exception) {
        null
    }

    private fun after(time: String?, from: LocalDateTime): Boolean = parse(time)?.isAfter(from) == true

    /** How many days of data, from the oldest point used until now (hourly points: up to an hour more). */
    private fun daysSince(earliest: LocalDateTime?): Double =
        earliest?.let { java.time.Duration.between(it, LocalDateTime.now(ZoneOffset.UTC)).toMinutes() / 1440.0 } ?: 0.0
}
