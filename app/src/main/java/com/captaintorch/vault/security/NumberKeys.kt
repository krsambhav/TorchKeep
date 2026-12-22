package com.captaintorch.vault.security

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Salted SHA-256 of card numbers and gift codes, for "already saved" checks in forms. A form can stay
 * alive (invisible) under the lock screen, so it keeps these instead of the other cards themselves.
 * The salt is random per app run and never stored.
 */
object NumberKeys {
    private val salt = ByteArray(16).also(SecureRandom()::nextBytes)

    fun of(value: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        return md.digest(value.trim().uppercase().toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun setOf(values: Iterable<String>): Set<String> = values.mapTo(HashSet(), ::of)
}
