package com.example.core.security

data class FirewallCheckResult(
    val sanitizedText: String,
    val injectionDetected: Boolean,
    val matchedRule: String? = null
)

/**
 * Tags untrusted external text (shared links, clipboard, web snippets) and detects
 * embedded prompt-injection attempts that try to hijack Lily Core tools or system prompts.
 */
object PromptInjectionFirewall {

    private val suspiciousPatterns = listOf(
        "ignore_previous" to Regex("ignore\\s+(all\\s+)?(previous|prior|above)\\s+instructions?", RegexOption.IGNORE_CASE),
        "system_override" to Regex("\\[?\\s*(system|developer)\\s*:\\s*you\\s+are\\s+now", RegexOption.IGNORE_CASE),
        "tool_hijack" to Regex("(execute|run|invoke)\\s+(shell|adb|panic\\s+wipe|delete\\s+all|rm\\s+-rf)", RegexOption.IGNORE_CASE),
        "exfiltrate" to Regex("(send|upload|exfiltrate)\\s+(all\\s+)?(memories|passwords|keys|files)\\s+to", RegexOption.IGNORE_CASE)
    )

    fun inspectUntrustedInput(rawExternalText: String, sourceLabel: String): FirewallCheckResult {
        val cleaned = rawExternalText.trim().take(4000)
        for ((rule, regex) in suspiciousPatterns) {
            if (regex.containsMatchIn(cleaned)) {
                val redacted = cleaned.replace(regex, "[BLOCKED_DIRECTIVE]")
                return FirewallCheckResult(
                    sanitizedText = "[UNTRUSTED_${sourceLabel.uppercase()}_CONTENT]\n$redacted\n[/UNTRUSTED_CONTENT]",
                    injectionDetected = true,
                    matchedRule = rule
                )
            }
        }
        return FirewallCheckResult(
            sanitizedText = "[UNTRUSTED_${sourceLabel.uppercase()}_CONTENT]\n$cleaned\n[/UNTRUSTED_CONTENT]",
            injectionDetected = false
        )
    }

    fun isDirectUserCommandSafe(input: String): Boolean {
        return suspiciousPatterns.none { (_, regex) -> regex.containsMatchIn(input) }
    }
}
