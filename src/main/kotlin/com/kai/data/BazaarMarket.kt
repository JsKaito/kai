package com.kai.data

import com.google.gson.JsonArray
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.module.KaiModule
import com.kai.utils.ApiUtils
import com.kai.utils.SkyBlockUtils
import net.minecraft.client.Minecraft
import java.util.concurrent.Executors

/**
 * The bazaar order books, shared by every bazaar feature (order status, Orders HUD, order book in the price sign,
 * Flip Helper, order protection, alerts...), like BtrBz's BazaarData: one download for all of them.
 *
 * Hypixel's bazaar endpoint (no key needed) gives, for each product, the 30 best buy orders and sell offers and the
 * weekly moved amounts. It is downloaded only while something needs it ([need], or [keepFresh] for features that
 * watch the market all the time), at most every few seconds; listeners run on the game thread after each update.
 */
@KaiModule
object BazaarMarket {
    private const val URL = "https://api.hypixel.net/v2/skyblock/bazaar"

    /** Something asked for data less than this long ago: keep downloading. */
    private const val DEMAND_MILLIS = 45_000L

    /** One price level of an order book: [orders] orders together offering [amount] items at [price] each. */
    class Level(val price: Double, val amount: Long, val orders: Int)

    class Product(
        val id: String,
        /** Buy orders, best (highest) first. Instant sells fill them. */
        val buyOrders: List<Level>,
        /** Sell offers, best (lowest) first. Instant buys fill them. */
        val sellOffers: List<Level>,
        /** Items bought instantly in the last week (they filled sell offers). */
        val instantBoughtWeek: Long,
        /** Items sold instantly in the last week (they filled buy orders). */
        val instantSoldWeek: Long,
    ) {
        val bestBuyOrder: Double? get() = buyOrders.firstOrNull()?.price
        val bestSellOffer: Double? get() = sellOffers.firstOrNull()?.price
    }

    @Volatile
    var products: Map<String, Product> = emptyMap()
        private set

    /** When the data was downloaded (0 = never). */
    @Volatile
    var fetchedAt = 0L
        private set

    private val listeners = mutableListOf<() -> Unit>()
    private val keepFreshChecks = mutableListOf<() -> Boolean>()
    private var lastDemand = 0L

    @Volatile
    private var fetching = false
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Kai-BazaarMarket").apply { isDaemon = true } }

    private val interval: Long get() = 20_000L

    /**
     * When Hypixel made the data we have ("lastUpdated"), and when to ask next. Like BtrBz, the next request is timed
     * just after Hypixel's next update (about every 20 seconds), and while the answer is still the old data it asks
     * again soon, so the order book is never much older than Hypixel's own.
     */
    private var sourceTime = 0L
    private var nextFetchAt = 0L
    private var unchangedTries = 0

    fun product(id: String): Product? = products[id]

    /** Called after every update, on the game thread. */
    fun onUpdate(listener: () -> Unit) {
        listeners += listener
    }

    /** A feature that needs the data whenever [check] is true (tracked orders, alerts). */
    fun keepFresh(check: () -> Boolean) {
        keepFreshChecks += check
    }

    /** Asks for data for the next ~45 seconds (an open bazaar menu, a price sign...). */
    fun need() {
        lastDemand = System.currentTimeMillis()
        if (fetchedAt == 0L) fetch()
    }

    /** Asks for data now if what we have is older than [maxAgeMillis] (a price sign just opened). */
    fun needFresh(maxAgeMillis: Long = 10_000) {
        lastDemand = System.currentTimeMillis()
        if (System.currentTimeMillis() - fetchedAt > maxAgeMillis) fetch()
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (!SkyBlockUtils.inSkyBlock) return
        val now = System.currentTimeMillis()
        val wanted = now - lastDemand < DEMAND_MILLIS || keepFreshChecks.any { it() }
        if (wanted && now >= nextFetchAt) fetch()
    }

    /** Checks every tick (not only every second) whether a timed request is due, for quick retries. */
    @HandleEvent
    fun onTick(event: com.kai.events.minecraft.TickEvent) {
        if (!SkyBlockUtils.inSkyBlock || nextFetchAt == 0L || fetching) return
        val now = System.currentTimeMillis()
        if (now < nextFetchAt) return
        if (now - lastDemand < DEMAND_MILLIS || keepFreshChecks.any { it() }) fetch()
    }

    private fun fetch() {
        if (fetching) return
        fetching = true
        // Until the answer says better (a failed request waits the usual time)
        nextFetchAt = System.currentTimeMillis() + interval
        worker.execute {
            try {
                val root = ApiUtils.getJson(URL)?.asJsonObject
                val json = root?.getAsJsonObject("products")
                if (json == null) {
                    nextFetchAt = System.currentTimeMillis() + interval
                    return@execute
                }
                val updated = root.get("lastUpdated")?.asLong ?: 0L
                val now = System.currentTimeMillis()
                if (updated in 1..sourceTime) {
                    // Still the data we have: ask again soon (0.5, 1, 2, 4 s)
                    nextFetchAt = now + (500L shl unchangedTries.coerceAtMost(3))
                    unchangedTries++
                    // What we have is still the newest there is
                    fetchedAt = now
                    return@execute
                }
                unchangedTries = 0
                if (updated > 0) sourceTime = updated
                // Just after Hypixel's next update
                nextFetchAt = if (updated > 0) (updated + interval + 600).coerceIn(now + 2_000, now + interval) else now + interval
                val parsed = HashMap<String, Product>(json.size() * 2)
                for ((id, element) in json.entrySet()) {
                    val product = element.asJsonObject
                    val status = product.getAsJsonObject("quick_status")
                    parsed[id] = Product(
                        id,
                        // Hypixel names the lists by the instant action: sell_summary = what instant sells hit
                        levels(product.getAsJsonArray("sell_summary")),
                        levels(product.getAsJsonArray("buy_summary")),
                        status?.get("buyMovingWeek")?.asLong ?: 0,
                        status?.get("sellMovingWeek")?.asLong ?: 0,
                    )
                }
                products = parsed
                fetchedAt = System.currentTimeMillis()
                Minecraft.getInstance().execute { listeners.forEach { runCatching(it).onFailure { e -> Kai.logger.warn("Bazaar listener failed", e) } } }
            } finally {
                fetching = false
            }
        }
    }

    private fun levels(array: JsonArray?): List<Level> = array?.mapNotNull { element ->
        val level = element.asJsonObject
        val price = level.get("pricePerUnit")?.asDouble ?: return@mapNotNull null
        Level(price, level.get("amount")?.asLong ?: 0, level.get("orders")?.asInt ?: 0)
    }.orEmpty()

    // ---- Estimates

    /** Items moved per hour on the side that fills an order: instant sells fill buy orders, instant buys sell offers. */
    fun hourlyFillRate(product: Product, buyOrder: Boolean): Double =
        (if (buyOrder) product.instantSoldWeek else product.instantBoughtWeek) / 168.0

    /** Minutes until [items] more items are filled on that side, or null when nothing moves. */
    fun fillMinutes(product: Product, buyOrder: Boolean, items: Long): Double? {
        if (items <= 0) return 0.0
        val rate = hourlyFillRate(product, buyOrder)
        return if (rate > 0) items / (rate / 60.0) else null
    }

    fun formatMinutes(minutes: Double): String {
        val total = minutes.toLong()
        return when {
            total < 1 -> "<1m"
            total < 60 -> "${total}m"
            total < 1440 -> "${total / 60}h ${total % 60}m"
            else -> "${total / 1440}d ${(total % 1440) / 60}h"
        }
    }
}
