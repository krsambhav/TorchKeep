package com.captaintorch.vault.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BinTableTest {
    @Test fun parsesLinesAndSkipsJunk() {
        val t = BinTable.parse("# comment\n123456|HDFC Bank|Visa Signature\n123456|Axis Bank|\n12345|Bad|\nabcdef|Bad|\n654321|SBI Card|\n\n")
        assertEquals(2, t.size)
        assertEquals(BinTable.Hit("HDFC Bank", "Visa Signature"), t["123456"]) // first entry wins
        assertEquals(BinTable.Hit("SBI Card", ""), t["654321"])
        assertNull(t["12345"])
    }

    @Test fun shippedTableUsesCatalogBankNames() {
        val f = listOf("src/main/assets/bins_in.txt", "app/src/main/assets/bins_in.txt").map(::File).first { it.exists() }
        val t = BinTable.parse(f.readText())
        assertTrue(t.size > 1000)
        val extra = setOf("J&K Bank", "Dhanlaxmi Bank", "DCB Bank", "Tamilnad Mercantile Bank", "Saraswat Bank")
        t.values.map { it.bank }.distinct().forEach { b ->
            assertTrue("unknown bank $b", b in extra || CardCatalog.issuerFor(b)?.name == b)
        }
    }
}
