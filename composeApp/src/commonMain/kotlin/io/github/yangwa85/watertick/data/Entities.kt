package io.github.yangwa85.watertick.data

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
)

@Serializable
@Entity(tableName = "app_settings")
data class AppSettingEntity(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long,
)
