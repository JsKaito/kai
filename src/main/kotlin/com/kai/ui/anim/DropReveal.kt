package com.kai.ui.anim

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ItemPriceApi
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.DelayedRun
import com.kai.utils.StringUtils.shortFormat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/**
 * A rare drop revealed in the middle of the screen, like a loot box opening: the item bursts out with a shockwave ring
 * and a flash, then floats over turning light rays, with sparks, drifting squares, confetti and fireworks around it, while
 * "RARE DROP!" and its name are typed under it. The world behind is dimmed. About four seconds; the next drop waits for
 * it to end.
 * A drop that isn't [Drop.big] gets the mini reveal instead: smaller and higher up, without the dimming, confetti and
 * fireworks, a short jingle, about two and a half seconds.
 */
@KaiModule
object DropReveal {
    /** A drop to reveal: [color] (RGB) tints the rings, rays and particles; [big] false for the mini reveal. */
    class Drop(val id: String, val name: String, val color: Int, val stack: ItemStack?, val big: Boolean = true)

    private val queue = ArrayDeque<Drop>()
    private var current: Drop? = null
    private var stack: ItemStack = ItemStack.EMPTY
    private var price: String? = null
    private var startedAt = 0L
    private var lastFrame = 0L
    private var sound = true
    private var volume = 1f
    private var big = true
    private var title = DEFAULT_TITLE

    /**
     * The drop's own header, as Hypixel writes it in the drop message ("§d§lCRAZY RARE DROP!", "PRAY TO RNGESUS DROP!",
     * the same tier the RNG Meter gives it), kept a few seconds for the reveal of the item that reaches the inventory.
     */
    private var lastTier: String? = null
    private var lastTierAt = 0L

    /** Shows [tier] as the header of the next reveal (the Debug buttons use it). */
    fun setNextTier(tier: String) {
        lastTier = tier
        lastTierAt = System.currentTimeMillis()
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        // A player's message has a colon before it; Hypixel's drop messages start with the tier
        val clean = event.cleanMessage
        if (!dropMessagePattern.containsMatchIn(clean) || ':' in clean.substringBefore("DROP!")) return
        val end = event.message.indexOf("DROP!")
        if (end < 0) return
        val tier = event.message.substring(0, end + "DROP!".length).trim()
        // The message can come just after the item reached the inventory: the reveal that just started takes it
        if (current != null && title == DEFAULT_TITLE && (System.nanoTime() - startedAt) / 1e9f < TEXT_AT) title = tier
        else setNextTier(tier)
    }
    private val total get() = if (big) TOTAL else MINI_TOTAL

    /** The size of the mini reveal against the big one. */
    private val k get() = if (big) 1f else 0.5f

    private class Spark(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        val color: Int, val life: Float, val size: Float, val sparkle: Boolean, val drag: Float, val gravity: Float = 0f,
    ) {
        var age = 0f
    }

    /** A piece of confetti: a little strip that tumbles and flutters as it falls. */
    private class Confetti(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        val color: Int, val w: Float, val h: Float, var angle: Float, val turn: Float, val flip: Float, val life: Float,
    ) {
        var age = 0f
    }

    /** A firework: its rocket goes up and it bursts at [at] seconds, at ([x], [y]) from the item. */
    private class Firework(val at: Float, val x: Float, val y: Float, val color: Int) {
        var exploded = false
    }

    private val sparks = ArrayList<Spark>()
    private val confetti = ArrayList<Confetti>()
    private val fireworks = ArrayList<Firework>()
    private val random = Random(System.nanoTime())
    private var spawnCarry = 0f

    /** Reveals [drop] now, or after the one playing. */
    fun show(drop: Drop) {
        val settings = Kai.config.rngAnimations.animations.rareDrops
        if (!settings.animation) {
            if (settings.sound) Minecraft.getInstance().execute { if (drop.big) fanfare(settings.volume) else miniFanfare(settings.volume) }
            return
        }
        Minecraft.getInstance().execute {
            queue += drop
            if (current == null) next()
        }
    }

    private fun next() {
        val drop = queue.removeFirstOrNull() ?: run {
            current = null
            return
        }
        val settings = Kai.config.rngAnimations.animations.rareDrops
        current = drop
        // The real item when it is in the inventory; else its icon (a book only for books, "ULTIMATE_CHIMERA;1")
        stack = drop.stack ?: DropAnimation.findInInventory(drop.id)
            ?: if (';' in drop.id) ItemStack(Items.ENCHANTED_BOOK) else com.kai.ui.IconCatalog.iconStack(drop.id)
        price = ItemPriceApi.getPrice(drop.id)?.takeIf { it > 0 }?.let { "§6${it.shortFormat()} coins" }
        startedAt = System.nanoTime()
        lastFrame = startedAt
        sound = settings.sound
        volume = settings.volume.coerceIn(0.1f, 1f)
        big = drop.big
        title = lastTier?.takeIf { System.currentTimeMillis() - lastTierAt < TIER_KEEP_MS } ?: DEFAULT_TITLE
        lastTier = null
        sparks.clear()
        confetti.clear()
        fireworks.clear()
        spawnCarry = 0f
        if (big) burst(drop.color) else miniBurst(drop.color)
        if (sound) {
            if (big) fanfare(volume) else miniFanfare(volume)
        }
    }

    private fun Float.secondsMs() = (this * 1000).toLong().milliseconds

    /** The burst: sparks and squares thrown out of the middle, and the pages. */
    private fun burst(color: Int) {
        repeat(46) {
            val a = random.nextFloat() * 2 * PI.toFloat()
            val speed = 90f + random.nextFloat() * 170f
            val square = random.nextFloat() < 0.6f
            sparks += Spark(
                0f, 0f, cos(a) * speed, sin(a) * speed,
                if (square) mix(color, 0xFFFFFF, random.nextFloat() * 0.5f) else 0xFFFFFF,
                0.7f + random.nextFloat() * 0.9f,
                if (square) 2f + random.nextFloat() * 2.5f else 1.5f,
                sparkle = !square, drag = 2.6f,
            )
        }
        // A confetti cannon, up and out of the item
        repeat(90) {
            val a = -PI.toFloat() / 2 + (random.nextFloat() - 0.5f) * 2.6f
            val speed = 120f + random.nextFloat() * 170f
            confetti += Confetti(
                0f, 0f, cos(a) * speed, sin(a) * speed,
                CONFETTI[random.nextInt(CONFETTI.size)].let { if (random.nextFloat() < 0.3f) color else it },
                1.5f + random.nextFloat(), 3f + random.nextFloat() * 2f,
                random.nextFloat() * 6.3f, (random.nextFloat() - 0.5f) * 14f, 4f + random.nextFloat() * 8f,
                2.6f + random.nextFloat() * 1.4f,
            )
        }
        // Fireworks around it, one side then the other
        FIREWORK_TIMES.forEachIndexed { i, at ->
            val side = if (i % 2 == 0) -1f else 1f
            fireworks += Firework(
                at, side * (85f + random.nextFloat() * 110f), -45f - random.nextFloat() * 75f,
                if (i % 3 == 0) color else FIREWORK_COLORS[random.nextInt(FIREWORK_COLORS.size)],
            )
        }
    }

    /** The mini reveal's burst: a few sparks and squares, no confetti or fireworks. */
    private fun miniBurst(color: Int) {
        repeat(22) {
            val a = random.nextFloat() * 2 * PI.toFloat()
            val speed = 50f + random.nextFloat() * 80f
            val square = random.nextFloat() < 0.6f
            sparks += Spark(
                0f, 0f, cos(a) * speed, sin(a) * speed,
                if (square) mix(color, 0xFFFFFF, random.nextFloat() * 0.5f) else 0xFFFFFF,
                0.5f + random.nextFloat() * 0.6f,
                if (square) 1.5f + random.nextFloat() * 1.5f else 1.5f,
                sparkle = !square, drag = 2.8f,
            )
        }
    }

    /** The mini reveal's jingle: one quick arpeggio up to the high note, struck twice. */
    fun miniFanfare(volume: Float) = playNotes(
        listOf(
            0.00f, 6f, 0f, 0.85f, 0.08f, 10f, 0f, 0.85f, 0.16f, 13f, 0f, 0.9f, 0.26f, 18f, 0f, 0.95f, 0.38f, 18f, 0f, 1f,
            0.00f, 6f, 1f, 0.6f, 0.38f, 6f, 1f, 0.7f,
        ),
        volume,
    )

    /**
     * The rare drop fanfare on note blocks, in C major: three rising arpeggios on the plain note block
     * (harp) over a lower bass (C, F, G), a short stair up to the high C and that C struck eight times.
     * [DropAnimation] plays it too.
     */
    fun fanfare(volume: Float) {
        // When (seconds), note block click (0 = F#, 6 = C, 12 = F# an octave up), instrument (0 bell, 1 harp, 2 chime), loudness
        val notes = listOf(
            0.00f, 6f, 0f, 0.9f, 0.10f, 10f, 0f, 0.9f, 0.20f, 13f, 0f, 0.9f, 0.00f, 6f, 1f, 0.7f,
            0.36f, 11f, 0f, 0.9f, 0.46f, 15f, 0f, 0.9f, 0.56f, 18f, 0f, 0.9f, 0.36f, 11f, 1f, 0.7f,
            0.72f, 13f, 0f, 0.9f, 0.82f, 17f, 0f, 0.9f, 0.92f, 20f, 0f, 0.9f, 0.72f, 13f, 1f, 0.7f,
            // A short stair up (G, A, B) to the high C, then the C struck eight times, louder each time
            1.08f, 13f, 0f, 0.85f, 1.18f, 15f, 0f, 0.9f, 1.28f, 17f, 0f, 0.95f, 1.08f, 13f, 1f, 0.7f,
            1.40f, 18f, 0f, 0.55f, 1.49f, 18f, 0f, 0.61f, 1.58f, 18f, 0f, 0.67f, 1.67f, 18f, 0f, 0.73f, 1.76f, 18f, 0f, 0.79f, 1.85f, 18f, 0f, 0.85f, 1.94f, 18f, 0f, 0.91f, 2.03f, 18f, 0f, 0.97f,
            1.40f, 6f, 1f, 0.7f, 2.03f, 6f, 1f, 0.9f,
        )
        playNotes(notes, volume)
    }

    private fun playNotes(notes: List<Float>, volume: Float) {
        notes.chunked(4).forEach { note ->
            // Played a tone higher than written (D major), which still fits the note block range
            val pitch = 2f.pow((note[1] + 2f - 12f) / 12f)
            val sound = when (note[2].toInt()) {
                1 -> SoundEvents.NOTE_BLOCK_HARP.value()
                2 -> SoundEvents.NOTE_BLOCK_HARP.value()
                // The plain note block sound
                else -> SoundEvents.NOTE_BLOCK_HARP.value()
            }
            // A sound can't go past full volume, so each note is played twice at once to sound louder
            val loudness = (volume * note[3] * 1.3f).coerceAtMost(1f)
            DelayedRun.runDelayed((note[0] * 1000).toLong().milliseconds) {
                CutsceneSound.play(sound, pitch, loudness)
                CutsceneSound.play(sound, pitch, loudness)
            }
        }
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        val drop = current ?: return
        val now = System.nanoTime()
        val t = (now - startedAt) / 1e9f
        val dt = ((now - lastFrame) / 1e9f).coerceIn(0f, 0.1f)
        lastFrame = now
        if (t >= total) {
            next()
            return
        }
        val context = event.context
        val w = context.guiWidth().toFloat()
        val h = context.guiHeight().toFloat()
        val cx = w / 2f
        // The mini reveal sits higher, out of the way
        val cy = if (big) h / 2f - 18f else h * 0.3f
        val color = drop.color
        // Everything fades in fast and out at the end
        val outro = ((total - t) / OUTRO).coerceIn(0f, 1f)
        val fade = (t / 0.25f).coerceIn(0f, 1f) * outro

        // The world behind, dimmed
        if (big) context.fill(0, 0, w.toInt(), h.toInt(), (((0.3f * fade) * 255).toInt() shl 24))

        // Light rays, turning slowly, and a glow
        val rays = ((t - 0.15f) / 0.4f).coerceIn(0f, 1f) * outro
        if (rays > 0f) {
            val pulse = 1f + 0.06f * sin(t * 3.2f)
            val size = 230f * k * pulse * (0.6f + 0.4f * easeOut(((t - 0.15f) / 0.6f).coerceIn(0f, 1f)))
            drawRotated(context, RAYS, cx, cy, size, t * 0.35f, argb(rays * 0.75f, color))
            drawRotated(context, RAYS, cx, cy, size * 0.8f, -t * 0.22f + 0.3f, argb(rays * 0.45f, mix(color, 0xFFFFFF, 0.35f)))
            GLOW.draw(context, cx - 70f * k, cy - 70f * k, 140f * k, 140f * k, argb(rays * 0.8f, color))
            GLOW.draw(context, cx - 32f * k, cy - 32f * k, 64f * k, 64f * k, argb(rays * 0.5f, 0xFFFFFF))
        }

        // The shockwave: two rings growing out of the item, and a flash
        ring(context, cx, cy, t, 0f, 190f * k, color)
        if (big) ring(context, cx, cy, t, 0.12f, 140f, mix(color, 0xFFFFFF, 0.5f))
        val flash = (1f - t / 0.22f).coerceIn(0f, 1f)
        if (flash > 0f) GLOW.draw(context, cx - 90f * k, cy - 90f * k, 180f * k, 180f * k, argb(flash, 0xFFFFFF))

        // Fireworks far behind the item
        updateSparks(dt, color, t)
        updateFireworks(dt, t)
        drawRockets(context, cx, cy, t, outro)

        // The item: pops out bigger than it stays, turning about the vertical like the Vanguard drops, then floats
        val pop = ((t - 0.02f) / 0.5f).coerceIn(0f, 1f)
        val outScale = 0.35f + 0.65f * outro
        val scale = ITEM_SCALE * k * easeOutBack(pop) * outScale
        if (scale > 0.01f) {
            val bob = sin(t * 2.4f) * 3f * k
            // A turn and a half, fast at first and slowing to face you, then a slow sway
            // While it fades out it spins faster and faster: five whole turns by the end
            val leaving = 1f - outro
            val spin = REST_SPIN - (1f - easeOut(((t - 0.02f) / 0.9f).coerceIn(0f, 1f))) * 3f * PI.toFloat() + sin(t * 1.3f) * 0.3f -
                leaving * leaving * leaving * 10f * PI.toFloat()
            drawModel(context, drop.id, cx, cy + bob, scale * 16f, spin, argb(outro.coerceAtLeast(0.05f), 0xFFFFFF))
        }

        drawSparks(context, cx, cy, outro)
        drawConfetti(context, cx, cy, outro)

        // RARE DROP!, then the name typed letter by letter, then the price
        drawText(context, cx, cy + if (big) 46f else 26f, t, drop.name, outro)
    }

    private fun ring(context: GuiGraphicsExtractor, cx: Float, cy: Float, t: Float, delay: Float, reach: Float, color: Int) {
        val p = ((t - delay) / 0.65f)
        if (p !in 0f..1f) return
        val size = 20f + reach * easeOut(p)
        val alpha = (1f - p).pow(1.4f)
        RING.draw(context, cx - size / 2, cy - size / 2, size, size, argb(alpha, color))
    }

    private fun drawRotated(context: GuiGraphicsExtractor, image: SmoothImage, cx: Float, cy: Float, size: Float, angle: Float, color: Int) {
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(cx, cy)
        pose.rotate(angle)
        image.draw(context, -size / 2, -size / 2, size, size, color)
        pose.popMatrix()
    }

    private fun updateSparks(dt: Float, color: Int, t: Float) {
        // Squares and sparkles keep drifting up around the item while it is shown
        if (t in 0.4f..(total - OUTRO)) {
            spawnCarry += dt * (if (big) 26f else 9f)
            while (spawnCarry >= 1f) {
                spawnCarry -= 1f
                val a = random.nextFloat() * 2 * PI.toFloat()
                val r = (24f + random.nextFloat() * 95f) * k
                val sparkle = random.nextFloat() < 0.4f
                sparks += Spark(
                    cos(a) * r, sin(a) * r * 0.75f,
                    (random.nextFloat() - 0.5f) * 12f, -8f - random.nextFloat() * 18f,
                    if (sparkle) 0xFFFFFF else mix(color, 0xFFFFFF, random.nextFloat() * 0.6f),
                    0.9f + random.nextFloat() * 1.3f,
                    if (sparkle) 1.5f else 1.5f + random.nextFloat() * 2.5f,
                    sparkle, drag = 0.3f,
                )
            }
        }
        val iterator = sparks.iterator()
        while (iterator.hasNext()) {
            val s = iterator.next()
            s.age += dt
            if (s.age >= s.life) {
                iterator.remove()
                continue
            }
            val keep = (1 - s.drag * dt).coerceIn(0f, 1f)
            s.vx *= keep
            s.vy = s.vy * keep + s.gravity * dt
            s.x += s.vx * dt
            s.y += s.vy * dt
        }
        if (sparks.size > 420) sparks.subList(0, sparks.size - 420).clear()
    }

    private fun drawSparks(context: GuiGraphicsExtractor, cx: Float, cy: Float, outro: Float) {
        val pose = context.pose()
        for (s in sparks) {
            val left = s.life - s.age
            val alpha = (left / (s.life * 0.4f)).coerceIn(0f, 1f) * outro
            if (alpha < 0.02f) continue
            val c = argb(alpha, s.color)
            pose.pushMatrix()
            pose.translate(cx + s.x, cy + s.y)
            if (s.sparkle) {
                // A four-point star that twinkles
                val arm = s.size * (0.6f + 0.4f * sin(s.age * 14f + s.life * 9f).let(::abs)) * 2f
                pose.scale(0.5f, 0.5f)
                context.fill(-1, -arm.toInt() * 2, 1, arm.toInt() * 2, c)
                context.fill(-arm.toInt() * 2, -1, arm.toInt() * 2, 1, c)
            } else {
                val half = s.size / 2
                pose.scale(half, half)
                context.fill(-1, -1, 1, 1, c)
            }
            pose.popMatrix()
        }
    }

    /** Bursts each firework when its time comes: a ball of sparks of its color that droop and twinkle. */
    private fun updateFireworks(dt: Float, t: Float) {
        for (fw in fireworks) {
            if (fw.exploded || t < fw.at) continue
            fw.exploded = true
            repeat(44) { i ->
                val a = i * 2 * PI.toFloat() / 44 + random.nextFloat() * 0.12f
                val speed = 55f + random.nextFloat() * 45f
                val white = random.nextFloat() < 0.2f
                sparks += Spark(
                    fw.x, fw.y, cos(a) * speed, sin(a) * speed,
                    if (white) 0xFFFFFF else mix(fw.color, 0xFFFFFF, random.nextFloat() * 0.35f),
                    0.9f + random.nextFloat() * 0.7f, if (white) 1.5f else 2f, sparkle = white, drag = 1.6f, gravity = 38f,
                )
            }
            if (sound) {
                // Soft, under the fanfare
                CutsceneSound.play(SoundEvents.FIREWORK_ROCKET_BLAST, 0.9f + random.nextFloat() * 0.3f, volume * 0.25f)
                DelayedRun.runDelayed(350L.milliseconds) { CutsceneSound.play(SoundEvents.FIREWORK_ROCKET_TWINKLE, 1f, volume * 0.2f) }
            }
        }
        val iterator = confetti.iterator()
        while (iterator.hasNext()) {
            val c = iterator.next()
            c.age += dt
            if (c.age >= c.life) {
                iterator.remove()
                continue
            }
            val keep = (1 - 1.4f * dt).coerceIn(0f, 1f)
            c.vx *= keep
            // Falls, but flutters: never faster than a slow drift down
            c.vy = (c.vy * keep + 150f * dt).coerceAtMost(42f)
            c.x += (c.vx + sin(c.age * 5f + c.turn) * 14f) * dt
            c.y += c.vy * dt
            c.angle += c.turn * dt
        }
    }

    /** The rockets on their way up, each a bright head and a fading trail. */
    private fun drawRockets(context: GuiGraphicsExtractor, cx: Float, cy: Float, t: Float, outro: Float) {
        for (fw in fireworks) {
            val p = (t - (fw.at - ROCKET)) / ROCKET
            if (p !in 0f..1f) continue
            val e = easeOut(p)
            val x = cx + fw.x
            val y = cy + fw.y + (1f - e) * 120f
            for (i in 0 until 6) {
                val ty = y + i * 4f * (1f - e * 0.5f)
                val a = (1f - i / 6f) * outro
                context.fill((x - 0.5f).toInt(), ty.toInt(), (x + 1.5f).toInt(), (ty + 2f).toInt(), argb(a, if (i == 0) 0xFFFFFF else 0xFFB347))
            }
        }
    }

    /** The confetti, each strip turning and flipping (seen edge-on, then flat). */
    private fun drawConfetti(context: GuiGraphicsExtractor, cx: Float, cy: Float, outro: Float) {
        val pose = context.pose()
        for (c in confetti) {
            val alpha = ((c.life - c.age) / 0.6f).coerceIn(0f, 1f) * outro
            if (alpha < 0.02f) continue
            pose.pushMatrix()
            pose.translate(cx + c.x, cy + c.y)
            pose.rotate(c.angle)
            val flip = cos(c.age * c.flip)
            pose.scale(c.w * (0.25f + 0.75f * abs(flip)), c.h)
            // The back of a strip is a little darker
            context.fill(-1, -1, 1, 1, argb(alpha, if (flip >= 0f) c.color else mix(c.color, 0x000000, 0.3f)))
            pose.popMatrix()
        }
    }

    private fun drawText(context: GuiGraphicsExtractor, cx: Float, y: Float, t: Float, name: String, outro: Float) {
        val font = Minecraft.getInstance().font
        val pose = context.pose()
        val titleT = ((t - TEXT_AT) / 0.25f).coerceIn(0f, 1f)
        if (titleT > 0f) {
            val s = (if (big) 1.6f else 1f) * (1f + 0.6f * (1f - easeOut(titleT)))
            pose.pushMatrix()
            pose.translate(cx, y)
            pose.scale(s, s)
            shineText(context, title, -font.width(title) / 2, 0, titleT * outro, t)
            pose.popMatrix()
        }
        // The name, a letter at a time (color codes are not letters)
        val typed = ((t - TEXT_AT - 0.25f) / LETTER).toInt()
        if (typed > 0) {
            val shown = typeOut(name, typed)
            val full = name.replace(Regex("§."), "")
            val cursor = if (typed < full.length && (t * 6).toInt() % 2 == 0) "§f_" else ""
            pose.pushMatrix()
            pose.translate(cx, y + if (big) 17f else 11f)
            val nameScale = if (big) 2f else 1.25f
            pose.scale(nameScale, nameScale)
            shineText(context, shown + cursor, -font.width(name) / 2, 0, outro, t - 0.3f)
            pose.popMatrix()
        }
        val priceAt = TEXT_AT + 0.35f + name.replace(Regex("§."), "").length * LETTER
        val priceText = price
        if (priceText != null && t > priceAt) {
            val a = ((t - priceAt) / 0.3f).coerceIn(0f, 1f) * outro
            pose.pushMatrix()
            pose.translate(cx, y + if (big) 38f else 24f)
            val priceScale = if (big) 1.2f else 0.9f
            pose.scale(priceScale, priceScale)
            context.text(font, priceText, -font.width(priceText) / 2, 0, argb(a, 0xFFFFFF), true)
            pose.popMatrix()
        }
    }

    /**
     * [text] with a shine sweeping across it now and then: a band of white light that slides over the letters from left
     * to right (each letter in the band drawn again in white on top of itself).
     */
    private fun shineText(context: GuiGraphicsExtractor, text: String, x: Int, y: Int, alpha: Float, t: Float) {
        val font = Minecraft.getInstance().font
        context.text(font, text, x, y, argb(alpha, 0xFFFFFF), true)
        if (alpha < 0.05f) return
        val width = font.width(text).toFloat()
        // One pass every SHINE_EVERY seconds, taking SHINE_PASS of them
        val cycle = (t % SHINE_EVERY) / SHINE_PASS
        if (cycle !in 0f..1f) return
        val band = -SHINE_BAND + cycle * (width + 2 * SHINE_BAND)
        var bold = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '§' && i + 1 < text.length) {
                when (val code = text[i + 1].lowercaseChar()) {
                    'l' -> bold = true
                    'r' -> bold = false
                    else -> if (code in '0'..'9' || code in 'a'..'f') bold = false
                }
                i += 2
                continue
            }
            val left = font.width(text.substring(0, i)).toFloat()
            val glyph = (if (bold) "§f§l" else "§f") + c
            val middle = left + font.width(glyph) / 2f
            val light = (1f - abs(middle - band) / SHINE_BAND).coerceIn(0f, 1f)
            if (light > 0.02f) context.text(font, glyph, x + left.toInt(), y, argb(alpha * light * 0.85f, 0xFFFFFF), false)
            i++
        }
    }

    /** The first [letters] letters of [text], keeping its color codes. */
    private fun typeOut(text: String, letters: Int): String {
        val out = StringBuilder()
        var count = 0
        var i = 0
        while (i < text.length && count < letters) {
            if (text[i] == '§' && i + 1 < text.length) {
                out.append(text, i, i + 2)
                i += 2
                continue
            }
            out.append(text[i])
            count++
            i++
        }
        return out.toString()
    }

    // ---- The drop in 3D

    private val renderer = com.kai.ui.anim3d.Renderer3D()

    private fun own(path: String) = net.minecraft.resources.Identifier.fromNamespaceAndPath(Kai.MOD_ID, path)

    /** Drops that are player heads, with their real skins. */
    private val headSkins = mapOf(
        "MANTI_CORE" to com.kai.ui.anim3d.ModelTexture(own("textures/skin/manti_core.png"), 64, 64),
        "MINOS_RELIC" to com.kai.ui.anim3d.ModelTexture(own("textures/skin/minos_relic.png"), 64, 64),
        "PRIMORDIAL_EYE" to com.kai.ui.anim3d.ModelTexture(own("textures/skin/primordial_eye.png"), 64, 64),
        "WARDEN_HEART" to com.kai.ui.anim3d.ModelTexture(own("textures/skin/warden_heart.png"), 64, 64),
        "JUDGEMENT_CORE" to com.kai.ui.anim3d.ModelTexture(own("textures/skin/judgement_core.png"), 64, 64),
        "SEVERED_HAND" to com.kai.ui.anim3d.ModelTexture(own("textures/skin/severed_hand.png"), 64, 64),
        // Old 64 x 32 skins: the head is in the same place
        "SHARD_OF_THE_SHREDDED" to com.kai.ui.anim3d.ModelTexture(own("textures/skin/shredded_sinew.png"), 64, 32),
        "HIGH_CLASS_ARCHFIEND_DICE" to com.kai.ui.anim3d.ModelTexture(own("textures/skin/high_class_archfiend_dice.png"), 64, 32),
    )

    /** Drops that are blocks, with the texture of their faces. */
    private val blocks = mapOf(
        "SHIMMERING_WOOL" to net.minecraft.resources.Identifier.withDefaultNamespace("textures/block/yellow_wool.png"),
    )

    /** Flat drops: the Minecraft item texture they are drawn with. */
    private val flatItems = mapOf(
        "OVERFLUX_CAPACITOR" to "quartz",
        "DIGESTED_MOSQUITO" to "rotten_flesh",
        "SCYTHE_BLADE" to "diamond",
    )

    /** Item textures read so far, by name. */
    private val flatPixels = HashMap<String, IntArray?>()

    private fun flatPixelsOf(name: String): IntArray? = flatPixels.getOrPut(name) {
        itemPixels(net.minecraft.resources.Identifier.withDefaultNamespace("textures/item/$name.png"))
    }

    /**
     * The drop as a 3D model [size] GUI pixels tall around ([x], [y]), turned [spin] about the vertical: a head with
     * its skin, a block, or a flat item extruded one texel thick like Minecraft draws it (books). Anything else is the
     * game's own item, squeezed sideways as it turns.
     */
    private fun drawModel(context: GuiGraphicsExtractor, id: String, x: Float, y: Float, size: Float, spin: Float, tint: Int) {
        val r = renderer
        r.yaw = 0f
        r.pitch = 0.32f
        r.centerX = x
        r.centerY = y
        r.focus = com.kai.ui.anim3d.Vec3.ZERO
        val skin = headSkins[id]
        val block = blocks[id]
        val book = when {
            ';' in id || stack.item == Items.ENCHANTED_BOOK -> flatPixelsOf("enchanted_book")
            else -> flatItems[id]?.let(::flatPixelsOf)
        }
        when {
            skin != null -> {
                r.unit = size / 9f
                r.begin()
                val transform = com.kai.ui.anim3d.Transform(rotY = spin)
                r.modelBox(-4f, -4f, -4f, 8, 8, 8, skin, 0, 0, transform = transform, tint = tint)
                r.modelBox(-4f, -4f, -4f, 8, 8, 8, skin, 32, 0, inflate = 0.5f, transform = transform, tint = tint, bias = 0.05f, doubleSided = true)
            }
            block != null -> {
                r.unit = size / 14f
                r.begin()
                val transform = com.kai.ui.anim3d.Transform(rotY = spin)
                val face = com.kai.ui.anim3d.TextureSurface({ block }, 0, 0, 16, 16, 16, 16)
                val s = 8f
                fun v(a: Float, b: Float, c: Float) = com.kai.ui.anim3d.Vec3(a, b, c)
                r.quad(v(-s, s, s), v(2 * s, 0f, 0f), v(0f, -2 * s, 0f), face, transform, tint)
                r.quad(v(s, s, -s), v(-2 * s, 0f, 0f), v(0f, -2 * s, 0f), face, transform, tint)
                r.quad(v(s, s, s), v(0f, 0f, -2 * s), v(0f, -2 * s, 0f), face, transform, tint)
                r.quad(v(-s, s, -s), v(0f, 0f, 2 * s), v(0f, -2 * s, 0f), face, transform, tint)
                r.quad(v(-s, s, -s), v(2 * s, 0f, 0f), v(0f, 0f, 2 * s), face, transform, tint)
                r.quad(v(-s, -s, s), v(2 * s, 0f, 0f), v(0f, 0f, -2 * s), face, transform, tint)
            }
            book != null -> {
                r.unit = size / 16f
                r.begin()
                val transform = com.kai.ui.anim3d.Transform(
                    pivot = com.kai.ui.anim3d.Vec3(0f, 8f, 0f),
                    rotY = spin,
                    offset = com.kai.ui.anim3d.Vec3(0f, -8f, 0f),
                )
                com.kai.features.mining.cutscene.VanguardArt.extruded(
                    r, transform, tint, { px, py -> book.getOrNull(py * 16 + px)?.takeIf { (it ushr 24) > 40 } },
                ) { false }
            }
            else -> {
                val pose = context.pose()
                pose.pushMatrix()
                pose.translate(x, y)
                pose.scale(size / 16f * cos(spin), size / 16f)
                context.item(stack, -8, -8)
                pose.popMatrix()
                return
            }
        }
        r.flush(context)
    }

    /** The 16 x 16 pixels (ARGB) of an item texture, or null. */
    private fun itemPixels(texture: net.minecraft.resources.Identifier): IntArray? = runCatching {
        Minecraft.getInstance().resourceManager.getResource(texture).orElse(null)?.open()?.use { stream ->
            com.mojang.blaze3d.platform.NativeImage.read(stream).use { image ->
                if (image.width != 16 || image.height != 16) null else IntArray(256) { image.getPixel(it % 16, it / 16) }
            }
        }
    }.getOrNull()

    // ---- Pictures, made once

    /** A soft round glow, white. */
    private val GLOW by lazy {
        image("reveal_glow", 128) { d, _ -> ((1f - d).coerceIn(0f, 1f)).pow(2.2f) }
    }

    /** A ring with soft edges, white. */
    private val RING by lazy {
        image("reveal_ring", 256) { d, _ ->
            val edge = abs(d - 0.9f) / 0.07f
            (1f - edge).coerceIn(0f, 1f).pow(1.5f) + (1f - abs(d - 0.86f) / 0.2f).coerceIn(0f, 1f) * 0.25f
        }
    }

    /** Light rays from the middle, fading outwards, white. */
    private val RAYS by lazy {
        image("reveal_rays", 256) { d, angle ->
            val count = 14
            val wave = (cos(angle * count) + 1f) / 2f
            val ray = wave.pow(3f)
            val thin = ((cos(angle * count * 2 + 1.3f) + 1f) / 2f).pow(8f) * 0.5f
            (ray + thin).coerceAtMost(1f) * (1f - d).coerceIn(0f, 1f).pow(1.3f) * (d / 0.12f).coerceAtMost(1f)
        }
    }

    private fun image(name: String, size: Int, alphaAt: (Float, Float) -> Float): SmoothImage {
        val pixels = IntArray(size * size)
        val half = size / 2f
        for (y in 0 until size) for (x in 0 until size) {
            val dx = (x + 0.5f - half) / half
            val dy = (y + 0.5f - half) / half
            val d = sqrt(dx * dx + dy * dy)
            val a = (alphaAt(d, atan2(dy, dx)).coerceIn(0f, 1f) * 255).toInt()
            pixels[y * size + x] = (a shl 24) or 0xFFFFFF
        }
        return SmoothImage(name, pixels, size, size)
    }

    // ---- Helpers

    private fun argb(alpha: Float, rgb: Int) = ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24) or (rgb and 0xFFFFFF)

    private fun mix(a: Int, b: Int, f: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - f) + ((b shr shift) and 0xFF) * f).toInt().coerceIn(0, 255) shl shift
        return ch(16) or ch(8) or ch(0)
    }

    private fun easeOut(x: Float) = 1f - (1f - x).pow(3)

    private fun easeOutBack(x: Float): Float {
        val c1 = 2.2f
        val c3 = c1 + 1f
        return 1f + c3 * (x - 1f).pow(3) + c1 * (x - 1f).pow(2)
    }

    private const val ROCKET = 0.4f
    private val FIREWORK_TIMES = listOf(0.45f, 0.85f, 1.3f, 1.8f, 2.35f, 2.95f, 3.4f)
    private val FIREWORK_COLORS = listOf(0xFFD54A, 0x55FFFF, 0x66FF77, 0xFF66CC, 0xFF6B4A, 0xB388FF)
    private val CONFETTI = listOf(0xFF5C8A, 0xFFD54A, 0x55E0FF, 0x6BFF7A, 0xFFFFFF, 0xC77DFF, 0xFF9F43)
    private const val ITEM_SCALE = 4.5f
    private const val REST_SPIN = -0.5f
    private val dropMessagePattern = Regex("^[A-Z][A-Z ]* DROP!")
    private const val DEFAULT_TITLE = "§6§lRARE DROP!"
    private const val TIER_KEEP_MS = 6000L
    private const val TOTAL = 4.4f
    private const val MINI_TOTAL = 2.6f
    private const val SHINE_EVERY = 1.6f
    private const val SHINE_PASS = 0.7f
    private const val SHINE_BAND = 9f
    private const val OUTRO = 0.6f
    private const val TEXT_AT = 0.45f
    private const val LETTER = 0.05f
}
