package com.afiq.italeem

import android.app.Application
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

val LocalApp = staticCompositionLocalOf<AppState> { error("AppState not provided") }

class AppState(private val ctxApp: Application) : AndroidViewModel(ctxApp) {
    var loggedIn by mutableStateOf(MoodleAPI.token.isNotEmpty())
        private set
    var site by mutableStateOf<SiteInfo?>(if (MoodleAPI.token.isNotEmpty()) Prefs.loadSite() else null)
        private set

    // Browser sign-in state (shown on the login screen)
    var loginBusy by mutableStateOf(false)
    var loginError by mutableStateOf<String?>(null)

    // Long-lived models owned by the root, like RootView's @StateObjects on iOS
    val courses = CoursesModel()
    val assignments = AssignmentsModel()
    val notifs = NotifBadgeModel()
    val browser: SiteBrowser by lazy { SiteBrowser(ctxApp) }

    init {
        if (loggedIn) viewModelScope.launch { refreshSite() }
    }

    private fun isBlockedAfiq(info: SiteInfo?): Boolean =
        info?.fullname?.let { it.contains("2510413") || it.contains("AFIQ", ignoreCase = true) } == true

    suspend fun signIn(s: Session) {
        if (!ServerGate.verifySignature(ctxApp)) {
            throw APIError("This app copy has been modified and cannot sign in.")
        }
        MoodleAPI.token = s.token
        MoodleAPI.privateToken = s.privateToken
        try {
            val info = MoodleAPI.siteInfo()
            if (isBlockedAfiq(info)) {
                throw APIError("Your name is not allowed to use the app")
            }
            when (val gate = ServerGate.verify(s.token)) {
                is ServerGate.Result.Allowed -> Unit
                is ServerGate.Result.Denied -> throw APIError(gate.message)
                is ServerGate.Result.Unreachable -> throw APIError(gate.message)
            }
            Prefs.saveSite(info)
            site = info
        } catch (e: Exception) {
            MoodleAPI.token = ""
            MoodleAPI.privateToken = null
            ServerGate.clearToken()
            throw e
        }
        Prefs.saveSession(s)
        loggedIn = true
        SyncScheduler.schedule(ctxApp)
        Notifier.scheduleTodos(TodoStore.visible())
    }

    suspend fun refreshSite() {
        if (!ServerGate.verifySignature(ctxApp)) {
            signOut()
            loginError = "This app copy has been modified."
            return
        }
        try {
            val info = MoodleAPI.siteInfo()
            Prefs.saveSite(info)
            site = info
        } catch (e: CancellationException) {
            throw e
        } catch (e: APIError) {
            if (e.isAuth) { signOut(); return }
        } catch (e: Exception) { /* offline: keep cached session */ }

        // Block Afiq in this build (both freshly loaded and cached site info).
        if (isBlockedAfiq(site)) {
            signOut()
            loginError = "Your name is not allowed to use the app"
            return
        }

        // Background allowlist re-check: ONLY sign out on explicit 403 Denied.
        // Network errors / server downtime keep the user logged in.
        when (val gate = ServerGate.verify(MoodleAPI.token)) {
            is ServerGate.Result.Denied -> {
                signOut()
                loginError = gate.message
            }
            else -> Unit
        }
    }

    /** moodlemobile://token=... coming back from the browser sign-in */
    fun handleAuthRedirect(uri: Uri) {
        viewModelScope.launch {
            loginBusy = true; loginError = null
            try {
                val s = MoodleAPI.parseAuthRedirect(uri)
                    ?: throw APIError("The site didn't return a login token. Mobile access may be disabled on iTa'leem.")
                signIn(s)
                browser.afterBrowserSignIn()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loginError = e.message
            }
            loginBusy = false
        }
    }

    fun passwordSignIn(user: String, pass: String) {
        viewModelScope.launch {
            loginBusy = true; loginError = null
            try {
                signIn(MoodleAPI.passwordLogin(user, pass))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loginError = e.message
            }
            loginBusy = false
        }
    }

    fun signOut() {
        SyncScheduler.cancel(ctxApp)
        AutoAttendance.reset(ctxApp)   // nothing may be submitted for the next person
        androidx.work.WorkManager.getInstance(ctxApp).cancelUniqueWork(OfflineFileStore.WORK)
        Prefs.deleteSession()
        Prefs.deleteSite()
        ServerGate.clearToken()
        MoodleAPI.token = ""
        MoodleAPI.privateToken = null
        SiteBrowser.wipeSession()
        OfflineCache.clear()
        OfflineQueue.clear()
        OfflineFileStore.clearAll()
        Notifier.resetState()   // cancels the scheduled reminders (to-dos stay on the phone)
        viewModelScope.launch { AttendanceStore.clear() }
        courses.reset(); assignments.reset(); notifs.reset(); ChatStore.unread = 0
        browser.resetForSignOut()
        site = null
        loggedIn = false
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
    }
}