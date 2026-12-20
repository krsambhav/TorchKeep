package com.captaintorch.vault.nfc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class EmvReaderTest {

    private fun h(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun tlv(tag: String, value: ByteArray): ByteArray {
        val len = value.size
        val l = if (len < 0x80) byteArrayOf(len.toByte()) else byteArrayOf(0x81.toByte(), len.toByte())
        return h(tag) + l + value
    }
    private fun tlv(tag: String, vararg kids: ByteArray) = tlv(tag, kids.fold(ByteArray(0)) { a, b -> a + b })
    private val OK = h("9000")
    private val NOT_FOUND = h("6A82")

    /** A simulated Visa card: PPSE -> AID with PDOL -> GPO (format 2 with AFL) -> one record. */
    private fun fakeCard(record: ByteArray, gpo: ByteArray? = null, ppse: Boolean = true): (ByteArray) -> ByteArray {
        val aid = h("A0000000031010")
        val sent = mutableListOf<String>()
        return { apdu ->
            val hex = apdu.joinToString("") { "%02X".format(it) }
            sent += hex
            when {
                hex.startsWith("00A40400") && hex.contains("325041592E5359532E4444463031") ->
                    if (!ppse) NOT_FOUND else
                        tlv("6F", tlv("84", "2PAY.SYS.DDF01".toByteArray()), tlv("A5", tlv("BF0C", tlv("61", tlv("4F", aid), tlv("87", h("01")))))) + OK
                hex.startsWith("00A40400") && hex.contains("A0000000031010") ->
                    tlv("6F", tlv("84", aid), tlv("A5", tlv("50", "VISA CREDIT".toByteArray()), tlv("9F38", h("9F66049F02069F37049F1A02")))) + OK
                hex.startsWith("00A40400") -> NOT_FOUND
                hex.startsWith("80A80000") -> {
                    // PDOL data = 4 + 6 + 4 + 2 = 16 bytes, wrapped in 83
                    assertEquals("Lc", 18, apdu[4].toInt())
                    assertEquals("TTQ first", "F620C000", hex.substring(14, 22))
                    assertEquals("country India", "0356", hex.substring(14 + 28, 14 + 32))
                    (gpo ?: tlv("77", tlv("82", h("2000")), tlv("94", h("18010100")))) + OK
                }
                hex == "00B2011C00" -> record + OK
                else -> h("6A83")
            }
        }
    }

    @Test fun readsTrack2AndName() {
        val rec = tlv("70", tlv("57", h("4111111111111111D28122010000000000000F")), tlv("5F20", "SHARMA/RAHUL K".toByteArray()))
        val c = EmvReader(fakeCard(rec), LocalDate.of(2026, 12, 10)).read()
        assertEquals("4111111111111111", c.number)
        assertEquals(12, c.expMonth)
        assertEquals(2028, c.expYear)
        assertEquals("RAHUL K SHARMA", c.holder)
        assertEquals("VISA CREDIT", c.label)
    }

    @Test fun readsPanAndExpiryTagsAndDropsPlaceholderName() {
        val rec = tlv("70", tlv("5A", h("5500005555555559")), tlv("5F24", h("300731")), tlv("5F20", " /".toByteArray()))
        val c = EmvReader(fakeCard(rec)).read()
        assertEquals("5500005555555559", c.number)
        assertEquals(7, c.expMonth)
        assertEquals(2030, c.expYear)
        assertNull(c.holder)
    }

    @Test fun cardWithoutPpseFallsBackToKnownAids() {
        val rec = tlv("70", tlv("57", h("4111111111111111D2512F")))
        val c = EmvReader(fakeCard(rec, ppse = false)).read()
        assertEquals("4111111111111111", c.number)
        assertEquals(2025, c.expYear)
    }

    @Test fun track2InGpoResponseNeedsNoRecords() {
        val gpo = tlv("77", tlv("82", h("2000")), tlv("57", h("6521000000000000D2911F")))
        val c = EmvReader(fakeCard(ByteArray(0), gpo = gpo)).read()
        assertEquals("6521000000000000", c.number)
        assertEquals(11, c.expMonth)
    }

    @Test(expected = EmvException::class) fun nothingReadableThrows() {
        EmvReader({ h("6A82") }).read()
    }

    /** A card that refuses some GPO requests and then has to be selected again, as real ones can. */
    private fun fussyCard(accepts: (ttq: String, amount: String) -> Boolean): (ByteArray) -> ByteArray {
        val fci = tlv("6F", tlv("A5", tlv("9F38", h("9F66049F02069F37049F1A02")))) + OK
        var selected = false
        return { apdu ->
            val hex = apdu.hex()
            when {
                hex.startsWith("00A40400") && hex.contains("A0000000031010") -> { selected = true; fci }
                hex.startsWith("80A80000") && selected && accepts(hex.substring(14, 22), hex.substring(22, 34)) ->
                    tlv("77", tlv("57", h("4111111111111111D2812F"))) + OK
                hex.startsWith("80A80000") -> { selected = false; h("6985") }
                else -> NOT_FOUND
            }
        }
    }

    @Test fun refusedRequestIsRetriedAfterSelectingAgain() {
        assertEquals("4111111111111111", EmvReader(fussyCard { ttq, _ -> ttq == "B620C000" }).read().number)
    }

    @Test fun cardThatRefusesZeroAmountIsRead() {
        assertEquals("4111111111111111", EmvReader(fussyCard { _, amount -> amount != "000000000000" }).read().number)
    }

    @Test fun nonZeroAmountAlwaysAsksForOnlineApproval() {
        val seen = mutableListOf<Pair<String, String>>()
        runCatching { EmvReader(fussyCard { ttq, amount -> seen += ttq to amount; false }).read() }
        val nonZero = seen.filter { it.second != "000000000000" }
        assertEquals(1, nonZero.size)
        assertEquals(0x80, nonZero.single().first.substring(2, 4).toInt(16) and 0x80)
    }

    @Test fun momentaryDropIsRetried() {
        val rec = tlv("70", tlv("57", h("4111111111111111D2812F")))
        var drops = 2
        var pauses = 0
        val c = retryOnDrop(3, { pauses++ }) {
            val card = fakeCard(rec)
            EmvReader({ apdu -> if (apdu[0] == 0x80.toByte() && drops-- > 0) throw IOException("Transceive failed") else card(apdu) }).read()
        }
        assertEquals("4111111111111111", c.number)
        assertEquals(2, pauses)
    }

    @Test fun lastingDropAndUnreadableCardAreNotRetriedForever() {
        var tries = 0
        assertEquals(true, runCatching { retryOnDrop(3, {}) { tries++; throw IOException("gone") } }.exceptionOrNull() is IOException)
        assertEquals(3, tries)
        tries = 0
        assertEquals(true, runCatching { retryOnDrop(3, {}) { tries++; throw EmvException("no") } }.exceptionOrNull() is EmvException)
        assertEquals(1, tries)
    }
}
