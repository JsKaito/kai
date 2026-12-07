package com.kai.events.skyblock

import com.kai.api.event.KaiEvent

/**
 * Posted when the current SkyBlock profile is detected or changes. [profileName] is lowercase.
 */
class ProfileJoinEvent(val profileName: String) : KaiEvent()
