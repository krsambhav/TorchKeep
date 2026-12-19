package com.captaintorch.vault.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DueDateTest {
    private fun card(day: Int?) = CreditCard(number = "4111111111111111", dueDay = day)

    @Test fun laterThisMonth() = assertEquals(LocalDate.of(2026, 12, 15), card(15).nextDue(LocalDate.of(2026, 12, 10)))
    @Test fun todayCounts() = assertEquals(LocalDate.of(2026, 12, 10), card(10).nextDue(LocalDate.of(2026, 12, 10)))
    @Test fun rollsToNextMonthAndYear() = assertEquals(LocalDate.of(2027, 1, 5), card(5).nextDue(LocalDate.of(2026, 12, 10)))
    @Test fun clampsToShortMonth() = assertEquals(LocalDate.of(2027, 2, 28), card(31).nextDue(LocalDate.of(2027, 2, 1)))
    @Test fun clampedDayThenNextMonthUsesFullDay() = assertEquals(LocalDate.of(2027, 3, 31), card(31).nextDue(LocalDate.of(2027, 3, 1)))
    @Test fun noDueDay() = assertNull(card(null).nextDue())

    @Test fun jsonRoundTripKeepsNewFields() {
        val c = CreditCard(number = "4111111111111111", pinned = true, dueDay = 18, remindDays = listOf(1, 3))
        val g = GiftCard(brand = "Amazon", cardNumber = "AQ12-3456", pin = "1234", pinned = true)
        val back = VaultJson.decode(VaultJson.encode(VaultData(listOf(c), listOf(g))))
        assertEquals(c, back.creditCards.single())
        assertEquals(g, back.giftCards.single())
    }

    private fun billCard(bill: Int, after: Int) = CreditCard(number = "4111111111111111", billDay = bill, dueAfterBill = after)

    @Test fun billPlusDaysInsideMonth() = assertEquals(LocalDate.of(2026, 12, 21), billCard(3, 18).nextDue(LocalDate.of(2026, 12, 10)))
    @Test fun billPlusDaysCrossesMonth() = assertEquals(LocalDate.of(2027, 1, 2), billCard(15, 18).nextDue(LocalDate.of(2026, 12, 20)))
    @Test fun billPlusDaysFollowsMonthLength() =
        // Bill on 15 Feb + 18 days = 5 Mar (28-day Feb), not 3 Mar
        assertEquals(LocalDate.of(2027, 3, 5), billCard(15, 18).nextDue(LocalDate.of(2027, 2, 20)))
    @Test fun billPlusDaysTodayCounts() = assertEquals(LocalDate.of(2026, 12, 21), billCard(3, 18).nextDue(LocalDate.of(2026, 12, 21)))

    @Test fun oldBackupWithSingleReminderStillReads() {
        val json = """{"version":1,"creditCards":[{"id":"a","number":"4111111111111111","dueDay":5,"remindDaysBefore":3}],"giftCards":[]}"""
        val c = VaultJson.decode(json).creditCards.single()
        assertEquals(listOf(3), c.remindDays)
        assertEquals(CreditCard.DEFAULT_REMIND_AT, c.remindAt)
    }

    @Test fun billRuleRoundTrips() {
        val c = CreditCard(number = "4111111111111111", billDay = 3, dueAfterBill = 18, remindDays = listOf(0, 5), remindAt = 21 * 60 + 30)
        assertEquals(c, VaultJson.decode(VaultJson.encode(VaultData(listOf(c), emptyList()))).creditCards.single())
    }
}
