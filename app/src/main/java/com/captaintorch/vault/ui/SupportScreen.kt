package com.captaintorch.vault.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private const val PLAY_URL = "https://play.google.com/store/apps/details?id=in.captaintorch.vault"
private const val SITE_URL = "https://captaintorch.in"

/**
 * "Support TorchKeep": free ways to help (rate, share, visit the site). No payments of any kind,
 * so it stays within Google Play's payments policy. Every action hands off to another app;
 * TorchKeep itself still has no internet access.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportScreen(onBack: () -> Unit, onExternalLaunch: () -> Unit, onToast: (String) -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    fun launch(intent: Intent, fail: String) {
        onExternalLaunch()
        if (runCatching { ctx.startActivity(intent) }.isFailure) onToast(fail)
    }

    Scaffold(
        topBar = {
            VaultTopBar(
                title = { Text("Support TorchKeep") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(72.dp).background(cs.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Favorite, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Enjoying TorchKeep?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "TorchKeep is free, has no ads and never will. If it saves you time, these help it grow and cost you nothing.",
                        textAlign = TextAlign.Center, color = cs.onSurfaceVariant,
                    )
                }
            }
            item {
                SupportAction(Icons.Rounded.Star, "Rate on Google Play", "A quick rating helps other people find a safe card vault.") {
                    onExternalLaunch()
                    // Play Store app first, then the web listing in a browser
                    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=in.captaintorch.vault"))
                    if (runCatching { ctx.startActivity(market) }.isFailure &&
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PLAY_URL))) }.isFailure
                    ) onToast("Couldn't open Google Play")
                }
            }
            item {
                SupportAction(Icons.Rounded.Share, "Share with a friend", "Know someone who keeps card details in notes or photos? Send them TorchKeep.") {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "TorchKeep keeps credit and gift card details offline and encrypted on your phone: $PLAY_URL")
                    }
                    launch(Intent.createChooser(send, "Share TorchKeep"), "No app to share with")
                }
            }
            item {
                SupportAction(Icons.AutoMirrored.Rounded.OpenInNew, "Visit CaptainTorch", "Card reviews, reward calculators and MCC tips for Indian credit cards at captaintorch.in.") {
                    launch(Intent(Intent.ACTION_VIEW, Uri.parse(SITE_URL)), "No browser found")
                }
            }
        }
    }
}

@Composable
private fun SupportAction(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Panel(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(LocalVaultExtras.current.fill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(22.dp), tint = cs.onSurface)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
