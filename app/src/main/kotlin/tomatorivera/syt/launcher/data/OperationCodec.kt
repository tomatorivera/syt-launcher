package tomatorivera.syt.launcher.data

import java.net.URLDecoder
import java.net.URLEncoder
import tomatorivera.syt.launcher.rules.AddReasonPrompt
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.Operation
import tomatorivera.syt.launcher.rules.RemoveReasonPrompt
import tomatorivera.syt.launcher.rules.SaveRule
import tomatorivera.syt.launcher.rules.SetMinReasonLength
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.rules.Target

/**
 * How a stored operation is written as text: the version of the format, the kind of operation and its fields, each
 * URL-encoded and separated by `|`. A change of format needs a new version, as stored rows outlive the app's updates.
 */
object OperationCodec {
    private const val VERSION = "1"
    private const val SAVE_RULE = "save_rule"
    private const val DELETE_RULE = "delete_rule"
    private const val SET_RULE_ACTIVE = "set_rule_active"

    private const val ADD_REASON_PROMPT = "add_reason_prompt"
    private const val REMOVE_REASON_PROMPT = "remove_reason_prompt"
    private const val SET_MIN_REASON_LENGTH = "set_min_reason_length"

    fun encode(operation: Operation): String {
        val fields = when (operation) {
            is SaveRule -> listOf(SAVE_RULE) + ruleFields(operation.rule.toStored())
            is DeleteRule -> listOf(DELETE_RULE, operation.ruleId.toString())
            is SetRuleActive -> listOf(SET_RULE_ACTIVE, operation.ruleId.toString(), operation.isActive.toString())
            is AddReasonPrompt -> listOf(ADD_REASON_PROMPT, targetText(operation.target))
            is RemoveReasonPrompt -> listOf(REMOVE_REASON_PROMPT, targetText(operation.target))
            is SetMinReasonLength -> listOf(SET_MIN_REASON_LENGTH, operation.length.toString())
        }
        return (listOf(VERSION) + fields).joinToString("|") { URLEncoder.encode(it, Charsets.UTF_8) }
    }

    fun decode(text: String): Operation {
        val fields = text.split("|").map { URLDecoder.decode(it, Charsets.UTF_8) }
        require(fields[0] == VERSION) { "Unknown version of a stored operation: ${fields[0]}" }
        return when (val kind = fields[1]) {
            SAVE_RULE -> SaveRule(rule(fields.drop(2)).toRule())
            DELETE_RULE -> DeleteRule(fields[2].toLong())
            SET_RULE_ACTIVE -> SetRuleActive(fields[2].toLong(), fields[3].toBooleanStrict())
            ADD_REASON_PROMPT -> AddReasonPrompt(target(fields[2]))
            REMOVE_REASON_PROMPT -> RemoveReasonPrompt(target(fields[2]))
            SET_MIN_REASON_LENGTH -> SetMinReasonLength(fields[2].toInt())
            else -> error("Unknown kind of stored operation: $kind")
        }
    }

    /** [decode] for a row that holds something the user asked for. */
    fun decodeRequest(text: String): ChangeRequest =
        when (val operation = decode(text)) {
            is ChangeRequest -> operation
        }

    private fun ruleFields(stored: StoredRule): List<String> = listOf(
        stored.rule.id.toString(),
        stored.rule.name,
        stored.rule.type,
        stored.rule.isActive.toString(),
        stored.targets.joinToString(",", transform = ::targetText),
        stored.slots.joinToString(",") { "${it.startMinute}-${it.endMinute}-${it.daysMask}" },
    )

    private fun rule(fields: List<String>): StoredRule {
        val id = fields[0].toLong()
        return StoredRule(
            RuleEntity(id, fields[1], fields[2], fields[3].toBooleanStrict()),
            listOfTexts(fields[4]).map(::target).toSet(),
            listOfTexts(fields[5]).map { slot ->
                val (start, end, days) = slot.split("-").map(String::toInt)
                RuleSlotEntity(0, id, start, end, days)
            },
        )
    }

    private fun listOfTexts(field: String): List<String> = if (field.isEmpty()) emptyList() else field.split(",")

    // Neither package names nor domains contain a colon or a comma.
    private fun targetText(target: Target): String = "${target.kind}:${target.id}"

    private fun target(text: String): Target = targetOf(text.substringBefore(":"), text.substringAfter(":"))
}
