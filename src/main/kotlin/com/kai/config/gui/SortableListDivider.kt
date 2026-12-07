package com.kai.config.gui

/**
 * Implement on the enum of a sortable list (@ConfigEditorDraggableList) to split the list into two zones.
 * The entry whose [isDivider] is true separates them: entries above it are in the first zone, entries below it
 * in the second. The config screen shows the divider as the header of the second zone; it cannot be dragged or
 * thrown away.
 */
interface SortableListDivider {
    val isDivider: Boolean

    /** Header shown above the first zone, and the name of the second zone (the divider's header). */
    val firstZoneName: String
    val secondZoneName: String
}
