package io.github.yangwa85.watertick.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.github.yangwa85.watertick.sync.RemoteApplyResult
import io.github.yangwa85.watertick.sync.SyncMerger
import io.github.yangwa85.watertick.sync.SyncOp

/**
 * 同步相关的本地表访问与事务封装。
 * 本地写入必须同时写实体和 outbox；远端应用只写实体与游标，不产生 outbox。
 */
@Dao
abstract class SyncDao {
    @Query("SELECT * FROM water_entries")
    abstract suspend fun allEntries(): List<WaterEntryEntity>

    @Query("SELECT * FROM app_settings")
    abstract suspend fun allSettings(): List<AppSettingEntity>

    @Query("SELECT * FROM water_entries WHERE id = :id LIMIT 1")
    abstract suspend fun findEntry(id: String): WaterEntryEntity?

    @Query("SELECT * FROM app_settings WHERE `key` = :key LIMIT 1")
    abstract suspend fun findSetting(key: String): AppSettingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertEntryRaw(entry: WaterEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertEntriesRaw(entries: List<WaterEntryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertSettingRaw(setting: AppSettingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertSettingsRaw(settings: List<AppSettingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertOutboxRaw(op: SyncOutboxEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertOutboxAll(ops: List<SyncOutboxEntity>)

    @Query("DELETE FROM sync_outbox WHERE entityType = :type AND entityId = :id AND status = 'PENDING'")
    abstract suspend fun deletePendingFor(type: String, id: String)

    @Query("SELECT * FROM sync_outbox WHERE status = 'PENDING' ORDER BY createdAtEpochMs, opId")
    abstract suspend fun pendingOps(): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_outbox WHERE status = 'SEALED' ORDER BY sequence, opId")
    abstract suspend fun sealedOps(): List<SyncOutboxEntity>

    @Query("UPDATE sync_outbox SET status = 'SEALED', packId = :packId, sequence = :sequence WHERE opId IN (:opIds)")
    abstract suspend fun sealOps(opIds: List<String>, packId: String, sequence: Long)

    @Query("UPDATE sync_outbox SET status = 'UPLOADED' WHERE status = 'SEALED' AND packId = :packId")
    abstract suspend fun markPackUploaded(packId: String)

    @Query("DELETE FROM sync_outbox WHERE status = 'UPLOADED'")
    abstract suspend fun clearUploaded()

    @Query("DELETE FROM sync_outbox WHERE status = 'PENDING'")
    abstract suspend fun clearPending()

    @Query("UPDATE sync_outbox SET status = 'PENDING', packId = NULL, sequence = NULL WHERE status = 'SEALED'")
    abstract suspend fun resetSealedToPending()

    @Query("SELECT * FROM sync_cursors WHERE deviceId = :deviceId")
    abstract suspend fun cursor(deviceId: String): SyncCursorEntity?

    @Query("SELECT * FROM sync_cursors")
    abstract suspend fun allCursors(): List<SyncCursorEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertCursor(cursor: SyncCursorEntity)

    @Query("DELETE FROM sync_cursors")
    abstract suspend fun clearCursors()

    @Query("UPDATE water_entries SET hlc = :hlc WHERE id = :id")
    abstract suspend fun updateEntryHlc(id: String, hlc: String)

    @Query("UPDATE app_settings SET hlc = :hlc WHERE `key` = :key")
    abstract suspend fun updateSettingHlc(key: String, hlc: String)

    /** 本地写入记录并登记待同步操作，同一实体未封存的操作会被新操作覆盖合并 */
    @Transaction
    open suspend fun writeEntryWithOp(entry: WaterEntryEntity, op: SyncOutboxEntity) {
        upsertEntryRaw(entry)
        deletePendingFor(op.entityType, op.entityId)
        upsertOutboxRaw(op)
    }

    /** 本地写入设置并登记待同步操作 */
    @Transaction
    open suspend fun writeSettingWithOp(setting: AppSettingEntity, op: SyncOutboxEntity) {
        upsertSettingRaw(setting)
        deletePendingFor(op.entityType, op.entityId)
        upsertOutboxRaw(op)
    }

    /** 只写本机设置（例如本机提醒开关、提醒标记缓存），不进入同步 outbox */
    @Transaction
    open suspend fun writeSettingLocal(setting: AppSettingEntity) {
        upsertSettingRaw(setting)
    }

    /** 远端变更应用 + 游标推进必须在同一个事务内完成 */
    @Transaction
    open suspend fun applyRemoteBatch(ops: List<SyncOp>, cursor: SyncCursorEntity): RemoteApplyResult {
        val localEntries = allEntries().associateBy { it.id }
        val localSettings = allSettings().associateBy { it.key }
        val result = SyncMerger.apply(ops, localEntries, localSettings)
        if (result.entriesToWrite.isNotEmpty()) upsertEntriesRaw(result.entriesToWrite)
        if (result.settingsToWrite.isNotEmpty()) upsertSettingsRaw(result.settingsToWrite)
        upsertCursor(cursor)
        return result
    }

    /** 备份恢复：整批写入实体与 outbox，单事务完成；旧的未封存操作由导入的新状态覆盖 */
    @Transaction
    open suspend fun writeImportBatch(
        entries: List<WaterEntryEntity>,
        entryOps: List<SyncOutboxEntity>,
        settings: List<AppSettingEntity>,
        settingOps: List<SyncOutboxEntity>,
    ) {
        clearPending()
        if (entries.isNotEmpty()) upsertEntriesRaw(entries)
        if (entryOps.isNotEmpty()) upsertOutboxAll(entryOps)
        if (settings.isNotEmpty()) upsertSettingsRaw(settings)
        if (settingOps.isNotEmpty()) upsertOutboxAll(settingOps)
    }

    /** 旧版单文件导入后补记待同步操作，使用旧数据的 updatedAt 推导 HLC */
    @Transaction
    open suspend fun enqueueLegacyOps(ops: List<SyncOutboxEntity>) {
        ops.forEach { op ->
            deletePendingFor(op.entityType, op.entityId)
            upsertOutboxRaw(op)
        }
    }

    /** 为旧数据补全 HLC（只补空值，不改业务字段） */
    @Transaction
    open suspend fun backfillMissingHlc(deviceId: String, counter: Long = 0L) {
        allEntries().filter { it.hlc.isBlank() }.forEach { entry ->
            updateEntryHlc(entry.id, "${entry.updatedAt}:$counter:$deviceId")
        }
        allSettings().filter { it.hlc.isBlank() }.forEach { setting ->
            updateSettingHlc(setting.key, "${setting.updatedAt}:$counter:$deviceId")
        }
    }
}
