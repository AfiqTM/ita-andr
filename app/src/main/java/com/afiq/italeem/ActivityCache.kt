package com.afiq.italeem

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

// MARK: - In-memory cache & selective batch pre-warmer for assignments and quizzes

object ActivityCache {
    data class AssignSnapshot(
        val assign: Assign,
        val status: StatusResp?,
        val updatedAt: Long = System.currentTimeMillis()
    )

    data class QuizSnapshot(
        val quiz: Quiz,
        val attempts: List<QuizAttempt>,
        val updatedAt: Long = System.currentTimeMillis()
    )

    private const val WARM_COOLDOWN_MS = 60_000L

    private val assignSnapshots = ConcurrentHashMap<Int, AssignSnapshot>()
    private val warmedAssigns = ConcurrentHashMap<Int, Assign>()
    private val warmedAssignCourseAt = ConcurrentHashMap<Int, Long>()
    private val inFlightAssignCourses = ConcurrentHashMap.newKeySet<Int>()

    private val quizSnapshots = ConcurrentHashMap<Int, QuizSnapshot>()
    private val warmedQuizzesByCmid = ConcurrentHashMap<Int, Quiz>()
    private val warmedQuizCourseAt = ConcurrentHashMap<Int, Long>()
    private val inFlightQuizCourses = ConcurrentHashMap.newKeySet<Int>()

    fun assignSnapshot(cmid: Int): AssignSnapshot? = assignSnapshots[cmid]
    fun warmedAssign(cmid: Int): Assign? = warmedAssigns[cmid]

    fun storeAssign(cmid: Int, assign: Assign, status: StatusResp?) {
        warmedAssigns[cmid] = assign
        if (status != null || !assignSnapshots.containsKey(cmid)) {
            assignSnapshots[cmid] = AssignSnapshot(assign, status)
        }
    }

    suspend fun warmAssigns(courseId: Int) {
        val now = System.currentTimeMillis()
        val last = warmedAssignCourseAt[courseId]
        if (last != null && now - last < WARM_COOLDOWN_MS) return
        if (!inFlightAssignCourses.add(courseId)) return
        try {
            val r = tryOrNull {
                MoodleAPI.call<AssignResp>("mod_assign_get_assignments", mapOf("courseids" to listOf(courseId)))
            } ?: return
            for (c in r.courses) for (a in c.assignments) warmedAssigns[a.cmid] = a
            warmedAssignCourseAt[courseId] = System.currentTimeMillis()
        } finally {
            inFlightAssignCourses.remove(courseId)
        }
    }

    fun quizSnapshot(cmid: Int): QuizSnapshot? = quizSnapshots[cmid]
    fun warmedQuiz(cmid: Int): Quiz? = warmedQuizzesByCmid[cmid]

    fun storeQuiz(cmid: Int, quiz: Quiz, attempts: List<QuizAttempt>) {
        warmedQuizzesByCmid[cmid] = quiz
        quizSnapshots[cmid] = QuizSnapshot(quiz, attempts)
    }

    suspend fun warmQuizzes(courseId: Int) {
        val now = System.currentTimeMillis()
        val last = warmedQuizCourseAt[courseId]
        if (last != null && now - last < WARM_COOLDOWN_MS) return
        if (!inFlightQuizCourses.add(courseId)) return
        try {
            val r = tryOrNull {
                MoodleAPI.call<QuizResp>("mod_quiz_get_quizzes_by_courses", mapOf("courseids" to listOf(courseId)))
            } ?: return
            for (q in r.quizzes) {
                q.coursemodule?.let { cm -> warmedQuizzesByCmid[cm] = q }
            }
            warmedQuizCourseAt[courseId] = System.currentTimeMillis()
        } finally {
            inFlightQuizCourses.remove(courseId)
        }
    }

    fun clear() {
        assignSnapshots.clear()
        warmedAssigns.clear()
        warmedAssignCourseAt.clear()
        quizSnapshots.clear()
        warmedQuizzesByCmid.clear()
        warmedQuizCourseAt.clear()
    }
}

// MARK: - Shimmer skeleton placeholders

@Composable
fun SkeletonBar(
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
    cornerRadius: Dp = 6.dp
) {
    val transition = rememberInfiniteTransition(label = "skeletonPulse")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonAlpha"
    )
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Theme.surface2.copy(alpha = alpha))
    )
}

@Composable
fun AssignmentSkeletonView() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Stepper skeleton
        Row(
            Modifier.fillMaxWidth().glowCard().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            repeat(3) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBar(Modifier.size(24.dp), height = 24.dp, cornerRadius = 12.dp)
                    SkeletonBar(Modifier.width(56.dp), height = 10.dp)
                }
            }
        }
        // Status card skeleton
        Column(Modifier.fillMaxWidth().glowCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(3) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SkeletonBar(Modifier.width(120.dp), height = 13.dp)
                    SkeletonBar(Modifier.weight(1f), height = 13.dp)
                }
            }
        }
        // Submission card skeleton
        Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SkeletonBar(Modifier.width(90.dp), height = 11.dp)
            SkeletonBar(Modifier.fillMaxWidth(), height = 42.dp, cornerRadius = 10.dp)
            SkeletonBar(Modifier.fillMaxWidth(0.7f), height = 13.dp)
        }
    }
}

@Composable
fun QuizSkeletonView() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Banner skeleton
        Box(Modifier.fillMaxWidth().glowCard().padding(14.dp)) {
            SkeletonBar(Modifier.fillMaxWidth(0.65f), height = 16.dp)
        }
        // Info card skeleton
        Column(Modifier.fillMaxWidth().glowCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(4) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SkeletonBar(Modifier.width(100.dp), height = 13.dp)
                    SkeletonBar(Modifier.width(90.dp), height = 13.dp)
                }
            }
        }
        // Attempts skeleton
        Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SkeletonBar(Modifier.width(110.dp), height = 11.dp)
            SkeletonBar(Modifier.fillMaxWidth(), height = 44.dp, cornerRadius = 10.dp)
        }
    }
}
