package com.captaintorch.vault.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.captaintorch.vault.BuildConfig
import com.captaintorch.vault.diag.ErrorLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** More → Debug logs: failures from the last 24 hours, to copy, share or email with a bug report. */
@Composable
internal fun DebugLogScreen(onBack: () -> Unit, onExternalLaunch: () -> Unit, onToast: (String) -> Unit) {
    val ctx = LocalContext.current
    var entries by remember { mutableStateOf(ErrorLog.entries(ctx).reversed()) }
    var confirmClear by remember { mutableStateOf(false) }
    val time = remember { SimpleDateFormat("d MMM, HH:mm:ss", Locale.getDefault()) }

    Scaffold(
        topBar = {
            VaultTopBar(
                title = { Text("Debug logs") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "about") {
                Text(
                    "Errors from the last 24 hours, kept only on this phone. Each one has only what failed and where in " +
                        "the app's code. Never card numbers, CVVs, codes, PINs, names, notes or anything you typed.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "actions") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val any = entries.isNotEmpty()
                    TextButton(enabled = any, onClick = {
                        if (openBugReport(ctx, debugLogReport(ctx, entries))) onExternalLaunch() else onToast("No email app found. Write to $SUPPORT_EMAIL")
                    }) { Text("Email") }
                    TextButton(enabled = any, onClick = {
                        runCatching {
                            ctx.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, debugLogReport(ctx, entries)),
                                    "Share debug log",
                                ),
                            )
                        }.onSuccess { onExternalLaunch() }
                    }) { Text("Share") }
                    TextButton(enabled = any, onClick = {
                        ctx.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("TorchKeep debug log", debugLogReport(ctx, entries)))
                        if (Build.VERSION.SDK_INT < 33) onToast("Debug log copied")
                    }) { Text("Copy") }
                    TextButton(enabled = any, onClick = { confirmClear = true }) { Text("Clear") }
                }
            }
            if (entries.isEmpty()) item(key = "empty") {
                Text(
                    "No errors in the last 24 hours.",
                    Modifier.padding(top = 24.dp).fillMaxWidth(),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(entries, key = { "${it.at}-${it.where}-${it.text.hashCode()}" }) { e ->
                Panel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(e.where, style = MaterialTheme.typography.titleSmall)
                        Text(time.format(Date(e.at)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (e.text.isNotEmpty()) SelectionContainer {
                            Text(
                                e.text,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    VaultDialog(
        confirmClear, { confirmClear = false }, "Clear debug logs?",
        buttons = {
            TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            PrimaryButton(onClick = {
                ErrorLog.clear(ctx)
                entries = emptyList()
                confirmClear = false
            }) { Text("Clear") }
        },
    ) {
        Text("The errors listed here are deleted from this phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Header (app, device) plus the entries, newest first. Same privacy as [ErrorLog]. */
internal fun debugLogReport(ctx: Context, entries: List<ErrorLog.Entry> = ErrorLog.entries(ctx).reversed()): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
    return buildString {
        append("TorchKeep ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})\n")
        append("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        append("${entries.size} error${if (entries.size == 1) "" else "s"} in the last 24 hours\n")
        entries.forEach { e ->
            append("\n[${fmt.format(Date(e.at))}] ${e.where}\n")
            if (e.text.isNotEmpty()) append(e.text).append('\n')
        }
    }
}
