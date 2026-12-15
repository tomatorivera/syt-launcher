package tomatorivera.syt.launcher.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** The app's database. Never destructive: every schema change needs a migration (docs/adr/0006). */
@Database(
    entities = [
        RuleEntity::class,
        RuleTargetEntity::class,
        RuleSlotEntity::class,
        BlockedAttemptEntity::class,
        BlockedAttemptCauseEntity::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
abstract class SytDatabase : RoomDatabase() {
    abstract fun ruleDao(): RuleDao

    abstract fun blockedAttemptDao(): BlockedAttemptDao

    companion object {
        fun open(context: Context): SytDatabase =
            Room.databaseBuilder(context, SytDatabase::class.java, "syt.db").build()
    }
}
