package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ReasonDao {
    @Query("SELECT * FROM reason_prompts ORDER BY kind, value")
    fun observePrompts(): Flow<List<ReasonPromptEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPrompts(prompts: List<ReasonPromptEntity>)

    @Query("DELETE FROM reason_prompts WHERE kind = :kind AND value = :value")
    suspend fun deletePrompt(kind: String, value: String)

    @Query("DELETE FROM reason_prompts")
    suspend fun deletePrompts()

    @Query("SELECT minLength FROM reason_settings WHERE id = ${ReasonSettingsEntity.ROW}")
    fun observeMinLength(): Flow<Int?>

    @Upsert
    suspend fun saveSettings(settings: ReasonSettingsEntity)

    @Insert
    suspend fun insertReason(reason: ReasonEntity): Long

    /** The reasons whose date and time start with [datePrefix] (a date in ISO-8601), oldest first. */
    @Query("SELECT * FROM reasons WHERE at LIKE :datePrefix || '%' ORDER BY id")
    suspend fun reasonsStartingWith(datePrefix: String): List<ReasonEntity>

    /** The reasons written from the date [from] up to before the date [until], both in ISO-8601, oldest first. */
    @Query("SELECT * FROM reasons WHERE at >= :from AND at < :until ORDER BY id")
    fun observeReasons(from: String, until: String): Flow<List<ReasonEntity>>
}
