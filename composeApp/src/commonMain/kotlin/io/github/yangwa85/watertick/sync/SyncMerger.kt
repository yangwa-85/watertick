package io.github.yangwa85.watertick.sync

import io.github.yangwa85.watertick.data.AppSettingEntity
import io.github.yangwa85.watertick.data.SettingKeys
import io.github.yangwa85.watertick.data.SettingOverwrite
import io.github.yangwa85.watertick.data.WaterEntryEntity
import io.github.yangwa85.watertick.reminder.ReminderMarkCodec
import io.github.yangwa85.watertick.reminder.ReminderSettingsCodec

data class RemoteApplyResult(
    val entriesToWrite: List<WaterEntryEntity>,
    val settingsToWrite: List<AppSettingEntity>,
    val appliedCount: Int,
    val overwrittenSettings: List<SettingOverwrite>,
    val observedHlcs: List<Hlc>,
)

/**
 * 远端操作合并：按 HLC 全序比较，时间戳相同时由设备 ID 决定，保证各端收敛到同一结果。
 * 提醒设置保留本机开关与“今天暂停”；提醒标记只走独立小文件，不进入变更包。
 */
object SyncMerger {
    fun apply(
        ops: List<SyncOp>,
        localEntries: Map<String, WaterEntryEntity>,
        localSettings: Map<String, AppSettingEntity>,
    ): RemoteApplyResult {
        val entries = localEntries.toMutableMap()
        val settings = localSettings.toMutableMap()
        val entryWrites = LinkedHashMap<String, WaterEntryEntity>()
        val settingWrites = LinkedHashMap<String, AppSettingEntity>()
        val overwritten = mutableListOf<SettingOverwrite>()
        val observed = mutableListOf<Hlc>()
        var applied = 0

        ops.forEach { op ->
            val remoteHlc = Hlc.parse(op.hlc) ?: return@forEach
            observed += remoteHlc
            when (op.entityType) {
                SyncEntityTypes.ENTRY -> {
                    val remote = op.entry ?: return@forEach
                    val current = entries[remote.id]
                    val localHlc = current?.let { Hlc.effective(it.hlc, it.updatedAt) }
                    if (current == null || remoteHlc > localHlc!!) {
                        val next = remote.copy(updatedAt = remoteHlc.physicalMs, hlc = op.hlc)
                        entries[remote.id] = next
                        entryWrites[remote.id] = next
                        applied++
                    }
                }

                SyncEntityTypes.SETTING -> {
                    val remote = op.setting ?: return@forEach
                    if (remote.key == ReminderMarkCodec.SETTING_KEY) return@forEach
                    val current = settings[remote.key]
                    val localHlc = current?.let { Hlc.effective(it.hlc, it.updatedAt) }
                    if (current != null && remoteHlc <= localHlc!!) return@forEach
                    if (current != null && current.value != remote.value) {
                        overwritten += SettingOverwrite(remote.key, current.value, remote.value)
                    }
                    var next = remote.copy(updatedAt = remoteHlc.physicalMs, hlc = op.hlc)
                    if (remote.key == SettingKeys.REMINDER_PLAN) {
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
                            next = next.copy(value = ReminderSettingsCodec.encode(merged))
                        }
                    }
                    settings[remote.key] = next
                    settingWrites[remote.key] = next
                    applied++
                }
            }
        }
        return RemoteApplyResult(
            entriesToWrite = entryWrites.values.toList(),
            settingsToWrite = settingWrites.values.toList(),
            appliedCount = applied,
            overwrittenSettings = overwritten,
            observedHlcs = observed,
        )
    }
}
