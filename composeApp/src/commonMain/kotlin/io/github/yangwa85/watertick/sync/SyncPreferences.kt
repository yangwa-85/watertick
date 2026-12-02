package io.github.yangwa85.watertick.sync

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 同步配置的本地存储。
 * WebDAV 账号密码和同步密码只保存在本机，不上传、不进入同步文件。
 */
expect object SyncPreferences {
    fun readConfig(): SyncConfig

    fun writeConfig(config: SyncConfig)

    /** 首次调用时生成并保存，之后保持不变 */
    fun readDeviceId(): String

    fun readLastSyncAt(): Long

    fun writeLastSyncAt(epochMs: Long)

    fun readLastError(): String?

    fun writeLastError(message: String?)

    /** 上次成功同步时某设置项的内容指纹（设备本地，用于识别冲突） */
    fun readSyncedHash(key: String): String?

    fun writeSyncedHash(key: String, hash: String)

    /** 最近一次同步冲突提示，保留到下一次无冲突的同步 */
    fun readConflictNotice(): String?

    fun writeConflictNotice(message: String?)

    /** 已同步过的设备列表，仅本机缓存，用于展示设备数量和平台 */
    fun readDevices(): List<SyncDevice>

    fun writeDevices(devices: List<SyncDevice>)

    /** 服务器时间 - 本机时间，正数表示本机偏慢 */
    fun readClockOffsetMs(): Long?

    fun writeClockOffsetMs(offsetMs: Long?)

    /** 跨设备提醒的主设备策略：auto / desktop / android */
    fun readReminderPriority(): String

    fun writeReminderPriority(value: String)
}

@OptIn(ExperimentalUuidApi::class)
internal fun newDeviceId(): String = Uuid.random().toString()
