package com.example.brain

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Safely decodes streaming byte chunks into valid UTF-8 strings without corrupting
 * multi-byte characters (e.g., Bengali, Sylheti, emojis) split across token boundaries.
 */
class Utf8StreamBuffer {
    private val pendingBytes = ByteArrayOutputStream()

    fun appendBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        pendingBytes.write(bytes)
        val all = pendingBytes.toByteArray()
        val completeLength = findLastCompleteUtf8Boundary(all)
        if (completeLength <= 0) return ""

        val decoded = String(all, 0, completeLength, StandardCharsets.UTF_8)
        pendingBytes.reset()
        if (completeLength < all.size) {
            pendingBytes.write(all, completeLength, all.size - completeLength)
        }
        return decoded
    }

    fun flushRemaining(): String {
        val all = pendingBytes.toByteArray()
        pendingBytes.reset()
        return if (all.isEmpty()) "" else String(all, StandardCharsets.UTF_8)
    }

    fun reset() {
        pendingBytes.reset()
    }

    private fun findLastCompleteUtf8Boundary(bytes: ByteArray): Int {
        if (bytes.isEmpty()) return 0
        var i = bytes.size - 1
        // Walk backwards past UTF-8 continuation bytes (10xxxxxx)
        var continuationCount = 0
        while (i >= 0 && (bytes[i].toInt() and 0xC0) == 0x80 && continuationCount < 3) {
            continuationCount++
            i--
        }
        if (i < 0) return 0
        val lead = bytes[i].toInt() and 0xFF
        val expectedLength = when {
            lead < 0x80 -> 1
            (lead and 0xE0) == 0xC0 -> 2
            (lead and 0xF0) == 0xE0 -> 3
            (lead and 0xF8) == 0xF0 -> 4
            else -> 1
        }
        val available = bytes.size - i
        return if (available >= expectedLength) bytes.size else i
    }
}

/**
 * Guards against uncontrolled repetitive looping generation from small quantized models.
 */
class RepetitionGuard(
    private val minWindowSize: Int = 18,
    private val maxRepeats: Int = 3
) {
    fun detectLoop(accumulatedText: String): Boolean {
        if (accumulatedText.length < minWindowSize * maxRepeats) return false

        // Check trailing repeated substring blocks
        for (len in minWindowSize..minOf(64, accumulatedText.length / maxRepeats)) {
            val tail = accumulatedText.takeLast(len)
            if (tail.isBlank()) continue
            var matched = 0
            var cursor = accumulatedText.length
            while (cursor >= len) {
                val slice = accumulatedText.substring(cursor - len, cursor)
                if (slice == tail) {
                    matched++
                    cursor -= len
                } else {
                    break
                }
            }
            if (matched >= maxRepeats) return true
        }

        // Check excessive single-character spam (e.g., "aaaaaaaaaaaa...")
        val tailChars = accumulatedText.takeLast(24)
        if (tailChars.length == 24 && tailChars.toSet().size <= 2 && tailChars.any { !it.isWhitespace() }) {
            return true
        }
        return false
    }

    fun trimTrailingLoop(text: String): String {
        for (len in minWindowSize..minOf(64, text.length / 2)) {
            val tail = text.takeLast(len)
            var cursor = text.length
            var count = 0
            while (cursor >= len && text.substring(cursor - len, cursor) == tail) {
                count++
                cursor -= len
            }
            if (count >= 2) {
                return text.substring(0, cursor + len).trimEnd()
            }
        }
        return text.trimEnd()
    }
}
