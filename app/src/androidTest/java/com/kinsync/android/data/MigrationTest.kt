package com.kinsync.android.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kinsync.android.collector.UnlockEventType
import com.kinsync.android.usage.AppUsageInterval
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun migrate1To2_keepsUnlockEventsAndAddsAppUsageTable() = runTest {
        helper.createDatabase(TEST_DB, 1).apply {
            // A Phase-1 database exactly as the demo phone has it.
            insert(
                "unlock_events",
                SQLiteDatabase.CONFLICT_FAIL,
                ContentValues().apply {
                    put("eventType", UnlockEventType.USER_PRESENT.name)
                    put("timestampEpochMillis", 1_726_300_000_000L)
                },
            )
            close()
        }

        // Fails if the migrated schema differs from the one Room expects for version 2.
        helper.runMigrationsAndValidate(TEST_DB, 2, true, Migrations.MIGRATION_1_2).close()

        val database = Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
            TEST_DB,
        ).addMigrations(*Migrations.ALL).build()
        try {
            val events = database.unlockEventDao().observeRecentEvents().first()
            assertEquals(1, events.size)
            assertEquals(UnlockEventType.USER_PRESENT, events.single().eventType)

            database.appUsageIntervalDao().upsertAll(
                listOf(AppUsageInterval(packageName = "com.example.maps", startEpochMillis = 1, endEpochMillis = 2)),
            )
            assertEquals(1, database.appUsageIntervalDao().count())
        } finally {
            database.close()
        }
    }

    @Test
    fun migrate2To3_addsMovementTableAndKeepsAppUsage() {
        helper.createDatabase(TEST_DB, 2).apply {
            insert(
                "app_usage_intervals",
                SQLiteDatabase.CONFLICT_FAIL,
                ContentValues().apply {
                    put("packageName", "com.example.maps")
                    put("startEpochMillis", 1L)
                    put("endEpochMillis", 2L)
                },
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(TEST_DB, 3, true, Migrations.MIGRATION_2_3)
        migrated.query("SELECT COUNT(*) FROM app_usage_intervals").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate3To4_addsActivityTableAndKeepsMovement() {
        helper.createDatabase(TEST_DB, 3).apply {
            insert(
                "movement_events",
                SQLiteDatabase.CONFLICT_FAIL,
                ContentValues().apply { put("timestampEpochMillis", 1_760_000_000_000L) },
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(TEST_DB, 4, true, Migrations.MIGRATION_3_4)
        migrated.query("SELECT COUNT(*) FROM movement_events").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate4To5_addsBaselineTableAndKeepsUnlocks() {
        helper.createDatabase(TEST_DB, 4).apply {
            insert(
                "unlock_events",
                SQLiteDatabase.CONFLICT_FAIL,
                ContentValues().apply {
                    put("eventType", UnlockEventType.USER_PRESENT.name)
                    put("timestampEpochMillis", 1_760_000_000_000L)
                },
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(TEST_DB, 5, true, Migrations.MIGRATION_4_5)
        migrated.query("SELECT COUNT(*) FROM unlock_events").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate5To6_addsVacationTableAndKeepsTheBaseline() {
        helper.createDatabase(TEST_DB, 5).apply {
            insert(
                "baseline",
                SQLiteDatabase.CONFLICT_FAIL,
                ContentValues().apply {
                    put("id", 1)
                    put("computedAtEpochMillis", 1_760_000_000_000L)
                    put("usableDayCount", 14)
                },
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(TEST_DB, 6, true, Migrations.MIGRATION_5_6)
        migrated.query("SELECT usableDayCount FROM baseline").use { cursor ->
            cursor.moveToFirst()
            assertEquals(14, cursor.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate6To7_addsChargingTableAndKeepsVacations() {
        helper.createDatabase(TEST_DB, 6).apply {
            insert(
                "vacation_periods",
                SQLiteDatabase.CONFLICT_FAIL,
                ContentValues().apply {
                    put("firstDay", "2027-01-19")
                    put("lastDay", "2027-01-21")
                },
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(TEST_DB, 7, true, Migrations.MIGRATION_6_7)
        migrated.query("SELECT COUNT(*) FROM vacation_periods").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate1To7_phaseOnePhoneReachesTheLatestSchema() {
        helper.createDatabase(TEST_DB, 1).close()

        helper.runMigrationsAndValidate(TEST_DB, 7, true, *Migrations.ALL).close()
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
    }
}
