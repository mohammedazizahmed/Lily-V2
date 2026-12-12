package com.example.capability.voice

/**
 * Matches any natural spoken or typed phrase addressing Lily
 * (e.g., "oi lily", "hey lily", "hi lily", "hello lily", "ok lily", "lily ...", "... lily"),
 * plus an optional user-configured custom wake phrase, and separates any trailing command.
 */
object WakePhraseMatcher {

    @Suppress("unused")
    private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"

    data class WakeMatchResult(
        val matched: Boolean,
        val matchedAddress: String = "",
        val trailingCommand: String = ""
    )

    private const val LILY_VARIANTS = "(?:lily|lilly|lillie|lili|lely|liley|leelee)"
    private const val OPTIONAL_ADDRESS_PREFIX =
        "(?:(?:oi|oy|oii|hey|heyy|hi|hii|hello|helo|yo|ok|okay|aye|ay|dear|listen|excuse\\s+me|" +
            "wake\\s+up|talk\\s+to\\s+me|come\\s+on|please|pls|salam|assalamualaikum|" +
            "good\\s+(?:morning|afternoon|evening|night)|are\\s+you\\s+there|can\\s+you\\s+hear\\s+me|" +
            "uh|um|uhh|umm|shuno|sun)\\s+)*"

    private val leadingAddressRegex = Regex(
        "^\\s*(${OPTIONAL_ADDRESS_PREFIX}${LILY_VARIANTS})\\b[,:!?.\\s]*(.*)$",
        RegexOption.IGNORE_CASE
    )

    private val trailingAddressRegex = Regex(
        "^(.+?)[,\\s]+(${OPTIONAL_ADDRESS_PREFIX}${LILY_VARIANTS})[?!.\\s]*$",
        RegexOption.IGNORE_CASE
    )

    private val anywhereLilyRegex = Regex(
        "\\b${LILY_VARIANTS}\\b",
        RegexOption.IGNORE_CASE
    )

    fun match(rawTranscript: String, customWakePhrase: String = "Hey Lily"): WakeMatchResult {
        val cleaned = rawTranscript.trim()
        if (cleaned.isEmpty()) return WakeMatchResult(matched = false)

        // 1. Leading address: "Oi Lily", "Hey Lily open YouTube", "Hi Lily, what time is it?"
        leadingAddressRegex.find(cleaned)?.let { m ->
            val addr = m.groupValues[1].trim()
            val trailing = m.groupValues[2].trim().trimStart(',', ':', '-', ' ')
            return WakeMatchResult(
                matched = true,
                matchedAddress = addr,
                trailingCommand = trailing
            )
        }

        // 2. Trailing address: "Open YouTube, oi Lily", "What's the time Lily?"
        trailingAddressRegex.find(cleaned)?.let { m ->
            val commandBefore = m.groupValues[1].trim().trimEnd(',', ':', '-', ' ')
            val addr = m.groupValues[2].trim()
            return WakeMatchResult(
                matched = true,
                matchedAddress = addr,
                trailingCommand = commandBefore
            )
        }

        // 3. Anywhere inside a short/direct utterance containing "Lily"
        if (anywhereLilyRegex.containsMatchIn(cleaned)) {
            val stripped = cleaned
                .replace(Regex("\\b${OPTIONAL_ADDRESS_PREFIX}${LILY_VARIANTS}\\b", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim(' ', ',', '.', '!', '?', ':')
            return WakeMatchResult(
                matched = true,
                matchedAddress = "Lily",
                trailingCommand = stripped
            )
        }

        // 4. Custom user-configured wake phrase (if different from "Lily")
        val custom = customWakePhrase.trim()
        if (custom.length >= 2) {
            val customRegex = Regex("\\b${Regex.escape(custom)}\\b", RegexOption.IGNORE_CASE)
            customRegex.find(cleaned)?.let { m ->
                val trailing = cleaned.removeRange(m.range)
                    .replace(Regex("\\s+"), " ")
                    .trim(' ', ',', '.', '!', '?', ':')
                return WakeMatchResult(
                    matched = true,
                    matchedAddress = m.value,
                    trailingCommand = trailing
                )
            }
        }

        return WakeMatchResult(matched = false)
    }

    /**
     * If the input starts with a wake address AND has a real command/question after it
     * (e.g., "Oi Lily, open YouTube"), return the trailing command; otherwise return input unchanged.
     */
    fun extractCommandIfPresent(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return trimmed
        val match = leadingAddressRegex.find(trimmed) ?: return trimmed
        val trailing = match.groupValues[2].trim().trimStart(',', ':', '-', ' ')
        return if (trailing.isNotEmpty()) trailing else trimmed
    }
}
