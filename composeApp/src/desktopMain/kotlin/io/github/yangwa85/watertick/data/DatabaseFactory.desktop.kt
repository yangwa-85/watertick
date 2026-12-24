package io.github.yangwa85.watertick.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File

actual fun createAppDatabase(): HeShuiDatabase {
    val dbFile = File(System.getProperty("user.home"), ".heshui/heshui.db")
    dbFile.parentFile?.mkdirs()

    return Room.databaseBuilder<HeShuiDatabase>(
        name = dbFile.absolutePath,
    )
        .setDriver(BundledSQLiteDriver())
        .addMigrations(MIGRATION_1_2)
        .build()
}
