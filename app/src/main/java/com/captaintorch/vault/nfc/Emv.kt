package com.captaintorch.vault.nfc

import java.io.IOException
import java.security.SecureRandom
import java.time.LocalDate

/** What a contactless card gives away over NFC. The CVV is never readable this way. */
data class NfcCard(
    val number: String,
    val expMonth: Int?,
    val expYear: Int?,
    val holder: String?,
    val label: String?,
)

/** [detail] is a short, card-number-free trace of what the card answered, shown to help with bug reports. */
class EmvException(message: String, val detail: String? = null) : Exception(message)

/** Runs [block] again when the radio link drops for a moment; any other failure is final. */
internal fun <T> retryOnDrop(attempts: Int, pause: () -> Unit, block: () -> T): T {
    repeat(attempts - 1) {
        try {
            return block()
        } catch (e: IOException) {
            pause()
        }
    }
    return block()
}

/** Minimal BER-TLV parser for EMV responses. */
object Tlv {
    class Node(val tag: Int, val value: ByteArray, val children: List<Node>)

    fun parse(b: ByteArray, from: Int = 0, to: Int = b.size): List<Node> {
        val out = mutableListOf<Node>()
        var i = from
        while (i < to) {
            val first = b[i].toInt() and 0xFF
            if (first == 0x00 || first == 0xFF) { i++; continue } // padding between objects
            var tag = first
            i++
            if (first and 0x1F == 0x1F) {
                while (i < to) {
                    val nb = b[i].toInt() and 0xFF
                    tag = (tag shl 8) or nb
                    i++
                    if (nb and 0x80 == 0) break
                }
            }
            if (i >= to) break
            var len = b[i].toInt() and 0xFF
            i++
            if (len and 0x80 != 0) {
                val n = len and 0x7F
                if (n > 3 || i + n > to) break
                len = 0
                repeat(n) { len = (len shl 8) or (b[i].toInt() and 0xFF); i++ }
            }
            if (i + len > to) break
            val value = b.copyOfRange(i, i + len)
            val constructed = (first and 0x20) != 0
            val children = if (constructed) runCatching { parse(value) }.getOrDefault(emptyList()) else emptyList()
            out += Node(tag, value, children)
            i += len
        }
        return out
    }

    fun find(nodes: List<Node>, tag: Int): Node? {
        for (n in nodes) {
            if (n.tag == tag) return n
            find(n.children, tag)?.let { return it }
        }
        return null
    }

    fun findAll(nodes: List<Node>, tag: Int): List<Node> =
        nodes.flatMap { n -> (if (n.tag == tag) listOf(n) else emptyList()) + findAll(n.children, tag) }
}

fun ByteArray.hex(): String = joinToString("") { "%02X".format(it.toInt() and 0xFF) }

/**
 * Reads the card number and expiry from a contactless EMV card:
 * SELECT PPSE -> SELECT AID -> GET PROCESSING OPTIONS -> READ RECORD(s).
 * [transceive] sends one APDU and returns the raw response (data + SW1 SW2).
 * Read-only: no transaction is ever completed (no GENERATE AC is sent).
 */
class EmvReader(
    private val transceive: (ByteArray) -> ByteArray,
    private val today: LocalDate = LocalDate.now(),
) {
    private val random = SecureRandom()

    /**
     * Steps and status words only (e.g. "PPSE 9000", "SEL A0000005241010 6A82", "GPO 6985").
     * AIDs are public network identifiers; no record data, card number or name goes in here.
     */
    val trace = mutableListOf<String>()

    fun read(): NfcCard {
        val ppse = command(select("2PAY.SYS.DDF01".toByteArray(Charsets.US_ASCII)), "PPSE")
        val aids = ppse?.let { r -> Tlv.findAll(Tlv.parse(r), 0x4F).map { it.value } }.orEmpty().ifEmpty { KNOWN_AIDS }

        for (aid in aids) {
            val fci = command(select(aid), "SEL ${aid.hex()}") ?: continue
            val fciTlv = Tlv.parse(fci)
            val label = Tlv.find(fciTlv, 0x50)?.value?.let { String(it, Charsets.US_ASCII).trim() }?.takeIf { it.isNotEmpty() }
            val pdol = Tlv.find(fciTlv, 0x9F38)?.value

            val collected = mutableListOf<Tlv.Node>()
            collected += fciTlv
            var afl: ByteArray? = null
            for ((i, ttq) in TTQS.withIndex()) {
                // A refused GPO can end the application, so select it again before the next attempt
                if (i > 0) command(select(aid), "RESEL") ?: break
                val gpo = command(gpo(pdol, ttq), "GPO") ?: continue
                val t = Tlv.parse(gpo)
                collected += t
                Tlv.find(t, 0x80)?.value?.let { if (it.size > 2) afl = it.copyOfRange(2, it.size) }
                Tlv.find(t, 0x94)?.value?.let { afl = it }
                break
            }
            extract(collected, label)?.let { return it }

            val records = afl?.let { readAfl(it) } ?: run {
                command(select(aid), "RESEL")
                bruteForceRecords()
            }
            trace += (if (afl != null) "AFL" else "SCAN") + " ${records.size} tags"
            collected += records
            extract(collected, label)?.let { return it }
        }
        throw EmvException(
            "This card didn't share its number. Use Scan photo or type the details.",
            trace.joinToString(" · "),
        )
    }

    // ── APDUs ────────────────────────────────────────────────────────────────

    private fun select(aid: ByteArray) =
        byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aid.size.toByte()) + aid + byteArrayOf(0x00)

    private fun gpo(pdol: ByteArray?, ttq: ByteArray): ByteArray {
        val data = pdolData(pdol, ttq)
        return byteArrayOf(0x80.toByte(), 0xA8.toByte(), 0x00, 0x00, (data.size + 2).toByte(), 0x83.toByte(), data.size.toByte()) +
            data + byteArrayOf(0x00)
    }

    private fun readRecord(sfi: Int, rec: Int) =
        byteArrayOf(0x00, 0xB2.toByte(), rec.toByte(), ((sfi shl 3) or 4).toByte(), 0x00)

    /** Sends an APDU; returns the data on 9000, follows 61xx / 6Cxx, null on any error status. */
    private fun command(apdu: ByteArray, step: String? = null): ByteArray? {
        var resp = transceive(apdu)
        repeat(3) {
            if (resp.size < 2) { step?.let { trace += "$it short" }; return null }
            val sw1 = resp[resp.size - 2].toInt() and 0xFF
            val sw2 = resp[resp.size - 1]
            when (sw1) {
                0x90 -> { step?.let { trace += "$it 9000" }; return resp.copyOfRange(0, resp.size - 2) }
                0x61 -> resp = transceive(byteArrayOf(0x00, 0xC0.toByte(), 0x00, 0x00, sw2))
                0x6C -> resp = transceive(apdu.copyOf(apdu.size - 1) + byteArrayOf(sw2))
                else -> { step?.let { trace += "$it " + resp.copyOfRange(resp.size - 2, resp.size).hex() }; return null }
            }
        }
        return null
    }

    private fun readAfl(afl: ByteArray): List<Tlv.Node> {
        val out = mutableListOf<Tlv.Node>()
        var i = 0
        while (i + 3 < afl.size) {
            val sfi = (afl[i].toInt() and 0xFF) shr 3
            val first = afl[i + 1].toInt() and 0xFF
            val last = afl[i + 2].toInt() and 0xFF
            for (rec in first..last) command(readRecord(sfi, rec))?.let { out += Tlv.parse(it) }
            i += 4
        }
        return out
    }

    private fun bruteForceRecords(): List<Tlv.Node> {
        val out = mutableListOf<Tlv.Node>()
        for (sfi in 1..4) for (rec in 1..4) command(readRecord(sfi, rec))?.let { out += Tlv.parse(it) }
        return out
    }

    /** Fills the card's PDOL with plausible terminal values (India, ₹0 enquiry). */
    private fun pdolData(pdol: ByteArray?, ttq: ByteArray): ByteArray {
        if (pdol == null) return ByteArray(0)
        val out = mutableListOf<Byte>()
        var i = 0
        while (i < pdol.size) {
            val first = pdol[i].toInt() and 0xFF
            var tag = first
            i++
            if (first and 0x1F == 0x1F) {
                while (i < pdol.size) {
                    val nb = pdol[i].toInt() and 0xFF
                    tag = (tag shl 8) or nb
                    i++
                    if (nb and 0x80 == 0) break
                }
            }
            if (i >= pdol.size) break
            val len = pdol[i].toInt() and 0xFF
            i++
            val v = terminalValue(tag, ttq)
            for (k in 0 until len) out += if (k < v.size) v[k] else 0
        }
        return out.toByteArray()
    }

    private fun terminalValue(tag: Int, ttq: ByteArray): ByteArray = when (tag) {
        0x9F66 -> ttq                                                     // terminal transaction qualifiers
        0x9F02 -> byteArrayOf(0, 0, 0, 0, 0, 0)                           // amount
        0x9F03 -> byteArrayOf(0, 0, 0, 0, 0, 0)                           // other amount
        0x9F1A -> byteArrayOf(0x03, 0x56)                                 // terminal country: India
        0x5F2A -> byteArrayOf(0x03, 0x56)                                 // currency: INR
        0x9A -> bcd(today.year % 100, today.monthValue, today.dayOfMonth) // date
        0x9C -> byteArrayOf(0x00)                                         // transaction type
        0x9F37 -> ByteArray(4).also(random::nextBytes)                   // unpredictable number
        0x9F35 -> byteArrayOf(0x22)                                       // terminal type
        0x9F40 -> byteArrayOf(0x60, 0x00, 0x00, 0x50, 0x01)
        0x9F33 -> byteArrayOf(0xE0.toByte(), 0x28, 0xC8.toByte())
        else -> ByteArray(0)
    }

    private fun bcd(vararg parts: Int) = ByteArray(parts.size) { (((parts[it] / 10) shl 4) or (parts[it] % 10)).toByte() }

    // ── Pulling the card details out of the records ─────────────────────────

    private fun extract(nodes: List<Tlv.Node>, label: String?): NfcCard? {
        var pan: String? = null
        var month: Int? = null
        var year: Int? = null

        // Track 2 equivalent (57) or Mastercard magstripe track 2 (9F6B): PAN D YYMM ...
        for (tag in intArrayOf(0x57, 0x9F6B)) {
            val t2 = Tlv.find(nodes, tag)?.value?.hex() ?: continue
            val d = t2.indexOf('D')
            if (d in 12..19) {
                pan = t2.substring(0, d)
                if (t2.length >= d + 5) {
                    year = t2.substring(d + 1, d + 3).toIntOrNull()?.let { 2000 + it }
                    month = t2.substring(d + 3, d + 5).toIntOrNull()
                }
                break
            }
        }
        // Application PAN (5A) and expiry (5F24, YYMMDD)
        if (pan == null) pan = Tlv.find(nodes, 0x5A)?.value?.hex()?.trimEnd('F')
        Tlv.find(nodes, 0x5F24)?.value?.hex()?.let { e ->
            if (e.length >= 4) {
                e.substring(0, 2).toIntOrNull()?.let { year = 2000 + it }
                e.substring(2, 4).toIntOrNull()?.let { month = it }
            }
        }
        // Track 1 (56): B<PAN>^NAME^YYMM...
        var holderFromTrack1: String? = null
        Tlv.find(nodes, 0x56)?.value?.let { String(it, Charsets.US_ASCII) }?.split('^')?.let { parts ->
            if (pan == null && parts.isNotEmpty()) pan = parts[0].removePrefix("B").filter(Char::isDigit)
            if (parts.size > 1) holderFromTrack1 = parts[1]
        }

        val number = pan?.filter(Char::isDigit)?.takeIf { it.length in 12..19 } ?: return null
        val holder = (Tlv.find(nodes, 0x5F20)?.value?.let { String(it, Charsets.US_ASCII) } ?: holderFromTrack1)
            ?.let(::cleanName)
        return NfcCard(
            number = number,
            expMonth = month?.takeIf { it in 1..12 },
            expYear = year?.takeIf { month in 1..12 },
            holder = holder,
            label = label,
        )
    }

    /** "SHARMA/RAHUL K" -> "RAHUL K SHARMA"; placeholder names are dropped. */
    private fun cleanName(raw: String): String? {
        val s = raw.trim().replace(Regex("\\s+"), " ")
        if (s.isEmpty() || s == "/" || s.length < 3) return null
        if (Regex("(?i)card ?holder|valued customer|^visa|^mastercard|^rupay").containsMatchIn(s)) return null
        val name = if ('/' in s) s.split('/', limit = 2).let { (last, first) -> "${first.trim()} ${last.trim()}".trim() } else s
        return name.takeIf { it.length >= 3 }
    }

    companion object {
        private val TTQS = listOf(
            byteArrayOf(0xF6.toByte(), 0x20, 0xC0.toByte(), 0x00),
            byteArrayOf(0x36, 0x00, 0x40, 0x00),
            byteArrayOf(0xB6.toByte(), 0x20, 0xC0.toByte(), 0x00),
        )

        private fun aid(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

        /** Used when the card doesn't answer the PPSE directory. */
        private val KNOWN_AIDS = listOf(
            aid("A0000000031010"),   // Visa
            aid("A0000000041010"),   // Mastercard
            aid("A0000005241010"),   // RuPay
            aid("A00000002501"),     // Amex
            aid("A0000001523010"),   // Diners / Discover
            aid("A0000000651010"),   // JCB
        )
    }
}
