package com.afiq.italeem

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
                Icon(Icons.Outlined.Link, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T("Link your iMa'luum account to access widgets", Theme.txt, 14, FontWeight.SemiBold)
                T("Timetable, CAMs, Final Exam, Result, MyMahallah & Finance", Theme.muted, 11, maxLines = 1)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(18.dp))
        }
    } else {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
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

private fun toolIcon(tool: IMaluumTool): ImageVector = when (tool) {
    IMaluumTool.TIMETABLE -> Icons.Outlined.CalendarMonth
    IMaluumTool.CAMS -> Icons.Outlined.Assessment
    IMaluumTool.FINAL_EXAM -> Icons.Outlined.FindInPage
    IMaluumTool.RESULT -> Icons.Outlined.School
    IMaluumTool.MAHALLAH -> Icons.Outlined.Apartment
    IMaluumTool.FINANCE -> Icons.Outlined.AccountBalanceWallet
}

private fun toolSubtitle(tool: IMaluumTool): String = when (tool) {
    IMaluumTool.TIMETABLE -> IMaluumStore.defaultSchedule?.timetable?.codes?.size?.let { "$it subject${if (it == 1) "" else "s"}" } ?: "Schedule"
    IMaluumTool.CAMS -> IMaluumStore.cams?.courses?.takeIf { it.isNotEmpty() }?.size?.let { "$it course${if (it == 1) "" else "s"}" } ?: "Carry marks"
    IMaluumTool.FINAL_EXAM -> IMaluumStore.exams?.exams?.takeIf { it.isNotEmpty() }?.size?.let { "$it paper${if (it == 1) "" else "s"}" } ?: "Schedule"
    IMaluumTool.RESULT -> IMaluumStore.defaultResult?.summary?.gpa?.takeIf { it.isNotEmpty() }?.let { "GPA $it" } ?: "Grades"
    IMaluumTool.MAHALLAH -> IMaluumStore.mahallah?.records?.firstOrNull()?.let { if (it.room.isNotEmpty()) "Room ${it.room}" else it.mahallah } ?: "Hostel"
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
        Icon(toolIcon(tool), null, tint = Theme.accent, modifier = Modifier.size(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            T(tool.title, Theme.txt, 13, FontWeight.SemiBold, maxLines = 1)
            T(toolSubtitle(tool), Theme.muted, 11, maxLines = 1)
        }
    }
}

// MARK: - Noticeboard Screen

private fun kindIcon(k: DailyKind): ImageVector = when (k) {
    DailyKind.CANCELLED -> Icons.Outlined.Cancel
    DailyKind.ONLINE -> Icons.Outlined.Videocam
    DailyKind.VENUE -> Icons.Outlined.LocationOn
    DailyKind.RESCHEDULED -> Icons.Outlined.Schedule
    DailyKind.NOTE -> Icons.Outlined.Info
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

    Refreshable({ DailyInfoStore.scanAnnouncements(app.courses.courses) }, Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalTabBarInset.current)
                .animateContentSize(spring(dampingRatio = 0.86f, stiffness = 420f)),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    T("Noticeboard", Theme.txt, 30, FontWeight.Bold)
                    T("Class changes and notices", Theme.muted, 13)
                }
                if (DailyInfoStore.scanning || readingPhoto) {
                    CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                } else {
                    IconButton(onClick = { scope.launch { DailyInfoStore.scanAnnouncements(app.courses.courses) } }) {
                        Icon(Icons.Outlined.Refresh, "Refresh", tint = Theme.accent)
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
                        Icon(Icons.Outlined.Add, "Add", tint = Theme.onAccent, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { T("Add by hand", Theme.txt, 14) },
                            leadingIcon = { Icon(Icons.Outlined.EditNote, null, tint = Theme.accent) },
                            onClick = { addMenuOpen = false; editingEntry = null; showEdit = true }
                        )
                        DropdownMenuItem(
                            text = { T("Read a screenshot", Theme.txt, 14) },
                            leadingIcon = { Icon(Icons.Outlined.Image, null, tint = Theme.accent) },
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
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterPill("All", null, kindFilter == null) { kindFilter = null }
                DailyKind.values().forEach { k ->
                    FilterPill(k.title, kindIcon(k), kindFilter == k) {
                        kindFilter = if (kindFilter == k) null else k
                    }
                }
            }

            // Segment Underline Tabs + Subject Filter
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf("Upcoming", "Past", "Removed").forEachIndexed { idx, label ->
                    val on = tabMode == idx
                    Column(
                        Modifier.clickable { tabMode = idx }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        T(label, if (on) Theme.accent else Theme.muted, 15, if (on) FontWeight.Bold else FontWeight.Normal)
                        Spacer(Modifier.height(3.dp))
                        Box(Modifier.width(if (on) 44.dp else 0.dp).height(2.dp).background(Theme.accent))
                    }
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { courseMenuOpen = true }) {
                        Icon(
                            Icons.Outlined.FilterList, "Filter course",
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
                                text = { T(c.fullname, if (courseFilter == c.id) Theme.accent else Theme.txt, 14, maxLines = 1) },
                                onClick = { courseFilter = c.id; courseMenuOpen = false }
                            )
                        }
                    }
                }
            }

            DailyInfoStore.scanNote?.let { T(it, Theme.muted, 12) }

            // Grouped Day Cards
            if (groups.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.EventAvailable, null, tint = Theme.accent, modifier = Modifier.size(34.dp))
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
private fun FilterPill(title: String, icon: ImageVector?, on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Theme.accent else Theme.surface2, spring(dampingRatio = 0.86f, stiffness = 420f), label = "pillBg")
    val fg by animateColorAsState(if (on) Theme.onAccent else Theme.txt, spring(dampingRatio = 0.86f, stiffness = 420f), label = "pillFg")
    Row(
        Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (on) Theme.accent else Theme.line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(14.dp))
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
            Icon(kindIcon(entry.kind), null, tint = entry.kind.color, modifier = Modifier.size(18.dp))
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
                T(entry.courseName, Theme.txt, 15, FontWeight.SemiBold)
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
                        courseName = selectedCourse?.fullname?.let { TimetableText.normalCase(it) } ?: base.courseName,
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
