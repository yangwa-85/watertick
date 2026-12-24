package io.github.yangwa85.watertick.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection

@Database(
    entities = [
        WaterEntryEntity::class,
        AppSettingEntity::class,
        SyncOutboxEntity::class,
        SyncCursorEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class HeShuiDatabase : RoomDatabase() {
    abstract fun waterEntryDao(): WaterEntryDao
    abstract fun settingsDao(): SettingsDao
    abstract fun syncDao(): SyncDao
}

/** v1 -> v2：给旧表补 HLC 列，新增 outbox 与同步游标表；不删除任何旧数据 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.exec("ALTER TABLE water_entries ADD COLUMN hlc TEXT NOT NULL DEFAULT ''")
        connection.exec("ALTER TABLE app_settings ADD COLUMN hlc TEXT NOT NULL DEFAULT ''")
        connection.exec(
            """
            CREATE TABLE IF NOT EXISTS sync_outbox (
                opId TEXT NOT NULL,
                entityType TEXT NOT NULL,
                entityId TEXT NOT NULL,
                opType TEXT NOT NULL,
                hlc TEXT NOT NULL,
                payloadJson TEXT NOT NULL,
                createdAtEpochMs INTEGER NOT NULL,
                status TEXT NOT NULL,
                packId TEXT,
                sequence INTEGER,
                PRIMARY KEY(opId)
            )
            """.trimIndent(),
        )
        connection.exec("CREATE INDEX IF NOT EXISTS index_sync_outbox_status ON sync_outbox(status)")
        connection.exec(
            "CREATE INDEX IF NOT EXISTS index_sync_outbox_entityType_entityId ON sync_outbox(entityType, entityId)",
        )
        connection.exec(
            """
            CREATE TABLE IF NOT EXISTS sync_cursors (
                deviceId TEXT NOT NULL,
                lastAppliedSequence INTEGER NOT NULL,
                manifestEtag TEXT,
                epoch TEXT,
                manifestJson TEXT,
                updatedAtEpochMs INTEGER NOT NULL,
                PRIMARY KEY(deviceId)
            )
            """.trimIndent(),
        )
    }
}

private fun SQLiteConnection.exec(sql: String) {
    prepare(sql).use { statement ->
        statement.step()
    }
}
