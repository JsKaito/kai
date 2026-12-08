package com.kai.config.gui

import com.kai.Kai
import com.kai.utils.StringUtils.removeColor
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.Category
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorInfoText
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption
import com.kai.config.core.DisabledBy
import com.kai.config.core.ObjectListEntry
import com.kai.config.core.ObjectListOption
import java.lang.reflect.WildcardType
import java.util.IdentityHashMap
import java.lang.reflect.Field
import java.lang.reflect.ParameterizedType
import kotlin.math.roundToInt

/**
 * A config option read from the MoulConfig annotations of a config class, so config classes are written exactly
 * like in SkyHanni and shown in [ConfigScreen].
 */
sealed class OptionNode(
    private val rawName: String,
    private val staticDescription: String,
    protected val owner: Any,
    protected val javaField: Field,
) {
    constructor(option: ConfigOption, owner: Any, javaField: Field) : this(option.name, option.desc, owner, javaField)

    /** The name, in the language of the mod. */
    val name: String get() = com.kai.utils.Lang.tr(rawName)

    /** The text under the name. An info text whose field is a java.util.function.Supplier shows what it returns now. */
    open val description: String
        get() = com.kai.utils.Lang.tr(staticDescription)

    /** Stays the same every time the config screen is built: the class and field of the option. */
    val key: String get() = "${javaField.declaringClass.name}.${javaField.name}"

    /** The boolean option of the same class that locks this one while it is on (or off) ([DisabledBy]), if any. */
    // Without [DisabledBy], the options of a class with an "enabled" toggle depend on it: locked while it is off
    private val lockWhenOn: Boolean = javaField.getAnnotation(DisabledBy::class.java)?.whenOn ?: false
    private val disabledBy: Field? = javaField.getAnnotation(DisabledBy::class.java)?.let { annotation ->
        runCatching { owner.javaClass.getDeclaredField(annotation.field).also { it.isAccessible = true } }.getOrNull()
    } ?: enabledToggle()

    private fun enabledToggle(): Field? {
        if (javaField.name == "enabled" || javaField.isAnnotationPresent(com.kai.config.core.Independent::class.java)) return null
        if (javaField.isAnnotationPresent(ConfigEditorButton::class.java)) return null
        val toggle = runCatching { owner.javaClass.getDeclaredField("enabled") }.getOrNull() ?: return null
        if (toggle.type != Boolean::class.javaPrimitiveType) return null
        return toggle.also { it.isAccessible = true }
    }

    /** Whether the option is locked right now by [DisabledBy]: shown greyed out and cannot be changed. */
    val locked: Boolean get() = disabledBy?.let { it.getBoolean(owner) == lockWhenOn } == true

    init {
        javaField.isAccessible = true
    }

    open fun matches(query: String): Boolean =
        name.contains(query, ignoreCase = true) || description.removeColor().contains(query, ignoreCase = true)

    class Toggle(option: ConfigOption, owner: Any, javaField: Field) : OptionNode(option, owner, javaField) {
        var value: Boolean
            get() = javaField.getBoolean(owner)
            set(value) = javaField.setBoolean(owner, value)
    }

    class Slider(option: ConfigOption, owner: Any, javaField: Field, editor: ConfigEditorSlider) :
        OptionNode(option, owner, javaField) {
        val min = editor.minValue
        val max = editor.maxValue
        val step = editor.minStep

        var value: Float
            get() = (javaField.get(owner) as Number).toFloat()
            set(raw) {
                val stepped = if (step > 0) ((raw - min) / step).roundToInt() * step + min else raw
                val clamped = stepped.coerceIn(min, max)
                when (javaField.type) {
                    Int::class.javaPrimitiveType, Int::class.javaObjectType -> javaField.set(owner, clamped.roundToInt())
                    Long::class.javaPrimitiveType, Long::class.javaObjectType -> javaField.set(owner, clamped.roundToInt().toLong())
                    Double::class.javaPrimitiveType, Double::class.javaObjectType -> javaField.set(owner, clamped.toDouble())
                    else -> javaField.set(owner, clamped)
                }
            }

        fun format(): String = if (step >= 1f) value.roundToInt().toString() else "%.2f".format(value)
    }

    class Dropdown(option: ConfigOption, owner: Any, javaField: Field, editor: ConfigEditorDropdown) :
        OptionNode(option, owner, javaField) {
        private val enumValues: Array<out Any>? = javaField.type.enumConstants
        val labels: List<String> get() = (enumValues?.map { it.toString() } ?: editorValues).map(com.kai.utils.Lang::tr)
        private val editorValues = editor.values.toList()

        var selectedIndex: Int
            get() = if (enumValues != null) enumValues.indexOf(javaField.get(owner)) else javaField.getInt(owner)
            set(index) {
                if (enumValues != null) javaField.set(owner, enumValues[index]) else javaField.setInt(owner, index)
            }

        val selectedLabel: String get() = labels.getOrElse(selectedIndex) { "?" }
    }

    class TextInput(option: ConfigOption, owner: Any, javaField: Field) : OptionNode(option, owner, javaField) {
        /** Shown in grey while the text is empty. */
        val placeholder: String? = javaField.getAnnotation(com.kai.config.core.Placeholder::class.java)?.text
        var value: String
            get() = javaField.get(owner) as? String ?: ""
            set(value) = javaField.set(owner, value)
    }

    /** An icon picked from [com.kai.ui.IconPickerScreen] ([com.kai.config.core.IconPicker]). */
    class Icon(option: ConfigOption, owner: Any, javaField: Field) : OptionNode(option, owner, javaField) {
        var value: String
            get() = javaField.get(owner) as? String ?: ""
            set(value) = javaField.set(owner, value)
    }

    class Button(option: ConfigOption, owner: Any, javaField: Field, editor: ConfigEditorButton) :
        OptionNode(option, owner, javaField) {
        val buttonText: String = editor.buttonText.ifEmpty { "Run" }
        private val runnableId = editor.runnableId

        fun press() {
            val value = javaField.get(owner)
            if (value is Runnable) value.run() else Kai.config.executeRunnable(runnableId)
        }
    }

    class InfoText(private val option: ConfigOption, owner: Any, javaField: Field) : OptionNode(option, owner, javaField) {
        override val description: String
            get() = com.kai.utils.Lang.tr((javaField.get(owner) as? java.util.function.Supplier<*>)?.get()?.toString() ?: option.desc)
    }

    /** A key (GLFW code, -1 or 0 for none) picked by pressing it. */
    class Keybind(option: ConfigOption, owner: Any, javaField: Field) : OptionNode(option, owner, javaField) {
        var value: Int
            get() = javaField.getInt(owner)
            set(value) = javaField.setInt(owner, value)
    }

    class Group(option: ConfigOption, owner: Any, javaField: Field, val children: List<OptionNode>) :
        OptionNode(option, owner, javaField) {
        override fun matches(query: String): Boolean = super.matches(query) || children.any { it.matches(query) }
    }

    /** Editors this screen does not draw yet (color, keybind, draggable list). They work in /ka classic. */
    class Unsupported(option: ConfigOption, owner: Any, javaField: Field) : OptionNode(option, owner, javaField)

    /**
     * A list of enum values where the user picks which entries are shown and their order
     * (@ConfigEditorDraggableList on a MutableList of an enum). Entries in the list are enabled, in list order;
     * the other enum values are disabled.
     *
     * If the enum implements [SortableListDivider], its divider entry splits the list into two zones. The divider
     * is always in the list: it cannot be removed, and the config screen does not let it be dragged.
     */
    class SortableList(option: ConfigOption, owner: Any, javaField: Field, private val enumValues: List<Any>) :
        OptionNode(option, owner, javaField) {

        /** The entry that separates the two zones, or null for a list with one zone. */
        val divider: SortableListDivider? =
            enumValues.firstOrNull { (it as? SortableListDivider)?.isDivider == true } as? SortableListDivider

        @Suppress("UNCHECKED_CAST")
        var enabled: List<Any>
            get() {
                val list = (javaField.get(owner) as? List<Any?>).orEmpty().filterNotNull()
                // The divider must always be there; older configs may not have it
                return if (divider != null && divider !in list) list + divider else list
            }
            set(value) = javaField.set(owner, value.toMutableList())

        /** Entries that were dragged to the trash, in enum order. They can be added back from the ≡ menu. */
        val disabled: List<Any> get() = enumValues.filter { it !in enabled && it != divider }

        fun isDivider(entry: Any): Boolean = entry === divider

        /** Drag to the trash: hide the entry. The divider can never be removed. */
        fun remove(entry: Any) {
            if (isDivider(entry)) return
            enabled = enabled - entry
        }

        /** Pick from the ≡ menu: show the entry again, at the end of the list. */
        fun add(entry: Any) {
            if (entry !in enabled) enabled = enabled + entry
        }

        /** Drop while dragging: put the entry at [index] of the list. */
        fun moveTo(entry: Any, index: Int) {
            val list = enabled.toMutableList()
            if (!list.remove(entry)) return
            list.add(index.coerceIn(0, list.size), entry)
            enabled = list
        }
    }

    /**
     * A list the user fills ([ObjectListOption]): entries are created with [add] and deleted with [remove], each one
     * with the options of its class. The option nodes of an entry are kept while it exists, so text fields keep focus.
     */
    class ObjectList(
        annotation: ObjectListOption,
        owner: Any,
        javaField: Field,
        private val entryClass: Class<*>,
    ) : OptionNode(annotation.name, annotation.desc, owner, javaField) {
        val addText: String = annotation.addText
        val canAdd: Boolean = annotation.canAdd
        private val childNodes = IdentityHashMap<Any, List<OptionNode>>()

        @Suppress("UNCHECKED_CAST")
        val entries: MutableList<Any>
            get() = (javaField.get(owner) as? MutableList<Any>) ?: mutableListOf<Any>().also { javaField.set(owner, it) }

        fun children(entry: Any): List<OptionNode> = childNodes.getOrPut(entry) { ConfigModel.readOptions(entry) }

        fun title(entry: Any, index: Int): String = (entry as? ObjectListEntry)?.title() ?: "#${index + 1}"

        fun add(): Any {
            val entry = entryClass.getDeclaredConstructor().also { it.isAccessible = true }.newInstance()
            entries.add(entry)
            (entry as? ObjectListEntry)?.onCreated()
            return entry
        }

        fun remove(entry: Any) {
            entries.removeIf { it === entry }
            childNodes.remove(entry)
        }

        override fun matches(query: String): Boolean =
            super.matches(query) || entries.withIndex().any { (index, entry) ->
                title(entry, index).contains(query, ignoreCase = true) || children(entry).any { it.matches(query) }
            }
    }
}

class CategoryNode(val name: String, val description: String, val options: List<OptionNode>)

object ConfigModel {
    fun build(config: Any): List<CategoryNode> = config.javaClass.declaredFields.mapNotNull { field ->
        val category = field.getAnnotation(Category::class.java) ?: return@mapNotNull null
        field.isAccessible = true
        CategoryNode(com.kai.utils.Lang.tr(category.name), com.kai.utils.Lang.tr(category.desc), readOptions(field.get(config)))
    }

    internal fun readOptions(holder: Any): List<OptionNode> = holder.javaClass.declaredFields.mapNotNull { field ->
        field.getAnnotation(ObjectListOption::class.java)?.let { return@mapNotNull objectList(it, holder, field) }
        val option = field.getAnnotation(ConfigOption::class.java) ?: return@mapNotNull null
        createNode(option, holder, field)
    }

    private fun objectList(annotation: ObjectListOption, holder: Any, field: Field): OptionNode? {
        field.isAccessible = true
        val argument = (field.genericType as? ParameterizedType)?.actualTypeArguments?.firstOrNull()
        val entryClass = when (argument) {
            is Class<*> -> argument
            is WildcardType -> argument.upperBounds.firstOrNull() as? Class<*>
            else -> null
        } ?: return null
        return OptionNode.ObjectList(annotation, holder, field, entryClass)
    }

    private fun createNode(option: ConfigOption, holder: Any, field: Field): OptionNode {
        field.isAccessible = true
        if (field.isAnnotationPresent(Accordion::class.java)) {
            return OptionNode.Group(option, holder, field, readOptions(field.get(holder)))
        }
        field.getAnnotation(ConfigEditorSlider::class.java)?.let { return OptionNode.Slider(option, holder, field, it) }
        if (field.isAnnotationPresent(ConfigEditorDraggableList::class.java)) {
            // The enum type comes from the generic type of the list, like MutableList<SlayerStat>
            val enumClass = ((field.genericType as? ParameterizedType)?.actualTypeArguments?.firstOrNull() as? Class<*>)
            val values = enumClass?.enumConstants?.toList()
            if (values != null) return OptionNode.SortableList(option, holder, field, values)
        }
        field.getAnnotation(ConfigEditorDropdown::class.java)?.let { return OptionNode.Dropdown(option, holder, field, it) }
        field.getAnnotation(ConfigEditorButton::class.java)?.let { return OptionNode.Button(option, holder, field, it) }
        return when {
            field.isAnnotationPresent(com.kai.config.core.IconPicker::class.java) -> OptionNode.Icon(option, holder, field)
            field.isAnnotationPresent(ConfigEditorBoolean::class.java) -> OptionNode.Toggle(option, holder, field)
            field.isAnnotationPresent(ConfigEditorText::class.java) -> OptionNode.TextInput(option, holder, field)
            field.isAnnotationPresent(ConfigEditorInfoText::class.java) -> OptionNode.InfoText(option, holder, field)
            field.isAnnotationPresent(io.github.notenoughupdates.moulconfig.annotations.ConfigEditorKeybind::class.java) ->
                OptionNode.Keybind(option, holder, field)
            else -> OptionNode.Unsupported(option, holder, field)
        }
    }
}
