package tomatorivera.syt.launcher.data

import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject
import tomatorivera.syt.launcher.rules.ConversationMessage

// How the messages of a filtered notification are written in its row; empty without messages.

fun encodeConversation(messages: List<ConversationMessage>): String {
    if (messages.isEmpty()) return ""
    val array = JSONArray()
    messages.forEach { message ->
        // A null sender is left out.
        array.put(JSONObject().put(SENDER, message.sender).put(TEXT, message.text).put(SENT_AT, message.sentAt.toEpochMilli()))
    }
    return array.toString()
}

/** Throws JSONException, whose message can quote the content (RF-64). */
fun decodeConversation(stored: String): List<ConversationMessage> {
    if (stored.isEmpty()) return emptyList()
    val array = JSONArray(stored)
    return List(array.length()) { index ->
        val message = array.getJSONObject(index)
        ConversationMessage(
            sender = if (message.has(SENDER)) message.getString(SENDER) else null,
            text = message.getString(TEXT),
            sentAt = Instant.ofEpochMilli(message.getLong(SENT_AT)),
        )
    }
}

private const val SENDER = "sender"
private const val TEXT = "text"
private const val SENT_AT = "sentAt"
