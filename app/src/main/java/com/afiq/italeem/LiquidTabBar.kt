package com.afiq.italeem

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Height of one tab slot / the selected pill. */
internal val TabHeight = 56.dp

/**
 * AGSL shader for the floating Liquid Glass capsule (Android 13+ / API 33+).
 * Computes a rounded-box SDF centered on the bar and applies subtle inward refraction
 * plus edge-only chromatic dispersion to the blurred backdrop layer.
 */
private const val LIQUID_GLASS_CAPSULE_SHADER = """
    uniform shader content;
    uniform float2 resolution;
    uniform float cornerRadius;
    uniform float refractStrength;
    uniform float dispersion;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    float2 safeCoord(float2 p) {
        return clamp(p, float2(0.0), max(resolution - float2(1.0), float2(0.0)));
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = resolution * 0.5;
        float2 centered = fragCoord - halfSize;
        float r = min(cornerRadius, min(halfSize.x, halfSize.y));
        float dist = sdRoundedBox(centered, halfSize, r);

        float edgeBand = clamp(min(halfSize.x, halfSize.y) * 0.55, 8.0, 28.0);
        float rim = smoothstep(-edgeBand, 0.0, dist);
        float rimCurve = rim * rim;

        float eps = 1.0;
        float dx = sdRoundedBox(centered + float2(eps, 0.0), halfSize, r) -
                   sdRoundedBox(centered - float2(eps, 0.0), halfSize, r);
        float dy = sdRoundedBox(centered + float2(0.0, eps), halfSize, r) -
                   sdRoundedBox(centered - float2(0.0, eps), halfSize, r);
        float2 grad = float2(dx, dy);
        float gradLen = max(length(grad), 0.0001);
        float2 normal = grad / gradLen;

        // Pull samples gently inward near the curved edge to mimic glass lens refraction.
        float2 refracted = fragCoord - normal * (refractStrength * rimCurve);
        float2 chroma = normal * (dispersion * rimCurve);

        half4 cr = content.eval(safeCoord(refracted + chroma));
        half4 cg = content.eval(safeCoord(refracted));
        half4 cb = content.eval(safeCoord(refracted - chroma));

        return half4(cr.r, cg.g, cb.b, cg.a);
    }
"""

@RequiresApi(Build.VERSION_CODES.S)
private fun createBackdropBlurEffect(radiusPx: Float): RenderEffect {
    return AndroidRenderEffect
        .createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
        .asComposeRenderEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLiquidGlassEffect(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    blurRadiusPx: Float,
    refractStrengthPx: Float,
    dispersionPx: Float
): RenderEffect {
    return try {
        val shader = RuntimeShader(LIQUID_GLASS_CAPSULE_SHADER).apply {
            setFloatUniform("resolution", widthPx.coerceAtLeast(1f), heightPx.coerceAtLeast(1f))
            setFloatUniform("cornerRadius", cornerRadiusPx)
            setFloatUniform("refractStrength", refractStrengthPx)
            setFloatUniform("dispersion", dispersionPx)
        }
        val blur = AndroidRenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
        val refraction = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
        AndroidRenderEffect.createChainEffect(refraction, blur).asComposeRenderEffect()
    } catch (_: Throwable) {
        createBackdropBlurEffect(blurRadiusPx)
    }
}

/**
 * Pure Jetpack Compose Liquid Glass floating tab bar inspired by LiquidDroid's LiquidDock.
 * Uses Android 13+ AGSL refraction + blur chained RenderEffect, Android 12 blur RenderEffect,
 * and a clean translucent frosted fallback on Android 8–11.
 * Supports tap selection and horizontal drag-to-scrub with spring physics and haptics.
 */
@Composable
internal fun FloatingTabBar(
    selected: Tab,
    badge: (Tab) -> Int,
    onSelect: (Tab) -> Unit,
    backdropLayer: GraphicsLayer? = null,
    backdropOriginInRoot: Offset = Offset.Zero,
    captureBackdrop: Boolean = false
) {
    val tabs = Tab.values()
    val fit = remember { mutableStateMapOf<Tab, Float>() }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    var barOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var barSizePx by remember { mutableStateOf(IntSize.Zero) }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(tabs.indexOf(selected).coerceAtLeast(0).toFloat()) }
    var lastHapticIndex by remember { mutableIntStateOf(tabs.indexOf(selected).coerceAtLeast(0)) }

    val selectedIdx = tabs.indexOf(selected).coerceAtLeast(0)
    val targetPos = if (isDragging) dragFraction else selectedIdx.toFloat()

    val lensPos by animateFloatAsState(
        targetValue = targetPos,
        animationSpec = if (isDragging) {
            spring(dampingRatio = 0.9f, stiffness = 1800f)
        } else {
            spring(dampingRatio = 0.68f, stiffness = 380f)
        },
        label = "liquidLens"
    )

    val delta = abs(targetPos - lensPos).coerceIn(0f, 1.2f)
    val press = if (isDragging) 1f else 0f
    val lensScaleX = 1f + 0.06f * press + 0.09f * delta
    val lensScaleY = 1f + 0.05f * press - 0.03f * delta

    val isLight = ThemeStore.theme.light
    val isTerminal = ThemeStore.theme == AppTheme.TERMINAL
    val liveGlass = captureBackdrop && backdropLayer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val labelSize = if (ThemeStore.theme == AppTheme.RED_DEAD) 10 else 11
    val shape = RoundedCornerShape(32.dp)
    val pillShape = RoundedCornerShape(28.dp)

    val glassTint = when {
        isLight -> Color.White.copy(alpha = if (liveGlass) 0.58f else 0.88f)
        isTerminal -> Theme.surface.copy(alpha = if (liveGlass) 0.62f else 0.90f)
        else -> Color(0xFF141414).copy(alpha = if (liveGlass) 0.56f else 0.88f)
    }

    val specularDome = if (isLight) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.45f),
                Color.White.copy(alpha = 0.08f),
                Color.Black.copy(alpha = 0.04f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.16f),
                Color.White.copy(alpha = 0.03f),
                Color.Black.copy(alpha = 0.12f)
            )
        )
    }

    val rimBorder = if (isLight) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.95f),
                Color.Black.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.55f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.34f),
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.18f)
            )
        )
    }

    val lensFill = if (isLight) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.92f),
                Color.White.copy(alpha = 0.68f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.22f),
                Theme.accent.copy(alpha = 0.14f)
            )
        )
    }

    val lensRim = if (isLight) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 1f),
                Color.Black.copy(alpha = 0.08f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.42f),
                Theme.accent.copy(alpha = 0.18f)
            )
        )
    }

    val glassEffect: RenderEffect? = if (liveGlass && barSizePx.width > 0 && barSizePx.height > 0) {
        remember(barSizePx, isLight) {
            with(density) {
                val blurPx = 18.dp.toPx()
                val cornerPx = 32.dp.toPx()
                val refractPx = 10.dp.toPx()
                val dispersionPx = 1.6.dp.toPx()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    createLiquidGlassEffect(
                        widthPx = barSizePx.width.toFloat(),
                        heightPx = barSizePx.height.toFloat(),
                        cornerRadiusPx = cornerPx,
                        blurRadiusPx = blurPx,
                        refractStrengthPx = refractPx,
                        dispersionPx = dispersionPx
                    )
                } else {
                    createBackdropBlurEffect(blurPx)
                }
            }
        }
    } else {
        null
    }

    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    barOriginInRoot = coords.positionInRoot()
                    barSizePx = coords.size
                }
                .shadow(
                    elevation = 14.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .clip(shape)
        ) {
            // 1. Live blurred + refracted backdrop captured from the page behind the capsule.
            if (liveGlass && backdropLayer != null) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            clip = true
                            renderEffect = glassEffect
                        }
                        .drawWithContent {
                            val dx = backdropOriginInRoot.x - barOriginInRoot.x
                            val dy = backdropOriginInRoot.y - barOriginInRoot.y
                            translate(left = dx, top = dy) {
                                drawLayer(backdropLayer)
                            }
                        }
                )
            }

            // 2. Frosted glass tint + subtle specular dome sheen.
            Box(
                Modifier
                    .matchParentSize()
                    .background(glassTint)
                    .background(specularDome)
            )

            // 3. Rim border + sliding lens pill + tab items.
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, rimBorder, shape)
                    .padding(4.dp)
            ) {
                val slot = maxWidth / tabs.size
                val slotPx = with(density) { slot.toPx() }.coerceAtLeast(1f)
                val maxIdx = (tabs.size - 1).toFloat()
                val currentSelected by rememberUpdatedState(selected)
                val currentOnSelect by rememberUpdatedState(onSelect)
                val currentSlotPx by rememberUpdatedState(slotPx)

                // Sliding Liquid Glass lens pill behind the active/dragged tab.
                Box(
                    Modifier
                        .graphicsLayer {
                            translationX = lensPos * slotPx
                            scaleX = lensScaleX
                            scaleY = lensScaleY
                            transformOrigin = TransformOrigin.Center
                        }
                        .width(slot)
                        .height(TabHeight)
                        .padding(horizontal = 2.dp)
                        .shadow(
                            elevation = if (isDragging) 8.dp else 4.dp,
                            shape = pillShape,
                            ambientColor = Color.Black.copy(alpha = if (isLight) 0.14f else 0.35f),
                            spotColor = Color.Black.copy(alpha = if (isLight) 0.18f else 0.45f)
                        )
                        .clip(pillShape)
                        .background(lensFill)
                        .border(0.75.dp, lensRim, pillShape)
                )

                val visualSelectedIdx = (if (isDragging) dragFraction else selectedIdx.toFloat())
                    .roundToInt()
                    .coerceIn(0, tabs.lastIndex)

                Row(
                    Modifier
                        .fillMaxWidth()
                        .pointerInput(tabs.size) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isDragging = true
                                    val frac = ((offset.x / currentSlotPx) - 0.5f).coerceIn(0f, maxIdx)
                                    dragFraction = frac
                                    val idx = frac.roundToInt().coerceIn(0, tabs.lastIndex)
                                    lastHapticIndex = idx
                                    if (tabs[idx] != currentSelected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnSelect(tabs[idx])
                                    }
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    val frac = (dragFraction + dragAmount / currentSlotPx).coerceIn(0f, maxIdx)
                                    dragFraction = frac
                                    val idx = frac.roundToInt().coerceIn(0, tabs.lastIndex)
                                    if (idx != lastHapticIndex) {
                                        lastHapticIndex = idx
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnSelect(tabs[idx])
                                    }
                                },
                                onDragEnd = {
                                    val idx = dragFraction.roundToInt().coerceIn(0, tabs.lastIndex)
                                    isDragging = false
                                    dragFraction = idx.toFloat()
                                    currentOnSelect(tabs[idx])
                                },
                                onDragCancel = {
                                    isDragging = false
                                    dragFraction = tabs.indexOf(currentSelected).coerceAtLeast(0).toFloat()
                                }
                            )
                        }
                ) {
                    for ((i, t) in tabs.withIndex()) {
                        val on = i == visualSelectedIdx
                        val n = badge(t)
                        val tint = if (on) Theme.accent else Theme.txt.copy(alpha = if (isLight) 0.82f else 0.9f)
                        Column(
                            Modifier
                                .weight(1f)
                                .height(TabHeight)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (t != selected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    dragFraction = i.toFloat()
                                    onSelect(t)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            BadgedBox(badge = {
                                if (n > 0) {
                                    Badge(containerColor = Theme.accent, contentColor = Theme.onAccent) {
                                        Text(n.toString())
                                    }
                                }
                            }) {
                                TabGlyph(t, tint, t.label)
                            }
                            Spacer(Modifier.height(3.dp))
                            TabLabel(t.label, tint, if (on) FontWeight.SemiBold else FontWeight.Medium, labelSize, fit, t)
                        }
                    }
                }
            }
        }
    }
}

/** One-line tab label. Reports how much it would need to shrink to fit its slot, then scales by the bar-wide minimum so every label has the same size. */
@Composable
private fun TabLabel(
    text: String,
    color: Color,
    weight: FontWeight,
    size: Int,
    fit: MutableMap<Tab, Float>,
    tab: Tab
) {
    T(
        text,
        color,
        size,
        weight,
        maxLines = 1,
        clip = true,
        modifier = Modifier
            .padding(horizontal = 6.dp)
            .layout { m, c ->
                val p = m.measure(c.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                val need = if (p.width > c.maxWidth && p.width > 0) c.maxWidth.toFloat() / p.width else 1f
                if (fit[tab] != need) fit[tab] = need
                val k = fit.values.minOrNull() ?: need
                layout(Math.round(p.width * k), Math.round(p.height * k)) {
                    p.placeWithLayer(0, 0) {
                        scaleX = k
                        scaleY = k
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            }
    )
}
