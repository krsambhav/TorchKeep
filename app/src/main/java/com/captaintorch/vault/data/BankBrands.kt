package com.captaintorch.vault.data

import com.captaintorch.vault.R

/** Explicit names only. Never guess artwork from a substring of a different bank's name. */
internal object BankBrands {
    private val punctuation = Regex("[^\\p{L}\\p{N} ]+")
    private val suffix = Regex(" (?:the|na|n a|national association|ltd|limited|plc|ag|nv|sa|pjsc|qpsc|co ltd)$")

    private fun key(name: String) = name.lowercase().trim().replace(punctuation, "")
        .removePrefix("the ").replace(suffix, "").trim()

    data class Brand(val name: String, val logo: Int, val color: Long?)
    private val logos = mutableMapOf<String, Brand>()
    private val additional = mutableListOf<String>()

    private fun register(id: Int, color: Long?, name: String, vararg aliases: String) {
        val brand = Brand(name, id, color)
        logos[key(name)] = brand
        for (alias in aliases) logos[key(alias)] = brand
        if (CardCatalog.issuers.none { it.name == name }) additional.add(name)
    }

    init {
        register(R.drawable.bank_in_hdfc, null, "HDFC Bank", "DC HDFC Bank Virtual Card")
        register(R.drawable.bank_in_icici, null, "ICICI Bank")
        register(R.drawable.bank_in_sbicard, null, "SBI Card", "SBI Cards & Payment Services Pvt", "SBI Cards and Payment Services Pte")
        register(R.drawable.bank_in_axis, null, "Axis Bank")
        register(R.drawable.bank_in_kotak, null, "Kotak Mahindra Bank")
        register(R.drawable.bank_in_indus, null, "IndusInd Bank")
        register(R.drawable.bank_in_yes, null, "YES Bank")
        register(R.drawable.bank_in_idfc, null, "IDFC FIRST Bank")
        register(R.drawable.bank_in_rbl, null, "RBL Bank", "Happay Card Issued by RBL Bank", "Ratnakar Bank")
        register(R.drawable.bank_in_sc, null, "Standard Chartered", "Standard Chartered Bank India")
        register(R.drawable.bank_in_hsbc, null, "HSBC", "Hongkong and Shanghai Banking Corporation", "Hong Kong and Shanghai Banking Corp", "Hongkong and Shanghai Banking Corp")
        register(R.drawable.bank_in_american_express, null, "American Express", "American Express Banking Corp", "American Express Company", "AE Banking Corp - India TVL")
        register(R.drawable.bank_in_ausfb, null, "AU Small Finance Bank")
        register(R.drawable.bank_in_bob, null, "Bank of Baroda (BOBCARD)", "BOB Financial Solutions")
        register(R.drawable.bank_in_federal, null, "Federal Bank")
        register(R.drawable.bank_in_onecard, null, "OneCard")
        register(R.drawable.bank_in_scapia, null, "Scapia")
        register(R.drawable.bank_in_csb, null, "CSB Bank", "Catholic Syrian Bank")
        register(R.drawable.bank_in_sbm, null, "SBM Bank", "State Bank of Mauritius")
        register(R.drawable.bank_in_equitas, null, "Equitas Small Finance Bank")
        register(R.drawable.bank_in_pnb, null, "Punjab National Bank")
        register(R.drawable.bank_in_canara, null, "Canara Bank")
        register(R.drawable.bank_in_ubi, null, "Union Bank of India")
        register(R.drawable.bank_in_boi, null, "Bank of India")
        register(R.drawable.bank_in_indian, null, "Indian Bank")
        register(R.drawable.bank_in_idbi, null, "IDBI Bank")
        register(R.drawable.bank_in_iob, null, "Indian Overseas Bank")
        register(R.drawable.bank_in_cbi, null, "Central Bank of India")
        register(R.drawable.bank_in_bom, null, "Bank of Maharashtra")
        register(R.drawable.bank_in_sib, null, "South Indian Bank")
        register(R.drawable.bank_in_cub, null, "City Union Bank")
        register(R.drawable.bank_in_bandhan, null, "Bandhan Bank")
        register(R.drawable.bank_in_dbs, null, "DBS Bank", "DBS Bank India", "Development Bank of Singapore")
        register(R.drawable.bank_in_utkarsh, null, "Utkarsh Small Finance Bank")
        register(R.drawable.bank_in_unity, null, "Unity Small Finance Bank")
        register(R.drawable.bank_in_karnataka, null, "Karnataka Bank")
        register(R.drawable.bank_in_kvb, null, "Karur Vysya Bank")
        register(R.drawable.bank_in_tataneu, null, "Tata Neu")
        register(R.drawable.bank_in_kiwi, null, "Kiwi")
        register(R.drawable.bank_in_slice, null, "Slice")
        register(R.drawable.bank_in_uni, null, "Uni")
        register(R.drawable.bank_extra_dcbl, 0xFF354AC7, "DCB Bank", "Development Credit Bank")
        register(R.drawable.bank_extra_dlxb, 0xFFC7009F, "Dhanlaxmi Bank", "Dhanalakshmi Bank")
        register(R.drawable.bank_extra_jaka, 0xFF0086C7, "J&K Bank", "Jammu & Kashmir Bank", "Jammu and Kashmir Bank")
        register(R.drawable.bank_extra_psib, 0xFFC71835, "Punjab & Sind Bank", "Punjab and Sind Bank")
        register(R.drawable.bank_extra_srcb, 0xFFC7910F, "Saraswat Bank", "Saraswat Co-Operative Bank")
        register(R.drawable.bank_extra_tmbl, 0xFFC72E8F, "Tamilnad Mercantile Bank", "Tamilnadu Mercantile Bank")
        register(R.drawable.bank_extra_ucba, 0xFF0050C7, "UCO Bank")
    }

    fun forName(bank: String): Brand? {
        if (bank.isBlank()) return null
        return logos[key(bank)] ?: CardCatalog.issuerFor(bank)?.let { logos[key(it.name)] }
    }

    fun banks(query: String): List<String> {
        val q = query.trim()
        val matching = if (q.isEmpty()) null else forName(q)?.name
        return CardCatalog.banks(q) + additional.filter { it == matching || it.contains(q, ignoreCase = true) }
    }
}
