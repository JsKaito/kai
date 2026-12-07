package com.kai.config.core

/**
 * On a String option with @ConfigOption: the config screen shows the icon and opens a picker of items, heads, NPCs
 * and mobs to click one ([com.kai.ui.IconPickerScreen]). The saved value is the id of the picked icon.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FIELD)
annotation class IconPicker
