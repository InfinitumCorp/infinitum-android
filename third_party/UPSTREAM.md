# third_party — inf512-v1 vendored reference

Upstream: https://github.com/InfinitumCorp/infinitum-crypto
Branch: `feat/inf512-v1`
Commit: `6d7b7751354059ee594cf3635e9cdf07780da371` ("Add README and SECURITY-ENCRYPTION.md")

## What is vendored where

| Upstream file | Vendored as | Notes |
|---|---|---|
| `android/src/main/kotlin/com/infinitum/crypto/Inf5.kt` | `crypto/src/main/kotlin/com/infinitum/crypto/Inf5.kt` | **modified here**, see below |
| `android/src/main/kotlin/com/infinitum/crypto/Xts.kt` | `crypto/src/main/kotlin/com/infinitum/crypto/Xts.kt` | **modified here**, see below |
| `vectors/inf512-v1.json` | `crypto/src/test/resources/inf512/inf512-v1.json` | byte-identical; consumed by `VectorsTest` |
| `vectors/inf512-v1.json` | `third_party/inf512-v1/vectors/inf512-v1.json` | byte-identical archival copy |
| `README.md`, `SECURITY-ENCRYPTION.md` | `third_party/inf512-v1/` | upstream docs kept alongside the archive |

The frozen INF5 envelope and the shared known-answer vectors are the contract and must not
drift; `VectorsTest` pins the SHA-256 of the vectors file. The Gradle wrapper is a
project-scaffold artifact, not part of the vendored reference.

## Local changes to `Inf5.kt` and `Xts.kt`

Both were vendored byte-identical (commit `6599e0a` of this repo) and hardened afterwards.
The known-answer vectors still reproduce byte for byte. `git diff 6599e0a HEAD -- crypto/src/main`
shows the changes among the rest of the module; carry these upstream before re-vendoring, or a
fresh copy will silently undo them:

- `Inf5.info` rejects `|` with `Inf5Exception` instead of `IllegalArgumentException`.
- `Inf5.hkdfSha512` enforces the RFC 5869 length cap, accepts an empty salt, and zeroes its
  PRK and intermediate blocks, including the copy of the previous block in each HMAC input.
- `Inf5.sealGcm` and `Xts.seal` reject salt, nonce and tweak lengths that `open` cannot parse.
- `Xts.crypt` caps one data unit at 16 MiB (`Xts.MAX_DATA_UNIT`).
- `Xts.crypt` encrypts full blocks in 4 KiB chunks instead of one cipher call per block, and
  wipes the chunk buffers. Output is unchanged (`XtsStealingVectorsTest`).
- `Inf5.sealGcm`/`openGcm` and `Xts.crypt`/`seal`/`open` zero the derived keys they copy.
- `Xts.crypt` advances the tweak in place and wipes it, its key slices (also used for the
  equal-halves check) and the temporaries of the stolen-ciphertext blocks. Best effort: the
  JCE ciphers keep their own key copies.

New code added in this repo (keystore master provider, codec facade, tests) lives in
the same package but is NOT vendored upstream; it wraps the reference.
