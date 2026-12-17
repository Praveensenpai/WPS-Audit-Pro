package com.neko.wpsaudit.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        RouterEntity::class,
        AuditEntity::class,
        CandidateEntity::class,
        LockoutEventEntity::class,
        BruteForceSessionEntity::class,
        BruteForceAttemptEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun routerDao(): RouterDao
    abstract fun auditDao(): AuditDao
    abstract fun candidateDao(): CandidateDao
    abstract fun lockoutDao(): LockoutDao
    abstract fun bruteForceSessionDao(): BruteForceSessionDao
    abstract fun bruteForceAttemptDao(): BruteForceAttemptDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        // Migration from version 1 to version 2: add brute force tables only.
        // Existing audit data is preserved.
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS brute_force_sessions (
                        bssid TEXT NOT NULL,
                        ssid TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'IDLE',
                        currentPinIndex INTEGER NOT NULL DEFAULT 0,
                        pinsAttempted INTEGER NOT NULL DEFAULT 0,
                        pinsSucceeded INTEGER NOT NULL DEFAULT 0,
                        pinsFailed INTEGER NOT NULL DEFAULT 0,
                        successPin TEXT,
                        successMethod TEXT,
                        successAtMs INTEGER,
                        cooldownUntilMs INTEGER,
                        lockoutKind TEXT,
                        lockoutDetectedAtMs INTEGER,
                        createdAtMs INTEGER NOT NULL,
                        startedAtMs INTEGER,
                        finishedAtMs INTEGER,
                        updatedAtMs INTEGER NOT NULL,
                        PRIMARY KEY (bssid),
                        FOREIGN KEY (bssid) REFERENCES routers(bssid) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS index_brute_force_sessions_bssid
                        ON brute_force_sessions (bssid)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS index_brute_force_sessions_status
                        ON brute_force_sessions (status)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS brute_force_attempts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        bssid TEXT NOT NULL,
                        sequenceIndex INTEGER NOT NULL,
                        pin TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'UNTESTED',
                        attemptedAtMs INTEGER,
                        configError TEXT,
                        wasPhysicalAttempt INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY (bssid) REFERENCES routers(bssid) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS index_brute_force_attempts_bssid
                        ON brute_force_attempts (bssid)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS index_brute_force_attempts_sequenceIndex
                        ON brute_force_attempts (sequenceIndex)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS index_brute_force_attempts_status
                        ON brute_force_attempts (status)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS index_brute_force_attempts_bssid_sequenceIndex
                        ON brute_force_attempts (bssid, sequenceIndex)
                    """.trimIndent()
                )
            }
        }

        fun build(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "wps-audit.db")
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
