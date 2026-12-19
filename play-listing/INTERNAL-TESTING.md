# TorchKeep · Internal testing on Google Play

Build: **1.0.0 (versionCode 28)**, file `captaintorch-vault\TorchKeep-1.0.0-build28-play.aab`, signed with the CaptainTorch upload key (SHA-256 `42:F4:DD:0A…E6:60`). No INTERNET permission.

## 1. Before installing it on your own phone

Your phone has the debug-signed test APK. The Play version can't install over it, and uninstalling deletes the vault.

1. TorchKeep → ⋮ → **Export encrypted backup**, and save the file somewhere safe
2. Uninstall the test APK
3. Install from Play (step 3 below), then ⋮ → **Import backup**

## 2. Play Console setup

1. Play Console → **TorchKeep** (if it isn't created yet: **Create app**, with the answers in `README.md`)
2. **Test and release → Testing → Internal testing**
3. **Testers** tab → **Create email list**
   - Name: `TorchKeep alpha`
   - Add testers' **Gmail addresses** (the account they use on Play), comma separated, up to 100
   - Save, and tick the list
4. **Feedback URL or email:** `contact@captaintorch.in`
5. **Releases** tab → **Create new release**
   - If asked about app signing: keep **Use Google-generated key**
   - Upload `TorchKeep-1.0.0-build28-play.aab`
   - Release name: `1.0.0 (28) alpha`
   - Release notes:
     ```
     <en-IN>
     Alpha test build. New: Pay notification with 1-minute copy buttons, stacked card view, search, share card details, paste to add a card, and a Phone security check. Please send feedback to contact@captaintorch.in.
     </en-IN>
     ```
6. **Next → Save and publish / Start rollout to Internal testing**. Internal testing has no full review and is usually live within minutes.

If Play asks for setup items first (privacy policy, App access, Data safety, content rating and so on), fill them in from `README.md`.

## 3. Invite testers

1. **Testers** tab → copy the **Join on the web** link (`play.google.com/apps/internaltest/...`)
2. Send it to testers. Each tester:
   - opens it while signed in with the Gmail you added
   - taps **Accept invite**
   - taps **Download it on Google Play**
3. Testers need **Android 11 or newer**. The app can't be found by searching Play, only through the link.

Tip: in the survey, ask beta volunteers for their Play Gmail address.

## Build 29 release (prepared 2026-12-19)

File: `TorchKeep-1.1.0-build29-play.aab` (made by `sign-play.ps1` from `app/build/outputs/bundle/release/app-release.aab`). No INTERNET permission.

1. `powershell -ExecutionPolicy Bypass -File .\sign-play.ps1`
2. Play Console → TorchKeep → **Production → Create new release → Upload** the build 29 file
3. Release name: `1.1.0 (29)`
4. Release notes:
   ```
   <en-IN>
   New look: themes, accent colours and text sizes (⋮ > Appearance). Choose when TorchKeep locks after you switch apps (⋮ > Auto-lock). Reminders at the time you pick, several per card, and due dates as "days after bill date", with a reminder sound setting and a test button. A half-filled card form is no longer lost when the app locks. Stronger backup encryption, reminder data now encrypted, and more reliable clipboard wiping.
   </en-IN>
   ```
5. **Next → Save → Send for review**

**New permission:** `SCHEDULE_EXACT_ALARM` (optional "Alarms & reminders", off until the user allows it). Play has no declaration form for it. If Play Console asks anyway, the use is: "Payment due reminders at the time the user picks."

**Data safety:** no change, still "No data collected". **Privacy policy:** reminder wording updated on captaintorch.in/torchkeep/privacy (deploy the site with this release).

**Store description:** in the full description, replace the "NEVER MISS A DUE DATE" block with:
```
📅 NEVER MISS A DUE DATE
• Reminders at the time you choose, as many per card as you like
• Due date as a fixed day, or a number of days after your bill date
• Pick the reminder sound, and send a test to check it works
• Reminders never include card numbers
```
and in "PRIVATE BY DESIGN" replace "Locks the moment you leave the app, and after 2 minutes without a touch" with:
```
• Locks when you leave the app, or after a delay you choose; turning the screen off always locks it
```

After it's live: tag the release `git tag build-29 && git push origin build-29` (VERIFYING.md refers to these tags).

## Status (2026-12-17)

- **Production 1.0.0 (build 21) approved** and live in India, Singapore and the US
- **Build 28** is on Internal testing ("1.0.0-internal") and already uploaded to Play
- Lesson: before a new app's first approval, any change you submit restarts the review

## Send build 28 to Production

Build 28 is already in Play's library, so don't upload the `.aab` again (Play rejects it: "Version code 28 has already been used"). Either:

- **Promote:** Internal testing → next to `1.0.0-internal` → **Promote release → Production**, or
- **New release:** Production → **Create new release → Add from library → 28 (1.0.0) → Add to release**

Then:
1. Release name: `1.0.0 (28)`
2. Release notes:
   ```
   <en-IN>
   New: Pay with a 1-minute notification to copy expiry and CVV, stacked card view, search by bank, card or last 4 digits, share card details, paste to add a card, and a Phone security check. Copy buttons now work only while your phone is unlocked.
   </en-IN>
   ```
3. Keep the countries: India, Singapore, United States
4. **Next → Save → Publishing overview → Send for review**

Optional in the same submission:
- **Closed testing - Alpha:** send it or remove it (not needed while build 28 is on Production and Internal testing)
- **New store description:** paste the version at the end of this file
- **Data safety:** no change, still "No data collected"

**Review time:** updates are usually reviewed in a few hours to 2 days, sometimes up to 7. Build 28 adds no new permissions. With Managed publishing off, it goes live automatically once approved, and users get it as a normal update over the next day.

What build 28 adds since build 21: Pay notification with a 1-minute countdown (copy buttons only while unlocked), stacked card view, pile-up animation, search, drag reorder fix, share card details, paste to add a card, lock-screen unlock fix, screen hidden from accessibility apps (Android 14+), and the Phone security check with a home warning strip and an on/off switch.

## 4. Next builds

1. Raise `versionCode` in `app/build.gradle.kts`
2. `./gradlew :app:bundleRelease` (JAVA_HOME = the JDK under `~/.bubblewrap`)
3. Check there is still no INTERNET permission
4. `powershell -ExecutionPolicy Bypass -File .\sign-play.ps1` (asks for the keystore password, saves `TorchKeep-1.0.0-build<code>-play.aab`)
5. Internal testing → **Create new release** → upload. Testers get it as a normal Play update.

## Internal vs closed testing

| | Internal testing | Closed testing ("alpha") |
|---|---|---|
| Testers | Up to 100, by email list | Thousands, email lists or Google Groups |
| Review | None, live in minutes | Short Play review |
| Use for | First group of real users | A bigger beta |

Organization accounts don't need the 12-tester, 14-day closed test before Production.

## New store description (paste before Production)

**App name** (30 max): `TorchKeep: Offline Card Vault`

**Short description** (80 max):
```
Keep all your credit cards safe on your phone. Fully offline, no internet access.
```

**Full description:**
```
TorchKeep keeps all your credit cards and gift cards in one secure place on your phone. It has no internet permission at all, so your card details can never leave your device.

Built for people who carry many cards, TorchKeep makes it quick to find the right card, copy its details at checkout, and never miss a due date.

🔒 PRIVATE BY DESIGN
• No internet permission: the app cannot connect to the internet, so nothing is uploaded, synced or tracked
• AES-256 encryption with a key stored in your phone's secure hardware
• Opens only with your fingerprint or screen lock, every time
• Locks the moment you leave the app, and after 2 minutes without a touch
• Screenshots and screen recording are blocked
• Copied numbers are hidden from clipboard previews and wiped after 45 seconds
• On Android 14 and newer, other apps with accessibility access can't read TorchKeep's screen
• Phone security check: shows apps that can see your notifications, screen or keyboard, and helps you turn that access off

💳 MADE FOR MANY CARDS
• Card view, stacked cards or a compact list
• Search by bank, card name or last 4 digits
• Pin favourites and drag cards into your own order
• Card designs for popular Indian cards, and network colours for the rest
• Notes on every card for offers, reward rules or anything you want to remember

⚡ PAY FASTER
• Tap Pay to copy the card number and get a 1-minute notification with buttons to copy the expiry and CVV, without switching back to the app
• Copy buttons work only while your phone is unlocked
• Share card details with family when you choose, with or without the CVV

➕ ADD CARDS IN SECONDS
• Tap a contactless card on your phone to fill in the number and expiry
• Scan a photo of the card, read on your phone
• Paste card details copied from anywhere

📅 NEVER MISS A DUE DATE
• Payment due reminders for each card
• Reminders show only the card name and due day, never card details

🎁 GIFT CARDS TOO
• Share or paste an SMS or email and TorchKeep picks out the gift card codes and PINs
• Track expiry dates and mark cards as used

💾 YOUR BACKUP, YOUR CONTROL
• Export an encrypted backup file protected by your own passphrase
• Android cloud backup is switched off for this app, so card data never goes to any cloud

TorchKeep is not a bank or payment app. It does not make payments, and it never asks for your bank login, OTP or UPI PIN.

Made in India by CaptainTorch.
```

Before publishing, check the description against the app: card designs, per-card due reminders, and gift card PIN parsing. If the description changes, update the privacy policy too: the Pay notification keeps one card in memory for 1 minute, and the Phone security check reads which apps have access, on the phone only.
