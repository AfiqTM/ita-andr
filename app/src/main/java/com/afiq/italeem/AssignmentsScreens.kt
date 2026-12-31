@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale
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

enum class AssignmentMark(val label: String) {
    DONE("Done"),
    GROUPMATE("Submitted by Groupmate");

    companion object {
        fun key(uid: Int, id: Int) = "assignment.mark.$uid.$id"
        fun dateKey(key: String) = "$key.markedAt"
        fun get(uid: Int, id: Int): Pair<AssignmentMark?, Long> {
            val k = key(uid, id)
            val raw = Prefs.plain.getString(k, null) ?: return null to 0L
            val m = values().firstOrNull { it.label == raw || it.name == raw }
            return m to Prefs.plain.getLong(dateKey(k), 0L)
        }
        fun set(uid: Int, id: Int, mark: AssignmentMark?) {
            val k = key(uid, id)
            val e = Prefs.plain.edit()
            if (mark == null) {
                e.remove(k).remove(dateKey(k))
            } else {
                e.putString(k, mark.label).putLong(dateKey(k), System.currentTimeMillis() / 1000)
            }
            e.apply()
        }
    }
}

class AssignItem(
    val a: Assign,
    val courseId: Int,
    val courseName: String,
    val status: StatusResp?,
    val mark: AssignmentMark? = null,
    val markedAt: Long = 0L
) {
    val id get() = a.id
    val due: Long get() = a.duedate ?: 0L
    val subStatus: String get() = status?.lastattempt?.submission?.status ?: ""
    val grade: String get() = (status?.feedback?.gradefordisplay ?: "").plainText
    val graded: Boolean get() = status?.lastattempt?.gradingstatus == "graded" || grade.isNotEmpty()
    val submitted: Boolean get() = subStatus == "submitted" || graded
    val complete: Boolean get() = submitted || mark != null

    fun overdue(now: Long) = !complete && due > 0 && due < now

    // To do = not submitted, not overdue, due date inside the chosen window.
    // Items without a due date only appear under "All".
    fun matches(f: AssignFilter, now: Long, limit: Long): Boolean = when (f) {
        AssignFilter.TODO -> !complete && !overdue(now) && due > 0 && due <= limit
        AssignFilter.OVERDUE -> overdue(now)
        AssignFilter.SUBMITTED -> complete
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

    fun setMark(uid: Int, id: Int, mark: AssignmentMark?) {
        AssignmentMark.set(uid, id, mark)
        val nowSec = System.currentTimeMillis() / 1000
        items = items.map {
            if (it.id == id) AssignItem(it.a, it.courseId, it.courseName, it.status, mark, if (mark != null) nowSec else 0L)
            else it
        }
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
            val names = courses.associate { it.id to it.subjectName }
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
                            val (m, mt) = AssignmentMark.get(uid, a.id)
                            AssignItem(a, cid, cn, s, m, mt)
                        }
                    }.awaitAll()
                }
                out.addAll(part)
            }
            items = out
            for (item in out) ActivityCache.storeAssign(item.a.cmid, item.a, item.status)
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
    val filters = remember { AssignFilter.values().toList() }
    val pagerState = rememberPagerState(initialPage = model.filter.ordinal.coerceIn(0, filters.lastIndex)) { filters.size }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        val f = filters[pagerState.currentPage]
        if (model.filter != f) model.filter = f
    }

    Column(Modifier.fillMaxSize()) {
        TabTitle("Tasks")
        Column(
            Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            TextTabs(filters, model.filter, { it.label }, { f ->
                model.filter = f
                scope.launch { pagerState.animateScrollToPage(f.ordinal) }
            }) { f ->
                val n = model.count(f)
                if ((f == AssignFilter.TODO || f == AssignFilter.OVERDUE) && n > 0)
                    CountBadge(n, if (f == AssignFilter.OVERDUE) Tone.red else Theme.accent)
            }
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
            model.error?.let { e -> T(e, Theme.muted, 13) }
        }
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
            val f = filters[page]
            val groups = remember(model.items, f, model.range) {
                val out = mutableListOf<Pair<String, MutableList<AssignItem>>>()
                for (i in model.list(f)) {
                    val title = if (i.due == 0L) "No due date" else dayFmt.format(Date(i.due * 1000))
                    if (out.isNotEmpty() && out.last().first == title) out.last().second.add(i) else out.add(title to mutableListOf(i))
                }
                out
            }
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val fade = if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / 48f).coerceIn(0f, 1f)
            Refreshable(onRefresh = { model.load(uid) }, modifier = Modifier.fillMaxSize().headerTopFade(20.dp, fade)) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 16.dp + LocalTabBarInset.current),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    itemsIndexed(groups, key = { _, g -> "$f-${g.first}" }) { _, g ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            T(g.first, Theme.muted, 13, FontWeight.SemiBold)
                            Column(Modifier.fillMaxWidth().glowCard()) {
                                g.second.forEachIndexed { idx, i ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            go(AssignmentRoute(i.courseId, i.a.cmid, i.a.name,
                                                "${Site.URL}/mod/assign/view.php?id=${i.a.cmid}"))
                                        }.then(if (idx < g.second.lastIndex) Modifier.bottomLine() else Modifier).padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            T(i.a.name, Theme.txt, 15, FontWeight.Medium)
                                            T(i.courseName, Theme.muted, 12)
                                            if (i.due > 0) T("Due " + fmt(i.due), Theme.accent, 12)
                                        }
                                        AssignStatusPill(i, now)
                                    }
                                }
                            }
                        }
                    }

                    if (model.loading) item { AssignmentSkeletonView() }
                    else if (groups.isEmpty() && model.error == null) item {
                        T(if (f == AssignFilter.TODO) "Nothing due in the next ${model.range.title}." else "Nothing here.", Theme.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun AssignStatusPill(i: AssignItem, now: Long) {
    when {
        i.graded -> StatusPill(if (i.grade.isEmpty()) "Graded" else "Graded: ${i.grade}", Tone.blue)
        i.submitted -> StatusPill("Submitted", Tone.green)
        i.mark != null -> StatusPill(i.mark.label, Tone.green)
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

    val cached = remember(cmid) { ActivityCache.assignSnapshot(cmid) }
    var assign by remember { mutableStateOf<Assign?>(cached?.assign ?: ActivityCache.warmedAssign(cmid)) }
    var status by remember { mutableStateOf<StatusResp?>(cached?.status) }
    var loading by remember { mutableStateOf(cached == null) }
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
    var graderName by remember { mutableStateOf<String?>(null) }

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
        ActivityCache.storeAssign(cmid, a, s)
        val gid = s?.feedback?.grade?.grader ?: 0
        if (gid > 0 && graderName == null) {
            tryOrNull {
                MoodleAPI.call<List<UserProfileData>>(
                    "core_user_get_users_by_field",
                    mapOf("field" to "id", "values" to listOf(gid))
                ).firstOrNull()?.fullname
            }?.takeIf { it.isNotBlank() }?.let { graderName = it }
        }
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
                val (localMark, _) = remember(a.id, app.assignments.items) { AssignmentMark.get(uid, a.id) }
                val grade = (status?.feedback?.gradefordisplay ?: "").plainText
                val isSubmitted = subStatus == "submitted" || grade.isNotEmpty()
                val isDraft = subStatus == "draft"
                val isGraded = status?.lastattempt?.gradingstatus == "graded" || grade.isNotEmpty()
                val submittedTime = status?.lastattempt?.submission?.timemodified?.takeIf { (isSubmitted || isDraft) && it > 0 }

                // Exact iOS Progress Card (3-node timeline stepper + inline 2-choice Mark as done menu)
                AssignProgressCard(
                    dueTs = a.duedate ?: 0L,
                    submittedTime = submittedTime,
                    isSubmitted = isSubmitted,
                    isDraft = isDraft,
                    isGraded = isGraded,
                    grade = grade,
                    localMark = localMark,
                    canMark = uid > 0 && !isSubmitted && !isGraded,
                    onMark = { m -> app.assignments.setMark(uid, a.id, m) }
                )

                a.intro?.takeIf { it.plainText.isNotEmpty() }?.let {
                    HT(it, Theme.txt, modifier = Modifier.fillMaxWidth().assignCard().padding(16.dp))
                }
                // lecturer's attached files (matches iOS: tan full filename, no leading doc icon)
                val intro = (a.introattachments ?: emptyList()).filter { it.fileurl != null }
                if (intro.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().assignCard().padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            T("ATTACHMENTS", Theme.muted, 11, FontWeight.SemiBold)
                            intro.forEach { f ->
                                Column(
                                    Modifier.fillMaxWidth().clickable {
                                        f.fileurl?.let { go(FileRoute(MoodleAPI.fileURL(it), f.filename ?: "File")) }
                                    },
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    T(f.filename ?: "File", Theme.accent, 16, maxLines = 2)
                                    f.timemodified?.takeIf { it > 0 }?.let { T(fmt(it), Theme.muted, 12) }
                                }
                            }
                        }
                        ShareButton("Share files") { showShare = true }
                    }
                }

                // Feedback card (Grade, Graded on, Graded by, Feedback comments, Feedback files)
                val fb = status?.feedback
                val gradedDate = fb?.gradeddate?.takeIf { it > 0 } ?: fb?.grade?.timemodified?.takeIf { it > 0 }
                val feedbackComments = fb?.plugins?.firstOrNull { it.type == "comments" }
                    ?.editorfields?.firstOrNull()?.text?.plainText?.trim().orEmpty()
                val feedbackFiles = fb?.plugins?.filter { it.type == "file" }
                    ?.flatMap { p -> p.fileareas.orEmpty().flatMap { it.files.orEmpty() } }
                    ?.filter { it.fileurl != null }.orEmpty()
                val fbShareItems = feedbackFiles.map { ShareItem(it.key, it.filename ?: "File", it.fileurl) }
                if (isGraded || feedbackComments.isNotEmpty() || feedbackFiles.isNotEmpty()) {
                    val metaRows = buildList {
                        if (grade.isNotEmpty()) add(Triple("Grade", grade, Theme.accent))
                        if (gradedDate != null) add(Triple("Graded on", fmt(gradedDate), Theme.txt))
                        if (!graderName.isNullOrBlank()) add(Triple("Graded by", graderName!!, Theme.txt))
                    }
                    Column(Modifier.fillMaxWidth().assignCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        T("FEEDBACK", Theme.muted, 11, FontWeight.SemiBold, modifier = Modifier.padding(bottom = 10.dp))
                        metaRows.forEachIndexed { idx, (k, v, col) ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .then(if (idx < metaRows.lastIndex) Modifier.bottomLine() else Modifier)
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                T(k, Theme.muted, 14, modifier = Modifier.weight(1f))
                                T(v, col, 14, if (k == "Grade") FontWeight.Bold else FontWeight.SemiBold)
                            }
                        }
                        if (feedbackComments.isNotEmpty()) {
                            if (metaRows.isNotEmpty()) HorizontalDivider(color = Theme.softLine, thickness = 1.dp, modifier = Modifier.padding(vertical = 12.dp))
                            T("FEEDBACK COMMENTS", Theme.muted, 11, FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                            T(feedbackComments, Theme.txt, 14, FontWeight.SemiBold)
                        }
                        if (feedbackFiles.isNotEmpty()) {
                            if (metaRows.isNotEmpty() || feedbackComments.isNotEmpty()) HorizontalDivider(color = Theme.softLine, thickness = 1.dp, modifier = Modifier.padding(vertical = 12.dp))
                            T("FEEDBACK FILES", Theme.muted, 11, FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                feedbackFiles.forEach { f ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Column(
                                            Modifier.weight(1f).clickable {
                                                f.fileurl?.let { go(FileRoute(MoodleAPI.fileURL(it), f.filename ?: "File")) }
                                            },
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            T(f.filename ?: "File", Theme.accent, 15, maxLines = 2)
                                            (f.timemodified?.takeIf { it > 0 } ?: gradedDate)?.let {
                                                T(fmt(it), Theme.muted, 12)
                                            }
                                        }
                                        ShareButton("Share feedback files") { sharePick = SharePick(fbShareItems, setOf(f.key)) }
                                    }
                                }
                            }
                        }
                    }
                }

                // submission card
                val fileOn = a.enabled("file")
                val textOn = a.enabled("onlinetext")
                Column(Modifier.fillMaxWidth().assignCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    T("YOUR SUBMISSION", Theme.muted, 12, FontWeight.Normal)
                    QueuedNote(a.id)
                    if (!(fileOn || textOn)) {
                        T("This assignment doesn't accept online submissions.", Theme.muted)
                    } else if (!canEdit) {
                        T("Submission is locked.", Theme.muted)
                        existingFiles.forEach { f ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                T(
                                    f.filename ?: "File", Theme.txt, 16, maxLines = 2,
                                    modifier = Modifier.weight(1f).clickable { f.fileurl?.let { go(FileRoute(MoodleAPI.fileURL(it), f.filename ?: "File")) } }
                                )
                                if (f.fileurl != null) ShareButton("Share submitted files") { sharePick = SharePick(shareableFiles, setOf(f.key)) }
                            }
                        }
                    } else {
                        if (fileOn) {
                            existingFiles.forEach { f ->
                                val removed = f.key in removedFiles
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    T(
                                        f.filename ?: "File", if (removed) Theme.muted else Theme.txt, 16, maxLines = 2, strike = removed,
                                        modifier = Modifier.weight(1f).then(if (!removed) Modifier.clickable {
                                            f.fileurl?.let { go(FileRoute(MoodleAPI.fileURL(it), f.filename ?: "File")) }
                                        } else Modifier)
                                    )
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
                            // Full-width dashed Add file button matching iOS 1:1
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .drawBehind {
                                        val sw = 1.25.dp.toPx()
                                        val half = sw / 2f
                                        val r = 12.dp.toPx()
                                        drawRoundRect(
                                            color = Theme.accent.copy(alpha = 0.55f),
                                            topLeft = androidx.compose.ui.geometry.Offset(half, half),
                                            size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                                            cornerRadius = CornerRadius(r - half, r - half),
                                            style = Stroke(width = sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                                        )
                                    }
                                    .clickable { picker.launch(arrayOf("*/*")) }
                                    .padding(vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Filled.AttachFile, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                T("Add file", Theme.accent, 15, FontWeight.SemiBold)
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
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AccentButton(saveLabel, enabled = !busy, modifier = Modifier.fillMaxWidth()) { save(a, false) }
                            if (usesDrafts && canSubmitDraft) {
                                QuietButton("Submit for grading", enabled = !busy, modifier = Modifier.fillMaxWidth()) { save(a, true) }
                            }
                        }
                        if (hasSubmission) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(enabled = !busy) { confirmRemove = true }
                                    .padding(top = 4.dp, bottom = 2.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Delete, null, tint = Tone.red, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                T("Remove submission", Tone.red, 14, FontWeight.Medium)
                            }
                        }
                        if (busy) Spinner()
                    }
                }
            }
            T("Open on website", Theme.accent, 15,
                modifier = Modifier.clickable { go(WebRoute(url.ifEmpty { Site.URL }, name)) }.padding(vertical = 4.dp))
            if (loading && a == null) AssignmentSkeletonView()
            else if (loading) Spinner()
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

private fun assignFormatDuration(sec: Long): String {
    val d = sec / 86400
    val h = (sec % 86400) / 3600
    val m = (sec % 3600) / 60
    return when {
        d > 0 -> "$d day${if (d == 1L) "" else "s"} $h hr"
        h > 0 -> "$h hr $m min"
        else -> "${maxOf(1L, m)} min"
    }
}

@Composable
private fun AssignProgressCard(
    dueTs: Long,
    submittedTime: Long?,
    isSubmitted: Boolean,
    isDraft: Boolean,
    isGraded: Boolean,
    grade: String,
    localMark: AssignmentMark?,
    canMark: Boolean,
    onMark: (AssignmentMark?) -> Unit
) {
    val nowTs = System.currentTimeMillis() / 1000
    val isOverdue = !isSubmitted && localMark == null && dueTs > 0 && dueTs < nowTs
    val dateFmt = remember { SimpleDateFormat("d MMM yyyy", Locale.US) }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }

    val pillPair = when {
        isGraded -> "Graded" to Tone.green
        isSubmitted -> "Submitted" to Tone.green
        localMark != null -> localMark.label to Tone.green
        isDraft -> "Draft" to Tone.amber
        isOverdue -> "Overdue" to Tone.red
        else -> "Not Submitted" to Theme.muted
    }

    val line1Color = if (isSubmitted || isDraft) Theme.accent else Theme.line
    val line2Color = if (isGraded) Theme.accent else Theme.line
    val node1Filled = isSubmitted || isDraft
    val node1Stroke = if (isOverdue) Tone.red else Theme.accent
    val node2Filled = isGraded
    val node2Stroke = if (isSubmitted || isDraft) Theme.accent else if (isOverdue) Tone.red else Theme.line
    val node3Filled = isGraded
    val node3Stroke = Theme.line

    var markMenu by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().assignCard().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T("PROGRESS", Theme.muted, 12, modifier = Modifier.weight(1f))
            StatusPill(pillPair.first, pillPair.second)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 3-node horizontal timeline
            Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.Center) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(0.5f))
                    Box(Modifier.weight(1f).height(2.dp).background(line1Color))
                    Box(Modifier.weight(1f).height(2.dp).background(line2Color))
                    Spacer(Modifier.weight(0.5f))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    listOf(node1Filled to node1Stroke, node2Filled to node2Stroke, node3Filled to node3Stroke).forEach { (filled, stroke) ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(13.dp)
                                    .clip(CircleShape)
                                    .background(if (filled) Theme.accent else Theme.surface)
                                    .then(if (!filled) Modifier.border(2.dp, stroke, CircleShape) else Modifier)
                            )
                        }
                    }
                }
            }

            // 3 aligned columns
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                // Column 1: Submitted / Draft / Not Submitted + inline Mark as done menu
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    T(
                        if (isSubmitted) "Submitted" else if (isDraft) "Draft" else "Not Submitted",
                        if (isSubmitted || isDraft) Theme.txt else Theme.muted,
                        14, FontWeight.SemiBold, align = TextAlign.Center
                    )
                    if (submittedTime != null && submittedTime > 0) {
                        val d = Date(submittedTime * 1000)
                        T(dateFmt.format(d), Theme.muted, 11)
                        T(timeFmt.format(d), Theme.muted, 11)
                    } else if (canMark) {
                        Box {
                            T(
                                localMark?.label ?: "Mark as done",
                                if (localMark == null) Theme.accent else Tone.green,
                                13, FontWeight.Medium, align = TextAlign.Center,
                                modifier = Modifier.clickable { markMenu = true }.padding(vertical = 2.dp)
                            )
                            DropdownMenu(expanded = markMenu, onDismissRequest = { markMenu = false }) {
                                AssignmentMark.values().forEach { mark ->
                                    DropdownMenuItem(
                                        text = { T(mark.label, Theme.txt, 14) },
                                        onClick = { markMenu = false; onMark(mark) }
                                    )
                                }
                                if (localMark != null) {
                                    DropdownMenuItem(
                                        text = { T("Clear mark", Theme.muted, 14) },
                                        onClick = { markMenu = false; onMark(null) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Column 2: Due
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    T("Due", Theme.txt, 14, FontWeight.SemiBold)
                    if (dueTs > 0) {
                        val d = Date(dueTs * 1000)
                        T(dateFmt.format(d), Theme.muted, 11)
                        T(timeFmt.format(d), Theme.muted, 11)
                    } else {
                        T("No due date", Theme.muted, 11)
                    }
                }

                // Column 3: Graded / Not graded
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    T(
                        if (isGraded) "Graded" else "Not graded",
                        if (isGraded) Theme.txt else Theme.muted,
                        14, FontWeight.SemiBold
                    )
                    if (isGraded) {
                        if (grade.isNotEmpty()) T(grade, Theme.accent, 11, FontWeight.SemiBold, align = TextAlign.Center)
                    } else {
                        T("Grading\nstatus", Theme.muted, 11, align = TextAlign.Center)
                    }
                }
            }
        }

        // Bottom summary line (matches iOS: muted prefix/suffix, accented duration only)
        val summaryParts = when {
            isSubmitted && submittedTime != null && submittedTime > 0 && dueTs > 0 -> {
                val diff = dueTs - submittedTime
                val dur = assignFormatDuration(kotlin.math.abs(diff))
                if (diff >= 0) Triple("Handed in ", dur, " before the deadline.") to Theme.accent
                else Triple("Handed in ", dur, " late.") to Tone.red
            }
            !isSubmitted && dueTs > 0 -> {
                val diff = dueTs - nowTs
                val dur = assignFormatDuration(kotlin.math.abs(diff))
                if (diff >= 0) Triple("Due in ", dur, ".") to Theme.accent
                else Triple("Overdue by ", dur, ".") to Tone.red
            }
            else -> null
        }
        if (summaryParts != null) {
            val (parts, durColor) = summaryParts
            val richSummary = buildAnnotatedString {
                withStyle(SpanStyle(color = Theme.muted)) { append(parts.first) }
                withStyle(SpanStyle(color = durColor, fontWeight = FontWeight.SemiBold)) { append(parts.second) }
                withStyle(SpanStyle(color = Theme.muted)) { append(parts.third) }
            }
            HorizontalDivider(thickness = 1.dp, color = Theme.softLine)
            T("", Theme.muted, 12, rich = richSummary)
        }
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
