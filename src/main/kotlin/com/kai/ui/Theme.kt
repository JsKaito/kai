package com.kai.ui

import com.kai.Kai
import com.kai.config.features.gui.ThemeConfig
import kotlin.math.roundToInt

/**
 * Colors and style settings shared by every interface of the mod. All colors are ARGB.
 */
object Theme {
    enum class Accent(private val displayName: String, val primary: Int, val secondary: Int) {
        // Pastel colors
        PASTEL_PINK("Pastel Pink", 0xFFF48FB1.toInt(), 0xFFF8BBD0.toInt()),
        PASTEL_LAVENDER("Pastel Lavender", 0xFFB39DDB.toInt(), 0xFF9FA8DA.toInt()),
        PASTEL_MINT("Pastel Mint", 0xFF80CBC4.toInt(), 0xFFA5D6A7.toInt()),
        PASTEL_PEACH("Pastel Peach", 0xFFFFAB91.toInt(), 0xFFFFCC80.toInt()),
        PASTEL_SKY("Pastel Sky", 0xFF81D4FA.toInt(), 0xFF80DEEA.toInt()),
        PASTEL_LILAC("Pastel Lilac", 0xFFCE93D8.toInt(), 0xFFF48FB1.toInt()),
        PASTEL_CORAL("Pastel Coral", 0xFFEF9A9A.toInt(), 0xFFFFAB91.toInt()),
        PASTEL_SAGE("Pastel Sage", 0xFFA5D6A7.toInt(), 0xFFE6EE9C.toInt()),
        PASTEL_PERIWINKLE("Pastel Periwinkle", 0xFF9FA8DA.toInt(), 0xFF81D4FA.toInt()),
        PASTEL_BUTTER("Pastel Butter", 0xFFFFE082.toInt(), 0xFFFFCC80.toInt()),
        PASTEL_ROSE_GOLD("Pastel Rose Gold", 0xFFE8A598.toInt(), 0xFFF3C9B5.toInt()),
        PASTEL_AQUA("Pastel Aqua", 0xFF80DEEA.toInt(), 0xFF81D4FA.toInt()),

        // Normal colors
        VIOLET("Violet", 0xFF8B5CF6.toInt(), 0xFF22D3EE.toInt()),
        CYAN("Cyan", 0xFF169C9C.toInt(), 0xFF1E7FA8.toInt()),
        EMERALD("Emerald", 0xFF10B981.toInt(), 0xFF84CC16.toInt()),
        ROSE("Rose", 0xFFF43F5E.toInt(), 0xFFF59E0B.toInt()),
        AMBER("Amber", 0xFFF59E0B.toInt(), 0xFFEF4444.toInt()),
        ;

        override fun toString() = displayName
    }

    const val TEXT = 0xFFE8EAF0.toInt()
    const val TEXT_MUTED = 0xFF9CA3AF.toInt()
    const val TEXT_SUBTLE = 0xFF6B7280.toInt()

    const val WINDOW = 0xF2111218.toInt()
    const val SIDEBAR = 0xFF15171E.toInt()
    const val SURFACE = 0xFF1D1F28.toInt()
    const val SURFACE_HOVER = 0xFF252834.toInt()
    const val CONTROL_OFF = 0xFF3A3D4A.toInt()
    const val BORDER = 0x1FFFFFFF
    const val BORDER_STRONG = 0x3DFFFFFF

    const val DANGER = 0xFFF87171.toInt()
    const val SUCCESS = 0xFF34D399.toInt()

    private val settings: ThemeConfig? get() = runCatching { Kai.config.gui.theme }.getOrNull()

    val accent: Int get() = (settings?.accent ?: Accent.CYAN).primary
    val accentSecondary: Int get() = (settings?.accent ?: Accent.CYAN).secondary
    val cornerRadius: Int get() = 4

    private val shadowStyle: ThemeConfig.TextShadow get() = settings?.textShadowStyle ?: ThemeConfig.TextShadow.SHADOW

    /** The normal drop shadow behind overlay text. */
    val textShadow: Boolean get() = shadowStyle == ThemeConfig.TextShadow.SHADOW

    /** A dark outline all around overlay text, like glowing sign text. */
    val fullShadow: Boolean get() = shadowStyle == ThemeConfig.TextShadow.FULL

    /** Whether overlays draw a background panel: only with some opacity. */
    val showOverlayBackground: Boolean get() = (settings?.overlayBackgroundOpacity ?: 0) > 0

    /** Overlay background with the opacity chosen in the config. */
    val overlayBackground: Int
        get() = withAlpha(0xFF101116.toInt(), ((settings?.overlayBackgroundOpacity ?: 0) * 2.55f).roundToInt())

    fun withAlpha(color: Int, alpha: Int): Int = (alpha.coerceIn(0, 255) shl 24) or (color and 0xFFFFFF)

    /** Mixes two colors, [t] = 0 gives [from], 1 gives [to]. */
    fun lerpColor(from: Int, to: Int, t: Float): Int {
        val p = t.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * p).roundToInt() and 0xFF
        }
        return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** Makes a color lighter, [amount] from 0 to 1. */
    fun lighten(color: Int, amount: Float): Int = lerpColor(color, color or 0xFFFFFF, amount)
}
