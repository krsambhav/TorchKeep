@file:OptIn(ExperimentalMaterial3Api::class)

package com.captaintorch.vault.ui

import com.captaintorch.vault.diag.ErrorLog
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Favorite
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.captaintorch.vault.data.VaultJson
import com.captaintorch.vault.data.VaultRepository
import com.captaintorch.vault.security.AutoLock
import com.captaintorch.vault.security.NumberKeys
import com.captaintorch.vault.security.Session
import com.captaintorch.vault.security.rememberReauth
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
    data object GiftPay : Screen
    data object Security : Screen
    data object Support : Screen
    data object DebugLogs : Screen
    data object PrivacyCheck : Screen
    data object Appearance : Screen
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
    /** False while the lock screen covers the app: it stays composed so a half-filled form survives. */
    active: Boolean = true,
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
    fun toast(msg: String) {
        snackbar.currentSnackbarData?.dismiss() // the newest message replaces the last one instead of queueing
        scope.launch { snackbar.showSnackbar(msg) }
    }
    val focus = LocalFocusManager.current
    LaunchedEffect(stack.size) { focus.clearFocus() }

    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(active) {
        if (!active) {
            focus.clearFocus(force = true)
            keyboard?.hide()
            privacyBannerHidden = false
            // Only forms are kept under the lock: a card's details page on top is closed. One under an
            // edit form stays, since changing the stack below would rebuild the form, empty.
            stack = stack.dropLastWhile { it is Screen.CreditDetail || it is Screen.GiftDetail }
        }
    }

    LaunchedEffect(sharedText, active) {
        if (sharedText != null && active) {
            tab = Tab.GIFT
            stack = listOf(Screen.Home, Screen.GiftPaste(sharedText))
            onSharedConsumed()
        }
    }
    BackHandler(enabled = active && stack.size > 1) { pop() }

    ModalBackdrop {
        Box(Modifier.fillMaxSize()) {
            val pages = updateTransition(stack, label = "pages")
            // Home stays alive under the pages, so scroll position, search and filters are still there on return.
            val covered = pages.currentState.size > 1 && pages.targetState.size > 1
            val drift by pages.animateFloat({ tween(if (targetState.size > 1) 340 else 280, easing = Motion.page) }, label = "drift") { if (it.size > 1) 1f else 0f }
            Box(
                (if (covered) Modifier.fillMaxSize().drawWithContent { }.clearAndSetSemantics { } else Modifier.fillMaxSize())
                    .graphicsLayer { translationX = -size.width * 0.2f * drift },
            ) {
                HomeScreen(
                    repo = repo, tab = tab, onTab = { tab = it },
                    onLock = onLock, onExternalLaunch = onExternalLaunch, onToast = ::toast,
                    autoLock = autoLock, onAutoLockChange = onAutoLockChange,
                    onAppearance = { push(Screen.Appearance) },
                    onSecurity = { push(Screen.Security) },
                    onSupport = { push(Screen.Support) },
                    onDebugLogs = { push(Screen.DebugLogs) },
                    onPrivacyCheck = { push(Screen.PrivacyCheck) },
                    privacyBannerHidden = privacyBannerHidden,
                    onHidePrivacyBanner = { privacyBannerHidden = true },
                    onAddCredit = { push(Screen.CreditEdit(null)) },
                    onOpenCredit = { push(Screen.CreditDetail(it)) },
                    onAddGift = { push(Screen.GiftPaste("")) },
                    onOpenGift = { push(Screen.GiftDetail(it)) },
                    onPayGift = { push(Screen.GiftPay) },
                    newCardId = newCardId,
                    onNewCardShown = { newCardId = null },
                )
            }
            pages.AnimatedContent(
                Modifier.fillMaxSize(),
                contentKey = { it.size to it.last() },
                transitionSpec = {
                    // The upper page slides over the one below, which drifts a little the same way; Back is the reverse, slightly quicker.
                    val forward = targetState.size >= initialState.size
                    val move = tween<IntOffset>(if (forward) 340 else 280, easing = Motion.page)
                    val change = if (forward) slideInHorizontally(move) { it } togetherWith slideOutHorizontally(move) { -it / 5 }
                    else slideInHorizontally(move) { -it / 5 } togetherWith slideOutHorizontally(move) { it }
                    change.targetContentZIndex = targetState.size.toFloat()
                    change using null
                },
            ) { here ->
                // A page that is already leaving ignores further taps on Back.
                fun close() { if (here == stack) pop() }
                when (val s = here.last()) {
                    Screen.Home -> Unit

                    is Screen.CreditDetail -> Held(data.creditCards.find { it.id == s.id }, ::close) { card ->
                        CreditDetailScreen(
                            card = card, onBack = ::close, onEdit = { push(Screen.CreditEdit(card.id)) },
                            onDelete = { repo.deleteCredit(card.id); close(); toast("Card deleted") },
                            onSaveNotes = { n -> repo.upsertCredit(card.copy(notes = n)) },
                            onTogglePin = { repo.upsertCredit(card.copy(pinned = !card.pinned)) },
                            onExternalLaunch = onExternalLaunch,
                        )
                    }

                    is Screen.CreditEdit -> {
                        // As they were when the form opened. Other cards only as salted hashes of their numbers:
                        // the form can stay alive under the lock screen.
                        val existing = remember { s.id?.let { id -> data.creditCards.find { it.id == id } } }
                        val taken = remember { NumberKeys.setOf(data.creditCards.filter { it.id != s.id }.map { it.number }) }
                        CreditEditScreen(
                            existing = existing,
                            takenNumbers = taken,
                            onBack = ::close,
                            onSave = { card ->
                                if (here == stack) {
                                    val isNew = data.creditCards.none { it.id == card.id }
                                    repo.upsertCredit(card)
                                    if (isNew) { tab = Tab.CREDIT; newCardId = card.id }
                                    close(); toast("Card saved")
                                }
                            },
                            onExternalLaunch = onExternalLaunch,
                        )
                    }

                    is Screen.GiftPaste -> GiftPasteScreen(
                        initialText = s.text,
                        existingNumbers = remember { NumberKeys.setOf(data.giftCards.map { it.cardNumber }) },
                        ownBrands = remember { data.giftCards.map { it.brand }.distinct() },
                        creditTitles = remember { data.creditCards.map { it.title }.distinct() },
                        onExternalLaunch = onExternalLaunch,
                        onBack = ::close,
                        onManual = { if (here == stack) stack = stack.dropLast(1) + Screen.GiftEdit(null) },
                        onSave = { cards ->
                            if (here == stack) {
                                repo.addGifts(cards); tab = Tab.GIFT; home()
                                toast("Saved ${cards.size} gift card${if (cards.size == 1) "" else "s"}")
                            }
                        },
                    )

                    is Screen.GiftDetail -> Held(data.giftCards.find { it.id == s.id }, ::close) { card ->
                        GiftDetailScreen(
                            card = card, onBack = ::close, onEdit = { push(Screen.GiftEdit(card.id)) },
                            onToggleUsed = { repo.upsertGift(card.copy(used = !card.used)) },
                            onDelete = { repo.deleteGift(card.id); close(); toast("Gift card deleted") },
                            onSaveNotes = { n -> repo.upsertGift(card.copy(notes = n)) },
                            onUpdate = { repo.upsertGift(it) },
                            onExternalLaunch = onExternalLaunch,
                        )
                    }

                    Screen.GiftPay -> GiftPayScreen(
                        cards = data.giftCards,
                        onBack = ::close,
                        onSave = { cards, msg -> if (here == stack) { repo.upsertGifts(cards); close(); toast(msg) } },
                    )

                    is Screen.GiftEdit -> GiftEditScreen(
                        existing = remember { s.id?.let { id -> data.giftCards.find { it.id == id } } },
                        ownBrands = remember { data.giftCards.map { it.brand }.distinct() },
                        creditTitles = remember { data.creditCards.map { it.title }.distinct() },
                        // As they were when the form opened: a card saved here must not be reported as its own duplicate.
                        otherNumbers = remember { NumberKeys.setOf(data.giftCards.filter { it.id != s.id }.map { it.cardNumber }) },
                        onBack = ::close,
                        onSave = { if (here == stack) { repo.upsertGift(it); tab = Tab.GIFT; close(); toast("Gift card saved") } },
                    )

                    Screen.Security -> SecurityScreen(strongBox = strongBox, onBack = ::close)
                    Screen.Support -> SupportScreen(onBack = ::close, onExternalLaunch = onExternalLaunch, onToast = ::toast)
                    Screen.DebugLogs -> DebugLogScreen(onBack = ::close, onExternalLaunch = onExternalLaunch, onToast = ::toast)
                    Screen.PrivacyCheck -> PrivacyCheckScreen(onBack = ::close, onToast = ::toast)
                    Screen.Appearance -> AppearanceScreen(onBack = ::close)
                }
            }

            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = if (stack.size == 1) 156.dp else 88.dp),
            ) { d -> ToastPill(d.visuals.message) }
        }
    }
}
@Composable
private fun HomeScreen(
    repo: VaultRepository,
    tab: Tab,
    onTab: (Tab) -> Unit,
    onLock: () -> Unit,
    onExternalLaunch: () -> Unit,
    onToast: (String) -> Unit,
    autoLock: AutoLock,
    onAutoLockChange: (AutoLock) -> Unit,
    onAppearance: () -> Unit,
    onSecurity: () -> Unit,
    onSupport: () -> Unit,
    onDebugLogs: () -> Unit,
    onPrivacyCheck: () -> Unit,
    privacyBannerHidden: Boolean,
    onHidePrivacyBanner: () -> Unit,
    onAddCredit: () -> Unit,
    onOpenCredit: (String) -> Unit,
    onAddGift: () -> Unit,
    onOpenGift: (String) -> Unit,
    onPayGift: () -> Unit = {},
    newCardId: String? = null,
    onNewCardShown: () -> Unit = {},
) {
    val data by repo.data.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var showAutoLock by remember { mutableStateOf(false) }
    val look = LocalAppearance.current
    val ripple = LocalThemeRipple.current
    val systemDark = isSystemInDarkTheme()
    val dark = LocalVaultExtras.current.dark
    val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val privacyIssues = remember(focused) { if (PrivacyCheck.bannerOn(ctx)) PrivacyCheck.pending(ctx).size else 0 }

    // ── Backup export / import ──
    var exportPass by remember { mutableStateOf<CharArray?>(null) }
    val reauth = rememberReauth(onExternalLaunch)
    var askExportPass by remember { mutableStateOf(false) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    // The vault locked while the file picker was open, so nothing was saved: say so after the next unlock.
    var exportInterrupted by remember { mutableStateOf(false) }
    val active = LocalVaultActive.current
    LaunchedEffect(active, exportInterrupted) {
        if (!active) {
            exportPass?.fill('\u0000')
            exportPass = null
        } else if (exportInterrupted) {
            exportInterrupted = false
            onToast("Backup not saved because the vault locked. Export it again.")
        }
    }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pass = exportPass
        exportPass = null
        if (uri == null) { pass?.fill('\u0000'); return@rememberLauncherForActivityResult }
        // Locked while the picker was open: stop before touching the file, which may be an older, good backup.
        if (pass == null || !Session.isOpen) {
            pass?.fill('\u0000')
            exportInterrupted = true
            scope.launch { withContext(Dispatchers.IO) { deleteIfEmpty(ctx, uri) } }
            return@rememberLauncherForActivityResult
        }
        busy = true
        scope.launch {
            val ok = runCatching {
                val plain = repo.plainJsonForBackup()
                val blob = try {
                    withContext(Dispatchers.Default) { BackupCrypto.encrypt(pass, plain) }
                } finally {
                    plain.fill(0); pass.fill('\u0000')
                }
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(blob) }
                }
            }.onFailure { e -> ErrorLog.record(ctx, "Export backup", e) }.isSuccess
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
            VaultTopBar(
                title = { Text("TorchKeep", style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    IconButton(onClick = { scope.launch { ripple.change { look.toggle(systemDark) } } }) {
                        Crossfade(dark, animationSpec = Motion.std(200), label = "theme") { d ->
                            if (d) Icon(Icons.Rounded.LightMode, "Switch to ${look.light.label} theme")
                            else Icon(Icons.Rounded.DarkMode, "Switch to ${look.dark.label} theme")
                        }
                    }
                    IconButton(onClick = onLock) { Icon(Icons.Rounded.Lock, "Lock now") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    VaultMenu(menu, { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Appearance") },
                            leadingIcon = { Icon(Icons.Rounded.Palette, null) },
                            onClick = { menu = false; onAppearance() },
                        )
                        DropdownMenuItem(
                            text = { Text("Auto-lock") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                            onClick = { menu = false; showAutoLock = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Export encrypted backup") },
                            leadingIcon = { Icon(Icons.Rounded.Backup, null) },
                            // A fresh fingerprint or screen lock first: the open vault alone isn't enough to export everything
                            onClick = { menu = false; reauth.confirm("Export backup") { askExportPass = true } },
                        )
                        DropdownMenuItem(
                            text = { Text("Import backup") },
                            leadingIcon = { Icon(Icons.Rounded.Restore, null) },
                            onClick = { menu = false; onExternalLaunch(); openDoc.launch(arrayOf("*/*")) },
                        )
                        DropdownMenuItem(
                            text = { Text("How your data is protected") },
                            leadingIcon = { Icon(Icons.Rounded.Shield, null) },
                            onClick = { menu = false; onSecurity() },
                        )
                        DropdownMenuItem(
                            text = { Text("Phone security check") },
                            leadingIcon = { Icon(Icons.Rounded.Warning, null) },
                            onClick = { menu = false; onPrivacyCheck() },
                        )
                        DropdownMenuItem(
                            text = { Text("Report a bug") },
                            leadingIcon = { Icon(Icons.Rounded.BugReport, null) },
                            onClick = {
                                menu = false
                                if (openBugReport(ctx)) onExternalLaunch()
                                else onToast("No email app found. Write to $SUPPORT_EMAIL")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Debug logs") },
                            leadingIcon = { Icon(Icons.Rounded.Description, null) },
                            onClick = { menu = false; onDebugLogs() },
                        )
                        DropdownMenuItem(
                            text = { Text("Support TorchKeep") },
                            leadingIcon = { Icon(Icons.Rounded.Favorite, null) },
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
            key(LocalVaultExtras.current) { NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                val cs = MaterialTheme.colorScheme
                val itemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = cs.onPrimaryContainer, selectedTextColor = cs.onSurface,
                    indicatorColor = cs.primaryContainer,
                    unselectedIconColor = cs.onSurfaceVariant, unselectedTextColor = cs.onSurfaceVariant,
                )
                NavigationBarItem(
                    selected = tab == Tab.CREDIT, onClick = { onTab(Tab.CREDIT) }, colors = itemColors,
                    icon = { Icon(Icons.Rounded.CreditCard, null) }, label = { Text("Credit cards") },
                )
                NavigationBarItem(
                    selected = tab == Tab.GIFT, onClick = { onTab(Tab.GIFT) }, colors = itemColors,
                    icon = { Icon(Icons.Rounded.CardGiftcard, null) }, label = { Text("Gift cards") },
                )
            } }
        },
    ) { pad ->
        // Both lists stay alive, so each keeps its scroll position and search.
        TabPane(tab == Tab.CREDIT) {
            CreditListContent(
                data.creditCards, pad, onAddCredit, onOpenCredit,
                onTogglePin = { repo.upsertCredit(it.copy(pinned = !it.pinned)) },
                onReorder = { repo.reorderCredit(it) },
                newCardId = newCardId, onNewCardShown = onNewCardShown,
            )
        }
        TabPane(tab == Tab.GIFT) {
            GiftListContent(
                data.giftCards, pad, onAddGift, onOpenGift,
                onTogglePin = { repo.upsertGift(it.copy(pinned = !it.pinned)) },
                onPay = onPayGift,
                onUpdate = { repo.upsertGifts(it) },
                onDelete = { repo.deleteGifts(it) },
                onRemindersChanged = { repo.resyncReminders() },
                onExternalLaunch = onExternalLaunch,
                onToast = onToast,
                active = tab == Tab.GIFT,
            )
        }
    }

    VaultDialog(
        showAutoLock, { showAutoLock = false }, "Auto-lock",
        buttons = { TextButton(onClick = { showAutoLock = false }) { Text("Close") } },
    ) {
        Text(
            "Choose when to lock after leaving TorchKeep. Turning off the screen always locks the vault, even if your phone locks later.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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

    PassphraseDialog(
        open = askExportPass,
        title = "Encrypt backup",
        message = "Pick a passphrase of at least ${BackupCrypto.MIN_PASSPHRASE} characters. The backup file is useless without it and it can't be recovered, so store it somewhere safe.",
        confirmLabel = "Choose file",
        needsConfirm = true,
        onDismiss = { askExportPass = false },
        onConfirm = { pass ->
            askExportPass = false
            exportPass = pass.toCharArray()
            onExternalLaunch()
            createDoc.launch("torchkeep-backup-${LocalDate.now()}.torchkeep")
        },
    )

    var importError by remember(importUri) { mutableStateOf<String?>(null) }
    PassphraseDialog(
        open = importUri != null,
        title = "Import backup",
        message = "Enter the passphrase used when this backup was made. Cards already in the vault are skipped.",
        confirmLabel = if (busy) "Importing…" else "Import",
        needsConfirm = false,
        error = importError,
        // Older backups may use a passphrase shorter than today's export minimum, so
        // imports only require a non-empty passphrase.
        minLength = 1,
        busy = busy,
        onDismiss = { if (!busy) importUri = null },
        onConfirm = { pass ->
            val uri = importUri
            if (uri != null && !busy) {
                busy = true
                importError = null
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
                        val chars = pass.toCharArray()
                        val plain = try {
                            withContext(Dispatchers.Default) { BackupCrypto.decrypt(chars, blob) }
                        } finally {
                            chars.fill('\u0000')
                        }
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
                        onToast(
                            if (cc + gc == 0) "Nothing new in this backup. Every card is already here."
                            else "Imported $cc credit card${if (cc == 1) "" else "s"} and $gc gift card${if (gc == 1) "" else "s"}",
                        )
                    }.onFailure { e ->
                        if (e !is BackupCrypto.WrongPassphraseException && e !is BackupCrypto.NotABackupException) ErrorLog.record(ctx, "Import backup", e)
                        importError = when (e) {
                            is BackupCrypto.WrongPassphraseException -> "Wrong passphrase"
                            is BackupCrypto.NotABackupException -> "That file isn't a TorchKeep backup"
                            is BackupCrypto.BackupTooLargeException -> "That file is too large to be a TorchKeep backup"
                            is java.io.IOException, is SecurityException -> "The file couldn't be opened. Choose it again."
                            else -> "This backup is damaged and can't be read"
                        }
                    }
                }
            }
        },
    )

    VaultDialog(busy && importUri == null, {}, "Encrypting backup") {
        LinearProgressIndicator(
            Modifier.fillMaxWidth().padding(vertical = 8.dp).height(4.dp),
            trackColor = LocalVaultExtras.current.fill,
        )
    }
}

/** Removes the empty file the picker made for a backup that was never written. A file with anything in it is kept. */
private fun deleteIfEmpty(ctx: Context, uri: Uri) {
    runCatching {
        val size = ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        if (size == 0L) DocumentsContract.deleteDocument(ctx.contentResolver, uri)
    }
}

/** One of the two home lists. The hidden one is kept but not placed, so it can't be seen, touched or read aloud. */
@Composable
private fun TabPane(visible: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, Motion.std(if (visible) 180 else 90), label = "tab")
    val shown = visible || alpha > 0f
    Box(
        Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }
            .layout { m, c -> val p = m.measure(c); layout(p.width, p.height) { if (shown) p.place(0, 0) } },
    ) { content() }
}

@Composable
private fun ToastPill(message: String) {
    Surface(
        shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 4.dp,
    ) { Text(message, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun PassphraseDialog(
    open: Boolean,
    title: String,
    message: String,
    confirmLabel: String,
    needsConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    error: String? = null,
    minLength: Int = BackupCrypto.MIN_PASSPHRASE,
    busy: Boolean = false,
) {
    var pass by remember(open) { mutableStateOf("") }
    var again by remember(open) { mutableStateOf("") }
    var show by remember(open) { mutableStateOf(false) }
    val longEnough = pass.length >= minLength
    val matches = !needsConfirm || pass == again
    val ready = longEnough && matches && !busy
    val hidden = if (show) VisualTransformation.None else PasswordVisualTransformation()
    VaultDialog(
        open, onDismiss, title,
        buttons = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
            PrimaryButton(onClick = { onConfirm(pass) }, enabled = ready) { Text(confirmLabel) }
        },
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        VaultField(
            pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Passphrase") }, singleLine = true,
            visualTransformation = hidden,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (needsConfirm) ImeAction.Next else ImeAction.Done),
            keyboardActions = if (needsConfirm) KeyboardActions.Default else KeyboardActions(onDone = { if (ready) onConfirm(pass) }),
            trailingIcon = {
                IconButton(onClick = { show = !show }) {
                    Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (show) "Hide passphrase" else "Show passphrase")
                }
            },
            isError = error != null,
            supportingText = when {
                error != null -> ({ Text(error) })
                pass.isNotEmpty() && !longEnough -> ({ Text("${BackupCrypto.MIN_PASSPHRASE - pass.length} more character${if (BackupCrypto.MIN_PASSPHRASE - pass.length == 1) "" else "s"}") })
                else -> null
            },
        )
        if (needsConfirm) {
            Spacer(Modifier.height(10.dp))
            VaultField(
                again, { again = it }, Modifier.fillMaxWidth(), label = { Text("Repeat passphrase") }, singleLine = true,
                visualTransformation = hidden,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (ready) onConfirm(pass) }),
                isError = again.isNotEmpty() && !matches,
                supportingText = if (again.isNotEmpty() && !matches) ({ Text("The two don't match yet") }) else null,
            )
        }
    }
}

@Composable
private fun SecurityScreen(strongBox: Boolean, onBack: () -> Unit) {
    val points = listOf(
        "No internet permission" to "The app cannot connect to the internet at all. Nothing is uploaded, synced or tracked.",
        "Hardware-backed key" to (if (strongBox) "Your vault key lives in this phone's StrongBox secure chip." else "Your vault key lives in this phone's Trusted Execution Environment (secure hardware)."),
        "Unlock every time" to "The hardware key works only after a fresh fingerprint or screen-lock check, every single time.",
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
            VaultTopBar(
                title = { Text("How your data is protected") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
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
                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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

internal const val SUPPORT_EMAIL = "contact@captaintorch.in"

/** Opens the user's email app with a pre-filled bug report. Only app and device details, never vault data. */
internal fun openBugReport(ctx: android.content.Context, log: String? = null): Boolean {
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
    """.trimMargin() + (log?.let { "\n\n--- Debug log ---\n$it" } ?: "")
    val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:")).apply {
        putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
        putExtra(android.content.Intent.EXTRA_SUBJECT, "TorchKeep bug report · $version")
        putExtra(android.content.Intent.EXTRA_TEXT, body)
    }
    return runCatching { ctx.startActivity(intent) }.isSuccess
}
