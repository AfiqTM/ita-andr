@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*

/**
 * The Website tab: the iTa'leem site, drawn in the app theme's colours and fonts (see WebTheme). One WebView lives for the whole app
 * session, so switching tabs never reloads or loses the page.
 */
class SiteBrowser(private val ctx: Context) {
    var loadProgress by mutableFloatStateOf(0f)
    var isLoading by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var currentUrl by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false
    private var loginRetried = false
    private var wantedUrl: String? = null   // last good page, where to resume after a re-login
    private var retryJob: Job? = null
    private var userid = 0

    /** Set by MainActivity so <input type=file> on the website can open the system picker. */
    var onFileChooser: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)? = null

    private val home get() = "${Site.URL}/my/"

    @SuppressLint("SetJavaScriptEnabled")
    val webView: WebView = WebView(ctx).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.setSupportMultipleWindows(false)
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        setBackgroundColor(themeBg())

        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                WebTheme.intercept(ctx, request.url)
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                isLoading = true; currentUrl = url
                view.evaluateJavascript(WebTheme.js(ThemeStore.theme), null)
            }
            override fun onPageCommitVisible(view: WebView, url: String?) {
                view.evaluateJavascript(WebTheme.js(ThemeStore.theme), null)   // colour pass before the first paint is seen
            }
            override fun onPageFinished(view: WebView, url: String?) {
                isLoading = false
                view.evaluateJavascript(WebTheme.js(ThemeStore.theme), null)
                canGoBack = view.canGoBack(); canGoForward = view.canGoForward()
                currentUrl = url
                if (url != null) handleFinish(url)
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                canGoBack = view.canGoBack(); canGoForward = view.canGoForward()
            }
            // Only real "other app" links go to Android; everything else stays in the page.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                val scheme = u.scheme?.lowercase() ?: return false
                if (scheme in listOf("mailto", "tel", "sms", "geo", "market", "intent")) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    catch (e: Exception) { /* no app for it */ }
                    return true
                }
                return false
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && error.errorCode != WebViewClient.ERROR_UNSUPPORTED_SCHEME) {
                    notice = "Couldn't load the page: ${error.description}"
                }
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) { loadProgress = newProgress / 100f }
            override fun onShowFileChooser(
                webView: WebView, callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams
            ): Boolean = onFileChooser?.invoke(callback, params) ?: false
        }
        // Files the page can't display (zip, docx forced-download, ...) go to the system download manager
        setDownloadListener { url, userAgent, disposition, mime, _ ->
            try {
                val name = URLUtil.guessFileName(url, disposition, mime)
                val req = DownloadManager.Request(Uri.parse(url))
                    .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                    .addRequestHeader("User-Agent", userAgent)
                    .setMimeType(mime)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                notice = "Downloading $name \u2026 (see your notifications)"
            } catch (e: Exception) {
                notice = "Download failed: ${e.message}"
            }
        }
    }

    private fun themeBg(): Int = android.graphics.Color.rgb(
        ((ThemeStore.theme.palette.bg shr 16) and 255).toInt(), ((ThemeStore.theme.palette.bg shr 8) and 255).toInt(),
        (ThemeStore.theme.palette.bg and 255).toInt())

    /** Re-skins the page that is open (and the empty background) after a theme switch */
    fun applyTheme() {
        webView.setBackgroundColor(themeBg())
        webView.evaluateJavascript(WebTheme.js(ThemeStore.theme), null)
    }

    // ---- loading / sign-in ----
    //
    // Order of attempts, so Moodle's one-key-per-6-minutes limit is rarely touched:
    //   1. the web view's cookie session (restored from the encrypted store after a relaunch)
    //   2. a one-time auto-login key, only when there is no usable session
    //   3. if Moodle says "too soon", wait out the cooldown and retry automatically

    /** Called when the tab first appears. */
    fun startIfNeeded(uid: Int) {
        userid = uid
        if (started) return
        started = true
        restoreSessionCookie()
        scope.launch { open(home) }
    }

    suspend fun open(target: String, force: Boolean = false) {
        notice = null
        retryJob?.cancel(); retryJob = null
        wantedUrl = target
        loginRetried = false
        val api = MoodleAPI
        if (!force && (hasSessionCookie() || api.privateToken == null || api.autologinWait > 0)) {
            webView.loadUrl(target)      // rely on the saved session
        } else {
            loginRetried = true          // a failed key shouldn't trigger another one
            webView.loadUrl(api.autologin(target, userid, force = true))
        }
    }

    fun goHome() { scope.launch { open(home) } }

    fun reload() { if (webView.url == null) goHome() else webView.reload() }

    private val resumeUrl get() = wantedUrl ?: home

    private fun handleFinish(url: String) {
        val u = Uri.parse(url)
        if ((u.path ?: "").contains("/login/")) {
            if (!loginRetried) {
                loginRetried = true
                scope.launch { recoverSession() }
            } else if (retryJob == null) {
                notice = "You're signed out. Sign in on this page; the session is saved, so you shouldn't need to again for a while."
            }
        } else {
            loginRetried = false
            retryJob?.cancel(); retryJob = null
            if (u.host == Site.HOST) wantedUrl = url
            persistSessionCookie()
        }
    }

    // The saved session is gone or expired: get a key if allowed, otherwise wait and retry on our own.
    private suspend fun recoverSession() {
        val api = MoodleAPI
        if (api.privateToken == null) {
            notice = "You're signed out. Sign in on this page; the session is saved, so you shouldn't need to again for a while."
            return
        }
        val wait = api.autologinWait
        if (wait > 0) { waitAndRetry(wait + 5); return }
        val u = api.autologin(resumeUrl, userid, force = true)
        if ((Uri.parse(u).path ?: "").contains("autologin")) webView.loadUrl(u) else waitAndRetry(60)
    }

    private fun waitAndRetry(seconds: Long) {
        retryJob?.cancel()
        notice = "Automatic sign-in is on cooldown (Moodle allows one every 6 minutes). Retrying by itself, or sign in on this page."
        retryJob = scope.launch {
            var delaySec = seconds
            repeat(8) {
                delay(delaySec * 1000)
                val wait = MoodleAPI.autologinWait
                if (wait > 0) { delaySec = wait + 5; return@repeat }
                val u = MoodleAPI.autologin(resumeUrl, userid, force = true)
                if ((Uri.parse(u).path ?: "").contains("autologin")) {
                    notice = null
                    retryJob = null
                    webView.loadUrl(u)
                    return@launch
                }
                delaySec = 60
            }
            retryJob = null
        }
    }

    // ---- session cookie: made persistent and mirrored into the encrypted store so it survives the app being closed ----

    private fun cookieString(): String = CookieManager.getInstance().getCookie(Site.URL) ?: ""

    private fun hasSessionCookie(): Boolean = cookieString().contains("MoodleSession")

    private fun persistSessionCookie() {
        val cm = CookieManager.getInstance()
        val pairs = cookieString().split(";").map { it.trim() }.filter { it.startsWith("MoodleSession") }
        if (pairs.isEmpty()) return
        for (p in pairs) cm.setCookie(Site.URL, "$p; Path=/; Max-Age=604800; Secure; HttpOnly")
        cm.flush()
        Prefs.secure.edit().putString("site.cookie", pairs.joinToString("; ")).apply()
    }

    private fun restoreSessionCookie() {
        if (hasSessionCookie()) return
        val saved = Prefs.secure.getString("site.cookie", null) ?: return
        val cm = CookieManager.getInstance()
        for (p in saved.split(";").map { it.trim() }.filter { it.isNotEmpty() }) {
            cm.setCookie(Site.URL, "$p; Path=/; Max-Age=604800; Secure; HttpOnly")
        }
        cm.flush()
    }

    private fun report(msg: String) { notice = msg }

    fun resetForSignOut() {
        started = false
        loginRetried = false
        wantedUrl = null
        retryJob?.cancel(); retryJob = null
        notice = null
        webView.loadUrl("about:blank")
        webView.clearHistory()
        webView.clearCache(true)
    }

    companion object {
        /** Call when signing out: forgets the website login too, so the next person isn't signed in. */
        fun wipeSession() {
            Prefs.secure.edit().remove("site.cookie").apply()
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
    }
}

// MARK: - Website tab

@Composable
fun SiteBrowserScreen(browser: SiteBrowser) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    LaunchedEffect(app.site?.userid) { browser.startIfNeeded(app.site?.userid ?: 0) }
    BackHandler(enabled = browser.canGoBack) { browser.webView.goBack() }
    LaunchedEffect(ThemeStore.theme) { browser.applyTheme() }

    Column(Modifier.fillMaxSize().background(Theme.bg)) {
        if (browser.isLoading) {
            LinearProgressIndicator(progress = { browser.loadProgress }, color = Theme.accent, trackColor = Theme.line,
                modifier = Modifier.fillMaxWidth().height(2.dp))
        } else Spacer(Modifier.height(2.dp))
        browser.notice?.let {
            T(it, Theme.txt, 13, modifier = Modifier.fillMaxWidth().background(Theme.surface2)
                .clickable { browser.notice = null }.padding(10.dp))
        }
        AndroidView(
            factory = {
                (browser.webView.parent as? ViewGroup)?.removeView(browser.webView)
                browser.webView
            },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Row(
            Modifier.fillMaxWidth().background(Theme.surface).topLine().padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val btn = Modifier.size(40.dp)
            val ic = Modifier.size(20.dp)
            IconButton({ browser.webView.goBack() }, btn, enabled = browser.canGoBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", ic, tint = if (browser.canGoBack) Theme.accent else Theme.muted.copy(alpha = 0.4f))
            }
            IconButton({ browser.webView.goForward() }, btn, enabled = browser.canGoForward) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Forward", ic, tint = if (browser.canGoForward) Theme.accent else Theme.muted.copy(alpha = 0.4f))
            }
            Spacer(Modifier.weight(1f))
            IconButton({ if (browser.isLoading) browser.webView.stopLoading() else browser.reload() }, btn) {
                Icon(if (browser.isLoading) Icons.Filled.Close else Icons.Filled.Refresh, "Reload", ic, tint = Theme.accent)
            }
            IconButton({ browser.goHome() }, btn) { Icon(Icons.Filled.Home, "Home", ic, tint = Theme.accent) }
            browser.currentUrl?.let { u ->
                IconButton({
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (e: Exception) {}
                }, btn) { Icon(Icons.Filled.OpenInBrowser, "Open in browser", ic, tint = Theme.accent) }
            }
        }
    }
}

// MARK: - Any other web page (quizzes, pages, attendance report, notification links ...)

@Composable
fun WebPage(url: String, theme: Boolean = true, modifier: Modifier = Modifier) {
    val startUrl = url   // (inside WebView.apply, a bare `url` would mean WebView.getUrl())
    var web: WebView? by remember { mutableStateOf(null) }
    var pct by remember { mutableFloatStateOf(0f) }
    var loading by remember { mutableStateOf(true) }
    BackHandler(enabled = web?.canGoBack() == true) { web?.goBack() }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }

    Column(modifier) {
        if (loading) LinearProgressIndicator(progress = { pct }, color = Theme.accent, trackColor = Theme.line,
            modifier = Modifier.fillMaxWidth().height(2.dp))
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { c ->
                @SuppressLint("SetJavaScriptEnabled")
                val w = WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    setBackgroundColor(android.graphics.Color.rgb(
                        ((ThemeStore.theme.palette.bg shr 16) and 255).toInt(), ((ThemeStore.theme.palette.bg shr 8) and 255).toInt(),
                        (ThemeStore.theme.palette.bg and 255).toInt()))
                    CookieManager.getInstance().setAcceptCookie(true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                            if (theme) WebTheme.intercept(c, request.url) else null
                        override fun onPageStarted(view: WebView, u: String?, favicon: Bitmap?) {
                            loading = true
                            if (theme) view.evaluateJavascript(WebTheme.js(ThemeStore.theme), null)
                        }
                        override fun onPageFinished(view: WebView, u: String?) {
                            loading = false
                            if (theme) view.evaluateJavascript(WebTheme.js(ThemeStore.theme), null)
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, p: Int) { pct = p / 100f }
                    }
                    setDownloadListener { dl, ua, cd, mime, _ ->
                        try {
                            val name = URLUtil.guessFileName(dl, cd, mime)
                            val req = DownloadManager.Request(Uri.parse(dl))
                                .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(dl) ?: "")
                                .addRequestHeader("User-Agent", ua).setMimeType(mime)
                                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                            (c.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                        } catch (e: Exception) { /* ignore */ }
                    }
                    loadUrl(startUrl)
                }
                web = w
                w
            }
        )
    }
}

/** Opens a normal website page already logged in (auto-login key if there is no web session). */
@Composable
fun WebActivityScreen(url: String, title: String, onBack: () -> Unit) {
    val app = LocalApp.current
    var resolved by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        val ownSite = android.net.Uri.parse(url).host.equals(Site.HOST, ignoreCase = true)
        resolved = if (ownSite) MoodleAPI.autologin(url, app.site?.userid ?: 0) else url
    }
    DetailScaffold(title, onBack) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(Theme.bg)) {
            val r = resolved
            if (r != null) WebPage(r, modifier = Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner() }
        }
    }
}
