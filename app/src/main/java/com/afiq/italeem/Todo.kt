@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID

// MARK: - Subjects (Moodle "Section" courses)
//
// Every subject has two course pages on Moodle: a public one and one per class that has the word "Section" in its
// name. Only the "Section" ones are used for to-dos, and the word "Section" (plus the number) is hidden.

val Course.isSectionCourse: Boolean get() = fullname.contains("section", ignoreCase = true)

/** "SEM1 BICS 2306 Section 05 Software Engineering" -> "Software Engineering" */
val Course.subjectName: String get() = cleanSubject(fullname)

fun cleanSubject(s: String): String {
    var t = s.replace(Regex("\\bsection\\s*\\d*\\b", RegexOption.IGNORE_CASE), "")
    t = t.replace(Regex("^\\s*(SEM\\s*\\d+\\s+)?[A-Z]{2,6}\\s*\\d{3,4}\\b"), "")
    t = t.replace(Regex("\\s{2,}"), " ")
    t = t.trim { it.isWhitespace() || it in "-\u2013\u2014:,|()" }
    return t.ifEmpty { s }
}

/** The user's current "Section" courses, loaded once and shared (used by the subject pickers). */
object CourseCatalog {
    var courses by mutableStateOf<List<Course>>(emptyList())
        private set
    private var loaded = false

    suspend fun loadIfNeeded() { if (!loaded) reload() }

    suspend fun reload() {
        suspend fun fetch(cls: String): List<Course>? = tryOrNull {
            MoodleAPI.call<CourseList>("core_course_get_enrolled_courses_by_timeline_classification",
                mapOf("classification" to cls, "limit" to 0, "offset" to 0, "sort" to "fullname")).courses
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
    val courseName: String? = null,   // clean subject name, saved so history still reads well later
    val due: Long,                    // unix seconds
    val notes: String? = null,
    val created: Long = System.currentTimeMillis() / 1000,
    val completedAt: Long? = null,
    val updated: Long? = null,
    val syncMs: Long? = null,         // exact change time in ms, so merging with Drive / the website is precise
    val deleted: Boolean? = null
)

// MARK: - Store (saved on the phone, survives restarts)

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
        Notifier.scheduleTodos(items)   // reminders follow every change (new, edited, done, deleted)
    }

    fun visible(): List<TodoItem> { ensure(); return items.filter { it.deleted != true } }

    /** Every item including deleted ones (kept as hidden tombstones so a deletion reaches Drive and the website) */
    fun allItems(): List<TodoItem> { ensure(); return items }

    /** Newer data from Drive (does not trigger another upload) */
    fun applySync(list: List<TodoItem>) { ensure(); items = list; persist() }

    private fun stamp(i: TodoItem): TodoItem {
        val t = System.currentTimeMillis()
        return i.copy(updated = t / 1000, syncMs = t)
    }

    fun add(i: TodoItem) { ensure(); items = items + stamp(i); persist(); DriveSync.localChanged() }
    fun update(i: TodoItem) { ensure(); items = items.map { if (it.id == i.id) stamp(i) else it }; persist(); DriveSync.localChanged() }
    fun toggle(i: TodoItem) = update(i.copy(completedAt = if (i.completedAt == null) System.currentTimeMillis() / 1000 else null))
    fun delete(i: TodoItem) = update(i.copy(deleted = true))
}

// MARK: - Dates (the date picker works in UTC midnight; a to-do is due at the end of that local day)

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

// MARK: - Screens

private enum class TodoTab(val label: String) { TODO("To do"), HISTORY("History") }

@Composable
fun TodoScreen(onBack: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    DetailScaffold("To-Do List", onBack, actions = {
        IconButton({ adding = true }) { Icon(Icons.Filled.Add, "Add", tint = Theme.accent) }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) { TodoList(null, adding) { adding = false } }
    }
}

/** The to-do list (all subjects, or one course for the course page's To-Do tab). */
@Composable
fun TodoList(courseId: Int?, adding: Boolean = false, onAddClosed: () -> Unit = {}) {
    var tab by remember { mutableStateOf(TodoTab.TODO) }
    var editing by remember { mutableStateOf<TodoItem?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<TodoItem?>(null) }     // detail dialog (inside a course)
    val now = System.currentTimeMillis() / 1000
    val all = TodoStore.items.filter { it.deleted != true && (courseId == null || it.courseId == courseId) }
    val todo = all.filter { it.completedAt == null }.sortedBy { it.due }
    val done = all.filter { it.completedAt != null }.sortedByDescending { it.completedAt }
    val shown = if (tab == TodoTab.TODO) todo else done

    LaunchedEffect(Unit) { TodoStore.visible() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TextTabs(TodoTab.values().toList(), tab, { it.label }, { tab = it }) { t ->
                        val n = if (t == TodoTab.TODO) todo.size else done.size
                        if (n > 0) CountBadge(n)
                    }
                }
                if (courseId != null) T("+ Add", Theme.accent, 15, FontWeight.SemiBold,
                    Modifier.clickable { showAdd = true }.padding(8.dp))
            }
        }
        if (shown.isEmpty()) item {
            T(if (tab == TodoTab.TODO) "Nothing to do. Tap + to add something." else "Nothing completed yet.", Theme.muted)
        }
        items(shown, key = { it.id }) { i ->
            val kind = TodoKind.of(i.kind)
            val overdue = i.completedAt == null && i.due < now
            Row(Modifier.fillMaxWidth().glowCard().clickable { if (courseId != null) viewing = i else editing = i }.padding(14.dp),
                verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(if (i.completedAt != null) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, "Done",
                    tint = if (i.completedAt != null) Theme.accent else Theme.muted,
                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable { TodoStore.toggle(i) })
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    T(i.title, Theme.txt, 15, FontWeight.Medium, strike = i.completedAt != null)
                    i.courseName?.let { T(it, Theme.muted, 12) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(kind.icon, null, tint = Theme.muted, modifier = Modifier.size(14.dp))
                        T("${kind.dueLabel} ${fmt(i.due, time = false)}", if (overdue) Tone.red else Theme.accent, 12)
                    }
                    i.notes?.takeIf { it.isNotBlank() }?.let { T(it, Theme.muted, 12, maxLines = 3) }
                }
            }
        }
    }

    if (adding || showAdd) {
        TodoEditor(null, courseId, onSave = { TodoStore.add(it) }, onDelete = null,
            onDismiss = { showAdd = false; onAddClosed() })
    }
    // tapping an item inside a course: full description, mark as done, edit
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
                    T("${kind.dueLabel} ${fmt(cur.due, time = false)}", if (overdue) Tone.red else Theme.muted, 13)
                    cur.notes?.takeIf { it.isNotBlank() }?.let { T(it, Theme.txt, 15) }
                }
            },
            confirmButton = {
                Row {
                    TextButton({ editing = cur; viewing = null }) { Text("Edit", color = Theme.accent) }
                    TextButton({ TodoStore.toggle(cur); viewing = null }) {
                        Text(if (cur.completedAt == null) "Mark as done" else "Mark as not done", color = Theme.accent,
                            fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = { TextButton({ viewing = null }) { Text("Close", color = Theme.muted) } }
        )
    }
    editing?.let { e ->
        TodoEditor(e, courseId, onSave = { TodoStore.update(it) }, onDelete = { TodoStore.delete(e) },
            onDismiss = { editing = null })
    }
}

@Composable
private fun TodoEditor(
    initial: TodoItem?, fixedCourseId: Int?, onSave: (TodoItem) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var kind by remember { mutableStateOf(TodoKind.of(initial?.kind ?: "work")) }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var courseId by remember { mutableStateOf(initial?.courseId ?: fixedCourseId) }
    var courseName by remember { mutableStateOf(initial?.courseName) }
    var due by remember { mutableStateOf(initial?.due ?: endOfDay(toUtcMillis(System.currentTimeMillis() / 1000 + 86400))) }
    var pickDate by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { CourseCatalog.loadIfNeeded() }
    // when opened from a course page, take that subject's name
    LaunchedEffect(CourseCatalog.courses, courseId) {
        if (courseName == null) courseId?.let { id -> CourseCatalog.courses.firstOrNull { it.id == id }?.let { courseName = it.subjectName } }
    }

    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Theme.surface2,
        title = { T(if (initial == null) "New to-do" else "Edit to-do", Theme.txt, 17, FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppField(title, { title = it }, kind.placeholder, Modifier.fillMaxWidth(), container = Theme.surface)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (k in TodoKind.values()) Chip(k.title, kind == k, Modifier.weight(1f)) { kind = k }
                }
                Box {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Theme.line, RoundedCornerShape(12.dp))
                        .clickable { menu = true }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(courseName ?: "Subject (optional)", if (courseName == null) Theme.muted else Theme.txt, 15,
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
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Theme.line, RoundedCornerShape(12.dp))
                    .clickable { pickDate = true }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Event, null, tint = Theme.accent)
                    Spacer(Modifier.width(8.dp))
                    T("${kind.dueLabel} ${fmt(due, time = false)}", Theme.txt, 15)
                }
                AppField(notes, { notes = it }, "Notes (optional)", Modifier.fillMaxWidth(), singleLine = false, minLines = 2,
                    container = Theme.surface)
                onDelete?.let { del ->
                    T("Delete", Tone.red, 15, FontWeight.Medium, Modifier.clickable { del(); onDismiss() }.padding(vertical = 4.dp))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                val base = initial ?: TodoItem(title = title.trim(), due = due)
                onSave(base.copy(title = title.trim(), kind = kind.key, courseId = courseId, courseName = courseName,
                    due = due, notes = notes.trim().ifEmpty { null }))
                onDismiss()
            }) { Text("Save", color = if (title.isNotBlank()) Theme.accent else Theme.muted) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Theme.accent) } }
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
