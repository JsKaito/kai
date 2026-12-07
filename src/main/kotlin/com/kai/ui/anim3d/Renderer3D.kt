package com.kai.ui.anim3d

import com.kai.ui.anim.PixelSprite
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import org.joml.Matrix3x2f
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(x * x + y * y + z * z)

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        fun lerp(a: Vec3, b: Vec3, t: Float) = Vec3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
    }
}

/**
 * Where a part of a model is: scaled and turned about [pivot] (X first, then Y, then Z, in radians), moved by
 * [offset], then placed by its [parent]. Like a bone of a Minecraft entity model.
 */
class Transform(
    var pivot: Vec3 = Vec3.ZERO,
    var rotX: Float = 0f,
    var rotY: Float = 0f,
    var rotZ: Float = 0f,
    var offset: Vec3 = Vec3.ZERO,
    var scale: Float = 1f,
    var parent: Transform? = null,
) {
    fun apply(p: Vec3): Vec3 {
        val local = rotate((p - pivot) * scale) + pivot + offset
        return parent?.apply(local) ?: local
    }

    private fun rotate(p: Vec3): Vec3 {
        var x = p.x
        var y = p.y
        var z = p.z
        if (rotX != 0f) {
            val c = cos(rotX)
            val s = sin(rotX)
            val ny = y * c - z * s
            z = y * s + z * c
            y = ny
        }
        if (rotY != 0f) {
            val c = cos(rotY)
            val s = sin(rotY)
            val nx = x * c + z * s
            z = -x * s + z * c
            x = nx
        }
        if (rotZ != 0f) {
            val c = cos(rotZ)
            val s = sin(rotZ)
            val nx = x * c - y * s
            y = x * s + y * c
            x = nx
        }
        return Vec3(x, y, z)
    }
}

/** What a face is painted with: part of a texture, or one color. */
sealed interface Surface

class TextureSurface(val texture: () -> Identifier, val u: Int, val v: Int, val w: Int, val h: Int, val texW: Int, val texH: Int) : Surface {
    constructor(sprite: PixelSprite, u: Int, v: Int, w: Int, h: Int) :
        this(sprite::texture, u, v, w, h, sprite.width, sprite.height)
}

class ColorSurface(val color: Int) : Surface

/** The six faces of a box, as seen from outside. */
enum class Face { FRONT, BACK, LEFT, RIGHT, TOP, BOTTOM }

/**
 * Where a face of a [w] x [h] x [d] box is on a texture laid out like Minecraft entity models, starting at
 * ([u], [v]): u, v, width, height. LEFT is the -x side (the model's right when it faces you).
 */
fun faceRect(face: Face, u: Int, v: Int, w: Int, h: Int, d: Int): List<Int> = when (face) {
    Face.TOP -> listOf(u + d, v, w, d)
    Face.BOTTOM -> listOf(u + d + w, v, w, d)
    Face.LEFT -> listOf(u, v + d, d, h)
    Face.FRONT -> listOf(u + d, v + d, w, h)
    Face.RIGHT -> listOf(u + d + w, v + d, d, h)
    Face.BACK -> listOf(u + 2 * d + w, v + d, w, h)
}

/** A texture laid out like a Minecraft entity texture: a vanilla one, or a player head's skin. */
class ModelTexture(val id: Identifier, val width: Int, val height: Int)

/**
 * The texture of a box of [w] x [h] x [d] texels: all six faces painted by [paint] onto one sheet, laid out like a
 * Minecraft entity texture. [paint] gets each face with x, y from that face's top left corner, as seen from outside.
 */
class BoxTexture(name: String, val w: Int, val h: Int, val d: Int, paint: (face: Face, x: Int, y: Int) -> Int) {
    private fun origin(face: Face): Pair<Int, Int> = when (face) {
        Face.TOP -> d to 0
        Face.BOTTOM -> d + w to 0
        Face.LEFT -> 0 to d
        Face.FRONT -> d to d
        Face.RIGHT -> d + w to d
        Face.BACK -> 2 * d + w to d
    }

    private fun size(face: Face): Pair<Int, Int> = when (face) {
        Face.TOP, Face.BOTTOM -> w to d
        Face.LEFT, Face.RIGHT -> d to h
        Face.FRONT, Face.BACK -> w to h
    }

    private val faceAt: Array<Face?>

    init {
        val sheetW = 2 * d + 2 * w
        val sheetH = d + h
        faceAt = arrayOfNulls(sheetW * sheetH)
        for (face in Face.entries) {
            val (ox, oy) = origin(face)
            val (fw, fh) = size(face)
            for (y in 0 until fh) for (x in 0 until fw) faceAt[(oy + y) * sheetW + ox + x] = face
        }
    }

    val sprite = PixelSprite(name, 2 * d + 2 * w, d + h) { x, y ->
        val face = faceAt[y * (2 * d + 2 * w) + x] ?: return@PixelSprite 0
        val (ox, oy) = origin(face)
        paint(face, x - ox, y - oy)
    }

    fun surface(face: Face): Surface {
        val (ox, oy) = origin(face)
        val (fw, fh) = size(face)
        return TextureSurface(sprite, ox, oy, fw, fh)
    }
}

/**
 * Draws Minecraft-style models - boxes and flat textured quads - in 3D through the ordinary GUI.
 *
 * The camera is orthographic. A flat quad seen through an orthographic camera is a parallelogram, and a 2D affine
 * matrix turns a rectangle into any parallelogram, so each face is one normal blit with a matrix in front of it.
 * The GUI has no depth buffer, so faces are collected first and drawn back to front (the painter's algorithm); faces
 * turned away from the camera are skipped. Faces are lit like Minecraft blocks: tops brightest, then the
 * front/back, then the sides, bottoms darkest.
 *
 * World units are texels: one Minecraft pixel. Y is up and the camera looks from +Z towards -Z, turned by [yaw]
 * and tilted down by [pitch].
 */
class Renderer3D {
    var yaw = 0f
    var pitch = 0f

    /** GUI pixels per texel. */
    var unit = 4f

    /** Screen point where [focus] appears. */
    var centerX = 0f
    var centerY = 0f
    var focus: Vec3 = Vec3.ZERO

    private var cy = 1f
    private var sy = 0f
    private var cp = 1f
    private var sp = 0f

    private class DrawFace(
        val ox: Float, val oy: Float,
        val ux: Float, val uy: Float,
        val vx: Float, val vy: Float,
        val depth: Float,
        val surface: Surface,
        val color: Int,
    )

    private val faces = ArrayList<DrawFace>()

    /** Call once per frame after setting the camera, before adding anything. */
    fun begin() {
        cy = cos(yaw)
        sy = sin(yaw)
        cp = cos(pitch)
        sp = sin(pitch)
        faces.clear()
    }

    /** A world point on the screen: x, y in GUI pixels, and its depth (bigger = nearer the camera). */
    fun project(p: Vec3): Vec3 {
        val dx = p.x - focus.x
        val dy = p.y - focus.y
        val dz = p.z - focus.z
        val x1 = dx * cy + dz * sy
        val z1 = -dx * sy + dz * cy
        val y2 = dy * cp - z1 * sp
        val z2 = dy * sp + z1 * cp
        return Vec3(centerX + x1 * unit, centerY - y2 * unit, z2)
    }

    /**
     * A quad: [origin] is the corner at the texture's top left, [u] runs along the texture's top edge, [v] down its
     * left edge (all in the part's own space, placed by [transform]). [tint] multiplies the texture (with alpha).
     */
    fun quad(
        origin: Vec3,
        u: Vec3,
        v: Vec3,
        surface: Surface,
        transform: Transform? = null,
        tint: Int = -1,
        doubleSided: Boolean = false,
        lit: Boolean = true,
        bias: Float = 0f,
    ) {
        val o = transform?.apply(origin) ?: origin
        val ou = (transform?.apply(origin + u) ?: (origin + u)) - o
        val ov = (transform?.apply(origin + v) ?: (origin + v)) - o
        val normal = ov.cross(ou)
        val length = normal.length()
        if (length < 1e-5f) return
        val n = normal * (1f / length)
        // Facing the camera?
        val facing = n.y * sp + (-n.x * sy + n.z * cy) * cp
        if (facing <= 0f && !doubleSided) return

        val p0 = project(o)
        val pu = project(o + ou)
        val pv = project(o + ov)
        val centre = project(o + ou * 0.5f + ov * 0.5f)

        val shade = if (lit) shade(n) * (if (facing <= 0f) 0.7f else 1f) else 1f
        faces += DrawFace(
            p0.x, p0.y,
            pu.x - p0.x, pu.y - p0.y,
            pv.x - p0.x, pv.y - p0.y,
            centre.z + bias,
            surface,
            multiply(tint, shade),
        )
    }

    /** Light on a face, by which way it points: like Minecraft's block shading. */
    private fun shade(n: Vec3): Float {
        val up = if (n.y > 0) n.y * n.y else n.y * n.y * 0.5f
        return (n.x * n.x * 0.62f + n.z * n.z * 0.82f + up).coerceIn(0.35f, 1f)
    }

    /**
     * A box from ([x], [y], [z]) of [w] x [h] x [d] texels, textured by [texture] (made for the same size) or one
     * [color]. [skip] leaves faces out.
     */
    fun box(
        x: Float, y: Float, z: Float,
        w: Float, h: Float, d: Float,
        texture: BoxTexture? = null,
        color: Int = -1,
        transform: Transform? = null,
        tint: Int = -1,
        doubleSided: Boolean = false,
        skip: Set<Face> = emptySet(),
        bias: Float = 0f,
    ) {
        val x1 = x + w
        val y1 = y + h
        val z1 = z + d
        fun surface(face: Face): Surface = texture?.surface(face) ?: ColorSurface(color)
        fun add(face: Face, o: Vec3, u: Vec3, v: Vec3) {
            if (face !in skip) quad(o, u, v, surface(face), transform, tint, doubleSided, bias = bias)
        }
        add(Face.FRONT, Vec3(x, y1, z1), Vec3(w, 0f, 0f), Vec3(0f, -h, 0f))
        add(Face.BACK, Vec3(x1, y1, z), Vec3(-w, 0f, 0f), Vec3(0f, -h, 0f))
        add(Face.RIGHT, Vec3(x1, y1, z1), Vec3(0f, 0f, -d), Vec3(0f, -h, 0f))
        add(Face.LEFT, Vec3(x, y1, z), Vec3(0f, 0f, d), Vec3(0f, -h, 0f))
        add(Face.TOP, Vec3(x, y1, z), Vec3(w, 0f, 0f), Vec3(0f, 0f, d))
        add(Face.BOTTOM, Vec3(x, y, z1), Vec3(w, 0f, 0f), Vec3(0f, 0f, -d))
    }

    /**
     * A box textured like a Minecraft entity model part: the [w] x [h] x [d] cube's faces read from [texture]
     * starting at ([u], [v]), in the same layout as vanilla models and player skins. [inflate] grows the box on
     * every side without changing its texture, like armor layers and a skin's hat layer.
     */
    fun modelBox(
        x: Float, y: Float, z: Float,
        w: Int, h: Int, d: Int,
        texture: ModelTexture,
        u: Int, v: Int,
        inflate: Float = 0f,
        transform: Transform? = null,
        tint: Int = -1,
        bias: Float = 0f,
        doubleSided: Boolean = false,
    ) {
        val x0 = x - inflate
        val y0 = y - inflate
        val z0 = z - inflate
        val bw = w + 2 * inflate
        val bh = h + 2 * inflate
        val bd = d + 2 * inflate
        val x1 = x0 + bw
        val y1 = y0 + bh
        val z1 = z0 + bd
        fun add(face: Face, o: Vec3, du: Vec3, dv: Vec3) {
            val (fu, fv, fw, fh) = faceRect(face, u, v, w, h, d)
            val surface = TextureSurface({ texture.id }, fu, fv, fw, fh, texture.width, texture.height)
            quad(o, du, dv, surface, transform, tint, doubleSided, bias = bias)
        }
        add(Face.FRONT, Vec3(x0, y1, z1), Vec3(bw, 0f, 0f), Vec3(0f, -bh, 0f))
        add(Face.BACK, Vec3(x1, y1, z0), Vec3(-bw, 0f, 0f), Vec3(0f, -bh, 0f))
        add(Face.RIGHT, Vec3(x1, y1, z1), Vec3(0f, 0f, -bd), Vec3(0f, -bh, 0f))
        add(Face.LEFT, Vec3(x0, y1, z0), Vec3(0f, 0f, bd), Vec3(0f, -bh, 0f))
        add(Face.TOP, Vec3(x0, y1, z0), Vec3(bw, 0f, 0f), Vec3(0f, 0f, bd))
        add(Face.BOTTOM, Vec3(x0, y0, z1), Vec3(bw, 0f, 0f), Vec3(0f, 0f, -bd))
    }

    /** Draws everything added since [begin], far to near. */
    fun flush(context: GuiGraphicsExtractor) {
        faces.sortBy { it.depth }
        val pose = context.pose()
        for (face in faces) {
            // Skip faces seen edge-on
            if (abs(face.ux * face.vy - face.uy * face.vx) < 0.3f) continue
            if ((face.color ushr 24) < 3) continue

            // Grow each face by a fraction of a pixel so neighbouring faces leave no hairline gaps
            val uLen = sqrt(face.ux * face.ux + face.uy * face.uy).coerceAtLeast(0.001f)
            val vLen = sqrt(face.vx * face.vx + face.vy * face.vy).coerceAtLeast(0.001f)
            val grow = 0.3f
            val ux = face.ux * (1 + 2 * grow / uLen)
            val uy = face.uy * (1 + 2 * grow / uLen)
            val vx = face.vx * (1 + 2 * grow / vLen)
            val vy = face.vy * (1 + 2 * grow / vLen)
            val ox = face.ox - face.ux / uLen * grow - face.vx / vLen * grow
            val oy = face.oy - face.uy / uLen * grow - face.vy / vLen * grow

            pose.pushMatrix()
            when (val surface = face.surface) {
                is TextureSurface -> {
                    pose.mul(Matrix3x2f(ux / surface.w, uy / surface.w, vx / surface.h, vy / surface.h, ox, oy))
                    context.blit(
                        RenderPipelines.GUI_TEXTURED, surface.texture(), 0, 0,
                        surface.u.toFloat(), surface.v.toFloat(), surface.w, surface.h, surface.texW, surface.texH, face.color,
                    )
                }
                is ColorSurface -> {
                    pose.mul(Matrix3x2f(ux, uy, vx, vy, ox, oy))
                    context.fill(0, 0, 1, 1, multiplyColor(surface.color, face.color))
                }
            }
            pose.popMatrix()
        }
        faces.clear()
    }

    companion object {
        /** [color] with its RGB darkened by [shade]. */
        fun multiply(color: Int, shade: Float): Int {
            val a = (color ushr 24) and 0xFF
            val r = (((color shr 16) and 0xFF) * shade).toInt().coerceIn(0, 255)
            val g = (((color shr 8) and 0xFF) * shade).toInt().coerceIn(0, 255)
            val b = ((color and 0xFF) * shade).toInt().coerceIn(0, 255)
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        /** Two ARGB colors multiplied channel by channel. */
        fun multiplyColor(a: Int, b: Int): Int {
            fun ch(shift: Int) = (((a ushr shift) and 0xFF) * ((b ushr shift) and 0xFF) / 255) shl shift
            return ch(24) or ch(16) or ch(8) or ch(0)
        }
    }
}
