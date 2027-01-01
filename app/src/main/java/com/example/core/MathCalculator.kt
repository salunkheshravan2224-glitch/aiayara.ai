package com.example.core

import java.text.DecimalFormat
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

object MathCalculator {

    data class CalculationResult(val expression: String, val valueText: String, val value: Double)

    fun tryExtractAndEvaluate(rawInput: String): CalculationResult? {
        val normalized = LanguageDetector.normalizeDigits(rawInput.lowercase())
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace("x", "*")
            .replace("plus", "+")
            .replace("minus", "-")
            .replace("multiplied by", "*")
            .replace("times", "*")
            .replace("into", "*")
            .replace("divided by", "/")
            .replace("over", "/")
            .replace("mod", "%")
            .replace("power", "^")
            .replace("square root of", "sqrt")
            .replace("root of", "sqrt")
            .replace("अधिक", "+")
            .replace("वजा", "-")
            .replace("गुणिले", "*")
            .replace("भागिले", "/")
            .replace("गुणा", "*")
            .replace("भाग", "/")
            .replace("जमा", "+")
            .replace("घटा", "-")

        // Strip common command wrappers
        val cleaned = normalized
            .replace(Regex("(calculate|compute|what is|what's|solve|evaluate|equals|किती होते|कितना होता है|हिशोब|गणना|is|=|\\?)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val match = Regex("(sqrt\\s*\\(?\\s*\\d+(?:\\.\\d+)?\\s*\\)?|[0-9.()]+(?:\\s*[+\\-*/%^]\\s*[0-9.()]+)+|(?:sin|cos|tan)\\s*\\(?\\s*[0-9.]+\\s*\\)?)")
            .find(cleaned)
            ?.value
            ?.trim() ?: return null

        // Require at least one operator or math function
        val hasOp = match.any { it in "+-*/%^" } ||
            match.contains("sqrt") ||
            match.contains("sin") ||
            match.contains("cos") ||
            match.contains("tan")
        if (!hasOp) return null

        val result = evaluateExpression(match) ?: return null
        if (result.isNaN() || result.isInfinite()) return null

        val df = DecimalFormat("#.######")
        val formatted = if (result % 1.0 == 0.0 && kotlin.math.abs(result) < 1e12) {
            result.toLong().toString()
        } else {
            df.format(result)
        }
        return CalculationResult(expression = match, valueText = formatted, value = result)
    }

    fun evaluateExpression(expr: String): Double? {
        return try {
            Parser(expr).parse()
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(private val input: String) {
        private var pos = -1
        private var ch = 0

        private fun nextChar() {
            ch = if (++pos < input.length) input[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < input.length) {
                while (ch == ' '.code) nextChar()
                if (pos < input.length) throw IllegalArgumentException("Unexpected character: ${ch.toChar()}")
            }
            return x
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+'.code) -> x + parseTerm()
                    eat('-'.code) -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*'.code) -> x * parseFactor()
                    eat('/'.code) -> {
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("Division by zero")
                        x / d
                    }
                    eat('%'.code) -> {
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("Modulo by zero")
                        x % d
                    }
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()

            var x: Double
            val startPos = pos
            if (eat('('.code)) {
                x = parseExpression()
                if (!eat(')'.code)) throw IllegalArgumentException("Missing ')'")
            } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                x = input.substring(startPos, pos).toDouble()
            } else if (ch in 'a'.code..'z'.code) {
                while (ch in 'a'.code..'z'.code) nextChar()
                val func = input.substring(startPos, pos)
                val arg = if (eat('('.code)) {
                    val v = parseExpression()
                    eat(')'.code)
                    v
                } else {
                    parseFactor()
                }
                x = when (func) {
                    "sqrt" -> sqrt(arg)
                    "sin" -> sin(Math.toRadians(arg))
                    "cos" -> cos(Math.toRadians(arg))
                    "tan" -> tan(Math.toRadians(arg))
                    else -> throw IllegalArgumentException("Unknown function: $func")
                }
            } else {
                throw IllegalArgumentException("Unexpected char: ${ch.toChar()}")
            }

            if (eat('^'.code)) {
                x = x.pow(parseFactor())
            }
            return x
        }
    }
}
