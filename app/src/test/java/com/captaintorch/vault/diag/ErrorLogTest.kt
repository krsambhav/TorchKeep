package com.captaintorch.vault.diag

import com.captaintorch.vault.nfc.EmvException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorLogTest {
    @Test fun neverKeepsExceptionMessages() {
        val e = IllegalStateException("wrap", NumberFormatException("For input string: \"4111111111111111\""))
        val text = ErrorLog.describe(e)
        assertFalse(text.contains("4111"))
        assertFalse(text.contains("wrap"))
        assertTrue(text.startsWith("java.lang.IllegalStateException"))
        assertTrue(text.contains("Caused by java.lang.NumberFormatException"))
        assertTrue(text.contains("\n  at "))
    }

    @Test fun keepsCardFreeNfcSteps() {
        val text = ErrorLog.describe(EmvException("Couldn't read", "tech IsoDep,NfcA · PPSE 9000 · GPO 6985"))
        assertTrue(text.contains("card steps: tech IsoDep,NfcA · PPSE 9000 · GPO 6985"))
        assertFalse(text.contains("Couldn't read"))
    }

    @Test fun roundTripsAndEscapes() {
        val list = listOf(
            ErrorLog.Entry(1000L, "Unlock: decrypt\tvault", "a.B\n  at x.y(Z.kt:1)\\path"),
            ErrorLog.Entry(2000L, "No text", ""),
        )
        val back = ErrorLog.decode(list.joinToString("") { ErrorLog.encode(it) })
        assertEquals(2, back.size)
        assertEquals("Unlock: decrypt vault", back[0].where)
        assertEquals("a.B\n  at x.y(Z.kt:1)\\path", back[0].text)
        assertEquals(ErrorLog.Entry(2000L, "No text", ""), back[1])
    }

    @Test fun dropsEntriesOlderThan24Hours() {
        val now = 10L * ErrorLog.KEEP_MS
        val list = listOf(
            ErrorLog.Entry(now - ErrorLog.KEEP_MS - 1, "old", ""),
            ErrorLog.Entry(now - 1000, "recent", ""),
        )
        assertEquals(listOf("recent"), ErrorLog.prune(list, now).map { it.where })
    }
}
