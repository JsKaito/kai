package com.kai.features.mining.cutscene

import com.kai.features.mining.cutscene.VanguardTimeline.Companion.INTRO
import com.kai.features.mining.cutscene.VanguardTimeline.Companion.KEY_FADE
import com.kai.features.mining.cutscene.VanguardTimeline.Companion.KEY_IN
import com.kai.features.mining.cutscene.VanguardTimeline.Companion.KEY_START
import com.kai.features.mining.cutscene.VanguardTimeline.Companion.TURN_END
import com.kai.features.mining.cutscene.VanguardTimeline.Companion.TURN_START
import com.kai.ui.OverlayText
import com.kai.ui.Render2D
import com.kai.ui.anim.Ease
import com.kai.ui.anim.CutsceneSound
import com.kai.ui.anim.Pixel
import com.kai.ui.anim.PixelSprite
import com.kai.ui.anim.Pixel.fade
import com.kai.ui.anim.Pixel.rgb
import com.kai.ui.anim3d.Renderer3D
import com.kai.ui.anim3d.Transform
import com.kai.ui.anim3d.Vec3
import com.kai.utils.tracker.ItemTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * One playing of the Vanguard cutscene. The Vanguard Corpse sits in the middle of the screen (a still camera, no
 * room around it); the Skeleton Key comes down into the top of its helmet, turns clockwise and fades away, and the
 * drops worth showing come out of it one by one into the middle of the screen. See [VanguardTimeline].
 *
 * Models are 3D (see [VanguardArt]), effects use Minecraft's own particle textures. It is drawn on the HUD, so the
 * player keeps control.
 */
class VanguardScene(
    private val haul: CorpseHaul,
    private val speed: Float,
    private val sounds: Boolean,
    /** How much faster everything after the corpse opens plays (for corpses with nothing good). Before it opens the
     *  pace is always the same, so it does not give the loot away. */
    private val endSpeed: Float = 1f,
) {
    private val timeline = VanguardTimeline(haul)
    private val startNanos = System.nanoTime()
    private var lastNanos = startNanos
    private var lastTime = -1f
    private val random = Random(startNanos)
    private val renderer = Renderer3D()
    private val sparks = ArrayList<Spark>()
    private val cues = buildCues()

    /** Where the helmet's face and the chest were last frame, for effects started from cues. */
    private var keyhole = Vec3(0f, 21f, 3f)
    private var keySlot = Vec3(0f, 19f, 3f)
    private var visorRoll = 0f
    private var chest = Vec3(0f, 13f, 1f)

    /** Where a revealed drop sits, and where the row of revealed drops is, worked out from the screen's size. */
    private var center = Vec3(0f, 14f, 20f)
    private var trayY = -14f
    private var dropScreenY = 0f
    private var trayScreenY = 0f

    private val time: Float
        get() {
            val elapsed = (System.nanoTime() - startNanos) / 1_000_000f * speed
            val opens = timeline.keyFadeStart
            return if (elapsed <= opens) elapsed else opens + (elapsed - opens) * endSpeed
        }

    val finished: Boolean get() = time >= timeline.end

    fun render(context: GuiGraphicsExtractor) {
        val now = System.nanoTime()
        val seconds = ((now - lastNanos) / 1_000_000_000f).coerceAtMost(0.1f) * speed
        lastNanos = now
        val t = time

        for (cue in cues) if (cue.time > lastTime && cue.time <= t) cue.action()
        updateSparks(seconds)
        lastTime = t

        val width = context.guiWidth()
        val height = context.guiHeight()
        val alpha = min(Ease.outCubic(Ease.progress(t, 0f, INTRO)), 1 - Ease.progress(t, timeline.fadeStart, VanguardTimeline.FADE))
        val moment = timeline.moments.firstOrNull { t >= it.start && t < it.end }
        val focus = moment?.let { momentFocus(it, t) } ?: 0f

        setCamera(width, height)
        // The whole scene jumps when a big drop's corpse bursts open
        val kick = openKick(t)
        renderer.centerX += sin(t * 0.09f) * kick * renderer.unit * 1.4f
        renderer.centerY += cos(t * 0.113f) * kick * renderer.unit * 1.1f
        context.fill(0, 0, width, height, fade(BLACK, alpha * 0.6f))

        // The key's glow, behind the corpse
        val glow = keyGlow(t)
        if (glow > 0f) drawGlow(context, renderer.project(keySlot), glowColor(), glow * alpha, t, 1f + glow * 0.9f)

        // Pass 1: the corpse and the key
        renderer.begin()
        val rise = Ease.outBack(Ease.progress(t, 0f, INTRO + 200f))
        val corpse = VanguardArt.corpse(
            renderer,
            Transform(offset = Vec3(0f, (1 - rise) * -6f, 0f) + suspenseShake(t)),
            VanguardArt.CorpsePose(jolt = corpseJolt(t)),
            fade(WHITE, alpha),
        )
        keyhole = corpse.keyhole
        keySlot = corpse.keySlot
        visorRoll = corpse.visorRoll
        chest = corpse.chest
        addKey(t, alpha)
        renderer.flush(context)
        drawSparks(context, alpha, front = false)

        // A drop's reveal darkens the corpse behind it and lights up around itself
        if (focus > 0f) context.fill(0, 0, width, height, fade(BLACK, 0.5f * focus * alpha))
        if (moment != null) drawMomentLight(context, moment, t, focus * alpha)

        // Big drops sitting in the bottom row keep a beam of light behind them
        for (m in timeline.moments) if (m.big && t >= m.end) drawBeam(context, m, t, alpha)

        // Pass 2: the drops, in front
        renderer.begin()
        for (m in timeline.moments) {
            val pose = momentPose(m, t) ?: continue
            VanguardArt.drop(renderer, m.item.id, pose.center, pose.size, pose.spin, 0.12f, fade(WHITE, alpha))
        }
        for (s in timeline.smalls) {
            val pose = smallPose(s, t) ?: continue
            VanguardArt.drop(renderer, s.item.id, pose.center, pose.size, pose.spin, 0.12f, fade(WHITE, alpha))
        }
        renderer.flush(context)
        drawSparks(context, alpha, front = true)

        drawTexts(context, t, alpha, width, height, moment, focus)

        // The burst when a big drop's corpse opens: a gold flash and a shockwave from the helmet
        if (kick > 0f) {
            val at = renderer.project(keySlot)
            ring(context, at.x, at.y, renderer.unit * (4 + (1 - kick) * 40), fade(GOLD, kick * alpha), 3)
            ring(context, at.x, at.y, renderer.unit * (2 + (1 - kick) * 24), fade(WHITE, kick * 0.7f * alpha), 2)
            context.fill(0, 0, width, height, fade(GOLD, kick * 0.3f * alpha))
        }

        // The flash of a big reveal
        if (moment != null && moment.big) {
            val flash = 1 - Ease.progress(t, moment.start, 320f)
            if (flash > 0f) context.fill(0, 0, width, height, fade(Pixel.lerpColor(WHITE, moment.item.tier.color, 0.35f), flash * 0.6f * alpha))
        }
    }

    // ---- Camera: still, the corpse in the middle ----

    private fun setCamera(width: Int, height: Int) {
        renderer.yaw = YAW
        renderer.pitch = PITCH
        renderer.unit = min(height * 0.62f / 27f, width * 0.55f / 24f)
        renderer.focus = FOCUS
        renderer.centerX = width / 2f
        renderer.centerY = height * 0.52f
        renderer.begin()

        // A revealed drop sits a little above the middle; the row of revealed drops along the bottom edge
        dropScreenY = height * 0.42f
        center = screenPoint(0f, (renderer.centerY - dropScreenY) / renderer.unit)
        trayScreenY = height - TRAY_SIZE * renderer.unit * 0.8f - 6f
        trayY = (renderer.centerY - trayScreenY) / renderer.unit
    }

    /** The world direction towards the camera, and the screen's right and up directions in the world. */
    private val toCamera = Vec3(-cos(PITCH) * sin(YAW), sin(PITCH), cos(PITCH) * cos(YAW))
    private val screenRight = Vec3(cos(YAW), 0f, sin(YAW))
    private val screenUp = Vec3(sin(YAW) * sin(PITCH), cos(PITCH), -cos(YAW) * sin(PITCH))

    /** A point in front of the corpse at ([x], [y]) texels from the middle of the screen. */
    private fun screenPoint(x: Float, y: Float) = FOCUS + toCamera * 24f + screenRight * x + screenUp * y

    // ---- The corpse ----

    private fun corpseJolt(t: Float): Float {
        var jolt = 0f
        for (m in timeline.moments) {
            val since = t - m.start
            if (since in 0f..JOLT) jolt += sin(since / JOLT * PI.toFloat()) * (1 - since / JOLT)
        }
        val landed = t - KEY_IN
        if (landed in 0f..200f) jolt += sin(landed / 200f * PI.toFloat()) * 0.4f
        // Knocked back when a big drop bursts out
        jolt += openKick(t) * 1.5f
        return jolt
    }

    /**
     * While a big drop waits inside, the corpse trembles: gently as the key turns, harder and harder until it opens.
     */
    private fun suspenseShake(t: Float): Vec3 {
        if (!timeline.glow.isJackpot || t < TURN_START || t >= timeline.keyFadeStart) return Vec3.ZERO
        val p = Ease.progress(t, TURN_START, timeline.keyFadeStart - TURN_START)
        val amount = 0.08f + 0.75f * p * p
        return Vec3(sin(t * 0.11f) * amount, sin(t * 0.173f) * amount * 0.4f, cos(t * 0.137f) * amount * 0.6f)
    }

    /** The kick when a big drop's corpse opens: 1 at the moment it opens, gone half a second later. */
    private fun openKick(t: Float): Float {
        if (!timeline.glow.isJackpot || t < timeline.keyFadeStart) return 0f
        val p = Ease.progress(t, timeline.keyFadeStart, 600f)
        return (1 - p) * (1 - p)
    }

    // ---- The key ----

    /**
     * How far the key has turned, 0..1: a quarter turn clockwise as you look at the corpse's face. A saved key turns
     * back the other way afterwards.
     */
    private fun keyTurn(t: Float): Float {
        val turn = Ease.inOutCubic(Ease.progress(t, TURN_START, TURN_END - TURN_START))
        if (!timeline.keySaved) return turn
        return turn - Ease.inOutCubic(Ease.progress(t, timeline.turnBackStart, timeline.turnBackEnd - timeline.turnBackStart))
    }

    /**
     * The key going into the face of the helmet, pointing in, upright with its teeth down; it turns about the way
     * it points. In the key's own space the blade tip is at the origin and the bow is up (+y): turned a quarter
     * about X the blade points into the face (-z), and a quarter about Z puts the key upright with its teeth down.
     */
    private fun keyTransform(t: Float): Transform {
        val come = Ease.progress(t, KEY_START, (KEY_IN - KEY_START) * 0.72f)
        val push = Ease.inCubic(Ease.progress(t, KEY_START + (KEY_IN - KEY_START) * 0.72f, (KEY_IN - KEY_START) * 0.28f))
        // It goes in upright through the middle of the visor's vertical slit and turns there, without moving up or down
        val turned = keyTurn(t)
        val start = keySlot + Vec3(14f, 10f, 34f)
        val ready = keySlot + Vec3(0f, 0f, 8f)
        val inside = keySlot + Vec3(0f, 0f, -KEY_DEPTH)
        val e = Ease.outCubic(come)
        val arc = Vec3(0f, sin(come * PI.toFloat()) * 5f, 0f)
        var position = Vec3.lerp(Vec3.lerp(start, ready, e) + arc, inside, push)
        var rotX = PI.toFloat() / 2
        // A quarter turn clockwise ends with the key lying along the visor line
        var rotZ = -PI.toFloat() / 2 + (-PI.toFloat() / 2 + visorRoll) * turned
        var rotY = (1 - e) * 2.5f
        var scale = KEY_SCALE

        if (timeline.keySaved && t >= timeline.turnBackEnd) {
            // Pulled back out of the face...
            val pull = Ease.inOutCubic(Ease.progress(t, timeline.turnBackEnd, timeline.pullOutEnd - timeline.turnBackEnd))
            position = Vec3.lerp(inside, keySlot + Vec3(0f, 0f, 9f), pull)
            // ...then off to the side, standing up to face you
            val aside = Ease.inOutCubic(Ease.progress(t, timeline.pullOutEnd, timeline.savedAsideEnd - timeline.pullOutEnd))
            if (aside > 0f) {
                val bob = screenUp * (sin(t * 0.003f) * 0.4f)
                position = Vec3.lerp(position, screenPoint(SAVED_X, SAVED_Y) + bob, aside)
                rotX = Ease.lerp(rotX, 0f, aside)
                rotZ = Ease.lerp(rotZ, 0f, aside)
                rotY = Ease.lerp(0f, BASE_SPIN, aside)
                scale = Ease.lerp(KEY_SCALE, SAVED_KEY_SCALE, aside)
                // Upright, its middle (not its tip) at the place
                position = position - Vec3(0f, 8f * scale * aside, 0f)
            }
        }
        return Transform(rotX = rotX, rotY = rotY, rotZ = rotZ, scale = scale, offset = position)
    }

    private fun keyAlpha(t: Float): Float {
        val appear = Ease.progress(t, KEY_START, 250f)
        return if (timeline.keySaved) appear else appear * (1 - Ease.progress(t, timeline.keyFadeStart, KEY_FADE))
    }

    private fun addKey(t: Float, alpha: Float) {
        val keyAlpha = keyAlpha(t) * alpha
        if (keyAlpha <= 0.01f) return
        VanguardArt.key(renderer, keyTransform(t), fade(WHITE, keyAlpha)) { false }
    }

    /** The key fading: its pixels above the helmet drift away as dust, gold if something big is inside. */
    private fun keyDust() {
        val key = keyTransform(timeline.keyFadeStart)
        val color = if (timeline.glow.isJackpot) GOLD else ICE
        for (pixel in VanguardArt.keyPixels) {
            if (pixel.y > 9 || random.nextInt(2) == 0) continue
            sparks += Spark(
                key.apply(pixel.position),
                Vec3(random.nextFloat() * 6 - 3, 3f + random.nextFloat() * 6, random.nextFloat() * 6 - 3),
                Pixel.lerpColor(pixel.color, color, 0.6f),
                life = 0.8f + random.nextFloat() * 0.7f,
                size = 0.9f,
                drag = 1f,
                gravity = -3f,
            )
        }
    }

    /** The glow while the key turns: builds up during the turn, flares at the click, fades with the key. */
    private fun keyGlow(t: Float): Float {
        if (timeline.glow == LootTier.COMMON) return 0f
        // Builds from the start of the turn until the corpse opens: slowly over the longer wait of a big drop
        val build = Ease.inCubic(Ease.progress(t, TURN_START, timeline.keyFadeStart - TURN_START))
        val out = 1 - Ease.progress(t, timeline.keyFadeStart, KEY_FADE + 300f)
        val strength = if (timeline.glow.isJackpot) 1f else 0.55f
        return build * out * strength
    }

    private fun glowColor() = if (timeline.glow.isJackpot) GOLD else PALE

    // ---- Reveals ----

    private class DropPose(val center: Vec3, val size: Float, val spin: Float)

    private fun momentSize(m: VanguardTimeline.Moment): Float {
        val base = if (m.big) BIG_SIZE else SMALL_SIZE
        return if (m.item.id == VanguardArt.SKELETON_KEY) base * 1.5f else base
    }

    private fun traySlot(m: VanguardTimeline.Moment): Vec3 {
        val count = timeline.moments.size
        return screenPoint((m.slot - (count - 1) / 2f) * 9f, trayY)
    }

    private fun momentPose(m: VanguardTimeline.Moment, t: Float): DropPose? {
        if (t < m.start) return null
        val size = momentSize(m)
        val traySize = if (m.item.id == VanguardArt.SKELETON_KEY) TRAY_SIZE * 1.5f else TRAY_SIZE
        val rest = BASE_SPIN + sin(t * 0.0016f) * 0.3f
        val bob = screenUp * (sin(t * 0.003f) * 0.5f)
        return when {
            t < m.enterEnd -> {
                val p = Ease.progress(t, m.start, m.enterEnd - m.start)
                val e = Ease.outCubic(p)
                // Bursts out of the chest spinning fast, slowing to face you
                DropPose(Vec3.lerp(chest, center, e), size * Ease.outBack(p, 1.8f), rest + (1 - e) * 3 * PI.toFloat())
            }
            t < m.spinStart -> DropPose(center + bob, size, rest)
            t < m.spinEnd -> {
                // One full turn on itself, with a little hop
                val p = Ease.progress(t, m.spinStart, m.spinEnd - m.spinStart)
                DropPose(center + screenUp * (sin(p * PI.toFloat()) * 1.5f), size, rest - 2 * PI.toFloat() * Ease.inOutCubic(p))
            }
            t < m.exitStart -> DropPose(center + bob, size, rest)
            t < m.end -> {
                val e = Ease.inOutCubic(Ease.progress(t, m.exitStart, m.end - m.exitStart))
                DropPose(Vec3.lerp(center, traySlot(m), e) + bob * Ease.lerp(1f, 0.5f, e), Ease.lerp(size, traySize, e), rest + trayTurn(m, t))
            }
            else -> DropPose(traySlot(m) + bob * 0.5f, traySize, rest + trayTurn(m, t))
        }
    }

    /** Where a small drop lands: alternately left and right of the corpse, in columns of three. */
    private fun smallSlot(s: VanguardTimeline.Small): Vec3 {
        val side = if (s.slot % 2 == 0) -1f else 1f
        val k = s.slot / 2
        val column = SMALL_COLUMNS.getOrElse(k / SMALL_ROWS.size) { SMALL_COLUMNS.last() + 7f * (k / SMALL_ROWS.size - SMALL_COLUMNS.size + 1) }
        return screenPoint(side * column, SMALL_ROWS[k % SMALL_ROWS.size])
    }

    /** A small drop bursting out of the chest and arcing out to its place at the side, then bobbing there. */
    private fun smallPose(s: VanguardTimeline.Small, t: Float): DropPose? {
        if (t < s.start) return null
        val spin = t * 0.002f + s.slot * 1.1f
        val slot = smallSlot(s)
        if (t >= s.landAt) {
            val bob = sin(t * 0.003f + s.slot) * 0.4f * Ease.progress(t, s.landAt, 400f)
            return DropPose(slot + screenUp * bob, SMALL_ITEM_SIZE, spin)
        }
        val p = Ease.progress(t, s.start, s.landAt - s.start)
        val arc = screenUp * (sin(p * PI.toFloat()) * 6f)
        return DropPose(Vec3.lerp(chest, slot, Ease.outCubic(p)) + arc, SMALL_ITEM_SIZE * Ease.outBack(p), spin)
    }

    /**
     * The extra turn of a drop on its way to the row and in it: it picks up speed smoothly from standing still, so
     * the spin never jumps.
     */
    private fun trayTurn(m: VanguardTimeline.Moment, t: Float): Float {
        val ramp = m.end - m.exitStart
        return when {
            t < m.exitStart -> 0f
            t < m.end -> TRAY_SPIN / 2 * (t - m.exitStart) * (t - m.exitStart) / ramp
            else -> TRAY_SPIN / 2 * ramp + TRAY_SPIN * (t - m.end)
        }
    }

    /** How much a reveal holds the screen: up as the drop comes out, down as it goes to the row. */
    private fun momentFocus(m: VanguardTimeline.Moment, t: Float): Float =
        min(Ease.progress(t, m.start, 250f), 1 - Ease.progress(t, m.exitStart, m.end - m.exitStart))

    private fun drawMomentLight(context: GuiGraphicsExtractor, m: VanguardTimeline.Moment, t: Float, strength: Float) {
        if (strength <= 0.01f) return
        val pose = momentPose(m, t) ?: return
        val at = renderer.project(pose.center)
        drawGlow(context, at, m.item.tier.color, strength, t, if (m.big) 1.6f else 1f)

        // Shockwaves as it comes out: three for a big reveal, one for a small one
        val waves = if (m.big) listOf(0f, 220f, 440f) else listOf(0f)
        for (delay in waves) {
            val wave = Ease.progress(t, m.start + delay, 700f)
            if (wave <= 0f || wave >= 1f) continue
            ring(context, at.x, at.y, renderer.unit * (4 + Ease.outCubic(wave) * (if (m.big) 30 else 18)), fade(m.item.tier.color, (1 - wave) * strength), 2)
        }
        // And one more when it finishes its turn
        val turned = Ease.progress(t, m.spinEnd, 500f)
        if (t >= m.spinEnd && turned < 1f) ring(context, at.x, at.y, renderer.unit * (6 + Ease.outCubic(turned) * 14), fade(WHITE, (1 - turned) * strength), 1)
    }

    /**
     * The beam behind a big drop in the bottom row, like a rare drop's light: a column of its color rising from it,
     * brighter in the middle and fading towards the top, small rays turning behind it, a pulsing ring at its foot,
     * and sparks drifting up. The Frostbitten Dye's beam shifts between ice blue and pink.
     */
    private fun drawBeam(context: GuiGraphicsExtractor, m: VanguardTimeline.Moment, t: Float, alpha: Float) {
        val strength = Ease.outCubic(Ease.progress(t, m.end, 500f)) * alpha
        if (strength <= 0.01f) return
        val at = renderer.project(traySlot(m))
        val special = m.item.tier == LootTier.SPECIAL
        val color = if (special) Pixel.lerpColor(m.item.tier.color, rgb(0xFF6BD6), (sin(t * 0.002f) + 1) / 2) else m.item.tier.color
        val unit = renderer.unit
        val height = unit * 14
        val x = at.x.roundToInt()
        val base = at.y.roundToInt()
        val steps = 14
        for (i in 0 until steps) {
            val top = (base - height * (i + 1) / steps).roundToInt()
            val bottom = (base - height * i / steps).roundToInt()
            val fadeUp = 1 - i / steps.toFloat()
            val outer = (unit * 2.6f).roundToInt()
            val inner = max(1, (unit * 0.9f).roundToInt())
            context.fill(x - outer, top, x + outer, bottom, fade(color, 0.16f * fadeUp * strength))
            context.fill(x - inner, top, x + inner, bottom, fade(Pixel.lerpColor(color, WHITE, 0.5f), 0.4f * fadeUp * strength))
        }
        drawRays(context, at.x, at.y, 10, unit * 9, t * 0.0007f, fade(color, 0.3f * strength))
        val pulse = (t - m.end) % 1200f / 1200f
        ring(context, at.x, at.y, unit * (2.5f + pulse * 5f), fade(color, (1 - pulse) * 0.6f * strength), 1)
        if (random.nextFloat() < 0.25f) {
            sparks += Spark(
                traySlot(m) + screenRight * (random.nextFloat() * 4 - 2),
                screenUp * (8f + random.nextFloat() * 8),
                Pixel.lerpColor(color, WHITE, random.nextFloat() * 0.5f),
                life = 0.9f + random.nextFloat() * 0.6f,
                size = 0.9f,
                twinkle = true,
            )
        }
    }

    /** Light rays turning around a point with a soft diamond of light in the middle. */
    private fun drawGlow(context: GuiGraphicsExtractor, at: Vec3, color: Int, strength: Float, t: Float, scale: Float) {
        val reach = renderer.unit * 14 * scale
        drawRays(context, at.x, at.y, 16, reach * 2f, t * 0.0005f, fade(color, 0.45f * strength))
        drawRays(context, at.x, at.y, 8, reach * 1.5f, -t * 0.0008f, fade(Pixel.lerpColor(color, WHITE, 0.5f), 0.25f * strength))
        val pose = context.pose()
        for ((size, opacity) in listOf(1.2f to 0.12f, 0.85f to 0.2f, 0.55f to 0.3f)) {
            val half = (reach * size / 2).roundToInt()
            pose.pushMatrix()
            pose.translate(at.x, at.y)
            pose.rotate((PI / 4).toFloat() + sin(t * 0.002f) * 0.08f)
            context.fill(-half, -half, half, half, fade(Pixel.lerpColor(color, WHITE, 0.3f), opacity * strength))
            pose.popMatrix()
        }
    }

    private fun drawRays(context: GuiGraphicsExtractor, x: Float, y: Float, count: Int, length: Float, rotation: Float, color: Int) {
        if ((color ushr 24) < 2) return
        val pose = context.pose()
        val alpha = ((color ushr 24) and 0xFF) / 255f
        val opaque = color or 0xFF000000.toInt()
        val l = length.roundToInt()
        val w = max(1, (length / 45f).roundToInt())
        for (i in 0 until count) {
            pose.pushMatrix()
            pose.translate(x, y)
            pose.rotate(rotation + i * 2 * PI.toFloat() / count)
            context.fill(l / 10, -w, l / 3, w, color)
            context.fill(l / 3, -w, l * 2 / 3, w, fade(opaque, alpha * 0.6f))
            context.fill(l * 2 / 3, -w / 2 - 1, l, w / 2 + 1, fade(opaque, alpha * 0.3f))
            pose.popMatrix()
        }
    }

    private fun ring(context: GuiGraphicsExtractor, x: Float, y: Float, radius: Float, color: Int, thickness: Int) {
        val cx = x.roundToInt()
        val cy = y.roundToInt()
        val r = radius.roundToInt()
        context.fill(cx - r, cy - r, cx + r, cy - r + thickness, color)
        context.fill(cx - r, cy + r - thickness, cx + r, cy + r, color)
        context.fill(cx - r, cy - r, cx - r + thickness, cy + r, color)
        context.fill(cx + r - thickness, cy - r, cx + r, cy + r, color)
    }

    // ---- Text ----

    private fun drawTexts(
        context: GuiGraphicsExtractor,
        t: Float,
        alpha: Float,
        width: Int,
        height: Int,
        moment: VanguardTimeline.Moment?,
        focus: Float,
    ) {
        if (alpha < 0.15f) return
        val middle = width / 2f

        if (moment != null && focus * alpha > 0.2f) {
            val item = moment.item
            val textAlpha = focus * alpha
            // How far the drop reaches up and down on the screen, turned in 3D
            val reach = momentSize(moment) * renderer.unit * 0.85f
            val name = item.name + if (item.amount > 1) " x${item.amount}" else ""
            val nameColor = Pixel.lerpColor(item.tier.color, WHITE, 0.3f)
            val nameSize = if (moment.big) 2f else 1.6f
            drawText(context, name, middle, dropScreenY - reach - 10f - 9f * nameSize, nameSize, fade(nameColor, textAlpha))

            // After its turn, below it: the value counting up, then its chance
            if (t >= moment.spinEnd) {
                val valueY = dropScreenY + reach + 8f
                val valueSize = if (moment.big) 1.8f else 1.5f
                val count = Ease.outCubic(Ease.progress(t, moment.spinEnd, 800f))
                if (item.value > 0) {
                    drawFormatted(context, ItemTracker.formatCoins(item.value * count, plusSign = true), middle, valueY, valueSize)
                }
                val chanceAlpha = Ease.progress(t, moment.spinEnd + 350f, 300f) * textAlpha
                if (item.chance != null && chanceAlpha > 0.2f) {
                    drawText(context, item.chance, middle, valueY + 9f * valueSize + 4f, 1.2f, fade(rgb(0xBBBBBB), chanceAlpha))
                }
            }
        }

        // The amounts under the small drops
        for (s in timeline.smalls) {
            if (t < s.landAt || s.item.amount <= 1) continue
            // At the item's bottom right corner, like an inventory stack
            val at = renderer.project(smallSlot(s) + screenRight * (SMALL_ITEM_SIZE * 0.5f) - screenUp * (SMALL_ITEM_SIZE * 0.45f))
            drawText(context, "x${s.item.amount}", at.x, at.y - 4f, 0.9f, fade(WHITE, alpha * Ease.progress(t, s.landAt, 200f)))
        }

        // A saved key, beside the corpse, with its tag
        if (timeline.keySaved && t >= timeline.savedAsideEnd - 150f) {
            val tagAlpha = Ease.progress(t, timeline.savedAsideEnd - 150f, 300f) * alpha
            if (tagAlpha > 0.2f) {
                val under = renderer.project(screenPoint(SAVED_X, SAVED_Y - 5f))
                drawText(context, "Key saved!", under.x, under.y + 2f, 1f, fade(SAVED_GREEN, tagAlpha))
                drawText(context, "Resourceful", under.x, under.y + 12f, 0.75f, fade(rgb(0xAAAAAA), tagAlpha))
            }
        }

        // The corpse's profit, counting up, at the top of the screen
        if (t >= timeline.summaryStart) {
            val count = Ease.outCubic(Ease.progress(t, timeline.summaryStart, VanguardTimeline.COUNT))
            val text = ItemTracker.formatProfit(haul.profit * count)
            val size = 2.6f
            val y = height * 0.05f
            // A soft orange oval of light behind the number, breathing gently: one smooth gradient texture, so it fades
            // out evenly instead of in steps
            val appear = Ease.outCubic(Ease.progress(t, timeline.summaryStart, 400f)) * alpha
            val breathe = 0.85f + sin(t * 0.004f) * 0.15f
            val halfWidth = OverlayText.width(text) * size / 2f
            val middleY = y + 4.5f * size
            val rx = halfWidth + 44f
            val ry = 4.5f * size + 24f
            val pose = context.pose()
            pose.pushMatrix()
            pose.translate(middle - rx, middleY - ry)
            pose.scale(2 * rx / PROFIT_GLOW_SPRITE.width, 2 * ry / PROFIT_GLOW_SPRITE.height)
            PROFIT_GLOW_SPRITE.draw(context, 0f, 0f, fade(PROFIT_GLOW, 0.6f * breathe * appear))
            pose.popMatrix()
            drawFormatted(context, text, middle, y, size)
        }
    }

    private fun drawText(context: GuiGraphicsExtractor, text: String, centerX: Float, y: Float, size: Float, color: Int) {
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(centerX - Render2D.textWidth(text) * size / 2f, y)
        pose.scale(size, size)
        context.text(Render2D.font, text, 0, 0, color, true)
        pose.popMatrix()
    }

    private fun drawFormatted(context: GuiGraphicsExtractor, text: String, centerX: Float, y: Float, size: Float) {
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(centerX - OverlayText.width(text) * size / 2f, y)
        pose.scale(size, size)
        OverlayText.draw(context, text, 0, 0, WHITE, true)
        pose.popMatrix()
    }

    // ---- Particles, with Minecraft's own particle textures ----

    private class Spark(
        var position: Vec3,
        var velocity: Vec3,
        val color: Int,
        val life: Float,
        val size: Float = 1f,
        val gravity: Float = 0f,
        val drag: Float = 0f,
        /** A twinkling firework spark; otherwise a soft dot. */
        val twinkle: Boolean = false,
        /** Drawn over the drops rather than behind them. */
        val front: Boolean = false,
    ) {
        var age = 0f
    }

    private fun updateSparks(seconds: Float) {
        if (seconds <= 0f) return
        val iterator = sparks.iterator()
        while (iterator.hasNext()) {
            val s = iterator.next()
            s.age += seconds
            if (s.age >= s.life) {
                iterator.remove()
                continue
            }
            val keep = (1 - s.drag * seconds).coerceIn(0f, 1f)
            s.velocity = Vec3(s.velocity.x * keep, s.velocity.y * keep - s.gravity * seconds, s.velocity.z * keep)
            s.position = s.position + s.velocity * seconds
        }
        while (sparks.size > 500) sparks.removeAt(0)
    }

    private fun drawSparks(context: GuiGraphicsExtractor, alpha: Float, front: Boolean) {
        for (s in sparks) {
            if (s.front != front) continue
            val life = s.age / s.life
            val fadeOut = ((1 - life) / 0.35f).coerceIn(0f, 1f)
            val color = fade(s.color, fadeOut * alpha)
            if ((color ushr 24) < 4) continue
            val p = renderer.project(s.position)
            val size = max(2, (s.size * renderer.unit).roundToInt())
            // Firework sparks run through their eight frames, big to small, like in game
            val texture = if (s.twinkle) SPARKS[(7 - (life * 8).toInt()).coerceIn(0, 7)] else DOT
            val x = p.x.roundToInt() - size / 2
            val y = p.y.roundToInt() - size / 2
            context.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0f, 0f, size, size, size, size, color)
        }
    }

    private fun burst(at: Vec3, count: Int, color: Int, speed: Float, front: Boolean, gravity: Float = 0f) {
        repeat(count) {
            val yaw = random.nextFloat() * 2 * PI.toFloat()
            val pitch = (random.nextFloat() - 0.5f) * PI.toFloat()
            val velocity = speed * (0.4f + random.nextFloat() * 0.6f)
            sparks += Spark(
                at,
                Vec3(cos(yaw) * cos(pitch), sin(pitch), sin(yaw) * cos(pitch)) * velocity,
                if (random.nextInt(3) == 0) Pixel.lerpColor(color, WHITE, 0.6f) else color,
                life = 0.6f + random.nextFloat() * 0.7f,
                size = 1.4f + random.nextFloat() * 0.8f,
                drag = 2f,
                gravity = gravity,
                twinkle = true,
                front = front,
            )
        }
    }

    private fun confetti(at: Vec3) {
        val colors = listOf(rgb(0x4FE3FF), rgb(0xFF6BD6), rgb(0xFFE27A), WHITE, rgb(0x2E7BFF))
        repeat(80) {
            val yaw = random.nextFloat() * 2 * PI.toFloat()
            val velocity = 14f + random.nextFloat() * 18
            sparks += Spark(
                at,
                Vec3(cos(yaw) * velocity * 0.7f, 16f + random.nextFloat() * 18, sin(yaw) * velocity * 0.7f),
                colors[random.nextInt(colors.size)],
                life = 1.8f + random.nextFloat() * 0.8f,
                size = 1f + random.nextFloat() * 0.6f,
                drag = 0.9f,
                gravity = 26f,
                front = true,
            )
        }
    }

    /** Sparks circling around the helmet.s face while the key turns. */
    private fun glowSpark(t: Float) {
        val angle = t * 0.012f
        val radius = 7f
        sparks += Spark(
            keySlot + Vec3(cos(angle) * radius, sin(angle) * radius, 2f),
            Vec3(-sin(angle) * 6f, cos(angle) * 6f + 3f, 4f + random.nextFloat() * 4),
            Pixel.lerpColor(glowColor(), WHITE, random.nextFloat() * 0.5f),
            life = 0.7f + random.nextFloat() * 0.4f,
            size = 1.1f,
            drag = 0.5f,
            twinkle = true,
        )
    }

    // ---- Cues: sounds and bursts at fixed moments ----

    private class Cue(val time: Float, val action: () -> Unit)

    /**
     * Sounds and bursts at fixed moments. The rewarding sounds (arpeggios, coin ticks, melodies) are kept for
     * corpses with something worth having: a corpse of only small drops gets a few plain sounds.
     */
    private fun buildCues(): List<Cue> = buildList {
        val exciting = timeline.glow != LootTier.COMMON
        add(Cue(KEY_IN) { sound(SoundEvents.VAULT_INSERT_ITEM, 1f, 0.9f) })

        // The turn: a rising arpeggio when something good is inside (a bell doubles it for a big drop), and the glow
        if (exciting) {
            val jackpot = timeline.glow.isJackpot
            CHORD.forEachIndexed { index, pitch ->
                add(Cue(TURN_START + (TURN_END - TURN_START) * index / CHORD.size) {
                    sound(SoundEvents.NOTE_BLOCK_PLING.value(), pitch, 0.5f)
                    if (jackpot) sound(SoundEvents.NOTE_BLOCK_BELL.value(), pitch, 0.45f)
                })
            }
            var at = TURN_START + 300f
            while (at < timeline.keyFadeStart + 200f) {
                val time = at
                add(Cue(time) { glowSpark(time) })
                at += if (jackpot) 35f else 80f
            }
        } else {
            add(Cue(TURN_START + 150f) { sound(SoundEvents.LEVER_CLICK, 0.7f, 0.5f) })
        }
        add(Cue(TURN_END) {
            sound(SoundEvents.VAULT_ACTIVATE, 1.1f, 0.8f)
            when {
                timeline.glow.isJackpot -> {
                    sound(SoundEvents.NOTE_BLOCK_BELL.value(), 2f, 0.6f)
                    sound(SoundEvents.FIREWORK_ROCKET_TWINKLE, 1.2f, 0.5f)
                    burst(keySlot, 40, GOLD, 22f, front = false)
                }
                exciting -> burst(keySlot, 18, PALE, 14f, front = false)
                else -> burst(keySlot, 8, ICE, 8f, front = false)
            }
        })
        // A big drop inside: a drum roll that speeds up and swells while the corpse shakes, then a bang as it opens
        if (timeline.glow.isJackpot) {
            val rollEnd = timeline.keyFadeStart - 40f
            var at = TURN_END + 150f
            var gap = 240f
            while (at < rollEnd) {
                val p = (at - TURN_END) / (rollEnd - TURN_END)
                add(Cue(at) { sound(SoundEvents.NOTE_BLOCK_SNARE.value(), 0.9f + p * 0.6f, 0.3f + p * 0.5f) })
                at += gap
                gap = max(45f, gap * 0.86f)
            }
            add(Cue(TURN_END + 100f) { sound(SoundEvents.BEACON_POWER_SELECT, 0.6f, 0.6f) })
            add(Cue(timeline.keyFadeStart) {
                sound(SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1f, 1f)
                sound(SoundEvents.NOTE_BLOCK_BELL.value(), 2f, 0.7f)
                burst(keySlot, 80, GOLD, 34f, front = true)
                burst(chest, 40, WHITE, 26f, front = true)
            })
        }

        if (timeline.keySaved) {
            add(Cue(timeline.turnBackStart) { sound(SoundEvents.VAULT_DEACTIVATE, 1.2f, 0.7f) })
            add(Cue(timeline.pullOutEnd) { sound(SoundEvents.ITEM_PICKUP, 0.8f, 0.6f) })
            add(Cue(timeline.savedAsideEnd) {
                sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.1f, 0.6f)
                burst(screenPoint(SAVED_X, SAVED_Y), 16, SAVED_GREEN, 10f, front = true)
            })
        } else {
            add(Cue(timeline.keyFadeStart) {
                sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.6f, 0.5f)
                keyDust()
            })
        }

        for (m in timeline.moments) {
            val tier = m.item.tier
            // The burst out of the corpse, and the drop's own melody
            add(Cue(m.start) {
                when {
                    tier == LootTier.SPECIAL -> {
                        sound(SoundEvents.FIREWORK_ROCKET_BLAST, 1f, 0.7f)
                        confetti(chest)
                        burst(chest, 80, tier.color, 32f, front = true)
                    }
                    m.big -> {
                        sound(SoundEvents.FIREWORK_ROCKET_BLAST, 1f, 0.7f)
                        burst(chest, 70, tier.color, 30f, front = true)
                    }
                    else -> burst(chest, 30, tier.color, 20f, front = true)
                }
            })
            melody(m.start + 150f, melodyFor(tier))

            // Sparkles around it while it holds the screen
            var at = m.enterEnd
            while (at < m.exitStart) {
                add(Cue(at) {
                    val angle = random.nextFloat() * 2 * PI.toFloat()
                    val distance = momentSize(m) * (0.6f + random.nextFloat() * 0.4f)
                    sparks += Spark(
                        center + screenRight * (cos(angle) * distance) + screenUp * (sin(angle) * distance),
                        screenUp * 2f,
                        Pixel.lerpColor(tier.color, WHITE, random.nextFloat() * 0.6f),
                        life = 0.6f + random.nextFloat() * 0.5f,
                        size = 1.2f,
                        twinkle = true,
                        front = true,
                    )
                })
                at += if (m.big) 55f else 110f
            }
            add(Cue(m.spinStart) { sound(SoundEvents.ENDER_CHEST_OPEN, 1.6f, 0.35f) })
            add(Cue(m.spinEnd) {
                sound(SoundEvents.NOTE_BLOCK_CHIME.value(), if (m.big) 1.5f else 1.2f, 0.7f)
                burst(center, if (m.big) 30 else 14, WHITE, 18f, front = true)
            })
            // The value counting up: coin ticks climbing in pitch, then a reward
            countTicks(m.spinEnd, 800f)
            add(Cue(m.spinEnd + 800f) {
                sound(SoundEvents.NOTE_BLOCK_PLING.value(), 2f, if (m.big) 0.6f else 0.5f)
            })
            add(Cue(m.end) { sound(SoundEvents.ITEM_PICKUP, 1.2f, 0.45f) })
        }

        // Small drops: always just a plain pop as each comes out
        for (s in timeline.smalls) {
            add(Cue(s.start) { sound(SoundEvents.VAULT_EJECT_ITEM, 1f + s.slot * 0.05f, 0.4f) })
            add(Cue(s.landAt) {
                burst(smallSlot(s), 6, ICE, 6f, front = true)
            })
        }

        if (exciting && haul.profit >= 0) countTicks(timeline.summaryStart, VanguardTimeline.COUNT)
        add(Cue(timeline.countEnd) {
            when {
                haul.profit < 0 -> sound(SoundEvents.VAULT_INSERT_ITEM_FAIL, 0.8f, 0.5f)
                exciting -> {
                    sound(SoundEvents.PLAYER_LEVELUP, 1.5f, 0.4f)
                    sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 2f, 0.45f)
                }
                else -> sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f, 0.4f)
            }
        })
    }

    /** One note of a melody: when (ms from its start), which sound, the pitch, how loud. */
    private class Note(val at: Float, val instrument: SoundEvent, val pitch: Float, val volume: Float = 0.6f)

    private fun MutableList<Cue>.melody(start: Float, notes: List<Note>) {
        for (note in notes) add(Cue(start + note.at) { sound(note.instrument, note.pitch, note.volume) })
    }

    /**
     * Each drop worth showing has its own jackpot jingle on note blocks, written for this mod after the feel of
     * SkyBlock's rare dye drop sound: major chords climbing a whole tone at a time, D, then E, then F#, each played
     * as a quick rising arpeggio over a bass note, landing on the F# chord with bells ringing on top. That climb
     * (the flat sixth, the flat seventh, then home) is the classic "you won" cadence.
     * - Frostbitten Dye and Shattered Locket: all three chords, a bell trill, the full final chord with chimes, and
     *   an echo.
     * - Skeleton Key, Caged Wisp: one quick F# arpeggio and a bell.
     */
    private fun melodyFor(tier: LootTier): List<Note> {
        val pling = SoundEvents.NOTE_BLOCK_PLING.value()
        val bell = SoundEvents.NOTE_BLOCK_BELL.value()
        val chime = SoundEvents.NOTE_BLOCK_CHIME.value()
        val bass = SoundEvents.NOTE_BLOCK_BASS.value()
        val beat = if (tier.isJackpot) 95f else 90f
        val notes = mutableListOf<Note>()
        fun play(step: Int, pitch: Float, sound: SoundEvent = pling, volume: Float = 0.7f) {
            notes += Note(step * beat, sound, pitch, volume)
        }
        /** A rising arpeggio of a major chord (root, third, fifth, octave) over its bass note, then the chord struck. */
        fun climb(step: Int, chord: List<Float>, strike: Boolean = true) {
            play(step, chord[0], bass, 0.8f)
            chord.forEachIndexed { i, pitch -> play(step + i, pitch) }
            if (strike) {
                play(step + 4, chord[0], volume = 0.5f)
                play(step + 4, chord[1], volume = 0.5f)
                play(step + 4, chord[2], volume = 0.5f)
                play(step + 4, chord[3], bell, 0.55f)
            }
        }
        /** Bells ringing between the top two notes of the F# chord, like a jackpot paying out. */
        fun trill(step: Int, length: Int) {
            for (i in 0 until length) play(step + i, if (i % 2 == 0) F_SHARP_MAJOR[3] else F_SHARP_MAJOR[2], bell, 0.45f)
        }
        /** The last notes ringing out, quieter and lower each time, like an echo. */
        fun echo(step: Int) {
            play(step, F_SHARP_MAJOR[3], chime, 0.35f)
            play(step + 2, F_SHARP_MAJOR[2], chime, 0.28f)
            play(step + 4, F_SHARP_MAJOR[1], chime, 0.22f)
        }
        fun finale(step: Int) {
            play(step, F_SHARP_MAJOR[0], bass, 0.9f)
            F_SHARP_MAJOR.take(3).forEach { play(step, it, volume = 0.65f) }
            play(step, F_SHARP_MAJOR[3], bell, 0.65f)
            play(step, F_SHARP_MAJOR[3], chime, 0.5f)
            play(step + 3, F_SHARP_MAJOR[2], chime, 0.4f)
            play(step + 4, F_SHARP_MAJOR[3], chime, 0.45f)
        }
        when (tier) {
            // The Frostbitten Dye and the Shattered Locket share the jingle. It starts low and slow and climbs the whole
            // note block range, getting faster and louder: D, E and F# low, then D, E and F# again an octave up, then
            // the bell trill, the chord and its echo. About 4 seconds.
            LootTier.SPECIAL, LootTier.LEGENDARY -> {
                var time = 0f
                var gap = 165f
                var loudness = 0.45f
                fun arpeggio(chord: List<Float>, root: Float) {
                    notes += Note(time, bass, root, 0.85f)
                    for (pitch in chord) {
                        notes += Note(time, pling, pitch, loudness)
                        time += gap
                        gap = max(85f, gap * 0.94f)
                        loudness = min(0.8f, loudness + 0.018f)
                    }
                }
                arpeggio(LOW_D_MAJOR, D_MAJOR[0])
                arpeggio(LOW_E_MAJOR, E_MAJOR[0])
                arpeggio(LOW_F_SHARP_MAJOR, F_SHARP_MAJOR[0])
                arpeggio(D_MAJOR, D_MAJOR[0])
                arpeggio(E_MAJOR, E_MAJOR[0])
                arpeggio(F_SHARP_MAJOR, F_SHARP_MAJOR[0])
                val trillStart = (time / beat).roundToInt()
                trill(trillStart, 8)
                finale(trillStart + 9)
                echo(trillStart + 14)
            }
            LootTier.UNCOMMON -> {
                F_SHARP_MAJOR.forEachIndexed { i, pitch -> play(i, pitch, volume = 0.6f) }
                play(4, F_SHARP_MAJOR[3], bell, 0.5f)
            }
            LootTier.COMMON -> {}
        }
        return notes
    }


    /** Coin ticks while a number counts up from [start] for [length]: closer together and higher as it goes. */
    private fun MutableList<Cue>.countTicks(start: Float, length: Float) {
        val ticks = 12
        for (i in 0 until ticks) {
            val p = i / ticks.toFloat()
            // The count eases out, so the ticks follow its curve
            val at = start + length * (1 - kotlin.math.sqrt(1 - p))
            add(Cue(at) { sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8f + p, 0.3f) })
        }
    }

    private fun sound(event: SoundEvent, pitch: Float, volume: Float) {
        if (!sounds) return
        // Played at its own volume whatever the volume sliders are (like SkyHanni), and as Minecraft caps a sound at
        // full volume, a louder one is the same sound played twice at once
        var left = volume * VOLUME_BOOST
        while (left > 0.05f) {
            CutsceneSound.play(event, pitch, left.coerceAtMost(1f))
            left -= 1f
        }
    }

    companion object {
        /** All the animation's sounds are this much louder than the volumes written in the cues. */
        private const val VOLUME_BOOST = 1.8f

        // The chords of the jingles as note block pitches (1 is F#4): root, third, fifth, octave.
        // In the companion so they exist before the cues are built.
        private val D_MAJOR = listOf(0.793701f, 1.0f, 1.189207f, 1.587401f)
        private val E_MAJOR = listOf(0.890899f, 1.122462f, 1.334840f, 1.781797f)
        private val F_SHARP_MAJOR = listOf(1.0f, 1.259921f, 1.498307f, 2.0f)

        // The same chords at the bottom of the note block range (its lowest note is F#3, pitch 0.5)
        private val LOW_D_MAJOR = listOf(0.5f, 0.594604f, 0.793701f)
        private val LOW_E_MAJOR = listOf(0.561231f, 0.667420f, 0.890899f)
        private val LOW_F_SHARP_MAJOR = listOf(0.629961f, 0.749154f, 1.0f)

        private val WHITE = rgb(0xFFFFFF)
        private val BLACK = rgb(0x000000)
        private val ICE = rgb(0xE6F6FF)
        private val GOLD = rgb(0xFFC23A)
        private val PALE = rgb(0xD8E4FF)
        private val SAVED_GREEN = rgb(0x55FF55)
        private val PROFIT_GLOW = rgb(0xFF9A2E)

        /**
         * A soft oval of light, white and fully bright in the middle and fading smoothly to nothing at its edge; tinted
         * when drawn. Big enough that scaled up its texels still fade smoothly.
         */
        private val PROFIT_GLOW_SPRITE = PixelSprite("vanguard_profit_glow", 256, 128) { x, y ->
            val nx = (x + 0.5f - 128f) / 128f
            val ny = (y + 0.5f - 64f) / 64f
            val d = nx * nx + ny * ny
            val a = if (d >= 1f) 0f else (1 - d) * (1 - d)
            ((a * 255).toInt() shl 24) or 0xFFFFFF
        }

        /** A major chord, as note block pitches, for the arpeggio while the key turns. */
        private val CHORD = listOf(0.749f, 0.944f, 1.122f, 1.498f)

        private val SPARKS = (0..7).map { Identifier.withDefaultNamespace("textures/particle/spark_$it.png") }
        private val DOT = Identifier.withDefaultNamespace("textures/particle/generic_0.png")

        private const val YAW = 0.42f
        private const val PITCH = 0.2f
        private val FOCUS = Vec3(0f, 13f, 1f)

        /** The key is this big next to the corpse, and goes this deep into the helmet. */
        private const val KEY_SCALE = 0.55f
        private const val KEY_DEPTH = 3.6f

        /** A saved key waiting aside. */
        private const val SAVED_KEY_SCALE = 0.45f

        private const val BIG_SIZE = 13f
        private const val SMALL_SIZE = 9.5f
        private const val TRAY_SIZE = 4.5f

        /** Where a saved key waits, beside the corpse. */
        private const val SAVED_X = 27f
        private const val SAVED_Y = 6f

        /** Small drops: their size, and the columns they fly out to on both sides of the corpse. */
        private const val SMALL_ITEM_SIZE = 5.5f
        private val SMALL_COLUMNS = listOf(14f, 22f)
        private val SMALL_ROWS = listOf(8.5f, 0f, -8.5f)
        private const val BASE_SPIN = -0.35f

        /** How fast drops in the bottom row turn, radians per millisecond. */
        private const val TRAY_SPIN = 0.002f

        /** How long the corpse jolts when something comes out of it. */
        private const val JOLT = 280f
    }
}
