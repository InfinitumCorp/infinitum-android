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

## Round 2 — 2026-12-04 10:45 MSK

### Built
- **:apps:scalvs** (priority 2, AI workforce / agent control), package `com.infinitum.scalvs`, redirect `com.infinitum.scalvs://callback`.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Tabs: Agents (pause/resume), Approvals (approve/deny human-in-the-loop requests), Activity (newest-first log), Console (instructions via core:ai `FakeAiClient`), Settings (account, issuer, analytics status, sign out).
  - `AgentFleet`: pure Kotlin control rules. Agents waiting for approval cannot be paused or resumed. Approving the last request resumes the agent. Denying pauses it, so a refused action never runs on its own.
  - Demo workforce only. No live agent backend is connected in this build.
- **core:auth**: `AndroidSessionStore(context, prefsName)`, a per-app SharedPreferences session store (MODE_PRIVATE). Scalvs uses it with its own prefs name. Metatron still has its own private copy; migrating it is a follow-up.
- **settings.gradle.kts**: registers `:apps:scalvs`.

### Amplitude
- Uses the shared `core:analytics` seam (1.37.1, US region, page views and sessions only, key from `amplitude.apiKey` gradle property, no-op when blank). Autocapture, session replay and remote config are not enabled by this code. Same open item as round 1: check the 1.37.1 Configuration options explicitly.

### Tests
- `AgentFleetTest`: 10 tests, all pass (pause/resume, approval gating, deny-pauses, unknown ids, activity ordering, backend approval requests).
- `core:auth` unit tests still pass.

### Verification
- `gradlew.bat :apps:scalvs:assembleDebug :apps:scalvs:testDebugUnitTest :core:auth:testDebugUnitTest :apps:metatron:assembleDebug` → BUILD SUCCESSFUL.
- Installed on the attached device (14840705AJ005129) with `adb install -r`. Launched with monkey. Process is alive (pid 21905).
- logcat shows one non-fatal line from the app, `Invalid resource ID 0x00000000`, with no stack trace or crash. Not yet traced to a source. Check the launcher icon (none is set yet) and theme resources first.
- Not yet checked visually. No screenshot taken this round.

### Not built yet (remaining, in priority order)
1. Scalvs hardening: launcher icon, real agent backend behind `AgentFleet`, loading and error states, locate the resource-ID log line.
2. :apps:architect (execution workspace companion).
3. :apps:cumulus (storage, Cumulus ID, mail).
4. :apps:firmwallet (wallet, DEX, tokens) using core:wallet.
5. :apps:veil (Tor-first WebView shell). NO Amplitude.
6. :apps:fabric (messaging, voice/video UI stubs).
7. :apps:spectre (CRM client).
8. :apps:gnosis (exposure intelligence).
9. :apps:eidetic (consent-first identity tools). Consent screen before any personal data. NO raw Amplitude on identity data.
10. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
11. :apps:node (community Wi-Fi control).
12. :apps:throne (THRONE][OS launcher and settings test components).
13. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited.

## Round 3 — 2026-12-04 08:47 MSK (Europe/Moscow)

### Built
- **:apps:architect** (priority 3, execution workspace companion), package `com.infinitum.architect`, redirect `com.infinitum.architect://callback`, versionCode 7 / 0.2.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Tabs: Projects (progress per project), Board (stages Backlog, In progress, Review, Done; Next/Reopen; add item), Activity (newest-first log), Settings (account, issuer, analytics status, sign out).
  - `ExecutionBoard`: pure Kotlin flow rules. An item cannot enter Done while a blocker is not Done. Blank titles and self-blocks are rejected. Successful changes only are logged.
  - `DemoPlan`: fake projects and items only. No client or real company data.
- **settings.gradle.kts**: registers `:apps:architect`.

### Amplitude
- Same `core:analytics` seam as scalvs: 1.37.1, US region, page views and sessions only, key from `amplitude.apiKey` gradle property, no-op when blank. Same open item: check the 1.37.1 Configuration options explicitly.

### Tests
- `ExecutionBoardTest`: 14 tests, 0 failures.

### Verification
- `gradlew.bat :apps:architect:assembleDebug :apps:architect:testDebugUnitTest` → BUILD SUCCESSFUL.
- Device 14840705AJ005129 already had an older `com.infinitum.architect` (versionCode 6). The first install was refused as a downgrade. The app was NOT uninstalled. versionCode was raised to 7 and `adb install -r` succeeded.
- Launched with monkey (pid 22942 seen). The phone was locked behind the notification shade, so the UI was NOT visually verified. Needs a manual look on an unlocked device.

### Not built yet (remaining, in priority order)
1. Architect hardening: launcher icon, real backend behind `ExecutionBoard`, loading and error states, visual check on an unlocked device.
2. :apps:cumulus (storage, Cumulus ID, mail).
3. :apps:firmwallet (wallet, DEX, tokens) using core:wallet.
4. :apps:veil (Tor-first WebView shell). NO Amplitude.
5. :apps:fabric (messaging, voice/video UI stubs).
6. :apps:spectre (CRM client).
7. :apps:gnosis (exposure intelligence).
8. :apps:eidetic (consent-first identity tools). Consent screen before any personal data. NO raw Amplitude on identity data.
9. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
10. :apps:node (community Wi-Fi control).
11. :apps:throne (THRONE][OS launcher and settings test components).
12. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 4 — 2026-12-04 08:54 MSK (Europe/Moscow)

### Built
- **:apps:cumulus** (priority 4, Cumulus://Cloud storage and Cumulus ID), package `com.infinitum.cumulus`, redirect `com.infinitum.cumulus://callback`, versionCode 1 / 0.1.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Tabs: Files (folder browse, up one level, new folder), Activity (newest-first log), Settings (account, storage, issuer, sign out).
  - `DriveLibrary`: pure Kotlin file rules. Names required, trimmed, max 120 chars, no slash, unique per folder (case-insensitive), files cannot hold children, quota enforced, delete removes the subtree.
  - `DemoDrive`: fake folders and files only. No real user files are read.
- **settings.gradle.kts**: registers `:apps:cumulus`.

### Amplitude
- Same `core:analytics` seam as the other commercial apps (1.37.1, US region, page views and sessions only, key from `amplitude.apiKey`, no-op when blank). Same open item from round 1: check the 1.37.1 Configuration options explicitly.

### Tests
- `DriveLibraryTest`: 9 tests, 0 failures.

### Verification
- `gradlew.bat :apps:cumulus:assembleDebug :apps:cumulus:testDebugUnitTest` → BUILD SUCCESSFUL.
- Not installed or launched on the attached device this round. Visual check still needed.

### Not built yet (remaining, in priority order)
1. Cumulus hardening: launcher icon, real drive backend behind `DriveLibrary`, Mail tab, loading and error states, visual check.
2. Architect hardening: launcher icon, real backend behind `ExecutionBoard`, visual check on an unlocked device.
3. :apps:firmwallet (wallet, DEX, tokens) using core:wallet.
4. :apps:veil (Tor-first WebView shell). NO Amplitude.
5. :apps:fabric (messaging, voice/video UI stubs).
6. :apps:spectre (CRM client).
7. :apps:gnosis (exposure intelligence).
8. :apps:eidetic (consent-first identity tools). NO raw Amplitude on identity data.
9. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
10. :apps:node (community Wi-Fi control).
11. :apps:throne (THRONE][OS launcher and settings test components).
12. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 5 — 2026-12-04 09:01 MSK (Europe/Moscow)

### Built
- **:apps:firmwallet** (priority 5, wallet, DEX, tokens), package `com.infinitum.firmwallet`, redirect `com.infinitum.firmwallet://callback`, versionCode 1 / 0.1.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Tabs: Wallet (demo balances from core:wallet `FakeWalletRepository`), Swap (constant-product demo quote, 0.30% fee, refuses above 5% price impact), Tokens (watchlist add/remove), Settings (account, issuer, analytics status, sign out).
  - `WalletRules`: pure Kotlin. `quoteSwap` (refuses empty pool, bad amount, impact over 5%), `checkSend` (address format, fee must be covered), `isLikelyEvmAddress` (format only, no checksum). `TokenWatchlist`: trimmed/upper-cased, unique, max 12 chars, max 20 tokens.
  - Demo data only. No chain calls, no signing, no keys.

### Amplitude
- Same `core:analytics` seam as the other commercial apps (1.37.1, US region, page views and sessions only, key from `amplitude.apiKey`, no-op when blank). Same open item from round 1: check the 1.37.1 Configuration options explicitly.

### Tests
- `WalletRulesTest`: 12 tests, 0 failures.

### Verification
- `gradlew.bat :apps:firmwallet:assembleDebug :apps:firmwallet:testDebugUnitTest :apps:scalvs:testDebugUnitTest :apps:architect:testDebugUnitTest :apps:cumulus:testDebugUnitTest :core:auth:testDebugUnitTest` → BUILD SUCCESSFUL.
- Not installed or launched on a device this round. Visual check still needed.
- Fixed during the round: price impact was counting the pool fee (now measured against the post-fee input).

### Not built yet (remaining, in priority order)
1. Firmwallet hardening: launcher icon, real chain backend behind `WalletRepository`, send flow using `checkSend`, loading and error states, visual check.
2. Architect and Cumulus hardening (launcher icon, real backends, visual checks).
3. :apps:veil (Tor-first WebView shell). NO Amplitude.
4. :apps:fabric (messaging, voice/video UI stubs).
5. :apps:spectre (CRM client).
6. :apps:gnosis (exposure intelligence).
7. :apps:eidetic (consent-first identity tools). NO raw Amplitude on identity data.
8. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
9. :apps:node (community Wi-Fi control).
10. :apps:throne (THRONE][OS launcher and settings test components).
11. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 6 — 2026-12-04 09:08 MSK (Europe/Moscow)

### Built
- **:apps:veil** (priority 6, Tor-first browser shell on WebView), package `com.infinitum.veil`, redirect `com.infinitum.veil://callback`, versionCode 1 / 0.1.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Tabs: Browse (address bar, Go/Back/Reload, hardened WebView, inline start page), Privacy (Tor status, page rules, in-memory history with clear), Settings (account, issuer, "no analytics", sign out).
  - `VeilRules`: pure Kotlin. Typed input becomes https URL or search; http is upgraded to https; file, intent, javascript, content and credential-embedded URLs refused. `isAllowedNavigation` gates every page load in the WebView client.
  - `VeilHistory`: in-memory, newest first, bounded at 50, consecutive duplicates collapsed. Nothing written to disk.
  - WebView hardening: JavaScript on (needed for web pages), file and content access off, geolocation off, mixed content never allowed, third-party cookies off, no multiple windows.

### Honest limits
- **Tor routing is NOT active.** `VeilRules.torRoutingActive` is false and the Privacy screen says so. No Tor proxy or Orbot is wired in, so Veil makes no Tor guarantee in this build. Do not describe it as Tor-protected.
- No Amplitude or any analytics in this app (by rule: VEIL gets none). No camera, location, contacts or storage permissions.

### Tests
- `VeilRulesTest`: 14 tests, 0 failures.

### Verification
- `gradlew.bat :apps:veil:assembleDebug :apps:veil:testDebugUnitTest` → BUILD SUCCESSFUL.
- Not installed or launched on a device this round. Visual check and a real WebView browse test still needed.

### Not built yet (remaining, in priority order)
1. Veil: real Tor/SOCKS proxy wiring (WebView proxy via androidx.webkit ProxyController, Orbot integration), then flip `torRoutingActive` only when it is verified on a device.
2. Firmwallet hardening: launcher icon, real chain backend behind `WalletRepository`, send flow using `checkSend`, loading and error states, visual check.
3. Architect and Cumulus hardening (launcher icon, real backends, visual checks).
4. :apps:fabric (messaging, voice/video UI stubs).
5. :apps:spectre (CRM client).
6. :apps:gnosis (exposure intelligence).
7. :apps:eidetic (consent-first identity tools). NO raw Amplitude on identity data.
8. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
9. :apps:node (community Wi-Fi control).
10. :apps:throne (THRONE][OS launcher and settings test components).
11. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 7 — 2026-12-04 12:14 MSK (Europe/Moscow)

### Built
- **:apps:fabric** (secure messaging, voice and video UI stubs), package `com.infinitum.fabric`, redirect `com.infinitum.fabric://callback`, versionCode 1 / 0.1.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Tabs: Chats (conversation list newest first, thread view, composer), Calls (voice and video stub state machine), Settings (account, issuer, analytics status, sign out).
  - `FabricRules`: draft trimming, 2000-character limit, blank drafts refused. `Conversation.withOutgoing` clears unread on send.
  - `CallRules`: Idle → Ringing → Connected → Ended. Mute works only while connected. Camera works only on a connected video call.
  - `FakeFabricRepository`: in-memory demo conversations. Nothing is sent to a server.
  - Amplitude via the shared `core:analytics` seam: page views only, US region, no-op when the key is blank.

### Honest limits
- **Messages are NOT encrypted end to end** and do not leave the device. The Settings screen says so. Do not describe Fabric as secure messaging in this build.
- **Voice and video are UI stubs.** No RECORD_AUDIO or CAMERA permission is requested and nothing is captured.

### Tests
- `FabricRulesTest`: 8 tests, 0 failures.
- `CallRulesTest`: 8 tests, 0 failures.

### Verification
- `gradlew.bat :apps:fabric:assembleDebug :apps:fabric:testDebugUnitTest` → BUILD SUCCESSFUL (APK: apps/fabric/build/outputs/apk/debug/fabric-debug.apk).
- Not installed or launched on a device this round.

### Not built yet (remaining, in priority order)
1. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
2. Firmwallet hardening: launcher icon, real chain backend behind `WalletRepository`, send flow using `checkSend`, loading and error states, visual check.
3. Architect and Cumulus hardening (launcher icon, real backends, visual checks).
4. Fabric hardening: real transport behind `FabricRepository`, end-to-end encryption design review before any "secure" claim, real call signalling, launcher icon, device visual check.
5. :apps:spectre (CRM client).
6. :apps:gnosis (exposure intelligence).
7. :apps:eidetic (consent-first identity tools). NO raw Amplitude on identity data.
8. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
9. :apps:node (community Wi-Fi control).
10. :apps:throne (THRONE][OS launcher and settings test components).
11. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 8 — 2026-12-04 09:23 MSK (Europe/Moscow)

### Built
- **:apps:spectre** (CRM client), package `com.infinitum.spectre`, redirect `com.infinitum.spectre://callback`, versionCode 1 / 0.1.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Tabs: Pipeline (open pipeline and won totals, leads grouped by stage, advance / Won / Lost / Reopen actions), Contacts (search by name, company or email, add-lead form with validation), Settings (account, issuer, analytics status, sign out).
  - `SpectreRules`: pure Kotlin. Stages New → Contacted → Qualified → Proposal (open), Won / Lost (closed). Closed leads reopen only to Contacted. Money in cents (max $100,000,000.00). Email plausibility and case-insensitive duplicate check. Pipeline totals count open stages only.
  - `SpectreRepository` + `FakeSpectreRepository`: in-memory demo leads with a StateFlow. No CRM server, nothing sent anywhere.
  - Amplitude via the shared `core:analytics` seam: page views only, US region, no-op when the key is blank.
- **settings.gradle.kts**: registers `:apps:spectre`.

### Honest limits
- Demo data only. Adding a lead stays on the device and is lost on process death.
- No launcher icon yet (same as the other apps).

### Tests
- `SpectreRulesTest`: 14 tests, 0 failures.

### Verification
- `gradlew.bat :apps:spectre:assembleDebug :apps:spectre:testDebugUnitTest :apps:fabric:testDebugUnitTest :apps:metatron:assembleDebug` → BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; process alive. No AndroidRuntime fatal in logcat.
- Not visually verified on screen this round (no screenshot taken).

### Not built yet (remaining, in priority order)
1. Spectre hardening: launcher icon, real CRM backend behind `SpectreRepository`, persistence, visual check.
2. :apps:gnosis (exposure intelligence).
3. :apps:eidetic (consent-first identity tools). Consent screen before any personal data. NO raw Amplitude on identity data.
4. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
5. :apps:node (community Wi-Fi control).
6. :apps:throne (THRONE][OS launcher and settings test components).
7. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
8. Firmwallet, Architect, Cumulus, Fabric hardening (see round 7 list).
9. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 9 — 2026-12-04 09:30 MSK (Europe/Moscow)

### Built
- **:apps:gnosis** (exposure intelligence, own-accounts checklist), package `com.infinitum.gnosis`, redirect `com.infinitum.gnosis://callback`, versionCode 1 / 0.1.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Tabs: Overview (exposure score, tier, open findings by severity), Findings (to-fix queue, Start / Mark resolved / Reopen), Settings (account, breach-lookup consent switch, issuer, analytics status, sign out).
  - `GnosisRules`: pure Kotlin. Score starts at 100 and loses each open finding's severity weight (Low 2, Medium 5, High 10, Critical 20), clamped 0..100. Tiers: Strong >= 80, Fair >= 50, Exposed below. Resolved and risk-accepted findings cost nothing. Status cycles Open -> In progress -> Resolved -> Open.
  - Consent rule: breach lookups (which send an email address to a third-party index) need explicit consent AND sign-in. Local checks never need consent.
  - `GnosisRepository` + `FakeGnosisRepository`: in-memory demo findings with a StateFlow. Nothing is scanned and nothing is sent.
  - Amplitude via the shared `core:analytics` seam: page views only, US region, no-op when the key is blank.
- **settings.gradle.kts**: registers `:apps:gnosis`.

### Honest limits
- Demo findings only. No scanner and no breach index is connected. The score describes the demo list, not the person's real exposure.
- Breach-consent switch lives in memory and resets when the process ends. It is not persisted and no lookup runs yet.
- No launcher icon yet (same as the other apps).

### Tests
- `GnosisRulesTest`: 10 tests, 0 failures.

### Verification
- `gradlew.bat :apps:gnosis:assembleDebug :apps:gnosis:testDebugUnitTest` → BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; process alive (pid 25605); no FATAL EXCEPTION for com.infinitum.gnosis in the last 300 logcat lines.
- Not visually verified on screen this round (no screenshot taken).

### Not built yet (remaining, in priority order)
1. Gnosis hardening: launcher icon, real scanner and breach-index backends behind `GnosisRepository`, persist the consent decision, visual check.
2. :apps:eidetic (consent-first identity tools). Consent screen before any personal data. NO raw Amplitude on identity data.
3. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
4. :apps:node (community Wi-Fi control).
5. :apps:throne (THRONE][OS launcher and settings test components).
6. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
7. Firmwallet, Architect, Cumulus, Fabric, Spectre hardening (see round 7 and 8 lists).
8. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 10 — 2026-12-04 12:37 MSK (Europe/Moscow)

### Built
- **:apps:eidetic** (consent-first identity tools), package `com.infinitum.eidetic`, redirect `com.infinitum.eidetic://callback`, versionCode 1 / 0.1.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Consent first: after sign-in, the Consent screen is shown until every scope has an answer. Scopes: Camera, Contacts, Identity documents, Location. All start OFF. Answers are saved to app-private SharedPreferences.
  - Tabs: Identity (facts always masked), Tools (locked until the needed scope is allowed), Settings (change any scope, turn all off, sign out).
  - `EideticRules`: pure Kotlin. A tool with no required scope runs without consent. Other tools are blocked until their scope is explicitly allowed. Masking helpers for emails and identifiers.
  - Tool results are stubs. Nothing is captured, read from contacts, or uploaded.
  - Amplitude via the shared `core:analytics` seam: page views only (route names), US region, no-op when the key is blank. No identity data is sent.
- **settings.gradle.kts**: registers `:apps:eidetic`.

### Honest limits
- Demo identity facts only. No camera, contacts, or document capture is wired; tools report stub results.
- OS runtime permission prompts are not requested yet; consent is recorded inside the app only.
- No launcher icon yet (same as the other apps).

### Tests
- `EideticRulesTest`: 9 tests, 0 failures.

### Verification
- `gradlew.bat :apps:eidetic:assembleDebug :apps:eidetic:testDebugUnitTest` → BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; process alive (pid 26306); no FATAL EXCEPTION for com.infinitum.eidetic in logcat.
- Not visually verified on screen this round (no screenshot taken).

### Not built yet (remaining, in priority order)
1. Eidetic hardening: launcher icon, real identity backend behind `EideticRepository`, real camera/contacts consent-to-permission flow, visual check.
2. :apps:hrvst (camera-glasses capture review). NO Amplitude. Consent-first.
3. :apps:node (community Wi-Fi control).
4. :apps:throne (THRONE][OS launcher and settings test components).
5. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
6. Firmwallet, Architect, Cumulus, Fabric, Spectre, Gnosis hardening (see rounds 7–9 lists).
7. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 12 — 2026-12-04 13:02 MSK (Europe/Moscow)

### Built
- **:apps:hrvst** (camera-glasses capture review), package `com.infinitum.hrvst`, redirect `com.infinitum.hrvst://callback`, versionCode 1 / 0.1.0.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Consent first: after sign-in, the Consent screen is shown until every scope has an answer. Scopes: Glasses camera, Microphone, Location. All start OFF. Answers are saved to app-private SharedPreferences.
  - Tabs: Review (filter All/New/Keep/Discard, Keep and Discard actions), Capture (blocked with an on-screen reason until Glasses camera is allowed; stub photo and clip buttons), Settings (per-scope switches, turn all off, account, issuer, sign out).
  - `HrvstRules`: pure Kotlin. Capture needs Glasses camera consent. Place text is dropped unless Location is allowed. Review filters, status changes, counts, duration format.
  - `CaptureRepository` + `FakeCaptureRepository`: in-memory demo captures. Nothing is captured, recorded, located or uploaded.
  - No analytics at all (no Amplitude), per the rule for HRVST.
- **settings.gradle.kts**: registers `:apps:hrvst`.

### Honest limits
- Demo captures only. No glasses, microphone or location are connected; capture buttons add stub entries in memory.
- No OS runtime permission prompts yet (no CAMERA, RECORD_AUDIO or location permission is declared). Consent is recorded inside the app only.
- Consent is stored, but the Capture screen does not read it from the OS yet.
- No launcher icon yet (same as the other apps).
- CUMULUS_CLIENT_ID is `hrvst-android`. Confirm that client is registered at id.cumuluscloud.app before real sign-in works.

### Tests
- `HrvstRulesTest`: 11 tests, 0 failures.

### Verification
- `gradlew.bat :apps:hrvst:assembleDebug :apps:hrvst:testDebugUnitTest` → BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; process alive (pid 27990); no FATAL EXCEPTION for com.infinitum.hrvst in logcat.
- Not visually verified on screen this round (no screenshot taken).

### Not built yet (remaining, in priority order)
1. Hrvst hardening: launcher icon, real glasses/microphone/location backends behind `CaptureRepository`, OS permission flow tied to consent, visual check.
2. :apps:node (community Wi-Fi control).
3. :apps:throne (THRONE][OS launcher and settings test components).
4. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
5. Firmwallet, Architect, Cumulus, Fabric, Spectre, Gnosis, Eidetic hardening (see rounds 7–10 lists).
6. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 13 — 2026-12-04 10:09 MSK (Europe/Moscow)

### Built
- **:apps:node** (community Wi-Fi control), package `com.infinitum.node`, redirect `com.infinitum.node://callback`, versionCode 1 / 0.1.0, CUMULUS_CLIENT_ID `node-android`.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - Consent first: after sign-in, the Consent screen is shown until both scopes have an answer. Scopes: Nearby Wi-Fi, Share my network. All start OFF. Answers saved to app-private SharedPreferences.
  - Tabs: Nearby (community networks, strongest first; empty until Nearby Wi-Fi is allowed), Share (sharing switch refused without consent; guest slider 1-10; cap slider 1-100 Mbps; fair-share planning figure; withdrawing consent turns sharing off), Settings (per-scope switches, turn all off, account, issuer, sign out).
  - `NodeRules`: pure Kotlin. Consent gates, clamping, fair share, signal labels, ordering.
  - `NodeRepository` + `FakeNodeRepository`: in-memory demo networks and sharing state. No radio scan, nothing broadcast.
  - Amplitude via the shared `core:analytics` seam: page views (route names) only, US region, no-op when the key is blank.
- **settings.gradle.kts**: registers `:apps:node`.

### Honest limits
- Demo networks only. No Wi-Fi scanner, no network sharing backend. Sharing state lives in memory and resets when the process ends.
- No OS runtime permission prompts (no location, Wi-Fi state or nearby-devices permission declared yet).
- No launcher icon yet (same as the other apps).

### Tests
- `NodeRulesTest`: 10 tests, 0 failures.

### Verification
- `gradlew.bat :apps:node:assembleDebug :apps:node:testDebugUnitTest` → BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; process alive (pid 28949); no FATAL EXCEPTION for com.infinitum.node in recent logcat.
- Not visually verified on screen this round (no screenshot taken).

### Not built yet (remaining, in priority order)
1. Node hardening: launcher icon, real Wi-Fi scan behind `NodeRepository` tied to the Nearby Wi-Fi scope, persisted sharing settings, visual check.
2. :apps:throne (THRONE][OS launcher and settings test components).
3. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
4. Firmwallet, Architect, Cumulus, Fabric, Spectre, Gnosis, Eidetic, Hrvst hardening (see rounds 7–12 lists).
5. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 14 — 2026-12-04 10:29 MSK (Europe/Moscow)

### Built
- **:apps:throne** (THRONE][OS test components, commercial only), package `com.infinitum.throne`, redirect `com.infinitum.throne://callback`, versionCode 1 / 0.1.0, CUMULUS_CLIENT_ID `throne-android`.
  - Sign-in gate via core:auth (Cumulus ID, "Create a Cumulus ID" in the same flow). Issuer configurable. No app passcode.
  - No consent gate: this build collects no personal data.
  - Tabs: Home (grid of commercial Infinitum tiles; opens an app only when its package is installed, otherwise shows "Not installed"), Settings (per-tile show/hide, VPN preference switch recorded only, sign out), About (what the build is and is not).
  - `ThroneRules`: pure Kotlin. Catalog of commercial packages only, visibility filter, launchable check, grid columns, hide/show toggle, honest VPN status line.
  - `ThroneSettingsStore`: app-private SharedPreferences for hidden tiles and the VPN preference.
  - NOT a launcher: no HOME intent-filter, so it is never offered as the default home screen. Package visibility via explicit `<package>` queries.
  - Amplitude via the shared `core:analytics` seam: page views (route names) only, US region, no-op when the key is blank.
- **settings.gradle.kts**: registers `:apps:throne`.

### Honest limits
- Tiles are a demo grid. No device-wide settings are read or changed. The VPN switch is a stored preference only.
- Not a launcher. Setting it as the default home screen would need a HOME intent-filter, which is deliberately not added yet.
- No launcher icon yet (same as the other apps).
- Military and defense products are excluded from the catalog. The ^KETER material in throne-os was read as a reference only and nothing was copied.

### Tests
- `ThroneRulesTest`: 8 tests, 0 failures (catalog is commercial-only, unique ids and packages, hidden filter, launchable check, grid columns, toggle, unknown id ignored, VPN line never claims enforcement).

### Verification
- `gradlew.bat :apps:throne:assembleDebug :apps:throne:testDebugUnitTest` → BUILD SUCCESSFUL. Unit tests: tests=8 failures=0 errors=0.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; process alive (pid 30667); no FATAL EXCEPTION for com.infinitum.throne in logcat.
- Not visually verified on screen this round (no screenshot taken).

### Not built yet (remaining, in priority order)
1. Throne hardening: launcher icon, sign-in visual check, real installed-app refresh on resume.
2. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
3. Firmwallet, Architect, Cumulus, Fabric, Spectre, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7–13 lists).
4. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 15 — 2026-12-04 13:36 MSK (Europe/Moscow)

### Built
- **:apps:throne hardening** (THRONE][OS test components, commercial only).
  - Adaptive launcher icon: `mipmap-anydpi-v26/ic_launcher` and `ic_launcher_round` (ink crown mark with an accent stem on the Infinitum paper background). Referenced from the manifest as `android:icon` and `android:roundIcon`. Still not a HOME launcher; no HOME intent-filter was added.
  - Installed-app check now refreshes on every ON_RESUME (`LifecycleEventEffect`), so an app installed or removed elsewhere shows up when Throne returns to the foreground. The check is one shared helper, `installedCatalogPackages`.
- Colors `ink` and `accent` added to `res/values/colors.xml` (values taken from the design system tokens).

### Honest limits
- Launcher icon is a simple vector placeholder, not final brand art.
- Refresh runs on resume only. It does not listen for package install/remove broadcasts.
- No unit test was added for the resume refresh: it is Compose lifecycle wiring, not pure logic. `ThroneRules` is unchanged.

### Tests
- `ThroneRulesTest`: 8 tests, 0 failures, 0 errors (unchanged).

### Verification
- `gradlew.bat :apps:throne:assembleDebug :apps:throne:testDebugUnitTest` → BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; pid 31260 alive; 0 FATAL EXCEPTION lines for com.infinitum.throne in the last 300 logcat lines. `com.infinitum.metatron` still installed.
- Visual check NOT done: the device was on the lock screen (PIN required), so the screen could not be inspected. Needs an unlocked device for a visual check of the sign-in and Home screens and of the new icon.

### Not built yet (remaining, in priority order)
1. Throne: visual check of sign-in and Home on an unlocked device; refresh on package install/remove broadcasts if wanted.
2. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
3. Firmwallet, Architect, Cumulus, Fabric, Spectre, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7–13 lists).
4. Shared follow-up: move metatron onto `AndroidSessionStore`.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared. Lock screen not bypassed.

## Round 16 — 2026-12-04 10:44 MSK (Europe/Moscow)

### Built
- **:apps:metatron session store** moved onto the shared `AndroidSessionStore` from `core:auth` (the "move metatron onto AndroidSessionStore" follow-up). The private `PrefsSessionStore` copy in `MetatronContainer.kt` was removed.
  - Same `cumulus_session` SharedPreferences file and same key names, so an existing Metatron sign-in survives the change. No data migration needed.
  - No behavior change: sign-in still goes through `core:auth` (Cumulus ID, PKCE, Custom Tabs), tokens stay app-private.

### Tests
- `:apps:metatron` has no unit-test sources yet (`NO-SOURCE`), so `testDebugUnitTest` passes trivially. This round adds no new tests.

### Verification
- `gradlew.bat :apps:metatron:assembleDebug :apps:metatron:testDebugUnitTest` → BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; pid 32013 alive; 0 FATAL EXCEPTION lines for com.infinitum.metatron in the last 300 logcat lines.
- Visual check NOT done (no screenshot taken).

### Not built yet (remaining, in priority order)
1. Throne: visual check of sign-in and Home on an unlocked device; refresh on package install/remove broadcasts if wanted.
2. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
3. Firmwallet, Architect, Cumulus, Fabric, Spectre, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7–13 lists).
4. Metatron: add unit tests for the session-store wiring (none exist yet).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 17 — 2026-12-04 11:02 MSK (Europe/Moscow)

### Built
- **:apps:metatron pure logic** moved into `MetatronRules.kt` (no Compose, no Android): demo command catalog, `toggleRunning` (flips only the target id, unknown id leaves the list unchanged), `actionLabel` and `statusLabel`. `MetatronCommand` moved here too.
- `MetatronScreens.kt` now calls `MetatronRules`. The Commands tap-to-toggle keeps the same behavior (replace list, same order). Dashboard counts read `MetatronRules.demoCommands`.
- `apps/metatron/build.gradle.kts`: adds `testImplementation(libs.junit)`.

### Tests
- `MetatronRulesTest`: 9 tests, 0 failures, 0 errors. Covers unique ids, non-blank titles, no military/defense terms in the demo catalog, toggle flips only the target, toggle twice restores the list, order kept, unknown id unchanged, labels, unique route paths, tabs exclude SignIn.

### Verification
- `gradlew.bat :apps:metatron:assembleDebug :apps:metatron:testDebugUnitTest` → BUILD SUCCESSFUL (the first compile failed on two leftover `demoCommands` references in DashboardScreen; fixed and rebuilt).
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). Launched with monkey; pid 1113; 0 FATAL EXCEPTION lines for com.infinitum.metatron in the last 300 logcat lines.
- **Visual check NOT done.** The device is still on the lock screen (`isKeyguardShowing=true`), so the Commands toggle was not tapped on screen. Needs an unlocked device.

### Not built yet (remaining, in priority order)
1. Throne: visual check of sign-in and Home on an unlocked device.
2. Metatron: visual check of the Commands toggle and Dashboard counts on an unlocked device. Session-store wiring still has no JVM test (`AndroidSessionStore` needs a Context; would need Robolectric or an interface seam).
3. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
4. Firmwallet, Architect, Cumulus, Fabric, Spectre, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7–13 lists).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared. Lock screen not bypassed.

## Round 18 — 2026-12-04 11:09 MSK (Europe/Moscow)

### Built
- **:apps:cumulus Mail tab** (Cumulus mail was in the brief but had no screen).
  - `MailLibrary.kt`: pure Kotlin rules. Inbox is newest first and hides archived mail. Reading marks a message as read. Archive keeps the message. Sending validates the recipient, subject and body, then only records the draft in a local Sent list. No network call.
  - `MailScreen.kt`: inbox with unread count, message detail with Back and Archive, and a Compose form with inline validation errors.
  - `CumulusRoot.kt`: Mail tab added between Files and Activity. `CumulusContainer.kt` exposes `mail`.
  - Demo mailbox only (`DemoMail`), with no real account and no military terms.

### Tests
- `MailLibraryTest`: 11 tests, 0 failures, 0 errors.
- `DriveLibraryTest`: 9 tests, unchanged and still green.

### Verification
- `gradlew.bat :apps:cumulus:assembleDebug :apps:cumulus:testDebugUnitTest` → BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with `adb install -r` (no uninstall, no data clear). 0 FATAL EXCEPTION lines for com.infinitum.cumulus in the last 300 logcat lines.
- **Visual check NOT done.** The device is still on the lock screen (`isKeyguardShowing=true`), so the Mail tab was not seen on screen.

### Honest limits
- Sending does not reach any server. "Sent" is a local list and is not shown on screen yet.
- Tapping the Mail tab has not been exercised on a device.
- Cumulus sign-in and Cumulus ID wiring are unchanged this round.

### Not built yet (remaining, in priority order)
1. Throne and Metatron: visual check on an unlocked device (still pending from rounds 15 and 17).
2. Cumulus: show the Sent list, and a visual check of the Mail tab.
3. Veil: real Tor/SOCKS proxy wiring, then flip `torRoutingActive` only when verified on a device.
4. Firmwallet, Architect, Fabric, Spectre, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7–13 lists).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no `local.properties`. Existing reference repos not edited. No installed app uninstalled or data cleared. Lock screen not bypassed.

## Round 19 - 2026-12-04 14:33 MSK (Europe/Moscow)

### Built
- **:apps:cumulus Mail: Sent list.** The Mail tab now has a "Sent (n)" button next to Compose. It opens a read-only list of messages recorded on this device (subject and recipient), with a Back button.
  - Sent mail never appears in the inbox, and archiving an inbox message does not touch Sent.
  - Still no network call. The list says so on screen.

### Tests
- MailLibraryTest: 12 tests, 0 failures, 0 errors. New: sentMailStaysOutOfInboxAndIsNotAffectedByArchive.
- DriveLibraryTest: 9 tests, unchanged and green.

### Verification
- gradlew.bat :apps:cumulus:assembleDebug :apps:cumulus:testDebugUnitTest -> BUILD SUCCESSFUL.
- Installed on device 14840705AJ005129 with db install -r (no uninstall, no data clear). Launched with monkey; 0 FATAL EXCEPTION lines for com.infinitum.cumulus in the last 300 logcat lines.
- **Visual check NOT done.** The device is still on the lock screen (isKeyguardShowing=true), so the Sent button and list were not seen on screen. Needs an unlocked device.

### Not built yet (remaining, in priority order)
1. Visual check on an unlocked device: Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list (pending from rounds 15, 17, 18).
2. Veil: real Tor/SOCKS proxy wiring, then flip 	orRoutingActive only when verified on a device.
3. Firmwallet, Architect, Fabric, Spectre, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7-13 lists).
4. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. Lock screen not bypassed.

## Round 20 - 2026-12-04 11:38 MSK (Europe/Moscow)

### Built
- **:apps:spectre win rate.** `SpectreRules.winRatePercent` = won / closed (Won + Lost), rounded to the nearest whole percent. Returns null when nothing has closed, so the Pipeline shows an em dash instead of a fake 0%.
- Pipeline screen: third metric card "Win rate" with the count of closed deals as caption.

### Tests
- SpectreRulesTest: 15 tests, 0 failures, 0 errors. New: winRateUsesClosedDealsOnly (no closed deals gives null, 2 of 3 closed gives 67%, all won gives 100%, all lost gives 0%).

### Verification
- `gradlew.bat :apps:spectre:assembleDebug :apps:spectre:testDebugUnitTest` -> BUILD SUCCESSFUL.
- **Not installed or viewed on device.** Device 14840705AJ005129 is still on the lock screen (isKeyguardShowing=true), so the new card was not seen on screen. Lock screen not bypassed.

### Not built yet (remaining, in priority order)
1. Visual check on an unlocked device: Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre Pipeline win-rate card (pending from rounds 15, 17, 18, 19, 20).
2. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
3. Firmwallet, Architect, Fabric, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7-13 lists).
4. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. Lock screen not bypassed.

## Round 21 - 2026-12-04 MSK (Europe/Moscow)

### Built
- **:apps:firmwallet Send form (review only).** The Wallet tab has a "Send ETH" button that opens an inline form: amount, recipient 0x address, and "Review send". It runs the existing `WalletRules.checkSend` with a demo network fee of 0.0021 ETH and shows either the refusal reason or the amount left after the fee.
  - Nothing is signed, broadcast or stored. The form says so on screen.
  - Demo ETH balance comes from `core:wallet` `FakeWalletRepository`.

### Tests
- WalletRulesTest: 15 tests, 0 failures. New (3): exact-balance send leaves zero, zero/NaN/negative amounts refused, negative fee refused.

### Verification
- `gradlew.bat :apps:firmwallet:assembleDebug :apps:firmwallet:testDebugUnitTest` -> BUILD SUCCESSFUL.
- **Not installed or viewed on device this round.** The send form was not seen on screen.

### Not built yet (remaining, in priority order)
1. Visual check on an unlocked device (Throne, Metatron, Cumulus Mail and Sent, Spectre win rate, Firmwallet Send).
2. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
3. Architect, Fabric, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7-13 lists).
4. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 22 - 2026-12-04 14:48 MSK (Europe/Moscow)

### Built
- **:apps:architect board: remove item.** ExecutionBoard.removeItem deletes a work item and logs it. It is refused, with the names of the dependants, while another item still waits on it, so no wait points at a missing item. Pure Kotlin rule; no UI change this round.

### Tests
- ExecutionBoardTest: 18 tests, 0 failures, 0 errors. New: removal logs and deletes, refused while a dependant waits, unknown id refused, dependant removed first then blocker succeeds.

### Verification
- `gradlew.bat :apps:architect:assembleDebug :apps:architect:testDebugUnitTest --offline` -> exit 0.
- Not installed on device this round.

### Not built yet (remaining, in priority order)
1. Architect: wire removeItem into the board screen with a Remove action and a visible refusal message.
2. Visual check on an unlocked device (Throne, Metatron, Cumulus Mail and Sent, Spectre win rate, Firmwallet Send, Architect).
3. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
4. Fabric, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7-13 lists).
5. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 23 - 2026-12-04 MSK (Europe/Moscow)

### Built
- **:apps:architect board: Remove action.** Each board row now has a "Remove" button next to Next/Reopen. It calls `ExecutionBoard.removeItem`; a refusal (other items still wait on the item) shows the dependant names in the existing red message line. A successful removal clears that message. No new rules: the refusal logic was added in round 22.

### Tests
- ExecutionBoardTest: 18 tests, 0 failures (unchanged this round; the removal rules were already covered in round 22).

### Verification
- `gradlew.bat :apps:architect:assembleDebug :apps:architect:testDebugUnitTest --offline` -> BUILD SUCCESSFUL.
- Device 14840705AJ005129 was unlocked this round. `adb install -r` of the architect debug APK succeeded (no uninstall, no data clear). Launched with monkey; pid 6172 alive; no AndroidRuntime fatal for architect in recent logcat.
- Screenshot shows the Cumulus ID sign-in gate ("Sign in with Cumulus ID" / "Create a Cumulus ID"). **The Board screen and the new Remove button were NOT seen on screen**: the board sits behind sign-in, and no Cumulus ID sign-in was attempted.

### Honest limits
- The Remove refusal message has not been exercised on a device. Covered only by the pure-Kotlin rule tests.

### Not built yet (remaining, in priority order)
1. Visual check on an unlocked device, after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send.
2. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
3. Fabric, Gnosis, Eidetic, Hrvst, Node hardening (see rounds 7-13 lists).
4. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. Lock screen not bypassed. No Cumulus ID account created or signed into.

## Round 24 - 2026-12-04 15:00 MSK (Europe/Moscow)

### Built
- **:apps:node sharing settings persist.** Sharing on/off, guest count and bandwidth cap are saved to app-private SharedPreferences (`node_sharing`) on every change and loaded at launch. Values are clamped on load.
  - A saved "sharing on" comes back ON only while the Share my network consent is still allowed (`NodeRules.restoreSharing`). Stored state never bypasses consent; withdrawing consent still turns sharing off.
  - `FakeNodeRepository` takes the initial settings and a persist callback. `NodeContainer` wires `SharedPrefsNodeSharingStore`.

### Tests
- NodeRulesTest: 12 tests, 0 failures. New (2): saved sharing-on needs Share consent; restored values are clamped.

### Verification
- `gradlew.bat :apps:node:assembleDebug :apps:node:testDebugUnitTest --offline` -> BUILD SUCCESSFUL.
- Not installed or viewed on device this round.

### Not built yet (remaining, in priority order)
1. Node hardening: real Wi-Fi scan behind `NodeRepository` tied to the Nearby Wi-Fi scope, runtime permission prompts, launcher icon, visual check.
2. Visual check on an unlocked device (Throne, Metatron, Cumulus Mail and Sent, Spectre win rate, Firmwallet Send, Architect Board Remove, Node sharing persistence).
3. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists).
5. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared.

## Round 25 - 2026-12-04 15:20 MSK (Europe/Moscow)

### Built
- **:apps:node runtime permissions for a Wi-Fi scan.** New pure rules in `NodePermissions`: Android 13+ asks for `NEARBY_WIFI_DEVICES`, Android 8-12 asks for `ACCESS_FINE_LOCATION`. Nothing is requested unless Nearby Wi-Fi consent is allowed. Only the missing permissions are requested.
- **Nearby screen:** when Nearby Wi-Fi is allowed and a permission is missing, a button "Allow Wi-Fi scan permission" calls the system prompt. Permission state is re-read after each answer.
- **Manifest:** `ACCESS_WIFI_STATE`; `ACCESS_FINE_LOCATION` (maxSdk 32); `NEARBY_WIFI_DEVICES` with `neverForLocation`. The comment now says these are requested only after consent, and no scan runs yet.

### Tests
- NodePermissionsTest: 5 tests, 0 failures (API 33+ vs 26-32 permission choice, no request before consent, only missing permissions requested, ready only with consent and grant).
- NodeRulesTest: 12 tests, 0 failures (unchanged).

### Verification
- `gradlew.bat :apps:node:assembleDebug :apps:node:testDebugUnitTest --offline` -> BUILD SUCCESSFUL.
- Device 14840705AJ005129: `adb install -r` of node-debug.apk succeeded (no uninstall, no data clear). Launched; pid 7664 alive; no AndroidRuntime fatal for node in recent logcat. Screenshot shows the Cumulus ID sign-in gate.

### Honest limits
- The new permission button has NOT been seen on screen. It sits behind Cumulus ID sign-in and the consent screen, and no sign-in was attempted (no account created or signed into).
- No real Wi-Fi scan runs. The list is still demo data.

### Not built yet (remaining, in priority order)
1. Node hardening: real Wi-Fi scan behind `NodeRepository` (permissions are now in place), launcher icon, visual check of the permission prompt after sign-in and consent.
2. Visual check on an unlocked device, after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send, Node sharing persistence and Wi-Fi permission button.
3. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists).
5. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. Lock screen not bypassed. No Cumulus ID account created or signed into.

## Round 26 - 2026-12-04 MSK (Europe/Moscow)

### Built
- **:apps:node real Wi-Fi scan behind NodeRepository.** `WifiNodeRepository` replaces the demo list. `rescan()` scans only when `NodePermissions.scanReady` is true (Nearby Wi-Fi consent allowed and the Android permission granted); otherwise the list is cleared. Sharing is delegated to the existing `FakeNodeRepository`, unchanged.
- `AndroidWifiScanSource` calls WifiManager `startScan` and reads `scanResults`. A `SecurityException` gives an empty list.
- `WifiScanRules` (pure): band from frequency (2.4 / 5 / 6 GHz, else "Other band"), security from capability string, hidden and blank names dropped, same-name access points collapsed to the strongest.
- Manifest adds `CHANGE_WIFI_STATE` (normal permission, needed for `startScan`).
- Nearby screen copy: "Rescan" replaces "Rescan (demo)"; the demo-only line is gone.

### Tests
- NodeScanRulesTest: 5 tests, 0 failures.
- WifiNodeRepositoryTest: 6 tests, 0 failures (no scan without consent, mapping, SecurityException, consent withdrawal clears list, sharing delegation).
- NodePermissionsTest 5 and NodeRulesTest 12 still pass. Node total: 28 tests, 0 failures.

### Verification
- `gradlew.bat :apps:node:assembleDebug :apps:node:testDebugUnitTest --offline` -> BUILD SUCCESSFUL.
- **Not installed or run on a device this round.** The real scan path is untested on hardware.

### Honest limits
- On Android 13+ the scan may return fewer results (location-derived data is excluded).
- `startScan` is throttled by Android; then the last cached results are shown.
- The launcher icon and the permission prompt visual check are still open.

### Not built yet (remaining, in priority order)
1. Node: launcher icon; visual check of the permission button and Rescan on an unlocked device.
2. Visual check on an unlocked device after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send, Node sharing persistence and Wi-Fi scan.
3. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists).
5. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 27 - 2026-12-04 12:28 MSK (Europe/Moscow)

### Built
- **Launcher icons for 12 apps.** Every app except Throne had no `android:icon`, so each showed the Android default. Added to architect, cumulus, eidetic, fabric, firmwallet, gnosis, hrvst, metatron, node, scalvs, spectre and veil: `ic_launcher_background.xml` (paper #F7F5F0), `ic_launcher_foreground.xml` (ink bar and blue accent dot), and adaptive `mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml`. Manifests reference them with `android:icon` and `android:roundIcon`.
- The mark is placeholder geometry, not a product logo. Replace it when Infinitum brand artwork is supplied.
- Throne's existing icon was left unchanged. No Kotlin or behaviour changes.

### Tests
- `:apps:*:testDebugUnitTest` for all 12 touched modules: BUILD SUCCESSFUL (no test changes).

### Verification
- `gradlew.bat --offline` `:apps:{architect,cumulus,eidetic,fabric,firmwallet,gnosis,hrvst,metatron,node,scalvs,spectre,veil}:assembleDebug` -> BUILD SUCCESSFUL.
- Device 14840705AJ005129: `adb install -r` of node-debug.apk and metatron-debug.apk -> Success (no uninstall, no data clear). Metatron launched and shows its Cumulus ID sign-in gate (screenshot taken).
- **Honest limit:** the new launcher icons for Node and Metatron were not found on the home screen page that was captured. The visible apps there (Eidetic, Gnosis, HRVST, Cumulus) still show the old default icon because those builds were not reinstalled this round. Icon appearance on a launcher is therefore not yet confirmed.

### Not built yet (remaining, in priority order)
1. Visual check of the new launcher icons on the home screen (Node and Metatron, after reinstalling the other apps with `adb install -r`).
2. Visual check on an unlocked device after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send, Node sharing persistence and Wi-Fi scan.
3. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists).
5. Metatron session-store wiring test (needs Robolectric or an interface seam).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 29 - 2026-12-04 15:55 MSK (Europe/Moscow)

Note: no Round 28 entry exists in this file; this is the next round number from the run brief.

### Built
- **core:auth: expired stored sessions no longer count as signed in at startup.** `CumulusIdAuth` used to trust any stored session when the app opened, so an expired token showed the app as signed in until a call failed. Now a stored session is restored only while `expiresAtMillis` is in the future; otherwise the app starts `SignedOut` and the sign-in gate asks for Cumulus ID again. The stored value is not cleared, and no passcode or password path was added.
- Every sign-in app (metatron, scalvs, architect, cumulus, firmwallet, veil, fabric, spectre, gnosis, eidetic, hrvst, node, throne) picks this up through the shared `core:auth` module.

### Tests
- `CumulusIdAuthTest`: 2 new tests (`validStoredSessionIsRestoredAtStartup`, `expiredStoredSessionStartsSignedOut`). Existing tests unchanged. `:core:auth:testDebugUnitTest` passes.
- `:apps:{all 13 apps}:assembleDebug` and `:apps:{all 13 apps}:testDebugUnitTest` plus `:core:auth:testDebugUnitTest`: BUILD SUCCESSFUL (`--offline`).

### Verification
- Device 14840705AJ005129: `adb install -r` of `metatron-debug.apk` returned Success (no uninstall, no data clear). Metatron launched; pid 10318 alive; no AndroidRuntime fatal for metatron in the recent logcat. Screenshot shows the Cumulus ID sign-in gate ("Sign in with Cumulus ID" and "Create a Cumulus ID").
- **Honest limit:** the expired-session path was verified by unit test only. Not tested on the device, because that needs a real signed-in Cumulus ID session, which was not created.

### Not built yet (remaining, in priority order)
1. Visual check of the new launcher icons on the home screen (Node and Metatron, after reinstalling the other apps with `adb install -r`).
2. Visual check on an unlocked device after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send, Node sharing persistence and Wi-Fi scan.
3. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists).
5. Metatron session-store wiring test (needs Robolectric, or an interface seam around `MetatronContainer`).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 30 - 2026-12-04 13:11 MSK (Europe/Moscow)

Note: this round closes remaining item 5 from Round 29 (Metatron session-store wiring test).

### Built
- **Metatron: sign-in wiring moved behind a testable seam.** `MetatronAuthWiring` (new, pure Kotlin) builds the `CumulusIdAuth` used by `MetatronContainer`: same issuer, client id `metatron-android`, redirect `com.infinitum.metatron://callback` and the same `cumulus_session` prefs name, so existing sessions survive. `MetatronContainer` now calls it. No behaviour or UI change.

### Tests
- `MetatronAuthWiringTest` (7 new JVM tests): a stored session still valid restores signed in; an expired one starts signed out and is not deleted; an empty store starts signed out; sign-out clears the persisted session; the sign-in URL carries `client_id=metatron-android`, `screen_hint=signup` and S256; the prefs name and redirect URI are pinned (the redirect matches the manifest `callback` intent filter).
- `MetatronRulesTest`: 9 tests, unchanged, passing.

### Verification
- `gradlew.bat --offline :apps:metatron:testDebugUnitTest :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL. Metatron test results: 7 + 9 tests, 0 failures, 0 errors.
- No device install this round.

### Not built yet (remaining, in priority order)
1. Visual check of the new launcher icons on the home screen (Node and Metatron, after reinstalling the other apps with `adb install -r`).
2. Visual check on an unlocked device after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send, Node sharing persistence and Wi-Fi scan.
3. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists).
5. Same seam for the other sign-in apps where Round 29 restore/expiry behaviour is not yet tested through the app's own wiring.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 31 - 2026-12-04 13:17 MSK (Europe/Moscow)

Note: the Round 29 and 30 timestamps above read later than this entry; this is the clock time when the round was committed.

### Built
- **Same testable sign-in seam for the 12 remaining sign-in apps** (follow-up to Round 30). Each app now has `<App>AuthWiring` (pure Kotlin, no Android types): same issuer/client id/redirect pattern as before, the same session prefs name, and `create(...)` that builds `CumulusIdAuth`. The app's `<App>Container` calls it. Apps: architect, cumulus, eidetic, fabric, firmwallet, gnosis, hrvst, node, scalvs, spectre, throne, veil.
- No behaviour, UI or prefs-name change. Session prefs names are pinned by tests so existing sessions survive.
- Metatron was already done in Round 30 and is not touched.

### Tests
- `<App>AuthWiringTest` in each of the 12 apps, 7 JVM tests each (84 total): valid stored session restores signed in; expired stored session starts signed out and is not deleted; empty store starts signed out; sign-out clears the persisted session; sign-in URL uses signup hint and S256; session prefs name pinned; redirect URI pinned and equal to the container's `REDIRECT_URI`.
- `gradlew.bat --offline :apps:{12 apps}:testDebugUnitTest`: BUILD SUCCESSFUL, 7 tests / 0 failures / 0 errors in every app's wiring test.
- `gradlew.bat --offline :apps:{12 apps}:assembleDebug`: BUILD SUCCESSFUL.

### Findings (not changed)
- **Throne's Cumulus client id is `node-android`.** `apps/throne/build.gradle.kts` sets `CUMULUS_CLIENT_ID` to `"node-android"`, which looks like a copy-paste from Node. Throne's sign-in therefore asks Cumulus ID for the Node client. Fixing it needs a `throne-android` client registered on id.cumuluscloud.app first, so it was left as is.

### Verification
- No device install this round.

### Not built yet (remaining, in priority order)
1. Visual check of the new launcher icons on the home screen (Node and Metatron, after reinstalling the other apps with `adb install -r`).
2. Visual check on an unlocked device after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send, Node sharing persistence and Wi-Fi scan.
3. Veil: real Tor/SOCKS proxy wiring, then flip torRoutingActive only when verified on a device.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists).
5. Confirm or register `throne-android` as a Cumulus ID client, then set Throne's client id (see Findings).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 32 - 2026-12-04 13:22 MSK (Europe/Moscow)

### Built
- **Veil: Tor proxy seam (policy only, no routing).** `VeilProxyPolicy.kt` (pure Kotlin): `VeilProxyEndpoint` accepts loopback hosts only (`127.0.0.1`, `localhost`) and a port 1-65535; `VeilProxyPolicy.parse` takes "host:port" and refuses schemes, credentials, paths, remote hosts and bad ports; `torRoutingReportable(endpoint, verifiedOnDevice)` is true only when an endpoint exists AND a device check has verified it. Default endpoint is Orbot's HTTP tunnel `127.0.0.1:8118`.
- Nothing is wired into the WebView. `VeilRules.torRoutingActive` is still `false` and the Privacy screen still says "Not active in this build".

### Finding (affects the next step)
- **WebView cannot use a SOCKS proxy.** Orbot's SOCKS port (9050) cannot be applied through WebView's proxy override. The viable route is Orbot's HTTP tunnel (8118) through `androidx.webkit` `ProxyController.setProxyOverride`.
- `androidx.webkit` is **not in `gradle/libs.versions.toml`**. Adding it needs a dependency download, which this offline round did not do. Adding it is the next Veil step.

### Tests
- `VeilProxyPolicyTest`: 8 new JVM tests (loopback parse, localhost case, remote refused, scheme/credential/path refused, bad ports refused, Orbot default, routing needs endpoint AND device verification, app still reports Tor inactive). All pass.
- `gradlew.bat --offline :apps:veil:testDebugUnitTest :apps:veil:assembleDebug` -> BUILD SUCCESSFUL. Veil suites: AuthWiring 7, ProxyPolicy 8, Rules 14; 0 failures.

### Verification
- No device install this round.

### Not built yet (remaining, in priority order)
1. Veil: add `androidx.webkit` to the version catalog, then apply Orbot HTTP tunnel `VeilProxyEndpoint.ORBOT_HTTP_TUNNEL` through `ProxyController` (guarded by `isFeatureSupported(PROXY_OVERRIDE)`). Flip `torRoutingActive` only after a device check shows traffic going through Orbot.
2. Visual check of the new launcher icons on the home screen (Node and Metatron, after reinstalling the other apps with `adb install -r`).
3. Visual check on an unlocked device after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send, Node sharing persistence and Wi-Fi scan.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists). Eidetic, Hrvst and Gnosis still run on fake repositories.
5. Confirm or register `throne-android` as a Cumulus ID client, then set Throne's client id (see Round 31 Findings).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No dependency added without network verification.

## Round 33 - 2026-12-04 13:42 MSK (Europe/Moscow)

### Built
- **androidx.webkit 1.12.1 added** to `gradle/libs.versions.toml` (`webkit` version, `androidx-webkit` library) and to `:apps:veil`. The artifact was already in the local Gradle cache, so the build ran offline.
- **Veil: guarded Android proxy helper** `VeilTorProxy.kt`. `isSupported()` checks `WebViewFeature.PROXY_OVERRIDE`. `apply(endpoint, executor, onApplied)` sets a `ProxyController` override to the loopback HTTP tunnel from `VeilProxyEndpoint` and returns false when the feature is missing. `clear(...)` removes the override.
- **Not called from any screen.** `VeilRules.torRoutingActive` stays `false` and the Privacy screen still says "Not active in this build". The helper is ready for the device check, not wired in.

### Tests
- `gradlew.bat --offline :apps:veil:testDebugUnitTest :apps:veil:assembleDebug` -> BUILD SUCCESSFUL (existing Veil JVM suites, 0 failures).

### Verification (device 14840705AJ005129)
- `adb install -r` of the new Veil debug APK -> Success (data kept, nothing uninstalled, no data cleared).
- Launched Veil: process is running (pid 12803). Screenshot shows the Cumulus ID sign-in screen with "Sign in with Cumulus ID" and "Create a Cumulus ID". No AndroidRuntime FATAL lines in the recent logcat.
- Not verified: that traffic actually goes through Orbot. Orbot is not part of this round, so no routing check was done.

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes. Signing in is needed to reach the Browse tab, and no Cumulus ID account was created or used this round.
2. Visual check of the new launcher icons on the home screen (Node and Metatron).
3. Visual check on an unlocked device after a Cumulus ID sign-in: Architect Board (Remove and refusal message), Throne sign-in and Home, Metatron Commands toggle, Cumulus Mail tab and Sent list, Spectre win-rate card, Firmwallet Send, Node sharing persistence and Wi-Fi scan.
4. Fabric, Gnosis, Eidetic, Hrvst hardening (see rounds 7-13 lists). Eidetic, Hrvst and Gnosis still run on fake repositories.
5. Confirm or register `throne-android` as a Cumulus ID client, then set Throne's client id (see Round 31 Findings).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Existing reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 35 - 2026-12-04 14:15 MSK (Europe/Moscow)

Note: the prompt for this round is numbered 35. Round 34 has no entry in this file, so the numbering skips it.

### Built
- **Hrvst consent controller tests committed.** `HrvstConsentControllerTest.kt` was left untracked after Round 12 and is now in commit `da48526`. It covers the consent store contract: state starts from the store without saving, `setAnswer` persists and keeps the other scopes, `revokeAll` refuses every scope and persists that, and `saveAll` treats missing scopes as refused. The controller itself was already in `HrvstRepository.kt`, so no app code changed.

### Tests
- `gradlew.bat --offline :apps:hrvst:testDebugUnitTest`: BUILD SUCCESSFUL. Hrvst suites: AuthWiring 7, ConsentController 5, Rules 11. 0 failures, 0 errors.
- `gradlew.bat --offline :apps:hrvst:assembleDebug`: BUILD SUCCESSFUL.

### Verification (device 14840705AJ005129)
- `adb install -r` of the new Hrvst debug APK: Success. Data kept, nothing uninstalled, no data cleared.
- Launched with monkey. pid 14738 is alive. No FATAL EXCEPTION in recent logcat.
- Screenshot: the Cumulus ID sign-in screen with "Sign in with Cumulus ID" and "Create a Cumulus ID". No capture or consent prompt appears before sign-in, which is correct.
- Screenshot kept at the session scratchpad, not in the repo.

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes.
2. Visual check of the new launcher icons on the home screen (Node and Metatron).
3. Visual check on an unlocked device after a Cumulus ID sign-in for the remaining screens (see Round 31 list). Needs a test account the user approves.
4. Fabric, Gnosis, Eidetic hardening. Eidetic, Hrvst and Gnosis still run on fake repositories.
5. Confirm or register `throne-android` as a Cumulus ID client, then set Throne's client id (see Round 31 Findings).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 36 - 2026-12-04 17:32 MSK (Europe/Moscow)

### Built
- **Fabric: outbox state machine (pure Kotlin, no transport).** `FabricOutbox.kt`: `enqueue` (uses `FabricRules.normalizeDraft`, so blank or overlong drafts are refused), `isSendable`, `nextToSend` (oldest sendable item), `markSending` (counts an attempt), `markSent` (only from Sending), `markFailed` (only from Sending). A failed item stays retryable until `MAX_ATTEMPTS` (3).
- The outbox is the seam a real transport will use. It is **not wired** into `FakeFabricRepository` or the UI, so no visible behaviour changed. Messages still never leave the device, and Fabric is still not encrypted.

### Tests
- `FabricOutboxTest`: 9 JVM tests (blank refused, trim and ids, happy path, sent is not resendable, markSent and markFailed only apply from Sending, retry cap at 3, oldest-first selection, unknown id changes nothing).
- `gradlew.bat --offline :apps:fabric:testDebugUnitTest :apps:fabric:assembleDebug` -> BUILD SUCCESSFUL. Fabric suites: AuthWiring 7, CallRules 8, FabricOutbox 9, Rules 8. 0 failures, 0 errors.

### Verification
- No device install this round.

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes.
2. Fabric: real transport behind `FabricRepository` that drives `FabricOutbox`, plus a reviewed end-to-end encryption design before any "secure" claim.
3. Register `throne-android` on Cumulus ID, then set Throne's client id (see Round 31 Findings).
4. Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
5. Eidetic, Gnosis, Hrvst: replace fake repositories with real backends behind the existing interfaces.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 37 - 2026-12-04 14:37 MSK (Europe/Moscow)

### Built
- **Fabric: outbox drain loop behind a transport seam (pure Kotlin, no network).** `FabricOutbox.kt` adds `fun interface FabricTransport { fun send(item): Boolean }` and `FabricOutboxDispatcher.drain(queue, transport, maxSteps)`. It takes the oldest sendable item, marks it Sending, hands it to the transport, then marks it Sent when accepted or Failed when refused. A transport that throws counts as a refusal. It stops when nothing is sendable or after `maxSteps`.
- Still **not wired** into `FakeFabricRepository` or any screen. Nothing leaves the device, and Fabric is still not encrypted.

### Tests
- `FabricOutboxDispatcherTest`: 6 JVM tests (accepted items go out oldest first, refused item retries to MAX_ATTEMPTS then stops, throwing transport counts as refusal, a later item still sends after an earlier refusal, empty queue unchanged, maxSteps bounds the loop).
- `gradlew.bat --offline :apps:fabric:testDebugUnitTest :apps:fabric:assembleDebug --rerun-tasks` -> BUILD SUCCESSFUL. Fabric suites: CallRules 8, AuthWiring 7, OutboxDispatcher 6, Outbox 9, Rules 8. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes.
2. Fabric: a real `FabricTransport` implementation, and a reviewed end-to-end encryption design before any "secure" claim. Wire the dispatcher into the repository only after that review.
3. Register `throne-android` on Cumulus ID, then set Throne's client id (see Round 31 Findings).
4. Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
5. Eidetic, Gnosis, Hrvst: replace fake repositories with real backends behind the existing interfaces.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into.

## Round 38 - 2026-12-04 14:42 MSK (Europe/Moscow)

### Built
- **Fabric: wire format and HTTP transport seam (pure Kotlin, not wired).** `FabricWire.kt`: `encodeItem` writes an outbox item as a JSON object, `jsonString` escapes quotes, backslashes and control characters, and `isAcceptableEndpoint` accepts only https URLs with a host. `FabricHttpTransport` implements `FabricTransport` over an injected `FabricHttpPost`, counts any 2xx as accepted, and refuses to be constructed for a non-https endpoint.
- Still **not wired** into `FakeFabricRepository`, the dispatcher, or any screen. Nothing leaves the device, and Fabric is still not encrypted. The HTTP transport must not be pointed at a real server until the end-to-end encryption design is reviewed.

### Tests
- `FabricWireTest`: 10 JVM tests (plain encoding, quote/backslash/newline escaping, control-character escaping, unicode passthrough, https acceptance, http and hostless refusal, insecure transport refused at construction, POST goes to the endpoint with the encoded body, only 2xx accepted, dispatcher retries a 503 and then sends).
- `gradlew.bat --offline :apps:fabric:testDebugUnitTest :apps:fabric:assembleDebug` -> BUILD SUCCESSFUL. Fabric suites: CallRules 8, AuthWiring 7, OutboxDispatcher 6, Outbox 9, Rules 8, Wire 10. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes.
2. Fabric: a reviewed end-to-end encryption design before any "secure" claim. Then wire the dispatcher and `FabricHttpTransport` into the repository, with a Fabric server endpoint that the user approves.
3. Register `throne-android` on Cumulus ID, then set Throne's client id (see Round 31 Findings).
4. Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
5. Eidetic, Gnosis, Hrvst: replace fake repositories with real backends behind the existing interfaces.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 39 - 2026-12-04 17:47 MSK (Europe/Moscow)

### Built
- **Eidetic consent controller tests.** `EideticConsentControllerTest.kt` covers `ConsentController` (the consent gate behind the Eidetic identity and tools screens): starts from the store without saving, undecided store starts all-off, `setAnswer` persists and keeps other scopes, `revokeAll` refuses every scope and persists that, `saveAll` replaces the whole draft and treats missing scopes as refused. No app code changed.

### Tests
- `gradlew.bat --offline :apps:eidetic:testDebugUnitTest :apps:eidetic:assembleDebug` -> BUILD SUCCESSFUL. Eidetic suites: AuthWiring 7, ConsentController 6, Rules 9. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes.
2. Fabric: a reviewed end-to-end encryption design before any "secure" claim. Then wire the dispatcher and `FabricHttpTransport` into the repository, with a Fabric server endpoint that the user approves.
3. Register `throne-android` on Cumulus ID, then set Throne's client id (see Round 31 Findings).
4. Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
5. Eidetic, Gnosis, Hrvst: replace fake repositories with real backends behind the existing interfaces. Gnosis has no consent or outbox tests yet.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 40 - 2026-12-04 17:53 MSK (Europe/Moscow)

### Built
- **Gnosis repository tests.** No app code changed. `GnosisRepositoryTest.kt` covers `FakeGnosisRepository`: seeded finding ids are unique, `setStatus` on an unknown id changes nothing, `setStatus` touches only the matching finding, an Accepted finding leaves the open queue and the score recovers by its weight, and reopening a Resolved finding returns it to the queue.
- Gnosis still runs on the fake repository. No scanner, breach index or backend is connected, and the breach lookup stays behind `canRunBreachLookup` (consent plus sign-in).

### Tests
- `gradlew.bat --offline :apps:gnosis:testDebugUnitTest :apps:gnosis:assembleDebug` -> BUILD SUCCESSFUL. Gnosis suites: AuthWiring 7, Repository 5, Rules 10. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes.
2. Fabric: a reviewed end-to-end encryption design before any "secure" claim. Then wire the dispatcher and `FabricHttpTransport` into the repository, with a Fabric server endpoint that the user approves.
3. Register `throne-android` on Cumulus ID, then set Throne's client id (see Round 31 Findings).
4. Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
5. Eidetic, Gnosis, Hrvst: replace fake repositories with real backends behind the existing interfaces. Gnosis still has no consent store of its own (the breach gate is a pure rule only).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 41 - 2026-12-04 17:57 MSK (Europe/Moscow)

### Built
- **Gnosis: breach-lookup consent is now saved.** Round 9 kept the breach switch in memory only, so it reset on every launch. BreachConsentStore (SharedPreferences gnosis_consent, key reach_lookup) now holds the answer. GnosisContainer.setBreachConsent writes every change. Any storage failure reads as "not granted". MemoryBreachConsentStore is the test double.
- The breach gate is unchanged: a stored grant still needs sign-in (GnosisRules.canRunBreachLookup). No lookup runs and nothing is sent.

### Tests
- GnosisBreachConsentTest: 4 JVM tests (default refused, grant loaded back, revoke loaded back, grant still needs sign-in). 0 failures, 0 errors.
- gradlew.bat --offline :apps:gnosis:testDebugUnitTest :apps:gnosis:assembleDebug -> BUILD SUCCESSFUL. Gnosis suites: AuthWiring 7, BreachConsent 4, Repository 5, Rules 10. 0 failures, 0 errors.

### Verification
- No device install this round (the change is storage behind an existing switch; no new screen).

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...) from a debug-only path, and confirm a page loads through it. Flip 	orRoutingActive only after that check passes.
2. Fabric: a reviewed end-to-end encryption design before any "secure" claim. Then wire the dispatcher and FabricHttpTransport into the repository, with a Fabric server endpoint that the user approves.
3. Register 	hrone-android on Cumulus ID, then set Throne's client id (see Round 31 Findings).
4. Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
5. Eidetic and Hrvst: replace fake repositories with real backends behind the existing interfaces. Gnosis still has no real scanner or breach index.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 42 - 2026-12-04 18:20 MSK (Europe/Moscow)

### Built
- **Hrvst: repository tests.** No app code changed. `FakeCaptureRepositoryTest.kt` covers `FakeCaptureRepository`: demo capture ids are unique, `setStatus` on an unknown id changes nothing, `setStatus` touches only the matching capture and keeps its other fields, and `addStubCapture` numbers new captures from the current size with the right duration and place defaults.
- Hrvst still runs on the fake repository. Nothing is captured, no glasses or microphone are connected, and no network call is made.

### Tests
- `gradlew.bat --offline :apps:hrvst:testDebugUnitTest :apps:hrvst:assembleDebug` -> BUILD SUCCESSFUL. Hrvst suites: AuthWiring 7, ConsentController 5, Rules 11, FakeCaptureRepository 4. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes.
2. Fabric: a reviewed end-to-end encryption design before any "secure" claim. Then wire the dispatcher and `FabricHttpTransport` into the repository, with a Fabric server endpoint that the user approves.
3. Register `throne-android` on Cumulus ID, then set Throne's client id (see Round 31 Findings).
4. Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
5. Eidetic and Hrvst: replace fake repositories with real backends behind the existing interfaces. Gnosis still has no real scanner or breach index.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 43 - 2026-12-04 18:30 MSK (Europe/Moscow)

### Built
- **Eidetic: fact masking is a tested rule.** The on-screen masking moved out of EideticScreens.kt into `EideticRules.maskedFactValue(fact)` (emails keep the domain, every other value keeps the last four characters). The Identity screen calls the rule; the screen's output is unchanged.
- The Identity screen still shows only the demo repository. Nothing is read from the device, the network or real records.

### Tests
- New `EideticFactMaskingTest.kt`: 5 JVM tests (email masking, phone tail, short value fully hidden, every demo fact masks away from its raw value, demo fact ids unique).
- `gradlew.bat --offline :apps:eidetic:testDebugUnitTest :apps:eidetic:assembleDebug` -> BUILD SUCCESSFUL. Eidetic suites: AuthWiring 7, ConsentController 6, FactMasking 5, Rules 9. 0 failures, 0 errors.

### Verification
- No device install this round (the screen output is unchanged; no new screen).

### Not built yet (remaining, in priority order)
1. Veil: install Orbot (or run a loopback HTTP tunnel on 127.0.0.1:8118), call `VeilTorProxy.apply(VeilProxyEndpoint.ORBOT_HTTP_TUNNEL, ...)` from a debug-only path, and confirm a page loads through it. Flip `torRoutingActive` only after that check passes.
2. Fabric: a reviewed end-to-end encryption design before any "secure" claim. Then wire the dispatcher and `FabricHttpTransport` into the repository, with a Fabric server endpoint that the user approves.
3. Register `throne-android` on Cumulus ID, then set Throne's client id (see Round 31 Findings).
4. Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
5. Eidetic and Hrvst: replace fake repositories with real backends behind the existing interfaces. Eidetic should also decide which identity facts a consent scope gates before the Identity screen changes. Gnosis still has no real scanner or breach index.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 44 - 2026-12-04 18:40 MSK (Europe/Moscow)

### Built
- **Veil: page-navigation check no longer lets credentials through with an uppercase scheme.** `VeilRules.isAllowedNavigation` matched the scheme case-insensitively but stripped the prefix case-sensitively. `HTTPS://user@evil.example` therefore kept `HTTPS:` as its authority, which has no `@`, and passed. The prefix is now cut by the matched length, so the embedded-credentials check applies.
- Navigation URLs that contain whitespace or control characters are refused.
- No Tor claim changed: `torRoutingActive` is still false.

### Tests
- `VeilRulesTest`: 2 new tests. Credentials are refused whatever the scheme case. Whitespace and control characters are refused. The credential test fails on the old code.
- `gradlew.bat --offline :apps:veil:testDebugUnitTest :apps:veil:assembleDebug` -> BUILD SUCCESSFUL. Veil suites: AuthWiring 7, ProxyPolicy 8, Rules 16. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Not built yet
- Same list as Round 43, minus nothing. Veil item 1 (Orbot tunnel check) still needs a device and Orbot.

## Round 45 - 2026-12-04 15:37 MSK (Europe/Moscow)

### Built
- **Metatron: command filter rule.** `MetatronRules.filterCommands(commands, query)` returns the commands whose title or subtitle contains every word of the query (case-insensitive). A blank query returns the full list. The rule is not wired to any screen yet: a search field would change the existing Commands layout, which this round does not touch. Wiring it is listed below as a UI decision for William.
- No existing screen, color, copy or navigation changed.

### Tests
- New `MetatronCommandFilterTest.kt`: 6 JVM tests (blank query, case-insensitive title match, subtitle match, every word must match, unknown query gives empty list, filter keeps the command's own data).
- `gradlew.bat --offline :apps:metatron:testDebugUnitTest :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL. Metatron suites: AuthWiring 7, CommandFilter 6, Rules 9. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Needs William's decision
- Metatron Commands screen: add a search field that calls `filterCommands`. This changes an existing screen, so it is not done here.

### Not built yet
- Veil item 1 (Orbot tunnel check) still needs a device and Orbot.
- Fabric end-to-end encryption design review before any "secure" claim.
- Throne: register `throne-android` on Cumulus ID (Round 31 Findings).
- Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
- Eidetic and Hrvst: real backends behind existing interfaces. Gnosis: no real scanner or breach index.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 46 - 2026-12-04 15:54 MSK (Europe/Moscow)

### Built
- **Cumulus: human-readable drive sizes and quota percent.** New pure `DriveSizeFormat` object. `format(bytes)` gives short labels such as "812 KB", "3.4 MB" and "5.4 GB" using decimal units (1 KB = 1,000 bytes, matching storage plan copy). Values that would round to "1000" roll over to the next unit. Negative sizes read as 0 B. `usagePercent(used, quota)` gives a whole percent capped at 100. A zero or negative quota reads as 100%, so a broken quota never looks like free space.
- No existing screen, color, copy or navigation changed. The helper is not wired to any screen: showing it would change existing Drive copy, so that is a UI decision for William.

### Tests
- New `DriveSizeFormatTest.kt`: 9 JVM tests (zero and negative sizes, decimal unit boundaries, roll-over at 999,999 bytes, the 5 GB quota, cap at TB, whole-percent usage, broken quota, negative usage).
- `gradlew.bat --offline :apps:cumulus:testDebugUnitTest :apps:cumulus:assembleDebug` -> BUILD SUCCESSFUL. Cumulus suites: AuthWiring 7, DriveLibrary 9, DriveSizeFormat 9, MailLibrary 12. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Needs William's decision
- Cumulus Drive screen: show `DriveSizeFormat.format(...)` and `usagePercent(...)` next to the storage quota. This changes an existing screen, so it is not done here.

### Not built yet
- Veil item 1 (Orbot tunnel check) still needs a device and Orbot.
- Fabric end-to-end encryption design review before any "secure" claim.
- Throne: register `throne-android` on Cumulus ID (Round 31 Findings).
- Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
- Eidetic and Hrvst: real backends behind existing interfaces. Gnosis: no real scanner or breach index.
- Wiring of Metatron `filterCommands` (Round 45) and Cumulus `DriveSizeFormat` (this round) into existing screens, pending William's decision.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 47 - 2026-12-04 16:01 MSK (Europe/Moscow)

### Built
- **Spectre: pipeline summary rules.** `SpectreRules.stageCounts(leads)` returns a count for every stage in pipeline order (zero when empty). `SpectreRules.openLeadCount(leads)` counts leads in open stages only (Won and Lost excluded).
- No existing screen, color, copy or navigation changed. The rules are not wired to any screen: a summary row on the Spectre pipeline would change an existing layout, so that is a UI decision for William.

### Tests
- `SpectreRulesTest.kt`: 3 new JVM tests (stage counts keep every stage in order, empty list gives all zeros, open count excludes Won and Lost).
- `gradlew.bat --offline :apps:spectre:testDebugUnitTest :apps:spectre:assembleDebug` -> BUILD SUCCESSFUL. Spectre suites: AuthWiring 7, Rules 18. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Needs William's decision
- Spectre pipeline screen: show `stageCounts` and `openLeadCount` as a summary. This changes an existing screen, so it is not done here.

### Not built yet
- Veil item 1 (Orbot tunnel check) still needs a device and Orbot.
- Fabric end-to-end encryption design review before any "secure" claim.
- Throne: register `throne-android` on Cumulus ID (Round 31 Findings).
- Visual check of launcher icons and post-sign-in screens. Needs a test Cumulus ID that the user approves.
- Eidetic and Hrvst: real backends behind existing interfaces. Gnosis: no real scanner or breach index.
- Wiring of Metatron `filterCommands` (Round 45), Cumulus `DriveSizeFormat` (Round 46) and Spectre `stageCounts` (this round) into existing screens, pending William's decision.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No Cumulus ID account created or signed into. No network call from the app.

## Round 48 - 2026-12-04 19:55 MSK (Europe/Moscow)

### Built
- **Metatron: deep links into its own tabs.** New pure `MetatronDeepLinks.resolve(uri)` maps `com.infinitum.metatron://dashboard|commands|assistant|settings` to the existing `Route` values. Refused (null): other schemes, whitespace or control characters, embedded credentials (`user@host`), unknown or empty hosts, `signin`, and the Cumulus ID `callback` host, so an OAuth redirect can never be read as a tab link. Scheme and host match in any letter case; trailing slash, query and fragment are ignored.
- Not wired to the manifest or navigation yet. An intent filter would change how the app opens, which is a UI decision for William.
- No existing screen, color, copy or navigation changed.

### Tests
- New `MetatronDeepLinksTest.kt`: 10 JVM tests (each tab, case-insensitivity, trailing slash/query/fragment, callback refused, sign-in refused, unknown host, other schemes, credentials, whitespace and control characters, null or blank input).
- `gradlew.bat --offline :apps:metatron:testDebugUnitTest :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL. Metatron suites: AuthWiring 7, CommandFilter 6, DeepLinks 10, Rules 9. 0 failures, 0 errors.

### Verification
- No device install this round (no UI change).

### Release notes
- Metatron 0.1.0 (internal): deep-link resolver added behind the scenes; opening links into tabs is not enabled yet.

### Needs William's decision
- Metatron manifest: add a `com.infinitum.metatron` deep-link intent filter and route the resolved tab after sign-in. This changes how the app opens, so it is not done here.

### Not built yet
- Same list as Round 47 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app.

## Round 49 - 2026-12-04 20:00 MSK (Europe/Moscow)

### Built
- **core:network: retry policy for transient HTTP failures.** New pure `RetryPolicy` data class: exponential backoff (default 500 ms, x2, capped at 8 s), 3 attempts by default. `isRetryableCode` retries connection failure (-1), 408, 425, 429, 500, 502, 503 and 504 only. 501 and other 5xx are not retried. `execute(block)` runs a suspending request, treats an `IOException` as a network error, and returns the last response when tries run out. `parseRetryAfterMillis` reads a Retry-After header given in seconds and refuses dates, negatives and garbage.
- Not wired into `HttpUrlConnectionClient` or any app. Existing networking behavior is unchanged.
- No UI, screen, color, copy or navigation changed.

### Tests
- New `RetryPolicyTest.kt`: 17 JVM tests (backoff growth and cap, zero delay, retry-number guard, retryable vs non-retryable codes, max-attempt stop, success without pause, retry then success, exhausted attempts, no retry on 404, IOException as network error, Retry-After parsing, constructor validation).
- `gradlew.bat --offline :core:network:testDebugUnitTest` -> BUILD SUCCESSFUL. RetryPolicyTest: 17 tests, 0 failures, 0 errors.
- `gradlew.bat --offline :apps:cumulus:assembleDebug` -> BUILD SUCCESSFUL (a dependent app still compiles).

### Verification
- No device install this round (no UI change).

### Release notes
- Core networking 0.x (internal): retry with backoff for transient network and server errors, available to apps; not enabled in any app yet.

### Needs William's decision
- Wire `RetryPolicy` into `HttpUrlConnectionClient` for GET requests. Apply it to POST only where the server treats the call as idempotent, since a retried form POST can submit twice. Changes runtime behavior of every app that uses the client, so not done here.

### Not built yet
- Same list as Round 48 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app.

## Round 50 - 2026-12-04 17:20 MSK (Europe/Moscow)

### Built
- **core:network: offline cache for last-known data.** New pure `OfflineCache<K, V>`: an entry is `Fresh` for `freshMillis`, `Stale` for a further `staleMillis` (so an app can show last-known data while offline and refresh when it can), then `Missing`. Least-recently-used entries are dropped at `maxEntries`. `evictExpired()` clears entries past both windows. Thread-safe, in memory only (nothing written to disk or sent anywhere). The clock is injectable for tests. A clock that goes backwards is treated as fresh rather than trusted.
- Not wired into `HttpUrlConnectionClient` or any app yet. Existing behavior is unchanged.
- No UI, screen, color, copy or navigation changed.

### Tests
- New `OfflineCacheTest.kt`: 13 JVM tests (missing key, fresh window, stale window served, expiry and removal, `getFresh` returning null for stale, zero stale window as plain TTL, put resets age, LRU eviction order, clock going backwards, remove and clear, `evictExpired`, constructor validation, default wall clock).
- `gradlew.bat --offline :core:network:testDebugUnitTest` -> BUILD SUCCESSFUL. OfflineCacheTest 13 tests, RetryPolicyTest 17 tests, 0 failures, 0 errors.
- `gradlew.bat --offline :apps:cumulus:assembleDebug` -> BUILD SUCCESSFUL (a dependent app still compiles).

### Verification
- No device install this round (no UI change).

### Release notes
- Core networking 0.x (internal): in-memory last-known-data cache with a stale window for offline reads; not enabled in any app yet.

### Needs William's decision
- Wire `OfflineCache` into the screens that read remote data (Metatron dashboard, Spectre pipeline, Cumulus drive list). Showing stale data with an "offline" label changes existing screens, so it is not done here.
- Wire `RetryPolicy` into `HttpUrlConnectionClient` for GET requests (carried over from Round 49).

### Not built yet
- Same list as Round 49 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 51 - 2026-12-04 17:25 MSK (Europe/Moscow)

### Built
- **:apps:scalvs: pure deep-link resolver for its own tabs.** New `ScalvsDeepLinks.resolve(uri)` maps `com.infinitum.scalvs://agents|approvals|activity|assistant|settings` to the existing `Route` values. Same rules as the Metatron resolver (Round 48): scheme and host are case-insensitive, a trailing slash, query or fragment is ignored, and whitespace, control characters, embedded credentials (`user@host`), other schemes and unknown hosts are refused.
- The Cumulus ID `callback` host and the `signin` route are deliberately not link targets, so an OAuth redirect can never open a tab.
- Not wired into the manifest or navigation yet. The app opens exactly as before.
- No UI, screen, color, copy or navigation changed.

### Tests
- New `ScalvsDeepLinksTest.kt`: 9 JVM tests (each tab, case rules, trailing slash/query/fragment, callback and sign-in refused, unknown and empty input, other schemes, whitespace and control characters, embedded credentials).
- `gradlew.bat --offline :apps:scalvs:testDebugUnitTest` -> BUILD SUCCESSFUL. ScalvsDeepLinksTest 9/9, AgentFleetTest 10/10, ScalvsAuthWiringTest 7/7, 0 failures, 0 errors.
- `gradlew.bat --offline :apps:scalvs:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (no UI change, no manifest change).

### Release notes
- SCALVS 0.x (internal): deep-link resolver for agents, approvals, activity, assistant and settings. Not yet active in the app.

### Needs William's decision
- Add the `com.infinitum.scalvs` VIEW intent filter (non-callback) to the manifest and route the resolved tab in `ScalvsRoot`. This changes how the app opens from a link, so it is not done here.
- Wire `OfflineCache` and `RetryPolicy` (Rounds 49-50) as carried over in those entries.

### Not built yet
- Same list as Round 50 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas for later rounds: share targets, app shortcuts, widgets, crash reporting, in-app update flow.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 52 - 2026-12-04 17:31 MSK (Europe/Moscow)

### Built
- **core:crashlog: local-only crash recorder (new module).** `CrashReport.from(...)` turns an uncaught Throwable into a capped, redacted report: message capped at 512 chars, secret-looking parameters (`access_token=`, `password=`, `api_key=`, `code=` and similar) replaced with `[redacted]`, stack frames capped at 64, cause chain capped at 3. `FileCrashReportStore` keeps at most N reports (default 10) as `crash-<millis>-<seq>.txt` in an app-private directory, newest first, and never throws. `CrashRecorder` is an uncaught-exception handler that records the crash, then delegates to the previous handler so normal crash behaviour is kept.
- Nothing is uploaded. No network code, no Amplitude, no permissions. Not wired into any app yet.
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- `CrashReportTest` 9 tests (truncation, redaction, null message, frame cap, cause cap, stable text layout, thread name cap).
- `FileCrashReportStoreTest` 6 tests (save and newest-first order, pruning, clear, non-report files untouched, failure returns false, limit validation).
- `CrashRecorderTest` 4 tests (records and delegates, failing store does not hide the crash, no previous handler, install sets default and restores it).
- `gradlew.bat --offline :core:crashlog:testDebugUnitTest` -> BUILD SUCCESSFUL. 19 tests, 0 failures, 0 errors.
- `gradlew.bat --offline :apps:metatron:assembleDebug :apps:cumulus:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (no UI change, no manifest change).

### Release notes
- Core crash recording 0.x (internal): crashes are written to a local file with redacted messages and capped traces. Nothing leaves the device. Not enabled in any app yet.

### Needs William's decision
- Install `CrashRecorder` from `Application.onCreate` in the apps, and decide whether a crash report may ever be uploaded. Uploading would need a consent screen and a server, so it is not done here.
- Show the saved reports in a debug-only screen (new screen, not a change to existing UI).

### Not built yet
- Same list as Round 51 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: share targets, app shortcuts, widgets, in-app update flow (these need manifest or UI decisions first).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 53 - 2026-12-04 17:40 MSK (Europe/Moscow)

### Built
- **core:updates: offline in-app update decision (new module).** `AppVersion.parse` accepts `1`, `1.2`, `1.2.3` and `v1.2.3`, and refuses pre-release/build suffixes, extra parts, signs and oversized parts. `UpdatePolicy.decide(current, manifest)` returns `MANDATORY` when the current version is below the minimum supported version, `OPTIONAL` when it is below the latest, and `NONE` otherwise. Bad input resolves to `NONE`, so bad data never blocks the app. `UpdatePolicy.shouldPrompt` shows mandatory updates always, and optional ones once per 24 h after a dismissal (clock going backwards stays snoozed).
- No network, no disk, no UI. The host app supplies the manifest. Nothing is fetched or uploaded.
- Not wired into any app yet. No UI, screen, color, copy, manifest or navigation changed.

### Tests
- New `UpdatePolicyTest.kt`: 13 JVM tests (parsing, malformed versions, numeric ordering, mandatory/optional/none, minimum above latest, bad input, mandatory always prompts, snooze window, clock skew, custom snooze and negative-snooze refusal).
- `gradlew.bat --offline :core:updates:testDebugUnitTest` -> BUILD SUCCESSFUL, 13 tests, 0 failures, 0 errors.
- `gradlew.bat --offline :core:crashlog:testDebugUnitTest` -> UP-TO-DATE (unchanged).
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL (after the settings change).

### Verification
- No device install this round (no UI change, no manifest change). A device (14840705AJ005129) is attached but nothing was installed.

### Release notes
- Core update policy 0.x (internal): decides whether an update is optional or mandatory from a version manifest. Nothing is checked over the network yet.

### Needs William's decision
- Where the update manifest lives (a static file in the build, or a server endpoint). A server endpoint is a network call and needs a decision.
- Showing the update prompt is a new screen or dialog, so it is not wired in here.
- Wire `UpdatePolicy` into the apps' startup only after the manifest source is chosen.

### Not built yet
- Same list as Round 52 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: share targets, app shortcuts, widgets (these need manifest or UI decisions first).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 54 - 2026-12-04 20:45 MSK (Europe/Moscow)

### Built
- **core:share: incoming share interpretation (new module).** `ShareIntentParser.parse(action, extraText, streamMimeTypes)` turns an ACTION_SEND / ACTION_SEND_MULTIPLE payload into a `ShareRequest` of kind `TEXT`, `LINK`, `IMAGE`, `FILES` or `NOTHING`. Text has control characters removed (newlines and tabs kept) and is capped at 4,000 characters. Only http and https links are reported; `javascript:`, `file:`, `content:` and `intent:` are never returned as links. Trailing punctuation is trimmed from the first link. Streams are capped at 10 items, with the dropped count reported. All images gives `IMAGE`, anything else gives `FILES`.
- Pure Kotlin with no Android types, no network, no disk and no UI. Not wired into any app yet.
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- New `ShareIntentParserTest.kt`: 19 JVM tests (unknown or null action, blank input, plain text, HTTPS and HTTP links, punctuation stripping, unsafe schemes, malformed and overlong URLs, control-character stripping, text cap, image vs file streams, mixed MIME types, null MIME, stream cap with dropped count, text plus stream, and javascript: text never becoming a link).
- `gradlew.bat --offline :core:share:testDebugUnitTest :core:updates:testDebugUnitTest :core:crashlog:testDebugUnitTest` -> BUILD SUCCESSFUL. `core:share` 19 tests, 0 failures, 0 errors.
- `gradlew.bat --offline :apps:metatron:assembleDebug :apps:scalvs:assembleDebug` -> BUILD SUCCESSFUL (after the settings change).

### Verification
- No device install this round (no UI change, no manifest change, nothing wired into an app).

### Release notes
- Share intent parsing 0.x (internal): shared text and links are classified safely. Only http and https links are accepted, and text and image counts are capped. Nothing leaves the device.

### Needs William's decision
- Declare the share target in the manifest (`ACTION_SEND` / `ACTION_SEND_MULTIPLE` intent-filter). That changes manifests and makes the app appear in the system share sheet, so it is not done here.
- Choose which app(s) receive shares first, and where a shared image or file goes (a new screen is needed).

### Not built yet
- Same list as Round 53 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: app shortcuts and widgets (these need manifest or UI decisions first). Wiring `UpdatePolicy` (Round 53) and `CrashRecorder` (Round 52) into apps still waits on the decisions listed in those rounds.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 55 - 2026-12-04 17:47 MSK (Europe/Moscow)

### Built
- **core:shortcuts: launcher app-shortcut planner (new module).** `ShortcutPlanner.plan(candidates, appScheme)` returns the long-press shortcuts that are safe to publish: ids must match a lowercase pattern (max 64 chars), labels are cleaned (control characters become spaces, whitespace collapsed) and capped (short 10, long 25), duplicates by id keep the first entry, deep links must use the app's own scheme and contain no whitespace or control characters, and the result is ordered by rank (then input order) and capped at 4 shortcuts. A bad entry is dropped on its own and never removes the others.
- `isSafeDeepLink` and `isValidAppScheme` are public helpers so a host can check its own links too.
- Pure Kotlin with no Android types, no network, no disk and no UI. Not wired into any app yet (see below).
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- New `ShortcutPlannerTest.kt`: 15 JVM tests (valid pass-through, invalid app scheme, cap and rank order, duplicate ids, bad ids, id trimming, blank labels, label cleaning and caps, foreign or unsafe schemes, deep link with no path, whitespace and control characters in links, scheme case, bad entries not removing good ones, cleanLabel cut, empty input).
- `gradlew.bat --offline :core:shortcuts:testDebugUnitTest :core:share:testDebugUnitTest` -> BUILD SUCCESSFUL. `core:shortcuts` 15 tests, 0 failures, 0 errors.

### Verification
- No device install this round (nothing wired into an app, no manifest change).

### Release notes
- App shortcuts 0.x (internal): the planner decides which long-press shortcuts an app may publish. Only the app's own deep links are accepted, at most 4 shortcuts, with cleaned and capped labels. Nothing leaves the device.

### Needs William's decision
- Publish the shortcuts from each app's manifest (`<shortcuts>` resource) or with `ShortcutManagerCompat` at startup. Both change the app's launcher behaviour, so neither is done here.
- Which screens the shortcuts open (for example scalvs `agents` / `approvals`). The deep-link routes must exist first, and the scalvs VIEW intent filter is still awaiting the Round 51 decision.

### Not built yet
- Same list as Round 54 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (needs manifest and UI decisions), in-app update prompt wiring (waits on the manifest source decision in Round 53), wiring `CrashRecorder` (waits on Round 52 decision).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 56 - 2026-12-04 17:52 MSK (Europe/Moscow)

### Built
- **core:offline: offline retry policy (new module).** `OfflineRetryPolicy.decide(attempts, lastFailureMillis, nowMillis, online)` returns `RunNow`, `WaitUntil`, `HoldOffline` or `GiveUp` for a queued request. Backoff starts at 2 s, doubles, and is capped at 5 min. Requests give up after 8 attempts. Inconsistent state (negative attempts, failures without a timestamp) gives up rather than guessing. Clock skew (now before the last failure) runs now.
- Pure Kotlin, no network, disk, clock or Android types. Not wired into any app yet.
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- New `OfflineRetryPolicyTest.kt`: 11 JVM tests.
- `gradlew.bat --offline :core:offline:testDebugUnitTest` -> BUILD SUCCESSFUL.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app, no manifest change).

### Release notes
- Offline retry 0.x (internal): queued work waits while offline and retries with capped backoff, then stops after 8 attempts. Nothing leaves the device.

### Needs William's decision
- Which queue uses this policy first (Cumulus mail sync, SCALVS approvals, or Spectre CRM sync), and where the queue is stored on disk.

### Not built yet
- Same list as Round 55 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (needs manifest and UI decisions), wiring `UpdatePolicy`, `CrashRecorder` and `ShortcutPlanner` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 57 - 2026-12-04 18:01 MSK (Europe/Moscow)

### Built
- **core:deeplink: offline deep link router (new module).** `DeepLinkRouter(appScheme, routes).resolve(uri)` returns `Matched(route, params)` or `Rejected(reason)`. Routes are literal segments plus `{name}` captures. Only the app's own scheme is accepted (any letter case). Whitespace, control characters, percent escapes, credentials, empty segments and `.`/`..` are refused. Captured values and query values are restricted to safe character sets, query keys are capped at 8, and links are capped at 512 characters. A fragment is dropped.
- Pure Kotlin, no Android types, no network, no disk. Not wired into any manifest or navigation (an intent filter changes how apps open, which needs a decision).
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- New `DeepLinkRouterTest.kt`: 23 JVM tests (root, literal, trailing slash, captures, query merge, fragment, scheme case, empty and null, length cap, whitespace and control, foreign scheme, credentials, percent escapes, traversal and empty segments, unknown route, bad captured value, bad query, query cap, bad constructor scheme).
- `gradlew.bat --offline :core:deeplink:testDebugUnitTest` -> BUILD SUCCESSFUL.
- Apps not rebuilt this round: the only change outside the new module is one `include` line in settings.gradle.kts, and no app depends on core:deeplink yet.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Deep links 0.x (internal): links into an app's own screens are checked strictly before they open anything. Unknown routes and unsafe input are refused. Nothing leaves the device.

### Needs William's decision
- Declare each app's VIEW intent filter in its manifest and route accepted links to screens. That changes how the apps open, so it is not done here.
- Which routes each app exposes first (for example scalvs `agents/{id}`; the Round 51 scalvs decision still stands).

### Not built yet
- Same list as Round 56 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy` and `DeepLinkRouter` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 58 - 2026-12-04 22:21 MSK (Europe/Moscow)

### Built
- **core:redact: offline PII redactor (new module).** `PiiRedactor.redact(text)` replaces card numbers (Luhn-checked, 13 to 19 digits), email addresses, IPv4 addresses and phone numbers (international `+`, Russian `8 (xxx) ...`, grouped 3-3-4) with fixed tags (`[card]`, `[email]`, `[ip]`, `[phone]`). It returns per-kind counts. Redaction is idempotent. Inputs over 64,000 characters are refused (empty text), never passed through unscanned.
- Pure Kotlin, no network, disk, clock or Android types. Not wired into any app yet, so logs, crash messages and feedback drafts are not redacted until a decision is made.
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- `PiiRedactorTest.kt`: 16 JVM tests (blank input, plain text unchanged, emails, Luhn cards and non-Luhn runs kept, Luhn helper, IPv4 and invalid octets, international, Russian and grouped phones, short digit runs kept, mixed text, idempotence, oversized input refused, input at the limit scanned).
- Fixed in this round: the international phone pattern allowed only one separator between digits, so `+1 (202) 555-0147` was missed. It now allows up to two (`[ ().-]{0,2}`).
- `gradlew.bat --offline :core:redact:testDebugUnitTest` -> BUILD SUCCESSFUL, 16 tests, 0 failures.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Privacy redaction 0.x (internal): personal data such as card numbers, emails, IP addresses and phone numbers can be masked in text before it is shown or saved. Runs on the device only.

### Needs William's decision
- Where redaction goes first: crash reports (`CrashRecorder`), feedback drafts, or Cumulus/Spectre logs. Each one changes what is stored, so it is not wired here.
- Whether the card-like false positives (a 13 to 19 digit timestamp that passes Luhn) are acceptable. The module accepts them to avoid missing real card numbers.

### Not built yet
- Same list as Round 57 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (needs manifest and UI decisions), wiring `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy`, `DeepLinkRouter` and `PiiRedactor` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 59 - 2026-12-04 22:27 MSK (Europe/Moscow)

Note: the brief says "Round 16"; this log continues the existing numbering from Round 58.

### Built
- **core:search: offline local search ranking (new module).** `LocalSearch.rank(query, items, limit) { text }` returns matching items, best first. Every query token must match. Word-prefix matches score above substring matches, and substring above in-order subsequence (typo-tolerant, e.g. `stg` finds `Settings`). An exact whole-text match gets a bonus. Ties keep input order. An empty query returns the first `limit` items.
- Caps: query 128 characters and 8 tokens, candidate text 512 characters. Input is trimmed, lowercased, `ё` folded to `е`, and whitespace collapsed. Null or empty text never matches.
- Pure Kotlin, no network, disk, clock or Android types. Not wired into any app yet.
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- `LocalSearchTest.kt`: 18 JVM tests (normalization, null and length caps, empty query, zero limit, word-prefix ranking, case and `ё` folding, all-tokens rule, subsequence typo match, exact-match ranking, stable ties, limit, object selector, no-match scores, token cap).
- `gradlew.bat --offline :core:search:testDebugUnitTest` -> BUILD SUCCESSFUL, 18 tests, 0 failures.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Search 0.x (internal): search over lists ranks word-start matches first and tolerates small typos. Runs on the device only.

### Needs William's decision
- Which list screens get a search field first (metatron commands, spectre contacts, cumulus files). Adding a search field is a UI change, so it is not done here.

### Not built yet
- Same list as Round 58 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy`, `DeepLinkRouter`, `PiiRedactor` and `LocalSearch` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 60 - 2026-12-04 23:17 MSK (Europe/Moscow)

### Built
- **core:consent: offline consent ledger (new module).** `ConsentLedger` is an append-only record of grant and withdraw events per scope (for example `camera.capture`, `identity.face`, `gnosis.breach`). A scope that was never granted is WITHDRAWN. A grant counts only while it is the latest event for its scope and, when a policy version is given, only under that same version, so a new notice needs fresh consent. `withdrawAll` revokes every granted scope in one step and adds events only where something changed. Every operation returns a new ledger; the old one is unchanged.
- Events for one scope cannot go back in time; scope names, policy versions and times are validated. `serialize` / `parse` use a line-based text form. Malformed, unknown-status, negative-time or out-of-order lines are skipped, and a malformed line never grants anything.
- Pure Kotlin, no network, disk, clock or Android types. The caller passes the time in. Not wired into any app yet.
- No UI, screen, color, copy, manifest or navigation changed. `core:consent` was added to `settings.gradle.kts` only.

### Tests
- `ConsentLedgerTest.kt`: 17 JVM tests (empty ledger, grant then withdraw, immutability, policy-version matching, new version needs fresh consent, scope isolation, out-of-order refusal, same-time allowed, invalid scope / version / time refused, `withdrawAll` touches only granted scopes, serialize round trip, malformed lines skipped, malformed input never grants, out-of-order lines skipped on parse, blank text, validators).
- `gradlew.bat --offline :core:consent:testDebugUnitTest` -> BUILD SUCCESSFUL, 17 tests, 0 failures.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Consent 0.x (internal): the app keeps a record of what the person agreed to, when, and under which notice version. A new notice version asks again. Withdrawing everything is one step. Stored on the device only.

### Needs William's decision
- Whether Eidetic, Hrvst, Node and Gnosis move their existing consent stores onto `ConsentLedger`. Their current stores work and are tested, so the change is not made here. It changes what is stored on disk.
- Which policy version string is current for each consent scope (for example `2026-12-04`).

### Not built yet
- Same list as Round 59 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy`, `DeepLinkRouter`, `PiiRedactor`, `LocalSearch` and `ConsentLedger` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 61 - 2026-12-04 23:22 MSK (Europe/Moscow)

### Built
- **core:format: offline byte-size, relative-time and storage-quota text (new module).** Pure Kotlin, no network, disk, clock or Android types. The caller passes all times in.
  - `ByteSizeFormat.format(bytes, base)`: `512 B`, `1.5 KB`, `10 KB`, `1 MB`. `Base.BINARY` (1024 steps, storage quotas) or `Base.DECIMAL` (1000 steps, download sizes). Output uses `.` regardless of device locale. Never shows `1024 KB`: a value that rounds up moves to the next unit. Negative sizes are refused.
  - `RelativeTime.describe(now, then)`: `just now`, `N min ago`, `N h ago`, `N d ago`, `N wk ago`, `over a month ago`. A future timestamp (clock skew) reads as `just now`.
  - `StorageQuota.level(used, total)`: `OK` under 80 percent, `NEAR_FULL` from 80, `FULL` at 100 or more, `UNKNOWN` when the total is zero. `percentUsed` rounds down and caps at 100.
- `core:format` was added to `settings.gradle.kts` only.
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- `FormatTest.kt`: 14 JVM tests (byte units in both bases, rounding promotion, Long.MAX_VALUE, negative refusal, relative-time buckets and future timestamps, quota boundaries, percent rounding and cap).
- `gradlew.bat --offline :core:format:testDebugUnitTest` -> BUILD SUCCESSFUL, 14 tests, 0 failures.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Formatting 0.x (internal): file sizes, "time ago" labels and storage-full warnings use one consistent text on every device. Runs on the device only.

### Needs William's decision
- Where the storage warning shows first: Cumulus Drive usage bar or device storage in Throne settings. Showing it is a UI change, so it is not wired here.
- Whether download sizes use the decimal base (matches store listings) or the binary base (matches file managers).

### Not built yet
- Same list as Round 60 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy`, `DeepLinkRouter`, `PiiRedactor`, `LocalSearch`, `ConsentLedger` and `ByteSizeFormat` / `RelativeTime` / `StorageQuota` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 62 - 2026-12-04 23:29 MSK (Europe/Moscow)

### Built
- **core:export: offline CSV export (new module).** CsvExport.build(header, rows) writes RFC 4180 CSV with CRLF line endings. Fields with a comma, double quote, CR or LF are quoted and embedded quotes are doubled.
  - Formula-injection guard: a text cell starting with =, +, -, @, TAB or CR gets a leading ' so spreadsheets show it as text. Numbers and true/false flags are never guarded.
  - Control characters (except TAB, CR, LF) are removed from text.
  - Oversized input is refused, never truncated: a cell over 32,000 characters, more than 100,000 rows, a row whose width differs from the header, or an empty header.
- Pure Kotlin, no network, disk, clock or Android types. The caller decides where the text goes. Not wired into any app yet.
- No UI, screen, color, copy, manifest or navigation changed. core:export was added to settings.gradle.kts only.

### Tests
- CsvExportTest.kt: 17 JVM tests (header only, plain rows, quoting, formula guard for each leading character, guard not applied to numbers or flags, control characters, header escaping, width and empty-header refusal, cell and row limits, a realistic file-list export).
- gradlew.bat --offline :core:export:testDebugUnitTest -> BUILD SUCCESSFUL, 17 tests, 0 failures.
- gradlew.bat --offline :apps:metatron:assembleDebug -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Export 0.x (internal): lists can be exported as spreadsheet-safe CSV. Formula-like text is neutralised. Runs on the device only.

### Needs William's decision
- Which list gets an Export action first (Cumulus file list, Spectre contacts, or Gnosis results). Adding a button is a UI change, so it is not done here.
- Whether the export file goes through the system share sheet (core:share) or the Storage Access Framework picker. Both change what the user sees.

### Not built yet
- Same list as Round 61 (Veil Orbot check, Fabric encryption review, Throne 	hrone-android client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring UpdatePolicy, CrashRecorder, ShortcutPlanner, OfflineRetryPolicy, DeepLinkRouter, PiiRedactor, LocalSearch, ConsentLedger, ByteSizeFormat / RelativeTime / StorageQuota and CsvExport into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 63 - 2026-12-04 20:45 MSK (Europe/Moscow)

### Built
- **core:session: idle and background lock state (new module).** `SessionLock` decides when the app must show Cumulus ID sign-in again.
  - Idle lock: after 5 minutes without foreground user activity (default, configurable).
  - Background lock: after 60 seconds in the background, the session locks when the app returns (default, configurable).
  - Once locked, it stays locked until a fresh sign-in calls `unlock`. Sign-out locks at once.
  - Clock going backwards counts as expired (fails closed), so changing the device clock cannot keep a session open.
  - Stores no PIN, passcode or password. Unlocking always means a Cumulus ID sign-in performed by the caller.
  - Pure Kotlin: the caller passes every time in. No clock, Android or threading types.
- `core:session` was added to `settings.gradle.kts` only.
- No UI, screen, color, copy, manifest or navigation changed.

### Tests
- `SessionLockTest.kt`: 16 JVM tests (idle threshold, activity reset, lock stays until unlock, short and long background, idle clock paused in background, clock going backwards in both paths, sign-out, never-started, activity ignored in background, unlock restart, default values, refused non-positive durations).
- `gradlew.bat --offline :core:session:testDebugUnitTest` -> BUILD SUCCESSFUL, 16 tests, 0 failures.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Session lock 0.x (internal): the app asks for Cumulus ID sign-in again after 5 minutes idle or 1 minute in the background. Runs on the device only.

### Needs William's decision
- Idle and background durations (defaults 5 min and 1 min). These are product choices.
- Whether Cumulus ID re-sign-in after a lock should use silent token refresh first or always show the sign-in screen. Changing the sign-in screen is a UI change, so it is not wired here.

### Not built yet
- Same list as Round 62 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring `SessionLock` into app lifecycle, plus wiring `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy`, `DeepLinkRouter`, `PiiRedactor`, `LocalSearch`, `ConsentLedger`, `ByteSizeFormat` / `RelativeTime` / `StorageQuota`, and `CsvExport` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 64 - 2026-12-05 00:05 MSK (Europe/Moscow)

### Built
- **core:a11y: offline WCAG 2.x colour contrast checks (new module).** `Contrast.ratio`, `relativeLuminance` and `report` return the contrast ratio and AA / AAA pass flags for normal and large text.
  - Takes opaque packed ARGB colours. A translucent colour is refused with an error, never guessed (fail closed).
  - Pure Kotlin: no Android, clock, network or state.
- Useful for checking Infinitum's palette before a new screen ships: black ink on white passes AAA (21:1); the Accent blue #2454DD passes AA normal (about 6.2:1) but not AAA.
- `core:a11y` was added to `settings.gradle.kts` only. No app imports it yet.
- No UI, screen, colour, copy, manifest or navigation changed.

### Tests
- `ContrastTest.kt`: 12 JVM tests (black on white 21:1, identical colours 1:1, order independence, exact luminance of white and black, #767676 passes AA normal, #777777 just misses, about 3:1 grey passes large text only, ink passes AAA, accent passes AA but not AAA, slate and danger pass AA, translucent colour refused, WCAG threshold constants).
- `gradlew.bat --offline :core:a11y:testDebugUnitTest` -> BUILD SUCCESSFUL, 12 tests, 0 failures.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Accessibility 0.x (internal): colour contrast is checked against WCAG AA and AAA rules when new screens are designed. Runs on the device only.

### Needs William's decision
- Whether the design system should fail the build when a text colour falls below AA normal (a CI gate). This changes how the team works, so it is not wired.

### Not built yet
- Same list as Round 63 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring `SessionLock` into app lifecycle, plus wiring `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy`, `DeepLinkRouter`, `PiiRedactor`, `LocalSearch`, `ConsentLedger`, `ByteSizeFormat` / `RelativeTime` / `StorageQuota`, `CsvExport` and `Contrast` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 65 - 2026-12-05 00:20 MSK (Europe/Moscow)

### Built
- **core:support: offline support bundle (new module).** `SupportBundle.builder()` assembles a plain-text diagnostics report from a header (`key: value` lines) and titled sections.
  - Every section body goes through `PiiRedactor` (core:redact) before it is written, so e-mail, phone, IPv4 and card-like numbers are replaced with tags. Per-kind redaction counts are returned.
  - Header values are flattened to one line, so a value cannot inject a fake section heading.
  - Blank titles are ignored; blank bodies become `(none)`.
  - Output is capped at 64 KiB (UTF-8). A section that overflows is cut at a whole UTF-8 character and marked `...[truncated: bundle size limit]`, and its title is reported in `truncatedSections`.
  - Section bodies over the redactor's 64,000-character limit are cut first and reported as truncated. Without this, `PiiRedactor` would return an empty string and the section would vanish silently.
  - Pure Kotlin: no clock, network, disk or Android types. Nothing is uploaded; the user shares the text by hand later.
- `core:support` was added to `settings.gradle.kts` only. No app imports it yet.
- No UI, screen, colour, copy, manifest or navigation changed.

### Tests
- `SupportBundleTest.kt`: 8 JVM tests (section order and header, redaction with counts, header newline injection refused, blank title and body handling, size cap with truncation marker, long section cut and reported, multi-byte safe cut, whitespace flattening).
- `gradlew.bat --offline :core:support:testDebugUnitTest` -> BUILD SUCCESSFUL, 8 tests, 0 failures.
- `gradlew.bat --offline :core:redact:testDebugUnitTest` -> up to date, passing.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL (settings change check).

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Support bundle 0.x (internal): a diagnostics text can be built on the device with personal data removed and a size limit. Nothing is sent. Runs on the device only.

### Needs William's decision
- Which screen gets a "Copy support info" action first. That is a UI change, so it is not wired here.
- Whether the bundle is shared through the system share sheet (core:share) or saved to a file. Both change what the user sees.

### Not built yet
- Same list as Round 64 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring `SessionLock`, `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy`, `DeepLinkRouter`, `PiiRedactor`, `LocalSearch`, `ConsentLedger`, `ByteSizeFormat` / `RelativeTime` / `StorageQuota`, `CsvExport`, `Contrast` and `SupportBundle` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 66 - 2026-12-05 00:10 MSK (Europe/Moscow)

### Built
- **core:power: offline battery and network sync policy (new module).** `PowerSyncPolicy.decide(PowerState)` returns `SyncMode.FULL`, `REDUCED` or `DEFERRED` plus a human-readable reason.
  - Inputs: battery percent (or unknown), charging, battery saver, metered network.
  - Charging on an unmetered network is always FULL. Battery saver off charge defers. Critical (10% or less) defers. Low (20% or less), unknown battery or metered network reduce.
  - An out-of-range battery level (not 0..100 and not unknown) is refused and treated as unknown (fails safe to REDUCED).
  - Pure Kotlin: no clock, network, disk or Android types. The host decides what to do with the mode.
- `core:power` was added to `settings.gradle.kts` only. No app imports it yet.
- No UI, screen, colour, copy, manifest or navigation changed.

### Tests
- `PowerSyncPolicyTest.kt`: 13 JVM tests (normal, charging, saver, critical, low boundaries at 10/11 and 20/21, unknown battery, invalid levels, metered, precedence rules, every decision has a reason).
- `gradlew.bat --offline :core:power:testDebugUnitTest` -> BUILD SUCCESSFUL, 13 tests, 0 failures.
- `gradlew.bat --offline :apps:metatron:assembleDebug` -> BUILD SUCCESSFUL.

### Verification
- No device install this round (nothing wired into an app).

### Release notes
- Power-aware sync 0.x (internal): background sync slows or waits when the battery is low, battery saver is on or the network is metered. Runs on the device only.

### Needs William's decision
- The thresholds (10% critical, 20% low) and whether battery saver should fully defer sync. These are product choices.
- Whether the app should wire `PowerSyncPolicy` into its background scheduler. That changes sync behaviour, so it is not wired here.

### Not built yet
- Same list as Round 65 (Veil Orbot check, Fabric encryption review, Throne `throne-android` client id, visual checks, Eidetic/Hrvst/Gnosis real backends).
- Remaining "be creative" ideas: widgets (manifest and UI decisions first), wiring `SessionLock`, `UpdatePolicy`, `CrashRecorder`, `ShortcutPlanner`, `OfflineRetryPolicy`, `DeepLinkRouter`, `PiiRedactor`, `LocalSearch`, `ConsentLedger`, `ByteSizeFormat` / `RelativeTime` / `StorageQuota`, `CsvExport`, `Contrast`, `SupportBundle` and `PowerSyncPolicy` into apps.

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared. No network call from the app. No device install this round.

## Round 67 - 2026-12-05 (Europe/Moscow)

### Built
- **:apps:metatron: session lock wired into the activity (behind the existing UI, no screen changed).**
  - `MetatronActivity` owns a `core:session` `SessionLock`. It starts on every transition into the signed-in state (sign-in or unlock).
  - Touch-down events count as user activity. Going to the background and returning are tracked with the lock's background rule.
  - On return to the foreground, a signed-in session past the idle (5 min) or background (1 min) limit is signed out. The existing sign-in gate then shows again, so unlocking is always a fresh Cumulus ID sign-in. No PIN or passcode.
  - Added the `:core:session` dependency to `apps/metatron/build.gradle.kts` only.

### Known limit (honest)
- The idle limit is enforced when the app returns to the foreground, not by a timer while it is already on screen. An app left open and untouched stays on screen until it is backgrounded and reopened. A foreground timer would need a UI-level decision, so it is not added.

### Verification
- `gradlew.bat --offline :apps:metatron:assembleDebug :apps:metatron:testDebugUnitTest :core:session:testDebugUnitTest` -> BUILD SUCCESSFUL.
- No device install this round.

### Release notes
- Metatron 0.1.x (internal): the app asks for Cumulus ID sign-in again after 5 minutes in the background or on return after a long idle. Runs on the device only.

### Needs William's decision
- Whether to add a foreground idle timer (changes behaviour while the app is open, not just on return).
- The idle and background durations (defaults 5 min and 1 min).

### Not done on purpose
- No merges, no deploys, no Play uploads, no keystores, no local.properties. Reference repos not edited. No installed app uninstalled or data cleared.

## Round 68 - 2026-12-09/10 (Europe/Moscow), CODING-BOT-6 branch qwen6h/infinitum-android-20261209

### Fixed (logic, security and privacy only; no screen, layout, style or copy changed)
- **core:auth (all 13 apps):** the PKCE verifier and state are now kept in the app's private session prefs (10 minute limit), so Cumulus ID sign-in survives a rotation or process death while the Custom Tab is open. A redirect delivered again with nothing in flight (the launch intent re-read after rotation) no longer flips a signed-in person to Failed. Malformed percent-encoding in the redirect no longer crashes `completeSignIn`; repeated `state`/`code` parameters are refused; only a sanitized error code is echoed; `expires_in` is clamped to 0..30 days; a blank access token is refused.
- **core:analytics:** Amplitude is now configured explicitly per the analytics rule (the earlier note above said this still needed checking). Settings: sessions-only autocapture, no remote config, no diagnostics, no location listening, no advertising or App Set ID as the device id. Tracking options turn off IP, city, DMA, lat/lng, ADID, App Set ID and carrier. This replaces the deprecated `trackingSessionEvents` flag.
- **core:network:** response bodies are capped at 2 MiB. A larger body becomes a network error instead of being read into memory.
- **core:crashlog:** crash messages also redact JSON-style secrets (`"access_token":"..."`) and `Bearer`/`Basic` credentials.
- **core:support:** header values and section titles now go through `PiiRedactor` and are capped at 512 characters. Before this, only section bodies were redacted.
- **core:share, core:shortcuts:** length caps no longer cut an emoji in half.
- **Cumulus:** the drive quota check no longer overflows for huge sizes. Item ids stay unique after a delete followed by an add. A mail subject with a line break is refused (header injection).
- **Veil:** `example.com:8443/path` opens as an address instead of being refused as an unknown scheme.
- **Fabric:** the https endpoint check is strict. It refuses credentials, whitespace, a missing host and bad ports.
- **Scalvs:** approving a request no longer resumes an agent that the operator had paused.
- **Architect:** a DONE item can no longer be made to wait on an open item.
- **Node:** withdrawing Share my network anywhere switches sharing off at once. Before, this only happened while the Share screen was open.
- **Metatron:** the background lock now also applies after the app is swiped away or killed. The time the app went to the background is stored, and a cold start past the 1 minute limit asks for Cumulus ID sign-in again. Before this fix, the in-memory lock reset with each new process.
- **All 13 apps:** each app now declares `data_extraction_rules.xml`, which excludes all app data from cloud backup and from device-to-device transfer. On Android 12+, `allowBackup="false"` alone does not stop a phone-to-phone transfer, so Cumulus ID tokens could have been copied to a new phone.
- **Network:** a POST whose connection fails (DNS, TLS, timeout) now returns code -1 like every other network error instead of throwing, and the connection is closed.
- **Redaction:** a card number followed by more digits (`4111 1111 1111 1111 12/25`), an email with a local part over 64 characters, and zero-padded IPv4 addresses are now redacted. Before, all three passed through in clear.
- **Offline retries, search, deep links:** a huge stored failure time no longer overflows and skips the backoff. Leading spaces no longer turn a search into match-all. A route pattern that repeats a parameter name is refused.
- **FirmWallet:** a swap quote that overflows is refused (before, it came back as Ok with 0% impact). Watchlist symbols are ASCII only, so a Cyrillic lookalike of `ETH` is refused.
- **Spectre:** a value with misplaced commas such as `1,20` is refused instead of being read as $120.
- **Eidetic:** masked identifiers show at most a third of a short value, so a 5 or 6 character code is no longer mostly revealed.
- **Sign-in (all apps):** a forged `://callback` with the wrong state, or a stateless error, no longer cancels the sign-in in flight, so the genuine redirect still completes. The code exchange finishes even if the screen rotates mid-exchange. A phone with no browser gets a clear error instead of a crash.
- **All 13 apps:** one dependency container per process instead of one per screen instance. Rotating the phone no longer wipes in-memory data (Spectre leads, Fabric messages, the FirmWallet watchlist, Veil history) or creates another Amplitude instance, and the launch redirect is not replayed.
- **CSV export:** the spreadsheet formula guard also covers full-width `＝ ＋ － ＠`.
- **Share, shortcuts:** links in shared text need a strict host and port, and bidi override characters are stripped. A deep link needs a host or a path.
- **Consent:** withdrawing consent no longer fails after the phone clock moves back. A policy version containing Unicode spaces is invalid.
- **Session, Metatron:** a short trip to the background or a stale tap no longer wipes the idle lock, and Metatron checks the lock while it is open.
- **Cumulus:** sizes never print as "1000 KB", the quota percent no longer overflows, file and folder names refuse control characters and `.` / `..`, and folders can no longer be added past the quota.
- **Veil:** `host:port` addresses with a later `://` open correctly, and internationalized domains open through punycode instead of going to search. The browser now clears its page cache, form data, DOM storage and cookies when it is closed, and does not save form data.
- **Node:** sharing limits restored from storage are kept in range from the start.
- **Updates:** a dismissal stamped far in the future (wrong clock, damaged storage) no longer hides an optional update for good.
- **Wallet, Metatron:** a NaN, infinite or negative holding value no longer turns the portfolio total into NaN.
- **THRONE][OS:** opening a tile whose app was uninstalled or disabled after the grid loaded no longer crashes.
- **Metatron, Scalvs:** an assistant error (for example a network failure once a real model is connected) no longer crashes the app or leaves Send disabled. The message goes back into the draft so it can be sent again. `core:ai` has a shared `replyOrNull`.
- **Lists:** Veil history (visiting A, then B, then A again), the Architect log, Cumulus sent mail and wallet holdings with a repeated symbol could repeat a list key, which crashes Compose. Keys now include the position.
- **Typed text:** drafts and form fields in Architect, Fabric, FirmWallet, Metatron, Scalvs and Spectre survive rotation, as Cumulus Mail already did.
- **Consent on shared devices:** signing out of HRVST, Eidetic, Node or Gnosis resets consent to undecided, so the next person to sign in is asked again instead of inheriting the previous person's answers. Node sharing switches off.
- **Cumulus:** tapping a folder opens it. Before this, folders showed "Open" but could not be entered.
- **Analytics:** a signed-in app no longer sends a "signin" page view on every start.
- **Launch after damaged storage:** a stored value of the wrong type (left by an older build or a damaged file) no longer crash-loops the app on every launch. This covers the Cumulus ID session in all 13 apps, which now reads as signed out, Throne settings, which fall back to defaults, and Metatron's background-lock marker, which fails closed so the lock still applies.
- **Veil:** if the page's renderer process crashes or is killed for memory, Veil now replaces the browser view instead of the whole app closing. After three renderer losses in a row it stops reloading on its own.
- **Metatron:** a dark-mode, locale or font-size change no longer restarts the idle-lock clock. Before, these changes could postpone the idle lock indefinitely without any touch. A configuration change also no longer counts as a trip to the background, and a fresh sign-in starts the lock clock before the first lock check.
- **Sign-in:** if the same redirect arrives twice while the code exchange is still running, the screen no longer flashes Failed.
- **Sign-in (all 13 apps):** the Cumulus ID redirect now returns to the app screen that is already open (`launchMode="singleTask"`). Before, the redirect stacked a second copy of the screen on top of the sign-in tab, and Back led to a stale sign-in page. Checked on the test phone.
- **Node:** the Wi-Fi scan permission prompt now appears on Android 12. Android 12 ignores a precise-location request that does not also ask for approximate location, so Node now requests both on Android 8-12. Lint found this.
- **Lint:** `lintDebug` now passes in every module. It was blocked by a `produceState` error in the Metatron dashboard.
- **Spectre, Cumulus Mail:** email checks now refuse empty domain labels (`a@b..c`, `a@b.c.`) and control characters. A Cumulus Mail recipient is capped at 254 characters.
- **Session lock:** a lock that was never started now stays locked after a tap or a background round trip. Before this fix it opened the session (fail-open).
- **Search:** no-break spaces and other Unicode spaces now separate words. No-break spaces are common in Russian text.
- **Wallet:** the total of a balance feed that has not emitted yet is 0. Before, it threw an exception.
- **CSV export:** a zero-width, bidi or BOM character before `=`, `+`, `-` or `@` no longer hides a formula from the guard. C1 control characters are removed.
- **FirmWallet:** a comma typed as the decimal separator is kept, so "0,5" ETH means 0.5 ETH. Before, the comma was dropped and "0,5" became 5 ETH. This affected both Send and Swap, and Russian and European keyboards type a comma. Commas next to a dot, or several commas, are read as thousands separators ("1,000.5" is 1000.5). A pasted "1,000" could mean 1 or 1000, so that edit and a second decimal point are refused, and the field keeps its previous text. Only ASCII digits are kept.
- **Node:** the sharing sliders round to the nearest whole number instead of truncating.
- **Sign-in (all apps):** a token response with `"access_token": null` no longer signs the person in with the literal token text "null". A null id token or email claim is also no longer read as "null". A `token_type` other than Bearer is refused. Token parsing now has JVM tests, using `org.json` as a test-only dependency.

### Verification
- `gradlew.bat --offline assembleDebug testDebugUnitTest`: BUILD SUCCESSFUL. All 13 APKs built and all JVM unit tests passed. Each fix has new tests.
- Installed Metatron and Node debug builds on the TECNO KM4 test phone and launched both. A forged or malformed `com.infinitum.node://callback` redirect did not crash the app.
- `connectedDebugAndroidTest` was not run because there are no androidTest sources.

### Needs William's decision
- What to do when a blocker is reopened while items that depend on it are already DONE. Today they stay DONE.
- Eidetic lists the (masked, demo) passport and phone facts even when Identity documents consent is refused. Filtering them would change what the Identity screen shows.

## Round 69 - 2026-12-10 (Europe/Moscow), CODING-BOT-6 branch ship8h/infinitum-android-20261210

### Fixed (logic, security and privacy only; no screen, layout, style or copy changed)
- **Sign-out (Architect, Cumulus, Fabric, Gnosis, HRVST, Scalvs, Spectre, Veil):** signing out now clears the previous person's in-memory data (boards, drive and mail, messages, captures, leads, agent fleet, browsing history). The containers live for the whole process, so before this the next person to sign in on the same phone saw it. The Sign out buttons call the container's `signOut()`; only the handler changed.
- **Spectre:** lead ids are random instead of clock-based, and the repository ignores a duplicate id, so one edit can never overwrite two leads.
- **Architect:** a blocker cannot be reopened while a DONE item waits on it. New item ids skip ids already on the board.
- **Activity logs (Architect, Scalvs, Cumulus Drive):** capped at the newest 200 entries, so a long session cannot grow them without bound.
- **Scalvs:** a deep link with any path after the host (other than one trailing slash) is refused.
- **Network:** an `OfflineCache` with a very large fresh+stale window no longer overflows and expires every entry. A malformed https URL returns code -1 instead of throwing. The plain-http refusal no longer echoes the URL, because query strings can carry tokens.
- **Format:** `RelativeTime` no longer overflows for far-apart instants, so a `Long.MIN_VALUE` "never" reads as long ago instead of "just now".
- **Redaction:** `SecretRedactor` also hides `code_verifier` parameters, JSON secrets that contain escaped quotes, and JSON secrets cut off by truncation.
- **Support bundle:** header values and section titles turn every control character and the Unicode line and paragraph separators into spaces, so a value cannot forge extra bundle lines.
- **Shortcuts:** launcher labels drop bidi overrides and zero-width characters, and C1 controls become spaces.
- **Node:** scanned Wi-Fi names have control and invisible format characters removed, so a neighbour's SSID cannot spoof the Nearby list.
- **THRONE][OS:** the settings store falls back to defaults on any storage failure and never throws on save.

### Verification
- Pure-JVM core modules (`--offline`): 17 modules pass `testDebugUnitTest` with 0 failures (a11y, ai, consent, crashlog, deeplink, export, format, network, offline, power, redact, search, session, share, shortcuts, support, updates, wallet).
- Not verified in this round: `assembleDebug`, app-module unit tests and `connectedDebugAndroidTest`. The build machine's Gradle cache was wiped, and dl.google.com, plugins.gradle.org and Maven Central kept failing TLS handshakes, so androidx and AGP artifacts could not be downloaded. The app-module fixes above (sign-out reset, Spectre, Architect, Scalvs, Cumulus, Node, Throne) have unit tests but still need a full build. On the TECNO KM4 test phone, the debug builds installed in the previous round all launched without crashing.
