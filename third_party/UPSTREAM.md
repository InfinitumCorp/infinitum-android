# third_party — inf512-v1 vendored reference

Upstream: https://github.com/InfinitumCorp/infinitum-crypto
Branch: `feat/inf512-v1`
Commit: `6d7b7751354059ee594cf3635e9cdf07780da371` ("Add README and SECURITY-ENCRYPTION.md")

## What is vendored where

| Upstream file | Vendored as | Notes |
|---|---|---|
| `android/src/main/kotlin/com/infinitum/crypto/Inf5.kt` | `crypto/src/main/kotlin/com/infinitum/crypto/Inf5.kt` | byte-identical |
| `android/src/main/kotlin/com/infinitum/crypto/Xts.kt` | `crypto/src/main/kotlin/com/infinitum/crypto/Xts.kt` | byte-identical |
| `vectors/inf512-v1.json` | `crypto/src/test/resources/inf512/inf512-v1.json` | byte-identical; consumed by `VectorsTest` |
| `vectors/inf512-v1.json` | `third_party/inf512-v1/vectors/inf512-v1.json` | byte-identical archival copy |
| `README.md`, `SECURITY-ENCRYPTION.md` | `third_party/inf512-v1/` | upstream docs kept alongside the archive |

Byte-identity is the contract: the frozen INF5 envelope and the shared known-answer
vectors must not drift. The Gradle wrapper is a project-scaffold artifact, not part of
the vendored reference.

New code added in this repo (keystore master provider, codec facade, tests) lives in
the same package but is NOT vendored upstream; it wraps the reference.
