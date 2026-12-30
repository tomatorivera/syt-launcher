package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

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

    /** The attempts from the date [from] up to before the date [until], both in ISO-8601, without their causes. */
    @Query("SELECT kind, value, at FROM blocked_attempts WHERE at >= :from AND at < :until")
    abstract fun observeTimes(from: String, until: String): Flow<List<BlockedAttemptTimeRow>>

    @Query("SELECT COUNT(*) FROM blocked_attempts WHERE at >= :from AND at < :until")
    abstract fun observeCount(from: String, until: String): Flow<Int>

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
