package com.kai.events

import com.kai.api.event.KaiEvent
import com.kai.data.repo.RepoManager
import java.nio.file.Path

/**
 * Posted after the repository was loaded. Read JSON data with [getConstant], for example
 * `event.getConstant("Items", ItemsJson::class.java)` reads constants/Items.json from the repository,
 * or the copy bundled in the mod if the repository does not have it.
 */
class RepositoryReloadEvent(val repoLocation: Path) : KaiEvent() {
    fun <T> getConstant(name: String, type: Class<T>): T? = RepoManager.getConstant(name, type)

    inline fun <reified T> getConstant(name: String): T? = getConstant(name, T::class.java)
}
