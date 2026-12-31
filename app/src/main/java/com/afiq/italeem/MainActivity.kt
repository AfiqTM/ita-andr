@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.Manifest
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
    WEBSITE("Website"),
    OTHERS("Others")
}

/** Solid (filled) tab icons in the style of the iOS SF Symbols, drawn so they match the theme tint exactly. */
@Composable
private fun TabGlyph(tab: Tab, tint: Color, label: String) {
    when (tab) {
        Tab.ALERTS -> Icon(Icons.Filled.Notifications, label, tint = tint, modifier = Modifier.size(26.dp))
        Tab.WEBSITE -> Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_website_tab), label, tint = tint, modifier = Modifier.size(26.dp))
        else -> Canvas(Modifier.size(if (tab == Tab.COURSES) 26.dp else 24.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val u = size.width / 24f
            when (tab) {
                Tab.COURSES -> {
                    // iOS SF Symbol books.vertical.fill: 3 thicker spines, hairline cutouts, bottom-aligned leaning right book
                    val r = CornerRadius(1.25f * u)
                    val band = 0.7f * u
                    // Book 1 (left, vertical, medium-tall)
                    drawRoundRect(tint, Offset(2.0f * u, 4.6f * u), Size(5.0f * u, 16.4f * u), r)
                    drawRect(Color.Black, Offset(2.0f * u, 7.4f * u), Size(5.0f * u, band), blendMode = BlendMode.Clear)
                    drawRect(Color.Black, Offset(2.0f * u, 17.8f * u), Size(5.0f * u, band), blendMode = BlendMode.Clear)
                    // Book 2 (middle, vertical, tallest)
                    drawRoundRect(tint, Offset(8.0f * u, 2.4f * u), Size(5.2f * u, 18.6f * u), r)
                    drawRect(Color.Black, Offset(8.0f * u, 5.4f * u), Size(5.2f * u, band), blendMode = BlendMode.Clear)
                    drawRect(Color.Black, Offset(8.0f * u, 17.8f * u), Size(5.2f * u, band), blendMode = BlendMode.Clear)
                    // Book 3 (right, leaning outward to the right, bottom flush with Books 1 & 2)
                    rotate(-15f, pivot = Offset(14.0f * u, 4.4f * u)) {
                        drawRoundRect(tint, Offset(14.0f * u, 4.4f * u), Size(5.0f * u, 17.2f * u), r)
                        drawRect(Color.Black, Offset(14.0f * u, 7.2f * u), Size(5.0f * u, band), blendMode = BlendMode.Clear)
                        drawRect(Color.Black, Offset(14.0f * u, 18.2f * u), Size(5.0f * u, band), blendMode = BlendMode.Clear)
                    }
                }
                Tab.ASSIGNMENTS -> {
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
                else -> {
                    // solid circle with three dots punched out
                    drawCircle(tint, 10.5f * u, Offset(12f * u, 12f * u))
                    for (dx in listOf(-4.6f, 0f, 4.6f))
                        drawCircle(Color.Black, 1.45f * u, Offset((12f + dx) * u, 12f * u), blendMode = BlendMode.Clear)
                }
            }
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
    LaunchedEffect(uid) { if (uid > 0) DriveSync.configure(ctx) }
    LaunchedEffect(DriveAuth.signedIn) { if (DriveAuth.signedIn) DriveSync.syncNow(force = true) }

    // Refresh the badges + widget data on launch, and again each time the app comes back to the foreground
    suspend fun refreshAll() {
        if (uid <= 0) return
        app.notifs.refresh(uid)
        app.assignments.load(uid)
        tryOrNull { AttendanceSync.refresh(uid) }
        tryOrNull { AutoAttendance.refreshAndPlan(uid) }   // Auto Attendance: new sessions, then re-arm the one background job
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
    var tab by rememberSaveable { mutableStateOf(Tab.COURSES) }
    val navBottom = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val inset = 78.dp + navBottom   // 6 + 56 (tab) + 6 (bar) + 10 (gap) + system navigation bar
    val coursesPager = androidx.compose.foundation.pager.rememberPagerState(initialPage = 1, pageCount = { 2 })
    // The pages fill the whole screen and scroll BEHIND the floating bar (like on iOS), instead of stopping above a black strip.
    Box(Modifier.fillMaxSize().background(Theme.bg)) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            CompositionLocalProvider(LocalTabBarInset provides inset) {
                // the website has its own toolbar at the bottom, so it stays above the bar
                Box(Modifier.fillMaxSize().then(if (tab == Tab.WEBSITE) Modifier.padding(bottom = inset) else Modifier)) {
                    // a short cross-fade between tabs, like the iOS tab bar
                    androidx.compose.animation.Crossfade(tab, animationSpec = androidx.compose.animation.core.tween(160), label = "tab") { t ->
                        when (t) {
                            Tab.COURSES -> androidx.compose.foundation.pager.HorizontalPager(
                                state = coursesPager,
                                modifier = Modifier.fillMaxSize()
                            ) { page ->
                                if (page == 0) NoticeboardScreen(go) else CoursesScreen(go)
                            }
                            Tab.ASSIGNMENTS -> AssignmentsTabScreen(go)
                            Tab.ALERTS -> AlertsScreen(go)
                            Tab.WEBSITE -> SiteBrowserScreen(app.browser)
                            Tab.OTHERS -> OthersScreen(go)
                        }
                    }
                }
            }
            OfflineBanner(Modifier.align(androidx.compose.ui.Alignment.TopCenter))
        }
        val barAlpha = if (tab == Tab.COURSES) {
            (coursesPager.currentPage + coursesPager.currentPageOffsetFraction).coerceIn(0f, 1f)
        } else 1f
        if (barAlpha > 0.02f) {
            Box(
                Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .graphicsLayer { alpha = barAlpha }
            ) {
                RdrFontScope(RdrFont.ROCKS) {
                    FloatingTabBar(
                        selected = tab,
                        badge = { t ->
                            when (t) {
                                Tab.ASSIGNMENTS -> app.assignments.badgeCount
                                Tab.ALERTS -> app.notifs.count
                                else -> 0
                            }
                        },
                        onSelect = { tab = it }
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
        val barBg = lerp(Theme.surface, Theme.line, if (ThemeStore.theme.light) 0.8f else 0.45f)
        val inset = if (ThemeStore.theme.light) lerp(barBg, Color.Black, 0.08f) else lerp(barBg, Theme.bg, 0.7f)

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
                        TabLabel(t.label, tint, if (on) FontWeight.SemiBold else FontWeight.Medium, labelSize, fit, t)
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