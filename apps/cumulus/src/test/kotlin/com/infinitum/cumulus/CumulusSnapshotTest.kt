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
}
