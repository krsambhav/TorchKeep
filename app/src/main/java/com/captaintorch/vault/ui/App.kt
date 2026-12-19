@file:OptIn(ExperimentalMaterial3Api::class)

package com.captaintorch.vault.ui

import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Favorite
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.captaintorch.vault.data.VaultJson
import com.captaintorch.vault.data.VaultRepository
import com.captaintorch.vault.security.AutoLock
import com.captaintorch.vault.security.BackupCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

sealed interface Screen {
    data object Home : Screen
    data class CreditDetail(val id: String) : Screen
    data class CreditEdit(val id: String?) : Screen
    data class GiftPaste(val text: String) : Screen
    data class GiftDetail(val id: String) : Screen
    data class GiftEdit(val id: String?) : Screen
    data object Security : Screen
    data object Support : Screen
    data object PrivacyCheck : Screen
}

enum class Tab { CREDIT, GIFT }

@Composable
fun VaultApp(
    repo: VaultRepository,
    sharedText: String?,
    onSharedConsumed: () -> Unit,
    onLock: () -> Unit,
    onExternalLaunch: () -> Unit,
    strongBox: Boolean,
    autoLock: AutoLock,
    onAutoLockChange: (AutoLock) -> Unit,
    dark: Boolean,
    onToggleTheme: () -> Unit,
) {
    val data by repo.data.collectAsState()
    var stack by remember { mutableStateOf(listOf<Screen>(Screen.Home)) }
    var tab by rememberSaveable { mutableStateOf(Tab.CREDIT) }
    /** Credit card just added: the list flies it into place once, then clears this. */
    var newCardId by remember { mutableStateOf<String?>(null) }
    /** "Hide for now" on the privacy warning lasts until the vault locks. */
    var privacyBannerHidden by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun push(s: Screen) { stack = stack + s }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun home() { stack = listOf(Screen.Home) }
    fun toast(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }

    LaunchedEffect(sharedText) {
        if (sharedText != null) {
            tab = Tab.GIFT
            stack = listOf(Screen.Home, Screen.GiftPaste(sharedText))
            onSharedConsumed()
        }
    }
    BackHandler(enabled = stack.size > 1) { pop() }

    when (val s = stack.last()) {
        Screen.Home -> HomeScreen(
            repo = repo, tab = tab, onTab = { tab = it }, snackbar = snackbar,
            onLock = onLock, onExternalLaunch = onExternalLaunch, onToast = ::toast,
            autoLock = autoLock, onAutoLockChange = onAutoLockChange,
            dark = dark, onToggleTheme = onToggleTheme,
            onSecurity = { push(Screen.Security) },
            onSupport = { push(Screen.Support) },
            onPrivacyCheck = { push(Screen.PrivacyCheck) },
            privacyBannerHidden = privacyBannerHidden,
            onHidePrivacyBanner = { privacyBannerHidden = true },
            onAddCredit = { push(Screen.CreditEdit(null)) },
            onOpenCredit = { push(Screen.CreditDetail(it)) },
            onAddGift = { push(Screen.GiftPaste("")) },
            onOpenGift = { push(Screen.GiftDetail(it)) },
            newCardId = newCardId,
            onNewCardShown = { newCardId = null },
        )

        is Screen.CreditDetail -> data.creditCards.find { it.id == s.id }?.let { card ->
            CreditDetailScreen(
                card = card, onBack = ::pop, onEdit = { push(Screen.CreditEdit(card.id)) },
                onDelete = { repo.deleteCredit(card.id); pop(); toast("Card deleted") },
                onSaveNotes = { n -> repo.upsertCredit(card.copy(notes = n)) },
                onTogglePin = { repo.upsertCredit(card.copy(pinned = !card.pinned)) },
            )
        } ?: LaunchedEffect(Unit) { pop() }

        is Screen.CreditEdit -> CreditEditScreen(
            existing = s.id?.let { id -> data.creditCards.find { it.id == id } },
            allCards = data.creditCards,
            onBack = ::pop,
            onSave = { card ->
                val isNew = data.creditCards.none { it.id == card.id }
                repo.upsertCredit(card)
                if (isNew) { tab = Tab.CREDIT; newCardId = card.id }
                pop(); toast("Card saved")
            },
            onExternalLaunch = onExternalLaunch,
        )

        is Screen.GiftPaste -> GiftPasteScreen(
            initialText = s.text,
            existingNumbers = data.giftCards.map { it.cardNumber.uppercase() }.toSet(),
            onBack = ::pop,
            onManual = { stack = stack.dropLast(1) + Screen.GiftEdit(null) },
            onSave = { cards -> repo.addGifts(cards); tab = Tab.GIFT; home(); toast("Saved ${cards.size} gift card${if (cards.size == 1) "" else "s"}") },
        )

        is Screen.GiftDetail -> data.giftCards.find { it.id == s.id }?.let { card ->
            GiftDetailScreen(
                card = card, onBack = ::pop, onEdit = { push(Screen.GiftEdit(card.id)) },
                onToggleUsed = { repo.upsertGift(card.copy(used = !card.used)) },
                onDelete = { repo.deleteGift(card.id); pop(); toast("Gift card deleted") },
                onSaveNotes = { n -> repo.upsertGift(card.copy(notes = n)) },
            )
        } ?: LaunchedEffect(Unit) { pop() }

        is Screen.GiftEdit -> GiftEditScreen(
            existing = s.id?.let { id -> data.giftCards.find { it.id == id } },
            onBack = ::pop,
            onSave = { repo.upsertGift(it); pop(); toast("Gift card saved") },
        )

        Screen.Security -> SecurityScreen(strongBox = strongBox, onBack = ::pop)
        Screen.Support -> SupportScreen(onBack = ::pop, onExternalLaunch = onExternalLaunch, onToast = ::toast)
        Screen.PrivacyCheck -> PrivacyCheckScreen(onBack = ::pop, onToast = ::toast)
    }
}

@Composable
private fun HomeScreen(
    repo: VaultRepository,
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    onLock: () -> Unit,
    onExternalLaunch: () -> Unit,
    onToast: (String) -> Unit,
    autoLock: AutoLock,
    onAutoLockChange: (AutoLock) -> Unit,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onSecurity: () -> Unit,
    onSupport: () -> Unit,
    onPrivacyCheck: () -> Unit,
    privacyBannerHidden: Boolean,
    onHidePrivacyBanner: () -> Unit,
    onAddCredit: () -> Unit,
    onOpenCredit: (String) -> Unit,
    onAddGift: () -> Unit,
    onOpenGift: (String) -> Unit,
    newCardId: String? = null,
    onNewCardShown: () -> Unit = {},
) {
    val data by repo.data.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var showAutoLock by remember { mutableStateOf(false) }
    val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val privacyIssues = remember(focused) { if (PrivacyCheck.bannerOn(ctx)) PrivacyCheck.pending(ctx).size else 0 }

    // ── Backup export / import ──
    var exportPass by remember { mutableStateOf<String?>(null) }
    var askExportPass by remember { mutableStateOf(false) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pass = exportPass
        exportPass = null
        if (uri == null || pass == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val ok = runCatching {
                val plain = repo.plainJsonForBackup()
                val blob = withContext(Dispatchers.Default) { BackupCrypto.encrypt(pass.toCharArray(), plain) }
                plain.fill(0)
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(blob) }
                }
            }.isSuccess
            busy = false
            onToast(if (ok) "Encrypted backup saved" else "Backup failed")
        }
    }
    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importUri = uri
    }

    Scaffold(
        topBar = {
          Column {
            TopAppBar(
                title = { Text("TorchKeep", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = onToggleTheme) {
                        if (dark) Icon(Icons.Default.LightMode, "Switch to light theme (Classic)")
                        else Icon(Icons.Default.DarkMode, "Switch to dark theme (Ember)")
                    }
                    IconButton(onClick = onLock) { Icon(Icons.Default.Lock, "Lock now") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Auto-lock") },
                            leadingIcon = { Icon(Icons.Default.Lock, null) },
                            onClick = { menu = false; showAutoLock = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Export encrypted backup") },
                            leadingIcon = { Icon(Icons.Default.Backup, null) },
                            onClick = { menu = false; askExportPass = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Import backup") },
                            leadingIcon = { Icon(Icons.Default.Restore, null) },
                            onClick = { menu = false; onExternalLaunch(); openDoc.launch(arrayOf("*/*")) },
                        )
                        DropdownMenuItem(
                            text = { Text("How your data is protected") },
                            leadingIcon = { Icon(Icons.Default.Shield, null) },
                            onClick = { menu = false; onSecurity() },
                        )
                        DropdownMenuItem(
                            text = { Text("Phone security check") },
                            leadingIcon = { Icon(Icons.Default.Warning, null) },
                            onClick = { menu = false; onPrivacyCheck() },
                        )
                        DropdownMenuItem(
                            text = { Text("Report a bug") },
                            leadingIcon = { Icon(Icons.Default.BugReport, null) },
                            onClick = {
                                menu = false
                                if (openBugReport(ctx)) onExternalLaunch()
                                else onToast("No email app found. Write to $SUPPORT_EMAIL")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Support TorchKeep") },
                            leadingIcon = { Icon(Icons.Default.Favorite, null) },
                            onClick = { menu = false; onSupport() },
                        )
                    }
                },
            )
            if (privacyIssues > 0 && !privacyBannerHidden) {
                PrivacyBanner(privacyIssues, onReview = onPrivacyCheck, onHide = onHidePrivacyBanner)
            }
          }
        },
        bottomBar = {
            NavigationBar {
                val cs = MaterialTheme.colorScheme
                val itemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = cs.onPrimaryContainer, selectedTextColor = cs.primary,
                    indicatorColor = cs.primaryContainer,
                    unselectedIconColor = cs.onSurfaceVariant, unselectedTextColor = cs.onSurfaceVariant,
                )
                NavigationBarItem(
                    selected = tab == Tab.CREDIT, onClick = { onTab(Tab.CREDIT) }, colors = itemColors,
                    icon = { Icon(Icons.Default.CreditCard, null) }, label = { Text("Credit cards") },
                )
                NavigationBarItem(
                    selected = tab == Tab.GIFT, onClick = { onTab(Tab.GIFT) }, colors = itemColors,
                    icon = { Icon(Icons.Default.CardGiftcard, null) }, label = { Text("Gift cards") },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        when (tab) {
            Tab.CREDIT -> CreditListContent(
                data.creditCards, pad, onAddCredit, onOpenCredit,
                onTogglePin = { repo.upsertCredit(it.copy(pinned = !it.pinned)) },
                onReorder = { repo.reorderCredit(it) },
                newCardId = newCardId, onNewCardShown = onNewCardShown,
            )
            Tab.GIFT -> GiftListContent(data.giftCards, pad, onAddGift, onOpenGift, onTogglePin = { repo.upsertGift(it.copy(pinned = !it.pinned)) })
        }
    }

    if (showAutoLock) {
        AlertDialog(
            onDismissRequest = { showAutoLock = false },
            title = { Text("Auto-lock") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Choose when to lock after leaving TorchKeep. Turning off the screen always locks the vault, even if your phone locks later.")
                    Column(Modifier.selectableGroup()) {
                        AutoLock.entries.forEach { mode ->
                            Row(
                                Modifier.fillMaxWidth().selectable(
                                    selected = mode == autoLock,
                                    role = Role.RadioButton,
                                    onClick = {
                                        onAutoLockChange(mode)
                                        showAutoLock = false
                                    },
                                ).padding(vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = mode == autoLock, onClick = null)
                                Spacer(Modifier.width(12.dp))
                                Text(mode.label)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAutoLock = false }) { Text("Close") } },
        )
    }

    if (askExportPass) {
        PassphraseDialog(
            title = "Encrypt backup",
            message = "Pick a passphrase of at least ${BackupCrypto.MIN_PASSPHRASE} characters. The backup file is useless without it and it can't be recovered, so store it somewhere safe.",
            confirmLabel = "Choose file",
            needsConfirm = true,
            onDismiss = { askExportPass = false },
            onConfirm = { pass ->
                askExportPass = false
                exportPass = pass
                onExternalLaunch()
                createDoc.launch("torchkeep-backup-${LocalDate.now()}.torchkeep")
            },
        )
    }

    importUri?.let { uri ->
        var error by remember(uri) { mutableStateOf<String?>(null) }
        PassphraseDialog(
            title = "Import backup",
            message = "Enter the passphrase used when this backup was made. Cards already in the vault are skipped.",
            confirmLabel = "Import",
            needsConfirm = false,
            error = error,
            // Older backups may use a passphrase shorter than today's export minimum, so
            // imports only require a non-empty passphrase.
            minLength = 1,
            onDismiss = { importUri = null },
            onConfirm = { pass ->
                busy = true
                scope.launch {
                    val result = runCatching {
                        val blob = withContext(Dispatchers.IO) {
                            ctx.contentResolver.openInputStream(uri)!!.use { input ->
                                val out = java.io.ByteArrayOutputStream()
                                val buf = ByteArray(16 * 1024)
                                var total = 0
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > BackupCrypto.MAX_BACKUP_BYTES) throw BackupCrypto.BackupTooLargeException()
                                    out.write(buf, 0, n)
                                }
                                out.toByteArray()
                            }
                        }
                        val plain = withContext(Dispatchers.Default) { BackupCrypto.decrypt(pass.toCharArray(), blob) }
                        val incoming = VaultJson.decode(String(plain, Charsets.UTF_8))
                        plain.fill(0)
                        var added = 0 to 0
                        repo.update { current ->
                            val (merged, cc, gc) = current.mergeFrom(incoming)
                            added = cc to gc
                            merged
                        }
                        added
                    }
                    busy = false
                    result.onSuccess { (cc, gc) ->
                        importUri = null
                        onToast("Imported $cc credit card${if (cc == 1) "" else "s"} and $gc gift card${if (gc == 1) "" else "s"}")
                    }.onFailure { e ->
                        error = when (e) {
                            is BackupCrypto.WrongPassphraseException -> "Wrong passphrase"
                            is BackupCrypto.NotABackupException -> "That file isn't a TorchKeep backup"
                            is BackupCrypto.BackupTooLargeException -> "That file is too large to be a TorchKeep backup"
                            else -> "Import failed (${e.javaClass.simpleName})"
                        }
                    }
                }
            },
        )
    }

    if (busy) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.padding(end = 16.dp))
                    Text("Working on encryption…")
                }
            },
        )
    }
}

@Composable
private fun PassphraseDialog(
    title: String,
    message: String,
    confirmLabel: String,
    needsConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    error: String? = null,
    minLength: Int = BackupCrypto.MIN_PASSPHRASE,
) {
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val longEnough = pass.length >= minLength
    val matches = !needsConfirm || pass == again
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(message)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    pass, { pass = it }, label = { Text("Passphrase") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                )
                if (needsConfirm) {
                    OutlinedTextField(
                        again, { again = it }, label = { Text("Repeat passphrase") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = again.isNotEmpty() && !matches,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pass) }, enabled = longEnough && matches) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SecurityScreen(strongBox: Boolean, onBack: () -> Unit) {
    val points = listOf(
        "No internet permission" to "The app cannot connect to the internet at all. Nothing is uploaded, synced or tracked.",
        "Hardware-backed key" to (if (strongBox) "Your vault key lives in this phone's StrongBox secure chip." else "Your vault key lives in this phone's Trusted Execution Environment (secure hardware)."),
        "Unlock every time" to "The hardware key works only after a fresh fingerprint or screen-lock check, and only while the phone is unlocked.",
        "AES-256-GCM encryption" to "All cards are stored in one encrypted file. The decryption key exists in memory only while the vault is open.",
        "Auto-lock" to "More → Auto-lock sets how long the vault stays open while you're away. Immediately also locks after 2 minutes without a touch and allows 2 minutes for selected app-launched activities. Turning off the screen locks the vault with every setting.",
        "No screenshots" to "Screenshots and screen recording are blocked, and the app shows blank in Recents.",
        "Clipboard hygiene" to "Copied numbers are marked sensitive (hidden from previews) and wiped after 45 seconds.",
        "Hidden from screen readers" to "On Android 14+, apps with accessibility access can't read TorchKeep's screen. Real assistive tools like TalkBack still work.",
        "Pay needs an unlocked phone" to "The Pay notification's Copy buttons do nothing while the phone is locked, so other apps can't use them then.",
        "No cloud backup" to "Android backup and phone-to-phone transfer are switched off for this app.",
        "Your own backup" to "Export creates a file encrypted with your passphrase (PBKDF2-SHA256 600k rounds + AES-256-GCM). Keep it and the passphrase safe.",
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("How your data is protected") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(points) { (title, body) ->
                Row {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.fillMaxWidth()) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Text(
                    "Important: if you remove your phone's screen lock, Android destroys the vault key and saved cards can't be opened again. Keep an encrypted backup.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private const val SUPPORT_EMAIL = "contact@captaintorch.in"

/** Opens the user's email app with a pre-filled bug report. Only app and device details, never vault data. */
private fun openBugReport(ctx: android.content.Context): Boolean {
    val info = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
    val version = "${info?.versionName ?: "?"} (build ${info?.longVersionCode ?: "?"})"
    val body = """
        |What happened:
        |
        |
        |What you expected:
        |
        |
        |Steps to reproduce:
        |1.
        |
        |(Please don't include card numbers, CVVs or PINs.)
        |
        |---
        |TorchKeep $version
        |Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}
        |Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})
    """.trimMargin()
    val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:")).apply {
        putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
        putExtra(android.content.Intent.EXTRA_SUBJECT, "TorchKeep bug report · $version")
        putExtra(android.content.Intent.EXTRA_TEXT, body)
    }
    return runCatching { ctx.startActivity(intent) }.isSuccess
}
