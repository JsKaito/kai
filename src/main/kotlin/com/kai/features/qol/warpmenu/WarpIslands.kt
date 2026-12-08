package com.kai.features.qol.warpmenu

import com.kai.Kai
import com.kai.ui.anim.SmoothImage
import com.mojang.blaze3d.platform.NativeImage
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One fast travel destination: the name shown, the word after /warp, and where the middle of its portal goes on the
 * island, as shares (0..1) of the width and height of its picture. Islands with a single warp show no portal.
 */
class Warp(val name: String, val command: String, val x: Float, val y: Float)

/** A picture of an island: ARGB pixels, 0 where there is nothing. */
class IslandPicture(val pixels: IntArray, val width: Int, val height: Int) {
    fun solid(x: Int, y: Int) = x in 0 until width && y in 0 until height && pixels[y * width + x] ushr 24 >= 64
}

/**
 * An island of the map, laid out like Fancy Warp Menu: its top left corner on a 64 x 36 grid over the screen
 * ([gridX], [gridY]), its width as a share of the screen's width and its warps (the first is its spawn).
 * Its picture is a render of it ([image], in the mod's resources). [bottomEdge] is the share of the picture's bottom
 * where no portal goes (null: the usual one), and [boxHitbox] makes the whole box around the picture clickable (for
 * islands made of separate pieces).
 */
class Island(
    val name: String,
    val gridX: Int,
    val gridY: Int,
    val widthPercentage: Float,
    val warps: List<Warp>,
    val note: String? = null,
    val image: String,
    val bottomEdge: Float? = null,
    val boxHitbox: Boolean = false,
) {
    val id = name.lowercase().replace(Regex("[^a-z0-9]"), "_")

    @Volatile
    var picture: IslandPicture? = null

    private var smooth: SmoothImage? = null

    /** The picture to draw, smooth at any size, once it is loaded (render thread only). */
    fun smoothImage(): SmoothImage? {
        smooth?.let { return it }
        val picture = picture ?: return null
        return SmoothImage("warp_island_$id", picture.pixels, picture.width, picture.height).also { smooth = it }
    }

    /** Loads the render. */
    fun load() {
        val loaded = WarpIslands::class.java.getResourceAsStream("/assets/kai/warpmenu/islands/$image.png")?.use { stream ->
            NativeImage.read(stream).use { img ->
                val w = img.width
                IslandPicture(IntArray(w * img.height) { i -> img.getPixel(i % w, i / w) }, w, img.height)
            }
        } ?: error("Missing island picture $image")
        picture = loaded
    }
}

object WarpIslands {
    /** Fancy Warp Menu's grid over the screen. */
    const val GRID_COLUMNS = 64
    const val GRID_ROWS = 36

    /** Fancy Warp Menu's portal: 2% of the screen wide. */
    const val PORTAL_WIDTH = 0.02f

    private fun w(name: String, command: String, x: Float = 0.5f, y: Float = 0.5f) = Warp(name, command, x, y)

    val islands: List<Island> = listOf(
        // The Hub in the middle and the islands it leads to around it: combat up and to the left, mining up and to the
        // right, farming to the right, foraging down and to the left, the rest below. The pictures are the Hypixel
        // SkyBlock Wiki's renders of the islands (Fancy Warp Menu's for the Dungeon Hub)
        Island(
            "Hub", 22, 13, 0.30f,
            listOf(
                w("Spawn", "hub", .611f, .412f), w("Museum", "museum", .646f, .467f), w("Crypts", "crypts", .684f, .124f),
                w("Wizard", "wizard", .526f, .475f), w("Dark Auction", "da", .451f, .764f), w("Castle", "castle", .174f, .137f),
            ),
            image = "hub",
        ),
        // Combat
        Island(
            "Spider's Den", 10, 10, 0.15f,
            listOf(w("Spawn", "spider", .573f, .667f), w("Top", "top", .799f, .187f), w("Arachne", "arachne", .226f, .48f)),
            image = "spider_s_den",
        ),
        Island(
            "The End", 1, 1, 0.14f,
            listOf(w("Spawn", "end", .197f, .43f), w("Nest", "drag", .52f, .48f), w("Void", "void", .77f, .63f)),
            image = "the_end",
        ),
        Island(
            "Crimson Isle", 13, 0, 0.20f,
            listOf(w("Spawn", "isle", .146f, .744f), w("Skull", "skull", .625f, .346f), w("Tomb", "smold", .69f, .508f)),
            image = "crimson_isle",
        ),
        // Mining
        // Golemforge took the place of the Gold Mine: three separate pieces, one warp
        Island("Golemforge", 39, 7, 0.11f, listOf(w("Spawn", "golemforge")), image = "golemforge", boxHitbox = true),
        Island(
            "Deep Caverns", 47, 0, 0.12f,
            // Two columns, every name a little lower than the one before, so all six can be read; each stays on its
            // side of the island
            listOf(
                w("Spawn", "deep", .24f, .45f), w("Dwarven Mines", "dwarves", .74f, .27f), w("Forge", "forge", .74f, .55f),
                w("Glacite Tunnels", "basecamp", .24f, .17f), w("Crystal Hollows", "ch", .24f, .73f), w("Nucleus", "nucleus", .74f, .81f),
            ),
            image = "deep_caverns", bottomEdge = 0.04f,
        ),
        // Farming
        Island("The Barn", 44, 14, 0.10f, listOf(w("Spawn", "barn")), image = "the_barn"),
        Island(
            "Mushroom Desert", 53, 10, 0.16f, listOf(w("Spawn", "desert", .472f, .77f), w("Trapper", "trapper", .71f, .493f)),
            image = "mushroom_desert",
        ),
        // Foraging
        Island(
            "The Park", 12, 20, 0.13f,
            listOf(w("Spawn", "park", .872f, .827f), w("Cave", "howl", .664f, .433f), w("Jungle", "jungle", .432f, .12f)),
            image = "the_park",
        ),
        Island(
            "Moonglade Marsh", 1, 19, 0.14f, listOf(w("Spawn", "moonglade", .316f, .571f), w("Murkwater", "murkwater", .55f, .419f)),
            image = "moonglade_marsh",
        ),
        Island(
            "Torrhus Canyon", 10, 28, 0.13f,
            listOf(w("Spawn", "torrhus", .36f, .63f), w("Springs", "springs", .46f, .21f), w("Safari", "safari", .2f, .3f)),
            image = "torrhus_canyon",
        ),
        // The rest
        Island(
            "Jerry's Workshop", 29, 1, 0.12f, listOf(w("Spawn", "jerry")), note = "Only open during the Winter",
            image = "jerry_s_workshop",
        ),
        Island("Dungeon Hub", 22, 28, 0.03f, listOf(w("Spawn", "dungeons")), image = "dungeon_hub"),
        Island("The Rift", 27, 28, 0.12f, listOf(w("Spawn", "rift")), image = "the_rift"),
        Island("Island", 36, 26, 0.07f, listOf(w("Spawn", "home")), image = "home", boxHitbox = true),
        Island("Garden", 40, 31, 0.08f, listOf(w("Spawn", "garden")), image = "garden"),
        // Fishing: the boat in the Hub sails to both
        Island("Backwater Bayou", 47, 28, 0.08f, listOf(w("Spawn", "bayou")), image = "backwater_bayou"),
        Island("Lotus Atoll", 56, 27, 0.08f, listOf(w("Spawn", "lotus")), image = "lotus_atoll"),
    )

    /** How the islands are reached from each other, drawn as gray dotted lines between them. */
    val routes: List<Pair<String, String>> = listOf(
        "Hub" to "Island", "Island" to "Garden",
        "Hub" to "Spider's Den", "Spider's Den" to "The End", "Spider's Den" to "Crimson Isle",
        "Hub" to "Golemforge", "Golemforge" to "Deep Caverns",
        "Hub" to "The Barn", "The Barn" to "Mushroom Desert",
        "Hub" to "The Park", "The Park" to "Moonglade Marsh", "Moonglade Marsh" to "Torrhus Canyon",
        "Hub" to "Backwater Bayou", "Hub" to "Lotus Atoll",
        "Hub" to "Dungeon Hub", "Hub" to "The Rift", "Hub" to "Jerry's Workshop",
    )

    private val building = AtomicBoolean(false)

    /** Loads every island in the background, the first time the map is needed. */
    fun prepare() {
        if (!building.compareAndSet(false, true)) return
        Thread({
            for (island in islands) {
                try {
                    island.load()
                } catch (e: Exception) {
                    Kai.logger.warn("Could not load the warp menu island ${island.name}", e)
                }
            }
        }, "Kai-WarpIslands").apply { isDaemon = true }.start()
    }
}
