# infinitum-android

Multi-module Gradle project (Kotlin + Jetpack Compose, minSdk 26) for Infinitum Corporation's commercial (non-MIL) Android test apps, plus shared libraries: auth (Cumulus ID), wallet, AI client, design system, networking.

## Modules

- `:crypto` — inf512-v1 at-rest encryption (512-bit key material: AES-256-GCM / AES-256-XTS+HMAC-SHA-512 over a keystore-wrapped 64-byte master). Vendor provenance in `third_party/UPSTREAM.md`; scope in `SECURITY-ENCRYPTION.md`.
- `:app` — placeholder host application proving the crypto stack links and runs in an APK.

## Build

```
gradlew.bat build                # all modules, both variants
gradlew.bat :crypto:testDebugUnitTest
gradlew.bat :app:assembleDebug
```

See PROGRESS.md for status.
