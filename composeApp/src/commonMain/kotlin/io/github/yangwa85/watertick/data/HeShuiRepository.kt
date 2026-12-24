package io.github.yangwa85.watertick.data

import io.github.yangwa85.watertick.ThemePreferences
import io.github.yangwa85.watertick.reminder.ReminderMark
import io.github.yangwa85.watertick.reminder.ReminderMarkCodec
import io.github.yangwa85.watertick.reminder.ReminderSettings
import io.github.yangwa85.watertick.reminder.ReminderSettingsCodec
import io.github.yangwa85.watertick.sync.Hlc
import io.github.yangwa85.watertick.sync.HlcClock
import io.github.yangwa85.watertick.sync.RemoteApplyResult
import io.github.yangwa85.watertick.sync.SyncEntityTypes
import io.github.yangwa85.watertick.sync.SyncJson
import io.github.yangwa85.watertick.sync.SyncMetaKeys
import io.github.yangwa85.watertick.sync.SyncOp
import io.github.yangwa85.watertick.sync.SyncOpTypes
import io.github.yangwa85.watertick.sync.SyncOutboxStatus
import io.github.yangwa85.watertick.sync.SyncPayload
import io.github.yangwa85.watertick.sync.SyncPreferences
import io.github.yangwa85.watertick.sync.normalizeReminderValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.serialization.encodeToString
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

const val DEFAULT_DAILY_GOAL_ML = 2000

/** 同步设置里各键名，供同步层与仓库共用 */
object SettingKeys {
    const val DAILY_GOAL = "daily_goal_ml"
    const val REMINDER_PLAN = "reminder_settings_json"
    const val RECORD_PREFERENCES = "record_preferences_json"
}

private const val DAILY_GOAL_KEY = SettingKeys.DAILY_GOAL
private const val REMINDER_SETTINGS_KEY = SettingKeys.REMINDER_PLAN
private const val RECORD_PREFERENCES_KEY = SettingKeys.RECORD_PREFERENCES

/** 远端覆盖本机设置时记录被覆盖前的值，供冲突提示判断 */
data class SettingOverwrite(
    val key: String,
    val oldValue: String?,
    val newValue: String,
)

class HeShuiRepository(private val database: HeShuiDatabase) {
    private val waterEntryDao = database.waterEntryDao()
    private val settingsDao = database.settingsDao()
    private val syncDao = database.syncDao()

    private val _localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** 本机写入信号：用于防抖触发同步。远端合并直接写 DAO，不会发这个信号，避免同步回环 */
    val localChanges: SharedFlow<Unit> = _localChanges.asSharedFlow()

    private fun signalLocalChange() {
        _localChanges.tryEmit(Unit)
    }

    private fun hlcClock(): HlcClock {
        val deviceId = SyncPreferences.readDeviceId()
        return HlcClock(deviceId) { Clock.System.now().toEpochMilliseconds() }
    }

    val entries: Flow<List<WaterEntryEntity>> = waterEntryDao.observeActive()

    val dailyGoal: Flow<Int> = settingsDao.observeValue(DAILY_GOAL_KEY)
        .map { stored ->
            stored?.toIntOrNull()?.coerceIn(500, 6000) ?: DEFAULT_DAILY_GOAL_ML
        }

    val reminderSettings: Flow<ReminderSettings> = settingsDao.observeValue(REMINDER_SETTINGS_KEY)
        .map { stored -> ReminderSettingsCodec.decode(stored) ?: ReminderSettings() }

    val recordPreferences: Flow<RecordPreferences> =
        settingsDao.observeValue(RECORD_PREFERENCES_KEY)
            .map { stored -> RecordPreferencesCodec.decode(stored) }

    @OptIn(ExperimentalUuidApi::class)
    private fun newOpId(): String = Uuid.random().toString()

    private fun entryOp(entry: WaterEntryEntity, opId: String = newOpId()): SyncOutboxEntity =
        SyncOutboxEntity(
            opId = opId,
            entityType = SyncEntityTypes.ENTRY,
            entityId = entry.id,
            opType = if (entry.deleted) SyncOpTypes.DELETE else SyncOpTypes.UPSERT,
            hlc = entry.hlc,
            payloadJson = SyncJson.encodeToString(WaterEntryEntity.serializer(), entry),
            createdAtEpochMs = Clock.System.now().toEpochMilliseconds(),
            status = SyncOutboxStatus.PENDING,
        )

    private fun settingOp(setting: AppSettingEntity): SyncOutboxEntity = SyncOutboxEntity(
        opId = newOpId(),
        entityType = SyncEntityTypes.SETTING,
        entityId = setting.key,
        opType = SyncOpTypes.UPSERT,
        hlc = setting.hlc,
        payloadJson = SyncJson.encodeToString(AppSettingEntity.serializer(), setting),
        createdAtEpochMs = Clock.System.now().toEpochMilliseconds(),
        status = SyncOutboxStatus.PENDING,
    )

    @OptIn(ExperimentalUuidApi::class)
    suspend fun addEntry(
        amountMl: Int,
        drinkType: String,
        occurredAt: Long,
        source: String = "本机",
    ): WaterEntryEntity {
        val hlc = hlcClock().next()
        val now = hlc.physicalMs
        val entry = WaterEntryEntity(
            id = Uuid.random().toString(),
            amountMl = amountMl.coerceIn(1, 2000),
            drinkType = drinkType,
            occurredAt = occurredAt,
            createdAt = now,
            updatedAt = now,
            source = source,
            hlc = hlc.encode(),
        )
        syncDao.writeEntryWithOp(entry, entryOp(entry))
        signalLocalChange()
        return entry
    }

    suspend fun updateEntry(
        id: String,
        amountMl: Int,
        drinkType: String,
        occurredAt: Long,
    ): Boolean {
        val existing = syncDao.findEntry(id) ?: return false
        val hlc = hlcClock().next()
        val updated = existing.copy(
            amountMl = amountMl.coerceIn(1, 2000),
            drinkType = drinkType,
            occurredAt = occurredAt,
            updatedAt = hlc.physicalMs,
            deleted = false,
            hlc = hlc.encode(),
        )
        syncDao.writeEntryWithOp(updated, entryOp(updated))
        signalLocalChange()
        return existing.id == id
    }

    suspend fun undoEntry(id: String) {
        val existing = syncDao.findEntry(id) ?: return
        val hlc = hlcClock().next()
        val deleted = existing.copy(
            deleted = true,
            updatedAt = hlc.physicalMs,
            hlc = hlc.encode(),
        )
        syncDao.writeEntryWithOp(deleted, entryOp(deleted))
        signalLocalChange()
    }

    suspend fun restoreEntry(id: String) {
        val existing = syncDao.findEntry(id) ?: return
        val hlc = hlcClock().next()
        val restored = existing.copy(
            deleted = false,
            updatedAt = hlc.physicalMs,
            hlc = hlc.encode(),
        )
        syncDao.writeEntryWithOp(restored, entryOp(restored))
        signalLocalChange()
    }

    suspend fun setDailyGoal(amountMl: Int) {
        val value = amountMl.coerceIn(500, 5000).toString()
        val existing = syncDao.findSetting(DAILY_GOAL_KEY)
        if (existing?.value == value) return
        val hlc = hlcClock().next()
        val setting = AppSettingEntity(
            key = DAILY_GOAL_KEY,
            value = value,
            updatedAt = hlc.physicalMs,
            hlc = hlc.encode(),
        )
        syncDao.writeSettingWithOp(setting, settingOp(setting))
        signalLocalChange()
    }

    suspend fun saveReminderSettings(settings: ReminderSettings) {
        val newValue = ReminderSettingsCodec.encode(settings)
        val existing = syncDao.findSetting(REMINDER_SETTINGS_KEY)
        val newCloud = normalizeReminderValue(newValue) ?: newValue
        val oldCloud = existing?.let { normalizeReminderValue(it.value) ?: it.value }
        if (existing != null && newCloud == oldCloud) {
            // 只改了本机开关/今日暂停，不产生云端变更，也不推进 HLC
            syncDao.writeSettingLocal(existing.copy(value = newValue))
            return
        }
        val hlc = hlcClock().next()
        val localRow = AppSettingEntity(
            key = REMINDER_SETTINGS_KEY,
            value = newValue,
            updatedAt = hlc.physicalMs,
            hlc = hlc.encode(),
        )
        val cloudRow = localRow.copy(value = newCloud)
        syncDao.writeSettingWithOp(localRow, settingOp(cloudRow))
        signalLocalChange()
    }

    suspend fun saveRecordPreferences(preferences: RecordPreferences) {
        val value = RecordPreferencesCodec.encode(preferences)
        val existing = syncDao.findSetting(RECORD_PREFERENCES_KEY)
        if (existing?.value == value) return
        val hlc = hlcClock().next()
        val setting = AppSettingEntity(
            key = RECORD_PREFERENCES_KEY,
            value = value,
            updatedAt = hlc.physicalMs,
            hlc = hlc.encode(),
        )
        syncDao.writeSettingWithOp(setting, settingOp(setting))
        signalLocalChange()
    }

    suspend fun rememberRecordChoice(drinkName: String, amountMl: Int) {
        val current = recordPreferences.first()
        saveRecordPreferences(
            current.copy(
                lastDrinkName = drinkName,
                lastAmountMl = amountMl.coerceIn(50, 2000),
            ),
        )
    }

    /** 同步用：本机全量快照 */
    suspend fun syncSnapshot(): Pair<List<WaterEntryEntity>, List<AppSettingEntity>> =
        syncDao.allEntries() to syncDao.allSettings()

    /** 最近一次提醒标记（含其他设备写入的），用于跨设备提醒去重 */
    suspend fun reminderMark(): ReminderMark? =
        syncDao.findSetting(ReminderMarkCodec.SETTING_KEY)
            ?.let { ReminderMarkCodec.decode(it.value) }

    /** 本机弹过提醒后写入本地标记；云端标记走独立小文件，不触发全量同步 */
    suspend fun saveReminderMark(mark: ReminderMark) {
        syncDao.writeSettingLocal(
            AppSettingEntity(
                key = ReminderMarkCodec.SETTING_KEY,
                value = ReminderMarkCodec.encode(mark),
                updatedAt = Clock.System.now().toEpochMilliseconds(),
                hlc = "",
            ),
        )
    }

    // ---- 同步引擎使用的本地数据接口 ----

    suspend fun pendingOps(): List<SyncOutboxEntity> = syncDao.pendingOps()

    suspend fun sealedOps(): List<SyncOutboxEntity> = syncDao.sealedOps()

    suspend fun sealOps(opIds: List<String>, packId: String, sequence: Long) {
        syncDao.sealOps(opIds, packId, sequence)
    }

    suspend fun markPackUploaded(packId: String) {
        syncDao.markPackUploaded(packId)
    }

    suspend fun clearUploadedOps() {
        syncDao.clearUploaded()
    }

    suspend fun resetSealedToPending() {
        syncDao.resetSealedToPending()
    }

    suspend fun cursor(deviceId: String): SyncCursorEntity? = syncDao.cursor(deviceId)

    suspend fun upsertCursor(cursor: SyncCursorEntity) {
        syncDao.upsertCursor(cursor)
    }

    suspend fun allCursors(): List<SyncCursorEntity> = syncDao.allCursors()

    suspend fun clearCursors() {
        syncDao.clearCursors()
    }

    suspend fun applyRemoteBatch(ops: List<SyncOp>, cursor: SyncCursorEntity): RemoteApplyResult =
        syncDao.applyRemoteBatch(ops, cursor)

    suspend fun backfillMissingHlc(deviceId: String) {
        syncDao.backfillMissingHlc(deviceId)
    }

    /** 当前本地全量状态打包为快照/基线操作；不含提醒标记，提醒计划按云端规范化值输出 */
    suspend fun buildSnapshotOps(deviceId: String): List<SyncOp> {
        val now = Clock.System.now().toEpochMilliseconds()
        val entries = syncDao.allEntries().map { entry ->
            val hlc = entry.hlc.ifBlank { Hlc(entry.updatedAt, 0L, deviceId).encode() }
            val normalized = entry.copy(hlc = hlc)
            SyncOp(
                opId = "entry:${entry.id}",
                entityType = SyncEntityTypes.ENTRY,
                entityId = entry.id,
                opType = if (entry.deleted) SyncOpTypes.DELETE else SyncOpTypes.UPSERT,
                hlc = hlc,
                entry = normalized,
            )
        }
        val settings = syncDao.allSettings()
            .filter { it.key != ReminderMarkCodec.SETTING_KEY }
            .map { setting ->
                val hlc = setting.hlc.ifBlank { Hlc(setting.updatedAt, 0L, deviceId).encode() }
                val value = if (setting.key == REMINDER_SETTINGS_KEY) {
                    normalizeReminderValue(setting.value) ?: setting.value
                } else {
                    setting.value
                }
                val normalized = setting.copy(value = value, hlc = hlc)
                SyncOp(
                    opId = "setting:${setting.key}",
                    entityType = SyncEntityTypes.SETTING,
                    entityId = setting.key,
                    opType = SyncOpTypes.UPSERT,
                    hlc = hlc,
                    setting = normalized,
                )
            }
        if (entries.isEmpty() && settings.isEmpty()) return emptyList()
        return entries + settings
    }

    /**
     * 旧版单文件数据导入：按旧规则（updatedAt 最后写入优先、删除优先）合并进本地，
     * 并为合并进来的行登记 outbox 操作，让其他已升级设备也能看到。
     */
    suspend fun importLegacyPayload(payload: SyncPayload) {
        val now = Clock.System.now().toEpochMilliseconds()
        payload.entries.forEach { remote ->
            val current = syncDao.findEntry(remote.id)
            val shouldApply = current == null ||
                remote.updatedAt > current.updatedAt ||
                (remote.updatedAt == current.updatedAt && remote.deleted && !current.deleted)
            if (!shouldApply) return@forEach
            val hlc = Hlc(remote.updatedAt, 0L, "").encode()
            val applied = remote.copy(hlc = hlc)
            syncDao.writeEntryWithOp(applied, entryOp(applied))
        }
        payload.settings
            .filter { it.key != ReminderMarkCodec.SETTING_KEY }
            .forEach { remote ->
                val current = syncDao.findSetting(remote.key)
                if (current != null && remote.updatedAt <= current.updatedAt) return@forEach
                val hlc = Hlc(remote.updatedAt, 0L, "").encode()
                var localValue = remote.value
                var cloudValue = remote.value
                if (remote.key == REMINDER_SETTINGS_KEY) {
                    val remoteSettings = ReminderSettingsCodec.decode(remote.value)
                    if (remoteSettings != null) {
                        val localSettings = current?.let { ReminderSettingsCodec.decode(it.value) }
                        val merged = if (localSettings != null) {
                            remoteSettings.copy(
                                localEnabled = localSettings.localEnabled,
                                pausedOnEpochDay = localSettings.pausedOnEpochDay,
                            )
                        } else {
                            remoteSettings.copy(localEnabled = true, pausedOnEpochDay = null)
                        }
                        localValue = ReminderSettingsCodec.encode(merged)
                        cloudValue = normalizeReminderValue(localValue) ?: localValue
                    }
                }
                val localRow = AppSettingEntity(remote.key, localValue, remote.updatedAt, hlc)
                val cloudRow = AppSettingEntity(remote.key, cloudValue, remote.updatedAt, hlc)
                syncDao.writeSettingWithOp(localRow, settingOp(cloudRow))
            }
    }

    /** 更换云端目标后重置同步状态：保留本地数据与待同步操作 */
    suspend fun resetSyncState() {
        syncDao.clearCursors()
        syncDao.resetSealedToPending()
        SyncPreferences.writeDevices(emptyList())
        SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_JSON, null)
        SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_ETAG, null)
        SyncPreferences.writeMeta(SyncMetaKeys.OWN_EPOCH, null)
        SyncPreferences.writeMeta(SyncMetaKeys.DIRS_ENSURED, null)
        SyncPreferences.writeMeta(SyncMetaKeys.LEGACY_IMPORTED_ETAG, null)
        SyncPreferences.writeMeta(SyncMetaKeys.LEGACY_MARKER_DONE, null)
    }

    suspend fun createBackupJson(): String = withContext(Dispatchers.Default) {
        val entries = waterEntryDao.getAll()
        val settings = settingsDao.getAll()
        BackupCodec.encode(
            entries = entries,
            settings = settings,
            preferences = BackupPreferences(
                themeId = ThemePreferences.readThemeId(),
                accentHex = ThemePreferences.readAccentHex(),
                darkMode = ThemePreferences.readDarkMode(),
                homeStyleId = ThemePreferences.readHomeStyleId(),
                accessoryIds = ThemePreferences.readAccessoryIds()?.toList().orEmpty(),
            ),
        )
    }

    /** 批量分配 HLC，只写一次偏好设置，避免上万条记录逐条写盘 */
    private fun nextHlcBatch(count: Int, now: Long): List<Hlc> {
        if (count <= 0) return emptyList()
        val deviceId = SyncPreferences.readDeviceId()
        val last = Hlc.parse(SyncPreferences.readMeta(SyncMetaKeys.LAST_HLC))
        val physical = maxOf(now, last?.physicalMs ?: Long.MIN_VALUE)
        var counter = if (last != null && physical == last.physicalMs) last.counter else -1L
        val result = ArrayList<Hlc>(count)
        repeat(count) {
            counter += 1
            result += Hlc(physical, counter, deviceId)
        }
        SyncPreferences.writeMeta(SyncMetaKeys.LAST_HLC, result.last().encode())
        return result
    }

    suspend fun importBackupJson(raw: String): Result<Unit> =
        runCatching {
            // JSON 解压与解析放到后台线程，避免大数据量卡住界面
            val payload = withContext(Dispatchers.Default) { BackupCodec.decode(raw) }
            val now = Clock.System.now().toEpochMilliseconds()
            val rawSettings = payload.settings.filter { it.key != ReminderMarkCodec.SETTING_KEY }
            val hlcs = nextHlcBatch(payload.entries.size + rawSettings.size, now)

            val entries = ArrayList<WaterEntryEntity>(payload.entries.size)
            val entryOps = ArrayList<SyncOutboxEntity>(payload.entries.size)
            payload.entries.forEachIndexed { index, rawEntry ->
                val hlc = hlcs[index]
                val entry = rawEntry.copy(
                    updatedAt = hlc.physicalMs,
                    hlc = hlc.encode(),
                )
                entries += entry
                entryOps += entryOp(entry)
            }

            val settings = ArrayList<AppSettingEntity>(rawSettings.size)
            val settingOps = ArrayList<SyncOutboxEntity>(rawSettings.size)
            rawSettings.forEachIndexed { offset, rawSetting ->
                val hlc = hlcs[payload.entries.size + offset]
                val localValue = rawSetting.value
                val cloudValue = if (rawSetting.key == REMINDER_SETTINGS_KEY) {
                    normalizeReminderValue(localValue) ?: localValue
                } else {
                    localValue
                }
                val localRow = AppSettingEntity(rawSetting.key, localValue, hlc.physicalMs, hlc.encode())
                val cloudRow = AppSettingEntity(rawSetting.key, cloudValue, hlc.physicalMs, hlc.encode())
                settings += localRow
                settingOps += settingOp(cloudRow)
            }

            // 整批写入放在一个事务里，上万条记录也能很快完成
            syncDao.writeImportBatch(entries, entryOps, settings, settingOps)

            // 主题、配饰等偏好一并恢复（下次启动界面生效）
            payload.preferences?.let { prefs ->
                prefs.themeId?.let(ThemePreferences::writeThemeId)
                prefs.darkMode?.let(ThemePreferences::writeDarkMode)
                prefs.homeStyleId?.let(ThemePreferences::writeHomeStyleId)
                ThemePreferences.writeAccentHex(prefs.accentHex)
                if (prefs.accessoryIds.isNotEmpty()) {
                    ThemePreferences.writeAccessoryIds(prefs.accessoryIds.toSet())
                }
            }
            signalLocalChange()
        }
}

object AppContainer {
    private val database by lazy { createAppDatabase() }
    val repository by lazy { HeShuiRepository(database) }
}
