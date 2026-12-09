package org.schabi.newpipe.ui.theme

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.min

/**
 * Rounded rectangle with "continuous" corners (a squircle-like curve), as on iOS: the curve
 * eases into the straight edge instead of meeting it abruptly, which reads as softer and more
 * polished than a plain circular corner of the same size.
 */
class SmoothCornerShape(private val radius: Dp, private val smoothing: Float = 0.6f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val maxR = min(size.width, size.height) / 2f
        val r = with(density) { radius.toPx() }.coerceAtMost(maxR)
        // the curve starts further along the edge than a circular arc would
        val p = (r * (1f + smoothing)).coerceAtMost(maxR)
        // control points close to the corner keep the curvature continuous at the edges
        val c = p * 0.36f
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(p, 0f)
            lineTo(w - p, 0f)
            cubicTo(w - c, 0f, w, c, w, p)
            lineTo(w, h - p)
            cubicTo(w, h - c, w - c, h, w - p, h)
            lineTo(p, h)
            cubicTo(c, h, 0f, h - c, 0f, h - p)
            lineTo(0f, p)
            cubicTo(0f, c, c, 0f, p, 0f)
            close()
        }
        return Outline.Generic(path)
    }
}

/** Springy press: the element dips slightly while pressed and bounces back on release. */
fun Modifier.springPress(interactionSource: MutableInteractionSource, pressedScale: Float = 0.95f) =
    composed {
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) pressedScale else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
            label = "pressScale"
        )
        graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }

/**
 * Click with a springy press, a ripple clipped to the element and a light haptic tick.
 * Haptics follow the system "touch feedback" setting.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.polishedClickable(
    label: String? = null,
    role: Role = Role.Button,
    pressedScale: Float = 0.95f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) = composed {
    val interaction = remember { MutableInteractionSource() }
    val view = LocalView.current
    this
        .springPress(interaction, pressedScale)
        .combinedClickable(
            interactionSource = interaction,
            indication = ripple(),
            role = role,
            onClickLabel = label,
            onLongClick = onLongClick?.let { lc ->
                {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    lc()
                }
            },
            onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onClick()
            }
        )
}

/** Soft moving sheen for placeholders while content loads. */
fun Modifier.shimmer(shape: Shape) = composed {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val highlight = MaterialTheme.colorScheme.surfaceBright
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)),
        label = "shimmerX"
    )
    background(
        brush = Brush.linearGradient(
            colors = listOf(base, highlight.copy(alpha = 0.55f), base),
            start = Offset(x * 600f - 300f, 0f),
            end = Offset(x * 600f, 0f)
        ),
        shape = shape
    )
}

@Composable
fun SkeletonBox(modifier: Modifier, shape: Shape) {
    Box(modifier.shimmer(shape))
}
