package com.kai.features.partyfinder

import com.kai.ui.Render2D.drawCenteredText
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.shadow
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Theme
import com.kai.utils.compat.McCompat
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.max
import kotlin.math.min

/** The Diana parties of SBO's party finder, with a button to ask the leader for an invite. */
class PartyFinderScreen : Screen(Component.literal("Party Finder")) {
    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val action: () -> Unit)

    private var parties: List<SboPartyFinder.Party>? = null
    private var error: String? = null
    private var loading = false
    private var scroll = 0
    private var maxScroll = 0
    private val hits = mutableListOf<Hit>()
    private var mouseX = 0
    private var mouseY = 0

    private val winW get() = min(width - 30, 460)
    private val winH get() = min(height - 30, 340)
    private val winX get() = (width - winW) / 2
    private val winY get() = (height - winH) / 2

    override fun init() {
        reload()
    }

    private fun reload() {
        if (loading) return
        loading = true
        error = null
        SboPartyFinder.loadParties { list, err ->
            loading = false
            parties = list
            error = err
        }
    }

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        context.fill(0, 0, width, height, Theme.withAlpha(0xFF05060A.toInt(), 150))
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(context, mouseX, mouseY, partialTick)
        this.mouseX = mouseX
        this.mouseY = mouseY
        hits.clear()
        context.shadow(winX, winY, winW, winH, 6, 80)
        context.roundedRect(winX, winY, winW, winH, 6, Theme.WINDOW)
        context.roundedOutline(winX, winY, winW, winH, 6, Theme.BORDER_STRONG)
        context.drawText("§b§lDiana Party Finder §7(SBO)", winX + 14, winY + 12)
        button(context, winX + winW - 26, winY + 8, 18, 16, "x", true) { onClose() }
        button(context, winX + winW - 84, winY + 8, 52, 16, if (loading) "..." else "Refresh", !loading) { reload() }

        val top = winY + 32
        val list = parties
        when {
            list == null -> {
                val text = error?.let { "§c$it" } ?: "§7Loading..."
                context.drawCenteredText(text, width / 2, winY + winH / 2)
                return
            }
            list.isEmpty() -> {
                context.drawCenteredText("§7No parties right now", width / 2, winY + winH / 2)
                return
            }
        }
        val areaX = winX + 10
        val areaW = winW - 20
        val areaH = winY + winH - 10 - top
        val rowH = 40
        maxScroll = max(0, list!!.size * rowH - areaH)
        scroll = scroll.coerceIn(0, maxScroll)
        context.enableScissor(areaX, top, areaX + areaW, top + areaH)
        var y = top - scroll
        for (party in list) {
            if (y + rowH > top && y < top + areaH) drawRow(context, party, areaX, y, areaW, rowH, top, top + areaH)
            y += rowH
        }
        context.disableScissor()
    }

    private fun drawRow(context: GuiGraphicsExtractor, party: SboPartyFinder.Party, x: Int, y: Int, w: Int, h: Int, clipTop: Int, clipBottom: Int) {
        context.roundedRect(x, y + 1, w, h - 2, 3, Theme.SURFACE)
        val leader = party.leader?.name ?: "?"
        context.drawText("§f$leader §7(${party.members.size}/${party.size})", x + 8, y + 6)
        val note = party.note.ifBlank { "§8no note" }
        context.drawText("§e$note", x + 8, y + 18)
        val reqs = party.reqs.entries.filter { it.value.isJsonPrimitive }.joinToString("  ") { "${it.key} ${it.value.asString}" }
        if (reqs.isNotEmpty()) context.drawText("§7$reqs", x + 8, y + 29)

        // One button per open role, or a plain Join
        val roles = party.openRoles.distinct()
        val options = if (party.wantedRoles.isEmpty()) listOf<String?>(null) else roles
        var bx = x + w - 8
        for (role in options.reversed()) {
            val label = role ?: "Join"
            val bw = textWidth(label) + 14
            bx -= bw
            button(context, bx, y + 5, bw, 16, label, !party.full, clipTop, clipBottom) { SboPartyFinder.join(party, role) }
            bx -= 4
        }
        if (party.full) context.drawText("§cFull", x + w - 40, y + 25)
    }

    private fun button(
        context: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, label: String, enabled: Boolean,
        clipTop: Int = 0, clipBottom: Int = Int.MAX_VALUE, action: () -> Unit,
    ) {
        val visible = y >= clipTop && y + h <= clipBottom
        val hovered = enabled && visible && isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, h)
        context.roundedRect(x, y, w, h, 3, when {
            !enabled -> Theme.SURFACE
            hovered -> Theme.SURFACE_HOVER
            else -> Theme.CONTROL_OFF
        })
        context.drawText(label, x + (w - textWidth(label)) / 2, y + (h - 8) / 2, if (enabled) 0xFFFFFFFF.toInt() else Theme.TEXT_SUBTLE)
        if (enabled && visible) hits += Hit(x, y, w, h, action)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val hit = hits.lastOrNull { isInside(event.x(), event.y(), it.x, it.y, it.w, it.h) }
        if (hit != null) {
            hit.action()
            return true
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        scroll = (scroll - (scrollY * 20).toInt()).coerceIn(0, maxScroll)
        return true
    }

    override fun isPauseScreen(): Boolean = false

    override fun onClose() {
        McCompat.setScreen(null)
    }
}
