package com.captaintorch.vault.ui

import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.captaintorch.vault.diag.ErrorLog
import com.captaintorch.vault.nfc.NfcCard
import com.captaintorch.vault.nfc.NfcCardReader
import com.captaintorch.vault.nfc.NfcCardReader.Availability
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the tick stays up before the form is filled. */
private const val DONE_MS = 1150L

/** After this long with no card found, the longer placement hint shows. */
private const val SLOW_HINT_MS = 8_000L
private const val SLOW_HINT = "Nothing yet? The NFC spot is often near the camera or the middle of the back. " +
    "Slide the card slowly around it, and take it out of a thick or metal case."

private enum class Tap { WAITING, READING, DONE }

/** Reads a card held to the back of the phone, showing where to hold it and whether it worked. */
@Composable
internal fun TapCardDialog(open: Boolean, onDismiss: () -> Unit, onOpenSettings: () -> Unit, onCard: (NfcCard) -> Unit) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findActivity() }
    // Starts afresh each time it opens, but keeps showing the result while it closes
    val run = remember { intArrayOf(0, 0) } // [times opened, open now]
    if (open && run[1] == 0) run[0]++
    run[1] = if (open) 1 else 0
    val availability = remember(run[0]) { NfcCardReader.availability(ctx) }
    var error by remember(run[0]) { mutableStateOf<String?>(null) }
    var failures by remember(run[0]) { mutableIntStateOf(0) }
    var card by remember(run[0]) { mutableStateOf<NfcCard?>(null) }
    var reading by remember(run[0]) { mutableStateOf(false) }
    var slowHint by remember(run[0]) { mutableStateOf(false) }
    val view = LocalView.current

    if (open && availability == Availability.READY && activity != null) {
        DisposableEffect(activity) {
            var listening = true
            NfcCardReader.start(activity, onDetected = {
                if (listening && card == null) {
                    reading = true; error = null
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                }
            }) { r ->
                // A read can finish just after the dialog was closed, or twice for one card
                if (listening && card == null) {
                    reading = false
                    r.onSuccess { card = it; error = null; view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
                        .onFailure {
                            ErrorLog.record(ctx, "Tap card (NFC) read", it)
                            error = it.message ?: "Couldn't read the card. Try again."; failures++
                            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                        }
                }
            }
            onDispose {
                listening = false
                NfcCardReader.stop(activity)
            }
        }
        LaunchedEffect(card) { card?.let { delay(DONE_MS); onCard(it) } }
        // Nothing found after a while: say where the NFC spot usually is
        LaunchedEffect(run[0]) { delay(SLOW_HINT_MS); slowHint = true }
    }

    val ready = availability == Availability.READY
    VaultDialog(
        open, onDismiss,
        title = when {
            card != null -> "Card read"
            reading -> "Reading card…"
            ready -> "Hold your card to the phone"
            availability == Availability.OFF -> "NFC is off"
            else -> "No NFC on this phone"
        },
        hero = { TapScene(ready, if (card != null) Tap.DONE else if (reading) Tap.READING else Tap.WAITING, failures) },
        buttons = {
            SoftButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(48.dp)) { Text(if (ready) "Cancel" else "Close") }
            if (availability == Availability.OFF) PrimaryButton(onClick = onOpenSettings, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) { Text("Open settings", maxLines = 1) }
        },
    ) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        if (!ready) {
            Text(
                if (availability == Availability.OFF) "Turn on NFC in Settings, then tap \"Tap card\" again."
                else "This phone can't read cards by tap. Use Scan photo or type the details.",
                color = muted,
            )
            return@VaultDialog
        }
        val hint = "Place it flat on the back and keep it still. If nothing happens, lift it and try nearer the camera."
        Box(Modifier.fillMaxWidth()) {
            // Holds the space, so the window keeps its size when the message changes
            Text(hint, Modifier.alpha(0f).clearAndSetSemantics {})
            Swap(card?.let { "Filling in the card ending ${it.number.takeLast(4)}." to false } ?: (if (reading) "Keep it still for a moment." to false else null) ?: error?.let { it to true } ?: ((if (slowHint) SLOW_HINT else hint) to false), align = Alignment.TopStart) { (text, bad) ->
                Text(
                    text, Modifier.fillMaxWidth().semantics { if (text != hint) liveRegion = LiveRegionMode.Polite },
                    color = if (bad) MaterialTheme.colorScheme.error else muted,
                )
            }
        }
        Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Point(Icons.Outlined.Lock, "No payment is made")
            Point(Icons.Outlined.CreditCard, "Reads only the number and expiry, sometimes the name. The CVV can't be read this way.")
        }
    }
}

@Composable
private fun Point(icon: ImageVector, text: String) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = muted)
        Text(text, style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

/**
 * A card gliding onto the back of a phone and answering with contactless waves. The card is the one thing that moves;
 * the waves start when it lands. When a real card is found it snaps on with a small press and the waves quicken;
 * once read, one wide wave runs out and a tick is drawn. A new failure shakes it.
 */
@Composable
private fun TapScene(active: Boolean, state: Tap, failures: Int) {
    val cs = MaterialTheme.colorScheme
    val x = LocalVaultExtras.current
    val still = remember { !ValueAnimator.areAnimatorsEnabled() }
    val place = remember { Animatable(if (still || !active) 1f else 0f) } // 0 = beside the phone, 1 = on its back
    val wave = remember { Animatable(0f) }
    val tick = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    val press = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }

    LaunchedEffect(active, state) {
        if (!active) return@LaunchedEffect
        when (state) {
            Tap.READING -> coroutineScope {
                launch { place.animateTo(1f, Motion.std(200)) }
                if (still) return@coroutineScope
                launch { press.animateTo(0.93f, Motion.std(110)); press.animateTo(1f, spring(0.5f, 420f)) }
                launch { while (true) { wave.snapTo(0f); wave.animateTo(1f, tween(1250, easing = LinearEasing)) } }
            }
            Tap.DONE -> coroutineScope {
                launch { place.animateTo(1f, Motion.std(200)) }
                launch { wave.animateTo(0f, Motion.std(120)) }
                if (still) { tick.snapTo(1f); return@coroutineScope }
                launch { press.animateTo(1.06f, Motion.std(130)); press.animateTo(1f, spring(0.6f, 380f)) }
                launch { burst.snapTo(0f); burst.animateTo(1f, tween(760, easing = LinearEasing)) }
                launch { delay(60); tick.animateTo(1f, tween(460, easing = LinearEasing)) }
            }
            Tap.WAITING -> Unit
        }
        if (state != Tap.WAITING) return@LaunchedEffect
        tick.snapTo(0f); burst.snapTo(0f); press.snapTo(1f)
        if (still) { wave.snapTo(0.3f); return@LaunchedEffect }
        if (wave.value > 0f) { wave.animateTo(1f, Motion.std(260)); wave.snapTo(0f) } // let the last wave run out
        delay(160)
        while (true) {
            place.animateTo(1f, tween(820, easing = Motion.page))
            wave.snapTo(0f)
            wave.animateTo(1f, tween(2600, easing = LinearEasing))
            wave.snapTo(0f)
            place.animateTo(0f, tween(620, easing = Motion.page))
            delay(420)
        }
    }
    LaunchedEffect(failures) {
        if (failures > 0 && !still) { shake.snapTo(1f); shake.animateTo(0f, tween(420, easing = LinearEasing)) }
    }

    val stage = cs.surfaceContainerHigh // the window's own colour, so the picture has no edge
    val body = lerp(stage, cs.onSurface, if (x.dark) 0.13f else 0.10f)
    val detail = lerp(stage, cs.onSurface, if (x.dark) 0.24f else 0.20f)
    val top = if (x.dark) lerp(cs.primary, Color.Black, 0.38f) else cs.primary
    val bottom = lerp(top, Color.Black, 0.34f)
    val accent = cs.primary
    Box(Modifier.fillMaxWidth().height(196.dp).clipToBounds().clearAndSetSemantics {}, contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.fillMaxWidth().height(196.dp)) {
            // Back of the phone, running off the lower edge
            val w = 122.dp.toPx()
            val left = (size.width - w) / 2
            val y = 22.dp.toPx()
            drawRoundRect(body, Offset(left, y), Size(w, size.height), CornerRadius(24.dp.toPx()))
            val r = 7.dp.toPx()
            for (i in 0..1) drawCircle(detail, r, Offset(left + 20.dp.toPx() + i * 20.dp.toPx(), y + 20.dp.toPx()))
            // Waves spread from under the card, soft fills that thin out
            val c = Offset(size.width / 2, CARD_Y.toPx() + CARD_H.toPx() / 2)
            for (i in 0..2) {
                val p = (wave.value * 2.2f - i * 0.4f).coerceIn(0f, 1f)
                if (p <= 0f || p >= 1f) continue
                val e = Motion.out.transform(p)
                val grow = 46.dp.toPx() * e
                drawRoundRect(
                    accent.copy(alpha = 0.20f * (1f - p)),
                    Offset(c.x - CARD_W.toPx() / 2 - grow, c.y - CARD_H.toPx() / 2 - grow),
                    Size(CARD_W.toPx() + grow * 2, CARD_H.toPx() + grow * 2),
                    CornerRadius(12.dp.toPx() + grow),
                )
            }
            val b = burst.value
            if (b > 0f && b < 1f) {
                val grow = size.width * 0.62f * Motion.out.transform(b)
                drawRoundRect(
                    accent.copy(alpha = 0.45f * (1f - b)),
                    Offset(c.x - CARD_W.toPx() / 2 - grow, c.y - CARD_H.toPx() / 2 - grow),
                    Size(CARD_W.toPx() + grow * 2, CARD_H.toPx() + grow * 2), CornerRadius(12.dp.toPx() + grow),
                )
            }
            drawRect(Brush.verticalGradient(listOf(stage.copy(alpha = 0f), stage), startY = size.height - 44.dp.toPx(), endY = size.height))
        }
        Box(
            Modifier.padding(top = CARD_Y).size(CARD_W, CARD_H).graphicsLayer {
                val away = 1f - place.value
                translationX = away * 92.dp.toPx() + shake.value * kotlin.math.sin(shake.value * 18f) * 7.dp.toPx()
                translationY = away * 10.dp.toPx()
                rotationZ = away * 14f
                val s = press.value + away * 0.06f // nearer to the eye until it touches the phone
                scaleX = s; scaleY = s
                // Appears and leaves by fading, so the window's edge never cuts it
                alpha = if (active) (place.value * 1.8f).coerceIn(0f, 1f) else 0.45f
            }.clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(top, bottom))),
        ) {
            val ink = Color.White
            Box(Modifier.padding(start = 14.dp, top = 16.dp).size(22.dp, 17.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFE9C46A)))
            Icon(Icons.Outlined.Contactless, null, Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 12.dp).size(20.dp), tint = ink.copy(alpha = 0.9f))
            Row(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(4) { Box(Modifier.size(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.75f))) } } }
            }
        }
        // Disc grows in, then the tick is drawn
        Canvas(Modifier.padding(top = CARD_Y + (CARD_H - 56.dp) / 2).size(56.dp)) {
            val t = tick.value
            if (t <= 0f) return@Canvas
            val disc = Motion.out.transform((t / 0.55f).coerceAtMost(1f))
            drawCircle(if (x.dark) cs.primary else Color.White, size.minDimension / 2 * (0.7f + 0.3f * disc), alpha = disc)
            val path = Path().apply { moveTo(size.width * 0.30f, size.height * 0.52f); lineTo(size.width * 0.44f, size.height * 0.66f); lineTo(size.width * 0.71f, size.height * 0.37f) }
            val line = Path()
            PathMeasure().apply { setPath(path, false); getSegment(0f, length * Motion.out.transform(((t - 0.3f) / 0.7f).coerceIn(0f, 1f)), line) }
            if (t > 0.3f) drawPath(line, if (x.dark) cs.onPrimary else cs.primary, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private val CARD_W = 146.dp
private val CARD_H = 92.dp
private val CARD_Y = 72.dp
