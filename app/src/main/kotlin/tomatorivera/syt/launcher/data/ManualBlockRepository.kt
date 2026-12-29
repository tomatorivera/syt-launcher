package tomatorivera.syt.launcher.data

import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.Target

/**
 * Stores the manual blocks and exposes them as domain objects. Writing to it calls [onChanged], so whatever depends
 * on them (the next alarm, the app in the foreground) follows every change. The app only cancels or shortens one by
 * undoing a change ([ConfigChanges][tomatorivera.syt.launcher.ConfigChanges]) inside its undo window.
 */
class ManualBlockRepository(private val dao: ManualBlockDao, private val onChanged: suspend () -> Unit) {
    val manualBlocks: Flow<List<ManualBlock>> = dao.observeAll().map { rows -> rows.map(::toManualBlock) }

    /** The stored blocks now, for a change that reads and writes them in one transaction. */
    suspend fun getAll(): List<ManualBlock> = dao.getAll().map(::toManualBlock)

    /** Stores a block of [targets] from [start] to [end] and returns its id. */
    suspend fun create(targets: Set<Target>, start: LocalDateTime, end: LocalDateTime): Long =
        store(targets, start, end).also { onChanged() }

    suspend fun extend(id: Long, end: LocalDateTime) {
        storeExtension(id, end)
        onChanged()
    }

    // The writes without the change hook, for [ConfigChanges], which announces its changes itself once committed.

    suspend fun store(targets: Set<Target>, start: LocalDateTime, end: LocalDateTime): Long {
        val id = dao.save(ManualBlockEntity(0, start.toString(), end.toString()), targets.toList())
        DiagnosticLog.current.info(LogComponent.Rules, "Manual block $id created until $end (${targets.size} targets)")
        return id
    }

    suspend fun storeExtension(id: Long, end: LocalDateTime) {
        dao.setEnd(id, end.toString())
        DiagnosticLog.current.info(LogComponent.Rules, "Manual block $id extended until $end")
    }

    /** Gives a block back the [end] it had before an extension that is being undone. */
    suspend fun storeRestoredEnd(id: Long, end: LocalDateTime) {
        dao.setEnd(id, end.toString())
        DiagnosticLog.current.info(LogComponent.Rules, "Manual block $id ends at $end again")
    }

    suspend fun remove(id: Long) {
        dao.delete(listOf(id))
        DiagnosticLog.current.info(LogComponent.Rules, "Manual block $id deleted")
    }

    /** Deletes the blocks that have ended at [now]. It doesn't call the change hook: it is part of setting the alarm. */
    suspend fun deleteEnded(now: LocalDateTime) {
        val ended = dao.getAll().map(::toManualBlock).filter { it.end <= now }
        if (ended.isEmpty()) return
        dao.delete(ended.map { it.id })
        ended.forEach { DiagnosticLog.current.info(LogComponent.Rules, "Manual block ${it.id} ended at ${it.end}") }
    }

    /** Deletes every block and returns how many there were. Only the test build's command calls it. */
    suspend fun deleteAll(): Int {
        val all = dao.getAll()
        dao.delete(all.map { it.block.id })
        DiagnosticLog.current.info(LogComponent.Rules, "${all.size} manual blocks deleted by a test command")
        onChanged()
        return all.size
    }

    private fun toManualBlock(row: ManualBlockWithTargets) = ManualBlock(
        id = row.block.id,
        targets = row.targets.map { targetOf(it.kind, it.value) }.toSet(),
        start = LocalDateTime.parse(row.block.start),
        end = LocalDateTime.parse(row.block.end),
    )
}
