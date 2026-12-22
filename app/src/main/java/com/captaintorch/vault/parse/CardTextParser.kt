package com.captaintorch.vault.parse

import com.captaintorch.vault.data.Network
import com.captaintorch.vault.data.luhnValid

/** What could be read off a photo of the front (or back) of a card. Any field may be missing. */
data class ScannedCard(
    val number: String? = null,
    val expMonth: Int? = null,
    val expYear: Int? = null,
    val holder: String? = null,
) {
    val isEmpty get() = number == null && expMonth == null && holder == null
}

/** Turns OCR text lines from a card photo into card fields. Pure Kotlin, no Android. */
object CardTextParser {

    private val DIGIT_RUN = Regex("""\d+(?:[ \-]\d+)*""")
    private val EXPIRY = Regex("""(?<!\d)(0[1-9]|1[0-2])\s?[/\-]\s?(20\d{2}|\d{2})(?!\d)""")

    /** Digits per group in the usual ways to write a card number (an unspaced number is fine too). */
    private val LAYOUTS = setOf("4444", "465", "4443", "464", "4442")

    private val NOT_A_NAME = setOf(
        "VALID", "THRU", "FROM", "UPTO", "UP", "TO", "MONTH", "YEAR", "GOOD", "EXPIRES", "EXPIRY", "EXP", "END", "MEMBER", "SINCE",
        "BANK", "CARD", "CREDIT", "DEBIT", "VISA", "MASTERCARD", "RUPAY", "AMEX", "AMERICAN", "EXPRESS", "DINERS", "CLUB",
        "DISCOVER", "JCB", "PLATINUM", "GOLD", "SIGNATURE", "INFINITE", "WORLD", "ELITE", "SELECT", "PREMIER", "PRIVATE",
        "BUSINESS", "CORPORATE", "INTERNATIONAL", "ELECTRONIC", "USE", "ONLY", "CONTACTLESS", "REWARDS", "CASHBACK", "LIFETIME",
        "FREE", "HDFC", "ICICI", "SBI", "AXIS", "KOTAK", "YES", "IDFC", "FIRST", "INDUSIND", "RBL", "HSBC", "STANDARD", "CHARTERED",
        "CITI", "AU", "SMALL", "FINANCE", "FEDERAL", "BOB", "BARODA", "EQUITAS", "ONECARD", "SCAPIA", "REGALIA", "INFINIA",
        "DINERS", "MILLENNIA", "MAGNUS", "ATLAS", "AMAZON", "PAY", "FLIPKART", "SWIGGY", "TATA", "NEU", "RESERV", "ETERNA",
        "SELFE", "LIT", "MOMENTUM", "CUSTOMER", "SERVICE", "AUTHORIZED", "SIGNATURE", "NOT", "TRANSFERABLE", "PROPERTY", "OF",
        "THE", "THIS", "IS", "IF", "FOUND", "PLEASE", "RETURN", "CALL", "WWW", "COM", "IN", "LIMITED", "LTD",
    )

    fun parse(lines: List<String>, thisYear: Int = java.time.LocalDate.now().year): ScannedCard {
        val text = lines.joinToString("\n")

        // A slash never sits inside a card number, so those expiries can go first. Dashed ones can't:
        // "04-12" may be part of a dashed number, so numberIn() leaves them out by their grouping.
        val noSlashes = EXPIRY.replace(text) { if ('/' in it.value) "\n" else it.value }
        val number = DIGIT_RUN.findAll(noSlashes)
            .mapNotNull { numberIn(it.value.split(' ', '-')) }
            .minWithOrNull(compareBy({ Network.detect(it) == Network.UNKNOWN }, { it.length != normalLength(it) }))

        // Expiry: of all MM/YY on the card, the latest plausible one (the first is usually "valid from").
        val expiries = EXPIRY.findAll(without(text, number)).mapNotNull { m ->
            val mm = m.groupValues[1].toInt()
            val y = m.groupValues[2].toInt().let { if (it < 100) 2000 + it else it }
            if (y in (thisYear - 15)..(thisYear + 20)) mm to y else null
        }.toList()
        val expiry = expiries.maxByOrNull { (m, y) -> y * 12 + m }

        val holder = lines.asSequence()
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter(::looksLikeName)
            .maxByOrNull { it.length }

        return ScannedCard(number, expiry?.first, expiry?.second, holder)
    }

    private val CVV_LABELED = Regex("""(?i)(?:cvv2?|cvc2?|cv2|security code)\D{0,5}(\d{3,4})(?!\d)""")
    /** Also "5/27" and "12–27": not sure enough to fill in, but never a CVV. */
    private val LOOSE_EXPIRY = Regex("""(?<!\d)(?:0?[1-9]|1[0-2])\s?[/\-–]\s?(?:20)?\d{2}(?!\d)""")
    private val BARE_EXPIRY = Regex("""(?<!\d)(?:0[1-9]|1[0-2]) ?(?:20)?\d{2}(?!\d)""")
    private val SHORT_RUN = Regex("""(?<!\d)\d{3,4}(?!\d)""")

    /**
     * CVV from pasted text (e.g. "number / expiry / CVV" on 3 lines): a labelled CVV, else the only
     * group of the right length (Amex 4, others 3) left once the card number and expiry are taken out.
     * Null when unsure.
     */
    fun cvv(text: String, number: String?): String? {
        val rest = without(text, number)
        var t = LOOSE_EXPIRY.replace(rest, " ")
        CVV_LABELED.find(t)?.let { return it.groupValues[1] }
        if (t == rest) t = BARE_EXPIRY.replace(t, " ") // no "12/27", so "1227" or "12 27" may be the expiry
        val length = when (number?.let(Network::detect)) {
            null, Network.UNKNOWN -> 3..4
            Network.AMEX -> 4..4
            else -> 3..3
        }
        // Part of a longer number, like a helpline's "1800 209 4006", is never a CVV
        t = DIGIT_RUN.replace(t) { if (it.value.any { c -> c == ' ' || c == '-' }) " " else it.value }
        return SHORT_RUN.findAll(t).map { it.value }.filter { it.length in length }.toList().singleOrNull()
    }

    /** [text] with only the card number's own digits taken out. */
    private fun without(text: String, number: String?): String =
        if (number == null) text else Regex(number.toList().joinToString("[ \\-]?")).replace(text, " ")

    private fun normalLength(d: String) = when (Network.detect(d)) {
        Network.AMEX -> 15
        Network.DINERS -> 14
        else -> 16
    }

    /** Right length and check digit. No card starts with 0, 1 or 20, but an expiry in front of one does. */
    private fun isNormal(d: String) =
        d.length == normalLength(d) && luhnValid(d) && d[0] !in "01" && !d.startsWith("20")

    /**
     * The card number in one run of digit [groups], which may also hold an expiry or CVV. Only whole groups count,
     * and a normal-length number in a usual layout beats everything else. Null when unsure.
     */
    private fun numberIn(groups: List<String>): String? {
        val spans = groups.indices.flatMap { i ->
            (i + 1..groups.size).asSequence().map { groups.subList(i, it) }.takeWhile { s -> s.sumOf { it.length } <= 21 }
        }
        spans.filter(::usualLayout).map { it.joinToString("") }.firstOrNull(::isNormal)?.let { return it }

        // An unspaced number of another length, or a normal one with a stray digit or two glued on by OCR.
        val solid = groups.filter { it.length in 13..19 && luhnValid(it) }
        (solid + spans.flatMap(::unglued)).distinct().let { if (it.isNotEmpty()) return it.singleOrNull() }
        if (groups.any { it.length >= 13 }) return null // that was the number, misread; don't build one around it

        // Unusual grouping: a normal-length number at the start, else everything in the run.
        val fromStart = groups.runningReduce { a, g -> a + g }
        return fromStart.firstOrNull(::isNormal) ?: fromStart.last().takeIf { it.length in 13..19 && luhnValid(it) }
    }

    private fun usualLayout(span: List<String>) = span.size == 1 || span.joinToString("") { "${it.length}" } in LAYOUTS

    /** [span] minus one or two digits at either end, where that leaves a real network's number in a usual layout. */
    private fun unglued(span: List<String>): List<String> {
        val whole = span.joinToString("")
        if (whole.length == normalLength(whole)) return emptyList() // nothing glued on, just misread
        return (1..2).flatMap { cut ->
            listOf(span.dropLast(1) + span.last().dropLast(cut), listOf(span.first().drop(cut)) + span.drop(1))
        }.filter(::usualLayout).map { it.joinToString("") }
            .filter { isNormal(it) && Network.detect(it) != Network.UNKNOWN }
    }

    private fun looksLikeName(s: String): Boolean {
        if (s.length !in 4..28) return false
        if (!s.all { it.isLetter() || it == ' ' || it == '.' || it == '\'' }) return false
        val letters = s.filter(Char::isLetter)
        if (letters.any { it.isLowerCase() }) return false // embossed names are upper case
        val words = s.split(' ', '.').filter { it.isNotEmpty() }
        if (words.size !in 2..4) return false
        if (words.any { it.uppercase() in NOT_A_NAME }) return false
        return words.count { it.length >= 2 } >= 2
    }
}
