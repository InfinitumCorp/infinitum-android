package com.infinitum.cumulus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CumulusSnapshotTest {

    @Test
    fun filesAndMailSurviveARoundTrip() {
        val drive = DriveLibrary()
        val mail = MailLibrary()
        drive.addFolder(null, "Отчёты \"2026\"")
        drive.addFile("docs", "plan.txt", 42)
        drive.delete("media")
        mail.markRead("m-welcome")
        mail.archive("m-brief")
        mail.send("a@example.com", "Hi", "Line one\nLine two")

        val drive2 = DriveLibrary()
        val mail2 = MailLibrary()
        CumulusSnapshot.restore(CumulusSnapshot.encode(drive, mail), drive2, mail2)

        assertEquals(drive.items.value, drive2.items.value)
        assertEquals(drive.activity.value, drive2.activity.value)
        assertEquals(mail.messages.value, mail2.messages.value)
        assertEquals(mail.sent.value, mail2.sent.value)
    }

    @Test
    fun damagedDataThrowsAndChangesNothing() {
        val drive = DriveLibrary()
        val mail = MailLibrary()
        val good = CumulusSnapshot.encode(drive, mail)
        drive.addFolder(null, "Keep me")
        val before = drive.items.value

        listOf("", "not json", "{}", good.replace("\"version\":1", "\"version\":99"), good.replace("\"sent\":", "\"lost\":"))
            .forEach { bad ->
                assertThrows(Exception::class.java) { CumulusSnapshot.restore(bad, drive, mail) }
            }
        assertEquals(before, drive.items.value)
    }

    @Test
    fun snapshotsThatWouldCrashOrHangTheDriveAreRefused() {
        fun item(id: String, parent: String?, folder: Boolean = true, size: Long = 0) =
            """{"id":"$id",${if (parent != null) "\"parentId\":\"$parent\"," else ""}"name":"$id","folder":$folder,"size":$size}"""
        fun msg(id: String) =
            """{"id":"$id","from":"a@b.c","subject":"s","body":"b","receivedAt":1,"unread":true,"archived":false}"""
        fun snap(items: List<String>, messages: List<String> = emptyList()) =
            """{"version":1,"items":[${items.joinToString(",")}],"activity":[],"messages":[${messages.joinToString(",")}],"sent":[]}"""

        val drive = DriveLibrary()
        val mail = MailLibrary()
        CumulusSnapshot.restore(snap(listOf(item("a", null), item("b", "a"), item("f", "b", folder = false, size = 5))), drive, mail)
        assertEquals(3, drive.items.value.size)
        val before = drive.items.value

        listOf(
            snap(listOf(item("a", null), item("a", null))),
            snap(listOf(item("a", "missing"))),
            snap(listOf(item("f", null, folder = false), item("x", "f"))),
            snap(listOf(item("a", "b"), item("b", "a"))),
            snap(listOf(item("a", "a"))),
            snap(listOf(item("f", null, folder = false, size = -1))),
            snap(listOf(item("f", null, folder = false, size = Long.MAX_VALUE), item("g", null, folder = false, size = 1))),
            snap(listOf(item("a", null)), listOf(msg("m"), msg("m"))),
        ).forEach { bad ->
            assertThrows(Exception::class.java) { CumulusSnapshot.restore(bad, drive, mail) }
        }
        assertEquals(before, drive.items.value)
    }
}
