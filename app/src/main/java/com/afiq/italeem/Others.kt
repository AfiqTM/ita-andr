@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

private fun hex(v: Long) = Color(0xFF000000L or v)

// MARK: - Others tab

@Composable
fun OthersScreen(go: Go) {
    val app = LocalApp.current
    var offline by remember { mutableStateOf(OfflineCache.enabled) }
    Column(Modifier.fillMaxSize()) {
        TabTitle("Others")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // who is signed in
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                app.site?.userpictureurl?.takeIf { it.isNotEmpty() }?.let {
                    AsyncImage(MoodleAPI.fileURL(it), null, Modifier.size(56.dp).clip(CircleShape).background(Theme.surface2),
                        contentScale = ContentScale.Crop)
                }
                Column {
                    T(app.site?.fullname ?: "", Theme.txt, 17, FontWeight.SemiBold)
                    T(app.site?.sitename ?: "iTa'leem", Theme.muted, 12)
                }
            }

            Column(Modifier.fillMaxWidth().glowCard()) {
                OtherRow(Icons.Filled.Checklist, "To-Do List", "Tasks, extra classes and revision by subject") { go(TodoRoute) }
                OtherRow(Icons.Filled.Calculate, "Final Exam Calculator", "Marks needed in the final exam") { go(CalcRoute) }
                OtherRow(Icons.Filled.Palette, "Themes", ThemeStore.theme.title) { go(ThemesRoute) }
                Row(Modifier.fillMaxWidth().bottomLine().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.Filled.CloudOff, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        T("Offline support", Theme.txt, 15, FontWeight.SemiBold)
                        T("Course lists, contents, grades and alerts open with no internet", Theme.muted, 12)
                    }
                    Switch(offline, { offline = it; OfflineCache.enabled = it; if (!it) OfflineCache.clear() },
                        colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent, checkedThumbColor = Theme.onAccent,
                            uncheckedTrackColor = Theme.surface2, uncheckedThumbColor = Theme.muted))
                }
                OfflineFilesSection(offline)
            }

            QuietButton("Sign out", Tone.red.copy(alpha = 0.85f), modifier = Modifier.fillMaxWidth()) { app.signOut() }
        }
    }
}

@Composable
private fun OtherRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).bottomLine().padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            T(title, Theme.txt, 15, FontWeight.SemiBold)
            T(subtitle, Theme.muted, 12)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted)
    }
}

@Composable
fun CalcScreen(onBack: () -> Unit) {
    DetailScaffold("Final Exam Calculator", onBack) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
            FinalExamCalculator()
        }
    }
}

// MARK: - Themes

@Composable
fun ThemesScreen(onBack: () -> Unit) {
    DetailScaffold("Themes", onBack) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            T("Pick the look of the app. The change applies straight away and is remembered.", Theme.muted, 13)
            var iconFollows by remember { mutableStateOf(AppIcons.followsTheme) }
            Row(Modifier.fillMaxWidth().glowCard().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f)) {
                    T("Change app icon with theme", Theme.txt, 15, FontWeight.SemiBold)
                    T("The home-screen icon matches the theme. Some launchers take a few seconds to update.", Theme.muted, 12)
                }
                Switch(iconFollows, {
                    iconFollows = it; AppIcons.followsTheme = it; AppIcons.apply(Prefs.appContext, ThemeStore.theme)
                }, colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent, checkedThumbColor = Theme.onAccent,
                    uncheckedTrackColor = Theme.surface2, uncheckedThumbColor = Theme.muted))
            }
            for (t in AppTheme.values()) ThemeCard(t, t == ThemeStore.theme) { ThemeStore.select(t) }
        }
    }
}

@Composable
private fun ThemeCard(t: AppTheme, selected: Boolean, onPick: () -> Unit) {
    val p = t.palette
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Theme.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) Theme.accent else Theme.line, shape)
            .clickable(onClick = onPick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(t.title, Theme.txt, 17, FontWeight.SemiBold, Modifier.weight(1f))
            if (selected) Icon(Icons.Filled.CheckCircle, "Selected", tint = Theme.accent)
        }
        // little preview of the theme's own colours
        Box(Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(10.dp)).background(hex(p.bg))
            .border(1.dp, hex(p.line), RoundedCornerShape(10.dp)).padding(10.dp)) {
            Column(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(hex(p.surface))
                .border(1.dp, hex(p.line), RoundedCornerShape(8.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(when (t) {
                    AppTheme.TERMINAL -> "> italeem_"
                    AppTheme.RETRO -> "ITA'LEEM  1UP"
                    AppTheme.RED_DEAD -> "WANTED"
                    else -> "My courses"
                }, color = hex(p.txt), fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = if (t.mono) androidx.compose.ui.text.font.FontFamily.Monospace else null)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(width = 46.dp, height = 12.dp).clip(CircleShape).background(hex(p.accent)))
                    Box(Modifier.size(width = 30.dp, height = 12.dp).clip(CircleShape).background(hex(p.muted)))
                    Box(Modifier.size(12.dp).clip(CircleShape).background(hex(p.green)))
                    Box(Modifier.size(12.dp).clip(CircleShape).background(hex(p.red)))
                }
            }
        }
        T(t.detail, Theme.muted, 13)
    }
}
