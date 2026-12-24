package io.github.yangwa85.watertick.data

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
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

/** 压缩后的备份仍是合法 JSON：外壳 + gzip+Base64 数据；旧版明文 JSON 仍可导入 */
@Serializable
private data class CompressedBackupEnvelope(
    val format: String,
    val schemaVersion: Int,
    val data: String,
)

const val BACKUP_SCHEMA_VERSION = 1

/** 剪贴板只用于少量数据；超过该字符数时引导改用备份文件，避免 Android 剪贴板截断 */
const val CLIPBOARD_BACKUP_MAX_CHARS = 300_000

private const val COMPRESSED_FORMAT = "heshui-backup-gzip"

object BackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @OptIn(ExperimentalEncodingApi::class)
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
        val plain = json.encodeToString(payload)
        val compressed = BackupCompression.gzip(plain.encodeToByteArray())
        return json.encodeToString(
            CompressedBackupEnvelope.serializer(),
            CompressedBackupEnvelope(
                format = COMPRESSED_FORMAT,
                schemaVersion = BACKUP_SCHEMA_VERSION,
                data = Base64.Default.encode(compressed),
            ),
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun decode(raw: String): BackupPayload {
        val text = raw.trim()
        val envelope = runCatching {
            json.decodeFromString<CompressedBackupEnvelope>(text)
        }.getOrNull()
        val plain = if (envelope != null && envelope.format == COMPRESSED_FORMAT) {
            val compressed = runCatching { Base64.Default.decode(envelope.data) }.getOrNull()
                ?: throw IllegalArgumentException("备份数据已损坏")
            BackupCompression.gunzip(compressed)?.decodeToString()
                ?: throw IllegalArgumentException("备份数据已损坏")
        } else {
            text
        }
        val payload = json.decodeFromString<BackupPayload>(plain)
        require(payload.schemaVersion == BACKUP_SCHEMA_VERSION) {
            "不支持的备份版本"
        }
        return payload
    }
}
