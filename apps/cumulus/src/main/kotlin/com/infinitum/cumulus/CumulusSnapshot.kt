package com.infinitum.cumulus

import com.infinitum.core.persist.optionalString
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
                parentId = o.optionalString("parentId"),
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
        checkDrive(items)
        require(messages.map { it.id }.toSet().size == messages.size) { "repeated message id" }
        drive.restore(items, activity)
        mail.restore(messages, sent)
    }

    /**
     * The drive screens key their lists by id, walk folders by parent and add sizes for the quota,
     * so a damaged snapshot with a repeated id, a parent that is missing or not a folder, a parent
     * cycle, or a negative or overflowing size would crash or hang the app on every launch.
     */
    private fun checkDrive(items: List<DriveItem>) {
        val byId = items.associateBy { it.id }
        require(byId.size == items.size) { "repeated item id" }
        var total = 0L
        items.forEach { item ->
            require(item.sizeBytes >= 0) { "negative size" }
            total = Math.addExact(total, item.sizeBytes)
            var parentId = item.parentId
            var depth = 0
            while (parentId != null) {
                val parent = byId[parentId]
                require(parent != null && parent.isFolder) { "parent is not a folder" }
                require(++depth <= items.size) { "parent cycle" }
                parentId = parent.parentId
            }
        }
    }

    private fun <T> array(values: List<T>, encode: (T) -> JSONObject): JSONArray =
        JSONArray().also { a -> values.forEach { a.put(encode(it)) } }

    private fun <T> JSONArray.objects(decode: (JSONObject) -> T): List<T> =
        List(length()) { decode(getJSONObject(it)) }
}
