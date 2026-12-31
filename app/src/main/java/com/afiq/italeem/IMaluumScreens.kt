@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// MARK: - Shared Helpers

fun imaluumLoadedSubtitle(savedAtMillis: Long?): String? {
    if (savedAtMillis == null || savedAtMillis <= 0L) return null
    val df = SimpleDateFormat("d MMM yyyy 'at' h:mm a", Locale.US)
    return "Loaded ${df.format(Date(savedAtMillis))}"
}

private fun formatUpdated(millis: Long): String =
    SimpleDateFormat("d MMM yyyy 'at' h:mm a", Locale.US).format(Date(millis))

@Composable
private fun IMaluumBanner(message: String?) {
    AnimatedVisibility(visible = !message.isNullOrEmpty(), enter = fadeIn(), exit = fadeOut()) {
        if (!message.isNullOrEmpty()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(Theme.surface2)
                        .border(1.dp, Theme.line, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        if (message.lowercase().contains("offline")) Icons.Outlined.WifiOff else Icons.Outlined.WarningAmber,
                        null, tint = Theme.muted, modifier = Modifier.size(13.dp)
                    )
                    T(message, Theme.muted, 11, FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun IMaluumEmptyCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String) {
    Column(
        Modifier.fillMaxWidth().glowCard(14.dp).padding(vertical = 32.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, tint = Theme.accent, modifier = Modifier.size(34.dp))
        T(title, Theme.txt, 17, FontWeight.SemiBold, align = TextAlign.Center)
        T(detail, Theme.muted, 13, align = TextAlign.Center)
    }
}

// MARK: - 0. Link iMa'luum Account (matches iOS compact linked + unlinked designs)

@Composable
fun IMaluumLinkScreen(onBack: () -> Unit) {
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded(); IIUMLoginStore.loadIfNeeded() }
    val scope = rememberCoroutineScope()
    val savedCreds = remember(IMaluumStore.mode, IMaluumStore.lastSyncMillis) { IMaluumStore.loadCredentials() }
    var chosenMode by remember { mutableStateOf(if (IMaluumStore.mode == IMaluumMode.ONE_TIME) IMaluumMode.ONE_TIME else IMaluumMode.AUTO_LOGIN) }
    var editingCreds by remember { mutableStateOf(false) }
    var useCustomCreds by remember { mutableStateOf(false) }
    var matric by remember { mutableStateOf(IMaluumStore.linkedMatric.ifEmpty { savedCreds?.first ?: "" }) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf(false) }
    var confirmUnlink by remember { mutableStateOf(false) }

    // iTa'leem saved login + Authenticator state
    var editingItaleem by remember { mutableStateOf(false) }
    var itMatric by remember { mutableStateOf(IIUMLoginStore.italeemMatric.ifEmpty { IMaluumStore.linkedMatric }) }
    var itPass by remember { mutableStateOf("") }
    var itTotp by remember { mutableStateOf("") }
    var itStatus by remember { mutableStateOf<String?>(null) }
    var itStatusErr by remember { mutableStateOf(false) }
    var totpTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(IIUMLoginStore.hasTotpSecret, IIUMLoginStore.italeemEnabled) {
        while (IIUMLoginStore.hasTotpSecret && IIUMLoginStore.italeemEnabled) {
            totpTick = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000L)
        }
    }

    val usingSavedAuto = chosenMode == IMaluumMode.AUTO_LOGIN && savedCreds != null && !useCustomCreds
    val canSubmit = usingSavedAuto || (matric.trim().isNotEmpty() && password.isNotEmpty())

    suspend fun performLink() {
        busy = true; statusText = null; statusError = false
        val user = if (usingSavedAuto && savedCreds != null) savedCreds.first else matric.trim()
        val pass = if (usingSavedAuto && savedCreds != null) savedCreds.second else password
        try {
            IMaluumClient.login(user, pass)
            if (chosenMode == IMaluumMode.AUTO_LOGIN) {
                IMaluumStore.saveCredentials(user, pass)
            }
            IMaluumStore.setLinked(chosenMode, user)
            IMaluumClient.syncAll()
            if (chosenMode == IMaluumMode.ONE_TIME) IMaluumClient.clearSession()
            password = ""
            useCustomCreds = false
            editingCreds = false
            statusError = false
            statusText = if (chosenMode == IMaluumMode.AUTO_LOGIN) {
                "Linked and synced! Your iMa'luum widgets are ready on Noticeboard."
            } else {
                "Synced and saved locally! Your password was not stored."
            }
        } catch (e: Exception) {
            statusError = true
            statusText = e.message ?: "Unable to sign in right now."
        }
        busy = false
    }

    DetailScaffold("Link IIUM Accounts", onBack) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Card 1: iTa'leem Saved Login (with optional Authenticator / TOTP)
            Column(
                Modifier.fillMaxWidth().glowCard(14.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    T("ITA'LEEM", Theme.muted, 12, FontWeight.SemiBold)
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background((if (IIUMLoginStore.italeemEnabled) Theme.accent else Theme.muted).copy(alpha = 0.16f))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        T(
                            if (IIUMLoginStore.italeemEnabled) "Saved" else "Off",
                            if (IIUMLoginStore.italeemEnabled) Theme.accent else Theme.muted,
                            11, FontWeight.SemiBold
                        )
                    }
                }
                T(
                    "Certain features like Auto Attendance, Quiz, Group Selection, and in-app pages require frequent iTa'leem sign-ins. Saving your IIUM login and Microsoft Authenticator setup key locally in encrypted storage lets the app re-authenticate automatically.",
                    Theme.muted, 12
                )

                if (IIUMLoginStore.italeemEnabled && !editingItaleem) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        T("Saved · Auto sign-in", Theme.txt, 16, FontWeight.SemiBold)
                        T("Matric no. ${IIUMLoginStore.italeemMatric}", Theme.accent, 12)
                        IIUMLoginStore.italeemLastLoginMillis?.let {
                            T("Last sign-in ${formatUpdated(it)}", Theme.muted, 11)
                        }
                    }
                    if (IIUMLoginStore.hasTotpSecret) {
                        val otp = remember(totpTick) { IIUMLoginStore.currentTotpCode(totpTick) }
                        if (otp != null) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Theme.surface2)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    T("Authenticator code", Theme.muted, 11)
                                    T("${otp.first.take(3)} ${otp.first.drop(3)}", Theme.accent, 18, FontWeight.Bold)
                                }
                                T("${otp.second}s", Theme.muted, 12, FontWeight.SemiBold)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(Theme.surface2)
                                .border(1.dp, Theme.line, CircleShape)
                                .clickable {
                                    itMatric = IIUMLoginStore.italeemMatric
                                    itPass = ""
                                    itTotp = ""
                                    editingItaleem = true
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            T("Edit", Theme.accent, 12, FontWeight.SemiBold)
                        }
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(Theme.surface2)
                                .border(1.dp, Theme.line, CircleShape)
                                .clickable {
                                    IIUMLoginStore.clearItaleemCredentials()
                                    itStatusErr = false
                                    itStatus = "iTa'leem saved login removed."
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            T("Remove", Tone.red, 12, FontWeight.SemiBold)
                        }
                    }
                } else {
                    AppField(itMatric, { itMatric = it }, "Matric no.", modifier = Modifier.fillMaxWidth(), container = Theme.surface2)
                    AppField(itPass, { itPass = it }, "Password", modifier = Modifier.fillMaxWidth(), password = true, container = Theme.surface2)
                    AppField(itTotp, { itTotp = it }, "Authenticator setup key (optional)", modifier = Modifier.fillMaxWidth(), container = Theme.surface2)
                    AccentButton(
                        text = "Save iTa'leem Login",
                        enabled = itMatric.trim().isNotEmpty() && itPass.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val cleaned = if (itTotp.isNotBlank()) IIUMLoginStore.extractBase32Secret(itTotp) else ""
                        if (itTotp.isNotBlank() && cleaned.length < 8) {
                            itStatusErr = true
                            itStatus = "That Authenticator setup key looks invalid. Paste the Base32 key or otpauth:// URI."
                        } else {
                            IIUMLoginStore.saveItaleemCredentials(itMatric, itPass, itTotp)
                            itPass = ""
                            itTotp = ""
                            editingItaleem = false
                            itStatusErr = false
                            itStatus = "iTa'leem login saved securely on this phone."
                        }
                    }
                    if (editingItaleem && IIUMLoginStore.italeemEnabled) {
                        T(
                            "Cancel", Theme.muted, 12, FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().clickable { editingItaleem = false; itPass = ""; itTotp = "" },
                            align = TextAlign.Center
                        )
                    }
                }

                itStatus?.let {
                    T(it, if (itStatusErr) Tone.red else Theme.accent, 12)
                }
            }

            if (IMaluumStore.isLinked && !editingCreds) {
                // Compact Linked card
                Column(
                    Modifier.fillMaxWidth().glowCard(14.dp).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    T("IMA'LUUM", Theme.muted, 12, FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            T(
                                if (IMaluumStore.mode == IMaluumMode.AUTO_LOGIN) "Linked · Auto sign-in" else "Linked · One-time sync",
                                Theme.txt, 17, FontWeight.SemiBold
                            )
                            if (IMaluumStore.linkedMatric.isNotEmpty()) {
                                T("Matric no. ${IMaluumStore.linkedMatric}", Theme.accent, 12)
                            }
                            IMaluumStore.lastSyncMillis?.let {
                                T("Last updated ${formatUpdated(it)}", Theme.muted, 11)
                            }
                        }
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(Theme.accent.copy(alpha = 0.16f))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            T("Connected", Theme.accent, 11, FontWeight.SemiBold)
                        }
                    }

                    T(
                        "Use a different matric no. or password",
                        Theme.accent, 12, FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            editingCreds = true
                            useCustomCreds = true
                            chosenMode = if (IMaluumStore.mode == IMaluumMode.ONE_TIME) IMaluumMode.ONE_TIME else IMaluumMode.AUTO_LOGIN
                            matric = IMaluumStore.linkedMatric
                        }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(Theme.surface2)
                                .border(1.dp, Theme.line, CircleShape)
                                .clickable(enabled = !busy) {
                                    if (IMaluumStore.mode == IMaluumMode.AUTO_LOGIN) {
                                        scope.launch {
                                            busy = true; statusText = null; statusError = false
                                            val ok = IMaluumClient.syncAll()
                                            statusError = !ok
                                            statusText = if (ok) "iMa'luum data updated." else (IMaluumStore.bannerMessage ?: "Unable to sync right now.")
                                            busy = false
                                        }
                                    } else {
                                        editingCreds = true
                                        chosenMode = IMaluumMode.ONE_TIME
                                        useCustomCreds = true
                                        matric = IMaluumStore.linkedMatric
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (busy) {
                                CircularProgressIndicator(color = Theme.accent, strokeWidth = 1.5.dp, modifier = Modifier.size(12.dp))
                            } else {
                                Icon(Icons.Filled.Refresh, null, tint = Theme.accent, modifier = Modifier.size(13.dp))
                            }
                            T(if (IMaluumStore.mode == IMaluumMode.AUTO_LOGIN) "Sync now" else "Sign in & refresh", Theme.accent, 12, FontWeight.SemiBold)
                        }

                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(Theme.surface2)
                                .border(1.dp, Theme.line, CircleShape)
                                .clickable(enabled = !busy) { confirmUnlink = true }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            T("Unlink", Tone.red, 12, FontWeight.SemiBold)
                        }
                    }

                    statusText?.let {
                        T(it, if (statusError) Tone.red else Theme.accent, 12)
                    }

                    T(
                        if (IMaluumStore.mode == IMaluumMode.AUTO_LOGIN) {
                            "iMa'luum and iTa'leem share the same IIUM account. Saving your login locally here keeps your widgets synced automatically."
                        } else {
                            "One-time sync does not store your password on this phone. Sign in again whenever you want to refresh your iMa'luum data."
                        },
                        Theme.muted, 12
                    )
                }
            } else {
                // Card 1: Sign-in method
                Column(
                    Modifier.fillMaxWidth().glowCard(14.dp).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    T("SIGN-IN METHOD", Theme.muted, 12, FontWeight.SemiBold)
                    ModeOptionCard(
                        selected = chosenMode == IMaluumMode.AUTO_LOGIN,
                        title = "Save login locally",
                        detail = "Saves your IIUM login locally in encrypted storage. iMa'luum widgets sign in automatically and reuse your active session while the app is open."
                    ) { chosenMode = IMaluumMode.AUTO_LOGIN }
                    ModeOptionCard(
                        selected = chosenMode == IMaluumMode.ONE_TIME,
                        title = "One-time login",
                        detail = "Signs in once to save your iMa'luum info locally. No password is stored, sign in again to refresh new data."
                    ) { chosenMode = IMaluumMode.ONE_TIME }
                }

                // Card 2: IIUM Account
                Column(
                    Modifier.fillMaxWidth().glowCard(14.dp).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    T("IMA'LUUM", Theme.muted, 12, FontWeight.SemiBold)
                    if (usingSavedAuto && savedCreds != null) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Theme.surface2)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.VerifiedUser, null, tint = Theme.accent, modifier = Modifier.size(22.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                T("Using saved IIUM login", Theme.txt, 15, FontWeight.SemiBold)
                                T("Matric no. ${savedCreds.first} · already saved on this phone", Theme.muted, 12)
                            }
                        }
                        T(
                            "Use a different matric no. or password",
                            Theme.accent, 12, FontWeight.SemiBold,
                            modifier = Modifier.clickable { useCustomCreds = true; matric = savedCreds.first }
                        )
                    } else {
                        AppField(matric, { matric = it }, "Matric no.", modifier = Modifier.fillMaxWidth(), container = Theme.surface2)
                        AppField(password, { password = it }, "Password", modifier = Modifier.fillMaxWidth(), password = true, container = Theme.surface2)
                        if (chosenMode == IMaluumMode.AUTO_LOGIN && savedCreds != null) {
                            T(
                                "Use already-saved login instead",
                                Theme.accent, 12, FontWeight.SemiBold,
                                modifier = Modifier.clickable { useCustomCreds = false; password = "" }
                            )
                        }
                    }

                    AccentButton(
                        text = if (busy) "Signing in & syncing…" else "Login & Sync",
                        enabled = canSubmit && !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { scope.launch { performLink() } }

                    if (editingCreds && IMaluumStore.isLinked) {
                        T(
                            "Cancel", Theme.muted, 12, FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().clickable { editingCreds = false; useCustomCreds = false; password = "" },
                            align = TextAlign.Center
                        )
                    }

                    statusText?.let {
                        T(it, if (statusError) Tone.red else Theme.accent, 12)
                    }

                    T(
                        "iMa'luum and iTa'leem share the same IIUM account. Your password is stored only in encrypted device storage when Save login locally is selected.",
                        Theme.muted, 12
                    )
                }
            }

            // Card 3: Recent Logins (last 6)
            Column(
                Modifier.fillMaxWidth().glowCard(14.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    T("RECENT LOGINS", Theme.muted, 12, FontWeight.SemiBold)
                    if (IIUMLoginStore.logs.isNotEmpty()) {
                        T(
                            "Clear", Theme.accent, 12, FontWeight.SemiBold,
                            modifier = Modifier.clickable { IIUMLoginStore.clearLogs() }
                        )
                    } else {
                        T("Last 6", Theme.muted, 11)
                    }
                }
                val recentLogs = IIUMLoginStore.logs.take(6)
                if (recentLogs.isEmpty()) {
                    T("No recent logins yet. Sign-ins for iTa'leem and iMa'luum will appear here.", Theme.muted, 12)
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        recentLogs.forEachIndexed { idx, entry ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .then(if (idx < recentLogs.lastIndex) Modifier.bottomLine() else Modifier)
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (entry.ok) Tone.green else Tone.red)
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    T(entry.service, Theme.txt, 14, FontWeight.SemiBold)
                                    T(entry.detail, Theme.muted, 12)
                                }
                                T(IIUMLoginStore.formatLogTime(entry.atMillis), Theme.muted, 11)
                            }
                        }
                    }
                }
            }

            Text(
                buildAnnotatedString {
                    append("Once linked, swipe right on Courses to open ")
                    withStyle(SpanStyle(color = Theme.txt, fontWeight = FontWeight.SemiBold)) { append("Noticeboard") }
                    append(" and view your iMa'luum widgets (Timetable, CAMs, Finals, Results, MyMahallah, and Finance).")
                },
                color = Theme.muted,
                fontSize = 12.sp,
                fontFamily = SfTextFamily,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    if (confirmUnlink) {
        AlertDialog(
            onDismissRequest = { confirmUnlink = false },
            containerColor = Theme.surface,
            title = { T("Unlink iMa'luum account?", Theme.txt, 17, FontWeight.SemiBold) },
            text = { T("Saved iMa'luum timetable, CAMs, exam, result, mahallah, and finance data will be removed from this phone.", Theme.muted, 14) },
            confirmButton = {
                TextButton(onClick = {
                    IMaluumStore.unlink()
                    editingCreds = false
                    confirmUnlink = false
                    statusText = "iMa'luum account unlinked."
                    statusError = false
                }) { T("Unlink", Tone.red, 14, FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnlink = false }) { T("Cancel", Theme.muted, 14) }
            }
        )
    }
}

@Composable
private fun ModeOptionCard(selected: Boolean, title: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Theme.surface2)
            .border(if (selected) 1.2.dp else 1.dp, if (selected) Theme.accent else Theme.line, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            if (selected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            null,
            tint = if (selected) Theme.accent else Theme.muted,
            modifier = Modifier.size(20.dp).padding(top = 1.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(title, Theme.txt, 15, FontWeight.SemiBold)
            T(detail, Theme.muted, 12)
        }
    }
}

// MARK: - 1. Class Timetable (continuous top-to-bottom day water gradient + 1h weekly reset + semester switcher)

@Composable
fun IMaluumTimetableScreen(onBack: () -> Unit, go: Go) {
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded() }
    val scope = rememberCoroutineScope()
    var selectedTerm by remember { mutableStateOf<IMaluumTerm?>(null) }
    var viewed by remember { mutableStateOf<IMaluumScheduleSnapshot?>(IMaluumStore.defaultSchedule) }
    var loading by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }
    var semMenuOpen by remember { mutableStateOf(false) }
    var selectedClass by remember { mutableStateOf<TimetableClass?>(null) }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    val active = viewed ?: IMaluumStore.defaultSchedule
    val timetable = active?.timetable
    val terms = active?.allSem.orEmpty()

    suspend fun refresh(term: IMaluumTerm?) {
        if (IMaluumStore.mode != IMaluumMode.AUTO_LOGIN) {
            if (term != null && IMaluumStore.mode == IMaluumMode.ONE_TIME) {
                banner = "One-time sync only saved your default semester."
            }
            return
        }
        loading = true
        try {
            viewed = IMaluumClient.fetchSchedule(term)
            banner = null
        } catch (e: Exception) {
            IMaluumClient.updateFailureBanner(e)
            banner = IMaluumStore.bannerMessage
        }
        loading = false
    }

    LaunchedEffect(Unit) {
        val d = IMaluumStore.defaultSchedule?.savedAtMillis
        if (d == null || System.currentTimeMillis() - d > 45_000L) refresh(null)
    }

    DetailScaffold(
        title = "Class Timetable",
        subtitle = imaluumLoadedSubtitle(active?.savedAtMillis),
        onBack = onBack,
        actions = {
            if (terms.isNotEmpty()) {
                Box {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Theme.surface2)
                            .border(1.dp, Theme.line, CircleShape)
                            .clickable { semMenuOpen = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        T("Semester", Theme.accent, 12, FontWeight.SemiBold)
                        Icon(Icons.Filled.UnfoldMore, null, tint = Theme.accent, modifier = Modifier.size(13.dp))
                    }
                    DropdownMenu(expanded = semMenuOpen, onDismissRequest = { semMenuOpen = false }) {
                        terms.forEach { t ->
                            DropdownMenuItem(
                                text = { T(t.label, if (t == active?.current) Theme.accent else Theme.txt, 14) },
                                onClick = {
                                    semMenuOpen = false
                                    selectedTerm = t
                                    IMaluumStore.loadSchedule(t)?.let { viewed = it }
                                    scope.launch { refresh(t) }
                                }
                            )
                        }
                    }
                }
            }
            IconButton(
                enabled = !loading && IMaluumStore.mode == IMaluumMode.AUTO_LOGIN,
                onClick = { scope.launch { refresh(selectedTerm) } }
            ) {
                if (loading) CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Filled.Refresh, "Refresh", tint = Theme.accent)
            }
        }
    ) { pad ->
        Refreshable({ refresh(selectedTerm) }, Modifier.padding(pad).fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                IMaluumBanner(banner)
                if (timetable != null && timetable.classes.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(Theme.accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
                        }
                        Column {
                            T(active.current.label, Theme.txt, 16, FontWeight.SemiBold)
                            val cr = timetable.totalCredits
                            val crText = if (cr == cr.toLong().toDouble()) cr.toLong().toString() else "%.1f".format(cr)
                            T("${timetable.codes.size} subjects · $crText credits", Theme.muted, 12)
                        }
                    }
                    TimetableWeekGrid(timetable, nowMillis) { selectedClass = it }
                } else if (loading) {
                    Spinner(Modifier.padding(vertical = 48.dp))
                } else {
                    IMaluumEmptyCard(
                        Icons.Outlined.CalendarMonth,
                        "Your classes, one glance",
                        if (IMaluumStore.isLinked) "Pull down to load your timetable from iMa'luum."
                        else "Link your iMa'luum account in Others to view your timetable."
                    )
                    if (!IMaluumStore.isLinked) {
                        AccentButton("Link IIUM Accounts", modifier = Modifier.fillMaxWidth()) { go(IMaluumLinkRoute) }
                    }
                }
            }
        }
    }

    selectedClass?.let { c ->
        AlertDialog(
            onDismissRequest = { selectedClass = null },
            containerColor = Theme.surface,
            title = { T("${c.code} · Sec ${c.section}", Theme.accent, 15, FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    T(c.displayTitle, Theme.txt, 16, FontWeight.SemiBold)
                    T("${TimetableText.dayNames[c.day - 1]} · ${c.shortRange}", Theme.muted, 13)
                    if (c.venue.isNotEmpty()) T(c.venue, Theme.muted, 13)
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedClass = null }) { T("Done", Theme.accent, 14, FontWeight.SemiBold) }
            }
        )
    }
}

@Composable
private fun TimetableWeekGrid(data: TimetableData, nowMillis: Long, onSelect: (TimetableClass) -> Unit) {
    val today = TimetableText.weekday(nowMillis)
    val weekReset = data.isWeekWaterReset(nowMillis)
    val days = data.days
    val byDay = remember(data) { data.classes.groupBy { it.day }.mapValues { (_, list) -> list.sortedBy { it.startMin } } }
    val tan = Theme.accent

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            days.forEach { d ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (d == today) Theme.accent else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        T(TimetableText.dayNames[d - 1], if (d == today) Theme.onAccent else Theme.muted, 11, FontWeight.SemiBold)
                    }
                }
            }
        }

        data.slots.forEach { slot ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                days.forEach { d ->
                    val list = byDay[d].orEmpty()
                    val total = max(1, list.size)
                    val matching = list.filter { it.startMin == slot }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        matching.forEach { c ->
                            val idx = list.indexOfFirst { it.id == c.id }.coerceAtLeast(0)
                            val topFrac = idx.toFloat() / total.toFloat()
                            val botFrac = (idx + 1).toFloat() / total.toFloat()
                            val level = if (weekReset) null else c.progress(nowMillis)
                            TimetableClassBox(c, level, topFrac, botFrac, tan) { onSelect(c) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimetableClassBox(
    c: TimetableClass,
    progress: Double?,
    gradTop: Float,
    gradBottom: Float,
    tan: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        if (progress != null && progress > 0.0) {
            val topAlpha = 0.26f + (0.08f - 0.26f) * gradTop
            val botAlpha = 0.26f + (0.08f - 0.26f) * gradBottom
            Canvas(Modifier.matchParentSize()) {
                val lv = progress.toFloat().coerceIn(0f, 1f)
                val y0 = size.height * lv
                val amp = if (lv > 0.01f && lv < 0.99f) 3.dp.toPx() * min(1f, min(lv, 1f - lv) * 10f) else 0f
                val path = Path().apply {
                    moveTo(0f, 0f)
                    val steps = 20
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val y = y0 + (sin(t * 2 * PI * 1.3 + 0.8) * amp).toFloat()
                        lineTo(size.width * t, y)
                    }
                    lineTo(size.width, 0f)
                    close()
                }
                drawPath(path, Brush.verticalGradient(listOf(tan.copy(alpha = topAlpha), tan.copy(alpha = botAlpha))))
                if (lv > 0.01f && lv < 0.99f) {
                    val linePath = Path().apply {
                        val steps = 20
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps
                            val y = y0 + (sin(t * 2 * PI * 1.3 + 0.8) * amp).toFloat()
                            if (i == 0) moveTo(0f, y) else lineTo(size.width * t, y)
                        }
                    }
                    drawPath(linePath, tan.copy(alpha = 0.85f), style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            T(c.code, tan, 11, FontWeight.Bold, maxLines = 1)
            T(c.displayTitle, Theme.txt, 10, FontWeight.Medium)
            if (c.venue.isNotEmpty()) {
                T(c.venue, Theme.muted, 9, maxLines = 2)
            }
            Spacer(Modifier.weight(1f, fill = true))
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(tan.copy(alpha = 0.24f))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                T(c.shortRange, tan, 9, FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

// MARK: - 2. CAMs (collapsible glow cards, no outline, static glowing carry-mark ring)

@Composable
fun IMaluumCAMScreen(onBack: () -> Unit) {
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded() }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        if (IMaluumStore.mode != IMaluumMode.AUTO_LOGIN) return
        loading = true
        try {
            IMaluumClient.fetchCAMs()
            banner = null
        } catch (e: Exception) {
            IMaluumClient.updateFailureBanner(e)
            banner = IMaluumStore.bannerMessage
        }
        loading = false
    }

    LaunchedEffect(Unit) {
        val d = IMaluumStore.cams?.savedAtMillis
        if (d == null || System.currentTimeMillis() - d > 45_000L) refresh()
    }

    DetailScaffold(
        title = "CAMs",
        subtitle = imaluumLoadedSubtitle(IMaluumStore.cams?.savedAtMillis),
        onBack = onBack,
        actions = {
            IconButton(
                enabled = !loading && IMaluumStore.mode == IMaluumMode.AUTO_LOGIN,
                onClick = { scope.launch { refresh() } }
            ) {
                if (loading) CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Filled.Refresh, "Refresh", tint = Theme.accent)
            }
        }
    ) { pad ->
        Refreshable({ refresh() }, Modifier.padding(pad).fillMaxSize()) {
            val snap = IMaluumStore.cams
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                IMaluumBanner(banner)
                if (snap != null) {
                    if (snap.courses.isEmpty()) {
                        IMaluumEmptyCard(
                            Icons.Outlined.BarChart,
                            "No CAM records",
                            "Continuous assessment marks will appear here once lecturers publish them on iMa'luum."
                        )
                    } else {
                        snap.courses.forEach { CAMCourseCard(it) }
                    }
                } else if (loading) {
                    Spinner(Modifier.padding(vertical = 48.dp))
                } else {
                    IMaluumEmptyCard(
                        Icons.Outlined.BarChart,
                        "No CAM data yet",
                        if (IMaluumStore.isLinked) "Pull down to refresh from iMa'luum."
                        else "Link your iMa'luum account in Others to view CAMs."
                    )
                }
            }
        }
    }
}

private fun parseCarryPair(c: IMaluumCAMCourse): Pair<Double, Double>? {
    val cleaned = c.carryMark.replace("%", "").trim()
    if (cleaned.isEmpty()) return null
    if (cleaned.contains("/")) {
        val parts = cleaned.split("/").map { it.trim() }
        if (parts.size == 2) {
            val e = parts[0].toDoubleOrNull()
            val t = parts[1].toDoubleOrNull()
            if (e != null && t != null && t > 0) return e to t
        }
        return null
    }
    val earned = cleaned.toDoubleOrNull() ?: return null
    val summed = c.items.sumOf { it.markingScore.replace("%", "").trim().toDoubleOrNull() ?: 0.0 }
    return if (summed > 0) earned to summed else null
}

private fun fmtScore(v: Double): String {
    var s = "%.2f".format(Locale.US, v)
    while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) s = s.dropLast(1)
    return s
}

@Composable
private fun CAMCourseCard(course: IMaluumCAMCourse) {
    var expanded by remember { mutableStateOf(true) }
    val parsed = remember(course) { parseCarryPair(course) }

    Column(Modifier.fillMaxWidth().glowCard(20.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = course.items.isNotEmpty()) { expanded = !expanded }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Theme.accent, fontWeight = FontWeight.Bold)) { append(course.code) }
                        if (course.section.isNotEmpty()) {
                            withStyle(SpanStyle(color = Theme.muted)) { append(" · Sec ${course.section}") }
                        }
                        if (course.creditHour.isNotEmpty()) {
                            withStyle(SpanStyle(color = Theme.muted)) { append(" · ${course.creditHour} chr") }
                        }
                    },
                    fontSize = 12.sp,
                    fontFamily = SfTextFamily
                )
                T(TimetableText.normalCase(course.name), Theme.txt, 15, FontWeight.SemiBold)
                if (parsed != null && parsed.second < 100.0) {
                    val finalWeight = 100.0 - parsed.second
                    val needed = 80.0 - parsed.first
                    when {
                        needed <= 0 -> T("Already secured an A", Theme.accent, 11)
                        needed > finalWeight -> T("Max possible: ${fmtScore(parsed.first + finalWeight)}%", Theme.muted, 11)
                        else -> Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Theme.muted)) { append("Need ") }
                                withStyle(SpanStyle(color = Theme.accent, fontWeight = FontWeight.Bold)) {
                                    append("${fmtScore(needed)} / ${fmtScore(finalWeight)}")
                                }
                                withStyle(SpanStyle(color = Theme.muted)) { append(" for an A") }
                            },
                            fontSize = 11.sp,
                            fontFamily = SfTextFamily
                        )
                    }
                }
            }

            if (parsed != null && parsed.second > 0) {
                val ratio = (parsed.first / parsed.second).toFloat().coerceIn(0f, 1f)
                val accent = Theme.accent
                val track = Theme.line
                Box(
                    Modifier
                        .size(80.dp)
                        .shadow(9.dp, CircleShape, ambientColor = accent.copy(alpha = 0.32f), spotColor = accent.copy(alpha = 0.32f)),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 6.dp.toPx()
                        val inset = stroke / 2f
                        val s = Size(size.width - stroke, size.height - stroke)
                        drawArc(track, 0f, 360f, false, Offset(inset, inset), s, style = Stroke(stroke))
                        drawArc(accent, -90f, 360f * ratio, false, Offset(inset, inset), s, style = Stroke(stroke, cap = StrokeCap.Butt))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        T(fmtScore(parsed.first), Theme.accent, 17, FontWeight.Bold)
                        T("/ ${fmtScore(parsed.second)}", Theme.muted, 11)
                    }
                }
            } else if (course.carryMark.isNotEmpty()) {
                T(course.carryMark, Theme.accent, 17, FontWeight.Bold)
            }
        }

        AnimatedVisibility(
            visible = expanded && course.items.isNotEmpty(),
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 420f)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = 0.86f, stiffness = 420f)) + fadeOut()
        ) {
            Column(Modifier.fillMaxWidth()) {
                HorizontalDivider(color = Theme.line, thickness = 1.dp)
                course.items.forEachIndexed { idx, item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(if (idx < course.items.lastIndex) Modifier.bottomLine() else Modifier)
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        T(item.name, Theme.txt, 13, modifier = Modifier.weight(1f))
                        val actual = item.actualScore.ifEmpty { "-" }
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Theme.txt, fontWeight = FontWeight.SemiBold)) { append(actual) }
                                if (item.markingScore.isNotEmpty() && !actual.contains("/")) {
                                    withStyle(SpanStyle(color = Theme.muted)) { append(" / ${item.markingScore}") }
                                }
                            },
                            fontSize = 13.sp,
                            fontFamily = SfTextFamily
                        )
                    }
                }
            }
        }
    }
}

// MARK: - 3. Final Exam

@Composable
fun IMaluumFinalExamScreen(onBack: () -> Unit) {
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded() }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        if (IMaluumStore.mode != IMaluumMode.AUTO_LOGIN) return
        loading = true
        try {
            IMaluumClient.fetchFinalExams()
            banner = null
        } catch (e: Exception) {
            IMaluumClient.updateFailureBanner(e)
            banner = IMaluumStore.bannerMessage
        }
        loading = false
    }

    LaunchedEffect(Unit) {
        val d = IMaluumStore.exams?.savedAtMillis
        if (d == null || System.currentTimeMillis() - d > 45_000L) refresh()
    }

    DetailScaffold(
        title = "Final Exam",
        subtitle = imaluumLoadedSubtitle(IMaluumStore.exams?.savedAtMillis),
        onBack = onBack,
        actions = {
            IconButton(
                enabled = !loading && IMaluumStore.mode == IMaluumMode.AUTO_LOGIN,
                onClick = { scope.launch { refresh() } }
            ) {
                if (loading) CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Filled.Refresh, "Refresh", tint = Theme.accent)
            }
        }
    ) { pad ->
        Refreshable({ refresh() }, Modifier.padding(pad).fillMaxSize()) {
            val snap = IMaluumStore.exams
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                IMaluumBanner(banner)
                if (snap != null) {
                    if (snap.exams.isEmpty()) {
                        IMaluumEmptyCard(
                            Icons.Outlined.EventNote,
                            "No final exam schedule",
                            "Your final exam timetable will appear here once released on iMa'luum."
                        )
                    } else {
                        val todayStart = Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                        val displayFmt = remember { SimpleDateFormat("EEE, d MMM yyyy", Locale.US) }
                        val parsed = snap.exams.mapIndexed { idx, e ->
                            val ms = parseExamDate(e.date)
                            Triple(idx, e, ms)
                        }.sortedWith(compareBy(
                            { it.third ?: Long.MAX_VALUE },
                            { when (it.second.time.trim().uppercase()) { "AM" -> 0; "PM" -> 1; else -> 2 } },
                            { it.first }
                        ))

                        val nextIdx = parsed.indexOfFirst { (_, _, d) -> d != null && d >= todayStart }
                        val hasAnyParsedDate = parsed.any { it.third != null }

                        // Borderless Countdown Hero (matches iOS 1:1)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (nextIdx >= 0 && parsed[nextIdx].third != null) {
                                val days = ((parsed[nextIdx].third!! - todayStart) / 86400_000L).toInt()
                                val word = if (days == 1) "day" else "days"
                                val headline = when {
                                    days == 0 -> "exam today"
                                    nextIdx == 0 -> "$word to your first exam"
                                    else -> "$word to your next exam"
                                }
                                T(days.toString(), Theme.accent, 34, FontWeight.Bold)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    T(headline, Theme.txt, 15, FontWeight.SemiBold)
                                    T("${parsed.size} paper${if (parsed.size == 1) "" else "s"}", Theme.muted, 12)
                                }
                            } else {
                                T(parsed.size.toString(), Theme.accent, 34, FontWeight.Bold)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    T(
                                        if (hasAnyParsedDate) "all exams completed"
                                        else "paper${if (parsed.size == 1) "" else "s"} scheduled",
                                        Theme.txt, 15, FontWeight.SemiBold
                                    )
                                    if (hasAnyParsedDate) {
                                        T("${parsed.size} paper${if (parsed.size == 1) "" else "s"}", Theme.muted, 12)
                                    }
                                }
                            }
                        }

                        // 8-column Calendar Grid (first exam -> last exam, max 32 days)
                        val validDates = parsed.mapNotNull { it.third }
                        val firstMs = validDates.minOrNull()
                        val lastMs = validDates.maxOrNull()
                        if (firstMs != null && lastMs != null) {
                            val examDaySet = validDates.toSet()
                            val calDays = mutableListOf<Long>()
                            val c = Calendar.getInstance().apply { timeInMillis = firstMs }
                            val capMs = min(lastMs, firstMs + 31L * 86400_000L)
                            while (c.timeInMillis <= capMs && calDays.size < 32) {
                                calDays.add(c.timeInMillis)
                                c.add(Calendar.DAY_OF_YEAR, 1)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                calDays.chunked(8).forEach { week ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        week.forEach { dMs ->
                                            val isExam = dMs in examDaySet
                                            val dayNum = Calendar.getInstance().apply { timeInMillis = dMs }.get(Calendar.DAY_OF_MONTH)
                                            Box(
                                                Modifier.weight(1f).height(36.dp)
                                                    .then(
                                                        if (isExam) Modifier.clip(RoundedCornerShape(9.dp)).background(Theme.accent)
                                                        else Modifier.glowCard(9.dp, compact = true)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                T(
                                                    "$dayNum",
                                                    if (isExam) Theme.onAccent else Theme.muted,
                                                    13, FontWeight.Bold
                                                )
                                            }
                                        }
                                        repeat(8 - week.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }

                        // Timeline Connectors + Ticket Cards (matches iOS 1:1)
                        Column(Modifier.fillMaxWidth()) {
                            parsed.forEachIndexed { idx, (_, exam, dateMs) ->
                                val prevMs = if (idx > 0) parsed[idx - 1].third else null
                                val (connHeight, connLabel) = if (idx == 0) {
                                    24.dp to ""
                                } else if (prevMs != null && dateMs != null) {
                                    val diff = ((dateMs - prevMs) / 86400_000L).toInt()
                                    when {
                                        diff <= 0 -> 20.dp to "Same day"
                                        diff == 1 -> 26.dp to "Next day"
                                        diff == 2 -> 30.dp to "2 days later"
                                        diff == 3 -> 36.dp to "3 days later"
                                        diff == 7 -> 54.dp to "After a week"
                                        else -> min(64, 20 + diff * 6).dp to "$diff days later"
                                    }
                                } else {
                                    22.dp to ""
                                }

                                Row(
                                    Modifier.padding(start = 24.dp).height(connHeight),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Canvas(Modifier.width(2.dp).fillMaxHeight()) {
                                        drawLine(
                                            color = Theme.accent.copy(alpha = 0.45f),
                                            start = Offset(size.width / 2f, 0f),
                                            end = Offset(size.width / 2f, size.height),
                                            strokeWidth = 2.dp.toPx(),
                                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                                        )
                                    }
                                    if (connLabel.isNotEmpty()) {
                                        T(connLabel, Theme.muted, 12)
                                    }
                                }

                                val codeAndSec = if (exam.section.isEmpty()) exam.code else "${exam.code}, Sec ${exam.section}"
                                val meta = listOf(exam.venue.trim(), codeAndSec.trim()).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
                                val dateText = dateMs?.let { displayFmt.format(Date(it)) } ?: exam.date
                                val timeUp = exam.time.trim().uppercase()

                                Row(
                                    Modifier.fillMaxWidth().glowCard(14.dp).height(IntrinsicSize.Min),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        Modifier.weight(1f).padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        T(dateText, Theme.accent, 12, FontWeight.Bold)
                                        T(TimetableText.normalCase(exam.name), Theme.txt, 15, FontWeight.SemiBold)
                                        when {
                                            timeUp == "AM" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Icon(Icons.Outlined.WbSunny, null, tint = Theme.txt, modifier = Modifier.size(14.dp))
                                                T("9:00 AM", Theme.txt, 13)
                                            }
                                            timeUp == "PM" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Icon(Icons.Outlined.Contrast, null, tint = Theme.txt, modifier = Modifier.size(14.dp))
                                                T("2:30 PM", Theme.txt, 13)
                                            }
                                            exam.time.any { it.isDigit() } -> T(exam.time.trim(), Theme.txt, 13)
                                            exam.time.isNotBlank() -> T("Time unclear (\u201C${exam.time.trim()}\u201D), please check", Theme.txt, 13)
                                        }
                                        if (meta.isNotEmpty()) T(meta, Theme.muted, 12)
                                    }
                                    if (exam.seat.isNotBlank() && exam.seat.trim() != "-") {
                                        Canvas(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 10.dp)) {
                                            drawLine(
                                                color = Theme.line,
                                                start = Offset(0f, 0f),
                                                end = Offset(0f, size.height),
                                                strokeWidth = 1.dp.toPx(),
                                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                                            )
                                        }
                                        Column(
                                            Modifier.width(68.dp).padding(horizontal = 8.dp, vertical = 14.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            T("Seat", Theme.muted, 11)
                                            T(exam.seat.trim(), Theme.accent, 20, FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (loading) {
                    Spinner(Modifier.padding(vertical = 48.dp))
                } else {
                    IMaluumEmptyCard(
                        Icons.Outlined.EventNote,
                        "No exam data yet",
                        if (IMaluumStore.isLinked) "Pull down to refresh from iMa'luum."
                        else "Link your iMa'luum account in Others to view your final exam schedule."
                    )
                }
            }
        }
    }
}

private fun parseExamDate(raw: String): Long? {
    val t = raw.trim()
    if (t.isEmpty()) return null
    val fmts = listOf("dd/MM/yyyy", "d/M/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "dd MMM yyyy")
    for (f in fmts) {
        val d = runCatching { SimpleDateFormat(f, Locale.US).apply { isLenient = false }.parse(t) }.getOrNull()
        if (d != null) {
            return Calendar.getInstance().apply {
                time = d
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
    }
    return null
}

// MARK: - 4. Result (static GPA ring, tiered grade badges, semester switcher)

@Composable
fun IMaluumResultScreen(onBack: () -> Unit) {
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded() }
    val scope = rememberCoroutineScope()
    var selectedTerm by remember { mutableStateOf<IMaluumTerm?>(null) }
    var snapshot by remember { mutableStateOf<IMaluumResultSnapshot?>(IMaluumStore.defaultResult) }
    var loading by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }
    var semMenuOpen by remember { mutableStateOf(false) }

    val active = snapshot ?: IMaluumStore.defaultResult
    val terms = active?.allSem.orEmpty()
    val letterGrades = remember { setOf("A", "A-", "A+", "B+", "B", "B-", "C+", "C", "C-", "D+", "D", "D-", "E", "F") }

    suspend fun load(term: IMaluumTerm?) {
        if (IMaluumStore.mode != IMaluumMode.AUTO_LOGIN) {
            if (term != null) {
                val cached = IMaluumStore.loadResult(term)
                if (cached != null) snapshot = cached
                else banner = "One-time sync only saved your default semester."
            }
            return
        }
        loading = true
        try {
            snapshot = IMaluumClient.fetchResult(term)
            banner = null
        } catch (e: Exception) {
            IMaluumClient.updateFailureBanner(e)
            banner = IMaluumStore.bannerMessage
        }
        loading = false
    }

    LaunchedEffect(Unit) {
        snapshot = IMaluumStore.defaultResult
        val d = IMaluumStore.defaultResult?.savedAtMillis
        if (d == null || System.currentTimeMillis() - d > 45_000L) load(null)
    }

    DetailScaffold(
        title = "Result",
        subtitle = imaluumLoadedSubtitle(active?.savedAtMillis),
        onBack = onBack,
        actions = {
            if (terms.isNotEmpty()) {
                Box {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Theme.surface2)
                            .border(1.dp, Theme.line, CircleShape)
                            .clickable { semMenuOpen = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        T(active?.current?.label ?: "Semester", Theme.accent, 11, FontWeight.SemiBold, maxLines = 1)
                        Icon(Icons.Filled.UnfoldMore, null, tint = Theme.accent, modifier = Modifier.size(13.dp))
                    }
                    DropdownMenu(expanded = semMenuOpen, onDismissRequest = { semMenuOpen = false }) {
                        terms.forEach { t ->
                            DropdownMenuItem(
                                text = { T(t.label, if (t == active?.current) Theme.accent else Theme.txt, 14) },
                                onClick = {
                                    semMenuOpen = false
                                    selectedTerm = t
                                    IMaluumStore.loadResult(t)?.let { snapshot = it }
                                    scope.launch { load(t) }
                                }
                            )
                        }
                    }
                }
            }
            IconButton(
                enabled = !loading && IMaluumStore.mode == IMaluumMode.AUTO_LOGIN,
                onClick = { scope.launch { load(selectedTerm) } }
            ) {
                if (loading) CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Filled.Refresh, "Refresh", tint = Theme.accent)
            }
        }
    ) { pad ->
        Refreshable({ load(selectedTerm) }, Modifier.padding(pad).fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                IMaluumBanner(banner)
                if (active != null) {
                    active.blockMessages.forEach { msg ->
                        Row(
                            Modifier.fillMaxWidth().glowCard(14.dp).padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Filled.Warning, null, tint = Tone.red, modifier = Modifier.size(18.dp))
                            T(msg, Tone.red, 13, FontWeight.Medium)
                        }
                    }

                    active.summary?.let { s ->
                        val gpaRatio = ((s.gpa.toDoubleOrNull() ?: 0.0) / 4.0).toFloat().coerceIn(0f, 1f)
                        val accent = Theme.accent
                        val track = Theme.line
                        Row(
                            Modifier.fillMaxWidth().glowCard(18.dp).padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            // Static GPA ring (no fill-in animation)
                            Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                                Canvas(Modifier.fillMaxSize()) {
                                    val stroke = 8.dp.toPx()
                                    val inset = stroke / 2f
                                    val sz = Size(size.width - stroke, size.height - stroke)
                                    drawArc(track, 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(stroke))
                                    drawArc(accent, -90f, 360f * gpaRatio, false, Offset(inset, inset), sz, style = Stroke(stroke, cap = StrokeCap.Butt))
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    T(s.gpa.ifEmpty { "-" }, Theme.txt, 26, FontWeight.Bold)
                                    T("GPA out of 4", Theme.muted, 11)
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column {
                                    T("CGPA", Theme.muted, 11)
                                    T(s.cgpa.ifEmpty { "-" }, Theme.accent, 22, FontWeight.Bold)
                                }
                                if (s.totalHours.isNotEmpty() || s.cumulativeHours.isNotEmpty()) {
                                    T(
                                        "${s.totalHours.ifEmpty { "-" }} sem · ${s.cumulativeHours.ifEmpty { "-" }} total chr",
                                        Theme.muted, 12
                                    )
                                }
                                if (s.status.isNotEmpty()) {
                                    T(s.status, Theme.txt, 12, FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    val graded = active.subjects.filter { letterGrades.contains(it.grade.trim().uppercase()) }
                    val other = active.subjects.filterNot { letterGrades.contains(it.grade.trim().uppercase()) }

                    if (graded.isNotEmpty()) {
                        Column(Modifier.fillMaxWidth().glowCard(16.dp)) {
                            graded.forEachIndexed { idx, subj ->
                                val up = subj.grade.trim().uppercase()
                                val (bg, fg) = when (up) {
                                    "A", "A+", "A-" -> Theme.accent to Theme.onAccent
                                    "B+", "B" -> Theme.accent.copy(alpha = 0.18f) to Theme.accent
                                    "B-", "C+", "C" -> Theme.surface2 to Theme.txt.copy(alpha = 0.85f)
                                    else -> Tone.red.copy(alpha = 0.18f) to Tone.red
                                }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .then(if (idx < graded.lastIndex) Modifier.bottomLine() else Modifier)
                                        .padding(horizontal = 16.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        T(TimetableText.normalCase(subj.title), Theme.txt, 14, FontWeight.SemiBold)
                                        T("${subj.code} · ${subj.credit} chr", Theme.muted, 12)
                                    }
                                    Box(
                                        Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 10.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        T(up, fg, 13, FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (other.isNotEmpty()) {
                        other.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { subj ->
                                    Column(
                                        Modifier.weight(1f).glowCard(14.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        T(TimetableText.normalCase(subj.title), Theme.txt, 13, FontWeight.SemiBold, maxLines = 2)
                                        T(subj.grade.ifEmpty { subj.code }, Theme.muted, 12)
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else if (loading) {
                    Spinner(Modifier.padding(vertical = 48.dp))
                } else {
                    IMaluumEmptyCard(
                        Icons.Outlined.School,
                        "No result data yet",
                        if (IMaluumStore.isLinked) "Pull down to refresh from iMa'luum."
                        else "Link your iMa'luum account in Others to view your exam results."
                    )
                }
            }
        }
    }
}

// MARK: - 5. MyMahallah (centered hero, 3 equal stat tiles, Check-in/Check-out card)

private fun formatMahallahName(raw: String): String {
    val t = raw.trim()
    if (t.isEmpty()) return "-"
    val n = TimetableText.normalCase(t)
    return if (n.lowercase().startsWith("mahallah")) n else "Mahallah $n"
}

private fun formatMahallahDate(raw: String): String =
    raw.trim().split("-").joinToString("-") { part ->
        if (part.isNotEmpty() && part.all { it.isLetter() }) {
            part.lowercase().replaceFirstChar { it.uppercase() }
        } else part
    }

@Composable
fun IMaluumMahallahScreen(onBack: () -> Unit) {
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded() }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        if (IMaluumStore.mode != IMaluumMode.AUTO_LOGIN) return
        loading = true
        try {
            IMaluumClient.fetchMahallah()
            banner = null
        } catch (e: Exception) {
            IMaluumClient.updateFailureBanner(e)
            banner = IMaluumStore.bannerMessage
        }
        loading = false
    }

    LaunchedEffect(Unit) {
        val d = IMaluumStore.mahallah?.savedAtMillis
        if (d == null || System.currentTimeMillis() - d > 45_000L) refresh()
    }

    DetailScaffold(
        title = "MyMahallah",
        subtitle = imaluumLoadedSubtitle(IMaluumStore.mahallah?.savedAtMillis),
        onBack = onBack,
        actions = {
            IconButton(
                enabled = !loading && IMaluumStore.mode == IMaluumMode.AUTO_LOGIN,
                onClick = { scope.launch { refresh() } }
            ) {
                if (loading) CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Filled.Refresh, "Refresh", tint = Theme.accent)
            }
        }
    ) { pad ->
        Refreshable({ refresh() }, Modifier.padding(pad).fillMaxSize()) {
            val snap = IMaluumStore.mahallah
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                IMaluumBanner(banner)
                if (snap != null) {
                    if (snap.records.isEmpty()) {
                        IMaluumEmptyCard(Icons.Outlined.Apartment, "No mahallah records", "No mahallah placement records were found on iMa'luum.")
                    } else {
                        snap.records.forEach { r ->
                            val hasIn = r.checkinDate.isNotBlank() && r.checkinDate.trim() != "-"
                            val hasOut = r.checkoutDate.isNotBlank() && r.checkoutDate.trim() != "-"
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Column(
                                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    T(formatMahallahName(r.mahallah), Theme.txt, 28, FontWeight.Bold, align = TextAlign.Center)
                                    if (r.semYear.isNotEmpty()) T(r.semYear, Theme.accent, 13, FontWeight.Medium)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    MahallahStatTile(r.block, "Block", Modifier.weight(1f))
                                    MahallahStatTile(r.room, "Room", Modifier.weight(1f))
                                    MahallahStatTile(r.compartment.trim().uppercase(), "Compartment", Modifier.weight(1f))
                                }
                                if (hasIn || hasOut) {
                                    Column(Modifier.fillMaxWidth().glowCard(18.dp)) {
                                        if (hasIn) MahallahDateRow("Check-in", formatMahallahDate(r.checkinDate), showLine = hasOut)
                                        if (hasOut) MahallahDateRow("Check-out", formatMahallahDate(r.checkoutDate), showLine = false)
                                    }
                                }
                            }
                        }
                    }
                } else if (loading) {
                    Spinner(Modifier.padding(vertical = 48.dp))
                } else {
                    IMaluumEmptyCard(
                        Icons.Outlined.Apartment,
                        "No mahallah data yet",
                        if (IMaluumStore.isLinked) "Pull down to refresh from iMa'luum."
                        else "Link your iMa'luum account in Others to view your mahallah info."
                    )
                }
            }
        }
    }
}

@Composable
private fun MahallahStatTile(value: String, label: String, modifier: Modifier) {
    Column(
        modifier.glowCard(18.dp).padding(vertical = 20.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        T(value.ifEmpty { "-" }, Theme.txt, 22, FontWeight.Bold, maxLines = 1)
        T(label, Theme.muted, 12, maxLines = 1)
    }
}

@Composable
private fun MahallahDateRow(label: String, value: String, showLine: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (showLine) Modifier.bottomLine() else Modifier)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        T(label, Theme.muted, 15)
        T(value, Theme.txt, 15, FontWeight.Bold)
    }
}

// MARK: - 6. Finance (renders MyFinancial.pdf directly via PdfRenderer + Share)

@Composable
fun IMaluumFinanceScreen(onBack: () -> Unit) {
    LaunchedEffect(Unit) { IMaluumStore.loadIfNeeded() }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }

    suspend fun loadPdfPages() {
        val f = IMaluumStore.financePdfFile
        if (!f.exists() || f.length() < 100) {
            pages = emptyList()
            return
        }
        val rendered = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                val list = mutableListOf<Bitmap>()
                val maxPages = min(renderer.pageCount, 12)
                for (i in 0 until maxPages) {
                    val page = renderer.openPage(i)
                    val w = 1200
                    val h = (page.height.toFloat() / page.width.toFloat() * w).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    list.add(bmp)
                }
                renderer.close()
                pfd.close()
                list
            }.getOrDefault(emptyList())
        }
        pages = rendered
    }

    suspend fun refresh() {
        if (IMaluumStore.mode != IMaluumMode.AUTO_LOGIN) return
        loading = true
        try {
            IMaluumClient.fetchFinancePdf()
            reloadKey++
            banner = null
        } catch (e: Exception) {
            IMaluumClient.updateFailureBanner(e)
            banner = IMaluumStore.bannerMessage
        }
        loading = false
    }

    LaunchedEffect(reloadKey, IMaluumStore.financePdfUpdatedAt) { loadPdfPages() }
    LaunchedEffect(Unit) {
        val d = IMaluumStore.financePdfUpdatedAt
        if (!IMaluumStore.hasFinancePdf || d == null || System.currentTimeMillis() - d > 45_000L) refresh()
    }

    DetailScaffold(
        title = "Finance",
        subtitle = imaluumLoadedSubtitle(IMaluumStore.financePdfUpdatedAt),
        onBack = onBack,
        actions = {
            if (IMaluumStore.hasFinancePdf) {
                IconButton(onClick = {
                    runCatching {
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", IMaluumStore.financePdfFile)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(intent, "Share financial statement"))
                    }
                }) {
                    Icon(Icons.Outlined.Share, "Share", tint = Theme.accent)
                }
            }
            IconButton(
                enabled = !loading && IMaluumStore.mode == IMaluumMode.AUTO_LOGIN,
                onClick = { scope.launch { refresh() } }
            ) {
                if (loading) CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Filled.Refresh, "Refresh", tint = Theme.accent)
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (!banner.isNullOrEmpty()) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { IMaluumBanner(banner) }
            }
            when {
                pages.isNotEmpty() -> {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(pages) { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Finance PDF page",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
                else -> Box(Modifier.fillMaxSize().padding(16.dp)) {
                    IMaluumEmptyCard(
                        Icons.Outlined.AccountBalanceWallet,
                        "No financial statement yet",
                        if (IMaluumStore.isLinked) "Tap the refresh button to load your Finance PDF from iMa'luum."
                        else "Link your iMa'luum account in Others to view your financial statement."
                    )
                }
            }
        }
    }
}
