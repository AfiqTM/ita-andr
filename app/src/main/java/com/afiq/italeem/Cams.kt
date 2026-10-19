@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.Locale
import java.util.UUID

// CAMS calculator on each course's Grades page: marks per component (quiz, assignment, ...) and its weight.
// Saved per course on the phone.

@Serializable
data class CamsEntry(val id: String = UUID.randomUUID().toString(), val score: String = "", val outOf: String = "") {
    /** What the mark is out of. Left empty it counts as 20 (the grey "20" shown in the box). */
    val maxValue: Double? get() = if (outOf.isBlank()) 20.0 else camsNumber(outOf)
}

@Serializable
data class CamsGroup(
    val id: String = UUID.randomUUID().toString(),
    val kind: String = "Quiz",
    val customName: String = "",     // only used when kind == "Others"
    val weight: String = "",         // what this component is worth overall, in %
    val entries: List<CamsEntry> = listOf(CamsEntry())
) {
    val title: String get() = if (kind == "Others") customName.trim().ifEmpty { "Others" } else kind
    /** Left empty it counts as 10 (the grey "10" shown in the Weight box), like an empty "out of" counts as 20 */
    val weightValue: Double? get() = if (weight.isBlank()) 10.0 else camsNumber(weight)

    /** Average of the filled-in entries as a percentage (each entry counts equally). */
    val percent: Double?
        get() {
            val p = entries.mapNotNull { e ->
                val s = camsNumber(e.score); val m = e.maxValue
                if (s == null || m == null || m <= 0) null else s / m * 100
            }
            return if (p.isEmpty()) null else p.sum() / p.size
        }

    /** Why this component isn't being counted yet (null when everything needed is filled in) */
    val hint: String?
        get() {
            if (entries.none { it.score.isNotEmpty() }) return null
            val bad = entries.any {
                (it.score.isNotEmpty() && camsNumber(it.score) == null) ||
                    (it.outOf.isNotEmpty() && (camsNumber(it.outOf) ?: 0.0) <= 0)
            }
            if (bad) return "Check the boxes: marks and \"out of\" need to be numbers (out of must be above 0)."
            if (weightValue == null) return "Weight % (top right) needs to be a number."
            return null
        }

    /** Marks this component adds to the overall result, e.g. 75% of a 10% component = 7.5 */
    val earned: Double?
        get() { val p = percent ?: return null; val w = weightValue ?: return null; return p / 100 * w }

    companion object { val kinds = listOf("Quiz", "Assignment", "Lab", "Practical", "Others") }
}

fun camsNumber(s: String): Double? = s.trim().replace(",", ".").takeIf { it.isNotEmpty() }?.toDoubleOrNull()

fun camsFormat(d: Double): String {
    val r = Math.round(d * 100) / 100.0
    return if (r == Math.rint(r)) r.toLong().toString() else String.format(Locale.US, "%.2f", r).trimEnd('0')
}

object CamsStore {
    private fun key(id: Int) = "cams.course.$id"
    private fun stampKey(id: Int) = "cams.upd.$id"
    private const val PREFIX = "cams.course."
    private val ser = ListSerializer(CamsGroup.serializer())

    fun load(id: Int): List<CamsGroup> = tryOrNull {
        Prefs.plain.getString(key(id), null)?.let { AppJson.decodeFromString(ser, it) }
    } ?: emptyList()

    /** Saves a change made on this device (stamps it so it syncs). Does nothing when nothing changed. */
    fun save(groups: List<CamsGroup>, id: Int) {
        if (groups == load(id)) return
        write(groups, id, System.currentTimeMillis())
        DriveSync.localChanged()
    }

    /** Newer data from Drive (does not trigger another upload) */
    fun applySync(id: Int, groups: List<CamsGroup>, at: Long) = write(groups, id, at)

    private fun write(groups: List<CamsGroup>, id: Int, at: Long) {
        Prefs.plain.edit().putString(key(id), AppJson.encodeToString(ser, groups)).putLong(stampKey(id), at).apply()
    }

    /** Every subject that has marks saved: (course id, groups, last change in ms) */
    fun all(): List<Triple<Int, List<CamsGroup>, Long>> =
        Prefs.plain.all.keys.mapNotNull { k ->
            if (!k.startsWith(PREFIX)) return@mapNotNull null
            val id = k.removePrefix(PREFIX).toIntOrNull() ?: return@mapNotNull null
            val at = tryOrNull { Prefs.plain.getLong(stampKey(id), 0L) } ?: 0L
            Triple(id, load(id), if (at > 0) at else 1L)   // marks saved before sync existed count as oldest
        }
}

@Composable
fun CamsCalculatorCard(courseId: Int) {
    var open by remember { mutableStateOf(false) }
    var groups by remember(courseId, DriveSync.appliedTick) { mutableStateOf(CamsStore.load(courseId)) }
    var menu by remember { mutableStateOf(false) }
    val totalEarned = groups.mapNotNull { it.earned }.sum()
    val totalWeight = groups.mapNotNull { it.weightValue }.sum()

    fun set(new: List<CamsGroup>) { groups = new; CamsStore.save(new, courseId) }
    fun change(g: CamsGroup) = set(groups.map { if (it.id == g.id) g else it })

    Column(Modifier.fillMaxWidth().glowCard()) {
        Row(Modifier.fillMaxWidth().background(Theme.titleBar).clickable { open = !open }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Filled.Calculate, null, tint = Theme.accent)
            T("CAMS Calculator", Theme.txt, 15, FontWeight.SemiBold, Modifier.weight(1f))
            if (!open && totalWeight > 0) T("${camsFormat(totalEarned)} / ${camsFormat(totalWeight)}", Theme.muted, 12)
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Theme.accent)
        }
        if (open) Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (groups.isEmpty()) T("Add work (quizzes, assignments, ...) to start.", Theme.muted, 13)
            groups.forEach { g -> CamsGroupBox(g, { change(it) }, { set(groups.filter { x -> x.id != g.id }) }) }
            Box {
                Row(Modifier.clickable { menu = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.AddCircleOutline, null, tint = Theme.accent)
                    T("Add work", Theme.accent)
                }
                DropdownMenu(menu, { menu = false }) {
                    CamsGroup.kinds.forEach { k -> DropdownMenuItem({ T(k) }, { set(groups + CamsGroup(kind = k)); menu = false }) }
                }
            }
            if (groups.isNotEmpty()) {
                HorizontalDivider(color = Theme.line)
                Row(Modifier.fillMaxWidth()) {
                    T("Total so far", Theme.txt, modifier = Modifier.weight(1f))
                    T("${camsFormat(totalEarned)} / ${camsFormat(totalWeight)}", Theme.accent, 15, FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun CamsGroupBox(g: CamsGroup, onChange: (CamsGroup) -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                Row(Modifier.clickable { menu = true }, verticalAlignment = Alignment.CenterVertically) {
                    T(g.kind, Theme.accent, 15, FontWeight.SemiBold)
                    Icon(Icons.Filled.UnfoldMore, null, tint = Theme.accent, modifier = Modifier.size(16.dp))
                }
                DropdownMenu(menu, { menu = false }) {
                    CamsGroup.kinds.forEach { k -> DropdownMenuItem({ T(k) }, { onChange(g.copy(kind = k)); menu = false }) }
                }
            }
            Spacer(Modifier.weight(1f))
            T("Weight", Theme.muted, 12)
            CamsField(g.weight, "10", 64.dp) { onChange(g.copy(weight = it)) }
            T("%", Theme.muted)
            Icon(Icons.Filled.Delete, "Delete", tint = Theme.muted, modifier = Modifier.clickable(onClick = onDelete))
        }
        if (g.kind == "Others") AppField(g.customName, { onChange(g.copy(customName = it)) }, "Name (e.g. Presentation)",
            Modifier.fillMaxWidth(), container = Theme.surface)
        g.entries.forEachIndexed { idx, e ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T("${g.title} ${idx + 1}", Theme.txt, 15, modifier = Modifier.weight(1f), maxLines = 1)
                CamsField(e.score, "10", 64.dp) { v -> onChange(g.copy(entries = g.entries.map { if (it.id == e.id) it.copy(score = v) else it })) }
                T("/", Theme.muted)
                CamsField(e.outOf, "20", 64.dp) { v -> onChange(g.copy(entries = g.entries.map { if (it.id == e.id) it.copy(outOf = v) else it })) }
                Icon(Icons.Filled.RemoveCircleOutline, "Remove", tint = Theme.muted,
                    modifier = Modifier.clickable { onChange(g.copy(entries = g.entries.filter { it.id != e.id })) })
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T("+ Add ${g.title.lowercase()}", Theme.accent, 13, modifier = Modifier
                .clickable { onChange(g.copy(entries = g.entries + CamsEntry())) }.padding(vertical = 2.dp))
            Spacer(Modifier.weight(1f))
            g.percent?.let { p ->
                T(camsFormat(p) + "%" + (g.earned?.let { "  \u2192 ${camsFormat(it)}" } ?: ""), Theme.muted, 12)
            }
        }
        g.hint?.let { T(it, Tone.amber, 12) }
        HorizontalDivider(color = Theme.line)
    }
}

@Composable
private fun CamsField(value: String, placeholder: String, width: Dp, onChange: (String) -> Unit) {
    AppField(value, onChange, placeholder, Modifier.width(width),
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), container = Theme.surface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
}
