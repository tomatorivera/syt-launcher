package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

@Dao
abstract class BlockedAttemptDao {
    @Insert
    protected abstract suspend fun insert(attempt: BlockedAttemptEntity): Long

    @Insert
    protected abstract suspend fun insertCauses(causes: List<BlockedAttemptCauseEntity>)

    @Insert
    protected abstract suspend fun insertManualCauses(causes: List<BlockedAttemptManualCauseEntity>)

    @Transaction
    @Query("SELECT * FROM blocked_attempts ORDER BY id")
    abstract suspend fun getAll(): List<BlockedAttemptWithCauses>

    @Transaction
    open suspend fun save(
        attempt: BlockedAttemptEntity,
        causes: List<BlockedAttemptCauseEntity>,
        manualCauses: List<BlockedAttemptManualCauseEntity>,
    ) {
        val id = insert(attempt)
        insertCauses(causes.map { it.copy(attemptId = id) })
        insertManualCauses(manualCauses.map { it.copy(attemptId = id) })
    }
}
