package com.infinitum.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pins the security settings of the app's source manifest and backup rules. It does not see the
 * merged manifest, so attributes contributed by libraries are not covered.
 */
class ManifestSecurityTest {

    private val android = "http://schemas.android.com/apk/res/android"

    /** Gradle runs unit tests in the module directory; other runners set `app.dir`. */
    private fun root(path: String): Element {
        val file = File(System.getProperty("app.dir") ?: ".", path)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.all(tag: String): List<Element> =
        getElementsByTagName(tag).let { list -> (0 until list.length).map { list.item(it) as Element } }

    private fun application(): Element = root("src/main/AndroidManifest.xml").all("application").single()

    @Test
    fun cleartextTrafficIsDisabled() {
        // Android 8.x, still supported through minSdk 26, allows cleartext unless told not to.
        assertEquals("false", application().getAttributeNS(android, "usesCleartextTraffic"))
    }

    @Test
    fun backupIsDisabled_andDeviceTransferExcludesEveryDomain() {
        val application = application()
        assertEquals("false", application.getAttributeNS(android, "allowBackup"))
        assertEquals("@xml/data_extraction_rules", application.getAttributeNS(android, "dataExtractionRules"))

        val domains = setOf(
            "root", "file", "database", "sharedpref", "external",
            "device_root", "device_file", "device_database", "device_sharedpref",
        )
        val rules = root("src/main/res/xml/data_extraction_rules.xml")
        for (section in listOf("cloud-backup", "device-transfer")) {
            val element = rules.all(section).single()
            assertEquals(section, emptyList<Element>(), element.all("include"))
            val excluded = element.all("exclude").filter { it.getAttribute("path") == "." }
            assertEquals(section, domains, excluded.map { it.getAttribute("domain") }.toSet())
        }
    }

    @Test
    fun onlyTheLauncherActivityIsExported() {
        val components = listOf("activity", "activity-alias", "service", "receiver", "provider")
        val exported = components.flatMap { application().all(it) }
            .filter { it.getAttributeNS(android, "exported") == "true" }
            .map { it.getAttributeNS(android, "name") }
        assertEquals(listOf(".MainActivity"), exported)
    }

    @Test
    fun noTaskAffinity_andNoReparenting() {
        // Partial defence against task hijacking (StrandHogg v1) on API 26-29, still supported.
        val application = application()
        // hasAttributeNS: an absent attribute also reads as "", but means "the package name".
        assertTrue(application.hasAttributeNS(android, "taskAffinity"))
        assertEquals("", application.getAttributeNS(android, "taskAffinity"))

        val activities = application.all("activity") + application.all("activity-alias")
        for (element in listOf(application) + activities) {
            assertEquals("", element.getAttributeNS(android, "taskAffinity"))
            assertTrue(element.getAttributeNS(android, "allowTaskReparenting") != "true")
        }
    }
}
