# TorchKeep

Offline Android vault for credit cards and gift cards. Native Kotlin + Jetpack Compose.
Package `in.captaintorch.vault`, min Android 11 (API 30).

## Build

Uses the JDK and SDK that Bubblewrap installed:

```sh
export JAVA_HOME="C:/Users/yashs/.bubblewrap/jdk/jdk-17.0.20.1+1"
./gradlew testDebugUnitTest assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease                     # unsigned, needs signing for Play
```

Install on a phone: `~/.bubblewrap/android_sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk`

## Security model

- No `INTERNET` permission: the app cannot reach the network.
- KEK: AES-256 in Android Keystore (StrongBox when present), `setUserAuthenticationParameters(0, BIOMETRIC_STRONG | DEVICE_CREDENTIAL)`, `setUnlockedDeviceRequired`. Every unlock is a BiometricPrompt bound to a CryptoObject.
- DEK: random AES-256 key, stored only wrapped by the KEK (`files/vault.key`), in memory only while unlocked, zeroed on lock.
- Vault: `files/vault.bin` = AES-256-GCM(DEK, JSON).
- **More → Auto-lock** remembers when to lock after leaving the app. **Immediately** (default) also locks after 2 minutes idle and allows 2 minutes for selected app-launched activities such as the backup picker. **After 1 minute**, **After 5 minutes**, and **After 15 minutes** count each trip away separately. **When device locks** keeps the vault open while the screen stays on and the phone stays unlocked.
- Turning off the screen locks the vault in every mode, even if the phone has a delayed screen lock. **Lock now** and a fresh launch always require authentication.
- **Export backup** and **Share card** ask for the fingerprint or screen lock again, even with the vault open.
- Forms kept under the lock screen (so a half-filled card survives a trip to another app) are dropped after 5 minutes, lose a typed CVV the moment the vault locks, and hold other cards only as salted hashes for the duplicate check.
- No usage logging: ML Kit's datatransport upload backend is removed in the manifest, so its events are dropped before they are stored. No downloadable emoji font (no request to Play services).
- `FLAG_SECURE`, tapjacking filter (dialogs included), sensitive clipboard with 45 s auto-clear (an in-app timer plus a system alarm, so it still clears if Android closes the app), 20 s auto-hide for revealed values.
- Reminders: the card title and due rule are kept outside the vault so alarms can read them, encrypted with a separate Keystore key (`security/DeviceKey.kt`). No number, expiry or CVV.
- Pay notification: one card's fields for at most 60 s, as char arrays zeroed when the session ends; turning the screen off or **Lock now** ends it.
- `allowBackup=false` + data extraction rules exclude everything.
- Backup: `.ctvault` file = `CTVAULT1 | salt | AES-GCM(PBKDF2-SHA256 600k(passphrase), JSON)`.

Removing the phone's screen lock destroys the KEK and the vault becomes unreadable (by design). Restore from a backup.

## Verifying a Play install

See [VERIFYING.md](VERIFYING.md) to check the permissions, the signing certificate and the code of the app you installed.

## Security audit

[SECURITY-AUDIT.md](SECURITY-AUDIT.md) lists what was checked (manual review plus Semgrep with OWASP MASTG rules on the source and the decompiled APK), what was found and fixed, and how to repeat the checks. Report security issues to contact@captaintorch.in.

## Code map

- `security/Crypto.kt` key hierarchy, data cipher, session, backup crypto
- `data/` models (credit card network detection, Luhn) and encrypted repository
- `parse/GiftCardParser.kt` port of the website's Gift Card Extractor (`captaintorch/app/tools/gift-card/page.tsx`) plus amount, expiry, brand and Amazon claim codes; tests in `src/test`
- `ui/Theme.kt` themes, accents and fonts; `ui/ThemeRipple.kt` theme change animation; `ui/Kit.kt` shared controls
- `ui/` Compose screens; `MainActivity.kt` lock gate, auto-lock, unlock flow

## Contributors

Thank you to everyone who has sent a pull request:

- [@Schoudhary023](https://github.com/Schoudhary023): stronger backup encryption and safer backup import ([#1](https://github.com/yashsartanpara/TorchKeep/pull/1))
- [@krsambhav](https://github.com/krsambhav): the redesigned interface with themes, accent colours and fonts ([#2](https://github.com/yashsartanpara/TorchKeep/pull/2))
- [@deva-bolisetti](https://github.com/deva-bolisetti): choosing when TorchKeep locks after you switch apps ([#3](https://github.com/yashsartanpara/TorchKeep/pull/3))
- [@krsambhav](https://github.com/krsambhav): the new Tap card window, more reliable card reading and button labels that fit small screens ([#4](https://github.com/yashsartanpara/TorchKeep/pull/4)); Indian bank suggestions with bank and network logos ([#5](https://github.com/yashsartanpara/TorchKeep/pull/5))

Pull requests are welcome. Please keep the app offline: no INTERNET permission, analytics or cloud sync.

## License

TorchKeep is free software, licensed under the [GNU General Public License v3.0](LICENSE). You may use, study, modify and share it. If you distribute a modified version, you must release its source under the same license.

### Third-party data

The bank auto-fill on the Add card screen uses `app/src/main/assets/bins_in.txt`, built by `tools/make_bins.py` from [bin-list-data](https://github.com/venelinkochev/bin-list-data) by Venelin Kochev, licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Only Indian credit card BINs are kept, and issuer names are mapped to the app's bank names. The data is crowd-sourced, so the app shows the bank as a suggestion the user can change.

Bank and card network logos on the card tiles are listed with their sources in [`licenses/`](licenses/). The network logos are from [Datatrans payment-logos](https://github.com/datatrans/payment-logos) (CC BY-SA 4.0). Bank marks are trademarks of their owners and are shown only to identify the issuer of your own cards.

Copyright (C) 2026 Yash Sartanpara. "TorchKeep" and "CaptainTorch" are trademarks of their owner and are not covered by this license.
