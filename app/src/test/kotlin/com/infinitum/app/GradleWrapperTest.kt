package com.infinitum.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.Properties

/**
 * Pins the committed Gradle wrapper, a binary that every build executes and review cannot read.
 * Both checksums are the ones Gradle publishes for this version at
 * https://gradle.org/release-checksums/; update them together with the version when upgrading.
 *
 * The wrapper runs before any test does, so this flags a replaced jar for review and CI; it does
 * not stop one from executing.
 */
class GradleWrapperTest {

    private val version = "8.11.1"
    private val distributionSha256 = "f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6"
    private val wrapperJarSha256 = "2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046"

    /** The project root is the parent of the module directory (see [ManifestSecurityTest]). */
    private fun wrapperFile(name: String) =
        File(System.getProperty("app.dir") ?: ".", "../gradle/wrapper/$name")

    @Test
    fun wrapperJarIsThePublishedOne() {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(wrapperFile("gradle-wrapper.jar").readBytes())
        assertEquals(wrapperJarSha256, digest.joinToString("") { "%02x".format(it.toInt() and 0xff) })
    }

    @Test
    fun distributionIsFetchedFromGradleOverHttps_andChecksumPinned() {
        val properties = Properties()
        wrapperFile("gradle-wrapper.properties").inputStream().use { properties.load(it) }

        assertEquals(
            "https://services.gradle.org/distributions/gradle-$version-bin.zip",
            properties.getProperty("distributionUrl"),
        )
        assertEquals(distributionSha256, properties.getProperty("distributionSha256Sum"))
        assertEquals("true", properties.getProperty("validateDistributionUrl"))
    }
}
