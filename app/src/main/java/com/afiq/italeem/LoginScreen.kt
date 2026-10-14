@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

@Composable
fun LoginScreen() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    // Real site in a secure browser tab via admin/tool/mobile/launch.php: the site handles username, password and 2FA,
    // then redirects to moodlemobile://token=... which MainActivity passes to AppState.handleAuthRedirect.
    fun browserLogin() {
        app.loginError = null
        val passport = java.util.UUID.randomUUID().toString()
        val uri = Uri.parse("${Site.URL}/admin/tool/mobile/launch.php").buildUpon()
            .appendQueryParameter("service", "moodle_mobile_app")
            .appendQueryParameter("passport", passport)
            .appendQueryParameter("urlscheme", "moodlemobile")
            .build()
        try {
            CustomTabsIntent.Builder().build().launchUrl(ctx, uri)
        } catch (e: Exception) {
            app.loginError = "No browser available to sign in: ${e.message}"
        }
    }

    Column(
        Modifier.fillMaxSize().background(Theme.bg).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Spacer(Modifier.height(60.dp))
        T("iTa'leem", Theme.accent, 40, FontWeight.Bold)
        T("Sign in to continue", Theme.muted)

        AccentButton("Sign in with iTa'leem (supports 2FA)", enabled = !app.loginBusy, modifier = Modifier.fillMaxWidth()) {
            browserLogin()
        }

        T(if (showPassword) "Hide password sign-in" else "Use username & password instead", Theme.accent, 15,
            modifier = Modifier.clickable { showPassword = !showPassword }.padding(vertical = 4.dp))

        AnimatedVisibility(showPassword) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppField(user, { user = it }, "Username / Matric no.", Modifier.fillMaxWidth(),
                    keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false))
                AppField(pass, { pass = it }, "Password", Modifier.fillMaxWidth(), password = true)
                QuietButton("Sign in", enabled = !app.loginBusy && user.isNotEmpty() && pass.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()) { app.passwordSignIn(user, pass) }
                T("Password sign-in can't complete 2FA. If your account uses 2FA, use the button above.", Theme.muted, 13)
            }
        }

        if (app.loginBusy) Spinner()
        app.loginError?.let { T(it, Tone.red.copy(alpha = 0.85f), 13) }
    }
}
