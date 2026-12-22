package com.captaintorch.vault

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.captaintorch.vault.diag.ErrorLog
import com.captaintorch.vault.data.VaultRepository
import com.captaintorch.vault.security.AutoLock
import com.captaintorch.vault.security.DataCipher
import com.captaintorch.vault.security.KeyManager
import com.captaintorch.vault.security.KeyMissingException
import com.captaintorch.vault.security.Session
import com.captaintorch.vault.security.KekVersion
import com.captaintorch.vault.security.WrappedKey
import com.captaintorch.vault.ui.Gate
import com.captaintorch.vault.ui.GateScreen
import com.captaintorch.vault.ui.UiPrefs
import com.captaintorch.vault.ui.Appearance
import com.captaintorch.vault.ui.LocalThemeRipple
import com.captaintorch.vault.ui.Motion
import com.captaintorch.vault.ui.ThemeRipple
import com.captaintorch.vault.ui.ThemeRippleHost
import com.captaintorch.vault.ui.VaultApp
import com.captaintorch.vault.ui.VaultTheme
import javax.crypto.Cipher

class MainActivity : FragmentActivity() {

    private lateinit var repo: VaultRepository
    private lateinit var keyguard: KeyguardManager

    private var gate by mutableStateOf<Gate>(Gate.Locked)
    private var sharedText by mutableStateOf<String?>(null)
    private var autoLock by mutableStateOf(AutoLock.IMMEDIATELY)
    private lateinit var appearance: Appearance
    private val ripple = ThemeRipple()
    /** What the gate shows while it fades away after unlocking. */
    private var lastGate: Gate = Gate.Locked

    private var pendingWrapped: WrappedKey? = null
    private var pendingCipher: Cipher? = null
    private var pendingVersion: KekVersion = KekVersion.V2
    /** Encrypt cipher on the new v2 key, waiting for the one-time "move to the new key" prompt. */
    private var pendingMoveCipher: Cipher? = null
    private var started = false
    private var externalPending = false
    private var stoppedAt: Long? = null
    /** Unlock was asked for while the phone itself was still locked: run it once the phone is unlocked. */
    private var unlockWhenReady = false

    private val handler = Handler(Looper.getMainLooper())
    private val scheduledLock = Runnable { lock() }

    /**
     * The app's screens stay alive under the lock screen, so leaving TorchKeep (to copy a CVV from the
     * bank app, say) doesn't throw away a half-filled form. Held in memory only, never written to disk,
     * and dropped after DRAFT_KEEP_MS locked, on "Lock now", or when the vault is erased. A CVV typed into
     * the form is cleared as soon as the vault locks, and forms keep only salted hashes of other cards'
     * numbers for the duplicate check, not the cards.
     */
    private var appAlive by mutableStateOf(false)
    private val dropDraft = Runnable { appAlive = false }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Android may deliver only the wake event after caching the background app.
            if (intent.action == Intent.ACTION_SCREEN_OFF ||
                (intent.action == Intent.ACTION_SCREEN_ON && gate == Gate.Unlocked)) lock()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, no screen recording, blank thumbnail in Recents
        if (!BuildConfig.ALLOW_SCREENSHOTS) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge()

        repo = VaultRepository(applicationContext)
        // Re-arm reminders every launch: some phones drop app alarms after a swipe-away or force stop.
        runCatching { com.captaintorch.vault.reminder.Reminders.schedule(applicationContext) }
        com.captaintorch.vault.ui.SecureClipboard.clearIfOverdue(applicationContext)
        // A card photo left behind by a scan that was cut short (app closed mid-scan)
        runCatching { java.io.File(cacheDir, "scans").deleteRecursively() }
        keyguard = getSystemService(KeyguardManager::class.java)
        sharedText = sharedTextFrom(intent)
        gate = if (keyguard.isDeviceSecure) Gate.Locked else Gate.NoScreenLock

        appearance = Appearance(this)
        autoLock = UiPrefs.autoLock(this)
        val screenEvents = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        ContextCompat.registerReceiver(this, screenReceiver, screenEvents, ContextCompat.RECEIVER_NOT_EXPORTED)

        setContent {
            VaultTheme(appearance) {
                CompositionLocalProvider(LocalThemeRipple provides ripple) {
                    ThemeRippleHost(ripple) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            val g = gate
                            if (g != Gate.Unlocked) lastGate = g
                            // Locking removes the vault from the screen in the same frame; only the gate is animated.
                            val active = g == Gate.Unlocked
                            if (appAlive) Box(
                                if (active) Modifier.fillMaxSize()
                                else Modifier.fillMaxSize().alpha(0f).clearAndSetSemantics {},
                            ) { CompositionLocalProvider(com.captaintorch.vault.ui.LocalVaultActive provides active) {
                                VaultApp(
                                    repo = repo,
                                    sharedText = sharedText,
                                    onSharedConsumed = { sharedText = null },
                                    onLock = {
                                        com.captaintorch.vault.pay.PaySession.end(this@MainActivity)
                                        lock(keepDraft = false)
                                    },
                                    onExternalLaunch = { externalPending = true },
                                    autoLock = autoLock,
                                    onAutoLockChange = {
                                        autoLock = it
                                        UiPrefs.setAutoLock(this@MainActivity, it)
                                        restartIdleTimer()
                                    },
                                    strongBox = KeyManager.isStrongBox(),
                                    active = active,
                                )
                            } }
                            AnimatedVisibility(
                                g != Gate.Unlocked,
                                enter = fadeIn(Motion.std(160)),
                                exit = fadeOut(Motion.std(220)) + scaleOut(Motion.std(220), targetScale = 1.04f),
                            ) {
                                GateScreen(
                                    gate = lastGate,
                                    onUnlock = ::startUnlock,
                                    onEraseVault = {
                                        appAlive = false
                                        repo.wipeAll()
                                        gate = if (keyguard.isDeviceSecure) Gate.Locked else Gate.NoScreenLock
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        // Ignore taps when another app draws over us (tapjacking)
        window.decorView.filterTouchesWhenObscured = true
        // Android 14+: only real assistive tools (TalkBack, Switch Access) may read the screen;
        // apps that merely hold accessibility access see nothing of the vault.
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            window.decorView.setAccessibilityDataSensitive(android.view.View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        sharedTextFrom(intent)?.let { sharedText = it }
    }

    override fun onStart() {
        super.onStart()
        started = true
        if (gate == Gate.NoScreenLock && keyguard.isDeviceSecure) gate = Gate.Locked
        // Coming back after a fresh (hopefully strong) unlock: try the key again
        if (gate == Gate.KeyNotReleased) gate = Gate.Locked
        if (gate == Gate.Unlocked) {
            val expired = stoppedAt?.let { autoLock.isExpired(SystemClock.elapsedRealtime() - it, externalPending) } == true
            if (expired || keyguard.isDeviceLocked || !getSystemService(PowerManager::class.java).isInteractive) lock()
            else restartIdleTimer()
        }
        stoppedAt = null
        externalPending = false
    }

    override fun onStop() {
        started = false
        handler.removeCallbacks(scheduledLock)
        super.onStop()
        if (gate != Gate.Unlocked) return
        stoppedAt = SystemClock.elapsedRealtime()
        val delay = autoLock.delayMs(externalPending) ?: return
        if (delay == 0L) lock() else handler.postDelayed(scheduledLock, delay)
    }

    override fun onResume() {
        super.onResume()
        externalPending = false
        if (gate == Gate.Unlocked && keyguard.isDeviceLocked) lock()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (gate == Gate.Unlocked) restartIdleTimer()
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        handler.removeCallbacks(dropDraft)
        lock(keepDraft = false)
        super.onDestroy()
    }

    private fun restartIdleTimer() {
        handler.removeCallbacks(scheduledLock)
        if (started && autoLock == AutoLock.IMMEDIATELY) handler.postDelayed(scheduledLock, IDLE_LOCK_MS)
    }

    private fun lock(keepDraft: Boolean = true) {
        handler.removeCallbacks(scheduledLock)
        externalPending = false
        stoppedAt = null
        pendingCipher = null
        pendingMoveCipher = null
        pendingWrapped = null
        unlockWhenReady = false
        Session.close()
        repo.clearMemory()
        ripple.clear()
        if (gate == Gate.Unlocked) {
            gate = Gate.Locked
            handler.removeCallbacks(dropDraft)
            if (keepDraft) handler.postDelayed(dropDraft, DRAFT_KEEP_MS) else {
                appAlive = false
                runCatching { java.io.File(cacheDir, "scans").deleteRecursively() }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && unlockWhenReady && (gate == Gate.Locked || gate == Gate.KeyNotReleased) && !keyguard.isDeviceLocked) {
            unlockWhenReady = false
            startUnlock()
        }
    }

    private fun startUnlock() {
        if (!started || !getSystemService(PowerManager::class.java).isInteractive) return
        if (!keyguard.isDeviceSecure) { gate = Gate.NoScreenLock; return }
        // Unlock only once the phone itself is unlocked (older v1 keys refuse to work before that). Waking the
        // screen can show this activity a moment before the lock screen is gone: wait instead of failing.
        if (keyguard.isDeviceLocked) { unlockWhenReady = true; return }
        val stored = try {
            repo.readWrappedKey()
        } catch (e: Exception) {
            ErrorLog.record(this, "Unlock: read key file", e)
            gate = Gate.Broken("The vault key file on this phone is damaged."); return
        }
        val wrapped = stored?.first
        val version = stored?.second ?: KekVersion.V2
        if (wrapped == null && repo.hasData()) {
            ErrorLog.record(this, "Unlock: key file missing but vault has data")
            gate = Gate.Broken("The vault key file is missing, so the saved cards can't be decrypted."); return
        }
        val cipher = try {
            KeyManager.unlockCipher(wrapped, version)
        } catch (e: KeyPermanentlyInvalidatedException) {
            ErrorLog.record(this, "Unlock: hardware key invalidated", e)
            gate = Gate.Broken(
                "Your phone's screen lock was removed or reset, so Android destroyed the vault's hardware key. " +
                    "The saved cards can no longer be decrypted on this phone.",
            ); return
        } catch (e: KeyMissingException) {
            ErrorLog.record(this, "Unlock: hardware key missing", e)
            gate = Gate.Broken("The vault's hardware key is gone (app data was partly cleared)."); return
        } catch (e: UserNotAuthenticatedException) {
            // Older v1 key (setUnlockedDeviceRequired): the Keystore only releases it after a strong unlock (PIN,
            // pattern, password, fingerprint). Face unlock (weak) or Smart Lock leaves it locked even though
            // the keyguard is gone. The key is fine; ask for a strong unlock and retry on the next one.
            ErrorLog.record(this, "Unlock: key not released until a strong unlock ($version key)", e)
            unlockWhenReady = true
            gate = Gate.KeyNotReleased; return
        } catch (e: Exception) {
            ErrorLog.record(this, "Unlock: prepare key ($version key, phone ${if (keyguard.isDeviceLocked) "locked" else "unlocked"})", e)
            if (keyguard.isDeviceLocked) { unlockWhenReady = true; gate = Gate.Locked; return }
            gate = Gate.Broken("Couldn't prepare the secure key: ${e.javaClass.simpleName}"); return
        }
        pendingWrapped = wrapped
        pendingVersion = version
        pendingCipher = cipher
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock TorchKeep")
            .setSubtitle("Your cards stay encrypted on this phone")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        authenticate(info, cipher)
    }

    /**
     * A new prompt every time: all prompts in an activity share one callback slot, filled when a prompt is created.
     * A kept prompt would report to whichever was created last (e.g. the check before an export) and never unlock.
     */
    private fun authenticate(info: BiometricPrompt.PromptInfo, cipher: Cipher) {
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), authCallback)
            .authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private val authCallback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            val cipher = result.cryptoObject?.cipher ?: return
            if (cipher === pendingMoveCipher) { finishMoveToV2(cipher); return }
            if (cipher !== pendingCipher || !started || keyguard.isDeviceLocked ||
                !getSystemService(PowerManager::class.java).isInteractive) return
            pendingCipher = null
            try {
                val wrapped = pendingWrapped
                val dek = if (wrapped != null) {
                    cipher.doFinal(wrapped.data)
                } else {
                    // First run: make the data key and store it wrapped by the hardware key
                    val fresh = DataCipher.newKey()
                    val iv = cipher.iv
                    repo.saveWrappedKey(WrappedKey(iv, cipher.doFinal(fresh)))
                    fresh
                }
                Session.open(dek)
                repo.load()
                handler.removeCallbacks(dropDraft)
                appAlive = true
                gate = Gate.Unlocked
                restartIdleTimer()
                if (wrapped != null && pendingVersion == KekVersion.V1) {
                    // Let the first prompt finish closing before showing the second one
                    handler.postDelayed({ startMoveToV2() }, MOVE_PROMPT_DELAY_MS)
                }
            } catch (e: Exception) {
                ErrorLog.record(this@MainActivity, "Unlock: decrypt vault", e)
                Session.close()
                gate = Gate.Broken("Couldn't decrypt the vault (${e.javaClass.simpleName}).")
            } finally {
                pendingWrapped = null
            }
        }
    }

    /**
     * One-time move of an older vault to the v2 key (no "unlocked device required" flag), so face unlock
     * and Smart Lock users stop getting locked out. The vault is already open; the new key needs its own
     * fingerprint/screen-lock check to wrap the data key. If the user cancels, it is offered again next unlock.
     */
    private fun startMoveToV2() {
        if (gate != Gate.Unlocked || !started || !Session.isOpen) return
        val cipher = try { KeyManager.wrapCipher() } catch (e: Exception) { ErrorLog.record(this, "Key move to v2: prepare", e); return }
        pendingMoveCipher = cipher
        // A PIN/pattern check opens a system screen; don't let "lock immediately" fire mid-move
        externalPending = true
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Finish TorchKeep update")
            .setSubtitle("One more check moves your vault to its new secure key")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        authenticate(info, cipher)
    }

    private fun finishMoveToV2(cipher: Cipher) {
        pendingMoveCipher = null
        if (gate != Gate.Unlocked || !Session.isOpen) return
        // Wrap a copy: Session keeps its own array and wipes it on lock
        val dek = Session.key().copyOf()
        try {
            repo.saveWrappedKey(WrappedKey(cipher.iv, cipher.doFinal(dek)))
        } catch (e: Exception) {
            ErrorLog.record(this, "Key move to v2: save", e)
            // Keep using v1; the move is offered again on the next unlock
        } finally {
            dek.fill(0)
        }
    }

    private fun sharedTextFrom(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return null
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val body = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        return listOf(subject, body).filter { it.isNotBlank() }.joinToString("\n").ifBlank { null }
    }

    companion object {
        private const val DRAFT_KEEP_MS = 5 * 60_000L
        private const val IDLE_LOCK_MS = 2 * 60_000L
        private const val MOVE_PROMPT_DELAY_MS = 600L
    }
}
