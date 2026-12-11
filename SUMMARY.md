# infinitum-android: summary (branch feat/android-nonmil-2026-12-04)

Last updated 2026-12-12 01:50 MSK (Europe/Moscow). Details by round are in PROGRESS.md.

## What is runnable

Non-military commercial test apps in one Gradle multi-module project (Kotlin, Compose, minSdk 26, targetSdk 35). Each app builds with `gradlew.bat --offline :apps:<name>:assembleDebug`.

- **Shared modules:** core:designsystem, core:auth (Cumulus ID OAuth/PKCE via Custom Tabs, issuer configurable), core:network, core:wallet, core:ai, core:analytics.
- **Apps:** metatron, scalvs, architect, cumulus, firmwallet, veil, fabric, spectre, gnosis, eidetic, hrvst, node, throne.
- **Sign-in:** every app has a testable `<App>AuthWiring` seam with JVM tests (session restore, expired session, sign-out, PKCE, redirect URI pinned). Sign-in and "Create a Cumulus ID" screens render on device.
- **Analytics:** Amplitude is in the commercial apps only (analytics-android 1.37.1, US region, page views and sessions only). Veil and Hrvst have none.
- **Tests:** `gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug` passes (2026-12-12 01:41 MSK): 823 JVM tests across the 13 apps and 21 core modules, 0 failures; `lintDebug` has 0 errors. `assembleRelease` also passes (release APKs are unsigned; no keystore in the repo). Each app has one instrumented smoke test class (`src/androidTest/<App>ActivitySmokeTest`: launch, recreate, background and return).
- **Device-checked:** on 2026-12-12, 12 of the 13 debug builds and their test APKs were installed on the TECNO KM4 test phone; the smoke tests passed (36 of 36, run with `adb shell am instrument -w com.infinitum.<app>.test/androidx.test.runner.AndroidJUnitRunner`, because Gradle's `connectedDebugAndroidTest` uninstalls the app afterwards) and each app launched with no crash. Fabric was not installed because the phone has a newer `com.infinitum.fabric` (version code 25) from another build.

## Not runnable or not finished

- **Veil Tor routing:** the proxy helper `VeilTorProxy` exists but is not called. `torRoutingActive` stays false, and the Privacy screen says so.
- **Fake backends:** Eidetic, Hrvst, and Gnosis still use fake repositories. Fabric has an outbox state machine (`FabricOutbox`, Round 36) that no transport uses yet. Fabric, Gnosis, and Eidetic need hardening.
- **Throne client id:** Throne now uses `throne-android`. That client id must be registered at id.cumuluscloud.app before sign-in works.
- **Unverified on device after sign-in:** Architect, Throne, Metatron, Cumulus, Spectre, Firmwallet, and Node screens behind sign-in.

## Next steps (in order)

1. Veil: install Orbot or run a loopback HTTP tunnel on 127.0.0.1:8118, apply the proxy from a debug-only path, confirm a page loads, then flip `torRoutingActive`.
2. Register `throne-android` on Cumulus ID.
3. Visual check of launcher icons and post-sign-in screens. This needs a test Cumulus ID that the user approves.
4. Replace fake repositories in Eidetic, Gnosis, and Hrvst with real backends behind the existing interfaces. Fabric hardening.

## Not done on purpose

No merges, deploys, or Play uploads. No keystores, `local.properties`, or secrets in the repo. Reference repos (throne-os, nexus-spctr-android, veil-vpn-android, _wt-fabric-android-8h) were read only. No Cumulus ID account was created or used.
