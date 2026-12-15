# infinitum-android

Multi-module Gradle project (Kotlin + Jetpack Compose, minSdk 26) for Infinitum Corporation's commercial (non-MIL) Android test apps, plus shared libraries: auth (Cumulus ID), wallet, AI client, design system, networking.

## Modules

- `:crypto` — inf512-v1 at-rest encryption (512-bit key material: AES-256-GCM / AES-256-XTS+HMAC-SHA-512 over a keystore-wrapped 64-byte master), plus `EncryptedRecordStore` for small records on disk. Vendor provenance in `third_party/UPSTREAM.md`; scope in `SECURITY-ENCRYPTION.md`.
- `:app` — placeholder host application proving the crypto stack links and runs in an APK.

## Build

Needs JDK 17+ and an Android SDK (platform 35; set `ANDROID_HOME` or `sdk.dir` in `local.properties`).

```
./gradlew build                  # all modules, both variants (Windows: gradlew.bat)
./gradlew :crypto:testDebugUnitTest :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The wrapper verifies the Gradle distribution against `distributionSha256Sum` in
`gradle/wrapper/gradle-wrapper.properties`. When upgrading Gradle, update the URL and the checksum
together, using the value published at https://gradle.org/release-checksums/.

`GradleWrapperTest` pins that URL, its checksum and the SHA-256 of the committed
`gradle-wrapper.jar`, so an upgrade must update the test too. The jar runs before any test, so the
test flags a replaced jar in review or CI; it does not stop it from executing.

Security scope is documented in `SECURITY-ENCRYPTION.md`.
