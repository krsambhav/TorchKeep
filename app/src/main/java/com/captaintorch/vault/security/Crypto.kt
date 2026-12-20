package com.captaintorch.vault.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/*
 * Key hierarchy
 * -------------
 *  KEK  AES-256 in AndroidKeyStore (StrongBox when available). Never leaves secure hardware.
 *       Every single use needs a fresh fingerprint or screen-lock check (auth timeout 0,
 *       bound to a BiometricPrompt CryptoObject).
 *       v1 (ct_vault_kek_v1, wraps vault.key) also had setUnlockedDeviceRequired. Android only
 *       releases such a key after a *strong* phone unlock, so phones opened with face unlock or
 *       Smart Lock got UserNotAuthenticatedException. v2 (ct_vault_kek_v2, wraps vault2.key) drops
 *       that flag; the per-use check above already guards every use. Existing vaults move to v2
 *       after their next successful unlock (one extra prompt), then the v1 key and file are deleted.
 *  DEK  Random AES-256 data key. Stored on disk only wrapped (encrypted) by the KEK.
 *       Unwrapped into memory on unlock, zeroed on lock.
 *  Vault file = AES-256-GCM(DEK, JSON).
 *
 * Removing the phone's screen lock makes Android destroy the KEK, which makes the vault
 * unreadable. The passphrase-encrypted backup is the recovery path.
 */

private const val TRANSFORM = "AES/GCM/NoPadding"
private const val GCM_TAG_BITS = 128

class KeyMissingException : Exception("Vault key is missing from secure hardware")

/** DEK encrypted by the KEK, plus the IV the Keystore picked. */
class WrappedKey(val iv: ByteArray, val data: ByteArray) {
    fun encode(): ByteArray = byteArrayOf(iv.size.toByte()) + iv + data

    companion object {
        fun decode(b: ByteArray): WrappedKey {
            val n = b[0].toInt()
            require(n in 12..16 && b.size > 1 + n) { "bad key file" }
            return WrappedKey(b.copyOfRange(1, 1 + n), b.copyOfRange(1 + n, b.size))
        }
    }
}

enum class KekVersion(val alias: String, val unlockedDeviceRequired: Boolean) {
    V1("ct_vault_kek_v1", true),
    V2("ct_vault_kek_v2", false),
}

object KeyManager {
    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun createKey(v: KekVersion): SecretKey {
        fun spec(strongBox: Boolean) = KeyGenParameterSpec.Builder(
            v.alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(
                0, // 0 = authenticate for every single use
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
            // Adding a new fingerprint must not brick the vault (screen lock still guards it)
            .setInvalidatedByBiometricEnrollment(false)
            .setUnlockedDeviceRequired(v.unlockedDeviceRequired)
            .apply { if (strongBox) setIsStrongBoxBacked(true) }
            .build()

        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        return try {
            gen.init(spec(strongBox = true)); gen.generateKey()
        } catch (e: ProviderException) { // StrongBoxUnavailableException and friends
            gen.init(spec(strongBox = false)); gen.generateKey()
        }
    }

    /** True when the key lives in a dedicated secure chip (StrongBox), not just the TEE. */
    fun isStrongBox(): Boolean = runCatching {
        // Android 11 can't report the security level; treat it as TEE.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return false
        val ks = keyStore()
        val key = (ks.getKey(KekVersion.V2.alias, null) ?: ks.getKey(KekVersion.V1.alias, null)) as? SecretKey
            ?: return false
        val factory = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
        val info = factory.getKeySpec(key, android.security.keystore.KeyInfo::class.java)
            as android.security.keystore.KeyInfo
        info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
    }.getOrDefault(false)

    /**
     * Cipher to hand to BiometricPrompt. Encrypt mode on first run (no wrapped key yet:
     * the new DEK gets wrapped by a new v2 key), decrypt mode with [v]'s key afterwards. Throws
     * KeyPermanentlyInvalidatedException if the screen lock was removed.
     */
    fun unlockCipher(wrapped: WrappedKey?, v: KekVersion): Cipher {
        if (wrapped == null) return wrapCipher()
        val key = keyStore().getKey(v.alias, null) as? SecretKey ?: throw KeyMissingException()
        return Cipher.getInstance(TRANSFORM).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, wrapped.iv))
        }
    }

    /** Encrypt-mode cipher on a brand-new v2 key (any half-made v2 key from an interrupted move is replaced). */
    fun wrapCipher(): Cipher {
        runCatching { keyStore().deleteEntry(KekVersion.V2.alias) }
        val key = createKey(KekVersion.V2)
        return Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    fun deleteKey(v: KekVersion) {
        runCatching { keyStore().deleteEntry(v.alias) }
    }

    fun deleteKey() = KekVersion.entries.forEach(::deleteKey)
}

/** AES-256-GCM with a raw key held in memory. Layout: iv(12) | ciphertext+tag. */
object DataCipher {
    private val AAD = "ct-vault-v1".toByteArray()
    private val random = SecureRandom()

    fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray = AAD): ByteArray {
        val iv = ByteArray(12).also(random::nextBytes)
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        c.updateAAD(aad)
        return iv + c.doFinal(plain)
    }

    fun open(key: ByteArray, blob: ByteArray, aad: ByteArray = AAD): ByteArray {
        require(blob.size > 12 + 16) { "ciphertext too short" }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, blob, 0, 12))
        c.updateAAD(aad)
        return c.doFinal(blob, 12, blob.size - 12)
    }

    fun newKey(): ByteArray = ByteArray(32).also(random::nextBytes)
}

/** Holds the unwrapped DEK only while the vault is unlocked. */
object Session {
    @Volatile private var dek: ByteArray? = null

    val isOpen: Boolean get() = dek != null

    fun open(key: ByteArray) {
        close(); dek = key
    }

    fun key(): ByteArray = dek ?: throw IllegalStateException("Vault is locked")

    fun close() {
        dek?.fill(0); dek = null
    }
}

/**
 * Portable backup: MAGIC | salt(16) | DataCipher blob, key = PBKDF2-HMAC-SHA256(passphrase).
 * Independent of this phone's Keystore, so it can be restored on a new phone.
 */
object BackupCrypto {
    private val MAGIC = "CTVAULT1".toByteArray()
    /** Iterations for new backups. Backups made by older versions used [LEGACY_ITERATIONS] and still decrypt. */
    private const val ITERATIONS = 600_000
    private const val LEGACY_ITERATIONS = 310_000
    /** Minimum passphrase length for a *new* backup. Imports accept any length (older backups may be shorter). */
    const val MIN_PASSPHRASE = 12
    /** Refuse to load a "backup" bigger than this, so a bogus file can't exhaust memory. */
    const val MAX_BACKUP_BYTES = 10 * 1024 * 1024

    class WrongPassphraseException : Exception("Wrong passphrase or damaged backup")
    class NotABackupException : Exception("This file is not a TorchKeep backup")
    class BackupTooLargeException : Exception("This file is too large to be a TorchKeep backup")

    fun encrypt(passphrase: CharArray, plain: ByteArray): ByteArray {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val key = derive(passphrase, salt, ITERATIONS)
        try {
            return MAGIC + salt + DataCipher.seal(key, plain)
        } finally {
            key.fill(0)
        }
    }

    fun decrypt(passphrase: CharArray, blob: ByteArray): ByteArray {
        if (blob.size < MAGIC.size + 16 + 29 || !blob.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            throw NotABackupException()
        }
        val salt = blob.copyOfRange(MAGIC.size, MAGIC.size + 16)
        val ciphertext = blob.copyOfRange(MAGIC.size + 16, blob.size)
        // Try the current iteration count, then the legacy one, so backups made by older
        // versions (310k rounds) keep importing after this was raised to 600k.
        for (iterations in intArrayOf(ITERATIONS, LEGACY_ITERATIONS)) {
            val key = derive(passphrase, salt, iterations)
            try {
                return DataCipher.open(key, ciphertext)
            } catch (e: javax.crypto.AEADBadTagException) {
                // Wrong key for this iteration count; try the next one.
            } finally {
                key.fill(0)
            }
        }
        throw WrongPassphraseException()
    }

    private fun derive(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
