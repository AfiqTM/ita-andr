package com.afiq.italeem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.text.format.Formatter
import java.io.File
import java.security.MessageDigest

/**
 * Offline support (simplified port): the last good answer of the read-only Moodle calls is saved on the phone and is
 * used when the site can't be reached. Course lists, course contents, grades, forums, notifications and
 * assignment info open with no internet.
 */
object OfflineCache {
    /** True while saved data is being shown instead of live data (drives the "Offline" pill) */
    var showing by mutableStateOf(false)

    var enabled: Boolean
        get() = Prefs.plain.getBoolean("offline.enabled", true)
        set(v) { Prefs.plain.edit().putBoolean("offline.enabled", v).apply() }

    private val prefixes = listOf(
        "core_course_get_", "core_enrol_get_", "gradereport_", "mod_forum_get_",
        "message_popup_get_popup_notifications", "mod_assign_get_", "core_user_get_"
    )

    private fun cacheable(fn: String) = enabled && prefixes.any { fn.startsWith(it) }

    private fun file(fn: String, params: Map<String, Any?>): File {
        val dir = File(Prefs.appContext.filesDir, "offline").apply { mkdirs() }
        val d = MessageDigest.getInstance("SHA-1").digest((fn + params.toString()).toByteArray())
        return File(dir, d.joinToString("") { "%02x".format(it) })
    }

    fun store(fn: String, params: Map<String, Any?>, text: String) {
        if (!cacheable(fn)) return
        tryOrNull { file(fn, params).writeText(text) }
    }

    fun fallback(fn: String, params: Map<String, Any?>): String? {
        if (!cacheable(fn)) return null
        return tryOrNull { file(fn, params).takeIf { it.exists() }?.readText() }
    }

    /** Space used by the saved data ("944 KB"), empty when nothing is saved */
    fun sizeText(): String {
        val b = tryOrNull {
            File(Prefs.appContext.filesDir, "offline").walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } ?: 0L
        return if (b <= 0) "" else Formatter.formatShortFileSize(Prefs.appContext, b)
    }

    fun clear() {
        tryOrNull { File(Prefs.appContext.filesDir, "offline").deleteRecursively() }
        showing = false
    }
}

@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    if (!OfflineCache.showing) return
    Box(modifier.fillMaxWidth().padding(top = 4.dp), Alignment.Center) {
        T("Offline \u00B7 showing saved data", Theme.onAccent, 12, FontWeight.SemiBold,
            Modifier.clip(CircleShape).background(Theme.accent).padding(horizontal = 12.dp, vertical = 4.dp))
    }
}
