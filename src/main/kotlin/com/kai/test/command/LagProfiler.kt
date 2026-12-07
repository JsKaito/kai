package com.kai.test.command

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import net.fabricmc.loader.api.FabricLoader
import net.fabricmc.loader.api.ModContainer
import java.lang.management.ManagementFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * Finds which mod (or which part of the game) makes it lag.
 *
 * While on (/kai lag), a background thread looks at what the game's main thread is running every [SAMPLE_MS] ms
 * and blames the mod that owns that code: the first frame of the stack (from the top) that belongs to a mod, or a
 * Mixin handler of a mod inside Minecraft's code. When a frame takes over [SPIKE_MS] ms, the samples taken during
 * it say who was running: one chat line per spike (at most one per second) and every spike in the log.
 * /kai lag again stops it and prints who was running during all the spikes, and in total.
 */
@KaiModule
object LagProfiler {
    @Volatile
    private var active = false

    private class Sample(val timeNs: Long, val culprit: String, val detail: String)

    private val samples = ConcurrentLinkedDeque<Sample>()
    private var mainThread: Thread? = null
    private var sampler: Thread? = null

    /** Culprit -> samples, during spikes and in total; culprit -> detail -> samples during spikes. */
    private val spikeCounts = HashMap<String, Int>()
    private val spikeDetails = HashMap<String, HashMap<String, Int>>()
    private val totalCounts = ConcurrentHashMap<String, Int>()

    private var startNs = 0L
    private var lastFrameNs = 0L
    private var lastGcMs = 0L
    private var lastReportNs = 0L
    private var spikes = 0
    private var spikeGcMs = 0L

    fun toggle() {
        if (active) stop() else start()
    }

    private fun start() {
        spikeCounts.clear()
        spikeDetails.clear()
        totalCounts.clear()
        samples.clear()
        spikes = 0
        spikeGcMs = 0
        lastFrameNs = 0L
        lastGcMs = gcTimeMs()
        startNs = System.nanoTime()
        active = true
        sampler = Thread(::sampleLoop, "Kai Lag Profiler").apply {
            isDaemon = true
            start()
        }
        ChatUtils.chat("§eLag profiler on. Play until it lags, then §f/kai lag §eagain.")
    }

    private fun stop() {
        active = false
        sampler = null
        val seconds = (System.nanoTime() - startNs) / 1e9
        ChatUtils.chat("§eLag profiler off. §7${"%.0f".format(seconds)}s, §c$spikes §7spikes, GC in spikes §f${spikeGcMs}ms§7.")
        log("Stopped after ${"%.0f".format(seconds)}s, $spikes spikes, GC in spikes ${spikeGcMs}ms")

        val spikeTotal = spikeCounts.values.sum()
        if (spikeTotal > 0) {
            ChatUtils.chat("§eDuring the spikes:", prefix = false)
            log("During the spikes:")
            for ((culprit, count) in spikeCounts.entries.sortedByDescending { it.value }.take(8)) {
                val detail = spikeDetails[culprit]?.maxByOrNull { it.value }?.key.orEmpty()
                val line = "$culprit ${percent(count, spikeTotal)} §8$detail"
                ChatUtils.chat("§7 - §f$line", prefix = false)
                log("  ${line.replace("§8", "")}")
            }
        }
        val total = totalCounts.values.sum()
        if (total > 0) {
            ChatUtils.chat("§eAll the time:", prefix = false)
            log("All the time:")
            for ((culprit, count) in totalCounts.entries.sortedByDescending { it.value }.take(8)) {
                ChatUtils.chat("§7 - §f$culprit ${percent(count, total)}", prefix = false)
                log("  $culprit ${percent(count, total)}")
            }
        }
    }

    private fun percent(count: Int, total: Int) = "${count * 100 / total}%"

    private fun log(message: String) = Kai.logger.info("[LagProfiler] $message")

    private fun sampleLoop() {
        while (active) {
            val thread = mainThread
            if (thread != null) {
                val (culprit, detail) = attribute(thread.stackTrace)
                totalCounts.merge(culprit, 1, Int::plus)
                samples.addLast(Sample(System.nanoTime(), culprit, detail))
                // Only the last few seconds are needed
                val oldest = System.nanoTime() - 5_000_000_000L
                while (samples.peekFirst()?.let { it.timeNs < oldest } == true) samples.pollFirst()
            }
            try {
                Thread.sleep(SAMPLE_MS)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    @HandleEvent(priority = HandleEvent.LOWEST)
    fun onRender(event: GuiRenderEvent) = onFrame()

    @HandleEvent(priority = HandleEvent.LOWEST)
    fun onInventoryRender(event: InventoryRenderEvent) = onFrame()

    private fun onFrame() {
        if (!active) return
        mainThread = Thread.currentThread()
        val now = System.nanoTime()
        val gc = gcTimeMs()
        val gapMs = (now - lastFrameNs) / 1_000_000
        if (lastFrameNs != 0L && gapMs >= SPIKE_MS) onSpike(lastFrameNs, now, gapMs, gc - lastGcMs)
        lastFrameNs = now
        lastGcMs = gc
    }

    private fun onSpike(from: Long, to: Long, gapMs: Long, gcMs: Long) {
        spikes++
        spikeGcMs += gcMs
        val inSpike = samples.filter { it.timeNs in from..to }
        val counts = inSpike.groupingBy { it.culprit }.eachCount()
        for (sample in inSpike) {
            spikeCounts.merge(sample.culprit, 1, Int::plus)
            spikeDetails.getOrPut(sample.culprit, ::HashMap).merge(sample.detail, 1, Int::plus)
        }
        val top = counts.entries.sortedByDescending { it.value }.take(3)
        val culprits = top.joinToString(", ") { "${it.key} ${percent(it.value, inSpike.size)}" }.ifEmpty { "-" }
        val detail = top.firstOrNull()?.key?.let { first ->
            inSpike.filter { it.culprit == first }.groupingBy { it.detail }.eachCount().maxByOrNull { it.value }?.key
        }.orEmpty()
        log("Spike ${gapMs}ms | GC ${gcMs}ms | $culprits | $detail")
        val now = System.nanoTime()
        if (now - lastReportNs > 1_000_000_000L) {
            lastReportNs = now
            ChatUtils.chat("§cSpike ${gapMs}ms §7| GC ${gcMs}ms | §f$culprits §8$detail")
        }
    }

    // Who owns the code

    /** Mods that only pass calls along (language support, loader); the stack is followed past them. */
    private val passThroughMods = setOf("fabricloader", "fabric-language-kotlin", "mixinextras", "java")

    /** Fabric Mixin handler methods merged into Minecraft classes: handler$zza000$modid$name. */
    private val mixinMethodPattern = Regex("^[a-zA-Z]+\\$[a-z0-9]+\\$([a-z0-9_.-]+)\\$")

    private val mods: List<ModContainer> by lazy {
        FabricLoader.getInstance().allMods.filter { it.metadata.id != "minecraft" && it.metadata.id !in passThroughMods }
    }
    private val minecraft: ModContainer? by lazy { FabricLoader.getInstance().getModContainer("minecraft").orElse(null) }

    private val classOwner = ConcurrentHashMap<String, String>()
    private val packageOwner = ConcurrentHashMap<String, ModContainer>()

    private fun attribute(stack: Array<StackTraceElement>): Pair<String, String> {
        if (stack.isEmpty()) return "?" to ""
        val top = stack.first()
        // Waiting for the graphics card / frame limiter
        if (top.className.startsWith("org.lwjgl")) return "GPU / driver (LWJGL)" to "${shortClass(top.className)}.${top.methodName}"
        var firstMinecraft: StackTraceElement? = null
        for (frame in stack) {
            mixinMethodPattern.find(frame.methodName)?.groupValues?.get(1)?.let { modId ->
                if (FabricLoader.getInstance().isModLoaded(modId) && modId !in passThroughMods) {
                    return modName(modId) to "mixin in ${shortClass(frame.className)}.${frame.methodName.substringAfterLast('$')}"
                }
            }
            val owner = ownerOf(frame.className)
            if (owner == "minecraft") {
                if (firstMinecraft == null) firstMinecraft = frame
                continue
            }
            if (owner == null || owner in passThroughMods) continue
            return modName(owner) to "${shortClass(frame.className)}.${frame.methodName}"
        }
        val frame = firstMinecraft ?: top
        return "Minecraft" to "${shortClass(frame.className)}.${frame.methodName}"
    }

    /** The mod id whose jar has this class, "minecraft", or null for Java and libraries. */
    private fun ownerOf(className: String): String? {
        if (className.startsWith("java.") || className.startsWith("jdk.") || className.startsWith("sun.") ||
            className.startsWith("kotlin.")
        ) return null
        if (className.startsWith("net.minecraft.") || className.startsWith("com.mojang.")) return "minecraft"
        classOwner[className]?.let { return it.ifEmpty { null } }
        val file = className.replace('.', '/') + ".class"
        val pkg = className.substringBeforeLast('.')
        val owner = packageOwner[pkg]?.takeIf { it.findPath(file).isPresent }
            ?: mods.firstOrNull { it.findPath(file).isPresent }
            ?: minecraft?.takeIf { it.findPath(file).isPresent }
        owner?.let { packageOwner[pkg] = it }
        val id = owner?.metadata?.id.orEmpty()
        classOwner[className] = id
        return id.ifEmpty { null }
    }

    private fun modName(id: String) =
        FabricLoader.getInstance().getModContainer(id).map { it.metadata.name }.orElse(id)

    private fun shortClass(name: String) = name.substringAfterLast('.')

    private fun gcTimeMs() = ManagementFactory.getGarbageCollectorMXBeans().sumOf { it.collectionTime.coerceAtLeast(0) }

    private const val SPIKE_MS = 100L
    private const val SAMPLE_MS = 5L
}
