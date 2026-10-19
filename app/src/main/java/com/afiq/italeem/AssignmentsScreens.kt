@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

// MARK: - Filters

enum class AssignFilter(val label: String) { TODO("To do"), OVERDUE("Overdue"), SUBMITTED("Submitted"), ALL("All") }

// How far ahead the "To do" list (and the tab badge) looks
enum class AssignRange(val key: String, val title: String) {
    WEEK("7d", "7 days"), MONTH("30d", "30 days"), THREE_MONTHS("3m", "3 months"), SIX_MONTHS("6m", "6 months");

    /** Unix time of the end of the window, counted from now */
    fun end(): Long {
        val c = Calendar.getInstance()
        when (this) {
            WEEK -> c.add(Calendar.DAY_OF_YEAR, 7)
            MONTH -> c.add(Calendar.DAY_OF_YEAR, 30)
            THREE_MONTHS -> c.add(Calendar.MONTH, 3)
            SIX_MONTHS -> c.add(Calendar.MONTH, 6)
        }
        return c.timeInMillis / 1000
    }
}

// MARK: - Model

class AssignItem(val a: Assign, val courseId: Int, val courseName: String, val status: StatusResp?) {
    val id get() = a.id
    val due: Long get() = a.duedate ?: 0L
    val subStatus: String get() = status?.lastattempt?.submission?.status ?: ""
    val grade: String get() = (status?.feedback?.gradefordisplay ?: "").plainText
    val graded: Boolean get() = status?.lastattempt?.gradingstatus == "graded" || grade.isNotEmpty()
    val submitted: Boolean get() = subStatus == "submitted" || graded

    fun overdue(now: Long) = !submitted && due > 0 && due < now

    // To do = not submitted, not overdue, due date inside the chosen window.
    // Items without a due date only appear under "All".
    fun matches(f: AssignFilter, now: Long, limit: Long): Boolean = when (f) {
        AssignFilter.TODO -> !submitted && !overdue(now) && due > 0 && due <= limit
        AssignFilter.OVERDUE -> overdue(now)
        AssignFilter.SUBMITTED -> submitted
        AssignFilter.ALL -> true
    }
}

// Owned by the root so the tab badge is correct from launch, before the tab is ever opened.
class AssignmentsModel {
    var items by mutableStateOf<List<AssignItem>>(emptyList())
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    var filter by mutableStateOf(AssignFilter.TODO)
    var range by mutableStateOf(AssignRange.MONTH)
        private set
    private var running = false
    private var rangeLoaded = false

    fun reset() { items = emptyList(); loading = true; error = null; filter = AssignFilter.TODO; running = false }

    fun chooseRange(r: AssignRange) {
        range = r
        Prefs.plain.edit().putString("assignRange", r.key).apply()
    }

    private fun ensureRange() {
        if (rangeLoaded) return
        rangeLoaded = true
        val k = Prefs.plain.getString("assignRange", null)
        range = AssignRange.values().firstOrNull { it.key == k } ?: AssignRange.MONTH
    }

    private val now: Long get() = System.currentTimeMillis() / 1000

    fun count(f: AssignFilter): Int {
        ensureRange()
        val lim = range.end(); val n = now
        return items.count { it.matches(f, n, lim) }
    }

    // Number shown on the tab icon: to-do assignments due inside the selected range
    val badgeCount: Int get() = count(AssignFilter.TODO)

    fun list(f: AssignFilter): List<AssignItem> {
        ensureRange()
        val lim = range.end(); val n = now
        val l = items.filter { it.matches(f, n, lim) }
        return when (f) {
            // soonest first, no-due-date last
            AssignFilter.TODO, AssignFilter.ALL -> l.sortedWith { x, y ->
                if (x.due == 0L && y.due == 0L) 0 else if (x.due == 0L) 1 else if (y.due == 0L) -1 else x.due.compareTo(y.due)
            }
            AssignFilter.OVERDUE, AssignFilter.SUBMITTED -> l.sortedByDescending { it.due }
        }
    }

    // One call for the course list, one for every assignment, then one status call per assignment (8 at a time).
    // Only the first load shows a spinner; later refreshes update quietly.
    suspend fun load(uid: Int) {
        val painting = kotlin.coroutines.coroutineContext[OfflineMode]?.cacheOnly == true
        if (running && !painting) return
        val owns = !running   // a saved-copy paint never takes over (or releases) a live load's "running" flag
        if (owns) running = true
        ensureRange()
        try {
            if (items.isEmpty()) loading = true
            error = null
            // Courses in progress, plus past ones: lecturers sometimes mark a running course as past.
            fun args(cls: String) = mapOf("classification" to cls, "limit" to 0, "offset" to 0, "sort" to "fullname")
            val cl = MoodleAPI.call<CourseList>("core_course_get_enrolled_courses_by_timeline_classification", args("inprogress"))
            val past = tryOrNull { MoodleAPI.call<CourseList>("core_course_get_enrolled_courses_by_timeline_classification", args("past")) }
            val courses = (cl.courses + (past?.courses ?: emptyList())).distinctBy { it.id }
            val names = courses.associate { it.id to it.fullname }
            if (courses.isEmpty()) { items = emptyList(); loading = false; return }

            val r = MoodleAPI.call<AssignResp>("mod_assign_get_assignments", mapOf("courseids" to courses.map { it.id }))
            val base = mutableListOf<Triple<Assign, Int, String>>()
            for (c in r.courses) for (a in c.assignments) base.add(Triple(a, c.id, names[c.id] ?: ""))

            val out = mutableListOf<AssignItem>()
            for (chunk in base.chunked(8)) {
                val part = coroutineScope {
                    chunk.map { (a, cid, cn) ->
                        async {
                            val s = tryOrNullSaved {
                                MoodleAPI.call<StatusResp>("mod_assign_get_submission_status", mapOf("assignid" to a.id, "userid" to uid))
                            }
                            AssignItem(a, cid, cn, s)
                        }
                    }.awaitAll()
                }
                out.addAll(part)
            }
            items = out
            Notifier.scheduleAssignments(out)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        } finally {
            if (owns) running = false
        }
        loading = false
    }
}

// MARK: - Assignments tab

@Composable
fun AssignmentsTabScreen(go: Go) {
    val app = LocalApp.current
    val model = app.assignments
    val uid = app.site?.userid ?: 0
    val now = System.currentTimeMillis() / 1000

    SavedFirstEffect(uid) { model.load(uid) }   // saved copy first, then live; also refreshes after coming back from an assignment

    val dayFmt = remember { DateFormat.getDateInstance(DateFormat.FULL) }
    val groups = remember(model.items, model.filter, model.range) {
        val out = mutableListOf<Pair<String, MutableList<AssignItem>>>()
        for (i in model.list(model.filter)) {
            val title = if (i.due == 0L) "No due date" else dayFmt.format(Date(i.due * 1000))
            if (out.isNotEmpty() && out.last().first == title) out.last().second.add(i) else out.add(title to mutableListOf(i))
        }
        out
    }

    Column(Modifier.fillMaxSize()) {
        TabTitle("Assignments")
        Refreshable(onRefresh = { model.load(uid) }, modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalTabBarInset.current), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                item {
                    TextTabs(AssignFilter.values().toList(), model.filter, { it.label }, { model.filter = it }) { f ->
                        val n = model.count(f)
                        if ((f == AssignFilter.TODO || f == AssignFilter.OVERDUE) && n > 0)
                            CountBadge(n, if (f == AssignFilter.OVERDUE) Tone.red else Theme.accent)
                    }
                }
                // Chooses how far ahead to look; drives the To do list and the number on the tab icon
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        T("DUE WITHIN", Theme.muted, 12)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (r in AssignRange.values()) {
                                val on = model.range == r
                                T(r.title, if (on) Theme.onAccent else Theme.txt, 13, FontWeight.SemiBold,
                                    Modifier.clip(CircleShape).background(if (on) Theme.accent else Theme.surface2)
                                        .clickable { model.chooseRange(r) }.padding(horizontal = 12.dp, vertical = 6.dp), maxLines = 1)
                            }
                        }
                    }
                }
                model.error?.let { e -> item { T(e, Theme.muted, 13) } }

                itemsIndexed(groups, key = { _, g -> g.first }) { _, g ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        T(g.first, Theme.muted, 13, FontWeight.SemiBold)
                        Column(Modifier.fillMaxWidth().glowCard()) {
                            g.second.forEach { i ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        go(AssignmentRoute(i.courseId, i.a.cmid, i.a.name,
                                            "${Site.URL}/mod/assign/view.php?id=${i.a.cmid}"))
                                    }.bottomLine().padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        T(i.a.name, Theme.txt, 15, FontWeight.Medium)
                                        T(i.courseName, Theme.muted, 12)
                                        if (i.due > 0) T("Due " + fmt(i.due), Theme.accent, 12)
                                    }
                                    Pill(i, now)
                                }
                            }
                        }
                    }
                }

                if (model.loading) item { Spinner() }
                else if (groups.isEmpty() && model.error == null) item {
                    T(if (model.filter == AssignFilter.TODO) "Nothing due in the next ${model.range.title}." else "Nothing here.", Theme.muted)
                }
            }
        }
    }
}

@Composable
private fun Pill(i: AssignItem, now: Long) {
    when {
        i.graded -> StatusPill(if (i.grade.isEmpty()) "Graded" else "Graded: ${i.grade}", Tone.blue)
        i.submitted -> StatusPill("Submitted", Tone.green)
        i.overdue(now) -> StatusPill("Overdue", Tone.red)
        i.subStatus == "draft" -> StatusPill("Draft", Tone.amber)
        else -> StatusPill("Not submitted", Theme.muted)
    }
}

// MARK: - Assignment screen with built-in submission (submit, edit, remove)

private fun String.capitalizedWords() =
    split(" ").joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }

@Composable
fun AssignmentScreen(courseId: Int, cmid: Int, name: String, url: String, onBack: () -> Unit, go: Go) {
    val app = LocalApp.current
    val uid = app.site?.userid ?: 0
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var assign by remember { mutableStateOf<Assign?>(null) }
    var status by remember { mutableStateOf<StatusResp?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    var textLoaded by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<File>() }
    val removedFiles = remember { mutableStateListOf<String>() }
    var confirmRemove by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var sharePick by remember { mutableStateOf<SharePick?>(null) }

    val subStatus = status?.lastattempt?.submission?.status ?: ""
    val canEdit = status?.lastattempt?.canedit ?: true
    val hasSubmission = subStatus in listOf("draft", "submitted", "reopened")
    val existingFiles: List<FileRef> =
        (status?.lastattempt?.submission?.plugins ?: emptyList()).filter { it.type == "file" }
            .flatMap { p -> (p.fileareas ?: emptyList()).flatMap { it.files ?: emptyList() } }

    /** Submitted files the share sheet can offer */
    val shareableFiles = existingFiles.filter { it.fileurl != null }.map { ShareItem(it.key, it.filename ?: "File", it.fileurl) }

    fun savedText(s: StatusResp?): String? =
        (s?.lastattempt?.submission?.plugins ?: emptyList()).firstOrNull { it.type == "onlinetext" }
            ?.editorfields?.firstOrNull()?.text

    suspend fun loadStatus(a: Assign) {
        val s = tryOrNullSaved { MoodleAPI.call<StatusResp>("mod_assign_get_submission_status", mapOf("assignid" to a.id, "userid" to uid)) }
        status = s
        if (!textLoaded) {
            savedText(s)?.let { text = it.plainText }
            textLoaded = true
        }
    }

    suspend fun loadAssign() {
        try {
            val r = MoodleAPI.call<AssignResp>("mod_assign_get_assignments", mapOf("courseids" to listOf(courseId)))
            assign = r.courses.firstOrNull()?.assignments?.firstOrNull { it.cmid == cmid }
            assign?.let { loadStatus(it) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
        loading = false
    }
    SavedFirstEffect(Unit) { loadAssign() }

    // a queued change reached the site (see OfflineQueue): show the new state
    LaunchedEffect(OfflineQueue.sentTick) { if (OfflineQueue.sentTick > 0) assign?.let { loadStatus(it) } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        scope.launch {
            for (u in uris) {
                val f = withContext(Dispatchers.IO) { copyToCache(ctx, u) }
                if (f != null) picked.add(f) else message = "Couldn't read that file"
            }
        }
    }

    fun save(a: Assign, submit: Boolean) {
        scope.launch {
            busy = true; message = null
            val keep = existingFiles.filter { it.key !in removedFiles }
            // The same job object is used for a normal tap and for the offline queue
            val job = SubmissionJob(
                kind = JobKind.SAVE, assignId = a.id, name = a.name, due = a.duedate, userid = uid,
                text = if (a.enabled("onlinetext")) text else null, submit = submit,
                // Saving files replaces the whole file area, so it is rebuilt when files were added or removed
                rebuildFiles = a.enabled("file") && (picked.isNotEmpty() || removedFiles.isNotEmpty()),
                keep = keep.mapNotNull { f -> f.fileurl?.let { KeptFile(f.filename ?: "file", it) } }
            )
            try {
                MoodleAPI.runJob(job, picked.toList())
                picked.clear(); removedFiles.clear()
                message = if (submit) "Submitted for grading."
                    else if (hasSubmission) "Changes saved."
                    else if (a.submissiondrafts == 1) "Draft saved." else "Submitted."
                loadStatus(a)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (OfflineQueue.shouldQueue(e)) {
                    OfflineQueue.enqueue(job, picked.toList())
                    picked.clear(); removedFiles.clear()
                    message = "No internet. Saved on your phone, it will be sent automatically."
                } else message = e.message
            }
            busy = false
        }
    }

    fun removeSubmission(a: Assign) {
        scope.launch {
            busy = true; message = null
            val job = SubmissionJob(kind = JobKind.REMOVE, assignId = a.id, name = a.name, due = a.duedate, userid = uid,
                hasText = a.enabled("onlinetext"), hasFiles = a.enabled("file"))
            try {
                MoodleAPI.runJob(job, emptyList())
                picked.clear(); removedFiles.clear()
                text = ""; textLoaded = false
                message = "Submission removed."
                loadStatus(a)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (OfflineQueue.shouldQueue(e)) {
                    OfflineQueue.enqueue(job, emptyList())
                    message = "No internet. The removal will be sent automatically."
                } else message = e.message
            }
            busy = false
        }
    }

    DetailScaffold(name, onBack) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            error?.let { T(it, Theme.muted, 13) }
            val a = assign
            if (a != null) {
                // info card
                val grading = (status?.lastattempt?.gradingstatus ?: "-").replace("notgraded", "Not graded").capitalizedWords()
                val submission = (subStatus.ifEmpty { "-" }).capitalizedWords()
                val grade = status?.feedback?.gradefordisplay ?: ""
                Column(Modifier.fillMaxWidth().glowCard()) {
                    InfoRow("Due", fmt(a.duedate))
                    InfoRow("Submission status", submission)
                    InfoRow("Grading status", grading)
                    if (grade.isNotEmpty()) InfoRow("Grade", grade.plainText)
                }
                a.intro?.takeIf { it.plainText.isNotEmpty() }?.let {
                    HT(it, Theme.txt, modifier = Modifier.fillMaxWidth().glowCard().padding(16.dp))
                }
                // lecturer's attached files (same as the "attachments" shown on the Moodle website)
                val intro = (a.introattachments ?: emptyList()).filter { it.fileurl != null }
                if (intro.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().glowCard().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            T("ATTACHMENTS", Theme.muted, 12)
                            intro.forEach { f ->
                                Row(Modifier.fillMaxWidth().clickable {
                                    f.fileurl?.let { go(FileRoute(MoodleAPI.fileURL(it), f.filename ?: "File")) }
                                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Filled.Description, null, tint = Theme.accent)
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        T(f.filename ?: "File", Theme.accent, maxLines = 2)
                                        f.timemodified?.takeIf { it > 0 }?.let { T(fmt(it), Theme.muted, 12) }
                                    }
                                }
                            }
                        }
                        ShareButton("Share files") { showShare = true }
                    }
                }

                // submission card
                val fileOn = a.enabled("file")
                val textOn = a.enabled("onlinetext")
                Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    T("SUBMISSION", Theme.muted, 12)
                    QueuedNote(a.id)
                    if (!(fileOn || textOn)) {
                        T("This assignment doesn't accept online submissions.", Theme.muted)
                    } else if (!canEdit) {
                        T("Submission is locked.", Theme.muted)
                        existingFiles.forEach { f ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.weight(1f).clickable { f.fileurl?.let { go(FileRoute(MoodleAPI.fileURL(it), f.filename ?: "File")) } },
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.Description, null, tint = Theme.accent)
                                    T(f.filename ?: "File", Theme.txt, maxLines = 1)
                                }
                                if (f.fileurl != null) ShareButton("Share submitted files") { sharePick = SharePick(shareableFiles, setOf(f.key)) }
                            }
                        }
                    } else {
                        if (fileOn) {
                            existingFiles.forEach { f ->
                                val removed = f.key in removedFiles
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        Modifier.weight(1f).then(if (!removed) Modifier.clickable {
                                            f.fileurl?.let { go(FileRoute(MoodleAPI.fileURL(it), f.filename ?: "File")) }
                                        } else Modifier),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Description, null, tint = if (removed) Theme.muted else Theme.accent)
                                        T(f.filename ?: "File", if (removed) Theme.muted else Theme.txt, maxLines = 1, strike = removed)
                                    }
                                    if (!removed && f.fileurl != null) {
                                        ShareButton("Share submitted files") { sharePick = SharePick(shareableFiles, setOf(f.key)) }
                                    }
                                    IconButton({ if (removed) removedFiles.remove(f.key) else removedFiles.add(f.key) }) {
                                        Icon(if (removed) Icons.Filled.Undo else Icons.Filled.Delete, if (removed) "Undo" else "Remove",
                                            tint = if (removed) Theme.accent else Tone.red.copy(alpha = 0.85f))
                                    }
                                }
                            }
                            picked.toList().forEach { f ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.NoteAdd, null, tint = Theme.accent)
                                    T(f.name, Theme.txt, maxLines = 1, modifier = Modifier.weight(1f))
                                    IconButton({ picked.remove(f) }) { Icon(Icons.Filled.Cancel, "Remove", tint = Theme.muted) }
                                }
                            }
                            Row(Modifier.clickable { picker.launch(arrayOf("*/*")) }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.AttachFile, null, tint = Theme.accent)
                                T("Add file", Theme.accent)
                            }
                            if (removedFiles.isNotEmpty()) T("${removedFiles.size} file(s) will be removed when you save.", Theme.muted, 12)
                        }
                        if (textOn) {
                            AppField(text, { text = it }, "", Modifier.fillMaxWidth(), singleLine = false, minLines = 6,
                                container = Theme.surface2)
                        }
                        message?.let { T(it, Theme.accent, 13) }

                        val usesDrafts = a.submissiondrafts == 1
                        val canSubmitDraft = subStatus == "draft" || status?.lastattempt?.cansubmit == true
                        val saveLabel = if (hasSubmission) (if (usesDrafts) "Save changes" else "Update submission")
                                        else (if (usesDrafts) "Save draft" else "Submit")
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AccentButton(saveLabel, enabled = !busy, modifier = Modifier.weight(1f)) { save(a, false) }
                            if (usesDrafts && canSubmitDraft) {
                                QuietButton("Submit for grading", enabled = !busy, modifier = Modifier.weight(1f)) { save(a, true) }
                            }
                        }
                        if (hasSubmission) QuietButton("Remove submission", Tone.red.copy(alpha = 0.85f), enabled = !busy,
                            modifier = Modifier.fillMaxWidth()) { confirmRemove = true }
                        if (busy) Spinner()
                    }
                }
            }
            T("Open on website", Theme.accent, 15,
                modifier = Modifier.clickable { go(WebRoute(url.ifEmpty { Site.URL }, name)) }.padding(vertical = 4.dp))
            if (loading) Spinner()
        }
    }

    if (showShare) {
        val items = (assign?.introattachments ?: emptyList()).filter { it.fileurl != null }
            .map { ShareItem(it.key, it.filename ?: "File", it.fileurl) }
        if (items.isNotEmpty()) SharePickerSheet(items) { showShare = false }
    }
    sharePick?.let { p -> SharePickerSheet(p.items, p.selected) { sharePick = null } }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            containerColor = Theme.surface2,
            title = { T("Remove your submission?", Theme.txt, 17, FontWeight.SemiBold) },
            text = { T("Your submitted files and text will be deleted. You can submit again while the assignment is still open.", Theme.muted, 14) },
            confirmButton = {
                TextButton({ confirmRemove = false; assign?.let { removeSubmission(it) } }) {
                    Text("Remove submission", color = Tone.red)
                }
            },
            dismissButton = { TextButton({ confirmRemove = false }) { Text("Cancel", color = Theme.accent) } }
        )
    }
}

@Composable
private fun InfoRow(k: String, v: String) {
    // Red Dead's Zilla Slab is wider than the other fonts: a wider label column plus a gap keeps "Submission status" off the value
    Row(Modifier.fillMaxWidth().bottomLine().padding(14.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        T(k, Theme.muted, modifier = Modifier.width(148.dp))
        T(v, Theme.txt, modifier = Modifier.weight(1f))
    }
}

/** Copies a picked document into the app cache so it can be uploaded like a normal file. */
private fun copyToCache(ctx: android.content.Context, uri: Uri): File? = try {
    var name = "file"
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0)?.let { name = it }
    }
    val dir = File(ctx.cacheDir, "pick-" + java.util.UUID.randomUUID()).apply { mkdirs() }
    val dest = File(dir, name.replace("/", "_"))
    ctx.contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } } ?: throw java.io.IOException()
    dest
} catch (e: Exception) { null }
