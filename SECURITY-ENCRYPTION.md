# Security: encryption at rest (inf512-v1)

**There is no "AES-512".** This repo implements **inf512-v1** — *512-bit key material*: a
512-bit master key, AES-256-GCM, AES-256-XTS (which consumes a 512-bit key as two 256-bit
halves), HKDF-SHA-512 and HMAC-SHA-512. Never write "AES-512" or "FIPS validated" anywhere.

Reference implementation: vendored from
`InfinitumCorp/infinitum-crypto` @ `6d7b7751354059ee594cf3635e9cdf07780da371`.
The vectors are byte-identical to upstream; `Inf5.kt` and `Xts.kt` carry local hardening changes
(listed in `third_party/UPSTREAM.md`) that do not alter the envelope bytes. The frozen envelope
`INF5 | ver=1 | alg | kdf=1 | flags=0 | salt(32) | nonce(12)/tweak(16) | ct | tag(16)/mac(64)`
and the shared known-answer vectors (`crypto/src/test/resources/inf512/inf512-v1.json`)
are the contract; CI-relevant tests fail on any drift.

## What is covered

| Data | Where | Scheme | Code |
|---|---|---|---|
| Records, tokens, prefs, config values | any module consuming `:crypto` | AES-256-GCM envelope, record id bound into HKDF info | `crypto/.../Inf5Codec.seal/open` over vendored `Inf5.kt` |
| Files, local DB pages (>= 16 bytes) | any module consuming `:crypto` | AES-256-XTS + HMAC-SHA-512, sector/offset as tweak, MAC verified before decryption | `crypto/.../Inf5Codec.sealFile/openFile` over vendored `Xts.kt` |
| Legacy/plaintext blobs | read-or-write migration | sealed once via GCM; already-sealed data passes through untouched | `Inf5Codec.migrateToGcm` |
| Device master key (64 bytes) | one per device | generated with `randomMaster()`, wrapped by an AndroidKeyStore AES-256-GCM key, persisted at `<filesDir>/inf512/master.bin` ("IFM1" layout) | `crypto/.../Inf512MasterProvider.kt`, `Inf512MasterVault` |

The master never appears on disk unwrapped and is never logged. Product code uses only
`Inf5Codec.createAndWipe { Inf512MasterProvider.getOrCreate(context) }` and the seal/open methods;
To persist small records use `EncryptedRecordStore` (below);
the primitives are not meant to be called directly by app modules. `createAndWipe` zeroes the
provider's array once the codec holds its copy, and `close()` zeroes that copy (best effort: the
JVM and the crypto provider may hold other copies).

Modules holding tokens or wallet data must use `Inf5Codec.createEncryptedAndWipe` instead: it
throws `Inf5Exception` when no master can be provisioned, so there is no plaintext fallback and
the module has to handle the failure (for example by not persisting and asking to sign in again).

`open` and `openFile` return bytes that are not an INF5 envelope unchanged, so that legacy data can
be migrated; anyone who can write the storage can therefore substitute plaintext. Data with no
legacy form (tokens, wallet data, new file formats) must be read with `openSealed` /
`openSealedFile`, which throw `Inf5Exception` for anything but an authentic envelope and have no
plaintext fallback.

`Inf5Codec` rejects a purpose or record id containing `|` or an unpaired UTF-16 surrogate:
either would let two different records derive the same key. Its public `seal` and `migrateToGcm`
take no salt or nonce: every envelope gets a fresh random pair, so app code cannot repeat a GCM
(key, nonce) pair. Fixed values are module-internal, for test vectors.

`sealFile` takes at most 16 MiB per data unit (split larger files into sectors), and `openFile`
rejects an INF5 envelope larger than `sealFile` can produce before copying or authenticating it.
The caller has already read the blob by then, so bound file reads on the caller side too.

## Record store

`EncryptedRecordStore(directory, codec)` keeps one GCM envelope per record (at most 1 MiB) and is
stricter than the codec: it has no plaintext fallback, and `get` rejects any file that is not an
authentic envelope for that purpose and id. File names are SHA-256 of the binding info; writes are
fsynced and renamed into place; reads are size-bounded. It does not detect an older envelope of the
same record being restored, or a record file being deleted. Keep `directory` in app-private storage.
`clear()` deletes all records and any temp files left by an interrupted `put` (for sign-out); it is
not a secure erase of flash storage, and writers must be stopped first.
`EncryptedRecordStoreTest` covers it on the JVM.

## Tests (all must stay green)

- Known-answer vectors against the frozen JSON (SHA-512, HMAC-SHA-512, HKDF, GCM envelopes,
  XTS raw, XTS envelopes) — `VectorsTest`.
- Round-trip through the real call path (`Inf5Codec`, not just primitives), tamper
  (single flipped byte → must fail), wrong key / wrong record id / wrong purpose /
  wrong sector, migration of plaintext, idempotent re-migration, and the no-master
  plaintext fallback — `Inf5CodecTest`, `Inf512MasterProviderTest`.

## Master-key storage and rotation

- **Storage:** AndroidKeyStore key alias `inf512-master-wrap` (AES-256-GCM, hardware-backed
  where available). It wraps/unwraps the 64-byte inf512 master, which lives only in memory.
- **Rotation:** re-wrap only. Rotating the keystore key does not change the inf512 master,
  so existing envelopes remain readable. Re-provisioning a *new* master invalidates every
  existing envelope under it — treat that as a data reset, migrating per-record only if the
  old master can still be recovered. There is deliberately no silent re-provision: if the
  stored blob cannot be unwrapped, provisioning returns null rather than minting a new key.
  The same applies to the wrap key: it is generated only while no `master.bin` exists, so a failed
  alias lookup never replaces the key an existing master is wrapped under.
- **Provisioning safety:** first-run provisioning is serialized across threads and, with a file
  lock (`<filesDir>/inf512.lock`), across processes of the app; the master file is fsynced before
  being renamed into place, then its directory and `<filesDir>` are fsynced (best effort) so a
  power cut does not drop the new master after data has been sealed under it.
  A temp file left by a process killed before that rename holds a wrapped master that was never
  used; the next first-run provisioning deletes it.
- **Backup and device transfer:** the host app sets `allowBackup="false"` and, for Android 12+,
  `app/src/main/res/xml/data_extraction_rules.xml`, which excludes all app data from cloud backup
  and device-to-device transfer. A copied `master.bin` could not be unwrapped on another device
  and would leave that install in the plaintext fallback. Any new app module needs the same rules.
- **Fallback:** when no master can be provisioned, a codec from `create`/`createAndWipe` (not
  `createEncryptedAndWipe`, which throws) stores/returns plaintext and
  logs ONE warning (`Inf512Master` tag). Reading an already-sealed INF5 envelope in this state
  throws `Inf5Exception` instead of returning ciphertext as data; `migrateToGcm` leaves it untouched.

## Host app manifest

The app manifest sets `usesCleartextTraffic="false"`, because Android 8.x (minSdk 26) otherwise
allows cleartext HTTP. This is a platform policy that well-behaved network stacks honour, not a
block on raw sockets; the app requests no network permission today. `ManifestSecurityTest` pins
it, the backup rules above and the single exported activity, in the source manifest only (the
merged manifest is not checked).

It also sets an empty `taskAffinity`, so other apps cannot claim affinity with its tasks. On
API 26-29 this only partly mitigates task hijacking (StrandHogg): the second variant needs the OS
patch, which the Android guidance ties to API 30+. Keep new activities free of their own
`taskAffinity` and of `allowTaskReparenting="true"`.

## What is deliberately NOT covered

- Transport/TLS and network traffic at large — out of scope here.
- Searchable fields: anything you need to query in SQL stays plaintext; GCM envelopes are
  opaque. Derive purpose-specific subkeys via `Inf5.hkdfSha512` if needed later.
- Tampered magic bytes: legacy pass-through means a blob that no longer starts with `INF5` is
  treated as plaintext by `open`/`openFile`, so the caller gets the raw bytes (never decrypted
  data). Damage to any single byte of version/alg/kdf/flags is rejected. `openSealed` and
  `openSealedFile` reject all of these.
- Cross-envelope rollback/reordering: HMAC authenticates each envelope; an attacker with
  write access can still swap two whole valid envelopes. Bind ids into info and keep a
  manifest if that matters to a given product module.
- Keys in a compromised running process, metadata (sizes, timing), third-party SDK internals,
  and anything written by modules that do not route through `:crypto`.
- Robolectric covers file/wrap logic on the JVM. Real-device AndroidKeyStore behaviour is NOT
  tested: this repo has no instrumented tests yet.

## Wiring status

This branch establishes the `:crypto` library and the keystore-backed master provider plus
codec facade, proven end-to-end by the placeholder `:app`. Application modules as they land
(auth/Cumulus ID, wallet, AI client) MUST persist user data through this facade; that wiring
lands with each module.
