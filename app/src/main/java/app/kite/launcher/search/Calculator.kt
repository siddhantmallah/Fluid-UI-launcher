package app.kite.launcher.search

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round

data class Calculation(val expression: String, val result: String)

/** Type maths straight into search: "12*3.5", "(4+6)/3", "2^10", "80*15%". */
object Calculator {
    private val allowed = Regex("^[\\d\\s+\\-*/×÷x^%().,]+$")
    private val hasOperation = Regex("[\\d)%]\\s*[+\\-*/×÷x^]\\s*[\\d(.]|\\d\\s*%")

    fun evaluate(input: String): Calculation? {
        val source = input.trim()
        if (source.length < 2 || !allowed.matches(source) || !hasOperation.containsMatchIn(source)) return null
        val expression = source.replace('×', '*').replace('÷', '/').replace('x', '*').replace(',', '.')
        val value = runCatching { Parser(expression).parse() }.getOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return Calculation(source, format(value))
    }

    private fun format(value: Double): String {
        if (value == round(value) && abs(value) < 1e15) return value.toLong().toString()
        return BigDecimal(value).round(MathContext(12)).stripTrailingZeros().toPlainString()
    }

    /** Recursive-descent parser: + - * / ^, unary minus, parentheses and postfix percent. */
    private class Parser(private val s: String) {
        private var pos = 0

        fun parse(): Double {
            val v = expression()
            skipSpaces()
            require(pos == s.length) { "Unexpected '${s[pos]}'" }
            return v
        }

        private fun skipSpaces() {
            while (pos < s.length && s[pos] == ' ') pos++
        }

        private fun eat(c: Char): Boolean {
            skipSpaces()
            if (pos < s.length && s[pos] == c) {
                pos++
                return true
            }
            return false
        }

        private fun expression(): Double {
            var v = term()
            while (true) {
                v = when {
                    eat('+') -> v + term()
                    eat('-') -> v - term()
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = unary()
            while (true) {
                v = when {
                    eat('*') -> v * unary()
                    eat('/') -> v / unary()
                    else -> return v
                }
            }
        }

        private fun unary(): Double = when {
            eat('-') -> -unary()
            eat('+') -> unary()
            else -> power()
        }

        private fun power(): Double {
            val base = postfix()
            return if (eat('^')) base.pow(unary()) else base
        }

        private fun postfix(): Double {
            var v = primary()
            while (eat('%')) v /= 100.0
            return v
        }

        private fun primary(): Double {
            if (eat('(')) {
                val v = expression()
                eat(')') // tolerate a missing closing bracket at the end
                return v
            }
            skipSpaces()
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            require(pos > start) { "Number expected" }
            return s.substring(start, pos).toDouble()
        }
    }
}
