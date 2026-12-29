package tomatorivera.syt.launcher.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** Storage of the `Rule` types. [type] says which `Rule` subclass the row is. */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    val type: String,
    val isActive: Boolean,
)

/** A target of a rule: [kind] is `app` (the value is a package name) or `domain`. */
@Entity(
    tableName = "rule_targets",
    primaryKeys = ["ruleId", "kind", "value"],
    foreignKeys = [ForeignKey(RuleEntity::class, ["id"], ["ruleId"], onDelete = ForeignKey.CASCADE)],
)
data class RuleTargetEntity(val ruleId: Long, val kind: String, val value: String)

/** A scheduled slot: start and end as minutes of the day, and the days of the week as a bit mask (Monday is bit 0). */
@Entity(
    tableName = "rule_slots",
    foreignKeys = [ForeignKey(RuleEntity::class, ["id"], ["ruleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("ruleId")],
)
data class RuleSlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val ruleId: Long,
    val startMinute: Int,
    val endMinute: Int,
    val daysMask: Int,
)

data class RuleWithDetails(
    @Embedded val rule: RuleEntity,
    @Relation(parentColumn = "id", entityColumn = "ruleId") val targets: List<RuleTargetEntity>,
    @Relation(parentColumn = "id", entityColumn = "ruleId") val slots: List<RuleSlotEntity>,
)

/** A shown block screen. [at] is the local date and time in ISO-8601, so it also sorts as text. */
@Entity(tableName = "blocked_attempts")
data class BlockedAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    /** The value of the target, a package name or a domain, whose type is [kind]. */
    val value: String,
    val at: String,
    @ColumnInfo(defaultValue = KIND_APP) val kind: String = KIND_APP,
)

/** A rule that caused an attempt. It keeps the name, because the rule may be deleted later. */
@Entity(
    tableName = "blocked_attempt_causes",
    primaryKeys = ["attemptId", "ruleId"],
    foreignKeys = [ForeignKey(BlockedAttemptEntity::class, ["id"], ["attemptId"], onDelete = ForeignKey.CASCADE)],
)
data class BlockedAttemptCauseEntity(val attemptId: Long, val ruleId: Long, val ruleName: String)

/** The target and time of an attempt, for the history. */
data class BlockedAttemptTimeRow(val kind: String, val value: String, val at: String)

data class BlockedAttemptWithCauses(
    @Embedded val attempt: BlockedAttemptEntity,
    @Relation(parentColumn = "id", entityColumn = "attemptId") val causes: List<BlockedAttemptCauseEntity>,
    @Relation(parentColumn = "id", entityColumn = "attemptId") val manualCauses: List<BlockedAttemptManualCauseEntity>,
)

/** A manual block. [start] and [end] are local dates and times in ISO-8601. */
@Entity(tableName = "manual_blocks")
data class ManualBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val start: String,
    val end: String,
)

@Entity(
    tableName = "manual_block_targets",
    primaryKeys = ["manualBlockId", "kind", "value"],
    foreignKeys = [ForeignKey(ManualBlockEntity::class, ["id"], ["manualBlockId"], onDelete = ForeignKey.CASCADE)],
)
data class ManualBlockTargetEntity(val manualBlockId: Long, val kind: String, val value: String)

data class ManualBlockWithTargets(
    @Embedded val block: ManualBlockEntity,
    @Relation(parentColumn = "id", entityColumn = "manualBlockId") val targets: List<ManualBlockTargetEntity>,
)

/**
 * A manual block that caused an attempt. It keeps the end, because the block is deleted once it ends, so it has no
 * foreign key to it.
 */
@Entity(
    tableName = "blocked_attempt_manual_causes",
    primaryKeys = ["attemptId", "manualBlockId"],
    foreignKeys = [ForeignKey(BlockedAttemptEntity::class, ["id"], ["attemptId"], onDelete = ForeignKey.CASCADE)],
)
data class BlockedAttemptManualCauseEntity(val attemptId: Long, val manualBlockId: Long, val end: String)

/**
 * A change that waits to be applied. [operation] is written by `OperationCodec`; [requestedAt] and [dueAt] are epoch
 * milliseconds, so a change of time zone doesn't shorten the wait.
 */
@Entity(tableName = "pending_changes")
data class PendingChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val operation: String,
    val requestedAt: Long,
    val dueAt: Long,
)

/**
 * A tightening change that can still be undone until [expiresAt] (epoch milliseconds). [request] is what was asked and
 * [revert] the operation that undoes it, both written by `OperationCodec`.
 */
@Entity(tableName = "undo_windows")
data class UndoWindowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val request: String,
    val revert: String,
    val expiresAt: Long,
)

/** A target marked to require a reason: [kind] is `app` (the value is a package name) or `domain`. */
@Entity(tableName = "reason_prompts", primaryKeys = ["kind", "value"])
data class ReasonPromptEntity(val kind: String, val value: String)

/**
 * A reason the user wrote. [at] is the local date and time in ISO-8601. It has no foreign key to the prompt: reasons
 * are kept forever, also after the mark is removed.
 */
@Entity(tableName = "reasons")
data class ReasonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val kind: String,
    val value: String,
    val text: String,
    val at: String,
)

/** The settings of the reason prompts, in the single row whose [id] is [ReasonSettingsEntity.ROW]. */
@Entity(tableName = "reason_settings")
data class ReasonSettingsEntity(@PrimaryKey val id: Int, val minLength: Int) {
    companion object {
        const val ROW = 0
    }
}

/** An app whose notifications don't stay in the panel: [level] is `filtered` or `ignored`. */
@Entity(tableName = "notification_levels")
data class NotificationLevelEntity(@PrimaryKey val packageName: String, val level: String)

/**
 * A notification taken off the panel to be read later, one per notification [key]: an update replaces it, except that
 * one of a chat keeps its earlier messages. [postedAt] is in epoch milliseconds. [title], [text] and [messages] are
 * private: they stay in the database, so this class never prints them.
 */
@Entity(tableName = "filtered_notifications")
data class FilteredNotificationEntity(
    @PrimaryKey val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    // When syt stored it, which its retention counts from. The default only serves the migration that adds it.
    @ColumnInfo(defaultValue = "0") val storedAt: Long,
    // The messages [text] shows, encoded; empty for one without messages.
    @ColumnInfo(defaultValue = "") val messages: String = "",
) {
    override fun toString(): String = "FilteredNotificationEntity($packageName)"
}

/** The one row there is once the initial choice of which apps notify has been confirmed. */
@Entity(tableName = "initial_notification_choice")
data class InitialNotificationChoiceEntity(@PrimaryKey val id: Int, val madeAt: Long)
