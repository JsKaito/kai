package com.kai.utils.render

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where points of the world are on the screen, from the camera and projection of the last drawn world frame, and
 * boxes and lines drawn there. Drawn on the screen, they are always on top: things drawn inside the world are covered
 * by the terrain the game draws after them (leaves, grass), whatever the depth test.
 */
object WorldProjection {
    private var cameraPos = Vec3.ZERO
    private val inverseRotation = Quaternionf()
    private val projection = Matrix4f()
    private var ready = false

    /** Nearer than this (in front of the camera) is clipped away. */
    private const val NEAR = 0.1f

    fun update(cameraPos: Vec3, rotation: Quaternionf, projection: Matrix4f) {
        this.cameraPos = cameraPos
        inverseRotation.set(rotation).conjugate()
        this.projection.set(projection)
        ready = true
    }

    /** A point on the screen in GUI coordinates, with its distance to the camera. */
    class ScreenPoint(val x: Float, val y: Float, val distance: Double)

    /** The position of a world point as seen from the camera: x right, y up, the camera looks down -z. */
    private fun cameraSpace(pos: Vec3): Vector3f {
        val relative = Vector3f(
            (pos.x - cameraPos.x).toFloat(),
            (pos.y - cameraPos.y).toFloat(),
            (pos.z - cameraPos.z).toFloat(),
        )
        return inverseRotation.transform(relative)
    }

    private fun project(point: Vector3f, guiWidth: Int, guiHeight: Int): ScreenPoint? {
        val clip = projection.transform(Vector4f(point.x, point.y, point.z, 1f))
        if (clip.w <= 0.0001f) return null
        val ndcX = clip.x / clip.w
        val ndcY = clip.y / clip.w
        return ScreenPoint(
            (ndcX * 0.5f + 0.5f) * guiWidth,
            (1f - (ndcY * 0.5f + 0.5f)) * guiHeight,
            point.length().toDouble(),
        )
    }

    /** The screen position of [pos], or null when it is behind the camera or far off the screen. */
    fun toScreen(pos: Vec3, guiWidth: Int, guiHeight: Int): ScreenPoint? {
        if (!ready) return null
        val point = cameraSpace(pos)
        if (point.z >= -NEAR) return null
        val screen = project(point, guiWidth, guiHeight) ?: return null
        if (screen.x < -guiWidth || screen.x > guiWidth * 2 || screen.y < -guiHeight || screen.y > guiHeight * 2) return null
        return screen
    }

    /** A line between two world points, cut where it passes the camera. Width in GUI pixels. */
    fun line(context: GuiGraphicsExtractor, from: Vec3, to: Vec3, color: Int, width: Float) {
        if (!ready) return
        lineInCameraSpace(context, cameraSpace(from), cameraSpace(to), color, width)
    }

    /** A line from the middle of the screen (the crosshair) to a world point. */
    fun lineFromCrosshair(context: GuiGraphicsExtractor, to: Vec3, color: Int, width: Float) {
        if (!ready) return
        lineInCameraSpace(context, Vector3f(0f, 0f, -2f), cameraSpace(to), color, width)
    }

    private fun lineInCameraSpace(context: GuiGraphicsExtractor, a: Vector3f, b: Vector3f, color: Int, width: Float) {
        // Cut away what is behind the near plane
        var start = a
        var end = b
        val near = -NEAR
        if (start.z >= near && end.z >= near) return
        if (start.z >= near) start = cut(start, end, near)
        if (end.z >= near) end = cut(end, start, near)
        val w = context.guiWidth()
        val h = context.guiHeight()
        val s = project(start, w, h) ?: return
        val e = project(end, w, h) ?: return
        line2d(context, s.x, s.y, e.x, e.y, color, width)
    }

    /** The point of the segment from [behind] to [front] on the plane z = [z]. */
    private fun cut(behind: Vector3f, front: Vector3f, z: Float): Vector3f {
        val t = (z - behind.z) / (front.z - behind.z)
        return Vector3f(behind.x + (front.x - behind.x) * t, behind.y + (front.y - behind.y) * t, z)
    }

    /** A solid line on the screen, as a thin rotated rectangle. */
    fun line2d(context: GuiGraphicsExtractor, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
        val dx = x2 - x1
        val dy = y2 - y1
        val length = hypot(dx, dy)
        // Lines far off screen are not worth drawing
        if (length < 0.5f || length > 20000f) return
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(x1, y1)
        pose.rotate(atan2(dy, dx))
        val half = max(0.5f, width / 2f)
        context.fill(0, (-half).roundToInt(), length.roundToInt(), max((-half).roundToInt() + 1, half.roundToInt()), color)
        pose.popMatrix()
    }

    /** The 12 edges of [box]. */
    fun boxOutline(context: GuiGraphicsExtractor, box: AABB, color: Int, width: Float) {
        val corners = corners(box)
        for ((i, j) in EDGES) line(context, corners[i], corners[j], color, width)
    }

    /** The silhouette of [box] filled, when all of it is in front of the camera. */
    fun filledBox(context: GuiGraphicsExtractor, box: AABB, color: Int) {
        if (!ready) return
        val w = context.guiWidth()
        val h = context.guiHeight()
        val points = corners(box).map { corner ->
            val camera = cameraSpace(corner)
            if (camera.z >= -NEAR) return
            project(camera, w, h) ?: return
        }
        fillHull(context, convexHull(points.map { it.x to it.y }), color)
    }

    /** A convex polygon of world points filled, when all of it is in front of the camera. */
    fun filledPolygon(context: GuiGraphicsExtractor, corners: List<Vec3>, color: Int) {
        if (!ready || corners.size < 3) return
        val w = context.guiWidth()
        val h = context.guiHeight()
        val points = corners.map { corner ->
            val camera = cameraSpace(corner)
            if (camera.z >= -NEAR) return
            project(camera, w, h) ?: return
        }
        fillHull(context, convexHull(points.map { it.x to it.y }), color)
    }

    /** Fills a convex shape on the screen with rows of one pixel. */
    private fun fillHull(context: GuiGraphicsExtractor, hull: List<Pair<Float, Float>>, color: Int) {
        if (hull.size < 3) return
        val w = context.guiWidth()
        val h = context.guiHeight()
        val top = max(0, hull.minOf { it.second }.toInt())
        val bottom = min(h, hull.maxOf { it.second }.toInt() + 1)
        for (y in top until bottom) {
            // The hull's width at the middle of this row of pixels
            val row = y + 0.5f
            var left = Float.MAX_VALUE
            var right = -Float.MAX_VALUE
            for (i in hull.indices) {
                val (ax, ay) = hull[i]
                val (bx, by) = hull[(i + 1) % hull.size]
                if ((ay <= row && by > row) || (by <= row && ay > row)) {
                    val x = ax + (row - ay) / (by - ay) * (bx - ax)
                    left = min(left, x)
                    right = max(right, x)
                }
            }
            if (right <= left) continue
            context.fill(max(0, left.roundToInt()), y, min(w, right.roundToInt()), y + 1, color)
        }
    }

    private fun corners(box: AABB) = listOf(
        Vec3(box.minX, box.minY, box.minZ), Vec3(box.maxX, box.minY, box.minZ),
        Vec3(box.maxX, box.minY, box.maxZ), Vec3(box.minX, box.minY, box.maxZ),
        Vec3(box.minX, box.maxY, box.minZ), Vec3(box.maxX, box.maxY, box.minZ),
        Vec3(box.maxX, box.maxY, box.maxZ), Vec3(box.minX, box.maxY, box.maxZ),
    )

    private val EDGES = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 4 to 5, 5 to 6, 6 to 7, 7 to 4, 0 to 4, 1 to 5, 2 to 6, 3 to 7)

    /** Andrew's monotone chain. */
    private fun convexHull(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val sorted = points.sortedWith(compareBy({ it.first }, { it.second }))
        if (sorted.size < 3) return sorted
        fun cross(o: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>) =
            (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)
        val lower = mutableListOf<Pair<Float, Float>>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0) lower.removeAt(lower.size - 1)
            lower += p
        }
        val upper = mutableListOf<Pair<Float, Float>>()
        for (p in sorted.reversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0) upper.removeAt(upper.size - 1)
            upper += p
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }
}
