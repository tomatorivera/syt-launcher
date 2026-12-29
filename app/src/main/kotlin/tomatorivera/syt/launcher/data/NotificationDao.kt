package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notification_levels")
    fun observeLevels(): Flow<List<NotificationLevelEntity>>

    @Query("SELECT * FROM notification_levels")
    suspend fun levels(): List<NotificationLevelEntity>

    @Upsert
    suspend fun saveLevel(level: NotificationLevelEntity)

    @Query("DELETE FROM notification_levels WHERE packageName = :packageName")
    suspend fun deleteLevel(packageName: String)

    @Upsert
    suspend fun saveFiltered(notification: FilteredNotificationEntity)

    /** The stored notifications posted after [cutoff], the newest first. */
    @Query("SELECT * FROM filtered_notifications WHERE postedAt > :cutoff ORDER BY postedAt DESC, `key`")
    fun observeFiltered(cutoff: Long): Flow<List<FilteredNotificationEntity>>

    @Query("SELECT `key` FROM filtered_notifications")
    suspend fun filteredKeys(): List<String>

    @Query("DELETE FROM filtered_notifications WHERE `key` = :key")
    suspend fun deleteFiltered(key: String)

    @Query("DELETE FROM filtered_notifications")
    suspend fun deleteAllFiltered()

    @Query("DELETE FROM filtered_notifications WHERE postedAt <= :cutoff")
    suspend fun deleteFilteredUpTo(cutoff: Long)
}
