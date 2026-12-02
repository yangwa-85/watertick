package io.github.yangwa85.watertick.sync

import io.github.yangwa85.watertick.data.AppSettingEntity
import io.github.yangwa85.watertick.data.HeShuiRepository
import io.github.yangwa85.watertick.data.HeShuiRepository.SettingOverwrite
import io.github.yangwa85.watertick.data.SettingKeys
import io.github.yangwa85.watertick.reminder.ReminderMark
import io.github.yangwa85.watertick.reminder.ReminderMarkCodec
import kotlinx.datetime.Clock

class SyncEngine(
    private val repository: HeShuiRepository,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    suspend fun sync(config: SyncConfig): SyncOutcome {
        config.missingField?.let { return SyncOutcome.Failure("请先填写$it") }
        val store = WebDavSyncStore(config)
        val key = SyncCrypto.deriveKey(config.passphrase)

        repeat(MAX_ATTEMPTS) {
            val remoteFetch = store.fetch()
            val serverDateEpochMs = when (remoteFetch) {
                is WebDavSyncStore.Fetch.Ok -> remoteFetch.serverDateEpochMs
                is WebDavSyncStore.Fetch.Missing -> remoteFetch.serverDateEpochMs
                is WebDavSyncStore.Fetch.Failure -> return SyncOutcome.Failure(remoteFetch.message)
            }
            // 用服务器 Date 头估算本机时钟偏差，正数表示本机偏慢
            serverDateEpochMs?.let { SyncPreferences.writeClockOffsetMs(it - now()) }
            val remote = remoteFetch as? WebDavSyncStore.Fetch.Ok

            val remotePayload = remote?.let { file ->
                val plain = SyncCrypto.decrypt(key, file.bytes)
                    ?: return SyncOutcome.Failure("同步密码不正确，或云端文件已损坏")
                runCatching {
                    SyncJson.decodeFromString(SyncPayload.serializer(), plain.decodeToString())
                }.getOrElse {
                    return SyncOutcome.Failure("云端数据格式无法识别，请确认各设备版本一致")
                }
            }

            val mergeResult = repository.mergeRemote(
                entries = remotePayload?.entries.orEmpty(),
                settings = remotePayload?.settings.orEmpty(),
            )
            val conflicts = detectConflicts(mergeResult.overwrittenSettings)

            val (entries, settings) = repository.syncSnapshot()
            val myDevice = SyncDevice(
                deviceId = SyncPreferences.readDeviceId(),
                platform = syncPlatformName(),
                lastSeenAtEpochMs = now(),
            )
            val devices = mergeDevices(
                SyncPreferences.readDevices(),
                remotePayload?.devices.orEmpty(),
                listOf(myDevice),
            )
            SyncPreferences.writeDevices(devices)
            val payload = SyncPayload(
                deviceId = myDevice.deviceId,
                producedAtEpochMs = now(),
                entries = entries,
                // 设备本地状态（本机开关、今天暂停）不上传，云端保持规范化计划
                settings = normalizeForCloud(settings),
                devices = devices,
            )

            val remoteMine = remotePayload?.devices
                ?.firstOrNull { it.deviceId == myDevice.deviceId }
            // 设备列表变化，或本机心跳超过 30 分钟，也要上传一次，其他设备才能看到最新在线状态
            val devicesDirty = remotePayload == null ||
                remotePayload.devices.map { it.deviceId }.toSet() != devices.map { it.deviceId }.toSet() ||
                remoteMine == null ||
                now() - remoteMine.lastSeenAtEpochMs >= DEVICE_HEARTBEAT_MS

            if (remotePayload != null && payload.sameContentAs(remotePayload) && !devicesDirty) {
                updateSyncedHashes(payload.settings)
                return SyncOutcome.Success(
                    uploaded = false,
                    applied = mergeResult.appliedCount,
                    conflicts = conflicts,
                )
            }

            val encrypted = SyncCrypto.encrypt(
                key = key,
                plain = SyncJson.encodeToString(SyncPayload.serializer(), payload).encodeToByteArray(),
            )

            when (val upload = store.upload(encrypted, remote?.etag)) {
                WebDavSyncStore.Upload.Ok -> {
                    updateSyncedHashes(payload.settings)
                    return SyncOutcome.Success(
                        uploaded = true,
                        applied = mergeResult.appliedCount,
                        conflicts = conflicts,
                    )
                }

                WebDavSyncStore.Upload.Conflict -> Unit
                is WebDavSyncStore.Upload.Failure -> return SyncOutcome.Failure(upload.message)
            }
        }

        return SyncOutcome.Failure("云端文件正被其他设备修改，请稍后重试")
    }

    /**
     * 提醒触发时的去重查询：只取云端最新的提醒标记。
     * 任何失败都返回 null，由调用方回退为正常提醒，保证离线时功能不受影响。
     */
    suspend fun fetchRemoteMark(config: SyncConfig): ReminderMark? {
        if (!config.isConfigured) return null
        val store = WebDavSyncStore(config)
        val key = SyncCrypto.deriveKey(config.passphrase)
        return runCatching {
            val remote = when (val fetched = store.fetchQuick()) {
                is WebDavSyncStore.Fetch.Ok -> fetched
                else -> return null
            }
            val plain = SyncCrypto.decrypt(key, remote.bytes) ?: return null
            val payload = SyncJson.decodeFromString(SyncPayload.serializer(), plain.decodeToString())
            payload.settings
                .firstOrNull { it.key == ReminderMarkCodec.SETTING_KEY }
                ?.let { ReminderMarkCodec.decode(it.value) }
        }.getOrNull()
    }

    /**
     * 只有“上次同步后本机又改过、这次被远端覆盖”的设置才算冲突；
     * 单纯的云端更新（本机没改过）不提示。
     */
    private fun detectConflicts(overwritten: List<SettingOverwrite>): List<String> =
        overwritten.mapNotNull { overwrite ->
            val syncedHash = SyncPreferences.readSyncedHash(overwrite.key) ?: return@mapNotNull null
            val oldValue = if (overwrite.key == SettingKeys.REMINDER_PLAN) {
                normalizeReminderValue(overwrite.oldValue.orEmpty()) ?: return@mapNotNull null
            } else {
                overwrite.oldValue.orEmpty()
            }
            if (SyncCrypto.sha256Hex(oldValue) != syncedHash) {
                friendlySettingName(overwrite.key)
            } else {
                null
            }
        }

    /** 同步完成后记录各设置项的指纹，作为下次冲突判断的基准 */
    private fun updateSyncedHashes(normalizedSettings: List<AppSettingEntity>) {
        normalizedSettings.forEach { row ->
            if (row.key == SettingKeys.DAILY_GOAL || row.key == SettingKeys.REMINDER_PLAN) {
                SyncPreferences.writeSyncedHash(row.key, SyncCrypto.sha256Hex(row.value))
            }
        }
    }

    private fun friendlySettingName(key: String): String = when (key) {
        SettingKeys.REMINDER_PLAN -> "提醒计划"
        SettingKeys.DAILY_GOAL -> "每日目标"
        else -> "设置"
    }

    /** 合并设备列表：同一设备取最近在线时间，90 天未出现的自动淘汰 */
    private fun mergeDevices(vararg groups: List<SyncDevice>): List<SyncDevice> {
        val cutoff = now() - 90L * 24 * 60 * 60 * 1000
        return groups.asSequence()
            .flatten()
            .filter { it.deviceId.isNotBlank() && it.lastSeenAtEpochMs >= cutoff }
            .groupBy { it.deviceId }
            .map { (_, list) -> list.maxBy { it.lastSeenAtEpochMs } }
            .sortedByDescending { it.lastSeenAtEpochMs }
            .take(MAX_DEVICES)
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val MAX_DEVICES = 20
        const val DEVICE_HEARTBEAT_MS = 30L * 60 * 1000
    }
}
