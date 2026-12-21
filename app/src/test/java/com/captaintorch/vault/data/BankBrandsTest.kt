package com.captaintorch.vault.data

import org.junit.Assert.*
import org.junit.Test

class BankBrandsTest {
    @Test fun allListedBanksHaveArtworkAndColors() {
        val banks = BankBrands.banks("").filterNot { it == "Other" }
        assertEquals(banks.size, banks.distinct().size)
        for (bank in banks) {
            assertNotNull(bank, BankBrands.forName(bank))
            val design = requireNotNull(CardDesigns.forCard(bank, "")) { bank }
            if (BankBrands.forName(bank)?.color != null) {
                for (color in listOfNotNull(design.c1, design.c2, design.accent)) {
                    assertTrue(bank, 1.05 / (CardDesign.luminance(color) + 0.05) >= 4.5)
                }
            }
        }
    }

    @Test fun issuerAliasesAndFallback() {
        assertEquals("HDFC Bank", BankBrands.forName("HDFC BANK, LTD.")?.name)
        assertEquals("J&K Bank", BankBrands.forName("Jammu & Kashmir Bank")?.name)
        assertEquals("Saraswat Bank", BankBrands.forName("SARASWAT BANK")?.name)
        assertTrue("UCO Bank" in BankBrands.banks("uco"))
        assertNull(BankBrands.forName("Not a bank"))
        assertNull(CardDesigns.forCard("Not a bank", ""))
        assertNull(BankBrands.forName(""))
    }

    @Test fun everyBankInTheBinTableHasALogo() {
        val names = java.io.File("src/main/assets/bins_in.txt").readLines()
            .filterNot { it.startsWith("#") || it.isBlank() }.map { it.split('|')[1] }.distinct()
        for (n in names) assertNotNull(n, BankBrands.forName(n))
    }
}
