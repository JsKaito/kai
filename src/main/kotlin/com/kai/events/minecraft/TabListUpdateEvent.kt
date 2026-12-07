package com.kai.events.minecraft

import com.kai.api.event.KaiEvent

/**
 * Posted when the tab list changes. Lines keep their § color codes, in the order they are shown.
 */
class TabListUpdateEvent(val lines: List<String>) : KaiEvent()
