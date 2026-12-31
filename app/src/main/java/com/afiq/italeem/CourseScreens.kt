@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.afiq.italeem

import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.border
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

enum class CourseTab(val label: String) { COURSE("Course"), PARTICIPANTS("Participants"), GROUPS("Groups"), DRIVE("My Drive"), TODO("To-Do"), GRADES("Grades") }

@Composable
fun CourseDetailScreen(courseId: Int, title: String, onBack: () -> Unit, go: Go) {
    // My Drive / To-Do only appear when something is saved for this subject (same as the iOS app)
    val driveCount = DriveLibrary.files(courseId).size
    val todoCount = TodoStore.visible().count { it.completedAt == null && it.courseId == courseId }
    // Groups sits next to Participants when the course has a Group Selection activity (remembered, so the tab row does not jump)
    val groups = rememberCourseGroups(courseId)
    val tabs = CourseTab.values().filter { (it != CourseTab.DRIVE || driveCount > 0) && (it != CourseTab.TODO || todoCount > 0) && (it != CourseTab.GROUPS || groups.show) }
    // Swipe sideways to go to the next / previous tab (Course > Participants > Grades ...); tapping a label slides there too
    val pager = rememberPagerState(pageCount = { tabs.size })
    val scope = rememberCoroutineScope()
    val headScroll = rememberScrollState()
    val current = pager.currentPage.coerceIn(0, tabs.lastIndex)
    // keep the selected label in view when the tab row is wider than the screen
    LaunchedEffect(pager.targetPage, tabs.size) {
        if (tabs.size > 1) headScroll.animateScrollTo(headScroll.maxValue * pager.targetPage.coerceIn(0, tabs.lastIndex) / tabs.lastIndex)
    }
    // Where the Course list has scrolled to (dp): the photo moves up with it and the top bar turns solid
    var scrollDp by remember { mutableFloatStateOf(0f) }
    // 1 on the Course tab, 0 on any other (follows the swipe)
    val courseVis = (1f - (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)).let { if (tabs.firstOrNull() == CourseTab.COURSE) it else 0f }
    val solid = 1f - courseVis * (1f - (scrollDp / 260f).coerceIn(0f, 1f))
    Box(Modifier.fillMaxSize().background(Theme.bg)) {
        CourseBackdrop(scrollDp, courseVis)
        Column(Modifier.fillMaxSize()) {
            // status bar + back button + tab row share one cover that fades in as the photo scrolls away
            Column(Modifier.fillMaxWidth().background(Theme.bg.copy(alpha = solid)).statusBarsPadding()) {
                Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp)) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Theme.txt, modifier = Modifier.size(26.dp))
                    }
                    T(
                        title.replace("_", " ").decodedEntities,
                        Theme.txt,
                        17,
                        FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 48.dp),
                        maxLines = 1,
                        clip = true,
                        heading = true
                    )
                }
                Row(Modifier.horizontalScroll(headScroll).padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
                    tabs.forEachIndexed { i, t ->
                        Row(Modifier.clickable { scope.launch { pager.animateScrollToPage(i) } }, verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                // Reserve SemiBold width so neighbouring tabs never shift when selection changes.
                                T(t.label, Color.Transparent, 17, FontWeight.SemiBold, heading = true)
                                T(t.label, if (current == i) Theme.accent else Theme.muted, 17,
                                    if (current == i) FontWeight.SemiBold else FontWeight.Normal, heading = true)
                            }
                            if (t == CourseTab.TODO) CountBadge(todoCount)
                        }
                    }
                }
            }
            // content fades out softly as it scrolls up under the tab row (on the Course tab only once it has started scrolling)
            val fadeAmount = courseVis * (scrollDp / 24f).coerceIn(0f, 1f) + (1f - courseVis)
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().topFade(22.dp, fadeAmount), key = { tabs.getOrNull(it)?.name ?: it.toString() }) { i ->
                when (tabs.getOrNull(i) ?: CourseTab.COURSE) {
                    CourseTab.COURSE -> CourseContent(courseId, title, go) { scrollDp = it }
                    CourseTab.PARTICIPANTS -> Participants(courseId, go)
                    CourseTab.GROUPS -> CourseGroupsTab(courseId, groups.modules, go)
                    CourseTab.DRIVE -> CourseDriveTab(courseId, go)
                    CourseTab.GRADES -> Grades(courseId)
                    CourseTab.TODO -> TodoList(courseId)
                }
            }
        }
    }
}

/** Fades the top [height] of whatever is drawn (0 = no fade, 1 = fully transparent at the very top). */
private fun Modifier.topFade(height: Dp, amount: Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (amount > 0f) {
            val h = height.toPx()
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 1f - amount), 1f to Color.Black, startY = 0f, endY = h),
                size = Size(size.width, h), blendMode = BlendMode.DstIn)
        }
    }

@Composable
private fun CourseContent(courseId: Int, title: String, go: Go, onScroll: (Float) -> Unit) {
    var sections by remember { mutableStateOf<List<CourseSection>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    suspend fun load() {
        try {
            val loaded = MoodleAPI.call<List<CourseSection>>("core_course_get_contents", mapOf("courseid" to courseId))
            sections = loaded
            val mods = loaded.flatMap { it.modules }
            if (mods.any { it.modname == "assign" }) scope.launch { ActivityCache.warmAssigns(courseId) }
            if (mods.any { it.modname == "quiz" }) scope.launch { ActivityCache.warmQuizzes(courseId) }
        }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
        loading = false
    }
    SavedFirstEffect(courseId) { load() }
    LaunchedEffect(courseId) { CourseCatalog.loadIfNeeded() }

    val listState = rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    LaunchedEffect(listState) {
        snapshotFlow { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset / density else 100000f }.collect { onScroll(it) }
    }
    DisposableEffect(Unit) { onDispose { onScroll(0f) } }

    Refreshable(onRefresh = { load() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            item { CourseHeader(CourseCatalog.courses.firstOrNull { it.id == courseId }, courseId, title, go) }
            error?.let { e -> item { T(e, Theme.muted, 13, modifier = Modifier.padding(horizontal = 16.dp)) } }
            items(sections.filter { it.modules.isNotEmpty() || it.name.isNotEmpty() }, key = { it.id }) { s ->
                Box(Modifier.padding(horizontal = 16.dp)) { SectionCard(courseId, s, go) }
            }
            if (loading) item { Spinner() }
        }
    }
}

@Composable
private fun SectionCard(courseId: Int, s: CourseSection, go: Go) {
    var open by remember { mutableStateOf(true) }
    val rotation by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "sectionChevron"
    )
    Column(Modifier.fillMaxWidth().glowCard()) {
        Row(Modifier.fillMaxWidth().background(Theme.titleBar).clickable { open = !open }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            T(s.name.ifEmpty { "General" }, Theme.txt, if (ThemeStore.theme == AppTheme.RED_DEAD) 20 else 16, FontWeight.SemiBold, Modifier.weight(1f), heading = true)
            Icon(
                Icons.Filled.ExpandMore, null, tint = Theme.accent,
                modifier = Modifier.graphicsLayer { rotationZ = rotation }
            )
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = open,
            enter = androidx.compose.animation.expandVertically(
                animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 420f)
            ) + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically(
                animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 420f)
            ) + androidx.compose.animation.fadeOut()
        ) {
            Column(Modifier.fillMaxWidth()) {
                val visibleMods = s.modules.filter { it.uservisible != false }
                visibleMods.forEachIndexed { idx, mod ->
                    ModuleRow(courseId, mod, go, showLine = idx < visibleMods.lastIndex)
                }
            }
        }
    }
}

private fun iconFor(modname: String): ImageVector = when (modname) {
    "assign" -> Icons.Outlined.EditNote
    "forum" -> Icons.Outlined.Forum
    "resource" -> Icons.Outlined.Description
    "folder" -> Icons.Outlined.Folder
    "url" -> Icons.Outlined.Link
    "quiz" -> Icons.Outlined.HelpOutline
    "page" -> Icons.Outlined.Article
    "attendance" -> Icons.Outlined.CheckCircle
    "choicegroup", "groupselect" -> Icons.Outlined.Groups
    else -> Icons.Outlined.GridView
}

@Composable
private fun ModuleRow(courseId: Int, m: Module, go: Go, showLine: Boolean = true) {
    if (m.modname == "label") {
        m.description?.takeIf { it.plainText.isNotEmpty() }?.let {
            HT(it, Theme.muted, 15, modifier = Modifier.fillMaxWidth().then(if (showLine) Modifier.bottomLine() else Modifier).padding(14.dp))
        }
        return
    }
    val web = { go(WebRoute(m.url ?: Site.URL, m.name)) }
    // press and hold a file: Download / Remove download
    val resFile = if (m.modname == "resource") m.contents?.firstOrNull { it.fileurl != null } else null
    var menu by remember { mutableStateOf(false) }
    Box {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onLongClick = if (resFile != null) ({ menu = true }) else null, onClick = {
            when (m.modname) {
                "page" -> go(PageRoute(courseId, m.id, m.name))
                "forum" -> go(ForumRoute(m.instance ?: 0, m.name))
                "assign" -> go(AssignmentRoute(courseId, m.id, m.name, m.url ?: ""))
                "quiz" -> go(QuizRoute(courseId, m.id, m.name, m.url ?: ""))
                "attendance" -> go(AttendanceRoute(m.id, courseId, m.name, m.url ?: ""))
                "folder" -> go(FolderRoute(courseId, m.id, m.name))
                "resource" -> {
                    val f = m.contents?.firstOrNull()?.fileurl
                    if (f != null) go(FileRoute(MoodleAPI.fileURL(f), m.name)) else web()
                }
                // Group Selection (choicegroup / groupselect): the same in-app screen as the Groups tab
                else -> if (CourseGroups.isSelection(m)) go(GroupRoute(courseId, m.id, m.name)) else web()
            }
        }).then(if (showLine) Modifier.bottomLine() else Modifier).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(iconFor(m.modname), null, tint = Theme.accent, modifier = Modifier.size(24.dp))
        T(m.name, Theme.txt, modifier = Modifier.weight(1f))
        FileStateIcon(resFile)
    }
    FileDownloadMenu(resFile, menu) { menu = false }
    }
}

// MARK: - Files / folders

@Composable
fun FolderScreen(courseId: Int, cmid: Int, title: String, onBack: () -> Unit, go: Go) {
    var files by remember { mutableStateOf<List<ModContent>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        try {
            val secs = MoodleAPI.call<List<CourseSection>>("core_course_get_contents", mapOf("courseid" to courseId))
            files = secs.flatMap { it.modules }.firstOrNull { it.id == cmid }?.contents ?: emptyList()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
        loading = false
    }
    SavedFirstEffect(cmid) { load() }
    DetailScaffold(title, onBack) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            error?.let { T(it, Theme.muted, 13) }
            Column(Modifier.fillMaxWidth().glowCard()) {
                val validFiles = files.filter { it.fileurl != null }
                validFiles.forEachIndexed { idx, c ->
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { menu = true },
                            onClick = { go(FileRoute(MoodleAPI.fileURL(c.fileurl!!), c.filename ?: "File")) })
                            .then(if (idx < validFiles.lastIndex) Modifier.bottomLine() else Modifier)
                            .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Filled.Description, null, tint = Theme.accent)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                T(c.filename ?: "File", Theme.txt)
                                T(fmt(c.timemodified, time = false), Theme.muted, 12)
                            }
                            FileStateIcon(c)
                        }
                        FileDownloadMenu(c, menu) { menu = false }
                    }
                }
            }
            if (loading) Spinner()
        }
        Spacer(Modifier.height(16.dp))
        CamsCalculatorCard(courseId)
    }
}

/** Android's WebView can't show PDFs/Office files, so the file is downloaded and handed to a viewer app. */
@Composable
fun FileOpenScreen(url: String, title: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var file by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun open(f: File, share: Boolean) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        val i = if (share) Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                else Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { ctx.startActivity(Intent.createChooser(i, title)) }
        catch (e: Exception) { error = "No app can open this file." }
    }

    LaunchedEffect(url) {
        try {
            // a copy saved by "Download course files": used straight away when there is no internet
            val saved = withContext(Dispatchers.IO) { OfflineFileStore.localCopy(url) }
            if (saved != null && !OfflineNet.online) { file = saved; open(saved, false); return@LaunchedEffect }
            val f = try {
                val r = MoodleAPI.http(Request.Builder().url(url).build())
                if (r.code != 200) throw APIError("Download failed (HTTP ${r.code})")
                withContext(Dispatchers.IO) {
                    val dir = File(ctx.cacheDir, "dl").apply { mkdirs() }
                    File(dir, title.replace(Regex("[^A-Za-z0-9._ -]"), "_")).apply { writeBytes(r.bytes) }
                }
            } catch (e: java.io.IOException) {
                saved ?: throw e   // connection dropped: fall back to the saved copy if there is one
            }
            file = f
            open(f, false)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
    }

    DetailScaffold(title, onBack) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            val f = file
            when {
                error != null -> T(error!!, Tone.red.copy(alpha = 0.85f))
                f == null -> { Spinner(); T("Downloading\u2026", Theme.muted) }
                else -> {
                    T("Downloaded.", Theme.txt)
                    AccentButton("Open", modifier = Modifier.fillMaxWidth()) { open(f, false) }
                    QuietButton("Share", modifier = Modifier.fillMaxWidth()) { open(f, true) }
                }
            }
        }
    }
}

// MARK: - Forums

@Composable
fun ForumScreen(forumId: Int, title: String, onBack: () -> Unit, go: Go) {
    var items by remember { mutableStateOf<List<Discussion>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        try { items = MoodleAPI.call<DiscResp>("mod_forum_get_forum_discussions", mapOf("forumid" to forumId, "perpage" to 50)).discussions }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
        loading = false
    }
    SavedFirstEffect(forumId) { load() }
    DetailScaffold(title, onBack) { pad ->
        Refreshable(onRefresh = { load() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                error?.let { e -> item { T(e, Theme.muted, 13) } }
                items(items, key = { it.id }) { d ->
                    Column(Modifier.fillMaxWidth().glowCard(12.dp).clickable {
                        go(PostsRoute(d.discussion, d.name ?: d.subject ?: title))
                    }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        T(d.name ?: d.subject ?: "Discussion", Theme.txt, 15, FontWeight.SemiBold)
                        T("${d.userfullname ?: ""} \u00B7 ${fmt(d.created, time = false)}", Theme.muted, 12)
                        d.message?.takeIf { it.plainText.isNotEmpty() }?.let { HT(it, Theme.muted, 15, maxLines = 4) }
                        d.numreplies?.takeIf { it > 0 }?.let { T("$it replies", Theme.accent, 12) }
                    }
                }
                if (loading) item { Spinner() }
                else if (items.isEmpty() && error == null) item { T("No discussions yet.", Theme.muted) }
            }
        }
    }
}

@Composable
fun PostsScreen(discussionId: Int, title: String, onBack: () -> Unit) {
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        try { posts = MoodleAPI.call<PostsResp>("mod_forum_get_discussion_posts", mapOf("discussionid" to discussionId)).posts }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
        loading = false
    }
    SavedFirstEffect(discussionId) { load() }
    DetailScaffold(title, onBack) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            error?.let { e -> item { T(e, Theme.muted, 13) } }
            items(posts, key = { it.id }) { p ->
                Column(Modifier.fillMaxWidth().glowCard(12.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(p.subject ?: "", Theme.txt, 15, FontWeight.SemiBold)
                    T("${p.author?.fullname ?: ""} \u00B7 ${fmt(p.timecreated)}", Theme.muted, 12)
                    HT(p.message ?: "", Theme.txt)
                }
            }
            if (loading) item { Spinner() }
        }
    }
}

// MARK: - Grades

@Composable
private fun Grades(courseId: Int) {
    val app = LocalApp.current
    var items by remember { mutableStateOf<List<GradeItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        try {
            items = MoodleAPI.call<GradesResp>("gradereport_user_get_grade_items",
                mapOf("courseid" to courseId, "userid" to (app.site?.userid ?: 0))).usergrades.firstOrNull()?.gradeitems ?: emptyList()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
        loading = false
    }
    SavedFirstEffect(courseId) { load() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Column(Modifier.fillMaxWidth().glowCard()) {
            error?.let { T(it, Theme.muted, 13, modifier = Modifier.padding(16.dp)) }
            items.forEachIndexed { idx, g ->
                Row(Modifier.fillMaxWidth().then(if (idx < items.lastIndex) Modifier.bottomLine() else Modifier).padding(14.dp), verticalAlignment = Alignment.Top) {
                    T(g.itemname ?: "Course total", Theme.txt, modifier = Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        T(g.gradeformatted ?: "-", Theme.accent, 15, FontWeight.SemiBold)
                        g.rangeformatted?.let { T(it, Theme.muted, 12) }
                    }
                }
            }
            if (loading) Spinner()
        }
        Spacer(Modifier.height(16.dp))
        CamsCalculatorCard(courseId)
    }
}

// MARK: - Participants

@Composable
private fun Participants(courseId: Int, go: Go) {
    var people by remember { mutableStateOf<List<Person>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        try { people = MoodleAPI.call("core_enrol_get_enrolled_users", mapOf("courseid" to courseId)) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = "Participant list isn't available for this course (${e.message})" }
        loading = false
    }
    SavedFirstEffect(courseId) { load() }
    val shown = people.sortedBy { it.fullname }.filter { query.isEmpty() || it.fullname.contains(query, ignoreCase = true) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { AppField(query, { query = it }, "Search participants", Modifier.fillMaxWidth()) }
        error?.let { e -> item { T(e, Theme.muted, 13) } }
        item {
            Column(Modifier.fillMaxWidth().glowCard()) {
                shown.forEachIndexed { idx, p ->
                    Row(Modifier.fillMaxWidth().clickable { go(UserProfileRoute(p.id, courseId, p.fullname, p.profileimageurlsmall)) }
                        .then(if (idx < shown.lastIndex) Modifier.bottomLine() else Modifier).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(p.profileimageurlsmall?.let { MoodleAPI.fileURL(it) }, null,
                            Modifier.size(34.dp).clip(CircleShape).background(Theme.surface2), contentScale = ContentScale.Crop)
                        T(p.fullname, Theme.txt, modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        if (loading) item { Spinner() }
    }
}