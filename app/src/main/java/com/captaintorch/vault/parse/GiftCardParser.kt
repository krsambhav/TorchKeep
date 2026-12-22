package com.captaintorch.vault.parse

import java.time.LocalDate
import java.time.YearMonth

data class ParsedCard(
    val cardNumber: String,
    val pin: String?,
    val amount: Double? = null,
    val expiry: LocalDate? = null,
)

data class ParseResult(val cards: List<ParsedCard>, val brand: String?)

/**
 * Kotlin port of the CaptainTorch web Gift Card Extractor (app/tools/gift-card/page.tsx).
 * Card numbers and packed text (phase 1) follow the web logic. PINs on other lines don't: here a PIN
 * belongs to one card's line only (see [PinFinder]). This version also pulls amount, expiry, brand
 * and Amazon-style dashed claim codes.
 */
object GiftCardParser {
    private const val PIN_KW = "(?:pin|code|cvv|pwd|password)"
    private val IC = RegexOption.IGNORE_CASE

    private val STRUCT_RE = Regex("""([A-Z0-9]{16})[^0-9\n]{0,60}?$PIN_KW[^0-9\n]{0,30}?(\d{6})(?!\d)""", IC)
    private val CARD_RE = Regex("""(?<![A-Z0-9])([A-Z0-9]{16})(?![A-Z0-9])""", IC)
    private val DASHED_RE = Regex("""(?<![A-Za-z0-9-])([A-Z0-9]{4}-[A-Z0-9]{6}-[A-Z0-9]{4,5})(?![A-Za-z0-9-])""")
    private val BARE_PIN = Regex("""(?<!\d)(\d{6})(?!\d)""")
    private val PIN_HINT = Regex("""pin|code|pwd|pass""", IC)

    // A label for a 6-digit number is strong ("PIN", "Card PIN Code", "Password") or weak ("code", "Pin Code").
    // "Pin Code" with no voucher word before it is as likely postal, so it is weak too.
    private const val STRONG_KW = """(?:(?:(?<![A-Za-z])[Pp][Ii][Nn]|(?<![Pp])(?:PIN|Pin))(?!(?i:[\s-]*code))|(?i:password|pwd)""" +
        """|(?i:\b(?:card|voucher|gift|egv|gc|your|the)\W*pin[\s-]*code))"""
    private val STRONG = Regex(STRONG_KW)
    private val STRONG_BEFORE = Regex("""$STRONG_KW[^0-9]{0,30}$""")
    private val WEAK_BEFORE = Regex("""$PIN_KW[^0-9]{0,30}$""", IC)
    private val SHARED_PIN = Regex("""\bfor (?:all|both|each)\b""", IC)

    // Text just before a number (or card) that says it is something else
    private val REF_BEFORE = Regex("""\b(?:order|ref|reference|txn|transaction|invoice|booking|ticket)(?:\s*(?:id|no|number|code))?[^A-Za-z0-9|]*$""", IC)
    private val MONEY_BEFORE = Regex("""(?:₹|(?<![A-Za-z])(?:rs\.?|inr)|(?<!pin[\s/|]{0,4})(?:amount|value|balance|worth))[^A-Za-z0-9|]*$""", IC)
    private val PROMO_BEFORE = Regex(
        """(?:\botp|\bone[- ]time (?:password|pin|code)|\b(?:verification|login) (?:pin|code)|\b(?:use|apply|promo|offer|discount|referral) code)\b[^0-9]{0,12}$""", IC,
    )
    private val ADDRESS = Regex(
        """\b(?:regd|office|address|road|street|nagar|floor|building|district|delivery|shipping|india|delhi|mumbai|bangalore|bengaluru|chennai|hyderabad|kolkata|pune|gurgaon|gurugram|noida|ahmedabad|jaipur)\b""", IC,
    )
    private val PINCODE_BEFORE = Regex("""pin[\s-]*code[^A-Za-z0-9]*$""", IC)
    /** "PIN: " / "Pin -" / "Password" immediately before a number means that number is a PIN. */
    private val PIN_LABEL_BEFORE = Regex("""(?:\bpin|password|\bpwd)\b[^A-Za-z0-9]{0,6}$""", IC)

    private val EXP_KW = Regex("""valid|expir|\bexp\b|till|until|upto|up to|use by|use before""", IC)
    private val ORDER_KW = Regex("""order|issued?|purchased?|txn|transaction|invoice|bought|delivered|date of""", IC)
    private val CURRENCY_AMT = Regex("""(?:₹|(?<![A-Za-z])(?:rs\.?|inr))\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", IC)
    private val LABEL_AMT = Regex("""(?:amount|value|denomination|balance|worth)[^0-9\n]{0,20}?([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", IC)

    private val BRANDS: List<Pair<String, Regex>> = listOf(
        "Amazon" to """\bamazon|\bamzn""", "Flipkart" to """\bflipkart""", "Myntra" to """\bmyntra""",
        "Ajio" to """\bajio""", "Swiggy" to """\bswiggy""", "Zomato" to """\bzomato""",
        "Blinkit" to """\bblinkit""", "Zepto" to """\bzepto""", "BigBasket" to """\bbig ?basket""",
        "Croma" to """\bcroma\b""", "Reliance Digital" to """\breliance digital""",
        "Tanishq" to """\btanishq""", "CaratLane" to """\bcaratlane""", "Titan" to """\btitan\b""",
        "Kalyan Jewellers" to """\bkalyan""", "Malabar Gold" to """\bmalabar""", "Joyalukkas" to """\bjoyalukkas""",
        "Nykaa" to """\bnykaa""", "Lenskart" to """\blenskart""", "Decathlon" to """\bdecathlon""",
        "IKEA" to """\bikea\b""", "Pantaloons" to """\bpantaloons""", "Shoppers Stop" to """\bshoppers ?stop""",
        "Westside" to """\bwestside""", "Tata CLiQ" to """\btata ?cliq""", "Tata Neu" to """\btata ?neu""",
        "MakeMyTrip" to """\bmake ?my ?trip""", "Yatra" to """\byatra\b""", "Cleartrip" to """\bcleartrip""",
        "Uber" to """\buber\b""", "BookMyShow" to """\bbook ?my ?show""", "PVR INOX" to """\bpvr\b|\binox\b""",
        "Starbucks" to """\bstarbucks""", "Domino's" to """\bdomino""", "McDonald's" to """\bmcdonald""",
        "Google Play" to """\bgoogle ?play""", "Apple" to """\bapple\b|\bitunes""", "Pluxee" to """\bpluxee|\bsodexo""",
    ).map { (name, re) -> name to Regex(re, IC) }

    private class Hit(val value: String, val line: Int, val pin: String?)
    private class Span(val value: String, val line: Int, val col: Int, val end: Int)

    fun parse(raw: String): ParseResult {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val lines = text.split('\n')
        val lineStarts = IntArray(lines.size)
        run { var off = 0; lines.forEachIndexed { i, l -> lineStarts[i] = off; off += l.length + 1 } }
        fun lineOf(offset: Int): Int {
            var lo = 0; var hi = lines.size - 1
            while (lo < hi) { val mid = (lo + hi + 1) / 2; if (lineStarts[mid] <= offset) lo = mid else hi = mid - 1 }
            return lo
        }

        val hits = mutableListOf<Hit>()
        val seen = HashSet<String>()
        val spans = mutableListOf<Span>() // every mention of a card, repeats included

        // Amazon emails pair a claim code (XXXX-XXXXXX-XXXXX) with an all-digit 16-number PIN.
        // That PIN is not a card, so all-digit 16-numbers are dropped whenever claim codes are present.
        val hasClaimCodes = DASHED_RE.containsMatchIn(text)
        fun isPinNotCard(v: String, line: String, col: Int): Boolean =
            v.all(Char::isDigit) && (hasClaimCodes || PIN_LABEL_BEFORE.containsMatchIn(line.substring(0, col)))

        // Phase 1 (structural): packed web-copied text like "QWIKBN81VER16328Card PINAmount119207"
        for (m in STRUCT_RE.findAll(text)) {
            val v = m.groupValues[1].uppercase()
            if (v.none(Char::isDigit)) continue
            val li = lineOf(m.range.first)
            if (isPinNotCard(v, lines[li], m.range.first - lineStarts[li])) continue
            val col = m.range.first - lineStarts[li]
            spans += Span(v, li, col, col + v.length)
            if (seen.add(v)) hits += Hit(v, li, m.groupValues[2])
        }

        // Phase 2 (line by line): delimited cards in emails, tables, SMS
        lines.forEachIndexed { li, line ->
            for (m in CARD_RE.findAll(line)) {
                val v = m.groupValues[1].uppercase()
                if (v.any(Char::isDigit) && !isPinNotCard(v, line, m.range.first)) {
                    spans += Span(v, li, m.range.first, m.range.last + 1)
                }
            }
            for (m in DASHED_RE.findAll(line)) {
                val v = m.groupValues[1]
                if (v.any(Char::isDigit)) spans += Span(v, li, m.range.first, m.range.last + 1)
            }
        }
        val mentions = spans.distinctBy { it.line to it.col }.sortedWith(compareBy({ it.line }, { it.col }))
        val pins = PinFinder(lines, mentions)
        for ((value, at) in mentions.groupBy { it.value }) {
            if (!seen.add(value)) continue
            hits += Hit(value, at.first().line, if ('-' in value) null else pins.find(at))
        }

        val cardLines = hits.map { it.line }.toHashSet()
        var cards = hits.sortedBy { it.line }.map { h ->
            val masks = listOfNotNull(h.value, h.pin)
            ParsedCard(
                cardNumber = h.value,
                pin = h.pin,
                amount = nearby(lines, h.line, cardLines) { l, same -> amountIn(mask(l, masks), same) },
                expiry = nearby(lines, h.line, cardLines) { l, same -> expiryIn(mask(l, masks), same) },
            )
        }

        // One validity line shared by several cards ("All vouchers valid till 31 Mar 2028")
        if (cards.any { it.expiry == null }) {
            val all = lines.mapNotNull { l -> EXP_KW.find(l)?.let { Dates.first(l, it.range.first) } }.toSet()
            if (all.size == 1) cards = cards.map { if (it.expiry == null) it.copy(expiry = all.first()) else it }
        }

        val brand = detectBrand(text) ?: if (hits.any { '-' in it.value }) "Amazon" else null
        return ParseResult(cards, brand)
    }

    /**
     * Every 6-digit number is first judged by the words before it: amounts, order numbers, OTPs, promo
     * codes and postal codes are dropped, the rest have a strong, weak or no PIN label. A card then
     * takes the first of: a labelled number on its line, a strong label up to 4 lines away, an
     * unlabelled number on its line, a weak label nearby (only if the text has no strong ones).
     *
     * PINs on other lines sit in the gaps between card lines, all below their card or all above it,
     * whichever gives more cards a PIN. On a tie blank lines decide, and if they can't nobody gets it:
     * a missing PIN is better than a wrong one.
     */
    private class PinFinder(private val lines: List<String>, mentions: List<Span>) {
        /** [label]: 2 strong, 1 weak, 0 none. */
        private class Num(val pin: String, val at: Int, val label: Int)

        // "Txn: TXN1234567890123" looks like a card but must not cut a real card off from its PIN
        private val cards = mentions.filterNot { REF_BEFORE.containsMatchIn(lines[it.line].substring(0, it.col)) }.ifEmpty { mentions }
        private val cardsOn = cards.groupBy { it.line }
        private val stops = cardsOn.keys.sorted()
        private val oneCard = cards.distinctBy { it.value }.size == 1

        private val nums: List<List<Num>> = run {
            val masked = lines.toMutableList()
            for (m in mentions) masked[m.line] = masked[m.line].replaceRange(m.col, m.end, "|".repeat(m.end - m.col))
            masked.mapIndexed { i, line ->
                BARE_PIN.findAll(line).mapNotNull { m ->
                    val before = line.substring(0, m.range.first)
                    val label = if (STRONG_BEFORE.containsMatchIn(before)) 2 else if (WEAK_BEFORE.containsMatchIn(before)) 1 else 0
                    if (isOther(i, before, label)) null else Num(m.value, m.range.first, label)
                }.toList()
            }
        }
        private val nearby: Map<Int, Num> = run {
            val all = lines.indices.filter { it !in cardsOn }.mapNotNull { i -> labelledAt(i)?.let { i to it } }
            val best = all.maxOfOrNull { it.second.label }
            all.filter { it.second.label == best }.toMap()
        }
        private val shared: Num? = nearby.entries.singleOrNull()?.takeIf { SHARED_PIN.containsMatchIn(lines[it.key]) }?.value

        private val below = (1..stops.size).count { pinLines(it, 1).isNotEmpty() }
        private val above = stops.indices.count { pinLines(it, -1).isNotEmpty() }

        fun find(at: List<Span>): String? {
            val on = at.filter { it in cards }
            val near = shared ?: on.firstNotNullOfOrNull { nearLine(it.line) }
            return on.firstNotNullOfOrNull { onLine(it, 2) }
                ?: on.firstNotNullOfOrNull { onLine(it, 1) }
                ?: near?.takeIf { it.label == 2 }?.pin
                ?: on.firstNotNullOfOrNull { onLine(it, 0) }
                ?: near?.pin
        }

        private fun isOther(i: Int, before: String, label: Int): Boolean {
            if (REF_BEFORE.containsMatchIn(before) || MONEY_BEFORE.containsMatchIn(before) || PROMO_BEFORE.containsMatchIn(before)) return true
            if (label == 0 || i in cardsOn) return false
            return ADDRESS.containsMatchIn(before) ||
                i > 0 && PINCODE_BEFORE.containsMatchIn(before) && ADDRESS.containsMatchIn(lines[i - 1])
        }

        /** The number after this card, or before it when the line starts with one; a lone one at either end is shared. */
        private fun onLine(s: Span, label: Int): String? {
            val on = cardsOn.getValue(s.line)
            val found = arrayOfNulls<String>(on.size + 1)
            for (n in nums[s.line]) if (n.label == label) {
                val k = on.count { it.col < n.at }
                if (found[k] == null) found[k] = n.pin
            }
            val k = on.indexOf(s)
            val own = if (found.first() != null && found.last() == null) found[k] else found[k + 1]
            return own ?: if (found.count { it != null } == 1) found.first() ?: found.last() else null
        }

        private fun labelledAt(i: Int): Num? {
            nums[i].filter { it.label > 0 }.maxByOrNull { it.label }?.let { return it }
            if (!PIN_HINT.containsMatchIn(lines[i])) return null
            // Header row ("PIN    Amount") with the values on the next line (Woohoo / Pine Labs emails)
            val n = nums[i].firstOrNull()
                ?: if (i + 1 < lines.size && i + 1 !in cardsOn && !BARE_PIN.containsMatchIn(lines[i])) nums[i + 1].firstOrNull { it.label == 0 } else null
            return n?.let { Num(it.pin, it.at, if (STRONG.containsMatchIn(lines[i])) 2 else 1) }
        }

        // Gap g lies between card lines stops[g - 1] and stops[g]. Side 1 is the card before it (PIN below card), -1 the card after.
        private fun before(g: Int) = stops.getOrElse(g - 1) { -1 }
        private fun after(g: Int) = stops.getOrElse(g) { lines.size }

        /** Lines with a PIN within 4 of the card on that side, nearest first. */
        private fun pinLines(g: Int, side: Int): List<Int> = when {
            side == 1 && g > 0 -> before(g) + 1..minOf(before(g) + 4, after(g) - 1)
            side == -1 && g < stops.size -> after(g) - 1 downTo maxOf(after(g) - 4, before(g) + 1)
            else -> IntRange.EMPTY
        }.filter { it in nearby }

        private fun nearLine(li: Int): Num? {
            val g = stops.indexOf(li)
            val near = pinLines(sideGap(g) ?: return null, if (sideGap(g) == g) -1 else 1).map { nearby.getValue(it) }
            // Several cards on one line can share a PIN, but not pick between two
            return if (cardsOn.getValue(li).size > 1) near.distinctBy { it.pin }.singleOrNull() else near.firstOrNull()
        }

        /** The gap holding the PIN of card line [g]: g + 1 is below it, g above it. */
        private fun sideGap(g: Int): Int? {
            if (below != above) return if (below > above) g + 1 else g
            val down = pinLines(g + 1, 1).firstOrNull()
            val up = pinLines(g, -1).firstOrNull()
            val downHere = down != null && joined(stops[g], down)
            val upHere = up != null && joined(up, stops[g])
            if (oneCard) return if (downHere || !upHere && down != null) g + 1 else g
            // A PIN no blank line separates from the next card either could be that card's
            val downOpen = down != null && g + 1 < stops.size && downHere == joined(down, after(g + 1))
            val upOpen = up != null && g > 0 && upHere == joined(before(g), up)
            if (downOpen || upOpen) {
                val onlyBetween = pinLines(0, -1).isEmpty() && pinLines(stops.size, 1).isEmpty()
                return if (onlyBetween && downOpen) g + 1 else null
            }
            return if (downHere) g + 1 else if (upHere) g else null
        }

        private fun joined(a: Int, b: Int) = (a + 1 until b).none { lines[it].isBlank() }
    }

    /**
     * Looks on the card's own line, then forward, then backward (max 4 lines each way),
     * never crossing into another card's line so card 2 doesn't steal card 1's details.
     */
    private fun <T> nearby(lines: List<String>, li: Int, cardLines: Set<Int>, probe: (String, Boolean) -> T?): T? {
        probe(lines[li], true)?.let { return it }
        for (i in li + 1..minOf(li + 4, lines.size - 1)) {
            if (i in cardLines) break
            probe(lines[i], false)?.let { return it }
        }
        for (i in li - 1 downTo maxOf(li - 4, 0)) {
            if (i in cardLines) break
            probe(lines[i], false)?.let { return it }
        }
        return null
    }

    private fun mask(line: String, tokens: List<String>): String {
        var out = line
        for (t in tokens) out = out.replace(t, " ".repeat(t.length), ignoreCase = true)
        return out
    }

    private fun amountIn(line: String, @Suppress("UNUSED_PARAMETER") sameLine: Boolean): Double? {
        val m = CURRENCY_AMT.find(line) ?: LABEL_AMT.find(line) ?: return null
        return m.groupValues[1].replace(",", "").toDoubleOrNull()?.takeIf { it in 1.0..10_000_000.0 }
    }

    private fun expiryIn(line: String, sameLine: Boolean): LocalDate? {
        val kw = EXP_KW.find(line)
        if (kw != null) return Dates.first(line, kw.range.first) ?: if (sameLine) Dates.first(line) else null
        // A bare date on the card's own row (tables) is usually its expiry, unless it's an order date
        if (sameLine && !ORDER_KW.containsMatchIn(line)) return Dates.first(line)
        return null
    }

    private fun detectBrand(text: String): String? =
        BRANDS.map { (name, re) -> name to re.findAll(text).count() }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }?.first
}

internal object Dates {
    private val FULL = listOf(
        "january", "february", "march", "april", "may", "june",
        "july", "august", "september", "october", "november", "december",
    )

    private fun month(word: String): Int? {
        val w = word.lowercase()
        if (w.length < 3) return null
        val i = FULL.indexOfFirst { it.startsWith(w.take(3)) }
        if (i < 0) return null
        return if (FULL[i].startsWith(w) || w == "sept") i + 1 else null
    }

    private fun year(s: String): Int = s.toInt().let { if (s.length == 2) 2000 + it else it }

    private fun date(y: Int, m: Int, d: Int): LocalDate? =
        if (y !in 2000..2100) null else runCatching { LocalDate.of(y, m, d) }.getOrNull()

    private val parsers: List<Pair<Regex, (List<String>) -> LocalDate?>> = listOf(
        // 2027-12-31
        Regex("""(?<!\d)(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})(?!\d)""") to { g -> date(g[1].toInt(), g[2].toInt(), g[3].toInt()) },
        // 31/12/2027, 31-12-27 (Indian day-first; flips if the first part can't be a month... or day)
        Regex("""(?<!\d)(\d{1,2})[-/.](\d{1,2})[-/.](\d{4}|\d{2})(?!\d)""") to { g ->
            val a = g[1].toInt(); val b = g[2].toInt(); val y = year(g[3])
            if (b > 12 && a <= 12) date(y, a, b) else date(y, b, a)
        },
        // 31 Dec 2027, 31st December, 2027, 08-Jan-28
        Regex("""(?<!\d)(\d{1,2})(?:st|nd|rd|th)?[\s\-/.,]*([A-Za-z]{3,9})[\s\-/.,']*(\d{4}|\d{2})(?!\d)""") to { g ->
            month(g[2])?.let { date(year(g[3]), it, g[1].toInt()) }
        },
        // Dec 31, 2027
        Regex("""(?<![A-Za-z])([A-Za-z]{3,9})[\s.\-]*(\d{1,2})(?:st|nd|rd|th)?[,\s\-]+(\d{4})(?!\d)""") to { g ->
            month(g[1])?.let { date(g[3].toInt(), it, g[2].toInt()) }
        },
        // Dec 2027 -> last day of that month
        Regex("""(?<![A-Za-z])([A-Za-z]{3,9})[\s.\-',]*(\d{4})(?!\d)""") to { g ->
            month(g[1])?.let { m -> g[2].toInt().takeIf { it in 2000..2100 }?.let { YearMonth.of(it, m).atEndOfMonth() } }
        },
    )

    /** Earliest valid date at or after [from]; on ties the more specific pattern wins. */
    fun first(s: String, from: Int = 0): LocalDate? {
        var best: Pair<Int, LocalDate>? = null
        for ((re, build) in parsers) {
            for (m in re.findAll(s, from)) {
                val d = build(m.groupValues) ?: continue
                if (best == null || m.range.first < best.first) best = m.range.first to d
                break
            }
        }
        return best?.second
    }
}
