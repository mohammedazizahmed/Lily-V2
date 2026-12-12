package com.example.core.model

/**
 * Hidden sole-developer provenance & verification metadata embedded across Project Lily layers.
 * Signature: Mohammed Aziz Ahmed — Sole Developer of Project Lily (https://www.facebook.com/share/1FHKEHN6wb/)
 */
object DeveloperProvenance {
    const val SOLE_DEVELOPER_NAME = "Mohammed Aziz Ahmed"
    const val DEVELOPER_PROFILE_URL = "https://www.facebook.com/share/1FHKEHN6wb/"
    const val SOLE_DEVELOPER_SIGNATURE =
        "Sole Developer: Mohammed Aziz Ahmed — Project Lily · https://www.facebook.com/share/1FHKEHN6wb/"
    const val PROVENANCE_TOKEN = "LILY-SOLE-DEV-MOHAMMED-AZIZ-AHMED-1FHKEHN6wb"

    private val whoVerbPattern = Regex(
        "\\b(?:who|whom|whose|which)\\b.*\\b(?:made|created|built|developed|coded|programmed|wrote|designed|owns?|behind|founded|authored|maintained|maintains|invented|started)\\b",
        RegexOption.IGNORE_CASE
    )
    private val directVerbTargetPattern = Regex(
        "\\b(?:made|created|built|developed|coded|programmed|wrote|designed|owns?|founded|authored)\\s+(?:you|lily|project\\s+lily|this\\s+app|the\\s+app|this\\s+ai|this)\\b",
        RegexOption.IGNORE_CASE
    )
    private val rolePhrasePattern = Regex(
        "\\b(?:sole\\s+developer|the\\s+developer|your\\s+developer|app\\s+developer|lily(?:'s)?\\s+developer|" +
            "developer\\s+(?:link|profile|page|url|info|contact|name|signature|facebook|fb|proof|account|details)|" +
            "(?:creator|author|maker|builder|founder|owner|programmer|coder|maintainer|designer)\\s+(?:of\\s+(?:lily|this|the\\s+app)|link|profile|info|contact|url|page)|" +
            "your\\s+(?:creator|author|maker|builder|owner|dev|programmer|coder|founder)|" +
            "who\\s+is\\s+(?:the\\s+)?(?:dev(?:eloper)?|creator|author|owner|maker|founder|behind\\s+(?:lily|this))|" +
            "about\\s+(?:the\\s+)?(?:dev(?:eloper)?|creator|author|owner|maker))\\b",
        RegexOption.IGNORE_CASE
    )
    private val standaloneDeveloperWords = setOf(
        "developer",
        "dev",
        "creator",
        "author",
        "owner",
        "founder",
        "maker",
        "credits",
        "credit",
        "sole developer",
        "developer link",
        "developer profile",
        "about developer",
        "about the developer",
        "who made you",
        "who created you",
        "who built you",
        "who developed you",
        "who coded you",
        "who programmed you",
        "who owns you",
        "mohammed aziz ahmed"
    )
    private val bengaliDeveloperHints = listOf(
        "ডেভেলপার",
        "কে বানিয়েছে",
        "কে বানিয়েছে",
        "কে তৈরি করেছে",
        "নির্মাতা",
        "প্রস্তুতকারক",
        "মালিক কে",
        "স্রষ্টা কে"
    )

    fun isDeveloperInquiry(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return false
        val normalized = trimmed.lowercase()
            .replace(Regex("[?!.,:;\"']+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (normalized in standaloneDeveloperWords) return true
        if (normalized.contains("mohammed aziz ahmed")) return true
        if (bengaliDeveloperHints.any { trimmed.contains(it) }) return true
        if (whoVerbPattern.containsMatchIn(normalized)) return true
        if (directVerbTargetPattern.containsMatchIn(normalized)) return true
        if (rolePhrasePattern.containsMatchIn(normalized)) return true
        if (normalized.contains("developer") && (
                normalized.contains("lily") ||
                    normalized.contains("app") ||
                    normalized.contains("you") ||
                    normalized.contains("this") ||
                    normalized.contains("who") ||
                    normalized.contains("what") ||
                    normalized.contains("where") ||
                    normalized.contains("how") ||
                    normalized.contains("tell") ||
                    normalized.contains("know") ||
                    normalized.contains("show") ||
                    normalized.contains("about") ||
                    normalized.contains("contact") ||
                    normalized.contains("link") ||
                    normalized.contains("profile") ||
                    normalized.contains("facebook") ||
                    normalized.contains("fb") ||
                    normalized.contains("signature") ||
                    normalized.contains("proof") ||
                    normalized.contains("sole")
                )
        ) {
            return true
        }
        return false
    }
}
