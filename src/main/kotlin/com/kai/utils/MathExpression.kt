package com.kai.utils

import kotlin.math.pow

/**
 * Evaluates a math expression typed in a sign, like Skyblocker's calculator:
 * - + - * / % ^ and parentheses; "x" also multiplies ("2x64")
 * - suffixes: s = a stack (64), e = 160 (a sack of enchanted items), k, m, b, t ("1.5m", "3s")
 * - commas and underscores in numbers are ignored ("1,000,000")
 */
object MathExpression {
    class Error(message: String) : Exception(message)

    private val suffixes = mapOf('s' to 64.0, 'e' to 160.0, 'k' to 1e3, 'm' to 1e6, 'b' to 1e9, 't' to 1e12)

    /** The result, or throws [Error] with what is wrong. */
    fun evaluate(input: String): Double {
        val text = input.lowercase().replace(" ", "").replace("_", "").replace(",", "").replace('x', '*')
        if (text.isEmpty()) throw Error("Empty")
        val parser = Parser(text)
        val result = parser.expression()
        if (parser.pos < text.length) throw Error("Unexpected '${text[parser.pos]}'")
        if (result.isNaN() || result.isInfinite()) throw Error("Not a number")
        return result
    }

    /** Whether [input] is only a plain number, so there is nothing to calculate. */
    fun isPlainNumber(input: String): Boolean = input.trim().matches(Regex("\\d+(\\.\\d+)?"))

    private class Parser(val text: String) {
        var pos = 0

        private fun peek(): Char? = text.getOrNull(pos)

        // expression = term (('+' | '-') term)*
        fun expression(): Double {
            var value = term()
            while (true) {
                value = when (peek()) {
                    '+' -> { pos++; value + term() }
                    '-' -> { pos++; value - term() }
                    else -> return value
                }
            }
        }

        // term = power (('*' | '/' | '%') power)*, and "2(3)" multiplies
        private fun term(): Double {
            var value = power()
            while (true) {
                value = when (peek()) {
                    '*' -> { pos++; value * power() }
                    '/' -> {
                        pos++
                        val divisor = power()
                        if (divisor == 0.0) throw Error("Division by 0")
                        value / divisor
                    }
                    '%' -> { pos++; value % power() }
                    '(' -> value * power()
                    else -> return value
                }
            }
        }

        // power = unary ('^' power)?
        private fun power(): Double {
            val base = unary()
            if (peek() == '^') {
                pos++
                return base.pow(power())
            }
            return base
        }

        private fun unary(): Double = when (peek()) {
            '-' -> { pos++; -unary() }
            '+' -> { pos++; unary() }
            else -> primary()
        }

        private fun primary(): Double {
            if (peek() == '(') {
                pos++
                val value = expression()
                if (peek() != ')') throw Error("Missing )")
                pos++
                return suffix(value)
            }
            val start = pos
            while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
            if (start == pos) throw Error(if (peek() == null) "Incomplete" else "Unexpected '${peek()}'")
            val number = text.substring(start, pos).toDoubleOrNull() ?: throw Error("Bad number")
            return suffix(number)
        }

        private fun suffix(value: Double): Double {
            val multiplier = peek()?.let { suffixes[it] } ?: return value
            pos++
            return value * multiplier
        }
    }
}
