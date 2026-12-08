package com.kai.features.qol

import com.kai.Kai
import com.kai.config.gui.ConfigScreen
import com.kai.ui.Render2D.drawCenteredText
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.gradientText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Theme
import com.kai.utils.compat.McCompat
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.SharedConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen
import net.minecraft.client.gui.screens.options.OptionsScreen
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.resolver.ServerAddress
import kotlin.math.roundToInt

/**
 * Kai's main menu, drawn over Minecraft's own title screen (TitleScreenMixin): the panorama stays, and on its left
 * the Kai logo and the buttons, the first one joining Hypixel. Minecraft's buttons are not drawn and get no clicks.
 * "Minecraft menu" shows the usual one until the game restarts.
 */
object KaiMainMenu {
    /** Whether Kai's menu replaces the title screen. */
    @JvmStatic
    val active: Boolean get() = !showVanilla && runCatching { Kai.config.gui.mainMenu }.getOrDefault(false)

    /** "Minecraft menu" was clicked: the usual title screen until the game restarts. */
    private var showVanilla = false

    private class Entry(val label: String, val primary: Boolean = false, val action: (Screen) -> Unit)

    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val action: () -> Unit)

    private val hits = mutableListOf<Hit>()
    private val hover = HashMap<String, Float>()
    private var lastFrame = 0L

    private const val HYPIXEL = "mc.hypixel.net"
    private const val BUTTON_W = 190
    private const val BUTTON_H = 22
    private const val GAP = 6

    private fun entries(): List<Entry> = buildList {
        add(Entry("Join Hypixel", primary = true) { joinHypixel(it) })
        add(Entry("Singleplayer") { McCompat.setScreen(SelectWorldScreen(it)) })
        add(Entry("Multiplayer") {
            val mc = Minecraft.getInstance()
            McCompat.setScreen(if (mc.options.skipMultiplayerWarning) JoinMultiplayerScreen(it) else SafetyScreen(it))
        })
        if (FabricLoader.getInstance().isModLoaded("modmenu")) add(Entry("Mods") { openModMenu(it) })
        add(Entry("Kai Settings") { McCompat.setScreen(ConfigScreen(parent = it)) })
        add(Entry("Options") {
            //? if >=26.3 {
            McCompat.setScreen(OptionsScreen(it, Minecraft.getInstance().options))
            //?} else {
            /*McCompat.setScreen(OptionsScreen(it, Minecraft.getInstance().options, false))
            *///?}
        })
        add(Entry("Quit Game") { Minecraft.getInstance().stop() })
    }

    private fun joinHypixel(parent: Screen) {
        val mc = Minecraft.getInstance()
        val server = ServerData("Hypixel", HYPIXEL, ServerData.Type.OTHER)
        ConnectScreen.startConnecting(parent, mc, ServerAddress.parseString(HYPIXEL), server, false, null)
    }

    /** Mod Menu's list of mods, when it is installed. */
    private fun openModMenu(parent: Screen) {
        runCatching {
            val screen = Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").getConstructor(Screen::class.java).newInstance(parent)
            McCompat.setScreen(screen as Screen)
        }.onFailure { Kai.logger.warn("Could not open Mod Menu", it) }
    }

    @JvmStatic
    fun render(screen: Screen, context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        hits.clear()
        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceAtMost(0.1f)
        lastFrame = now
        val width = screen.width
        val height = screen.height

        // A dark band on the left fading into the panorama, behind the logo and the buttons
        val band = 250
        context.fill(0, 0, band, height, Theme.withAlpha(0xFF05060A.toInt(), 170))
        for (i in 0 until 60) {
            context.fill(band + i, 0, band + i + 1, height, Theme.withAlpha(0xFF05060A.toInt(), (170 * (1 - i / 60f)).roundToInt()))
        }

        val entries = entries()
        val left = 36
        val logoScale = 4f
        val blockH = (9 * logoScale).roundToInt() + 22 + entries.size * (BUTTON_H + GAP)
        var y = ((height - blockH) / 2).coerceAtLeast(12)

        // The logo, big, in the theme's colors
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(left.toFloat(), y.toFloat())
        pose.scale(logoScale, logoScale)
        context.gradientText(Kai.MOD_NAME, 0, 0, Theme.accent, Theme.accentSecondary, shadow = true, bold = true)
        pose.popMatrix()
        y += (9 * logoScale).roundToInt() + 4
        context.drawText("Hypixel SkyBlock addons", left + 1, y, Theme.TEXT_MUTED)
        y += 18

        for (entry in entries) {
            drawButton(context, entry, left, y, mouseX, mouseY, dt) { entry.action(screen) }
            y += BUTTON_H + GAP
        }

        // The usual menu, until the game restarts
        val vanilla = "Minecraft menu"
        val vanillaW = textWidth(vanilla)
        val vanillaY = height - 22
        val overVanilla = isInside(mouseX.toDouble(), mouseY.toDouble(), left - 2, vanillaY - 2, vanillaW + 4, 12)
        context.drawText((if (overVanilla) "§n" else "") + vanilla, left, vanillaY, if (overVanilla) Theme.TEXT else Theme.TEXT_SUBTLE)
        hits += Hit(left - 2, vanillaY - 2, vanillaW + 4, 12) {
            showVanilla = true
            McCompat.setScreen(TitleScreen())
        }

        val version = "${Kai.MOD_NAME} ${Kai.VERSION.substringBefore("+")} · Minecraft ${SharedConstants.getCurrentVersion().name()}"
        context.drawText(version, left, height - 11, Theme.TEXT_SUBTLE)
        val copyright = "Copyright Mojang AB. Do not distribute!"
        context.drawText(copyright, width - textWidth(copyright) - 4, height - 11, Theme.TEXT_SUBTLE)
    }

    private fun drawButton(
        context: GuiGraphicsExtractor,
        entry: Entry,
        x: Int,
        y: Int,
        mouseX: Int,
        mouseY: Int,
        dt: Float,
        action: () -> Unit,
    ) {
        val over = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, BUTTON_W, BUTTON_H)
        val target = if (over) 1f else 0f
        val anim = (hover[entry.label] ?: 0f).let { it + (target - it) * (1 - kotlin.math.exp(-dt * 14)) }
        hover[entry.label] = anim
        // Hovered buttons slide a little to the right
        val bx = x + (4 * anim).roundToInt()
        if (entry.primary) {
            context.roundedRect(bx, y, BUTTON_W, BUTTON_H, 6, Theme.lerpColor(Theme.accent, Theme.lighten(Theme.accent, 0.25f), anim))
            context.drawCenteredText("§l" + com.kai.utils.Lang.tr(entry.label), bx + BUTTON_W / 2, y + (BUTTON_H - 8) / 2, 0xFF0B0C10.toInt())
        } else {
            context.roundedRect(bx, y, BUTTON_W, BUTTON_H, 6, Theme.lerpColor(Theme.withAlpha(Theme.SURFACE, 220), Theme.SURFACE_HOVER, anim))
            context.roundedOutline(bx, y, BUTTON_W, BUTTON_H, 6, Theme.lerpColor(Theme.BORDER, Theme.withAlpha(Theme.accent, 160), anim))
            context.drawCenteredText(entry.label, bx + BUTTON_W / 2, y + (BUTTON_H - 8) / 2, Theme.lerpColor(Theme.TEXT_MUTED, Theme.TEXT, anim))
        }
        hits += Hit(x, y, BUTTON_W + 4, BUTTON_H, action)
    }

    /** A left click on one of the menu's buttons. */
    @JvmStatic
    fun click(mouseX: Double, mouseY: Double) {
        hits.lastOrNull { isInside(mouseX, mouseY, it.x, it.y, it.w, it.h) }?.action?.invoke()
    }
}
