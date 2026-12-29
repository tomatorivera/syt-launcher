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

    /** The stored notifications, the newest first. */
    @Query("SELECT * FROM filtered_notifications ORDER BY postedAt DESC, `key`")
    fun observeFiltered(): Flow<List<FilteredNotificationEntity>>
}
