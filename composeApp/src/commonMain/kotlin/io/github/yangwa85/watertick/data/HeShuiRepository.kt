package io.github.yangwa85.watertick.data

import io.github.yangwa85.watertick.ThemePreferences
import io.github.yangwa85.watertick.reminder.ReminderMark
import io.github.yangwa85.watertick.reminder.ReminderMarkCodec
import io.github.yangwa85.watertick.reminder.ReminderSettings
import io.github.yangwa85.watertick.reminder.ReminderSettingsCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.Clock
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

class HeShuiRepository(private val database: HeShuiDatabase) {
    private val waterEntryDao = database.waterEntryDao()
    private val settingsDao = database.settingsDao()

    private val _localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** 本机写入信号：用于防抖触发同步。远端合并直接写 DAO，不会发这个信号，避免同步回环 */
    val localChanges: SharedFlow<Unit> = _localChanges.asSharedFlow()

    private fun signalLocalChange() {
        _localChanges.tryEmit(Unit)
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
    suspend fun addEntry(
        amountMl: Int,
        drinkType: String,
        occurredAt: Long,
        source: String = "本机",
    ): WaterEntryEntity {
        val now = Clock.System.now().toEpochMilliseconds()
        val entry = WaterEntryEntity(
            id = Uuid.random().toString(),
            amountMl = amountMl.coerceIn(1, 2000),
            drinkType = drinkType,
            occurredAt = occurredAt,
            createdAt = now,
            updatedAt = now,
            source = source,
        )
        waterEntryDao.upsert(entry)
        signalLocalChange()
        return entry
    }

    suspend fun updateEntry(
        id: String,
        amountMl: Int,
        drinkType: String,
        occurredAt: Long,
    ): Boolean {
        val existing = waterEntryDao.findById(id) ?: return false
        waterEntryDao.update(
            id = id,
            amountMl = amountMl.coerceIn(1, 2000),
            drinkType = drinkType,
            occurredAt = occurredAt,
            updatedAt = Clock.System.now().toEpochMilliseconds(),
        )
        signalLocalChange()
        return existing.id == id
    }

    suspend fun undoEntry(id: String) {
        waterEntryDao.markDeleted(
            id = id,
            updatedAt = Clock.System.now().toEpochMilliseconds(),
        )
        signalLocalChange()
    }

    suspend fun restoreEntry(id: String) {
        waterEntryDao.restore(
            id = id,
            updatedAt = Clock.System.now().toEpochMilliseconds(),
        )
        signalLocalChange()
    }

    suspend fun setDailyGoal(amountMl: Int) {
        settingsDao.put(
            AppSettingEntity(
                key = DAILY_GOAL_KEY,
                value = amountMl.coerceIn(500, 5000).toString(),
                updatedAt = Clock.System.now().toEpochMilliseconds(),
            ),
        )
        signalLocalChange()
    }

    suspend fun saveReminderSettings(settings: ReminderSettings) {
        settingsDao.put(
            AppSettingEntity(
                key = REMINDER_SETTINGS_KEY,
                value = ReminderSettingsCodec.encode(settings),
                updatedAt = Clock.System.now().toEpochMilliseconds(),
            ),
        )
        signalLocalChange()
    }

    suspend fun saveRecordPreferences(preferences: RecordPreferences) {
        settingsDao.put(
            AppSettingEntity(
                key = RECORD_PREFERENCES_KEY,
                value = RecordPreferencesCodec.encode(preferences),
                updatedAt = Clock.System.now().toEpochMilliseconds(),
            ),
        )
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
        waterEntryDao.getAll() to settingsDao.getAll()

    /** 最近一次提醒标记（含其他设备写入的），用于跨设备提醒去重 */
    suspend fun reminderMark(): ReminderMark? =
        settingsDao.getAll()
            .firstOrNull { it.key == ReminderMarkCodec.SETTING_KEY }
            ?.let { ReminderMarkCodec.decode(it.value) }

    /** 本机弹过提醒后写入标记并触发同步，让其他设备跳过同一轮提醒 */
    suspend fun saveReminderMark(mark: ReminderMark) {
        settingsDao.put(
            AppSettingEntity(
                key = ReminderMarkCodec.SETTING_KEY,
                value = ReminderMarkCodec.encode(mark),
                updatedAt = Clock.System.now().toEpochMilliseconds(),
            ),
        )
        signalLocalChange()
    }

    /** 远端合并结果：appliedCount = 应用条数；overwrittenSettings = 被远端覆盖的本机设置（键 + 覆盖前的值） */
    data class MergeRemoteResult(
        val appliedCount: Int,
        val overwrittenSettings: List<SettingOverwrite>,
    )

    data class SettingOverwrite(
        val key: String,
        val oldValue: String?,
        val newValue: String,
    )

    /**
     * 按 updatedAt 合并云端数据。
     * 时间戳相同时删除优先，避免已删除的记录被另一端的旧副本复活。
     * 设置被远端覆盖时记录“覆盖前的值”，供上层判断是否属于冲突并提示用户。
     */
    suspend fun mergeRemote(
        entries: List<WaterEntryEntity>,
        settings: List<AppSettingEntity>,
    ): MergeRemoteResult {
        var applied = 0
        val overwritten = mutableListOf<SettingOverwrite>()
        if (entries.isNotEmpty()) {
            val local = waterEntryDao.getAll().associateBy { it.id }
            val fresh = entries.filter { remote ->
                val current = local[remote.id]
                current == null ||
                    remote.updatedAt > current.updatedAt ||
                    (remote.updatedAt == current.updatedAt && remote.deleted && !current.deleted)
            }
            if (fresh.isNotEmpty()) {
                waterEntryDao.upsertAll(fresh)
                applied += fresh.size
            }
        }
        if (settings.isNotEmpty()) {
            val local = settingsDao.getAll().associateBy { it.key }
            val fresh = mutableListOf<AppSettingEntity>()
            settings.forEach { remote ->
                val current = local[remote.key]
                if (current != null && remote.updatedAt <= current.updatedAt) return@forEach
                if (current != null && current.value != remote.value) {
                    overwritten += SettingOverwrite(remote.key, current.value, remote.value)
                }
                // 提醒计划整体同步，但“本机是否提醒”和“今天暂停”属于设备状态，必须保留本机的值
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
                        fresh += remote.copy(value = ReminderSettingsCodec.encode(merged))
                        return@forEach
                    }
                }
                fresh += remote
            }
            if (fresh.isNotEmpty()) {
                settingsDao.putAll(fresh)
                applied += fresh.size
            }
        }
        return MergeRemoteResult(applied, overwritten)
    }

    suspend fun createBackupJson(): String =
        BackupCodec.encode(
            entries = waterEntryDao.getAll(),
            settings = settingsDao.getAll(),
            preferences = BackupPreferences(
                themeId = ThemePreferences.readThemeId(),
                accentHex = ThemePreferences.readAccentHex(),
                darkMode = ThemePreferences.readDarkMode(),
                homeStyleId = ThemePreferences.readHomeStyleId(),
                accessoryIds = ThemePreferences.readAccessoryIds()?.toList().orEmpty(),
            ),
        )

    suspend fun importBackupJson(raw: String): Result<Unit> =
        runCatching {
            val payload = BackupCodec.decode(raw)
            waterEntryDao.upsertAll(payload.entries)
            settingsDao.putAll(payload.settings)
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
