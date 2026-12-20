package com.captaintorch.vault.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.io.IOException

class BankSuggestionsTest {
    private val index = IssuerIndex()

    @Test fun acceptsOnlySixAsciiDigits() {
        for (input in listOf("", "12345", "12345x", "１２３４５６", "1234567", "1234567890123456")) {
            assertNull(index.lookup(input) { error("Invalid input must not reach assets") })
        }
    }

    @Test fun exactLookupReusesOneFileAndMatchesTheCardCatalog() {
        val name = index.lookup("360765") { File("src/main/assets", it).readText() }
        assertEquals("HDFC Bank", name)
        assertEquals(name, CardCatalog.issuerFor(name!!)?.name)
        assertNull(index.lookup("360764") { error("Unexpected read") })
    }

    @Test fun sameBankOnlySuggestsForItsIndianPrefixes() {
        assertEquals("HSBC", index.lookup("407860") { File("src/main/assets", it).readText() })
        for (foreign in listOf("403803", "424242", "379999")) {
            assertNull(index.lookup(foreign) { error("Unexpected read") })
        }
    }

    @Test fun missingOrBrokenFileAllowsRetry() {
        assertNull(index.lookup("360765") { throw IOException() })
        assertNull(index.lookup("360765") { "{}" })
        assertEquals("HDFC Bank", index.lookup("360765") { File("src/main/assets", it).readText() })
    }
}
