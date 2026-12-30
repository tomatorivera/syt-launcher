package tomatorivera.syt.launcher

import android.app.Notification
import android.app.Person
import android.os.Parcelable
import java.time.Instant
import tomatorivera.syt.launcher.rules.ConversationMessage

/** The title of a notification, empty when it has none. Private: only for the database. */
fun Notification.titleText(): String = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

/**
 * The plain text of a notification, empty when it has none. Its lines go first, as the plain text of one with several
 * only counts them; then the longest form it offers. One of a chat carries its text in [conversationMessages]. Private:
 * only for the database.
 */
fun Notification.bodyText(): String {
    val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
    if (!lines.isNullOrEmpty()) return lines.joinToString("\n")
    return (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
        ?.toString().orEmpty()
}

/**
 * The messages a chat notification brings, none for any other. In a group chat each says who wrote it, and so does in
 * any chat one the user wrote; [withoutText] stands for the text of one that has none. Private: only for the database.
 */
fun Notification.conversationMessages(withoutText: String): List<ConversationMessage> {
    val bundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java) ?: return emptyList()
    val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
    // Messages without a sender are the user's own.
    val own = extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON, Person::class.java)?.name
    return Notification.MessagingStyle.Message.getMessagesFromBundleArray(bundles).map { message ->
        val sender = message.senderPerson
        ConversationMessage(
            sender = when {
                sender == null -> own?.toString()
                isGroup -> sender.name?.toString()
                else -> null
            },
            text = message.text?.toString().orEmpty().ifEmpty { withoutText },
            sentAt = Instant.ofEpochMilli(message.timestamp),
        )
    }
}
