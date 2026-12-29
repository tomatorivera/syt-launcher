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

    /** The notifications stored after [cutoff], the newest posted first. */
    @Query("SELECT * FROM filtered_notifications WHERE storedAt > :cutoff ORDER BY postedAt DESC, `key`")
    fun observeFiltered(cutoff: Long): Flow<List<FilteredNotificationEntity>>

    @Query("SELECT * FROM filtered_notifications WHERE `key` = :key")
    suspend fun filtered(key: String): FilteredNotificationEntity?

    @Query("SELECT `key` FROM filtered_notifications")
    suspend fun filteredKeys(): List<String>

    /** Deletes [key] unless it has been stored again since [storedAt]. */
    @Query("DELETE FROM filtered_notifications WHERE `key` = :key AND storedAt = :storedAt")
    suspend fun deleteFilteredStoredAt(key: String, storedAt: Long)

    @Query("DELETE FROM filtered_notifications WHERE storedAt <= :cutoff")
    suspend fun deleteFilteredUpTo(cutoff: Long)
}
