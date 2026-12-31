@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.view.ViewGroup
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceResponse
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The website, as the website.
//
// Nothing here changes how a page looks: no injected CSS, no injected fonts, no colour pass, no forced dark mode, a white
// background like a normal browser, and the app's scanline / grain effects are switched off while a page is on screen
// (WebOverlay). Only the app's own bar around the page (progress line, back / forward / reload buttons) follows the app theme.
//
//   SiteBrowser ...... the Website tab: one web view that lives for the whole session, so switching tabs never reloads it
//   WebPage .......... any other page (quizzes, attendance report, links from alerts ...): a web view of its own
//   WebActivityScreen  a page with a title bar, signed in automatically when it is on the iTa'leem site

/** What the toolbar and progress line read from a web view */
class WebState {
    var progress by mutableFloatStateOf(0f)
    var loading by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var url by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null)
    var signInNeeded by mutableStateOf(false)   // the website asks for a login the app can't do by itself: offer Chrome
    var lastConsole: String? = null      // the page's last JavaScript error, for the "blank page" notice
}

/** Number of web pages on screen. While it is above 0 the theme's overlay effects are not drawn over the site (ThemeOverlay). */
object WebOverlay {
    var pages by mutableIntStateOf(0)
}

// MARK: - Shared web view set-up

@Suppress("DEPRECATION")
private fun WebSettings.noDarkening() {
    // Android would otherwise darken the site by itself when the app's own theme is dark
    if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = false
    else if (Build.VERSION.SDK_INT >= 29) forceDark = WebSettings.FORCE_DARK_OFF
}

@SuppressLint("SetJavaScriptEnabled")
private fun WebView.configureForSite(popups: Boolean = false) {
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        textZoom = 100                       // the phone's font size doesn't resize the page
        // Website tab: a sign-in that opens its own window (window.open, then talks back to the page that opened it) needs a real
        // second window; with none, the sign-in page replaced the site and the page that opened it was lost (a white page after
        // pressing Login). Every other page: target="_blank" stays in the same page.
        setSupportMultipleWindows(popups)
        javaScriptCanOpenWindowsAutomatically = popups
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        noDarkening()
        // The default user agent says "; wv" and "Version/4.0": it marks the page as an app's web view. Some sites (login flows,
        // bot checks) then answer such a view with a script that fails, which is a white page that works fine in the browser.
        // This is the user agent of the same Chrome, without those two markers.
        userAgentString = userAgentString.replace("; wv", "").replace(Regex(" Version/\\d+(\\.\\d+)*"), "")
    }
    setBackgroundColor(AndroidColor.WHITE)
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(this@configureForSite, true)
    }
}

private object ItaleemWebAutoLogin {
    private const val MAX_STEPS = 8

    fun isLoginUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val u = Uri.parse(url)
        val host = (u.host ?: "").lowercase()
        val path = (u.path ?: "").lowercase()
        return (host.equals(Site.HOST, ignoreCase = true) && path.contains("/login/")) ||
            host.contains("cas.iium.edu.my") ||
            host.contains("login.microsoftonline.com")
    }

    fun isTargetSiteUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val u = Uri.parse(url)
        val host = (u.host ?: "").lowercase()
        val path = (u.path ?: "").lowercase()
        return host.equals(Site.HOST, ignoreCase = true) && !path.contains("/login/")
    }

    fun buildAutoFillJs(matric: String, password: String, otp: String?): String {
        val email = if (matric.contains("@")) matric else "$matric@live.iium.edu.my"
        val qMatric = org.json.JSONObject.quote(matric)
        val qEmail = org.json.JSONObject.quote(email)
        val qPass = org.json.JSONObject.quote(password)
        val qOtp = org.json.JSONObject.quote(otp.orEmpty())
        return """
            (function(){
              var host = (location.hostname || '').toLowerCase();
              var path = (location.pathname || '').toLowerCase();
              var matric = $qMatric;
              var email = $qEmail;
              var pass = $qPass;
              var otp = $qOtp;
              function vis(el){
                if(!el) return false;
                var r = el.getBoundingClientRect();
                return r.width > 0 && r.height > 0 && getComputedStyle(el).visibility !== 'hidden';
              }
              function setVal(el, v){
                try {
                  var d = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
                  if (d && d.set) d.set.call(el, v); else el.value = v;
                } catch(e) { el.value = v; }
                el.dispatchEvent(new Event('input', {bubbles:true}));
                el.dispatchEvent(new Event('change', {bubbles:true}));
              }
              // 1. iTa'leem Moodle /login/ page: click SSO button if available
              if (path.indexOf('/login/') >= 0 && host.indexOf('cas.') < 0 && host.indexOf('microsoft') < 0) {
                var sso = document.querySelector('a[href*="auth/oidc"], a[href*="cas.iium"], a[href*="login.microsoftonline"], a.login-identityprovider-btn');
                if (sso && vis(sso)) { sso.click(); return 'clicked-sso'; }
                var mu = document.querySelector('#username, input[name="username"]');
                var mp = document.querySelector('#password, input[name="password"]');
                if (vis(mu) && vis(mp)) {
                  setVal(mu, matric);
                  setVal(mp, pass);
                  var mbtn = document.querySelector('#loginbtn, button[type="submit"], input[type="submit"]');
                  if (mbtn) mbtn.click(); else if (mu.form) mu.form.submit();
                  return 'filled-cas';
                }
              }
              // 2. IIUM CAS login (matches iOS WebCASLogin.swift: OTP/2FA, credentials, trust-device)
              if (host.indexOf('cas.iium.edu.my') >= 0) {
                var tokenNames = { token:1, otp:1, code:1, totp:1, verificationcode:1, passcode:1 };
                function submitForm(form){
                  if (!form) return;
                  var btn = form.querySelector('[type="submit"], .btn-submit');
                  if (!btn) {
                    var btns = Array.prototype.slice.call(form.querySelectorAll('button, input[type="button"]'));
                    btn = btns.filter(function(b){ return vis(b) && /log\s*in|sign\s*in|submit|continue|verify/i.test((b.innerText || b.value || '')); })[0];
                  }
                  if (btn) btn.click();
                  else if (form.requestSubmit) form.requestSubmit();
                  else form.submit();
                }
                var allInputs = Array.prototype.slice.call(document.querySelectorAll('input')).filter(vis);
                var otpIn = allInputs.filter(function(i){ return tokenNames[(i.name || '').toLowerCase()]; })[0];
                var passIn = allInputs.filter(function(i){ return i.type === 'password' && !tokenNames[(i.name || '').toLowerCase()]; })[0];
                var userIn = allInputs.filter(function(i){ return (i.type === 'text' || i.type === 'email') && !tokenNames[(i.name || '').toLowerCase()]; })[0];
                if (!otpIn && !(passIn && userIn)) {
                  otpIn = allInputs.filter(function(i){ return i.type === 'password' || i.type === 'tel' || i.type === 'number'; })[0];
                }
                if (otpIn && otp && otp.length === 6) {
                  setVal(otpIn, otp);
                  if (userIn && passIn) { setVal(userIn, matric); setVal(passIn, pass); }
                  submitForm(otpIn.form || (userIn && userIn.form));
                  return 'filled-cas-otp';
                }
                if (userIn && passIn) {
                  setVal(userIn, matric);
                  setVal(passIn, pass);
                  submitForm(userIn.form || passIn.form);
                  return 'filled-cas';
                }
                if (allInputs.length > 0 && allInputs.every(function(i){ return i.type === 'text' || i.type === 'email'; })) {
                  setVal(allInputs[0], "iTa'leem Android");
                  submitForm(allInputs[0].form);
                  return 'filled-cas-device';
                }
              }
              // 3. Microsoft SSO (login.microsoftonline.com)
              if (host.indexOf('login.microsoftonline.com') >= 0) {
                var otc = document.querySelector('input[name="otc"], #idTxtBx_SAOTCC_OTC');
                if (vis(otc) && otp && otp.length === 6) {
                  setVal(otc, otp);
                  var obtn = document.querySelector('#idSubmit_SAOTCC_Continue, #idSIButton9, input[type="submit"]');
                  if (obtn) obtn.click();
                  return 'filled-ms-otp';
                }
                var mpw = document.querySelector('input[name="passwd"]:not([type="hidden"])');
                if (vis(mpw)) {
                  setVal(mpw, pass);
                  var pbtn = document.querySelector('#idSIButton9, input[type="submit"]');
                  if (pbtn) pbtn.click();
                  return 'filled-ms-pass';
                }
                var mem = document.querySelector('input[name="loginfmt"]:not([type="hidden"])');
                if (vis(mem)) {
                  setVal(mem, email);
                  var ebtn = document.querySelector('#idSIButton9, input[type="submit"]');
                  if (ebtn) ebtn.click();
                  return 'filled-ms-email';
                }
                var kmsi = document.querySelector('#KmsiCheckboxField, #idBtn_Back');
                var kbtn = document.querySelector('#idSIButton9');
                if (kmsi && vis(kbtn)) {
                  kbtn.click();
                  return 'clicked-kmsi';
                }
              }
              return 'noop';
            })();
        """.trimIndent()
    }

    fun maxSteps(): Int = MAX_STEPS
}

private class SiteClient(
    private val appCtx: Context,
    private val state: WebState,
    private val onFinished: (String) -> Unit = {},
    private val onGone: (WebView) -> Unit = {}
) : WebViewClient() {
    private fun sync(v: WebView) { state.canGoBack = v.canGoBack(); state.canGoForward = v.canGoForward() }
    private var autoLoginSteps = 0
    private var lastAutoStepAt = 0L
    private var autoLoginActive = false

    private fun runAutoLoginStep(view: WebView, url: String?) {
        IIUMLoginStore.loadIfNeeded()
        if (!IIUMLoginStore.italeemEnabled || !ItaleemWebAutoLogin.isLoginUrl(url)) return
        val now = System.currentTimeMillis()
        if (now - lastAutoStepAt < 1200L) return
        if (autoLoginSteps >= ItaleemWebAutoLogin.maxSteps()) {
            autoLoginActive = false
            state.signInNeeded = true
            IIUMLoginStore.recordLog("iTa'leem", "Web auto sign-in needed manual step", false)
            return
        }
        val creds = IIUMLoginStore.loadItaleemCredentials() ?: return
        val otp = IIUMLoginStore.activeOtpForLogin()
        autoLoginActive = true
        lastAutoStepAt = now
        autoLoginSteps++
        val js = ItaleemWebAutoLogin.buildAutoFillJs(creds.first, creds.second, otp)
        view.postDelayed({
            view.evaluateJavascript(js) { raw ->
                val res = (raw ?: "").trim('"')
                if (res == "filled-ms-email" || res == "filled-ms-pass") {
                    // Microsoft SSO transitions between email/password/TOTP without a full page reload
                    view.postDelayed({
                        lastAutoStepAt = 0L
                        runAutoLoginStep(view, view.url)
                    }, 1600L)
                }
            }
        }, 450L)
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        state.loading = true; state.url = url; sync(view)
        if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
            state.notice = null
        }
        IIUMLoginStore.loadIfNeeded()
        if (ItaleemWebAutoLogin.isLoginUrl(url)) {
            if (IIUMLoginStore.italeemEnabled && autoLoginSteps < ItaleemWebAutoLogin.maxSteps()) {
                state.signInNeeded = false
            } else {
                state.signInNeeded = true
            }
        }
    }

    private var blankRetriedFor: String? = null

    override fun onPageFinished(view: WebView, url: String?) {
        state.loading = false; state.url = url; sync(view)
        if (url != null) onFinished(url)
        if (ItaleemWebAutoLogin.isTargetSiteUrl(url) && autoLoginActive) {
            autoLoginActive = false
            autoLoginSteps = 0
            state.signInNeeded = false
            IIUMLoginStore.recordLog("iTa'leem", "Web auto sign-in", true)
        } else if (ItaleemWebAutoLogin.isLoginUrl(url) && IIUMLoginStore.italeemEnabled) {
            runAutoLoginStep(view, url)
        }
        checkBlank(view, url)
    }

    // A page that "finished" but shows nothing (the white screen): reload it once, then say what was seen
    private fun checkBlank(view: WebView, url: String?) {
        if (url == null || url.startsWith("about:") || ItaleemWebAutoLogin.isLoginUrl(url)) return
        view.postDelayed({
            if (state.loading || view.url != url) return@postDelayed
            view.evaluateJavascript(
                "(function(){var b=document.body;return (b?b.innerText.trim().length:-1)+'|'+document.documentElement.outerHTML.length+'|'+(b?b.querySelectorAll('img,canvas,video,svg,iframe,input').length:0)})()"
            ) { raw ->
                val p = (raw ?: "").trim('"').split("|")
                val text = p.getOrNull(0)?.toIntOrNull() ?: return@evaluateJavascript
                val html = p.getOrNull(1)?.toIntOrNull() ?: 0
                val media = p.getOrNull(2)?.toIntOrNull() ?: 0
                if (text > 0 || media > 0 || state.loading || view.url != url) return@evaluateJavascript
                if (blankRetriedFor != url) {
                    blankRetriedFor = url
                    view.reload()
                } else {
                    val err = state.lastConsole?.let { " Page error: $it" } ?: ""
                    state.notice = "This page loaded blank (${Uri.parse(url).path}, $html characters of HTML).$err Try Reload or \"Open in browser\"."
                }
            }
        }, 2500)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { sync(view) }

    // Only links meant for another app leave the page; everything else loads in it
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val u = request.url
        val scheme = u.scheme?.lowercase() ?: return false
        if (scheme == "http" || scheme == "https") return false
        try {
            val i = if (scheme == "intent") Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME).apply {
                addCategory(Intent.CATEGORY_BROWSABLE); component = null; selector = null
            } else Intent(Intent.ACTION_VIEW, u)
            appCtx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { /* no app for it */ }
        return true
    }

    // A certificate the phone doesn't accept (some Wi-Fi / mobile networks re-sign traffic) used to leave a silent white page
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        val why = when (error.primaryError) {
            SslError.SSL_UNTRUSTED -> "not trusted"
            SslError.SSL_EXPIRED -> "expired"
            SslError.SSL_IDMISMATCH -> "name mismatch"
            SslError.SSL_NOTYETVALID -> "not valid yet (check the phone's date and time)"
            else -> "invalid"
        }
        state.notice = "This connection's security certificate is $why, so the page was blocked. Try another network, or use \"Open in browser\"."
    }

    // An error page from the site itself (403 / 500 ...) can look blank
    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
        if (request.isForMainFrame && response.statusCode >= 400) {
            state.notice = "The site answered HTTP ${response.statusCode} for this page. Try Reload, or open it in the browser."
        }
    }

    // Android closed the page's renderer (crash, or memory pressure): without this the page stays white or the app closes
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        state.loading = false
        state.notice = if (detail.didCrash()) "The page crashed, so it was reloaded." else "Android closed the page to free memory, so it was reloaded."
        onGone(view)
        return true
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame && error.errorCode != ERROR_UNSUPPORTED_SCHEME) {
            state.notice = "Couldn't load the page: ${error.description}"
        }
    }
}

private open class SiteChrome(
    private val state: WebState,
    private val onPopup: ((android.os.Message) -> Boolean)? = null,
    private val chooser: () -> ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)?
) : WebChromeClient() {
    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean =
        onPopup?.invoke(resultMsg) ?: false

    override fun onProgressChanged(view: WebView, newProgress: Int) { state.progress = newProgress / 100f }

    override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
        if (m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
            state.lastConsole = "${m.message().take(160)} (${(m.sourceId() ?: "").substringAfterLast('/').take(40)}:${m.lineNumber()})"
        }
        return false
    }

    // <input type=file> on the site opens the system picker (MainActivity owns the launcher)
    override fun onShowFileChooser(webView: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
        val opened = chooser()?.invoke(callback, params) ?: false
        if (!opened) callback.onReceiveValue(null)    // never leave the page waiting for a picker that isn't coming
        return true
    }
}

/** Files the page can't show (zip, docx, forced downloads ...) go to the system download manager, with the site's sign-in */
private fun WebView.installDownloads(appCtx: Context, state: WebState) {
    setDownloadListener { link, userAgent, disposition, mime, _ ->
        try {
            val name = URLUtil.guessFileName(link, disposition, mime)
            val req = DownloadManager.Request(Uri.parse(link))
                .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(link) ?: "")
                .addRequestHeader("User-Agent", userAgent)
                .setMimeType(mime)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            (appCtx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            state.notice = "Downloading $name … (see your notifications)"
        } catch (e: Exception) {
            state.notice = "Download failed: ${e.message}"
        }
    }
}

// MARK: - The Website tab

class SiteBrowser(private val appCtx: Context) {
    val state = WebState()

    /** Set by MainActivity so <input type=file> on the website can open the system picker. */
    var onFileChooser: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)? = null

    // The web view outlives any one screen, but dialogs, <select> lists, date pickers and the keyboard need an ACTIVITY
    // context. So it is built on a wrapper whose base is the activity while the tab is on screen (bindContext).
    private val holder = MutableContextWrapper(appCtx)

    private fun build(): WebView = WebView(holder).apply {
        configureForSite(popups = true)
        webViewClient = SiteClient(appCtx, state, onFinished = { handleFinish(it) }, onGone = { rebuild(it) })
        webChromeClient = SiteChrome(state, onPopup = { openPopup(it) }) { onFileChooser }
        installDownloads(appCtx, state)
    }

    // ---- a window the site opens itself (sign-in pop-up): shown over the page until the site closes it ----
    var popup: WebView? by mutableStateOf(null)
        private set
    val popupState = WebState()

    private fun openPopup(msg: android.os.Message): Boolean {
        closePopup()
        val w = WebView(holder).apply {
            configureForSite()
            webViewClient = SiteClient(appCtx, popupState)
            webChromeClient = object : SiteChrome(popupState, chooser = { onFileChooser }) {
                override fun onCloseWindow(window: WebView) { closePopup() }
            }
            installDownloads(appCtx, popupState)
        }
        popup = w
        (msg.obj as WebView.WebViewTransport).webView = w
        msg.sendToTarget()
        return true
    }

    fun closePopup() {
        val w = popup ?: return
        popup = null
        (w.parent as? ViewGroup)?.removeView(w)
        try { w.destroy() } catch (e: Exception) { }
    }

    var webView: WebView by mutableStateOf(build())
        private set

    /** The renderer behind the page died: a new web view takes its place and goes back to the page that was open */
    private fun rebuild(dead: WebView) {
        if (dead !== webView) return
        val url = wantedUrl ?: home
        (dead.parent as? ViewGroup)?.removeView(dead)
        try { dead.destroy() } catch (e: Exception) { }
        webView = build()
        webView.loadUrl(url)
    }

    fun bindContext(activity: Context?) { holder.setBaseContext(activity ?: appCtx) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false
    private var loginRetried = false
    private var wantedUrl: String? = null   // last good page, where to resume after a re-login
    private var retryJob: Job? = null
    private var userid = 0

    private val home get() = "${Site.URL}/my/"
    private val resumeUrl get() = wantedUrl ?: home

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
        state.notice = null
        state.signInNeeded = false
        retryJob?.cancel(); retryJob = null
        wantedUrl = target
        loginRetried = false
        if (!force && (hasSessionCookie() || MoodleAPI.privateToken == null || MoodleAPI.autologinWait > 0)) {
            webView.loadUrl(target)      // rely on the saved session
        } else {
            loginRetried = true          // a failed key shouldn't trigger another one
            webView.loadUrl(MoodleAPI.autologin(target, userid, force = true))
        }
    }

    fun goHome() { scope.launch { open(home) } }

    fun reload() { if (webView.url == null) goHome() else webView.reload() }

    private fun handleFinish(url: String) {
        val u = Uri.parse(url)
        if ((u.path ?: "").contains("/login/")) {
            IIUMLoginStore.loadIfNeeded()
            if (IIUMLoginStore.italeemEnabled) {
                // Let SiteClient's ItaleemWebAutoLogin drive the login flow without fighting it.
                return
            }
            if (!loginRetried) {
                loginRetried = true
                scope.launch { recoverSession() }
            } else {
                state.signInNeeded = true
            }
        } else {
            state.signInNeeded = false
            loginRetried = false
            retryJob?.cancel(); retryJob = null
            if (u.host == Site.HOST) wantedUrl = url
            persistSessionCookie()
        }
    }

    // The saved session is gone or expired: get a key if allowed, otherwise wait and retry on our own.
    private suspend fun recoverSession() {
        if (MoodleAPI.privateToken == null) { state.signInNeeded = true; return }
        val wait = MoodleAPI.autologinWait
        if (wait > 0) { waitAndRetry(wait + 5); return }
        val u = MoodleAPI.autologin(resumeUrl, userid, force = true)
        if ((Uri.parse(u).path ?: "").contains("autologin")) webView.loadUrl(u) else waitAndRetry(60)
    }

    private fun waitAndRetry(seconds: Long) {
        retryJob?.cancel()
        state.signInNeeded = true
        retryJob = scope.launch {
            var delaySec = seconds
            repeat(8) {
                delay(delaySec * 1000)
                val wait = MoodleAPI.autologinWait
                if (wait > 0) { delaySec = wait + 5; return@repeat }
                val u = MoodleAPI.autologin(resumeUrl, userid, force = true)
                if ((Uri.parse(u).path ?: "").contains("autologin")) {
                    state.notice = null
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

    /** Opens the site's own sign-in in Chrome; it hands a fresh token back to the app (moodlemobile://), see afterBrowserSignIn. */
    fun signInWithChrome(ctx: Context) {
        val uri = Uri.parse("${Site.URL}/admin/tool/mobile/launch.php").buildUpon()
            .appendQueryParameter("service", "moodle_mobile_app")
            .appendQueryParameter("passport", java.util.UUID.randomUUID().toString())
            .appendQueryParameter("urlscheme", "moodlemobile")
            .build()
        val tab = androidx.browser.customtabs.CustomTabsIntent.Builder().build()
        try {
            val chrome = Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.chrome")
            if (chrome.resolveActivity(ctx.packageManager) != null) tab.intent.setPackage("com.android.chrome")
            tab.launchUrl(ctx, uri)
        } catch (e: Exception) {
            state.notice = "No browser available to sign in: ${e.message}"
        }
    }

    /** Back from Chrome with a new session: open the page again, signed in by the new key. */
    fun afterBrowserSignIn() {
        if (!started) return
        state.signInNeeded = false
        scope.launch { open(resumeUrl, force = true) }
    }

    fun resetForSignOut() {
        started = false
        loginRetried = false
        wantedUrl = null
        retryJob?.cancel(); retryJob = null
        state.notice = null
        state.signInNeeded = false
        state.loading = false
        webView.loadUrl("about:blank")
        webView.clearHistory()
        webView.clearCache(true)
    }

    companion object {
        private const val SIGNED_OUT =
            "You're signed out. Sign in on this page; the session is saved, so you shouldn't need to again for a while."

        /** Call when signing out: forgets the website login too, so the next person isn't signed in. */
        fun wipeSession() {
            Prefs.secure.edit().remove("site.cookie").apply()
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
    }
}

@Composable
fun SiteBrowserScreen(browser: SiteBrowser) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val st = browser.state
    LaunchedEffect(app.site?.userid) { browser.startIfNeeded(app.site?.userid ?: 0) }
    DisposableEffect(browser, ctx) {
        browser.bindContext(ctx)
        browser.webView.onResume()
        WebOverlay.pages++
        onDispose {
            WebOverlay.pages--
            browser.webView.onPause()
            browser.bindContext(null)
        }
    }
    val pop = browser.popup
    BackHandler(enabled = pop != null) { browser.closePopup() }
    BackHandler(enabled = pop == null && st.canGoBack) { browser.webView.goBack() }

    Column(Modifier.fillMaxSize().background(Theme.bg)) {
        WebProgress(st)
        WebNotice(st)
        Box(Modifier.weight(1f).fillMaxWidth()) {
        key(browser.webView) {
            AndroidView(
                factory = {
                    (browser.webView.parent as? ViewGroup)?.removeView(browser.webView)
                    browser.webView.layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    browser.webView
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        if (st.signInNeeded && pop == null) {
            Column(
                Modifier.fillMaxSize().background(Theme.bg).padding(28.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
            ) {
                T("Sign in to the website", Theme.txt, 20, FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                T("You'll sign in with Chrome, then come straight back here.", Theme.muted, 14)
                Spacer(Modifier.height(20.dp))
                AccentButton("Sign in with Chrome", modifier = Modifier.fillMaxWidth()) { browser.signInWithChrome(ctx) }
            }
        }
        if (pop != null) {
            // the site's own window (sign-in): over the page, closed by the site or with the X
            Column(Modifier.fillMaxSize().background(Theme.bg)) {
                Row(Modifier.fillMaxWidth().background(Theme.surface).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ browser.closePopup() }, Modifier.size(40.dp)) { Icon(Ionicons.Filled.Close, "Close", Modifier.size(20.dp), tint = Theme.accent) }
                    T("Sign in", Theme.txt, 15)
                }
                WebProgress(browser.popupState)
                key(pop) {
                    AndroidView(factory = { (pop.parent as? ViewGroup)?.removeView(pop); pop }, modifier = Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
        }
        Row(
            Modifier.fillMaxWidth().background(Theme.surface).topLine().padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val btn = Modifier.size(40.dp)
            val ic = Modifier.size(20.dp)
            IconButton({ browser.webView.goBack() }, btn, enabled = st.canGoBack) {
                Icon(Ionicons.AutoMirrored.Filled.ArrowBack, "Back", ic, tint = if (st.canGoBack) Theme.accent else Theme.muted.copy(alpha = 0.4f))
            }
            IconButton({ browser.webView.goForward() }, btn, enabled = st.canGoForward) {
                Icon(Ionicons.AutoMirrored.Filled.ArrowForward, "Forward", ic, tint = if (st.canGoForward) Theme.accent else Theme.muted.copy(alpha = 0.4f))
            }
            Spacer(Modifier.weight(1f))
            IconButton({ if (st.loading) browser.webView.stopLoading() else browser.reload() }, btn) {
                Icon(if (st.loading) Ionicons.Filled.Close else Ionicons.Filled.Refresh, "Reload", ic, tint = Theme.accent)
            }
            IconButton({ browser.goHome() }, btn) { Icon(Ionicons.Filled.Home, "Home", ic, tint = Theme.accent) }
            st.url?.let { u ->
                IconButton({
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (e: Exception) { }
                }, btn) { Icon(Ionicons.Filled.OpenInBrowser, "Open in browser", ic, tint = Theme.accent) }
            }
        }
    }
}

@Composable
private fun WebProgress(st: WebState) {
    if (st.loading) {
        LinearProgressIndicator(progress = { st.progress }, color = Theme.accent, trackColor = Theme.line,
            modifier = Modifier.fillMaxWidth().height(2.dp))
    } else Spacer(Modifier.height(2.dp))
}

@Composable
private fun WebNotice(st: WebState) {
    st.notice?.let {
        T(it, Theme.txt, 13, modifier = Modifier.fillMaxWidth().background(Theme.surface2)
            .clickable { st.notice = null }.padding(10.dp))
    }
}

// MARK: - Any other web page (quizzes, attendance report, notification links ...)

@Composable
fun WebPage(url: String, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val startUrl = url   // (inside WebView.apply, a bare `url` would mean WebView.getUrl())
    val state = remember { WebState() }
    var web by remember { mutableStateOf<WebView?>(null) }
    BackHandler(enabled = state.canGoBack) { web?.goBack() }
    DisposableEffect(Unit) {
        WebOverlay.pages++
        onDispose {
            WebOverlay.pages--
            web?.let { w -> w.stopLoading(); (w.parent as? ViewGroup)?.removeView(w); w.destroy() }
        }
    }

    Column(modifier) {
        WebProgress(state)
        WebNotice(state)
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { c ->
                // `c` is the activity, so dialogs, lists and the keyboard work
                WebView(c).apply {
                    configureForSite()
                    webViewClient = SiteClient(c.applicationContext, state, onGone = { v ->
                        (v.parent as? ViewGroup)?.removeView(v)
                        try { v.destroy() } catch (e: Exception) { }
                        state.notice = "The page crashed or was closed by Android. Go back and open it again."
                    })
                    webChromeClient = SiteChrome(state, chooser = { app.browser.onFileChooser })
                    installDownloads(c.applicationContext, state)
                    loadUrl(startUrl)
                }.also { web = it }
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
        val ownSite = Uri.parse(url).host.equals(Site.HOST, ignoreCase = true)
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
