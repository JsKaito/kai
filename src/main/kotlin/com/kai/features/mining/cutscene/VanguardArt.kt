package com.kai.features.mining.cutscene

import com.kai.Kai
import com.kai.ui.ItemIcons
import com.kai.ui.anim.Pixel.lerpColor
import com.kai.ui.anim.Pixel.rgb
import com.kai.ui.anim3d.ColorSurface
import com.kai.ui.anim3d.ModelTexture
import com.kai.ui.anim3d.Renderer3D
import com.kai.ui.anim3d.TextureSurface
import com.kai.ui.anim3d.Transform
import com.kai.ui.anim3d.Vec3
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import kotlin.math.PI

/**
 * The 3D models of the Vanguard cutscene, built like Minecraft entity models and textured with real textures:
 *
 * - The Vanguard Corpse: a body of Vanguard Armor, which is leather armor dyed 53, 136, 255 (the game's own leather armor textures, tinted), and the Vanguard Helmet, a
 *   player head with its real skin. It sits slumped with its legs out in front, like in game.
 * - The drops that get a moment: the Frostbitten Dye, the Shattered Locket and the Caged Wisp are player heads in
 *   SkyBlock, drawn as heads with their real skins (from Hypixel's item data); the Skeleton Key is a flat item, so
 *   like every flat item in Minecraft it is its texture extruded one texel thick.
 */
object VanguardArt {
    /** The dye color of Vanguard Armor. */
    val VANGUARD_BLUE = rgb(0x3588FF)

    private fun vanilla(path: String) = Identifier.withDefaultNamespace(path)
    private fun own(path: String) = Identifier.fromNamespaceAndPath(Kai.MOD_ID, path)

    private val leather = ModelTexture(vanilla("textures/entity/equipment/humanoid/leather.png"), 64, 32)
    private val leatherOverlay = ModelTexture(vanilla("textures/entity/equipment/humanoid/leather_overlay.png"), 64, 32)
    private val leggings = ModelTexture(vanilla("textures/entity/equipment/humanoid_leggings/leather.png"), 64, 32)
    private val leggingsOverlay = ModelTexture(vanilla("textures/entity/equipment/humanoid_leggings/leather_overlay.png"), 64, 32)
    private val helmet = ModelTexture(own("textures/skin/vanguard_helmet.png"), 64, 64)

    /** Drops that are player heads in SkyBlock, with their real skins. */
    private val headSkins = mapOf(
        "DYE_FROSTBITTEN" to ModelTexture(own("textures/skin/dye_frostbitten.png"), 64, 64),
        "SHATTERED_PENDANT" to ModelTexture(own("textures/skin/shattered_pendant.png"), 64, 64),
        "CAGED_WISP" to ModelTexture(own("textures/skin/caged_wisp.png"), 64, 64),
        "FROZEN_SCUTE" to ModelTexture(own("textures/skin/frozen_scute.png"), 64, 64),
        "DWARVEN_OS_METALLIC_MINIS" to ModelTexture(own("textures/skin/dwarven_os_metallic_minis.png"), 64, 64),
    )

    const val SKELETON_KEY = "SKELETON_KEY"

    // ---- The corpse ----

    /** How the corpse moves: [jolt] when something comes out of it. */
    class CorpsePose(val jolt: Float = 0f)

    /** The corpse's parts, placed for this frame; the scene reads where to put the key. */
    class Corpse(val body: Transform, val head: Transform) {
        /** The middle of the chest, where drops come out. */
        val chest: Vec3 get() = body.apply(Vec3(0f, HIP_Y + 7f, 2f))

        /** Where the key goes in, upright: the vertical slit of the helmet's T visor, on the front of the hat layer. */
        val keySlot: Vec3 get() = head.apply(Vec3(0f, SLIT_Y, 4.5f))

        /** Where the turned key ends up, lying flat: the middle of the visor's horizontal line. */
        val keyhole: Vec3 get() = head.apply(Vec3(0f, VISOR_Y, 4.5f))

        /**
         * How much the visor line leans on the screen's plane (radians, like a Z turn), so the turned key can lie
         * along it.
         */
        val visorRoll: Float
            get() {
                val along = head.apply(Vec3(1f, VISOR_Y, 4.5f)) - head.apply(Vec3(0f, VISOR_Y, 4.5f))
                return kotlin.math.atan2(along.y, along.x)
            }
    }

    private const val HIP_Y = 6f
    private const val SHOULDER_Y = HIP_Y + 10f
    private const val HEAD_Y = HIP_Y + 12f

    /** The height of the helmet's horizontal visor line (rows 3-4 of the skin's face, from the top). */
    private const val VISOR_Y = HEAD_Y + 4.6f

    /**
     * Where the upright key goes in and stays while it turns: right at the top of the visor's gap (the gap in the
     * hat layer is columns 3-4 from row 4 down, under the line on row 3; on the 9-texel hat each row is 1.125
     * texels), so the key's top reaches the gap's highest pixel.
     */
    private const val SLIT_Y = HEAD_Y + 3.4f

    /**
     * Adds the corpse, sitting with its hips at the origin's height [HIP_Y] and facing +z. Vanilla model sizes:
     * an 8 x 12 x 4 body, 4 x 12 x 4 arms and legs, an 8-cube head; armor one texel bigger on every side
     * (leggings half a texel), the hat layer of the head half a texel.
     */
    fun corpse(renderer: Renderer3D, root: Transform, pose: CorpsePose, tint: Int): Corpse {
        val dyed = Renderer3D.multiplyColor(tint, VANGUARD_BLUE)

        // Legs straight out in front, slightly apart: their boot soles face you
        for (side in listOf(-1f, 1f)) {
            val leg = Transform(pivot = Vec3(2 * side, HIP_Y, 0f), rotX = -PI.toFloat() / 2 + 0.08f, rotY = 0.16f * side, parent = root)
            val x = 2 * side - 2
            renderer.modelBox(x, HIP_Y - 12, -2f, 4, 12, 4, leggings, 0, 16, inflate = 0.5f, transform = leg, tint = dyed)
            renderer.modelBox(x, HIP_Y - 12, -2f, 4, 12, 4, leggingsOverlay, 0, 16, inflate = 0.51f, transform = leg, tint = tint, bias = 0.01f)
            renderer.modelBox(x, HIP_Y - 12, -2f, 4, 12, 4, leather, 0, 16, inflate = 1f, transform = leg, tint = dyed, bias = 0.02f)
            renderer.modelBox(x, HIP_Y - 12, -2f, 4, 12, 4, leatherOverlay, 0, 16, inflate = 1.01f, transform = leg, tint = tint, bias = 0.03f)
        }

        // The body leans back, slumped
        val body = Transform(pivot = Vec3(0f, HIP_Y, 0f), rotX = -0.2f - pose.jolt * 0.12f, parent = root)
        renderer.modelBox(-4f, HIP_Y, -2f, 8, 12, 4, leggings, 16, 16, inflate = 0.5f, transform = body, tint = dyed)
        renderer.modelBox(-4f, HIP_Y, -2f, 8, 12, 4, leather, 16, 16, inflate = 1f, transform = body, tint = dyed, bias = 0.02f)
        renderer.modelBox(-4f, HIP_Y, -2f, 8, 12, 4, leatherOverlay, 16, 16, inflate = 1.01f, transform = body, tint = tint, bias = 0.03f)

        // Arms hanging by its sides: only the armor, no armor stand under it
        for (side in listOf(-1f, 1f)) {
            val arm = Transform(pivot = Vec3(5 * side, SHOULDER_Y, 0f), rotX = 0.22f, rotZ = 0.1f * side + pose.jolt * 0.25f * side, parent = body)
            val x = if (side < 0) -8f else 4f
            renderer.modelBox(x, SHOULDER_Y - 10, -2f, 4, 12, 4, leather, 40, 16, inflate = 1f, transform = arm, tint = dyed, bias = 0.02f)
            renderer.modelBox(x, SHOULDER_Y - 10, -2f, 4, 12, 4, leatherOverlay, 40, 16, inflate = 1.01f, transform = arm, tint = tint, bias = 0.03f)
        }

        // The Vanguard Helmet, a player head, a little bigger than a head as on an armor stand, tipped to one side
        val head = Transform(
            pivot = Vec3(0f, HEAD_Y, 0f),
            rotX = 0.16f - pose.jolt * 0.15f,
            rotZ = -0.12f + pose.jolt * 0.2f,
            scale = 1.12f,
            parent = body,
        )
        playerHead(renderer, helmet, -4f, HEAD_Y, -4f, head, tint)
        return Corpse(body, head)
    }

    /** A player head: the 8-cube with its skin, and the hat layer half a texel bigger. */
    private fun playerHead(renderer: Renderer3D, skin: ModelTexture, x: Float, y: Float, z: Float, transform: Transform, tint: Int) {
        renderer.modelBox(x, y, z, 8, 8, 8, skin, 0, 0, transform = transform, tint = tint)
        renderer.modelBox(x, y, z, 8, 8, 8, skin, 32, 0, inflate = 0.5f, transform = transform, tint = tint, bias = 0.05f, doubleSided = true)
    }

    // ---- Drops ----

    /**
     * A drop as a 3D model, [size] texels tall, its middle at [center], turned [spin] radians about the vertical.
     * Heads are drawn with their skin; flat items (the Skeleton Key, gems, plates, keys...) as Minecraft draws them,
     * their 16 x 16 texture extruded one texel thick. Only an item with no texture at all falls back to a card.
     */
    fun drop(renderer: Renderer3D, id: String, center: Vec3, size: Float, spin: Float, tilt: Float, tint: Int) {
        val skin = headSkins[id]
        if (skin != null) {
            val transform = Transform(pivot = Vec3.ZERO, rotX = tilt, rotY = spin, scale = size / 8f, offset = center)
            playerHead(renderer, skin, -4f, -4f, -4f, transform, tint)
            return
        }
        val transform = Transform(pivot = Vec3(0f, 8f, 0f), rotX = tilt, rotY = spin, scale = size / 16f, offset = center - Vec3(0f, 8f, 0f))
        if (id == SKELETON_KEY) {
            key(renderer, transform, tint) { false }
            return
        }
        val pixels = iconPixels(id)
        if (pixels != null) {
            extruded(renderer, transform, tint, { x, y -> pixels.getOrNull(y * 16 + x)?.takeIf { (it ushr 24) > 40 } }) { false }
            return
        }
        val half = size / 2
        val card = Transform(pivot = center, rotY = spin)
        val icon = ItemIcons.get(id)
        val surface = if (icon != null) TextureSurface({ icon }, 0, 0, 16, 16, 16, 16) else ColorSurface(rgb(0x6B7F94))
        renderer.quad(Vec3(center.x - half, center.y + half, center.z), Vec3(size, 0f, 0f), Vec3(0f, -size, 0f), surface, card, tint, doubleSided = true, lit = false)
    }

    /** The 16 x 16 pixels (ARGB) of an item's icon, read once from the mod's textures; null if it has none. */
    private val iconCache = mutableMapOf<String, IntArray?>()

    private fun iconPixels(id: String): IntArray? = iconCache.getOrPut(id) {
        val icon = ItemIcons.get(id) ?: return@getOrPut null
        runCatching {
            Minecraft.getInstance().resourceManager.getResource(icon).orElse(null)?.open()?.use { stream ->
                NativeImage.read(stream).use { image ->
                    if (image.width != 16 || image.height != 16) return@use null
                    IntArray(256) { image.getPixel(it % 16, it / 16) }
                }
            }
        }.getOrNull()
    }

    /**
     * Adds a 16 x 16 item texture extruded one texel thick, as Minecraft draws flat items: its two sides in runs of
     * same-colored pixels, and the edge of every pixel whose neighbor is empty. In the item's own space it stands
     * on y 0, 16 tall, centered on x. Rows in [gone] are left out.
     */
    fun extruded(renderer: Renderer3D, transform: Transform, tint: Int, colorAt: (x: Int, y: Int) -> Int?, gone: (row: Int) -> Boolean) {
        fun color(x: Int, y: Int): Int? = if (y !in 0 until 16 || x !in 0 until 16) null else colorAt(x, y)
        for (y in 0 until 16) {
            if (gone(y)) continue
            val top = 16f - y
            var x = 0
            while (x < 16) {
                val c = color(x, y)
                if (c == null) {
                    x++
                    continue
                }
                var end = x + 1
                while (end < 16 && color(end, y) == c) end++
                val left = x - 8f
                val length = (end - x).toFloat()
                val surface = ColorSurface(c or 0xFF000000.toInt())
                renderer.quad(Vec3(left, top, 0.5f), Vec3(length, 0f, 0f), Vec3(0f, -1f, 0f), surface, transform, tint)
                renderer.quad(Vec3(left + length, top, -0.5f), Vec3(-length, 0f, 0f), Vec3(0f, -1f, 0f), surface, transform, tint)
                x = end
            }
            for (px in 0 until 16) {
                val c = color(px, y) ?: continue
                val edge = ColorSurface(lerpColor(c or 0xFF000000.toInt(), rgb(0x10161E), 0.3f))
                val x0 = px - 8f
                val x1 = x0 + 1
                val y1 = top
                val y0 = top - 1
                fun empty(nx: Int, ny: Int) = color(nx, ny) == null || gone(ny)
                if (empty(px, y - 1)) renderer.quad(Vec3(x0, y1, -0.5f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f), edge, transform, tint)
                if (empty(px, y + 1)) renderer.quad(Vec3(x0, y0, 0.5f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f), edge, transform, tint)
                if (empty(px - 1, y)) renderer.quad(Vec3(x0, y1, -0.5f), Vec3(0f, 0f, 1f), Vec3(0f, -1f, 0f), edge, transform, tint)
                if (empty(px + 1, y)) renderer.quad(Vec3(x1, y1, 0.5f), Vec3(0f, 0f, -1f), Vec3(0f, -1f, 0f), edge, transform, tint)
            }
        }
    }

    // ---- The Skeleton Key ----

    /**
     * The Skeleton Key, pixel for pixel from its item texture (the wiki's icon): a skull bow on top with orange eyes,
     * an ice blade below with the teeth at the bottom.
     */
    private val KEY_ROWS = listOf(
        ".....AAAAAB.....",
        "....ACDDEFCB....",
        "....AEFFFFFB....",
        "....AFGCCGCB....",
        "....AFCDFCFB....",
        ".....HCHHCB.....",
        ".....BHIIHB.....",
        ".....HBJIBH.....",
        "......KJJL......",
        "......KMJL......",
        "......KNML......",
        "......KOMJKK....",
        "......KOONNL....",
        "......KONLL.....",
        "......KNNNMK....",
        "......LLLLLL....",
    )
    private val KEY_PALETTE = mapOf(
        'A' to rgb(0x454A42), 'B' to rgb(0x292828), 'C' to rgb(0x525A51), 'D' to rgb(0xA19E94),
        'E' to rgb(0x85837A), 'F' to rgb(0x6C716B), 'G' to rgb(0xFF9951), 'H' to rgb(0x373B35),
        'I' to rgb(0x5C91F4), 'J' to rgb(0x8EB8FE), 'K' to rgb(0x4A7CDA), 'L' to rgb(0x164AAE),
        'M' to rgb(0xA9C8FF), 'N' to rgb(0xCEDFFF), 'O' to rgb(0xF0F5FF),
    )
    const val KEY_SIZE = 16

    private fun keyColor(x: Int, y: Int): Int? =
        if (y !in 0 until KEY_SIZE || x !in 0 until KEY_SIZE) null else KEY_PALETTE[KEY_ROWS[y][x]]

    /** One key pixel, with its place in the key's own space (blade tip at y 0, bow on top, centered on x). */
    class KeyPixel(val x: Int, val y: Int, val color: Int) {
        val position get() = Vec3(x - 7.5f, 15.5f - y, 0f)
    }

    val keyPixels: List<KeyPixel> = buildList {
        for (y in 0 until KEY_SIZE) for (x in 0 until KEY_SIZE) keyColor(x, y)?.let { add(KeyPixel(x, y, it)) }
    }

    /** Adds the Skeleton Key, extruded; rows in [gone] are left out. */
    fun key(renderer: Renderer3D, transform: Transform, tint: Int, gone: (row: Int) -> Boolean) =
        extruded(renderer, transform, tint, ::keyColor, gone)
}
