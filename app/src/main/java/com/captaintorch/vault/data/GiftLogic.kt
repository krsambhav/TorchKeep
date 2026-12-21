package com.captaintorch.vault.data

import java.time.LocalDate
import java.util.Locale

/** Picks gift cards to pay a given amount, and spends that amount across them. Pure Kotlin for tests. */
object GiftPicker {

    /** Cards that can still be spent today, with a known balance. */
    fun spendable(cards: List<GiftCard>, today: LocalDate = LocalDate.now()): List<GiftCard> = cards.filter {
        val s = it.status(today)
        (s == GiftStatus.ACTIVE || s == GiftStatus.EXPIRING) && (it.balance ?: 0.0) > 0.0
    }

    /**
     * Cards covering [amount], soonest expiry first (so nothing goes to waste), then the smaller balance.
     * Stops as soon as the amount is covered. Returns everything spendable if it isn't enough.
     */
    fun pick(cards: List<GiftCard>, amount: Double, today: LocalDate = LocalDate.now()): List<GiftCard> {
        if (amount <= 0) return emptyList()
        val order = spendable(cards, today).sortedWith(
            compareBy<GiftCard, LocalDate?>(nullsLast(naturalOrder())) { it.expiry }.thenBy { it.balance ?: 0.0 },
        )
        val chosen = mutableListOf<GiftCard>()
        var sum = 0.0
        for (c in order) {
            if (sum >= amount - 0.005) break
            chosen += c
            sum += c.balance ?: 0.0
        }
        // No pruning: a small card that expires first is still used, even if a later one could cover it all
        return chosen
    }

    /** Spends [amount] across [cards] in the given order: earlier cards are emptied first. */
    fun spendAcross(cards: List<GiftCard>, amount: Double, note: String = "", date: LocalDate = LocalDate.now()): List<GiftCard> {
        var left = amount
        return cards.map { c ->
            if (left <= 0.005) return@map c
            val take = minOf(left, c.balance ?: left)
            left -= take
            c.spend(take, note, date)
        }
    }
}

/**
 * A gift card brand: its main colour and an optional second (accent) colour for the tile, and where to
 * redeem it online when that is known. Colours follow the brand logos on gift card stores (Gyftr) or the brand's own site.
 */
data class GiftBrand(val name: String, val color: Long, val redeemUrl: String? = null, val accent: Long? = null)

object GiftBrands {
    val all: List<GiftBrand> = listOf(
        GiftBrand("Amazon", 0xFF232F3E, "https://www.amazon.in/gc/redeem", accent = 0xFFFF9900),
        GiftBrand("Flipkart", 0xFF2874F0, "https://www.flipkart.com/rv/wallet/egv/add", accent = 0xFFF7E83A),
        GiftBrand("Myntra", 0xFFF41BB2, accent = 0xFFF57D41), GiftBrand("Ajio", 0xFF2F4355),
        GiftBrand("Swiggy", 0xFFFC8019), GiftBrand("Zomato", 0xFFE23744),
        GiftBrand("Blinkit", 0xFFF8CB46, accent = 0xFF0C831F), GiftBrand("Zepto", 0xFF950EDB),
        GiftBrand("BigBasket", 0xFFA7D039, accent = 0xFFEC2225),
        GiftBrand("Croma", 0xFF111111, accent = 0xFF12A88A), GiftBrand("Reliance Digital", 0xFFDC1017),
        GiftBrand("Tanishq", 0xFF832729, accent = 0xFFC8A866), GiftBrand("CaratLane", 0xFF953392), GiftBrand("Titan", 0xFF2B2B29),
        GiftBrand("Kalyan Jewellers", 0xFFE30613, accent = 0xFFFFD406), GiftBrand("Malabar Gold", 0xFF9A0056), GiftBrand("Joyalukkas", 0xFFA61C3C, accent = 0xFFCA9D68),
        GiftBrand("Nykaa", 0xFFED327A), GiftBrand("Lenskart", 0xFF000042), GiftBrand("Decathlon", 0xFF3643BA),
        GiftBrand("IKEA", 0xFF0058A3, accent = 0xFFFFE600), GiftBrand("Pantaloons", 0xFF0DB3B4), GiftBrand("Shoppers Stop", 0xFF111111),
        GiftBrand("Westside", 0xFF1A1A1A), GiftBrand("Tata CLiQ", 0xFF221F20, accent = 0xFF3D72EF), GiftBrand("Tata Neu", 0xFFAC09E1, accent = 0xFFFF7A1C),
        GiftBrand("MakeMyTrip", 0xFFCD3927), GiftBrand("Yatra", 0xFFE5322D), GiftBrand("Cleartrip", 0xFFF05325),
        GiftBrand("Uber", 0xFF000000), GiftBrand("BookMyShow", 0xFFF84464), GiftBrand("PVR INOX", 0xFFFFCB08),
        GiftBrand("Starbucks", 0xFF00704A), GiftBrand("Domino's", 0xFF007BB2, accent = 0xFFE4223F),
        GiftBrand("McDonald's", 0xFFDA291C, accent = 0xFFFFC72C),
        GiftBrand("Google Play", 0xFF01875F, "https://play.google.com/redeem", accent = 0xFFFBBC04), GiftBrand("Apple", 0xFF1D1D1F),
        GiftBrand("Pluxee", 0xFF231545, accent = 0xFF00EB5E),
    )

    /** Muted colours for brands not in the list, picked by name so a brand always gets the same one. */
    private val fallback = listOf(0xFF2E4A7A, 0xFF7A3E2E, 0xFF2E7A5C, 0xFF5C2E7A, 0xFF7A6A2E, 0xFF2E6A7A, 0xFF7A2E55)

    fun find(name: String): GiftBrand? {
        val n = norm(name)
        if (n.isEmpty()) return null
        return all.firstOrNull { norm(it.name) == n } ?: all.firstOrNull { n.startsWith(norm(it.name)) }
    }

    fun color(name: String): Long =
        find(name)?.color ?: fallback[Math.floorMod(norm(name).hashCode(), fallback.size)]

    /** The brand's second colour, or null when it has just one. */
    fun accent(name: String): Long? = find(name)?.accent

    /** One or two letters for the tile: "Amazon" → "A", "Tata CLiQ" → "TC". */
    fun initials(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { w -> w.firstOrNull()?.isLetterOrDigit() == true }
        return when {
            words.isEmpty() -> "?"
            words.size == 1 -> words[0].take(1).uppercase(Locale.ROOT)
            else -> (words[0].take(1) + words[1].take(1)).uppercase(Locale.ROOT)
        }
    }

    /** Brand names for the suggestion list: the user's own first, then the catalog. */
    fun suggestions(typed: String, own: Collection<String>): List<String> {
        val q = norm(typed)
        val names = (own.filter { it.isNotBlank() } + all.map { it.name }).distinctBy(::norm)
        return names.filter { q.isEmpty() || norm(it).contains(q) }.take(8)
    }

    /** Where gift cards are commonly bought in India, for the "Bought from" suggestions. */
    val sellers = listOf(
        "HDFC SmartBuy", "Gyftr", "Amazon", "Flipkart", "Axis Grab Deals", "ICICI iShop", "Paytm", "PhonePe",
        "Swiggy", "Zepto", "Woohoo", "Brand website",
    )

    private fun norm(s: String) = s.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
}
