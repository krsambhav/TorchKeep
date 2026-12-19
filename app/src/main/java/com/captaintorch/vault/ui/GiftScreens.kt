@file:OptIn(ExperimentalMaterial3Api::class)

package com.captaintorch.vault.ui

import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.foundation.layout.IntrinsicSize
import android.content.ClipboardManager
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.captaintorch.vault.data.GiftCard
import com.captaintorch.vault.data.GiftStatus
import com.captaintorch.vault.data.status
import com.captaintorch.vault.parse.GiftCardParser
import com.captaintorch.vault.parse.ParseResult
import com.captaintorch.vault.parse.ParsedCard
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.temporal.ChronoUnit


@Composable
private fun StatusText(card: GiftCard, onHero: Boolean = false) {
    val today = LocalDate.now()
    val (text, color) = when (card.status(today)) {
        GiftStatus.USED -> "Used" to MaterialTheme.colorScheme.onSurfaceVariant
        GiftStatus.EXPIRED -> "Expired ${Fmt.date(card.expiry!!)}" to MaterialTheme.colorScheme.error
        GiftStatus.EXPIRING -> {
            val days = ChronoUnit.DAYS.between(today, card.expiry)
            (if (days == 0L) "Expires today" else "Expires in $days day${if (days == 1L) "" else "s"}") to LocalVaultExtras.current.warn
        }
        GiftStatus.ACTIVE -> (card.expiry?.let { "Valid till ${Fmt.date(it)}" } ?: "No expiry set") to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val x = LocalVaultExtras.current
    val shade = if (!onHero) color else if (card.status(today) == GiftStatus.EXPIRING) x.heroWarn else x.heroText.copy(alpha = 0.8f)
    Text(text, color = shade, style = MaterialTheme.typography.labelMedium)
}

private enum class GiftFilter(val label: String) { ACTIVE("Active"), EXPIRED("Expired"), USED("Used"), ALL("All") }

@Composable
fun GiftListContent(cards: List<GiftCard>, pad: PaddingValues, onAdd: () -> Unit, onOpen: (String) -> Unit, onTogglePin: (GiftCard) -> Unit = {}, active: Boolean = true) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(GiftFilter.ACTIVE) }
    val today = LocalDate.now()
    val live = cards.filter { it.status(today).let { s -> s == GiftStatus.ACTIVE || s == GiftStatus.EXPIRING } }
    val total = live.sumOf { it.amount ?: 0.0 }
    val expiring = live.count { it.status(today) == GiftStatus.EXPIRING }

    val q = query.trim()
    val visible = cards
        .filter {
            when (filter) {
                GiftFilter.ACTIVE -> it in live
                GiftFilter.EXPIRED -> it.status(today) == GiftStatus.EXPIRED
                GiftFilter.USED -> it.used
                GiftFilter.ALL -> true
            }
        }
        .filter {
            q.isEmpty() || it.brand.contains(q, true) || it.notes.contains(q, true) ||
                it.cardNumber.contains(q.replace(" ", ""), true)
        }
    val byExpiry = compareBy<GiftCard, LocalDate?>(nullsLast(naturalOrder())) { it.expiry }
    val pinnedCards = visible.filter { it.pinned }.sortedWith(byExpiry)
    // Pinned cards come first as their own group, then one group per brand
    val groups: Map<String, List<GiftCard>> = buildMap {
        if (pinnedCards.isNotEmpty()) put(PINNED, pinnedCards)
        putAll(
            visible.filterNot { it.pinned }.groupBy { it.brand.ifBlank { "Gift card" } }
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .mapValues { (_, l) -> l.sortedWith(byExpiry) },
        )
    }

    val ctx = LocalContext.current
    val listState = rememberLazyListState()
    val entrance = rememberListEntrance(start = active)
    val entranceOrder = groups.values.flatten().withIndex().associate { (i, c) -> c.id to i + 1 }
    Box(Modifier.fillMaxSize().padding(pad)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)) {
            item {
                Surface(
                    color = LocalVaultExtras.current.heroBg, contentColor = LocalVaultExtras.current.heroText,
                    shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().enterIn(entrance, 0),
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Text("Active balance", style = MaterialTheme.typography.labelLarge, color = LocalVaultExtras.current.heroText.copy(alpha = 0.8f))
                        Text(Fmt.money(total), style = MaterialTheme.typography.headlineMedium)
                        Text(style = MaterialTheme.typography.bodyMedium, text = "${live.size} active card${if (live.size == 1) "" else "s"}", color = LocalVaultExtras.current.heroText.copy(alpha = 0.8f))
                        if (expiring > 0) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Schedule, null, Modifier.size(16.dp), tint = LocalVaultExtras.current.heroWarn)
                                Spacer(Modifier.width(6.dp))
                                Text("$expiring expire${if (expiring == 1) "s" else ""} within 30 days", color = LocalVaultExtras.current.heroWarn, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                VaultField(
                    query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search brand, code or note", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } },
                    shape = RoundedCornerShape(14.dp),
                )
                Segmented(GiftFilter.entries.map { Segment(it, it.label) }, filter, { filter = it }, Modifier.fillMaxWidth().padding(top = 10.dp))
            }
            if (visible.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.CardGiftcard, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(16.dp))
                        Text(when {
                                cards.isEmpty() -> "No gift cards yet"
                                q.isNotEmpty() -> "No gift card matches \"$q\""
                                else -> "No ${filter.label.lowercase()} gift cards"
                            }, style = MaterialTheme.typography.titleLarge)
                        if (cards.isEmpty()) Text(
                            "Paste an email or SMS with codes and PINs, or share it to TorchKeep from any app.",
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            groups.forEach { (brand, list) ->
                item(key = "h-$brand") {
                    val sum = list.filter { it in live }.sumOf { it.amount ?: 0.0 }
                    Row(Modifier.animateItem().fillMaxWidth().padding(start = 6.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (brand == PINNED) Icon(Icons.Rounded.PushPin, null, Modifier.padding(end = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(brand, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (sum > 0) Text(Fmt.money(sum), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        // Every card shown under this brand (respects the current filter and search), one "CARD PIN" per line
                        CopyButton("Copy all ${list.size}", modifier = Modifier.width(IntrinsicSize.Max)) {
                            SecureClipboard.copy(ctx, list.joinToString("\n") { it.cardPinLine() }, "${list.size} $brand card${if (list.size == 1) "" else "s"}")
                        }
                    }
                }
                items(list, key = { it.id }) { c ->
                    Panel(Modifier.animateItem().enterIn(entrance, entranceOrder[c.id] ?: 0).fillMaxWidth().padding(vertical = 4.dp), onClick = { onOpen(c.id) }) {
                        Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                if (brand == PINNED && c.brand.isNotBlank()) Text(c.brand, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Fmt.maskedNumber(c.cardNumber), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 2.dp))
                                StatusText(c)
                                if (c.notes.isNotBlank()) Text(c.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            c.amount?.let { Spacer(Modifier.width(12.dp)); Text(Fmt.money(it), style = MaterialTheme.typography.titleMedium) }
                        }
                        FitRow(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), spacing = 6.dp, lastAtEnd = true) {
                            CopyButton("Number") { SecureClipboard.copy(ctx, c.cardNumber, "Card number") }
                            CopyButton("PIN", enabled = c.pin.isNotEmpty()) { SecureClipboard.copy(ctx, c.pin, "PIN") }
                            CopyButton("All") { SecureClipboard.copy(ctx, c.cardPinLine(), "Card and PIN") }
                            PinButton(c.pinned) { onTogglePin(c) }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            onClick = onAdd,
            icon = { Icon(Icons.Rounded.ContentPaste, "Add gift cards") },
            text = { Text("Add gift cards") },
            expanded = rememberFabExpanded(listState),
            shape = RoundedCornerShape(18.dp),
            elevation = FloatingActionButtonDefaults.elevation(3.dp, 1.dp, 3.dp, 3.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

private data class Draft(val selected: Boolean, val pin: String, val amount: String, val expiry: LocalDate?)

@Composable
fun GiftPasteScreen(
    initialText: String,
    existingNumbers: Set<String>,
    onBack: () -> Unit,
    onManual: () -> Unit,
    onSave: (List<GiftCard>) -> Unit,
) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(initialText) }
    val result = remember(text) { if (text.isBlank()) ParseResult(emptyList(), null) else GiftCardParser.parse(text) }
    val drafts = remember { mutableStateMapOf<String, Draft>() }
    var brand by remember { mutableStateOf("") }
    var brandTouched by remember { mutableStateOf(false) }
    var batchAmount by remember { mutableStateOf("") }
    var batchExpiry by remember { mutableStateOf<LocalDate?>(null) }
    var notes by remember { mutableStateOf("") }
    LaunchedEffect(result.brand) { if (!brandTouched) brand = result.brand.orEmpty() }

    fun draftOf(p: ParsedCard) = drafts[p.cardNumber] ?: Draft(
        selected = p.cardNumber.uppercase() !in existingNumbers,
        pin = p.pin.orEmpty(),
        amount = p.amount?.let(Fmt::amountPlain).orEmpty(),
        expiry = p.expiry,
    )

    val selectedCount = result.cards.count { draftOf(it).selected }

    Scaffold(
        topBar = {
            VaultTopBar(
                title = { Text("Add gift cards") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = { TextButton(onClick = onManual) { Text("Add manually") } },
            )
        },
        bottomBar = {
            if (result.cards.isNotEmpty()) {
                SaveBar(
                    onClick = {
                        val cards = result.cards.mapNotNull { p ->
                            val d = draftOf(p)
                            if (!d.selected) null else GiftCard(
                                brand = brand.trim().ifBlank { "Gift card" },
                                cardNumber = p.cardNumber,
                                pin = d.pin.trim(),
                                amount = Fmt.parseAmount(d.amount) ?: Fmt.parseAmount(batchAmount),
                                expiry = d.expiry ?: batchExpiry,
                                notes = notes.trim(),
                            )
                        }
                        onSave(cards)
                    },
                    enabled = selectedCount > 0,
                    label = "Save $selectedCount card${if (selectedCount == 1) "" else "s"}",
                )
            }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                VaultField(
                    text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 5, maxLines = 10,
                    label = { Text("Paste email, SMS or order page") },
                    placeholder = { Text("Card Number: 5010100012345678  PIN: 123456\nValid till 31 Dec 2027") },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        val cm = ctx.getSystemService(ClipboardManager::class.java)
                        cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.let { text = it }
                    }) {
                        Icon(Icons.Rounded.ContentPaste, null); Text("  Paste from clipboard")
                    }
                    Spacer(Modifier.weight(1f))
                    if (text.isNotEmpty()) TextButton(onClick = { text = ""; drafts.clear() }) { Text("Clear") }
                }
                Text(
                    "Card numbers, PINs, amounts and expiry are picked up automatically. Nothing leaves your phone.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (text.isNotBlank() && result.cards.isEmpty()) {
                item {
                    Text(
                        "No gift card codes found. Codes need to be 16 characters (or Amazon-style XXXX-XXXXXX-XXXXX). You can still add one manually.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (result.cards.isNotEmpty()) {
                item {
                    Panel(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Applies to all cards", style = MaterialTheme.typography.titleSmall)
                            VaultField(
                                brand, { brand = it; brandTouched = true }, label = { Text("Brand") },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            )
                            VaultField(
                                batchAmount, { batchAmount = it }, label = { Text("Amount ₹ (fills empty ones)") },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                            ExpiryPickerField(batchExpiry, { batchExpiry = it }, "Expiry (fills empty ones)")
                            VaultField(
                                notes, { notes = it }, label = { Text("Note, e.g. bought via SmartBuy") },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Text(
                        "${result.cards.size} card${if (result.cards.size == 1) "" else "s"} found",
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(result.cards, key = { it.cardNumber }) { p ->
                    val d = draftOf(p)
                    val dup = p.cardNumber.uppercase() in existingNumbers
                    Panel(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(d.selected, { drafts[p.cardNumber] = d.copy(selected = it) })
                                Column(Modifier.weight(1f)) {
                                    Text(Fmt.cardNumber(p.cardNumber), style = MaterialTheme.typography.titleMedium)
                                    if (dup) Text("Already in your vault", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VaultField(
                                    d.pin, { drafts[p.cardNumber] = d.copy(pin = it.trim()) },
                                    label = { Text(if (d.pin.isEmpty()) "PIN (not found)" else "PIN") },
                                    singleLine = true, modifier = Modifier.weight(1f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                                )
                                VaultField(
                                    d.amount, { drafts[p.cardNumber] = d.copy(amount = it) },
                                    label = { Text("Amount ₹") }, singleLine = true, modifier = Modifier.weight(1f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                )
                            }
                            ExpiryPickerField(
                                d.expiry, { drafts[p.cardNumber] = d.copy(expiry = it) }, "Expiry",
                                emptyText = batchExpiry?.let { "Uses ${Fmt.date(it)}" } ?: "Not set",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GiftDetailScreen(
    card: GiftCard,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onToggleUsed: () -> Unit,
    onDelete: () -> Unit,
    onSaveNotes: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showPin by remember { mutableStateOf(false) }
    LaunchedEffect(showPin) { if (showPin) { delay(20_000); showPin = false } }

    Scaffold(
        topBar = {
            VaultTopBar(
                title = { Text(card.brand, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, "Edit") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, "Delete") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Surface(
                color = LocalVaultExtras.current.heroBg, contentColor = LocalVaultExtras.current.heroText,
                shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(card.amount?.let(Fmt::money) ?: "Amount not set", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(4.dp))
                    StatusText(card, onHero = true)
                }
            }
            Spacer(Modifier.height(12.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    FieldRow("Card number / code", Fmt.cardNumber(card.cardNumber), digits = true) {
                        CopyIcon("Copy code") { SecureClipboard.copy(ctx, card.cardNumber, "Code") }
                    }
                    if (card.pin.isNotEmpty()) {
                        RowDivider()
                        FieldRow("PIN", if (showPin) card.pin else "•".repeat(card.pin.length), digits = true) {
                            RevealIcon(showPin, "PIN") { showPin = !showPin }
                            CopyIcon("Copy PIN") { SecureClipboard.copy(ctx, card.pin, "PIN") }
                        }
                    }
                    card.expiry?.let { RowDivider(); FieldRow("Expiry", Fmt.date(it)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            NotesSection(card.notes, onSaveNotes)
            Spacer(Modifier.height(16.dp))
            if (card.used) SoftButton(onClick = onToggleUsed, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Mark as not used") }
            else PrimaryButton(onClick = onToggleUsed, modifier = Modifier.fillMaxWidth()) { Text("Mark as used") }
        }
    }

    VaultDialog(
        confirmDelete, { confirmDelete = false }, "Delete this gift card?",
        buttons = {
            TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            PrimaryButton(onClick = { confirmDelete = false; onDelete() }, danger = true) { Text("Delete") }
        },
    ) { Text("${card.brand} ${Fmt.maskedNumber(card.cardNumber)} will be removed from this phone.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
fun GiftEditScreen(existing: GiftCard?, onBack: () -> Unit, onSave: (GiftCard) -> Unit) {
    var brand by remember { mutableStateOf(existing?.brand.orEmpty()) }
    var number by remember { mutableStateOf(existing?.cardNumber.orEmpty()) }
    var pin by remember { mutableStateOf(existing?.pin.orEmpty()) }
    var amount by remember { mutableStateOf(existing?.amount?.let(Fmt::amountPlain).orEmpty()) }
    var expiry by remember { mutableStateOf(existing?.expiry) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }

    Scaffold(
        topBar = {
            VaultTopBar(
                title = { Text(if (existing == null) "Add gift card" else "Edit gift card") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
        bottomBar = {
            SaveBar(
                onClick = {
                    onSave(
                        (existing ?: GiftCard(brand = "", cardNumber = number)).copy(
                            brand = brand.trim().ifBlank { "Gift card" }, cardNumber = number.trim(), pin = pin,
                            amount = Fmt.parseAmount(amount), expiry = expiry, notes = notes.trim(),
                        ),
                    )
                },
                enabled = number.isNotBlank(),
                label = "Save gift card",
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VaultField(
                brand, { brand = it }, label = { Text("Brand") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            VaultField(
                number, { number = it.replace(" ", "").uppercase() }, label = { Text("Card number / code") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, capitalization = KeyboardCapitalization.Characters),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VaultField(
                    pin, { pin = it.trim() }, label = { Text("PIN") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    )
                VaultField(
                    amount, { amount = it }, label = { Text("Amount ₹") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            ExpiryPickerField(expiry, { expiry = it }, "Expiry")
            VaultField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        }
    }
}

/** "CARD PIN" on one line (just the card when there is no PIN). */
private fun GiftCard.cardPinLine(): String = if (pin.isEmpty()) cardNumber else "$cardNumber $pin"

private const val PINNED = "Pinned"
