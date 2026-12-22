@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.captaintorch.vault.ui

import com.captaintorch.vault.diag.ErrorLog
import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.captaintorch.vault.data.GiftBrands
import com.captaintorch.vault.data.GiftCard
import com.captaintorch.vault.data.GiftPicker
import com.captaintorch.vault.data.GiftStatus
import com.captaintorch.vault.data.status
import com.captaintorch.vault.parse.GiftCardParser
import com.captaintorch.vault.parse.GiftScanner
import com.captaintorch.vault.parse.ParseResult
import com.captaintorch.vault.parse.ParsedCard
import com.captaintorch.vault.reminder.GiftReminderPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

// ── Small pieces ─────────────────────────────────────────────────────────────

/** The brand's colour with its initials: stands in for a logo (no brand artwork ships with the app). */
@Composable
fun BrandTile(brand: String, size: Dp = 40.dp, dim: Boolean = false) {
    val bg = Color(GiftBrands.color(brand))
    val fg = if (bg.luminance() > 0.55f) Color(0xFF1B2433) else Color.White
    // A quarter circle in the brand's second colour (or a soft tint of the main one) in the bottom corner
    val accent = GiftBrands.accent(brand)?.let { Color(it) } ?: (if (bg.luminance() > 0.55f) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.14f))
    Box(
        Modifier.size(size).alpha(if (dim) 0.45f else 1f).clip(RoundedCornerShape(size * 0.28f)).background(bg)
            .drawBehind { drawCircle(accent, radius = this.size.width * 0.42f, center = Offset(this.size.width, this.size.height)) },
        contentAlignment = Alignment.Center,
    ) {
        Text(GiftBrands.initials(brand), color = fg, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.38f).sp, maxLines = 1)
    }
}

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

/** "₹3,800 of ₹5,000" once part of the card is spent; just the value otherwise. */
private fun GiftCard.balanceLine(): String? {
    val face = amount ?: return null
    return if (uses.isEmpty()) Fmt.money(face) else "${Fmt.money(balance ?: 0.0)} of ${Fmt.money(face)}"
}

private fun daysText(days: List<Int>): String {
    if (days.isEmpty()) return "Off"
    val numbers = days.filter { it > 0 }.sortedDescending()
    val parts = buildList {
        if (numbers.isNotEmpty()) add(numbers.joinToString(", ") + " day${if (numbers == listOf(1)) "" else "s"} before")
        if (0 in days) add("on the day")
    }
    return parts.joinToString(" and ")
}

private val REMIND_CHOICES = listOf(30 to "30 days", 15 to "15 days", 7 to "A week", 3 to "3 days", 1 to "1 day", 0 to "On the day")

private fun timeText(minutes: Int): String = LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofPattern("h:mm a"))

private fun notificationsAllowed(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** "CARD PIN" on one line (just the card when there is no PIN). */
private fun GiftCard.cardPinLine(): String = if (pin.isEmpty()) cardNumber else "$cardNumber $pin"

private const val PINNED = "Pinned"

private enum class GiftFilter(val label: String) { ACTIVE("Active"), EXPIRED("Expired"), USED("Used"), ALL("All") }

enum class GiftSort(val label: String, val short: String) {
    BRAND("Brand", "Brand"), EXPIRY("Expiry, soonest", "Expiry"), BALANCE("Balance, highest", "Balance"), RECENT("Recently added", "Recent"),
}

private object GiftUi {
    private fun p(c: Context) = c.getSharedPreferences("ui", Context.MODE_PRIVATE)
    fun sort(c: Context) = p(c).getString("gift_sort", null)?.let { n -> GiftSort.entries.find { it.name == n } } ?: GiftSort.BRAND
    fun setSort(c: Context, s: GiftSort) = p(c).edit().putString("gift_sort", s.name).apply()
    fun compact(c: Context) = p(c).getBoolean("gift_compact", false)
    fun setCompact(c: Context, v: Boolean) = p(c).edit().putBoolean("gift_compact", v).apply()
}

// ── List ─────────────────────────────────────────────────────────────────────

@Composable
fun GiftListContent(
    cards: List<GiftCard>,
    pad: PaddingValues,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    onTogglePin: (GiftCard) -> Unit = {},
    onPay: () -> Unit = {},
    onUpdate: (List<GiftCard>) -> Unit = {},
    onDelete: (Set<String>) -> Unit = {},
    onRemindersChanged: () -> Unit = {},
    onExternalLaunch: () -> Unit = {},
    onToast: (String) -> Unit = {},
    active: Boolean = true,
) {
    val ctx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(GiftFilter.ACTIVE) }
    var sort by remember { mutableStateOf(GiftUi.sort(ctx)) }
    var sortMenu by remember { mutableStateOf(false) }
    var compact by remember { mutableStateOf(GiftUi.compact(ctx)) }
    var collapsed by rememberSaveable { mutableStateOf(listOf<String>()) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var showReminders by remember { mutableStateOf(false) }
    LaunchedEffect(active) { if (!active) selected = emptySet() }
    LaunchedEffect(cards) { selected = selected.filter { id -> cards.any { it.id == id } }.toSet() }
    BackHandler(enabled = active && selected.isNotEmpty()) { selected = emptySet() }

    val today = LocalDate.now()
    val live = cards.filter { it.status(today).let { s -> s == GiftStatus.ACTIVE || s == GiftStatus.EXPIRING } }
    val total = live.sumOf { it.balance ?: 0.0 }
    val expiring = live.count { it.status(today) == GiftStatus.EXPIRING }
    val year = today.year
    val savedThisYear = cards.filter { Instant.ofEpochMilli(it.addedAt).atZone(ZoneId.systemDefault()).year == year }.sumOf { it.saved ?: 0.0 }

    val q = query.trim()
    val visible = cards
        .filter {
            when (filter) {
                GiftFilter.ACTIVE -> it in live
                GiftFilter.EXPIRED -> it.status(today) == GiftStatus.EXPIRED
                GiftFilter.USED -> it.status(today) == GiftStatus.USED
                GiftFilter.ALL -> true
            }
        }
        .filter {
            q.isEmpty() || it.brand.contains(q, true) || it.notes.contains(q, true) || it.boughtFrom.contains(q, true) ||
                it.cardNumber.contains(q.replace(" ", ""), true)
        }
    val byExpiry = compareBy<GiftCard, LocalDate?>(nullsLast(naturalOrder())) { it.expiry }
    val comparator: Comparator<GiftCard> = when (sort) {
        GiftSort.BRAND, GiftSort.EXPIRY -> byExpiry
        GiftSort.BALANCE -> compareByDescending { it.balance ?: 0.0 }
        GiftSort.RECENT -> compareByDescending { it.addedAt }
    }
    val sorted = visible.sortedWith(comparator)
    val pinnedCards = sorted.filter { it.pinned }
    val rest = sorted.filterNot { it.pinned }
    // Pinned first as their own group; then one group per brand, or one flat list for the other sorts
    val groups: List<Pair<String, List<GiftCard>>> = buildList {
        if (pinnedCards.isNotEmpty()) add(PINNED to pinnedCards)
        if (sort == GiftSort.BRAND) {
            rest.groupBy { it.brand.ifBlank { "Gift card" } }.toSortedMap(String.CASE_INSENSITIVE_ORDER).forEach { (b, l) -> add(b to l) }
        } else if (rest.isNotEmpty()) add((if (pinnedCards.isEmpty()) "" else "Others") to rest)
    }
    val brandNames = if (sort == GiftSort.BRAND) groups.map { it.first }.filter { it != PINNED && it.isNotEmpty() } else emptyList()

    val listState = rememberLazyListState()
    val entrance = rememberListEntrance(start = active)
    val entranceOrder = groups.flatMap { it.second }.withIndex().associate { (i, c) -> c.id to i + 1 }
    val selecting = selected.isNotEmpty()

    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }

    Box(Modifier.fillMaxSize().padding(pad)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)) {
            item(key = "hero") {
                val x = LocalVaultExtras.current
                Surface(
                    color = x.heroBg, contentColor = x.heroText,
                    shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().enterIn(entrance, 0),
                ) {
                    Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 18.dp, bottom = 8.dp)) {
                        Text("Active balance", style = MaterialTheme.typography.labelLarge, color = x.heroText.copy(alpha = 0.8f))
                        Text(Fmt.money(total), style = MaterialTheme.typography.headlineMedium)
                        Text(style = MaterialTheme.typography.bodyMedium, text = "${live.size} active card${if (live.size == 1) "" else "s"}", color = x.heroText.copy(alpha = 0.8f))
                        if (expiring > 0) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Schedule, null, Modifier.size(16.dp), tint = x.heroWarn)
                                Spacer(Modifier.width(6.dp))
                                Text("$expiring expire${if (expiring == 1) "s" else ""} within 30 days", color = x.heroWarn, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (savedThisYear > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text("Saved ${Fmt.money(savedThisYear)} buying gift cards in $year", style = MaterialTheme.typography.labelLarge, color = x.heroText.copy(alpha = 0.9f))
                        }
                        Row(Modifier.padding(top = 4.dp)) {
                            TextButton(onClick = onPay, enabled = live.isNotEmpty()) {
                                Icon(Icons.Rounded.Payments, null, Modifier.size(18.dp), tint = x.heroText)
                                Text("  Pay an amount", color = x.heroText)
                            }
                            TextButton(onClick = { showReminders = true }) {
                                Icon(Icons.Rounded.Notifications, null, Modifier.size(18.dp), tint = x.heroText)
                                Text("  Reminders", color = x.heroText)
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
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box {
                        ToolbarIconButton(Icons.AutoMirrored.Rounded.Sort, "Sort: ${sort.label}") { sortMenu = true }
                        VaultMenu(sortMenu, { sortMenu = false }) {
                            MenuHeader("Sort by")
                            GiftSort.entries.forEach { o ->
                                DropdownMenuItem(
                                    text = { Text(o.label, fontWeight = if (o == sort) FontWeight.SemiBold else null) },
                                    onClick = { sort = o; GiftUi.setSort(ctx, o); sortMenu = false },
                                )
                            }
                        }
                    }
                    if (brandNames.size >= 2) CollapseAllButton(
                        allCollapsed = brandNames.all { it in collapsed },
                        onCollapseAll = { collapsed = brandNames },
                        onExpandAll = { collapsed = emptyList() },
                    )
                    Spacer(Modifier.weight(1f))
                    Segmented(
                        listOf(Segment(false, "Card view", Icons.Rounded.ViewAgenda), Segment(true, "Compact view", Icons.Rounded.ViewHeadline)),
                        compact, { compact = it; GiftUi.setCompact(ctx, it) }, Modifier.width(96.dp), height = TOOLBAR_H,
                    )
                }
            }
            if (visible.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.CardGiftcard, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            when {
                                cards.isEmpty() -> "No gift cards yet"
                                q.isNotEmpty() -> "No gift card matches \"$q\""
                                else -> "No ${filter.label.lowercase()} gift cards"
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (cards.isEmpty()) Text(
                            "Paste an email or SMS with codes and PINs, scan a card, or share it to TorchKeep from any app.",
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            groups.forEach { (title, list) ->
                val isBrand = sort == GiftSort.BRAND && title != PINNED
                val isCollapsed = isBrand && title in collapsed
                if (title.isNotEmpty()) item(key = "h-$title") {
                    val sum = list.filter { it in live }.sumOf { it.balance ?: 0.0 }
                    Row(Modifier.animateItem().fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (title == PINNED) Icon(Icons.Rounded.PushPin, null, Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (isBrand) Box(Modifier.padding(start = 4.dp)) { BrandTile(title, 22.dp) }
                        Box(Modifier.weight(1f)) {
                            SectionHeader(
                                title + if (sum > 0) " · ${Fmt.money(sum)}" else "", list.size,
                                collapsed = isCollapsed,
                                onToggle = if (isBrand) ({ collapsed = if (title in collapsed) collapsed - title else collapsed + title }) else null,
                            )
                        }
                        // Every card shown under this header (respects filter and search), one "CARD PIN" per line
                        CopyButton("Copy all ${list.size}", modifier = Modifier.width(IntrinsicSize.Max)) {
                            SecureClipboard.copy(ctx, list.joinToString("\n") { it.cardPinLine() }, "${list.size} ${title.ifBlank { "gift" }} card${if (list.size == 1) "" else "s"}")
                        }
                    }
                }
                if (!isCollapsed) items(list, key = { "$title/${it.id}" }) { c ->
                    val isSel = c.id in selected
                    val cs = MaterialTheme.colorScheme
                    Panel(
                        Modifier.animateItem().enterIn(entrance, entranceOrder[c.id] ?: 0).fillMaxWidth().padding(vertical = if (compact) 3.dp else 4.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .combinedClickable(
                                onClickLabel = if (selecting) "Select" else "Open",
                                onLongClickLabel = "Select",
                                onLongClick = { toggle(c.id) },
                                onClick = { if (selecting) toggle(c.id) else onOpen(c.id) },
                            ),
                        color = if (isSel) cs.primaryContainer else cs.surfaceContainer,
                    ) {
                        val dim = c.status(today) == GiftStatus.USED || c.status(today) == GiftStatus.EXPIRED
                        if (compact) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                BrandTile(c.brand, 32.dp, dim)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${c.brand.ifBlank { "Gift card" }} ${Fmt.maskedNumber(c.cardNumber)}", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    StatusText(c)
                                }
                                c.balance?.let { Spacer(Modifier.width(8.dp)); Text(Fmt.money(it), style = MaterialTheme.typography.titleMedium) }
                            }
                        } else {
                            Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                BrandTile(c.brand, 40.dp, dim)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    if (!isBrand && c.brand.isNotBlank()) Text(c.brand, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(Fmt.maskedNumber(c.cardNumber), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 2.dp))
                                    StatusText(c)
                                    if (c.notes.isNotBlank()) Text(c.notes, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                c.balanceLine()?.let { Spacer(Modifier.width(12.dp)); Text(it, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End) }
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
        }

        if (selecting) {
            val chosen = cards.filter { it.id in selected }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(18.dp), shadowElevation = 6.dp,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
            ) {
                Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, "Cancel selection") }
                    Text("${selected.size} selected", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        SecureClipboard.copy(ctx, chosen.joinToString("\n") { it.cardPinLine() }, "${chosen.size} gift card${if (chosen.size == 1) "" else "s"}")
                        selected = emptySet()
                    }) { Icon(Icons.Rounded.ContentCopy, "Copy codes and PINs") }
                    IconButton(onClick = {
                        onUpdate(chosen.map { it.copy(used = true) })
                        onToast("Marked ${chosen.size} as used")
                        selected = emptySet()
                    }) { Icon(Icons.Rounded.DoneAll, "Mark as used") }
                    IconButton(onClick = { confirmBulkDelete = true }) { Icon(Icons.Rounded.Delete, "Delete") }
                }
            }
        } else {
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

    VaultDialog(
        confirmBulkDelete, { confirmBulkDelete = false }, "Delete ${selected.size} gift card${if (selected.size == 1) "" else "s"}?",
        buttons = {
            TextButton(onClick = { confirmBulkDelete = false }) { Text("Cancel") }
            PrimaryButton(onClick = {
                confirmBulkDelete = false
                val n = selected.size
                onDelete(selected); selected = emptySet()
                onToast("Deleted $n gift card${if (n == 1) "" else "s"}")
            }, danger = true) { Text("Delete") }
        },
    ) { Text("They will be removed from this phone.", color = MaterialTheme.colorScheme.onSurfaceVariant) }

    GiftRemindersDialog(showReminders, { showReminders = false }, onRemindersChanged, onExternalLaunch)
}

// ── Reminder settings ────────────────────────────────────────────────────────

/** Default expiry reminders for all gift cards (a card can override them on its details page). */
@Composable
private fun GiftRemindersDialog(open: Boolean, onDismiss: () -> Unit, onChanged: () -> Unit, onExternalLaunch: () -> Unit) {
    val ctx = LocalContext.current
    var days by remember(open) { mutableStateOf(GiftReminderPrefs.days(ctx).toSet()) }
    var at by remember(open) { mutableStateOf(GiftReminderPrefs.at(ctx)) }
    var pickTime by remember { mutableStateOf(false) }
    var msg by remember(open) { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) msg = "Notifications are off for TorchKeep, so reminders can't show. Allow them in Settings > Apps > TorchKeep."
    }
    fun save(d: Set<Int>, t: Int) {
        days = d; at = t
        GiftReminderPrefs.set(ctx, d.toList(), t)
        onChanged()
        if (d.isNotEmpty() && !notificationsAllowed(ctx) && android.os.Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    VaultDialog(
        open, onDismiss, "Gift card reminders", icon = Icons.Rounded.Notifications,
        buttons = { TextButton(onClick = onDismiss) { Text("Done") } },
    ) {
        Text(
            "Get a reminder before a gift card expires, so its balance isn't lost. Used and spent cards are skipped.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoicePill(days.isEmpty(), "Off") { save(emptySet(), at) }
            REMIND_CHOICES.forEach { (d, label) -> ChoicePill(d in days, label) { save(if (d in days) days - d else days + d, at) } }
        }
        if (days.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Reminders ${daysText(days.toList())}, at ${timeText(at)}.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { pickTime = true }) { Text("Change time") }
            }
            ReminderHealth(onExternalLaunch)
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Text(
            "Only the brand, balance and expiry date are kept outside the vault for this, encrypted with a separate hardware key. Never the code or PIN.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (pickTime) {
        val state = rememberTimePickerState(at / 60, at % 60, is24Hour = false)
        VaultDialog(
            true, { pickTime = false }, "Reminder time",
            buttons = {
                TextButton(onClick = { pickTime = false }) { Text("Cancel") }
                TextButton(onClick = { save(days, state.hour * 60 + state.minute); pickTime = false }) { Text("OK") }
            },
        ) { TimePicker(state) }
    }
}

// ── Adding: paste, share or scan ─────────────────────────────────────────────

private data class Draft(val selected: Boolean, val pin: String, val amount: String, val expiry: LocalDate?)

@Composable
fun GiftPasteScreen(
    initialText: String,
    existingNumbers: Set<String>,
    onBack: () -> Unit,
    onManual: () -> Unit,
    onSave: (List<GiftCard>) -> Unit,
    ownBrands: List<String> = emptyList(),
    creditTitles: List<String> = emptyList(),
    onExternalLaunch: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(initialText) }
    val result = remember(text) { if (text.isBlank()) ParseResult(emptyList(), null) else GiftCardParser.parse(text) }
    val drafts = remember { mutableStateMapOf<String, Draft>() }
    var brand by remember { mutableStateOf("") }
    var brandTouched by remember { mutableStateOf(false) }
    var batchAmount by remember { mutableStateOf("") }
    var batchExpiry by remember { mutableStateOf<LocalDate?>(null) }
    var notes by remember { mutableStateOf("") }
    var boughtFrom by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("") }
    var paidWith by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var scanMsg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(result.brand) { if (!brandTouched) brand = result.brand.orEmpty() }

    fun draftOf(p: ParsedCard) = drafts[p.cardNumber] ?: Draft(
        selected = com.captaintorch.vault.security.NumberKeys.of(p.cardNumber) !in existingNumbers,
        pin = p.pin.orEmpty(),
        amount = p.amount?.let(Fmt::amountPlain).orEmpty(),
        expiry = p.expiry,
    )

    val discountPct = discount.replace("%", "").trim().toDoubleOrNull()?.takeIf { it > 0 && it < 100 }
    val selectedCount = result.cards.count { draftOf(it).selected }

    // Photo scan: text and barcodes read on the phone, then parsed like a paste
    fun runScan(uri: Uri, temp: File?) {
        scanning = true; scanMsg = null
        scope.launch {
            val r = runCatching { GiftScanner.scan(ctx, uri) }
            temp?.delete()
            scanning = false
            r.onSuccess { s ->
                if (s.isBlank()) scanMsg = "Nothing readable in that photo. Try closer, in good light."
                else { text = if (text.isBlank()) s else text.trimEnd() + "\n" + s; scanMsg = null }
            }.onFailure { e -> ErrorLog.record(ctx, "Gift card photo scan", e); scanMsg = "Photo scan failed. Try a sharper photo, or type the code." }
        }
    }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        cameraFile = null
        if (f == null) return@rememberLauncherForActivityResult
        if (!ok || f.length() == 0L) { f.delete(); return@rememberLauncherForActivityResult }
        runScan(FileProvider.getUriForFile(ctx, "${ctx.packageName}.scans", f), f)
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) runScan(uri, null) }
    fun launchCamera() {
        val dir = File(ctx.cacheDir, "scans").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "gift-${System.nanoTime()}.jpg")
        cameraFile = f
        runCatching { takePhoto.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.scans", f)) }
            .onSuccess { onExternalLaunch() }
            .onFailure { cameraFile = null; scanMsg = "No camera app found." }
    }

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
                            val amount = Fmt.parseAmount(d.amount) ?: Fmt.parseAmount(batchAmount)
                            if (!d.selected) null else GiftCard(
                                brand = brand.trim().ifBlank { "Gift card" },
                                cardNumber = p.cardNumber,
                                pin = d.pin.trim(),
                                amount = amount,
                                expiry = d.expiry ?: batchExpiry,
                                notes = notes.trim(),
                                boughtFrom = boughtFrom.trim(),
                                paidWith = paidWith.trim(),
                                paid = if (amount != null && discountPct != null) Math.round(amount * (100 - discountPct)) / 100.0 else null,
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
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        val cm = ctx.getSystemService(ClipboardManager::class.java)
                        cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.let { text = it }
                    }) { Icon(Icons.Rounded.ContentPaste, null); Text("  Paste") }
                    TextButton(onClick = ::launchCamera, enabled = !scanning) { Icon(Icons.Rounded.CameraAlt, null); Text("  Scan") }
                    TextButton(onClick = {
                        onExternalLaunch()
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, enabled = !scanning) { Icon(Icons.Rounded.Photo, null); Text("  Screenshot") }
                    if (text.isNotEmpty()) TextButton(onClick = { text = ""; drafts.clear() }) { Text("Clear") }
                }
                if (scanning) Text("Reading the photo…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                scanMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                Text(
                    "Card numbers, PINs, amounts and expiry are picked up automatically, also from a photo, screenshot or QR code. Nothing leaves your phone.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (text.isNotBlank() && result.cards.isEmpty() && !scanning) {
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
                            SuggestField(
                                brand, { brand = it; brandTouched = true }, "Brand",
                                GiftBrands.suggestions(brand, ownBrands).map { Suggestion(it) },
                                { brand = it.label; brandTouched = true }, Modifier.fillMaxWidth(),
                            )
                            VaultField(
                                batchAmount, { batchAmount = it }, label = { Text("Amount ₹ (fills empty ones)") },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                            ExpiryPickerField(batchExpiry, { batchExpiry = it }, "Expiry (fills empty ones)")
                            Text("Purchase (optional, for your savings total)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SuggestField(
                                boughtFrom, { boughtFrom = it }, "Bought from",
                                GiftBrands.sellers.filter { boughtFrom.isBlank() || it.contains(boughtFrom.trim(), true) }.map { Suggestion(it) },
                                { boughtFrom = it.label }, Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                VaultField(
                                    discount, { discount = it.take(6) }, label = { Text("Discount %") }, singleLine = true,
                                    modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    isError = discount.isNotBlank() && discountPct == null,
                                )
                                Box(Modifier.weight(1.4f)) {
                                    SuggestField(
                                        paidWith, { paidWith = it }, "Paid with",
                                        creditTitles.filter { paidWith.isBlank() || it.contains(paidWith.trim(), true) }.map { Suggestion(it) },
                                        { paidWith = it.label }, Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            VaultField(
                                notes, { notes = it }, label = { Text("Note") },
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
                    val dup = com.captaintorch.vault.security.NumberKeys.of(p.cardNumber) in existingNumbers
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

// ── Details ──────────────────────────────────────────────────────────────────

@Composable
fun GiftDetailScreen(
    card: GiftCard,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onToggleUsed: () -> Unit,
    onDelete: () -> Unit,
    onSaveNotes: (String) -> Unit,
    onUpdate: (GiftCard) -> Unit = {},
    onExternalLaunch: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showPin by remember { mutableStateOf(false) }
    var recordUse by remember { mutableStateOf(false) }
    var editReminders by remember { mutableStateOf(false) }
    LaunchedEffect(showPin) { if (showPin) { delay(20_000); showPin = false } }
    val brandInfo = GiftBrands.find(card.brand)
    val status = card.status()
    val canSpend = status == GiftStatus.ACTIVE || status == GiftStatus.EXPIRING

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
            val x = LocalVaultExtras.current
            Surface(color = x.heroBg, contentColor = x.heroText, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                card.balance?.let { Fmt.money(it) + if (card.uses.isNotEmpty()) " left" else "" } ?: "Amount not set",
                                style = MaterialTheme.typography.headlineMedium,
                            )
                            if (card.uses.isNotEmpty() && card.amount != null) {
                                Text("of ${Fmt.money(card.amount)} · ${Fmt.money(card.spent)} spent", style = MaterialTheme.typography.bodyMedium, color = x.heroText.copy(alpha = 0.8f))
                            }
                        }
                        BrandTile(card.brand, 48.dp)
                    }
                    if (card.uses.isNotEmpty() && card.amount != null && card.amount > 0) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { ((card.balance ?: 0.0) / card.amount).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = x.heroText, trackColor = x.heroText.copy(alpha = 0.2f), drawStopIndicator = {},
                        )
                    }
                    Spacer(Modifier.height(6.dp))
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
            if (canSpend) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(onClick = { recordUse = true }, modifier = Modifier.weight(1f)) { Text("Record a spend") }
                    SoftButton(onClick = onToggleUsed, modifier = Modifier.weight(1f).height(48.dp)) { Text("Mark as used") }
                }
            } else if (card.used) {
                SoftButton(onClick = onToggleUsed, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Mark as not used") }
            }
            brandInfo?.redeemUrl?.let { url ->
                if (canSpend) TextButton(onClick = {
                    SecureClipboard.copy(ctx, card.cardNumber, "Code")
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onSuccess { onExternalLaunch() }
                }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                    Text("  Copy code and open ${brandInfo.name}'s redeem page")
                }
            }

            if (card.uses.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Spends", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        card.uses.asReversed().forEachIndexed { i, u ->
                            if (i > 0) RowDivider()
                            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(Fmt.money(u.amount), style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        listOf(Fmt.date(u.date), u.note).filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onUpdate(card.removeUse(u.id)) }) { Icon(Icons.Rounded.Close, "Remove this spend") }
                            }
                        }
                    }
                }
            }

            if (card.boughtFrom.isNotBlank() || card.paid != null || card.paidWith.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text("Purchase", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        val rows = buildList {
                            if (card.boughtFrom.isNotBlank()) add("Bought from" to card.boughtFrom)
                            card.paid?.let { add("Paid" to Fmt.money(it)) }
                            if (card.paidWith.isNotBlank()) add("Paid with" to card.paidWith)
                            card.saved?.let { s ->
                                val pct = card.amount?.takeIf { it > 0 }?.let { " (%.1f%%)".format(java.util.Locale.US, s * 100 / it) }.orEmpty()
                                add("Saved" to Fmt.money(s) + pct)
                            }
                        }
                        rows.forEachIndexed { i, (k, v) -> if (i > 0) RowDivider(); FieldRow(k, v) }
                    }
                }
            }

            if (card.expiry != null && canSpend) {
                Spacer(Modifier.height(12.dp))
                Panel(Modifier.fillMaxWidth(), onClick = { editReminders = true }) {
                    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Notifications, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Expiry reminders", style = MaterialTheme.typography.bodyLarge)
                            val own = card.remindDays
                            Text(
                                if (own == null) "Default: ${daysText(GiftReminderPrefs.days(ctx))}" else daysText(own),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text("Change", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            NotesSection(card.notes, onSaveNotes)
        }
    }

    RecordSpendDialog(recordUse, card, { recordUse = false }) { value, note -> onUpdate(card.spend(value, note)); recordUse = false }

    CardRemindersDialog(editReminders, card.remindDays, { editReminders = false }) { onUpdate(card.copy(remindDays = it)) }

    VaultDialog(
        confirmDelete, { confirmDelete = false }, "Delete this gift card?",
        buttons = {
            TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            PrimaryButton(onClick = { confirmDelete = false; onDelete() }, danger = true) { Text("Delete") }
        },
    ) { Text("${card.brand} ${Fmt.maskedNumber(card.cardNumber)} will be removed from this phone.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun RecordSpendDialog(open: Boolean, card: GiftCard, onDismiss: () -> Unit, onSave: (Double, String) -> Unit) {
    var amount by remember(open) { mutableStateOf("") }
    var note by remember(open) { mutableStateOf("") }
    val value = Fmt.parseAmount(amount)
    val left = card.balance
    val over = value != null && left != null && value > left + 0.005
    VaultDialog(
        open, onDismiss, "Record a spend",
        buttons = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            PrimaryButton(onClick = { value?.let { onSave(it, note.trim()) } }, enabled = value != null && !over) { Text("Save") }
        },
    ) {
        if (left != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${Fmt.money(left)} left on this card", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = { amount = Fmt.amountPlain(left) }) { Text("All of it") }
            }
        }
        VaultField(
            amount, { amount = it }, label = { Text("Amount spent ₹") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = over,
            supportingText = if (over) ({ Text("More than what's left") }) else null,
        )
        VaultField(note, { note = it }, label = { Text("Note, e.g. order or item (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    }
}

/** One card's reminder days: the default for all gift cards, its own days, or none. */
@Composable
private fun CardRemindersDialog(open: Boolean, current: List<Int>?, onDismiss: () -> Unit, onSave: (List<Int>?) -> Unit) {
    val ctx = LocalContext.current
    val defaults = remember(open) { GiftReminderPrefs.days(ctx) }
    var own by remember(open) { mutableStateOf(current?.toSet()) }
    VaultDialog(
        open, onDismiss, "Expiry reminders", icon = Icons.Rounded.Notifications,
        buttons = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            TextButton(onClick = { onSave(own?.sorted()); onDismiss() }) { Text("Save") }
        },
    ) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoicePill(own == null, "Default") { own = null }
            ChoicePill(own?.isEmpty() == true, "Off") { own = emptySet() }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val mine = own
            REMIND_CHOICES.forEach { (d, label) ->
                ChoicePill(mine != null && d in mine, label) {
                    val base = mine ?: emptySet()
                    own = if (d in base) base - d else base + d
                }
            }
        }
        val mine = own
        Text(
            if (mine == null) "Uses the default for all gift cards: ${daysText(defaults)}. Change the default from Reminders on the gift card list."
            else "Only this card: ${daysText(mine.toList())}.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ── Edit ─────────────────────────────────────────────────────────────────────

@Composable
fun GiftEditScreen(
    existing: GiftCard?,
    onBack: () -> Unit,
    onSave: (GiftCard) -> Unit,
    ownBrands: List<String> = emptyList(),
    creditTitles: List<String> = emptyList(),
    /** Codes of the other gift cards in the vault, upper case: typing one of these blocks Save. */
    otherNumbers: Set<String> = emptySet(),
) {
    var brand by remember { mutableStateOf(existing?.brand.orEmpty()) }
    var number by remember { mutableStateOf(existing?.cardNumber.orEmpty()) }
    val duplicate = number.isNotBlank() && com.captaintorch.vault.security.NumberKeys.of(number) in otherNumbers
    var pin by remember { mutableStateOf(existing?.pin.orEmpty()) }
    var amount by remember { mutableStateOf(existing?.amount?.let(Fmt::amountPlain).orEmpty()) }
    var expiry by remember { mutableStateOf(existing?.expiry) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var boughtFrom by remember { mutableStateOf(existing?.boughtFrom.orEmpty()) }
    var paid by remember { mutableStateOf(existing?.paid?.let(Fmt::amountPlain).orEmpty()) }
    var paidWith by remember { mutableStateOf(existing?.paidWith.orEmpty()) }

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
                            boughtFrom = boughtFrom.trim(), paid = Fmt.parseAmount(paid), paidWith = paidWith.trim(),
                        ),
                    )
                },
                enabled = number.isNotBlank() && !duplicate,
                label = "Save gift card",
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SuggestField(
                brand, { brand = it }, "Brand", GiftBrands.suggestions(brand, ownBrands).map { Suggestion(it) },
                { brand = it.label }, Modifier.fillMaxWidth(),
            )
            VaultField(
                number, { number = it.replace(" ", "").uppercase() }, label = { Text("Card number / code") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                isError = duplicate,
                supportingText = if (duplicate) {
                    { Text("This gift card is already saved") }
                } else null,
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
            Text("Purchase (optional)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SuggestField(
                boughtFrom, { boughtFrom = it }, "Bought from",
                GiftBrands.sellers.filter { boughtFrom.isBlank() || it.contains(boughtFrom.trim(), true) }.map { Suggestion(it) },
                { boughtFrom = it.label }, Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VaultField(
                    paid, { paid = it }, label = { Text("Price paid ₹") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Box(Modifier.weight(1.4f)) {
                    SuggestField(
                        paidWith, { paidWith = it }, "Paid with",
                        creditTitles.filter { paidWith.isBlank() || it.contains(paidWith.trim(), true) }.map { Suggestion(it) },
                        { paidWith = it.label }, Modifier.fillMaxWidth(),
                    )
                }
            }
            VaultField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        }
    }
}

// ── Pay an amount ────────────────────────────────────────────────────────────

/**
 * "I need ₹4,500 on Amazon": picks the cards that cover it, soonest expiry first, ready to copy,
 * then records the spend across them.
 */
@Composable
fun GiftPayScreen(
    cards: List<GiftCard>,
    onBack: () -> Unit,
    onSave: (List<GiftCard>, String) -> Unit,
) {
    val ctx = LocalContext.current
    val spendable = remember(cards) { GiftPicker.spendable(cards) }
    val brands = remember(spendable) {
        spendable.groupBy { it.brand.ifBlank { "Gift card" } }.mapValues { (_, l) -> l.sumOf { it.balance ?: 0.0 } }
            .toList().sortedByDescending { it.second }
    }
    var brand by rememberSaveable { mutableStateOf(brands.firstOrNull()?.first.orEmpty()) }
    var amountText by rememberSaveable { mutableStateOf("") }
    val amount = Fmt.parseAmount(amountText)
    val pool = spendable.filter { it.brand.ifBlank { "Gift card" } == brand }
    val available = pool.sumOf { it.balance ?: 0.0 }
    val picked = if (amount == null) emptyList() else GiftPicker.pick(pool, amount)
    val pickedSum = picked.sumOf { it.balance ?: 0.0 }
    val covers = amount != null && pickedSum >= amount - 0.005
    val spendNow = if (amount == null) 0.0 else minOf(amount, pickedSum)
    val after = GiftPicker.spendAcross(picked, spendNow)

    Scaffold(
        topBar = {
            VaultTopBar(
                title = { Text("Pay with gift cards") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                if (brands.isEmpty()) {
                    Text("No active gift cards with a balance.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("Brand", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        brands.forEach { (b, sum) -> ChoicePill(b == brand, "$b · ${Fmt.money(sum)}") { brand = b } }
                    }
                    Spacer(Modifier.height(10.dp))
                    VaultField(
                        amountText, { amountText = it }, label = { Text("Amount to pay ₹") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        supportingText = { Text("${Fmt.money(available)} available on $brand") },
                    )
                }
            }
            if (amount != null && picked.isNotEmpty()) {
                item {
                    Text(
                        if (covers) "${picked.size} card${if (picked.size == 1) "" else "s"} cover it · ${Fmt.money(pickedSum)} in total"
                        else "Not enough: all $brand cards together have ${Fmt.money(pickedSum)}, ${Fmt.money(amount - pickedSum)} short",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (covers) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    )
                    Text(
                        "Soonest-expiring first, so nothing runs out unused.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(picked, key = { it.id }) { c ->
                    val take = (c.balance ?: 0.0) - (after.find { it.id == c.id }?.balance ?: 0.0)
                    Panel(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            BrandTile(c.brand, 32.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(Fmt.maskedNumber(c.cardNumber), style = MaterialTheme.typography.bodyLarge)
                                StatusText(c)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Fmt.money(take), style = MaterialTheme.typography.titleMedium)
                                if (take < (c.balance ?: 0.0) - 0.005) Text("of ${Fmt.money(c.balance ?: 0.0)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(onClick = {
                            SecureClipboard.copy(ctx, picked.joinToString("\n") { it.cardPinLine() }, "${picked.size} gift card${if (picked.size == 1) "" else "s"}")
                        }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                            Text("  Copy ${picked.size} code${if (picked.size == 1) "" else "s"} with PINs")
                        }
                        SoftButton(
                            onClick = { onSave(after, "Spent ${Fmt.money(spendNow)} across ${picked.size} card${if (picked.size == 1) "" else "s"}") },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("Record ${Fmt.money(spendNow)} spent") }
                        SoftButton(
                            onClick = { onSave(picked.map { it.copy(used = true) }, "Marked ${picked.size} as used") },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("Mark these ${picked.size} as used") }
                        Text(
                            "Adding a card to an account (like Amazon Pay balance) moves its whole value there: use \"Mark as used\" for that.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
