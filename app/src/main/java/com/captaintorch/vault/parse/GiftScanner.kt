package com.captaintorch.vault.parse

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reads a gift card photo or screenshot: printed text plus any barcode or QR code, all on the phone
 * with ML Kit's bundled models. The result is plain text for [GiftCardParser], same as a pasted email.
 */
object GiftScanner {

    suspend fun scan(context: Context, uri: Uri): String {
        val image = InputImage.fromFilePath(context, uri)
        val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val codes = BarcodeScanning.getClient()
        try {
            val lines = await(text.process(image)).textBlocks.flatMap { b -> b.lines.map { it.text } }
            // A barcode that fails to read shouldn't lose the text that did
            val barcodes = runCatching { await(codes.process(image)).mapNotNull { it.rawValue?.trim() } }.getOrDefault(emptyList())
            return (barcodes.filter { it.isNotEmpty() && it.length <= 200 } + lines).joinToString("\n")
        } finally {
            text.close()
            codes.close()
        }
    }

    private suspend fun <T> await(task: Task<T>): T = suspendCancellableCoroutine { cont ->
        task.addOnSuccessListener { cont.resume(it) }.addOnFailureListener { cont.resumeWithException(it) }
    }
}
