package io.github.yangwa85.watertick.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "water_entries",
    indices = [Index(value = ["occurredAt"])],
)
data class WaterEntryEntity(
    @PrimaryKey val id: String,
    val amountMl: Int,
    val drinkType: String,
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val source: String,
    val deleted: Boolean = false,
    /** 混合逻辑时钟版本，旧数据为空时按 updatedAt 推导 */
    @ColumnInfo(defaultValue = "''")
    val hlc: String = "",
)

@Serializable
@Entity(tableName = "app_settings")
data class AppSettingEntity(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long,
    /** 混合逻辑时钟版本，旧数据为空时按 updatedAt 推导 */
    @ColumnInfo(defaultValue = "''")
    val hlc: String = "",
)

/** 本地写入的待同步操作；同一实体只保留一条 PENDING，封存后等待上传确认 */
@Entity(
    tableName = "sync_outbox",
    indices = [
        Index(value = ["status"]),
        Index(value = ["entityType", "entityId"]),
    ],
)
data class SyncOutboxEntity(
    @PrimaryKey val opId: String,
    val entityType: String,
    val entityId: String,
    val opType: String,
    val hlc: String,
    val payloadJson: String,
    val createdAtEpochMs: Long,
    val status: String,
    val packId: String? = null,
    val sequence: Long? = null,
)

/** 每台远端设备的同步游标与本机清单缓存；本机 deviceId 那一行记录自己已发布的进度 */
@Entity(tableName = "sync_cursors")
data class SyncCursorEntity(
    @PrimaryKey val deviceId: String,
    val lastAppliedSequence: Long = 0,
    val manifestEtag: String? = null,
    val epoch: String? = null,
    val manifestJson: String? = null,
    val updatedAtEpochMs: Long = 0,
)
