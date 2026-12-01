package io.github.yangwa85.watertick.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [WaterEntryEntity::class, AppSettingEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class HeShuiDatabase : RoomDatabase() {
    abstract fun waterEntryDao(): WaterEntryDao
    abstract fun settingsDao(): SettingsDao
}
