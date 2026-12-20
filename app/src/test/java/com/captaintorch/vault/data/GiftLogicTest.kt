package com.captaintorch.vault.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GiftLogicTest {
    private val today = LocalDate.of(2026, 12, 20)
    private fun card(id: String, amount: Double, expiry: LocalDate?, brand: String = "Amazon") =
        GiftCard(id = id, brand = brand, cardNumber = "CODE$id", amount = amount, expiry = expiry)

    @Test fun partialSpendsLowerTheBalance() {
        val c = card("1", 5000.0, null).spend(1200.0, "shoes").spend(800.0)
        assertEquals(3000.0, c.balance!!, 0.001)
        assertEquals(2, c.uses.size)
        assertFalse(c.used)
        assertEquals(GiftStatus.ACTIVE, c.status(today))
    }

    @Test fun spendingItAllMarksUsedAndUndoReopens() {
        val c = card("1", 500.0, null).spend(300.0).spend(900.0) // capped at what is left
        assertEquals(0.0, c.balance!!, 0.001)
        assertEquals(500.0, c.spent, 0.001)
        assertTrue(c.used)
        assertEquals(GiftStatus.USED, c.status(today))
        val undone = c.removeUse(c.uses.last().id)
        assertFalse(undone.used)
        assertEquals(200.0, undone.balance!!, 0.001)
    }

    @Test fun savedFromPricePaid() {
        assertEquals(150.0, card("1", 5000.0, null).copy(paid = 4850.0).saved!!, 0.001)
        assertNull(card("1", 5000.0, null).copy(paid = 5000.0).saved)
        assertNull(card("1", 5000.0, null).saved)
    }

    @Test fun pickSoonestExpiryFirstAndDropExtras() {
        val a = card("a", 2000.0, today.plusDays(5))
        val b = card("b", 1000.0, today.plusDays(10))
        val c = card("c", 5000.0, today.plusDays(300))
        val picked = GiftPicker.pick(listOf(c, b, a), 2500.0, today)
        assertEquals(listOf("a", "b"), picked.map { it.id })
    }

    @Test fun pickSkipsUsedAndExpiredAndReportsShortfall() {
        val used = card("u", 9000.0, null).copy(used = true)
        val expired = card("e", 9000.0, today.minusDays(1))
        val ok = card("k", 1000.0, null)
        val picked = GiftPicker.pick(listOf(used, expired, ok), 4000.0, today)
        assertEquals(listOf("k"), picked.map { it.id })
    }

    @Test fun soonExpiringSmallCardIsStillUsed() {
        // The 5000 alone would cover 4000, but the 500 expires in 3 days: use it first, not waste it
        val small = card("s", 500.0, today.plusDays(3))
        val big = card("b", 5000.0, today.plusDays(30))
        assertEquals(listOf("s", "b"), GiftPicker.pick(listOf(small, big), 5200.0, today).map { it.id })
        assertEquals(listOf("s", "b"), GiftPicker.pick(listOf(small, big), 4000.0, today).map { it.id })
    }

    @Test fun spendAcrossEmptiesEarlierCardsFirst() {
        val out = GiftPicker.spendAcross(listOf(card("a", 2000.0, null), card("b", 1000.0, null)), 2500.0, "order 1")
        assertEquals(0.0, out[0].balance!!, 0.001)
        assertTrue(out[0].used)
        assertEquals(500.0, out[1].balance!!, 0.001)
        assertEquals("order 1", out[1].uses.single().note)
    }

    @Test fun jsonKeepsNewFields() {
        val g = card("1", 5000.0, today).copy(paid = 4800.0, boughtFrom = "Gyftr", paidWith = "HDFC Infinia", remindDays = listOf(7, 1))
            .spend(1000.0, "first", today)
        val back = VaultJson.decode(VaultJson.encode(VaultData(giftCards = listOf(g)))).giftCards.single()
        assertEquals(g, back)
        // Cards saved before this version read back with defaults
        val old = VaultJson.decode("""{"giftCards":[{"brand":"Myntra","cardNumber":"X1","pin":"1"}]}""").giftCards.single()
        assertTrue(old.uses.isEmpty())
        assertNull(old.remindDays)
        assertNull(old.paid)
    }

    @Test fun brandsAndInitials() {
        assertEquals("Amazon", GiftBrands.find("amazon pay")?.name)
        assertEquals("https://www.amazon.in/gc/redeem", GiftBrands.find("Amazon")?.redeemUrl)
        assertNull(GiftBrands.find("Some Local Store"))
        assertEquals(GiftBrands.color("Some Local Store"), GiftBrands.color("some local store"))
        assertEquals("TC", GiftBrands.initials("Tata CLiQ"))
        assertEquals("A", GiftBrands.initials("Amazon"))
        assertEquals("Myntra", GiftBrands.suggestions("myn", emptyList()).first())
        assertEquals("My Shop", GiftBrands.suggestions("", listOf("My Shop")).first())
    }
}
