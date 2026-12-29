package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChangeDao {
    @Query("SELECT * FROM pending_changes ORDER BY dueAt, id")
    fun observePending(): Flow<List<PendingChangeEntity>>

    @Query("SELECT * FROM pending_changes ORDER BY dueAt, id")
    suspend fun pending(): List<PendingChangeEntity>

    @Insert
    suspend fun insertPending(change: PendingChangeEntity): Long

    @Query("DELETE FROM pending_changes WHERE id = :id")
    suspend fun deletePending(id: Long)
}
