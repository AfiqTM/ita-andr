@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Tune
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
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded() }
    var offline by remember { mutableStateOf(OfflineCache.enabled) }
    var size by remember { mutableStateOf("") }
    LaunchedEffect(offline) { size = if (offline) withContext(Dispatchers.IO) { OfflineCache.sizeText() } else "" }
    val pending = TodoStore.visible().count { it.completedAt == null }

    val scroll = rememberScrollState()
    val fade = (scroll.value / 48f).coerceIn(0f, 1f)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), Alignment.CenterStart) { ScreenTitle("Others") }
        Column(Modifier.fillMaxSize().headerTopFade(20.dp, fade).verticalScroll(scroll).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalTabBarInset.current),
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OtherSection("Account")
                Column(Modifier.fillMaxWidth().glowCard()) {
                    OtherRow({ OtherIcon(Icons.Outlined.AccountCircle) }, "My Profile", shortName(app.site?.fullname ?: ""), line = false) {
                        go(UserProfileRoute(app.site?.userid ?: 0, 0, app.site?.fullname ?: "My Profile", app.site?.userpictureurl))
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OtherSection("Academic Tools")
                Column(Modifier.fillMaxWidth().glowCard()) {
                    OtherRow({ TodoBookGlyph() }, "To-Do List", if (pending == 0) "Nothing to do" else "$pending to do", badge = pending) { go(TodoRoute) }
                    OtherRow({ OtherIcon(Icons.Outlined.CalendarMonth) }, "Class Timetable",
                        IMaluumStore.defaultSchedule?.current?.label ?: "From your iMa'luum account") { go(IMaluumTimetableRoute) }
                    OtherRow({ FxGlyph() }, "Final Exam Calculator", "Marks needed in the final exam") { go(CalcRoute) }
                    OtherRow({ DriveGlyph() }, "My Drive", DriveAuth.email ?: "Browse your Google Drive") { go(DriveRoute) }
                    OtherRow({ OtherIcon(Icons.Outlined.CheckCircle) }, "Auto Attendance", AutoAttendanceSummary.subtitle()) { go(AutoAttendanceRoute) }
                    OtherRow({ OtherIcon(Icons.Outlined.EventAvailable) }, "Study Plan Tracker", StudyPlanSummary.subtitle()) { go(StudyPlanRoute) }
                    OtherRow({ OtherIcon(Icons.Outlined.LibraryBooks) }, "Semester Resources", "Academic calendar, weekly calendar, CS study plan", line = false) { go(SemesterResourcesRoute) }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OtherSection("App Preferences")
                Column(Modifier.fillMaxWidth().glowCard()) {
                    LaunchedEffect(Unit) { IIUMLoginStore.loadIfNeeded() }
                    val iiumSub = when {
                        IIUMLoginStore.italeemEnabled && IMaluumStore.isLinked -> "iTa'leem & iMa'luum linked"
                        IMaluumStore.isLinked -> "iMa'luum linked · ${IMaluumStore.linkedMatric}"
                        IIUMLoginStore.italeemEnabled -> "iTa'leem saved · ${IIUMLoginStore.italeemMatric}"
                        else -> "iTa'leem auto sign-in & iMa'luum widgets"
                    }
                    OtherRow({ OtherIcon(Icons.Outlined.Link) }, "Link IIUM Accounts", iiumSub) { go(IMaluumLinkRoute) }
                    OtherRow({ OtherIcon(Icons.Outlined.Palette) }, "Themes", ThemeStore.theme.title) { go(ThemesRoute) }
                    OtherRow({ OtherIcon(Icons.Outlined.Tune) }, "Preferences", "Alerts & reading options") { go(PreferencesRoute) }
                    OtherRow({ OtherIcon(Icons.Outlined.CloudDownload) }, "Offline support",
                        if (!offline) "Off \u00B7 nothing is saved"
                        else "Opens saved data with no internet" + (if (size.isEmpty()) "" else " \u00B7 $size"),
                        middle = {
                            IosToggle(offline) {
                                offline = it; OfflineCache.enabled = it
                                if (!it) {
                                    OfflineCache.clear()   // downloaded course files are separate and stay
                                    SyncScheduler.cancelData(Prefs.appContext)
                                } else {
                                    // switched on: download everything now, then about every 3 days
                                    SyncScheduler.scheduleData(Prefs.appContext)
                                    val uid = app.site?.userid ?: 0
                                    OfflineCache.appScope.launch { tryOrNull { OfflinePrefetch.run(uid, force = true) } }
                                }
                            }
                        }) { go(OfflineRoute) }
                    run {
                        val updCtx = androidx.compose.ui.platform.LocalContext.current
                        val updScope = rememberCoroutineScope()
                        val rel = AppUpdater.available
                        val localVer = remember { AppUpdater.currentVersion(updCtx) }
                        val updSub = when {
                            AppUpdater.checking -> "Checking GitHub Releases\u2026"
                            rel != null -> "Update available \u00B7 ${rel.tag}"
                            AppUpdater.upToDateMessage != null -> AppUpdater.upToDateMessage!!
                            else -> "v$localVer"
                        }
                        OtherRow(
                            icon = { OtherIcon(Icons.Outlined.SystemUpdate) },
                            title = "Check for updates",
                            subtitle = updSub,
                            middle = {
                                if (rel != null) CountBadge(1)
                            }
                        ) {
                            if (rel != null) AppUpdater.openDialog()
                            else updScope.launch { AppUpdater.check(updCtx, manual = true) }
                        }
                    }
                    SyncStatusRow()
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .glowCard(14.dp)
                    .clickable { app.signOut() }
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                T("Sign out", Tone.red.copy(alpha = 0.85f), 15, FontWeight.SemiBold)
            }
        }
    }
}

/** Small uppercase heading above a group of rows */
@Composable
internal fun OtherSection(title: String) {
    T(title.uppercase(), Theme.muted, 13, FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 4.dp))
}

/** "AFIQ TAUFIQ BIN MUHAMMAD 2412345" -> "Afiq Taufiq bin Muhammad 2412345" */
private fun shortName(full: String): String {
    val words = full.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return "Your details"
    val particles = setOf("bin", "binti", "bt", "bte", "b", "a/l", "a/p")
    return words.joinToString(" ") { w ->
        val l = w.lowercase()
        if (w.all { it.isDigit() }) w else if (l in particles) l else l.replaceFirstChar { it.uppercase() }
    }
}

/** One row of the Others list (iOS layout): icon, title + subtitle, optional count badge / control, thin chevron. The whole row is tappable. */
@Composable
private fun OtherRow(
    icon: @Composable () -> Unit, title: String, subtitle: String, badge: Int = 0,
    middle: (@Composable () -> Unit)? = null, line: Boolean = true, onClick: () -> Unit
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).let { if (line) it.bottomLine() else it }.padding(start = 16.dp, end = 14.dp, top = 13.5.dp, bottom = 13.5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(24.dp), Alignment.Center) { icon() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            T(title, Theme.txt, 15, FontWeight.SemiBold)
            T(subtitle, Theme.muted, 12, maxLines = 2)
        }
        if (badge > 0 && middle == null) Box(Modifier.defaultMinSize(minWidth = 24.dp, minHeight = 22.dp).clip(CircleShape).background(Theme.accent).padding(horizontal = 7.dp),
            Alignment.Center) {
            Text(badge.toString(), color = Theme.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        middle?.invoke()
        ThinChevron()
    }
}

@Composable
private fun OtherIcon(icon: ImageVector) = Icon(icon, null, tint = Theme.accent, modifier = Modifier.size(22.dp))

/** Custom book-with-checklist icon matching iOS TodoBookIcon. */
@Composable
private fun TodoBookGlyph() {
    val col = Theme.accent
    Canvas(Modifier.size(22.dp)) {
        val k = size.width / 24f
        val sw = 1.6f * k
        drawRoundRect(col, Offset(4f * k, 2.5f * k), Size(16f * k, 19f * k), CornerRadius(2f * k), style = Stroke(sw))
        drawLine(col, Offset(7.5f * k, 2.5f * k), Offset(7.5f * k, 21.5f * k), sw)
        for (y in listOf(8f, 12.5f, 17f)) {
            val tick = Path().apply {
                moveTo(9.4f * k, y * k)
                lineTo(10.6f * k, (y + 1.2f) * k)
                lineTo(12.4f * k, (y - 1.3f) * k)
            }
            drawPath(tick, col, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(col, Offset(14f * k, y * k), Offset(17.6f * k, y * k), sw, cap = StrokeCap.Round)
        }
    }
}

/** The iOS "ƒ(x)" symbol used by the Final Exam Calculator row */
@Composable
private fun FxGlyph() {
    Text(buildAnnotatedString {
        withStyle(SpanStyle(fontStyle = FontStyle.Italic, fontFamily = FontFamily.Serif)) { append("\u0192") }
        append("(x)")
    }, color = Theme.accent, fontSize = 15.sp, maxLines = 1, softWrap = false, modifier = Modifier.wrapContentSize(unbounded = true))
}

/** Flat external drive (iOS "externaldrive"): lid, body, a line and a dot */
@Composable
private fun DriveGlyph() {
    val col = Theme.accent
    Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24f
        val st = Stroke(1.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val lid = Path().apply {
            moveTo(3.2f * u, 12.5f * u); lineTo(5.6f * u, 5.8f * u); quadraticBezierTo(6f * u, 4.8f * u, 7.2f * u, 4.8f * u)
            lineTo(16.8f * u, 4.8f * u); quadraticBezierTo(18f * u, 4.8f * u, 18.4f * u, 5.8f * u); lineTo(20.8f * u, 12.5f * u)
        }
        drawPath(lid, col, style = st)
        drawRoundRect(col, Offset(2.4f * u, 12.5f * u), Size(19.2f * u, 7.2f * u), CornerRadius(3f * u), style = st)
        drawCircle(col, 0.9f * u, Offset(17.2f * u, 16.1f * u))
        drawLine(col, Offset(6f * u, 16.1f * u), Offset(11f * u, 16.1f * u), 1.6f * u, StrokeCap.Round)
    }
}

/** Small thin chevron at the far right of a row (the old 48dp icon button pushed it far from the card edge) */
@Composable
fun ThinChevron() {
    val col = Theme.muted
    Canvas(Modifier.size(width = 7.dp, height = 12.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.15f, size.height * 0.05f); lineTo(size.width * 0.85f, size.height * 0.5f); lineTo(size.width * 0.15f, size.height * 0.95f)
        }
        drawPath(p, col, style = Stroke(1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** iOS-style switch: wide track in the accent colour, white pill thumb (the thumb stays white when on) */
@Composable
fun IosToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val trackW = 63.dp; val thumbW = 37.dp
    val x by animateDpAsState(if (checked) trackW - thumbW - 2.dp else 2.dp, spring(dampingRatio = 0.8f, stiffness = 500f), label = "toggle")
    Box(Modifier.size(trackW, 28.dp).clip(CircleShape).background(if (checked) Theme.accent else Theme.surface2)
        .toggleable(checked, remember { MutableInteractionSource() }, null, role = Role.Switch, onValueChange = onChange)) {
        Box(Modifier.offset(x = x).align(Alignment.CenterStart).size(thumbW, 24.dp).clip(CircleShape).background(Color.White))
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
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 11.dp, top = 13.5.dp, bottom = 13.5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(24.dp), Alignment.Center) { OtherIcon(Icons.Outlined.Sync) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            T("Sync with website", Theme.txt, 15, FontWeight.SemiBold)
            T(text, Theme.muted, 12, maxLines = 2)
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
                IosToggle(iconFollows) {
                    iconFollows = it; AppIcons.followsTheme = it; AppIcons.apply(Prefs.appContext, ThemeStore.theme)
                }
            }
            // Combined Default card with Dark / Light switch (matching iOS ThemeFamily)
            DefaultThemeCard()
            for (t in listOf(AppTheme.TERMINAL)) {
                ThemeCard(t, t == ThemeStore.theme) { ThemeStore.select(t) }
            }
        }
    }
}

@Composable
private fun DefaultThemeCard() {
    val current = ThemeStore.theme
    val selected = current == AppTheme.DARK || current == AppTheme.LIGHT
    val shown = if (selected) current else AppTheme.DARK
    val p = shown.palette
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Theme.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) Theme.accent else Theme.line, shape)
            .clickable { ThemeStore.select(shown) }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Default", color = Theme.txt, fontFamily = SfDisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(CircleShape).background(Theme.surface2).border(1.dp, Theme.line, CircleShape).padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listOf(AppTheme.DARK to "Dark", AppTheme.LIGHT to "Light").forEach { (variant, label) ->
                    val on = shown == variant
                    Box(
                        Modifier.clip(CircleShape)
                            .background(if (on) Theme.accent else Color.Transparent)
                            .clickable { ThemeStore.select(variant) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        T(label, if (on) Theme.onAccent else Theme.muted, 11, FontWeight.SemiBold)
                    }
                }
            }
            if (selected) Icon(Icons.Filled.CheckCircle, "Selected", tint = Theme.accent)
        }
        Box(Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(10.dp)).background(hex(p.bg))
            .border(1.dp, hex(p.line), RoundedCornerShape(10.dp)).padding(10.dp)) {
            Column(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(hex(p.surface))
                .border(1.dp, hex(p.line), RoundedCornerShape(8.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("My courses", color = hex(p.txt), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = SfDisplayFamily)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(width = 46.dp, height = 12.dp).clip(CircleShape).background(hex(p.accent)))
                    Box(Modifier.size(width = 30.dp, height = 12.dp).clip(CircleShape).background(hex(p.muted)))
                    Box(Modifier.size(12.dp).clip(CircleShape).background(hex(p.green)))
                    Box(Modifier.size(12.dp).clip(CircleShape).background(hex(p.red)))
                }
            }
        }
        T(shown.detail, Theme.muted, 13)
    }
}

/** The theme's name in that theme's own lettering, whatever theme is active right now (iOS ThemeCard.nameFont).
 *  Sizes give every theme the same capital height (about 14 sp): system 20, pixel 16 (2 px pixels), Rocks 17 x 1.1. */
@Composable
private fun ThemeName(t: AppTheme, modifier: Modifier) {
    when (t) {
        AppTheme.TERMINAL -> Text(t.title, color = Theme.txt, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, modifier = modifier)
        AppTheme.RETRO -> Text(t.title, color = Theme.txt, fontFamily = PixelFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = modifier)
        AppTheme.RED_DEAD -> Text(t.title, color = Theme.txt, fontFamily = RocksFamily, fontSize = (17 * 1.1f).sp, letterSpacing = 0.9.sp, modifier = modifier)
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
                }, color = hex(p.txt), fontSize = when (t) {          // same capital height in every theme
                        AppTheme.RETRO -> 12.sp
                        AppTheme.RED_DEAD -> 13.sp
                        else -> 14.sp
                    },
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
