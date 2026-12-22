package com.captaintorch.vault.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

enum class Network(val label: String) {
    VISA("Visa"), MASTERCARD("Mastercard"), RUPAY("RuPay"), AMEX("Amex"),
    DINERS("Diners Club"), DISCOVER("Discover"), JCB("JCB"), UNKNOWN("Other");

    companion object {
        /** IIN ranges, ordered so Indian RuPay ranges win over overlapping global ones. */
        fun detect(number: String): Network {
            val d = number.filter(Char::isDigit)
            if (d.isEmpty()) return UNKNOWN
            fun p(len: Int) = d.take(len).toIntOrNull() ?: -1
            return when {
                d.startsWith("34") || d.startsWith("37") -> AMEX
                d.startsWith("6011") -> DISCOVER
                d.startsWith("60") || d.startsWith("6521") || d.startsWith("6522") ||
                    d.startsWith("81") || d.startsWith("82") || d.startsWith("508") ||
                    d.startsWith("353") || d.startsWith("356") -> RUPAY
                d.startsWith("36") || d.startsWith("38") || d.startsWith("39") || p(3) in 300..305 -> DINERS
                d.startsWith("4") -> VISA
                p(2) in 51..55 || p(4) in 2221..2720 -> MASTERCARD
                d.startsWith("65") || p(3) in 644..649 -> DISCOVER
                p(4) in 3528..3589 -> JCB
                else -> UNKNOWN
            }
        }
    }
}

fun luhnValid(number: String): Boolean {
    val d = number.filter(Char::isDigit)
    if (d.length < 12) return false
    var sum = 0
    d.reversed().forEachIndexed { i, ch ->
        var n = ch - '0'
        if (i % 2 == 1) { n *= 2; if (n > 9) n -= 9 }
        sum += n
    }
    return sum % 10 == 0
}

data class CreditCard(
    val id: String = UUID.randomUUID().toString(),
    val bank: String = "",
    val name: String = "",
    val holder: String = "",
    val number: String,
    val expMonth: Int? = null,
    val expYear: Int? = null,
    val cvv: String = "",
    val notes: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    /** Network the user picked by hand; null = detect from the number. */
    val networkChoice: Network? = null,
    val pinned: Boolean = false,
    /** Payment due day of the month (1..31; clamped to the month's last day). */
    val dueDay: Int? = null,
    /** Reminders, in days before the due date (0 = on the day). Empty = no reminder. */
    val remindDays: List<Int> = emptyList(),
    /** Bill (statement) day of the month. With [dueAfterBill] it decides the due date instead of [dueDay]. */
    val billDay: Int? = null,
    /** Payment is due this many days after the bill date. */
    val dueAfterBill: Int? = null,
    /** Time of day for reminders, in minutes after midnight. */
    val remindAt: Int = DEFAULT_REMIND_AT,
) {
    val dueFromBill: Boolean get() = billDay != null && dueAfterBill != null
    val hasDue: Boolean get() = dueFromBill || dueDay != null

    /** Next payment due date on or after [today]. */
    fun nextDue(today: LocalDate = LocalDate.now()): LocalDate? {
        fun inMonth(m: LocalDate, d: Int) = m.withDayOfMonth(minOf(d, m.lengthOfMonth()))
        val first = today.withDayOfMonth(1)
        if (billDay != null && dueAfterBill != null) {
            // A bill from up to a few months back can still be due; take the earliest due date not yet passed.
            val months = (dueAfterBill / 28) + 2
            return (-months..1).map { inMonth(first.plusMonths(it.toLong()), billDay).plusDays(dueAfterBill.toLong()) }
                .filter { !it.isBefore(today) }.minOrNull()
        }
        val d = dueDay ?: return null
        val thisMonth = inMonth(first, d)
        return if (!thisMonth.isBefore(today)) thisMonth else inMonth(first.plusMonths(1), d)
    }

    companion object {
        const val DEFAULT_REMIND_AT = 10 * 60
    }

    val network: Network get() = networkChoice ?: Network.detect(number)
    val last4: String get() = number.takeLast(4)
    val title: String
        get() = listOf(bank, name).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { if (network == Network.UNKNOWN) "Card" else network.label }
    val expiryText: String?
        get() = if (expMonth != null && expYear != null) "%02d/%02d".format(expMonth, expYear % 100) else null
    val isExpired: Boolean
        get() = expMonth != null && expYear != null && YearMonth.of(expYear, expMonth).isBefore(YearMonth.now())
}

/** Money taken off a gift card on [date]; a card can be spent in parts. */
data class GiftUse(
    val id: String = UUID.randomUUID().toString(),
    val amount: Double,
    val date: LocalDate = LocalDate.now(),
    val note: String = "",
)

data class GiftCard(
    val id: String = UUID.randomUUID().toString(),
    val brand: String,
    val cardNumber: String,
    val pin: String = "",
    /** Face value. */
    val amount: Double? = null,
    val expiry: LocalDate? = null,
    val notes: String = "",
    val used: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
    /** Partial spends, oldest first. */
    val uses: List<GiftUse> = emptyList(),
    /** What the user paid for it (below face value when bought at a discount). */
    val paid: Double? = null,
    /** Where it was bought, e.g. SmartBuy, Gyftr. */
    val boughtFrom: String = "",
    /** Which card paid for it, as the user named it (never a card number). */
    val paidWith: String = "",
    /** Expiry reminders in days before; null = the gift card default, empty = none. */
    val remindDays: List<Int>? = null,
) {
    val spent: Double get() = uses.sumOf { it.amount }

    /** What is left on the card; null when the face value isn't known. */
    val balance: Double? get() = amount?.let { (it - spent).coerceAtLeast(0.0) }

    /** Face value minus price paid, when bought at a discount. */
    val saved: Double? get() = if (amount != null && paid != null && paid < amount) amount - paid else null

    /** Spent down to zero: counts as used even if never marked. */
    val spentOut: Boolean get() = amount != null && uses.isNotEmpty() && spent >= amount - 0.005

    /** Spends [value] (capped at what is left); marks the card used once nothing is left. */
    fun spend(value: Double, note: String = "", date: LocalDate = LocalDate.now()): GiftCard {
        val take = balance?.let { minOf(it, value) } ?: value
        if (take <= 0) return this
        val next = copy(uses = uses + GiftUse(amount = take, date = date, note = note))
        return if (next.spentOut) next.copy(used = true) else next
    }

    fun removeUse(useId: String): GiftCard {
        val next = copy(uses = uses.filterNot { it.id == useId })
        // Undoing a spend that had emptied the card makes it usable again
        return if (used && spentOut && !next.spentOut) next.copy(used = false) else next
    }
}

enum class GiftStatus { ACTIVE, EXPIRING, EXPIRED, USED }

fun GiftCard.status(today: LocalDate = LocalDate.now()): GiftStatus = when {
    used || spentOut -> GiftStatus.USED
    expiry != null && expiry.isBefore(today) -> GiftStatus.EXPIRED
    expiry != null && !expiry.isAfter(today.plusDays(30)) -> GiftStatus.EXPIRING
    else -> GiftStatus.ACTIVE
}

data class VaultData(
    val creditCards: List<CreditCard> = emptyList(),
    val giftCards: List<GiftCard> = emptyList(),
) {
    /**
     * Adds items from [other] whose card number is not already present. Returns merged data and counts added.
     * An added card whose id is taken (the same card before its number was edited) gets a new id.
     */
    fun mergeFrom(other: VaultData): Triple<VaultData, Int, Int> {
        val ccNums = creditCards.map { it.number }.toHashSet()
        val gcNums = giftCards.map { it.cardNumber.uppercase() }.toHashSet()
        val ccIds = creditCards.map { it.id }.toHashSet()
        val gcIds = giftCards.map { it.id }.toHashSet()
        fun freshId(taken: MutableSet<String>) = UUID.randomUUID().toString().also(taken::add)
        val newCc = other.creditCards.filter { ccNums.add(it.number) }
            .map { if (ccIds.add(it.id)) it else it.copy(id = freshId(ccIds)) }
        val newGc = other.giftCards.filter { gcNums.add(it.cardNumber.uppercase()) }
            .map { if (gcIds.add(it.id)) it else it.copy(id = freshId(gcIds)) }
        return Triple(copy(creditCards = creditCards + newCc, giftCards = giftCards + newGc), newCc.size, newGc.size)
    }
}

object VaultJson {
    private const val VERSION = 1

    // What the editors can produce. Anything else is damage and is dropped, so it can't crash the app on every unlock.
    private val EXP_YEARS = 2000..2099 // typed as MM/YY
    private val DATE_YEARS = 1900..2100 // the date picker's years
    private val REMIND_DAYS = 0..365

    internal fun saneDate(d: LocalDate): Boolean = d.year in DATE_YEARS

    private fun JSONObject.intOrNull(key: String): Int? = optInt(key, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }
    private fun JSONObject.moneyOrNull(key: String): Double? = optDouble(key).takeIf { it.isFinite() && it >= 0 }
    private fun JSONObject.dateOrNull(key: String): LocalDate? =
        runCatching { LocalDate.parse(optString(key)) }.getOrNull()?.takeIf(::saneDate)
    private fun JSONArray.remindDays(): List<Int> =
        (0 until length()).map { optInt(it, -1) }.filter { it in REMIND_DAYS }.distinct()

    /**
     * Gives later cards sharing an id a new one (older versions could save such vaults). Derived, not random:
     * opening a vault doesn't save it, so the id must come out the same on every unlock until the next save.
     */
    private fun <T> List<T>.withUniqueIds(id: (T) -> String, withId: (T, String) -> T): List<T> {
        val seen = HashSet<String>()
        return mapIndexed { i, card ->
            var next = id(card)
            while (!seen.add(next)) next = UUID.nameUUIDFromBytes("$next#$i".toByteArray()).toString()
            if (next == id(card)) card else withId(card, next)
        }
    }

    fun encode(v: VaultData): String = JSONObject().apply {
        put("version", VERSION)
        put("creditCards", JSONArray().apply {
            v.creditCards.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("bank", c.bank); put("name", c.name); put("holder", c.holder)
                    put("number", c.number); c.expMonth?.let { put("expMonth", it) }; c.expYear?.let { put("expYear", it) }
                    put("cvv", c.cvv); put("notes", c.notes); put("addedAt", c.addedAt)
                    c.networkChoice?.let { put("network", it.name) }
                    if (c.pinned) put("pinned", true)
                    c.dueDay?.let { put("dueDay", it) }
                    if (c.remindDays.isNotEmpty()) {
                        put("remindDays", JSONArray(c.remindDays))
                        put("remindDaysBefore", c.remindDays.max()) // read by versions before multiple reminders
                    }
                    c.billDay?.let { put("billDay", it) }; c.dueAfterBill?.let { put("dueAfterBill", it) }
                    if (c.remindAt != CreditCard.DEFAULT_REMIND_AT) put("remindAt", c.remindAt)
                })
            }
        })
        put("giftCards", JSONArray().apply {
            v.giftCards.forEach { g ->
                put(JSONObject().apply {
                    put("id", g.id); put("brand", g.brand); put("cardNumber", g.cardNumber); put("pin", g.pin)
                    g.amount?.let { put("amount", it) }; g.expiry?.let { put("expiry", it.toString()) }
                    put("notes", g.notes); put("used", g.used); put("addedAt", g.addedAt)
                    if (g.pinned) put("pinned", true)
                    if (g.uses.isNotEmpty()) put("uses", JSONArray().apply {
                        g.uses.forEach { u ->
                            put(JSONObject().put("id", u.id).put("amount", u.amount).put("date", u.date.toString()).put("note", u.note))
                        }
                    })
                    g.paid?.let { put("paid", it) }
                    if (g.boughtFrom.isNotEmpty()) put("boughtFrom", g.boughtFrom)
                    if (g.paidWith.isNotEmpty()) put("paidWith", g.paidWith)
                    g.remindDays?.let { put("remindDays", JSONArray(it)) }
                })
            }
        })
    }.toString()

    /** Opens the user's own vault as well as backups: a bad optional value is dropped, only a broken structure throws. */
    fun decode(s: String): VaultData {
        val o = JSONObject(s)
        val cc = o.optJSONArray("creditCards") ?: JSONArray()
        val gc = o.optJSONArray("giftCards") ?: JSONArray()
        return VaultData(
            creditCards = (0 until cc.length()).map { i ->
                val c = cc.getJSONObject(i)
                CreditCard(
                    id = c.optString("id").ifEmpty { UUID.randomUUID().toString() },
                    bank = c.optString("bank"), name = c.optString("name"), holder = c.optString("holder"),
                    number = c.getString("number"),
                    expMonth = c.intOrNull("expMonth")?.takeIf { it in 1..12 },
                    expYear = c.intOrNull("expYear")?.takeIf { it in EXP_YEARS },
                    cvv = c.optString("cvv"), notes = c.optString("notes"), addedAt = c.optLong("addedAt"),
                    networkChoice = c.optString("network").takeIf { it.isNotEmpty() }
                        ?.let { n -> Network.entries.find { it.name == n } },
                    pinned = c.optBoolean("pinned"),
                    dueDay = c.intOrNull("dueDay")?.coerceIn(1, 31),
                    remindDays = c.optJSONArray("remindDays")?.remindDays()
                        ?: listOfNotNull(c.intOrNull("remindDaysBefore")?.takeIf { it in REMIND_DAYS }),
                    billDay = c.intOrNull("billDay")?.coerceIn(1, 31),
                    dueAfterBill = c.intOrNull("dueAfterBill")?.coerceIn(1, 60),
                    remindAt = c.optInt("remindAt", CreditCard.DEFAULT_REMIND_AT).coerceIn(0, 24 * 60 - 1),
                )
            }.withUniqueIds({ it.id }, { c, id -> c.copy(id = id) }),
            giftCards = (0 until gc.length()).map { i ->
                val g = gc.getJSONObject(i)
                GiftCard(
                    id = g.optString("id").ifEmpty { UUID.randomUUID().toString() },
                    brand = g.optString("brand"), cardNumber = g.getString("cardNumber"), pin = g.optString("pin"),
                    amount = g.moneyOrNull("amount"),
                    expiry = g.dateOrNull("expiry"),
                    notes = g.optString("notes"), used = g.optBoolean("used"), addedAt = g.optLong("addedAt"),
                    pinned = g.optBoolean("pinned"),
                    uses = g.optJSONArray("uses")?.let { a ->
                        (0 until a.length()).mapNotNull(a::optJSONObject).map { u ->
                            GiftUse(
                                id = u.optString("id").ifEmpty { UUID.randomUUID().toString() },
                                amount = u.moneyOrNull("amount") ?: 0.0,
                                date = u.dateOrNull("date") ?: LocalDate.now(),
                                note = u.optString("note"),
                            )
                        }
                    } ?: emptyList(),
                    paid = g.moneyOrNull("paid"),
                    boughtFrom = g.optString("boughtFrom"),
                    paidWith = g.optString("paidWith"),
                    // An empty list means "none"; a list with nothing valid in it falls back to the default
                    remindDays = g.optJSONArray("remindDays")?.let { a -> a.remindDays().takeIf { it.isNotEmpty() || a.length() == 0 } },
                )
            }.withUniqueIds({ it.id }, { g, id -> g.copy(id = id) }),
        )
    }
}
