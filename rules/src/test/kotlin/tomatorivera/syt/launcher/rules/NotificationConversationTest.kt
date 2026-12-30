package tomatorivera.syt.launcher.rules

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

private fun at(second: Long): Instant = Instant.ofEpochSecond(second)

private fun message(text: String, second: Long, sender: String? = null) = ConversationMessage(sender, text, at(second))

private fun merge(stored: List<ConversationMessage>, incoming: List<ConversationMessage>, plainText: String = "") =
    mergeConversation(stored, incoming, plainText, at(1_000))

class NotificationConversationTest {
    private val one = message("one", 1)
    private val two = message("two", 2)

    @Test
    fun `an update with only the new message adds it`() {
        assertEquals(listOf(one, two), merge(listOf(one), listOf(two)))
    }

    @Test
    fun `what an update repeats is not duplicated`() {
        val three = message("three", 3)

        assertEquals(listOf(one, two, three), merge(listOf(one, two), listOf(one, two, three)))
    }

    @Test
    fun `equal texts sent at different times or by different people are all kept`() {
        val later = message("one", 2)
        val other = message("one", 1, sender = "Leo")

        assertEquals(listOf(one, other, later), merge(listOf(one), listOf(one, other, later)))
    }

    @Test
    fun `equal messages brought together are all kept, and only once when repeated`() {
        assertEquals(listOf(one, one), merge(emptyList(), listOf(one, one)))
        assertEquals(listOf(one, one), merge(listOf(one, one), listOf(one, one)))
        assertEquals(listOf(one, one), merge(listOf(one), listOf(one, one)))
    }

    @Test
    fun `they are kept in the order they were sent`() {
        assertEquals(listOf(one, two), merge(listOf(two), listOf(one)))
    }

    @Test
    fun `only the last ones are kept`() {
        val many = (1L..MAX_CONVERSATION_MESSAGES + 1L).map { message("m$it", it) }

        assertEquals(many.drop(1), merge(many.dropLast(1), listOf(many.last())))
    }

    @Test
    fun `an update without messages adds its text to the conversation`() {
        assertEquals(listOf(one, message("missed call", 1_000)), merge(listOf(one), emptyList(), "missed call"))
    }

    @Test
    fun `an update without messages adds nothing when it says nothing new`() {
        assertEquals(listOf(one), merge(listOf(one), emptyList(), ""))
        assertEquals(listOf(one), merge(listOf(one), emptyList(), "one"))
    }

    @Test
    fun `without messages there is no conversation`() {
        assertEquals(emptyList<ConversationMessage>(), merge(emptyList(), emptyList(), "50 percent"))
    }

    @Test
    fun `the text has a line per message, with who wrote it when known`() {
        assertEquals("one\nLeo: hey", conversationText(listOf(one, message("hey", 2, sender = "Leo"))))
    }

    @Test
    fun `a message never prints what it says or who said it`() {
        val printed = message("secret text", 1, sender = "Secret name").toString()

        assertFalse("secret" in printed.lowercase())
    }
}
