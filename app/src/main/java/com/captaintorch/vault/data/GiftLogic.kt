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

/** A gift card brand: its colour for the tile, and where to redeem it online when that is known. */
data class GiftBrand(val name: String, val color: Long, val redeemUrl: String? = null)

object GiftBrands {
    val all: List<GiftBrand> = listOf(
        GiftBrand("Amazon", 0xFF232F3E, "https://www.amazon.in/gc/redeem"),
        GiftBrand("Flipkart", 0xFF2874F0, "https://www.flipkart.com/account/giftcard"),
        GiftBrand("Myntra", 0xFFFF3F6C), GiftBrand("Ajio", 0xFF2C4152),
        GiftBrand("Swiggy", 0xFFFC8019), GiftBrand("Zomato", 0xFFE23744),
        GiftBrand("Blinkit", 0xFFF8CB46), GiftBrand("Zepto", 0xFF5A1E87), GiftBrand("BigBasket", 0xFF84C225),
        GiftBrand("Croma", 0xFF12A88A), GiftBrand("Reliance Digital", 0xFFE42529),
        GiftBrand("Tanishq", 0xFF832729), GiftBrand("CaratLane", 0xFF7B5CD6), GiftBrand("Titan", 0xFF2B2B2B),
        GiftBrand("Kalyan Jewellers", 0xFF8B1E3F), GiftBrand("Malabar Gold", 0xFF9C7A2B), GiftBrand("Joyalukkas", 0xFFB0122E),
        GiftBrand("Nykaa", 0xFFFC2779), GiftBrand("Lenskart", 0xFF000042), GiftBrand("Decathlon", 0xFF0082C3),
        GiftBrand("IKEA", 0xFF0058A3), GiftBrand("Pantaloons", 0xFF1F3B73), GiftBrand("Shoppers Stop", 0xFF222222),
        GiftBrand("Westside", 0xFF3A3A3A), GiftBrand("Tata CLiQ", 0xFF1A1A1A), GiftBrand("Tata Neu", 0xFF6D2077),
        GiftBrand("MakeMyTrip", 0xFFD7263D), GiftBrand("Yatra", 0xFFE5322D), GiftBrand("Cleartrip", 0xFFF77728),
        GiftBrand("Uber", 0xFF000000), GiftBrand("BookMyShow", 0xFFF84464), GiftBrand("PVR INOX", 0xFF1B1B3A),
        GiftBrand("Starbucks", 0xFF00704A), GiftBrand("Domino's", 0xFF006491), GiftBrand("McDonald's", 0xFFDA291C),
        GiftBrand("Google Play", 0xFF01875F, "https://play.google.com/redeem"), GiftBrand("Apple", 0xFF1D1D1F),
        GiftBrand("Pluxee", 0xFF221C46),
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
