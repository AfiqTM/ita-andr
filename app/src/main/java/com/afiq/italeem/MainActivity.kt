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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
        if (r.resultCode == RESULT_OK) DriveAuth.onConsentResult(this, r.data) else DriveAuth.consentCancelled()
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
            ITaleemTheme {
                CompositionLocalProvider(LocalApp provides app) {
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
            }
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

private enum class Tab(val label: String, val icon: ImageVector) {
    COURSES("My courses", Icons.Filled.Book),
    ASSIGNMENTS("Assignments", Icons.Filled.Checklist),
    ALERTS("Alerts", Icons.Filled.Notifications),
    WEBSITE("Website", Icons.Filled.Public),
    OTHERS("Others", Icons.Filled.Pending)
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
        tryOrNull { OfflineQueue.flush() }   // changes made offline, if the phone is online now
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
                tryOrNull { Notifier.checkIncoming(uid) }
                delay(60_000)
            }
        }
    }

    NavHost(nav, startDestination = MainRoute) {
        composable<MainRoute> { MainTabs(go) }
        composable<CourseRoute> { e -> val r = e.toRoute<CourseRoute>(); CourseDetailScreen(r.id, r.title, back, go) }
        composable<WebRoute> { e -> val r = e.toRoute<WebRoute>(); WebActivityScreen(r.url, r.title, back) }
        composable<FileRoute> { e -> val r = e.toRoute<FileRoute>(); FileOpenScreen(r.url, r.title, back) }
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
        composable<ChatsRoute> { ChatListScreen(back, go) }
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
        composable<ChatOpenRoute> { e -> val r = e.toRoute<ChatOpenRoute>(); ChatOpenScreen(r.userid, r.name, r.imageUrl, back) }
    }
}

@Composable
private fun MainTabs(go: Go) {
    val app = LocalApp.current
    var tab by rememberSaveable { mutableStateOf(Tab.COURSES) }
    Scaffold(
        containerColor = Theme.bg,
        bottomBar = {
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
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                Tab.COURSES -> CoursesScreen(go)
                Tab.ASSIGNMENTS -> AssignmentsTabScreen(go)
                Tab.ALERTS -> AlertsScreen(go)
                Tab.WEBSITE -> SiteBrowserScreen(app.browser)
                Tab.OTHERS -> OthersScreen(go)
            }
            OfflineBanner(Modifier.align(androidx.compose.ui.Alignment.TopCenter))
        }
    }
}

/**
 * Floating, rounded tab bar like the iOS one. It scrolls sideways when the tabs don't fit the screen,
 * and slides the selected tab into view.
 */
@Composable
private fun FloatingTabBar(selected: Tab, badge: (Tab) -> Int, onSelect: (Tab) -> Unit) {
    val tabs = Tab.values()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val inner = maxWidth - 12.dp                       // minus the bar's own padding
        val itemW = maxOf(76.dp, inner / tabs.size)        // all five fit on wide screens, otherwise it scrolls
        val shape = RoundedCornerShape(34.dp)

        LaunchedEffect(selected, itemW, inner) {
            val item = with(density) { itemW.toPx() }
            val view = with(density) { inner.toPx() }
            scroll.animateScrollTo((item * (selected.ordinal + 0.5f) - view / 2f).toInt().coerceAtLeast(0))
        }

        Row(
            Modifier.fillMaxWidth()
                .shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(lerp(Theme.surface, Theme.line, 0.8f))
                .border(1.dp, Theme.line, shape)
                .horizontalScroll(scroll)
                .padding(6.dp)
        ) {
            for (t in tabs) {
                val on = t == selected
                val n = badge(t)
                val tint = if (on) Theme.accent else Theme.txt
                Column(
                    Modifier.width(itemW).clip(RoundedCornerShape(28.dp))
                        .background(if (on) Theme.bg else Color.Transparent)
                        .clickable { onSelect(t) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    BadgedBox(badge = {
                        if (n > 0) Badge(containerColor = Theme.accent, contentColor = Theme.onAccent) { Text(n.toString()) }
                    }) { Icon(t.icon, t.label, tint = tint, modifier = Modifier.size(26.dp)) }
                    T(t.label, tint, 11, if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}
