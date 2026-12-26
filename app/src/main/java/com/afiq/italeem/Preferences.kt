@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// MARK: - App Preferences (matches iOS "Preferences" screen)

object AppPreferences {
    private const val KEY_AUTO_READ = "pref.alerts.autoRead"
    private const val KEY_DEDUPE = "pref.alerts.dedupe"
    private const val KEY_STACK = "pref.alerts.stack"
    private const val KEY_MUTED_COURSES = "pref.alerts.mutedCourses"

    var autoReadAlerts by mutableStateOf(true)
        private set
    var dedupeAlerts by mutableStateOf(true)
        private set
    var stackAlertThreads by mutableStateOf(true)
        private set
    var mutedCourses by mutableStateOf<Set<String>>(emptySet())
        private set

    private var loaded = false

    fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        autoReadAlerts = Prefs.plain.getBoolean(KEY_AUTO_READ, true)
        dedupeAlerts = Prefs.plain.getBoolean(KEY_DEDUPE, true)
        stackAlertThreads = Prefs.plain.getBoolean(KEY_STACK, true)
        mutedCourses = Prefs.plain.getStringSet(KEY_MUTED_COURSES, emptySet())?.toSet() ?: emptySet()
    }

    fun updateAutoRead(v: Boolean) {
        autoReadAlerts = v
        Prefs.plain.edit().putBoolean(KEY_AUTO_READ, v).apply()
    }

    fun updateDedupe(v: Boolean) {
        dedupeAlerts = v
        Prefs.plain.edit().putBoolean(KEY_DEDUPE, v).apply()
    }

    fun updateStack(v: Boolean) {
        stackAlertThreads = v
        Prefs.plain.edit().putBoolean(KEY_STACK, v).apply()
    }

    fun toggleMuteCourse(key: String) {
        val next = if (key in mutedCourses) mutedCourses - key else mutedCourses + key
        mutedCourses = next
        Prefs.plain.edit().putStringSet(KEY_MUTED_COURSES, next).apply()
    }
}

@Composable
fun PreferencesScreen(onBack: () -> Unit) {
    LaunchedEffect(Unit) { AppPreferences.loadIfNeeded() }

    DetailScaffold("Preferences", onBack) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            OtherSection("Alerts")
            Column(Modifier.fillMaxWidth().glowCard()) {
                PrefToggleRow(
                    title = "Mark alerts read on open",
                    subtitle = "Automatically clears unread badge when opening the Alerts tab",
                    checked = AppPreferences.autoReadAlerts,
                    showLine = true
                ) { AppPreferences.updateAutoRead(it) }

                PrefToggleRow(
                    title = "Filter duplicate alerts",
                    subtitle = "Groups repeated lecturer notifications into one item",
                    checked = AppPreferences.dedupeAlerts,
                    showLine = true
                ) { AppPreferences.updateDedupe(it) }

                PrefToggleRow(
                    title = "Stack same-thread alerts",
                    subtitle = "Stacks replies and reminders for the same announcement or activity",
                    checked = AppPreferences.stackAlertThreads,
                    showLine = false
                ) { AppPreferences.updateStack(it) }
            }

            if (AppPreferences.mutedCourses.isNotEmpty()) {
                OtherSection("Muted courses")
                Column(Modifier.fillMaxWidth().glowCard()) {
                    val muted = AppPreferences.mutedCourses.sorted()
                    muted.forEachIndexed { idx, name ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .then(if (idx < muted.lastIndex) Modifier.bottomLine() else Modifier)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            T(name, Theme.txt, 14, FontWeight.Medium, Modifier.weight(1f))
                            QuietButton("Unmute", Theme.accent) { AppPreferences.toggleMuteCourse(name) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrefToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    showLine: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (showLine) Modifier.bottomLine() else Modifier)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            T(title, Theme.txt, 15, FontWeight.SemiBold)
            T(subtitle, Theme.muted, 12)
        }
        IosToggle(checked, onChange)
    }
}
