package com.example.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class WebFactResult(
    val queryUsed: String,
    val title: String,
    val summary: String,
    val sourceName: String,
    val sourceUrl: String
)

/**
 * Lightweight, zero-API-key online knowledge fallback using Wikipedia REST/Search
 * and DuckDuckGo Instant Answer API with strict short timeouts so normal local
 * conversations are never slowed down.
 */
class OnlineKnowledgeLookup {

    private val client = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(3000, TimeUnit.MILLISECONDS)
        .callTimeout(4000, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    suspend fun lookup(rawQuestion: String): WebFactResult? = withContext(Dispatchers.IO) {
        val searchQuery = normalizeSearchQuery(rawQuestion)
        if (searchQuery.length < 2) return@withContext null

        coroutineScope {
            val wikiDeferred = async { fetchWikipediaSummary(searchQuery) }
            val ddgDeferred = async { fetchDuckDuckGoInstant(searchQuery) }

            val wiki = runCatching { wikiDeferred.await() }.getOrNull()
            val ddg = runCatching { ddgDeferred.await() }.getOrNull()

            chooseBestResult(rawQuestion, wiki, ddg)
        }
    }

    private fun chooseBestResult(
        rawQuestion: String,
        wiki: WebFactResult?,
        ddg: WebFactResult?
    ): WebFactResult? {
        if (ddg != null && ddg.sourceName.contains("Instant Answer")) {
            return ddg
        }
        val lower = rawQuestion.lowercase()
        val prefersRoleOrPerson = lower.contains("who is") ||
            lower.contains("who was") ||
            lower.contains("president") ||
            lower.contains("prime minister") ||
            lower.contains("ceo") ||
            lower.contains("capital")
        if (prefersRoleOrPerson && wiki != null) {
            return wiki
        }
        return wiki ?: ddg
    }

    private fun fetchDuckDuckGoInstant(query: String): WebFactResult? {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val body = res.body?.string() ?: return null
            val json = JSONObject(body)

            val instantAnswer = json.optString("Answer").trim()
            if (instantAnswer.isNotEmpty() && instantAnswer.length > 2) {
                return WebFactResult(
                    queryUsed = query,
                    title = json.optString("Heading").ifBlank { query },
                    summary = trimToConciseSentences(instantAnswer, 3),
                    sourceName = "DuckDuckGo Instant Answer",
                    sourceUrl = json.optString("AbstractURL").ifBlank { "https://duckduckgo.com/?q=$encoded" }
                )
            }

            val abstractText = json.optString("AbstractText").trim()
            if (abstractText.isNotEmpty()) {
                val heading = json.optString("Heading").ifBlank { query }
                val source = json.optString("AbstractSource").ifBlank { "DuckDuckGo" }
                val sourceUrl = json.optString("AbstractURL").ifBlank { "https://duckduckgo.com/?q=$encoded" }
                return WebFactResult(
                    queryUsed = query,
                    title = heading,
                    summary = trimToConciseSentences(abstractText, 3),
                    sourceName = source,
                    sourceUrl = sourceUrl
                )
            }

            val related = json.optJSONArray("RelatedTopics") ?: return null
            for (i in 0 until minOf(related.length(), 4)) {
                val obj = related.optJSONObject(i) ?: continue
                val text = obj.optString("Text").trim()
                if (text.length > 24) {
                    return WebFactResult(
                        queryUsed = query,
                        title = query,
                        summary = trimToConciseSentences(text, 2),
                        sourceName = "DuckDuckGo",
                        sourceUrl = obj.optString("FirstURL").ifBlank { "https://duckduckgo.com/?q=$encoded" }
                    )
                }
            }
            return null
        }
    }

    private fun fetchWikipediaSummary(query: String): WebFactResult? {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=2&utf8=1&format=json"
        val searchReq = Request.Builder()
            .url(searchUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        val topTitle = client.newCall(searchReq).execute().use { res ->
            if (!res.isSuccessful) return null
            val body = res.body?.string() ?: return null
            val searchArr = JSONObject(body)
                .optJSONObject("query")
                ?.optJSONArray("search")
                ?: return null
            if (searchArr.length() == 0) return null
            searchArr.optJSONObject(0)?.optString("title")?.takeIf { it.isNotBlank() } ?: return null
        }

        val titleSlug = URLEncoder.encode(topTitle.replace(' ', '_'), StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        val summaryUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/$titleSlug"
        val summaryReq = Request.Builder()
            .url(summaryUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        client.newCall(summaryReq).execute().use { res ->
            if (!res.isSuccessful) return null
            val body = res.body?.string() ?: return null
            val json = JSONObject(body)
            if (json.optString("type").equals("disambiguation", ignoreCase = true)) {
                return null
            }
            val extract = json.optString("extract").trim()
            if (extract.isEmpty()) return null
            val pageUrl = json.optJSONObject("content_urls")
                ?.optJSONObject("desktop")
                ?.optString("page")
                .orEmpty()
                .ifBlank { "https://en.wikipedia.org/wiki/$titleSlug" }

            return WebFactResult(
                queryUsed = query,
                title = json.optString("title").ifBlank { topTitle },
                summary = trimToConciseSentences(extract, 3),
                sourceName = "Wikipedia",
                sourceUrl = pageUrl
            )
        }
    }

    companion object {
        private const val USER_AGENT = "LilyAndroidCompanion/1.2 (offline-first-assistant)"

        fun normalizeSearchQuery(rawQuestion: String): String {
            var q = rawQuestion.trim()
                .replace(Regex("[?!.]+$"), "")
                .trim()
            val prefixes = listOf(
                "can you tell me ", "please tell me ", "tell me ", "do you know ",
                "who is the ", "who's the ", "who is ", "who's ", "who was the ", "who was ",
                "what is the ", "what's the ", "what is ", "what's ", "what are the ",
                "when did ", "when was ", "where is the ", "where is ", "explain ", "define "
            )
            repeat(4) {
                val lower = q.lowercase()
                var matched = false
                for (prefix in prefixes) {
                    if (lower.startsWith(prefix)) {
                        val remainder = q.substring(prefix.length).trim()
                        if (remainder.length >= 3) {
                            q = remainder
                            matched = true
                        }
                        break
                    }
                }
                if (!matched) return q
            }
            return q
        }

        fun detectsFactualOrLiveQuery(rawInput: String): Boolean {
            val lower = rawInput.trim().lowercase()
            if (lower.length < 6) return false
            val localKeywords = listOf(
                "my notes", "remember that", "remind me", "todo", "pomodoro",
                "focus timer", "who are you", "your name", "who made you",
                "who built", "who created", "developer", "open ", "launch ",
                "battery", "diagnostics", "audit", "offline mode"
            )
            if (localKeywords.any { lower.contains(it) }) return false

            val factualPatterns = listOf(
                "who is ", "who's ", "who was ", "president of", "prime minister",
                "capital of", "population of", "currency of", "ceo of", "founder of",
                "when did ", "when was ", "where is ", "what is the latest",
                "current ", "today's ", "latest news", "who won ", "score of",
                "weather in ", "what year did", "how tall is", "how far is"
            )
            return factualPatterns.any { lower.contains(it) }
        }

        fun looksUncertainOrGeneric(userQuery: String, reply: String): Boolean {
            val lowerReply = reply.lowercase().trim()
            if (lowerReply.isEmpty()) return true

            val uncertaintyPhrases = listOf(
                "right now i'm answering on my fast built-in",
                "gotcha—you're thinking about",
                "good question about",
                "i don't have full open-world neural weights",
                "i am offline",
                "i'm offline",
                "don't have access to live",
                "cannot browse the internet",
                "do not have real-time",
                "don't have real-time",
                "i don't know",
                "i am not sure",
                "i'm not sure",
                "uncertain about",
                "stopped repetitive output"
            )
            if (uncertaintyPhrases.any { lowerReply.contains(it) }) return true

            val lowerQuery = userQuery.lowercase()
            val askedForPersonOrLeader = lowerQuery.contains("who is") ||
                lowerQuery.contains("who was") ||
                lowerQuery.contains("president") ||
                lowerQuery.contains("prime minister") ||
                lowerQuery.contains("ceo")
            val genericCountryDefinition = lowerReply.contains("sovereign nation-state") ||
                lowerReply.contains("is a country located in") ||
                lowerReply.contains("federal republic") && !lowerReply.contains("current")
            if (askedForPersonOrLeader && genericCountryDefinition) return true

            return false
        }

        internal fun trimToConciseSentences(text: String, maxSentences: Int): String {
            val clean = text.replace(Regex("\\s+"), " ").trim()
            val sentences = clean.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
            if (sentences.size <= maxSentences) return clean
            return sentences.take(maxSentences).joinToString(" ").trim()
        }
    }
}
