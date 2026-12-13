package com.infinitum.crypto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.spec.SecretKeySpec

class Inf512WrapKeySelectionTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = SecretKeySpec(ByteArray(32) { 1 }, "AES")

    private fun absent() = File(tmp.root, "master.bin")

    @Test fun existingKey_isUsedWithoutGenerating() {
        for (file in listOf(absent(), tmp.newFile("present.bin"))) {
            val got = Inf512MasterProvider.selectWrapKey(file, key) { fail("must not generate"); key }
            assertSame(key, got)
        }
    }

    @Test fun firstRun_generatesAKey() {
        assertSame(key, Inf512MasterProvider.selectWrapKey(absent(), null) { key })
    }

    @Test fun missingKeyWithExistingMaster_neverGenerates() {
        var generated = false
        assertThrows(Inf5Exception::class.java) {
            Inf512MasterProvider.selectWrapKey(tmp.newFile("master.bin"), null) { generated = true; key }
        }
        assertFalse(generated)
    }
}
