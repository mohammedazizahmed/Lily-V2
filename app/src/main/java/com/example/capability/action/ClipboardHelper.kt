package com.example.capability.action

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri

object ClipboardHelper {

    fun readCleanedClipboardText(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val raw = clip.getItemAt(0).coerceToText(context)?.toString()?.trim() ?: return null
        if (raw.isEmpty()) return null
        return stripUrlTrackers(raw)
    }

    fun stripUrlTrackers(text: String): String {
        val trackingParams = setOf(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "fbclid", "gclid", "si", "igsh", "ref_src"
        )
        val urlRegex = Regex("https?://\\S+")
        return urlRegex.replace(text) { match ->
            runCatching {
                val uri = Uri.parse(match.value)
                val kept = uri.queryParameterNames.filterNot { it in trackingParams }
                val builder = uri.buildUpon().clearQuery()
                for (k in kept) {
                    uri.getQueryParameters(k).forEach { v -> builder.appendQueryParameter(k, v) }
                }
                builder.build().toString()
            }.getOrDefault(match.value)
        }
    }
}
