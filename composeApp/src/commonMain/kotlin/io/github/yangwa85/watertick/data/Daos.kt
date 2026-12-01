package io.github.yangwa85.watertick.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WaterEntryDao {
    @Query("SELECT * FROM water_entries WHERE deleted = 0 ORDER BY occurredAt DESC")
    fun observeActive(): Flow<List<WaterEntryEntity>>

    @Query("SELECT * FROM water_entries WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): WaterEntryEntity?

    @Query("SELECT * FROM water_entries")
    suspend fun getAll(): List<WaterEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WaterEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<WaterEntryEntity>)

    @Query(
        "UPDATE water_entries SET amountMl = :amountMl, drinkType = :drinkType, " +
            "occurredAt = :occurredAt, updatedAt = :updatedAt, deleted = 0 WHERE id = :id",
    )
    suspend fun update(
        id: String,
        amountMl: Int,
        drinkType: String,
        occurredAt: Long,
        updatedAt: Long,
    )

    @Query("UPDATE water_entries SET deleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markDeleted(id: String, updatedAt: Long)

    @Query("UPDATE water_entries SET deleted = 0, updatedAt = :updatedAt WHERE id = :id")
    suspend fun restore(id: String, updatedAt: Long)
}

@Dao
interface SettingsDao {
    @Query("SELECT value FROM app_settings WHERE `key` = :key")
    fun observeValue(key: String): Flow<String?>

    @Query("SELECT * FROM app_settings")
    suspend fun getAll(): List<AppSettingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(setting: AppSettingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAll(settings: List<AppSettingEntity>)
}
