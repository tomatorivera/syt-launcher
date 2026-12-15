package tomatorivera.syt.launcher.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** The app's database. Never destructive: every schema change needs a migration (docs/adr/0006). */
@Database(
    entities = [RuleEntity::class, RuleTargetEntity::class, RuleSlotEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class SytDatabase : RoomDatabase() {
    abstract fun ruleDao(): RuleDao

    companion object {
        fun open(context: Context): SytDatabase =
            Room.databaseBuilder(context, SytDatabase::class.java, "syt.db").build()
    }
}
