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

    /** 通用同步元数据（HLC、本机清单缓存、目录标记、迁移标记等），null 表示删除 */
    fun readMeta(key: String): String?

    fun writeMeta(key: String, value: String?)
}

@OptIn(ExperimentalUuidApi::class)
internal fun newDeviceId(): String = Uuid.random().toString()

/** 同步协议元数据键 */
internal object SyncMetaKeys {
    const val LAST_HLC = "last_hlc"
    const val DIRS_ENSURED = "dirs_ensured"
    const val OWN_MANIFEST_JSON = "own_manifest_json"
    const val OWN_MANIFEST_ETAG = "own_manifest_etag"
    const val OWN_EPOCH = "own_epoch"
    const val LEGACY_IMPORTED_ETAG = "legacy_imported_etag"
    const val LEGACY_MARKER_DONE = "legacy_marker_done"
}

internal fun SyncPreferences.readLastHlc(): String? = readMeta(SyncMetaKeys.LAST_HLC)

internal fun SyncPreferences.writeLastHlc(value: String) {
    writeMeta(SyncMetaKeys.LAST_HLC, value)
}
