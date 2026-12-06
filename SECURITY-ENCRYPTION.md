# Security: encryption at rest (inf512-v1) — infinitum-android

**There is no "AES-512".** inf512-v1 means *512-bit key material*: a 64-byte master key,
AES-256-XTS (which consumes a 512-bit key as two 256-bit halves), AES-256-GCM, and
SHA-512-based HKDF/HMAC. Envelope format and primitives are the frozen reference from
`InfinitumCorp/infinitum-crypto` @ `6d7b775` (see `third_party/UPSTREAM.md`); the shared
vectors in `crypto/src/test/resources/inf512/inf512-v1.json` are the contract and are
verified on every build.

## What is covered, and where

| Data | Path | Scheme |
|---|---|---|
| Records, messages, tokens, prefs/config values | `crypto/.../Inf5Codec.seal/open` → vendored `Inf5` | AES-256-GCM, fresh 96-bit nonce, HKDF-SHA-512 subkey per envelope (fresh 32-byte salt), AAD = header + info |
| Files, local DB pages, blobs ≥ 16 bytes | `crypto/.../Inf5Codec.sealFile/openFile` → vendored `Xts` | AES-256-XTS + HMAC-SHA-512 over header/salt/tweak/ciphertext/info, MAC verified before decryption; sector AND file id bound into the HKDF info string |
| Master key at rest | `crypto/.../Inf512MasterProvider`, `Inf512MasterVault` | 64 random bytes (`Inf5.randomMaster()`), wrapped by a non-exportable AndroidKeyStore AES-256-GCM key, persisted under `<filesDir>/inf512/master.bin` ("IFM1" layout). The unwrapped master is never written to disk or logged. |

Every seal binds purpose + record/file id (+ sector for files) into
`info = "inf512-v1|infinitum-android|<purpose>|<id>"` per the work definition.

## Tests (the contract)

`:crypto:testDebugUnitTest`, 32 tests:
known-answer vectors from the shared JSON (byte-exact envelopes, proving Kotlin ↔ Node/OpenSSL
parity), round-trip through `Inf5Codec` (the real call path), single-byte tamper must fail,
wrong key / wrong purpose / wrong record id / wrong sector must fail, migration idempotency,
corrupt-master-file rejection, and the no-master plaintext fallback.

Run: `gradlew.bat :crypto:testDebugUnitTest`

## Master-key storage, loss, and rotation

- One master per device/user, provisioned on first use.
- Backed by AndroidKeyStore hardware protection where available; StrongBox is used when the
  vendor enables it by default. Losing the AndroidKeyStore key (factory reset, keystore
  invalidation) loses the master and therefore every envelope sealed under it — accepted
  trade-off for at-rest confidentiality. A corrupt master file is rejected, not silently
  re-provisioned (a silent reset would pretend old data is readable when it never will be).
- Rotation of *envelope* keys is automatic (fresh salt ⇒ fresh subkey per envelope). Rotation of
  the *master* itself (re-sealing everything under a new master) is not implemented yet; it needs
  an online pass over all stored envelopes and lands with the first feature that stores enough
  data to need it.

## Migration

Legacy/plaintext rows are migrated on read/write through `Inf5Codec.migrateToGcm`: plaintext in
→ GCM envelope out; anything with a valid INF5 header passes through untouched. Inherited caveat
(from upstream): plaintext that coincidentally begins with a valid 8-byte INF5 header would be
skipped — call migration only on data you know is legacy or current. While a device has no
master key configured, writes stay plaintext (one logged warning) so behaviour is unchanged;
such legacy blobs are returned as-is on read even after a master later exists.

## What is deliberately NOT covered

- **Transport/TLS** — network traffic is out of scope here.
- **Searchable/indexed fields** — any field you need to query in SQL stays plaintext by design.
- **Third-party internals** — data inside SDK-managed stores we do not control.
- **Key compromise in a running process**, metadata (sizes, timing, info strings), screenshots,
  backups exported by the user to unencrypted destinations.
- **Multi-user/org keys on one device** — currently one device-scoped master; per-user keys land
  with multi-account support.
- FIPS: nothing here is validated; do not claim it.

## Known limits

- XTS alone gives confidentiality only; the HMAC layer covers each envelope but does not stop an
  attacker replacing a whole file with an older valid one (rollback). Bind timestamps into ids if
  that matters.
- Random 96-bit GCM nonces are safe for ~2^32 messages per subkey; fresh salt per envelope keeps
  each one under its own subkey.
