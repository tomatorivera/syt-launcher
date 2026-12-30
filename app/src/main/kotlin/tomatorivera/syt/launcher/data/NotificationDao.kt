package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val LEVELS_AND_CHOICE =
    "SELECT packageName, level FROM notification_levels UNION ALL SELECT NULL, NULL FROM initial_notification_choice"

data class NotificationLevelRow(val packageName: String?, val level: String?)

@Dao
interface NotificationDao {
    /**
     * The levels kept and, as a row of nulls, the initial choice once it is made. Read in one query, so no one sees the
     * choice without the levels it left.
     */
    @Query(LEVELS_AND_CHOICE)
    fun observeLevels(): Flow<List<NotificationLevelRow>>

    @Query(LEVELS_AND_CHOICE)
    suspend fun levels(): List<NotificationLevelRow>

    @Upsert
    suspend fun saveLevel(level: NotificationLevelEntity)

    @Query("DELETE FROM notification_levels WHERE packageName = :packageName")
    suspend fun deleteLevel(packageName: String)

    @Upsert
    suspend fun saveInitialChoice(choice: InitialNotificationChoiceEntity)

    @Query("DELETE FROM initial_notification_choice")
    suspend fun deleteInitialChoice()

    @Query("DELETE FROM notification_levels WHERE level = :level")
    suspend fun deleteLevelsAt(level: String)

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
