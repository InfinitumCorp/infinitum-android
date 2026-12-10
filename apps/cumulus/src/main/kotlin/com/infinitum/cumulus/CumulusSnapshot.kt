package com.infinitum.cumulus

import org.json.JSONArray
import org.json.JSONObject

/** Saved form of the drive and mailbox. Pure JSON, so it is testable on the JVM. */
object CumulusSnapshot {

    private const val VERSION = 1

    fun encode(drive: DriveLibrary, mail: MailLibrary): String = JSONObject()
        .put("version", VERSION)
        .put("items", array(drive.items.value) { item ->
            JSONObject()
                .put("id", item.id)
                // put() drops a null value, which reads back as a top-level item.
                .put("parentId", item.parentId)
                .put("name", item.name)
                .put("folder", item.isFolder)
                .put("size", item.sizeBytes)
        })
        .put("activity", JSONArray().also { a -> drive.activity.value.forEach { a.put(it) } })
        .put("messages", array(mail.messages.value) { m ->
            JSONObject()
                .put("id", m.id)
                .put("from", m.from)
                .put("subject", m.subject)
                .put("body", m.body)
                .put("receivedAt", m.receivedAt)
                .put("unread", m.unread)
                .put("archived", m.archived)
        })
        .put("sent", array(mail.sent.value) { s ->
            JSONObject().put("to", s.to).put("subject", s.subject).put("body", s.body).put("sentAt", s.sentAt)
        })
        .toString()

    /** Throws, leaving both libraries untouched, when [data] is not a snapshot this build can read. */
    fun restore(data: String, drive: DriveLibrary, mail: MailLibrary) {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val items = json.getJSONArray("items").objects { o ->
            DriveItem(
                id = o.getString("id"),
                parentId = if (o.has("parentId")) o.getString("parentId") else null,
                name = o.getString("name"),
                isFolder = o.getBoolean("folder"),
                sizeBytes = o.getLong("size"),
            )
        }
        val activityJson = json.getJSONArray("activity")
        val activity = List(activityJson.length()) { activityJson.getString(it) }
        val messages = json.getJSONArray("messages").objects { o ->
            MailMessage(
                id = o.getString("id"),
                from = o.getString("from"),
                subject = o.getString("subject"),
                body = o.getString("body"),
                receivedAt = o.getLong("receivedAt"),
                unread = o.getBoolean("unread"),
                archived = o.getBoolean("archived"),
            )
        }
        val sent = json.getJSONArray("sent").objects { o ->
            MailLibrary.SentMail(o.getString("to"), o.getString("subject"), o.getString("body"), o.getLong("sentAt"))
        }
        drive.restore(items, activity)
        mail.restore(messages, sent)
    }

    private fun <T> array(values: List<T>, encode: (T) -> JSONObject): JSONArray =
        JSONArray().also { a -> values.forEach { a.put(encode(it)) } }

    private fun <T> JSONArray.objects(decode: (JSONObject) -> T): List<T> =
        List(length()) { decode(getJSONObject(it)) }
}
