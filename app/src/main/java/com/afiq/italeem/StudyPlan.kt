@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.InputStream

// MARK: - Study Plan Tracker: saved plan and progress (port of StudyPlanStore in StudyPlan.swift)
// Tick the subjects you have finished; the totals per degree, per category and per semester follow (like the Excel tracker).

object StudyPlanStore {
    // v2: plans saved by the earlier reader could be misread, so older ones are not loaded
    private const val planKey = "studyplan.plan.v2"
    private const val takenKey = "studyplan.taken.v1"
    private const val picksKey = "studyplan.picks.v1"
    private const val concKey = "studyplan.concentration.v1"
    private const val studentKey = "studyplan.student"
    private const val stampKey = "studyplan.stamp"
    private var applying = false      // true while newer data from Drive is being applied (must not be sent back)
    private var loaded = false

    private var _plan by mutableStateOf<StudyPlan?>(null)
    private var _taken by mutableStateOf<Set<String>>(emptySet())
    private var _picks by mutableStateOf<Map<String, String>>(emptyMap())   // field-elective slot (course id) -> elective code
    private var _concentration by mutableStateOf<String?>(null)
    private var _student by mutableStateOf(StudentType.LOCAL)

    private fun ensure() {
        if (loaded) return
        loaded = true
        val p = Prefs.plain
        _student = StudentType.values().firstOrNull { it.label == p.getString(studentKey, null) } ?: StudentType.LOCAL
        _plan = tryOrNull { p.getString(planKey, null)?.let { AppJson.decodeFromString(StudyPlan.serializer(), it) } }
        _taken = tryOrNull { p.getString(takenKey, null)?.let { AppJson.decodeFromString(ListSerializer(String.serializer()), it) }?.toSet() } ?: emptySet()
        _picks = tryOrNull { p.getString(picksKey, null)?.let { AppJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), it) } } ?: emptyMap()
        _concentration = p.getString(concKey, null)
    }

    val plan: StudyPlan? get() { ensure(); return _plan }
    val taken: Set<String> get() { ensure(); return _taken }
    val picks: Map<String, String> get() { ensure(); return _picks }
    val concentration: String? get() { ensure(); return _concentration }
    var student: StudentType
        get() { ensure(); return _student }
        set(v) { ensure(); _student = v; Prefs.plain.edit().putString(studentKey, v.label).apply(); touch() }

    /** Always written on the phone first */
    private fun persist() {
        val e = Prefs.plain.edit()
        val p = _plan
        if (p != null) e.putString(planKey, AppJson.encodeToString(StudyPlan.serializer(), p)) else e.remove(planKey)
        e.putString(takenKey, AppJson.encodeToString(ListSerializer(String.serializer()), _taken.toList().sorted()))
        e.putString(picksKey, AppJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), _picks))
        val c = _concentration
        if (c != null) e.putString(concKey, c) else e.remove(concKey)
        e.apply()
    }
    /** A change made on this device: kept locally, and (when Google Drive is connected) sent to Drive by DriveSync */
    private fun save() { persist(); touch() }
    private fun touch() {
        if (applying) return
        Prefs.plain.edit().putLong(stampKey, System.currentTimeMillis()).apply()
        DriveSync.localChanged()
    }

    // ---- Google Drive sync (the plan rides in the same iTaleem-sync.json as the to-dos; the newer copy wins) ----
    fun syncSnapshot(): SyncStudy? {
        ensure()
        val at = Prefs.plain.getLong(stampKey, 0L)
        if (at <= 0 && _plan == null) return null                 // never used
        // data saved before sync existed counts as the oldest, so a copy already in Drive is never overwritten by it
        return SyncStudy(if (at > 0) at else 1L, _plan, _taken.toList().sorted(), _picks, _student.label, _concentration)
    }
    fun applySync(s: SyncStudy) {
        ensure()
        applying = true
        try {
            _plan = s.plan; _taken = s.taken.toSet(); _picks = s.picks; _concentration = s.concentration
            StudentType.values().firstOrNull { it.label == s.student }?.let { _student = it; Prefs.plain.edit().putString(studentKey, it.label).apply() }
            persist()
            Prefs.plain.edit().putLong(stampKey, s.updated).apply()
        } finally { applying = false }
    }

    /** A newly read plan replaces the old one; ticks are kept for subjects that are still in it */
    fun replace(p: StudyPlan) {
        ensure()
        _plan = p
        val ids = p.semesters.flatMap { it.courses }.map { it.id }.toSet()
        _taken = _taken.intersect(ids)
        _picks = emptyMap()
        val c = _concentration
        if (c != null && areaNames.contains(c)) fill(c) else { _concentration = null; save() }
    }
    fun remove() { ensure(); _plan = null; _taken = emptySet(); _picks = emptyMap(); _concentration = null; save() }
    fun resetProgress() { ensure(); _taken = emptySet(); save() }

    fun isTaken(c: PlanCourse) = taken.contains(c.id)
    fun toggle(c: PlanCourse) { ensure(); _taken = if (c.id in _taken) _taken - c.id else _taken + c.id; save() }
    fun setAll(s: PlanSemester, value: Boolean) {
        ensure()
        val ids = visible(s).map { it.id }
        _taken = if (value) _taken + ids else _taken - ids.toSet()
        save()
    }

    // ---- field electives: each "Field Elective I..VI" row of the plan is a slot the student fills with a real course ----
    private val allPlanCourses: List<PlanCourse> get() = (plan?.semesters ?: emptyList()).flatMap { it.courses }
    fun isSlot(c: PlanCourse) = c.category == "Field Elective" && !(plan?.electives ?: emptyList()).isEmpty()
    fun elective(slot: PlanCourse): FieldElective? { val code = picks[slot.id] ?: return null; return plan?.electives?.firstOrNull { it.code == code } }
    private fun codeKey(s: String) = s.filter { !it.isWhitespace() }
    private val codeRx = Regex("[A-Z]{2,5}\\s?\\d{4}[A-Z]?")
    private fun prereqCodes(e: FieldElective): List<String> = codeRx.findAll(e.prereq).map { codeKey(it.value) }.toList()
    /** the field-elective rows of the plan, earliest semester first */
    val electiveSlots: List<PlanCourse> get() = allPlanCourses.filter { isSlot(it) }
    /** the concentration areas of the plan's elective list, in the order the PDF prints them */
    val areaNames: List<String> get() { val out = mutableListOf<String>(); for (e in plan?.electives ?: emptyList()) if (!out.contains(e.area)) out.add(e.area); return out }
    fun electives(area: String): List<FieldElective> = (plan?.electives ?: emptyList()).filter { it.area == area }

    /** Chooses the concentration and fills the slots. Choosing a different area later refills them (ticks on the
     *  field-elective rows are cleared then, because they belonged to the old courses). */
    fun chooseConcentration(area: String) {
        ensure()
        if (!areaNames.contains(area)) return
        if (concentration != null) _taken = _taken - electiveSlots.map { it.id }.toSet()
        _concentration = area
        fill(area)
    }
    fun clearConcentration() {
        ensure()
        _taken = _taken - electiveSlots.map { it.id }.toSet()
        _concentration = null; _picks = emptyMap(); save()
    }
    /** Core courses first, then non-core, as many as there are slots */
    private fun fill(area: String) {
        val all = electives(area)
        replan((all.filter { it.core } + all.filter { !it.core }).take(electiveSlots.size))
    }

    /** Puts each course in the earliest free slot where its prerequisites are already behind it. Prerequisites are placed
     *  first. When nothing fits, the latest free slot is used and the row shows why. */
    private fun replan(list: List<FieldElective>) {
        val newPicks = mutableMapOf<String, String>()
        val free = electiveSlots.toMutableList()
        val pending = list.toMutableList()
        while (pending.isNotEmpty()) {
            var i = pending.indexOfFirst { e -> !prereqCodes(e).any { p -> pending.any { codeKey(it.code) == p && it.code != e.code } } }
            if (i < 0) i = 0
            val e = pending.removeAt(i)
            if (free.isEmpty()) break
            var fit = free.indexOfFirst { issues(e, it, newPicks).isEmpty() }
            if (fit < 0) fit = free.size - 1
            newPicks[free[fit].id] = e.code
            free.removeAt(fit)
        }
        _picks = newPicks
        save()
    }

    /** Why this elective does not fit this slot yet: a prerequisite that comes later in the plan, or an elective
     *  prerequisite that is not picked in an earlier slot */
    fun issues(e: FieldElective, slot: PlanCourse, given: Map<String, String>? = null): List<String> {
        val pk = given ?: picks
        val here = slot.year * 10 + slot.sem
        val out = mutableListOf<String>()
        for (m in codeRx.findAll(e.prereq)) {
            val code = m.value
            val want = codeKey(code)
            val pc = allPlanCourses.firstOrNull { codeKey(it.code) == want }
            if (pc != null) {
                if (pc.year * 10 + pc.sem >= here) out.add("$code is only in Year ${pc.year}, Semester ${pc.sem}")
            } else if ((plan?.electives ?: emptyList()).any { codeKey(it.code) == want }) {
                val holder = pk.entries.firstOrNull { codeKey(it.value) == want }?.key
                val hc = holder?.let { h -> allPlanCourses.firstOrNull { it.id == h } }
                if (hc != null) { if (hc.year * 10 + hc.sem >= here) out.add("$code is picked in a later slot") }
                else out.add("$code is not picked yet")
            }
        }
        return out
    }

    // ---- the Excel logic ----
    fun visible(s: PlanSemester): List<PlanCourse> = s.courses.filter { student.includes(it.audience) }
    private val allVisible: List<PlanCourse> get() = (plan?.semesters ?: emptyList()).flatMap { visible(it) }

    val totalRequired: Double get() = plan?.totalRequired ?: 0.0
    val creditsTaken: Double get() = allVisible.filter { it.id in taken }.sumOf { it.credits }
    val creditsRemaining: Double get() = maxOf(totalRequired - creditsTaken, 0.0)
    val percent: Double get() = if (totalRequired > 0) minOf(creditsTaken / totalRequired, 1.0) else 0.0

    fun categoryTaken(cat: String) = allVisible.filter { it.category == cat && it.id in taken }.sumOf { it.credits }
    fun semesterTaken(s: PlanSemester) = visible(s).filter { it.id in taken }.sumOf { it.credits }
    fun semesterPlanned(s: PlanSemester) = visible(s).sumOf { it.credits }

    /** The load the PDF prints for the semester ("Total Credits"), for the selected student type */
    fun recommended(s: PlanSemester): Double {
        val r = if (student == StudentType.INTERNATIONAL) (s.recommendedIntl ?: s.recommended) else s.recommended
        return r ?: semesterPlanned(s)
    }
    /** Complete when the credits taken reach the recommended load of the semester (as in the Excel tracker) */
    fun status(s: PlanSemester): String {
        val t = semesterTaken(s)
        if (t <= 0) return "Not started"
        return if (t >= recommended(s) - 1e-9) "Complete" else "In progress"
    }

    /** A subject whose prerequisite (one that is in the plan) has not been ticked yet */
    fun missingPrereq(c: PlanCourse): String? {
        if (c.id in taken) return null
        val codes = allPlanCourses
        for (m in codeRx.findAll(c.prereq)) {
            val want = m.value.replace(" ", "")
            val p = codes.firstOrNull { it.code.replace(" ", "") == want }
            if (p != null && p.id !in taken) return m.value
        }
        return null
    }
}

object StudyPlanSummary {
    fun fmtCredits(v: Double) = if (v == Math.rint(v)) v.toInt().toString() else "%.1f".format(v)
    fun subtitle(): String {
        val s = StudyPlanStore
        if (s.plan == null) return "Upload your study plan PDF"
        return "${Math.round(s.percent * 100)}% \u00B7 ${fmtCredits(s.creditsTaken)} of ${fmtCredits(s.totalRequired)} credits"
    }
}

/** Reads the text of a PDF page by page, in the order the PDF stores it (PDFBox, no positions needed) */
object StudyPlanPdf {
    suspend fun read(ctx: Context, open: () -> InputStream): StudyPlan? = withContext(Dispatchers.Default) {
        try {
            PDFBoxResourceLoader.init(ctx.applicationContext)
            open().use { input ->
                PDDocument.load(input).use { doc ->
                    val stripper = PDFTextStripper()
                    stripper.sortByPosition = false
                    val pages = (1..doc.numberOfPages).map { p -> stripper.startPage = p; stripper.endPage = p; stripper.getText(doc) }
                    StudyPlanReader.read(pages)
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { null }
    }
}

// MARK: - Screen

@Composable
fun StudyPlanScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = StudyPlanStore
    val plan = store.plan
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    var confirmRemove by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }

    fun load(open: () -> InputStream) {
        busy = true
        scope.launch {
            val p = StudyPlanPdf.read(ctx, open)
            busy = false
            if (p != null) { store.replace(p); collapsed = emptySet() } else failed = true
        }
    }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) load { ctx.contentResolver.openInputStream(uri)!! }
    }
    fun choosePdf() = chooser.launch(arrayOf("application/pdf"))

    DetailScaffold("Study Plan Tracker", back, actions = {
        if (plan != null) Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Theme.accent) }
            DropdownMenu(menu, { menu = false }, containerColor = Theme.surface) {
                DropdownMenuItem({ T("Upload a new PDF", Theme.txt) }, { menu = false; choosePdf() })
                DropdownMenuItem({ T("Clear all ticks", Theme.txt) }, { menu = false; store.resetProgress() })
                DropdownMenuItem({ T("Remove plan", Tone.red) }, { menu = false; confirmRemove = true })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (plan == null) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Filled.EventAvailable, null, tint = Theme.accent, modifier = Modifier.size(44.dp))
                        T("Track your degree", Theme.txt, 20, FontWeight.SemiBold)
                        T("Upload your programme's study plan PDF. It is read on your phone, nothing is sent anywhere. Then tick the subjects you have finished to see credits, categories and semesters add up.", Theme.muted, 14, align = TextAlign.Center)
                        Text("Choose PDF", color = Theme.onAccent, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(CircleShape).background(Theme.accent).clickable { choosePdf() }.padding(horizontal = 20.dp, vertical = 12.dp))
                        T("Use the CS study plan from Semester Resources", Theme.accent, 13,
                            modifier = Modifier.clickable { load { ctx.assets.open("semester/cs_study_plan.pdf") } })
                    }
                } else StudyContent(plan, collapsed, { collapsed = it }) { picker = true }
            }
            if (busy) Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Theme.surface).padding(20.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Spinner(Modifier.size(22.dp)); T("Reading\u2026", Theme.txt) }
            }
        }
    }

    if (failed) AlertDialog(onDismissRequest = { failed = false }, containerColor = Theme.surface,
        title = { T("Couldn't read this PDF", Theme.txt, 17, FontWeight.SemiBold) },
        text = { T("It should be a study plan with a \"Proposed study plan\" table listing subjects per semester.", Theme.muted) },
        confirmButton = { TextButton({ failed = false }) { T("OK", Theme.accent, 15, FontWeight.SemiBold) } })
    if (confirmRemove) AlertDialog(onDismissRequest = { confirmRemove = false }, containerColor = Theme.surface,
        title = { T("Remove the study plan and your ticks?", Theme.txt, 17, FontWeight.SemiBold) },
        confirmButton = { TextButton({ confirmRemove = false; store.remove() }) { T("Remove", Tone.red, 15, FontWeight.SemiBold) } },
        dismissButton = { TextButton({ confirmRemove = false }) { T("Cancel", Theme.accent, 15) } })
    if (picker) ConcentrationPicker { picker = false }
}

@Composable
private fun Bar(value: Double, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(Theme.surface2)) {
        Box(Modifier.fillMaxWidth(value.toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(Theme.accent))
    }
}

private fun Modifier.card() = this.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Theme.surface)

@Composable
private fun StudyContent(plan: StudyPlan, collapsed: Set<String>, setCollapsed: (Set<String>) -> Unit, choose: () -> Unit) {
    val store = StudyPlanStore
    val fmt = StudyPlanSummary::fmtCredits
    plan.warnings?.takeIf { it.isNotEmpty() }?.let { w ->
        Column(Modifier.card().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Warning, null, tint = Tone.amber, modifier = Modifier.size(18.dp))
                T("Check this against your PDF", Theme.txt, 13, FontWeight.SemiBold)
            }
            T("Some numbers read from the PDF don't match the totals it prints, so a subject may be missing or wrong:", Theme.muted, 12)
            w.forEach { T("\u2022 $it", Theme.muted, 12) }
        }
    }

    // summary
    Column(Modifier.card().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T(fmt(store.creditsTaken), Theme.accent, 32, FontWeight.Bold)
            T("/ ${fmt(store.totalRequired)} credit hours", Theme.muted, 14, modifier = Modifier.weight(1f).padding(bottom = 4.dp))
            T("${Math.round(store.percent * 100)}%", Theme.txt, 20, FontWeight.SemiBold)
        }
        Bar(store.percent, 10.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("${fmt(store.creditsRemaining)} to go", Theme.muted, 13, modifier = Modifier.weight(1f))
            var m by remember { mutableStateOf(false) }
            Box {
                Row(Modifier.clickable { m = true }, verticalAlignment = Alignment.CenterVertically) {
                    T(store.student.label, Theme.accent, 14, FontWeight.SemiBold)
                    Icon(Icons.Filled.ArrowDropDown, null, tint = Theme.accent)
                }
                DropdownMenu(m, { m = false }, containerColor = Theme.surface) {
                    StudentType.values().forEach { s -> DropdownMenuItem({ T(s.label, Theme.txt) }, { m = false; store.student = s }) }
                }
            }
        }
    }

    // concentration: chosen once, then the field-elective slots below fill themselves
    if (store.areaNames.isNotEmpty()) Column(Modifier.card().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (store.concentration == null) Icons.Filled.Layers else Icons.Filled.Lock, null, tint = Theme.accent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T("Concentration", Theme.muted, 12)
                T(store.concentration ?: "Not chosen yet", Theme.txt, 15, FontWeight.SemiBold)
            }
            if (store.concentration != null) T("${store.picks.size} of ${store.electiveSlots.size} placed", Theme.muted, 12)
        }
        T(if (store.concentration == null) "Choose concentration" else "Change concentration", Theme.accent, 15, FontWeight.SemiBold, Modifier.clickable { choose() })
    }

    // categories
    Column(Modifier.card().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T("By category", Theme.muted, 13, FontWeight.SemiBold)
        plan.requirements.forEach { r ->
            val t = store.categoryTaken(r.category)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row { T(r.category, Theme.txt, 14, modifier = Modifier.weight(1f)); T("${fmt(t)} / ${fmt(r.hours)}", Theme.muted, 13) }
                Bar(if (r.hours > 0) minOf(t / r.hours, 1.0) else 0.0, 6.dp)
            }
        }
    }

    // semesters
    plan.semesters.forEach { s ->
        val open = s.id !in collapsed
        val st = store.status(s)
        Column(Modifier.card()) {
            Row(Modifier.fillMaxWidth().clickable { setCollapsed(if (open) collapsed + s.id else collapsed - s.id) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(if (open) Icons.Filled.KeyboardArrowDown else Icons.Filled.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    T(s.title, Theme.txt, 14, FontWeight.SemiBold)
                    T("${fmt(store.semesterTaken(s))} / ${fmt(store.recommended(s))} credits", Theme.muted, 12)
                }
                Text(st, color = if (st == "Complete") Theme.onAccent else Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(if (st == "Complete") Theme.accent else Theme.surface2).padding(horizontal = 8.dp, vertical = 3.dp))
            }
            if (open) {
                store.visible(s).forEach { c ->
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Theme.line))
                    if (store.isSlot(c)) ElectiveRow(c) else PlainRow(c)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Theme.line))
                val all = store.visible(s).all { store.isTaken(it) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.End) {
                    T(if (all) "Untick all" else "Tick all", Theme.accent, 13, modifier = Modifier.clickable { store.setAll(s, !all) })
                }
            }
        }
    }
}

@Composable
private fun TickIcon(done: Boolean, modifier: Modifier = Modifier) =
    Icon(if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null, tint = if (done) Theme.accent else Theme.muted, modifier = modifier.size(26.dp))

/** A field-elective slot: shows the chosen course (or asks to choose one); the circle still ticks it as finished */
@Composable
private fun ElectiveRow(c: PlanCourse) {
    val store = StudyPlanStore
    val done = store.isTaken(c)
    val el = store.elective(c)
    val issues = el?.let { store.issues(it, c) } ?: emptyList()
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        TickIcon(done, Modifier.clickable { store.toggle(c) })
        Column(Modifier.weight(1f).alpha(if (done) 0.6f else 1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            T(el?.name ?: c.name, Theme.txt, 14, strike = done)
            T(el?.let { "${it.code} \u00B7 ${c.name} \u00B7 ${if (it.core) "Core" else "Non-core"}" }
                ?: (if (store.concentration == null) "Field Elective \u00B7 choose a concentration first" else "Field Elective \u00B7 no more courses in this concentration"), Theme.muted, 12)
            if (el != null) {
                T(el.area, Theme.muted, 12)
                if (el.prereq.isNotEmpty()) T("Prerequisite: ${el.prereq}", if (issues.isEmpty()) Theme.muted else Tone.amber, 12)
                issues.forEach { T("\u26A0\uFE0E $it", Tone.amber, 12) }
            }
        }
        T(StudyPlanSummary.fmtCredits(c.credits), Theme.txt, 14, FontWeight.SemiBold)
    }
}

@Composable
private fun PlainRow(c: PlanCourse) {
    val store = StudyPlanStore
    val done = store.isTaken(c)
    val missing = store.missingPrereq(c)
    Row(Modifier.fillMaxWidth().clickable { store.toggle(c) }.padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        TickIcon(done)
        Column(Modifier.weight(1f).alpha(if (done) 0.6f else 1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            T(c.name, Theme.txt, 14, strike = done)
            T(listOfNotNull(if (c.code == c.name) null else c.code, c.category).joinToString(" \u00B7 "), Theme.muted, 12)
            if (c.prereq != "-") T("Prerequisite: ${c.prereq}", if (missing != null) Tone.amber else Theme.muted, 12)
        }
        T(StudyPlanSummary.fmtCredits(c.credits), Theme.txt, 14, FontWeight.SemiBold)
    }
}

// MARK: - Choose the concentration (once)

@Composable
private fun ConcentrationPicker(dismiss: () -> Unit) {
    val store = StudyPlanStore
    var pending by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Theme.bg) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            T("Concentration", Theme.txt, 18, FontWeight.SemiBold)
            T("Choose your concentration once. Its courses are put into your field elective slots automatically, each in the semester where its prerequisites are done. Courses from other areas are not mixed in.", Theme.muted, 12)
            store.areaNames.forEach { area ->
                val list = store.electives(area)
                val current = store.concentration == area
                Column(Modifier.card().clickable { if (store.concentration == null || current) { store.chooseConcentration(area); dismiss() } else pending = area }.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TickIcon(current)
                        T(area, Theme.txt, 14, FontWeight.SemiBold, Modifier.weight(1f))
                        T("${list.size} courses", Theme.muted, 12)
                    }
                    list.forEach { e -> T("\u2022 ${e.name}${if (e.core) "" else " (non-core)"}", Theme.muted, 12) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    pending?.let { a ->
        AlertDialog(onDismissRequest = { pending = null }, containerColor = Theme.surface,
            title = { T("Switch to $a?", Theme.txt, 17, FontWeight.SemiBold) },
            text = { T("Your field elective slots are refilled with this area's courses, and their ticks are cleared.", Theme.muted) },
            confirmButton = { TextButton({ store.chooseConcentration(a); pending = null; dismiss() }) { T("Switch and refill", Tone.red, 15, FontWeight.SemiBold) } },
            dismissButton = { TextButton({ pending = null }) { T("Cancel", Theme.accent, 15) } })
    }
}
