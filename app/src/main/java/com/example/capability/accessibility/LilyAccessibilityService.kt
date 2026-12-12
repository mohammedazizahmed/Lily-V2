package com.example.capability.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

data class ScreenSnapshot(
    val packageName: String,
    val capturedAt: Long,
    val extractedTextLines: List<String>
)

/**
 * Optional user-enabled AccessibilityService for screen-context awareness.
 * App launching never depends on this service. Screen contents stay local in memory
 * and are only read when the user explicitly triggers a screen-context request.
 */
class LilyAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true
        instanceRef.set(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Passive by default: do not capture or store screen contents on every event.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _isConnected.value = false
        instanceRef.compareAndSet(this, null)
        super.onDestroy()
    }

    fun captureVisibleTextOnDemand(): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val lines = mutableListOf<String>()
        collectText(root, lines, maxLines = 40)
        return ScreenSnapshot(
            packageName = root.packageName?.toString() ?: "unknown",
            capturedAt = System.currentTimeMillis(),
            extractedTextLines = lines
        )
    }

    private fun collectText(node: AccessibilityNodeInfo?, out: MutableList<String>, maxLines: Int) {
        if (node == null || out.size >= maxLines) return
        val text = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()
        if (!text.isNullOrEmpty() && text !in out) {
            out.add(text)
        } else if (!desc.isNullOrEmpty() && desc !in out) {
            out.add(desc)
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxLines) break
            collectText(node.getChild(i), out, maxLines)
        }
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
        private val instanceRef = AtomicReference<LilyAccessibilityService?>(null)

        fun readCurrentScreenOnDemand(): ScreenSnapshot? {
            return instanceRef.get()?.captureVisibleTextOnDemand()
        }

        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
