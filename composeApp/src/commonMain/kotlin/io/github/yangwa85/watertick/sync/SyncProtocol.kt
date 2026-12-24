package io.github.yangwa85.watertick.sync

import io.github.yangwa85.watertick.data.AppSettingEntity
import io.github.yangwa85.watertick.data.WaterEntryEntity
import kotlinx.serialization.Serializable

internal object SyncLayout {
    const val SYNC_DIR = "sync"
    const val VERSION_DIR = "v1"
    const val DEVICES_DIR = "devices"
    const val CHANGES_DIR = "changes"
    const val SNAPSHOTS_DIR = "snapshots"
    const val MANIFEST_NAME = "manifest.json"
    const val REMINDER_MARK_PATH = "sync/v1/reminder-mark.bin"

    fun devicesRoot(): String = "$SYNC_DIR/$VERSION_DIR/$DEVICES_DIR"

    fun deviceDir(deviceId: String): String = "${devicesRoot()}/$deviceId"

    fun manifestPath(deviceId: String): String = "${deviceDir(deviceId)}/$MANIFEST_NAME"

    fun changesDir(deviceId: String): String = "${deviceDir(deviceId)}/$CHANGES_DIR"

    fun snapshotsDir(deviceId: String): String = "${deviceDir(deviceId)}/$SNAPSHOTS_DIR"

    fun packFileName(sequence: Long, packId: String): String =
        "${sequence.toString().padStart(20, '0')}-$packId.pack"

    fun snapshotFileName(sequence: Long, snapshotId: String): String =
        "s-${sequence.toString().padStart(20, '0')}-$snapshotId.snap"

    fun packPath(deviceId: String, fileName: String): String = "${changesDir(deviceId)}/$fileName"

    fun snapshotPath(deviceId: String, fileName: String): String = "${snapshotsDir(deviceId)}/$fileName"

    fun legacyFilePath(): String = SyncConfig.FILE_NAME
}

internal object SyncEntityTypes {
    const val ENTRY = "entry"
    const val SETTING = "setting"
}

internal object SyncOpTypes {
    const val UPSERT = "upsert"
    const val DELETE = "delete"
}

internal object SyncOutboxStatus {
    const val PENDING = "PENDING"
    const val SEALED = "SEALED"
    const val UPLOADED = "UPLOADED"
}

@Serializable
data class SyncOp(
    val opId: String,
    val entityType: String,
    val entityId: String,
    val opType: String,
    val hlc: String,
    val entry: WaterEntryEntity? = null,
    val setting: AppSettingEntity? = null,
)

/** 变更包与快照共用同一结构；快照是一组“当前最新状态”操作 */
@Serializable
data class ChangePack(
    val formatVersion: Int = 1,
    val packId: String,
    val deviceId: String,
    val sequence: Long,
    val createdAtEpochMs: Long,
    val ops: List<SyncOp>,
)

@Serializable
data class ManifestPack(
    val sequence: Long,
    val packId: String,
    val fileName: String,
    val cipherSha256: String,
    val createdAtEpochMs: Long,
)

@Serializable
data class ManifestSnapshot(
    val sequence: Long,
    val snapshotId: String,
    val fileName: String,
    val cipherSha256: String,
    val createdAtEpochMs: Long,
)

@Serializable
data class DeviceManifest(
    val formatVersion: Int = 1,
    val device: SyncDevice,
    val epoch: String,
    val latestSequence: Long,
    val snapshot: ManifestSnapshot? = null,
    val packs: List<ManifestPack> = emptyList(),
    val updatedAtEpochMs: Long,
)

/**
 * 写入旧版单文件位置，让尚未升级的客户端能解密但无法解析成旧业务数据，
 * 从而提示“请确认各设备版本一致”。字段不能有默认值，否则会被 ignoreUnknownKeys
 * 误识别为旧版 SyncPayload。
 */
@Serializable
data class LegacyUpgradeMarker(
    val upgradeRequired: Boolean,
    val protocolVersion: Int,
)
