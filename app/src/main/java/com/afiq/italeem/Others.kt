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
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import coil.compose.AsyncImage

private fun hex(v: Long) = Color(0xFF000000L or v)

// MARK: - Others tab (same list as the iOS app)

@Composable
fun OthersScreen(go: Go) {
    val app = LocalApp.current
    var offline by remember { mutableStateOf(OfflineCache.enabled) }
    var size by remember { mutableStateOf("") }
    LaunchedEffect(offline) { size = if (offline) withContext(Dispatchers.IO) { OfflineCache.sizeText() } else "" }
    val pending = TodoStore.visible().count { it.completedAt == null }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp), Alignment.Center) { ScreenTitle("Others") }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 16.dp + LocalTabBarInset.current),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.fillMaxWidth().glowCard()) {
                OtherRow(Icons.Outlined.AccountCircle, "My Profile", app.site?.fullname ?: "Your details") {
                    go(UserProfileRoute(app.site?.userid ?: 0, 0, app.site?.fullname ?: "My Profile", app.site?.userpictureurl))
                }
                OtherRow(Icons.Outlined.Checklist, "To-Do List", if (pending == 0) "Nothing to do" else "$pending to do", badge = pending) { go(TodoRoute) }
                OtherRow(Icons.Outlined.Calculate, "Final Exam Calculator", "Marks needed in the final exam") { go(CalcRoute) }
                OtherRow(Icons.Outlined.Storage, "My Drive", DriveAuth.email ?: "Browse your Google Drive") { go(DriveRoute) }
                OtherRow(Icons.Outlined.Palette, "Themes", ThemeStore.theme.title) { go(ThemesRoute) }
                OtherRow(Icons.Outlined.CloudDownload, "Offline support",
                    if (!offline) "Off \u00B7 nothing is saved"
                    else "Opens saved data with no internet" + (if (size.isEmpty()) "" else " \u00B7 $size"),
                    middle = {
                        Switch(offline, {
                            offline = it; OfflineCache.enabled = it
                            if (!it) {
                                OfflineCache.clear()   // downloaded course files are separate and stay
                                SyncScheduler.cancelData(Prefs.appContext)
                            } else {
                                // switched on: download everything now, then about every 12 hours
                                SyncScheduler.scheduleData(Prefs.appContext)
                                val uid = app.site?.userid ?: 0
                                OfflineCache.appScope.launch { tryOrNull { OfflinePrefetch.run(uid, force = true) } }
                            }
                        }, colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent, checkedThumbColor = Theme.onAccent,
                            uncheckedTrackColor = Theme.surface2, uncheckedThumbColor = Theme.muted))
                    }) { go(OfflineRoute) }
                SyncStatusRow()
            }

            QuietButton("Sign out", Tone.red.copy(alpha = 0.85f), modifier = Modifier.fillMaxWidth()) { app.signOut() }
        }
    }
}

/** One row of the Others list: icon, title + subtitle, optional count badge, optional control, chevron. */
@Composable
private fun OtherRow(
    icon: ImageVector, title: String, subtitle: String, badge: Int = 0,
    middle: (@Composable () -> Unit)? = null, onClick: () -> Unit
) {
    Row(Modifier.fillMaxWidth().bottomLine().padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, null, tint = Theme.accent, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                T(title, Theme.txt, 17, FontWeight.SemiBold)
                T(subtitle, Theme.muted, 13, maxLines = 2)
            }
            if (badge > 0 && middle == null) Text(badge.toString(), color = Theme.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(Theme.accent).padding(horizontal = 10.dp, vertical = 3.dp))
        }
        middle?.invoke()
        IconButton(onClick) { Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted) }
    }
}

/** "Sync with website" row: status line + Sync now / Connect (Google Drive, shared with the iOS app and the userscript) */
@Composable
private fun SyncStatusRow() {
    val st = DriveSync.state
    val text = when {
        !DriveAuth.signedIn -> "Connect Google Drive to sync with the website"
        st is SyncState.Idle -> "Not synced yet"
        st is SyncState.Syncing -> "Syncing\u2026"
        st is SyncState.Ok -> "Synced " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(st.at))
        st is SyncState.NeedsSignIn -> "Connect Google Drive to sync with the website"
        st is SyncState.Failed -> st.message
        else -> ""
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(Icons.Outlined.Sync, null, tint = Theme.accent, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            T("Sync with website", Theme.txt, 17, FontWeight.SemiBold)
            T(text, Theme.muted, 13, maxLines = 2)
        }
        when {
            !DriveAuth.signedIn || st is SyncState.NeedsSignIn ->
                T("Connect", Theme.accent, 16, FontWeight.SemiBold, Modifier.clickable { DriveAuth.signIn() }.padding(4.dp))
            st is SyncState.Syncing ->
                CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            else ->
                T("Sync now", Theme.accent, 16, FontWeight.SemiBold, Modifier.clickable { DriveSync.syncNow(force = true) }.padding(4.dp))
        }
    }
}

/** Offline support > download now, mobile data, connection status, then the course file options */
@Composable
fun OfflineSupportScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val on = remember { OfflineCache.enabled }
    var mobile by remember { mutableStateOf(OfflineCache.mobileData) }
    val active = OfflinePrefetch.active
    val online = OfflineNet.onlineState
    val last = OfflineCache.lastDownload
    val lastText = if (last <= 0) "Last download: never"
        else "Last download: " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date(last))
    val blocked = online && !OfflinePrefetch.canDownload
    val quality = when (OfflineQuality.quality) {
        ConnectionQuality.GOOD -> "Good"
        ConnectionQuality.SLOW -> "Slow \u00B7 saved data is shown first"
        ConnectionQuality.UNSTABLE -> "Unstable \u00B7 saved data is shown first"
    }

    fun downloadNow() {
        val uid = app.site?.userid ?: return
        if (active) return
        OfflineCache.appScope.launch { tryOrNull { OfflinePrefetch.run(uid, force = true) } }
    }

    DetailScaffold("Offline support", onBack) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Column(Modifier.fillMaxWidth().glowCard()) {
                if (on) {
                    // Download now: everything the app can show offline (courses, assignments, quizzes, forums, grades ...)
                    Row(Modifier.fillMaxWidth().bottomLine().clickable(enabled = !active && online) { downloadNow() }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Filled.Download, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
                        Column(Modifier.weight(1f)) {
                            T("Download now", Theme.txt, 15, FontWeight.SemiBold)
                            T(when {
                                active -> "Downloading\u2026 " + OfflinePrefetch.progress
                                !online -> "No internet \u00B7 $lastText"
                                blocked -> "Waiting for Wi-Fi \u00B7 $lastText"
                                else -> lastText
                            }, Theme.muted, 12, maxLines = 2)
                        }
                        if (active) CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    }
                    SwitchRow(Icons.Filled.Wifi, "Download on mobile data",
                        if (mobile) "Saved data also updates on mobile data" else "Off \u00B7 background downloads wait for Wi-Fi", mobile) {
                        mobile = it; OfflineCache.mobileData = it
                        SyncScheduler.scheduleData(Prefs.appContext)
                        if (it) downloadNow()   // allowed again: catch up now
                    }
                    Row(Modifier.fillMaxWidth().bottomLine().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Filled.SignalCellularAlt, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
                        Column(Modifier.weight(1f)) {
                            T("Connection", Theme.txt, 15, FontWeight.SemiBold)
                            T(if (!online) "Offline \u00B7 showing saved data" else quality, Theme.muted, 12, maxLines = 2)
                        }
                    }
                } else {
                    T("Offline support is off. Switch it on in Others to save data for use with no internet.",
                        Theme.muted, 13, modifier = Modifier.padding(14.dp))
                }
                OfflineFilesSection(on)
            }
        }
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

/** The theme's name in that theme's own lettering, whatever theme is active right now (iOS ThemeCard.nameFont) */
@Composable
private fun ThemeName(t: AppTheme, modifier: Modifier) {
    when (t) {
        AppTheme.TERMINAL -> Text(t.title, color = Theme.txt, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, modifier = modifier)
        AppTheme.RETRO -> Text(t.title, color = Theme.txt, fontFamily = PixelFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = modifier)
        AppTheme.RED_DEAD -> Text(t.title, color = Theme.txt, fontFamily = RocksFamily, fontSize = (22 * 1.1f).sp, letterSpacing = 0.9.sp, modifier = modifier)
        else -> Text(t.title, color = Theme.txt, fontFamily = SfDisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, modifier = modifier)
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
            ThemeName(t, Modifier.weight(1f))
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
                    fontFamily = headingFamily(t))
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
