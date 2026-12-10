package com.infinitum.cumulus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumListRow
import com.infinitum.core.designsystem.InfinitumPrimaryButton
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/**
 * Cumulus Mail tab: inbox, read, archive and compose. Demo mailbox only; sending stays
 * on this device and nothing leaves the app.
 */
@Composable
fun MailScreen(mail: MailLibrary) {
    // Reading the flow here makes the screen recompose when the mailbox changes.
    mail.messages.collectAsState()
    val sent by mail.sent.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var composing by rememberSaveable { mutableStateOf(false) }
    var showingSent by rememberSaveable { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    // Read once per composition: the Archive handler must not re-read openId, because a second
    // tap delivered before recomposition would find it already cleared (openId!! crashed there).
    val openMessage = openId?.let(mail::find)

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Mail")
        notice?.let {
            Text(text = it, color = InfinitumColors.Slate, modifier = Modifier.padding(16.dp))
        }
        when {
            composing -> ComposeMail(
                mail = mail,
                onSent = {
                    composing = false
                    notice = "Saved to Sent on this device."
                },
                onCancel = { composing = false },
            )
            showingSent -> SentList(
                sent = sent,
                onBack = { showingSent = false },
            )
            openMessage != null -> MessageDetail(
                message = openMessage,
                onBack = { openId = null },
                onArchive = {
                    if (openId == openMessage.id) {
                        mail.archive(openMessage.id)
                        notice = "Archived."
                        openId = null
                    }
                },
            )
            else -> InboxList(
                mail = mail,
                onOpen = { id ->
                    mail.markRead(id)
                    openId = id
                    notice = null
                },
                onCompose = {
                    composing = true
                    notice = null
                },
                onShowSent = {
                    showingSent = true
                    notice = null
                },
                sentCount = sent.size,
            )
        }
    }
}

@Composable
private fun SentList(sent: List<MailLibrary.SentMail>, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            text = if (sent.isEmpty()) "Sent. Nothing sent yet." else "Sent. ${sent.size} on this device.",
            color = InfinitumColors.Slate,
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = "Kept on this device only. Nothing is delivered to a server.",
            color = InfinitumColors.Slate,
            modifier = Modifier.padding(top = 4.dp),
        )
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            itemsIndexed(sent, key = { index, it -> "$index-${it.sentAt}" }) { _, item ->
                InfinitumListRow(
                    title = item.subject,
                    subtitle = "To ${item.to}",
                    trailing = null,
                    modifier = Modifier,
                )
                InfinitumDivider()
            }
        }
        VerticalGap(8)
        InfinitumSecondaryButton(text = "Back", onClick = onBack)
    }
}

@Composable
private fun InboxList(
    mail: MailLibrary,
    onOpen: (String) -> Unit,
    onCompose: () -> Unit,
    onShowSent: () -> Unit,
    sentCount: Int,
) {
    val inbox = mail.inbox()
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (mail.unreadCount() == 0) "Inbox. Nothing unread." else "Inbox. ${mail.unreadCount()} unread.",
            color = InfinitumColors.Slate,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(16.dp),
        )
        if (inbox.isEmpty()) {
            Text(
                text = "No messages. Archived mail is hidden from the inbox.",
                color = InfinitumColors.Slate,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            items(inbox, key = { it.id }) { message ->
                InfinitumListRow(
                    title = message.subject,
                    subtitle = "${message.from}${if (message.unread) " · Unread" else ""}",
                    trailing = null,
                    modifier = Modifier,
                )
                InfinitumDivider()
            }
        }
        VerticalGap(8)
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InfinitumPrimaryButton(text = "Compose", onClick = onCompose)
            InfinitumSecondaryButton(text = "Sent ($sentCount)", onClick = onShowSent)
        }
        VerticalGap(16)
    }
}

@Composable
private fun MessageDetail(message: MailMessage, onBack: () -> Unit, onArchive: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = message.subject, style = MaterialTheme.typography.titleLarge, color = InfinitumColors.Ink)
        Text(text = "From ${message.from}", color = InfinitumColors.Slate)
        InfinitumDivider()
        Text(text = message.body, style = MaterialTheme.typography.bodyLarge, color = InfinitumColors.Ink)
        VerticalGap(8)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfinitumSecondaryButton(text = "Back", onClick = onBack)
            InfinitumSecondaryButton(text = "Archive", onClick = onArchive)
        }
    }
}

@Composable
private fun ComposeMail(mail: MailLibrary, onSent: () -> Unit, onCancel: () -> Unit) {
    var to by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = to,
            onValueChange = { to = it },
            label = { Text("To") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = subject,
            onValueChange = { subject = it },
            label = { Text("Subject") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            label = { Text("Message") },
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
        error?.let { Text(text = it, color = InfinitumColors.Danger) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfinitumPrimaryButton(
                text = "Send",
                onClick = {
                    when (val result = mail.send(to, subject, body)) {
                        is MailResult.Ok -> onSent()
                        is MailResult.Rejected -> error = result.reason
                    }
                },
            )
            InfinitumSecondaryButton(text = "Cancel", onClick = onCancel)
        }
    }
}
