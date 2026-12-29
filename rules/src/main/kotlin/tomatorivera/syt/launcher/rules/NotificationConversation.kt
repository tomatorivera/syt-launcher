package tomatorivera.syt.launcher.rules

import java.time.Instant

/** A stored conversation keeps at most this many messages, the last ones. */
const val MAX_CONVERSATION_MESSAGES = 50

/** A message of a filtered chat. [sender] is null when there is no need to say who wrote it. */
data class ConversationMessage(val sender: String?, val text: String, val sentAt: Instant) {
    // Who wrote what is private (RF-64).
    override fun toString(): String = "ConversationMessage($sentAt)"
}

/**
 * The conversation a filtered notification holds after an update, so its messages are not lost before they are read
 * (only the last [MAX_CONVERSATION_MESSAGES] are kept): the [stored] one plus the [incoming] messages it doesn't have, in the order they were sent. Apps resend some or all of
 * the earlier ones, so a message is the same when its sender, text and time are. An update without messages doesn't
 * replace a conversation: its [plainText], sent at [postedAt], is added unless it says nothing new. Empty when the
 * notification never had messages.
 */
fun mergeConversation(
    stored: List<ConversationMessage>,
    incoming: List<ConversationMessage>,
    plainText: String,
    postedAt: Instant,
): List<ConversationMessage> {
    val added = if (incoming.isEmpty() && stored.isNotEmpty() && plainText.isNotEmpty() && plainText != stored.last().text) {
        listOf(ConversationMessage(null, plainText, postedAt))
    } else {
        incoming
    }
    // Each stored one accounts for one equal incoming one.
    val repeated = stored.groupingBy { it }.eachCount().toMutableMap()
    val new = added.filter { message ->
        val left = repeated[message] ?: 0
        if (left > 0) repeated[message] = left - 1
        left == 0
    }
    return (stored + new).sortedBy { it.sentAt }.takeLast(MAX_CONVERSATION_MESSAGES)
}

/** A line per message, saying who wrote it when that is needed. */
fun conversationText(messages: List<ConversationMessage>): String =
    messages.joinToString("\n") { message ->
        if (message.sender == null) message.text else "${message.sender}: ${message.text}"
    }
