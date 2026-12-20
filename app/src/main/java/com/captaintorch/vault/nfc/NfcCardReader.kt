package com.captaintorch.vault.nfc

import android.app.Activity
import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.IOException

/** Wraps Android reader mode: while active, a tapped card is read with [EmvReader]. */
object NfcCardReader {

    enum class Availability { READY, OFF, MISSING }

    fun availability(context: Context): Availability {
        val adapter = NfcAdapter.getDefaultAdapter(context) ?: return Availability.MISSING
        return if (adapter.isEnabled) Availability.READY else Availability.OFF
    }

    /** [onDetected] runs as soon as a card is in range, before it has been read; both callbacks run on the main thread. */
    fun start(activity: Activity, onDetected: () -> Unit = {}, onResult: (Result<NfcCard>) -> Unit) {
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        if (adapter == null || !adapter.isEnabled) {
            onResult(Result.failure(EmvException("NFC is turned off")))
            return
        }
        val main = Handler(Looper.getMainLooper())
        adapter.enableReaderMode(
            activity,
            { tag ->
                main.post(onDetected)
                val result = runCatching { readCard(tag) }.recoverCatching { e ->
                    throw when (e) {
                        is EmvException -> e
                        // SecurityException: Android 13+ when the card was lost and found again mid-read
                        is IOException, is SecurityException ->
                            EmvException("Lost contact with the card. Lift it, then hold it flat against the phone again.")
                        else -> EmvException("This card couldn't be read. Use Scan photo or type the details.")
                    }
                }
                main.post { onResult(result) }
            },
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
            // The default check (every 125 ms) can interrupt slower cards on some phones
            Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, PRESENCE_CHECK_MS) },
        )
    }

    private fun readCard(tag: Tag): NfcCard = retryOnDrop(READ_ATTEMPTS, { SystemClock.sleep(RETRY_PAUSE_MS) }) {
        val iso = IsoDep.get(tag) ?: throw EmvException("This card doesn't support contactless reading.")
        iso.use {
            it.connect()
            it.timeout = 5_000
            EmvReader(transceive = { apdu -> it.transceive(apdu) }).read()
        }
    }

    fun stop(activity: Activity) {
        runCatching { NfcAdapter.getDefaultAdapter(activity)?.disableReaderMode(activity) }
    }

    private const val PRESENCE_CHECK_MS = 500
    private const val READ_ATTEMPTS = 3
    private const val RETRY_PAUSE_MS = 100L
}
