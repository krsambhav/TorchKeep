package com.captaintorch.vault.ui

import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import android.os.Build
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

// ── Press feedback ───────────────────────────────────────────────────────────

/** Sinks slightly while pressed, so a tap is answered before anything else happens. */
fun Modifier.pressScale(source: MutableInteractionSource, to: Float = 0.97f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) to else 1f, Motion.std(if (pressed) 110 else 180), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}

/** Tap target with the press feedback and no ink splash; for things that already look like an object, such as a card. */
fun Modifier.pressable(to: Float = 0.98f, label: String? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    pressScale(source, to).clickable(source, indication = null, onClickLabel = label, onClick = onClick)
}

/** A colour that eases between states of a control but switches at once with the theme, so the ripple's edge stays clean. */
@Composable
fun shade(target: Color, ms: Int = 160): Color =
    key(LocalVaultExtras.current, MaterialTheme.colorScheme.primary) { animateColorAsState(target, Motion.std(ms), label = "shade").value }

/** Top bar on the page colour. The Material bar fades its own background, which would lag behind a theme change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultTopBar(title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {}) {
    Box(Modifier.background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = title, navigationIcon = navigationIcon, actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
        )
    }
}

/** True when the text is large for the width of the screen: rows then drop their small icons so the words still fit. */
@Composable
fun isTight(): Boolean {
    val c = LocalConfiguration.current
    return c.screenWidthDp / (c.fontScale * LocalAppearance.current.size.scale) < 350f
}

/** Width of [text] on one line, for deciding what fits beside it. */
@Composable
fun textWidth(text: String, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer(1)
    val density = LocalDensity.current
    return remember(text, style, density) { with(density) { measurer.measure(text, style, softWrap = false, maxLines = 1, density = density).size.width.toDp() } }
}

/** Keeps the phone's text scale from growing past [max] where the space is fixed, such as on a card face. */
@Composable
fun CapTextScale(max: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    val limit = max / LocalAppearance.current.size.scale
    CompositionLocalProvider(LocalDensity provides if (d.fontScale > limit) Density(d.density, limit) else d, content = content)
}

// ── Surfaces ─────────────────────────────────────────────────────────────────

/** Group of related content: a quiet filled block, no border. */
@Composable
fun Panel(
    modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    if (onClick == null) {
        Surface(modifier, shape, color) { Column(content = content) }
    } else {
        val source = remember { MutableInteractionSource() }
        Surface(onClick, modifier.pressScale(source, 0.985f), shape = shape, color = color, interactionSource = source) { Column(content = content) }
    }
}

// ── Buttons ──────────────────────────────────────────────────────────────────

@Composable
fun PrimaryButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val cs = MaterialTheme.colorScheme
    Button(
        onClick, modifier.heightIn(min = 48.dp).pressScale(source), enabled, MaterialTheme.shapes.medium,
        ButtonDefaults.buttonColors(
            containerColor = if (danger) cs.error else cs.primary, contentColor = if (danger) cs.onError else cs.onPrimary,
            disabledContainerColor = LocalVaultExtras.current.fill, disabledContentColor = cs.onSurfaceVariant,
        ),
        elevation = null, contentPadding = contentPadding, interactionSource = source, content = content,
    )
}

/** Secondary action: neutral fill. */
@Composable
fun SoftButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp), content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val cs = MaterialTheme.colorScheme
    Button(
        onClick, modifier.heightIn(min = 44.dp).pressScale(source), enabled, MaterialTheme.shapes.medium,
        ButtonDefaults.buttonColors(
            containerColor = LocalVaultExtras.current.fill, contentColor = cs.onSurface,
            disabledContainerColor = LocalVaultExtras.current.fill, disabledContentColor = cs.onSurfaceVariant,
        ),
        elevation = null, contentPadding = contentPadding, interactionSource = source, content = content,
    )
}

/** One choice out of a scrolling row. */
@Composable
fun ChoicePill(selected: Boolean, label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val bg = shade(if (selected) cs.primary else LocalVaultExtras.current.fill)
    val fg = shade(if (selected) cs.onPrimary else cs.onSurface)
    Box(
        Modifier.pressScale(source).height(38.dp).clip(RoundedCornerShape(50)).background(bg)
            .selectable(selected, source, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

class Segment<T>(val value: T, val label: String, val icon: ImageVector? = null)

/** Small fixed set of choices with a sliding selection. Icon segments read [Segment.label] aloud. */
@Composable
fun <T> Segmented(options: List<Segment<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, height: Dp = 40.dp) {
    val cs = MaterialTheme.colorScheme
    val x = LocalVaultExtras.current
    val index = options.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    val pos by animateFloatAsState(index.toFloat(), Motion.quick(), label = "segment")
    val thumb = if (x.dark) x.fillStrong else cs.surfaceBright
    Row(
        modifier.height(height).clip(RoundedCornerShape(12.dp)).background(cs.surfaceVariant).padding(3.dp)
            .drawBehind {
                val w = size.width / options.size
                val r = CornerRadius(9.dp.toPx())
                val at = Offset(if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - w * (pos + 1) else w * pos, 0f)
                if (!x.dark) drawRoundRect(Color.Black.copy(alpha = 0.07f), at + Offset(0f, 1.dp.toPx()), Size(w, size.height), r)
                drawRoundRect(thumb, at, Size(w, size.height), r)
            }
            .selectableGroup(),
    ) {
        options.forEach { o ->
            val on = o.value == selected
            val fg = shade(if (on) cs.onSurface else cs.onSurfaceVariant)
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .selectable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(o.value) },
                contentAlignment = Alignment.Center,
            ) {
                if (o.icon != null) Icon(o.icon, o.label, Modifier.size(20.dp), tint = fg)
                else Text(o.label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun VaultSwitch(checked: Boolean, onChange: (Boolean) -> Unit, label: String) {
    val cs = MaterialTheme.colorScheme
    Switch(
        checked, onChange, Modifier.semantics { contentDescription = label },
        colors = SwitchDefaults.colors(
            checkedThumbColor = cs.onPrimary, checkedTrackColor = cs.primary,
            uncheckedThumbColor = cs.onSurfaceVariant, uncheckedTrackColor = LocalVaultExtras.current.fillStrong, uncheckedBorderColor = Color.Transparent,
        ),
    )
}

// ── Text field: filled, focus shown by a deeper fill ──────────────────────────

@Composable
fun VaultField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    shape: Shape = RoundedCornerShape(12.dp),
) {
    val cs = MaterialTheme.colorScheme
    val x = LocalVaultExtras.current
    val onDialog = LocalOnDialog.current && x.dark
    val rest = if (onDialog) x.fill.compositeOver(cs.surfaceContainerHigh) else cs.surfaceVariant
    val focus = if (onDialog) x.fillStrong.compositeOver(cs.surfaceContainerHigh) else x.fieldFocus
    // Material eases the field's colours; keyed so a theme change doesn't wait for that
    key(LocalVaultExtras.current) { TextField(
        value, onValueChange, modifier, textStyle = textStyle, label = label, placeholder = placeholder, leadingIcon = leadingIcon,
        trailingIcon = trailingIcon, supportingText = supportingText, isError = isError, visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine, minLines = minLines, maxLines = maxLines, shape = shape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = focus, unfocusedContainerColor = rest,
            errorContainerColor = cs.errorContainer, disabledContainerColor = cs.surfaceVariant,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
            focusedLabelColor = cs.onSurfaceVariant, cursorColor = cs.primary,
        ),
    ) }
}

@Composable
fun VaultMenu(expanded: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded, onDismiss, modifier, shape = RoundedCornerShape(14.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 0.dp, shadowElevation = 6.dp, content = content,
    )
}

// ── Dialog ───────────────────────────────────────────────────────────────────

/** Counts open dialogs so the app behind them can soften. */
class ModalState { var count by mutableIntStateOf(0) }
val LocalModalState = staticCompositionLocalOf { ModalState() }

/** False while the lock screen covers the app (screens stay composed so a half-filled form survives). */
val LocalVaultActive = androidx.compose.runtime.compositionLocalOf { true }

/** Softens and dims everything inside it, status bar area included, while a [VaultDialog] is open. */
@Composable
fun ModalBackdrop(content: @Composable () -> Unit) {
    val modal = remember { ModalState() }
    val open = modal.count > 0
    val soften by animateFloatAsState(if (open) 1f else 0f, Motion.std(if (open) 240 else 170), label = "soften")
    val scrim = if (LocalVaultExtras.current.dark) 0.55f else 0.34f
    CompositionLocalProvider(LocalModalState provides modal) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                if (soften > 0f) drawRect(Color.Black, alpha = scrim * soften)
            }.graphicsLayer {
                if (soften > 0f && Build.VERSION.SDK_INT >= 31) {
                    val r = 7.dp.toPx() * soften
                    renderEffect = BlurEffect(r, r, TileMode.Clamp)
                }
            },
        ) { content() }
    }
}

/** True inside a dialog, whose lighter surface needs a lighter field to stand out from it. */
private val LocalOnDialog = staticCompositionLocalOf { false }

/**
 * Centred dialog that animates both ways: pass [open] and keep calling it, instead of removing it from the tree.
 * The content is dropped once the closing animation has finished, so fields start empty next time.
 */
@Composable
fun VaultDialog(
    open: Boolean,
    onDismiss: () -> Unit,
    title: String,
    icon: ImageVector? = null,
    /** Picture across the top, edge to edge; left out when the screen is too short for it. */
    hero: (@Composable () -> Unit)? = null,
    buttons: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val modal = LocalModalState.current
    DisposableEffect(open) {
        if (open) modal.count++
        onDispose { if (open) modal.count-- }
    }
    val state = remember { MutableTransitionState(false) }
    state.targetState = open
    if (state.isIdle && !state.currentState) return
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val dark = LocalVaultExtras.current.dark
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                // The app draws the scrim (it reaches behind the status bar, which this window doesn't) and the movement is drawn here.
                w.setDimAmount(0f)
                w.setWindowAnimations(0)
                // A dialog is its own window: give it the main window's tapjacking filter and, on Android 14+,
                // keep apps with accessibility access (other than real assistive tools) from reading it.
                w.decorView.filterTouchesWhenObscured = true
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    w.decorView.setAccessibilityDataSensitive(android.view.View.ACCESSIBILITY_DATA_SENSITIVE_YES)
                }
                WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
            }
        }
        val t = rememberTransition(state, label = "dialog")
        val p by t.animateFloat({ if (targetState) Motion.std(240) else Motion.std(170) }, label = "p") { if (it) 1f else 0f }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(onDismiss) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.changes.all { it.pressed && !it.previousPressed }) onDismiss() } } },
            )
            Surface(
                Modifier.safeDrawingPadding().padding(24.dp).widthIn(max = 420.dp).fillMaxWidth()
                    .graphicsLayer { alpha = p; val s = 0.95f + 0.05f * p; scaleX = s; scaleY = s },
                shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                val short = LocalConfiguration.current.screenHeightDp < 480
                Column { if (hero != null && !short) hero()
                Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        icon?.let { Icon(it, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (hero == null) Text(title, style = MaterialTheme.typography.titleLarge)
                        else Swap(title, align = Alignment.CenterStart) { Text(it, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge) } // its title follows what is happening
                    }
                    val scroll: ScrollState = rememberScrollState()
                    Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(top = 10.dp, bottom = 14.dp)) {
                        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium, LocalOnDialog provides true) { content() }
                    }
                    if (buttons != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically, buttons)
                }
                }
            }
        }
    }
}

// ── Entrance ─────────────────────────────────────────────────────────────────

/** One entrance for a whole list: the first few rows rise in as a wave, the rest arrive with the last of them. */
class ListEntrance { internal val clock = Animatable(0f) }

@Composable
fun rememberListEntrance(start: Boolean): ListEntrance {
    val e = remember { ListEntrance() }
    LaunchedEffect(start) { if (start && e.clock.value < 1f) e.clock.animateTo(1f, androidx.compose.animation.core.tween(460, easing = androidx.compose.animation.core.LinearEasing)) }
    return e
}

/** Gaps shrink down the list (0, 55, 95, 125, 145 ms) so it reads as one movement. */
private val STEPS = floatArrayOf(0f, 55f, 95f, 125f, 145f, 160f)

fun Modifier.enterIn(e: ListEntrance, index: Int): Modifier = graphicsLayer {
    val ms = e.clock.value * 460f
    if (ms >= 460f) return@graphicsLayer
    val p = Motion.out.transform(((ms - STEPS[index.coerceIn(0, STEPS.lastIndex)]) / 300f).coerceIn(0f, 1f))
    alpha = p
    translationY = (1f - p) * 14.dp.toPx()
}

/** Keeps showing the last value while a page slides away after its item was deleted. */
@Composable
fun <T : Any> Held(value: T?, onMissing: () -> Unit, content: @Composable (T) -> Unit) {
    var last by remember { mutableStateOf(value) }
    if (value != null && value != last) last = value
    val v = value ?: last
    if (v != null) content(v) else LaunchedEffect(Unit) { onMissing() }
}
