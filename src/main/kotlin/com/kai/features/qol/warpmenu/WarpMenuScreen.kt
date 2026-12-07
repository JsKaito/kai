package com.kai.features.qol.warpmenu

import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.ui.AnimatedFloat
import com.kai.ui.Render2D.drawCenteredText
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Render2D.verticalGradient
import com.kai.ui.Theme
import com.kai.ui.anim.Pixel
import com.kai.ui.anim.SmoothImage
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.client.Minecraft
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The map of the warp menu, laid out like Fancy Warp Menu: every island of [WarpIslands] in its place on a 64 x 36
 * grid over the screen. Hovering an island zooms it to 1.1 and shows its portals with their names (or always, as the
 * config says); portals of locked warps are gray. Islands with one warp have no portal: hovering shows its command.
 * Click a portal to warp there, or the island itself to warp to its spawn.
 */
class WarpMenuScreen : Screen(Component.literal("Fast Travel")) {
    private val hovers = WarpIslands.islands.associateWith { AnimatedFloat(0f, speed = 9f) }
    private val opening = AnimatedFloat(0f, speed = 10f)

    private class Rect(val x: Int, val y: Int, val w: Int, val h: Int)

    /** Where an island is drawn this frame: its top left corner and the size of one picture pixel, on screen. */
    private class Placed(val island: Island, val picture: IslandPicture, val x: Float, val y: Float, val pixel: Float) {
        val width get() = picture.width * pixel
        val height get() = picture.height * pixel

        fun contains(mouseX: Double, mouseY: Double): Boolean {
            if (mouseX < x || mouseY < y) return false
            if (island.boxHitbox) return mouseX <= x + width && mouseY <= y + height
            return picture.solid(((mouseX - x) / pixel).toInt(), ((mouseY - y) / pixel).toInt())
        }
    }

    /** A portal on screen: the middle of its bottom, and its width. */
    private class Portal(val island: Island, val warp: Warp, var x: Float, var y: Float, val size: Float) {
        val height get() = size * PORTAL.height / PORTAL.width
        fun contains(mouseX: Double, mouseY: Double) = mouseX >= x - size / 2 && mouseX <= x + size / 2 && mouseY >= y - height && mouseY <= y
    }

    private var placed = listOf<Placed>()
    private var portals = listOf<Portal>()
    private var buttons = listOf<Pair<Rect, () -> Unit>>()
    private var lastHovered: Island? = null

    init {
        WarpIslands.prepare()
    }

    override fun isPauseScreen(): Boolean = false

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractBackground(context, mouseX, mouseY, partialTick)
        drawSpace(context, width, height, opening.update(1f))
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(context, mouseX, mouseY, partialTick)
        // The map is zoomed out a little around the middle, so there is a margin around it
        val mapW = width * MAP_SCALE
        val mapH = height * MAP_SCALE
        val originX = (width - mapW) / 2
        val originY = (height - mapH) / 2
        val gridW = mapW / WarpIslands.GRID_COLUMNS
        val gridH = mapH / WarpIslands.GRID_ROWS
        val always = Kai.config.qol.warpMenu.alwaysShowAllWarps

        val islands = WarpIslands.islands.filter { island -> island.warps.any { WarpMenu.visible(it) } }

        // Fancy Warp Menu's layout: the island's corner on the grid, its width a share of the screen's, zoomed
        // around its middle while hovered
        val layout = islands.mapNotNull { island ->
            val render = island.picture ?: return@mapNotNull null
            val baseWidth = mapW * island.widthPercentage
            val zoom = 1 + 0.1f * hovers.getValue(island).value
            val pixel = baseWidth / render.width * zoom
            val baseHeight = render.height * baseWidth / render.width
            val cx = originX + island.gridX * gridW + baseWidth / 2
            val cy = originY + island.gridY * gridH + baseHeight / 2
            Placed(island, render, cx - render.width * pixel / 2, cy - render.height * pixel / 2, pixel)
        }
        placed = layout
        val portalWidth = mapW * WarpIslands.PORTAL_WIDTH
        portals = layout.flatMap { p ->
            if (p.island.warps.size < 2 || (!always && p.island !== lastHovered)) return@flatMap emptyList()
            val zoom = p.width / (mapW * p.island.widthPercentage)
            // The portals are moved apart on the island at its normal size, then grow with it: spread again at every
            // size of the hover zoom (the names don't grow), they slid sideways while the island grew
            val base = Placed(p.island, p.picture, p.x + p.width * (1 - 1 / zoom) / 2, p.y + p.height * (1 - 1 / zoom) / 2, p.pixel / zoom)
            val list = p.island.warps.mapNotNull { warp ->
                if (!WarpMenu.visible(warp)) return@mapNotNull null
                // The middle of the portal on the warp's point of the picture
                Portal(p.island, warp, base.x + warp.x * base.width, base.y + warp.y * base.height + portalWidth * PORTAL.height / PORTAL.width / 2, portalWidth)
            }
            spread(list, base)
            list.map { Portal(it.island, it.warp, p.x + (it.x - base.x) * zoom, p.y + (it.y - base.y) * zoom, portalWidth * zoom) }
        }
        val hoveredPortal = portals.lastOrNull { it.contains(mouseX.toDouble(), mouseY.toDouble()) }
        val hoveredIsland = hoveredPortal?.island ?: layout.lastOrNull { it.contains(mouseX.toDouble(), mouseY.toDouble()) }?.island
        lastHovered = hoveredIsland

        drawRoutes(context, layout)
        // The hovered island on top of the others
        for (p in layout.sortedBy { if (it.island === hoveredIsland) 1 else 0 }) {
            hovers.getValue(p.island).update(if (p.island === hoveredIsland) 1f else 0f)
            drawIsland(context, p, p.island === hoveredIsland)
            drawLabel(context, p, p.island === hoveredIsland)
        }
        for (portal in portals) {
            val shown = if (always) 1f else hovers.getValue(portal.island).value.coerceIn(0f, 1f)
            if (shown < 0.05f) continue
            portalHovers.getOrPut(portal.warp) { AnimatedFloat(0f, speed = 14f) }.update(if (portal === hoveredPortal) 1f else 0f)
            drawPortal(context, portal, shown)
            if (portal.island === hoveredIsland) drawWarpName(context, portal)
        }

        // The buttons stay in the corner of the screen, in the margin
        drawButtons(context, mouseX, mouseY, width / WarpIslands.GRID_COLUMNS.toFloat(), height / WarpIslands.GRID_ROWS.toFloat())
        if (layout.size < islands.size) context.drawCenteredText("§7Building the islands…", width / 2, height / 2, Theme.TEXT_MUTED)
    }

    private fun drawButtons(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, gridW: Float, gridH: Float) {
        val list = mutableListOf<Pair<Rect, () -> Unit>>()
        fun button(label: String, row: Int, action: () -> Unit) {
            val w = textWidth(label) + 12
            val rect = Rect((width - w - 6).coerceAtMost((60 * gridW).toInt()), (row * gridH).toInt(), w, 14)
            val over = isInside(mouseX.toDouble(), mouseY.toDouble(), rect.x, rect.y, rect.w, rect.h)
            context.roundedRect(rect.x, rect.y, rect.w, rect.h, 5, if (over) Theme.SURFACE_HOVER else Theme.SURFACE)
            context.roundedOutline(rect.x, rect.y, rect.w, rect.h, 5, Theme.BORDER_STRONG)
            context.drawText(label, rect.x + 6, rect.y + 3, if (over) Theme.TEXT else Theme.TEXT_MUTED, shadow = true)
            list += rect to action
        }
        // In the top right corner, out of the way of the islands
        button("Hypixel menu", 1) { WarpMenu.openNormalMenu() }
        button("⚙ Settings", 3) { ConfigManager.openConfigGui("3D Warp Menu") }
        buttons = list
    }

    /**
     * The routes between the islands, under them: a dotted line from the edge of one island to the edge of the next
     * (no arrow head), the dots slowly flowing that way. Every route looks the same: small gray dots.
     */
    private fun drawRoutes(context: GuiGraphicsExtractor, layout: List<Placed>) {
        val byName = layout.associateBy { it.island.name }
        val flow = (System.currentTimeMillis() % 1000L) / 1000f
        for ((fromName, toName) in WarpIslands.routes) {
            val from = byName[fromName] ?: continue
            val to = byName[toName] ?: continue
            val ax = from.x + from.width / 2
            val ay = from.y + from.height / 2
            val bx = to.x + to.width / 2
            val by = to.y + to.height / 2
            val length = sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay))
            if (length < 1f) continue
            val dx = (bx - ax) / length
            val dy = (by - ay) / length
            // From where the picture of one island really ends to where the other's begins, along the line; the dots go
            // a little into both (the islands are drawn on top of them), so the line always touches them
            fun solid(p: Placed, t: Float): Boolean =
                p.picture.solid(((ax + dx * t - p.x) / p.pixel).toInt(), ((ay + dy * t - p.y) / p.pixel).toInt())
            var leave = 0f
            var t0 = 0f
            while (t0 <= length) {
                if (solid(from, t0)) leave = t0
                t0 += 1f
            }
            var reach = length
            var t1 = leave
            while (t1 <= length) {
                if (solid(to, t1)) {
                    reach = t1
                    break
                }
                t1 += 1f
            }
            val start = leave - 6f
            val end = reach + 6f
            if (reach - leave < 4f) continue
            val color = 0x90B4B4B4.toInt()
            val dot = 1
            val spacing = 6f
            var t = start + flow * spacing
            while (t < end) {
                val x = (ax + dx * t).toInt()
                val y = (ay + dy * t).toInt()
                context.fill(x, y, x + dot, y + dot, color)
                t += spacing
            }
        }
    }

    private fun locked(island: Island): Boolean = island.warps.all { WarpMenu.unlocked(it) == false }

    private fun drawIsland(context: GuiGraphicsExtractor, p: Placed, hovered: Boolean) {
        val image = p.island.smoothImage() ?: return
        val tint = when {
            locked(p.island) -> 0xFF707070.toInt()
            hovered -> -1
            else -> 0xFFE4E4E4.toInt()
        }
        // As big as it gets when hovered, so it is just as sharp then
        val largest = width * MAP_SCALE * p.island.widthPercentage * 1.1f
        val hover = hovers.getValue(p.island).value.coerceIn(0f, 1f)
        if (Kai.config.qol.warpMenu.hoverOutline && hover > 0.02f) {
            val baseWidth = width * MAP_SCALE * p.island.widthPercentage
            val outline = outlineOf(p.island, p.picture, baseWidth)
            // The outline is a little bigger than the picture: its margin, in the picture's size on screen
            val k = p.width / outline.maskWidth
            val alpha = (hover * 255).roundToInt().coerceIn(0, 255)
            outline.image.draw(
                context, p.x - outline.pad * k, p.y - outline.pad * k, outline.image.width * k, outline.image.height * k,
                (alpha shl 24) or 0xFFFFFF, largest * outline.image.width / outline.maskWidth,
            )
        }
        image.draw(context, p.x, p.y, p.width, p.height, tint, largest)
    }

    /** An island's outline picture: [pad] pixels around a copy of its picture [maskWidth] pixels wide. */
    private class IslandOutline(val image: SmoothImage, val maskWidth: Float, val pad: Int, val forWidth: Int)

    /**
     * The outline of an island's picture, made once (again only if the map changes size): a thin, slightly see-through
     * white line around its solid pixels, with a faint glow outside it.
     */
    private fun outlineOf(island: Island, picture: IslandPicture, baseWidth: Float): IslandOutline {
        val forWidth = baseWidth.roundToInt()
        outlines[island]?.let { if (it.forWidth == forWidth) return it }
        // A copy of the picture about as sharp as on screen (hovered), so the line keeps the same width everywhere
        val guiScale = Minecraft.getInstance().window.guiScale.coerceAtLeast(1)
        val mw = (baseWidth * 1.1f * guiScale).roundToInt().coerceIn(32, picture.width)
        val mh = (picture.height * mw / picture.width.toFloat()).roundToInt().coerceAtLeast(1)
        val perGui = mw / baseWidth
        val line = OUTLINE_WIDTH * perGui
        val glow = OUTLINE_GLOW * perGui
        val pad = ceil(glow).toInt() + 1
        val w = mw + pad * 2
        val h = mh + pad * 2
        val solid = BooleanArray(w * h)
        for (y in 0 until mh) for (x in 0 until mw) {
            val px = ((x + 0.5f) * picture.width / mw).toInt().coerceAtMost(picture.width - 1)
            val py = ((y + 0.5f) * picture.height / mh).toInt().coerceAtMost(picture.height - 1)
            solid[(y + pad) * w + x + pad] = picture.solid(px, py)
        }
        // How far each empty pixel is from the island, up to the glow's reach
        val dist = FloatArray(w * h) { Float.MAX_VALUE }
        val r = ceil(glow).toInt()
        for (y in 0 until h) for (x in 0 until w) {
            if (!solid[y * w + x]) continue
            // Only the island's border pixels matter
            val border = (x > 0 && !solid[y * w + x - 1]) || (x < w - 1 && !solid[y * w + x + 1]) ||
                (y > 0 && !solid[(y - 1) * w + x]) || (y < h - 1 && !solid[(y + 1) * w + x])
            if (!border) continue
            for (dy in -r..r) for (dx in -r..r) {
                val nx = x + dx
                val ny = y + dy
                if (nx !in 0 until w || ny !in 0 until h) continue
                val d = sqrt((dx * dx + dy * dy).toFloat())
                val i = ny * w + nx
                if (d < dist[i]) dist[i] = d
            }
        }
        val pixels = IntArray(w * h) { i ->
            if (solid[i]) return@IntArray 0
            val d = dist[i]
            val lineAlpha = when {
                d <= line -> 1f
                d <= line + 1f -> line + 1f - d
                else -> 0f
            } * OUTLINE_ALPHA
            val glowAlpha = if (d < glow) OUTLINE_GLOW_ALPHA * (1 - d / glow) else 0f
            val a = (maxOf(lineAlpha, glowAlpha) * 255).roundToInt().coerceIn(0, 255)
            (a shl 24) or 0xFFFFFF
        }
        val outline = IslandOutline(SmoothImage("warp_outline_${island.name.hashCode()}_$forWidth", pixels, w, h), mw.toFloat(), pad, forWidth)
        outlines[island] = outline
        return outline
    }

    private val outlines = HashMap<Island, IslandOutline>()

    /**
     * Moves apart the portals of an island that overlap (with their names under them), as little as needed: each pair
     * is pushed apart along the side where they overlap least, so they keep their places relative to each other.
     */
    private fun spread(list: List<Portal>, island: Placed) {
        if (list.size < 2) return
        // Every portal and its name stay on the island: inside its picture, away from the empty edges
        fun keepInside(p: Portal) {
            val half = p.size / 2
            val minX = island.x + island.width * EDGE_X + half
            val maxX = island.x + island.width * (1 - EDGE_X) - half
            val minY = island.y + island.height * EDGE_TOP + p.height
            val maxY = island.y + island.height * (1 - (island.island.bottomEdge ?: EDGE_BOTTOM)) - NAME_HEIGHT
            if (minX < maxX) p.x = p.x.coerceIn(minX, maxX)
            if (minY < maxY) p.y = p.y.coerceIn(minY, maxY)
        }
        list.forEach(::keepInside)
        // Each portal is two boxes: the portal itself and its name under it (wider, but short). Only the boxes are kept
        // apart, so names can sit side by side a line lower than the one next to them
        fun boxes(p: Portal): List<FloatArray> {
            val name = textWidth(nameOf(p).replace(Regex("§."), "")) / 2f + 2
            return listOf(
                floatArrayOf(p.x - p.size / 2 - 1, p.y - p.height - 1, p.x + p.size / 2 + 1, p.y + 1),
                floatArrayOf(p.x - name, p.y + 1, p.x + name, p.y + NAME_HEIGHT),
            )
        }
        repeat(60) {
            var moved = false
            for (i in list.indices) for (j in i + 1 until list.size) {
                val a = list[i]
                val b = list[j]
                // The biggest overlap between a box of one and a box of the other
                var overlapX = 0f
                var overlapY = 0f
                for (ra in boxes(a)) for (rb in boxes(b)) {
                    val ox = minOf(ra[2], rb[2]) - maxOf(ra[0], rb[0])
                    val oy = minOf(ra[3], rb[3]) - maxOf(ra[1], rb[1])
                    if (ox > 0 && oy > 0 && minOf(ox, oy) > minOf(overlapX, overlapY).takeIf { overlapX > 0 } ?: 0f) {
                        overlapX = ox
                        overlapY = oy
                    }
                }
                if (overlapX <= 0 || overlapY <= 0) continue
                moved = true
                if (overlapX < overlapY) {
                    val push = overlapX / 2 + 0.5f
                    val dir = if (a.x < b.x || (a.x == b.x && i < j)) -1 else 1
                    a.x += dir * push
                    b.x -= dir * push
                } else {
                    val push = overlapY / 2 + 0.5f
                    val dir = if (a.y < b.y || (a.y == b.y && i < j)) -1 else 1
                    a.y += dir * push
                    b.y -= dir * push
                }
            }
            list.forEach(::keepInside)
            if (!moved) return
        }
    }

    private fun nameOf(portal: Portal): String =
        if (WarpMenu.unlocked(portal.warp) == false) "§7${portal.warp.name} §c(locked)" else "§f${portal.warp.name}"

    /** The island's name in green under it, like Fancy Warp Menu. */
    private fun drawLabel(context: GuiGraphicsExtractor, p: Placed, hovered: Boolean) {
        val color = if (locked(p.island)) "§8" else "§a"
        val centerX = (p.x + p.width / 2).roundToInt()
        val y = (p.y + p.height).roundToInt().coerceAtMost(height - 10)
        context.drawCenteredText("$color${p.island.name}", centerX, y, Theme.TEXT, shadow = true)
        if (hovered) p.island.note?.let { context.drawCenteredText("§7$it", centerX, y + 10, Theme.TEXT, shadow = true) }
    }

    /** How much each portal is grown by the mouse (0..1), animated. */
    private val portalHovers = HashMap<Warp, AnimatedFloat>()

    private fun grow(portal: Portal): Float = 1 + HOVER_GROWTH * (portalHovers[portal.warp]?.value ?: 0f)

    private fun drawPortal(context: GuiGraphicsExtractor, portal: Portal, shown: Float) {
        val w = portal.size * shown * grow(portal)
        val h = w * PORTAL.height / PORTAL.width
        val locked = WarpMenu.unlocked(portal.warp) == false
        // Purple when the warp is unlocked (or not known yet), gray when it is not
        drawPortalSprite(context, locked, portal.x, portal.y - h / 2, w, h, width * MAP_SCALE * WarpIslands.PORTAL_WIDTH * 1.1f * (1 + HOVER_GROWTH), portal.warp.name.hashCode())
    }

    /** The warp's name under its portal, in white (gray when locked), growing with the portal. */
    private fun drawWarpName(context: GuiGraphicsExtractor, portal: Portal) {
        val scale = grow(portal)
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(portal.x, portal.y + 2)
        pose.scale(scale, scale)
        context.drawCenteredText(nameOf(portal), 0, 0, Theme.TEXT, shadow = true)
        pose.popMatrix()
    }

    /** A left click at [mx], [my] (through [com.kai.ui.ScreenMouse], see [WarpMenu]). True when it hit something. */
    fun click(mx: Double, my: Double): Boolean {
        buttons.firstOrNull { (r, _) -> isInside(mx, my, r.x, r.y, r.w, r.h) }?.let {
            it.second()
            return true
        }
        portals.lastOrNull { it.contains(mx, my) }?.let {
            WarpMenu.warp(it.warp)
            return true
        }
        val island = placed.lastOrNull { it.contains(mx, my) }?.island
        if (island != null) {
            // The spawn, or the first warp that is not locked
            val warp = island.warps.firstOrNull { WarpMenu.unlocked(it) != false && WarpMenu.visible(it) } ?: island.warps.first()
            WarpMenu.warp(warp)
            return true
        }
        return false
    }

    companion object {
        private val stars = List(140) { i -> Triple(Pixel.noise(i, 1, 77), Pixel.noise(i, 2, 77), Pixel.noise(i, 3, 77)) }

        /** The night sky behind the maps (the warp map and the Rift's): nebulas and twinkling stars, or a solid color. */
        fun drawSpace(context: GuiGraphicsExtractor, width: Int, height: Int, alpha: Float) {
            if (Kai.config.qol.warpMenu.solidBackground) {
                // A plain dark blue, a touch lighter than the night of the nebulas
                context.fill(0, 0, width, height, Pixel.fade(SOLID_BACKGROUND, alpha))
                return
            }
            context.verticalGradient(0, 0, width, height, Pixel.fade(0xF2060914.toInt(), alpha), Pixel.fade(0xF2121830.toInt(), alpha))
            // Faint clouds of color and far stars, stretched over the screen
            val pose = context.pose()
            pose.pushMatrix()
            pose.scale(width / WarpBackground.WIDTH.toFloat(), height / WarpBackground.HEIGHT.toFloat())
            WarpBackground.sprite.draw(context, 0f, 0f, Pixel.fade(-1, alpha))
            pose.popMatrix()
            val time = System.currentTimeMillis() / 1000.0
            for ((i, star) in stars.withIndex()) {
                val (fx, fy, twinkle) = star
                val bright = (0.3 + 0.7 * (0.5 + 0.5 * sin(time * (0.5 + twinkle) + i))).toFloat()
                val x = (fx * width).toInt()
                val y = (fy * height).toInt()
                context.fill(x, y, x + 1, y + 1, Pixel.fade(0xFFDDE6FF.toInt(), bright * alpha))
                // A few of them bigger, with a small cross of light that comes and goes
                if (i % 12 == 0) {
                    val glow = Pixel.fade(0xFFDDE6FF.toInt(), bright * bright * 0.45f * alpha)
                    context.fill(x - 1, y, x, y + 1, glow)
                    context.fill(x + 1, y, x + 2, y + 1, glow)
                    context.fill(x, y - 1, x + 1, y, glow)
                    context.fill(x, y + 1, x + 1, y + 2, glow)
                }
            }
        }

        /** How big the map is on the screen: a bit smaller than it, for a margin all around. */
        private const val MAP_SCALE = 0.9f

        /** How much a portal and its name grow under the mouse. */
        private const val HOVER_GROWTH = 0.3f

        /** The hover outline: its line and glow widths in GUI pixels, and how opaque each is. */
        private const val OUTLINE_WIDTH = 1.5f
        private const val OUTLINE_GLOW = 4f
        private const val OUTLINE_ALPHA = 1f
        private const val OUTLINE_GLOW_ALPHA = 0.35f

        /** The height of a warp's name under its portal, for spreading them. */
        private const val NAME_HEIGHT = 11
        /** Parts of an island picture left empty around it, where no portal goes. */
        private const val EDGE_X = 0.14f
        private const val EDGE_TOP = 0.1f
        private const val EDGE_BOTTOM = 0.14f

        /** The portal: a purple swirl, smooth at any size. */
        val PORTAL: SmoothImage by lazy { SmoothImage("portal", portal.first, portal.second, portal.third) }

        /** The portal in gray, for the warps that are not unlocked. */
        val PORTAL_LOCKED: SmoothImage by lazy {
            SmoothImage("portal_locked", gray(portal.first), portal.second, portal.third)
        }

        /** Seconds a portal takes to turn once. */
        private const val PORTAL_TURN_SECONDS = 16.0

        /**
         * A portal centered on [cx], [cy], slowly turning the way its swirl winds (clockwise, so it seems to pull
         * inward). [seed] gives each portal its own starting angle, so they don't all turn in step.
         */
        fun drawPortalSprite(context: GuiGraphicsExtractor, locked: Boolean, cx: Float, cy: Float, w: Float, h: Float, largest: Float, seed: Int) {
            val start = (seed and 0xFFFF) / 65536.0 * 2 * Math.PI
            val angle = (System.currentTimeMillis() % (PORTAL_TURN_SECONDS * 1000).toLong()) / (PORTAL_TURN_SECONDS * 1000) * 2 * Math.PI + start
            val pose = context.pose()
            pose.pushMatrix()
            pose.translate(cx, cy)
            pose.rotate(angle.toFloat())
            (if (locked) PORTAL_LOCKED else PORTAL).draw(context, -w / 2, -h / 2, w, h, largest = largest)
            pose.popMatrix()
        }

        /** [pixels] in gray, a little darker. */
        fun gray(pixels: IntArray): IntArray = IntArray(pixels.size) { i ->
            val c = pixels[i]
            val light = ((((c shr 16) and 0xFF) * 30 + ((c shr 8) and 0xFF) * 59 + (c and 0xFF) * 11) / 100 * 0.8f + 30).toInt().coerceIn(0, 255)
            (c and 0xFF000000.toInt()) or (light shl 16) or (light shl 8) or light
        }

        /** The background when the config asks for a solid color. */
        const val SOLID_BACKGROUND = 0xF5141A30.toInt()

        /** The portal's pixels, with their width and height. */
        private val portal: Triple<IntArray, Int, Int> by lazy {
            val image = runCatching {
                WarpMenuScreen::class.java.getResourceAsStream("/assets/kai/textures/gui/portal.png")?.use { NativeImage.read(it) }
            }.getOrNull()
            if (image == null) Triple(IntArray(1), 1, 1) else image.use {
                Triple(IntArray(it.width * it.height) { i -> it.getPixel(i % it.width, i / it.width) }, it.width, it.height)
            }
        }
    }
}
