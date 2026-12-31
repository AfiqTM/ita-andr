package com.afiq.italeem

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

// MARK: - GitHub Releases In-App APK Updater

data class AppRelease(
    val version: String,
    val tag: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    val htmlUrl: String
)

object AppUpdater {
    private const val LATEST_URL = "https://api.github.com/repos/AfiqTM/ita-andr/releases/latest"
    private const val KEY_DISMISSED_TAG = "updater.dismissedTag"
    private const val KEY_DISMISSED_AT = "updater.dismissedAt"
    private const val SNOOZE_MS = 24L * 3600_000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    var available by mutableStateOf<AppRelease?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var upToDateMessage by mutableStateOf<String?>(null)
        private set
    var downloading by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var showDialog by mutableStateOf(false)
        private set
    var downloadedFile by mutableStateOf<File?>(null)
        private set

    fun currentVersion(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "1.0.0"
    } catch (_: Exception) {
        "1.0.0"
    }

    /** Compares numeric semver segments after stripping any leading 'v' and trailing '-suffix'. */
    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String): List<Int> =
            v.trim().removePrefix("v").removePrefix("V")
                .substringBefore("-")
                .split(".")
                .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val r = parts(remote)
        val l = parts(local)
        val maxLen = maxOf(r.size, l.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }

    fun openDialog() {
        error = null
        showDialog = true
    }

    fun dismiss(tag: String) {
        showDialog = false
        if (!downloading) {
            Prefs.plain.edit()
                .putString(KEY_DISMISSED_TAG, tag)
                .putLong(KEY_DISMISSED_AT, System.currentTimeMillis())
                .apply()
        }
    }

    suspend fun check(ctx: Context, manual: Boolean = false) {
        if (checking || downloading) return
        checking = true
        if (manual) {
            upToDateMessage = null
            error = null
        }
        val local = currentVersion(ctx)
        try {
            val (code, body) = withContext(Dispatchers.IO) {
                val req = Request.Builder()
                    .url(LATEST_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "iTaleem-Android")
                    .build()
                client.newCall(req).execute().use { res ->
                    res.code to res.body?.string().orEmpty()
                }
            }
            if (code == 404) {
                if (manual) upToDateMessage = "No releases published yet"
                return
            }
            if (code !in 200..299 || body.isBlank()) {
                if (manual) upToDateMessage = "Couldn't check for updates"
                return
            }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            val notes = json.optString("body").trim()
            val htmlUrl = json.optString("html_url").trim()
            val assets = json.optJSONArray("assets")
            var apkUrl = ""
            var apkSize = 0L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name").lowercase()
                    if (name.endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url")
                        apkSize = a.optLong("size", 0L)
                        break
                    }
                }
            }
            if (tag.isNotEmpty() && apkUrl.isNotEmpty() && isNewer(tag, local)) {
                val cleanNotes = notes.lines()
                    .filterNot {
                        val t = it.trim()
                        t.startsWith("**Full Changelog**", ignoreCase = true) ||
                            t.startsWith("Full Changelog:", ignoreCase = true)
                    }
                    .joinToString("\n")
                    .trim()
                val rel = AppRelease(
                    version = tag.removePrefix("v").removePrefix("V"),
                    tag = tag,
                    notes = cleanNotes,
                    apkUrl = apkUrl,
                    apkSize = apkSize,
                    htmlUrl = htmlUrl
                )
                available = rel
                upToDateMessage = null
                val dismissedTag = Prefs.plain.getString(KEY_DISMISSED_TAG, null)
                val dismissedAt = Prefs.plain.getLong(KEY_DISMISSED_AT, 0L)
                val snoozed = dismissedTag == rel.tag && (System.currentTimeMillis() - dismissedAt) < SNOOZE_MS
                if (manual || !snoozed) {
                    showDialog = true
                }
            } else {
                available = null
                if (manual) upToDateMessage = "Up to date · v$local"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (manual) upToDateMessage = "Couldn't check for updates"
        } finally {
            checking = false
        }
    }

    suspend fun downloadAndInstall(ctx: Context, release: AppRelease) {
        if (downloading) return
        downloading = true
        progress = 0f
        error = null
        try {
            val outFile = withContext(Dispatchers.IO) {
                val dir = File(ctx.cacheDir, "dl").apply { mkdirs() }
                val target = File(dir, "italeem-update.apk")
                val req = Request.Builder()
                    .url(release.apkUrl)
                    .header("User-Agent", "iTaleem-Android")
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) throw IllegalStateException("Download failed (HTTP ${res.code})")
                    val body = res.body ?: throw IllegalStateException("Empty download response")
                    val total = body.contentLength().takeIf { it > 0L } ?: release.apkSize
                    var readTotal = 0L
                    val buf = ByteArray(16 * 1024)
                    body.byteStream().use { input ->
                        FileOutputStream(target).use { output ->
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                readTotal += n
                                if (total > 0L) {
                                    val p = (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                    withContext(Dispatchers.Main) { progress = p }
                                }
                            }
                        }
                    }
                }
                target
            }
            downloadedFile = outFile
            installApk(ctx, outFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Download failed. Try again."
        } finally {
            downloading = false
        }
    }

    fun installApk(ctx: Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()) {
            error = "Enable 'Allow from this source' for iTa'leem, then tap Install again."
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            } catch (_: Exception) {
                error = "Allow installing unknown apps for iTa'leem in Settings, then tap Install again."
            }
            return
        }
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        } catch (e: Exception) {
            error = e.message ?: "Couldn't open installer."
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}

@Composable
fun AppUpdateDialog() {
    val rel = AppUpdater.available ?: return
    if (!AppUpdater.showDialog) return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val local = remember { AppUpdater.currentVersion(ctx) }
    val sizeText = AppUpdater.formatSize(rel.apkSize)
    val readyFile = AppUpdater.downloadedFile

    AlertDialog(
        onDismissRequest = { if (!AppUpdater.downloading) AppUpdater.dismiss(rel.tag) },
        containerColor = Theme.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T("Update available", Theme.txt, 17, FontWeight.SemiBold)
                T(
                    buildString {
                        append("v$local \u2192 ${rel.tag}")
                        if (sizeText.isNotEmpty()) append(" \u00B7 $sizeText")
                    },
                    Theme.accent, 12, FontWeight.Medium
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (rel.notes.isNotBlank()) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        T(rel.notes, Theme.muted, 13)
                    }
                } else {
                    T("A new version of iTa'leem is ready to install.", Theme.muted, 13)
                }

                if (AppUpdater.downloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Theme.surface2)) {
                            Box(
                                Modifier
                                    .fillMaxWidth(AppUpdater.progress.coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(Theme.accent)
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            T("Downloading update\u2026", Theme.muted, 12)
                            T("${(AppUpdater.progress * 100).toInt()}%", Theme.accent, 12, FontWeight.SemiBold)
                        }
                    }
                }

                AppUpdater.error?.let {
                    T(it, Tone.red, 12)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !AppUpdater.downloading,
                onClick = {
                    if (readyFile != null && readyFile.exists()) {
                        AppUpdater.installApk(ctx, readyFile)
                    } else {
                        scope.launch { AppUpdater.downloadAndInstall(ctx, rel) }
                    }
                }
            ) {
                T(
                    when {
                        AppUpdater.downloading -> "Downloading\u2026"
                        readyFile != null && readyFile.exists() -> "Install"
                        else -> "Update"
                    },
                    Theme.accent, 15, FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !AppUpdater.downloading,
                onClick = { AppUpdater.dismiss(rel.tag) }
            ) {
                T("Later", Theme.muted, 15)
            }
        }
    )
}
