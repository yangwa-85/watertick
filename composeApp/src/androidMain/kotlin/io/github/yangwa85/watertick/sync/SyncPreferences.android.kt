package io.github.yangwa85.watertick.sync

import android.content.Context
import io.github.yangwa85.watertick.AppContextHolder

actual object SyncPreferences {
    private const val PREFS_NAME = "heshui_sync"
    private const val CONFIG_KEY = "config_json"
    private const val DEVICE_KEY = "device_id"
    private const val LAST_SYNC_KEY = "last_sync_at"
    private const val LAST_ERROR_KEY = "last_error"
    private const val HASH_PREFIX = "hash_"
    private const val CONFLICT_KEY = "conflict_notice"

    private val preferences
        get() = AppContextHolder.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    actual fun readConfig(): SyncConfig =
        SyncConfigCodec.decode(preferences.getString(CONFIG_KEY, null))

    actual fun writeConfig(config: SyncConfig) {
        preferences.edit().putString(CONFIG_KEY, SyncConfigCodec.encode(config)).apply()
    }

    actual fun readDeviceId(): String {
        preferences.getString(DEVICE_KEY, null)?.takeIf { it.isNotBlank() }?.let { return it }
        val id = newDeviceId()
        preferences.edit().putString(DEVICE_KEY, id).apply()
        return id
    }

    actual fun readLastSyncAt(): Long = preferences.getLong(LAST_SYNC_KEY, 0L)

    actual fun writeLastSyncAt(epochMs: Long) {
        preferences.edit().putLong(LAST_SYNC_KEY, epochMs).apply()
    }

    actual fun readLastError(): String? = preferences.getString(LAST_ERROR_KEY, null)

    actual fun writeLastError(message: String?) {
        preferences.edit().apply {
            if (message == null) remove(LAST_ERROR_KEY) else putString(LAST_ERROR_KEY, message)
        }.apply()
    }

    actual fun readSyncedHash(key: String): String? =
        preferences.getString(HASH_PREFIX + key, null)

    actual fun writeSyncedHash(key: String, hash: String) {
        preferences.edit().putString(HASH_PREFIX + key, hash).apply()
    }

    actual fun readConflictNotice(): String? = preferences.getString(CONFLICT_KEY, null)

    actual fun writeConflictNotice(message: String?) {
        preferences.edit().apply {
            if (message == null) remove(CONFLICT_KEY) else putString(CONFLICT_KEY, message)
        }.apply()
    }
}
