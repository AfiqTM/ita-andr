package com.afiq.italeem

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// MARK: - Horizontal 6-tile iMa'luum Widget Row (bare outline icons + compact glow)

@Composable
fun DailyToolsRow(go: Go) {
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded() }
    val screenW = LocalConfiguration.current.screenWidthDp.coerceAtLeast(300)
    val available = (screenW - 32).coerceAtLeast(260)
    val tileWidth = ((available - 20 - 20) / 3).dp

    if (!IMaluumStore.isLinked) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .glowCard(14.dp)
                .clickable { go(IMaluumLinkRoute) }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Theme.accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Ionicons.Outlined.Link, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T("Link your iMa'luum account to access widgets", Theme.txt, 14, FontWeight.SemiBold)
                T("Timetable, CAMs, Final Exam, Result, MyMahallah & Finance", Theme.muted, 11, maxLines = 1)
            }
            Icon(Ionicons.Outlined.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(18.dp))
        }
    } else {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IMaluumTool.values().forEach { tool ->
                IMaluumToolTile(tool, tileWidth) {
                    val route: Any = when (tool) {
                        IMaluumTool.TIMETABLE -> IMaluumTimetableRoute
                        IMaluumTool.CAMS -> IMaluumCAMRoute
                        IMaluumTool.FINAL_EXAM -> IMaluumFinalExamRoute
                        IMaluumTool.RESULT -> IMaluumResultRoute
                        IMaluumTool.MAHALLAH -> IMaluumMahallahRoute
                        IMaluumTool.FINANCE -> IMaluumFinanceRoute
                    }
                    go(route)
                }
            }
        }
    }
}

/** Vector glyphs matching iOS SF Symbols 1:1 (calendar, list.bullet.rectangle.portrait, doc.text.magnifyingglass, graduationcap, building.2, creditcard) */
@Composable
private fun IMaluumToolGlyph(tool: IMaluumTool, tint: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val st = Stroke(width = 1.65f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (tool) {
            IMaluumTool.TIMETABLE -> {
                drawRoundRect(tint, Offset(3f * u, 5f * u), Size(18f * u, 16f * u), CornerRadius(3f * u), style = st)
                drawLine(tint, Offset(3f * u, 10f * u), Offset(21f * u, 10f * u), 1.5f * u, StrokeCap.Round)
                drawLine(tint, Offset(8f * u, 2.5f * u), Offset(8f * u, 6.2f * u), 1.65f * u, StrokeCap.Round)
                drawLine(tint, Offset(16f * u, 2.5f * u), Offset(16f * u, 6.2f * u), 1.65f * u, StrokeCap.Round)
                for (ry in listOf(13.8f, 17.5f)) {
                    for (cx in listOf(8f, 12f, 16f)) {
                        drawCircle(tint, 1f * u, Offset(cx * u, ry * u))
                    }
                }
            }
            IMaluumTool.CAMS -> {
                drawRoundRect(tint, Offset(5f * u, 3f * u), Size(14f * u, 18f * u), CornerRadius(2.6f * u), style = st)
                for (y in listOf(8f, 12f, 16f)) {
                    drawCircle(tint, 0.9f * u, Offset(8.6f * u, y * u))
                    drawLine(tint, Offset(11.3f * u, y * u), Offset(15.6f * u, y * u), 1.5f * u, StrokeCap.Round)
                }
            }
            IMaluumTool.FINAL_EXAM -> {
                drawRoundRect(tint, Offset(4.5f * u, 2.8f * u), Size(12.5f * u, 17.5f * u), CornerRadius(2.2f * u), style = st)
                drawLine(tint, Offset(7.5f * u, 7.6f * u), Offset(14f * u, 7.6f * u), 1.45f * u, StrokeCap.Round)
                drawLine(tint, Offset(7.5f * u, 11.4f * u), Offset(12.5f * u, 11.4f * u), 1.45f * u, StrokeCap.Round)
                drawCircle(tint, 3.2f * u, Offset(15.8f * u, 16.5f * u), style = st)
                drawLine(tint, Offset(18.1f * u, 18.8f * u), Offset(20.6f * u, 21.3f * u), 1.7f * u, StrokeCap.Round)
            }
            IMaluumTool.RESULT -> {
                val cap = Path().apply {
                    moveTo(2.5f * u, 9.8f * u)
                    lineTo(12f * u, 5f * u)
                    lineTo(21.5f * u, 9.8f * u)
                    lineTo(12f * u, 14.6f * u)
                    close()
                }
                drawPath(cap, tint, style = st)
                val band = Path().apply {
                    moveTo(6.5f * u, 12.2f * u)
                    lineTo(6.5f * u, 16.8f * u)
                    quadraticBezierTo(12f * u, 20.2f * u, 17.5f * u, 16.8f * u)
                    lineTo(17.5f * u, 12.2f * u)
                }
                drawPath(band, tint, style = st)
                drawLine(tint, Offset(21.2f * u, 10f * u), Offset(21.2f * u, 15.8f * u), 1.5f * u, StrokeCap.Round)
            }
            IMaluumTool.MAHALLAH -> {
                drawRoundRect(tint, Offset(3f * u, 4f * u), Size(10f * u, 17f * u), CornerRadius(1.5f * u), style = st)
                drawRoundRect(tint, Offset(13f * u, 9.5f * u), Size(8f * u, 11.5f * u), CornerRadius(1.5f * u), style = st)
                for (y in listOf(8f, 12f, 16f)) {
                    drawLine(tint, Offset(6f * u, y * u), Offset(10f * u, y * u), 1.4f * u, StrokeCap.Round)
                }
                drawLine(tint, Offset(15.6f * u, 13.5f * u), Offset(18.4f * u, 13.5f * u), 1.4f * u, StrokeCap.Round)
                drawLine(tint, Offset(15.6f * u, 17f * u), Offset(18.4f * u, 17f * u), 1.4f * u, StrokeCap.Round)
            }
            IMaluumTool.FINANCE -> {
                drawRoundRect(tint, Offset(2.8f * u, 5.5f * u), Size(18.4f * u, 13f * u), CornerRadius(2.6f * u), style = st)
                drawLine(tint, Offset(2.8f * u, 9.8f * u), Offset(21.2f * u, 9.8f * u), 1.6f * u, StrokeCap.Butt)
                drawLine(tint, Offset(6.2f * u, 14.5f * u), Offset(10.5f * u, 14.5f * u), 1.6f * u, StrokeCap.Round)
            }
        }
    }
}

/** Vector glyphs matching iOS SF Symbols 1:1 on Noticeboard filter pills & cards */
@Composable
private fun DailyKindGlyph(kind: DailyKind, tint: Color, size: Dp = 14.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val st = Stroke(width = 1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            DailyKind.CANCELLED -> {
                drawCircle(tint, 9.2f * u, Offset(12f * u, 12f * u), style = st)
                drawLine(tint, Offset(8.5f * u, 8.5f * u), Offset(15.5f * u, 15.5f * u), 1.9f * u, StrokeCap.Round)
                drawLine(tint, Offset(15.5f * u, 8.5f * u), Offset(8.5f * u, 15.5f * u), 1.9f * u, StrokeCap.Round)
            }
            DailyKind.ONLINE -> {
                drawRoundRect(tint, Offset(2.5f * u, 6.5f * u), Size(13f * u, 11f * u), CornerRadius(2.4f * u), style = st)
                val lens = Path().apply {
                    moveTo(15.8f * u, 10f * u)
                    lineTo(21.2f * u, 6.8f * u)
                    lineTo(21.2f * u, 17.2f * u)
                    lineTo(15.8f * u, 14f * u)
                    close()
                }
                drawPath(lens, tint, style = st)
            }
            DailyKind.VENUE -> {
                drawCircle(tint, 3.6f * u, Offset(12f * u, 7.2f * u), style = st)
                drawLine(tint, Offset(12f * u, 11f * u), Offset(12f * u, 21f * u), 2f * u, StrokeCap.Round)
                drawCircle(tint, 1.2f * u, Offset(12f * u, 21f * u))
            }
            DailyKind.RESCHEDULED -> {
                drawRoundRect(tint, Offset(3f * u, 5f * u), Size(15.5f * u, 14f * u), CornerRadius(2.4f * u), style = st)
                drawLine(tint, Offset(3f * u, 9.6f * u), Offset(18.5f * u, 9.6f * u), 1.6f * u, StrokeCap.Round)
                drawCircle(tint, 4.8f * u, Offset(17.5f * u, 17.5f * u), style = st)
                drawLine(tint, Offset(17.5f * u, 15f * u), Offset(17.5f * u, 17.5f * u), 1.5f * u, StrokeCap.Round)
                drawLine(tint, Offset(17.5f * u, 17.5f * u), Offset(19.4f * u, 18.6f * u), 1.5f * u, StrokeCap.Round)
            }
            DailyKind.NOTE -> {
                drawRoundRect(tint, Offset(4f * u, 3f * u), Size(16f * u, 18f * u), CornerRadius(2.6f * u), style = st)
                drawLine(tint, Offset(8f * u, 8.5f * u), Offset(16f * u, 8.5f * u), 1.7f * u, StrokeCap.Round)
                drawLine(tint, Offset(8f * u, 12.5f * u), Offset(16f * u, 12.5f * u), 1.7f * u, StrokeCap.Round)
                drawLine(tint, Offset(8f * u, 16.5f * u), Offset(12.5f * u, 16.5f * u), 1.7f * u, StrokeCap.Round)
            }
        }
    }
}

private fun formatMahallahShort(r: IMaluumMahallahRecord): String {
    val shortName = r.mahallah.trim()
        .replace(Regex("""^mahallah\s+""", RegexOption.IGNORE_CASE), "")
        .split(Regex("""\s+"""))
        .firstOrNull { it.isNotBlank() && it != "-" }
        ?.lowercase(Locale.US)
        ?.replaceFirstChar { it.titlecase(Locale.US) }
        .orEmpty()
    val room = r.room.trim().takeIf { it.isNotEmpty() && it != "-" }.orEmpty()
    val comp = r.compartment.trim().uppercase(Locale.US).takeIf { it.isNotEmpty() && it != "-" }.orEmpty()
    val roomCode = when {
        room.isNotEmpty() && comp.isNotEmpty() && !room.endsWith(comp, ignoreCase = true) -> "$room$comp"
        room.isNotEmpty() -> room
        else -> comp
    }
    return when {
        shortName.isNotEmpty() && roomCode.isNotEmpty() -> "$shortName $roomCode"
        shortName.isNotEmpty() -> shortName
        roomCode.isNotEmpty() -> "Room $roomCode"
        else -> "Hostel"
    }
}

private fun toolSubtitle(tool: IMaluumTool): String = when (tool) {
    IMaluumTool.TIMETABLE -> IMaluumStore.defaultSchedule?.timetable?.codes?.size?.let { "$it subject${if (it == 1) "" else "s"}" } ?: "Schedule"
    IMaluumTool.CAMS -> IMaluumStore.cams?.courses?.takeIf { it.isNotEmpty() }?.size?.let { "$it course${if (it == 1) "" else "s"}" } ?: "Carry marks"
    IMaluumTool.FINAL_EXAM -> IMaluumStore.exams?.exams?.takeIf { it.isNotEmpty() }?.size?.let { "$it paper${if (it == 1) "" else "s"}" } ?: "Schedule"
    IMaluumTool.RESULT -> IMaluumStore.defaultResult?.summary?.gpa?.takeIf { it.isNotEmpty() }?.let { "GPA $it" } ?: "Grades"
    IMaluumTool.MAHALLAH -> IMaluumStore.mahallah?.records?.firstOrNull()?.let { formatMahallahShort(it) } ?: "Hostel"
    IMaluumTool.FINANCE -> if (IMaluumStore.hasFinancePdf) "Statement PDF" else "Statement"
}

@Composable
private fun IMaluumToolTile(tool: IMaluumTool, width: Dp, onClick: () -> Unit) {
    Column(
        Modifier
            .width(width)
            .height(92.dp)
            .glowCard(14.dp, compact = true)
            .clickable(onClick = onClick)
            .padding(11.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        IMaluumToolGlyph(tool, Theme.accent, 22.dp)
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            T(tool.title, Theme.txt, 13, FontWeight.SemiBold, maxLines = 1)
            T(toolSubtitle(tool), Theme.muted, 11, maxLines = 1)
        }
    }
}

// MARK: - Noticeboard Screen

private fun kindIcon(k: DailyKind): ImageVector = when (k) {
    DailyKind.CANCELLED -> Ionicons.Outlined.Cancel
    DailyKind.ONLINE -> Ionicons.Outlined.Videocam
    DailyKind.VENUE -> Ionicons.Outlined.LocationOn
    DailyKind.RESCHEDULED -> Ionicons.Outlined.Schedule
    DailyKind.NOTE -> Ionicons.Outlined.Info
}

private fun dayGroupLabel(millis: Long): String {
    val today = Calendar.getInstance()
    val cal = Calendar.getInstance().apply { timeInMillis = millis }
    fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (sameDay(today, cal)) return "Today"
    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
    if (sameDay(tomorrow, cal)) return "Tomorrow"
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (sameDay(yesterday, cal)) return "Yesterday"
    return SimpleDateFormat("EEE, d MMM", Locale.US).format(Date(millis))
}

@Composable
fun NoticeboardScreen(go: Go) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { DailyInfoStore.loadIfNeeded(); DailyInfoStore.markAllSeen(); IMaluumStore.loadIfNeeded() }

    var kindFilter by remember { mutableStateOf<DailyKind?>(null) }
    var courseFilter by remember { mutableStateOf<Int?>(null) }
    var tabMode by remember { mutableStateOf(0) } // 0 = Upcoming, 1 = Past, 2 = Removed
    var addMenuOpen by remember { mutableStateOf(false) }
    var courseMenuOpen by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<DailyEntry?>(null) }
    var readingPhoto by remember { mutableStateOf(false) }
    var statusDialog by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        readingPhoto = true
        scope.launch {
            val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes != null) {
                val courses = app.courses.courses
                val res = DailyInfoAI.classifyImage(bytes, courses.map { it.fullname })
                val matchedCourse = res?.courseHint?.let { DailyRules.matchCourse(it, courses) }
                val drafts = res?.drafts?.takeIf { it.isNotEmpty() }
                    ?: res?.extractedText?.let { DailyRules.classify("", it, System.currentTimeMillis()) }
                    ?: listOf(DailyDraft(DailyKind.NOTE, summary = res?.extractedText ?: "Screenshot notice"))
                val added = DailyInfoStore.addCaptured(drafts, matchedCourse, res?.extractedText ?: "")
                val first = added.firstOrNull()
                statusDialog = if (first != null) {
                    "Added to Noticeboard: ${first.kind.title}" + (first.courseName?.let { " · $it" } ?: "")
                } else "No schedule change found."
            }
            readingPhoto = false
        }
    }

    val visible = DailyInfoStore.entries.filter { e ->
        val modeOk = when (tabMode) {
            2 -> e.hidden
            1 -> !e.hidden && e.isPast()
            else -> !e.hidden && !e.isPast()
        }
        modeOk && (kindFilter == null || e.kind == kindFilter) && (courseFilter == null || e.courseId == courseFilter)
    }.sortedByDescending { it.relevantDateMillis ?: it.postedAtMillis }

    val groups = visible.groupBy { dayGroupLabel(it.relevantDateMillis ?: it.postedAtMillis) }.toList()

    val scroll = rememberScrollState()
    val fade = (scroll.value / 48f).coerceIn(0f, 1f)
    Refreshable({ DailyInfoStore.scanAnnouncements(app.courses.courses) }, Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .headerTopFade(20.dp, fade)
                    .verticalScroll(scroll)
                    .padding(top = 16.dp, bottom = 16.dp + LocalTabBarInset.current),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            // Header
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    T("Noticeboard", Theme.txt, 30, FontWeight.Bold)
                    T("Class changes and notices", Theme.muted, 13)
                }
                if (DailyInfoStore.scanning || readingPhoto) {
                    CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                } else {
                    IconButton(onClick = { scope.launch { DailyInfoStore.scanAnnouncements(app.courses.courses) } }) {
                        Icon(Ionicons.Outlined.Refresh, "Refresh", tint = Theme.accent)
                    }
                }
                Box {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Theme.accent)
                            .clickable { addMenuOpen = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Ionicons.Outlined.Add, "Add", tint = Theme.onAccent, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { T("Add by hand", Theme.txt, 14) },
                            leadingIcon = { Icon(Ionicons.Outlined.EditNote, null, tint = Theme.accent) },
                            onClick = { addMenuOpen = false; editingEntry = null; showEdit = true }
                        )
                        DropdownMenuItem(
                            text = { T("Read a screenshot", Theme.txt, 14) },
                            leadingIcon = { Icon(Ionicons.Outlined.Image, null, tint = Theme.accent) },
                            onClick = {
                                addMenuOpen = false
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                    }
                }
            }

            // 6 Horizontal iMa'luum Widgets
            DailyToolsRow(go)

            // Filter Pills
            val pillScroll = rememberScrollState()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .horizontalEdgeFade(pillScroll).horizontalScroll(pillScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterPill("All", null, kindFilter == null) { kindFilter = null }
                DailyKind.values().forEach { k ->
                    FilterPill(k.title, k, kindFilter == k) {
                        kindFilter = if (kindFilter == k) null else k
                    }
                }
            }

            // Segment Underline Tabs + Subject Filter
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf("Upcoming", "Past", "Removed").forEachIndexed { idx, label ->
                    val on = tabMode == idx
                    Column(
                        Modifier.clickable { tabMode = idx }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        T(label, if (on) Theme.accent else Theme.muted, 15, FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        Box(Modifier.width(if (on) 44.dp else 0.dp).height(2.dp).background(Theme.accent))
                    }
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { courseMenuOpen = true }) {
                        Icon(
                            Ionicons.Outlined.FilterList, "Filter course",
                            tint = if (courseFilter == null) Theme.muted else Theme.accent
                        )
                    }
                    DropdownMenu(expanded = courseMenuOpen, onDismissRequest = { courseMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { T("All subjects", if (courseFilter == null) Theme.accent else Theme.txt, 14) },
                            onClick = { courseFilter = null; courseMenuOpen = false }
                        )
                        app.courses.courses.forEach { c ->
                            DropdownMenuItem(
                                text = { T(c.subjectName, if (courseFilter == c.id) Theme.accent else Theme.txt, 14, maxLines = 1) },
                                onClick = { courseFilter = c.id; courseMenuOpen = false }
                            )
                        }
                    }
                }
            }

            DailyInfoStore.scanNote?.let { T(it, Theme.muted, 12, modifier = Modifier.padding(horizontal = 16.dp)) }

            // Grouped Day Cards
            if (groups.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Ionicons.Outlined.EventAvailable, null, tint = Theme.accent, modifier = Modifier.size(34.dp))
                    T(
                        when (tabMode) { 2 -> "Nothing removed"; 1 -> "Nothing in the past"; else -> "Nothing coming up" },
                        Theme.txt, 15, FontWeight.SemiBold
                    )
                    T(
                        "Cancelled, online, or moved classes from announcements or screenshots show up here.",
                        Theme.muted, 13, align = TextAlign.Center
                    )
                }
            } else {
                groups.forEach { (title, items) ->
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(title, Theme.muted, 15, FontWeight.SemiBold)
                        Column(Modifier.fillMaxWidth().glowCard(12.dp)) {
                            items.forEachIndexed { idx, entry ->
                                DailyEntryRow(entry, showLine = idx < items.lastIndex) {
                                    editingEntry = entry; showEdit = true
                                }
                            }
                        }
                    }
                }
            }
            }
            if (groups.isEmpty() && tabMode == 0) {
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    T("For Samsung Devices", Theme.accent, 13, FontWeight.SemiBold)
                    T("Open Modes and Routines \u2192 Routines \u2192 create a Manual Routine:", Theme.txt, 12)
                    T("\u2022 If: Start manually", Theme.muted, 12)
                    T("\u2022 Then: Take screenshot \u2192 Wait 1 second \u2192 Open app \u2192 iTa'leem (Capture to Noticeboard)", Theme.muted, 12)
                    T("Install Good Lock (Galaxy Store) \u2192 RegiStar \u2192 Back-Tap action \u2192 Double Tap \u2192 set it to run that Routine.", Theme.muted, 12)
                    T("(Optional: you can also bind RegiStar \u2192 Side-Key press & hold to the same Routine if you prefer a physical button over back-tap.)", Theme.muted, 11)
                }
            }
        }
    }

    if (showEdit) {
        DailyEditDialog(
            existing = editingEntry,
            courses = app.courses.courses,
            onDismiss = { showEdit = false }
        )
    }

    statusDialog?.let { msg ->
        AlertDialog(
            onDismissRequest = { statusDialog = null },
            containerColor = Theme.surface,
            title = { T("Noticeboard", Theme.txt, 17, FontWeight.SemiBold) },
            text = { T(msg, Theme.muted, 14) },
            confirmButton = {
                TextButton(onClick = { statusDialog = null }) { T("OK", Theme.accent, 14, FontWeight.SemiBold) }
            }
        )
    }
}

@Composable
private fun FilterPill(title: String, kind: DailyKind?, on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Theme.accent else Theme.surface2, spring(dampingRatio = 0.86f, stiffness = 420f), label = "pillBg")
    val fg by animateColorAsState(if (on) Theme.onAccent else Theme.txt, spring(dampingRatio = 0.86f, stiffness = 420f), label = "pillFg")
    Row(
        Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (kind != null) DailyKindGlyph(kind, fg, 14.dp)
        T(title, fg, 13, FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun DailyEntryRow(entry: DailyEntry, showLine: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(if (showLine) Modifier.bottomLine() else Modifier)
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(entry.kind.color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            DailyKindGlyph(entry.kind, entry.kind.color, 18.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                T(entry.kind.title, entry.kind.color, 12, FontWeight.SemiBold)
                T(
                    when (entry.source) { "screenshot" -> "Screenshot"; "manual" -> "Manual"; else -> "Announcement" },
                    Theme.muted, 11
                )
            }
            if (!entry.courseName.isNullOrEmpty()) {
                T(cleanSubject(entry.courseName), Theme.txt, 15, FontWeight.SemiBold)
            }
            val whenText = buildString {
                entry.relevantDateMillis?.let { append(dayGroupLabel(it)) }
                val m = entry.newStartMin ?: entry.startMin
                if (m != null) {
                    if (isNotEmpty()) append(" · ")
                    append("%02d:%02d".format(m / 60, m % 60))
                }
            }
            if (whenText.isNotEmpty()) T(whenText, Theme.txt, 12)
            T(entry.summary, Theme.muted, 13)
        }
    }
}

@Composable
private fun DailyEditDialog(existing: DailyEntry?, courses: List<Course>, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf(existing?.kind ?: DailyKind.CANCELLED) }
    var summary by remember { mutableStateOf(existing?.summary ?: "") }
    var venue by remember { mutableStateOf(existing?.venue ?: "") }
    var selectedCourse by remember { mutableStateOf(courses.firstOrNull { it.id == existing?.courseId }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Theme.surface,
        title = { T(if (existing == null) "Add Notice" else "Edit Notice", Theme.txt, 17, FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DailyKind.values().forEach { k ->
                        FilterPill(k.title, null, kind == k) { kind = k }
                    }
                }
                AppField(summary, { summary = it }, "Summary (e.g. class moved online)", singleLine = false, minLines = 2, container = Theme.surface2)
                AppField(venue, { venue = it }, "Venue / platform (optional)", container = Theme.surface2)
                if (existing != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        T(
                            if (existing.hidden) "Restore" else "Remove",
                            if (existing.hidden) Theme.accent else Tone.red,
                            13, FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                DailyInfoStore.setHidden(existing.id, !existing.hidden)
                                onDismiss()
                            }
                        )
                        if (existing.hidden) {
                            T("Delete permanently", Tone.red, 13, FontWeight.SemiBold, modifier = Modifier.clickable {
                                DailyInfoStore.deleteForever(existing.id)
                                onDismiss()
                            })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val base = existing ?: DailyEntry(kindRaw = kind.raw, summary = summary.ifBlank { kind.title }, source = "manual")
                DailyInfoStore.upsert(
                    base.copy(
                        kindRaw = kind.raw,
                        courseId = selectedCourse?.id ?: base.courseId,
                        courseName = selectedCourse?.subjectName ?: base.courseName?.let { cleanSubject(it) },
                        summary = summary.trim().ifBlank { kind.title },
                        venue = venue.trim().takeIf { it.isNotEmpty() },
                        edited = true
                    )
                )
                onDismiss()
            }) { T("Save", Theme.accent, 14, FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { T("Cancel", Theme.muted, 14) }
        }
    )
}
