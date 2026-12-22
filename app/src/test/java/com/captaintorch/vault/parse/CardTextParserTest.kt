package com.captaintorch.vault.parse

import com.captaintorch.vault.data.luhnValid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class CardTextParserTest {

    @Test fun typicalFront() {
        val c = CardTextParser.parse(
            listOf("HDFC BANK", "REGALIA GOLD", "4111 1111 1111 1111", "VALID FROM 03/24", "VALID THRU 03/29", "RAHUL K SHARMA", "VISA SIGNATURE"),
            thisYear = 2026,
        )
        assertEquals("4111111111111111", c.number)
        assertEquals(3, c.expMonth)
        assertEquals(2029, c.expYear)
        assertEquals("RAHUL K SHARMA", c.holder)
    }

    @Test fun amexFifteenDigitsAndFourDigitYear() {
        val c = CardTextParser.parse(listOf("AMERICAN EXPRESS", "3782 822463 10005", "MEMBER SINCE 19", "VALID THRU 11/2030", "PRIYA MEHTA"), 2026)
        assertEquals("378282246310005", c.number)
        assertEquals(11, c.expMonth)
        assertEquals(2030, c.expYear)
        assertEquals("PRIYA MEHTA", c.holder)
    }

    @Test fun ignoresNonLuhnNumbersAndBankWords() {
        val c = CardTextParser.parse(listOf("1234 5678 9012 3456", "Customer care 1800 202 6161", "AXIS BANK", "PLATINUM CARD"), 2026)
        assertNull(c.number)
        assertNull(c.holder)
        assertNull(c.expMonth)
    }

    @Test fun ocrSplitsNumberAcrossSpacesAndDashes() {
        val c = CardTextParser.parse(listOf("5555-5555 5555 4444", "05/31"), 2026)
        assertEquals("5555555555554444", c.number)
        assertEquals(2031, c.expYear)
    }

    @Test fun pastedThreeLines() {
        val text = "4111 1111 1111 1111\n12/33\n123"
        val c = CardTextParser.parse(text.lines(), thisYear = 2026)
        assertEquals("4111111111111111", c.number)
        assertEquals(12, c.expMonth); assertEquals(2033, c.expYear)
        assertEquals("123", CardTextParser.cvv(text, c.number))
    }

    @Test fun pastedLabelledAmexCvv() {
        val text = "Card: 378282246310005 Exp 01/30 CVV: 1234"
        val c = CardTextParser.parse(text.lines(), thisYear = 2026)
        assertEquals("1234", CardTextParser.cvv(text, c.number))
    }

    @Test fun pastedWithoutCvv() {
        val text = "4111111111111111\n12/33"
        assertEquals(null, CardTextParser.cvv(text, CardTextParser.parse(text.lines(), thisYear = 2026).number))
    }

    private fun check(text: String, number: String?, cvv: String?, exp: Pair<Int, Int>? = null) {
        val c = CardTextParser.parse(text.lines(), thisYear = 2026)
        assertEquals(text, number, c.number)
        assertEquals(text, cvv, CardTextParser.cvv(text, c.number))
        if (exp != null) assertEquals(text, exp, c.expMonth to c.expYear)
    }

    @Test fun expiryAndCvvOnTheSameLine() {
        val visa = "4111111111111111"
        check("4111 1111 1111 1111 12/27 123", visa, "123", 12 to 2027)
        check("4111-1111-1111-1111-12-27-123", visa, "123", 12 to 2027)
        check("4111 1111 1111 1111 123", visa, "123")
        check("123 12/2027 $visa", visa, "123", 12 to 2027)
        check("3782 822463 10005 12/27 1234", "378282246310005", "1234", 12 to 2027)
        check("3056-930902-5904 04-28 123", "30569309025904", "123", 4 to 2028)
        check("3056-9309-0259-04-12-27", "30569309025904", null, 12 to 2027)
    }

    @Test fun cvvIsNullWhenUnsure() {
        check("4111 1111 1111 1111 12/27 123 456", "4111111111111111", null)
        check("4111 1111 1111 1111 1227", "4111111111111111", null)
        check("3782 822463 10005 1227", "378282246310005", null)
        check("3782 822463 10005 12 2027", "378282246310005", null)
    }

    /** Random digits after [prefix], ending in the right check digit. */
    private fun Random.card(prefix: String, length: Int): String {
        val body = prefix + (1..length - 1 - prefix.length).joinToString("") { "${nextInt(10)}" }
        return (0..9).map { body + it }.single(::luhnValid)
    }

    private fun group(d: String, sizes: List<Int>, sep: String): String {
        var at = 0
        return sizes.joinToString(sep) { n -> d.substring(at, at + n).also { at += n } }
    }

    @Test fun neverMixesExpiryOrCvvIntoTheNumber() {
        val rnd = Random(20261222)
        val four = listOf(4, 4, 4, 4)
        val kinds = listOf(
            "4" to four, "51" to four, "2221" to four, "6071" to four, "6521" to four, "6011" to four, "3530" to four,
            "62" to four, "37" to listOf(4, 6, 5), "34" to listOf(4, 6, 5), "36" to listOf(4, 6, 4), "301" to listOf(4, 6, 4),
        )
        repeat(300) {
            for ((prefix, sizes) in kinds) {
                val d = rnd.card(prefix, sizes.sum())
                val mm = rnd.nextInt(1, 13).toString().padStart(2, '0')
                val yy = rnd.nextInt(26, 40)
                val exp = mm.toInt() to 2000 + yy
                val cvvLength = if (sizes.sum() == 15) 4 else 3
                val cvv = (1..cvvLength).joinToString("") { "${rnd.nextInt(10)}" }
                for (n in listOf(d, group(d, sizes, " "), group(d, sizes, "-"))) {
                    check(n, d, null)
                    if (cvvLength == 3) {
                        check("$n $cvv", d, cvv)
                        check("$cvv $n", d, cvv)
                    }
                    for (e in listOf("$mm/$yy", "$mm/20$yy", "$mm-$yy", "$mm-20$yy", "$mm / $yy", "$mm - $yy")) {
                        check("$n $e", d, null, exp)
                        check("$e $n", d, null, exp)
                        check("$n $e $cvv", d, cvv, exp)
                        check("$n $cvv $e", d, cvv, exp)
                        check("$e $cvv $n", d, cvv, exp)
                        check("$cvv $e $n", d, cvv, exp)
                    }
                    for (e in listOf("$mm$yy", "$mm $yy")) check("$n $e", d, null)
                }
            }
        }
    }

    @Test fun otherLengthsStandingAlone() {
        val rnd = Random(7)
        repeat(500) {
            for (length in listOf(13, 19)) {
                val d = rnd.card("4", length)
                check(d, d, null)
                check("$d 12/27 123", d, "123", 12 to 2027)
                check("$d 123", d, "123")
            }
            // 17 and 18 digits can also be a 16-digit number with digits glued on; then nothing is better than a guess.
            for (length in 14..18) {
                val d = rnd.card("6759", length)
                val got = CardTextParser.parse(listOf(d), 2026).number
                if (got != null) assertEquals(d, got)
            }
        }
        check("4111 1111 1111 1112 123", null, null)
    }

    @Test fun strayDigitGluedOnByOcr() {
        val rnd = Random(11)
        var found = 0
        repeat(2000) {
            val d = rnd.card("4", 16)
            val g = group(d, listOf(4, 4, 4, 4), " ")
            val stray = rnd.nextInt(10)
            assertEquals(d, CardTextParser.parse(listOf("$g$stray"), 2026).number)
            assertEquals(d, CardTextParser.parse(listOf("$g $stray"), 2026).number)
            val got = CardTextParser.parse(listOf("$d$stray"), 2026).number
            if (got != null) { assertEquals(d, got); found++ }
        }
        assertEquals("found $found", true, found > 1700)
    }

    @Test fun helplineNumberIsNotACvv() {
        for (phone in listOf("1800 209 4006", "1860 120 7777", "1800-209-4006")) {
            assertNull(CardTextParser.cvv("4539 1488 0343 6467\n12/27\nHelpline $phone", "4539148803436467"))
            assertEquals("123", CardTextParser.cvv("4539 1488 0343 6467\n12/27 123\nHelpline $phone", "4539148803436467"))
        }
    }

    @Test fun cvvAfterLooselyWrittenExpiry() {
        for (exp in listOf("5/27", "12\u201327", "05/2027", "12 / 27")) {
            assertEquals(exp, "123", CardTextParser.cvv("4111 1111 1111 1111 $exp 123", "4111111111111111"))
        }
    }
}
