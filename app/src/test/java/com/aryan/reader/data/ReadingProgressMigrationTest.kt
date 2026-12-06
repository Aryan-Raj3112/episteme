package com.aryan.reader.data

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ReadingProgressMigrationTest {

    @Test
    fun `migration 42 to 43 copies existing EPUB positions`() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(RuntimeEnvironment.getApplication())
                .name(null)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(42) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL(
                                """
                                CREATE TABLE recent_files (
                                    bookId TEXT NOT NULL PRIMARY KEY,
                                    lastChapterIndex INTEGER,
                                    lastPositionCfi TEXT,
                                    progressPercentage REAL,
                                    locatorBlockIndex INTEGER,
                                    locatorCharOffset INTEGER,
                                    readingPositionModifiedTimestamp INTEGER NOT NULL
                                )
                                """.trimIndent()
                            )
                            db.execSQL(
                                """
                                INSERT INTO recent_files (
                                    bookId, lastChapterIndex, lastPositionCfi,
                                    progressPercentage, locatorBlockIndex, locatorCharOffset,
                                    readingPositionModifiedTimestamp
                                ) VALUES ('book-1', 7, '/7/2:4', 0.42, 2, 4, 9000)
                                """.trimIndent()
                            )
                            db.execSQL(
                                """
                                INSERT INTO recent_files (
                                    bookId, readingPositionModifiedTimestamp
                                ) VALUES ('book-2', 0)
                                """.trimIndent()
                            )
                        }

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    }
                )
                .build()
        )
        val db = helper.writableDatabase

        AppDatabase.MIGRATION_42_43.migrate(db)

        db.query(
            "SELECT lastChapterIndex, lastPositionCfi, progressPercentage, " +
                "locatorBlockIndex, locatorCharOffset, readingPositionModifiedTimestamp " +
                "FROM reading_progress WHERE bookId = 'book-1'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(7, cursor.getInt(0))
            assertEquals("/7/2:4", cursor.getString(1))
            assertEquals(0.42f, cursor.getFloat(2), 0.001f)
            assertEquals(2, cursor.getInt(3))
            assertEquals(4, cursor.getInt(4))
            assertEquals(9000L, cursor.getLong(5))
        }
        db.query("SELECT COUNT(*) FROM reading_progress WHERE bookId = 'book-2'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        helper.close()
    }
}
