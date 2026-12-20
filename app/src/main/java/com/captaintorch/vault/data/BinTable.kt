package com.captaintorch.vault.data

import android.content.Context

/**
 * Offline bank lookup from the first 6 digits of a card number (the BIN).
 *
 * Data: assets/bins_in.txt, built by tools/make_bins.py from bin-list-data by Venelin Kochev
 * (CC BY 4.0). It is crowd-sourced, so the result is only a suggestion the user can change,
 * and it names the bank, never the exact card: banks issue several cards from one BIN.
 */
object BinTable {

    /** [hint] is network + tier, e.g. "Visa Signature", or empty. */
    data class Hit(val bank: String, val hint: String)

    @Volatile private var table: Map<String, Hit>? = null

    fun lookup(context: Context, number: String): Hit? {
        val digits = number.filter(Char::isDigit)
        if (digits.length < 6) return null
        val t = table ?: synchronized(this) {
            table ?: runCatching {
                context.applicationContext.assets.open(ASSET).bufferedReader().use { parse(it.readText()) }
            }.getOrDefault(emptyMap()).also { table = it }
        }
        return t[digits.take(6)]
    }

    /** Lines "BIN|bank|hint"; '#' lines are comments. The first entry for a BIN wins. */
    internal fun parse(text: String): Map<String, Hit> {
        val out = HashMap<String, Hit>(2048)
        text.lineSequence().forEach { line ->
            if (line.isBlank() || line.startsWith("#")) return@forEach
            val p = line.split('|')
            if (p.size < 2 || p[0].length != 6 || !p[0].all(Char::isDigit) || p[1].isBlank()) return@forEach
            out.putIfAbsent(p[0], Hit(p[1].trim(), p.getOrNull(2)?.trim().orEmpty()))
        }
        return out
    }

    private const val ASSET = "bins_in.txt"
}
