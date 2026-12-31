@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app: AppState by viewModels()
    private var pendingChooser: ValueCallback<Array<Uri>>? = null

    private val chooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        pendingChooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        pendingChooser = null
    }

    // Google's consent screen for Drive (see DriveAuth)
    private val driveConsent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == RESULT_OK) DriveAuth.onConsentResult(this, r.data) else DriveAuth.consentCancelled(this)
    }

    // Android 13+ asks before notifications can be shown
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canPost(this)) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        DriveAuth.launchConsent = { pi -> driveConsent.launch(launchConsentRequest(pi)) }
        handleIntent(intent)
        setContent {
            NormalizedDensity { ITaleemTheme {
                CompositionLocalProvider(LocalApp provides app, androidx.compose.foundation.LocalIndication provides IosPress) {
                    Box(Modifier.fillMaxSize()) {
                        if (app.loggedIn) {
                            LaunchedEffect(Unit) { askNotificationPermission() }
                            RootNav(attachChooser = { b ->
                                b.onFileChooser = { cb, params ->
                                    pendingChooser?.onReceiveValue(null)
                                    pendingChooser = cb
                                    try { chooser.launch(params.createIntent()); true } catch (e: Exception) { pendingChooser = null; false }
                                }
                            })
                        } else LoginScreen()
                        ThemeOverlay()   // CRT scanlines (Terminal) / aged grain (Red Dead), touches pass through
                    }
                }
            } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val d = i?.data ?: return
        if (d.scheme == "moodlemobile") app.handleAuthRedirect(d)
    }
}

private enum class Tab(val label: String) {
    COURSES("Courses"),
    ASSIGNMENTS("Tasks"),
    ALERTS("Alerts"),
    OTHERS("Others"),
    WEBSITE("Website")
}

/** Solid (filled) tab icons in the style of the iOS SF Symbols, drawn so they match the theme tint exactly. */
@Composable
private fun TabGlyph(tab: Tab, tint: Color, label: String) {
    when (tab) {
        Tab.COURSES -> Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_tab_courses), label, tint = tint, modifier = Modifier.size(24.dp))
        Tab.ALERTS -> Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_tab_alerts), label, tint = tint, modifier = Modifier.size(25.dp))
        Tab.WEBSITE -> Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_website_tab), label, tint = tint, modifier = Modifier.size(26.dp))
        Tab.OTHERS -> Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_tab_others), label, tint = tint, modifier = Modifier.size(25.dp))
        Tab.ASSIGNMENTS -> Canvas(Modifier.size(24.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val u = size.width / 24f
            // solid check circle + empty ring, with a line beside each
            drawCircle(tint, 4.2f * u, Offset(6f * u, 6.5f * u))
            val chk = Path().apply {
                moveTo(3.9f * u, 6.6f * u); lineTo(5.4f * u, 8.1f * u); lineTo(8.1f * u, 5f * u)
            }
            drawPath(chk, Color.Black, style = Stroke(1.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = BlendMode.Clear)
            drawCircle(tint, 3.5f * u, Offset(6f * u, 17.5f * u), style = Stroke(1.8f * u))
            drawLine(tint, Offset(12.5f * u, 6.5f * u), Offset(21.5f * u, 6.5f * u), 2.2f * u, StrokeCap.Round)
            drawLine(tint, Offset(12.5f * u, 17.5f * u), Offset(21.5f * u, 17.5f * u), 2.2f * u, StrokeCap.Round)
        }
    }
}

@Composable
fun RootNav(attachChooser: (SiteBrowser) -> Unit) {
    val app = LocalApp.current
    val nav = rememberNavController()
    val go: Go = { r ->
        when (r) {
            is CourseRoute -> nav.navigate(r)
            is WebRoute -> nav.navigate(r)
            is FileRoute -> nav.navigate(r)
            is PageRoute -> nav.navigate(r)
            is FolderRoute -> nav.navigate(r)
            is ForumRoute -> nav.navigate(r)
            is PostsRoute -> nav.navigate(r)
            is AssignmentRoute -> nav.navigate(r)
            is AttendanceRoute -> nav.navigate(r)
            is UserProfileRoute -> nav.navigate(r)
            is PhotoRoute -> nav.navigate(r)
            is ChatsRoute -> nav.navigate(r)
            is ChatThreadRoute -> nav.navigate(r)
            is ChatOpenRoute -> nav.navigate(r)
            is TodoRoute -> nav.navigate(r)
            is CalcRoute -> nav.navigate(r)
            is ThemesRoute -> nav.navigate(r)
            is DriveRoute -> nav.navigate(r)
            is DriveFolderRoute -> nav.navigate(r)
            is DriveFileRoute -> nav.navigate(r)
            is OfflineRoute -> nav.navigate(r)
            is AutoAttendanceRoute -> nav.navigate(r)
            is SemesterResourcesRoute -> nav.navigate(r)
            is StudyPlanRoute -> nav.navigate(r)
            is PdfRoute -> nav.navigate(r)
            is GroupRoute -> nav.navigate(r)
            is QuizRoute -> nav.navigate(r)
            is AlertRoute -> nav.navigate(r)
            is IMaluumLinkRoute -> nav.navigate(r)
            is IMaluumTimetableRoute -> nav.navigate(r)
            is IMaluumCAMRoute -> nav.navigate(r)
            is IMaluumFinalExamRoute -> nav.navigate(r)
            is IMaluumResultRoute -> nav.navigate(r)
            is IMaluumMahallahRoute -> nav.navigate(r)
            is IMaluumFinanceRoute -> nav.navigate(r)
            is PreferencesRoute -> nav.navigate(r)
            else -> Unit
        }
    }
    val back: () -> Unit = { nav.popBackStack() }
    val uid = app.site?.userid ?: 0
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { attachChooser(app.browser) }

    // Sync with the website through Google Drive (to-dos, CAMS marks, pins)
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { AppUpdater.check(ctx, manual = false) }
    LaunchedEffect(uid) { if (uid > 0) DriveSync.configure(ctx) }
    LaunchedEffect(DriveAuth.signedIn) { if (DriveAuth.signedIn) DriveSync.syncNow(force = true) }
    AppUpdateDialog()
    PhotoAccessPromptDialog()

    // Refresh the badges + widget data on launch, and again each time the app comes back to the foreground
    suspend fun refreshAll() {
        if (uid <= 0) return
        app.notifs.refresh(uid)
        app.assignments.load(uid)
        tryOrNull { AttendanceSync.refresh(uid) }
        val hideAutoAttendance = (app.site?.fullname ?: "").contains("hudha", ignoreCase = true)
        if (!hideAutoAttendance) tryOrNull { AutoAttendance.refreshAndPlan(uid) }   // Auto Attendance: new sessions, then re-arm the one background job
        tryOrNull { OfflineQueue.flush() }   // changes made offline, if the phone is online now
        // the full offline download (about every 3 days; the app keeps going after you leave the screen)
        OfflineCache.appScope.launch { tryOrNull { OfflinePrefetch.run(uid) } }
    }
    LaunchedEffect(uid) { refreshAll() }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, uid) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) scope.launch { refreshAll(); app.refreshSite() }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    // New messages / alerts: checked every 60 s while the app is on screen (the background job covers the rest)
    LaunchedEffect(uid, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                tryOrNull { kotlinx.coroutines.withContext(OfflineModes.Background) { Notifier.checkIncoming(uid) } }
                delay(60_000)
            }
        }
    }

    // Links in text (LinkAnnotation.Url) go through here: they open inside the app instead of the browser
    val systemUri = androidx.compose.ui.platform.LocalUriHandler.current
    val linkHandler = object : androidx.compose.ui.platform.UriHandler {
        override fun openUri(uri: String) {
            scope.launch {
                val r = LinkRouter.route(uri, "")
                if (r == null) { try { systemUri.openUri(uri) } catch (e: Exception) { } } else go(r)
            }
        }
    }
    CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides linkHandler) {
    NavHost(
        nav, startDestination = MainRoute,
        // iOS-style push / pop (Motion.kt)
        enterTransition = { IosMotion.push() }, exitTransition = { IosMotion.pushUnder() },
        popEnterTransition = { IosMotion.popUnder() }, popExitTransition = { IosMotion.pop() }
    ) {
        composable<MainRoute> { MainTabs(go) }
        composable<CourseRoute> { e -> val r = e.toRoute<CourseRoute>(); RdrFontScope(RdrFont.BODY) { CourseDetailScreen(r.id, r.title, back, go) } }
        composable<WebRoute> { e -> val r = e.toRoute<WebRoute>(); WebActivityScreen(r.url, r.title, back) }
        composable<FileRoute> { e -> val r = e.toRoute<FileRoute>(); FileOpenScreen(r.url, r.title, back) }
        composable<PageRoute> { e -> val r = e.toRoute<PageRoute>(); RdrFontScope(RdrFont.BODY) { PageScreen(r.courseId, r.cmid, r.name, back, go) } }
        composable<FolderRoute> { e -> val r = e.toRoute<FolderRoute>(); FolderScreen(r.courseId, r.cmid, r.title, back, go) }
        composable<ForumRoute> { e -> val r = e.toRoute<ForumRoute>(); ForumScreen(r.forumId, r.title, back, go) }
        composable<PostsRoute> { e -> val r = e.toRoute<PostsRoute>(); PostsScreen(r.discussionId, r.title, back) }
        composable<AssignmentRoute> { e -> val r = e.toRoute<AssignmentRoute>(); AssignmentScreen(r.courseId, r.cmid, r.name, r.url, back, go) }
        composable<AttendanceRoute> { e ->
            val r = e.toRoute<AttendanceRoute>()
            AttendanceScreen(r.cmid, r.courseId, r.name, r.url, back) { u, t -> go(WebRoute(u, t)) }
        }
        composable<UserProfileRoute> { e -> val r = e.toRoute<UserProfileRoute>(); UserProfileScreen(r.userid, r.courseId, r.name, r.imageUrl, back, go) }
        composable<PhotoRoute> { e -> val r = e.toRoute<PhotoRoute>(); PhotoViewerScreen(r.name, r.url1, r.url2, back) }
        composable<ChatsRoute> { RdrFontScope(RdrFont.ROCKS) { ChatListScreen(back, go) } }
        composable<ChatThreadRoute> { e -> val r = e.toRoute<ChatThreadRoute>(); ChatThreadScreen(r.convId, null, r.title, r.type, back) }
        composable<TodoRoute> { TodoScreen(back) }
        composable<CalcRoute> { CalcScreen(back) }
        composable<ThemesRoute> { ThemesScreen(back) }
        composable<DriveRoute> { MyDriveScreen(back, go) }
        composable<DriveFolderRoute> { e ->
            val r = e.toRoute<DriveFolderRoute>()
            DriveFolderScreen(DriveRef(r.id, r.name, "application/vnd.google-apps.folder"), back, go)
        }
        composable<DriveFileRoute> { e -> val r = e.toRoute<DriveFileRoute>(); DriveFileScreen(DriveRef(r.id, r.name, r.mimeType), back) }
        composable<OfflineRoute> { OfflineSupportScreen(back) }
        composable<AutoAttendanceRoute> { AutoAttendanceScreen(back) }
        composable<SemesterResourcesRoute> { SemesterResourcesScreen(back, go) }
        composable<StudyPlanRoute> { StudyPlanScreen(back) }
        composable<PdfRoute> { e -> val r = e.toRoute<PdfRoute>(); PdfScreen(r.asset, r.title, back) }
        composable<GroupRoute> { e -> val r = e.toRoute<GroupRoute>(); GroupScreen(r.courseId, r.groupId, r.name, back, go) }
        composable<QuizRoute> { e -> val r = e.toRoute<QuizRoute>(); QuizScreen(r.courseId, r.cmid, r.name, r.url, back, go) }
        composable<AlertRoute> { e -> val r = e.toRoute<AlertRoute>(); AlertDetailScreen(r.title, r.body, r.time, r.url, back, go) }
        composable<ChatOpenRoute> { e -> val r = e.toRoute<ChatOpenRoute>(); ChatOpenScreen(r.userid, r.name, r.imageUrl, back) }
        composable<IMaluumLinkRoute> { IMaluumLinkScreen(back) }
        composable<IMaluumTimetableRoute> { IMaluumTimetableScreen(back, go) }
        composable<IMaluumCAMRoute> { IMaluumCAMScreen(back) }
        composable<IMaluumFinalExamRoute> { IMaluumFinalExamScreen(back) }
        composable<IMaluumResultRoute> { IMaluumResultScreen(back) }
        composable<IMaluumMahallahRoute> { IMaluumMahallahScreen(back) }
        composable<IMaluumFinanceRoute> { IMaluumFinanceScreen(back) }
        composable<PreferencesRoute> { PreferencesScreen(back) }
    }
    }
}

/** Height of one tab slot / the selected pill. Taller than before so the icon and label sit clear of the pill's top and bottom edge (54 was too cramped, 60 looked too fat). */
private val TabHeight = 56.dp

/** Space the floating tab bar covers at the bottom; scrolling lists add it as bottom padding so their last row can be reached. */
val LocalTabBarInset = compositionLocalOf { 0.dp }

@Composable
private fun MainTabs(go: Go) {
    val app = LocalApp.current
    val tabs = Tab.values()
    val scope = rememberCoroutineScope()
    val navBottom = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val inset = 78.dp + navBottom   // 6 + 56 (tab) + 6 (bar) + 10 (gap) + system navigation bar
    // Page 0 = Noticeboard (left of Courses), Pages 1..5 = Courses, Tasks, Alerts, Others, Website
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(initialPage = 1, pageCount = { 6 })
    val selectedTab = tabs[(pagerState.currentPage - 1).coerceIn(0, tabs.lastIndex)]
    // The pages fill the whole screen and scroll BEHIND the floating bar (like on iOS), instead of stopping above a black strip.
    Box(Modifier.fillMaxSize().background(Theme.bg)) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            CompositionLocalProvider(LocalTabBarInset provides inset) {
                androidx.compose.foundation.pager.HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                        0 -> NoticeboardScreen(go)
                        1 -> CoursesScreen(go)
                        2 -> AssignmentsTabScreen(go)
                        3 -> AlertsScreen(go)
                        4 -> OthersScreen(go)
                        5 -> if (pagerState.currentPage == 5 || pagerState.targetPage == 5) {
                            Box(Modifier.fillMaxSize().padding(bottom = inset)) { SiteBrowserScreen(app.browser) }
                        } else {
                            Box(Modifier.fillMaxSize().background(Theme.bg))
                        }
                    }
                }
            }
            OfflineBanner(Modifier.align(androidx.compose.ui.Alignment.TopCenter))
        }
        val barAlpha = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
        if (barAlpha > 0.02f) {
            Box(
                Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .graphicsLayer { alpha = barAlpha }
            ) {
                RdrFontScope(RdrFont.ROCKS) {
                    FloatingTabBar(
                        selected = selectedTab,
                        badge = { t ->
                            when (t) {
                                Tab.ASSIGNMENTS -> app.assignments.badgeCount
                                Tab.ALERTS -> app.notifs.count
                                else -> 0
                            }
                        },
                        onSelect = { t ->
                            scope.launch { pagerState.animateScrollToPage(t.ordinal + 1) }
                        }
                    )
                }
            }
        }
    }
}

/**
 * Floating, rounded tab bar like the iOS one: a ~62dp pill with 24-28dp icons and 11sp labels, measured from the iOS screenshot.
 * The selected tab is a darker inset of the same bar (no ripple, no accent block); only its icon and label take the accent colour.
 * If any label is too wide for its slot (long words, mono / pixel fonts), ALL labels shrink by the same factor, so the text size stays even across the bar.
 */
@Composable
private fun FloatingTabBar(selected: Tab, badge: (Tab) -> Int, onSelect: (Tab) -> Unit) {
    val tabs = Tab.values()
    // how much each label would have to shrink to fit its slot; the smallest one is applied to every label
    val fit = remember { mutableStateMapOf<Tab, Float>() }
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 22.dp, end = 22.dp, top = 6.dp, bottom = 10.dp)) {
        val labelSize = if (ThemeStore.theme == AppTheme.RED_DEAD) 10 else 11
        val shape = RoundedCornerShape(30.dp)
        val tabShape = RoundedCornerShape(26.dp)
        val barBg = lerp(Theme.surface, Theme.line, if (ThemeStore.theme.light) 0.8f else 0.68f)
        val inset = if (ThemeStore.theme.light) lerp(barBg, Color.Black, 0.08f) else Theme.bg

        BoxWithConstraints(
            Modifier.fillMaxWidth()
                .shadow(8.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(barBg)
                .border(1.dp, Theme.line, shape)
                .padding(3.dp)
        ) {
            // One selected pill behind the tabs that slides to the tapped tab (iOS). It is the same size as a tab slot, inset
            // 2 dp on each side so neighbouring tabs never touch it, and 4 dp (the bar's padding) from the bar's top and bottom.
            val slot = maxWidth / tabs.size
            val pillX by androidx.compose.animation.core.animateDpAsState(
                slot * tabs.indexOf(selected),
                androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 450f), label = "pill"
            )
            Box(Modifier.offset(x = pillX).width(slot).height(TabHeight).padding(horizontal = 2.dp).clip(tabShape).background(inset))
            Row(Modifier.fillMaxWidth()) {
                for (t in tabs) {
                    val on = t == selected
                    val n = badge(t)
                    val tint = if (on) Theme.accent else Theme.txt
                    Column(
                        Modifier.weight(1f).height(TabHeight)
                            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { onSelect(t) },
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        BadgedBox(badge = {
                            if (n > 0) Badge(containerColor = Theme.accent, contentColor = Theme.onAccent) { Text(n.toString()) }
                        }) { TabGlyph(t, tint, t.label) }
                        Spacer(Modifier.height(3.dp))
                        TabLabel(t.label, tint, FontWeight.Medium, labelSize, fit, t)
                    }
                }
            }
        }
    }
}

/** One-line tab label. Reports how much it would need to shrink to fit its slot, then scales by the bar-wide minimum so every label has the same size. */
@Composable
private fun TabLabel(text: String, color: Color, weight: FontWeight, size: Int, fit: MutableMap<Tab, Float>, tab: Tab) {
    T(text, color, size, weight, maxLines = 1, clip = true,
        // 6 dp each side (4 dp clear of the selected pill); the size is shared, so it is chosen by the widest label
        modifier = Modifier.padding(horizontal = 6.dp).layout { m, c ->
            val p = m.measure(c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
            val need = if (p.width > c.maxWidth && p.width > 0) c.maxWidth.toFloat() / p.width else 1f
            if (fit[tab] != need) fit[tab] = need
            val k = fit.values.minOrNull() ?: need
            layout(Math.round(p.width * k), Math.round(p.height * k)) {
                p.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
            }
        })
}

/**
 * Lays the whole app out as if the screen were 440dp wide (an iPhone 16 Pro Max, which is what the reference photos come
 * from), whatever the phone's "Display size" / "Font size" settings or the window size say. The app's sizes are tuned to the
 * iOS proportions; on a smaller screen or window (e.g. 330dp) everything simply scales down in step, so a screen looks the
 * same as on the iPhone and the tab bar always fits. Text no longer follows the system font size. Wide windows
 * (tablets, landscape) only get the font-size part.
 */
@Composable
private fun NormalizedDensity(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    val wDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val k = if (wDp in 240..600) (wDp / 440f).coerceIn(0.6f, 1.3f) else 1f
    CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density * k, 1f)) { content() }
}

/** One-time explainer dialog asking for photo access for the Noticeboard gesture. */
@Composable
private fun PhotoAccessPromptDialog() {
    val ctx = LocalContext.current
    val perm = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val keySkipped = "photo.perm.skipped.v2"
    var show by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, perm) != PackageManager.PERMISSION_GRANTED &&
                !Prefs.plain.getBoolean(keySkipped, false)
        )
    }
    var limitedDialog by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val isLimited = !granted &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        if (isLimited) {
            limitedDialog = true
        } else {
            Prefs.plain.edit().putBoolean(keySkipped, true).apply()
        }
    }
    if (limitedDialog) {
        AlertDialog(
            onDismissRequest = {
                Prefs.plain.edit().putBoolean(keySkipped, true).apply()
                limitedDialog = false
            },
            containerColor = Theme.surface,
            title = {
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Ionicons.Filled.Warning,
                        contentDescription = null,
                        tint = Tone.amber,
                        modifier = Modifier.size(24.dp)
                    )
                    T("Limited access selected", Theme.txt, 17, FontWeight.SemiBold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val body = buildAnnotatedString {
                        append("You chose limited photo access, so iTa'leem won't be able to read newly taken screenshots automatically for the ")
                        withStyle(SpanStyle(color = Theme.txt, fontWeight = FontWeight.Medium)) {
                            append("Noticeboard gesture")
                        }
                        append(".")
                    }
                    T("", Theme.muted, 13, rich = body)

                    val tip = buildAnnotatedString {
                        append("Tap Open Settings \u2192 Permissions \u2192 Photos and videos \u2192 choose ")
                        withStyle(SpanStyle(color = Theme.accent, fontWeight = FontWeight.SemiBold)) {
                            append("Allow all")
                        }
                        append(".")
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Theme.accent.copy(alpha = 0.08f))
                            .border(1.dp, Theme.accent.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        T("", Theme.muted, 12, rich = tip)
                    }
                }
            },
            confirmButton = {
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .clickable {
                                Prefs.plain.edit().putBoolean(keySkipped, true).apply()
                                limitedDialog = false
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        T("Skip", Theme.muted, 14)
                    }
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(Theme.accent)
                            .clickable {
                                Prefs.plain.edit().putBoolean(keySkipped, true).apply()
                                limitedDialog = false
                                runCatching {
                                    ctx.startActivity(
                                        Intent(
                                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:${ctx.packageName}")
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        T("Open Settings", Theme.onAccent, 14, FontWeight.SemiBold)
                    }
                }
            }
        )
        return
    }
    if (!show || AppUpdater.showDialog) return

    AlertDialog(
        onDismissRequest = {
            Prefs.plain.edit().putBoolean(keySkipped, true).apply()
            show = false
        },
        containerColor = Theme.surface,
        title = {
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Ionicons.Outlined.Image,
                    contentDescription = null,
                    tint = Theme.accent,
                    modifier = Modifier.size(24.dp)
                )
                T("Allow photo access", Theme.txt, 17, FontWeight.SemiBold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val body = buildAnnotatedString {
                    append("iTa'leem uses photo access to read your latest screenshot automatically when you trigger the ")
                    withStyle(SpanStyle(color = Theme.txt, fontWeight = FontWeight.Medium)) {
                        append("Noticeboard gesture")
                    }
                    append(".")
                }
                T("", Theme.muted, 13, rich = body)

                val tip = buildAnnotatedString {
                    append("On Android 14+ / Samsung, choose ")
                    withStyle(SpanStyle(color = Theme.accent, fontWeight = FontWeight.SemiBold)) {
                        append("Allow all")
                    }
                    append(" so newly taken screenshots can be detected automatically.")
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Theme.accent.copy(alpha = 0.08f))
                        .border(1.dp, Theme.accent.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    T("", Theme.muted, 12, rich = tip)
                }
            }
        },
        confirmButton = {
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .clickable {
                            Prefs.plain.edit().putBoolean(keySkipped, true).apply()
                            show = false
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    T("Skip", Theme.muted, 14)
                }
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Theme.accent)
                        .clickable {
                            show = false
                            launcher.launch(perm)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    T("Allow access", Theme.onAccent, 14, FontWeight.SemiBold)
                }
            }
        }
    )
}