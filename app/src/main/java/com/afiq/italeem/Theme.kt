@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// Colours taken 1:1 from the "iTa'leem AMOLED Dark" userscript
object Theme {
    val bg = Color(0xFF000000)
    val surface = Color(0xFF060606)
    val surface2 = Color(0xFF0B0B0B)
    val titleBar = Color(0xFF0A0A0A)   // "General" title bar / table headers
    val line = Color(0xFF1C1C1C)
    val txt = Color(0xFFE6E6E6)
    val muted = Color(0xFF9A9A9A)
    val accent = Color(0xFFD2B48C)
}

object Tone {
    val green = Color(0xFF5FBF7F)
    val red = Color(0xFFE0605A)
    val amber = Color(0xFFE0B050)
    val blue = Color(0xFF5A9BE0)
}

@Composable
fun ITaleemTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Theme.accent, onPrimary = Color.Black,
            background = Theme.bg, onBackground = Theme.txt,
            surface = Theme.surface, onSurface = Theme.txt,
            surfaceContainer = Theme.surface, surfaceContainerHigh = Theme.surface2,
            surfaceVariant = Theme.surface2, onSurfaceVariant = Theme.muted,
            outline = Theme.line, secondaryContainer = Theme.surface2, onSecondaryContainer = Theme.accent
        ),
        content = content
    )
}

// MARK: - Text helpers

private val entityRe = Regex("&(#[xX][0-9A-Fa-f]+|#[0-9]+|[A-Za-z]+);")
private val namedEntities = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    "ndash" to "\u2013", "mdash" to "\u2014", "hellip" to "\u2026", "lsquo" to "\u2018",
    "rsquo" to "\u2019", "ldquo" to "\u201C", "rdquo" to "\u201D", "copy" to "\u00A9"
)

private fun String.decodeOnce(): String {
    if (!contains('&')) return this
    return entityRe.replace(this) { m ->
        val ent = m.groupValues[1]
        val rep: String? = when {
            ent.startsWith("#x") || ent.startsWith("#X") ->
                ent.drop(2).toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
            ent.startsWith("#") ->
                ent.drop(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
            else -> namedEntities[ent]
        }
        rep ?: m.value
    }
}

/** "Foo &amp; Bar" -> "Foo & Bar" (Moodle HTML-encodes names; runs twice for double-encoded text) */
val String.decodedEntities: String
    get() {
        var s = this
        repeat(2) { val n = s.decodeOnce(); if (n == s) return s; s = n }
        return s
    }

val String.plainText: String
    get() {
        var s = replace(Regex("<br\\s*/?>|</p>|</div>|</li>", RegexOption.IGNORE_CASE), "\n")
        s = s.replace(Regex("<[^>]+>"), "")
        return s.decodedEntities.trim()
    }

fun fmt(ts: Long?, time: Boolean = true): String {
    if (ts == null || ts <= 0) return "-"
    val f = if (time) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            else DateFormat.getDateInstance(DateFormat.MEDIUM)
    return f.format(Date(ts * 1000))
}

// MARK: - Modifiers

/** Soft dark glow behind cards (the 10/30/64px rgba(28,28,28) shadows from the userscript) */
fun Modifier.glowCard(radius: Dp = 14.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val g = Color(0xFF1C1C1C)
    return this
        .shadow(18.dp, shape, ambientColor = g, spotColor = g)
        .shadow(6.dp, shape, ambientColor = g, spotColor = g)
        .clip(shape)
        .background(Theme.surface)
}

fun Modifier.bottomLine(color: Color = Theme.line): Modifier = drawBehind {
    drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
}

fun Modifier.topLine(color: Color = Theme.line): Modifier = drawBehind {
    drawLine(color, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
}

// MARK: - Small building blocks

@Composable
fun T(
    text: String,
    color: Color = Theme.txt,
    size: Int = 15,
    weight: FontWeight? = null,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    italic: Boolean = false,
    strike: Boolean = false,
    align: TextAlign? = null,
    mono: Boolean = false
) {
    Text(
        text = text.decodedEntities, color = color, fontSize = size.sp, fontWeight = weight, modifier = modifier,
        maxLines = maxLines, overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        fontStyle = if (italic) FontStyle.Italic else null,
        textDecoration = if (strike) TextDecoration.LineThrough else null,
        textAlign = align,
        fontFamily = if (mono) androidx.compose.ui.text.font.FontFamily.Monospace else null
    )
}

@Composable
fun Spinner(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(8.dp), Alignment.Center) {
        CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun StatusPill(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
fun CountBadge(n: Int, color: Color = Theme.accent) {
    Text(
        n.toString(), color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(CircleShape).background(color).padding(horizontal = 6.dp, vertical = 1.dp)
    )
}

@Composable
fun AccentButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Theme.accent, contentColor = Color.Black,
            disabledContainerColor = Theme.accent.copy(alpha = 0.35f), disabledContentColor = Color.Black.copy(alpha = 0.6f)
        ),
        contentPadding = PaddingValues(vertical = 14.dp)
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun QuietButton(text: String, color: Color = Theme.txt, enabled: Boolean = true, modifier: Modifier = Modifier,
                onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Theme.surface2, contentColor = color,
            disabledContainerColor = Theme.surface2, disabledContentColor = color.copy(alpha = 0.4f)
        ),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) { Text(text, fontWeight = FontWeight.Medium) }
}

/** Plain text tabs ("All / In progress / ...") with the selected one in the accent colour. */
@Composable
fun <A> TextTabs(
    items: List<A>, selected: A, label: (A) -> String, onSelect: (A) -> Unit,
    trailing: (@Composable (A) -> Unit)? = null
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        for (i in items) {
            val on = i == selected
            Row(
                Modifier.clickable { onSelect(i) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                T(label(i), if (on) Theme.accent else Theme.txt, 15, if (on) FontWeight.SemiBold else FontWeight.Normal)
                trailing?.invoke(i)
            }
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(if (on) Theme.accent else Theme.surface2)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) { T(text, if (on) Color.Black else Theme.txt, 14, FontWeight.SemiBold) }
}

/** Dark text field with the app's border treatment. */
@Composable
fun AppField(
    value: String, onChange: (String) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, singleLine: Boolean = true, minLines: Int = 1, maxLines: Int = Int.MAX_VALUE,
    keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    invalid: Boolean = false, password: Boolean = false, container: Color = Theme.surface,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp)
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier,
        placeholder = { Text(placeholder, color = Theme.muted.copy(alpha = 0.7f)) },
        singleLine = singleLine, minLines = minLines, maxLines = if (singleLine) 1 else maxLines,
        keyboardOptions = keyboard, keyboardActions = keyboardActions,
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
                               else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = shape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Theme.txt, unfocusedTextColor = Theme.txt,
            focusedContainerColor = container, unfocusedContainerColor = container,
            cursorColor = Theme.accent,
            focusedBorderColor = if (invalid) Tone.red.copy(alpha = 0.7f) else Theme.accent,
            unfocusedBorderColor = if (invalid) Tone.red.copy(alpha = 0.7f) else Theme.line
        )
    )
}

/** Pull-to-refresh wrapper (replaces SwiftUI's .refreshable). */
@Composable
fun Refreshable(onRefresh: suspend () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; try { onRefresh() } finally { refreshing = false } } },
        modifier = modifier
    ) { content() }
}

/** Pushed screen with a dark top bar and back arrow. */
@Composable
fun DetailScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        containerColor = Theme.bg,
        topBar = {
            TopAppBar(
                title = { Text(title.decodedEntities, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Theme.txt) }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black, titleContentColor = Theme.txt, actionIconContentColor = Theme.txt
                )
            )
        },
        bottomBar = bottomBar,
        content = content
    )
}

val cardBorder = BorderStroke(1.dp, Theme.line)
