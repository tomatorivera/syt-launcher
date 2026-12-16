package tomatorivera.syt.launcher.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Targets get a type (`app` or `domain`) next to their value, so a domain can never be mistaken for a package name.
 * It changes the primary keys of the target tables, which Room can't migrate by itself, so they are rebuilt with
 * their rows; every row so far is an app.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE `rule_targets_new` (`ruleId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `value` TEXT NOT NULL, " +
                "PRIMARY KEY(`ruleId`, `kind`, `value`), " +
                "FOREIGN KEY(`ruleId`) REFERENCES `rules`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL("INSERT INTO `rule_targets_new` (`ruleId`, `kind`, `value`) SELECT `ruleId`, '$KIND_APP', `packageName` FROM `rule_targets`")
        db.execSQL("DROP TABLE `rule_targets`")
        db.execSQL("ALTER TABLE `rule_targets_new` RENAME TO `rule_targets`")

        db.execSQL(
            "CREATE TABLE `manual_block_targets_new` (`manualBlockId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `value` TEXT NOT NULL, " +
                "PRIMARY KEY(`manualBlockId`, `kind`, `value`), " +
                "FOREIGN KEY(`manualBlockId`) REFERENCES `manual_blocks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL(
            "INSERT INTO `manual_block_targets_new` (`manualBlockId`, `kind`, `value`) " +
                "SELECT `manualBlockId`, '$KIND_APP', `packageName` FROM `manual_block_targets`",
        )
        db.execSQL("DROP TABLE `manual_block_targets`")
        db.execSQL("ALTER TABLE `manual_block_targets_new` RENAME TO `manual_block_targets`")

        db.execSQL("ALTER TABLE `blocked_attempts` RENAME COLUMN `packageName` TO `value`")
        db.execSQL("ALTER TABLE `blocked_attempts` ADD COLUMN `kind` TEXT NOT NULL DEFAULT '$KIND_APP'")
    }
}
