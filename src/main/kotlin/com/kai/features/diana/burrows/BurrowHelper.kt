package com.kai.features.diana.burrows

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.render.GuiRenderEvent
import net.minecraft.client.gui.GuiGraphicsExtractor
import com.kai.features.diana.DianaApi
import com.kai.module.KaiModule
import com.kai.ui.TitleDisplay
import com.kai.utils.ChatUtils
import com.kai.utils.DelayedRun
import com.kai.utils.SimpleTimeMark
import com.kai.utils.render.WorldRender.boxOutline
import com.kai.utils.render.WorldRender.filledBox
import com.kai.utils.render.WorldRender.line
import com.kai.utils.render.WorldRender.lineFromCrosshair
import com.kai.config.features.diana.BurrowHelperConfig.WaypointStyle
import com.kai.utils.render.WorldProjection
import net.fabricmc.fabric.api.event.player.AttackBlockCallback
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.FlowerBlock
import net.minecraft.world.level.block.LeavesBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Griffin burrow waypoints, like SkyHanni's GriffinBurrowHelper. Guesses come from the spade ([SpadeGuess]), the
 * arrow over a dug burrow ([ArrowGuess]) and the particles of real burrows nearby ([BurrowParticleFinder], which
 * also gives their type). Each guess is a box with a beacon beam and its name and distance, and a line goes from
 * the crosshair to the nearest one. Guesses go away when dug, when proven wrong, or after 30 minutes.
 */
@KaiModule
object BurrowHelper {
    private val config get() = Kai.config.diana.burrows
    private val alerts get() = Kai.config.diana.alerts

    private val guesses = CopyOnWriteArrayList<GuessEntry>()

    /** The nearest guess, where the line goes. */
    var target: GuessEntry? = null
        private set

    /** Blocks of guesses removed lately: digging one of them is still a burrow dig. */
    private val recentlyRemoved = mutableMapOf<BlockPos, SimpleTimeMark>()

    /** Blocks clicked lately: digging a burrow can break it for a moment, it still counts as grass. */
    private val recentlyClicked = mutableMapOf<BlockPos, SimpleTimeMark>()

    /** The burrow the player dug last, which the next burrow chat message is about. */
    private var lastInteracted: BlockPos? = null

    /** When a burrow chat message came: the arrow after it is the player's own. */
    var lastBurrowChat = SimpleTimeMark.farPast()
        private set

    var mobAlive = false
        private set


    // ---------------------------------------------------------------- Chat formats (without colors)

    /**
     * You dug out a Griffin Burrow! (4/8)
     * You finished the Griffin burrow chain! (8/8)
     */
    private val dugPattern = Regex("You (?:finished the Griffin burrow chain!|dug out a Griffin Burrow!) \\((?<current>\\d+)/(?<max>\\d+)\\)")

    /** Uh oh! You dug out a Gaia Construct! / Oi! You dug out Siamese Lynxes! */
    private val mobPattern = Regex("(?:Oh|Uh oh|Yikes|Oi|Good Grief|Danger|Woah)! You dug out (?:a )?[\\w\\s]+!")

    /** RARE DROP! You dug out a Mythos Fragment! / Wow! You dug out 120,000 coins! */
    private val treasurePattern = Regex("(?:RARE DROP!|Wow!) You dug out(?: a)? .+!")

    init {
        AttackBlockCallback.EVENT.register { player, level, _, pos, _ ->
            if (level.isClientSide) onBlockClick(pos)
            InteractionResult.PASS
        }
        UseBlockCallback.EVENT.register { player, level, _, hit ->
            if (level.isClientSide) onBlockClick(hit.blockPos)
            InteractionResult.PASS
        }
    }

    private fun isEnabled() = config.enabled && DianaApi.isDoingDiana()

    // ---------------------------------------------------------------- Guesses

    fun onGuess(guess: GuessEntry) {
        if (!isEnabled()) return
        val pos = guess.current
        if (distanceToPlayer(pos) < 6) return
        if (!HUB_BOUNDS.contains(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble())) return
        addGuess(guess)
        update()
    }

    private fun addGuess(guess: GuessEntry) {
        val existing = guesses.firstOrNull { guess.current in it }
        if (existing != null) {
            // A known type is better than a guess
            if (existing.type != BurrowType.UNKNOWN) return
            guesses.remove(existing)
        }
        guesses += guess
    }

    fun removeGuess(guess: GuessEntry, logRemoved: Boolean = true) {
        if (guesses.remove(guess) && logRemoved) guess.guesses.forEach { recentlyRemoved[it] = SimpleTimeMark.now() }
    }

    fun removeGuessAt(pos: BlockPos) {
        guesses.filter { pos in it }.forEach { removeGuess(it) }
        update()
    }

    /** A real burrow seen by its particles: it replaces any guess there, and spade guesses close to it. */
    fun onBurrowDetected(pos: BlockPos, type: BurrowType) {
        if (!isEnabled()) return
        guesses.filter { pos in it }.forEach { guesses.remove(it) }
        addGuess(GuessEntry(listOf(pos), type, ignoreInvalidBlock = true))
        guesses.filter { it.spadeGuess && it.current.distSqr(pos) < 2000 }.forEach { removeGuess(it) }
        update()
    }

    /** A burrow's smoke: it was dug (by anyone) or is gone. Its guess goes, or tries its next block. */
    fun onBurrowGone(pos: BlockPos) {
        BurrowParticleFinder.remove(pos)
        recentlyRemoved[pos] = SimpleTimeMark.now()
        guesses.filter { it.current == pos }.forEach {
            if (it.type != BurrowType.UNKNOWN || it.spadeGuess || !it.moveToNext()) removeGuess(it)
        }
        update()
    }

    /** Gone a moment ago: its particles can still come, they are not a new burrow. */
    fun wasRecentlyRemoved(pos: BlockPos): Boolean =
        recentlyRemoved[pos]?.let { it.passedSince() < 1.seconds } == true

    /** Every block a guess or burrow can be on. */
    fun shownPositions(): List<Vec3> = guesses.flatMap { entry -> entry.guesses.map { it.center() } }

    fun spadeGuesses(): List<GuessEntry> = guesses.filter { it.spadeGuess }

    /** The burrows seen by their particles or dug into. */
    fun burrowPositions(): List<Vec3> = guesses.filter { it.type != BurrowType.UNKNOWN }.map { it.current.center() }

    /** Drops wrong guesses and picks the one to go to next as the target. */
    fun update() {
        guesses.filter { it.shouldRemove() }.forEach { removeGuess(it) }
        val player = Minecraft.getInstance().player
        target = if (player == null) null else BurrowRoute.first(player.position(), guesses.toList())
    }

    /** Checks the guesses twice a second, so the line does not stay on one that was proven wrong. */
    @HandleEvent
    fun onTick(event: TickEvent) {
        pendingUseSpade?.let {
            if (!canShowUseSpade()) pendingUseSpade = null else TitleDisplay.show(it, null, 0, 2, 0)
        }
        if (event.tick % 10 == 0 && isEnabled()) update()
    }

    // ---------------------------------------------------------------- Use Spade title

    /** The title that is shown every tick until the spade is used. */
    var pendingUseSpade: String? = null
    private var useSpadeReason = ""

    private fun canShowUseSpade() = config.enabled && config.guessFromSpade && DianaApi.isDoingDiana()

    /** Shows "Use Spade!" until the spade is used, after a chain. */
    fun requestSpade(reason: String) {
        if (!canShowUseSpade()) return
        val color = if (reason == "failure") "§c" else "§e"
        pendingUseSpade = "${color}Use Spade!"
        useSpadeReason = reason
        ChatUtils.chat("${color}Use spade!")
    }

    /** Found burrows, then arrow guesses, then spade guesses: what the Spade Guess Optimizer counts as known. */
    fun knownBurrowEntries(): List<Pair<String, BlockPos>> {
        val list = guesses.toList()
        return list.filter { it.type != BurrowType.UNKNOWN }.map { "burrow" to it.current } +
            list.filter { it.type == BurrowType.UNKNOWN && !it.spadeGuess }.map { "arrow" to it.current } +
            list.filter { it.type == BurrowType.UNKNOWN && it.spadeGuess }.map { "guess" to it.current }
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        recentlyRemoved.entries.removeIf { it.value.passedSince() > 5.seconds }
        recentlyClicked.entries.removeIf { it.value.passedSince() > 1.seconds }
        if (isEnabled()) update()
    }

    // ---------------------------------------------------------------- Digging

    private fun onBlockClick(pos: BlockPos) {
        if (!isEnabled() || !DianaApi.hasSpadeInHand()) return
        recentlyClicked[pos] = SimpleTimeMark.now()
        val guess = guesses.firstOrNull { pos in it }
        // Clicking a guess that is no burrow: no burrow message comes, so try its next candidate
        if (guess != null && guess.type == BurrowType.UNKNOWN && guess.current == pos) {
            DelayedRun.runDelayed(200.milliseconds) {
                if (lastBurrowChat.passedSince() > 400.milliseconds && guess.moveToNext()) update()
            }
        }
        if (guess != null || pos in recentlyRemoved) lastInteracted = pos
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!DianaApi.inHub()) return
        val message = event.cleanMessage.trim()
        if (message == "Poof! You have cleared your griffin burrows!") {
            reset()
            return
        }
        if (message == "Defeat all the burrow defenders in order to dig it!") lastBurrowChat = SimpleTimeMark.now()
        val pos = lastInteracted ?: return
        if (message.startsWith("☠ You were killed by")) {
            // Dying to a burrow's mob fails the chain: you respawn far from it
            mobAlive = false
            removeGuessAt(pos)
            return
        }
        if (distanceToPlayer(pos) > 9) return

        dugPattern.find(message)?.let { match ->
            lastBurrowChat = SimpleTimeMark.now()
            onBurrowDug(pos, match.groups["current"]!!.value.toInt(), match.groups["max"]!!.value.toInt())
            return
        }
        if (mobPattern.matches(message)) {
            // The burrow stays until its mob is dead
            lastBurrowChat = SimpleTimeMark.now()
            mobAlive = true
            DigCounts.add(pos)
            guesses.filter { pos in it }.forEach { guesses.remove(it) }
            addGuess(GuessEntry(listOf(pos), BurrowType.MOB, ignoreInvalidBlock = true))
            update()
            return
        }
        if (treasurePattern.matches(message)) {
            lastBurrowChat = SimpleTimeMark.now()
            guesses.filter { pos in it }.forEach { guesses.remove(it) }
            DigCounts.add(pos)
            addGuess(GuessEntry(listOf(pos), BurrowType.TREASURE, keepUntil = SimpleTimeMark.now() + 3.seconds, ignoreInvalidBlock = true))
            update()
        }
    }

    private fun onBurrowDug(pos: BlockPos, current: Int, max: Int) {
        DigCounts.clear(pos)
        mobAlive = false
        removeGuessAt(pos)
        BurrowParticleFinder.remove(pos)
        ChainTracker.onBurrowDug(current, max, pos.center())
        if (current != max) ArrowGuess.clearPoints()

        if (current == max) {
            // The chain is over: leftovers right there were the same burrow
            guesses.filter { it.current.distSqr(pos) < 10 }.forEach { removeGuess(it) }
            update()
            val anyClose = guesses.any { distanceToPlayer(it.current) < alerts.useSpadeDistance }
            if (alerts.useSpadeTitle && !anyClose) requestSpade("chain")
        }
        update()
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        if (mobAlive) {
            lastInteracted?.let { removeGuessAt(it) }
            mobAlive = false
        }
    }

    private fun reset() {
        DigCounts.clearAll()
        guesses.clear()
        target = null
        mobAlive = false
        BurrowParticleFinder.reset()
        ChainTracker.clear()
        pendingUseSpade = null
    }

    // ---------------------------------------------------------------- Checks

    /** A burrow is a grass block with air, plants or leaves over it. Unloaded blocks can't be checked: valid. */
    fun isBlockValid(pos: BlockPos): Boolean {
        val level = Minecraft.getInstance().level ?: return true
        if (!level.isLoaded(pos)) return true
        val ground = pos in recentlyClicked || level.getBlockState(pos).block == Blocks.GRASS_BLOCK
        val above = level.getBlockState(pos.above())
        val aboveOk = above.isAir || above.canBeReplaced() || above.block is FlowerBlock || above.block is LeavesBlock ||
            above.block == Blocks.SPRUCE_FENCE
        return ground && aboveOk
    }

    fun isInHub(pos: BlockPos) = HUB_BOUNDS.contains(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble())

    /** The burrow particles show only while the spade is held, a moment after taking it. */
    fun particlesShouldBeVisible(heldFor: Duration = 2.seconds): Boolean =
        DianaApi.hasSpadeInHand() && DianaApi.lastHeldItemChange.passedSince() > heldFor

    fun distanceToPlayer(pos: BlockPos): Double {
        val player = Minecraft.getInstance().player ?: return Double.MAX_VALUE
        return player.position().distanceTo(pos.center())
    }

    // ---------------------------------------------------------------- Rendering


    /**
     * The boxes, the line and the names, drawn on the screen from where the world points are: things drawn inside the
     * world are covered by the leaves and grass the game draws after them.
     */
    @HandleEvent
    fun onGuiRender(event: GuiRenderEvent) {
        if (!isEnabled() || guesses.isEmpty()) return
        val context = event.context
        val font = Minecraft.getInstance().font
        // A target removed a moment ago is no target: the line must not stay on a burrow that is gone
        val target = target?.takeIf { it in guesses }
        val shown = if (config.multiGuesses) guesses.toList() else listOfNotNull(target)

        for (guess in shown) drawBlock(context, guess.current, guess.type.color, distanceToPlayer(guess.current), guess === target)
        // Like SkyHanni: to the next burrow, thicker and in its color when the type is known, white when not; no line
        // while a warp is suggested (the warp is the way there)
        if (config.lineToNearest && target != null && !BurrowWarpHelper.hasWarp()) {
            val known = target.type != BurrowType.UNKNOWN
            WorldProjection.lineFromCrosshair(context, target.current.center(), if (known) target.type.color else 0xFFFFFFFF.toInt(), if (known) 1.5f else 1f)
        }

        for (guess in shown) {
            val pos = guess.current
            val point = WorldProjection.toScreen(pos.center().add(0.0, 1.5, 0.0), context.guiWidth(), context.guiHeight()) ?: continue
            // Bigger near, smaller far, like SkyHanni's dynamic text
            val scale = (config.textScale * (14.0 / point.distance.coerceIn(8.0, 60.0)).coerceIn(0.7, 1.6) * 1.1).toFloat()
            // "Treasure [0/2]": the type, then how many times it was dug
            val count = if (guess.type != BurrowType.UNKNOWN) DigCounts.counter(pos, guess.type) else null
            val lines = mutableListOf(if (count != null) "${guess.type.text} $count" else guess.type.text)
            if (point.distance > 5) lines += "§e${point.distance.roundToInt()}m"
            val pose = context.pose()
            pose.pushMatrix()
            pose.translate(point.x, point.y)
            pose.scale(scale, scale)
            var y = 0
            for (line in lines) {
                val half = font.width(line) / 2
                context.text(font, line, -half, y, -1, true)
                y += 10
            }
            pose.popMatrix()
        }
    }

    private fun drawBlock(context: GuiGraphicsExtractor, pos: BlockPos, color: Int, distance: Double, isTarget: Boolean, burrow: Boolean = true) {
        val box = AABB(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble(), pos.x + 1.0, pos.y + 1.0, pos.z + 1.0)
        // A dead mob that still takes clicks hides parts of the burrow: only what can be hit is filled
        val open = if (burrow && config.avoidDeadMobHitbox) OpenBurrowFaces.find(pos) else null
        if (open != null) {
            WorldProjection.boxOutline(context, box, color, if (isTarget) 1.5f else 1f)
            val fill = (color and 0xFFFFFF) or (OPEN_FACE_ALPHA shl 24)
            for (part in open) WorldProjection.filledPolygon(context, part, fill)
            return
        }
        when (config.customization.style) {
            WaypointStyle.FULL -> {
                // Nearly clear up close, more solid far away, like SkyHanni
                val alpha = (0.1 + 0.005 * distance * distance).coerceIn(0.2, 0.5)
                WorldProjection.filledBox(context, box, (color and 0xFFFFFF) or ((alpha * 255).roundToInt() shl 24))
                WorldProjection.boxOutline(context, box, color, if (isTarget) 1.5f else 1f)
            }
            WaypointStyle.OUTLINE -> WorldProjection.boxOutline(context, box, color, 1f)
        }
    }

    /** Alpha (0..255) of the parts of a burrow that can be hit, solid enough to see small ones. */
    private const val OPEN_FACE_ALPHA = 110

    /** The Hub: burrows are only there. */
    private val HUB_BOUNDS = AABB(-283.0, 51.0, -208.0, 175.0, 110.0, 208.0)
}
