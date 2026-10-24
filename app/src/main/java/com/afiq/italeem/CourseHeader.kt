package com.afiq.italeem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

// MARK: - Course page header (port of CourseHeader.swift): photo, course code, subject, lecturers

/** "SEM1 BICS 2306 Section 05 Software Engineering" -> "BICS 2306" */
val Course.headerCode: String get() =
    Regex("[A-Z]{2,6}\\s*\\d{3,4}[A-Z]?").find(fullname)?.value?.replace(Regex("([A-Z])(\\d)"), "$1 $2") ?: (shortname ?: fullname)
val Course.sectionLabel: String? get() = Regex("section\\s*(\\d+)", RegexOption.IGNORE_CASE).find(fullname)?.let { "Section ${it.groupValues[1]}" }
val Course.semesterLabel: String? get() = Regex("\\bSEM\\s*(\\d+)", RegexOption.IGNORE_CASE).find(fullname)?.let { "Semester ${it.groupValues[1]}" }

private val Person.roleLabels: List<String> get() =
    roles.orEmpty().map { (it.shortname ?: it.name ?: "").trim().lowercase() }.filter { it.isNotEmpty() }
private val Person.isLecturer: Boolean get() = roleLabels.any { s -> s.contains("teacher") || s == "manager" || s.contains("lecturer") }
/** iTa'leem lists its lecturers as "No roles" */
private val Person.hasNoRole: Boolean get() = roleLabels.isEmpty()

@Serializable private class SavedLecturer(val id: Int, val fullname: String, val small: String? = null, val large: String? = null)
@Serializable private class ContactCourse(val contacts: List<ContactId>? = null)
@Serializable private class ContactId(val id: Int)
@Serializable private class ContactResp(val courses: List<ContactCourse> = emptyList())

/** The lecturers are kept on the phone (per course), so they are in the header from the first frame, with no wait for
 *  the participant list. Once found they are looked up again in the background only every 7 days; a course where none
 *  were found is retried after 6 hours (not on every open). Rule: a teacher / lecturer / manager, or any participant
 *  with "No roles" (that is how iTa'leem lists its lecturers). */
object CourseLecturers {
    private const val REFRESH = 7 * 24 * 3600_000L
    private const val RETRY = 6 * 3600_000L
    private const val KEY = "lecturers2"      // v2: earlier saved lists were made without the "No roles" rule
    private val cache = HashMap<Int, List<Person>>()

    fun saved(courseId: Int): List<Person> = cache[courseId] ?: tryOrNull {
        Prefs.plain.getString("$KEY.$courseId", null)
            ?.let { AppJson.decodeFromString(ListSerializer(SavedLecturer.serializer()), it) }
            ?.map { Person(it.id, it.fullname, it.small, it.large) }
    }?.also { cache[courseId] = it } ?: emptyList()

    private fun save(list: List<Person>, courseId: Int) {
        cache[courseId] = list
        tryOrNull {
            Prefs.plain.edit()
                .putString("$KEY.$courseId", AppJson.encodeToString(ListSerializer(SavedLecturer.serializer()),
                    list.map { SavedLecturer(it.id, it.fullname, it.profileimageurlsmall, it.profileimageurl) }))
                .putLong("$KEY.$courseId.saved", System.currentTimeMillis()).apply()
        }
    }

    /** Remembers that the course was checked (even when no lecturer was found) so it is not asked again on every open */
    private fun stamp(courseId: Int) {
        tryOrNull { Prefs.plain.edit().putLong("$KEY.$courseId.saved", System.currentTimeMillis()).apply() }
    }

    /** The website's Participants table: ids of the rows that say "No roles" (or name a teacher role). Used when the
     *  participant web service does not report roles at all. */
    private suspend fun lecturerIdsFromPage(courseId: Int): Set<Int> {
        val html = tryOrNull { MoodleAPI.fetchHTML("${Site.URL}/user/index.php?id=$courseId&perpage=5000", Prefs.loadSite()?.userid ?: 0) } ?: return emptySet()
        val out = linkedSetOf<Int>()
        for (row in Regex("<tr\\b[^>]*>([\\s\\S]*?)</tr>", RegexOption.IGNORE_CASE).findAll(html)) {
            val id = Regex("user/view\\.php\\?id=(\\d+)").find(row.value)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val text = row.value.replace(Regex("<[^>]+>"), " ")
            if (Regex("no\\s+roles?", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
                Regex("\\b(teacher|lecturer|manager)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) out += id
        }
        return out
    }

    /** Returns the new list, or null when nothing needs to change */
    suspend fun load(courseId: Int, current: List<Person>): List<Person>? {
        val last = Prefs.plain.getLong("$KEY.$courseId.saved", 0L)
        val age = System.currentTimeMillis() - last
        if (last != 0L && age < (if (current.isEmpty()) RETRY else REFRESH)) return null
        val teachers = mutableListOf<Person>()
        var listed = false
        try {
            val all: List<Person> = MoodleAPI.call("core_enrol_get_enrolled_users", mapOf("courseid" to courseId))
            listed = true
            teachers += all.filter { it.isLecturer }
            if (all.any { it.roleLabels.isNotEmpty() }) {
                // roles are reported: every participant with no role is a lecturer too
                teachers += all.filter { it.hasNoRole && !it.isLecturer }
            } else if (all.isNotEmpty()) {
                // the web service hides roles for everybody: read them off the website's Participants page instead
                val ids = lecturerIdsFromPage(courseId)
                teachers += all.filter { it.id in ids && !it.isLecturer }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        // the course's own "contacts" (teachers as the site lists them on the course card), always merged in
        try {
            val r: ContactResp = MoodleAPI.call("core_course_get_courses_by_field", mapOf("field" to "id", "value" to courseId))
            val ids = r.courses.firstOrNull()?.contacts?.map { it.id } ?: emptyList()
            if (ids.isNotEmpty()) {
                val users: List<Person> = MoodleAPI.call("core_user_get_users_by_field", mapOf("field" to "id", "values" to ids))
                for (u in users) if (teachers.none { it.id == u.id }) teachers.add(u)
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        if (teachers.isEmpty()) { if (listed) stamp(courseId); return null }
        save(teachers.distinctBy { it.id }, courseId)
        val fresh = teachers.distinctBy { it.id }
        return if (fresh.map { it.id } != current.map { it.id } || fresh.map { it.fullname } != current.map { it.fullname }) fresh else null
    }
}

/** The course photo behind the whole top of the page (status bar, back button, tab row and header). It moves up 1:1 with
 *  the list, fades into the page colour as it goes, and has no hard edge at the bottom (same as the iOS CourseBackdrop). */
@Composable
fun CourseBackdrop(scrollDp: Float, visible: Float, modifier: Modifier = Modifier) {
    val t = ThemeStore.theme
    val height = 560f
    val sat = ColorMatrix().apply { setToSaturation(t.coverSaturation) }
    val fade = (1f - scrollDp / 520f).coerceIn(0f, 1f) * visible
    if (fade <= 0f) return
    Box(modifier.fillMaxWidth().height(height.dp)
        .graphicsLayer { translationY = -scrollDp.coerceIn(0f, height) * density; alpha = fade; compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(
                0f to Color.Black, 0.38f to Color.Black, 0.62f to Color.Black.copy(alpha = 0.6f),
                0.82f to Color.Black.copy(alpha = 0.2f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }) {
        Image(painterResource(if (t.light) R.drawable.course_header_light else R.drawable.course_header), null,
            Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = ColorFilter.colorMatrix(sat))
        // Dark scrim so the tab row and header text stay readable over the bright photo (dark themes only).
        // Tune the two alpha values: higher = darker.
        if (!t.light) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.45f), 0.5f to Color.Black.copy(alpha = 0.32f), 1f to Color.Black.copy(alpha = 0.25f))))
        }
        t.coverTint?.let { tint ->
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF000000 or tint).copy(alpha = 0.35f), blendMode = BlendMode.Multiply) })
        }
    }
}

/** "BICS 2306", the subject line and the lecturers. Sits on the backdrop (no background of its own). */
@Composable
fun CourseHeader(course: Course?, courseId: Int, fallbackTitle: String, go: Go) {
    var lecturers by remember(courseId) { mutableStateOf(CourseLecturers.saved(courseId)) }
    LaunchedEffect(courseId) { CourseLecturers.load(courseId, lecturers)?.let { lecturers = it } }
    val c = course ?: Course(courseId, fallbackTitle)
    val rest = listOfNotNull(c.sectionLabel, c.semesterLabel).joinToString("  \u2022  ")
    val subject = c.subjectName.takeIf { it.isNotEmpty() && it != c.headerCode } ?: ""
    val code = c.headerCode
    val gradient = androidx.compose.ui.text.AnnotatedString(code, listOf(androidx.compose.ui.text.AnnotatedString.Range(
        androidx.compose.ui.text.SpanStyle(brush = Brush.linearGradient(listOf(Theme.txt, Theme.accent.copy(alpha = 0.85f)))), 0, code.length)))

    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 56.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T(code, Theme.txt, 38, FontWeight.Bold, maxLines = 2, rich = gradient)
        if (subject.isNotEmpty()) {
            // "Subject \u2022 Section 04 \u2022 Semester 1" on one line when it fits, otherwise the subject, then the section and
            // semester on the next line (a line never starts or ends with a loose dot)
            val oneLine = subject + (if (rest.isEmpty()) "" else "  \u2022  $rest")
            var wrap by remember(oneLine) { mutableStateOf(false) }
            if (!wrap) T(oneLine, Theme.txt, 16, maxLines = 1, onLayout = { if (it.hasVisualOverflow) wrap = true })
            else Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                T(subject, Theme.txt, 16)
                if (rest.isNotEmpty()) T(rest, Theme.txt, 16)
            }
        }
        lecturers.forEach { p ->
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GroupAvatar(p, 30.dp)
                T(p.fullname.lowercase().split(" ").filter { it.isNotEmpty() }.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }, Theme.txt.copy(alpha = 0.9f), 14)
            }
        }
    }
}