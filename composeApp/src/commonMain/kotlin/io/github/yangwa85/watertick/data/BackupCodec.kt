package io.github.yangwa85.watertick.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.datetime.Clock

/** 主题、配饰这类存在偏好设置里的内容，一起备份才能完整恢复 */
@Serializable
data class BackupPreferences(
    val themeId: String? = null,
    val accentHex: String? = null,
    val darkMode: String? = null,
    val homeStyleId: String? = null,
    val accessoryIds: List<String> = emptyList(),
)

@Serializable
data class BackupPayload(
    val schemaVersion: Int = BACKUP_SCHEMA_VERSION,
    val exportedAt: Long,
    val entries: List<WaterEntryEntity>,
    val settings: List<AppSettingEntity>,
    /** 旧版本备份没有这一段，允许为空 */
    val preferences: BackupPreferences? = null,
)

const val BACKUP_SCHEMA_VERSION = 1

object BackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(
        entries: List<WaterEntryEntity>,
        settings: List<AppSettingEntity>,
        preferences: BackupPreferences? = null,
    ): String {
        val payload = BackupPayload(
            exportedAt = Clock.System.now().toEpochMilliseconds(),
            entries = entries,
            settings = settings,
            preferences = preferences,
        )
        return json.encodeToString(payload)
    }

    fun decode(raw: String): BackupPayload {
        val payload = json.decodeFromString<BackupPayload>(raw.trim())
        require(payload.schemaVersion == BACKUP_SCHEMA_VERSION) {
            "不支持的备份版本"
        }
        return payload
    }
}
