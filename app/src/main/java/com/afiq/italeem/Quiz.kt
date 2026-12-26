package com.afiq.italeem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// MARK: - Native Quiz models

@Serializable
private data class QuizStartAttemptResp(
    val attempt: QuizAttempt? = null
)

@Serializable
private data class QuizAttemptDataResp(
    val attempt: QuizAttempt? = null,
    val nextpage: Int? = null,
    val questions: List<QuizQuestionRaw> = emptyList()
)

@Serializable
private data class QuizReviewResp(
    val grade: String? = null,
    val attempt: QuizAttempt? = null,
    val questions: List<QuizQuestionRaw> = emptyList()
)

@Serializable
private data class QuizSummaryResp(
    val questions: List<QuizSummaryQuestion> = emptyList()
)

@Serializable
private data class QuizSummaryQuestion(
    val slot: Int = 0,
    val page: Int = 0,
    val status: String? = null,
    val state: String? = null
)

@Serializable
private data class QuizQuestionRaw(
    val slot: Int = 0,
    val type: String? = null,
    val page: Int = 0,
    val html: String? = null,
    val sequencecheck: Int? = null,
    val status: String? = null,
    val mark: String? = null,
    val maxmark: Double? = null
)

@Serializable
private data class QuizProcessResp(
    val state: String? = null
)

@Serializable
private data class QuizAccessInfoResp(
    val canattempt: Boolean? = null,
    val preventaccessreasons: List<String> = emptyList(),
    val accessrules: List<String> = emptyList()
)

private data class ParsedChoice(
    val name: String,
    val value: String,
    val label: String,
    val isCheckbox: Boolean,
    val checked: Boolean
)

private data class ParsedMatchingOption(val value: String, val label: String)

private data class ParsedMatchingRow(
    val name: String,
    val prompt: String,
    val options: List<ParsedMatchingOption>,
    val selectedValue: String
)

private data class ParsedReviewChoice(
    val label: String,
    val selected: Boolean,
    val isCorrect: Boolean,
    val isIncorrect: Boolean
)

private data class ParsedReviewQuestion(
    val promptHtml: String,
    val choices: List<ParsedReviewChoice>,
    val rightAnswer: String,
    val feedback: String
)

private fun parseReviewQuestionHtml(raw: String): ParsedReviewQuestion {
    val qtextRe = Regex("""<div[^>]*class="[^"]*qtext[^"]*"[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
    val prompt = qtextRe.find(raw)?.groupValues?.get(1) ?: raw

    val choices = mutableListOf<ParsedReviewChoice>()
    val divAnswerRe = Regex("""<div[^>]*class="[^"]*\br[01]\b([^"]*)"[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
    for (m in divAnswerRe.findAll(raw)) {
        val cls = m.groupValues[1].lowercase()
        val inner = m.groupValues[2]
        if (!inner.contains("<input", ignoreCase = true) && !inner.contains("<label", ignoreCase = true)) continue
        val label = inner.replace(Regex("""<input[^>]*>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<i[^>]*>[\s\S]*?</i>""", RegexOption.IGNORE_CASE), "")
            .plainText.trim()
        if (label.isEmpty()) continue
        val selected = inner.contains("checked", ignoreCase = true)
        val isCorrect = cls.contains("correct") && !cls.contains("incorrect")
        val isIncorrect = cls.contains("incorrect")
        choices.add(ParsedReviewChoice(label, selected, isCorrect, isIncorrect))
    }

    fun extractBlock(cls: String): String {
        val re = Regex("""<div[^>]*class="[^"]*$cls[^"]*"[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
        return re.find(raw)?.groupValues?.get(1)?.plainText?.trim().orEmpty()
    }
    val right = extractBlock("rightanswer")
    val fb = listOf(extractBlock("specificfeedback"), extractBlock("generalfeedback"))
        .filter { it.isNotBlank() }
        .joinToString("\n\n")

    return ParsedReviewQuestion(prompt, choices, right, fb)
}

private data class ParsedQuestion(
    val slot: Int,
    val sequenceCheckName: String?,
    val sequenceCheckValue: String?,
    val promptHtml: String,
    val choices: List<ParsedChoice>,
    val matchingRows: List<ParsedMatchingRow>,
    val gapSlots: List<ParsedMatchingRow>,
    val textFieldName: String?,
    val textFieldValue: String,
    val unitSelectName: String?,
    val unitOptions: List<ParsedMatchingOption>,
    val unitSelected: String
)

private fun parseQuizQuestionHtml(q: QuizQuestionRaw): ParsedQuestion {
    val html = q.html.orEmpty()
    // Extract sequencecheck hidden input
    val seqRe = Regex("""<input[^>]*name="([^"]*sequencecheck)"[^>]*value="([^"]*)"[^>]*/?>""", RegexOption.IGNORE_CASE)
    val seqMatch = seqRe.find(html)
    val seqName = seqMatch?.groupValues?.get(1)
    val seqVal = seqMatch?.groupValues?.get(2)

    // Extract prompt text (qtext div)
    val qtextRe = Regex("""<div[^>]*class="[^"]*qtext[^"]*"[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
    val prompt = qtextRe.find(html)?.groupValues?.get(1) ?: html

    // Extract radio / checkbox choices
    val choices = mutableListOf<ParsedChoice>()
    val inputRe = Regex("""<input\b[^>]*type="(radio|checkbox)"[^>]*>""", RegexOption.IGNORE_CASE)
    val nameRe = Regex("""name="([^"]+)"""", RegexOption.IGNORE_CASE)
    val valRe = Regex("""value="([^"]*)"""", RegexOption.IGNORE_CASE)
    val idRe = Regex("""id="([^"]+)"""", RegexOption.IGNORE_CASE)
    for (m in inputRe.findAll(html)) {
        val tag = m.value
        val type = m.groupValues[1].lowercase()
        val name = nameRe.find(tag)?.groupValues?.get(1) ?: continue
        val value = valRe.find(tag)?.groupValues?.get(1) ?: continue
        val id = idRe.find(tag)?.groupValues?.get(1)
        val checked = tag.contains("checked", ignoreCase = true)
        if (value == "-1") continue // Moodle "clear my choice" hidden radio
        val label = if (id != null) {
            val lRe = Regex("""<label[^>]*for="${Regex.escape(id)}"[^>]*>([\s\S]*?)</label>""", RegexOption.IGNORE_CASE)
            lRe.find(html)?.groupValues?.get(1)?.plainText?.trim().orEmpty()
        } else {
            val after = html.substring(m.range.last + 1, minOf(html.length, m.range.last + 240))
            after.substringBefore("</label>").substringBefore("</div>").plainText.trim()
        }
        choices.add(ParsedChoice(name, value, label.ifEmpty { "Option ${choices.size + 1}" }, type == "checkbox", checked))
    }

    // Extract matching <select> rows
    val matchingRows = mutableListOf<ParsedMatchingRow>()
    val selectRe = Regex("""<tr[^>]*>([\s\S]*?<select[^>]*name="([^"]+)"[^>]*>([\s\S]*?)</select>[\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    val optRe = Regex("""<option[^>]*value="([^"]*)"([^>]*)>([\s\S]*?)</option>""", RegexOption.IGNORE_CASE)
    val tdTextRe = Regex("""<td[^>]*class="[^"]*text[^"]*"[^>]*>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    for (sm in selectRe.findAll(html)) {
        val rowHtml = sm.groupValues[1]
        val selectName = sm.groupValues[2]
        val innerOpts = sm.groupValues[3]
        val opts = mutableListOf<ParsedMatchingOption>()
        var selected = "0"
        for (om in optRe.findAll(innerOpts)) {
            val ov = om.groupValues[1]
            val attrs = om.groupValues[2]
            val ol = om.groupValues[3].plainText.trim()
            if (attrs.contains("selected", ignoreCase = true)) selected = ov
            opts.add(ParsedMatchingOption(ov, ol.ifEmpty { "Choose\u2026" }))
        }
        val rowPrompt = tdTextRe.find(rowHtml)?.groupValues?.get(1)?.plainText?.trim()
            ?: rowHtml.substringBefore("<select").plainText.trim()
        if (opts.isNotEmpty()) {
            matchingRows.add(ParsedMatchingRow(selectName, rowPrompt.ifEmpty { "Match item" }, opts, selected))
        }
    }

    // Extract gapselect (<select name="...p1">) or ddwtos (placeinput hidden inputs + draghome chips)
    val gapSlots = mutableListOf<ParsedMatchingRow>()
    val usedNames = matchingRows.map { it.name }.toSet()
    val genericSelectRe = Regex("""<select[^>]*name="([^"]+)"[^>]*>([\s\S]*?)</select>""", RegexOption.IGNORE_CASE)
    var unitSelectName: String? = null
    var unitOptions: List<ParsedMatchingOption> = emptyList()
    var unitSelected = ""

    for (sm in genericSelectRe.findAll(html)) {
        val selectName = sm.groupValues[1]
        if (selectName in usedNames) continue
        val innerOpts = sm.groupValues[2]
        val opts = mutableListOf<ParsedMatchingOption>()
        var sel = ""
        for (om in optRe.findAll(innerOpts)) {
            val ov = om.groupValues[1]
            val attrs = om.groupValues[2]
            val ol = om.groupValues[3].plainText.trim()
            if (attrs.contains("selected", ignoreCase = true)) sel = ov
            opts.add(ParsedMatchingOption(ov, ol.ifEmpty { "Choose\u2026" }))
        }
        if (selectName.endsWith("unit", ignoreCase = true)) {
            unitSelectName = selectName
            unitOptions = opts
            unitSelected = sel.ifEmpty { opts.firstOrNull()?.value.orEmpty() }
        } else if (opts.isNotEmpty() && Regex("""_p\d+$""").containsMatchIn(selectName)) {
            gapSlots.add(ParsedMatchingRow(selectName, "Blank ${gapSlots.size + 1}", opts, sel.ifEmpty { "0" }))
        }
    }

    // Parse Moodle drag-and-drop onto text (ddwtos) if no select gaps were found
    if (gapSlots.isEmpty()) {
        val placeRe = Regex("""<input[^>]*class="[^"]*placeinput[^"]*"[^>]*name="([^"]+)"[^>]*value="([^"]*)"[^>]*/?>""", RegexOption.IGNORE_CASE)
        val dragRe = Regex("""<span[^>]*class="[^"]*draghome[^"]*choice(\d+)[^"]*"[^>]*>([\s\S]*?)</span>""", RegexOption.IGNORE_CASE)
        val dragOpts = mutableListOf(ParsedMatchingOption("0", "Choose\u2026"))
        for (dm in dragRe.findAll(html)) {
            val idVal = dm.groupValues[1]
            val label = dm.groupValues[2].plainText.trim()
            if (label.isNotEmpty() && dragOpts.none { it.value == idVal }) {
                dragOpts.add(ParsedMatchingOption(idVal, label))
            }
        }
        if (dragOpts.size > 1) {
            for (pm in placeRe.findAll(html)) {
                gapSlots.add(ParsedMatchingRow(pm.groupValues[1], "Blank ${gapSlots.size + 1}", dragOpts, pm.groupValues[2].ifEmpty { "0" }))
            }
        }
    }

    // Extract text input / textarea if no choices, matching rows, or gap slots
    var textName: String? = null
    var textVal = ""
    if (choices.isEmpty() && matchingRows.isEmpty() && gapSlots.isEmpty()) {
        val tRe = Regex("""<input[^>]*type="text"[^>]*name="([^"]*answer)"[^>]*value="([^"]*)"[^>]*/?>""", RegexOption.IGNORE_CASE)
        val tm = tRe.find(html)
        if (tm != null) {
            textName = tm.groupValues[1]
            textVal = tm.groupValues[2].decodedEntities
        } else {
            val taRe = Regex("""<textarea[^>]*name="([^"]*answer)"[^>]*>([\s\S]*?)</textarea>""", RegexOption.IGNORE_CASE)
            val tam = taRe.find(html)
            if (tam != null) {
                textName = tam.groupValues[1]
                textVal = tam.groupValues[2].decodedEntities
            }
        }
    }

    return ParsedQuestion(
        slot = q.slot,
        sequenceCheckName = seqName,
        sequenceCheckValue = seqVal ?: q.sequencecheck?.toString(),
        promptHtml = prompt,
        choices = choices,
        matchingRows = matchingRows,
        gapSlots = gapSlots,
        textFieldName = textName,
        textFieldValue = textVal,
        unitSelectName = unitSelectName,
        unitOptions = unitOptions,
        unitSelected = unitSelected
    )
}

private fun stateText(s: String?) = when (s) {
    "inprogress" -> "In progress"
    "overdue" -> "Overdue"
    "finished" -> "Finished"
    "abandoned" -> "Never submitted"
    else -> s.orEmpty()
}

private fun mark(v: Double?): String =
    if (v == null) "-" else if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(v)

private fun formatCountdown(sec: Long): String {
    val s = maxOf(0L, sec)
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%02d:%02d".format(m, r)
}

private sealed class QuizViewMode {
    data object Landing : QuizViewMode()
    data class Attempt(val attemptId: Int) : QuizViewMode()
    data class Review(val attemptId: Int) : QuizViewMode()
}

// MARK: - Quiz Screen (Landing + Native In-App Answering + Timer + Preflight + Matching + Review)

@Composable
fun QuizScreen(courseId: Int, cmid: Int, name: String, url: String, onBack: () -> Unit, go: Go) {
    val app = LocalApp.current
    val uid = app.site?.userid ?: 0
    val scope = rememberCoroutineScope()

    val cached = remember(cmid) { ActivityCache.quizSnapshot(cmid) }
    var quiz by remember { mutableStateOf<Quiz?>(cached?.quiz ?: ActivityCache.warmedQuiz(cmid)) }
    var attempts by remember { mutableStateOf<List<QuizAttempt>>(cached?.attempts ?: emptyList()) }
    var accessInfo by remember { mutableStateOf<QuizAccessInfoResp?>(null) }
    var loading by remember { mutableStateOf(cached == null) }
    var error by remember { mutableStateOf<String?>(null) }

    // View mode
    var mode by remember { mutableStateOf<QuizViewMode>(QuizViewMode.Landing) }

    // Active in-app attempt state
    var activeAttemptStart by remember { mutableStateOf(0L) }
    var currentPage by remember { mutableIntStateOf(0) }
    var nextPage by remember { mutableStateOf<Int?>(null) }
    var questions by remember { mutableStateOf<List<ParsedQuestion>>(emptyList()) }
    val selectedRadios = remember { mutableStateMapOf<String, String>() }
    val selectedChecks = remember { mutableStateMapOf<String, Boolean>() }
    val selectedMatching = remember { mutableStateMapOf<String, String>() }
    val textAnswers = remember { mutableStateMapOf<String, String>() }
    var busy by remember { mutableStateOf(false) }

    // Password preflight
    var password by remember { mutableStateOf("") }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var pendingContinueAttempt by remember { mutableStateOf<QuizAttempt?>(null) }

    // Countdown timer
    var remainingSec by remember { mutableStateOf<Long?>(null) }

    // Review state
    var reviewData by remember { mutableStateOf<QuizReviewResp?>(null) }
    var reviewLoading by remember { mutableStateOf(false) }

    // Question navigator grid state
    var showNavGrid by remember { mutableStateOf(false) }
    var navQuestions by remember { mutableStateOf<List<QuizSummaryQuestion>>(emptyList()) }
    var navLoading by remember { mutableStateOf(false) }

    fun preflightArgs(pw: String): Map<String, String> =
        if (pw.isNotBlank()) mapOf("preflightdata[0][name]" to "quizpassword", "preflightdata[0][value]" to pw)
        else emptyMap()

    val requiresPassword = remember(accessInfo) {
        accessInfo?.accessrules?.any { it.contains("password", ignoreCase = true) } == true
    }

    suspend fun load() {
        try {
            val r = MoodleAPI.call<QuizResp>("mod_quiz_get_quizzes_by_courses", mapOf("courseids" to listOf(courseId)))
            val z = r.quizzes.firstOrNull { it.coursemodule == cmid }
            quiz = z
            if (z != null) {
                val a = tryOrNullSaved {
                    MoodleAPI.call<QuizAttemptsResp>(
                        "mod_quiz_get_user_attempts",
                        mapOf("quizid" to z.id, "userid" to uid, "status" to "all", "includepreviews" to 0)
                    ).attempts
                }
                if (a != null) attempts = a
                ActivityCache.storeQuiz(cmid, z, attempts)
                accessInfo = tryOrNullSaved {
                    MoodleAPI.call<QuizAccessInfoResp>("mod_quiz_get_quiz_access_information", mapOf("quizid" to z.id))
                }
            }
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        }
        loading = false
    }

    suspend fun loadAttemptPage(attemptId: Int, page: Int, pw: String = password) {
        busy = true; error = null
        try {
            val args = mutableMapOf<String, Any?>("attemptid" to attemptId, "page" to page)
            args.putAll(preflightArgs(pw))
            val resp = MoodleAPI.call<QuizAttemptDataResp>("mod_quiz_get_attempt_data", args)
            resp.attempt?.timestart?.let { if (it > 0) activeAttemptStart = it }
            currentPage = page
            nextPage = resp.nextpage?.takeIf { it >= 0 }
            val parsed = resp.questions.map { parseQuizQuestionHtml(it) }
            questions = parsed
            parsed.forEach { pq ->
                pq.choices.forEach { ch ->
                    if (ch.isCheckbox) {
                        if (ch.name !in selectedChecks) selectedChecks[ch.name] = ch.checked
                    } else if (ch.checked && ch.name !in selectedRadios) {
                        selectedRadios[ch.name] = ch.value
                    }
                }
                pq.matchingRows.forEach { mr ->
                    if (mr.name !in selectedMatching) selectedMatching[mr.name] = mr.selectedValue
                }
                pq.gapSlots.forEach { gs ->
                    if (gs.name !in selectedMatching) selectedMatching[gs.name] = gs.selectedValue
                }
                pq.unitSelectName?.let { un ->
                    if (un !in selectedMatching) selectedMatching[un] = pq.unitSelected
                }
                pq.textFieldName?.let { tn ->
                    if (tn !in textAnswers) textAnswers[tn] = pq.textFieldValue
                }
            }
            mode = QuizViewMode.Attempt(attemptId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load quiz questions."
        }
        busy = false
    }

    suspend fun openReview(attemptId: Int) {
        mode = QuizViewMode.Review(attemptId)
        reviewLoading = true; reviewData = null; error = null
        try {
            reviewData = MoodleAPI.call<QuizReviewResp>(
                "mod_quiz_get_attempt_review",
                mapOf("attemptid" to attemptId)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load attempt review."
        }
        reviewLoading = false
    }

    suspend fun saveCurrentPage(attemptId: Int, finish: Boolean, pw: String = password) {
        busy = true; error = null
        try {
            val data = mutableListOf<Map<String, String>>()
            questions.forEach { pq ->
                pq.sequenceCheckName?.let { sn ->
                    pq.sequenceCheckValue?.let { sv ->
                        data.add(mapOf("name" to sn, "value" to sv))
                    }
                }
                pq.choices.forEach { ch ->
                    if (ch.isCheckbox && selectedChecks[ch.name] == true) {
                        data.add(mapOf("name" to ch.name, "value" to ch.value))
                    }
                }
                pq.choices.firstOrNull { !it.isCheckbox }?.let { r ->
                    selectedRadios[r.name]?.let { v -> data.add(mapOf("name" to r.name, "value" to v)) }
                }
                pq.matchingRows.forEach { mr ->
                    selectedMatching[mr.name]?.let { v ->
                        if (v.isNotEmpty() && v != "0") data.add(mapOf("name" to mr.name, "value" to v))
                    }
                }
                pq.gapSlots.forEach { gs ->
                    selectedMatching[gs.name]?.let { v ->
                        if (v.isNotEmpty() && v != "0") data.add(mapOf("name" to gs.name, "value" to v))
                    }
                }
                pq.unitSelectName?.let { un ->
                    selectedMatching[un]?.let { v ->
                        if (v.isNotEmpty()) data.add(mapOf("name" to un, "value" to v))
                    }
                }
                pq.textFieldName?.let { tn ->
                    textAnswers[tn]?.let { tv -> data.add(mapOf("name" to tn, "value" to tv)) }
                }
            }
            val args = mutableMapOf<String, Any?>(
                "attemptid" to attemptId,
                "finishattempt" to if (finish) 1 else 0
            )
            data.forEachIndexed { idx, pair ->
                args["data[$idx][name]"] = pair["name"]
                args["data[$idx][value]"] = pair["value"]
            }
            args.putAll(preflightArgs(pw))
            MoodleAPI.call<QuizProcessResp>("mod_quiz_process_attempt", args)
            if (finish) {
                selectedRadios.clear(); selectedChecks.clear(); selectedMatching.clear(); textAnswers.clear()
                activeAttemptStart = 0L
                remainingSec = null
                load()
                openReview(attemptId)
            } else {
                val np = nextPage
                if (np != null) loadAttemptPage(attemptId, np, pw)
                else {
                    mode = QuizViewMode.Landing
                    load()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn't save your answers."
        }
        busy = false
    }

    suspend fun startOrContinue(existing: QuizAttempt?, pw: String) {
        val q = quiz ?: return
        busy = true; error = null
        try {
            val targetId = existing?.id ?: run {
                val args = mutableMapOf<String, Any?>("quizid" to q.id)
                args.putAll(preflightArgs(pw))
                val started = MoodleAPI.call<QuizStartAttemptResp>("mod_quiz_start_attempt", args)
                started.attempt?.timestart?.let { if (it > 0) activeAttemptStart = it }
                started.attempt?.id
            }
            if (targetId != null) {
                existing?.timestart?.let { if (it > 0) activeAttemptStart = it }
                loadAttemptPage(targetId, 0, pw)
            } else {
                error = "Couldn't start this quiz in-app. Use Open on website below."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn't start quiz in-app. Try opening it on the website."
        }
        busy = false
    }

    // Live 1-second countdown timer when inside an attempt with a time limit
    val timeLimitSec = quiz?.timelimit ?: 0L
    LaunchedEffect(mode, timeLimitSec, activeAttemptStart) {
        val attMode = mode as? QuizViewMode.Attempt
        if (attMode == null || timeLimitSec <= 0L || activeAttemptStart <= 0L) {
            remainingSec = null
            return@LaunchedEffect
        }
        val deadline = activeAttemptStart + timeLimitSec
        while (true) {
            val left = deadline - (System.currentTimeMillis() / 1000)
            remainingSec = maxOf(0L, left)
            if (left <= 0L) {
                saveCurrentPage(attMode.attemptId, finish = true)
                break
            }
            delay(1000L)
        }
    }

    SavedFirstEffect(cmid) { load() }

    val inProgress = attempts.firstOrNull { it.state == "inprogress" }
    val online = OfflineNet.onlineState
    val preventReasons = (accessInfo?.preventaccessreasons ?: emptyList()).map { it.plainText }.filter { it.isNotBlank() }

    DetailScaffold(
        title = name,
        onBack = {
            if (mode !is QuizViewMode.Landing) {
                mode = QuizViewMode.Landing
                reviewData = null
            } else onBack()
        }
    ) { pad ->
        AnimatedContent(
            targetState = mode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "quizModeToggle",
            modifier = Modifier.padding(pad).fillMaxSize()
        ) { currentMode ->
            when (currentMode) {
                is QuizViewMode.Attempt -> {
                    val attId = currentMode.attemptId
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            T("Page ${currentPage + 1}", Theme.muted, 13, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            remainingSec?.let { left ->
                                val timerColor = when {
                                    left < 60 -> Tone.red
                                    left < 300 -> Tone.amber
                                    else -> Theme.accent
                                }
                                Row(
                                    Modifier.clip(CircleShape)
                                        .background(timerColor.copy(alpha = 0.16f))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.Timer, null, tint = timerColor, modifier = Modifier.size(14.dp))
                                    T(formatCountdown(left), timerColor, 12, FontWeight.Bold)
                                }
                            }
                            Row(
                                Modifier.clip(CircleShape)
                                    .background(Theme.surface2)
                                    .border(1.dp, Theme.line, CircleShape)
                                    .clickable {
                                        showNavGrid = true
                                        navLoading = true
                                        scope.launch {
                                            val resp = tryOrNull {
                                                MoodleAPI.call<QuizSummaryResp>(
                                                    "mod_quiz_get_attempt_summary",
                                                    mapOf("attemptid" to attId) + preflightArgs(password)
                                                )
                                            }
                                            navQuestions = resp?.questions.orEmpty()
                                            navLoading = false
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.GridView, null, tint = Theme.accent, modifier = Modifier.size(14.dp))
                                T("Grid", Theme.accent, 12, FontWeight.SemiBold)
                            }
                            if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Theme.accent)
                        }

                        error?.let {
                            Box(Modifier.fillMaxWidth().assignCard().padding(12.dp)) {
                                T(it, Tone.amber, 13)
                            }
                        }

                        questions.forEachIndexed { idx, pq ->
                            Column(
                                Modifier.fillMaxWidth().assignCard().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                T("QUESTION ${pq.slot.takeIf { it > 0 } ?: (idx + 1)}", Theme.muted, 11, FontWeight.SemiBold)
                                HT(pq.promptHtml, Theme.txt, 15)

                                pq.choices.forEach { ch ->
                                    val isOn = if (ch.isCheckbox) selectedChecks[ch.name] == true else selectedRadios[ch.name] == ch.value
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isOn) Theme.accent.copy(alpha = 0.14f) else Theme.surface2)
                                            .border(1.dp, if (isOn) Theme.accent else Theme.line, RoundedCornerShape(10.dp))
                                            .clickable {
                                                if (ch.isCheckbox) selectedChecks[ch.name] = !isOn
                                                else selectedRadios[ch.name] = ch.value
                                            }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            if (ch.isCheckbox) {
                                                if (isOn) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank
                                            } else {
                                                if (isOn) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked
                                            },
                                            null,
                                            tint = if (isOn) Theme.accent else Theme.muted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        T(ch.label, Theme.txt, 14, modifier = Modifier.weight(1f))
                                    }
                                }

                                pq.matchingRows.forEach { mr ->
                                    var expanded by remember(mr.name) { mutableStateOf(false) }
                                    val curVal = selectedMatching[mr.name] ?: mr.selectedValue
                                    val curLabel = mr.options.firstOrNull { it.value == curVal }?.label ?: "Choose\u2026"
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        T(mr.prompt, Theme.txt, 14, FontWeight.Medium)
                                        Box {
                                            Row(
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Theme.surface2)
                                                    .border(1.dp, Theme.line, RoundedCornerShape(10.dp))
                                                    .clickable { expanded = true }
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                T(curLabel, if (curVal == "0") Theme.muted else Theme.txt, 14, modifier = Modifier.weight(1f))
                                                Icon(Icons.Filled.ExpandMore, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
                                            }
                                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                                mr.options.forEach { opt ->
                                                    DropdownMenuItem(
                                                        text = { T(opt.label, Theme.txt, 14) },
                                                        onClick = {
                                                            selectedMatching[mr.name] = opt.value
                                                            expanded = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                pq.gapSlots.forEach { gs ->
                                    var expanded by remember(gs.name) { mutableStateOf(false) }
                                    val curVal = selectedMatching[gs.name] ?: gs.selectedValue
                                    val curLabel = gs.options.firstOrNull { it.value == curVal }?.label ?: "Choose\u2026"
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        T(gs.prompt, Theme.muted, 12, FontWeight.SemiBold)
                                        Box {
                                            Row(
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Theme.surface2)
                                                    .border(1.dp, Theme.line, RoundedCornerShape(10.dp))
                                                    .clickable { expanded = true }
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                T(curLabel, if (curVal == "0") Theme.muted else Theme.txt, 14, modifier = Modifier.weight(1f))
                                                Icon(Icons.Filled.ExpandMore, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
                                            }
                                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                                gs.options.forEach { opt ->
                                                    DropdownMenuItem(
                                                        text = { T(opt.label, Theme.txt, 14) },
                                                        onClick = {
                                                            selectedMatching[gs.name] = opt.value
                                                            expanded = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                pq.textFieldName?.let { tn ->
                                    val unitName = pq.unitSelectName
                                    if (unitName != null && pq.unitOptions.isNotEmpty()) {
                                        var unitExpanded by remember(unitName) { mutableStateOf(false) }
                                        val curUnit = selectedMatching[unitName] ?: pq.unitSelected
                                        val curUnitLabel = pq.unitOptions.firstOrNull { it.value == curUnit }?.label ?: curUnit
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            AppField(
                                                value = textAnswers[tn] ?: "",
                                                onChange = { textAnswers[tn] = it },
                                                placeholder = "Value",
                                                modifier = Modifier.weight(1f),
                                                container = Theme.surface2
                                            )
                                            Box {
                                                Row(
                                                    Modifier.clip(RoundedCornerShape(12.dp))
                                                        .background(Theme.surface2)
                                                        .border(1.dp, Theme.line, RoundedCornerShape(12.dp))
                                                        .clickable { unitExpanded = true }
                                                        .padding(horizontal = 12.dp, vertical = 15.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    T(curUnitLabel.ifEmpty { "Unit" }, Theme.txt, 14, FontWeight.SemiBold)
                                                    Icon(Icons.Filled.ExpandMore, null, tint = Theme.accent, modifier = Modifier.size(16.dp))
                                                }
                                                DropdownMenu(expanded = unitExpanded, onDismissRequest = { unitExpanded = false }) {
                                                    pq.unitOptions.forEach { opt ->
                                                        DropdownMenuItem(
                                                            text = { T(opt.label, Theme.txt, 14) },
                                                            onClick = {
                                                                selectedMatching[unitName] = opt.value
                                                                unitExpanded = false
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        AppField(
                                            value = textAnswers[tn] ?: "",
                                            onChange = { textAnswers[tn] = it },
                                            placeholder = "Type your answer...",
                                            modifier = Modifier.fillMaxWidth(),
                                            container = Theme.surface2
                                        )
                                    }
                                }
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (nextPage != null) {
                                AccentButton("Next page", enabled = !busy, modifier = Modifier.weight(1f)) {
                                    scope.launch { saveCurrentPage(attId, finish = false) }
                                }
                            }
                            QuietButton(
                                if (nextPage != null) "Finish attempt" else "Submit quiz",
                                color = Tone.green,
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) {
                                scope.launch { saveCurrentPage(attId, finish = true) }
                            }
                        }
                        T(
                            "Open on website instead", Theme.accent, 13,
                            modifier = Modifier.clickable { go(WebRoute(url.ifEmpty { Site.URL }, name)) }.padding(vertical = 4.dp)
                        )
                    }
                }

                is QuizViewMode.Review -> {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        T("ATTEMPT REVIEW", Theme.muted, 11, FontWeight.SemiBold)
                        error?.let {
                            Box(Modifier.fillMaxWidth().assignCard().padding(14.dp)) {
                                T(it, Tone.amber, 13)
                            }
                        }
                        if (reviewLoading) {
                            QuizSkeletonView()
                        } else {
                            val rev = reviewData
                            if (rev != null) {
                                Column(
                                    Modifier.fillMaxWidth().assignCard().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    T("Summary", Theme.txt, 16, FontWeight.SemiBold)
                                    rev.grade?.takeIf { it.isNotBlank() }?.let {
                                        T("Grade: ${it.plainText}", Theme.accent, 20, FontWeight.Bold)
                                    }
                                    rev.attempt?.timefinish?.takeIf { it > 0 }?.let {
                                        T("Finished ${fmt(it)}", Theme.muted, 12)
                                    }
                                }
                                rev.questions.forEachIndexed { idx, q ->
                                    Column(
                                        Modifier.fillMaxWidth().assignCard().padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            T(
                                                "QUESTION ${q.slot.takeIf { it > 0 } ?: (idx + 1)}",
                                                Theme.muted, 11, FontWeight.SemiBold, modifier = Modifier.weight(1f)
                                            )
                                            val st = q.status.orEmpty()
                                            if (st.isNotBlank()) {
                                                val color = when {
                                                    st.contains("correct", ignoreCase = true) && !st.contains("incorrect", ignoreCase = true) -> Tone.green
                                                    st.contains("incorrect", ignoreCase = true) -> Tone.red
                                                    else -> Theme.muted
                                                }
                                                StatusPill(st, color)
                                            }
                                        }
                                        if (!q.mark.isNullOrBlank()) {
                                            T("Mark: ${q.mark}", Theme.accent, 12, FontWeight.SemiBold)
                                        }
                                        q.html?.let { raw ->
                                            val pr = remember(raw) { parseReviewQuestionHtml(raw) }
                                            HT(pr.promptHtml, Theme.txt, 14)
                                            if (pr.choices.isNotEmpty()) {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                                    pr.choices.forEach { ch ->
                                                        val tint = when {
                                                            ch.isCorrect -> Tone.green
                                                            ch.isIncorrect -> Tone.red
                                                            ch.selected -> Theme.accent
                                                            else -> Theme.muted
                                                        }
                                                        val bg = when {
                                                            ch.isCorrect -> Tone.green.copy(alpha = 0.14f)
                                                            ch.isIncorrect -> Tone.red.copy(alpha = 0.14f)
                                                            ch.selected -> Theme.accent.copy(alpha = 0.12f)
                                                            else -> Theme.surface2
                                                        }
                                                        Row(
                                                            Modifier.fillMaxWidth()
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(bg)
                                                                .border(
                                                                    1.dp,
                                                                    if (ch.isCorrect || ch.isIncorrect || ch.selected) tint.copy(alpha = 0.6f) else Theme.line,
                                                                    RoundedCornerShape(10.dp)
                                                                )
                                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                        ) {
                                                            Icon(
                                                                when {
                                                                    ch.isCorrect -> Icons.Filled.CheckCircle
                                                                    ch.isIncorrect -> Icons.Filled.Cancel
                                                                    ch.selected -> Icons.Filled.RadioButtonChecked
                                                                    else -> Icons.Filled.RadioButtonUnchecked
                                                                },
                                                                null,
                                                                tint = tint,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                            T(ch.label, Theme.txt, 13, if (ch.selected || ch.isCorrect) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                                                        }
                                                    }
                                                }
                                            }
                                            if (pr.feedback.isNotBlank()) {
                                                Box(
                                                    Modifier.fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(Theme.surface2)
                                                        .padding(10.dp)
                                                ) {
                                                    T(pr.feedback, Theme.txt, 12)
                                                }
                                            }
                                            if (pr.rightAnswer.isNotBlank()) {
                                                Box(
                                                    Modifier.fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(Tone.green.copy(alpha = 0.12f))
                                                        .padding(10.dp)
                                                ) {
                                                    T(pr.rightAnswer, Tone.green, 12, FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        QuietButton("Back to quiz", Theme.accent, modifier = Modifier.fillMaxWidth()) {
                            mode = QuizViewMode.Landing
                            reviewData = null
                        }
                    }
                }

                is QuizViewMode.Landing -> {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        val q = quiz
                        error?.let {
                            Row(
                                Modifier.fillMaxWidth().assignCard().padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Warning, null, tint = Tone.amber, modifier = Modifier.size(18.dp))
                                T(it, Theme.txt, 13)
                            }
                        }

                        if (q != null) {
                            if (preventReasons.isNotEmpty()) {
                                Column(
                                    Modifier.fillMaxWidth().assignCard().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    preventReasons.forEach { reason ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Filled.ErrorOutline, null, tint = Tone.amber, modifier = Modifier.size(18.dp))
                                            T(reason, Tone.amber, 13, FontWeight.Medium)
                                        }
                                    }
                                }
                            } else if (online && (inProgress != null || accessInfo?.canattempt != false)) {
                                Row(
                                    Modifier.fillMaxWidth().assignCard().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.CheckCircleOutline, null, tint = Tone.green, modifier = Modifier.size(18.dp))
                                    T("This quiz is open for attempts.", Theme.txt, 14, FontWeight.SemiBold)
                                }
                            }

                            val rows = buildList {
                                if ((q.timeopen ?: 0L) > 0) add("Opens" to fmt(q.timeopen))
                                if ((q.timeclose ?: 0L) > 0) add("Closes" to fmt(q.timeclose))
                                if ((q.timelimit ?: 0L) > 0) add("Time limit" to "${(q.timelimit ?: 0L) / 60} min")
                                add("Attempts allowed" to if ((q.attempts ?: 0) > 0) q.attempts.toString() else "Unlimited")
                                q.grade?.let { add("Maximum grade" to mark(it)) }
                            }
                            Column(Modifier.fillMaxWidth().assignCard()) {
                                rows.forEachIndexed { idx, (label, value) ->
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .then(if (idx < rows.lastIndex) Modifier.bottomLine() else Modifier)
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        T(label, Theme.muted, 14, modifier = Modifier.weight(1f))
                                        T(value, Theme.txt, 14, FontWeight.SemiBold)
                                    }
                                }
                            }

                            q.intro?.takeIf { it.plainText.isNotEmpty() }?.let {
                                Column(
                                    Modifier.fillMaxWidth().assignCard().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    T("DESCRIPTION", Theme.muted, 11, FontWeight.SemiBold)
                                    HT(it, Theme.txt, 14)
                                }
                            }

                            if (attempts.isNotEmpty()) {
                                Column(Modifier.fillMaxWidth().assignCard()) {
                                    T(
                                        "YOUR ATTEMPTS", Theme.muted, 11, FontWeight.SemiBold,
                                        modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 8.dp)
                                    )
                                    val sorted = attempts.sortedBy { it.attempt ?: 0 }
                                    sorted.forEachIndexed { idx, a ->
                                        val canReview = a.state == "finished" && online
                                        Column(
                                            Modifier.fillMaxWidth()
                                                .then(if (canReview) Modifier.clickable { scope.launch { openReview(a.id) } } else Modifier)
                                                .then(if (idx < sorted.lastIndex) Modifier.bottomLine() else Modifier)
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                T("Attempt ${a.attempt ?: ""}", Theme.txt, 15, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                StatusPill(
                                                    stateText(a.state),
                                                    if (a.state == "finished") Tone.green else if (a.state == "inprogress") Tone.amber else Theme.muted
                                                )
                                            }
                                            T("Started ${fmt(a.timestart)}", Theme.muted, 12)
                                            if ((a.timefinish ?: 0L) > 0) T("Finished ${fmt(a.timefinish)}", Theme.muted, 12)
                                            if (a.state == "finished" && a.sumgrades != null) T("Marks: ${mark(a.sumgrades)}", Theme.accent, 12, FontWeight.SemiBold)
                                            if (canReview) T("Tap to review attempt", Theme.accent.copy(alpha = 0.85f), 11, FontWeight.Medium)
                                        }
                                    }
                                }
                            }

                            if (online && preventReasons.isEmpty()) {
                                AccentButton(
                                    text = if (inProgress != null) "Continue attempt" else "Attempt quiz",
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (requiresPassword) {
                                        pendingContinueAttempt = inProgress
                                        showPasswordDialog = true
                                    } else {
                                        scope.launch { startOrContinue(inProgress, "") }
                                    }
                                }
                            }
                        } else if (loading) {
                            QuizSkeletonView()
                        } else if (error == null) {
                            Box(Modifier.fillMaxWidth().assignCard().padding(16.dp)) {
                                T("Quiz details aren't available yet.", Theme.muted, 14)
                            }
                        }

                        T(
                            "Open on website", Theme.accent, 15,
                            modifier = Modifier.clickable { go(WebRoute(url.ifEmpty { Site.URL }, name)) }.padding(vertical = 4.dp)
                        )
                        if (!online) {
                            T("Attempting or reviewing a quiz needs an internet connection.", Theme.muted, 12)
                        }
                    }
                }
            }
        }
    }

    if (showNavGrid) {
        val activeId = (mode as? QuizViewMode.Attempt)?.attemptId
        AlertDialog(
            onDismissRequest = { showNavGrid = false },
            containerColor = Theme.surface2,
            title = { T("Question navigator", Theme.txt, 17, FontWeight.SemiBold) },
            text = {
                if (navLoading) {
                    Spinner()
                } else if (navQuestions.isEmpty()) {
                    T("No summary available for this attempt.", Theme.muted, 13)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        navQuestions.sortedBy { it.slot }.chunked(5).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { sq ->
                                    val isCurrent = sq.page == currentPage
                                    val answered = (sq.status ?: sq.state).orEmpty().let {
                                        it.contains("saved", true) || it.contains("complete", true) || it.contains("answered", true)
                                    }
                                    val bg = when {
                                        isCurrent -> Theme.accent
                                        answered -> Tone.green.copy(alpha = 0.2f)
                                        else -> Theme.surface
                                    }
                                    val border = when {
                                        isCurrent -> Theme.accent
                                        answered -> Tone.green.copy(alpha = 0.6f)
                                        else -> Theme.line
                                    }
                                    Box(
                                        Modifier.weight(1f).height(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(bg)
                                            .border(1.dp, border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                showNavGrid = false
                                                if (activeId != null && sq.page != currentPage) {
                                                    scope.launch { loadAttemptPage(activeId, sq.page) }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        T(
                                            "${sq.slot}",
                                            if (isCurrent) Theme.onAccent else if (answered) Tone.green else Theme.txt,
                                            14, FontWeight.Bold
                                        )
                                    }
                                }
                                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({ showNavGrid = false }) { Text("Close", color = Theme.accent, fontWeight = FontWeight.SemiBold) }
            }
        )
    }

    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            containerColor = Theme.surface2,
            title = { T("Quiz password", Theme.txt, 17, FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    T("This quiz requires a password to start.", Theme.muted, 13)
                    AppField(
                        value = password,
                        onChange = { password = it },
                        placeholder = "Enter quiz password",
                        modifier = Modifier.fillMaxWidth(),
                        container = Theme.surface
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = password.isNotBlank(), onClick = {
                    showPasswordDialog = false
                    val existing = pendingContinueAttempt
                    scope.launch { startOrContinue(existing, password) }
                }) {
                    Text("Continue", color = if (password.isNotBlank()) Theme.accent else Theme.muted, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton({ showPasswordDialog = false }) { Text("Cancel", color = Theme.muted) }
            }
        )
    }
}
