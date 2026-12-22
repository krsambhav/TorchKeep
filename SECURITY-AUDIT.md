# TorchKeep security audit

| | |
|---|---|
| Date | 22 December 2026 |
| Version audited | 1.2.0 (versionCode 32), commit `c9723e3` |
| Fixes | 1.2.1 (see [Findings](#findings)) |
| Done by | The maintainer, with AI assistance (Claude Code). This is not an independent third-party audit. |

TorchKeep stores credit card numbers, CVVs and gift card codes, so it should be checked before anyone trusts it, and before anyone recommends it to others. This page lists what was checked, what was found, what was fixed, and how you can repeat the checks yourself.

## Summary

- **No critical or high severity issues.**
- **2 medium and 7 low findings** from the manual review, plus **1 medium and 1 low** from the automated OWASP MASTG scan. All of them are fixed in 1.2.1, except where the "Status" column explains why a change would make things worse.
- The core claims hold: no internet permission, keys in secure hardware, a fingerprint or screen lock on every unlock, nothing in cloud backup.

## Method

1. **Manual code review** of everything under `app/src/main`: the manifest, the key setup and encryption (`security/`), unlock and auto-lock (`MainActivity.kt`), storage (`data/VaultRepository.kt`), backup export and import, clipboard, the Pay notification, reminders, debug logs, photo scan, NFC, and every component other apps can reach.
2. **The final merged manifest** of the release build, to see what the libraries add (permissions, services, receivers, providers).
3. **Semgrep with OWASP MASTG rules**, on the Kotlin source and on Java decompiled from the built APK with [jadx](https://github.com/skylot/jadx) (most rules are written for Java):
   - [OWASP/mastg `rules/`](https://github.com/OWASP/mastg/tree/master/rules): 52 rules
   - [mindedsecurity/semgrep-rules-android-security](https://github.com/mindedsecurity/semgrep-rules-android-security): 53 rules, mapped to MASTG test IDs. The single "join" rule (MSTG-ARCH-9, forced updates) crashes Semgrep on Windows. It was checked by hand and doesn't apply to an offline app.
4. **Android lint** on the release build (`gradlew :app:lintRelease`): 0 errors.
5. **Unit tests**: 96 passing.
6. **The repository and its git history**, checked for keystores, passwords and other secrets: none found.

## Findings

### Manual review

| # | Severity | Finding | Status in 1.2.1 |
|---|---|---|---|
| M1 | Medium | **Export backup** and **Share card** didn't ask for the fingerprint again. Someone holding the phone while the vault was open could export every card to a passphrase they picked. | **Fixed.** Both now need a fresh fingerprint or screen lock. The check is tied to the vault's hardware key, so it can't be faked by hooking the app (see S1). |
| M2 | Medium | ML Kit (on-device photo scan) brings Google's usage logging library (datatransport). It could never upload (no INTERNET), but it queued usage events (no images or text) in the app's private storage. | **Fixed.** The upload backend is removed in the manifest, so the library drops events before it stores them, and deletes any queued by older versions. The downloadable emoji font (a request to Google Play services) is also turned off. |
| L1 | Low | A half-filled form stays in memory, invisible, for 10 minutes under the lock screen, so a trip to another app doesn't lose it. The card edit form also kept the full list of other cards for its duplicate check. | **Fixed.** Kept for 5 minutes. A CVV typed into the form is cleared the moment the vault locks. Forms hold other cards' numbers and gift codes only as salted SHA-256 hashes (`security/NumberKeys.kt`). |
| L2 | Low | Decrypted card text can stay in memory after locking until Android reclaims it. The data key itself is zeroed on lock. | **Can't be fully fixed** in a JVM app: strings can't be wiped. References are dropped on lock, so the memory is freed at the next garbage collection. Reading another app's memory needs root. |
| L3 | Low | The export passphrase was held as a `String` while the file picker was open. | **Fixed.** It's held as a `char[]` and zeroed after encryption. The import passphrase array is zeroed too. Text fields themselves (Compose) use strings, the same limit as L2. |
| L4 | Low | The tapjacking filter covered the main window but not dialogs (each dialog is its own window). | **Fixed.** Dialogs get the same filter and, on Android 14+, the same protection from apps with accessibility access. |
| L5 | Low | On Android 11 to 13, the system setting that hides a screen from accessibility apps doesn't exist. | **Already covered.** The Phone security check lists apps with accessibility, notification or keyboard access, and a home screen strip warns about ones you haven't trusted. |
| L6 | Low | **Erase vault** left the debug log, a possible leftover scan photo and a pending clipboard copy behind. None of them contain vault data. | **Fixed.** Erase clears all three. Leftover scan photos are also deleted at app start and on **Lock now**. |
| L7 | Low | Repository hygiene: maintainer email in commit metadata. | Planned: future commits use a GitHub no-reply address. |

### OWASP MASTG scan

| # | Severity | Rule | Finding | Status in 1.2.1 |
|---|---|---|---|---|
| S1 | Medium | MASVS-AUTH-2 (`mastg-android-biometric-event-bound`) | The new re-check prompt from M1 first used `BiometricPrompt.authenticate()` without a `CryptoObject`. On a rooted phone with hooking tools, a faked success callback could pass. | **Fixed.** The prompt must release the vault's hardware key, which must unwrap the same data key the open vault uses. A faked callback has no such cipher. |
| S2 | Low | MSTG-PLATFORM-1 | `androidx.biometric` adds `USE_FINGERPRINT`, which only Android 9 and older use. TorchKeep needs Android 11+. | **Fixed.** Removed in the manifest. |

### Deliberate choices flagged by the scan

| Rule | Why it stays |
|---|---|
| MASVS-AUTH-3: biometric prompt allows the device PIN, pattern or password | Many phones have no strong biometric sensor; without this, users would be locked out of their own cards. The key still needs a fresh check for every use. |
| MASVS-AUTH-2: key not invalidated when a new fingerprint is added | Android asks for the screen lock before a fingerprint can be added, and the key accepts the screen lock anyway. Invalidating it would only make the vault unreadable, with no security gain. Removing the screen lock does destroy the key. |

### Scan results that were false positives

87 results in total. Apart from the 4 above, they were either false positives or rules that only point at code to review:

| Rule | Hits | Why it isn't a problem |
|---|---|---|
| `mastg-android-hmac-validation-present` | 19 | AES-GCM authenticates every vault and backup file. Any change makes decryption fail. |
| `mastg-android-non-random-use` | 9 | `UUID.randomUUID()` for card IDs and `currentTimeMillis()` for timestamps. Every key, IV and salt uses `SecureRandom`. |
| `mastg-android-hardcoded-security-provider` | 3 | Every hit is `"AndroidKeyStore"`, the exception the rule allows. |
| `mastg-android-asymmetric-key-pair-used-for-multiple-purposes` | 2 | About RSA/EC key pairs. TorchKeep's keys are AES, encrypt and decrypt only. |
| `mastg-android-deeplink-unvalidated-parameter` | 2 | Matched `getCipher()`. TorchKeep has no deep links. |
| `MSTG-PLATFORM-4_1` (PendingIntent) | 2 | Both are `FLAG_IMMUTABLE` and name the exact receiver class. |
| `MSTG-STORAGE-2`, `MSTG-STORAGE-6_1` | 2 | The code that deletes scan photos, and a provider entry that isn't exported. |
| `MSTG-AUTH-8` | 1 | The S1 fix itself. |
| `MSTG-CODE-8_3` | 1 | A Compose lambda in decompiled code. |
| Notifications (`sensitive-data-in-notifications`) | 8 | Pay shows only the card name and last 4 digits and is hidden on the lock screen. Reminders show generic text on the lock screen and never include numbers, CVVs, codes or PINs. |
| Exported components (`MSTG-PLATFORM-4_3`) | 3 | MainActivity (launcher and share target), RescheduleReceiver (system broadcasts only) and androidx's ProfileInstallReceiver (needs the system `DUMP` permission). |
| `debuggable` | 2 | The scan used a debug build. Play builds are not debuggable. |
| SDK version, backup settings, FLAG_SECURE, overlay and accessibility protection, text fields, notification permission | 23 | The rules point at TorchKeep's own protections or at normal code. |

## What was checked and holds

- **No internet.** No `INTERNET` permission in the app manifest, the one ML Kit adds is stripped, and the merged release manifest has none. Android blocks every network connection.
- **Keys.** The vault key is AES-256 in Android Keystore, StrongBox when the phone has it. It needs a fingerprint or screen lock for every use, tied to the unlock with a `CryptoObject`. The random data key is stored only wrapped by it, kept in memory only while unlocked and zeroed on lock.
- **Encryption.** Vault and backups use AES-256-GCM with a random 12-byte IV per write.
- **Backups.** PBKDF2-HMAC-SHA256 with 600,000 rounds, a 12-character minimum passphrase and a 10 MB import limit. Imports only add cards that aren't already in the vault.
- **Locking.** Turning the screen off always locks. The phone locking also locks the vault. The unlock result must come from the exact cipher the app created. Erase is only offered on the broken-vault screen, after typing ERASE.
- **Screen.** `FLAG_SECURE` in every Play build (only the separate screenshot app ID, used for store screenshots, allows them), overlay filter, and accessibility protection on Android 14+.
- **Clipboard.** Copies are marked sensitive and cleared after 45 seconds, with a system alarm in case Android closes the app.
- **Pay notification.** Hidden on the lock screen. Copy buttons need the phone unlocked. It ends after 60 seconds, on screen off or on **Lock now**, and the fields are zeroed.
- **Reminders.** Encrypted with a separate hardware key, and never hold numbers, CVVs, codes or PINs.
- **Debug log.** Keeps a label, the error type and code locations only, never error messages. The NFC trace keeps only the card's two-byte status codes.
- **Other apps.** Nothing can be triggered by other apps except the launcher, the share target and system broadcasts. No WebView, no logcat output, no external storage.
- **Cloud backup.** `allowBackup="false"`, and the data extraction rules exclude everything from cloud backup and device transfer.
- **Repository.** No keystore, passwords or other secrets anywhere in git or its history. The signing script reads the password at run time and clears it after.

## Repeat the checks yourself

Permissions of an installed or downloaded APK:

```sh
aapt2 dump permissions torchkeep.apk     # android.permission.INTERNET must not appear
```

See [VERIFYING.md](VERIFYING.md) for checking the Play signing certificate and comparing the code.

Semgrep with the MASTG rules on the source:

```sh
pip install semgrep
git clone --depth 1 --filter=blob:none --sparse https://github.com/OWASP/mastg.git
git -C mastg sparse-checkout set rules
git clone --depth 1 https://github.com/mindedsecurity/semgrep-rules-android-security.git
semgrep scan --metrics=off --config mastg/rules app/src/main
semgrep scan --metrics=off --config semgrep-rules-android-security/rules app/src/main
```

On decompiled code, which most rules need:

```sh
jadx -d decompiled torchkeep.apk
semgrep scan --metrics=off --no-git-ignore --config mastg/rules decompiled/sources/com/captaintorch decompiled/resources/AndroidManifest.xml
```

## Limits

- This is a source review and static scan, not a penetration test of a running phone, and not an audit by an independent firm.
- Android itself, the phone's secure hardware and Google's libraries are trusted.
- A rooted or compromised phone can read any app's memory while the vault is open. No app can fully defend against that.

## Reporting a security issue

Email **contact@captaintorch.in** with the details. Please don't open a public issue for anything that could put users' cards at risk before it's fixed. Don't include your own card numbers, CVVs or PINs.
