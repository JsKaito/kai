package com.kai.features.diana

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.api.minecraft.GlowAccessor
import net.minecraft.client.player.RemotePlayer
import com.kai.data.PartyApi
import com.kai.data.ProfileStorageData
import com.kai.ui.TitleDisplay
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.module.KaiModule
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.DelayedRun
import com.kai.utils.SimpleTimeMark
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.render.WorldProjection
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

/**
 * Rare Diana mobs, ported from Skyblock Overhaul's DianaMobDetect and WaypointManager (Apache-2.0, by the SBO team).
 *
 * Detection is by the mobs' name tags (armor stands), not by chat:
 * - A Diana mob's tag has a Mythos icon and its health ("1.2M/5M"); a King Minos shows "N Hits" instead. A tag whose
 *   health reaches 0 is a dead mob.
 * - When you dig out a rare mob, the spot under you goes to the party as `x: 1, y: 2, z: 3 | Minos Inquisitor`.
 * - The same message from anyone in the party (also SkyHanni and SBO) puts a waypoint on the ground there for
 *   [WAYPOINT_SECONDS] seconds. A rare mob seen with its tag also gets one, when none is within 60 blocks.
 * - A waypoint goes when its mob dies near it, when its owner says it died or dies, or when the mob is nowhere to be
 *   seen while you are close to the spot (it died unseen).
 */
@KaiModule
object RareMobSharing {
    private val config get() = Kai.config.diana.rareMobSharing
    private val announce get() = Kai.config.diana.partyAnnouncements
    private val alerts get() = Kai.config.diana.alerts

    private enum class RareMob(val display: String, val color: String) {
        INQUISITOR("Minos Inquisitor", "§d"),
        MANTICORE("Manticore", "§2"),
        KING("King Minos", "§6"),
        SPHINX("Sphinx", "§9"),
        ;

        companion object {
            fun fromName(name: String) = entries.firstOrNull { name.contains(it.display) }
        }
    }

    /** The Mythos icon in front of a Diana mob's tag (a Hypixel resource pack character), or the flower of older ones. */
    private const val MYTHOS_ICON = ''
    private const val MYTHOS_FLOWER = '✿'

    /** The shuriken icon in a rare mob's tag (a Hypixel resource pack character), the old one is the ✯ star. */
    private const val SHURIKEN_ICON = ''

    private const val WAYPOINT_SECONDS = 45
    private const val STALE_TICKS = 20
    private const val VALIDATION_DISTANCE = 25.0
    private const val WORLD_SCAN_MERGE = 60.0

    /** Oi! You dug out a Minos Inquisitor! */
    private val dugOutPattern = Regex("""(?:Oh|Uh oh|Yikes|Oi|Good Grief|Danger|Woah)! You dug out (?:a |an )?(?<mob>[\w\s-]+)!""")

    /** Party > [MVP+] Someone: x: 86, y: 73, z: -29 | Minos Inquisitor spawned at [ Mountain ]! */
    private val coordsPattern = Regex(
        """Party > (?:\[[^\]]+] )?(?<name>\w{1,16}): (?:\[SBO] )?x: (?<x>-?\d+(?:\.\d+)?),? y: (?<y>-?\d+(?:\.\d+)?),? z: (?<z>-?\d+(?:\.\d+)?)(?<rest>.*)""",
    )

    /** Party > Someone: A MINOS INQUISITOR has spawned near [Foraging Island] at Coords 1 2 -3 */
    private val inquisitorPattern = Regex(
        """Party > (?:\[[^\]]+] )?(?<name>\w{1,16}): A MINOS INQUISITOR has spawned near \[.*] at Coords (?<x>-?\d+(?:\.\d+)?) (?<y>-?\d+(?:\.\d+)?) (?<z>-?\d+(?:\.\d+)?)""",
    )

    /** "Minos Inquisitor dead!", or the older "Inquisitor dead!" and "Rare Diana Mob dead!". */
    private val deadPattern = Regex(
        """Party > (?:\[[^\]]+] )?(?<name>\w{1,16}): (?:\[SBO] )?(?<mob>Minos Inquisitor|Inquisitor|Manticore|King Minos|Sphinx|Rare Diana Mob) dead!""",
    )

    /** Party > Someone: [SBO] Took 12.3s to kill the Sphinx! */
    private val killTimePattern = Regex("""Party > (?:\[[^\]]+] )?(?<name>\w{1,16}): (?:\[SBO] )?(?:Took .+ to kill the (?<legacy>.+?)!.*|(?<mob>.+?) killed in .*)""")

    /** ☠ Someone was killed by ... */
    private val deathPattern = Regex("""\s*☠ (?<player>\w{1,16}) .+""")

    private val healthPattern = Regex("""(\d+(?:\.\d+)?)([KM]?)/""")
    private val hitsPattern = Regex("""(\d+)\s+Hits""")

    private class Shared(val player: String, var pos: Vec3, val mob: RareMob, val time: SimpleTimeMark, val own: Boolean) {
        /** Ticks in a row with the mob nowhere around, while close to the spot. */
        var missing = 0
        var keep = false
    }

    private val waypoints = ConcurrentHashMap<String, Shared>()

    /** A Diana mob's tag: when it was first seen, to know when a new tag is no mob at all. */
    private class Tag(val entity: Entity, val seen: SimpleTimeMark, var confirmed: Boolean = false, var dead: Boolean = false)

    private val tags = HashMap<Int, Tag>()

    /** When a rare mob you dug out was spawned (or hatched, for a cocoon), to tell how long it took to kill. */
    private class KillTimer(val startMs: Long, val hatchMs: Long?, val cocoon: Boolean)

    private val timers = mutableMapOf<RareMob, MutableList<KillTimer>>()

    private class PendingCocoon(val mob: RareMob, val caught: SimpleTimeMark, val knownIds: Set<Int>)

    private val pendingCocoons = mutableListOf<PendingCocoon>()
    private var noShuriken = false

    /** CAUGHT! You cocooned a Minos Inquisitor! */
    private val cocoonPattern = Regex("""CAUGHT!.*?You cocooned an? (?<name>.+?)!.*""")

    /** The mob the player dug out last, and its tag once seen: its death is told to the party. */
    private var ownMob: RareMob? = null
    private var ownSpawn = SimpleTimeMark.farPast()
    private var ownTagId = -1

    private fun isEnabled() = config.enabled && DianaApi.inHub()

    // ---------------------------------------------------------------- Chat

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!isEnabled()) return
        val message = event.cleanMessage.trim()

        dugOutPattern.matchEntire(message)?.let { match ->
            val mob = RareMob.entries.firstOrNull { it.display == match.groups["mob"]!!.value.trim() }
            countMob(mob)
            if (mob != null) onOwnSpawn(mob)
            if (mob != null && alerts.rareMobTitle) TitleDisplay.show("${mob.color}§l${mob.display}!", null, 5, 40, 10)
            return
        }
        if (alerts.lootshareNotice && lootSharePattern.matches(message)) {
            TitleDisplay.show("§b§lLOOTSHARE", "§7You received a lootshare", 5, 30, 10)
            CutsceneSound.play(SoundEvents.PLAYER_LEVELUP, 1f, 1.2f)
            return
        }

        inquisitorPattern.matchEntire(message)?.let { match ->
            received(match.groups["name"]!!.value, match, RareMob.INQUISITOR)
            return
        }
        coordsPattern.matchEntire(message)?.let { match ->
            val mob = RareMob.fromName(match.groups["rest"]!!.value) ?: return
            received(match.groups["name"]!!.value, match, mob)
            return
        }
        deadPattern.matchEntire(message)?.let { match ->
            val mob = RareMob.fromName(match.groups["mob"]!!.value)
            removeBySpawner(match.groups["name"]!!.value, mob)
            return
        }
        killTimePattern.matchEntire(message)?.let { match ->
            val mob = RareMob.fromName((match.groups["legacy"] ?: match.groups["mob"])?.value.orEmpty())
            removeBySpawner(match.groups["name"]!!.value, mob)
            return
        }
        // The player who dug a rare mob's burrow dying always kills the mob; someone else dying doesn't
        cocoonPattern.find(message)?.let { match ->
            RareMob.fromName(match.groups["name"]!!.value)?.let(::onCocoon)
            return
        }
        deathPattern.matchEntire(message)?.let { match ->
            val dead = match.groups["player"]!!.value
            removeBySpawner(if (dead == "You") PartyApi.ownName.orEmpty() else dead, null)
        }
    }

    private fun removeBySpawner(player: String, mob: RareMob?) {
        if (player.isEmpty()) return
        val shared = waypoints[player.lowercase()] ?: return
        if (mob != null && shared.mob != mob) return
        waypoints.remove(player.lowercase())
    }

    /** LOOT SHARE You received loot for assisting [MVP+] Someone! */
    private val lootSharePattern = Regex("""LOOT SHARE You received .* for assisting .*""")

    /** Counts a mob you dug out: the total, and the mobs since each rare one. */
    private fun countMob(rare: RareMob?) {
        val counts = ProfileStorageData.profileSpecific?.dianaMobCounts ?: return
        // The mobs of this event, for the past events screen (also rolls over to a new event if one started)
        DianaProfitTracker.mayorData()
        ProfileStorageData.profileSpecific?.dianaMayorMobs?.let { event ->
            event.merge("TOTAL", 1, Int::plus)
            if (rare != null) event.merge(rare.name, 1, Int::plus)
        }
        counts.merge("TOTAL", 1, Int::plus)
        for (mob in RareMob.entries) counts.merge("SINCE_${mob.name}", 1, Int::plus)
        if (rare != null) counts.merge(rare.name, 1, Int::plus)
    }

    /** You dug a rare mob out: its place goes to the party, and you wait for its tag to know when it dies. */
    private fun onOwnSpawn(mob: RareMob) {
        ownMob = mob
        ownSpawn = SimpleTimeMark.now()
        timers[mob] = mutableListOf(KillTimer(System.currentTimeMillis(), null, false))
        ownTagId = -1
        val player = Minecraft.getInstance().player ?: return
        val level = Minecraft.getInstance().level ?: return
        val ground = floorToGround(level, player.position())
        val own = PartyApi.ownName.orEmpty()
        if (!config.hideOwn && own.isNotEmpty()) {
            waypoints[own.lowercase()] = Shared(own, ground, mob, SimpleTimeMark.now(), own = true).also { it.keep = true }
        }
        if (announce.share) {
            ChatUtils.sendMessageToServer("/pc x: ${ground.x.roundToInt()}, y: ${ground.y.roundToInt()}, z: ${ground.z.roundToInt()} | ${mob.display}")
        }
    }

    private fun received(player: String, match: MatchResult, mob: RareMob) {
        val x = match.groups["x"]!!.value.toDoubleOrNull() ?: return
        val y = match.groups["y"]!!.value.toDoubleOrNull() ?: return
        val z = match.groups["z"]!!.value.toDoubleOrNull() ?: return
        val level = Minecraft.getInstance().level ?: return
        val own = player.equals(PartyApi.ownName, ignoreCase = true)
        if (own && config.hideOwn) return
        val pos = floorToGround(level, Vec3(x, y, z))
        val key = player.lowercase()
        val old = waypoints[key]
        // The same message again (SBO sends it twice sometimes)
        if (old != null && old.mob == mob && old.pos.distanceTo(pos) <= 10) return
        waypoints[key] = Shared(player, pos, mob, SimpleTimeMark.now(), own)
        if (own) return
        ChatUtils.chat("§b$player §efound a ${mob.color}${mob.display} §eat §c${pos.x.roundToInt()} ${pos.y.roundToInt()} ${pos.z.roundToInt()}§e!")
        if (alerts.sound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 1f)
    }

    // ---------------------------------------------------------------- Name tags

    private fun tagName(entity: Entity) = entity.customName?.string?.removeColor()

    private fun isMythosTag(name: String) = name.contains(MYTHOS_ICON) || name.contains(MYTHOS_FLOWER)

    private fun kingHits(name: String): Int? {
        if (!name.contains("Hits") || name.contains("Jerry")) return null
        return hitsPattern.find(name)?.groupValues?.get(1)?.toIntOrNull()
    }

    /** The health in a tag like "Minos Inquisitor 1.2M/5M". */
    private fun health(name: String): Double? {
        val match = healthPattern.find(name) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        return value * when (match.groupValues[2]) {
            "M" -> 1_000_000.0
            "K" -> 1_000.0
            else -> 1.0
        }
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player
        val level = minecraft.level
        if (player == null || level == null || !isEnabled()) {
            tags.clear()
            clearGlow()
            return
        }
        if (player.tickCount % 4 == 0) updateGlow(level, player)
        scanTags(level, player)
        checkStale(player)
        checkCocoons()
    }

    // ---------------------------------------------------------------- Alerts, cocoons and kill times

    private fun hasStar(name: String) = name.contains(SHURIKEN_ICON) || name.contains('✯')

    /** "CAUGHT! You cocooned a Minos Inquisitor!": a title, and the party is told. */
    private fun onCocoon(mob: RareMob) {
        if (mob == ownMob) pendingCocoons += PendingCocoon(mob, SimpleTimeMark.now(), tags.keys.toSet())
        announceCocoon(mob.display)
    }

    /** The title and the party message for a cocooned Inquisitor, Manticore, King Minos or Sphinx. */
    private fun announceCocoon(display: String) {
        if (announce.announceCocoon) ChatUtils.sendMessageToServer("/pc [Kai] Cocooned a $display!")
        if (alerts.cocoonTitle) {
            TitleDisplay.show("§r§6§l<§b§l§kO§6§l> §b§lCOCOON! §6§l<§b§l§kO§6§l>", "§b$display", 10, 40, 10)
            CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 1.2f)
        }
    }

    /** A cocooned mob hatches into a new tag: its kill time starts there, with the hatch time. */
    private fun onTagHatched(mob: RareMob, id: Int) {
        val pending = pendingCocoons.firstOrNull { it.mob == mob && id !in it.knownIds } ?: return
        pendingCocoons.remove(pending)
        val now = System.currentTimeMillis()
        timers.getOrPut(mob) { mutableListOf() } += KillTimer(now, now - pending.caught.toMillis(), true)
    }

    /** A cocoon whose tag never shows keeps a kill time from the catch, without a hatch time. */
    private fun checkCocoons() {
        val iterator = pendingCocoons.iterator()
        while (iterator.hasNext()) {
            val pending = iterator.next()
            if (pending.caught.passedSince() < 20.seconds) continue
            timers.getOrPut(pending.mob) { mutableListOf() } += KillTimer(pending.caught.toMillis(), null, true)
            iterator.remove()
        }
    }

    private fun formatTime(ms: Long): String {
        if (ms < 60_000) return "%.1fs".format(ms / 1000.0)
        return "${ms / 60_000}m ${ms / 1000 % 60}s"
    }

    /** The mob died: how long it took, with the best time. Only for mobs you dug out, and only if you were near. */
    private fun onKillTime(mob: RareMob, nearby: Boolean) {
        val list = timers[mob] ?: return
        val timer = list.removeFirstOrNull() ?: return
        if (list.isEmpty()) timers.remove(mob)
        val elapsed = System.currentTimeMillis() - timer.startMs
        if (!nearby || !config.killTime || elapsed <= 0) return

        val text = formatTime(elapsed)
        val hatch = timer.hatchMs?.let { " (cocoon hatch: ${formatTime(it)})" }
            ?: if (timer.cocoon) " (cocoon hatch time unavailable)" else ""
        val bests = ProfileStorageData.profileSpecific?.rareMobBestMs
        val best = bests?.get(mob.display)
        val record = when {
            bests == null -> ""
            best == null || elapsed < best -> {
                bests[mob.display] = elapsed
                " §8· §d§lNew PB§r§7" + (best?.let { " (was ${formatTime(it)})" } ?: "")
            }
            else -> " §8· §7PB: ${formatTime(best)}"
        }
        ChatUtils.chat("§e${mob.display} killed in §6$text§e$hatch$record")
        if (announce.share) ChatUtils.sendMessageToServer("/pc Took $text to kill the ${mob.display}!$hatch")
    }

    /** Finds the Diana mobs' tags in the world and tells when one dies. */
    private fun scanTags(level: Level, player: Entity) {
        val minecraft = Minecraft.getInstance()
        val seenNow = HashSet<Int>()
        var closestNoShuriken = Double.MAX_VALUE
        for (entity in minecraft.level!!.entitiesForRendering()) {
            // By its id: the EntityType constant is not named the same in every version
            if (entity.type.descriptionId != "entity.minecraft.armor_stand" || entity.isRemoved) continue
            val name = tagName(entity) ?: continue
            val mythos = isMythosTag(name)
            if (!mythos && kingHits(name) == null) continue
            seenNow += entity.id
            val tag = tags.getOrPut(entity.id) { Tag(entity, SimpleTimeMark.now()) }
            if (tag.entity !== entity) continue
            if (!tag.confirmed) {
                tag.confirmed = true
                onTagFound(entity, name, player)
            }
            if (mythos && !tag.dead) {
                val health = health(name)
                if (health != null && health <= 0.0) {
                    tag.dead = true
                    onMobDied(entity, name, player)
                } else {
                    // The closest rare mob with no shuriken on it
                    if (alerts.noShuriken && RareMob.fromName(name) != null && !hasStar(name)) {
                        closestNoShuriken = minOf(closestNoShuriken, entity.distanceToSqr(player))
                    }
                }
            }
        }
        tags.keys.retainAll(seenNow)
        noShuriken = closestNoShuriken != Double.MAX_VALUE
    }

    private fun onTagFound(entity: Entity, name: String, player: Entity) {
        val mob = RareMob.fromName(name) ?: return
        onTagHatched(mob, entity.id)
        // The mob the player just dug out: its tag shows within seconds, close to them
        if (mob == ownMob && ownTagId == -1 && ownSpawn.passedSince() < 5.seconds && entity.distanceToSqr(player) < 25 * 25) {
            ownTagId = entity.id
        }
        if (!config.scanWorld) return
        val own = ownTagId == entity.id
        if (own && config.hideOwn) return
        val level = Minecraft.getInstance().level ?: return
        if (waypoints.values.any { it.mob == mob && it.pos.distanceTo(entity.position()) <= WORLD_SCAN_MERGE }) return
        // Best effort to not look like a cheat: only mobs in sight
        if ((player as? LivingEntity)?.hasLineOfSight(entity) != true) return
        val ground = floorToGround(level, entity.position())
        waypoints["world:${entity.id}"] = Shared("", ground, mob, SimpleTimeMark.now(), own)
        if (!own) {
            ChatUtils.chat("§eA ${mob.color}${mob.display} §eis near!")
            if (alerts.sound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 1f)
        }
    }

    private fun onMobDied(entity: Entity, name: String, player: Entity) {
        val mob = RareMob.fromName(name) ?: return
        onKillTime(mob, entity.distanceToSqr(player) <= 30 * 30)
        // The closest waypoint of that mob, within 32 blocks
        waypoints.entries
            .filter { it.value.mob == mob && it.value.pos.distanceTo(entity.position()) <= 32 }
            .minByOrNull { it.value.pos.distanceTo(entity.position()) }
            ?.let { waypoints.remove(it.key) }
        if (announce.share && ownTagId == entity.id) {
            ownTagId = -1
            ownMob = null
            ChatUtils.sendMessageToServer("/pc ${mob.display} dead!")
        }
    }

    /** A waypoint with no mob near it while you are close to the spot: it died where you could not see it. */
    private fun checkStale(player: Entity) {
        val alive = tags.values.filter { !it.dead }.mapNotNull { tag ->
            val name = tagName(tag.entity) ?: return@mapNotNull null
            RareMob.fromName(name)?.let { it to tag.entity.position() }
        }
        for ((key, shared) in waypoints) {
            if (shared.time.passedSince() > WAYPOINT_SECONDS.seconds) {
                waypoints.remove(key)
                continue
            }
            if (shared.keep) continue
            if (player.position().distanceTo(shared.pos) > VALIDATION_DISTANCE) {
                shared.missing = 0
                continue
            }
            if (alive.any { (mob, pos) -> mob == shared.mob && pos.distanceTo(shared.pos) <= 30 }) {
                shared.missing = 0
            } else if (++shared.missing >= STALE_TICKS) {
                waypoints.remove(key)
            }
        }
    }

    // ---------------------------------------------------------------- Ground

    /** The grass block under a point (or any solid one), looking up to 10 blocks down and 3 blocks around. */
    private fun floorToGround(level: Level, pos: Vec3): Vec3 {
        val x = pos.x.roundToInt()
        val y = pos.y.roundToInt()
        val z = pos.z.roundToInt()
        fun isGrass(block: BlockPos) = level.getBlockState(block).`is`(Blocks.GRASS_BLOCK)
        fun isSolid(block: BlockPos) = !level.getBlockState(block).isAir

        fun below(x: Int, z: Int, test: (BlockPos) -> Boolean): Int? {
            var current = y
            var depth = 0
            while (current > level.minY && depth++ < 10) {
                if (test(BlockPos(x, current, z))) return current
                current--
            }
            return null
        }

        fun nearby(test: (BlockPos) -> Boolean): Vec3? {
            var best: BlockPos? = null
            var bestDistance = Double.MAX_VALUE
            for (dx in -3..3) for (dz in -3..3) {
                val ground = below(x + dx, z + dz, test) ?: continue
                val candidate = BlockPos(x + dx, ground, z + dz)
                val distance = candidate.distSqr(BlockPos(x, y, z))
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = candidate
                }
            }
            return best?.let { Vec3(it.x.toDouble(), it.y.toDouble(), it.z.toDouble()) }
        }

        below(x, z, ::isGrass)?.let { return Vec3(x.toDouble(), it.toDouble(), z.toDouble()) }
        nearby(::isGrass)?.let { return it }
        below(x, z, ::isSolid)?.let { return Vec3(x.toDouble(), it.toDouble(), z.toDouble()) }
        nearby(::isSolid)?.let { return it }
        return pos
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        waypoints.clear()
        tags.clear()
        timers.clear()
        pendingCocoons.clear()
        noShuriken = false
        ownMob = null
        ownTagId = -1
    }

    // ---------------------------------------------------------------- Rendering

    @HandleEvent
    fun onGuiRender(event: GuiRenderEvent) {
        if (!isEnabled()) return
        val context = event.context
        val font = Minecraft.getInstance().font
        val player = Minecraft.getInstance().player ?: return
        if (noShuriken && alerts.noShuriken) {
            val text = "§c§lNO SHURIKEN!"
            val pose = context.pose()
            pose.pushMatrix()
            pose.translate(context.guiWidth() / 2f, context.guiHeight() / 4f)
            pose.scale(3f, 3f)
            context.text(font, text, -font.width(text) / 2, 0, -1, true)
            pose.popMatrix()
        }
        // Where the mobs can't glow (26.2+), a box under their tag is drawn instead
        if (config.highlight && !glowSupported()) highlightMobs(context)
        if (waypoints.isEmpty()) return
        for (shared in waypoints.values) {
            val pos = shared.pos
            val box = AABB(pos.x - 0.5, pos.y, pos.z - 0.5, pos.x + 0.5, pos.y + 2.0, pos.z + 0.5)
            WorldProjection.filledBox(context, box, 0x40FF55FF)
            WorldProjection.boxOutline(context, box, COLOR, 1.5f)
            if (config.line) WorldProjection.lineFromCrosshair(context, pos.add(0.0, 1.0, 0.0), COLOR, 1.5f)

            val point = WorldProjection.toScreen(pos.add(0.0, 2.8, 0.0), context.guiWidth(), context.guiHeight()) ?: continue
            val scale = (1.5 * (14.0 / point.distance.coerceIn(8.0, 60.0)).coerceIn(0.7, 1.6)).toFloat()
            val left = (WAYPOINT_SECONDS - shared.time.passedSince().inWholeSeconds).coerceAtLeast(0)
            val owner = if (shared.player.isNotEmpty()) "§7from §b${shared.player}" else "§7seen nearby"
            val lines = listOf(
                "${shared.mob.color}${shared.mob.display}",
                owner,
                "§e${player.position().distanceTo(pos).roundToInt()}m §7(${left}s)",
            )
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
    }

    /** The mobs glowing now, to turn it off when they stop being rare mobs, die or the option goes off. */
    private val glowing = HashSet<Entity>()

    /** The glow needs EntityGlowMixin, which only exists up to 26.1 (26.2 changed how entities are outlined). */
    private fun glowSupported(): Boolean {
        //? if >=26.2 {
        return false
        //?} else {
        /*return true
        *///?}
    }

    private fun glowColor(mob: RareMob): Int = when (mob) {
        RareMob.INQUISITOR -> 0xFF55FF
        RareMob.MANTICORE -> 0x00AA00
        RareMob.KING -> 0xFFAA00
        RareMob.SPHINX -> 0x5555FF
    }

    private fun setGlow(entity: Entity, on: Boolean, rgb: Int = 0xFFFFFF) {
        (entity as? GlowAccessor)?.`kai$setGlow`(on, rgb)
    }

    private fun clearGlow() {
        if (glowing.isEmpty()) return
        glowing.forEach { setGlow(it, false) }
        glowing.clear()
    }

    /**
     * Outlines the real rare mobs (the NPC-like players the tags float over) in their color, like Skyblock Overhaul:
     * only while they can be seen. Real players have a version 4 uuid and are left alone.
     */
    private fun updateGlow(level: net.minecraft.client.multiplayer.ClientLevel, player: net.minecraft.client.player.LocalPlayer) {
        if (!glowSupported() || !config.highlight) {
            clearGlow()
            return
        }
        val now = HashSet<Entity>()
        for (entity in level.entitiesForRendering()) {
            val isNpc = (entity is RemotePlayer && entity.uuid.version() != 4) ||
                entity.type.descriptionId == "entity.minecraft.mannequin"
            if (!isNpc || entity.isInvisible || entity.isRemoved) continue
            val mob = RareMob.fromName(entity.name.string.removeColor()) ?: continue
            if (!player.hasLineOfSight(entity)) continue
            setGlow(entity, true, glowColor(mob))
            now += entity
        }
        for (old in glowing) if (old !in now) setGlow(old, false)
        glowing.clear()
        glowing += now
    }

    /**
     * A box around each living rare mob, in the mob's color, for versions where the mob can't glow. Drawn from the
     * name tag, which floats just above the mob, so the box hangs below it.
     */
    private fun highlightMobs(context: net.minecraft.client.gui.GuiGraphicsExtractor) {
        for (tag in tags.values) {
            if (tag.dead || tag.entity.isRemoved) continue
            val mob = RareMob.fromName(tagName(tag.entity) ?: continue) ?: continue
            val argb = when (mob) {
                RareMob.INQUISITOR -> 0xFFFF55FF
                RareMob.MANTICORE -> 0xFF00AA00
                RareMob.KING -> 0xFFFFAA00
                RareMob.SPHINX -> 0xFF5555FF
            }.toInt()
            val pos = tag.entity.position()
            val box = AABB(pos.x - 0.6, pos.y - 2.4, pos.z - 0.6, pos.x + 0.6, pos.y - 0.1, pos.z + 0.6)
            WorldProjection.filledBox(context, box, (argb and 0xFFFFFF) or 0x30000000)
            WorldProjection.boxOutline(context, box, argb, 2f)
        }
    }

    private const val COLOR = 0xFFFF55FF.toInt()
}
