package com.afiq.italeem

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// MARK: - Sync between the app and the iTa'leem userscript
//
// One JSON file in the root of the user's Google Drive ("iTaleem-sync.json") holds to-dos, CAMS marks, pins and
// files saved to a subject. The app and the website both merge into it: for every item the copy with the newer
// `updated` time wins. Deleted to-dos stay as hidden tombstones so the deletion reaches the other device too.
// All times in the file are milliseconds since 1970 (same format as the iOS app, so both can share the file).

@Serializable
data class SyncTodo(
    val id: String,
    val title: String = "",
    val kind: String = "other",
    val courseId: Int? = null,
    val courseName: String? = null,
    val due: Long = 0,
    val notes: String? = null,
    val created: Long = 0,
    val completedAt: Long? = null,
    val updated: Long = 0,
    val deleted: Boolean? = null
)

@Serializable data class SyncCams(val updated: Long = 0, val groups: List<CamsGroup> = emptyList())
@Serializable data class SyncList(val updated: Long = 0, val list: List<DriveRef> = emptyList())

/** The Study Plan Tracker: the plan read from the PDF, the ticks, the field-elective placement and the student type. */
@Serializable
data class SyncStudy(
    val updated: Long = 0,
    val plan: StudyPlan? = null,
    val taken: List<String> = emptyList(),
    val picks: Map<String, String> = emptyMap(),
    val student: String = "Malaysian",
    val concentration: String? = null
)

@Serializable
data class SyncAttMarks(
    val updated: Long = 0,
    val marks: Map<String, String> = emptyMap()
)

@Serializable
data class SyncDoc(
    val version: Int = 1,
    val todos: List<SyncTodo> = emptyList(),
    val cams: Map<String, SyncCams> = emptyMap(),
    val pins: SyncList? = null,
    val subj: Map<String, SyncList> = emptyMap(),
    val study: SyncStudy? = null,
    val attMarks: SyncAttMarks? = null
)

sealed class SyncState {
    object Idle : SyncState()
    object Syncing : SyncState()
    data class Ok(val at: Long) : SyncState()
    object NeedsSignIn : SyncState()
    data class Failed(val message: String) : SyncState()
}

object DriveSync {
    const val FILE_NAME = "iTaleem-sync.json"
    private const val DIRTY = "sync.dirty"                 // a change on this device not yet in Drive
    private const val OFFLINE_FAIL = "sync.offlineFail"

    var state by mutableStateOf<SyncState>(SyncState.Idle); private set
    /** Goes up each time newer data from Drive was written into the local stores (screens re-read their data) */
    var appliedTick by mutableIntStateOf(0); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var debounce: Job? = null
    private var running = false
    private var again = false
    private var lastRun = 0L
    private var netRegistered = false

    /** Call once after sign-in (RootNav). Syncs now and again whenever the connection comes back. */
    fun configure(ctx: Context) {
        if (!netRegistered) {
            netRegistered = true
            val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            tryOrNull {
                cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        // connection came back: send whatever was changed while offline
                        scope.launch { delay(2000); syncNow(force = true) }
                    }
                })
            }
        }
        syncNow()
    }

    /** Called after every local change: waits a moment so a burst of edits becomes one upload */
    fun localChanged() {
        Prefs.plain.edit().putBoolean(DIRTY, true).apply()
        debounce?.cancel()
        debounce = scope.launch { delay(2500); run() }
    }

    /** `force` skips the "not more than once a minute" check (used by the Sync now button) */
    fun syncNow(force: Boolean = false) {
        if (!force && System.currentTimeMillis() - lastRun < 60_000) return
        scope.launch { run() }
    }

    private suspend fun run() {
        if (!DriveAuth.signedIn) { state = SyncState.NeedsSignIn; return }
        if (running) { again = true; return }
        running = true; state = SyncState.Syncing; lastRun = System.currentTimeMillis()
        try {
            val token = DriveAuth.accessToken()
            val fileId = DriveAPI.findSyncFile(token, FILE_NAME)
            var remote = SyncDoc()
            if (fileId != null) {
                val text = DriveAPI.readText(fileId, token)
                // a file that can't be read is never overwritten
                if (text.isNotBlank()) {
                    remote = try { AppJson.decodeFromString(SyncDoc.serializer(), text) }
                    catch (e: Exception) { throw DriveError("The sync file in Drive couldn't be read, so it was left untouched.") }
                }
            }
            val local = snapshot()
            val (merged, applyLocal, push) = merge(local, remote)
            if (applyLocal) apply(merged)
            if (push || fileId == null) {
                DriveAPI.writeSyncFile(AppJson.encodeToString(SyncDoc.serializer(), merged), fileId, FILE_NAME, token)
            }
            state = SyncState.Ok(System.currentTimeMillis())
            // changes made while offline have now gone through
            val p = Prefs.plain
            if (p.getBoolean(DIRTY, false) && p.getBoolean(OFFLINE_FAIL, false)) {
                Notifier.notify("sync.sent", "Changes synced", "Your changes made offline were sent to Google Drive and the website.")
            }
            p.edit().putBoolean(DIRTY, false).putBoolean(OFFLINE_FAIL, false).apply()
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveError) {
            state = if (e.notSignedIn) SyncState.NeedsSignIn else SyncState.Failed(e.message)
        } catch (e: Exception) {
            if (isOfflineError(e)) {
                if (Prefs.plain.getBoolean(DIRTY, false)) Prefs.plain.edit().putBoolean(OFFLINE_FAIL, true).apply()
                state = SyncState.Failed("Offline \u00B7 will sync when you're back online")
            } else state = SyncState.Failed(e.message ?: "Sync failed.")
        } finally {
            running = false
        }
        if (again) { again = false; localChanged() }
    }

    // MARK: local <-> document

    private fun snapshot(): SyncDoc {
        val todos = TodoStore.allItems().map { t ->
            SyncTodo(
                id = t.id.lowercase(), title = t.title, kind = t.kind, courseId = t.courseId, courseName = t.courseName,
                due = t.due * 1000, notes = t.notes, created = t.created * 1000,
                completedAt = t.completedAt?.let { it * 1000 },
                updated = t.syncMs ?: ((t.updated ?: t.created) * 1000),
                deleted = if (t.deleted == true) true else null
            )
        }
        val cams = HashMap<String, SyncCams>()
        for ((id, groups, at) in CamsStore.all()) cams[id.toString()] = SyncCams(at, groups)
        val subj = HashMap<String, SyncList>()
        for ((cid, list) in DriveLibrary.bySubject) subj[cid] = SyncList(DriveLibrary.subjectUpdated[cid] ?: 1L, list)
        for ((cid, at) in DriveLibrary.subjectUpdated) if (cid !in subj) subj[cid] = SyncList(at, emptyList())
        return SyncDoc(todos = todos, cams = cams, pins = SyncList(DriveLibrary.pinsUpdated, DriveLibrary.pins), subj = subj, study = StudyPlanStore.syncSnapshot(), attMarks = AttMarkStore.syncSnapshot())
    }

    /** Newer copy of every item wins. Returns the merged document, whether this device must change, and whether Drive must change. */
    private fun merge(local: SyncDoc, remote: SyncDoc): Triple<SyncDoc, Boolean, Boolean> {
        var applyLocal = false
        var push = false
        val cutoff = System.currentTimeMillis() - 30L * 86_400_000L

        // to-dos, by id
        val byId = HashMap<String, SyncTodo>()
        for (t in local.todos) byId[t.id.lowercase()] = t
        val rIds = HashSet<String>()
        for (r0 in remote.todos) {
            val r = r0.copy(id = r0.id.lowercase())
            rIds.add(r.id)
            val l = byId[r.id]
            if (l != null) {
                if (r.updated > l.updated) { byId[r.id] = r; applyLocal = true }
                else if (r.updated < l.updated) push = true
            } else { byId[r.id] = r; applyLocal = true }
        }
        if (byId.keys.any { it !in rIds }) push = true
        val todos = byId.values.filter { !(it.deleted == true && it.updated < cutoff) }.sortedBy { it.created }
        if (todos.size != byId.size) { push = true; applyLocal = true }

        // CAMS marks and subject lists: one entry per key
        fun <T> mergeKeyed(l: Map<String, T>, r: Map<String, T>, upd: (T) -> Long): Map<String, T> {
            val out = HashMap<String, T>()
            for (key in l.keys + r.keys) {
                val a = l[key]; val b = r[key]
                when {
                    a != null && b != null -> if (upd(b) > upd(a)) { out[key] = b; applyLocal = true }
                                              else { out[key] = a; if (upd(a) > upd(b)) push = true }
                    a != null -> { out[key] = a; push = true }
                    b != null -> { out[key] = b; applyLocal = true }
                }
            }
            return out
        }
        val cams = mergeKeyed(local.cams, remote.cams) { it.updated }
        val subj = mergeKeyed(local.subj, remote.subj) { it.updated }

        // pins
        val lp = local.pins; val rp = remote.pins
        val pins: SyncList? = when {
            lp != null && rp != null -> if (rp.updated > lp.updated) { applyLocal = true; rp }
                                        else { if (lp.updated > rp.updated) push = true; lp }
            lp != null -> { if (lp.list.isNotEmpty()) push = true; lp }
            rp != null -> { applyLocal = true; rp }
            else -> null
        }
        // study plan: the newer copy wins
        val ls = local.study; val rs = remote.study
        val study: SyncStudy? = when {
            ls != null && rs != null -> if (rs.updated > ls.updated) { applyLocal = true; rs } else { if (ls.updated > rs.updated) push = true; ls }
            ls != null -> { push = true; ls }
            rs != null -> { applyLocal = true; rs }
            else -> null
        }
        // attendance marks: the newer copy wins
        val lm = local.attMarks; val rm = remote.attMarks
        val attMarks: SyncAttMarks? = when {
            lm != null && rm != null -> if (rm.updated > lm.updated) { applyLocal = true; rm } else { if (lm.updated > rm.updated) push = true; lm }
            lm != null -> { push = true; lm }
            rm != null -> { applyLocal = true; rm }
            else -> null
        }
        return Triple(SyncDoc(todos = todos, cams = cams, pins = pins, subj = subj, study = study, attMarks = attMarks), applyLocal, push)
    }

    private fun apply(doc: SyncDoc) {
        val items = doc.todos.map { s ->
            TodoItem(
                id = s.id, title = s.title, kind = s.kind, courseId = s.courseId, courseName = s.courseName,
                due = s.due / 1000, notes = s.notes, created = s.created / 1000,
                completedAt = s.completedAt?.let { it / 1000 },
                updated = s.updated / 1000, syncMs = s.updated, deleted = if (s.deleted == true) true else null
            )
        }
        TodoStore.applySync(items)
        for ((key, c) in doc.cams) key.toIntOrNull()?.let { CamsStore.applySync(it, c.groups, c.updated) }
        DriveLibrary.applySync(doc.pins?.let { it.list to it.updated }, doc.subj.mapValues { it.value.list to it.value.updated })
        doc.study?.let { StudyPlanStore.applySync(it) }
        doc.attMarks?.let { AttMarkStore.applySync(it) }
        appliedTick++
    }
}
