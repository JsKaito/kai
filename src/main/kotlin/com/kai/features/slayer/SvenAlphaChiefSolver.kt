package com.kai.features.slayer

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.SlayerApi
import com.kai.data.SlayerType
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.world.ParticleEvent
import com.kai.module.KaiModule
import com.kai.utils.SkyBlockUtils
import com.kai.utils.render.WorldProjection
import net.minecraft.client.Minecraft
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/**
 * Sven Packmaster tier V: the boss possesses one of its four Alpha Chiefs (Warrior, Ranger, Howling and Explosive Wolf)
 * and turns invisible; killing the possessed chief is what makes the boss vulnerable. This marks the possessed one.
 *
 * Idea and tuning numbers from Siroz555's CaribouStonks solver (LGPL-3.0); this is an own implementation on Kai's
 * APIs. The client has no direct sign of which chief is possessed, so each one gets an "evidence" score:
 * - every tick of a possession, the chief closest (horizontally, within 1.5 blocks) to the boss's name tag gets +1.5,
 *   because the tag keeps floating over the possessed chief while the boss body is hidden
 * - a soul particle (count 2) next to a chief gives +4
 * - the score fades by 10% every tick, so the target follows the boss from chief to chief in under a second
 * A chief becomes the target above 3 points, and another only takes over with 2 more points than the current one
 * (so it does not flicker). A stunned chief (client health 1, nametag "0/...") can not be possessed and is ignored.
 * While the boss is visible, the boss itself is the target.
 */
@KaiModule
object SvenAlphaChiefSolver {
    private val config get() = Kai.config.slayer.svenSolver

    private enum class ChiefType(val tagName: String) {
        WARRIOR("Warrior Wolf"),
        RANGER("Ranger Wolf"),
        HOWLING("Howling Wolf"),
        EXPLOSIVE("Explosive Wolf"),
    }

    private class Chief(val entity: Entity, val type: ChiefType) {
        var evidence = 0.0
        val stunned get() = (entity as? LivingEntity)?.let { it.health <= STUNNED_HEALTH } == true
        val gone get() = entity.isRemoved || !entity.isAlive
    }

    private val chiefs = HashMap<Int, Chief>()
    private var bossTag: ArmorStand? = null
    private var bossBody: Entity? = null
    private var possessing = false
    private var possessed: Chief? = null
    private var target: Entity? = null

    private fun isActive() = config.enabled && SkyBlockUtils.inSkyBlock &&
        SlayerApi.activeType == SlayerType.SVEN && SlayerApi.tier == 5

    private fun reset() {
        chiefs.clear()
        bossTag = null
        bossBody = null
        possessing = false
        possessed = null
        target = null
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) = reset()

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (!isActive()) {
            if (target != null || chiefs.isNotEmpty()) reset()
            return
        }
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val playerName = mc.player?.gameProfile?.name ?: return

        scan(level, playerName)

        val body = bossBody?.takeUnless { it.isRemoved }
        if (body == null) {
            target = null
            return
        }
        val hidden = body.isInvisible
        if (hidden != possessing) {
            possessing = hidden
            possessed = null
        }
        chiefs.values.removeIf { it.gone }
        for (chief in chiefs.values) chief.evidence = if (possessing) chief.evidence * EVIDENCE_DECAY else 0.0

        if (!possessing) {
            target = body
            return
        }
        creditNearestToTag(bossTag?.position() ?: body.position())
        possessed = selectPossessed()
        target = possessed?.entity
    }

    /** Finds the boss's name tag and body, and the chiefs, among the armor stands that belong to the player. */
    private fun scan(level: net.minecraft.client.multiplayer.ClientLevel, playerName: String) {
        for (entity in level.entitiesForRendering()) {
            if (entity !is ArmorStand || !entity.hasCustomName()) continue
            val name = entity.name.string
            val isBoss = BOSS_NAME in name
            val type = if (isBoss) null else ChiefType.entries.firstOrNull { it.tagName in name }
            if (!isBoss && type == null) continue
            if (isBoss && entity === bossTag && bossBody?.isRemoved == false) continue
            if (type != null && chiefs.values.any { it.type == type }) continue
            if (!isOwned(level, entity, playerName)) continue
            val body = findBody(level, entity) ?: continue
            if (isBoss) {
                bossTag = entity
                bossBody = body
            } else {
                chiefs[body.id] = Chief(body, type!!)
            }
        }
    }

    /** The tags of one mob are stacked armor stands, one of them reading "Spawned by: <player>". */
    private fun isOwned(level: net.minecraft.client.multiplayer.ClientLevel, tag: ArmorStand, playerName: String): Boolean {
        val box = tag.boundingBox.inflate(0.1, 1.5, 0.1)
        return level.getEntities(tag, box) { it is ArmorStand && it.hasCustomName() && playerName in it.name.string }.isNotEmpty()
    }

    /** The living mob under the name tag that is not the boss or a chief already known. */
    private fun findBody(level: net.minecraft.client.multiplayer.ClientLevel, tag: ArmorStand): Entity? {
        val box = tag.boundingBox.inflate(0.0, 1.5, 0.0)
        return level.getEntities(tag, box) { e ->
            e is Mob && e.isAlive && e !== bossBody && !chiefs.containsKey(e.id)
        }.minByOrNull { it.distanceToSqr(tag) }
    }

    private fun creditNearestToTag(anchor: Vec3) {
        var best = PROXIMITY_RADIUS_SQR
        var closest: Chief? = null
        for (chief in chiefs.values) {
            if (chief.stunned) continue
            val dx = chief.entity.x - anchor.x
            val dz = chief.entity.z - anchor.z
            val distance = dx * dx + dz * dz
            if (distance <= best) {
                best = distance
                closest = chief
            }
        }
        closest?.let { it.evidence += PROXIMITY_EVIDENCE }
    }

    @HandleEvent
    fun onParticle(event: ParticleEvent) {
        if (!possessing || event.type != ParticleTypes.SOUL || event.count != 2) return
        var best = SOUL_RADIUS_SQR
        var closest: Chief? = null
        for (chief in chiefs.values) {
            if (chief.stunned) continue
            val dx = chief.entity.x - event.location.x
            val dy = chief.entity.y + 0.5 - event.location.y
            val dz = chief.entity.z - event.location.z
            val distance = dx * dx + dy * dy + dz * dz
            if (distance <= best) {
                best = distance
                closest = chief
            }
        }
        closest?.let { it.evidence += SOUL_EVIDENCE }
    }

    private fun selectPossessed(): Chief? {
        possessed?.let { if (it.gone || it.stunned) possessed = null }
        var best: Chief? = null
        var bestScore = MIN_EVIDENCE
        for (chief in chiefs.values) {
            if (!chief.stunned && chief.evidence > bestScore) {
                best = chief
                bestScore = chief.evidence
            }
        }
        val current = possessed
        if (best == null) return current
        if (current != null && current !== best && bestScore < current.evidence + SWITCH_MARGIN) return current
        return best
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        val entity = target ?: return
        if (!isActive() || entity.isRemoved) return
        val context = event.context
        val box = entity.boundingBox.inflate(0.05)
        WorldProjection.filledBox(context, box, FILL_COLOR)
        WorldProjection.boxOutline(context, box, COLOR, 2f)
        if (config.line) WorldProjection.lineFromCrosshair(context, entity.position().add(0.0, entity.bbHeight / 2.0, 0.0), COLOR, 2f)
    }

    private const val BOSS_NAME = "Sven Packmaster"
    private const val COLOR = 0xFF55FF55.toInt()
    private const val FILL_COLOR = 0x3055FF55
    private const val PROXIMITY_RADIUS_SQR = 1.5 * 1.5
    private const val PROXIMITY_EVIDENCE = 1.5
    private const val SOUL_RADIUS_SQR = 2.0 * 2.0
    private const val SOUL_EVIDENCE = 4.0
    private const val MIN_EVIDENCE = 3.0
    private const val SWITCH_MARGIN = 2.0
    private const val EVIDENCE_DECAY = 0.9
    private const val STUNNED_HEALTH = 1.0f
}
