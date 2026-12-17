package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ConceptNodeEntity::class,
        KnowledgeTripleEntity::class,
        SourceDocumentEntity::class,
        CrawlFrontierEntity::class,
        ChatMessageEntity::class,
        MemoryBankEntryEntity::class,
        LogicRuleEntity::class,
        DismissedConflictEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class TabulaDatabase : RoomDatabase() {
    abstract fun tabulaDao(): TabulaDao

    companion object {
        @Volatile
        private var INSTANCE: TabulaDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS memory_bank (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        memoryKey TEXT NOT NULL,
                        title TEXT NOT NULL,
                        content TEXT NOT NULL,
                        tags TEXT NOT NULL,
                        category TEXT NOT NULL,
                        importanceScore REAL NOT NULL,
                        pinned INTEGER NOT NULL,
                        sourceUrl TEXT NOT NULL,
                        retainedTarget TEXT NOT NULL,
                        recallCount INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        lastRecalledAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_memory_bank_memoryKey ON memory_bank(memoryKey)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS logic_rules (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        ruleName TEXT NOT NULL,
                        premise1Predicate TEXT NOT NULL,
                        premise2Predicate TEXT NOT NULL,
                        conclusionPredicate TEXT NOT NULL,
                        confidenceFactor REAL NOT NULL,
                        enabled INTEGER NOT NULL,
                        builtin INTEGER NOT NULL,
                        fireCount INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_logic_rules_premise1Predicate_premise2Predicate_conclusionPredicate ON logic_rules(premise1Predicate, premise2Predicate, conclusionPredicate)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS dismissed_conflicts (
                        conflictKey TEXT NOT NULL PRIMARY KEY,
                        resolvedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): TabulaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TabulaDatabase::class.java,
                    "tabula_brain.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

