package com.kai.events.minecraft

import com.kai.api.event.KaiEvent

/** Posted for every sound the game is about to play. [soundName] is the sound id without namespace, like "entity.player.levelup". */
class PlaySoundEvent(val soundName: String, val pitch: Float, val volume: Float) : KaiEvent()
