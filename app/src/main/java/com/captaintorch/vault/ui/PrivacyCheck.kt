@file:OptIn(ExperimentalMaterial3Api::class)

package com.captaintorch.vault.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Finds installed (non-system) apps that could see card data outside TorchKeep:
 * notification access (the Pay notification), accessibility access (screens and typing)
 * and a third-party keyboard (can read the clipboard and everything typed).
 * Only reads Android's own settings; nothing leaves the phone.
 */
object PrivacyCheck {
    enum class Kind { NOTIFICATIONS, ACCESSIBILITY, KEYBOARD }

    data class RiskyApp(val kind: Kind, val pkg: String, val label: String, val component: ComponentName?) {
        val key get() = "${kind.name}:$pkg"
    }

    private const val PREFS = "ui"
    private const val TRUSTED = "privacy_trusted"

    /** Keyboards from Google and Samsung respect "sensitive" clips and keep no clipboard history of them. */
    private val TRUSTED_KEYBOARDS = setOf("com.google.android.inputmethod.latin", "com.samsung.android.honeyboard")

    fun scan(c: Context): List<RiskyApp> {
        val out = mutableListOf<RiskyApp>()
        val cr = c.contentResolver
        // Notification listeners: "pkg/cls:pkg/cls"
        Settings.Secure.getString(cr, "enabled_notification_listeners").orEmpty()
            .split(':').mapNotNull { ComponentName.unflattenFromString(it) }
            .filter { it.packageName != c.packageName && !isSystem(c, it.packageName) }
            .distinctBy { it.packageName }
            .forEach { out += RiskyApp(Kind.NOTIFICATIONS, it.packageName, label(c, it.packageName), it) }
        // Accessibility services
        runCatching {
            c.getSystemService(AccessibilityManager::class.java)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        }.getOrDefault(emptyList())
            .mapNotNull { it.resolveInfo?.serviceInfo }
            .filter { !isSystem(c, it.packageName) }
            .distinctBy { it.packageName }
            .forEach { out += RiskyApp(Kind.ACCESSIBILITY, it.packageName, label(c, it.packageName), ComponentName(it.packageName, it.name)) }
        // Current keyboard
        Settings.Secure.getString(cr, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.let { ComponentName.unflattenFromString(it) }
            ?.takeIf { it.packageName !in TRUSTED_KEYBOARDS && !isSystem(c, it.packageName) }
            ?.let { out += RiskyApp(Kind.KEYBOARD, it.packageName, label(c, it.packageName), it) }
        return out
    }

    fun trusted(c: Context): Set<String> =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(TRUSTED, emptySet()).orEmpty()

    fun trust(c: Context, app: RiskyApp) {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putStringSet(TRUSTED, trusted(c) + app.key).apply()
    }

    /** Home screen warning strip on or off (on by default). */
    fun bannerOn(c: Context): Boolean =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("privacy_banner", true)

    fun setBannerOn(c: Context, on: Boolean) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("privacy_banner", on).apply()
    }

    fun untrustAll(c: Context) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(TRUSTED).apply()
    }

    /** Apps the user hasn't marked as trusted yet. */
    fun pending(c: Context): List<RiskyApp> = trusted(c).let { t -> scan(c).filter { it.key !in t } }

    private fun isSystem(c: Context, pkg: String): Boolean = runCatching {
        val f = c.packageManager.getApplicationInfo(pkg, 0).flags
        f and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }.getOrDefault(false)

    private fun label(c: Context, pkg: String): String = runCatching {
        c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** Opens the Android screen where this access can be switched off. */
    fun turnOff(c: Context, app: RiskyApp): Boolean {
        val tries = when (app.kind) {
            Kind.NOTIFICATIONS -> listOfNotNull(
                app.component?.let {
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, it.flattenToString())
                },
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
            )
            Kind.ACCESSIBILITY -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Kind.KEYBOARD -> {
                // The system keyboard picker is the quickest way to switch away
                if (runCatching { c.getSystemService(InputMethodManager::class.java).showInputMethodPicker() }.isSuccess) return true
                listOf(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        }
        return tries.any { i -> runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    fun appInfo(c: Context, app: RiskyApp): Boolean = runCatching {
        c.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}

/** Warning strip shown above the card lists while an untrusted app has access. */
@Composable
fun PrivacyBanner(count: Int, onReview: () -> Unit, onHide: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onReview,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.medium, color = cs.errorContainer, contentColor = cs.onErrorContainer,
    ) {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Warning, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                if (count == 1) "1 app can see your notifications, screen or clipboard"
                else "$count apps can see your notifications, screen or clipboard",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onReview) { Text("Review", fontWeight = FontWeight.SemiBold) }
            IconButton(onClick = onHide) { Icon(Icons.Rounded.Close, "Hide for now") }
        }
    }
}

@Composable
fun PrivacyCheckScreen(onBack: () -> Unit, onToast: (String) -> Unit) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    // Re-check when focus comes back (e.g. after the keyboard picker closes)
    val focused = LocalWindowInfo.current.isWindowFocused
    val apps = remember(refresh, focused) { PrivacyCheck.scan(ctx) }
    val trusted = remember(refresh, focused) { PrivacyCheck.trusted(ctx) }

    Scaffold(
        topBar = {
            VaultTopBar(
                title = { Text("Phone security check") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    "TorchKeep never sends card data anywhere, but some apps on your phone can see what other apps show or copy. " +
                        "This checks the three ways that can happen. Apps that came with your phone are not listed.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Section(
                kind = PrivacyCheck.Kind.NOTIFICATIONS,
                title = "Notification access",
                why = "These apps read every notification and can press its buttons, including the Pay notification's Copy buttons (TorchKeep blocks this while the phone is locked).",
                steps = "Settings → Notifications → Device & app notifications (or Notification access) → switch the app off.",
                apps = apps, trusted = trusted,
                onChanged = { refresh++ }, onToast = onToast,
            )
            Section(
                kind = PrivacyCheck.Kind.ACCESSIBILITY,
                title = "Accessibility access",
                why = "These apps can read the screen and what you type in any app, including the payment page where you paste your card. On Android 14+ TorchKeep's own screen is hidden from them.",
                steps = "Settings → Accessibility → Installed apps (or Downloaded apps) → switch the app off.",
                apps = apps, trusted = trusted,
                onChanged = { refresh++ }, onToast = onToast,
            )
            Section(
                kind = PrivacyCheck.Kind.KEYBOARD,
                title = "Keyboard (clipboard)",
                why = "Your keyboard sees everything you type and can read the clipboard, so it can see a copied card number or CVV. Gboard and Samsung Keyboard hide TorchKeep's copies from clipboard history.",
                steps = "Settings → System → Keyboard (or General management → Keyboard list) → pick Gboard or Samsung Keyboard as default.",
                apps = apps, trusted = trusted,
                onChanged = { refresh++ }, onToast = onToast,
            )
            item {
                Text(
                    "Other apps can't read the clipboard in the background (Android blocks it), and TorchKeep wipes copied numbers after 45 seconds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "banner-setting") {
                var on by remember { mutableStateOf(PrivacyCheck.bannerOn(ctx)) }
                Panel(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Warning on home screen", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (on) "Shows a red strip while an app on this list has access."
                                else "Off. Open this check from the ⋮ menu any time.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        VaultSwitch(on, { on = it; PrivacyCheck.setBannerOn(ctx, it) }, "Warning on home screen")
                    }
                }
            }
            if (trusted.isNotEmpty()) item {
                TextButton(onClick = { PrivacyCheck.untrustAll(ctx); refresh++ }) { Text("Warn me again about apps I trusted") }
            }
        }
    }
}

@Suppress("FunctionName")
private fun androidx.compose.foundation.lazy.LazyListScope.Section(
    kind: PrivacyCheck.Kind,
    title: String,
    why: String,
    steps: String,
    apps: List<PrivacyCheck.RiskyApp>,
    trusted: Set<String>,
    onChanged: () -> Unit,
    onToast: (String) -> Unit,
) {
    val mine = apps.filter { it.kind == kind }
    val open = mine.filter { it.key !in trusted }
    item(key = "h-$kind") {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (open.isEmpty()) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.secondary)
                else Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Text(why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                when {
                    mine.isEmpty() -> "No installed app has this access."
                    open.isEmpty() -> "Only apps you trust have this access."
                    else -> "How to stop it: $steps"
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    items(mine, key = { "a-${it.key}" }) { app ->
        val ctx = LocalContext.current
        val isTrusted = app.key in trusted
        Panel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 4.dp)) {
                Text(app.label, style = MaterialTheme.typography.titleSmall)
                Text(
                    if (isTrusted) "Marked as trusted" else app.pkg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(top = 8.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SoftButton(onClick = {
                        if (!PrivacyCheck.turnOff(ctx, app)) onToast("Couldn't open settings. $steps")
                    }) { Text(if (kind == PrivacyCheck.Kind.KEYBOARD) "Switch keyboard" else "Turn off") }
                    TextButton(onClick = { if (!PrivacyCheck.appInfo(ctx, app)) onToast("Couldn't open app info") }) { Text("App info") }
                    if (!isTrusted) TextButton(onClick = { PrivacyCheck.trust(ctx, app); onChanged() }) { Text("I trust it") }
                }
            }
        }
    }
}
