@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

// MARK: - Subjects (Moodle "Section" courses)

val Course.isSectionCourse: Boolean get() = fullname.contains("section", ignoreCase = true)

/** "SEM1 BICS 2306 Section 05 Software Engineering" -> "Software Engineering" */
val Course.subjectName: String get() = cleanSubject(fullname)

private val minorTitleWords = setOf(
    "a", "an", "and", "as", "at", "but", "by", "for", "from", "in", "into",
    "nor", "of", "on", "or", "per", "the", "to", "with", "via", "vs",
    "dan", "di", "ke", "untuk", "dalam", "pada", "yang"
)

private val upperTitleTokens = setOf(
    "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X",
    "IT", "ICT", "CS", "AI", "UI", "UX", "OS", "DB", "DBMS", "SQL",
    "HTML", "CSS", "XML", "JSON", "API", "HTTP", "TCP", "IP", "LAN", "WAN",
    "HCI", "OOP", "UML", "DSA", "CAM", "CAMS", "IIUM", "KICT", "MPU",
    "UNGS", "CCUB", "BICS", "BIIT", "INFO", "CSC", "LQAD", "LEED", "EAW", "EAP"
)

private val courseCodeTokenRe = Regex("^[A-Za-z]{2,6}\\d{3,4}[A-Za-z]?$")
private val semTokenRe = Regex("^SEM\\d+$", RegexOption.IGNORE_CASE)

/** Formats subject names in smart Title Case (e.g. "ENGLISH FOR ACADEMIC" -> "English for Academic"). */
fun formatSubjectTitle(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return raw

    fun formatPart(part: String, forceCap: Boolean): String {
        if (part.isEmpty()) return part
        val lead = part.takeWhile { !it.isLetterOrDigit() }
        val tail = part.takeLastWhile { !it.isLetterOrDigit() }
        val core = if (lead.length + tail.length >= part.length) return part
                   else part.substring(lead.length, part.length - tail.length)
        if (core.isEmpty()) return part

        val upper = core.uppercase(Locale.US)
        val lower = core.lowercase(Locale.US)
        val hasUpper = core.any { it.isUpperCase() }
        val hasLower = core.any { it.isLowerCase() }

        val formatted = when {
            courseCodeTokenRe.matches(core) || semTokenRe.matches(core) -> upper
            upper in upperTitleTokens -> upper
            hasUpper && hasLower -> core // preserve intentional mixed-case (e.g. iTa'leem, IoT, macOS)
            !forceCap && lower in minorTitleWords -> lower
            else -> lower.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        }
        return lead + formatted + tail
    }

    val words = trimmed.split(Regex("\\s+"))
    return words.mapIndexed { idx, w ->
        val prev = words.getOrNull(idx - 1)
        val afterPunct = prev != null && (prev.endsWith(":") || prev.endsWith("-") || prev.endsWith("/") || prev.endsWith("\u2013") || prev.endsWith("\u2014"))
        val forceCap = idx == 0 || idx == words.lastIndex || afterPunct || w.startsWith("(")
        // Format sub-parts split by '-' or '/' (e.g. OBJECT-ORIENTED, TCP/IP, UI/UX)
        val sb = StringBuilder()
        var i = 0
        var firstPart = true
        while (i < w.length) {
            val start = i
            while (i < w.length && w[i] != '-' && w[i] != '/') i++
            if (i > start) {
                sb.append(formatPart(w.substring(start, i), forceCap = if (firstPart) forceCap else true))
                firstPart = false
            }
            if (i < w.length) { sb.append(w[i]); i++ }
        }
        sb.toString()
    }.joinToString(" ")
}

fun cleanSubject(s: String): String {
    var t = s.replace(Regex("\\b(?:section|sec)\\s*\\d*\\b", RegexOption.IGNORE_CASE), "")
    t = t.replace(Regex("^\\s*(SEM\\s*\\d+\\s+)?[A-Z]{2,6}\\s*\\d{3,4}\\b"), "")
    t = t.replace(Regex("\\bSEM\\s*\\d+\\b", RegexOption.IGNORE_CASE), "")
    t = t.replace(Regex("\\s{2,}"), " ")
    t = t.trim { it.isWhitespace() || it in "-\u2013\u2014:,|()" }
    return formatSubjectTitle(t.ifEmpty { s })
}

/** The user's current "Section" courses, loaded once and shared (used by the subject pickers). */
object CourseCatalog {
    var courses by mutableStateOf<List<Course>>(emptyList())
        private set
    private var loaded = false

    suspend fun loadIfNeeded() { if (!loaded) reload() }

    suspend fun reload() {
        suspend fun fetch(cls: String): List<Course>? = tryOrNull {
            MoodleAPI.call<CourseList>(
                "core_course_get_enrolled_courses_by_timeline_classification",
                mapOf("classification" to cls, "limit" to 0, "offset" to 0, "sort" to "fullname")
            ).courses
        }
        var list = mutableListOf<Course>()
        var ok = false
        for (c in listOf("inprogress", "future")) fetch(c)?.let { list.addAll(it); ok = true }
        if (list.none { it.isSectionCourse }) fetch("all")?.let { list = it.toMutableList(); ok = true }
        if (!ok) return
        courses = list.filter { it.isSectionCourse }.distinctBy { it.id }
            .sortedBy { it.subjectName.lowercase() }
        loaded = true
    }
}

// MARK: - Model

enum class TodoKind(val key: String, val title: String, val icon: ImageVector, val dueLabel: String, val placeholder: String) {
    WORK("work", "Work to do", Icons.Filled.Edit, "Should be done before", "e.g. Research for assignment 2"),
    EXTRA_CLASS("extraClass", "Extra class", Icons.Filled.Groups, "Class on", "e.g. Extra class on Chapter 5"),
    REVISE("revise", "Revise", Icons.Filled.Book, "Revise before", "e.g. Chapter 4 \u2013 Subnetting"),
    OTHER("other", "Other", Icons.Filled.Checklist, "Due by", "What do you need to do?");

    companion object { fun of(k: String) = values().firstOrNull { it.key == k } ?: OTHER }
}

@Serializable
data class TodoItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val kind: String = "work",
    val courseId: Int? = null,
    val courseName: String? = null,
    val due: Long,                    // unix seconds
    val notes: String? = null,
    val created: Long = System.currentTimeMillis() / 1000,
    val completedAt: Long? = null,
    val updated: Long? = null,
    val syncMs: Long? = null,
    val deleted: Boolean? = null
)

// MARK: - Store

object TodoStore {
    private const val KEY = "todo.items.v1"
    var items by mutableStateOf<List<TodoItem>>(emptyList())
        private set
    private var loaded = false

    private fun ensure() {
        if (loaded) return
        loaded = true
        items = tryOrNull {
            Prefs.plain.getString(KEY, null)?.let { AppJson.decodeFromString(ListSerializer(TodoItem.serializer()), it) }
        } ?: emptyList()
    }

    private fun persist() {
        Prefs.plain.edit().putString(KEY, AppJson.encodeToString(ListSerializer(TodoItem.serializer()), items)).apply()
        Notifier.scheduleTodos(items)
    }

    fun visible(): List<TodoItem> { ensure(); return items.filter { it.deleted != true } }
    fun allItems(): List<TodoItem> { ensure(); return items }
    fun applySync(list: List<TodoItem>) { ensure(); items = list; persist() }

    private fun stamp(i: TodoItem): TodoItem {
        val t = System.currentTimeMillis()
        return i.copy(updated = t / 1000, syncMs = t)
    }

    fun add(i: TodoItem) { ensure(); items = items + stamp(i); persist(); DriveSync.localChanged() }
    fun update(i: TodoItem) { ensure(); items = items.map { if (it.id == i.id) stamp(i) else it }; persist(); DriveSync.localChanged() }
    fun toggle(i: TodoItem) = update(i.copy(completedAt = if (i.completedAt == null) System.currentTimeMillis() / 1000 else null))
    fun delete(i: TodoItem) = update(i.copy(deleted = true))
    fun clearHistory() {
        ensure()
        val now = System.currentTimeMillis()
        items = items.map {
            if (it.completedAt != null && it.deleted != true) it.copy(deleted = true, updated = now / 1000, syncMs = now)
            else it
        }
        persist()
        DriveSync.localChanged()
    }
}

// MARK: - Date helpers

private val todoDueFmt get() = SimpleDateFormat("d MMM yyyy 'at' h:mm a", Locale.US)
private val todoMonthYearFmt get() = SimpleDateFormat("MMMM yyyy", Locale.US)
private val todoDayHeaderFmt get() = SimpleDateFormat("d MMM yyyy", Locale.US)

private fun todoDueText(sec: Long): String = todoDueFmt.format(Date(sec * 1000))
private fun todoMonthYearText(ms: Long): String = todoMonthYearFmt.format(Date(ms))
private fun todoDayHeaderText(ms: Long): String = todoDayHeaderFmt.format(Date(ms))

private fun startOfDayMillis(ms: Long = System.currentTimeMillis()): Long =
    Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

private fun startOfMonthMillis(ms: Long): Long =
    Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

private fun dayKey(ms: Long): Int {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
}

private fun endOfDay(utcMillis: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    val l = Calendar.getInstance().apply {
        clear(); set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 23, 59, 0)
    }
    return l.timeInMillis / 1000
}

private fun toUtcMillis(sec: Long): Long {
    val l = Calendar.getInstance().apply { timeInMillis = sec * 1000 }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

// MARK: - To-Do List screen (Calendar card + Today / Upcoming / Missed)

@Composable
fun TodoScreen(onBack: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { TodoStore.visible() }

    val all = TodoStore.items.filter { it.deleted != true }
    val history = all.filter { it.completedAt != null }.sortedByDescending { it.completedAt ?: it.due }

    DetailScaffold(
        title = if (showHistory) "History" else "To-Do List",
        onBack = { if (showHistory) showHistory = false else onBack() },
        actions = {
            if (showHistory) {
                if (history.isNotEmpty()) {
                    TextButton({ confirmClear = true }) { Text("Clear", color = Theme.accent) }
                }
            } else {
                IconButton({ showHistory = true }) {
                    Icon(Icons.Filled.History, "History", tint = Theme.accent)
                }
                IconButton({ adding = true }) {
                    Icon(Icons.Filled.Add, "Add", tint = Theme.accent)
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            AnimatedContent(
                targetState = showHistory,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "todoHistoryToggle"
            ) { inHistory ->
                if (inHistory) {
                    TodoHistoryContent(history)
                } else {
                    TodoCalendarScreenContent(
                        pending = all.filter { it.completedAt == null }.sortedBy { it.due },
                        adding = adding,
                        onAddClosed = { adding = false }
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Theme.surface2,
            title = { T("Delete all finished to-dos?", Theme.txt, 17, FontWeight.SemiBold) },
            confirmButton = {
                TextButton({ TodoStore.clearHistory(); confirmClear = false }) {
                    Text("Clear history", color = Tone.red, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton({ confirmClear = false }) { Text("Cancel", color = Theme.accent) }
            }
        )
    }
}

@Composable
private fun TodoCalendarScreenContent(
    pending: List<TodoItem>,
    adding: Boolean,
    onAddClosed: () -> Unit
) {
    var editing by remember { mutableStateOf<TodoItem?>(null) }
    var displayedMonth by remember { mutableStateOf(startOfMonthMillis(System.currentTimeMillis())) }
    var selectedDate by remember { mutableStateOf(startOfDayMillis()) }

    val startOfToday = remember { startOfDayMillis() }
    val startOfTomorrow = startOfToday + 86_400_000L
    val todayKey = dayKey(startOfToday)
    val selectedKey = dayKey(selectedDate)
    val isViewingToday = selectedKey == todayKey

    val selectedDayItems = pending.filter { dayKey(it.due * 1000) == selectedKey }
    val upcomingItems = pending.filter { it.due * 1000 >= startOfTomorrow }
    val missedItems = pending.filter { it.due * 1000 < startOfToday }
    val dueDayKeys = remember(pending) { pending.map { dayKey(it.due * 1000) }.toSet() }

    val defaultDueForSelected: Long? = if (isViewingToday) null else {
        Calendar.getInstance().apply {
            timeInMillis = selectedDate
            set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 0)
        }.timeInMillis / 1000
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Selected Day / Today section
        if (isViewingToday) {
            if (selectedDayItems.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TodoSectionHeader("Today")
                        selectedDayItems.forEach { item ->
                            TodoCardRow(item, showSubject = true, onTap = { editing = item }, onDone = { TodoStore.toggle(item) })
                        }
                    }
                }
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TodoSectionHeader(todoDayHeaderText(selectedDate), Modifier.weight(1f))
                        T(
                            "Today", Theme.accent, 12, FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                val t = startOfDayMillis()
                                selectedDate = t
                                displayedMonth = startOfMonthMillis(t)
                            }.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    if (selectedDayItems.isEmpty()) {
                        Box(Modifier.fillMaxWidth().glowCard(radius = 14.dp).padding(15.dp)) {
                            T("Nothing due on ${todoDayHeaderText(selectedDate)}", Theme.muted, 14)
                        }
                    } else {
                        selectedDayItems.forEach { item ->
                            TodoCardRow(item, showSubject = true, onTap = { editing = item }, onDone = { TodoStore.toggle(item) })
                        }
                    }
                }
            }
        }

        // Calendar card (always shown)
        item {
            TodoCalendarCard(
                displayedMonth = displayedMonth,
                selectedDate = selectedDate,
                dueDayKeys = dueDayKeys,
                onMonthChange = { displayedMonth = it },
                onSelectDate = { d ->
                    selectedDate = if (dayKey(d) == selectedKey && dayKey(d) != todayKey) {
                        startOfDayMillis()
                    } else {
                        startOfDayMillis(d)
                    }
                },
                onJumpToday = {
                    val t = startOfDayMillis()
                    selectedDate = t
                    displayedMonth = startOfMonthMillis(t)
                }
            )
        }

        // Empty state
        if (pending.isEmpty() && isViewingToday) {
            item {
                Column(
                    Modifier.fillMaxWidth().glowCard(radius = 14.dp).padding(horizontal = 16.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.MenuBook, null, tint = Theme.accent, modifier = Modifier.size(40.dp))
                    T("Nothing to do", Theme.txt, 16, FontWeight.SemiBold)
                    T(
                        "Tap + to add work, an extra class or a chapter to revise.",
                        Theme.muted, 13, align = TextAlign.Center
                    )
                }
            }
        }

        // Upcoming
        if (upcomingItems.isNotEmpty()) {
            item { TodoSectionHeader("Upcoming") }
            items(upcomingItems, key = { "up-${it.id}" }) { item ->
                TodoCardRow(item, showSubject = true, onTap = { editing = item }, onDone = { TodoStore.toggle(item) })
            }
        }

        // Missed
        if (missedItems.isNotEmpty()) {
            item { TodoSectionHeader("Missed") }
            items(missedItems, key = { "ms-${it.id}" }) { item ->
                TodoCardRow(item, showSubject = true, onTap = { editing = item }, onDone = { TodoStore.toggle(item) })
            }
        }
    }

    if (adding) {
        TodoEditor(
            initial = null,
            fixedCourseId = null,
            defaultDue = defaultDueForSelected,
            onSave = { TodoStore.add(it) },
            onDelete = null,
            onDismiss = onAddClosed
        )
    }
    editing?.let { e ->
        TodoEditor(
            initial = e,
            fixedCourseId = null,
            defaultDue = null,
            onSave = { TodoStore.update(it) },
            onDelete = { TodoStore.delete(e) },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun TodoSectionHeader(title: String, modifier: Modifier = Modifier) {
    T(title, Theme.txt.copy(alpha = 0.85f), 16, FontWeight.SemiBold, modifier.padding(start = 2.dp))
}

@Composable
private fun TodoCalendarCard(
    displayedMonth: Long,
    selectedDate: Long,
    dueDayKeys: Set<Int>,
    onMonthChange: (Long) -> Unit,
    onSelectDate: (Long) -> Unit,
    onJumpToday: () -> Unit
) {
    val weekdays = listOf("M", "T", "W", "T", "F", "S", "S")
    val todayKey = dayKey(System.currentTimeMillis())
    val selectedKey = dayKey(selectedDate)

    val cells = remember(displayedMonth) {
        val cal = Calendar.getInstance().apply { timeInMillis = displayedMonth }
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val weekday = cal.get(Calendar.DAY_OF_WEEK) // 1 = Sun ... 7 = Sat
        val leadingBlanks = (weekday + 5) % 7
        val out = mutableListOf<Long?>()
        repeat(leadingBlanks) { out.add(null) }
        for (d in 1..maxDay) {
            cal.set(Calendar.DAY_OF_MONTH, d)
            out.add(cal.timeInMillis)
        }
        while (out.size % 7 != 0) out.add(null)
        out
    }

    Column(
        Modifier.fillMaxWidth().glowCard(radius = 16.dp).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T(
                todoMonthYearText(displayedMonth), Theme.txt, 19, FontWeight.Bold,
                modifier = Modifier.weight(1f).clickable(onClick = onJumpToday)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CalendarNavButton(Icons.Filled.ChevronLeft, "Previous month") {
                    val c = Calendar.getInstance().apply {
                        timeInMillis = displayedMonth; add(Calendar.MONTH, -1)
                    }
                    onMonthChange(startOfMonthMillis(c.timeInMillis))
                }
                CalendarNavButton(Icons.Filled.ChevronRight, "Next month") {
                    val c = Calendar.getInstance().apply {
                        timeInMillis = displayedMonth; add(Calendar.MONTH, 1)
                    }
                    onMonthChange(startOfMonthMillis(c.timeInMillis))
                }
            }
        }

        // Weekday labels + divider
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                weekdays.forEach { w ->
                    T(w, Theme.muted, 11, FontWeight.Medium, Modifier.weight(1f), align = TextAlign.Center)
                }
            }
            HorizontalDivider(thickness = 1.dp, color = Theme.line)
        }

        // Weeks grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { ms ->
                        Box(Modifier.weight(1f).height(40.dp), contentAlignment = Alignment.Center) {
                            if (ms != null) {
                                val c = Calendar.getInstance().apply { timeInMillis = ms }
                                val day = c.get(Calendar.DAY_OF_MONTH)
                                val w = c.get(Calendar.DAY_OF_WEEK)
                                val isWeekend = (w == Calendar.SUNDAY || w == Calendar.SATURDAY)
                                val k = dayKey(ms)
                                val isSelected = k == selectedKey
                                val isToday = k == todayKey
                                val hasTask = k in dueDayKeys

                                Box(
                                    Modifier.size(38.dp)
                                        .clip(CircleShape)
                                        .then(
                                            when {
                                                isSelected -> Modifier
                                                    .shadow(6.dp, CircleShape, ambientColor = Theme.accent.copy(alpha = 0.35f), spotColor = Theme.accent.copy(alpha = 0.35f))
                                                    .background(Theme.accent, CircleShape)
                                                isToday -> Modifier.border(1.2.dp, Theme.accent.copy(alpha = 0.55f), CircleShape)
                                                else -> Modifier
                                            }
                                        )
                                        .clickable { onSelectDate(ms) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    T(
                                        "$day",
                                        color = when {
                                            isSelected -> Theme.onAccent
                                            isToday -> Theme.accent
                                            isWeekend -> Theme.muted
                                            else -> Theme.txt
                                        },
                                        size = 14,
                                        weight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (hasTask) {
                                        Box(
                                            Modifier.align(Alignment.BottomCenter)
                                                .padding(bottom = if (isSelected) 4.dp else 1.dp)
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) Theme.onAccent else Theme.accent)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarNavButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp)
            .clip(CircleShape)
            .background(Theme.surface2)
            .border(1.dp, Theme.line, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Theme.accent, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun TodoCardRow(item: TodoItem, showSubject: Boolean, onTap: () -> Unit, onDone: () -> Unit) {
    val kind = TodoKind.of(item.kind)
    val now = System.currentTimeMillis() / 1000
    val overdue = item.due < now
    val metaLine = if (showSubject && !item.courseName.isNullOrBlank()) {
        if (kind == TodoKind.OTHER) item.courseName else "${item.courseName}, ${kind.title}"
    } else kind.title

    Row(
        Modifier.fillMaxWidth().glowCard(radius = 14.dp).clickable(onClick = onTap).padding(15.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            Icons.Filled.RadioButtonUnchecked,
            "Mark done",
            tint = Theme.accent,
            modifier = Modifier.size(26.dp).clip(CircleShape).clickable(onClick = onDone)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(item.title, Theme.txt, 16, FontWeight.SemiBold)
            item.notes?.takeIf { it.isNotBlank() }?.let {
                T(it, Theme.muted, 13, maxLines = 3)
            }
            T(metaLine, Theme.accent.copy(alpha = 0.9f), 12)
            T(
                "${kind.dueLabel} ${todoDueText(item.due)}",
                if (overdue) Tone.red else Theme.accent.copy(alpha = 0.85f),
                12
            )
        }
    }
}

@Composable
private fun TodoHistoryContent(history: List<TodoItem>) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (history.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                    T("Finished to-dos will show up here.", Theme.muted, 13)
                }
            }
        } else {
            item {
                Column(Modifier.fillMaxWidth().glowCard()) {
                    history.forEachIndexed { idx, item ->
                        Row(
                            Modifier.fillMaxWidth()
                                .then(if (idx < history.lastIndex) Modifier.bottomLine() else Modifier)
                                .padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                T(item.title, Theme.muted, 15, strike = true)
                                item.notes?.takeIf { it.isNotBlank() }?.let { T(it, Theme.muted, 12, maxLines = 2) }
                                item.courseName?.let { T(it, Theme.muted, 12) }
                                T("Done ${todoDueText(item.completedAt ?: item.due)}", Theme.muted, 11)
                            }
                            IconButton({ TodoStore.toggle(item) }, Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Undo, "Restore", tint = Theme.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Course page > To-Do tab (keeps existing signature used by CourseScreens.kt)

private enum class TodoTab(val label: String) { TODO("To do"), HISTORY("History") }

@Composable
fun TodoList(courseId: Int?, adding: Boolean = false, onAddClosed: () -> Unit = {}) {
    var tab by remember { mutableStateOf(TodoTab.TODO) }
    var editing by remember { mutableStateOf<TodoItem?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<TodoItem?>(null) }
    val now = System.currentTimeMillis() / 1000
    val all = TodoStore.items.filter { it.deleted != true && (courseId == null || it.courseId == courseId) }
    val todo = all.filter { it.completedAt == null }.sortedBy { it.due }
    val done = all.filter { it.completedAt != null }.sortedByDescending { it.completedAt }
    val shown = if (tab == TodoTab.TODO) todo else done

    LaunchedEffect(Unit) { TodoStore.visible() }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TextTabs(TodoTab.values().toList(), tab, { it.label }, { tab = it }) { t ->
                        val n = if (t == TodoTab.TODO) todo.size else done.size
                        if (n > 0) CountBadge(n)
                    }
                }
                if (courseId != null) T(
                    "+ Add", Theme.accent, 15, FontWeight.SemiBold,
                    Modifier.clickable { showAdd = true }.padding(8.dp)
                )
            }
        }
        if (shown.isEmpty()) item {
            T(if (tab == TodoTab.TODO) "Nothing to do. Tap + to add something." else "Nothing completed yet.", Theme.muted)
        }
        items(shown, key = { it.id }) { i ->
            if (i.completedAt == null) {
                TodoCardRow(i, showSubject = courseId == null, onTap = { viewing = i }, onDone = { TodoStore.toggle(i) })
            } else {
                Row(
                    Modifier.fillMaxWidth().glowCard(radius = 14.dp).clickable { viewing = i }.padding(15.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Filled.CheckCircle, "Done", tint = Theme.accent,
                        modifier = Modifier.size(26.dp).clip(CircleShape).clickable { TodoStore.toggle(i) }
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        T(i.title, Theme.muted, 15, FontWeight.Medium, strike = true)
                        T("Done ${todoDueText(i.completedAt)}", Theme.muted, 12)
                    }
                }
            }
        }
    }

    if (adding || showAdd) {
        TodoEditor(null, courseId, null, onSave = { TodoStore.add(it) }, onDelete = null,
            onDismiss = { showAdd = false; onAddClosed() })
    }
    viewing?.let { v ->
        val cur = TodoStore.items.firstOrNull { it.id == v.id && it.deleted != true } ?: v
        val kind = TodoKind.of(cur.kind)
        val overdue = cur.completedAt == null && cur.due < now
        AlertDialog(
            onDismissRequest = { viewing = null }, containerColor = Theme.surface2,
            title = { T(cur.title, Theme.txt, 18, FontWeight.SemiBold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(kind.icon, null, tint = Theme.accent, modifier = Modifier.size(16.dp))
                        T(kind.title, Theme.accent, 13)
                    }
                    T("${kind.dueLabel} ${todoDueText(cur.due)}", if (overdue) Tone.red else Theme.muted, 13)
                    cur.notes?.takeIf { it.isNotBlank() }?.let { T(it, Theme.txt, 15) }
                }
            },
            confirmButton = {
                Row {
                    TextButton({ editing = cur; viewing = null }) { Text("Edit", color = Theme.accent) }
                    TextButton({ TodoStore.toggle(cur); viewing = null }) {
                        Text(if (cur.completedAt == null) "Mark as done" else "Mark as not done", color = Theme.accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = { TextButton({ viewing = null }) { Text("Close", color = Theme.muted) } }
        )
    }
    editing?.let { e ->
        TodoEditor(e, courseId, null, onSave = { TodoStore.update(it) }, onDelete = { TodoStore.delete(e) },
            onDismiss = { editing = null })
    }
}

// MARK: - Editor

@Composable
private fun TodoEditor(
    initial: TodoItem?,
    fixedCourseId: Int?,
    defaultDue: Long?,
    onSave: (TodoItem) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var kind by remember { mutableStateOf(TodoKind.of(initial?.kind ?: "work")) }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var courseId by remember { mutableStateOf(initial?.courseId ?: fixedCourseId) }
    var courseName by remember { mutableStateOf(initial?.courseName) }
    var due by remember {
        mutableStateOf(
            initial?.due ?: defaultDue ?: endOfDay(toUtcMillis(System.currentTimeMillis() / 1000 + 86400))
        )
    }
    var pickDate by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { CourseCatalog.loadIfNeeded() }
    LaunchedEffect(CourseCatalog.courses, courseId) {
        if (courseName == null) courseId?.let { id ->
            CourseCatalog.courses.firstOrNull { it.id == id }?.let { courseName = it.subjectName }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Theme.surface2,
        title = { T(if (initial == null) "New to-do" else "Edit to-do", Theme.txt, 17, FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                T("Type", Theme.muted, 11, FontWeight.Medium)
                TodoKind.values().toList().chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { k ->
                            val on = kind == k
                            Row(
                                Modifier.weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (on) Theme.accent else Theme.surface)
                                    .border(1.dp, if (on) Theme.accent else Theme.line, RoundedCornerShape(10.dp))
                                    .clickable { kind = k }
                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(k.icon, null, tint = if (on) Theme.onAccent else Theme.txt, modifier = Modifier.size(16.dp))
                                T(k.title, if (on) Theme.onAccent else Theme.txt, 12, FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
                T("Subject", Theme.muted, 11, FontWeight.Medium)
                Box {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(Theme.surface)
                            .border(1.dp, Theme.line, RoundedCornerShape(10.dp))
                            .clickable { menu = true }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        T(courseName ?: "Subject (optional)", if (courseName == null) Theme.muted else Theme.txt, 14,
                            modifier = Modifier.weight(1f), maxLines = 1)
                        Icon(Icons.Filled.ExpandMore, null, tint = Theme.accent)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ T("None") }, { courseId = fixedCourseId; courseName = null; menu = false })
                        CourseCatalog.courses.forEach { c ->
                            DropdownMenuItem({ T(c.subjectName) }, { courseId = c.id; courseName = c.subjectName; menu = false })
                        }
                    }
                }
                T("What to do", Theme.muted, 11, FontWeight.Medium)
                AppField(title, { title = it }, kind.placeholder, Modifier.fillMaxWidth(), container = Theme.surface)
                T(kind.dueLabel, Theme.muted, 11, FontWeight.Medium)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(Theme.surface)
                        .border(1.dp, Theme.line, RoundedCornerShape(10.dp))
                        .clickable { pickDate = true }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Event, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    T(todoDueText(due), Theme.txt, 14)
                }
                T("Description (optional)", Theme.muted, 11, FontWeight.Medium)
                AppField(notes, { notes = it }, "Add details, links, page numbers\u2026", Modifier.fillMaxWidth(),
                    singleLine = false, minLines = 2, container = Theme.surface)
                onDelete?.let { del ->
                    T("Delete", Tone.red, 14, FontWeight.Medium, Modifier.clickable { del(); onDismiss() }.padding(vertical = 4.dp))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                val base = initial ?: TodoItem(title = title.trim(), due = due)
                onSave(
                    base.copy(
                        title = title.trim(), kind = kind.key, courseId = courseId,
                        courseName = courseName, due = due, notes = notes.trim().ifEmpty { null }
                    )
                )
                onDismiss()
            }) { Text("Save", color = if (title.isNotBlank()) Theme.accent else Theme.muted, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Theme.muted) } }
    )

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = toUtcMillis(due))
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = { TextButton({ state.selectedDateMillis?.let { due = endOfDay(it) }; pickDate = false }) { Text("OK") } },
            dismissButton = { TextButton({ pickDate = false }) { Text("Cancel") } }
        ) { DatePicker(state) }
    }
}
