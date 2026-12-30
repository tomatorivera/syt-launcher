package tomatorivera.syt.launcher.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase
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
        ManualBlockEntity::class,
        ManualBlockTargetEntity::class,
        BlockedAttemptManualCauseEntity::class,
        ReasonPromptEntity::class,
        ReasonEntity::class,
        ReasonSettingsEntity::class,
        FavoriteEntity::class,
        PendingChangeEntity::class,
        UndoWindowEntity::class,
        NotificationLevelEntity::class,
        FilteredNotificationEntity::class,
        InitialNotificationChoiceEntity::class,
    ],
    version = 13,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11, spec = StoredAtFromPostedAt::class),
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13),
    ],
    exportSchema = true,
)
abstract class SytDatabase : RoomDatabase() {
    abstract fun ruleDao(): RuleDao

    abstract fun manualBlockDao(): ManualBlockDao

    abstract fun blockedAttemptDao(): BlockedAttemptDao

    abstract fun reasonDao(): ReasonDao

    abstract fun favoriteDao(): FavoriteDao

    abstract fun changeDao(): ChangeDao

    abstract fun notificationDao(): NotificationDao

    companion object {
        fun open(context: Context): SytDatabase =
            Room.databaseBuilder(context, SytDatabase::class.java, "syt.db").addMigrations(MIGRATION_3_4).build()
    }
}

/** The notifications already stored count their retention from when they were posted, as until now. */
class StoredAtFromPostedAt : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE filtered_notifications SET storedAt = postedAt")
    }
}
