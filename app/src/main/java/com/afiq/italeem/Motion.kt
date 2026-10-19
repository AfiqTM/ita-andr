@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.afiq.italeem

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch

// iOS-style motion, shared by the whole app.
//
//  * Screens push in from the right while the screen below slides left by a third of the width (UINavigationController);
//    going back reverses it. ~0.38 s with a long, soft landing.
//  * Pressing a row / card dims it for a moment instead of the Material ripple (UIKit's highlighted state).

object IosMotion {
    /** Strong ease-out: quick start, long soft landing, like a UINavigationController push */
    private val easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    private const val MS = 380

    private fun spec() = tween<IntOffset>(MS, easing = easing)

    val push: () -> EnterTransition = { slideInHorizontally(spec()) { it } }
    val pushUnder: () -> ExitTransition = { slideOutHorizontally(spec()) { -it / 3 } }
    val popUnder: () -> EnterTransition = { slideInHorizontally(spec()) { -it / 3 } }
    val pop: () -> ExitTransition = { slideOutHorizontally(spec()) { it } }
}

/** Replaces the ripple everywhere `clickable` is used with the default indication: the pressed row dims, then eases back. */
object IosPress : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource)
    override fun equals(other: Any?): Boolean = other === IosPress
    override fun hashCode(): Int = System.identityHashCode(this)
}

private class PressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val level = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var down = 0
            source.interactions.collect { i ->
                when (i) {
                    is PressInteraction.Press -> { down++; launch { level.animateTo(1f, tween(50)) } }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        down = maxOf(0, down - 1)
                        if (down == 0) launch { level.animateTo(0f, tween(260)) }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val v = level.value
        if (v > 0f) drawRect(Theme.txt.copy(alpha = 0.09f * v))
    }
}
