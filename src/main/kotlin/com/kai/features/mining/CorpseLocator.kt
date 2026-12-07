package com.kai.features.mining

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.PartyApi
import com.kai.events.chat.ChatMessageEvent
import com.kai.features.mining.CorpseChat.Type
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.SkyBlockUtils
import com.kai.utils.render.WorldProjection
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.roundToInt

/**
 * Corpses of Glacite Mineshafts, after SkyHanni's and Skyblocker's corpse locators, with SkyOcean's list of the places
 * corpses can be in each kind of mineshaft (meowdding-repo, MIT).
 *
 * A corpse is an armor stand wearing the helmet of its kind (Lapis, Tungsten, Umber or Vanguard). The game knows the
 * ones near you before you see them, but they are only shown once one is in your line of sight. Before that, the places
 * where corpses can be in this mineshaft get a gray "?" (Possible Corpses). Once one is seen it is confirmed: it gets a waypoint of its color and a chat message with a
 * button that shares it to the party (`x: 1, y: 2, z: 3 | (Lapis Corpse)`, the format SkyHanni and Skyblocker read and
 * send too). Corpses the party shares get a waypoint as well, and "LAPIS CORPSE LOOT!" marks the nearest one looted.
 *
 * The entrance and the bottom of the ladder are marked from where you arrive and where you face (as SkyHanni does).
 */
@KaiModule
object CorpseLocator {
    private val config get() = Kai.config.mining.mineshaft

    private class Corpse(val type: Type, val pos: BlockPos, var entityId: Int = -1) {
        var seen = false
        var looted = false
        var sharedBy: String? = null
        var shared = false
        val center get() = Vec3(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5)
    }

    private val corpses = mutableListOf<Corpse>()

    /** SkyOcean's places corpses can be in each kind of mineshaft. */
    private val spots: MineshaftData.Spots? by lazy {
        runCatching {
            fun read(name: String) = CorpseLocator::class.java.getResourceAsStream("/assets/kai/repo/mining/$name.json")!!
                .bufferedReader().use { it.readText() }
            MineshaftData.readSpots(read("mineshaft_corpses"), read("mineshaft_crystal_corpses"))
        }.onFailure { Kai.logger.warn("Could not load the mineshaft corpse places", it) }.getOrNull()
    }

    /** The places of this mineshaft already ruled out: a corpse was found there, or you went close and there was none. */
    private val doneSpots = HashSet<BlockPos>()

    /** Where you arrived in this world and where you faced, and the entrance waypoints made from it. */
    private var spawn: Pair<BlockPos, net.minecraft.core.Direction>? = null
    private var waitingSpawn = true
    private var entrance: BlockPos? = null
    private var ladder: BlockPos? = null

    private var ticks = 0

    private fun inMineshaft() = SkyBlockUtils.inSkyBlock && SkyBlockUtils.currentIsland == "mineshaft"

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        corpses.clear()
        doneSpots.clear()
        spawn = null
        waitingSpawn = true
        entrance = null
        ladder = null
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val level = mc.level ?: return
        // The first place you stand in a new world: in a mineshaft, its entrance
        if (waitingSpawn) {
            waitingSpawn = false
            spawn = player.blockPosition().below() to player.direction
        }
        if (!inMineshaft()) return
        if (entrance == null) spawn?.let { (at, facing) ->
            entrance = at
            // 7 blocks ahead, 2 to the right and 15 down: the bottom of the ladder shaft
            val (dx, dy, dz) = CorpseChat.ladderOffset(facing.stepX, facing.stepZ)
            ladder = at.offset(dx, dy, dz)
        }
        if (!config.corpseWaypoints || ticks++ % 5 != 0) return

        for (entity in level.entitiesForRendering()) {
            if (entity !is ArmorStand || entity.isInvisible) continue
            val type = Type.ofHelmet(entity.getItemBySlot(EquipmentSlot.HEAD).getInternalName()) ?: continue
            val pos = entity.blockPosition().above()
            val corpse = corpses.firstOrNull { it.entityId == entity.id }
                ?: corpses.firstOrNull { it.entityId == -1 && it.type == type && it.pos.distSqr(pos) <= 9.0 }?.also { it.entityId = entity.id }
                ?: Corpse(type, pos, entity.id).also { corpses += it }
            if (!corpse.seen && player.hasLineOfSight(entity)) {
                corpse.seen = true
                found(corpse)
            }
        }
        // Places ruled out: a corpse found there, or you are next to it and no corpse is around
        for (spot in currentSpots()) {
            if (spot in doneSpots) continue
            val found = corpses.any { it.seen && it.pos.distSqr(spot) <= 16.0 }
            val empty = player.blockPosition().distSqr(spot) <= 9.0 && corpses.none { it.pos.distSqr(spot) <= 16.0 }
            if (found || empty) doneSpots += spot
        }
    }

    private fun currentSpots(): List<BlockPos> {
        val shaft = MineshaftAnnouncement.shaft ?: return emptyList()
        return spots?.of(shaft).orEmpty().map { BlockPos(it[0], it[1], it[2]) }
    }

    private fun found(corpse: Corpse) {
        if (corpse.sharedBy != null) return
        // Shared on its own when Auto Share is on (and you are in a party); otherwise nothing is said
        if (config.autoShare && PartyApi.leader != null) share(corpse)
    }

    private fun chatFormat(corpse: Corpse) = CorpseChat.format(corpse.type, corpse.pos.x, corpse.pos.y, corpse.pos.z)

    private fun share(corpse: Corpse) {
        if (corpse.shared) return
        corpse.shared = true
        ChatUtils.sendMessageToServer("/pc ${chatFormat(corpse)}")
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!inMineshaft() || !config.corpseWaypoints) return
        val message = event.cleanMessage
        CorpseChat.lootedType(message)?.let { type ->
            val player = Minecraft.getInstance().player ?: return
            val corpse = corpses.filter { it.type == type && !it.looted }.minByOrNull { it.center.distanceToSqr(player.position()) } ?: return
            if (corpse.center.distanceToSqr(player.position()) > 100) return
            corpse.looted = true
            return
        }
        if (!config.partyCorpses) return
        CorpseChat.parseShared(message)?.let { msg ->
            val name = msg.player
            if (name.equals(PartyApi.ownName, ignoreCase = true)) return
            val type = msg.type
            val pos = BlockPos(msg.x, msg.y, msg.z)
            val known = corpses.firstOrNull { it.type == type && it.pos.distSqr(pos) <= 9.0 }
            if (known != null) {
                known.shared = true
                if (!known.seen) {
                    known.seen = true
                    known.sharedBy = name
                }
                return
            }
            corpses += Corpse(type, pos).apply {
                seen = true
                shared = true
                sharedBy = name
            }
        }
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        if (!inMineshaft()) return
        val context = event.context
        val player = Minecraft.getInstance().player ?: return
        if (config.entrance) {
            entrance?.let { marker(context, it, 0xFFFFFF55.toInt(), listOf("§eEntrance"), player.position()) }
            ladder?.let { marker(context, it, 0xFFFFFF55.toInt(), listOf("§eLadder"), player.position()) }
        }
        if (!config.corpseWaypoints) return
        if (config.possibleSpots) {
            for (spot in currentSpots()) {
                if (spot in doneSpots) continue
                marker(context, spot.above(), 0xFF888888.toInt(), listOf("§7Possible Corpse"), player.position())
            }
        }
        for (corpse in corpses) {
            when {
                corpse.looted -> {
                    if (config.hideLooted) continue
                    marker(context, corpse.pos, 0xFF55FF55.toInt(), listOf("§a${corpse.type.label} Corpse §7(looted)"), player.position())
                }
                corpse.seen -> {
                    val from = corpse.sharedBy?.let { "§7from §b$it" }
                    marker(context, corpse.pos, corpse.type.argb, listOfNotNull("${corpse.type.color}${corpse.type.label} Corpse", from), player.position())
                }
            }
        }
    }

    private fun marker(context: net.minecraft.client.gui.GuiGraphicsExtractor, pos: BlockPos, argb: Int, lines: List<String>, eye: Vec3) {
        val box = AABB(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble(), pos.x + 1.0, pos.y + 1.0, pos.z + 1.0)
        WorldProjection.filledBox(context, box, (argb and 0xFFFFFF) or 0x40000000)
        WorldProjection.boxOutline(context, box, argb, 1.5f)
        val center = Vec3(pos.x + 0.5, pos.y + 1.6, pos.z + 0.5)
        val point = WorldProjection.toScreen(center, context.guiWidth(), context.guiHeight()) ?: return
        val font = Minecraft.getInstance().font
        val scale = (1.3 * (14.0 / point.distance.coerceIn(8.0, 60.0)).coerceIn(0.7, 1.4)).toFloat()
        val all = lines + "§e${eye.distanceTo(center).roundToInt()}m"
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(point.x, point.y)
        pose.scale(scale, scale)
        var y = 0
        for (line in all) {
            context.text(font, line, -font.width(line) / 2, y, -1, true)
            y += 10
        }
        pose.popMatrix()
    }
}
