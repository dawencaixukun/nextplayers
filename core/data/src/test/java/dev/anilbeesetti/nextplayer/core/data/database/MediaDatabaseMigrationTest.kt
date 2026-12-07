package dev.anilbeesetti.nextplayer.core.data.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import dev.anilbeesetti.nextplayer.core.database.MediaDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Builds the exact version-18 file the shipped build left on the phone, then opens it through Room
 * so the 18 -> 19 migration and Room's own schema validation really run.
 *
 * The seed SQL is exported from `core/database/schemas/.../18.json`: table and index statements plus
 * the identity hash the old build wrote into `room_master_table`.
 */
@RunWith(RobolectricTestRunner::class)
class MediaDatabaseMigrationTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val dbName = "migration-18-19.db"

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun migratesFromVersion18AndDropsTheRetiredTables() {
        seedVersion18()
        val database = Room.databaseBuilder(
            context,
            MediaDatabase::class.java,
            dbName,
        ).addMigrations(
            MediaDatabase.MIGRATION_18_19,
            MediaDatabase.MIGRATION_19_20,
            MediaDatabase.MIGRATION_20_21,
        ).allowMainThreadQueries()
            .build()
        try {
            val readable = database.openHelper.readableDatabase
            readable.query("PRAGMA user_version").use { cursor ->
                cursor.moveToFirst()
                assertEquals(
                    21,
                    cursor.getInt(0),
                )
            }
            val tables = readable.query(
                "SELECT name FROM sqlite_master WHERE type='table'",
            ).use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            assertTrue(tables.contains("network_index"))
            assertTrue(tables.contains("network_index_state"))
            assertTrue(tables.contains("openlist_account"))
            assertTrue(tables.contains("media_state"))
            assertTrue(tables.contains("cloud_history"))
            assertTrue(tables.contains("playlist"))
            assertTrue(tables.contains("playlist_item"))
            assertTrue(tables.contains("network_dir_state"))
            assertTrue(tables.contains("download_task"))
            assertFalse(tables.contains("network_connection"))
            assertFalse(tables.contains("hidden_video"))
        } finally {
            database.close()
        }
    }

    private fun seedVersion18() {
        val file = context.getDatabasePath(dbName)
        file.parentFile?.mkdirs()
        file.delete()
        val statements = checkNotNull(javaClass.getResourceAsStream("/v18_schema.sql"))
            .bufferedReader()
            .use { reader -> reader.readText() }
            .split(";\n")
            .map { statement -> statement.trim() }
            .filter { statement -> statement.isNotEmpty() }
        val database = SQLiteDatabase.openOrCreateDatabase(
            file,
            null,
        )
        try {
            statements.forEach { statement -> database.execSQL(statement) }
            database.version = 18
        } finally {
            database.close()
        }
    }
}
