package com.captaintorch.vault.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class BackupCryptoTest {

    private val pass = "correct horse battery staple".toCharArray()
    private val plain = """{"version":1,"creditCards":[],"giftCards":[]}""".toByteArray()

    @Test fun roundTripsCurrentIterations() {
        val blob = BackupCrypto.encrypt(pass, plain)
        assertArrayEquals(plain, BackupCrypto.decrypt(pass, blob))
    }

    @Test fun wrongPassphraseThrows() {
        val blob = BackupCrypto.encrypt(pass, plain)
        assertThrows(BackupCrypto.WrongPassphraseException::class.java) {
            BackupCrypto.decrypt("wrong passphrase".toCharArray(), blob)
        }
    }

    @Test fun rejectsNonBackup() {
        assertThrows(BackupCrypto.NotABackupException::class.java) {
            BackupCrypto.decrypt(pass, ByteArray(60))
        }
    }

    /** A backup written by an older build used 310k PBKDF2 rounds and must still import. */
    @Test fun decryptsLegacy310kBackup() {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pass, salt, 310_000, 256)).encoded
        try {
            val blob = "CTVAULT1".toByteArray() + salt + DataCipher.seal(key, plain)
            assertArrayEquals(plain, BackupCrypto.decrypt(pass, blob))
        } finally {
            key.fill(0)
        }
    }
}
