package com.kai.events.skyblock

import com.kai.api.event.KaiEvent

enum class PurseChangeCause {
    GAIN_MOB_KILL,
    GAIN_UNKNOWN,
    LOSE_SLAYER_QUEST_STARTED,
    LOSE_UNKNOWN,
}

/**
 * Posted when the purse (coins on the scoreboard) changes. [coins] is the difference, negative when coins
 * were spent.
 */
class PurseChangeEvent(val coins: Double, val purse: Double, val cause: PurseChangeCause) : KaiEvent()
