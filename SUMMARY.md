# infinitum-android: summary (branch feat/android-nonmil-2026-12-04)

Last updated 2026-12-04 18:20 MSK (Europe/Moscow). Details by round are in PROGRESS.md.

## What is runnable

Non-military commercial test apps in one Gradle multi-module project (Kotlin, Compose, minSdk 26, targetSdk 35). Each app builds with `gradlew.bat --offline :apps:<name>:assembleDebug`.

- **Shared modules:** core:designsystem, core:auth (Cumulus ID OAuth/PKCE via Custom Tabs, issuer configurable), core:network, core:wallet, core:ai, core:analytics.
- **Apps:** metatron, scalvs, architect, cumulus, firmwallet, veil, fabric, spectre, gnosis, eidetic, hrvst, node, throne.
- **Sign-in:** every app has a testable `<App>AuthWiring` seam with JVM tests (session restore, expired session, sign-out, PKCE, redirect URI pinned). Sign-in and "Create a Cumulus ID" screens render on device.
- **Analytics:** Amplitude is in the commercial apps only (analytics-android 1.37.1, US region, page views and sessions only). Veil and Hrvst have none.
- **Tests:** all app JVM suites pass offline. Hrvst: 27 tests (AuthWiring 7, ConsentController 5, Rules 11, FakeCaptureRepository 4). Eidetic: 22 tests (AuthWiring 7, ConsentController 6, Rules 9). Fabric: 32 tests (includes FabricOutbox 9).
- **Device-checked:** Hrvst (sign-in screen, Round 35), Veil (sign-in screen, Round 33), and earlier rounds for other apps.

## Not runnable or not finished

- **Veil Tor routing:** the proxy helper `VeilTorProxy` exists but is not called. `torRoutingActive` stays false, and the Privacy screen says so.
- **Fake backends:** Eidetic, Hrvst, and Gnosis still use fake repositories. Fabric has an outbox state machine (`FabricOutbox`, Round 36) that no transport uses yet. Fabric, Gnosis, and Eidetic need hardening.
- **Throne client id:** Throne uses the `node-android` Cumulus client id, which looks like a copy-paste. Needs `throne-android` registered at id.cumuluscloud.app first.
- **Unverified on device after sign-in:** Architect, Throne, Metatron, Cumulus, Spectre, Firmwallet, and Node screens behind sign-in.

## Next steps (in order)

1. Veil: install Orbot or run a loopback HTTP tunnel on 127.0.0.1:8118, apply the proxy from a debug-only path, confirm a page loads, then flip `torRoutingActive`.
2. Register `throne-android` on Cumulus ID and set Throne's client id.
3. Visual check of launcher icons and post-sign-in screens. This needs a test Cumulus ID that the user approves.
4. Replace fake repositories in Eidetic, Gnosis, and Hrvst with real backends behind the existing interfaces. Fabric hardening.

## Not done on purpose

No merges, deploys, or Play uploads. No keystores, `local.properties`, or secrets in the repo. Reference repos (throne-os, nexus-spctr-android, veil-vpn-android, _wt-fabric-android-8h) were read only. No Cumulus ID account was created or used.
