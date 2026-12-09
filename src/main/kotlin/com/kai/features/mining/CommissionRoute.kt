package com.kai.features.mining

import com.google.gson.JsonParser
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.SkyBlockUtils
import com.kai.utils.render.WorldProjection
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.PriorityQueue
import kotlin.math.roundToInt

/**
 * Glacite Tunnels commission routes, like SkyHanni's Tunnels Maps. When one of your commissions is to mine something
 * (a gemstone like Peridot, or Umber, Tungsten, Mithril...), the closest place to mine it gets a waypoint and a line
 * that follows the tunnels to it.
 *
 * The tunnels are a graph of walkable points (SkyHanni-REPO's GLACITE_TUNNELS island graph, bundled) where the points
 * that are ore spots have the ore's name. The route is the shortest path along the graph from the point closest to the
 * player to the closest ore spot of any unfinished commission.
 */
@KaiModule
object CommissionRoute {
    private val config get() = Kai.config.mining.commissions

    private class Node(val pos: Vec3, val name: String?, val neighbours: IntArray)

    private val graph: Map<Int, Node> by lazy {
        runCatching {
            val text = CommissionRoute::class.java.getResourceAsStream("/assets/kai/repo/mining/glacite_tunnels_graph.json")!!
                .bufferedReader().use { it.readText() }
            JsonParser.parseString(text).asJsonObject.getAsJsonArray("nodes").associate { element ->
                val node = element.asJsonObject
                val p = node.getAsJsonArray("p")
                node.get("i").asInt to Node(
                    Vec3(p[0].asDouble + 0.5, p[1].asDouble, p[2].asDouble + 0.5),
                    node.get("name")?.asString,
                    node.getAsJsonArray("n").map { it.asInt }.toIntArray(),
                )
            }
        }.onFailure { Kai.logger.warn("Could not load the Glacite Tunnels graph", it) }.getOrDefault(emptyMap())
    }

    /** The route to draw (from the player's closest point to the ore spot), and what it leads to. */
    private var path: List<Vec3> = emptyList()
    private var goalName = ""
    private var ticks = 0

    private fun inTunnels(): Boolean {
        if (!SkyBlockUtils.inSkyBlock || SkyBlockUtils.currentIsland != "mining_3") return false
        val area = SkyBlockUtils.currentArea ?: return false
        return "Glacite" in area || area == "Dwarven Base Camp" || area == "Fossil Research Center"
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        path = emptyList()
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (ticks++ % 10 != 0) return
        if (!config.route || !inTunnels()) {
            path = emptyList()
            return
        }
        val player = Minecraft.getInstance().player ?: return
        val wanted = wantedOres()
        if (wanted.isEmpty()) {
            path = emptyList()
            return
        }
        val position = player.position()
        val start = graph.entries.minByOrNull { it.value.pos.distanceToSqr(position) } ?: return
        if (start.value.pos.distanceToSqr(position) > MAX_START_DISTANCE * MAX_START_DISTANCE) {
            path = emptyList()
            return
        }
        compute(start.key, wanted)
    }

    /** Names of the ore spots the unfinished commissions ask for: "Peridot Gemstone Collector" -> "Peridot Gemstone". */
    private fun wantedOres(): Set<String> {
        val ores = graph.values.mapNotNull { it.name }.toSet()
        return CommissionsOverlay.readCommissions().filter { !it.done }
            .map { it.name.removeSuffix(" Collector").removeSuffix(" Miner").trim() }
            .filter { it in ores }.toSet()
    }

    /** Dijkstra from [start] along the tunnels until the first ore spot of [wanted]. */
    private fun compute(start: Int, wanted: Set<String>) {
        val distance = HashMap<Int, Double>()
        val previous = HashMap<Int, Int>()
        val queue = PriorityQueue<Pair<Int, Double>>(compareBy { it.second })
        distance[start] = 0.0
        queue += start to 0.0
        var goal: Int? = null
        while (queue.isNotEmpty()) {
            val (id, d) = queue.poll()
            if (d > (distance[id] ?: Double.MAX_VALUE)) continue
            val node = graph[id] ?: continue
            if (node.name in wanted) {
                goal = id
                break
            }
            for (next in node.neighbours) {
                val other = graph[next] ?: continue
                val nd = d + node.pos.distanceTo(other.pos)
                if (nd < (distance[next] ?: Double.MAX_VALUE)) {
                    distance[next] = nd
                    previous[next] = id
                    queue += next to nd
                }
            }
        }
        if (goal == null) {
            path = emptyList()
            return
        }
        goalName = graph[goal]?.name.orEmpty()
        val route = ArrayList<Vec3>()
        var current: Int? = goal
        while (current != null) {
            graph[current]?.let { route += it.pos.add(0.0, 0.5, 0.0) }
            current = previous[current]
        }
        path = route.reversed()
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        val route = path
        if (route.isEmpty() || !config.route || !inTunnels()) return
        val context = event.context
        val player = Minecraft.getInstance().player ?: return
        val position = player.position()
        // The points already reached are not drawn
        val ahead = route.dropWhile { it.distanceToSqr(position) < PASSED_DISTANCE * PASSED_DISTANCE }.ifEmpty { listOf(route.last()) }
        var from = position.add(0.0, 0.8, 0.0)
        for (point in ahead) {
            WorldProjection.line(context, from, point, COLOR, 2f)
            from = point
        }

        val goal = route.last().add(0.0, -0.5, 0.0)
        val box = AABB(goal.x - 0.5, goal.y, goal.z - 0.5, goal.x + 0.5, goal.y + 1.0, goal.z + 0.5)
        WorldProjection.filledBox(context, box, 0x4055FF55)
        WorldProjection.boxOutline(context, box, COLOR, 2f)

        val point = WorldProjection.toScreen(goal.add(0.0, 1.8, 0.0), context.guiWidth(), context.guiHeight()) ?: return
        val scale = (1.5 * (14.0 / point.distance.coerceIn(8.0, 60.0)).coerceIn(0.7, 1.6)).toFloat()
        val font = Minecraft.getInstance().font
        val lines = listOf("§a$goalName", "§e${position.distanceTo(goal).roundToInt()}m")
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(point.x, point.y)
        pose.scale(scale, scale)
        var y = 0
        for (line in lines) {
            context.text(font, line, -font.width(line) / 2, y, -1, true)
            y += 10
        }
        pose.popMatrix()
    }

    private const val COLOR = 0xFF55FF55.toInt()
    private const val MAX_START_DISTANCE = 80.0
    private const val PASSED_DISTANCE = 3.0
}
