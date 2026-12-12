package com.example.brain

import com.example.core.data.db.ConversationMessageEntity
import com.example.core.data.db.MemoryEntryEntity
import com.example.core.model.SamplingSettings
import kotlinx.coroutines.flow.Flow

data class BrainRequest(
    val userInput: String,
    val recentHistory: List<ConversationMessageEntity>,
    val relevantMemories: List<MemoryEntryEntity>,
    val systemInstruction: String,
    val sampling: SamplingSettings
)

sealed class BrainStreamEvent {
    data class TokenChunk(val accumulatedText: String) : BrainStreamEvent()
    data class Completed(
        val finalText: String,
        val brainId: String,
        val brainDisplayName: String,
        val latencyMs: Long,
        val tokensPerSec: Float?,
        val fellBackFrom: String? = null,
        val fallbackReason: String? = null
    ) : BrainStreamEvent()
    data class Failed(val errorMessage: String) : BrainStreamEvent()
}

interface BrainProvider {
    val id: String
    val displayName: String
    fun isReady(): Boolean
    fun streamResponse(request: BrainRequest): Flow<BrainStreamEvent>
    suspend fun cancelActiveGeneration()
}
