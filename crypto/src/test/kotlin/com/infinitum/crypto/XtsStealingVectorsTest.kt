package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/**
 * Known answers for raw AES-256-XTS at the ciphertext-stealing, block and bulk-chunk boundaries,
 * which the frozen vectors barely reach. A round-trip cannot catch a mistake that encrypt and decrypt
 * share, so these come from OpenSSL (Node's `aes-256-xts`), with SHA-256 of each ciphertext:
 *
 *   key[i] = (7i + 3) mod 256, plaintext[i] = (31i + 11) mod 256,
 *   tweak = the sector number as 8 little-endian bytes followed by 8 zero bytes.
 */
class XtsStealingVectorsTest {
    private class Kat(val sector: Long, val length: Int, val ciphertextSha256: String)

    private val key = ByteArray(64) { (it * 7 + 3).toByte() }

    private val kats = listOf(
        Kat(0x0L, 16, "1fc23d26a164da19e928ec84b9758be2fa4944391261b349c671bd662601d013"),
        Kat(0x0L, 17, "39594f2b0a113c67e6629071e5d61f940f30bfa27add93c898e752399d0e4414"),
        Kat(0x0L, 31, "216a9166139ba62576bc21478948cd1d85fd60207c319997e01c870f6c2f33b0"),
        Kat(0x0L, 32, "d7ebb27bce92c19a821242e122a9a48fab929cf7af49407a9c4cb0d8ee36f752"),
        Kat(0x0L, 33, "454986adc9253d36af6c6730bb1ff26135b669939313f11b9e80889ec1863b85"),
        Kat(0x0L, 47, "20d61a31845d8cfd9f2f0519d6c5e2ebb2d68c37abe4043b6d7f12aa9fc2a82b"),
        Kat(0x0L, 4095, "b45edc1de6a940a692cec324a4d53ece94aae60701cfcaea9acfb6d9aeeffc43"),
        Kat(0x0L, 4096, "a973c4ee2c4d369c47d4bebfe48ca59c1d1d2b78d970188fee19fd8e88fade07"),
        Kat(0x0L, 4097, "f2928dafbfa2733ee000599386d803517bccc3367e0f321395fc2e482c4a04c8"),
        Kat(0x123456789abcdefL, 16, "461f6664ba0a08aad1719001f1325377d4ea3a9ee06c4be93dd18b87873c1e13"),
        Kat(0x123456789abcdefL, 17, "c00d91ae50836f9bf1d545e5362bc2b6690b16cf264a65a727516b94a864feea"),
        Kat(0x123456789abcdefL, 31, "2fe04f33a10a2ffa1d53bbccf8edfc88b82db52b48c566b7ff264af2ec77b183"),
        Kat(0x123456789abcdefL, 32, "da8cacd90c72f4d7091a52f6d22164dc716cdd12773291fc92d8e864a672d1c2"),
        Kat(0x123456789abcdefL, 33, "478b7a634ec55c3a07e0ac0b27b052953d38d96a66f727394bef4dc293a75baf"),
        Kat(0x123456789abcdefL, 47, "b534fc9d6c4fab708608cc9a84fd0019d569a8f1a6244c9a15a2db3188320bbe"),
        Kat(0x123456789abcdefL, 4095, "0c10797c997cceeeb799b29f0d5d30d3286fa669db7f21b611e65fcebd8d3305"),
        Kat(0x123456789abcdefL, 4096, "c67168924b77d446f0b83ca9e6d9db69824377e8f6ef3683d80d38407b5acbe8"),
        Kat(0x123456789abcdefL, 4097, "ebc4f519dedc6d3f7576a09ac670b9c72c3cbbafa11cf1a91d6add927e6ba8a4"),
        Kat(0x0L, 8192, "fc5f6a30632a4c1bbb0bdab9b55280c016ee9203b1a3eec62ddf02cd608dc50a"),
        Kat(0x0L, 8193, "b53915451d8cf14d18aa0dc91177046d301ae50f70efddb5c5bbde06ba19f4a0"),
        Kat(0x0L, 8207, "7565a53db10ab38e6b5271a4f6b20449b581ed7bedadcd4009811d7518d4eca2"),
        Kat(0x0L, 12305, "45380b327055a9de997314afb344532fccfcf91692bb45344d9fe43a53d01edc"),
        Kat(0x0L, 1048576, "87ee5ee1c3fb2f774777033893e38a365c3440eade78bbbb6601c07b185dc7df"),
        Kat(0x0L, 1048581, "fbc6cc75c92087a0c0113a430a7940e8c9e4522c956ce32cac4a7c7494bebcb9"),
        Kat(0x123456789abcdefL, 8192, "00dc0e358833a1d88ab2c46e727931a3255346e0a84b0939f6d384f88000c6b3"),
        Kat(0x123456789abcdefL, 8193, "585e59d9af00393b92658c1c62fcc5026cc895018ea7364a7d553e1c9c57ae12"),
        Kat(0x123456789abcdefL, 8207, "759ced6b178ffeacc07a50b93f36722d367b94d0e0f924dd1efc1583577d581e"),
        Kat(0x123456789abcdefL, 12305, "1e58044a2aa20eefb169d0c48470c86d618e0cd1f7932704181340be2d036753"),
        Kat(0x123456789abcdefL, 1048576, "ad5616f80f08cdeddf24a088a32414dad3b2187c8c3e8c9f5e1e041adf20250e"),
        Kat(0x123456789abcdefL, 1048581, "f1ab881aeb3dc6d38a54f2af80e0de07f588a4e919894e9307e8776858df545c"),
    )

    private fun sha256Hex(b: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun encrypt_matchesOpenSsl_andDecryptInverts() {
        for (kat in kats) {
            val label = "sector ${kat.sector}, ${kat.length} bytes"
            val plaintext = ByteArray(kat.length) { (it * 31 + 11).toByte() }
            val tweak = Xts.tweakFromSector(kat.sector)

            val ciphertext = Xts.crypt(key, tweak, plaintext, true)

            assertEquals(label, kat.ciphertextSha256, sha256Hex(ciphertext))
            assertArrayEquals(label, plaintext, Xts.crypt(key, tweak, ciphertext, false))
        }
    }

    /** [Xts.crypt] wipes and advances buffers in place; none of them may be the caller's. */
    @Test fun crypt_leavesItsInputsUntouched() {
        val tweak = Xts.tweakFromSector(5L)
        for (length in listOf(16, 17, 4096, 4097)) {
            for (encrypt in listOf(true, false)) {
                val label = "$length bytes, encrypt $encrypt"
                val k = key.copyOf()
                val tw = tweak.copyOf()
                val data = ByteArray(length) { it.toByte() }

                Xts.crypt(k, tw, data, encrypt)

                assertArrayEquals(label, key, k)
                assertArrayEquals(label, tweak, tw)
                assertArrayEquals(label, ByteArray(length) { it.toByte() }, data)
            }
        }
    }
}
