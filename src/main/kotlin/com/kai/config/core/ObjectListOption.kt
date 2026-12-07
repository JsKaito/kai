package com.kai.config.core

/**
 * A list the user fills in the config screen: "+ Add" creates an entry, each entry is a card with its own options
 * (the @ConfigOption fields of the entry class) and an ✕ to delete it. Put it on a `MutableList<Entry>` field whose
 * entry class has a no-argument constructor. Not a MoulConfig editor: only the mod's config screen shows it.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FIELD)
annotation class ObjectListOption(
    val name: String,
    val desc: String = "",
    val addText: String = "Add",
    /** False for a list the user can not add to. */
    val canAdd: Boolean = true,
)

/** An entry of an [ObjectListOption] list: [title] names its card. */
interface ObjectListEntry {
    /** Whether the card has an on/off toggle next to its ✕, and its state. */
    val hasToggle: Boolean get() = false
    var toggled: Boolean
        get() = true
        set(_) {}

    fun title(): String

    /** Small text after the title, "" for none. */
    fun subtitle(): String = ""

    /** False for an entry the user can not delete (no ✕). */
    val canDelete: Boolean get() = true

    /** Called when the user adds this entry with the add button, not when it is loaded from the file. */
    fun onCreated() {}
}
