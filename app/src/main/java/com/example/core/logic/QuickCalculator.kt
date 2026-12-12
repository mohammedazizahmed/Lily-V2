package com.example.core.logic

import java.text.DecimalFormat

/**
 * Deterministic offline calculator and unit converter so quick math and conversions
 * execute accurately in <1ms without relying on LLM token generation.
 */
object QuickCalculator {

    private val fmt = DecimalFormat("#.####")

    fun tryEvaluate(raw: String): String? {
        val input = raw.trim().lowercase()
            .removePrefix("calculate ")
            .removePrefix("calc ")
            .removePrefix("convert ")
            .removePrefix("what is ")
            .removeSuffix("?")
            .trim()

        if (input.isEmpty()) return null

        // 1. Percentage: "15% of 420"
        val pctRegex = Regex("^(\\d+(?:\\.\\d+)?)\\s*%\\s*of\\s*(\\d+(?:\\.\\d+)?)$")
        pctRegex.find(input)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull() ?: return null
            val base = m.groupValues[2].toDoubleOrNull() ?: return null
            val ans = (pct / 100.0) * base
            return "${fmt.format(pct)}% of ${fmt.format(base)} = ${fmt.format(ans)}"
        }

        // 2. Unit conversion: "<num> <from> to <to>"
        val unitRegex = Regex("^(-?\\d+(?:\\.\\d+)?)\\s*([a-z°]+)\\s+(?:to|in)\\s+([a-z°]+)$")
        unitRegex.find(input)?.let { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: return null
            val from = normalizeUnit(m.groupValues[2])
            val to = normalizeUnit(m.groupValues[3])
            convertUnits(v, from, to)?.let { converted ->
                return "${fmt.format(v)} $from = ${fmt.format(converted)} $to"
            }
        }

        // 3. Arithmetic expression: digits, + - * / ( ) .
        val mathCandidate = input.replace("x", "*").replace("×", "*").replace("÷", "/")
        if (!mathCandidate.matches(Regex("^[0-9.+\\-*/()%\\s]+$"))) return null
        if (!mathCandidate.any { it in "+-*/" }) return null

        return runCatching {
            val result = ExpressionParser(mathCandidate).parse()
            if (result.isNaN() || result.isInfinite()) null
            else "$mathCandidate = ${fmt.format(result)}"
        }.getOrNull()
    }

    private fun normalizeUnit(u: String): String = when (u.removePrefix("°")) {
        "km", "kilometer", "kilometers", "kilometre", "kilometres" -> "km"
        "mi", "mile", "miles" -> "mi"
        "m", "meter", "meters" -> "m"
        "ft", "foot", "feet" -> "ft"
        "cm", "centimeter", "centimeters" -> "cm"
        "in", "inch", "inches" -> "in"
        "kg", "kilogram", "kilograms" -> "kg"
        "lb", "lbs", "pound", "pounds" -> "lb"
        "g", "gram", "grams" -> "g"
        "oz", "ounce", "ounces" -> "oz"
        "c", "celsius" -> "C"
        "f", "fahrenheit" -> "F"
        "l", "liter", "liters", "litre", "litres" -> "L"
        "gal", "gallon", "gallons" -> "gal"
        else -> u
    }

    private fun convertUnits(v: Double, from: String, to: String): Double? = when (from to to) {
        "km" to "mi" -> v * 0.621371
        "mi" to "km" -> v / 0.621371
        "m" to "ft" -> v * 3.28084
        "ft" to "m" -> v / 3.28084
        "cm" to "in" -> v / 2.54
        "in" to "cm" -> v * 2.54
        "kg" to "lb" -> v * 2.20462
        "lb" to "kg" -> v / 2.20462
        "g" to "oz" -> v / 28.3495
        "oz" to "g" -> v * 28.3495
        "C" to "F" -> (v * 9.0 / 5.0) + 32.0
        "F" to "C" -> (v - 32.0) * 5.0 / 9.0
        "L" to "gal" -> v * 0.264172
        "gal" to "L" -> v / 0.264172
        else -> null
    }

    private class ExpressionParser(private val s: String) {
        private var pos = -1
        private var ch = 0

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < s.length) throw IllegalArgumentException("Unexpected char")
            return x
        }

        private fun nextChar() {
            pos++
            ch = if (pos < s.length) s[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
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
                    eat('/'.code) -> x / parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()
            val startPos = pos
            val x: Double
            if (eat('('.code)) {
                x = parseExpression()
                eat(')'.code)
            } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                x = s.substring(startPos, pos).toDouble()
            } else {
                throw IllegalArgumentException("Unexpected token")
            }
            return x
        }
    }
}
