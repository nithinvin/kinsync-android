package com.kinsync.android.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Database migrations. Every schema change gets a real migration so a phone that is updated
 * in place keeps the history it has already collected (no destructive fallback).
 */
object Migrations {

    /** Phase-2 M2: adds app-usage intervals; Phase-1 unlock events are kept as they are. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `app_usage_intervals` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`packageName` TEXT NOT NULL, " +
                    "`startEpochMillis` INTEGER NOT NULL, " +
                    "`endEpochMillis` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_app_usage_intervals_packageName_startEpochMillis` " +
                    "ON `app_usage_intervals` (`packageName`, `startEpochMillis`)",
            )
        }
    }

    /** Phase-2 M3: adds the times the phone moved (significant-motion sensor). */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `movement_events` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`timestampEpochMillis` INTEGER NOT NULL)",
            )
        }
    }

    /** Phase-2 M4: adds still / walking / in-vehicle transitions (Activity Recognition). */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `activity_transitions` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`activity` TEXT NOT NULL, " +
                    "`kind` TEXT NOT NULL, " +
                    "`timestampEpochMillis` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_activity_transitions_activity_kind_timestampEpochMillis` " +
                    "ON `activity_transitions` (`activity`, `kind`, `timestampEpochMillis`)",
            )
        }
    }

    /** Phase-3 P3: adds the learned usual day (one row, calculated from the tables above). */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `baseline` (" +
                    "`computedAtEpochMillis` INTEGER NOT NULL, " +
                    "`usableDayCount` INTEGER NOT NULL, " +
                    "`id` INTEGER NOT NULL, " +
                    "`firstUnlockMinute` INTEGER, " +
                    "`firstUnlockSpreadMinutes` INTEGER, " +
                    "`windowStartMinute` INTEGER, " +
                    "`windowEndMinute` INTEGER, " +
                    "`unlockCount` INTEGER, " +
                    "`activeHours` TEXT, " +
                    "PRIMARY KEY(`id`))",
            )
        }
    }

    /** Phase-3 P8: adds the vacations, so that their days can be left out of the baseline. */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `vacation_periods` (" +
                    "`firstDay` TEXT NOT NULL, " +
                    "`lastDay` TEXT NOT NULL, " +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)",
            )
        }
    }

    /** Phase-3: adds the times when charging started and stopped (FR-2.8). */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `charging_events` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`eventType` TEXT NOT NULL, " +
                    "`timestampEpochMillis` INTEGER NOT NULL)",
            )
        }
    }

    val ALL = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
    )
}
