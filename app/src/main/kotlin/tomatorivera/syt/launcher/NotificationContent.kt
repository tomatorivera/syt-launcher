package tomatorivera.syt.launcher

import android.app.Notification
import android.os.Parcelable

/** The title of a notification, empty when it has none. Private: only for the database. */
fun Notification.titleText(): String = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

/**
 * The text of a notification, empty when it has none. Its lines go first, as the plain text of one with several only
 * counts them; then the longest form it offers, and some styles carry it only as a list of messages. Private: only for
 * the database.
 */
fun Notification.bodyText(): String {
    val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
    if (!lines.isNullOrEmpty()) return lines.joinToString("\n")
    val plain = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
    if (plain != null) return plain.toString()
    val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
    if (messages == null) return ""
    return Notification.MessagingStyle.Message.getMessagesFromBundleArray(messages).lastOrNull()?.text?.toString().orEmpty()
}
