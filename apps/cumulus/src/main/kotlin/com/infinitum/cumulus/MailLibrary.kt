package com.infinitum.cumulus

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One message in the demo mailbox. Demo data only; nothing is read from or sent to a real account. */
data class MailMessage(
    val id: String,
    val from: String,
    val subject: String,
    val body: String,
    val receivedAt: Long,
    val unread: Boolean = true,
    val archived: Boolean = false,
)

sealed interface MailResult {
    data object Ok : MailResult
    data class Rejected(val reason: String) : MailResult
}

/**
 * Cumulus Mail rules. Pure Kotlin so they are testable without Android.
 * Rules: a message needs a valid recipient, a non-blank subject and a non-blank body.
 * Reading marks a message as read; archiving hides it from the inbox but keeps it.
 * Sending only adds the message to the local Sent list. No network call is made.
 */
class MailLibrary(
    initial: List<MailMessage> = DemoMail.messages,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val startMessages = initial
    private val mutableMessages = MutableStateFlow(initial)
    val messages: StateFlow<List<MailMessage>> = mutableMessages.asStateFlow()

    private val mutableSent = MutableStateFlow<List<SentMail>>(emptyList())
    val sent: StateFlow<List<SentMail>> = mutableSent.asStateFlow()

    /** Back to the starting inbox with nothing sent. Called on sign-out. */
    fun reset() {
        mutableMessages.value = startMessages
        mutableSent.value = emptyList()
    }

    /** Inbox: not archived, newest first. */
    fun inbox(): List<MailMessage> =
        messages.value.filterNot { it.archived }.sortedByDescending { it.receivedAt }

    fun unreadCount(): Int = inbox().count { it.unread }

    fun find(id: String): MailMessage? = messages.value.firstOrNull { it.id == id }

    fun markRead(id: String): MailResult {
        if (find(id) == null) return MailResult.Rejected("Unknown message.")
        mutableMessages.value = messages.value.map { if (it.id == id) it.copy(unread = false) else it }
        return MailResult.Ok
    }

    fun archive(id: String): MailResult {
        if (find(id) == null) return MailResult.Rejected("Unknown message.")
        mutableMessages.value = messages.value.map { if (it.id == id) it.copy(archived = true) else it }
        return MailResult.Ok
    }

    /** Validates a draft and records it in Sent. Does not contact any server. */
    fun send(rawTo: String, rawSubject: String, rawBody: String): MailResult {
        val to = rawTo.trim()
        val subject = rawSubject.trim()
        val body = rawBody.trim()
        return when {
            !isValidRecipient(to) -> MailResult.Rejected("Enter a valid recipient address.")
            subject.isEmpty() -> MailResult.Rejected("Subject cannot be empty.")
            // A line break in a subject is a header-injection vector once a real transport sends it.
            // U+2028/U+2029 are line breaks too; invisible format characters (bidi overrides) are refused alike.
            subject.any { it.isISOControl() || isUnicodeLineBreak(it) || isFormatChar(it) } ->
                MailResult.Rejected("Subject cannot contain line breaks.")
            subject.length > MAX_SUBJECT_LENGTH -> MailResult.Rejected("Subject is longer than $MAX_SUBJECT_LENGTH characters.")
            body.isEmpty() -> MailResult.Rejected("Message cannot be empty.")
            body.length > MAX_BODY_LENGTH -> MailResult.Rejected("Message is longer than $MAX_BODY_LENGTH characters.")
            else -> {
                mutableSent.value = listOf(SentMail(to, subject, body, now())) + mutableSent.value
                MailResult.Ok
            }
        }
    }

    data class SentMail(val to: String, val subject: String, val body: String, val sentAt: Long)

    companion object {
        const val MAX_SUBJECT_LENGTH = 200
        const val MAX_BODY_LENGTH = 10_000
        /** RFC 5321 path limit. */
        const val MAX_RECIPIENT_LENGTH = 254

        // Domain labels must be non-empty, so "a@b..c", "a@.b.c" and "a@b.c." are refused.
        private val EMAIL = Regex("^[^@\\s]+@(?:[^@\\s.]+\\.)+[^@\\s.]+$")

        /**
         * Control characters (NUL, ESC, ...) would reach the To header of a real transport. Unicode
         * spaces (no-break space) slip past the regex's ASCII `\s`, and invisible format characters
         * (a right-to-left override, a zero-width space) make the address in Sent read as another one.
         */
        fun isValidRecipient(to: String): Boolean =
            to.length <= MAX_RECIPIENT_LENGTH &&
                to.none { it.isISOControl() || it.isWhitespace() || Character.isSpaceChar(it) || isFormatChar(it) } &&
                EMAIL.matches(to)

        private fun isFormatChar(ch: Char): Boolean = Character.getType(ch) == Character.FORMAT.toInt()

        private fun isUnicodeLineBreak(ch: Char): Boolean = ch == '\u2028' || ch == '\u2029'
    }
}

/** Demo mailbox: fake messages only. */
object DemoMail {
    val messages: List<MailMessage> = listOf(
        MailMessage(
            id = "m-welcome",
            from = "Cumulus Team",
            subject = "Welcome to Cumulus Mail",
            body = "This is a demo mailbox. Messages here are sample text only.",
            receivedAt = 1_764_800_000_000L,
        ),
        MailMessage(
            id = "m-brief",
            from = "Project desk",
            subject = "Brief for Thursday",
            body = "Draft agenda attached in Drive. Please reply with any changes before Wednesday.",
            receivedAt = 1_764_886_400_000L,
        ),
        MailMessage(
            id = "m-storage",
            from = "Cumulus Storage",
            subject = "Storage is at 60%",
            body = "Your demo drive is at 60% of its quota. Archive old exports to free space.",
            receivedAt = 1_764_972_800_000L,
            unread = false,
        ),
    )
}
