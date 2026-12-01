package io.github.yangwa85.watertick.sync

import java.util.prefs.Preferences

actual object SyncPreferences {
    private const val CONFIG_KEY = "config_json"
    private const val DEVICE_KEY = "device_id"
    private const val LAST_SYNC_KEY = "last_sync_at"
    private const val LAST_ERROR_KEY = "last_error"
    private const val HASH_PREFIX = "hash_"
    private const val CONFLICT_KEY = "conflict_notice"

    private val preferences = Preferences.userRoot().node("io/github/yangwa85/watertick/sync")

    actual fun readConfig(): SyncConfig = SyncConfigCodec.decode(preferences.get(CONFIG_KEY, null))

    actual fun writeConfig(config: SyncConfig) {
        preferences.put(CONFIG_KEY, SyncConfigCodec.encode(config))
    }

    actual fun readDeviceId(): String {
        preferences.get(DEVICE_KEY, null)?.takeIf { it.isNotBlank() }?.let { return it }
        val id = newDeviceId()
        preferences.put(DEVICE_KEY, id)
        return id
    }

    actual fun readLastSyncAt(): Long = preferences.getLong(LAST_SYNC_KEY, 0L)

    actual fun writeLastSyncAt(epochMs: Long) {
        preferences.putLong(LAST_SYNC_KEY, epochMs)
    }

    actual fun readLastError(): String? = preferences.get(LAST_ERROR_KEY, null)

    actual fun writeLastError(message: String?) {
        if (message == null) preferences.remove(LAST_ERROR_KEY) else preferences.put(LAST_ERROR_KEY, message)
    }

    actual fun readSyncedHash(key: String): String? = preferences.get(HASH_PREFIX + key, null)

    actual fun writeSyncedHash(key: String, hash: String) {
        preferences.put(HASH_PREFIX + key, hash)
    }

    actual fun readConflictNotice(): String? = preferences.get(CONFLICT_KEY, null)

    actual fun writeConflictNotice(message: String?) {
        if (message == null) preferences.remove(CONFLICT_KEY) else preferences.put(CONFLICT_KEY, message)
    }
}
