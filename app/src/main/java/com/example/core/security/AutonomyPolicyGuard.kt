package com.example.core.security

import com.example.core.model.AutonomyLevel
import java.util.Calendar

enum class PolicyDecision {
    ALLOW,
    REQUIRE_CONFIRMATION,
    BLOCKED
}

data class PolicyVerdict(
    val decision: PolicyDecision,
    val reason: String,
    val ruleTag: String
)

/**
 * Enforces Lily's zero-trust autonomy boundaries:
 * - Global kill switch
 * - Sensitive app/domain blocklist (banking, payments, password managers, factory reset)
 * - Mandatory user confirmation for irreversible/external verbs (send, delete, buy, install, post)
 * - Quiet hours gating for background autonomous loops
 */
object AutonomyPolicyGuard {

    private val blockedTargets = listOf(
        "bank", "banking", "paypal", "stripe", "gpay", "google pay", "wallet",
        "bkash", "nagad", "rocket", "paytm", "upi", "venmo", "binance", "coinbase",
        "bitwarden", "1password", "keepass", "lastpass", "dashlane", "authenticator",
        "factory reset", "developer options", "bootloader", "uninstall"
    )

    private val confirmationVerbs = Regex(
        "\\b(send|email|message|reply|delete|erase|wipe|buy|purchase|order|pay|transfer|install|uninstall|post|publish|tweet)\\b",
        RegexOption.IGNORE_CASE
    )

    fun evaluateCommand(
        rawCommand: String,
        autonomyLevel: AutonomyLevel,
        killSwitchActive: Boolean,
        offlineLockdown: Boolean
    ): PolicyVerdict {
        val lower = rawCommand.lowercase().trim()

        if (killSwitchActive) {
            return PolicyVerdict(
                decision = PolicyDecision.BLOCKED,
                reason = "Global Kill Switch is active. Disable \"Stop Everything\" lock in Tasks to resume autonomous actions.",
                ruleTag = "KILL_SWITCH"
            )
        }

        val blockedMatch = blockedTargets.firstOrNull { lower.contains(it) }
        if (blockedMatch != null) {
            return PolicyVerdict(
                decision = PolicyDecision.BLOCKED,
                reason = "Blocked by Safety Blocklist: Lily never automates banking, payment, password manager, or system-reset targets (\"$blockedMatch\").",
                ruleTag = "SENSITIVE_BLOCKLIST"
            )
        }

        if (offlineLockdown && (lower.contains("http://") || lower.contains("https://") || lower.startsWith("search web") || lower.startsWith("google "))) {
            return PolicyVerdict(
                decision = PolicyDecision.BLOCKED,
                reason = "Blocked by Offline Lockdown Mode: external network/URL intents are disabled.",
                ruleTag = "OFFLINE_LOCKDOWN"
            )
        }

        if (confirmationVerbs.containsMatchIn(lower)) {
            return PolicyVerdict(
                decision = PolicyDecision.REQUIRE_CONFIRMATION,
                reason = "Mandatory Confirmation: actions involving sending, deleting, buying, installing, or posting always ask you first.",
                ruleTag = "MANDATORY_CONFIRM_VERB"
            )
        }

        return when (autonomyLevel) {
            AutonomyLevel.ADVISORY -> PolicyVerdict(
                decision = PolicyDecision.BLOCKED,
                reason = "Advisory level: Lily suggests steps only and does not execute device actions.",
                ruleTag = "ADVISORY_ONLY"
            )
            AutonomyLevel.ASSISTED -> PolicyVerdict(
                decision = PolicyDecision.REQUIRE_CONFIRMATION,
                reason = "Assisted level: awaiting your tap to confirm execution.",
                ruleTag = "ASSISTED_CONFIRM"
            )
            AutonomyLevel.AUTHORIZED, AutonomyLevel.SUPERVISED -> PolicyVerdict(
                decision = PolicyDecision.ALLOW,
                reason = "Permitted under ${autonomyLevel.label} autonomy policy.",
                ruleTag = "ALLOWLIST_OK"
            )
        }
    }

    fun buildTaskPermissionsSummary(
        autonomyLevel: AutonomyLevel,
        offlineLockdown: Boolean
    ): String {
        val netState = if (offlineLockdown) "No network (air-gapped)" else "Standard safe intents only"
        return "Allowed: Local notes, memory, calculator, safe app intents ($netState) · " +
            "Blocked: Banking, payments, password managers · " +
            "Mode: ${autonomyLevel.label} (send/delete/buy/install/post always ask)."
    }

    fun isWithinQuietHours(quietStartHour: Int, quietEndHour: Int, nowHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean {
        return if (quietStartHour <= quietEndHour) {
            nowHour in quietStartHour until quietEndHour
        } else {
            nowHour >= quietStartHour || nowHour < quietEndHour
        }
    }
}
