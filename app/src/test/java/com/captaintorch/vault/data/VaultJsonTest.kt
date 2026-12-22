package com.captaintorch.vault.data

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class VaultJsonTest {
    private fun credit(id: String, number: String) = CreditCard(id = id, number = number)
    private fun gift(id: String, number: String) = GiftCard(id = id, brand = "Amazon", cardNumber = number)

    private fun decodeCredit(fields: String) =
        VaultJson.decode("""{"creditCards":[{"id":"a","number":"4111111111111111",$fields}]}""").creditCards.single()

    private fun decodeGift(fields: String) =
        VaultJson.decode("""{"giftCards":[{"id":"g","brand":"Amazon","cardNumber":"X1",$fields}]}""").giftCards.single()

    // ── Duplicate ids ──

    @Test fun importingTheOldNumberOfAnEditedCardGetsANewId() {
        val now = VaultData(listOf(credit("a", "4222222222222222")), listOf(gift("g", "NEW")))
        val (merged, cc, gc) = now.mergeFrom(VaultData(listOf(credit("a", "4111111111111111")), listOf(gift("g", "OLD"))))
        assertEquals(1 to 1, cc to gc)
        assertEquals("a", merged.creditCards[0].id)
        assertEquals("4222222222222222", merged.creditCards[0].number)
        assertNotEquals("a", merged.creditCards[1].id)
        assertEquals("g", merged.giftCards[0].id)
        assertEquals("NEW", merged.giftCards[0].cardNumber)
        assertNotEquals("g", merged.giftCards[1].id)
    }

    @Test fun duplicateIdsInsideTheImportAreSplit() {
        val (merged) = VaultData().mergeFrom(
            VaultData(listOf(credit("a", "1"), credit("a", "2"), credit("b", "3")), listOf(gift("g", "1"), gift("g", "2"), gift("h", "3"))),
        )
        assertEquals(listOf("1", "2", "3"), merged.creditCards.map { it.number })
        assertEquals(3, merged.creditCards.map { it.id }.toSet().size)
        assertEquals(listOf("a", "b"), listOf(merged.creditCards[0].id, merged.creditCards[2].id))
        assertEquals(listOf("1", "2", "3"), merged.giftCards.map { it.cardNumber })
        assertEquals(3, merged.giftCards.map { it.id }.toSet().size)
    }

    @Test fun importKeepsFreeIdsAndSkipsKnownNumbers() {
        val now = VaultData(listOf(credit("a", "1")), listOf(gift("g", "x1")))
        val (merged, cc, gc) = now.mergeFrom(VaultData(listOf(credit("z", "1"), credit("b", "2")), listOf(gift("z", "X1"), gift("h", "X2"))))
        assertEquals(1 to 1, cc to gc)
        assertEquals(listOf("a", "b"), merged.creditCards.map { it.id })
        assertEquals(listOf("g", "h"), merged.giftCards.map { it.id })
    }

    @Test fun openingAVaultWithDuplicateIdsRepairsItTheSameWayEachTime() {
        val json = VaultJson.encode(
            VaultData(listOf(credit("a", "1"), credit("a", "2"), credit("a", "3")), listOf(gift("g", "1"), gift("g", "2"))),
        )
        val v = VaultJson.decode(json)
        assertEquals(listOf("1", "2", "3"), v.creditCards.map { it.number })
        assertEquals("a", v.creditCards[0].id)
        assertEquals(3, v.creditCards.map { it.id }.toSet().size)
        assertEquals(listOf("1", "2"), v.giftCards.map { it.cardNumber })
        assertEquals("g", v.giftCards[0].id)
        assertEquals(2, v.giftCards.map { it.id }.toSet().size)
        assertEquals(v, VaultJson.decode(json)) // same ids on the next unlock
        assertEquals(v, VaultJson.decode(VaultJson.encode(v))) // and once saved
    }

    // ── Damaged values ──

    @Test fun badCardExpiryIsDropped() {
        for (m in listOf("13", "0", "-1", "99999999999", "\"x\"", "null")) {
            val c = decodeCredit(""""expMonth":$m,"expYear":2030""")
            assertNull(m, c.expMonth)
            assertFalse(c.isExpired)
        }
        for (y in listOf("1000000000", "-5", "1999", "2100", "\"x\"", "null")) {
            val c = decodeCredit(""""expMonth":5,"expYear":$y""")
            assertNull(y, c.expYear)
            assertFalse(c.isExpired)
        }
    }

    @Test fun badDueRuleAndReminderValuesAreSafe() {
        val c = decodeCredit(""""dueDay":99,"billDay":0,"dueAfterBill":2147483647,"remindAt":5000,"remindDays":[-1,3,3,366,2147483647,"x",null]""")
        assertEquals(31, c.dueDay)
        assertEquals(1, c.billDay)
        assertEquals(60, c.dueAfterBill)
        assertEquals(24 * 60 - 1, c.remindAt)
        assertEquals(listOf(3), c.remindDays)
        val text = decodeCredit(""""dueDay":"x","billDay":null,"dueAfterBill":"x","remindAt":"x","remindDaysBefore":-9""")
        assertFalse(text.hasDue)
        assertEquals(CreditCard.DEFAULT_REMIND_AT, text.remindAt)
        assertTrue(text.remindDays.isEmpty())
    }

    @Test fun badGiftExpiryIsDropped() {
        for (d in listOf("+999999999-12-31", "-999999999-01-01", "2101-01-01", "1899-12-31", "2027-02-30", "soon")) {
            assertNull(d, decodeGift(""""expiry":"$d"""").expiry)
        }
        assertNull(decodeGift(""""expiry":null""").expiry)
    }

    @Test fun badGiftAmountsAreDropped() {
        for (a in listOf("1e999", "-1e999", "-5", "\"NaN\"", "\"x\"", "null")) {
            val g = decodeGift(""""amount":$a,"paid":$a""")
            assertNull(a, g.amount)
            assertNull(a, g.paid)
        }
    }

    @Test fun badSpendKeepsItsRecordAndTheOthers() {
        val g = decodeGift(
            """"amount":500,"uses":[{"id":"u1","amount":1e999,"date":"+999999999-12-31","note":"shoes"},7,{"id":"u2","amount":200,"date":"2026-12-01"}]""",
        )
        assertEquals(listOf("u1", "u2"), g.uses.map { it.id })
        assertEquals(0.0, g.uses[0].amount, 0.0)
        assertEquals("shoes", g.uses[0].note)
        assertTrue(g.uses[0].date.year < 2101)
        assertEquals(LocalDate.of(2026, 12, 1), g.uses[1].date)
        assertEquals(300.0, g.balance!!, 0.001)
    }

    @Test fun badGiftReminderDaysFallBackToTheDefaultButNoneStaysNone() {
        assertEquals(listOf(7), decodeGift(""""remindDays":[7,-2147483648,99999]""").remindDays)
        assertNull(decodeGift(""""remindDays":[-1]""").remindDays)
        assertEquals(emptyList<Int>(), decodeGift(""""remindDays":[]""").remindDays)
    }

    @Test fun aCardWithoutItsNumberStillFails() {
        assertThrows(JSONException::class.java) { VaultJson.decode("""{"creditCards":[{"id":"a"}]}""") }
        assertThrows(JSONException::class.java) { VaultJson.decode("""{"giftCards":[{"id":"g"}]}""") }
    }

    @Test fun ordinaryVaultIsUnchanged() {
        val v = VaultData(
            listOf(
                CreditCard("a", "HDFC Bank", "Infinia", "A B", "4111111111111111", 12, 2099, "123", "n", 5L, Network.RUPAY, true, 31, listOf(0, 10)),
                CreditCard(id = "b", number = "5555555555554444", expMonth = 1, expYear = 2000, billDay = 31, dueAfterBill = 60, remindAt = 0),
            ),
            listOf(
                GiftCard(
                    "g", "Amazon", "X1", "1", 5000.5, LocalDate.of(2100, 12, 31), "n", false, 6L, true,
                    listOf(GiftUse("u", 0.01, LocalDate.of(2026, 12, 1), "x")), 4850.25, "Gyftr", "Infinia", listOf(30, 7, 1),
                ),
                GiftCard(id = "h", brand = "Old", cardNumber = "X2", expiry = LocalDate.of(1900, 1, 1), remindDays = emptyList()),
            ),
        )
        assertEquals(v, VaultJson.decode(VaultJson.encode(v)))
    }
}
