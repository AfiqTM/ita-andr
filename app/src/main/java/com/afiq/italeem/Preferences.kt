package com.afiq.italeem

import androidx.compose.foundation.clickable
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
    private const val KEY_PREFER_OLD_CARDS = "ui.preferOldCourseCards"
    private const val KEY_DARKER_WALLPAPER = "ui.darkerCourseCardWallpaper"
    private const val KEY_TITLE_STRENGTH = "ui.courseTitleStrength"
    private const val KEY_CODE_SIZE = "ui.courseCodeSize"

    var autoReadAlerts by mutableStateOf(true)
        private set
    var dedupeAlerts by mutableStateOf(false)
        private set
    var stackAlertThreads by mutableStateOf(false)
        private set
    var mutedCourses by mutableStateOf<Set<String>>(emptySet())
        private set
    var preferOldCourseCards by mutableStateOf(false)
        private set
    var darkerCourseCardWallpaper by mutableStateOf(false)
        private set
    var courseTitleStrength by mutableStateOf(1.0f)
        private set
    var courseCodeSize by mutableStateOf(22f)
        private set

    private var loaded = false

    fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        autoReadAlerts = Prefs.plain.getBoolean(KEY_AUTO_READ, true)
        dedupeAlerts = Prefs.plain.getBoolean(KEY_DEDUPE, false)
        stackAlertThreads = Prefs.plain.getBoolean(KEY_STACK, false)
        mutedCourses = Prefs.plain.getStringSet(KEY_MUTED_COURSES, emptySet())?.toSet() ?: emptySet()
        preferOldCourseCards = Prefs.plain.getBoolean(KEY_PREFER_OLD_CARDS, false)
        darkerCourseCardWallpaper = Prefs.plain.getBoolean(KEY_DARKER_WALLPAPER, false)
        courseTitleStrength = Prefs.plain.getFloat(KEY_TITLE_STRENGTH, 1.0f).coerceIn(0.05f, 1.0f)
        courseCodeSize = Prefs.plain.getFloat(KEY_CODE_SIZE, 22f).coerceIn(16f, 32f)
    }

    fun updatePreferOldCards(v: Boolean) {
        preferOldCourseCards = v
        Prefs.plain.edit().putBoolean(KEY_PREFER_OLD_CARDS, v).apply()
    }

    fun updateDarkerWallpaper(v: Boolean) {
        darkerCourseCardWallpaper = v
        Prefs.plain.edit().putBoolean(KEY_DARKER_WALLPAPER, v).apply()
    }

    fun updateTitleStrength(v: Float) {
        val c = v.coerceIn(0.05f, 1.0f)
        courseTitleStrength = c
        Prefs.plain.edit().putFloat(KEY_TITLE_STRENGTH, c).apply()
    }

    fun updateCodeSize(v: Float) {
        val c = v.coerceIn(16f, 32f)
        courseCodeSize = c
        Prefs.plain.edit().putFloat(KEY_CODE_SIZE, c).apply()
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
        val scroll = rememberScrollState()
        val fade = (scroll.value / 48f).coerceIn(0f, 1f)
        Column(
            Modifier.padding(pad).fillMaxSize().headerTopFade(20.dp, fade).verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            OtherSection("Courses Tab")
            Column(Modifier.fillMaxWidth().glowCard()) {
                PrefToggleRow(
                    title = "Prefer old course cards",
                    subtitle = "Use the original main page course card layout and titles.",
                    checked = AppPreferences.preferOldCourseCards,
                    showLine = ThemeStore.theme == AppTheme.DARK || !AppPreferences.preferOldCourseCards
                ) { AppPreferences.updatePreferOldCards(it) }

                if (ThemeStore.theme == AppTheme.DARK) {
                    PrefToggleRow(
                        title = "Darker course card wallpaper",
                        subtitle = "Use a darker version of the default course card covers.",
                        checked = AppPreferences.darkerCourseCardWallpaper,
                        showLine = !AppPreferences.preferOldCourseCards
                    ) { AppPreferences.updateDarkerWallpaper(it) }
                }

                if (!AppPreferences.preferOldCourseCards) {
                    Column(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val strengthPct = kotlin.math.round(AppPreferences.courseTitleStrength * 100).toInt()
                        val isStrengthDefault = strengthPct == 100
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                T("Title text opacity", Theme.txt, 15, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (isStrengthDefault) {
                                    T("$strengthPct% · Default", Theme.muted, 13)
                                } else {
                                    T("$strengthPct%", Theme.txt, 13, FontWeight.SemiBold)
                                    T(
                                        "Reset (100%)",
                                        Theme.accent,
                                        12,
                                        FontWeight.SemiBold,
                                        modifier = Modifier.clickable { AppPreferences.updateTitleStrength(1.0f) }
                                    )
                                }
                            }
                            androidx.compose.material3.Slider(
                                value = AppPreferences.courseTitleStrength,
                                onValueChange = { AppPreferences.updateTitleStrength(it) },
                                valueRange = 0.05f..1.0f,
                                colors = androidx.compose.material3.SliderDefaults.colors(
                                    thumbColor = Theme.accent,
                                    activeTrackColor = Theme.accent,
                                    inactiveTrackColor = Theme.line
                                )
                            )
                        }
                        val codeSizePt = kotlin.math.round(AppPreferences.courseCodeSize).toInt()
                        val isCodeSizeDefault = codeSizePt == 22
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                T("Course code size", Theme.txt, 15, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (isCodeSizeDefault) {
                                    T("$codeSizePt pt · Default", Theme.muted, 13)
                                } else {
                                    T("$codeSizePt pt", Theme.txt, 13, FontWeight.SemiBold)
                                    T(
                                        "Reset (22 pt)",
                                        Theme.accent,
                                        12,
                                        FontWeight.SemiBold,
                                        modifier = Modifier.clickable { AppPreferences.updateCodeSize(22f) }
                                    )
                                }
                            }
                            androidx.compose.material3.Slider(
                                value = AppPreferences.courseCodeSize,
                                onValueChange = { AppPreferences.updateCodeSize(it) },
                                valueRange = 16f..32f,
                                colors = androidx.compose.material3.SliderDefaults.colors(
                                    thumbColor = Theme.accent,
                                    activeTrackColor = Theme.accent,
                                    inactiveTrackColor = Theme.line
                                )
                            )
                        }
                    }
                }
            }

            if (!AppPreferences.preferOldCourseCards) {
                OtherSection("Preview")
                val sample = remember {
                    Course(id = 42, fullname = "SEM1 BICS 1306 Digital & Embedded Systems", shortname = "BICS 1306 SEM1")
                }
                CourseCard(sample)
            }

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
