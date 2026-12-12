package com.example.capability.action

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.view.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ActionExecutionResult(
    val succeeded: Boolean,
    val summary: String,
    val resolvedPackage: String? = null,
    val errorDetails: String? = null
)

data class DeviceTelemetryQuickRead(
    val timeText: String,
    val dateText: String,
    val dayText: String,
    val batteryPercent: Int?,
    val isCharging: Boolean,
    val networkSummary: String
)

/**
 * Executes Android intents and lightweight hardware utilities safely off the main thread
 * with strict timeouts and accurate verification (zero LLM load).
 */
class AndroidActionExecutor(private val context: Context) {

    @Suppress("unused")
    private val soleDeveloperProvenance = com.example.core.model.DeveloperProvenance.SOLE_DEVELOPER_SIGNATURE

    @Volatile
    private var torchEnabled: Boolean = false

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }

    private val knownAliases = mapOf(
        "youtube" to listOf("com.google.android.youtube", "com.vanced.android.youtube"),
        "chrome" to listOf("com.android.chrome"),
        "settings" to listOf("com.android.settings"),
        "gallery" to listOf("com.miui.gallery", "com.google.android.apps.photos", "com.android.gallery3d"),
        "photos" to listOf("com.google.android.apps.photos", "com.miui.gallery"),
        "camera" to listOf("com.android.camera", "com.google.android.GoogleCamera"),
        "calculator" to listOf("com.miui.calculator", "com.google.android.calculator", "com.android.calculator2"),
        "clock" to listOf("com.android.deskclock", "com.google.android.deskclock"),
        "calendar" to listOf("com.google.android.calendar", "com.android.calendar"),
        "whatsapp" to listOf("com.whatsapp"),
        "telegram" to listOf("org.telegram.messenger"),
        "play store" to listOf("com.android.vending"),
        "files" to listOf("com.google.android.apps.nbu.files", "com.mi.android.globalFileexplorer", "com.android.documentsui")
    )

    suspend fun launchApp(appQuery: String): ActionExecutionResult = withContext(Dispatchers.IO) {
        try {
            withTimeout(5_000L) {
                val pm = context.packageManager
                val normalized = appQuery.trim().lowercase()

                // 1. Check known package aliases first
                val aliasPackages = knownAliases[normalized].orEmpty()
                for (pkg in aliasPackages) {
                    val launchIntent = pm.getLaunchIntentForPackage(pkg)
                    if (launchIntent != null) {
                        return@withTimeout dispatchActivity(launchIntent, appQuery, pkg)
                    }
                }

                // 2. Discover launchable apps declared via <queries>
                val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolvedApps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(mainIntent, 0)
                }

                val exactMatch = resolvedApps.firstOrNull { info ->
                    val label = info.loadLabel(pm).toString().lowercase()
                    label == normalized
                }
                val partialMatch = exactMatch ?: resolvedApps.firstOrNull { info ->
                    val label = info.loadLabel(pm).toString().lowercase()
                    label.contains(normalized) || normalized.contains(label)
                }

                if (partialMatch != null) {
                    val pkg = partialMatch.activityInfo.packageName
                    val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_LAUNCHER)
                        setClassName(pkg, partialMatch.activityInfo.name)
                    }
                    val label = partialMatch.loadLabel(pm).toString()
                    return@withTimeout dispatchActivity(launchIntent, label, pkg)
                }

                ActionExecutionResult(
                    succeeded = false,
                    summary = "\"$appQuery\" is not installed on this device or has no launchable activity.",
                    errorDetails = "Package not found via PackageManager launcher query."
                )
            }
        } catch (e: Exception) {
            ActionExecutionResult(
                succeeded = false,
                summary = "Timed out or failed while trying to open \"$appQuery\": ${e.message}",
                errorDetails = e.javaClass.simpleName
            )
        }
    }

    suspend fun openYouTubeSearch(query: String): ActionExecutionResult = withContext(Dispatchers.IO) {
        try {
            withTimeout(5_000L) {
                val encoded = Uri.encode(query)
                val pm = context.packageManager
                val ytPkg = knownAliases["youtube"]?.firstOrNull { pm.getLaunchIntentForPackage(it) != null }
                val searchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                    if (ytPkg != null) setPackage(ytPkg)
                }
                dispatchActivity(searchIntent, "YouTube search for \"$query\"", ytPkg ?: "browser")
            }
        } catch (e: Exception) {
            ActionExecutionResult(
                succeeded = false,
                summary = "Failed to open YouTube search: ${e.message}",
                errorDetails = e.javaClass.simpleName
            )
        }
    }

    suspend fun openWebSearch(query: String): ActionExecutionResult = withContext(Dispatchers.IO) {
        try {
            withTimeout(5_000L) {
                val url = "https://duckduckgo.com/?q=${Uri.encode(query)}"
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                dispatchActivity(intent, "Web search for \"$query\"", "browser")
            }
        } catch (e: Exception) {
            ActionExecutionResult(
                succeeded = false,
                summary = "Failed to launch web search: ${e.message}",
                errorDetails = e.javaClass.simpleName
            )
        }
    }

    suspend fun openWebsite(url: String): ActionExecutionResult = withContext(Dispatchers.IO) {
        try {
            withTimeout(5_000L) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                dispatchActivity(intent, url, "browser")
            }
        } catch (e: Exception) {
            ActionExecutionResult(
                succeeded = false,
                summary = "Failed to open $url: ${e.message}",
                errorDetails = e.javaClass.simpleName
            )
        }
    }

    suspend fun openSettings(section: String?): ActionExecutionResult = withContext(Dispatchers.IO) {
        try {
            withTimeout(5_000L) {
                val action = when (section?.lowercase()) {
                    "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
                    "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                    "sound" -> Settings.ACTION_SOUND_SETTINGS
                    "display" -> Settings.ACTION_DISPLAY_SETTINGS
                    "battery" -> Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
                    "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
                    "app", "apps" -> Settings.ACTION_APPLICATION_SETTINGS
                    else -> Settings.ACTION_SETTINGS
                }
                val intent = Intent(action)
                val label = section?.let { "${it.replaceFirstChar(Char::uppercase)} Settings" } ?: "Settings"
                dispatchActivity(intent, label, "com.android.settings")
            }
        } catch (e: Exception) {
            ActionExecutionResult(
                succeeded = false,
                summary = "Could not open Settings: ${e.message}",
                errorDetails = e.javaClass.simpleName
            )
        }
    }

    suspend fun setAlarm(hour: Int, minute: Int, label: String?): ActionExecutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
            }
            val formattedTime = SimpleDateFormat("h:mm a", Locale.getDefault()).format(cal.time)
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
            val desc = buildString {
                append("alarm for $formattedTime")
                if (!label.isNullOrBlank()) append(" (\"$label\")")
            }
            dispatchActivity(intent, desc, "clock")
        }.getOrElse {
            ActionExecutionResult(false, "Could not set alarm: ${it.message}", errorDetails = it.javaClass.simpleName)
        }
    }

    suspend fun setTimer(durationSeconds: Int, label: String?): ActionExecutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
            val friendlyDuration = when {
                durationSeconds >= 3600 && durationSeconds % 3600 == 0 -> "${durationSeconds / 3600}h"
                durationSeconds >= 60 && durationSeconds % 60 == 0 -> "${durationSeconds / 60}m"
                durationSeconds >= 60 -> "${durationSeconds / 60}m ${durationSeconds % 60}s"
                else -> "${durationSeconds}s"
            }
            val desc = buildString {
                append("$friendlyDuration timer")
                if (!label.isNullOrBlank()) append(" (\"$label\")")
            }
            dispatchActivity(intent, desc, "clock")
        }.getOrElse {
            ActionExecutionResult(false, "Could not start timer: ${it.message}", errorDetails = it.javaClass.simpleName)
        }
    }

    suspend fun showAlarms(): ActionExecutionResult = withContext(Dispatchers.IO) {
        runCatching {
            dispatchActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), "Clock Alarms", "clock")
        }.getOrElse {
            ActionExecutionResult(false, "Could not open Alarms: ${it.message}", errorDetails = it.javaClass.simpleName)
        }
    }

    suspend fun toggleFlashlight(enable: Boolean?): ActionExecutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return@runCatching ActionExecutionResult(false, "Camera torch service is unavailable on this device.")

            var targetCamId: String? = null
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val lens = chars.get(CameraCharacteristics.LENS_FACING)
                if (hasFlash && lens == CameraCharacteristics.LENS_FACING_BACK) {
                    targetCamId = id
                    break
                } else if (hasFlash && targetCamId == null) {
                    targetCamId = id
                }
            }

            val camId = targetCamId
                ?: return@runCatching ActionExecutionResult(false, "No hardware flashlight was detected on this device.")

            val nextState = enable ?: !torchEnabled
            cm.setTorchMode(camId, nextState)
            torchEnabled = nextState
            ActionExecutionResult(
                succeeded = true,
                summary = if (nextState) "Flashlight turned ON." else "Flashlight turned OFF.",
                resolvedPackage = "system.camera.torch"
            )
        }.getOrElse { e ->
            ActionExecutionResult(
                succeeded = false,
                summary = "Unable to control flashlight on this device: ${e.message ?: e.javaClass.simpleName}",
                errorDetails = e.javaClass.simpleName
            )
        }
    }

    fun readQuickTelemetry(): DeviceTelemetryQuickRead {
        val now = Date()
        val timeText = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        val dateText = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(now)
        val dayText = SimpleDateFormat("EEEE", Locale.getDefault()).format(now)

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pctFromProp = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
        val pctFromIntent = batteryIntent?.let { bi ->
            val level = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) (level * 100) / scale else null
        }
        val statusInt = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = statusInt == BatteryManager.BATTERY_STATUS_CHARGING ||
            statusInt == BatteryManager.BATTERY_STATUS_FULL

        val networkSummary = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            when {
                caps == null -> "Offline (no active network)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Connected via Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Connected via Mobile Data"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Connected via Ethernet"
                else -> "Online"
            }
        }.getOrDefault("Network status unavailable")

        return DeviceTelemetryQuickRead(
            timeText = timeText,
            dateText = dateText,
            dayText = dayText,
            batteryPercent = pctFromProp ?: pctFromIntent,
            isCharging = isCharging,
            networkSummary = networkSummary
        )
    }

    fun formatDeviceStatus(kind: DeviceStatusKind): String {
        val t = readQuickTelemetry()
        val batteryText = t.batteryPercent?.let { pct ->
            if (t.isCharging) "$pct% (charging)" else "$pct%"
        } ?: "Unavailable"

        return when (kind) {
            DeviceStatusKind.TIME -> "It's ${t.timeText}."
            DeviceStatusKind.DATE -> "Today is ${t.dateText}."
            DeviceStatusKind.DAY_OF_WEEK -> "Today is ${t.dayText}."
            DeviceStatusKind.BATTERY -> "Battery is at $batteryText."
            DeviceStatusKind.NETWORK -> "${t.networkSummary}."
            DeviceStatusKind.FULL_STATUS -> buildString {
                append("Time: ${t.timeText}\n")
                append("Date: ${t.dateText}\n")
                append("Battery: $batteryText\n")
                append("Network: ${t.networkSummary}")
            }
        }
    }

    suspend fun controlMedia(action: MediaControlAction): ActionExecutionResult = withContext(Dispatchers.Main.immediate) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return@runCatching ActionExecutionResult(false, "Audio service unavailable.")

            when (action) {
                MediaControlAction.VOLUME_UP -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    ActionExecutionResult(true, "Media volume increased.", "system.audio")
                }
                MediaControlAction.VOLUME_DOWN -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    ActionExecutionResult(true, "Media volume decreased.", "system.audio")
                }
                MediaControlAction.MUTE -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    ActionExecutionResult(true, "Media volume muted.", "system.audio")
                }
                MediaControlAction.UNMUTE -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    ActionExecutionResult(true, "Media volume unmuted.", "system.audio")
                }
                MediaControlAction.PLAY_PAUSE,
                MediaControlAction.PLAY,
                MediaControlAction.PAUSE,
                MediaControlAction.NEXT,
                MediaControlAction.PREVIOUS -> {
                    val keyCode = when (action) {
                        MediaControlAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
                        MediaControlAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
                        MediaControlAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                        MediaControlAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                        else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    }
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
                    val label = when (action) {
                        MediaControlAction.PLAY -> "Resumed media playback."
                        MediaControlAction.PAUSE -> "Paused media playback."
                        MediaControlAction.NEXT -> "Skipped to next track."
                        MediaControlAction.PREVIOUS -> "Went to previous track."
                        else -> "Toggled media play/pause."
                    }
                    ActionExecutionResult(true, label, "system.audio.media")
                }
            }
        }.getOrElse {
            ActionExecutionResult(false, "Could not adjust media: ${it.message}", errorDetails = it.javaClass.simpleName)
        }
    }

    suspend fun createCalendarEvent(
        title: String,
        dayOffset: Int,
        hour: Int?,
        minute: Int?
    ): ActionExecutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val startCal = Calendar.getInstance().apply {
                if (dayOffset != 0) add(Calendar.DAY_OF_YEAR, dayOffset)
                if (hour != null) {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute ?: 0)
                    set(Calendar.SECOND, 0)
                } else {
                    add(Calendar.HOUR_OF_DAY, 1)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                }
            }
            val endMillis = startCal.timeInMillis + 60 * 60 * 1000L
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startCal.timeInMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
                if (hour == null) putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
            }
            dispatchActivity(intent, "calendar event \"$title\"", "calendar")
        }.getOrElse {
            ActionExecutionResult(false, "Could not open Calendar: ${it.message}", errorDetails = it.javaClass.simpleName)
        }
    }

    suspend fun dialNumberOrContact(target: String): ActionExecutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val digits = target.filter { it.isDigit() || it == '+' }
            val intent = if (digits.count { it.isDigit() } >= 3) {
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
            } else {
                Intent(Intent.ACTION_DIAL)
            }
            val label = if (digits.count { it.isDigit() } >= 3) {
                "dialer for $digits"
            } else {
                "Phone dialer to call $target"
            }
            dispatchActivity(intent, label, "dialer")
        }.getOrElse {
            ActionExecutionResult(false, "Could not open dialer: ${it.message}", errorDetails = it.javaClass.simpleName)
        }
    }

    suspend fun composeMessage(
        channel: MessageChannel,
        recipient: String,
        body: String
    ): ActionExecutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val digits = recipient.filter { it.isDigit() || it == '+' }
            when (channel) {
                MessageChannel.SMS -> {
                    val uri = if (digits.count { it.isDigit() } >= 3) {
                        Uri.parse("smsto:${Uri.encode(digits)}")
                    } else {
                        Uri.parse("smsto:")
                    }
                    val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                        if (body.isNotBlank()) putExtra("sms_body", body)
                    }
                    dispatchActivity(intent, "SMS draft for $recipient", "sms")
                }
                MessageChannel.WHATSAPP -> {
                    val pm = context.packageManager
                    val waInstalled = pm.getLaunchIntentForPackage("com.whatsapp") != null
                    if (digits.count { it.isDigit() } >= 7) {
                        val cleanDigits = digits.removePrefix("+")
                        val waUrl = "https://wa.me/$cleanDigits" +
                            if (body.isNotBlank()) "?text=${Uri.encode(body)}" else ""
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
                            if (waInstalled) setPackage("com.whatsapp")
                        }
                        dispatchActivity(intent, "WhatsApp chat with $recipient", "com.whatsapp")
                    } else if (waInstalled) {
                        val shareText = if (body.isNotBlank()) body else "Hi $recipient"
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                            setPackage("com.whatsapp")
                        }
                        dispatchActivity(intent, "WhatsApp draft for $recipient", "com.whatsapp")
                    } else {
                        ActionExecutionResult(false, "WhatsApp is not installed on this device.")
                    }
                }
            }
        }.getOrElse {
            ActionExecutionResult(false, "Could not open messaging app: ${it.message}", errorDetails = it.javaClass.simpleName)
        }
    }

    suspend fun openNavigation(destination: String): ActionExecutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val geoUri = Uri.parse("geo:0,0?q=${Uri.encode(destination)}")
            val intent = Intent(Intent.ACTION_VIEW, geoUri)
            dispatchActivity(intent, "directions to \"$destination\"", "maps")
        }.getOrElse {
            ActionExecutionResult(false, "Could not launch Maps navigation: ${it.message}", errorDetails = it.javaClass.simpleName)
        }
    }

    private suspend fun dispatchActivity(
        intent: Intent,
        friendlyTarget: String,
        packageLabel: String
    ): ActionExecutionResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val resolveInfo = context.packageManager.resolveActivity(intent, 0)
            ?: return ActionExecutionResult(
                succeeded = false,
                summary = "No app on this device can handle \"$friendlyTarget\".",
                errorDetails = "resolveActivity returned null"
            )

        return withContext(Dispatchers.Main.immediate) {
            try {
                context.startActivity(intent)
                ActionExecutionResult(
                    succeeded = true,
                    summary = "Opened $friendlyTarget.",
                    resolvedPackage = resolveInfo.activityInfo?.packageName ?: packageLabel
                )
            } catch (e: ActivityNotFoundException) {
                ActionExecutionResult(
                    succeeded = false,
                    summary = "Could not open $friendlyTarget—activity not found.",
                    errorDetails = e.message
                )
            } catch (e: SecurityException) {
                ActionExecutionResult(
                    succeeded = false,
                    summary = "Android denied permission to launch $friendlyTarget.",
                    errorDetails = e.message
                )
            }
        }
    }
}
