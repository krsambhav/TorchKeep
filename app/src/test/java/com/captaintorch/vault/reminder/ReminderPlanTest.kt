package com.captaintorch.vault.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ReminderPlanTest {
    private fun entry(days: List<Int>, at: Int = 10 * 60, dueDay: Int? = 20, bill: Int? = null, after: Int? = null) =
        ReminderEntry("c1", "HDFC Regalia Gold", dueDay, bill, after, days, at)

    @Test fun severalRemindersPerCycle() {
        val r = ReminderPlan.upcoming(entry(listOf(0, 3, 7)), LocalDate.of(2026, 12, 1)).map { it.date }
        assertEquals(LocalDate.of(2026, 12, 13), r[0].let { r.min() })
        assertTrue(LocalDate.of(2026, 12, 17) in r)
        assertTrue(LocalDate.of(2026, 12, 20) in r)
    }

    @Test fun nextAlarmUsesCardTime() {
        val now = LocalDateTime.of(2026, 12, 16, 8, 0)
        assertEquals(LocalDateTime.of(2026, 12, 17, 21, 30), ReminderPlan.nextAlarm(listOf(entry(listOf(3), at = 21 * 60 + 30)), now, emptySet()))
    }

    @Test fun notBeforeItsTime() {
        val e = entry(listOf(3), at = 18 * 60)
        assertTrue(ReminderPlan.due(listOf(e), LocalDateTime.of(2026, 12, 17, 17, 59), emptySet()).isEmpty())
        assertEquals(1, ReminderPlan.due(listOf(e), LocalDateTime.of(2026, 12, 17, 18, 0), emptySet()).size)
    }

    @Test fun missedEarlierTodayStillShows() {
        val e = entry(listOf(3))
        val r = ReminderPlan.due(listOf(e), LocalDateTime.of(2026, 12, 17, 15, 0), emptySet()).single()
        assertEquals(LocalDate.of(2026, 12, 20), r.due)
    }

    @Test fun shownOnceOnly() {
        val e = entry(listOf(3))
        val now = LocalDateTime.of(2026, 12, 17, 15, 0)
        val key = ReminderPlan.due(listOf(e), now, emptySet()).single().key
        assertTrue(ReminderPlan.due(listOf(e), now, setOf(key)).isEmpty())
        // and the next alarm moves on to the next cycle
        assertEquals(LocalDateTime.of(2027, 1, 17, 10, 0), ReminderPlan.nextAlarm(listOf(e), now, setOf(key)))
    }

    @Test fun billBasedDueDate() {
        // Bill on the 3rd, due 18 days later = 21 Dec; remind 2 days before = 19 Dec
        val e = entry(listOf(2), dueDay = null, bill = 3, after = 18)
        assertEquals(LocalDateTime.of(2026, 12, 19, 10, 0), ReminderPlan.nextAlarm(listOf(e), LocalDateTime.of(2026, 12, 10, 9, 0), emptySet()))
    }

    @Test fun nothingWithoutDays() = assertNull(ReminderPlan.nextAlarm(listOf(entry(emptyList())), LocalDateTime.now(), emptySet()))
}
