package io.github.yangwa85.watertick.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.yangwa85.watertick.AppContextHolder

actual fun createAppDatabase(): HeShuiDatabase {
    val context = AppContextHolder.context
    val dbFile = context.getDatabasePath("heshui.db")
    dbFile.parentFile?.mkdirs()

    return Room.databaseBuilder<HeShuiDatabase>(
        context = context,
        name = dbFile.absolutePath,
    )
        .setDriver(BundledSQLiteDriver())
        .addMigrations(MIGRATION_1_2)
        .build()
}
