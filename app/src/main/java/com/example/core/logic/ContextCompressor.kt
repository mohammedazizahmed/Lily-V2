package com.example.core.logic

import com.example.core.data.db.ConversationMessageEntity

data class CompressedHistoryResult(
    val compressedSummary: String?,
    val recentMessages: List<ConversationMessageEntity>
)

/**
 * Summarizes older turns deterministically when conversation history grows beyond
 * the fast local window so small 0.6B–2B models keep low latency and stay within context.
 */
object ContextCompressor {

    fun compress(
        fullHistory: List<ConversationMessageEntity>,
        enabled: Boolean,
        keepRecentCount: Int = 6
    ): CompressedHistoryResult {
        if (!enabled || fullHistory.size <= keepRecentCount) {
            return CompressedHistoryResult(
                compressedSummary = null,
                recentMessages = fullHistory.takeLast(keepRecentCount)
            )
        }
        val older = fullHistory.dropLast(keepRecentCount)
        val recent = fullHistory.takeLast(keepRecentCount)
        val summary = buildString {
            append("Compressed earlier turns (${older.size} messages): ")
            older.takeLast(6).forEach { msg ->
                val prefix = if (msg.role == "USER") "User" else "Lily"
                val snippet = msg.content.replace("\n", " ").trim().take(75)
                append("[$prefix: $snippet] ")
            }
        }.trim().take(600)

        return CompressedHistoryResult(
            compressedSummary = summary,
            recentMessages = recent
        )
    }
}
