package io.github.yangwa85.watertick.sync

import java.util.prefs.Preferences
import kotlinx.serialization.builtins.ListSerializer

actual object SyncPreferences {
    private const val CONFIG_KEY = "config_json"
    private const val DEVICE_KEY = "device_id"
    private const val LAST_SYNC_KEY = "last_sync_at"
    private const val LAST_ERROR_KEY = "last_error"
    private const val HASH_PREFIX = "hash_"
    private const val CONFLICT_KEY = "conflict_notice"
    private const val DEVICES_KEY = "devices_json"
    private const val CLOCK_OFFSET_KEY = "clock_offset_ms"
    private const val REMINDER_PRIORITY_KEY = "reminder_priority"

    private val preferences = Preferences.userRoot().node(
        System.getProperty("watertick.sync.prefs.node") ?: "io/github/yangwa85/watertick/sync",
    )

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

    actual fun readDevices(): List<SyncDevice> = runCatching {
        val raw = preferences.get(DEVICES_KEY, null) ?: return emptyList()
        SyncJson.decodeFromString(ListSerializer(SyncDevice.serializer()), raw)
    }.getOrNull().orEmpty()

    actual fun writeDevices(devices: List<SyncDevice>) {
        preferences.put(
            DEVICES_KEY,
            SyncJson.encodeToString(ListSerializer(SyncDevice.serializer()), devices),
        )
    }

    actual fun readClockOffsetMs(): Long? =
        if (preferences.get(CLOCK_OFFSET_KEY, null) != null) {
            preferences.getLong(CLOCK_OFFSET_KEY, 0L)
        } else {
            null
        }

    actual fun writeClockOffsetMs(offsetMs: Long?) {
        if (offsetMs == null) preferences.remove(CLOCK_OFFSET_KEY) else preferences.putLong(CLOCK_OFFSET_KEY, offsetMs)
    }

    actual fun readReminderPriority(): String =
        preferences.get(REMINDER_PRIORITY_KEY, "auto")

    actual fun writeReminderPriority(value: String) {
        preferences.put(REMINDER_PRIORITY_KEY, value)
    }

    actual fun readMeta(key: String): String? = preferences.get("meta_$key", null)

    actual fun writeMeta(key: String, value: String?) {
        if (value == null) {
            preferences.remove("meta_$key")
        } else if (value.length > 8000) {
            // Java Preferences 单值上限 8192 字符；超长缓存直接忽略，避免抛出带整段内容的异常
            preferences.remove("meta_$key")
        } else {
            preferences.put("meta_$key", value)
        }
    }
}
