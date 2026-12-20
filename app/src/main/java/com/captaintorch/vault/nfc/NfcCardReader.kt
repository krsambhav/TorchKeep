package com.captaintorch.vault.nfc

import android.app.Activity
import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Wraps Android reader mode: while active, a tapped card is read with [EmvReader]. */
object NfcCardReader {

    enum class Availability { READY, OFF, MISSING }

    fun availability(context: Context): Availability {
        val adapter = NfcAdapter.getDefaultAdapter(context) ?: return Availability.MISSING
        return if (adapter.isEnabled) Availability.READY else Availability.OFF
    }

    fun start(activity: Activity, onResult: (Result<NfcCard>) -> Unit) {
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        if (adapter == null || !adapter.isEnabled) {
            onResult(Result.failure(EmvException("NFC is turned off")))
            return
        }
        val main = Handler(Looper.getMainLooper())
        // A longer presence-check interval: some NFC controllers drop an ISO-DEP card when the
        // presence check lands between the many EMV commands (seen as "tag lost" mid-read).
        val options = Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 1_000) }
        adapter.enableReaderMode(
            activity,
            { tag ->
                val techs = tag.techList.joinToString(",") { it.substringAfterLast('.') }
                var reader: EmvReader? = null
                val result = runCatching {
                    val iso = IsoDep.get(tag)
                        ?: throw EmvException("This card doesn't support contactless reading.", "tech $techs")
                    iso.use {
                        it.connect()
                        it.timeout = 5_000
                        EmvReader(transceive = { apdu -> it.transceive(apdu) }).also { r -> reader = r }.read()
                    }
                }.recoverCatching { e ->
                    if (e is EmvException) throw EmvException(e.message.orEmpty(), "tech $techs · ${e.detail.orEmpty()}")
                    val steps = reader?.trace?.joinToString(" · ").orEmpty()
                    throw EmvException(
                        "The card moved away too quickly. Hold it still and try again.",
                        "tech $techs · ${e.javaClass.simpleName}" + (if (steps.isNotEmpty()) " after $steps" else ""),
                    )
                }
                main.post { onResult(result) }
            },
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
            options,
        )
    }

    fun stop(activity: Activity) {
        runCatching { NfcAdapter.getDefaultAdapter(activity)?.disableReaderMode(activity) }
    }
}
