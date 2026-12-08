package com.kai.config.features.rng

import com.kai.config.core.Placeholder
import com.kai.features.qol.MagicFind
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorInfoText
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption
import java.util.function.Supplier

/** The Magic Find calculator: what you type is not saved, the result changes as you type. */
class MagicFindCalculatorConfig {
    @ConfigOption(name = "Drop Chance", desc = "Chance of the drop, as a percent or a fraction.")
    @ConfigEditorText
    @Placeholder("1/400")
    var chance: String = ""

    @ConfigOption(name = "Magic Find", desc = "Your Magic Find.")
    @ConfigEditorText
    @Placeholder("300")
    var magicFind: String = ""

    @ConfigOption(name = "Result", desc = "The chance with your Magic Find.")
    @ConfigEditorInfoText
    val result: Supplier<String> = Supplier { MagicFind.describe(chance, magicFind) }
}
