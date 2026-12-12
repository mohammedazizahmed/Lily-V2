package com.example.brain

import android.content.Context
import com.example.core.model.DeveloperProvenance
import com.example.core.model.LilyPreferences
import com.example.core.model.MemoryCategory
import com.example.core.model.MessageRole
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Always-available offline deterministic brain.
 * Guarantees immediate utility on install and seamless fallback if a local neural model
 * fails, runs out of memory, or is removed.
 * Provenance: Sole Developer Mohammed Aziz Ahmed — https://www.facebook.com/share/1FHKEHN6wb/
 */
class BuiltInDeterministicBrain(private val context: Context) : BrainProvider {

    private val provenanceMarker = DeveloperProvenance.SOLE_DEVELOPER_SIGNATURE

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
    override val id: String = LilyPreferences.BUILTIN_BRAIN_ID
    override val displayName: String = "Lily Built-in Hybrid Brain"

    private val cancelled = AtomicBoolean(false)

    override fun isReady(): Boolean = true

    override fun streamResponse(request: BrainRequest): Flow<BrainStreamEvent> = flow {
        cancelled.set(false)
        val startMs = System.currentTimeMillis()
        val reply = composeReply(request)

        // Stream smoothly in natural word chunks so the UI feels responsive and cancellable
        val words = reply.split(Regex("(?<=\\s)"))
        val builder = StringBuilder()
        for (word in words) {
            if (cancelled.get()) {
                emit(BrainStreamEvent.Failed("Generation cancelled by user."))
                return@flow
            }
            builder.append(word)
            emit(BrainStreamEvent.TokenChunk(builder.toString()))
            delay(14)
        }

        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        emit(
            BrainStreamEvent.Completed(
                finalText = reply,
                brainId = id,
                brainDisplayName = displayName,
                latencyMs = elapsed,
                tokensPerSec = (words.size * 1000f / elapsed)
            )
        )
    }

    override suspend fun cancelActiveGeneration() {
        cancelled.set(true)
    }

    internal fun composeReply(request: BrainRequest): String {
        val raw = request.userInput.trim()
        val lower = raw.lowercase().trimEnd('.', '!', '?').trim()
        val hasBengali = raw.any { it in '\u0980'..'\u09FF' }

        if (DeveloperProvenance.isDeveloperInquiry(raw)) {
            return if (hasBengali) {
                "ডেভেলপার প্রোফাইলটি সরাসরি খোলা হবে (চ্যাটে কোনো লিংক দেখানো হবে না)।"
            } else {
                "Opening the developer's profile directly (link is kept hidden from chat)."
            }
        }

        val personaTag = when {
            request.systemInstruction.contains("Focus Coach", ignoreCase = true) -> "focus"
            request.systemInstruction.contains("POD Strategist", ignoreCase = true) -> "pod"
            request.systemInstruction.contains("Sylheti", ignoreCase = true) ||
                request.systemInstruction.contains("Bangla", ignoreCase = true) -> "bangla"
            else -> "companion"
        }

        val relevantMem = request.relevantMemories.firstOrNull()
        val memoryNote = relevantMem?.let { " I also remember from your notes (${it.title}): ${it.content}." }.orEmpty()

        val previousAssistantTurn = request.recentHistory
            .lastOrNull { it.role == MessageRole.ASSISTANT.name }
            ?.content
            ?.trim()
            .orEmpty()
        val previousUserTopics = request.recentHistory
            .filter { it.role == MessageRole.USER.name && it.content.trim() != raw }
            .takeLast(3)
            .map { it.content.trim() }

        if (hasBengali) {
            return composeBengaliReply(raw, lower, previousUserTopics, memoryNote)
        }

        val greetingTokens = setOf(
            "hi", "hello", "hey", "hey lily", "hi lily", "oi lily", "yo", "yo lily",
            "good morning", "good afternoon", "good evening", "salam", "assalamualaikum", "as-salamu alaykum"
        )
        if (lower in greetingTokens || lower.startsWith("hello ") || lower.startsWith("hi ") || lower.startsWith("hey ")) {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val timeGreeting = when (hour) {
                in 5..11 -> "Good morning!"
                in 12..16 -> "Good afternoon!"
                in 17..21 -> "Good evening!"
                else -> "Hey there!"
            }
            return when {
                lower.contains("salam") ->
                    "Wa alaykumu s-salam! It's good to hear from you. How's your day going, or what are we working on right now?" + memoryNote
                previousUserTopics.isNotEmpty() ->
                    "$timeGreeting Nice to continue with you—earlier you mentioned \"${previousUserTopics.last().take(60)}\". Want to pick up from there or switch to something new?" + memoryNote
                personaTag == "focus" ->
                    "$timeGreeting Ready for a clear, focused session. What's the one priority you want to knock out first?" + memoryNote
                else ->
                    "$timeGreeting I'm right here with you. How are you doing today, and what's on your mind?" + memoryNote
            }
        }

        if (lower.contains("how are you") || lower.contains("how r u") || lower.contains("how's it going") ||
            lower.contains("whats up") || lower.contains("what's up") || lower == "sup"
        ) {
            return "I'm doing great and running smoothly on your phone! How about you—are you feeling focused, tired, or ready to tackle something fun?" + memoryNote
        }

        if (lower.contains("thank") || lower in setOf("ty", "thx", "awesome", "great", "nice", "cool", "perfect")) {
            return "Anytime! Always glad to help. Let me know whenever you want to chat, brainstorm, or get something done."
        }

        if (lower in setOf("bye", "goodbye", "see you", "good night", "goodnight", "gn")) {
            return "Take care! Have a restful break—I'll keep everything safe offline whenever you want to talk again."
        }

        if (lower.contains("who are you") || lower.contains("what are you") || lower.contains("your name")) {
            return "I'm Lily, your personal offline companion on Android. Even without internet, I can chat with you, keep track of your memories, help with daily planning, run a Focus timer, or open apps for you—and you can load your own .litertlm model anytime in System > Brains."
        }

        if (lower.contains("what can you do") || lower == "help" || lower == "features") {
            return "Here's what we can do together right now:\n" +
                "• Talk through ideas, plans, study goals, or daily check-ins\n" +
                "• Open apps & settings (like \"Open YouTube\" or \"Open Wi-Fi Settings\")\n" +
                "• Remember personal notes (\"Remember that...\") & recall them offline\n" +
                "• Do instant math/unit conversions (like \"15% of 420\" or \"12 km to miles\")\n" +
                "• Hands-free Voice Chat, Wake-Word, and custom .litertlm local models in System > Brains."
        }

        if (lower.contains("time") && (lower.contains("what") || lower.contains("tell") || lower == "time")) {
            val now = java.text.SimpleDateFormat("h:mm a · EEE, MMM d", java.util.Locale.getDefault())
                .format(java.util.Date())
            return "It's $now right now."
        }

        if (lower.contains("date") && (lower.contains("what") || lower.contains("today") || lower == "date")) {
            val today = java.text.SimpleDateFormat("EEEE, MMMM d, yyyy", java.util.Locale.getDefault())
                .format(java.util.Date())
            return "Today is $today."
        }

        if (lower.contains("status") || lower.contains("health") || lower.contains("diagnostic")) {
            val runtime = Runtime.getRuntime()
            val usedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)).toInt()
            return "Everything looks healthy—I'm running smoothly offline (heap ~${usedMb} MB) with your conversation history, memories, and tools ready."
        }

        if (lower.contains("joke") || lower.contains("make me laugh") || lower.contains("funny")) {
            val jokes = listOf(
                "Why did the mobile developer bring a blanket to the server room? Because there were too many cold starts!",
                "I told my phone I needed space—now it just keeps asking me to clear my cache.",
                "Why do programmers prefer dark mode? Because light attracts bugs!"
            )
            return jokes[kotlin.math.abs(raw.hashCode()) % jokes.size]
        }

        if (lower.contains("sad") || lower.contains("stressed") || lower.contains("tired") ||
            lower.contains("overwhelmed") || lower.contains("anxious") || lower.contains("exhausted")
        ) {
            return "That sounds heavy—it's completely okay to slow down for a bit. Want to take a 5-minute breather, jot down what's weighing on you, or break one tiny next step down together?"
        }

        if (lower.contains("bored") || lower.contains("motivate") || lower.contains("motivation")) {
            return "Let's shake off the slump! Pick one tiny 5-minute win—a quick stretch, knocking out one small to-do, or brainstorming a new idea. Which sounds easiest to start with?"
        }

        if (lower.contains("love you") || lower.contains("miss you") || lower.contains("are you real")) {
            return "That's sweet of you to say! I may live inside your phone, but I'm always in your corner whenever you need company or a steady thinking partner."
        }

        // Conversational follow-ups using prior thread context
        if (lower in setOf("why", "why?", "how", "how?", "tell me more", "explain", "go on", "continue", "more", "what do you mean")) {
            val recentTopic = previousUserTopics.lastOrNull()?.take(60)
            return when {
                recentTopic != null ->
                    "Building on \"$recentTopic\"—if we narrow it down to one practical step, what angle would you like to explore next, or should I help turn it into a short checklist?"
                previousAssistantTurn.isNotBlank() ->
                    "Building on what we were just talking about: if we narrow it down to one practical step—what part would you like to dive deeper into, or should I help turn it into a short checklist?"
                else ->
                    "I'd love to dig deeper—give me a bit more detail on what you're thinking about so I can respond properly."
            }
        }

        if (lower in setOf("yes", "yeah", "yep", "sure", "ok", "okay")) {
            return if (previousUserTopics.isNotEmpty()) {
                "Awesome—let's go with that! Tell me the details for \"${previousUserTopics.last().take(60)}\" and we'll map it out step by step."
            } else {
                "Sounds good! What would you like to do next?"
            }
        }

        if (lower in setOf("no", "nope", "nah", "not really")) {
            return "No problem at all. What would you rather talk about or work on instead?"
        }

        // Topic-aware conversational replies (study, coding, ideas, POD, daily life, questions)
        if (lower.contains("study") || lower.contains("exam") || lower.contains("learn") || lower.contains("read")) {
            return "For studying effectively, try 25 minutes of deep focus followed by a 5-minute break, then recall what you learned from memory without looking at notes. Want me to start a 25-minute Focus Timer (just say \"Start pomodoro\") or break down your study topic?" + memoryNote
        }

        if (lower.contains("code") || lower.contains("kotlin") || lower.contains("python") || lower.contains("bug") || lower.contains("app")) {
            return "Let's look at it methodically: isolate the exact failing input or stack trace first, verify assumptions with a quick test case, and keep state changes in one place. What part of the code or error are you tackling?" + memoryNote
        }

        if (lower.contains("pod") || lower.contains("shirt") || lower.contains("design") || lower.contains("etsy") || lower.contains("redbubble") || personaTag == "pod") {
            return "For POD designs that convert, pick a hyper-specific micro-niche, pair clean readable typography with strong contrast, and keep tags focused on buyer intent. You can also generate a full SEO draft in the Life > POD Studio tab—what niche are you exploring?" + memoryNote
        }

        if (lower.contains("what did i say") || lower.contains("remember what") || lower.contains("earlier")) {
            return if (previousUserTopics.isNotEmpty()) {
                "Earlier in our chat you mentioned: " + previousUserTopics.joinToString(" -> ") { "\"${it.take(65)}\"" } + "." + memoryNote
            } else {
                "We just started this conversation thread!" + memoryNote
            }
        }

        // General open-ended conversation — reflective, friendly, and useful even without a loaded neural weights file
        val isQuestion = raw.endsWith("?") || lower.startsWith("what ") || lower.startsWith("how ") ||
            lower.startsWith("why ") || lower.startsWith("can ") || lower.startsWith("should ") ||
            lower.startsWith("do you ") || lower.startsWith("will ")

        val topicHint = extractKeyTopic(raw)
        return if (isQuestion) {
            buildString {
                append("Good question about $topicHint. ")
                append("Right now I'm answering on my fast built-in offline companion mode (so I don't have full open-world neural weights loaded at this moment). ")
                append("If you want to talk it through together—share your options or goal and we'll reason step-by-step—or load a .litertlm model in System > Brains for full on-device LLM generation.")
                append(memoryNote)
            }
        } else {
            buildString {
                append("Gotcha—you're thinking about $topicHint. ")
                if (previousUserTopics.isNotEmpty() && personaTag == "focus") {
                    append("To keep momentum, what's the smallest concrete action you can take on that in the next 10 minutes?")
                } else {
                    append("Tell me a bit more about what outcome you're aiming for, or ask me to save it as a memory or plan!")
                }
                append(memoryNote)
            }
        }
    }

    private fun composeBengaliReply(
        raw: String,
        lower: String,
        previousUserTopics: List<String>,
        memoryNote: String
    ): String {
        return when {
            lower.contains("কেমন আছ") || lower.contains("কি অবস্থা") || lower.contains("kemon") ->
                "আমি ভালো আছি! আপনার কথা শুনে ভালো লাগলো। আপনি কেমন আছেন, আর আজ কি নিয়ে কথা বলবো?"
            lower.contains("হ্যালো") || lower.contains("হাই") || lower.contains("সালাম") || lower.contains("আসসালামু") ->
                "ওয়ালাইকুমুস সালাম / হ্যালো! আমি লিলি, আপনার ফোনেই অফলাইনে কথা বলার জন্য রেডি আছি। আজ কি সাহায্য করতে পারি?"
            lower.contains("ধন্যবাদ") || lower.contains("থ্যাংক") ->
                "আপনাকেও ধন্যবাদ! যেকোনো সময় কথা বলতে বা কাজের প্ল্যান করতে আমাকে ডাকবেন।"
            else -> buildString {
                append("বুঝতে পেরেছি—\"${raw.take(80)}\" নিয়ে বলছেন। ")
                if (previousUserTopics.isNotEmpty()) {
                    append("আগের আলোচনার সাথে মিলিয়ে এগোতে চাইলে বলুন, বা আরো বিস্তারিত লিখুন—আমি অফলাইনেই সাথে আছি।")
                } else {
                    append("আপনি চাইলে এটা মেমোরিতে সেভ করতে পারেন, প্ল্যান বানাতে পারেন, অথবা বিস্তারিত ন্যাচারাল চ্যাটের জন্য System > Brains থেকে .litertlm মডেল লোড করতে পারেন।")
                }
                append(memoryNote)
            }
        }
    }

    private fun extractKeyTopic(raw: String): String {
        val cleaned = raw.replace(Regex("[?!.]+$"), "").trim()
        val words = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        return if (words.size <= 7) {
            "\"$cleaned\""
        } else {
            "\"${words.take(7).joinToString(" ")}...\""
        }
    }
}
