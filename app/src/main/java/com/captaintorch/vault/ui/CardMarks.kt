package com.captaintorch.vault.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.captaintorch.vault.R
import com.captaintorch.vault.data.Network

@Composable
internal fun NetworkMark(network: Network, light: Boolean, animate: Boolean, compact: Boolean = false) {
    val frame = if (compact) Modifier.padding(4.dp).size(31.dp, 18.dp) else Modifier.size(78.dp, 36.dp)
    Box(frame, contentAlignment = Alignment.CenterEnd) {
        RevealMark(network, animate) { n ->
            val id = when (n) {
                Network.VISA -> R.drawable.network_visa
                Network.MASTERCARD -> R.drawable.network_mastercard
                Network.AMEX -> R.drawable.network_american_express
                Network.DINERS -> R.drawable.network_diners
                Network.JCB -> R.drawable.network_jcb
                Network.RUPAY -> if (light) R.drawable.network_rupay else R.drawable.network_rupay_light
                Network.DISCOVER -> if (light) R.drawable.network_discover else R.drawable.network_discover_light
                Network.UNKNOWN -> return@RevealMark
            }
            val tint = if (!light && (n == Network.VISA || n == Network.AMEX)) whiteInk else null
            Image(painterResource(id), n.label, colorFilter = tint)
        }
    }
}

private val whiteInk = ColorFilter.tint(Color.White)

private fun bankFilter(id: Int, light: Boolean): ColorFilter? = when (id) {
    // Single-colour symbols that would otherwise merge into their own brand gradient.
    R.drawable.bank_in_axis, R.drawable.bank_in_indus, R.drawable.bank_in_yes,
    R.drawable.bank_in_sbm, R.drawable.bank_in_rbl, R.drawable.bank_in_cub,
    R.drawable.bank_in_federal, R.drawable.bank_in_sib, R.drawable.bank_in_utkarsh,
    R.drawable.bank_in_iob, R.drawable.bank_in_slice, R.drawable.bank_in_cbi,
    R.drawable.bank_extra_dlxb, R.drawable.bank_extra_psib ->
        if (light) null else whiteInk
    else -> null
}

@Composable
internal fun BankMark(logo: Int?, light: Boolean, animate: Boolean) {
    RevealMark(logo, animate) { id ->
        if (id != null) Image(
            painterResource(id), null, Modifier.padding(end = 10.dp).size(40.dp, 34.dp),
            colorFilter = bankFilter(id, light),
        )
    }
}

/** Settle into place once per brand change, following the system animation scale. */
@Composable
private fun <T> RevealMark(key: T, animate: Boolean, content: @Composable (T) -> Unit) {
    if (!animate) {
        content(key)
        return
    }
    AnimatedContent(
        targetState = key,
        transitionSpec = {
            val enter = fadeIn(tween(190, easing = Motion.reveal)) +
                slideInVertically(Motion.std(265)) { it / 6 }
            val exit = fadeOut(tween(105)) + slideOutVertically(Motion.std(145)) { -it / 9 }
            enter.togetherWith(exit) using null
        },
        contentAlignment = Alignment.CenterEnd,
        label = "Card mark",
    ) { item ->
        val focus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val softness = transition.animateFloat(
                transitionSpec = { Motion.std(if (targetState == EnterExitState.Visible) 245 else 120) },
                label = "Logo focus",
            ) { if (it == EnterExitState.Visible) 0f else 1f }
            Modifier.graphicsLayer {
                val radius = 3.dp.toPx() * softness.value
                renderEffect = if (radius > 0.25f) BlurEffect(radius, radius) else null
            }
        } else Modifier
        Box(focus) { content(item) }
    }
}
