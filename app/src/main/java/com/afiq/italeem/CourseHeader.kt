package com.afiq.italeem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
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

private val Person.isLecturer: Boolean get() = roles.orEmpty().any { r ->
    val s = (r.shortname ?: "").lowercase(); s.contains("teacher") || s == "manager" || s.contains("lecturer")
}
private val Person.isStudent: Boolean get() = roles.orEmpty().any { (it.shortname ?: "").lowercase() == "student" }
private val Person.hasNoRole: Boolean get() = roles.orEmpty().isEmpty()

@Serializable private class SavedLecturer(val id: Int, val fullname: String, val small: String? = null, val large: String? = null)
@Serializable private class ContactCourse(val contacts: List<ContactId>? = null)
@Serializable private class ContactId(val id: Int)
@Serializable private class ContactResp(val courses: List<ContactCourse> = emptyList())

/** The lecturers are kept on the phone (per course), so they are in the header from the first frame, with no wait for
 *  the participant list. They are looked up again in the background at most every 12 hours. */
object CourseLecturers {
    private const val REFRESH = 12 * 3600_000L
    private val cache = HashMap<Int, List<Person>>()

    fun saved(courseId: Int): List<Person> = cache[courseId] ?: tryOrNull {
        Prefs.plain.getString("lecturers.$courseId", null)
            ?.let { AppJson.decodeFromString(ListSerializer(SavedLecturer.serializer()), it) }
            ?.map { Person(it.id, it.fullname, it.small, it.large) }
    }?.also { cache[courseId] = it } ?: emptyList()

    private fun save(list: List<Person>, courseId: Int) {
        cache[courseId] = list
        tryOrNull {
            Prefs.plain.edit()
                .putString("lecturers.$courseId", AppJson.encodeToString(ListSerializer(SavedLecturer.serializer()),
                    list.map { SavedLecturer(it.id, it.fullname, it.profileimageurlsmall, it.profileimageurl) }))
                .putLong("lecturers.$courseId.saved", System.currentTimeMillis()).apply()
        }
    }

    /** Returns the new list, or null when nothing needs to change */
    suspend fun load(courseId: Int, current: List<Person>): List<Person>? {
        val last = Prefs.plain.getLong("lecturers.$courseId.saved", 0L)
        if (current.isNotEmpty() && System.currentTimeMillis() - last < REFRESH) return null
        val teachers = mutableListOf<Person>()
        try {
            val all: List<Person> = MoodleAPI.call("core_enrol_get_enrolled_users", mapOf("courseid" to courseId))
            teachers += all.filter { it.isLecturer }
            // iTa'leem shows its lecturers as "No roles": count a participant with no role as a lecturer when the list
            // clearly reports roles for the students (so "no role" is real, not hidden for everybody)
            if (all.any { it.isStudent }) teachers += all.filter { it.hasNoRole && !it.isLecturer }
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
        if (teachers.isEmpty()) return null
        save(teachers, courseId)
        return if (teachers.map { it.id } != current.map { it.id } || teachers.map { it.fullname } != current.map { it.fullname }) teachers else null
    }
}

/** Photo behind the title (fading into the page colour), then "BICS 2306", the subject line and the lecturers */
@Composable
fun CourseHeader(course: Course?, courseId: Int, fallbackTitle: String, go: Go) {
    var lecturers by remember(courseId) { mutableStateOf(CourseLecturers.saved(courseId)) }
    LaunchedEffect(courseId) { CourseLecturers.load(courseId, lecturers)?.let { lecturers = it } }
    val c = course ?: Course(courseId, fallbackTitle)
    val light = ThemeStore.theme.light
    val t = ThemeStore.theme
    val rest = listOfNotNull(c.sectionLabel, c.semesterLabel).joinToString("  \u2022  ")
    val subject = c.subjectName
    val sub = if (subject.isEmpty() || subject == c.headerCode) "" else subject + (if (rest.isEmpty()) "" else "  \u2022  $rest")

    Box(Modifier.fillMaxWidth()) {
        val sat = ColorMatrix().apply { setToSaturation(t.coverSaturation) }
        Image(painterResource(if (light) R.drawable.course_header_light else R.drawable.course_header), null,
            Modifier.matchParentSize().alpha(0.9f), contentScale = ContentScale.Crop, colorFilter = ColorFilter.colorMatrix(sat))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to androidx.compose.ui.graphics.Color.Transparent, 0.55f to Theme.bg.copy(alpha = 0.35f), 1f to Theme.bg)))
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 48.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T(c.headerCode, Theme.txt, 38, FontWeight.Bold, maxLines = 2, heading = true)
            if (sub.isNotEmpty()) T(sub, Theme.txt, 16)
            lecturers.forEach { p ->
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GroupAvatar(p, 30.dp)
                    T(p.fullname.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }, Theme.txt.copy(alpha = 0.9f), 14)
                }
            }
        }
    }
}
