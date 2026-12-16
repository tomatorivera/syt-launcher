package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import tomatorivera.syt.launcher.rules.Target

@Dao
abstract class ManualBlockDao {
    @Transaction
    @Query("SELECT * FROM manual_blocks ORDER BY id")
    abstract fun observeAll(): Flow<List<ManualBlockWithTargets>>

    @Transaction
    @Query("SELECT * FROM manual_blocks ORDER BY id")
    abstract suspend fun getAll(): List<ManualBlockWithTargets>

    @Insert
    protected abstract suspend fun insert(block: ManualBlockEntity): Long

    @Insert
    protected abstract suspend fun insertTargets(targets: List<ManualBlockTargetEntity>)

    @Query("UPDATE manual_blocks SET `end` = :end WHERE id = :id")
    abstract suspend fun setEnd(id: Long, end: String)

    @Query("DELETE FROM manual_blocks WHERE id IN (:ids)")
    abstract suspend fun delete(ids: List<Long>)

    /** Inserts the block with its targets and returns its id. */
    @Transaction
    open suspend fun save(block: ManualBlockEntity, targets: List<Target>): Long {
        val id = insert(block)
        insertTargets(targets.map { ManualBlockTargetEntity(id, it.kind, it.id) })
        return id
    }
}
