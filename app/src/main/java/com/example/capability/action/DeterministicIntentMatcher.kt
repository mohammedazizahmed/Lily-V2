package com.example.capability.action

import com.example.capability.voice.WakePhraseMatcher
import com.example.core.logic.QuickCalculator
import com.example.core.model.DeveloperProvenance
import kotlin.random.Random

enum class DeviceStatusKind {
    TIME,
    DATE,
    DAY_OF_WEEK,
    BATTERY,
    NETWORK,
    FULL_STATUS
}

enum class MediaControlAction {
    PLAY_PAUSE,
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS,
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE,
    UNMUTE
}

enum class MessageChannel {
    SMS,
    WHATSAPP
}

sealed class DeterministicIntent {
    data class OpenApp(val appQuery: String) : DeterministicIntent()
    data class OpenYouTubeSearch(val query: String) : DeterministicIntent()
    data class WebSearch(val query: String) : DeterministicIntent()
    data class OpenWebsite(val url: String) : DeterministicIntent()
    data class OpenSettings(val section: String?) : DeterministicIntent()
    data class SaveMemory(val fact: String) : DeterministicIntent()
    data class CreateReminder(val message: String, val delayMinutes: Int) : DeterministicIntent()
    data class MultiStepGoal(val goal: String) : DeterministicIntent()
    data class MathOrUnitResult(val formattedAnswer: String) : DeterministicIntent()
    data class AddTodo(val title: String) : DeterministicIntent()
    data class AskMyNotes(val query: String) : DeterministicIntent()
    data class SetOfflineMode(val enabled: Boolean) : DeterministicIntent()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String?) : DeterministicIntent()
    data class SetTimer(val durationSeconds: Int, val label: String?) : DeterministicIntent()
    data object ShowAlarms : DeterministicIntent()
    data class ToggleFlashlight(val enable: Boolean?) : DeterministicIntent()
    data class QueryDeviceStatus(val kind: DeviceStatusKind) : DeterministicIntent()
    data class MediaControl(val action: MediaControlAction) : DeterministicIntent()
    data class CreateCalendarEvent(
        val title: String,
        val dayOffset: Int,
        val hour: Int?,
        val minute: Int?
    ) : DeterministicIntent()
    data class DialContactOrNumber(val target: String) : DeterministicIntent()
    data class ComposeMessage(
        val channel: MessageChannel,
        val recipient: String,
        val body: String
    ) : DeterministicIntent()
    data class NavigateTo(val destination: String) : DeterministicIntent()
    data object DailyBriefing : DeterministicIntent()
    data class UtilityRandom(val formattedAnswer: String) : DeterministicIntent()
    data object OpenDeveloperProfile : DeterministicIntent()
    data object StartFocusTimer : DeterministicIntent()
    data object ForgetLastHour : DeterministicIntent()
    data object ReadScreenContext : DeterministicIntent()
    data object CancelActiveTask : DeterministicIntent()
    data object None : DeterministicIntent()
}

/**
 * Fast, zero-LLM deterministic command recognizer for common Android operations,
 * Google Assistant / Alexa / Siri style quick controls, math/unit conversions,
 * notes recall, and privacy commands.
 * Provenance: Sole Developer Mohammed Aziz Ahmed — https://www.facebook.com/share/1FHKEHN6wb/
 */
object DeterministicIntentMatcher {

    @Suppress("unused")
    private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"

    fun match(rawInput: String, random: Random = Random.Default): DeterministicIntent {
        val input = WakePhraseMatcher.extractCommandIfPresent(rawInput.trim())
        if (input.isEmpty()) return DeterministicIntent.None
        val lower = input.lowercase().trimEnd('.', '!', '?').trim()

        // 1. Cancellation
        if (lower in setOf("cancel", "cancel task", "cancel current task", "cancel the current task", "stop task", "abort")) {
            return DeterministicIntent.CancelActiveTask
        }

        // 2. Forget last hour
        if (lower in setOf("forget last hour", "forget the last hour", "clear last hour")) {
            return DeterministicIntent.ForgetLastHour
        }

        // 3. Focus / Pomodoro
        if (lower in setOf("start focus", "start focus timer", "start pomodoro", "focus mode")) {
            return DeterministicIntent.StartFocusTimer
        }

        // 4. Offline lockdown toggle
        if (lower in setOf("offline mode on", "enable offline mode", "go offline")) {
            return DeterministicIntent.SetOfflineMode(true)
        }
        if (lower in setOf("offline mode off", "disable offline mode")) {
            return DeterministicIntent.SetOfflineMode(false)
        }

        // 5. Instant deterministic calculator & unit converter
        QuickCalculator.tryEvaluate(input)?.let { evaluated ->
            return DeterministicIntent.MathOrUnitResult(evaluated)
        }

        // 5b. Sole developer inquiries -> always direct to developer profile URL
        if (DeveloperProvenance.isDeveloperInquiry(input)) {
            return DeterministicIntent.OpenDeveloperProfile
        }

        // 6. Daily Briefing ("good morning", "brief me on my day", "my day")
        if (lower in setOf(
                "good morning", "good afternoon", "good evening",
                "daily briefing", "brief me", "brief me on my day",
                "what's my day look like", "whats my day look like",
                "what does my day look like", "my day", "my day summary"
            )
        ) {
            return DeterministicIntent.DailyBriefing
        }

        // 7. Instant Time, Date, Battery & Network Status (0% LLM load)
        matchDeviceStatus(lower)?.let { return it }

        // 8. Coin Flip, Dice & Random Number Utility (0% LLM load)
        matchRandomUtility(lower, random)?.let { return it }

        // 9. Flashlight / Torch toggle
        matchFlashlight(lower)?.let { return it }

        // 10. Media playback & volume controls
        matchMediaControl(lower)?.let { return it }

        // 11. Alarms & Countdown Timers (before reminders / open app)
        if (lower in setOf("show alarms", "show my alarms", "check alarms", "check my alarms", "open alarms")) {
            return DeterministicIntent.ShowAlarms
        }
        parseAlarmCommand(input)?.let { return it }
        parseTimerCommand(input)?.let { return it }

        // 12. Ask my notes & memories offline
        val askNotesRegex = Regex("^(?:ask\\s+my\\s+notes|search\\s+(?:my\\s+)?notes|what\\s+was\\s+i\\s+working\\s+on)[:\\s]+(.+)$", RegexOption.IGNORE_CASE)
        askNotesRegex.find(input)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotEmpty()) return DeterministicIntent.AskMyNotes(q)
        }
        if (lower.startsWith("what was i working on")) {
            return DeterministicIntent.AskMyNotes(input)
        }

        // 13. Calendar Event Creation (before AddTodo)
        parseCalendarEvent(input)?.let { return it }

        // 14. Add Smart To-Do
        val todoRegex = Regex("^(?:add\\s+to-?do|todo)[:\\s]+(.+)$", RegexOption.IGNORE_CASE)
        todoRegex.find(input)?.let { m ->
            val title = m.groupValues[1].trim()
            if (title.isNotEmpty()) return DeterministicIntent.AddTodo(title)
        }

        // 15. Navigation & Maps ("navigate to ...", "directions to ...", "find ... near me")
        parseNavigation(input)?.let { return it }

        // 16. Quick Call, SMS & WhatsApp drafts
        parseDialCommand(input)?.let { return it }
        parseMessageCommand(input)?.let { return it }

        // 17. YouTube search compound command: "Open YouTube and search for ..."
        val ytCompoundRegex = Regex("^(?:open|launch|start)\\s+youtube\\s+(?:and\\s+)?search(?:\\s+for)?\\s+(.+)$", RegexOption.IGNORE_CASE)
        ytCompoundRegex.find(input)?.let { m ->
            val q = m.groupValues[1].trim().trimEnd('.', '!')
            if (q.isNotEmpty()) return DeterministicIntent.OpenYouTubeSearch(q)
        }

        val ytSearchRegex = Regex("^search\\s+(?:on\\s+)?youtube\\s+(?:for\\s+)?(.+)$", RegexOption.IGNORE_CASE)
        ytSearchRegex.find(input)?.let { m ->
            val q = m.groupValues[1].trim().trimEnd('.', '!')
            if (q.isNotEmpty()) return DeterministicIntent.OpenYouTubeSearch(q)
        }

        // 18. Settings shortcuts
        val settingsRegex = Regex("^(?:open|go to|show)\\s+(?:device\\s+)?(?:(wifi|wi-fi|bluetooth|sound|display|battery|accessibility|apps?)\\s+)?settings$", RegexOption.IGNORE_CASE)
        settingsRegex.find(lower)?.let { m ->
            val section = m.groupValues[1].takeIf { it.isNotBlank() }
            return DeterministicIntent.OpenSettings(section)
        }

        // 19. Open website URL
        val urlRegex = Regex("^(?:open|visit|go to)\\s+(https?://\\S+|www\\.\\S+|[a-z0-9-]+\\.(?:com|org|net|io|dev)(?:/\\S*)?)$", RegexOption.IGNORE_CASE)
        urlRegex.find(input.trimEnd('.', '!', '?'))?.let { m ->
            val rawUrl = m.groupValues[1].trim()
            val normalized = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"
            return DeterministicIntent.OpenWebsite(normalized)
        }

        // 20. Open installed application ("Open YouTube", "Launch Chrome", "Open Gallery")
        val openAppRegex = Regex("^(?:open|launch|start|run)\\s+(?:the\\s+)?(?:app\\s+)?([\\p{L}\\p{N}._+\\- ]+?)(?:\\s+app)?$", RegexOption.IGNORE_CASE)
        openAppRegex.find(lower)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty() && target != "a" && target != "an") {
                return if (target == "settings") {
                    DeterministicIntent.OpenSettings(null)
                } else {
                    DeterministicIntent.OpenApp(target)
                }
            }
        }

        // 21. Web search
        val webSearchRegex = Regex("^(?:search(?:\\s+the\\s+web)?|google|look\\s+up)\\s+(?:for\\s+)?(.+)$", RegexOption.IGNORE_CASE)
        webSearchRegex.find(input)?.let { m ->
            val q = m.groupValues[1].trim().trimEnd('.', '!')
            if (q.isNotEmpty()) return DeterministicIntent.WebSearch(q)
        }

        // 22. Memory command
        val rememberRegex = Regex("^(?:remember(?:\\s+that)?|save\\s+(?:to\\s+)?memory[:\\s]*)\\s+(.+)$", RegexOption.IGNORE_CASE)
        rememberRegex.find(input)?.let { m ->
            val fact = m.groupValues[1].trim()
            if (fact.isNotEmpty()) return DeterministicIntent.SaveMemory(fact)
        }

        // 23. Reminder command
        val remindInRegex = Regex("^remind\\s+me\\s+in\\s+(\\d+)\\s+(minute|minutes|min|mins|hour|hours|hr|hrs)\\s+(?:to\\s+)?(.+)$", RegexOption.IGNORE_CASE)
        remindInRegex.find(input)?.let { m ->
            val num = m.groupValues[1].toIntOrNull() ?: 5
            val unit = m.groupValues[2].lowercase()
            val mins = if (unit.startsWith("h")) num * 60 else num
            val msg = m.groupValues[3].trim()
            if (msg.isNotEmpty()) return DeterministicIntent.CreateReminder(msg, mins.coerceIn(1, 1440))
        }
        val remindSimpleRegex = Regex("^(?:remind\\s+me\\s+to|set\\s+a?\\s*reminder(?:\\s+for|\\s+to)?)\\s+(.+)$", RegexOption.IGNORE_CASE)
        remindSimpleRegex.find(input)?.let { m ->
            val msg = m.groupValues[1].trim()
            if (msg.isNotEmpty()) return DeterministicIntent.CreateReminder(msg, 10)
        }

        // 24. Screen context request
        if (lower in setOf("read screen", "what is on my screen", "what's on my screen", "analyze screen", "screen context")) {
            return DeterministicIntent.ReadScreenContext
        }

        // 25. Multi-step autonomous goal
        val goalRegex = Regex("^(?:plan|research|automate|create\\s+a?\\s*plan\\s+(?:for|to))[:\\s]+(.+)$", RegexOption.IGNORE_CASE)
        goalRegex.find(input)?.let { m ->
            val goal = m.groupValues[1].trim()
            if (goal.length >= 6) return DeterministicIntent.MultiStepGoal(goal)
        }

        return DeterministicIntent.None
    }

    private fun matchDeviceStatus(lower: String): DeterministicIntent.QueryDeviceStatus? {
        val kind = when {
            lower in setOf(
                "what time is it", "what's the time", "whats the time",
                "what is the time", "current time", "tell me the time", "time please"
            ) -> DeviceStatusKind.TIME

            lower in setOf(
                "what is today's date", "what's today's date", "whats today's date",
                "what is the date", "what's the date", "whats the date",
                "what date is it", "today's date", "todays date", "current date"
            ) -> DeviceStatusKind.DATE

            lower in setOf(
                "what day is it", "what day is today", "what's today", "what day of the week is it"
            ) -> DeviceStatusKind.DAY_OF_WEEK

            lower in setOf(
                "check battery", "check my battery", "battery", "battery level",
                "battery percentage", "battery status", "how much battery do i have",
                "how much battery is left", "what is my battery"
            ) -> DeviceStatusKind.BATTERY

            lower in setOf(
                "am i online", "am i connected to wifi", "am i connected to wi-fi",
                "check wifi", "check wi-fi", "wifi status", "network status", "internet status"
            ) -> DeviceStatusKind.NETWORK

            lower in setOf("device status", "phone status", "system status") -> DeviceStatusKind.FULL_STATUS
            else -> null
        }
        return kind?.let { DeterministicIntent.QueryDeviceStatus(it) }
    }

    private fun matchRandomUtility(lower: String, random: Random): DeterministicIntent.UtilityRandom? {
        if (lower in setOf("flip a coin", "toss a coin", "coin flip", "heads or tails", "flip coin")) {
            val side = if (random.nextBoolean()) "Heads" else "Tails"
            return DeterministicIntent.UtilityRandom("Coin flip: $side.")
        }

        val diceRegex = Regex(
            "^roll\\s+(?:a\\s+)?(?:(\\d+)\\s*)?(?:d(\\d+)|(?:(\\d+)-?sided\\s+)?(?:die|dice))$",
            RegexOption.IGNORE_CASE
        )
        diceRegex.find(lower)?.let { m ->
            val count = (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 10)
            val sides = (m.groupValues[2].toIntOrNull() ?: m.groupValues[3].toIntOrNull() ?: 6).coerceIn(2, 1000)
            val rolls = List(count) { random.nextInt(1, sides + 1) }
            val text = if (count == 1) {
                "Rolled a d$sides: ${rolls.first()}."
            } else {
                "Rolled ${count}d$sides: ${rolls.joinToString(", ")} (Total: ${rolls.sum()})."
            }
            return DeterministicIntent.UtilityRandom(text)
        }

        val rangeRegex = Regex(
            "^(?:pick|choose|give me)\\s+(?:a\\s+)?(?:random\\s+)?number\\s+(?:between|from)\\s+(-?\\d+)\\s+(?:and|to)\\s+(-?\\d+)$|^random\\s+number\\s+(?:between|from)?\\s*(-?\\d+)\\s+(?:and|to)\\s+(-?\\d+)$",
            RegexOption.IGNORE_CASE
        )
        rangeRegex.find(lower)?.let { m ->
            val a = (m.groupValues[1].ifEmpty { m.groupValues[3] }).toIntOrNull()
            val b = (m.groupValues[2].ifEmpty { m.groupValues[4] }).toIntOrNull()
            if (a != null && b != null) {
                val min = minOf(a, b)
                val max = maxOf(a, b)
                val picked = random.nextInt(min, max + 1)
                return DeterministicIntent.UtilityRandom("Picked a random number ($min–$max): $picked.")
            }
        }
        return null
    }

    private fun matchFlashlight(lower: String): DeterministicIntent.ToggleFlashlight? {
        return when {
            lower in setOf(
                "turn on flashlight", "turn on the flashlight", "flashlight on",
                "turn on torch", "turn on the torch", "torch on", "lumos"
            ) -> DeterministicIntent.ToggleFlashlight(true)

            lower in setOf(
                "turn off flashlight", "turn off the flashlight", "flashlight off",
                "turn off torch", "turn off the torch", "torch off", "nox"
            ) -> DeterministicIntent.ToggleFlashlight(false)

            lower in setOf("toggle flashlight", "toggle torch", "flashlight", "torch") ->
                DeterministicIntent.ToggleFlashlight(null)

            else -> null
        }
    }

    private fun matchMediaControl(lower: String): DeterministicIntent.MediaControl? {
        val action = when {
            lower in setOf("play pause", "play/pause", "toggle music", "toggle playback") -> MediaControlAction.PLAY_PAUSE
            Regex("^(?:pause|stop)\\s+(?:the\\s+)?(?:music|song|track|audio|media|playback)$").matches(lower) -> MediaControlAction.PAUSE
            Regex("^(?:play|resume)\\s+(?:the\\s+)?(?:music|song|track|audio|media|playback)$").matches(lower) -> MediaControlAction.PLAY
            Regex("^(?:next|skip)\\s+(?:the\\s+)?(?:song|track|music)$").matches(lower) || lower == "skip track" -> MediaControlAction.NEXT
            Regex("^(?:previous|prev|last|back)\\s+(?:the\\s+)?(?:song|track|music)$").matches(lower) -> MediaControlAction.PREVIOUS
            lower in setOf("volume up", "turn volume up", "turn up volume", "turn up the volume", "increase volume", "louder") -> MediaControlAction.VOLUME_UP
            lower in setOf("volume down", "turn volume down", "turn down volume", "turn down the volume", "decrease volume", "lower volume", "quieter") -> MediaControlAction.VOLUME_DOWN
            lower in setOf("mute", "mute media", "mute audio", "mute sound", "mute volume") -> MediaControlAction.MUTE
            lower in setOf("unmute", "unmute media", "unmute audio", "unmute sound", "unmute volume") -> MediaControlAction.UNMUTE
            else -> null
        }
        return action?.let { DeterministicIntent.MediaControl(it) }
    }

    private fun parseAlarmCommand(input: String): DeterministicIntent.SetAlarm? {
        val trimmed = input.trim().trimEnd('.', '!', '?')
        val regex = Regex(
            "^(?:set\\s+(?:an\\s+)?alarm\\s+(?:for|at)|wake\\s+me\\s+up\\s+(?:at|for))\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?(?:\\s+(?:called|labeled|label|for)?\\s*(.+))?$",
            RegexOption.IGNORE_CASE
        )
        val m = regex.find(trimmed) ?: return null
        val rawHour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = (m.groupValues[2].toIntOrNull() ?: 0)
        if (minute !in 0..59) return null
        val amPm = m.groupValues[3].lowercase()
        val hour = normalizeHour(rawHour, amPm) ?: return null
        val label = m.groupValues[4].trim().takeIf { it.isNotEmpty() }
        return DeterministicIntent.SetAlarm(hour = hour, minute = minute, label = label)
    }

    private fun parseTimerCommand(input: String): DeterministicIntent.SetTimer? {
        val trimmed = input.trim().trimEnd('.', '!', '?')
        val p1 = Regex(
            "^(?:set|start)\\s+(?:a\\s+)?(?:(\\d+)\\s+(second|seconds|sec|secs|minute|minutes|min|mins|hour|hours|hr|hrs))\\s+(?:(.+?)\\s+)?timer(?:\\s+(?:for|called)\\s+(.+))?$",
            RegexOption.IGNORE_CASE
        )
        p1.find(trimmed)?.let { m ->
            val amount = m.groupValues[1].toIntOrNull() ?: return null
            val secs = unitToSeconds(amount, m.groupValues[2]) ?: return null
            val label = m.groupValues[3].ifBlank { m.groupValues[4] }.trim().takeIf { it.isNotEmpty() }
            return DeterministicIntent.SetTimer(secs, label)
        }

        val p2 = Regex(
            "^(?:set|start)?\\s*(?:a\\s+)?timer\\s+(?:for\\s+)?(\\d+)\\s+(second|seconds|sec|secs|minute|minutes|min|mins|hour|hours|hr|hrs)(?:\\s+(?:for|called|label)?\\s*(.+))?$",
            RegexOption.IGNORE_CASE
        )
        p2.find(trimmed)?.let { m ->
            val amount = m.groupValues[1].toIntOrNull() ?: return null
            val secs = unitToSeconds(amount, m.groupValues[2]) ?: return null
            val label = m.groupValues[3].trim().takeIf { it.isNotEmpty() }
            return DeterministicIntent.SetTimer(secs, label)
        }
        return null
    }

    private fun parseCalendarEvent(input: String): DeterministicIntent.CreateCalendarEvent? {
        val trimmed = input.trim().trimEnd('.', '!', '?')
        val regex = Regex(
            "^(?:add\\s+(.+?)\\s+to\\s+(?:my\\s+)?calendar|schedule\\s+(?:event\\s+)?(.+)|create\\s+(?:a\\s+)?calendar\\s+event\\s+(?:for\\s+)?(.+))$",
            RegexOption.IGNORE_CASE
        )
        val m = regex.find(trimmed) ?: return null
        var body = m.groupValues[1].ifEmpty { m.groupValues[2] }.ifEmpty { m.groupValues[3] }.trim()
        if (body.isEmpty()) return null

        var dayOffset = 0
        if (Regex("\\btomorrow\\b", RegexOption.IGNORE_CASE).containsMatchIn(body)) {
            dayOffset = 1
            body = body.replace(Regex("\\b(?:for\\s+|on\\s+)?tomorrow\\b", RegexOption.IGNORE_CASE), " ").trim()
        } else if (Regex("\\btoday\\b", RegexOption.IGNORE_CASE).containsMatchIn(body)) {
            body = body.replace(Regex("\\b(?:for\\s+|on\\s+)?today\\b", RegexOption.IGNORE_CASE), " ").trim()
        }

        var hour: Int? = null
        var minute: Int? = null
        val timeRegex = Regex("\\b(?:at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b|\\bat\\s+(\\d{1,2})(?::(\\d{2}))?\\b", RegexOption.IGNORE_CASE)
        timeRegex.find(body)?.let { tm ->
            val hRaw = (tm.groupValues[1].ifEmpty { tm.groupValues[4] }).toIntOrNull()
            val mRaw = (tm.groupValues[2].ifEmpty { tm.groupValues[5] }).toIntOrNull() ?: 0
            val amPm = tm.groupValues[3].lowercase()
            val normH = hRaw?.let { normalizeHour(it, amPm) }
            if (normH != null && mRaw in 0..59) {
                hour = normH
                minute = mRaw
                body = body.removeRange(tm.range).trim()
            }
        }

        val cleanTitle = body.replace(Regex("\\s{2,}"), " ").trim().ifEmpty { "Event" }
        return DeterministicIntent.CreateCalendarEvent(cleanTitle, dayOffset, hour, minute)
    }

    private fun parseNavigation(input: String): DeterministicIntent.NavigateTo? {
        val trimmed = input.trim().trimEnd('.', '!', '?')
        val regex = Regex(
            "^(?:navigate\\s+to|directions\\s+to|get\\s+directions\\s+to|take\\s+me\\s+to|route\\s+to)\\s+(.+)$|^find\\s+(.+?)\\s+near\\s+me$",
            RegexOption.IGNORE_CASE
        )
        val m = regex.find(trimmed) ?: return null
        val dest = m.groupValues[1].ifEmpty { m.groupValues[2] }.trim()
        if (dest.isEmpty()) return null
        return DeterministicIntent.NavigateTo(dest)
    }

    private fun parseDialCommand(input: String): DeterministicIntent.DialContactOrNumber? {
        val trimmed = input.trim().trimEnd('.', '!', '?')
        val regex = Regex("^(?:call|dial|phone)\\s+(.+)$", RegexOption.IGNORE_CASE)
        val m = regex.find(trimmed) ?: return null
        val target = m.groupValues[1].trim()
        val lowerTarget = target.lowercase()
        if (target.isEmpty() ||
            lowerTarget.startsWith("me ") ||
            lowerTarget == "me" ||
            lowerTarget.startsWith("it ") ||
            lowerTarget.startsWith("this ") ||
            lowerTarget.startsWith("a ") ||
            lowerTarget.contains("back later")
        ) {
            return null
        }
        return DeterministicIntent.DialContactOrNumber(target)
    }

    private fun parseMessageCommand(input: String): DeterministicIntent.ComposeMessage? {
        val trimmed = input.trim()
        val waRegex = Regex(
            "^(?:send\\s+(?:a\\s+)?whatsapp\\s+(?:message\\s+)?(?:to\\s+)?|whatsapp\\s+(?:to\\s+)?)(\\S+)(?:[:\\s]+(.+))?$",
            RegexOption.IGNORE_CASE
        )
        waRegex.find(trimmed)?.let { m ->
            val recipient = m.groupValues[1].trim().trimEnd(':', ',')
            val body = m.groupValues[2].trim()
            if (recipient.isNotEmpty() && recipient.lowercase() !in setOf("is", "are", "was", "web", "app")) {
                return DeterministicIntent.ComposeMessage(MessageChannel.WHATSAPP, recipient, body)
            }
        }

        val smsRegex = Regex(
            "^(?:send\\s+(?:an?\\s+)?(?:sms|text(?:\\s+message)?)\\s+(?:to\\s+)?|(?:text|sms)\\s+(?:to\\s+)?)(\\S+)(?:[:\\s]+(.+))?$",
            RegexOption.IGNORE_CASE
        )
        smsRegex.find(trimmed)?.let { m ->
            val recipient = m.groupValues[1].trim().trimEnd(':', ',')
            val body = m.groupValues[2].trim()
            val lowerRec = recipient.lowercase()
            if (recipient.isNotEmpty() && lowerRec !in setOf("summary", "file", "to", "that", "here", "is", "back")) {
                return DeterministicIntent.ComposeMessage(MessageChannel.SMS, recipient, body)
            }
        }
        return null
    }

    private fun normalizeHour(rawHour: Int, amPm: String): Int? {
        return when (amPm) {
            "am" -> if (rawHour in 1..12) rawHour % 12 else null
            "pm" -> if (rawHour in 1..12) (rawHour % 12) + 12 else null
            else -> if (rawHour in 0..23) rawHour else null
        }
    }

    private fun unitToSeconds(amount: Int, unit: String): Int? {
        if (amount <= 0) return null
        val u = unit.lowercase()
        val total = when {
            u.startsWith("s") -> amount
            u.startsWith("m") -> amount * 60
            u.startsWith("h") -> amount * 3600
            else -> return null
        }
        return total.coerceIn(1, 86_400)
    }
}
