package com.afiq.italeem

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

// MARK: - Quiz info
// Quizzes used to open the website straight away, which never works offline. This screen shows what Moodle's web
// service knows about the quiz (description, open/close time, time limit, your attempts and marks). It is saved by the
// offline download like everything else, so it opens with no internet. Attempting a quiz still needs the website.

private fun stateText(s: String?) = when (s) {
    "inprogress" -> "In progress"
    "overdue" -> "Overdue"
    "finished" -> "Finished"
    "abandoned" -> "Never submitted"
    else -> s ?: ""
}

private fun mark(v: Double?): String =
    if (v == null) "-" else if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(v)

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        T(label, color = Theme.muted, size = 14, modifier = Modifier.width(110.dp))
        T(value, color = Theme.txt, size = 14, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

@Composable
fun QuizScreen(courseId: Int, cmid: Int, name: String, url: String, onBack: () -> Unit, go: Go) {
    val app = LocalApp.current
    val uid = app.site?.userid ?: 0
    var quiz by remember { mutableStateOf<Quiz?>(null) }
    var attempts by remember { mutableStateOf<List<QuizAttempt>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        try {
            val r = MoodleAPI.call<QuizResp>("mod_quiz_get_quizzes_by_courses", mapOf("courseids" to listOf(courseId)))
            val z = r.quizzes.firstOrNull { it.coursemodule == cmid }
            quiz = z
            if (z != null) {
                val a = tryOrNullSaved {
                    MoodleAPI.call<QuizAttemptsResp>("mod_quiz_get_user_attempts",
                        mapOf("quizid" to z.id, "userid" to uid, "status" to "all", "includepreviews" to 0)).attempts
                }
                if (a != null) attempts = a
            }
            error = null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
        loading = false
    }
    SavedFirstEffect(cmid) { load() }

    DetailScaffold(name, onBack) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val q = quiz
            Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (q != null) {
                    q.intro?.takeIf { it.plainText.isNotEmpty() }?.let { HT(it, color = Theme.txt, size = 15) }
                    if ((q.timeopen ?: 0L) > 0) InfoLine("Opens", fmt(q.timeopen))
                    if ((q.timeclose ?: 0L) > 0) InfoLine("Closes", fmt(q.timeclose))
                    if ((q.timelimit ?: 0L) > 0) InfoLine("Time limit", "${(q.timelimit ?: 0L) / 60} min")
                    InfoLine("Attempts allowed", if ((q.attempts ?: 0) > 0) q.attempts.toString() else "Unlimited")
                    q.grade?.let { InfoLine("Maximum grade", mark(it)) }
                } else if (!loading) {
                    T(error ?: "Quiz details aren't available for this quiz.", color = Theme.muted, size = 14)
                }
                if (loading && q == null) Spinner()
            }

            if (attempts.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    T("Your attempts", color = Theme.txt, size = 16, weight = FontWeight.SemiBold)
                    attempts.sortedBy { it.attempt ?: 0 }.forEach { a ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                T("Attempt ${a.attempt ?: ""}", color = Theme.txt, size = 15, weight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f))
                                T(stateText(a.state), color = Theme.accent, size = 13, weight = FontWeight.SemiBold)
                            }
                            T("Started ${fmt(a.timestart)}", color = Theme.muted, size = 12)
                            if ((a.timefinish ?: 0L) > 0) T("Finished ${fmt(a.timefinish)}", color = Theme.muted, size = 12)
                            if (a.state == "finished" && a.sumgrades != null) T("Marks: ${mark(a.sumgrades)}", color = Theme.muted, size = 12)
                        }
                    }
                }
            }

            val online = OfflineNet.onlineState
            AccentButton("Open quiz in website", enabled = online, modifier = Modifier.fillMaxWidth()) {
                go(WebRoute(url.ifEmpty { Site.URL }, name))
            }
            if (!online) T("Attempting or reviewing a quiz needs an internet connection.", color = Theme.muted, size = 12)
        }
    }
}
