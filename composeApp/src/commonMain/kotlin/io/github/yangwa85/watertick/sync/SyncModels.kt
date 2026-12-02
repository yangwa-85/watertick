package io.github.yangwa85.watertick.sync

import io.github.yangwa85.watertick.data.AppSettingEntity
import io.github.yangwa85.watertick.data.WaterEntryEntity
import io.github.yangwa85.watertick.reminder.ReminderSettingsCodec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 云端同步文件的内容。
 * 只放需要跨设备一致的数据：喝水记录（含删除墓碑）和共享设置。
 * 主题、配饰、通知权限这类和单台设备外观/权限绑定的数据不进同步。
 */
@Serializable
data class SyncDevice(
    val deviceId: String,
    val platform: String,
    val lastSeenAtEpochMs: Long,
)

@Serializable
data class SyncPayload(
    val formatVersion: Int = 1,
    val deviceId: String,
    val producedAtEpochMs: Long,
    val entries: List<WaterEntryEntity>,
    val settings: List<AppSettingEntity>,
    /** 参与同步的设备列表，用于展示设备数量和平台；旧版本会忽略该字段 */
    val devices: List<SyncDevice> = emptyList(),
) {
    /** 只比较业务内容，忽略设备与生成时间，用来判断是否真的需要上传 */
    fun sameContentAs(other: SyncPayload): Boolean =
        entries.sortedBy { it.id } == other.entries.sortedBy { it.id } &&
            normalizeForCloud(settings).sortedBy { it.key } ==
            normalizeForCloud(other.settings).sortedBy { it.key }
}

/**
 * 提醒计划里的「本机是否提醒」和「今天暂停」属于设备状态，不进云端载荷：
 * 云端始终保存规范化的计划，各设备在合并时保留自己的开关（见 4.2 本机暂停状态不得同步）。
 */
internal fun normalizeReminderValue(value: String): String? {
    val decoded = ReminderSettingsCodec.decode(value) ?: return null
    return ReminderSettingsCodec.encode(
        decoded.copy(localEnabled = true, pausedOnEpochDay = null),
    )
}

internal fun normalizeForCloud(settings: List<AppSettingEntity>): List<AppSettingEntity> =
    settings.map { row ->
        if (row.key == ReminderSettingsCodec.SETTING_KEY) {
            val normalized = normalizeReminderValue(row.value)
            if (normalized != null) row.copy(value = normalized) else row
        } else {
            row
        }
    }

@Serializable
data class SyncConfig(
    val enabled: Boolean = false,
    val serverUrl: String = DEFAULT_SERVER,
    val username: String = "",
    val password: String = "",
    val passphrase: String = "",
    val folder: String = DEFAULT_FOLDER,
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() &&
            username.isNotBlank() &&
            password.isNotBlank() &&
            passphrase.length >= 6 &&
            folder.isNotBlank()

    /** 用于提示用户缺哪一项，不涉及具体内容 */
    val missingField: String?
        get() = when {
            serverUrl.isBlank() -> "服务器地址"
            !isSecureServer(serverUrl) -> "服务器地址需要以 https 开头"
            username.isBlank() -> "账号"
            password.isBlank() -> "应用密码"
            passphrase.length < 6 -> "同步密码至少 6 位"
            folder.isBlank() -> "云端文件夹"
            else -> null
        }

    /**
     * 账号密码走 Basic Auth，必须走 https；
     * 只对本机调试地址放行 http，避免把应用密码明文发到公网。
     */
    private fun isSecureServer(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (lower.startsWith("https://")) return true
        if (!lower.startsWith("http://")) return false
        val host = lower.removePrefix("http://").substringBefore('/').substringBefore(':')
        return host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2"
    }

    companion object {
        const val DEFAULT_SERVER = "https://dav.jianguoyun.com/dav/"
        const val DEFAULT_FOLDER = "HeShui"
        const val FILE_NAME = "heshui-sync-v1.bin"
    }
}

internal val SyncJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

object SyncConfigCodec {
    fun encode(config: SyncConfig): String = SyncJson.encodeToString(SyncConfig.serializer(), config)

    fun decode(raw: String?): SyncConfig {
        if (raw.isNullOrBlank()) return SyncConfig()
        return runCatching { SyncJson.decodeFromString(SyncConfig.serializer(), raw) }
            .getOrDefault(SyncConfig())
    }
}

data class SyncHttpResponse(
    val code: Int,
    val body: ByteArray,
    val etag: String?,
    /** 服务器响应头 Date，用来估算本机与云端的时间差 */
    val serverDateEpochMs: Long? = null,
)

sealed interface SyncOutcome {
    /** uploaded = 是否有内容写回云端；applied = 从云端合并进本地的条数；conflicts = 被覆盖的本机修改 */
    data class Success(
        val uploaded: Boolean,
        val applied: Int,
        val conflicts: List<String> = emptyList(),
    ) : SyncOutcome

    data class Failure(val message: String) : SyncOutcome
}

enum class SyncPhase { DISABLED, IDLE, SYNCING, FAILED }

/** 首页胶囊和设置页共用的同步状态 */
data class SyncUiState(
    val phase: SyncPhase = SyncPhase.DISABLED,
    val lastSyncAtEpochMs: Long? = null,
    val message: String? = null,
    val conflictNotice: String? = null,
    val devices: List<SyncDevice> = emptyList(),
    val clockOffsetMs: Long? = null,
) {
    val label: String
        get() = when (phase) {
            SyncPhase.DISABLED -> "仅本机"
            SyncPhase.IDLE -> "已同步"
            SyncPhase.SYNCING -> "同步中"
            SyncPhase.FAILED -> "同步失败"
        }
}
