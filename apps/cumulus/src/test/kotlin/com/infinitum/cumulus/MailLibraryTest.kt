package com.infinitum.cumulus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MailLibraryTest {

    private val messages = listOf(
        MailMessage("old", "A", "Old", "body", receivedAt = 1L),
        MailMessage("new", "B", "New", "body", receivedAt = 3L),
        MailMessage("mid", "C", "Mid", "body", receivedAt = 2L, unread = false),
    )

    private fun library() = MailLibrary(messages) { 99L }

    @Test
    fun inboxIsNewestFirst() {
        assertEquals(listOf("new", "mid", "old"), library().inbox().map { it.id })
    }

    @Test
    fun unreadCountCountsOnlyUnreadInInbox() {
        val lib = library()
        assertEquals(2, lib.unreadCount())
        lib.markRead("new")
        assertEquals(1, lib.unreadCount())
    }

    @Test
    fun markReadOnlyChangesTheTarget() {
        val lib = library()
        assertEquals(MailResult.Ok, lib.markRead("old"))
        assertFalse(lib.find("old")!!.unread)
        assertTrue(lib.find("new")!!.unread)
    }

    @Test
    fun markReadUnknownIdIsRejected() {
        val result = library().markRead("nope")
        assertTrue(result is MailResult.Rejected)
    }

    @Test
    fun archiveHidesFromInboxButKeepsMessage() {
        val lib = library()
        assertEquals(MailResult.Ok, lib.archive("new"))
        assertEquals(listOf("mid", "old"), lib.inbox().map { it.id })
        assertTrue(lib.find("new") != null)
        assertTrue(lib.find("new")!!.archived)
    }

    @Test
    fun archiveUnknownIdIsRejected() {
        assertTrue(library().archive("nope") is MailResult.Rejected)
    }

    @Test
    fun sendRecordsValidDraftInSentNewestFirst() {
        val lib = library()
        assertEquals(MailResult.Ok, lib.send("  someone@example.com ", " Hi ", " Hello there "))
        assertEquals(MailResult.Ok, lib.send("other@example.org", "Second", "Body"))
        val sent = lib.sent.value
        assertEquals(2, sent.size)
        assertEquals("other@example.org", sent[0].to)
        assertEquals("someone@example.com", sent[1].to)
        assertEquals("Hi", sent[1].subject)
        assertEquals("Hello there", sent[1].body)
        assertEquals(99L, sent[1].sentAt)
    }

    @Test
    fun sendRejectsInvalidRecipient() {
        val lib = library()
        assertTrue(lib.send("not-an-address", "Hi", "Body") is MailResult.Rejected)
        assertTrue(lib.send("", "Hi", "Body") is MailResult.Rejected)
        assertTrue(lib.send("a@b..c", "Hi", "Body") is MailResult.Rejected)
        assertTrue(lib.send("a@b.c.", "Hi", "Body") is MailResult.Rejected)
        assertTrue(lib.send("a@b.c\u0000x", "Hi", "Body") is MailResult.Rejected)
        assertTrue(lib.send("a".repeat(250) + "@b.co", "Hi", "Body") is MailResult.Rejected)
        assertTrue(lib.sent.value.isEmpty())
        assertTrue(lib.send("first.last@mail.example.co.uk", "Hi", "Body") is MailResult.Ok)
    }

    @Test
    fun sendRejectsBlankSubjectAndBody() {
        val lib = library()
        assertTrue(lib.send("a@b.co", "   ", "Body") is MailResult.Rejected)
        assertTrue(lib.send("a@b.co", "Hi", "   ") is MailResult.Rejected)
        assertTrue(lib.sent.value.isEmpty())
    }

    @Test
    fun sendRejectsOverlongSubjectAndBody() {
        val lib = library()
        val longSubject = "s".repeat(MailLibrary.MAX_SUBJECT_LENGTH + 1)
        val longBody = "b".repeat(MailLibrary.MAX_BODY_LENGTH + 1)
        assertTrue(lib.send("a@b.co", longSubject, "Body") is MailResult.Rejected)
        assertTrue(lib.send("a@b.co", "Hi", longBody) is MailResult.Rejected)
        assertTrue(lib.sent.value.isEmpty())
    }

    @Test
    fun sentMailStaysOutOfInboxAndIsNotAffectedByArchive() {
        val lib = library()
        assertTrue(lib.send("a@b.co", "Hi", "Body") is MailResult.Ok)
        assertEquals(1, lib.sent.value.size)
        assertEquals(listOf("new", "mid", "old"), lib.inbox().map { it.id })
        lib.archive("new")
        assertEquals(1, lib.sent.value.size)
        assertEquals("a@b.co", lib.sent.value.first().to)
    }

    @Test
    fun demoMailboxHasNoMilitaryTerms() {
        val text = DemoMail.messages.joinToString(" ") { "${it.from} ${it.subject} ${it.body}" }.lowercase()
        listOf("military", "defense", "odin", "aether", "e(o)n", "argus", "daemon").forEach {
            assertFalse("demo mail must not mention $it", text.contains(it))
        }
        assertTrue(DemoMail.messages.isNotEmpty())
    }

    @Test
    fun subjectWithLineBreakIsRejected() {
        val lib = library()
        val result = lib.send("a@b.co", "Hi\r\nBcc: victim@x.co", "body")
        assertTrue(result is MailResult.Rejected)
        assertTrue(lib.sent.value.isEmpty())
    }

    @Test
    fun resetRestoresTheInboxAndForgetsSentMail() {
        val lib = library()
        lib.markRead("old")
        lib.archive("new")
        assertEquals(MailResult.Ok, lib.send("someone@example.com", "Hi", "Private"))

        lib.reset()

        assertEquals(messages, lib.messages.value)
        assertTrue(lib.sent.value.isEmpty())
    }

    @Test
    fun recipientWithInvisibleOrUnicodeSpaceCharactersIsRejected() {
        val lib = library()
        listOf("a\u202Eoc.b@x.co", "a\u200B@b.co", "a\u00A0b@c.co", "a@b\u2003.co").forEach {
            assertTrue("must refuse ${it.length}-char recipient", lib.send(it, "Hi", "Body") is MailResult.Rejected)
        }
        assertTrue(lib.sent.value.isEmpty())
        assertTrue(MailLibrary.isValidRecipient("someone@example.com"))
    }

    @Test
    fun subjectWithUnicodeLineSeparatorOrBidiOverrideIsRejected() {
        val lib = library()
        assertTrue(lib.send("a@b.co", "Hi\u2028Bcc: victim@x.co", "body") is MailResult.Rejected)
        assertTrue(lib.send("a@b.co", "Invoice \u202Efdp.exe", "body") is MailResult.Rejected)
        assertTrue(lib.sent.value.isEmpty())
        assertEquals(MailResult.Ok, lib.send("a@b.co", "Привет — hello", "body"))
    }
}
