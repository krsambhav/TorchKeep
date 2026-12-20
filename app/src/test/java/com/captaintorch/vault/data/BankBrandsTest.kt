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
        assertEquals("Citibank", BankBrands.forName("CITIBANK, N.A.")?.name)
        assertEquals("Chase", BankBrands.forName("JPMorgan Chase Bank, N.A.")?.name)
        assertEquals("Bank of America", BankBrands.forName("BANK OF AMERICA, NATIONAL ASSOCIATION")?.name)
        assertTrue("Chase" in BankBrands.banks("chase"))
        assertNull(BankBrands.forName("Not Chase"))
        assertNull(CardDesigns.forCard("Not Chase", ""))
        assertNull(BankBrands.forName(""))
    }
}
