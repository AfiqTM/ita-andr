@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

// MARK: - Offline course files
//
// Separate from the "Offline support" data (OfflineCache): real files (PDFs, slides, attachments) are saved in
// their own folder, so turning the data copy off never deletes them, and deleting them never touches the data.
//
//   Download course files (off by default, inside Offline support)
//     - about every 12 hours (WorkManager) every file up to the size limit (10 MB, or 25 / 50 MB) of every
//       course is saved; Wi-Fi only unless "Files on mobile data" is on
//     - a file is downloaded once; it is fetched again only when its last-modified time changes
//     - videos and external links are never included
//     - press and hold a file > Download: saves just that file, whatever its size (works with the switch off too)
//     - Delete downloaded files: removes only these files
//   Opening: the file screen opens the saved copy when there is no internet.

/** Connection state for the file downloads */
object OfflineNet {
    private val cm get() = Prefs.appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    val online: Boolean
        get() {
            val n = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(n) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

    /** Mobile data, a hotspot or a data-saver connection */
    val metered: Boolean get() = cm.isActiveNetworkMetered

    /** Same as [online] but observable, so the pill can switch between "Offline" and "slow" */
    var onlineState by mutableStateOf(true)
        private set

    private var started = false

    /** Call once from App.onCreate. A drop-out counts against the connection quality (OfflineQuality). */
    fun start() {
        if (started) return
        started = true
        onlineState = online
        tryOrNull {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) { onlineState = true }
                override fun onLost(network: android.net.Network) {
                    onlineState = false
                    OfflineQuality.recordFailure()   // dropping out repeatedly = unstable
                }
            })
        }
    }
}

object OfflineFileSettings {
    /** Automatic downloading of course files (default off) */
    var enabled: Boolean
        get() = Prefs.plain.getBoolean("offline.files.enabled", false)
        set(v) { Prefs.plain.edit().putBoolean("offline.files.enabled", v).apply() }

    /** May files use mobile data? (default off = Wi-Fi only) */
    var mobile: Boolean
        get() = Prefs.plain.getBoolean("offline.files.mobileData", false)
        set(v) { Prefs.plain.edit().putBoolean("offline.files.mobileData", v).apply() }

    /** Largest file saved automatically, in MB (default 10) */
    var limitMB: Int
        get() = Prefs.plain.getInt("offline.files.limitMB", 10).let { if (it > 0) it else 10 }
        set(v) { Prefs.plain.edit().putInt("offline.files.limitMB", v).apply() }

    /** Online, and on an unmetered connection unless files may use mobile data */
    val canDownload: Boolean get() = OfflineNet.online && (mobile || !OfflineNet.metered)
}

@Serializable
data class OfflineFileEntry(
    val key: String,        // the file's address without the login token
    val name: String,
    val rel: String,        // <folder>/<file name>, inside the OfflineFiles folder
    val modified: Long,     // the site's last-modified time when it was saved
    val size: Long,
    val manual: Boolean,    // saved by press-and-hold (kept even when over the limit)
    val saved: Long
)

@Serializable
private data class OfflineFileManifest(
    val entries: List<OfflineFileEntry> = emptyList(),
    val excluded: List<String> = emptyList()   // files the user removed by hand: not downloaded again automatically
)

object OfflineFileStore {
    var revision by mutableIntStateOf(0)
        private set
    var busy by mutableStateOf<Set<String>>(emptySet())
        private set
    var failed by mutableStateOf<Set<String>>(emptySet())
        private set
    var autoRunning by mutableIntStateOf(0)
        private set

    private val lock = Any()
    private val entries = mutableMapOf<String, OfflineFileEntry>()
    private val excluded = mutableSetOf<String>()
    private val inflight = mutableSetOf<String>()
    private var loaded = false

    private val root: File get() = File(Prefs.appContext.filesDir, "OfflineFiles").apply { mkdirs() }

    private fun ensure() {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            tryOrNull {
                val f = File(root, "manifest.json")
                if (f.exists()) {
                    val m = AppJson.decodeFromString(OfflineFileManifest.serializer(), f.readText())
                    m.entries.forEach { entries[it.key] = it }
                    excluded.addAll(m.excluded)
                }
            }
        }
    }

    // MARK: keys

    /** The same file gives the same key with or without the token and the /webservice prefix */
    fun key(url: String): String {
        val u = Uri.parse(url)
        val b = u.buildUpon().clearQuery()
        for (n in u.queryParameterNames) if (n != "token") for (v in u.getQueryParameters(n)) b.appendQueryParameter(n, v)
        return b.build().toString().replace("/webservice/pluginfile.php", "/pluginfile.php")
    }

    fun keyOf(f: ModContent): String? = f.fileurl?.let { key(it) }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

    private fun safeName(s: String): String {
        val n = s.replace("/", "_").replace(":", "_").replace("\\", "_").trim()
        return n.ifEmpty { "file" }
    }

    // MARK: lookups (any thread)

    fun entry(key: String): OfflineFileEntry? { ensure(); synchronized(lock) { return entries[key] } }
    fun isExcluded(key: String): Boolean { ensure(); synchronized(lock) { return key in excluded } }
    fun localFile(e: OfflineFileEntry): File? = File(root, e.rel).takeIf { it.exists() }
    fun isDownloaded(key: String): Boolean = entry(key)?.let { localFile(it) != null } ?: false
    val count: Int get() { ensure(); synchronized(lock) { return entries.size } }
    fun sizeText(ctx: Context): String {
        ensure()
        val b = synchronized(lock) { entries.values.sumOf { it.size } }
        return Formatter.formatShortFileSize(ctx, b)
    }

    /** The saved copy to open: always when there is no internet (the file screen asks with the file's address) */
    fun localCopy(url: String): File? = entry(key(url))?.let { localFile(it) }

    // MARK: changes

    private fun persist() {   // call with the lock held
        tryOrNull {
            File(root, "manifest.json").writeText(
                AppJson.encodeToString(OfflineFileManifest.serializer(), OfflineFileManifest(entries.values.toList(), excluded.toList())))
        }
    }

    private fun bump() { revision++ }
    private fun setBusy(k: String, on: Boolean) { busy = if (on) busy + k else busy - k }
    private fun setFailed(k: String, on: Boolean) { failed = if (on) failed + k else failed - k }
    fun autoBegin() { autoRunning++ }
    fun autoEnd() { autoRunning = maxOf(0, autoRunning - 1); revision++ }

    private fun claim(k: String, manual: Boolean): Boolean {
        ensure()
        synchronized(lock) {
            if (k in inflight) return false
            inflight.add(k)
            if (manual && excluded.remove(k)) persist()
            return true
        }
    }

    private fun release(k: String) {
        synchronized(lock) { inflight.remove(k) }
        setBusy(k, false)
    }

    private fun commit(e: OfflineFileEntry) { synchronized(lock) { entries[e.key] = e; persist() } }

    /** byUser: remembered, so the automatic download doesn't fetch it again */
    fun remove(key: String, byUser: Boolean) {
        ensure()
        val e = synchronized(lock) {
            val x = entries.remove(key)
            if (byUser) excluded.add(key)
            persist()
            x
        }
        if (e != null) tryOrNull { File(root, e.rel).parentFile?.deleteRecursively() }
        bump()
    }

    /** Deletes every downloaded file (and only those) */
    fun clearAll() {
        ensure()
        synchronized(lock) { entries.clear(); excluded.clear(); persist() }
        tryOrNull { root.listFiles()?.filter { it.name != "manifest.json" }?.forEach { it.deleteRecursively() } }
        bump()
    }

    // MARK: download

    suspend fun downloadManually(f: ModContent) { download(f, manual = true) }

    suspend fun download(file: ModContent, manual: Boolean): Boolean {
        val s = file.fileurl ?: return false
        val k = key(s)
        if (!claim(k, manual)) return false
        setBusy(k, true)
        setFailed(k, false)
        var ok = false
        try {
            ok = withContext(Dispatchers.IO) { fetch(file, s, k, manual) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // network trouble: shown as the failed icon
        } finally {
            release(k)
        }
        setFailed(k, !ok)
        bump()
        return ok
    }

    private fun fetch(file: ModContent, s: String, k: String, manual: Boolean): Boolean {
        val req = Request.Builder().url(MoodleAPI.fileURL(s)).build()
        val tmp = File(Prefs.appContext.cacheDir, "ofl-" + UUID.randomUUID())
        try {
            return MoodleAPI.client.newCall(req).execute().use { r ->
                if (r.code != 200) return@use false
                val body = r.body ?: return@use false
                body.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                val size = tmp.length()
                val name = safeName(file.filename ?: Uri.parse(s).lastPathSegment ?: "file")
                // Moodle answers a bad token / missing file with a small JSON error instead of the file
                val looksLikeError = (r.header("Content-Type") ?: "").lowercase().contains("json") &&
                    size < 8192 && !name.lowercase().endsWith(".json")
                if (size <= 0 || looksLikeError) return@use false
                val folder = hash(k)
                val dir = File(root, folder)
                dir.deleteRecursively(); dir.mkdirs()
                tmp.copyTo(File(dir, name), overwrite = true)
                commit(OfflineFileEntry(k, name, "$folder/$name", file.timemodified ?: 0L, size, manual,
                    System.currentTimeMillis() / 1000))
                true
            }
        } finally {
            tmp.delete()
        }
    }

    // MARK: automatic download

    private val videoExt = setOf("mp4", "mov", "m4v", "avi", "mkv", "webm", "wmv", "flv", "mpg", "mpeg", "3gp")

    /** Real files of a course: resources, folders and files attached to pages. No videos, no links. */
    fun candidates(secs: List<CourseSection>): List<ModContent> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<ModContent>()
        for (m in secs.flatMap { it.modules }) {
            if (m.uservisible == false || m.modname !in listOf("resource", "folder", "page")) continue
            for (c in m.contents ?: emptyList()) {
                if ((c.type ?: "file") != "file") continue
                val f = c.fileurl ?: continue
                if (!f.contains("pluginfile.php")) continue
                val name = (c.filename ?: "").lowercase()
                if (m.modname == "page" && name == "index.html") continue   // the page text itself
                if ((c.mimetype ?: "").lowercase().startsWith("video/")) continue
                if (name.substringAfterLast('.', "") in videoExt) continue
                if (!seen.add(key(f))) continue
                out.add(c)
            }
        }
        return out
    }

    /** One course: downloads what is new or changed and within the size limit. */
    suspend fun syncCourse(secs: List<CourseSection>) {
        if (!OfflineCache.enabled || !OfflineFileSettings.enabled) return
        val limit = OfflineFileSettings.limitMB * 1_048_576L
        autoBegin()
        try {
            for (f in candidates(secs)) {
                if (!OfflineFileSettings.enabled || !OfflineFileSettings.canDownload) break
                val k = keyOf(f) ?: continue
                val mod = f.timemodified ?: 0L
                val size = f.filesize ?: 0L
                val e = entry(k)
                if (e != null) {
                    if (e.modified == mod && localFile(e) != null) continue                 // already have this version
                    if (!e.manual && !(size > 0 && size <= limit)) { remove(k, byUser = false); continue }
                } else {
                    if (isExcluded(k)) continue                                             // removed by hand
                    if (!(size > 0 && size <= limit)) continue
                }
                download(f, manual = e?.manual ?: false)
            }
        } finally { autoEnd() }
    }

    @Volatile private var syncingAll = false

    /** Every course's files, right now (switch turned on, mobile data allowed, limit raised, or the 12-hour job) */
    suspend fun syncAll() {
        if (!OfflineCache.enabled || !OfflineFileSettings.enabled || !OfflineFileSettings.canDownload || syncingAll) return
        if (MoodleAPI.token.isEmpty()) return
        syncingAll = true
        try {
            val ids = sortedSetOf<Int>()
            for (cls in listOf("inprogress", "past")) {
                val r = tryOrNull {
                    MoodleAPI.call<CourseList>("core_course_get_enrolled_courses_by_timeline_classification",
                        mapOf("classification" to cls, "limit" to 0, "offset" to 0, "sort" to "fullname"))
                }
                if (r != null) ids.addAll(r.courses.map { it.id })
            }
            for (id in ids) {
                val secs = tryOrNull { MoodleAPI.call<List<CourseSection>>("core_course_get_contents", mapOf("courseid" to id)) }
                    ?: continue
                syncCourse(secs)
            }
        } finally { syncingAll = false }
    }

    // MARK: WorkManager

    const val WORK = "offline-files-sync"

    /** The ~12-hour download: on Wi-Fi, or on any connection when files may use mobile data */
    fun scheduleWork(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!OfflineFileSettings.enabled || !OfflineCache.enabled) { wm.cancelUniqueWork(WORK); return }
        val net = if (OfflineFileSettings.mobile) NetworkType.CONNECTED else NetworkType.UNMETERED
        val req = PeriodicWorkRequestBuilder<FileSyncWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}

class FileSyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        OfflineFileStore.syncAll()
        return Result.success()
    }
}

// MARK: - Press and hold a file: Download / Remove download

@Composable
fun FileDownloadMenu(file: ModContent?, expanded: Boolean, onDismiss: () -> Unit) {
    val f = file ?: return
    val k = OfflineFileStore.keyOf(f) ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rev = OfflineFileStore.revision   // re-read after every change
    DropdownMenu(expanded, onDismiss, modifier = Modifier.background(Theme.surface2)) {
        if (rev >= 0 && OfflineFileStore.isDownloaded(k)) {
            DropdownMenuItem(
                text = { Text("Remove download", color = Tone.red) },
                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Tone.red) },
                onClick = { onDismiss(); OfflineFileStore.remove(k, byUser = true) }
            )
        } else {
            val size = f.filesize?.takeIf { it > 0 }?.let { " (" + Formatter.formatShortFileSize(ctx, it) + ")" } ?: ""
            DropdownMenuItem(
                text = { Text("Download$size", color = Theme.txt) },
                leadingIcon = { Icon(Icons.Filled.Download, null, tint = Theme.accent) },
                enabled = k !in OfflineFileStore.busy && OfflineNet.online,
                onClick = { onDismiss(); scope.launch { OfflineFileStore.downloadManually(f) } }
            )
        }
    }
}

/** Small icon at the end of a file row: spinner while downloading, arrow when saved on the phone */
@Composable
fun FileStateIcon(file: ModContent?) {
    val f = file ?: return
    val k = OfflineFileStore.keyOf(f) ?: return
    val rev = OfflineFileStore.revision
    when {
        k in OfflineFileStore.busy -> CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        rev >= 0 && OfflineFileStore.isDownloaded(k) -> Icon(Icons.Filled.DownloadForOffline, "Saved on this phone", tint = Theme.accent, modifier = Modifier.size(18.dp))
        k in OfflineFileStore.failed -> Icon(Icons.Filled.ErrorOutline, "Download failed", tint = Theme.muted, modifier = Modifier.size(18.dp))
    }
}

// MARK: - Settings (inside the Offline support card on the Others tab)

@Composable
fun OfflineFilesSection(offlineOn: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var filesOn by remember { mutableStateOf(OfflineFileSettings.enabled) }
    var mobile by remember { mutableStateOf(OfflineFileSettings.mobile) }
    var limit by remember { mutableStateOf(OfflineFileSettings.limitMB) }
    var confirmDelete by remember { mutableStateOf(false) }
    val rev = OfflineFileStore.revision
    val count = if (rev >= 0) OfflineFileStore.count else 0
    val sizeText = if (rev >= 0) OfflineFileStore.sizeText(ctx) else ""

    fun start() { OfflineFileStore.scheduleWork(ctx); scope.launch { OfflineFileStore.syncAll() } }

    if (offlineOn) {
        SwitchRow(Icons.Filled.FileCopy, "Download course files",
            if (!filesOn) "Off \u00B7 PDFs and attachments aren't saved"
            else if (OfflineFileStore.autoRunning > 0) "Downloading\u2026"
            else "PDFs and attachments up to $limit MB \u00B7 $sizeText",
            filesOn) { filesOn = it; OfflineFileSettings.enabled = it; if (it) start() else OfflineFileStore.scheduleWork(ctx) }
        if (filesOn) {
            SwitchRow(Icons.Filled.Wifi, "Files on mobile data",
                if (mobile) "Files also download on mobile data" else "Off \u00B7 files wait for Wi-Fi", mobile) {
                mobile = it; OfflineFileSettings.mobile = it; if (filesOn) start()
            }
            Row(Modifier.fillMaxWidth().bottomLine().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(Icons.Filled.VerticalAlignBottom, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    T("Size limit per file", Theme.txt, 15, FontWeight.SemiBold)
                    T("Bigger files are skipped. Press and hold a file to download it anyway.", Theme.muted, 12)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (mb in listOf(10, 25, 50)) {
                            val on = limit == mb
                            T("$mb MB", if (on) Theme.onAccent else Theme.txt, 13, FontWeight.SemiBold,
                                Modifier.clip(CircleShape).background(if (on) Theme.accent else Theme.surface2)
                                    .clickable { limit = mb; OfflineFileSettings.limitMB = mb; start() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        }
    }
    if (filesOn || count > 0) {
        Row(Modifier.fillMaxWidth().then(if (count > 0) Modifier.clickable { confirmDelete = true } else Modifier)
            .bottomLine().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Filled.Delete, null, tint = Tone.red, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                T("Delete downloaded files", Theme.txt, 15, FontWeight.SemiBold)
                T(if (count > 0) "$count file${if (count == 1) "" else "s"} \u00B7 $sizeText \u00B7 offline data is kept"
                  else "No files downloaded", Theme.muted, 12)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Theme.surface2,
            title = { T("Delete downloaded files?", Theme.txt, 17, FontWeight.SemiBold) },
            text = {
                T(if (filesOn) "Only downloaded PDFs and attachments are removed; your offline data stays. Files within the size limit download again at the next update unless you switch off Download course files."
                  else "Only downloaded PDFs and attachments are removed; your offline data stays.", Theme.muted, 14)
            },
            confirmButton = { TextButton({ confirmDelete = false; OfflineFileStore.clearAll() }) { Text("Delete files", color = Tone.red) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel", color = Theme.accent) } }
        )
    }
}

@Composable
fun SwitchRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String,
                      checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().bottomLine().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            T(title, Theme.txt, 15, FontWeight.SemiBold)
            T(subtitle, Theme.muted, 12, maxLines = 2)
        }
        Switch(checked, onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent, checkedThumbColor = Theme.onAccent,
                uncheckedTrackColor = Theme.surface2, uncheckedThumbColor = Theme.muted))
    }
}
