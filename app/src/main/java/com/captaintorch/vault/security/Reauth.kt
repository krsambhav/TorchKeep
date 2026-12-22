package com.captaintorch.vault.security

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.captaintorch.vault.data.VaultRepository
import com.captaintorch.vault.diag.ErrorLog
import java.security.MessageDigest

/**
 * A fresh fingerprint or screen-lock check before actions that take card data out of the vault
 * (backup export, sharing a card). The vault being open isn't enough: someone holding the phone
 * before auto-lock kicks in must not be able to export everything to a passphrase of their choosing.
 *
 * The check is bound to the vault's hardware key (MASVS-AUTH-2): the prompt has to release the KEK,
 * which must then unwrap the same data key the open vault uses. A faked "success" callback (a hooked
 * app on a rooted phone) has no cipher that can do that, so the action doesn't run.
 */
fun interface Reauth {
    fun confirm(title: String, onOk: () -> Unit)
}

/** [onExternalLaunch] keeps "lock immediately" from firing while the PIN or pattern screen is open. */
@Composable
fun rememberReauth(onExternalLaunch: () -> Unit): Reauth {
    val ctx = LocalContext.current
    return remember(ctx) {
        Reauth { title, onOk ->
            val activity = ctx.findFragmentActivity() ?: return@Reauth
            if (!Session.isOpen) return@Reauth
            val (wrapped, version) = runCatching { VaultRepository(activity).readWrappedKey() }.getOrNull() ?: return@Reauth
            val cipher = try {
                KeyManager.unlockCipher(wrapped, version)
            } catch (e: Exception) {
                ErrorLog.record(activity, "Confirm identity: prepare key", e); return@Reauth
            }
            val prompt = BiometricPrompt(
                activity, ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        val c = result.cryptoObject?.cipher ?: return
                        if (c !== cipher || !Session.isOpen) return
                        val dek = runCatching { c.doFinal(wrapped.data) }.getOrNull() ?: return
                        val same = MessageDigest.isEqual(dek, Session.key())
                        dek.fill(0)
                        if (same) onOk()
                    }
                },
            )
            onExternalLaunch()
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle("Confirm it's you")
                    .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
                    .build(),
                BiometricPrompt.CryptoObject(cipher),
            )
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
