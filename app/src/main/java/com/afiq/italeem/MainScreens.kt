@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.afiq.italeem

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ceil

// MARK: - My courses

enum class CourseFilter(val label: String, val classification: String) {
    ALL("All", "all"), INPROGRESS("In progress", "inprogress"), FUTURE("Future", "future"),
    PAST("Past", "past"), FAVOURITES("Starred", "favourites"), HIDDEN("Removed from view", "hidden")
}

class CoursesModel {
    var filter by mutableStateOf(CourseFilter.ALL)
    var courses by mutableStateOf<List<Course>>(emptyList())
    val favOverride = mutableStateMapOf<Int, Boolean>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var allCourses by mutableStateOf<List<Course>>(emptyList())   // every enrolled course, used for search suggestions

    fun reset() { filter = CourseFilter.ALL; courses = emptyList(); allCourses = emptyList(); favOverride.clear(); error = null }

    private suspend fun fetch(cls: String): CourseList =
        MoodleAPI.call("core_course_get_enrolled_courses_by_timeline_classification",
            mapOf("classification" to cls, "limit" to 0, "offset" to 0, "sort" to "fullname"))

    suspend fun load() {
        loading = true; error = null
        try {
            var list = fetch(filter.classification).courses
            if (filter == CourseFilter.HIDDEN && list.isEmpty()) {
                val a = tryOrNull { fetch("allincludinghidden") }
                val b = tryOrNull { fetch("all") }
                if (a != null && b != null) {
                    val visible = b.courses.map { it.id }.toSet()
                    list = a.courses.filter { it.id !in visible }
                }
            }
            courses = list
            favOverride.clear()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        }
        loading = false
    }

    // All enrolled courses, loaded once in the background to power the search suggestions
    suspend fun loadAll() { tryOrNull { fetch("all") }?.let { allCourses = it.courses } }

    // Star / unstar. Updates the card immediately and rolls back if Moodle refuses.
    suspend fun toggleStar(c: Course) {
        val now = !(favOverride[c.id] ?: c.isfavourite ?: false)
        favOverride[c.id] = now
        try {
            MoodleAPI.setFavourite(c.id, now)
            if (filter == CourseFilter.FAVOURITES && !now) courses = courses.filter { it.id != c.id }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            favOverride[c.id] = !now
            error = e.message
        }
    }

    // "Removed from view" = Moodle's own hide-course preference, so it also applies on the website.
    suspend fun toggleHide(c: Course, userid: Int) {
        val hide = filter != CourseFilter.HIDDEN
        try {
            MoodleAPI.setHidden(c.id, hide, userid)
            courses = courses.filter { it.id != c.id }
            if (hide) allCourses = allCourses.filter { it.id != c.id } else loadAll()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        }
    }
}

private fun fold(s: String) =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

// 0 = every typed word starts a word in the course name, 1 = just contained somewhere, null = no match
private fun rank(c: Course, q: String): Int? {
    val words = q.split(" ").filter { it.isNotEmpty() }
    if (words.isEmpty()) return 0
    val hay = fold(c.fullname + " " + (c.shortname ?: ""))
    val hayWords = hay.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    var prefixAll = true
    for (w in words) {
        val f = fold(w)
        if (hayWords.none { it.startsWith(f) }) prefixAll = false
        if (!hay.contains(f)) return null
    }
    return if (prefixAll) 0 else 1
}

@Composable
fun CoursesScreen(go: Go) {
    val app = LocalApp.current
    val m = app.courses
    val focus = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

    val cleanQuery = query.trim()
    val suggestions = remember(cleanQuery, m.allCourses, m.courses) {
        if (cleanQuery.isEmpty()) emptyList() else {
            val pool = (m.allCourses + m.courses).distinctBy { it.id }
            pool.mapNotNull { c -> rank(c, cleanQuery)?.let { c to it } }
                .sortedWith(compareBy({ it.second }, { it.first.fullname })).take(5).map { it.first }
        }
    }
    val visible = if (cleanQuery.isEmpty()) m.courses else m.courses.filter { rank(it, cleanQuery) != null }
    val firstTwoNames = (app.site?.fullname ?: "").split(" ").filter { it.isNotEmpty() }.take(2)
        .joinToString(" ") { w -> if (w == w.uppercase()) w.take(1) + w.drop(1).lowercase() else w }

    fun openFromSearch(c: Course) {
        focus.clearFocus(); query = ""
        go(CourseRoute(c.id, c.shortname ?: c.fullname))
    }

    SavedFirstEffect(m.filter) { m.load() }
    SavedFirstEffect(Unit) { m.loadAll() }
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded(); AppPreferences.loadIfNeeded() }

    Refreshable(onRefresh = { m.load(); m.loadAll() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalTabBarInset.current),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                // intro animation per theme (Greeting.kt): gunshot, Pac-Man or decoding symbols
                LaunchedEffect(Unit) { DailyInfoStore.loadIfNeeded() }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (DailyInfoStore.unseenCount > 0) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(Theme.accent))
                    }
                    Box(Modifier.weight(1f)) {
                        GreetingBar("Hello,", firstTwoNames) { MessagesButton { go(ChatsRoute) } }
                    }
                }
            }
            item {
                // search bar
                SearchField(
                    value = query, onChange = { query = it }, placeholder = "Search my courses",
                    modifier = Modifier.fillMaxWidth().onFocusChanged { searchFocused = it.isFocused },
                    keyboardActions = KeyboardActions(onSearch = { suggestions.firstOrNull()?.let { openFromSearch(it) } })
                )
            }
            if (searchFocused && suggestions.isNotEmpty()) item {
                Column(Modifier.fillMaxWidth().glowCard()) {
                    for ((idx, c) in suggestions.withIndex()) {
                        Row(
                            Modifier.fillMaxWidth().clickable { openFromSearch(c) }
                                .then(if (idx < suggestions.lastIndex) Modifier.bottomLine() else Modifier)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.Book, null, tint = Theme.accent, modifier = Modifier.size(16.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                T(c.fullname)
                                if (!c.shortname.isNullOrEmpty()) T(c.shortname, Theme.muted, 12)
                            }
                            Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            item { TextTabs(CourseFilter.values().toList(), m.filter, { it.label }, { m.filter = it }) }
            m.error?.let { e -> item { T(e, Theme.muted, 13) } }

            items(visible, key = { it.id }) { c ->
                val starred = m.favOverride[c.id] ?: c.isfavourite ?: false
                Box {
                    Box(Modifier.combinedClickable(
                        onClick = { go(CourseRoute(c.id, c.shortname ?: c.fullname)) },
                        onLongClick = { menuFor = c.id }
                    )) { CourseCard(c) }
                    if (m.filter == CourseFilter.HIDDEN) {
                        Row(
                            Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape).background(Theme.accent)
                                .clickable { scope.launch { m.toggleHide(c, app.site?.userid ?: 0) } }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.Visibility, null, tint = Theme.onAccent, modifier = Modifier.size(16.dp))
                            T("Show again", Theme.onAccent, 13, FontWeight.SemiBold)
                        }
                    } else {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(8.dp).size(40.dp).clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable { scope.launch { m.toggleStar(c) } },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(if (starred) Icons.Filled.Star else Icons.Filled.StarBorder, if (starred) "Unstar" else "Star",
                                modifier = Modifier.size(22.dp),
                                tint = if (starred) Color(0xFF000000L or ThemeStore.theme.onCoverAccent) else Color.White.copy(alpha = 0.85f))
                        }
                    }
                    DropdownMenu(expanded = menuFor == c.id, onDismissRequest = { menuFor = null }) {
                        DropdownMenuItem(
                            text = { T(if (starred) "Unstar" else "Star") },
                            leadingIcon = { Icon(if (starred) Icons.Filled.StarBorder else Icons.Filled.Star, null, tint = Theme.accent) },
                            onClick = { menuFor = null; scope.launch { m.toggleStar(c) } }
                        )
                        DropdownMenuItem(
                            text = { T(if (m.filter == CourseFilter.HIDDEN) "Show again" else "Remove from view") },
                            leadingIcon = {
                                Icon(if (m.filter == CourseFilter.HIDDEN) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    null, tint = Theme.accent)
                            },
                            onClick = { menuFor = null; scope.launch { m.toggleHide(c, app.site?.userid ?: 0) } }
                        )
                    }
                }
            }
            if (!m.loading && visible.isEmpty() && m.error == null) item {
                T(if (cleanQuery.isEmpty()) "No courses here." else "No courses match \u201C$cleanQuery\u201D.", Theme.muted)
            }
            if (m.loading) item { Spinner() }
        }
    }
}

// Course formatting helpers matching iOS CourseHeader.swift (sectionLabel is defined in CourseHeader.kt)
val Course.cardTitle: String
    get() = sectionLabel?.let { "$subjectName $it" } ?: subjectName

fun Course.courseCode(): String {
    val re = Regex("""\b(?!SEM\b)([A-Z]{2,6})\s*(\d{3,4})\b""", RegexOption.IGNORE_CASE)
    for (src in listOf((shortname ?: "").replace("_", " "), fullname.replace("_", " "))) {
        val m = re.find(src)
        if (m != null) return "${m.groupValues[1].uppercase(Locale.US)} ${m.groupValues[2]}"
    }
    return (shortname ?: fullname).replace("_", " ")
        .replace(Regex("""\s*\bSEM\s*\d+\b""", RegexOption.IGNORE_CASE), "")
        .trim()
}

fun Course.semShortLabel(): String {
    val re = Regex("""\bSEM\s*(\d+)""", RegexOption.IGNORE_CASE)
    for (src in listOf(fullname, shortname ?: "")) {
        val m = re.find(src)
        if (m != null) return "SEM ${m.groupValues[1]}"
    }
    return "SEM 1"
}

fun Course.coverTags(): List<String> = listOf(sectionLabel ?: "Public", semShortLabel())

/** Completion percentage (0..100) based on timetable class dates across the semester (exact port of iOS CourseHeader.swift). */
fun Course.completionProgress(timetable: TimetableData? = null, nowMillis: Long = System.currentTimeMillis()): Double? {
    val codeNorm = courseCode().replace(" ", "").uppercase(Locale.US)
    val target = subjectName.lowercase(Locale.US)
    val targetWords = target.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    val matched: List<TimetableClass> = if (timetable != null && timetable.classes.isNotEmpty()) {
        val byCode = timetable.classes.filter { it.code.replace(" ", "").uppercase(Locale.US) == codeNorm }
        if (byCode.isNotEmpty()) byCode else {
            val byTitle = timetable.classes.filter { it.title.lowercase(Locale.US) == target }
            if (byTitle.isNotEmpty()) byTitle else if (targetWords.isNotEmpty()) {
                timetable.classes.filter { c ->
                    val cw = c.title.lowercase(Locale.US).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
                    cw.size == targetWords.size && targetWords.zip(cw).all { (a, b) ->
                        a == b || (minOf(a.length, b.length) >= 6 && a.take(6) == b.take(6))
                    }
                }
            } else emptyList()
        }
    } else emptyList()

    val isFamilyManagement = codeNorm == "CCFM2061"
        || fullname.contains("family management", ignoreCase = true)
        || (shortname ?: "").contains("ccfm", ignoreCase = true)
        || matched.any {
            it.code.replace(" ", "").uppercase(Locale.US) == "CCFM2061" ||
                it.title.contains("family management", ignoreCase = true)
        }
    val activeWeeks = if (isFamilyManagement) (2..8) else (1..14)

    data class SlotKey(val day: Int, val startMin: Int, val endMin: Int)
    val slots = matched.map { SlotKey(it.day, it.startMin, it.endMin) }.distinct().ifEmpty {
        (1..5).map { SlotKey(it, 540, 1020) }
    }

    val tz = java.util.TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    val week1Mon = java.util.Calendar.getInstance(tz).apply {
        clear(); set(2026, java.util.Calendar.SEPTEMBER, 28, 0, 0, 0)
    }
    val week8Mon = java.util.Calendar.getInstance(tz).apply {
        clear(); set(2026, java.util.Calendar.NOVEMBER, 23, 0, 0, 0)
    }

    var total = 0
    var passed = 0
    for (w in activeWeeks) {
        val base = (if (w <= 7) week1Mon else week8Mon).clone() as java.util.Calendar
        base.add(java.util.Calendar.DAY_OF_YEAR, (if (w <= 7) (w - 1) else (w - 8)) * 7)
        for (s in slots) {
            val cal = base.clone() as java.util.Calendar
            cal.add(java.util.Calendar.DAY_OF_YEAR, maxOf(0, s.day - 1))
            val endMin = if (s.endMin > 0) s.endMin else (23 * 60 + 59)
            cal.add(java.util.Calendar.MINUTE, endMin)
            total++
            if (nowMillis >= cal.timeInMillis) passed++
        }
    }
    return if (total > 0) (passed.toDouble() / total.toDouble()) * 100.0 else progress
}

@Composable
fun CourseCard(course: Course) {
    val notebook = ThemeStore.theme.isNotebook
    val cardContent: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().glowCard()) {
            val img = course.courseimage
            Box(Modifier.fillMaxWidth().height(110.dp)) {
                if (notebook) {
                    DefaultCover(course)
                } else if (img != null && img.startsWith("http") && !img.lowercase().contains(".svg")) {
                    SubcomposeAsyncImage(
                        model = MoodleAPI.fileURL(img), contentDescription = null,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                        colorFilter = coverFilter(ThemeStore.theme),
                        loading = { DefaultCover(course) }, error = { DefaultCover(course) }
                    )
                } else DefaultCover(course)
            }
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(if (AppPreferences.preferOldCourseCards) course.fullname.replace("_", " ") else course.cardTitle, Theme.txt, 15, FontWeight.SemiBold)
                val pct = course.completionProgress(IMaluumStore.defaultSchedule?.timetable)
                pct?.let { p ->
                    val frac = (p / 100).toFloat().coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Theme.line)) {
                        if (frac > 0f) Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(CircleShape).background(Theme.accent))
                    }
                    T("${kotlin.math.round(p).toInt()}% complete", Theme.muted, 12)
                }
            }
        }
    }
    if (notebook) {
        Box(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .padding(start = 7.dp)
                    .width(87.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(Theme.line)
            )
            Box(Modifier.padding(top = 16.dp)) { cardContent() }
        }
    } else {
        cardContent()
    }
}

/** Search box like the iOS one: magnifier, rounded outline, compact height. */
@Composable
fun SearchField(
    value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.height(46.dp).clip(shape).background(Theme.surface).border(1.dp, Theme.line, shape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Filled.Search, null, tint = Theme.muted, modifier = Modifier.size(22.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) T(placeholder, Theme.muted.copy(alpha = 0.8f), 16)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = LocalTextStyle.current.copy(color = Theme.txt, fontSize = 16.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified, letterSpacing = 0.sp),
                cursorBrush = SolidColor(Theme.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                keyboardActions = keyboardActions, modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) Icon(
            Icons.Filled.Cancel, "Clear", tint = Theme.muted,
            modifier = Modifier.size(18.dp).clickable { onChange("") }
        )
    }
}

/** The closed-book illustration on a course cover matching iOS SF Symbol `book.closed.fill`. */
@Composable
fun BookGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 50.dp, height = 62.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val u = size.width / 50f
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(9f * u, 2f * u)
            lineTo(44f * u, 2f * u)
            quadraticBezierTo(48f * u, 2f * u, 48f * u, 6f * u)
            lineTo(48f * u, 44f * u)
            quadraticBezierTo(48f * u, 46f * u, 46f * u, 46f * u)
            lineTo(10f * u, 46f * u)
            quadraticBezierTo(6.5f * u, 46f * u, 6.5f * u, 50f * u)
            quadraticBezierTo(6.5f * u, 54f * u, 10f * u, 54f * u)
            lineTo(46f * u, 54f * u)
            quadraticBezierTo(48f * u, 54f * u, 48f * u, 56.5f * u)
            quadraticBezierTo(48f * u, 59f * u, 45.5f * u, 59f * u)
            lineTo(10f * u, 59f * u)
            quadraticBezierTo(2f * u, 59f * u, 2f * u, 50f * u)
            lineTo(2f * u, 9f * u)
            quadraticBezierTo(2f * u, 2f * u, 9f * u, 2f * u)
            close()
        }
        drawPath(body, tint)
        drawRoundRect(
            Color.Black, Offset(9.5f * u, 10f * u), Size(3.6f * u, 28f * u),
            CornerRadius(1.8f * u), blendMode = BlendMode.Clear
        )
    }
}

/** Saturation, brightness and a multiply tint per theme, the same values as the iOS cover photos */
private fun coverFilter(t: AppTheme): ColorFilter {
    val sat = t.coverSaturation
    val b = t.coverBrightness * 255f
    val lr = 0.213f; val lg = 0.715f; val lb = 0.072f
    val tint = t.coverTint
    fun k(shift: Int): Float = if (tint == null) 1f else 0.6f + 0.4f * (((tint shr shift) and 0xFF) / 255f)
    val sr = k(16); val sg = k(8); val sb = k(0)
    val a = (1 - sat)
    val m = floatArrayOf(
        sr * (lr * a + sat), sr * lg * a, sr * lb * a, 0f, b * sr,
        sg * lr * a, sg * (lg * a + sat), sg * lb * a, 0f, b * sg,
        sb * lr * a, sb * lg * a, sb * (lb * a + sat), 0f, b * sb,
        0f, 0f, 0f, 1f, 0f
    )
    return ColorFilter.colorMatrix(ColorMatrix(m))
}

private val darkerCourseCovers = listOf(
    0x13110DL to 0x2A2219L, 0x0F1114L to 0x202A33L, 0x130E11L to 0x2C1E25L,
    0x0D1310L to 0x1B2B22L, 0x110F0CL to 0x352A19L, 0x0F0F14L to 0x232235L
)

// Used when a course has no (usable) image: a tonal gradient picked per course, from the current theme
// Matches iOS DefaultCover: tan course code + thin vertical dividers + Section/SEM tags
@Composable
fun DefaultCover(course: Course) {
    val t = ThemeStore.theme
    val covers = if (t == AppTheme.DARK && AppPreferences.darkerCourseCardWallpaper) darkerCourseCovers else t.covers
    val p = covers[Math.abs(course.id) % covers.size]
    val accentCol = if (t == AppTheme.RED_DEAD) Color.White else Theme.accent
    val strength = AppPreferences.courseTitleStrength.coerceIn(0.05f, 1f)
    val codeSp = AppPreferences.courseCodeSize.coerceIn(16f, 32f)
    val oldCards = AppPreferences.preferOldCourseCards
    val tags = remember(course.id, course.fullname, course.shortname) { course.coverTags() }
    val code = remember(course.id, course.fullname, course.shortname) { course.courseCode() }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF000000L or p.first), Color(0xFF000000L or p.second))))) {
        if (t.isNotebook) {
            Canvas(Modifier.fillMaxSize()) {
                val step = 14.dp.toPx()
                val dotCol = Color.Black.copy(alpha = 0.14f)
                var y = step / 2f
                while (y < size.height) {
                    var x = step / 2f
                    while (x < size.width) {
                        drawCircle(dotCol, radius = 1.2.dp.toPx(), center = Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
        } else {
            BookGlyph(accentCol.copy(alpha = 0.16f), Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 14.dp))
        }
        if (oldCards) {
            Text(
                (course.shortname ?: course.fullname).replace("_", " "),
                color = accentCol.copy(alpha = 0.92f),
                fontSize = (if (t == AppTheme.RETRO) 16 else 22).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = headingFamily(t),
                maxLines = 1,
                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp)
            )
        } else {
            Row(
                Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 9.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    code,
                    color = accentCol.copy(alpha = strength),
                    fontSize = (if (t == AppTheme.RETRO) codeSp * 0.72f else codeSp).sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = headingFamily(t),
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline().padding(end = 2.dp)
                )
                tags.forEach { tag ->
                    Box(
                        Modifier
                            .padding(bottom = 3.dp)
                            .width(1.dp)
                            .height(13.5.dp)
                            .background(accentCol.copy(alpha = strength * 0.5f))
                    )
                    Text(
                        tag,
                        color = accentCol.copy(alpha = strength * 0.9f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = bodyFamily(t),
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline().padding(bottom = 1.5.dp)
                    )
                }
            }
        }
    }
}

// MARK: - Alerts

// Unread-notification count shown on the Alerts tab icon
class NotifBadgeModel {
    var count by mutableIntStateOf(0)
    fun reset() { count = 0 }

    suspend fun refresh(uid: Int) {
        AppPreferences.loadIfNeeded()
        val dedupe = AppPreferences.dedupeAlerts
        val stack = AppPreferences.stackAlertThreads
        val muted = AppPreferences.mutedCourses.map { it.lowercase() }.filter { it.isNotBlank() }
        if (dedupe || stack || muted.isNotEmpty()) {
            tryOrNull { MoodleAPI.call<NotifResp>("message_popup_get_popup_notifications", mapOf("useridto" to uid)) }
                ?.let { r ->
                    val filtered = r.notifications.filter { n ->
                        muted.none { m -> ((n.subject ?: "") + " " + (n.smallmessage ?: "")).lowercase().contains(m) }
                    }
                    val groups = AlertsFilter.group(filtered, dedupe, stack)
                    count = groups.count { g -> g.primary.read != true }
                    return
                }
        }
        try {
            count = MoodleAPI.call<Int>("message_popup_get_unread_popup_notification_count", mapOf("useridto" to uid))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            tryOrNull { MoodleAPI.call<NotifResp>("message_popup_get_popup_notifications", mapOf("useridto" to uid)) }
                ?.let { r -> count = r.notifications.count { it.read != true } }
        }
    }
}

@Composable
fun TabTitle(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, Theme.txt, 19, FontWeight.Bold, Modifier.weight(1f))
        actions()
    }
}

@Composable
fun AlertsScreen(go: Go) {
    val app = LocalApp.current
    val badge = app.notifs
    val uid = app.site?.userid ?: 0
    LaunchedEffect(Unit) { AppPreferences.loadIfNeeded(); CourseCatalog.loadIfNeeded() }
    var items by remember { mutableStateOf<List<Notif>>(emptyList()) }
    val readIds = remember { mutableStateListOf<Int>() }
    val expandedGroups = remember { mutableStateListOf<String>() }
    var onlyUnread by remember { mutableStateOf(false) }
    var courseFilter by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun isRead(n: Notif) = n.read == true || n.id in readIds
    val unread = items.count { !isRead(it) }
    val mutedLower = AppPreferences.mutedCourses.map { it.lowercase() }.filter { it.isNotBlank() }
    val groups = remember(items, AppPreferences.dedupeAlerts, AppPreferences.stackAlertThreads, AppPreferences.mutedCourses, onlyUnread, courseFilter, readIds.size) {
        val visible = items.filter { n ->
            val hay = ((n.subject ?: "") + " " + (n.smallmessage ?: "")).lowercase()
            mutedLower.none { hay.contains(it) } &&
                (courseFilter == null || hay.contains(courseFilter!!.lowercase()))
        }
        AlertsFilter.group(visible, AppPreferences.dedupeAlerts, AppPreferences.stackAlertThreads)
            .filter { g -> !onlyUnread || g.allItems.any { !isRead(it) } }
    }

    suspend fun load() {
        if (app.site?.userid == null) { loading = false; return }
        try {
            items = MoodleAPI.call<NotifResp>("message_popup_get_popup_notifications", mapOf("useridto" to uid)).notifications
            loading = false
            badge.refresh(uid)
            if (AppPreferences.autoReadAlerts && items.any { it.read != true }) {
                items.forEach { readIds.add(it.id) }
                badge.count = 0
                tryOrNull { MoodleAPI.raw("core_message_mark_all_notifications_as_read", mapOf("useridto" to uid)) }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
        loading = false
    }

    // Opening a notification marks it read (on the server too), so the tab badge goes down
    suspend fun markRead(n: Notif) {
        if (isRead(n)) return
        readIds.add(n.id)
        badge.count = maxOf(badge.count - 1, 0)
        tryOrNull { MoodleAPI.raw("core_message_mark_notification_read", mapOf("notificationid" to n.id)) }
    }

    suspend fun markAllRead() {
        items.forEach { readIds.add(it.id) }
        badge.count = 0
        tryOrNull { MoodleAPI.raw("core_message_mark_all_notifications_as_read", mapOf("useridto" to uid)) }
    }

    SavedFirstEffect(uid) { load() }

    Column(Modifier.fillMaxSize()) {
        TabTitle("Alerts") {
            if (unread > 0) T("Mark all read", Theme.accent, 14, FontWeight.SemiBold,
                modifier = Modifier.clickable { scope.launch { markAllRead() } }.padding(8.dp))
        }
        Refreshable(onRefresh = { load() }, modifier = Modifier.weight(1f).fillMaxWidth().headerTopFade(24.dp)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp + LocalTabBarInset.current), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (CourseCatalog.courses.isNotEmpty() || AppPreferences.mutedCourses.isNotEmpty()) {
                    item {
                        val availableCourses = remember(items, CourseCatalog.courses.size) {
                            CourseCatalog.courses.map { it.subjectName }
                                .filter { sn -> items.any { n -> ((n.subject ?: "") + " " + (n.smallmessage ?: "")).contains(sn, ignoreCase = true) } }
                                .distinct()
                                .sortedBy { it.lowercase() }
                                .ifEmpty { CourseCatalog.courses.map { it.subjectName }.distinct().sortedBy { it.lowercase() } }
                        }
                        var courseMenuOpen by remember { mutableStateOf(false) }
                        var mutedMenuOpen by remember { mutableStateOf(false) }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (availableCourses.isNotEmpty()) {
                                val selected = courseFilter != null
                                Box {
                                    Row(
                                        Modifier
                                            .clip(CircleShape)
                                            .background(if (selected) Theme.accent else Theme.surface2)
                                            .border(1.dp, if (selected) Color.Transparent else Theme.line, CircleShape)
                                            .clickable { courseMenuOpen = true }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        T(courseFilter ?: "All subjects", if (selected) Theme.onAccent else Theme.txt, 13, FontWeight.SemiBold, maxLines = 1)
                                        Icon(Icons.Filled.ExpandMore, null, tint = if (selected) Theme.onAccent else Theme.txt, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(expanded = courseMenuOpen, onDismissRequest = { courseMenuOpen = false }) {
                                        DropdownMenuItem(
                                            text = { T("All subjects", Theme.txt, 14) },
                                            trailingIcon = { if (courseFilter == null) Icon(Icons.Filled.Check, null, tint = Theme.accent, modifier = Modifier.size(16.dp)) },
                                            onClick = { courseFilter = null; courseMenuOpen = false }
                                        )
                                        availableCourses.forEach { sn ->
                                            DropdownMenuItem(
                                                text = { T(sn, Theme.txt, 14) },
                                                trailingIcon = { if (courseFilter == sn) Icon(Icons.Filled.Check, null, tint = Theme.accent, modifier = Modifier.size(16.dp)) },
                                                onClick = { courseFilter = sn; courseMenuOpen = false }
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (AppPreferences.mutedCourses.isNotEmpty()) {
                                val mutedList = AppPreferences.mutedCourses.sorted()
                                Box {
                                    Row(
                                        Modifier
                                            .clip(CircleShape)
                                            .background(Theme.surface2)
                                            .border(1.dp, Theme.line, CircleShape)
                                            .clickable { mutedMenuOpen = true }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Filled.NotificationsOff, null, tint = Theme.muted, modifier = Modifier.size(13.dp))
                                        T("${mutedList.size} muted", Theme.muted, 12, FontWeight.SemiBold)
                                    }
                                    DropdownMenu(expanded = mutedMenuOpen, onDismissRequest = { mutedMenuOpen = false }) {
                                        mutedList.forEach { name ->
                                            DropdownMenuItem(
                                                text = { T("Unmute: $name", Theme.txt, 14) },
                                                leadingIcon = { Icon(Icons.Filled.Notifications, null, tint = Theme.accent, modifier = Modifier.size(16.dp)) },
                                                onClick = { mutedMenuOpen = false; AppPreferences.toggleMuteCourse(name) }
                                            )
                                        }
                                        HorizontalDivider(color = Theme.softLine)
                                        DropdownMenuItem(
                                            text = { T("Unmute all", Theme.accent, 14, FontWeight.SemiBold) },
                                            onClick = {
                                                mutedMenuOpen = false
                                                mutedList.forEach { AppPreferences.toggleMuteCourse(it) }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                error?.let { e -> item { T(e, Theme.muted, 13) } }
                items(groups, key = { it.id }) { g ->
                    val n = g.primary
                    val copy = remember(n.id, n.subject, n.smallmessage) { AlertCopy.format(n) }
                    val r = g.allItems.all { isRead(it) }
                    val isExpanded = g.id in expandedGroups
                    var cardMenu by remember { mutableStateOf(false) }
                    val matchedCourse = CourseCatalog.courses.firstOrNull { c ->
                        ((n.subject ?: "") + " " + (n.smallmessage ?: "")).contains(c.subjectName, ignoreCase = true)
                    }?.subjectName
                    Box {
                        Column(Modifier.fillMaxWidth().glowCard()) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            scope.launch { g.allItems.forEach { markRead(it) } }
                                            scope.launch { AlertRouter.route(n)?.let { go(it) } }
                                        },
                                        onLongClick = if (matchedCourse != null) ({ cardMenu = true }) else null
                                    ).padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!r) {
                                        Box(Modifier.size(8.dp).clip(CircleShape).background(Theme.accent))
                                    }
                                    T(copy.title, Theme.txt, 15, if (r) FontWeight.Medium else FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                }
                                copy.message.takeIf { it.isNotBlank() }?.let { HT(it, Theme.muted, 12, maxLines = 3) }
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    T(fmt(n.timecreated), Theme.muted, 11)
                                    if (g.totalCount > 1) {
                                        T(
                                            "${g.totalCount} alerts",
                                            Theme.accent,
                                            12,
                                            FontWeight.SemiBold,
                                            modifier = Modifier.clickable {
                                                if (isExpanded) expandedGroups.remove(g.id) else expandedGroups.add(g.id)
                                            }
                                        )
                                    }
                                }
                            }
                            if (isExpanded && g.extras.isNotEmpty()) {
                                HorizontalDivider(color = Theme.softLine, thickness = 1.dp)
                                g.extras.forEachIndexed { idx, ex ->
                                    val exCopy = remember(ex.id, ex.subject, ex.smallmessage) { AlertCopy.format(ex) }
                                    Column(
                                        Modifier.fillMaxWidth()
                                            .clickable {
                                                scope.launch { markRead(ex) }
                                                scope.launch { AlertRouter.route(ex)?.let { go(it) } }
                                            }
                                            .then(if (idx < g.extras.lastIndex) Modifier.bottomLine() else Modifier)
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        T(exCopy.title, Theme.txt, 13, FontWeight.Medium)
                                        T(fmt(ex.timecreated), Theme.muted, 11)
                                    }
                                }
                            }
                        }
                        if (matchedCourse != null) {
                            DropdownMenu(expanded = cardMenu, onDismissRequest = { cardMenu = false }) {
                                DropdownMenuItem(
                                    text = { T("Mute $matchedCourse", Theme.txt, 14) },
                                    leadingIcon = { Icon(Icons.Filled.NotificationsOff, null, tint = Theme.accent, modifier = Modifier.size(18.dp)) },
                                    onClick = { cardMenu = false; AppPreferences.toggleMuteCourse(matchedCourse) }
                                )
                            }
                        }
                    }
                }
                if (loading) item { Spinner() }
                else if (groups.isEmpty() && error == null) item { T("You have no alerts", Theme.muted) }
            }
        }
    }
}

/** An alert shown from its own text: the in-app fallback for announcements whose link cannot be turned into a discussion. */
@Composable
fun AlertDetailScreen(title: String, body: String, time: Long, url: String, onBack: () -> Unit, go: Go) {
    DetailScaffold(title, onBack) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(Modifier.fillMaxWidth().glowCard(12.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(title, Theme.txt, 15, FontWeight.SemiBold)
                if (time > 0) T(fmt(time), Theme.muted, 12)
                if (body.plainText.isNotEmpty()) HT(body, Theme.txt)
            }
            if (url.isNotEmpty()) QuietButton("Open on the website", modifier = Modifier.fillMaxWidth()) { go(WebRoute(url, title)) }
        }
    }
}

// MARK: - Profile

@Composable
fun ProfileScreen() {
    val app = LocalApp.current
    Column(Modifier.fillMaxSize()) {
        TabTitle("Profile")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            app.site?.userpictureurl?.takeIf { it.isNotEmpty() }?.let {
                AsyncImage(MoodleAPI.fileURL(it), null, Modifier.size(96.dp).clip(CircleShape).background(Theme.surface2),
                    contentScale = ContentScale.Crop)
            }
            T(app.site?.fullname ?: "", Theme.txt, 20, FontWeight.SemiBold)
            T(app.site?.sitename ?: "iTa'leem", Theme.muted)

            FinalExamCalculator(Modifier.padding(top = 6.dp))

            QuietButton("Sign out", Tone.red.copy(alpha = 0.85f), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                app.signOut()
            }
        }
    }
}

// MARK: - Final exam calculator

private enum class Weight { SIXTY, FIFTY, CUSTOM }
private class GradeRow(val letter: String, val threshold: Double, val remark: String)

// Lowest grade shown is B-
private val grades = listOf(
    GradeRow("A", 80.0, "Excellent"), GradeRow("A-", 75.0, "Extremely Good"), GradeRow("B+", 70.0, "Very Good"),
    GradeRow("B", 65.0, "Good"), GradeRow("B-", 60.0, "Fairly Good")
)

private fun cleanNum(v: Double): String {
    val r = Math.round(v * 100) / 100.0
    return if (r == Math.rint(r)) r.toInt().toString() else String.format(Locale.US, "%.2f", r).trimEnd('0')
}

@Composable
fun FinalExamCalculator(modifier: Modifier = Modifier) {
    var weight by remember { mutableStateOf(Weight.SIXTY) }
    var customText by remember { mutableStateOf("") }
    var camsText by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current

    fun number(s: String) = s.trim().replace(",", ".").toDoubleOrNull()
    val camsTotal: Double? = when (weight) {
        Weight.SIXTY -> 60.0
        Weight.FIFTY -> 50.0
        Weight.CUSTOM -> number(customText)?.takeIf { it > 0 && it < 100 }
    }
    val examTotal = camsTotal?.let { 100 - it }
    val cams = number(camsText)
    val customInvalid = weight == Weight.CUSTOM && customText.isNotEmpty() && camsTotal == null
    val camsInvalid = if (cams != null && camsTotal != null) (cams < 0 || cams > camsTotal)
                      else camsText.isNotEmpty() && cams == null
    val ready = camsTotal != null && cams != null && !camsInvalid

    Column(modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Filled.Calculate, null, tint = Theme.accent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T("Final exam calculator", Theme.txt, 17, FontWeight.SemiBold)
                T("Marks needed for each grade", Theme.muted, 12)
            }
            IconButton({ focus.clearFocus() }) { Icon(Icons.Filled.KeyboardHide, "Hide keyboard", tint = Theme.accent) }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("CAMS is out of", Theme.muted, 12, FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("60", weight == Weight.SIXTY, Modifier.weight(1f)) { weight = Weight.SIXTY; focus.clearFocus() }
                Chip("50", weight == Weight.FIFTY, Modifier.weight(1f)) { weight = Weight.FIFTY; focus.clearFocus() }
                Chip("Custom", weight == Weight.CUSTOM, Modifier.weight(1f)) { weight = Weight.CUSTOM; focus.clearFocus() }
            }
        }

        if (weight == Weight.CUSTOM) CalcInput("CAMS total", "marks", "e.g. 70", customText, { customText = it }, customInvalid)
        CalcInput("Your CAMS mark", camsTotal?.let { "/ ${cleanNum(it)}" } ?: "/ ?", "0", camsText, { camsText = it }, camsInvalid)

        if (customInvalid) T("CAMS total must be between 1 and 99.", Tone.red.copy(alpha = 0.85f), 13)
        else if (camsInvalid && camsTotal != null) T("CAMS mark must be between 0 and ${cleanNum(camsTotal)}.", Tone.red.copy(alpha = 0.85f), 13)

        HorizontalDivider(color = Theme.line)

        if (ready && cams != null && examTotal != null) {
            Column {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Theme.titleBar)
                    .padding(horizontal = 12.dp, vertical = 8.dp)) {
                    T("Grade", Theme.muted, 12, FontWeight.Medium, Modifier.width(56.dp))
                    T("Remark", Theme.muted, 12, FontWeight.Medium, Modifier.weight(1f))
                    T("Exam needed (/${cleanNum(examTotal)})", Theme.muted, 12, FontWeight.Medium)
                }
                grades.forEachIndexed { i, g ->
                    val needed = ceil((g.threshold - cams) * 100) / 100
                    Row(Modifier.fillMaxWidth().then(if (i < grades.size - 1) Modifier.bottomLine() else Modifier)
                        .padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(g.letter, Theme.accent, 17, FontWeight.SemiBold, Modifier.width(56.dp))
                        T(g.remark, Theme.muted, 13, modifier = Modifier.weight(1f))
                        if (needed <= 0) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Filled.CheckCircle, null, tint = Theme.accent, modifier = Modifier.size(16.dp))
                                T("Secured", Theme.accent, 15, FontWeight.SemiBold)
                            }
                        } else if (needed > examTotal) {
                            T("Not achievable", Tone.red.copy(alpha = 0.8f), 15)
                        } else {
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                T("${cleanNum(needed / examTotal * 100)}%", Theme.txt, 15, FontWeight.SemiBold)
                                T("${cleanNum(needed)} / ${cleanNum(examTotal)}", Theme.muted, 11)
                            }
                        }
                    }
                }
            }
        } else {
            T("Enter your CAMS mark to see what you need in the final exam.", Theme.muted, 13)
        }
    }
}

@Composable
private fun CalcInput(title: String, suffix: String, placeholder: String, value: String, onChange: (String) -> Unit, invalid: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T(title, Theme.muted, 12, FontWeight.Medium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppField(value, onChange, placeholder, Modifier.weight(1f),
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), invalid = invalid,
                container = Theme.surface2, shape = RoundedCornerShape(10.dp))
            T(suffix, Theme.muted, 15)
        }
    }
}
