package com.captaintorch.vault.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.hypot
import kotlin.math.max

/**
 * Changes the look with a circle that grows from the control that was tapped: a picture of the old look stays on
 * top, the new look is applied underneath, and a widening hole in the picture uncovers it.
 * The picture lives in memory only and is dropped when the animation ends or the vault locks.
 */
class ThemeRipple {
    internal var snapshot by mutableStateOf<ImageBitmap?>(null)
    internal val progress = Animatable(0f)
    internal var center = Offset.Zero
    internal var lastTouch = Offset.Unspecified
    internal var layer: GraphicsLayer? = null

    suspend fun change(apply: () -> Unit) {
        val source = layer
        // "Remove animations" in Android settings, or a change while one is still running: just switch.
        if (!ValueAnimator.areAnimatorsEnabled() || source == null || source.size.width == 0 || snapshot != null) { apply(); return }
        val picture = runCatching { source.toImageBitmap() }.getOrNull()
        if (picture == null) { apply(); return }
        center = if (lastTouch == Offset.Unspecified) Offset(picture.width / 2f, picture.height / 2f) else lastTouch
        progress.snapTo(0f)
        snapshot = picture
        apply()
        try {
            progress.animateTo(1f, tween(460, easing = Motion.reveal))
        } finally {
            snapshot = null
        }
    }

    fun clear() { snapshot = null }
}

val LocalThemeRipple = staticCompositionLocalOf { ThemeRipple() }

@Composable
fun ThemeRippleHost(ripple: ThemeRipple, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    ripple.layer = layer
    val hole = remember { Path() }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(ripple) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.type == PointerEventType.Press) e.changes.firstOrNull()?.let { ripple.lastTouch = it.position }
                    }
                }
            }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                val picture = ripple.snapshot ?: return@drawWithContent
                val c = ripple.center
                val reach = hypot(max(c.x, size.width - c.x), max(c.y, size.height - c.y)) + 2f
                val r = max(0.1f, reach * ripple.progress.value)
                hole.rewind()
                hole.addOval(Rect(c.x - r, c.y - r, c.x + r, c.y + r))
                clipPath(hole, ClipOp.Difference) { drawImage(picture) }
            },
    ) { content() }
}
