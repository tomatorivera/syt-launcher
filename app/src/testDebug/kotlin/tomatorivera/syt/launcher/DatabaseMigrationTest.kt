package tomatorivera.syt.launcher

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import tomatorivera.syt.launcher.data.MIGRATION_3_4
import tomatorivera.syt.launcher.data.SytDatabase

@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        SytDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migratingFrom1To2KeepsTheRulesAndAddsTheBlockedAttempts() {
        helper.createDatabase(DATABASE, 1).use { db ->
            db.execSQL("INSERT INTO rules (id, name, type, isActive) VALUES (1, 'Night', 'block_during', 1)")
            db.execSQL("INSERT INTO rule_targets (ruleId, packageName) VALUES (1, 'com.instagram.android')")
            db.execSQL("INSERT INTO rule_slots (id, ruleId, startMinute, endMinute, daysMask) VALUES (1, 1, 1380, 1439, 127)")
        }

        helper.runMigrationsAndValidate(DATABASE, 2, true).use { db ->
            db.query("SELECT name, isActive FROM rules").use {
                assertEquals(1, it.count)
                it.moveToFirst()
                assertEquals("Night", it.getString(0))
                assertEquals(1, it.getInt(1))
            }
            db.execSQL("INSERT INTO blocked_attempts (id, packageName, at) VALUES (1, 'com.instagram.android', '2026-12-15T10:00')")
            db.execSQL("INSERT INTO blocked_attempt_causes (attemptId, ruleId, ruleName) VALUES (1, 1, 'Night')")
        }
    }

    @Test
    fun migratingFrom2To3KeepsTheDataAndAddsTheManualBlocks() {
        helper.createDatabase(DATABASE, 2).use { db ->
            db.execSQL("INSERT INTO rules (id, name, type, isActive) VALUES (1, 'Night', 'block_during', 1)")
            db.execSQL("INSERT INTO blocked_attempts (id, packageName, at) VALUES (1, 'com.instagram.android', '2026-12-15T10:00')")
            db.execSQL("INSERT INTO blocked_attempt_causes (attemptId, ruleId, ruleName) VALUES (1, 1, 'Night')")
        }

        helper.runMigrationsAndValidate(DATABASE, 3, true).use { db ->
            db.query("SELECT name FROM rules").use { assertEquals(1, it.count) }
            db.query("SELECT ruleName FROM blocked_attempt_causes").use { assertEquals(1, it.count) }
            db.execSQL("INSERT INTO manual_blocks (id, start, end) VALUES (1, '2026-12-15T10:00', '2026-12-15T18:00')")
            db.execSQL("INSERT INTO manual_block_targets (manualBlockId, packageName) VALUES (1, 'com.instagram.android')")
            db.execSQL("INSERT INTO blocked_attempt_manual_causes (attemptId, manualBlockId, end) VALUES (1, 1, '2026-12-15T18:00')")
        }
    }

    @Test
    fun migratingFrom3To4KeepsEveryTargetAsAnAppAndAcceptsDomains() {
        helper.createDatabase(DATABASE, 3).use { db ->
            db.execSQL("INSERT INTO rules (id, name, type, isActive) VALUES (1, 'Night', 'block_during', 1)")
            db.execSQL("INSERT INTO rule_targets (ruleId, packageName) VALUES (1, 'com.instagram.android')")
            db.execSQL("INSERT INTO manual_blocks (id, start, end) VALUES (1, '2026-12-15T10:00', '2026-12-15T18:00')")
            db.execSQL("INSERT INTO manual_block_targets (manualBlockId, packageName) VALUES (1, 'com.instagram.android')")
            db.execSQL("INSERT INTO blocked_attempts (id, packageName, at) VALUES (1, 'com.instagram.android', '2026-12-15T10:00')")
        }

        helper.runMigrationsAndValidate(DATABASE, 4, true, MIGRATION_3_4).use { db ->
            db.query("SELECT ruleId, kind, value FROM rule_targets").use {
                assertEquals(1, it.count)
                it.moveToFirst()
                assertEquals("app", it.getString(1))
                assertEquals("com.instagram.android", it.getString(2))
            }
            db.query("SELECT kind, value FROM manual_block_targets").use {
                it.moveToFirst()
                assertEquals("app", it.getString(0))
                assertEquals("com.instagram.android", it.getString(1))
            }
            db.query("SELECT kind, value FROM blocked_attempts").use {
                it.moveToFirst()
                assertEquals("app", it.getString(0))
                assertEquals("com.instagram.android", it.getString(1))
            }
            // The same text can now be an app and a domain of one rule.
            db.execSQL("INSERT INTO rule_targets (ruleId, kind, value) VALUES (1, 'domain', 'com.instagram.android')")
            db.execSQL("INSERT INTO manual_block_targets (manualBlockId, kind, value) VALUES (1, 'domain', 'youtube.com')")
            db.execSQL("INSERT INTO blocked_attempts (id, value, at, kind) VALUES (2, 'youtube.com', '2026-12-15T11:00', 'domain')")
            db.query("SELECT * FROM rule_targets").use { assertEquals(2, it.count) }
        }
    }

    @Test
    fun migratingFrom4To5KeepsTheDataAndAddsTheFavorites() {
        helper.createDatabase(DATABASE, 4).use { db ->
            db.execSQL("INSERT INTO rules (id, name, type, isActive) VALUES (1, 'Night', 'block_during', 1)")
            db.execSQL("INSERT INTO rule_targets (ruleId, kind, value) VALUES (1, 'app', 'com.instagram.android')")
        }

        helper.runMigrationsAndValidate(DATABASE, 5, true).use { db ->
            db.query("SELECT * FROM rule_targets").use { assertEquals(1, it.count) }
            db.execSQL("INSERT INTO favorites (packageName, position) VALUES ('com.instagram.android', 0)")
            db.query("SELECT * FROM favorites").use { assertEquals(1, it.count) }
        }
    }

    @Test
    fun migratingFrom5To6KeepsTheRowsAndAddsTheReasonTables() {
        helper.createDatabase(DATABASE, 5).use { db ->
            db.execSQL("INSERT INTO rules (id, name, type, isActive) VALUES (1, 'Night', 'block_during', 1)")
        }

        helper.runMigrationsAndValidate(DATABASE, 6, true).use { db ->
            db.query("SELECT name FROM rules").use {
                it.moveToFirst()
                assertEquals("Night", it.getString(0))
            }
            db.execSQL("INSERT INTO reason_prompts (kind, value) VALUES ('domain', 'youtube.com')")
            db.execSQL("INSERT INTO reasons (id, kind, value, text, at) VALUES (1, 'app', 'a.b', 'some text', '2026-12-15T10:00')")
            db.execSQL("INSERT INTO reason_settings (id, minLength) VALUES (0, 20)")
            db.query("SELECT * FROM reasons").use { assertEquals(1, it.count) }
        }
    }

    @Test
    fun migratingFrom6To7KeepsTheRowsAndAddsThePendingChanges() {
        helper.createDatabase(DATABASE, 6).use { db ->
            db.execSQL("INSERT INTO rules (id, name, type, isActive) VALUES (1, 'Night', 'block_during', 1)")
        }

        helper.runMigrationsAndValidate(DATABASE, 7, true).use { db ->
            db.query("SELECT name FROM rules").use { assertEquals(1, it.count) }
            db.execSQL("INSERT INTO pending_changes (id, operation, requestedAt, dueAt) VALUES (1, '1|delete_rule|1', 0, 1)")
            db.query("SELECT * FROM pending_changes").use { assertEquals(1, it.count) }
        }
    }

    @Test
    fun migratingFrom7To8KeepsTheRowsAndAddsTheUndoWindows() {
        helper.createDatabase(DATABASE, 7).use { db ->
            db.execSQL("INSERT INTO pending_changes (id, operation, requestedAt, dueAt) VALUES (1, '1|delete_rule|1', 0, 1)")
        }

        helper.runMigrationsAndValidate(DATABASE, 8, true).use { db ->
            db.query("SELECT * FROM pending_changes").use { assertEquals(1, it.count) }
            db.execSQL("INSERT INTO undo_windows (id, request, revert, expiresAt) VALUES (1, 'a', 'b', 1)")
            db.query("SELECT * FROM undo_windows").use { assertEquals(1, it.count) }
        }
    }

    @Test
    fun migratingFrom8To9KeepsTheRowsAndAddsTheNotificationLevels() {
        helper.createDatabase(DATABASE, 8).use { db ->
            db.execSQL("INSERT INTO rules (id, name, type, isActive) VALUES (1, 'Night', 'block_during', 1)")
        }

        helper.runMigrationsAndValidate(DATABASE, 9, true).use { db ->
            db.query("SELECT * FROM rules").use { assertEquals(1, it.count) }
            db.execSQL("INSERT INTO notification_levels (packageName, level) VALUES ('com.instagram.android', 'filtered')")
            db.query("SELECT * FROM notification_levels").use { assertEquals(1, it.count) }
        }
    }

    @Test
    fun migratingFrom9To10KeepsTheRowsAndAddsTheFilteredNotifications() {
        helper.createDatabase(DATABASE, 9).use { db ->
            db.execSQL("INSERT INTO notification_levels (packageName, level) VALUES ('com.instagram.android', 'filtered')")
        }

        helper.runMigrationsAndValidate(DATABASE, 10, true).use { db ->
            db.query("SELECT * FROM notification_levels").use { assertEquals(1, it.count) }
            db.execSQL(
                "INSERT INTO filtered_notifications (`key`, packageName, title, text, postedAt) " +
                    "VALUES ('k', 'com.instagram.android', 'Title', 'Text', 0)",
            )
            db.query("SELECT * FROM filtered_notifications").use { assertEquals(1, it.count) }
        }
    }

    @Test
    fun migratingFrom10To11CountsTheRetentionOfTheStoredOnesFromWhenTheyWerePosted() {
        helper.createDatabase(DATABASE, 10).use { db ->
            db.execSQL(
                "INSERT INTO filtered_notifications (`key`, packageName, title, text, postedAt) " +
                    "VALUES ('k', 'com.instagram.android', 'Title', 'Text', 42)",
            )
        }

        helper.runMigrationsAndValidate(DATABASE, 11, true).use { db ->
            db.query("SELECT title, postedAt, storedAt FROM filtered_notifications").use {
                assertTrue(it.moveToFirst())
                assertEquals("Title", it.getString(0))
                assertEquals(42L, it.getLong(1))
                assertEquals(42L, it.getLong(2))
            }
        }
    }

    @Test
    fun migratingFrom11To12KeepsTheStoredOnesAsNotificationsWithoutMessages() {
        helper.createDatabase(DATABASE, 11).use { db ->
            db.execSQL(
                "INSERT INTO filtered_notifications (`key`, packageName, title, text, postedAt, storedAt) " +
                    "VALUES ('k', 'com.instagram.android', 'Title', 'Text', 42, 43)",
            )
        }

        helper.runMigrationsAndValidate(DATABASE, 12, true).use { db ->
            db.query("SELECT title, text, storedAt, messages FROM filtered_notifications").use {
                assertTrue(it.moveToFirst())
                assertEquals("Title", it.getString(0))
                assertEquals("Text", it.getString(1))
                assertEquals(43L, it.getLong(2))
                assertEquals("", it.getString(3))
            }
        }
    }

    @Test
    fun migratingFrom12To13KeepsTheLevelsWithTheInitialChoiceStillToBeMade() {
        helper.createDatabase(DATABASE, 12).use { db ->
            db.execSQL("INSERT INTO notification_levels (packageName, level) VALUES ('com.instagram.android', 'ignored')")
        }

        helper.runMigrationsAndValidate(DATABASE, 13, true).use { db ->
            db.query("SELECT packageName, level FROM notification_levels").use {
                assertTrue(it.moveToFirst())
                assertEquals("com.instagram.android", it.getString(0))
                assertEquals("ignored", it.getString(1))
            }
            db.query("SELECT * FROM initial_notification_choice").use { assertEquals(0, it.count) }
        }
    }

    private companion object {
        const val DATABASE = "migration-test"
    }
}
