package com.captaintorch.vault.ui

import com.captaintorch.vault.security.AutoLock
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.ClipData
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
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    private const val PREFS = "clip"
    private const val KEY_CLEAR_AT = "clear_at"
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
        val at = System.currentTimeMillis() + CLEAR_AFTER_MS
        // Two timers: this one while the app is running, and a system alarm in case Android
        // closes the app before it fires. Only the time is stored, never what was copied.
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_CLEAR_AT, at).apply()
        runCatching {
            val am = app.getSystemService(AlarmManager::class.java)
            if (com.captaintorch.vault.reminder.Reminders.exactAllowed(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(app))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(app))
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ clear(app) }, CLEAR_AFTER_MS)
    }

    private fun alarm(app: Context) = PendingIntent.getBroadcast(
        app, 7, Intent(app, ClipClearReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Clears TorchKeep's copy, if one is still due to be cleared. */
    fun clear(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_CLEAR_AT)) return
        prefs.edit().remove(KEY_CLEAR_AT).apply()
        handler.removeCallbacksAndMessages(null)
        runCatching { app.getSystemService(AlarmManager::class.java).cancel(alarm(app)) }
        runCatching {
            val cm = app.getSystemService(ClipboardManager::class.java)
            // In the background Android hides the clip's label (null): clear anyway, it is most likely ours.
            val d = cm.primaryClipDescription
            if (d == null || d.label == LABEL) cm.clearPrimaryClip()
        }
    }

    /** On app start: clear a copy whose 45 s ran out while the app was closed. */
    fun clearIfOverdue(context: Context) {
        val at = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_CLEAR_AT, Long.MAX_VALUE)
        if (System.currentTimeMillis() >= at) clear(context)
    }
}

class ClipClearReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = SecureClipboard.clear(context)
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
    Panel(modifier.fillMaxWidth(), onClick = { open = true }, color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.DateRange, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    value?.let(Fmt::date) ?: emptyText, style = MaterialTheme.typography.bodyLarge,
                    color = if (value != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (value != null) IconButton(onClick = { onChange(null) }) { Icon(Icons.Rounded.Clear, "Clear date") }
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
