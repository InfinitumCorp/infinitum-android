package com.infinitum.fabric

import org.json.JSONArray
import org.json.JSONObject

/** Saved form of the conversations. */
object FabricSnapshot {

    private const val VERSION = 1

    fun encode(conversations: List<Conversation>): String = JSONObject()
        .put("version", VERSION)
        .put("conversations", array(conversations) { c ->
            JSONObject()
                .put("id", c.id)
                .put("title", c.title)
                .put("unread", c.unread)
                .put("messages", array(c.messages) { m ->
                    JSONObject().put("id", m.id).put("fromMe", m.fromMe).put("text", m.text).put("sentAt", m.sentAtMillis)
                })
        })
        .toString()

    /**
     * Throws when [data] is not a snapshot this build can read. Repeated conversation ids, or
     * repeated message ids within a conversation, are refused: the screens use them as list keys,
     * so a damaged snapshot would otherwise crash the app on every launch. A message id must leave
     * room for the next one, which is the largest id plus one.
     */
    fun decode(data: String): List<Conversation> {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val conversations = json.getJSONArray("conversations").objects { c ->
            Conversation(
                id = c.getString("id"),
                title = c.getString("title"),
                unread = c.getInt("unread"),
                messages = c.getJSONArray("messages").objects { m ->
                    ChatMessage(m.getLong("id"), m.getBoolean("fromMe"), m.getString("text"), m.getLong("sentAt"))
                },
            )
        }
        require(conversations.map { it.id }.toSet().size == conversations.size) { "repeated conversation id" }
        conversations.forEach { c ->
            require(c.unread >= 0) { "negative unread count" }
            require(c.messages.map { it.id }.toSet().size == c.messages.size) { "repeated message id" }
            require(c.messages.all { it.id in 1 until Long.MAX_VALUE }) { "message id out of range" }
        }
        return conversations
    }

    private fun <T> array(values: List<T>, encode: (T) -> JSONObject): JSONArray =
        JSONArray().also { a -> values.forEach { a.put(encode(it)) } }

    private fun <T> JSONArray.objects(decode: (JSONObject) -> T): List<T> =
        List(length()) { decode(getJSONObject(it)) }
}
