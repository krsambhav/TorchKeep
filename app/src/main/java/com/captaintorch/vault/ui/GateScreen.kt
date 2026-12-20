package com.captaintorch.vault.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.captaintorch.vault.R
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

sealed interface Gate {
    data object Locked : Gate
    data object Unlocked : Gate
    data object NoScreenLock : Gate
    data class Broken(val reason: String) : Gate
    /** Keystore still treats the phone as locked (it was unlocked by face unlock or Smart Lock). Cards are fine. */
    data object KeyNotReleased : Gate
}

@Composable
fun GateScreen(gate: Gate, onUnlock: () -> Unit, onEraseVault: () -> Unit) {
    val ctx = LocalContext.current
    ModalBackdrop { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (gate) {
                Gate.Locked -> {
                    LaunchedEffect(Unit) { onUnlock() }
                    Image(
                        painterResource(R.drawable.ic_launcher_foreground), contentDescription = "TorchKeep logo",
                        modifier = Modifier.size(120.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF2E4A7A)),
                    )
                    Spacer(Modifier.height(20.dp))
                    Text("TorchKeep is locked", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Cards are encrypted with a key in your phone's secure hardware. It opens only with your fingerprint or screen lock.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(28.dp))
                    PrimaryButton(onClick = onUnlock, modifier = Modifier.widthIn(min = 180.dp)) {
                        Icon(Icons.Rounded.Fingerprint, null); Text("  Unlock")
                    }
                }

                Gate.NoScreenLock -> {
                    Icon(Icons.Rounded.Lock, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.height(16.dp))
                    Text("Set a screen lock first", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "TorchKeep only works on a phone with a PIN, pattern or password. Your cards are tied to it, so nobody holding your unlocked-looking phone can open them.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(28.dp))
                    PrimaryButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Open security settings") }
                }

                is Gate.Broken -> BrokenContent(gate.reason, onUnlock, onEraseVault)

                Gate.KeyNotReleased -> {
                    Icon(Icons.Rounded.Lock, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.height(16.dp))
                    Text("Unlock your phone with fingerprint or PIN", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Your cards are safe. Android keeps the vault key locked when the phone was opened with face unlock or Smart Lock (trusted place or device).",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Lock your phone, unlock it with your fingerprint, PIN, pattern or password, and TorchKeep opens again.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(28.dp))
                    PrimaryButton(onClick = onUnlock, modifier = Modifier.widthIn(min = 220.dp)) {
                        Icon(Icons.Rounded.Fingerprint, null); Text("  Try again")
                    }
                }

                Gate.Unlocked -> Unit
            }
        }
    } }
}

@Composable
private fun BrokenContent(reason: String, onRetry: () -> Unit, onEraseVault: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    var eraseText by remember(confirm) { mutableStateOf("") }
    Icon(Icons.Rounded.GppBad, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.error)
    Spacer(Modifier.height(16.dp))
    Text("Vault can't be opened", style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(8.dp))
    Text(reason, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    Text(
        "If you have an encrypted backup file, erase the vault, set it up again, then use Import backup.",
        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(28.dp))
    // A one-off error (e.g. the phone was still locking/unlocking) must never leave Erase as the only way out.
    PrimaryButton(onClick = onRetry, modifier = Modifier.widthIn(min = 220.dp)) {
        Icon(Icons.Rounded.Fingerprint, null); Text("  Try again")
    }
    Spacer(Modifier.height(12.dp))
    PrimaryButton(onClick = { confirm = true }, modifier = Modifier.widthIn(min = 220.dp), danger = true) { Text("Erase vault and start fresh") }
    Spacer(Modifier.height(8.dp))
    // Before erasing, the failure can be sent to support (error types and code locations only)
    val ctx = LocalContext.current
    TextButton(onClick = { openBugReport(ctx, debugLogReport(ctx)) }) { Text("Email debug log to support") }

    VaultDialog(
        confirm, { confirm = false }, "Erase everything?",
        buttons = {
            TextButton(onClick = { confirm = false }) { Text("Cancel") }
            PrimaryButton(onClick = { confirm = false; onEraseVault() }, enabled = eraseText.trim() == "ERASE", danger = true) { Text("Erase") }
        },
    ) {
        Text("All saved cards on this phone are deleted for good. Type ERASE to confirm.")
        Spacer(Modifier.height(12.dp))
        VaultField(eraseText, { eraseText = it }, Modifier.fillMaxWidth(), singleLine = true)
    }
}
