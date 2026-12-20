package com.captaintorch.vault.reminder

import com.captaintorch.vault.data.GiftCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class GiftReminderTest {
    private val today = LocalDate.of(2026, 12, 20)
    private fun gift(expiry: LocalDate?, used: Boolean = false, days: List<Int>? = null) =
        GiftCard(id = "g1", brand = "Amazon", cardNumber = "X", amount = 1000.0, expiry = expiry, used = used, remindDays = days)

    @Test fun remindsBeforeExpiryWithDefaults() {
        val e = ReminderEntry.ofGift(gift(today.plusDays(40)), "Amazon gift card", listOf(30, 7, 1), 600, today)!!
        val dates = ReminderPlan.upcoming(e, today).map { it.date }
        assertEquals(listOf(today.plusDays(10), today.plusDays(33), today.plusDays(39)), dates.sorted())
    }

    @Test fun cardOwnDaysWinAndEmptyMeansOff() {
        val own = ReminderEntry.ofGift(gift(today.plusDays(40), days = listOf(2)), "t", listOf(30), 600, today)!!
        assertEquals(listOf(2), own.days)
        assertNull(ReminderEntry.ofGift(gift(today.plusDays(40), days = emptyList()), "t", listOf(30), 600, today))
    }

    @Test fun noReminderForUsedExpiredOrUndatedCards() {
        assertNull(ReminderEntry.ofGift(gift(today.plusDays(40), used = true), "t", listOf(7), 600, today))
        assertNull(ReminderEntry.ofGift(gift(today.minusDays(1)), "t", listOf(7), 600, today))
        assertNull(ReminderEntry.ofGift(gift(null), "t", listOf(7), 600, today))
        assertNull(ReminderEntry.ofGift(gift(today.plusDays(40)).spend(1000.0), "t", listOf(7), 600, today))
    }

    @Test fun firesOnceOnTheDayAndNeverAfterExpiry() {
        val e = ReminderEntry.ofGift(gift(today.plusDays(7)), "t", listOf(7), 600, today)!!
        val due = ReminderPlan.due(listOf(e), LocalDateTime.of(2026, 12, 20, 10, 0), emptySet()).single()
        assertEquals(today.plusDays(7), due.due)
        assertTrue(e.isGift)
        assertTrue(ReminderPlan.upcoming(e, today.plusDays(8)).isEmpty())
    }
}
