package com.kai.events.skyblock

import com.kai.api.event.KaiEvent

/**
 * Posted when the player gains items, either in the inventory or in the sacks.
 * [id] is the item id in the NEU format SkyHanni uses (like "TARANTULA_WEB" or "BITE_RUNE;1"),
 * [name] the display name with § color codes.
 */
class ItemAddEvent(val id: String, val name: String, val amount: Int, val source: Source) : KaiEvent() {
    enum class Source {
        INVENTORY,
        SACKS,
    }
}
