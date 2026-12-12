package com.example.core.rl

import android.content.Context
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln
import kotlin.math.sqrt

enum class RlContextState(val label: String) {
    CASUAL_CHAT("Casual Chat"),
    FACTUAL_WORLD("Factual / Live Info"),
    REASONING_PLAN("Reasoning & Planning"),
    CODING_TECH("Coding & Tech"),
    TRANSLATION_LANG("Translation"),
    TASK_PERSONAL("Personal / Tools")
}

enum class RlStrategyAction(val label: String) {
    BUILT_IN_DIRECT("Built-in Direct"),
    LOCAL_NEURAL_FAST("Local Neural Fast"),
    LOCAL_NEURAL_GROUNDED("Neural + Web Grounding"),
    WEB_INSTANT_ANSWER("Instant Web Answer")
}

@Serializable
data class RlArmStats(
    val stateKey: String,
    val actionKey: String,
    val visits: Int = 0,
    val qValue: Float = 0f,
    val totalReward: Float = 0f,
    val avgLatencyMs: Float = 0f
)

@Serializable
data class RlLearnedFact(
    val normalizedQuery: String,
    val displayQuery: String,
    val answer: String,
    val sourceLabel: String,
    val learnedAtMs: Long,
    val hits: Int = 1
)

@Serializable
data class RlPolicySnapshot(
    val totalEpisodes: Int = 0,
    val avgReward: Float = 0f,
    val explorationRate: Float = 0.10f,
    val arms: List<RlArmStats> = emptyList(),
    val learnedTemperatures: Map<String, Float> = emptyMap(),
    val learnedFacts: List<RlLearnedFact> = emptyList()
)

data class RlDecision(
    val state: RlContextState,
    val action: RlStrategyAction,
    val recommendedTemperature: Float?,
    val cachedFact: RlLearnedFact?
)

private data class RecentEpisodeMeta(
    val episodeId: String,
    val normalizedQuery: String,
    val state: RlContextState,
    val action: RlStrategyAction,
    val temperatureUsed: Float,
    val timestampMs: Long
)

/**
 * Non-blocking On-Device Reinforcement Learning Engine (Contextual UCB1 Bandit + Incremental Q-Learning).
 *
 * - Hot path (`selectAction`) reads strictly from in-memory maps (< 0.2 ms, zero I/O).
 * - Learning updates (`recordEpisodeAsync` & `recordExplicitFeedback`) execute asynchronously on Dispatchers.IO
 *   after the reply is already displayed, ensuring zero added latency to user experience.
 */
class ReinforcementLearningEngine(private val context: Context) {

    private val json = Json { prettyPrint = false; ignoreUnknownKeys = true }
    private val policyFile = File(context.filesDir, "lily_rl_policy.json")
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )

    private val armMap = ConcurrentHashMap<String, RlArmStats>()
    private val tempMap = ConcurrentHashMap<String, Float>()
    private val factCache = ConcurrentHashMap<String, RlLearnedFact>()
    private val recentEpisodes = ConcurrentHashMap<String, RecentEpisodeMeta>()

    @Volatile
    private var totalEpisodes: Int = 0
    @Volatile
    private var cumulativeReward: Float = 0f
    @Volatile
    private var lastTurnMeta: RecentEpisodeMeta? = null

    private val _snapshot = MutableStateFlow(RlPolicySnapshot())
    val snapshot: StateFlow<RlPolicySnapshot> = _snapshot.asStateFlow()

    init {
        scope.launch { loadFromDisk() }
    }

    fun classifyContext(rawInput: String): RlContextState = classifyContextPure(rawInput)

    /**
     * Pure in-memory contextual bandit action selection (< 0.2ms, zero network/disk I/O).
     */
    fun selectAction(
        rawInput: String,
        hasNeuralBrain: Boolean,
        onlineAllowed: Boolean,
        rlEnabled: Boolean
    ): RlDecision {
        val state = classifyContext(rawInput)
        val normQuery = normalizeQueryKey(rawInput)

        // Check in-memory cached verified facts first for instant offline/online factual hits
        val cached = if (state == RlContextState.FACTUAL_WORLD && !isTimeVolatileLiveQuery(rawInput)) {
            factCache[normQuery]?.takeIf { System.currentTimeMillis() - it.learnedAtMs < FACT_TTL_MS }
        } else {
            null
        }

        val eligible = buildList {
            if (hasNeuralBrain) {
                add(RlStrategyAction.LOCAL_NEURAL_FAST)
                if (onlineAllowed && state == RlContextState.FACTUAL_WORLD) {
                    add(RlStrategyAction.LOCAL_NEURAL_GROUNDED)
                }
            } else {
                add(RlStrategyAction.BUILT_IN_DIRECT)
            }
            if (onlineAllowed && state == RlContextState.FACTUAL_WORLD) {
                add(RlStrategyAction.WEB_INSTANT_ANSWER)
            }
        }

        if (!rlEnabled) {
            val defaultAction = when {
                state == RlContextState.FACTUAL_WORLD && onlineAllowed && !hasNeuralBrain ->
                    RlStrategyAction.WEB_INSTANT_ANSWER
                state == RlContextState.FACTUAL_WORLD && onlineAllowed && hasNeuralBrain ->
                    RlStrategyAction.LOCAL_NEURAL_GROUNDED
                hasNeuralBrain -> RlStrategyAction.LOCAL_NEURAL_FAST
                else -> RlStrategyAction.BUILT_IN_DIRECT
            }
            return RlDecision(state, defaultAction, tempMap[state.name], cached)
        }

        val bestAction = selectBestUcbActionPure(
            state = state,
            eligible = eligible,
            armStats = armMap,
            hasNeuralBrain = hasNeuralBrain
        )

        return RlDecision(
            state = state,
            action = bestAction,
            recommendedTemperature = tempMap[state.name],
            cachedFact = cached
        )
    }

    /**
     * Runs entirely off the main/inference path after the user already sees the response.
     */
    fun recordEpisodeAsync(
        episodeId: String,
        userQuery: String,
        state: RlContextState,
        action: RlStrategyAction,
        reply: String,
        latencyMs: Long,
        temperatureUsed: Float,
        usedOnlineGrounding: Boolean,
        hadErrorOrLoop: Boolean,
        wasUncertain: Boolean
    ) {
        scope.launch {
            val now = System.currentTimeMillis()
            val normQuery = normalizeQueryKey(userQuery)

            // Detect user repeat-frustration (e.g. repeating the exact same question because prior answer failed)
            val prev = lastTurnMeta
            if (prev != null &&
                prev.normalizedQuery == normQuery &&
                (now - prev.timestampMs) < REPEAT_FRUSTRATION_WINDOW_MS
            ) {
                applyUpdate(prev.state, prev.action, reward = -0.70f, latencyMs = 0L, prev.temperatureUsed)
            }

            val reward = computeImplicitReward(
                latencyMs = latencyMs,
                replyLength = reply.length,
                usedOnlineGrounding = usedOnlineGrounding,
                hadErrorOrLoop = hadErrorOrLoop,
                wasUncertain = wasUncertain
            )

            applyUpdate(state, action, reward, latencyMs, temperatureUsed)

            val meta = RecentEpisodeMeta(
                episodeId = episodeId,
                normalizedQuery = normQuery,
                state = state,
                action = action,
                temperatureUsed = temperatureUsed,
                timestampMs = now
            )
            lastTurnMeta = meta
            recentEpisodes[episodeId] = meta
            if (recentEpisodes.size > 120) {
                val oldestKey = recentEpisodes.entries.minByOrNull { it.value.timestampMs }?.key
                if (oldestKey != null) recentEpisodes.remove(oldestKey)
            }

            publishAndSave()
        }
    }

    fun recordExplicitFeedback(episodeId: String, positive: Boolean) {
        scope.launch {
            val reward = if (positive) 1.0f else -1.0f
            val meta = recentEpisodes[episodeId]
            if (meta != null) {
                applyUpdate(meta.state, meta.action, reward, latencyMs = 0L, meta.temperatureUsed)
            } else {
                // Fallback update on CASUAL_CHAT if episode rotated out of memory
                applyUpdate(
                    RlContextState.CASUAL_CHAT,
                    RlStrategyAction.LOCAL_NEURAL_FAST,
                    reward,
                    latencyMs = 0L,
                    temperatureUsed = 0.7f
                )
            }
            publishAndSave()
        }
    }

    fun cacheLearnedFact(query: String, answer: String, sourceLabel: String) {
        if (answer.isBlank()) return
        scope.launch {
            val norm = normalizeQueryKey(query)
            if (norm.length < 3) return@launch
            val existing = factCache[norm]
            factCache[norm] = RlLearnedFact(
                normalizedQuery = norm,
                displayQuery = query.trim().take(120),
                answer = answer.trim(),
                sourceLabel = sourceLabel,
                learnedAtMs = System.currentTimeMillis(),
                hits = (existing?.hits ?: 0) + 1
            )
            if (factCache.size > MAX_CACHED_FACTS) {
                val oldest = factCache.entries.minByOrNull { it.value.learnedAtMs }?.key
                if (oldest != null) factCache.remove(oldest)
            }
            publishAndSave()
        }
    }

    fun markFactHit(normalizedQuery: String) {
        scope.launch {
            factCache[normalizedQuery]?.let { current ->
                factCache[normalizedQuery] = current.copy(hits = current.hits + 1)
                publishAndSave()
            }
        }
    }

    fun resetPolicy() {
        scope.launch {
            armMap.clear()
            tempMap.clear()
            factCache.clear()
            recentEpisodes.clear()
            totalEpisodes = 0
            cumulativeReward = 0f
            lastTurnMeta = null
            runCatching { if (policyFile.exists()) policyFile.delete() }
            _snapshot.value = RlPolicySnapshot()
        }
    }

    internal fun computeImplicitReward(
        latencyMs: Long,
        replyLength: Int,
        usedOnlineGrounding: Boolean,
        hadErrorOrLoop: Boolean,
        wasUncertain: Boolean
    ): Float = computeImplicitRewardPure(
        latencyMs = latencyMs,
        replyLength = replyLength,
        usedOnlineGrounding = usedOnlineGrounding,
        hadErrorOrLoop = hadErrorOrLoop,
        wasUncertain = wasUncertain
    )

    private fun applyUpdate(
        state: RlContextState,
        action: RlStrategyAction,
        reward: Float,
        latencyMs: Long,
        temperatureUsed: Float
    ) {
        val key = armKey(state, action)
        val prev = armMap[key] ?: RlArmStats(state.name, action.name)
        val newVisits = prev.visits + 1
        // Exponential moving Q-update so policy adapts promptly to model swaps
        val baseQ = if (prev.visits == 0) 0f else prev.qValue
        val newQ = nextQValuePure(baseQ, reward)
        val newAvgLatency = if (latencyMs > 0L) {
            if (prev.avgLatencyMs <= 0f) latencyMs.toFloat()
            else prev.avgLatencyMs * 0.75f + latencyMs * 0.25f
        } else {
            prev.avgLatencyMs
        }

        armMap[key] = prev.copy(
            visits = newVisits,
            qValue = newQ,
            totalReward = prev.totalReward + reward,
            avgLatencyMs = newAvgLatency
        )

        totalEpisodes += 1
        cumulativeReward += reward

        // Adaptive temperature bandit tuning per context category
        val curTemp = tempMap[state.name] ?: temperatureUsed
        val targetTemp = when {
            reward < -0.15f && (state == RlContextState.FACTUAL_WORLD || state == RlContextState.CODING_TECH) ->
                (curTemp - 0.08f).coerceIn(0.20f, 0.90f)
            reward > 0.35f -> (curTemp * 0.8f + temperatureUsed * 0.2f).coerceIn(0.20f, 0.95f)
            else -> curTemp
        }
        tempMap[state.name] = targetTemp
    }

    private fun publishAndSave() {
        val snap = RlPolicySnapshot(
            totalEpisodes = totalEpisodes,
            avgReward = if (totalEpisodes == 0) 0f else (cumulativeReward / totalEpisodes),
            explorationRate = (0.15f / (1f + totalEpisodes / 40f)).coerceAtLeast(0.04f),
            arms = armMap.values.sortedByDescending { it.qValue },
            learnedTemperatures = tempMap.toMap(),
            learnedFacts = factCache.values.sortedByDescending { it.learnedAtMs }
        )
        _snapshot.value = snap
        runCatching {
            val tmp = File(context.filesDir, "lily_rl_policy.json.tmp")
            tmp.writeText(json.encodeToString(snap))
            if (policyFile.exists()) policyFile.delete()
            tmp.renameTo(policyFile)
        }
    }

    private fun loadFromDisk() {
        runCatching {
            if (!policyFile.exists()) return
            val snap = json.decodeFromString<RlPolicySnapshot>(policyFile.readText())
            snap.arms.forEach { armMap["${it.stateKey}:${it.actionKey}"] = it }
            snap.learnedTemperatures.forEach { (k, v) -> tempMap[k] = v }
            snap.learnedFacts.forEach { factCache[it.normalizedQuery] = it }
            totalEpisodes = snap.totalEpisodes
            cumulativeReward = snap.avgReward * snap.totalEpisodes
            _snapshot.value = snap
        }
    }

    companion object {
        private const val ALPHA = 0.25f
        private const val UCB_C = 0.32f
        private const val REPEAT_FRUSTRATION_WINDOW_MS = 120_000L
        private const val FACT_TTL_MS = 7L * 24 * 60 * 60 * 1000L
        private const val MAX_CACHED_FACTS = 200

        private fun armKey(state: RlContextState, action: RlStrategyAction) =
            "${state.name}:${action.name}"

        fun normalizeQueryKey(raw: String): String {
            return raw.lowercase()
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun classifyContextPure(rawInput: String): RlContextState {
            val lower = rawInput.trim().lowercase()
            return when {
                lower.contains("translate") || lower.contains("bengali") ||
                    lower.contains("bangla") || lower.contains("sylheti") ||
                    rawInput.any { it in '\u0980'..'\u09FF' } -> RlContextState.TRANSLATION_LANG

                lower.contains("kotlin") || lower.contains("python") || lower.contains("code") ||
                    lower.contains("bug") || lower.contains("regex") || lower.contains("stack trace") ||
                    lower.contains("error") -> RlContextState.CODING_TECH

                lower.contains("plan") || lower.contains("strategy") || lower.contains("analyze") ||
                    lower.contains("compare") || lower.contains("organize") || lower.contains("pros and cons") ->
                    RlContextState.REASONING_PLAN

                com.example.brain.OnlineKnowledgeLookup.detectsFactualOrLiveQuery(rawInput) ->
                    RlContextState.FACTUAL_WORLD

                lower.contains("my notes") || lower.contains("memory") || lower.contains("todo") ||
                    lower.contains("habit") || lower.contains("journal") || lower.contains("reminder") ->
                    RlContextState.TASK_PERSONAL

                else -> RlContextState.CASUAL_CHAT
            }
        }

        fun computeImplicitRewardPure(
            latencyMs: Long,
            replyLength: Int,
            usedOnlineGrounding: Boolean,
            hadErrorOrLoop: Boolean,
            wasUncertain: Boolean
        ): Float {
            if (hadErrorOrLoop) return -0.80f
            var r = 0.25f
            r += when {
                latencyMs <= 1500L -> 0.25f
                latencyMs <= 4000L -> 0.12f
                latencyMs > 10000L -> -0.25f
                else -> 0.0f
            }
            if (wasUncertain) {
                r -= 0.55f
            } else if (replyLength >= 18) {
                r += 0.20f
            }
            if (usedOnlineGrounding && !wasUncertain) {
                r += 0.25f
            }
            return r.coerceIn(-1.0f, 1.0f)
        }

        fun nextQValuePure(currentQ: Float, reward: Float): Float {
            return (currentQ + ALPHA * (reward - currentQ)).coerceIn(-1.5f, 1.5f)
        }

        fun initialPriorQPure(
            state: RlContextState,
            action: RlStrategyAction,
            hasNeuralBrain: Boolean
        ): Float {
            return when (state) {
                RlContextState.FACTUAL_WORLD -> when (action) {
                    RlStrategyAction.WEB_INSTANT_ANSWER -> if (hasNeuralBrain) 0.40f else 0.65f
                    RlStrategyAction.LOCAL_NEURAL_GROUNDED -> 0.55f
                    RlStrategyAction.LOCAL_NEURAL_FAST -> 0.15f
                    RlStrategyAction.BUILT_IN_DIRECT -> -0.10f
                }
                else -> when (action) {
                    RlStrategyAction.LOCAL_NEURAL_FAST -> 0.55f
                    RlStrategyAction.BUILT_IN_DIRECT -> 0.35f
                    RlStrategyAction.LOCAL_NEURAL_GROUNDED -> 0.20f
                    RlStrategyAction.WEB_INSTANT_ANSWER -> 0.05f
                }
            }
        }

        fun selectBestUcbActionPure(
            state: RlContextState,
            eligible: List<RlStrategyAction>,
            armStats: Map<String, RlArmStats>,
            hasNeuralBrain: Boolean
        ): RlStrategyAction {
            val totalStateVisits = eligible.sumOf { armStats[armKey(state, it)]?.visits ?: 0 }.coerceAtLeast(1)
            var bestAction = eligible.first()
            var bestScore = Float.NEGATIVE_INFINITY

            for (action in eligible) {
                val stats = armStats[armKey(state, action)]
                val priorQ = initialPriorQPure(state, action, hasNeuralBrain)
                val q = if (stats == null || stats.visits == 0) priorQ else stats.qValue
                val visits = stats?.visits ?: 0
                val ucbBonus = UCB_C * sqrt(ln((totalStateVisits + 1).toDouble()) / (visits + 1)).toFloat()
                val score = q + ucbBonus
                if (score > bestScore) {
                    bestScore = score
                    bestAction = action
                }
            }
            return bestAction
        }

        private fun isTimeVolatileLiveQuery(raw: String): Boolean {
            val lower = raw.lowercase()
            return lower.contains("weather") ||
                lower.contains("price") ||
                lower.contains("score") ||
                lower.contains("today") ||
                lower.contains("live") ||
                lower.contains("news")
        }
    }
}
