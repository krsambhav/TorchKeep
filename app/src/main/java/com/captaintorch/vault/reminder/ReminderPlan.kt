package com.captaintorch.vault.reminder

import com.captaintorch.vault.data.CreditCard
import com.captaintorch.vault.data.GiftCard
import com.captaintorch.vault.data.VaultJson
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What a card's reminders need, without any card details: title, due rule, reminder days and time. */
data class ReminderEntry(
    val id: String,
    val title: String,
    val dueDay: Int?,
    val billDay: Int?,
    val dueAfterBill: Int?,
    val days: List<Int>,
    val at: Int,
    /** Gift cards: the one date that matters (expiry). Null for credit card payment dues. */
    val expiry: LocalDate? = null,
) {
    val isGift: Boolean get() = expiry != null
    private val rule get() = CreditCard(id = id, number = "", dueDay = dueDay, billDay = billDay, dueAfterBill = dueAfterBill)
    fun nextDue(today: LocalDate): LocalDate? =
        if (expiry != null) expiry.takeIf { !it.isBefore(today) } else rule.nextDue(today)
    val time: LocalTime get() = LocalTime.of(at / 60, at % 60)

    companion object {
        fun of(c: CreditCard): ReminderEntry? =
            if (!c.hasDue || c.remindDays.isEmpty()) null
            else ReminderEntry(c.id, c.title, c.dueDay, c.billDay, c.dueAfterBill, c.remindDays.distinct().sorted(), c.remindAt)

        /**
         * A gift card's expiry reminders: only while it can still be spent. [title] is shown in the
         * notification (brand and balance, never the code). [defaultDays] applies when the card has none of its own.
         */
        fun ofGift(g: GiftCard, title: String, defaultDays: List<Int>, at: Int, today: LocalDate = LocalDate.now()): ReminderEntry? {
            val expiry = g.expiry ?: return null
            if (g.used || g.spentOut || expiry.isBefore(today)) return null
            val days = (g.remindDays ?: defaultDays).distinct().sorted()
            if (days.isEmpty()) return null
            return ReminderEntry(GIFT_PREFIX + g.id, title, null, null, null, days, at, expiry)
        }

        const val GIFT_PREFIX = "gift:"
    }
}

/** A reminder that should show on [date] for the payment due on [due]. */
data class Reminder(val entry: ReminderEntry, val date: LocalDate, val due: LocalDate) {
    val key get() = "${entry.id}@$date"
    val at: LocalDateTime get() = date.atTime(entry.time)
}

/** Pure scheduling rules, kept apart from Android so they can be tested. */
object ReminderPlan {
    /** Reminders of [e] on or after [today], for the next two due dates. */
    fun upcoming(e: ReminderEntry, today: LocalDate): List<Reminder> {
        // A schedule saved from a damaged vault can hold a date too far off to count from or set an alarm for
        val first = e.nextDue(today)?.takeIf(VaultJson::saneDate) ?: return emptyList()
        val second = e.nextDue(first.plusDays(1))
        return listOfNotNull(first, second).flatMap { due -> e.days.map { Reminder(e, due.minusDays(it.toLong()), due) } }
            .filter { !it.date.isBefore(today) }
            .distinctBy { it.key }
    }

    /** [upcoming] for every entry; one that can't be worked out is skipped so the others still remind. */
    private fun allUpcoming(entries: List<ReminderEntry>, today: LocalDate): List<Reminder> =
        entries.flatMap { e -> runCatching { upcoming(e, today).onEach { it.at } }.getOrDefault(emptyList()) }

    /** Reminders that should be showing at [now] and haven't been shown yet (missed ones from earlier today too). */
    fun due(entries: List<ReminderEntry>, now: LocalDateTime, shown: Set<String>): List<Reminder> =
        allUpcoming(entries, now.toLocalDate())
            .filter { it.date == now.toLocalDate() && !it.at.isAfter(now) && it.key !in shown }

    /** When the next alarm should go off, or null if there's nothing to remind. */
    fun nextAlarm(entries: List<ReminderEntry>, now: LocalDateTime, shown: Set<String>): LocalDateTime? =
        allUpcoming(entries, now.toLocalDate())
            .filter { it.key !in shown }
            .minOfOrNull { maxOf(it.at, now.plusSeconds(5)) }
}
