package dev.anilbeesetti.nextplayer.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.anilbeesetti.nextplayer.core.database.dao.CloudHistoryDao
import dev.anilbeesetti.nextplayer.core.database.dao.DownloadDao
import dev.anilbeesetti.nextplayer.core.database.dao.MediumStateDao
import dev.anilbeesetti.nextplayer.core.database.dao.NetworkIndexDao
import dev.anilbeesetti.nextplayer.core.database.dao.OpenListAccountDao
import dev.anilbeesetti.nextplayer.core.database.dao.PlaylistDao
import dev.anilbeesetti.nextplayer.core.database.entities.CloudHistoryEntity
import dev.anilbeesetti.nextplayer.core.database.entities.DownloadTaskEntity
import dev.anilbeesetti.nextplayer.core.database.entities.MediumStateEntity
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkDirStateEntity
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkIndexEntity
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkIndexStateEntity
import dev.anilbeesetti.nextplayer.core.database.entities.OpenListAccountEntity
import dev.anilbeesetti.nextplayer.core.database.entities.PlaylistEntity
import dev.anilbeesetti.nextplayer.core.database.entities.PlaylistItemEntity

@Database(
    entities = [
        MediumStateEntity::class,
        CloudHistoryEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        NetworkIndexEntity::class,
        NetworkIndexStateEntity::class,
        NetworkDirStateEntity::class,
        OpenListAccountEntity::class,
        DownloadTaskEntity::class,
    ],
    version = 21,
    exportSchema = true,
)
abstract class MediaDatabase : RoomDatabase() {

    abstract fun mediumStateDao(): MediumStateDao

    abstract fun cloudHistoryDao(): CloudHistoryDao

    abstract fun playlistDao(): PlaylistDao

    abstract fun networkIndexDao(): NetworkIndexDao

    abstract fun downloadDao(): DownloadDao

    abstract fun openListAccountDao(): OpenListAccountDao

    companion object {
        const val DATABASE_NAME = "media_db"

        val MIGRATION_1_2 = object : Migration(
            1,
            2,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create the new media_state table
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS `media_state` (
                        `uri` TEXT NOT NULL, 
                        `playback_position` INTEGER NOT NULL DEFAULT 0, 
                        `audio_track_index` INTEGER, 
                        `subtitle_track_index` INTEGER, 
                        `playback_speed` REAL, 
                        `last_played_time` INTEGER, 
                        `external_subs` TEXT NOT NULL DEFAULT '', 
                        `video_scale` REAL NOT NULL DEFAULT 1, 
                        PRIMARY KEY(`uri`)
                    )
                    """,
                )

                // Create index for the uri column
                db.execSQL(
                    sql = """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_media_state_uri` ON `media_state` (`uri`)
                    """,
                )

                // Copy data from media table to media_state table
                db.execSQL(
                    sql = """
                    INSERT INTO `media_state` (
                        `uri`, 
                        `playback_position`, 
                        `audio_track_index`, 
                        `subtitle_track_index`, 
                        `playback_speed`, 
                        `last_played_time`, 
                        `external_subs`, 
                        `video_scale`
                    ) 
                    SELECT 
                        `uri`, 
                        `playback_position`, 
                        `audio_track_index`, 
                        `subtitle_track_index`, 
                        `playback_speed`, 
                        `last_played_time`, 
                        `external_subs`, 
                        `video_scale` 
                    FROM `media`
                    """,
                )

                // Create a temporary table for the new media schema
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS `media_new` (
                        `uri` TEXT NOT NULL, 
                        `path` TEXT NOT NULL, 
                        `filename` TEXT NOT NULL, 
                        `parent_path` TEXT NOT NULL, 
                        `last_modified` INTEGER NOT NULL, 
                        `size` INTEGER NOT NULL, 
                        `width` INTEGER NOT NULL, 
                        `height` INTEGER NOT NULL, 
                        `duration` INTEGER NOT NULL, 
                        `media_store_id` INTEGER NOT NULL, 
                        `format` TEXT, 
                        `thumbnail_path` TEXT, 
                        PRIMARY KEY(`uri`)
                    )
                    """,
                )

                // Copy data from the old media table to the new one
                db.execSQL(
                    sql = """
                    INSERT INTO `media_new` (
                        `uri`, 
                        `path`, 
                        `filename`, 
                        `parent_path`, 
                        `last_modified`, 
                        `size`, 
                        `width`, 
                        `height`, 
                        `duration`, 
                        `media_store_id`, 
                        `format`, 
                        `thumbnail_path`
                    ) 
                    SELECT 
                        `uri`, 
                        `path`, 
                        `filename`, 
                        `parent_path`, 
                        `last_modified`, 
                        `size`, 
                        `width`, 
                        `height`, 
                        `duration`, 
                        `media_store_id`, 
                        `format`, 
                        `thumbnail_path` 
                    FROM `media`
                    """,
                )

                // Drop the old media table
                db.execSQL(sql = "DROP TABLE `media`")

                // Rename the new media table to media
                db.execSQL(sql = "ALTER TABLE `media_new` RENAME TO `media`")

                // Recreate the indices for the media table
                db.execSQL(
                    sql = """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_media_uri` ON `media` (`uri`)
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_media_path` ON `media` (`path`)
                    """,
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(
            2,
            3,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Drop the unique index on path
                db.execSQL(sql = "DROP INDEX IF EXISTS `index_media_path`")

                // Recreate the index without unique constraint
                db.execSQL(
                    sql = """
                    CREATE INDEX IF NOT EXISTS `index_media_path` ON `media` (`path`)
                    """,
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(
            3,
            4,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = "ALTER TABLE `media_state` ADD COLUMN `subtitle_delay` " +
                        "INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    sql = "ALTER TABLE `media_state` ADD COLUMN `subtitle_speed` " +
                        "REAL NOT NULL DEFAULT 1",
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(
            4,
            5,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(sql = "DROP TABLE IF EXISTS `directories`")
                db.execSQL(sql = "DROP TABLE IF EXISTS `media`")
                db.execSQL(sql = "DROP TABLE IF EXISTS `audio_stream_info`")
                db.execSQL(sql = "DROP TABLE IF EXISTS `video_stream_info`")
                db.execSQL(sql = "DROP TABLE IF EXISTS `subtitle_stream_info`")
            }
        }

        val MIGRATION_5_6 = object : Migration(
            5,
            6,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS `hidden_video` (
                        `id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                        `vault_path` TEXT NOT NULL,
                        `original_path` TEXT NOT NULL,
                        `display_name` TEXT NOT NULL,
                        `duration` INTEGER NOT NULL DEFAULT 0,
                        `size` INTEGER NOT NULL DEFAULT 0,
                        `width` INTEGER NOT NULL DEFAULT 0,
                        `height` INTEGER NOT NULL DEFAULT 0,
                        `hidden_at` INTEGER NOT NULL
                    )
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_hidden_video_vault_path` ON `hidden_video` (`vault_path`)
                    """,
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(
            6,
            7,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Column definitions (order, types, nullability) must match the schema Room
                // generates from NetworkConnectionEntity exactly, or migration validation fails.
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS `network_connection` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `host` TEXT NOT NULL,
                        `port` INTEGER,
                        `path` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `password` TEXT NOT NULL,
                        `use_https` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL
                    )
                    """,
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(
            7,
            8,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS `playlist` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL
                    )
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS `playlist_item` (
                        `playlist_id` INTEGER NOT NULL,
                        `uri` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        `last_played_at` INTEGER,
                        PRIMARY KEY(`playlist_id`, `uri`),
                        FOREIGN KEY(`playlist_id`) REFERENCES `playlist`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE INDEX IF NOT EXISTS `index_playlist_item_playlist_id`
                    ON `playlist_item` (`playlist_id`)
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_playlist_item_playlist_id_position`
                    ON `playlist_item` (`playlist_id`, `position`)
                    """,
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(
            8,
            9,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = "ALTER TABLE `network_connection` " +
                        "ADD COLUMN `authentication` TEXT NOT NULL DEFAULT 'PASSWORD'",
                )
                db.execSQL(
                    sql = "ALTER TABLE `network_connection` " +
                        "ADD COLUMN `private_key_file_name` TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    sql = "ALTER TABLE `network_connection` " +
                        "ADD COLUMN `private_key_passphrase` TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    sql = "ALTER TABLE `network_connection` " +
                        "ADD COLUMN `host_key_fingerprint` TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(
            9,
            10,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = "ALTER TABLE `playlist` ADD COLUMN `type` TEXT NOT NULL DEFAULT 'LOCAL'",
                )
                db.execSQL(sql = "ALTER TABLE `playlist` ADD COLUMN `source` TEXT")
                db.execSQL(sql = "ALTER TABLE `playlist` ADD COLUMN `last_refreshed_at` INTEGER")
                db.execSQL(sql = "ALTER TABLE `playlist_item` ADD COLUMN `title` TEXT")
                db.execSQL(sql = "ALTER TABLE `playlist_item` ADD COLUMN `tvg_logo` TEXT")
                db.execSQL(
                    sql = "ALTER TABLE `playlist_item` ADD COLUMN `duration` " +
                        "INTEGER NOT NULL DEFAULT -1",
                )
                db.execSQL(sql = "ALTER TABLE `playlist_item` ADD COLUMN `group_title` TEXT")
            }
        }

        val MIGRATION_11_12 = object : Migration(
            11,
            12,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = "ALTER TABLE `media_state` ADD COLUMN `external_audio` " +
                        "TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(
            10,
            11,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(sql = "ALTER TABLE `media_state` ADD COLUMN `duration` INTEGER")
            }
        }

        val MIGRATION_12_13 = object : Migration(
            12,
            13,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Rebuild the table because older Android SQLite versions cannot drop columns.
                db.execSQL(
                    sql = """
                    CREATE TABLE `media_state_new` (
                        `uri` TEXT NOT NULL,
                        `playback_position` INTEGER NOT NULL,
                        `audio_track_index` INTEGER,
                        `subtitle_track_index` INTEGER,
                        `last_played_time` INTEGER,
                        `duration` INTEGER,
                        `external_subs` TEXT NOT NULL,
                        `external_audio` TEXT NOT NULL DEFAULT '',
                        `video_scale` REAL NOT NULL,
                        `subtitle_delay` INTEGER NOT NULL,
                        `subtitle_speed` REAL NOT NULL,
                        PRIMARY KEY(`uri`)
                    )
                    """,
                )
                db.execSQL(
                    sql = """
                    INSERT INTO `media_state_new` (
                        `uri`, `playback_position`, `audio_track_index`, `subtitle_track_index`,
                        `last_played_time`, `duration`, `external_subs`, `external_audio`,
                        `video_scale`, `subtitle_delay`, `subtitle_speed`
                    )
                    SELECT
                        `uri`, `playback_position`, `audio_track_index`, `subtitle_track_index`,
                        `last_played_time`, `duration`, `external_subs`, `external_audio`,
                        `video_scale`, `subtitle_delay`, `subtitle_speed`
                    FROM `media_state`
                    """,
                )
                db.execSQL(sql = "DROP TABLE `media_state`")
                db.execSQL(sql = "ALTER TABLE `media_state_new` RENAME TO `media_state`")
                db.execSQL(
                    sql = "CREATE UNIQUE INDEX `index_media_state_uri` ON `media_state` (`uri`)",
                )
            }
        }

        val MIGRATION_13_14 = object : Migration(
            13,
            14,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS `network_index` (
                        `source_id` INTEGER NOT NULL,
                        `path` TEXT NOT NULL,
                        `parent` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `name_key` TEXT NOT NULL,
                        `is_dir` INTEGER NOT NULL,
                        `size` INTEGER NOT NULL DEFAULT 0,
                        `modified` INTEGER NOT NULL DEFAULT 0,
                        `duration_ms` INTEGER,
                        `width` INTEGER NOT NULL DEFAULT 0,
                        `height` INTEGER NOT NULL DEFAULT 0,
                        `rotation` INTEGER NOT NULL DEFAULT 0,
                        `thumb` TEXT,
                        `thumb_at` INTEGER NOT NULL DEFAULT 0,
                        `group_seq` INTEGER NOT NULL DEFAULT 0,
                        `group_name` TEXT NOT NULL DEFAULT '',
                        `depth` INTEGER NOT NULL DEFAULT 0,
                        `is_primary` INTEGER NOT NULL DEFAULT 1,
                        `duplicate_of` TEXT,
                        `indexed_at` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`source_id`, `path`)
                    )
                    """,
                )
                db.execSQL(
                    sql =
                        "CREATE INDEX IF NOT EXISTS " +
                            "`index_network_index_group_seq_name_key_path` " +
                            "ON `network_index` (`group_seq`, `name_key`, `path`)",
                )
                db.execSQL(
                    sql = "CREATE INDEX IF NOT EXISTS `index_network_index_parent` " +
                        "ON `network_index` (`parent`)",
                )
                db.execSQL(
                    sql = "CREATE INDEX IF NOT EXISTS `index_network_index_is_dir_is_primary` " +
                        "ON `network_index` (`is_dir`, `is_primary`)",
                )
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS `network_index_state` (
                        `source_id` INTEGER NOT NULL,
                        `root_path` TEXT NOT NULL,
                        `status` TEXT NOT NULL DEFAULT 'IDLE',
                        `scanned_dirs` INTEGER NOT NULL DEFAULT 0,
                        `total_videos` INTEGER NOT NULL DEFAULT 0,
                        `cursor_path` TEXT,
                        `last_scan_at` INTEGER NOT NULL DEFAULT 0,
                        `error` TEXT,
                        PRIMARY KEY(`source_id`)
                    )
                    """,
                )
            }
        }

        val MIGRATION_14_15 = object : Migration(
            14,
            15,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS cloud_history (
                        path TEXT NOT NULL,
                        name TEXT NOT NULL,
                        thumb TEXT,
                        duration_ms INTEGER NOT NULL DEFAULT 0,
                        size INTEGER NOT NULL DEFAULT 0,
                        width INTEGER NOT NULL DEFAULT 0,
                        height INTEGER NOT NULL DEFAULT 0,
                        last_played_at INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(path)
                    )
                    """,
                )
            }
        }

        /** Resume support for cloud videos: where the user stopped and which URL it belongs to. */
        val MIGRATION_15_16 = object : Migration(
            15,
            16,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = "ALTER TABLE cloud_history ADD COLUMN playback_position " +
                        "INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(sql = "ALTER TABLE cloud_history ADD COLUMN last_url TEXT")
            }
        }

        /**
         * Saved OpenList servers.
         *
         * A single account used to live in SharedPreferences, so a second gateway was impossible.
         * The table starts empty and the first launch imports the existing single-account settings
         * into it, which keeps the index that is already on disk meaningful.
         */
        val MIGRATION_16_17 = object : Migration(
            16,
            17,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS openlist_account (
                        id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                        name TEXT NOT NULL,
                        base_url TEXT NOT NULL,
                        username TEXT NOT NULL DEFAULT '',
                        password TEXT NOT NULL DEFAULT '',
                        token TEXT NOT NULL DEFAULT '',
                        roots TEXT NOT NULL DEFAULT '',
                        created_at INTEGER NOT NULL DEFAULT 0
                    )
                    """,
                )
            }
        }

        /**
         * Scopes the index to one saved server.
         *
         * Every existing row was written by the single-account build, so the whole index is
         * dropped rather than remapped: a wrong remap would leave ghost rows that are far harder
         * to diagnose than one automatic rescan.
         */
        val MIGRATION_17_18 = object : Migration(
            17,
            18,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(sql = "DROP TABLE IF EXISTS network_index")
                db.execSQL(sql = "DROP TABLE IF EXISTS network_index_state")
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS network_index (
                        account_id INTEGER NOT NULL,
                        source_id INTEGER NOT NULL,
                        path TEXT NOT NULL,
                        parent TEXT NOT NULL,
                        name TEXT NOT NULL,
                        name_key TEXT NOT NULL,
                        is_dir INTEGER NOT NULL,
                        size INTEGER NOT NULL DEFAULT 0,
                        modified INTEGER NOT NULL DEFAULT 0,
                        duration_ms INTEGER,
                        width INTEGER NOT NULL DEFAULT 0,
                        height INTEGER NOT NULL DEFAULT 0,
                        rotation INTEGER NOT NULL DEFAULT 0,
                        thumb TEXT,
                        thumb_at INTEGER NOT NULL DEFAULT 0,
                        group_seq INTEGER NOT NULL DEFAULT 0,
                        group_name TEXT NOT NULL DEFAULT '',
                        depth INTEGER NOT NULL DEFAULT 0,
                        is_primary INTEGER NOT NULL DEFAULT 1,
                        duplicate_of TEXT,
                        indexed_at INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(account_id, source_id, path)
                    )
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE INDEX IF NOT EXISTS index_network_index_account_id_group_seq_name_key_path
                    ON network_index (account_id, group_seq, name_key, path)
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE INDEX IF NOT EXISTS index_network_index_account_id_parent
                    ON network_index (account_id, parent)
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE INDEX IF NOT EXISTS index_network_index_account_id_is_dir_is_primary
                    ON network_index (account_id, is_dir, is_primary)
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS network_index_state (
                        account_id INTEGER NOT NULL,
                        source_id INTEGER NOT NULL,
                        root_path TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'IDLE',
                        scanned_dirs INTEGER NOT NULL DEFAULT 0,
                        total_videos INTEGER NOT NULL DEFAULT 0,
                        cursor_path TEXT,
                        last_scan_at INTEGER NOT NULL DEFAULT 0,
                        error TEXT,
                        PRIMARY KEY(account_id, source_id)
                    )
                    """,
                )
            }
        }

        /** Adds the per-directory mtime checkpoints the incremental scan compares against. */
        val MIGRATION_19_20 = object : Migration(
            19,
            20,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS network_dir_state (
                        account_id INTEGER NOT NULL,
                        path TEXT NOT NULL,
                        mtime INTEGER NOT NULL,
                        PRIMARY KEY(account_id, path)
                    )
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE INDEX IF NOT EXISTS index_network_dir_state_account_id
                    ON network_dir_state (account_id)
                    """,
                )
            }
        }

        /** Adds the offline download queue. */
        val MIGRATION_20_21 = object : Migration(
            20,
            21,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    sql = """
                    CREATE TABLE IF NOT EXISTS download_task (
                        task_id TEXT NOT NULL,
                        account_id INTEGER NOT NULL,
                        remote_path TEXT NOT NULL,
                        remote_uri TEXT NOT NULL,
                        local_path TEXT NOT NULL,
                        status INTEGER NOT NULL DEFAULT 0,
                        downloaded_bytes INTEGER NOT NULL DEFAULT 0,
                        total_bytes INTEGER NOT NULL DEFAULT 0,
                        error TEXT,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY(task_id)
                    )
                    """,
                )
                db.execSQL(
                    sql = """
                    CREATE INDEX IF NOT EXISTS index_download_task_account_id_status
                    ON download_task (account_id, status)
                    """,
                )
            }
        }

        val MIGRATION_18_19 = object : Migration(
            18,
            19,
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(sql = "DROP TABLE IF EXISTS network_connection")
                db.execSQL(sql = "DROP TABLE IF EXISTS hidden_video")
                db.execSQL(sql = "DROP TABLE IF EXISTS hidden_videos")
            }
        }
    }
}
