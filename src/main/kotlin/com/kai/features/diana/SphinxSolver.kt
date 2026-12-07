package com.kai.features.diana

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * Answers the Sphinx's questions, shown the way Skyblock Overhaul does it (Apache-2.0, by the SBO team): the three
 * answers the Sphinx lists in chat ("A) Slime") are held back and sent again once all three are known, with the
 * right one in green and underlined and the wrong ones in red. Clicking any of the three lines answers with the
 * right one (`/sphinxanswer <number>`). When none is a known right answer, the lines come back as they were.
 */
@KaiModule
object SphinxSolver {
    private val config get() = Kai.config.diana.rareMobSharing

    private val CORRECT_ANSWERS = setOf(
        "Slime", "Shark", "Mushroom Desert", "Roddy", "Ruby", "Divine", "Dark Auction", "Hoppity", "7", "Zombie",
        "Vacuum", "Marigold", "Prismite", "Junk", "Backwater Bayou",
    )

    // "   A) Slime" (the leading spaces tell it from other chat)
    private val answerPattern = Regex("""\s{3}(?<letter>[ABC])\) (?<answer>.+?)\s*""")

    private class Line(val letter: Char, val answer: String, val original: Component)

    private val lines = mutableListOf<Line>()

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!config.sphinxSolver || !DianaApi.inHub()) return
        val match = answerPattern.matchEntire(event.cleanMessage.trimEnd('\n')) ?: return
        val letter = match.groups["letter"]!!.value[0]
        // A new question starts at A: what was held back of the last one is given back
        if (letter == 'A' && lines.isNotEmpty()) giveBack()
        event.cancel()
        lines += Line(letter, match.groups["answer"]!!.value, event.chatComponent)
        if (lines.size >= 3) showSolved()
    }

    private fun giveBack() {
        lines.forEach { ChatUtils.chat(it.original, prefix = false) }
        lines.clear()
    }

    private fun showSolved() {
        val correct = lines.indexOfFirst { it.answer in CORRECT_ANSWERS }
        if (correct < 0) {
            giveBack()
            return
        }
        for (line in lines) {
            val color = if (line.answer in CORRECT_ANSWERS) "§a§n" else "§c"
            val text = Component.literal("§7   ${line.letter}) $color${line.answer}").withStyle {
                it.withClickEvent(ClickEvent.RunCommand("/sphinxanswer $correct"))
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("§eClick to answer ${lines[correct].letter}")))
            }
            ChatUtils.chat(text, prefix = false)
        }
        lines.clear()
    }
}
