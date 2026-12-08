package com.kai.config.core

/**
 * Data of the user kept in the config (bookmarks, histories, saved amounts, shortcuts, aliases...), not a setting:
 * presets never save it and loading a preset never touches it.
 */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class NotInPresets
