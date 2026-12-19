# Verifying a TorchKeep install

TorchKeep is open source, so you shouldn't have to take our word for what the Play Store app does.
This page shows what you can check yourself, and what you can't yet.

## 1. Check the permissions (2 minutes, no build needed)

The most important claim is that TorchKeep cannot use the internet. That is decided by the app's
manifest, which you can read from the installed app:

```sh
adb shell pm path in.captaintorch.vault          # lists base.apk (and split APKs)
adb pull /data/app/.../base.apk torchkeep.apk     # the path printed above
aapt2 dump permissions torchkeep.apk
```

`android.permission.INTERNET` must not appear. Without it, Android blocks the app from opening any
network connection. You can also see this on the phone: **Settings > Apps > TorchKeep > Permissions**
has no network entry, and the Play listing's data safety section says no data is collected or shared.

## 2. Check who signed it

```sh
apksigner verify --print-certs torchkeep.apk
```

The SHA-256 of the signing certificate of the Play Store app is:

```
B3:78:13:7D:16:F5:3D:C4:AA:F8:FA:44:44:EE:39:FA:56:C3:35:C8:E7:54:DE:F9:FE:4C:1A:C9:A3:97:20:32
```

Any other certificate means the APK did not come from Google Play.

## 3. Build it yourself and compare

Each Play release is tagged in this repository as `build-<versionCode>` (for example `build-29`).

```sh
git checkout build-29
# JDK 17, Android SDK with build-tools 36
./gradlew bundleRelease
bundletool build-apks --bundle=app/build/outputs/bundle/release/app-release.aab \
  --output=local.apks --mode=universal
unzip local.apks universal.apk
```

Then compare the code and manifest with the installed app, ignoring signatures:

```sh
unzip -o -d local universal.apk
unzip -o -d play torchkeep.apk
diff <(cd local && sha256sum classes*.dex) <(cd play && sha256sum classes*.dex)
diffoscope local/AndroidManifest.xml play/AndroidManifest.xml
```

## What is not possible (yet)

- **Byte-for-byte identical APKs.** Google Play re-signs the app with its own key and splits it into
  APKs for each phone, so the files you download can never match a local build exactly. Only the
  contents (code, manifest, resources) can be compared.
- **Fully reproducible builds are not verified yet.** The same source should give the same `classes.dex`,
  but tool versions and build profiles can make small differences. If you find one, please open an issue
  with the output of the diff above.

## Reporting a problem

Security issues: email the address in the app (**More > Report a bug**) rather than opening a public issue.
