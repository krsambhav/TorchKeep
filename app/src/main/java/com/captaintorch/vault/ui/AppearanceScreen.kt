@file:OptIn(ExperimentalMaterial3Api::class)

package com.captaintorch.vault.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Theme, accent, font and text size. Every change is applied at once and spreads from the tapped control. */
@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val a = LocalAppearance.current
    val ripple = LocalThemeRipple.current
    val scope = rememberCoroutineScope()
    fun change(apply: () -> Unit) { scope.launch { ripple.change(apply) } }

    Scaffold(
        topBar = {
            VaultTopBar(
                title = { Text("Appearance") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        ) {
            Heading("Theme", top = 4.dp)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ThemeChoice.entries.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { t -> ThemeTile(t, a, Modifier.weight(1f)) { if (a.theme != t) change { a.pickTheme(t) } } }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            AnimatedVisibility(
                a.theme == ThemeChoice.SYSTEM,
                enter = expandVertically(Motion.std(240)) + fadeIn(Motion.std(240)),
                exit = shrinkVertically(Motion.std(180)) + fadeOut(Motion.std(120)),
            ) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Labelled("When the phone is light") {
                        Segmented(ThemeChoice.lights.map { Segment(it, it.label) }, a.light, { v -> if (v != a.light) change { a.pickLight(v) } }, Modifier.fillMaxWidth())
                    }
                    Labelled("When the phone is dark") {
                        Segmented(ThemeChoice.darks.map { Segment(it, it.label) }, a.dark, { v -> if (v != a.dark) change { a.pickDark(v) } }, Modifier.fillMaxWidth())
                    }
                }
            }

            Heading("Accent")
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
                AccentChoice.entries.forEach { c -> AccentDot(c, c == a.accent) { if (a.accent != c) change { a.pickAccent(c) } } }
            }

            Heading("Font")
            Panel(Modifier.fillMaxWidth().selectableGroup()) {
                FontChoice.entries.forEach { f -> FontRow(f, f == a.font) { if (a.font != f) change { a.pickFont(f) } } }
            }

            Heading("Text size")
            Segmented(TextSize.entries.map { Segment(it, it.label) }, a.size, { v -> if (v != a.size) change { a.pickSize(v) } }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Heading(text: String, top: androidx.compose.ui.unit.Dp = 22.dp) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = top, bottom = 10.dp))
}

@Composable
private fun Labelled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/** Small drawing of the list screen in the theme's real colours. */
@Composable
private fun ThemeTile(t: ThemeChoice, a: Appearance, modifier: Modifier, onClick: () -> Unit) {
    val selected = a.theme == t
    val source = remember { MutableInteractionSource() }
    val x = LocalVaultExtras.current
    val bg = shade(if (selected) x.fillStrong else x.fillStrong.copy(alpha = 0f))
    Column(
        modifier.pressScale(source).clip(RoundedCornerShape(16.dp)).background(bg)
            .selectable(selected, source, indication = null, role = Role.RadioButton, onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val first = Palettes.of(if (t == ThemeChoice.SYSTEM) a.light else t)
        val second = if (t == ThemeChoice.SYSTEM) Palettes.of(a.dark) else null
        val accent = a.accent
        Canvas(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(11.dp))) {
            preview(first, accent)
            second?.let { clipRect(left = size.width / 2) { preview(it, accent) } }
        }
        Text(
            t.label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 7.dp, bottom = 3.dp),
        )
    }
}

private fun DrawScope.preview(p: Palette, accent: AccentChoice) {
    val u = size.width / 20f
    fun bar(c: androidx.compose.ui.graphics.Color, x: Float, y: Float, w: Float, h: Float, r: Float = h / 2) =
        drawRoundRect(c, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))
    drawRect(p.bg)
    // Keeps the edge of a pale theme visible on a pale page
    drawRect(p.fill, alpha = 0.45f)
    bar(p.text.copy(alpha = 0.8f), 2.5f, 2.6f, 7f, 1.3f)
    bar(p.accent(accent), 2.5f, 5.6f, 15f, 7f, 1.4f)
    bar(p.onAccent.copy(alpha = 0.75f), 4.2f, 9.9f, 5f, 1f)
    bar(p.muted.copy(alpha = 0.55f), 2.5f, 14.4f, 15f, 1.2f)
    bar(p.muted.copy(alpha = 0.35f), 2.5f, 17f, 10f, 1.2f)
}

@Composable
private fun AccentDot(c: AccentChoice, selected: Boolean, onClick: () -> Unit) {
    val p = Palettes.of(LocalAppearance.current.resolved(androidx.compose.foundation.isSystemInDarkTheme()))
    val source = remember { MutableInteractionSource() }
    val check by animateFloatAsState(if (selected) 1f else 0f, Motion.quick(), label = "accent")
    // 40 dp target around a 32 dp dot
    Box(
        Modifier.size(40.dp).pressScale(source, 0.92f)
            .selectable(selected, source, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = c.label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).background(p.accent(c), CircleShape), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Rounded.Check, null, tint = p.onAccent,
                modifier = Modifier.size(18.dp).graphicsLayer { alpha = check; scaleX = 0.7f + 0.3f * check; scaleY = scaleX },
            )
        }
    }
}

@Composable
private fun FontRow(f: FontChoice, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val x = LocalVaultExtras.current
    val bg = shade(if (selected) x.fill else x.fill.copy(alpha = 0f))
    val check by animateFloatAsState(if (selected) 1f else 0f, Motion.quick(), label = "fontCheck")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).background(bg)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(f.label, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = f.family()))
            Text("4111 2345 · ₹2,500", style = MaterialTheme.typography.bodySmall.copy(fontFamily = f.family()), color = cs.onSurfaceVariant)
        }
        Icon(Icons.Rounded.Check, null, tint = cs.primary, modifier = Modifier.size(20.dp).graphicsLayer { alpha = check; scaleX = 0.7f + 0.3f * check; scaleY = scaleX })
    }
}
