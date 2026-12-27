@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.afiq.italeem

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// MARK: - Google login
//
// The iOS app runs its own OAuth + PKCE flow. On Android the same job is done by Google's Authorization API
// (play-services-auth): Google matches this app by package name + signing-key SHA-1, so the Android OAuth client
// you created in Cloud Console is picked up automatically and no client ID has to be pasted into the code.
// The first sign-in shows Google's consent screen; afterwards a fresh access token is handed out silently.

object GoogleConfig {
    /** Full Drive access: the app and the website share one sync file (iTaleem-sync.json) that either side may have created. */
    const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"
}

class DriveError(override val message: String, val notSignedIn: Boolean = false, val unsupported: Boolean = false) : Exception(message)

fun friendlyError(e: Throwable): String =
    if (isOfflineError(e)) "No internet connection." else (e.message ?: "Something went wrong.")

object DriveAuth {
    private const val K_SIGNED_IN = "google.signedIn"
    private const val K_EMAIL = "google.email"

    var signedIn by mutableStateOf(false); private set
    var email by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)

    /** Set by MainActivity: opens Google's consent screen */
    var launchConsent: ((PendingIntent) -> Unit)? = null

    private var token: String? = null
    private var expiry = 0L
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    init {
        signedIn = Prefs.plain.getBoolean(K_SIGNED_IN, false)
        email = Prefs.plain.getString(K_EMAIL, null)
    }

    private fun request() = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(GoogleConfig.DRIVE_SCOPE)))
        .build()

    private suspend fun authorize(): AuthorizationResult = suspendCancellableCoroutine { c ->
        Identity.getAuthorizationClient(Prefs.appContext).authorize(request())
            .addOnSuccessListener { c.resume(it) }
            .addOnFailureListener { c.resumeWithException(it) }
    }

    fun signIn() {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try {
                val r = authorize()
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) {
                    val opener = launchConsent
                    if (opener == null) { error = "Couldn't open the Google sign-in screen."; busy = false }
                    else opener(pi)                     // the answer arrives in onConsentResult
                } else finish(r)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = signInMessage(e); busy = false }
        }
    }

    /** Called by MainActivity with the result of the consent screen */
    fun onConsentResult(ctx: Context, data: Intent?) {
        try {
            finish(Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data))
        } catch (e: ApiException) {
            // 16 = cancelled by the user: say nothing
            if (e.statusCode != 16) error = signInMessage(e)
            busy = false
        } catch (e: Exception) { error = signInMessage(e); busy = false }
    }

    /** The consent screen was closed without an answer (back button, or Google rejected the app: wrong SHA-1 / not a test user) */
    fun consentCancelled(ctx: Context) {
        busy = false
        error = "Google closed the sign-in without finishing. If you didn't cancel it, the Android OAuth client doesn't match this build " +
            "or your account isn't a test user.\n\n" + fingerprintHint(ctx)
    }

    /** SHA-1 of the key this APK is really signed with: this is the value the Android OAuth client must contain */
    fun signingSha1(ctx: Context): String? = tryOrNull {
        val pm = ctx.packageManager
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val info = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo!!
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures!!
        }
        MessageDigest.getInstance("SHA-1").digest(sigs.first().toByteArray()).joinToString(":") { "%02X".format(it) }
    }

    private fun fingerprintHint(ctx: Context) =
        "Package: ${ctx.packageName}\nThis build's SHA-1: ${signingSha1(ctx) ?: "unknown"}"

    private fun signInMessage(e: Throwable, ctx: Context = Prefs.appContext) =
        if (e is ApiException) "Google sign-in failed (${e.statusCode}). Check the Android OAuth client: package name, SHA-1 and that your account is a test user.\n\n" + fingerprintHint(ctx)
        else friendlyError(e)

    private fun finish(r: AuthorizationResult) {
        val t = r.accessToken
        if (t == null) { error = "Google didn't return a login."; busy = false; return }
        token = t; expiry = System.currentTimeMillis() + 50 * 60_000L
        signedIn = true
        Prefs.plain.edit().putBoolean(K_SIGNED_IN, true).apply()
        busy = false
        scope.launch { tryOrNull { DriveAPI.userEmail(t) }?.let { saveEmail(it) } }
    }

    private fun saveEmail(e: String) {
        email = e
        Prefs.plain.edit().putString(K_EMAIL, e).apply()
    }

    fun signOut() {
        token = null; expiry = 0
        signedIn = false; email = null
        Prefs.plain.edit().remove(K_SIGNED_IN).remove(K_EMAIL).apply()
    }

    /** A valid access token (renewed silently by Google Play services when the old one ran out) */
    suspend fun accessToken(): String {
        return lock.withLock {
            if (!signedIn) throw DriveError("You're not signed in to Google.", notSignedIn = true)
            val cur = token
            if (cur != null && expiry > System.currentTimeMillis() + 60_000) return@withLock cur
            val r = try { authorize() } catch (e: ApiException) {
                throw DriveError("Couldn't refresh the Google login (${e.statusCode}).")
            }
            val t = r.accessToken
            if (r.hasResolution() || t == null) {      // access was revoked / needs consent again
                signOut()
                throw DriveError("Your Google login expired. Please sign in again.", notSignedIn = true)
            }
            token = t; expiry = System.currentTimeMillis() + 50 * 60_000L
            if (email == null) tryOrNull { DriveAPI.userEmail(t) }?.let { saveEmail(it) }
            t
        }
    }
}

// MARK: - Drive models + REST client

@Serializable
data class DriveRef(val id: String, val name: String, val mimeType: String) {
    val isFolder: Boolean get() = mimeType == "application/vnd.google-apps.folder"
}

@Serializable
data class DriveShortcut(val targetId: String? = null, val targetMimeType: String? = null)

@Serializable
data class DriveItem(
    val id: String, val name: String, val mimeType: String,
    val modifiedTime: String? = null, val size: String? = null, val shortcutDetails: DriveShortcut? = null
) {
    /** Shortcuts point at the real file / folder */
    val ref: DriveRef
        get() {
            val t = shortcutDetails?.targetId
            val m = shortcutDetails?.targetMimeType
            return if (mimeType == "application/vnd.google-apps.shortcut" && t != null && m != null) DriveRef(t, name, m)
            else DriveRef(id, name, mimeType)
        }

    val subtitle: String
        get() {
            val parts = mutableListOf<String>()
            modifiedTime?.let { m ->
                tryOrNull {
                    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(Instant.parse(m))
                }?.let { parts.add(it) }
            }
            size?.toLongOrNull()?.let { parts.add(Formatter.formatShortFileSize(Prefs.appContext, it)) }
            return parts.joinToString(" \u00B7 ")
        }
}

@Serializable
private data class DriveListResponse(val files: List<DriveItem> = emptyList(), val nextPageToken: String? = null)

object DriveAPI {
    const val BASE = "https://www.googleapis.com/drive/v3"
    private val http = OkHttpClient()

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("'", "\\'")
    fun parentQuery(id: String) = "'${esc(id)}' in parents and trashed = false"
    fun searchQuery(text: String) = "name contains '${esc(text)}' and trashed = false"

    private fun message(body: String): String? = tryOrNull {
        AppJson.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
    }

    /** Runs the request and returns the body; non-2xx becomes a DriveError with Google's message */
    suspend fun call(req: Request): String = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw DriveError(message(body) ?: "Google Drive returned an error (${r.code}).")
            body
        }
    }

    fun authed(url: okhttp3.HttpUrl, token: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", "Bearer $token")

    suspend fun userEmail(token: String): String? {
        val u = "$BASE/about".toHttpUrl().newBuilder().addQueryParameter("fields", "user(emailAddress)").build()
        val body = call(authed(u, token).build())
        return AppJson.parseToJsonElement(body).jsonObject["user"]?.jsonObject?.get("emailAddress")?.jsonPrimitive?.content
    }

    suspend fun list(q: String, token: String, pageToken: String?): Pair<List<DriveItem>, String?> {
        val b = "$BASE/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("fields", "nextPageToken,files(id,name,mimeType,modifiedTime,size,shortcutDetails(targetId,targetMimeType))")
            .addQueryParameter("orderBy", "folder,name")
            .addQueryParameter("pageSize", "100")
            .addQueryParameter("supportsAllDrives", "true")
            .addQueryParameter("includeItemsFromAllDrives", "true")
        if (pageToken != null) b.addQueryParameter("pageToken", pageToken)
        val body = call(authed(b.build(), token).build())
        val r = AppJson.decodeFromString(DriveListResponse.serializer(), body)
        return r.files to r.nextPageToken
    }

    /** Downloads the file into the cache (Google Docs / Sheets / Slides are exported as PDF) so a viewer app can open it. */
    suspend fun download(ref: DriveRef, token: String, ctx: Context): File {
        if (ref.isFolder) throw DriveError("This type of file can't be previewed here.", unsupported = true)
        val g = "application/vnd.google-apps."
        val exportable = listOf("document", "spreadsheet", "presentation", "drawing").any { ref.mimeType == g + it }
        if (ref.mimeType.startsWith(g) && !exportable) throw DriveError("This type of file can't be previewed here.", unsupported = true)

        val url = if (exportable)
            "$BASE/files/${ref.id}/export".toHttpUrl().newBuilder().addQueryParameter("mimeType", "application/pdf").build()
        else
            "$BASE/files/${ref.id}".toHttpUrl().newBuilder().addQueryParameter("alt", "media")
                .addQueryParameter("supportsAllDrives", "true").build()

        return withContext(Dispatchers.IO) {
            http.newCall(authed(url, token).build()).execute().use { r ->
                if (!r.isSuccessful) {
                    throw DriveError(message(r.body?.string().orEmpty()) ?: "Google Drive returned an error (${r.code}).")
                }
                var name = ref.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "file" }
                if (exportable && !name.lowercase().endsWith(".pdf")) name += ".pdf"
                val dir = File(ctx.cacheDir, "dl").apply { mkdirs() }   // covered by the FileProvider paths
                val dest = File(dir, name)
                r.body!!.byteStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
                dest
            }
        }
    }

    // ---- the shared sync file (see DriveSync) ----

    suspend fun findSyncFile(token: String, name: String): String? {
        val u = "$BASE/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", "name = '${esc(name)}' and 'root' in parents and trashed = false")
            .addQueryParameter("fields", "files(id)")
            .addQueryParameter("orderBy", "createdTime")     // oldest first: the app and the website always pick the same one
            .addQueryParameter("pageSize", "1").build()
        val body = call(authed(u, token).build())
        return AppJson.parseToJsonElement(body).jsonObject["files"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("id")?.jsonPrimitive?.content
    }

    suspend fun readText(id: String, token: String): String {
        val u = "$BASE/files/$id".toHttpUrl().newBuilder().addQueryParameter("alt", "media").build()
        return call(authed(u, token).build())
    }

    suspend fun writeSyncFile(json: String, fileId: String?, name: String, token: String) {
        val up = "https://www.googleapis.com/upload/drive/v3/files"
        if (fileId != null) {
            val u = "$up/$fileId".toHttpUrl().newBuilder().addQueryParameter("uploadType", "media").build()
            call(authed(u, token).patch(json.toRequestBody("application/json".toMediaType())).build())
        } else {
            val boundary = "italeem-" + java.util.UUID.randomUUID()
            val body = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" +
                "{\"name\":\"$name\",\"mimeType\":\"application/json\",\"parents\":[\"root\"]}\r\n" +
                "--$boundary\r\nContent-Type: application/json\r\n\r\n$json\r\n--$boundary--"
            val u = up.toHttpUrl().newBuilder().addQueryParameter("uploadType", "multipart").addQueryParameter("fields", "id").build()
            val rb: RequestBody = body.toRequestBody("multipart/related; boundary=$boundary".toMediaType())
            call(authed(u, token).post(rb).build())
        }
    }
}

// MARK: - Saved data: pins + files saved to a subject (kept on the phone)

object DriveLibrary {
    private const val PINS = "drive.pins.v1"
    private const val SUBJECTS = "drive.subjects.v1"
    private const val STAMPS = "drive.stamps.v1"

    var pins by mutableStateOf<List<DriveRef>>(emptyList()); private set
    var bySubject by mutableStateOf<Map<String, List<DriveRef>>>(emptyMap()); private set

    /** Last change of each list in ms since 1970, for syncing. 1 = never changed here. */
    var pinsUpdated = 1L; private set
    val subjectUpdated = mutableMapOf<String, Long>()

    private val refList = ListSerializer(DriveRef.serializer())
    private val subjSer = MapSerializer(String.serializer(), refList)
    private val stampSer = MapSerializer(String.serializer(), Long.serializer())

    init {
        val p = Prefs.plain
        tryOrNull { p.getString(PINS, null)?.let { pins = AppJson.decodeFromString(refList, it) } }
        tryOrNull { p.getString(SUBJECTS, null)?.let { bySubject = AppJson.decodeFromString(subjSer, it) } }
        tryOrNull {
            p.getString(STAMPS, null)?.let { s ->
                for ((k, v) in AppJson.decodeFromString(stampSer, s)) { if (k == "pins") pinsUpdated = v else subjectUpdated[k] = v }
            }
        }
    }

    private fun persist() {
        val stamps = mutableMapOf("pins" to pinsUpdated)
        stamps.putAll(subjectUpdated)
        Prefs.plain.edit()
            .putString(PINS, AppJson.encodeToString(refList, pins))
            .putString(SUBJECTS, AppJson.encodeToString(subjSer, bySubject))
            .putString(STAMPS, AppJson.encodeToString(stampSer, stamps))
            .apply()
    }

    private fun save() { persist(); DriveSync.localChanged() }

    /** Newer data from Drive (does not trigger another upload) */
    fun applySync(newPins: Pair<List<DriveRef>, Long>?, subjects: Map<String, Pair<List<DriveRef>, Long>>) {
        if (newPins != null) { pins = newPins.first; pinsUpdated = newPins.second }
        val m = bySubject.toMutableMap()
        for ((k, v) in subjects) {
            if (v.first.isEmpty()) m.remove(k) else m[k] = v.first
            subjectUpdated[k] = v.second
        }
        bySubject = m
        persist()
    }

    fun isPinned(r: DriveRef) = pins.any { it.id == r.id }
    fun togglePin(r: DriveRef) {
        pins = if (isPinned(r)) pins.filter { it.id != r.id } else listOf(r) + pins
        pinsUpdated = System.currentTimeMillis()
        save()
    }

    fun files(courseId: Int): List<DriveRef> = bySubject[courseId.toString()] ?: emptyList()
    fun isSaved(r: DriveRef, courseId: Int) = files(courseId).any { it.id == r.id }
    fun toggle(r: DriveRef, courseId: Int) {
        val list = files(courseId).toMutableList()
        val i = list.indexOfFirst { it.id == r.id }
        if (i >= 0) list.removeAt(i) else list.add(r)
        val key = courseId.toString()
        bySubject = bySubject.toMutableMap().also { if (list.isEmpty()) it.remove(key) else it[key] = list }
        subjectUpdated[key] = System.currentTimeMillis()
        save()
    }
}

// MARK: - Folder loading

class DriveFolderModel {
    var items by mutableStateOf<List<DriveItem>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var loadedOnce by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    private var next: String? = null
    private var gen = 0
    val hasMore: Boolean get() = next != null

    suspend fun load(q: String, more: Boolean = false) {
        if (more) { if (next == null || loading) return } else { next = null; gen += 1 }
        val my = gen
        loading = true; error = null
        try {
            val token = DriveAuth.accessToken()
            val (list, nx) = DriveAPI.list(q, token, if (more) next else null)
            if (my != gen) return
            items = if (more) items + list else list
            next = nx
            loadedOnce = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (my == gen) error = friendlyError(e)
        }
        if (my == gen) loading = false
    }
}

// MARK: - Sign-in gate

@Composable
fun DriveGate(content: @Composable () -> Unit) {
    if (DriveAuth.signedIn) content() else DriveConnectCard()
}

@Composable
fun DriveConnectCard() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Column(
            Modifier.fillMaxWidth().glowCard().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(Icons.Outlined.Storage, null, tint = Theme.accent, modifier = Modifier.size(44.dp))
            T("Connect Google Drive", Theme.txt, 20, FontWeight.SemiBold)
            T("Sign in once to browse your files here and keep your to-dos, CAMS marks and pins in sync with the website. You stay signed in.",
                Theme.muted, 13, align = TextAlign.Center)
            AccentButton(if (DriveAuth.busy) "Signing in\u2026" else "Sign in with Google", enabled = !DriveAuth.busy,
                modifier = Modifier.fillMaxWidth()) { DriveAuth.signIn() }
            DriveAuth.error?.let { T(it, Tone.red.copy(alpha = 0.85f), 13, align = TextAlign.Center) }
        }
    }
}

// MARK: - Rows

/** Vector glyphs matching iOS MyDrive.swift SF Symbols 1:1 (folder.fill, doc.richtext, photo, film, waveform, tablecells, play.rectangle, doc.text, doc). */
@Composable
fun DriveFileGlyph(ref: DriveRef, tint: Color, size: androidx.compose.ui.unit.Dp = 24.dp) {
    val m = ref.mimeType.lowercase()
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val st = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 1.6f * u,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )
        when {
            ref.isFolder -> {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(2.5f * u, 6.5f * u)
                    quadraticBezierTo(2.5f * u, 4.5f * u, 4.5f * u, 4.5f * u)
                    lineTo(9.2f * u, 4.5f * u)
                    lineTo(11.2f * u, 7f * u)
                    lineTo(19.5f * u, 7f * u)
                    quadraticBezierTo(21.5f * u, 7f * u, 21.5f * u, 9f * u)
                    lineTo(21.5f * u, 18f * u)
                    quadraticBezierTo(21.5f * u, 20f * u, 19.5f * u, 20f * u)
                    lineTo(4.5f * u, 20f * u)
                    quadraticBezierTo(2.5f * u, 20f * u, 2.5f * u, 18f * u)
                    close()
                }
                drawPath(p, tint)
            }
            m.contains("pdf") -> {
                val doc = androidx.compose.ui.graphics.Path().apply {
                    moveTo(5f * u, 3f * u)
                    lineTo(14.5f * u, 3f * u)
                    lineTo(19f * u, 7.5f * u)
                    lineTo(19f * u, 21f * u)
                    lineTo(5f * u, 21f * u)
                    close()
                }
                drawPath(doc, tint, style = st)
                drawLine(tint, androidx.compose.ui.geometry.Offset(14f * u, 3f * u), androidx.compose.ui.geometry.Offset(14f * u, 8f * u), 1.4f * u, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, androidx.compose.ui.geometry.Offset(14f * u, 8f * u), androidx.compose.ui.geometry.Offset(19f * u, 8f * u), 1.4f * u, androidx.compose.ui.graphics.StrokeCap.Round)
                drawRoundRect(tint, androidx.compose.ui.geometry.Offset(8f * u, 10.5f * u), androidx.compose.ui.geometry.Size(8f * u, 4.2f * u), androidx.compose.ui.geometry.CornerRadius(0.8f * u), style = st)
                drawLine(tint, androidx.compose.ui.geometry.Offset(8f * u, 17.5f * u), androidx.compose.ui.geometry.Offset(16f * u, 17.5f * u), 1.5f * u, androidx.compose.ui.graphics.StrokeCap.Round)
            }
            m.startsWith("image/") -> {
                drawRoundRect(tint, androidx.compose.ui.geometry.Offset(3f * u, 5f * u), androidx.compose.ui.geometry.Size(18f * u, 14f * u), androidx.compose.ui.geometry.CornerRadius(2.4f * u), style = st)
                drawCircle(tint, 1.8f * u, androidx.compose.ui.geometry.Offset(8.2f * u, 9.8f * u))
                val mtn = androidx.compose.ui.graphics.Path().apply {
                    moveTo(4f * u, 17f * u)
                    lineTo(10f * u, 12.2f * u)
                    lineTo(13.5f * u, 15.2f * u)
                    lineTo(16.2f * u, 12.8f * u)
                    lineTo(20f * u, 17f * u)
                }
                drawPath(mtn, tint, style = st)
            }
            m.startsWith("video/") -> {
                drawRoundRect(tint, androidx.compose.ui.geometry.Offset(3f * u, 5f * u), androidx.compose.ui.geometry.Size(18f * u, 14f * u), androidx.compose.ui.geometry.CornerRadius(2.2f * u), style = st)
                drawLine(tint, androidx.compose.ui.geometry.Offset(7.5f * u, 5f * u), androidx.compose.ui.geometry.Offset(7.5f * u, 19f * u), 1.3f * u)
                drawLine(tint, androidx.compose.ui.geometry.Offset(16.5f * u, 5f * u), androidx.compose.ui.geometry.Offset(16.5f * u, 19f * u), 1.3f * u)
                for (y in listOf(9.5f, 14.5f)) {
                    drawLine(tint, androidx.compose.ui.geometry.Offset(3f * u, y * u), androidx.compose.ui.geometry.Offset(7.5f * u, y * u), 1.3f * u)
                    drawLine(tint, androidx.compose.ui.geometry.Offset(16.5f * u, y * u), androidx.compose.ui.geometry.Offset(21f * u, y * u), 1.3f * u)
                }
            }
            m.startsWith("audio/") -> {
                val heights = listOf(4f, 9f, 14f, 10f, 6f, 12f, 4f)
                heights.forEachIndexed { idx, h ->
                    val x = (4.5f + idx * 2.5f) * u
                    drawLine(tint, androidx.compose.ui.geometry.Offset(x, (12f - h / 2f) * u), androidx.compose.ui.geometry.Offset(x, (12f + h / 2f) * u), 1.8f * u, androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
            m.contains("spreadsheet") || m.contains("excel") || m.contains("csv") -> {
                drawRoundRect(tint, androidx.compose.ui.geometry.Offset(3f * u, 4.5f * u), androidx.compose.ui.geometry.Size(18f * u, 15f * u), androidx.compose.ui.geometry.CornerRadius(2.2f * u), style = st)
                drawLine(tint, androidx.compose.ui.geometry.Offset(3f * u, 9.5f * u), androidx.compose.ui.geometry.Offset(21f * u, 9.5f * u), 1.4f * u)
                drawLine(tint, androidx.compose.ui.geometry.Offset(3f * u, 14.5f * u), androidx.compose.ui.geometry.Offset(21f * u, 14.5f * u), 1.4f * u)
                drawLine(tint, androidx.compose.ui.geometry.Offset(9.5f * u, 4.5f * u), androidx.compose.ui.geometry.Offset(9.5f * u, 19.5f * u), 1.4f * u)
            }
            m.contains("presentation") || m.contains("powerpoint") -> {
                drawRoundRect(tint, androidx.compose.ui.geometry.Offset(3f * u, 5f * u), androidx.compose.ui.geometry.Size(18f * u, 14f * u), androidx.compose.ui.geometry.CornerRadius(2.4f * u), style = st)
                val tri = androidx.compose.ui.graphics.Path().apply {
                    moveTo(10f * u, 8.8f * u)
                    lineTo(15.6f * u, 12f * u)
                    lineTo(10f * u, 15.2f * u)
                    close()
                }
                drawPath(tri, tint)
            }
            m.contains("document") || m.contains("word") || m.startsWith("text/") -> {
                val doc = androidx.compose.ui.graphics.Path().apply {
                    moveTo(5f * u, 3f * u)
                    lineTo(14.5f * u, 3f * u)
                    lineTo(19f * u, 7.5f * u)
                    lineTo(19f * u, 21f * u)
                    lineTo(5f * u, 21f * u)
                    close()
                }
                drawPath(doc, tint, style = st)
                drawLine(tint, androidx.compose.ui.geometry.Offset(14f * u, 3f * u), androidx.compose.ui.geometry.Offset(14f * u, 8f * u), 1.4f * u)
                drawLine(tint, androidx.compose.ui.geometry.Offset(14f * u, 8f * u), androidx.compose.ui.geometry.Offset(19f * u, 8f * u), 1.4f * u)
                for (y in listOf(11.5f, 14.8f, 18f)) {
                    drawLine(tint, androidx.compose.ui.geometry.Offset(8.2f * u, y * u), androidx.compose.ui.geometry.Offset(15.8f * u, y * u), 1.4f * u, androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
            else -> {
                val doc = androidx.compose.ui.graphics.Path().apply {
                    moveTo(5f * u, 3f * u)
                    lineTo(14.5f * u, 3f * u)
                    lineTo(19f * u, 7.5f * u)
                    lineTo(19f * u, 21f * u)
                    lineTo(5f * u, 21f * u)
                    close()
                }
                drawPath(doc, tint, style = st)
                drawLine(tint, androidx.compose.ui.geometry.Offset(14f * u, 3f * u), androidx.compose.ui.geometry.Offset(14f * u, 8f * u), 1.4f * u)
                drawLine(tint, androidx.compose.ui.geometry.Offset(14f * u, 8f * u), androidx.compose.ui.geometry.Offset(19f * u, 8f * u), 1.4f * u)
            }
        }
    }
}

fun driveIcon(r: DriveRef): ImageVector {
    val m = r.mimeType
    return when {
        r.isFolder -> Icons.Filled.Folder
        m.contains("pdf") -> Icons.Filled.PictureAsPdf
        m.startsWith("image/") -> Icons.Filled.Image
        m.startsWith("video/") -> Icons.Filled.Movie
        m.startsWith("audio/") -> Icons.Filled.AudioFile
        m.contains("spreadsheet") || m.contains("excel") || m.contains("csv") -> Icons.Filled.TableChart
        m.contains("presentation") || m.contains("powerpoint") -> Icons.Filled.Slideshow
        m.contains("zip") || m.contains("compressed") -> Icons.Filled.Archive
        else -> Icons.Filled.Description
    }
}

fun openDriveRef(go: Go, r: DriveRef) {
    if (r.isFolder) go(DriveFolderRoute(r.id, r.name)) else go(DriveFileRoute(r.id, r.name, r.mimeType))
}

@Composable
fun DriveRow(ref: DriveRef, go: Go, subtitle: String? = null, onRemove: (() -> Unit)? = null, showLine: Boolean = true) {
    var menu by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val pinned = DriveLibrary.isPinned(ref)

    Row(Modifier.fillMaxWidth().then(if (showLine) Modifier.bottomLine() else Modifier).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).combinedClickable(onLongClick = { menu = true }, onClick = { openDriveRef(go, ref) }).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DriveFileGlyph(ref, Theme.accent, 24.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    T(ref.name, Theme.txt, 15, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
                    if (pinned) Icon(Icons.Filled.PushPin, "Pinned", tint = Theme.accent, modifier = Modifier.size(14.dp))
                }
                if (!subtitle.isNullOrEmpty()) T(subtitle, Theme.muted, 12)
            }
        }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Theme.muted) }
            DropdownMenu(menu, { menu = false }, modifier = Modifier.background(Theme.surface2)) {
                DropdownMenuItem(
                    text = { Text(if (pinned) "Unpin" else "Pin", color = Theme.txt) },
                    leadingIcon = { Icon(Icons.Filled.PushPin, null, tint = Theme.accent) },
                    onClick = { menu = false; DriveLibrary.togglePin(ref) })
                DropdownMenuItem(
                    text = { Text("Save to subject\u2026", color = Theme.txt) },
                    leadingIcon = { Icon(Icons.Filled.LibraryBooks, null, tint = Theme.accent) },
                    onClick = { menu = false; saving = true })
                if (onRemove != null) DropdownMenuItem(
                    text = { Text("Remove from this subject", color = Tone.red) },
                    leadingIcon = { Icon(Icons.Filled.RemoveCircleOutline, null, tint = Tone.red) },
                    onClick = { menu = false; onRemove() })
            }
        }
    }
    if (saving) SaveToSubjectDialog(ref) { saving = false }
}

@Composable
private fun SaveToSubjectDialog(ref: DriveRef, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { CourseCatalog.loadIfNeeded() }
    val courses = CourseCatalog.courses
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Theme.surface2,
        title = { T("Save to subject", Theme.txt, 17, FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                T("\u201C${ref.name}\u201D will show in the My Drive tab of each subject you tick.", Theme.muted, 13)
                if (courses.isEmpty()) T("Loading subjects\u2026", Theme.muted)
                else LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(courses, key = { it.id }) { c ->
                        val on = DriveLibrary.isSaved(ref, c.id)
                        Row(Modifier.fillMaxWidth().clickable { DriveLibrary.toggle(ref, c.id) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                                tint = if (on) Theme.accent else Theme.muted)
                            T(c.subjectName, Theme.txt, 15, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Done", color = Theme.accent) } }
    )
}

// MARK: - Explorer

enum class DriveScope(val label: String, val query: String) {
    MINE("My Drive", "'root' in parents and trashed = false"),
    SHARED("Shared with me", "sharedWithMe = true and trashed = false")
}

/** Others > My Drive (root of the explorer) */
@Composable
fun MyDriveScreen(onBack: () -> Unit, go: Go) {
    val model = remember { DriveFolderModel() }
    var query by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf(DriveScope.MINE) }
    var account by remember { mutableStateOf(false) }
    val clean = query.trim()
    val q = if (clean.isEmpty()) scope.query else DriveAPI.searchQuery(clean)

    DetailScaffold("My Drive", onBack, actions = {
        if (DriveAuth.signedIn) Box {
            IconButton({ account = true }) { Icon(Icons.Filled.AccountCircle, "Account", tint = Theme.txt) }
            DropdownMenu(account, { account = false }, modifier = Modifier.background(Theme.surface2)) {
                DropdownMenuItem(text = { Text(DriveAuth.email ?: "Google account", color = Theme.muted) }, onClick = {}, enabled = false)
                DropdownMenuItem(
                    text = { Text("Sign out of Drive", color = Tone.red) },
                    leadingIcon = { Icon(Icons.Filled.Logout, null, tint = Tone.red) },
                    onClick = { account = false; DriveAuth.signOut() })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            DriveGate {
                LaunchedEffect(q) {
                    if (clean.isNotEmpty()) delay(350)           // wait a moment while typing
                    model.load(q)
                }
                Refreshable(onRefresh = { model.load(q) }, modifier = Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        AppField(query, { query = it }, "Search Drive", Modifier.fillMaxWidth(), container = Theme.surface)
                        if (clean.isEmpty()) {
                            TextTabs(DriveScope.values().toList(), scope, { it.label }, { scope = it })
                            DrivePinned(go)
                        }
                        DriveResults(model, q, clean, go)
                    }
                }
            }
        }
    }
}

@Composable
private fun DrivePinned(go: Go) {
    val pins = DriveLibrary.pins
    if (pins.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.PushPin, null, tint = Theme.muted, modifier = Modifier.size(14.dp))
            T("Pinned", Theme.muted, 12, FontWeight.SemiBold)
        }
        Column(Modifier.fillMaxWidth().glowCard()) {
            pins.forEachIndexed { idx, p -> DriveRow(p, go, if (p.isFolder) "Folder" else null, showLine = idx < pins.lastIndex) }
        }
    }
}

@Composable
private fun DriveResults(model: DriveFolderModel, q: String, clean: String, go: Go) {
    model.error?.let { T(it, Theme.muted, 13) }
    if (model.items.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().glowCard()) {
            model.items.forEachIndexed { idx, it -> key(it.id) { DriveRow(it.ref, go, it.subtitle, showLine = model.hasMore || idx < model.items.lastIndex) } }
            if (model.hasMore) {
                Spinner()
                LaunchedEffect(model.items.size) { model.load(q, more = true) }
            }
        }
    } else if (model.loading) Spinner()
    else if (model.loadedOnce && model.error == null) {
        T(if (clean.isEmpty()) "No files here." else "No results for \u201C$clean\u201D.", Theme.muted)
    }
}

/** Inside a folder */
@Composable
fun DriveFolderScreen(folder: DriveRef, onBack: () -> Unit, go: Go) {
    val model = remember(folder.id) { DriveFolderModel() }
    val q = DriveAPI.parentQuery(folder.id)
    DetailScaffold(folder.name, onBack, actions = {
        IconButton({ DriveLibrary.togglePin(folder) }) {
            Icon(Icons.Filled.PushPin, "Pin", tint = if (DriveLibrary.isPinned(folder)) Theme.accent else Theme.muted)
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            DriveGate {
                LaunchedEffect(folder.id) { model.load(q) }
                Refreshable(onRefresh = { model.load(q) }, modifier = Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        model.error?.let { T(it, Theme.muted, 13) }
                        if (model.items.isNotEmpty()) {
                            Column(Modifier.fillMaxWidth().glowCard()) {
                                model.items.forEachIndexed { idx, it -> key(it.id) { DriveRow(it.ref, go, it.subtitle, showLine = model.hasMore || idx < model.items.lastIndex) } }
                                if (model.hasMore) {
                                    Spinner()
                                    LaunchedEffect(model.items.size) { model.load(q, more = true) }
                                }
                            }
                        } else if (model.loading) Spinner()
                        else if (model.loadedOnce && model.error == null) T("This folder is empty.", Theme.muted)
                    }
                }
            }
        }
    }
}

// MARK: - File: downloaded, then opened in a viewer app (Android has no built-in PDF/Office preview)

@Composable
fun DriveFileScreen(ref: DriveRef, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var file by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    fun open(f: File, share: Boolean) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        val i = if (share) Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                else Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { ctx.startActivity(Intent.createChooser(i, ref.name)) }
        catch (e: Exception) { error = "No app can open this file." }
    }

    DetailScaffold(ref.name, onBack, actions = {
        IconButton({ DriveLibrary.togglePin(ref) }) {
            Icon(Icons.Filled.PushPin, "Pin", tint = if (DriveLibrary.isPinned(ref)) Theme.accent else Theme.muted)
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            DriveGate {
                LaunchedEffect(ref.id, attempt) {
                    error = null
                    if (file == null) {
                        try {
                            val f = DriveAPI.download(ref, DriveAuth.accessToken(), ctx)
                            file = f
                            open(f, false)
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = friendlyError(e) }
                    }
                }
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                    val f = file
                    when {
                        f != null -> {
                            T("Downloaded.", Theme.txt)
                            AccentButton("Open", modifier = Modifier.fillMaxWidth()) { open(f, false) }
                            QuietButton("Share", modifier = Modifier.fillMaxWidth()) { open(f, true) }
                        }
                        error != null -> {
                            T(error!!, Theme.muted, 13, align = TextAlign.Center)
                            QuietButton("Try again", Theme.accent, modifier = Modifier.fillMaxWidth()) { attempt++ }
                        }
                        else -> { Spinner(); T("Opening\u2026", Theme.muted, 13) }
                    }
                }
            }
        }
    }
}

// MARK: - Course page > My Drive tab

@Composable
fun CourseDriveTab(courseId: Int, go: Go) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Column(Modifier.fillMaxWidth().glowCard()) {
            val savedFiles = DriveLibrary.files(courseId)
            savedFiles.forEachIndexed { idx, r -> key(r.id) {
                DriveRow(r, go, if (r.isFolder) "Folder" else null, onRemove = { DriveLibrary.toggle(r, courseId) }, showLine = idx < savedFiles.lastIndex)
            } }
        }
    }
}

/** Used by DriveSync's status line and the Others tab */
internal fun launchConsentRequest(pi: PendingIntent): IntentSenderRequest = IntentSenderRequest.Builder(pi.intentSender).build()
