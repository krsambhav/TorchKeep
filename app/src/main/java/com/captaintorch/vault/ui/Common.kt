package com.captaintorch.vault.ui

import com.captaintorch.vault.security.AutoLock

import android.app.Activity
import android.content.ClipData
import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

// ── Theme ─────────────────────────────────────────────────────────────────────

val Navy = Color(0xFF2E4A7A)

/** "Classic": captaintorch.in's cream page, navy cards and headings, orange for actions. */
private val ClassicColors = lightColorScheme(
    primary = Navy, onPrimary = Color.White,
    primaryContainer = Color(0xFFEFF3FB), onPrimaryContainer = Color(0xFF1F3357),
    inversePrimary = Color(0xFFA9C2EC),
    secondary = Color(0xFFC2410C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEDD5), onSecondaryContainer = Color(0xFF7C2D12),
    tertiary = Color(0xFFC2410C), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFF7ED), onTertiaryContainer = Color(0xFF7C2D12),
    background = Color(0xFFFBF7F3), onBackground = Color(0xFF111827),
    surface = Color(0xFFFBF7F3), onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFEFF3FB), onSurfaceVariant = Color(0xFF4B5563),
    surfaceTint = Navy,
    inverseSurface = Color(0xFF1F2937), inverseOnSurface = Color(0xFFF9FAFB),
    error = Color(0xFFDC2626), onError = Color.White,
    errorContainer = Color(0xFFFEF2F2), onErrorContainer = Color(0xFF991B1B),
    outline = Color(0xFFD1D5DB), outlineVariant = Color(0xFFE5E7EB),
    scrim = Color.Black,
    surfaceBright = Color.White, surfaceDim = Color(0xFFF0ECE8),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFF3F4F6),
)

/** "Ember": warm dark theme from the site's deep orange and brown shades. */
private val EmberColors = darkColorScheme(
    primary = Color(0xFFFB923C), onPrimary = Color(0xFF1C0F06),
    primaryContainer = Color(0xFF7C2D12), onPrimaryContainer = Color(0xFFFFEDD5),
    inversePrimary = Color(0xFFC2410C),
    secondary = Color(0xFFFB923C), onSecondary = Color(0xFF1C0F06),
    secondaryContainer = Color(0xFF7C2D12), onSecondaryContainer = Color(0xFFFFEDD5),
    tertiary = Color(0xFFFDBA74), onTertiary = Color(0xFF1C0F06),
    tertiaryContainer = Color(0xFF5A2410), onTertiaryContainer = Color(0xFFFFEDD5),
    background = Color(0xFF17110D), onBackground = Color(0xFFFAF5F0),
    surface = Color(0xFF17110D), onSurface = Color(0xFFFAF5F0),
    surfaceVariant = Color(0xFF2E2119), onSurfaceVariant = Color(0xFFC9B8A8),
    surfaceTint = Color(0xFFFB923C),
    inverseSurface = Color(0xFFFAF5F0), inverseOnSurface = Color(0xFF17110D),
    error = Color(0xFFF87171), onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D), onErrorContainer = Color(0xFFFECACA),
    outline = Color(0xFF5A4536), outlineVariant = Color(0xFF3A2A1F),
    scrim = Color.Black,
    surfaceBright = Color(0xFF3A2A1F), surfaceDim = Color(0xFF17110D),
    surfaceContainerLowest = Color(0xFF120D0A), surfaceContainerLow = Color(0xFF1C1510),
    surfaceContainer = Color(0xFF1F1611), surfaceContainerHigh = Color(0xFF221913),
    surfaceContainerHighest = Color(0xFF2E2119),
)

/** Colours the Material scheme has no slot for. */
data class VaultExtras(
    val heroBg: Color,     // balance card / gift card header
    val heroText: Color,
    val heroWarn: Color,   // "expires soon" on the hero card
    val warn: Color,       // "expires soon" on normal surfaces
    val heroBorder: Color,
)

private val ClassicExtras = VaultExtras(
    heroBg = Navy, heroText = Color.White, heroWarn = Color(0xFFFDBA74),
    warn = Color(0xFFC2410C), heroBorder = Color.Transparent,
)
private val EmberExtras = VaultExtras(
    heroBg = Color(0xFF221913), heroText = Color(0xFFFAF5F0), heroWarn = Color(0xFFFDBA74),
    warn = Color(0xFFFDBA74), heroBorder = Color(0xFF3A2A1F),
)

val LocalVaultExtras = staticCompositionLocalOf { ClassicExtras }

@Composable
fun VaultTheme(dark: Boolean, content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalVaultExtras provides if (dark) EmberExtras else ClassicExtras) {
        MaterialTheme(colorScheme = if (dark) EmberColors else ClassicColors, content = content)
    }
}

/** Light/dark choice. Follows the phone until the user taps the toggle, then remembers it. */
object ThemePrefs {
    private const val FILE = "ui"
    private const val KEY = "dark"

    fun isDark(context: Context): Boolean {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (prefs.contains(KEY)) return prefs.getBoolean(KEY, false)
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return night == Configuration.UI_MODE_NIGHT_YES
    }

    fun setDark(context: Context, dark: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY, dark).apply()
    }
}

/** Non-sensitive display preferences (no card data). */
object UiPrefs {
    private const val FILE = "ui"
    private const val COMPACT = "compact_cards"
    private const val AUTO_LOCK = "auto_lock"

    fun autoLock(context: Context): AutoLock =
        AutoLock.fromName(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(AUTO_LOCK, null))

    fun setAutoLock(context: Context, mode: AutoLock) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(AUTO_LOCK, mode.name).apply()
    }

    fun compactCards(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(COMPACT, false)

    fun setCompactCards(context: Context, compact: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(COMPACT, compact).apply()
    }

    /** Card list layout; older installs only had the compact on/off switch. */
    fun cardView(context: Context): CardView {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return p.getString("card_view", null)?.let { n -> CardView.entries.find { it.name == n } }
            ?: if (p.getBoolean(COMPACT, false)) CardView.COMPACT else CardView.CARDS
    }

    fun setCardView(context: Context, view: CardView) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("card_view", view.name).apply()
    }

    fun cardSort(context: Context): CardSort =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("card_sort", null)
            ?.let { n -> CardSort.entries.find { it.name == n } } ?: CardSort.BANK

    fun setCardSort(context: Context, sort: CardSort) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("card_sort", sort.name).apply()
    }
}

// ── Formatting ───────────────────────────────────────────────────────────────

object Fmt {
    private val inr by lazy { android.icu.text.NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")) }
    private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    fun money(v: Double): String {
        val f = inr.clone() as android.icu.text.NumberFormat
        val digits = if (v % 1.0 == 0.0) 0 else 2
        f.minimumFractionDigits = digits; f.maximumFractionDigits = digits
        return f.format(v)
    }

    fun amountPlain(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else "%.2f".format(Locale.US, v)

    fun parseAmount(s: String): Double? =
        s.replace(",", "").replace("₹", "").trim().toDoubleOrNull()?.takeIf { it > 0 }

    fun date(d: LocalDate): String = d.format(dateFmt)

    /** Groups of 4; Amex-style 15 digits as 4-6-5; dashed codes left alone. */
    fun cardNumber(n: String): String = when {
        '-' in n || n.length <= 4 -> n
        n.length == 15 && n.all(Char::isDigit) -> "${n.take(4)} ${n.substring(4, 10)} ${n.substring(10)}"
        else -> n.chunked(4).joinToString(" ")
    }

    fun maskedNumber(n: String): String = "•••• " + n.takeLast(4)
}

fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

// ── Clipboard: marked sensitive (hidden from clipboard previews) and auto-cleared ────

object SecureClipboard {
    private const val LABEL = "TorchKeep"
    private const val CLEAR_AFTER_MS = 45_000L
    private val handler = Handler(Looper.getMainLooper())

    fun copy(context: Context, text: String, what: String) {
        val app = context.applicationContext
        val cm = app.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText(LABEL, text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        cm.setPrimaryClip(clip)
        // Android 13+ shows its own "Copied" chip; older versions need a toast
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(app, "$what copied · clipboard clears in 45s", Toast.LENGTH_SHORT).show()
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            runCatching {
                val d = cm.primaryClipDescription
                if (d == null || d.label == LABEL) cm.clearPrimaryClip()
            }
        }, CLEAR_AFTER_MS)
    }
}

// ── Visual transformations ──────────────────────────────────────────────────

/** Raw digits -> "1234 5678 9012 3456" while typing. */
object CardNumberTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = raw.chunked(4).joinToString(" ")
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                if (offset <= 0) 0 else (offset + (offset - 1) / 4).coerceAtMost(out.length)
            override fun transformedToOriginal(offset: Int): Int =
                (offset - offset / 5).coerceIn(0, raw.length)
        }
        return TransformedText(AnnotatedString(out), mapping)
    }
}

/** Raw "MMYY" -> "MM/YY". */
object ExpiryTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = if (raw.length > 2) raw.take(2) + "/" + raw.drop(2) else raw
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = if (offset <= 2) offset else (offset + 1).coerceAtMost(out.length)
            override fun transformedToOriginal(offset: Int): Int = (if (offset <= 2) offset else offset - 1).coerceIn(0, raw.length)
        }
        return TransformedText(AnnotatedString(out), mapping)
    }
}

// ── Date picker field ────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpiryPickerField(
    value: LocalDate?,
    onChange: (LocalDate?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    emptyText: String = "Not set",
) {
    var open by remember { mutableStateOf(false) }
    OutlinedCard(onClick = { open = true }, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.DateRange, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value?.let(Fmt::date) ?: emptyText, style = MaterialTheme.typography.bodyLarge)
            }
            if (value != null) IconButton(onClick = { onChange(null) }) { Icon(Icons.Default.Clear, "Clear date") }
        }
    }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (value ?: LocalDate.now().plusYears(1)).toUtcMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(it.toUtcDate()) }
                    open = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
}
