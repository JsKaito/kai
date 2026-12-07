package com.kai.events.skyblock

import com.kai.api.event.KaiEvent

/**
 * Posted when a slayer quest is completed ("SLAYER QUEST COMPLETE!"). [slayerType] is the scoreboard name,
 * like "Tarantula Broodfather IV".
 */
class SlayerQuestCompleteEvent(val slayerType: String) : KaiEvent()
