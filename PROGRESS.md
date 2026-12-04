# PROGRESS: infinitum-android (branch feat/android-nonmil-2026-12-04)

Commercial (non-military) Android test apps for Infinitum. Times are Europe/Moscow.
Never add MIL, military, ODIN, DAEMON, E(O)N, ARGUS, AETHER or defense code here.

## Round 1 — 2026-12-04 11:16 MSK

### Built
- **Gradle skeleton**: settings, root build, `gradle/libs.versions.toml`, Gradle 8.11.1 wrapper
  (copied read-only from `throne-os`), AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, minSdk 26, targetSdk 35.
- **core:designsystem**: Infinitum editorial light theme (paper / ink / slate, accent `#2454dd`),
  top bar, primary/secondary buttons, metric card, list row, divider.
- **core:network**: dependency-free `HttpClient` over `HttpURLConnection` (https only, Dispatchers.IO).
- **core:auth**: Cumulus ID sign-in. OAuth 2.0 authorization code + PKCE (S256), state check,
  Chrome Custom Tabs launch, "Create a Cumulus ID" via `screen_hint=signup` + `prompt=create` in the
  same flow. Issuer is configurable (default `https://id.cumuluscloud.app`, Russia mirror via
  `cumulus.issuer`). `SignInScreen` composable. No app-local passcode or password anywhere.
- **core:analytics**: Amplitude `analytics-android` 1.37.1, US region, page views and sessions only.
  No key → `NoOpAnalytics` (nothing leaves the device). Key comes from `amplitude.apiKey` gradle property
  (public key only, never hard-coded).
- **core:wallet**: `WalletRepository` + `FakeWalletRepository` (demo holdings).
- **core:ai**: `AiClient` + `FakeAiClient` (stub replies).
- **:apps:metatron** (priority 1, consumer command dashboard): sign-in gate, bottom-tab navigation
  (Dashboard, Commands, Assistant, Settings), page-view tracking, Cumulus ID redirect handling
  (`com.infinitum.metatron://callback`), sign out. Demo data only.

### Tests
- `core:auth`: PKCE RFC 7636 Appendix B vector, verifier length, authorize URL params, signup hint,
  callback parsing, state-mismatch rejection, token-exchange success, sign-out, provider error.

### Verification
- `gradlew.bat :apps:metatron:assembleDebug` → BUILD SUCCESSFUL (APK: apps/metatron/build/outputs/apk/debug/metatron-debug.apk).
- `gradlew.bat :core:auth:testDebugUnitTest` → 13 tests, 0 failures (CumulusIdAuthTest 9, PkceTest 4).
- core:network, core:wallet, core:ai, core:analytics compile; they have no test sources yet.
- Not run on device in this round (no install/launch performed).

### Assumptions to confirm with the Cumulus ID team
- OAuth endpoints assumed at `{issuer}/oauth/authorize` and `{issuer}/oauth/token`. Confirm against the live
  id.cumuluscloud.app discovery document before shipping.
- Client id `metatron-android` is a placeholder. Needs registration on the issuer with the redirect
  `com.infinitum.metatron://callback`.
- Token exchange uses `HttpUrlConnectionClient`; the id_token email is read without signature
  verification and is for display only.
- Amplitude: the Configuration constructor used is flagged deprecated by 1.37.1 in favour of the `autocapture` parameter; migrate to it.
- Amplitude: the SDK flags used are `serverZone = US` and `trackingSessionEvents = true`. Autocapture,
  session replay, remote config, IP tracking, advertising IDs and location are not enabled by this code,
  but the 1.37.1 Configuration options for each still need to be checked against the SDK so the "OFF" rule
  is explicit, not just implicit.

### Not built yet (remaining, in priority order)
1. Harden metatron: launcher icon, real command backend, error and loading states.
2. :apps:scalvs (AI workforce / agent control) — uses core:ai.
3. :apps:architect (execution workspace companion).
4. :apps:cumulus (storage, Cumulus ID, mail).
5. :apps:firmwallet (wallet, DEX, tokens) — uses core:wallet.
6. :apps:veil (Tor-first WebView browser shell). NO Amplitude.
7. :apps:fabric (messaging, voice/video UI stubs).
8. :apps:spectre (CRM client).
9. :apps:gnosis (exposure intelligence).
10. :apps:eidetic (consent-first identity tools). Consent screen before any personal data. NO raw Amplitude on identity data.
11. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
12. :apps:node (community Wi-Fi control).
13. :apps:throne (THRONE][OS launcher and settings test components).

### Not done on purpose
- No deploys, no Play uploads, no merges, no keystores, no `local.properties`.
- Existing repos (`throne-os`, `nexus-spctr-android`, `veil-vpn-android`, `_wt-fabric-android-8h`) were read only.
