package com.captaintorch.vault.data

import android.content.Context
import androidx.core.util.AtomicFile
import com.captaintorch.vault.pay.PaySession
import com.captaintorch.vault.reminder.Reminders
import com.captaintorch.vault.security.DataCipher
import com.captaintorch.vault.security.KekVersion
import com.captaintorch.vault.security.KeyManager
import com.captaintorch.vault.security.Session
import com.captaintorch.vault.security.WrappedKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException

/**
 * Files in app-private storage (never backed up):
 *   vault2.key DEK wrapped by the v2 hardware KEK (current)
 *   vault.key  DEK wrapped by the v1 KEK (older installs; deleted once moved to v2)
 *   vault.bin  AES-GCM(DEK, JSON of all cards)
 * Decrypted data exists only in memory while unlocked.
 */
class VaultRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dataFile = AtomicFile(File(context.filesDir, "vault.bin"))
    private val keyFile = AtomicFile(File(context.filesDir, "vault.key"))
    private val keyFileV2 = AtomicFile(File(context.filesDir, "vault2.key"))

    /** Card photos were a short-lived feature (removed); delete any left on the phone. */
    private val oldArtDir = File(context.filesDir, "art")

    private val _data = MutableStateFlow(VaultData())
    val data: StateFlow<VaultData> = _data

    fun hasData(): Boolean = dataFile.baseFile.exists()

    /** The wrapped DEK and which KEK wrapped it; v2 wins when both exist (a move to v2 was interrupted after saving). */
    fun readWrappedKey(): Pair<WrappedKey, KekVersion>? = when {
        keyFileV2.baseFile.exists() -> WrappedKey.decode(keyFileV2.readFully()) to KekVersion.V2
        keyFile.baseFile.exists() -> WrappedKey.decode(keyFile.readFully()) to KekVersion.V1
        else -> null
    }

    /** New wrapped keys are always v2. Saving it retires the v1 file and key. */
    fun saveWrappedKey(w: WrappedKey) {
        write(keyFileV2, w.encode())
        if (keyFile.baseFile.exists()) keyFile.delete()
        KeyManager.deleteKey(KekVersion.V1)
    }

    /** Call after Session.open. */
    fun load() {
        _data.value = if (hasData()) {
            VaultJson.decode(String(DataCipher.open(Session.key(), dataFile.readFully()), Charsets.UTF_8))
        } else VaultData()
        if (oldArtDir.exists()) oldArtDir.deleteRecursively()
        Reminders.sync(appContext, _data.value)
    }

    fun clearMemory() {
        _data.value = VaultData()
    }

    @Synchronized
    fun update(transform: (VaultData) -> VaultData) {
        val next = transform(_data.value)
        write(dataFile, DataCipher.seal(Session.key(), VaultJson.encode(next).toByteArray(Charsets.UTF_8)))
        _data.value = next
        Reminders.sync(appContext, next)
    }

    fun upsertCredit(card: CreditCard) = update { v ->
        val exists = v.creditCards.any { it.id == card.id }
        v.copy(creditCards = if (exists) v.creditCards.map { if (it.id == card.id) card else it } else v.creditCards + card)
    }

    fun deleteCredit(id: String) = update { v -> v.copy(creditCards = v.creditCards.filterNot { it.id == id }) }

    /** Saves the user's own card order ("My order"): [ids] first, in that order, then any card not listed. */
    fun reorderCredit(ids: List<String>) = update { v ->
        val byId = v.creditCards.associateBy { it.id }
        val listed = ids.mapNotNull(byId::get)
        v.copy(creditCards = listed + v.creditCards.filterNot { c -> listed.any { it.id == c.id } })
    }

    fun upsertGift(card: GiftCard) = update { v ->
        val exists = v.giftCards.any { it.id == card.id }
        v.copy(giftCards = if (exists) v.giftCards.map { if (it.id == card.id) card else it } else v.giftCards + card)
    }

    fun addGifts(cards: List<GiftCard>) = update { v -> v.copy(giftCards = v.giftCards + cards) }

    fun deleteGift(id: String) = update { v -> v.copy(giftCards = v.giftCards.filterNot { it.id == id }) }

    /** Replaces several gift cards at once (by id), e.g. after spending across them. */
    fun upsertGifts(cards: List<GiftCard>) = update { v ->
        val byId = cards.associateBy { it.id }
        v.copy(giftCards = v.giftCards.map { byId[it.id] ?: it })
    }

    fun deleteGifts(ids: Set<String>) = update { v -> v.copy(giftCards = v.giftCards.filterNot { it.id in ids }) }

    /** Re-reads the gift reminder defaults after they change in settings. */
    fun resyncReminders() = Reminders.sync(appContext, _data.value)

    /** Throws when the vault is locked: its cards are out of memory then, and the backup would be empty. */
    fun plainJsonForBackup(): ByteArray {
        check(Session.isOpen) { "Vault is locked" }
        return VaultJson.encode(_data.value).toByteArray(Charsets.UTF_8)
    }

    /** Irreversible: deletes the encrypted files and the hardware key. */
    fun wipeAll() {
        PaySession.end(appContext)
        oldArtDir.deleteRecursively()
        Reminders.clear(appContext)
        dataFile.delete()
        keyFile.delete()
        keyFileV2.delete()
        KeyManager.deleteKey()
        _data.value = VaultData()
        // Nothing of the old vault left behind: debug log, a card photo from an unfinished scan, a pending clipboard copy
        com.captaintorch.vault.diag.ErrorLog.clear(appContext)
        runCatching { File(appContext.cacheDir, "scans").deleteRecursively() }
        com.captaintorch.vault.ui.SecureClipboard.clear(appContext)
    }

    private fun write(f: AtomicFile, bytes: ByteArray) {
        val out = f.startWrite()
        try {
            out.write(bytes)
            f.finishWrite(out)
        } catch (e: IOException) {
            f.failWrite(out)
            throw e
        }
    }
}
