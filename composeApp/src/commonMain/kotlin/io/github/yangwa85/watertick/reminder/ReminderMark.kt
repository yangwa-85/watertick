package io.github.yangwa85.watertick.reminder

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * 提醒标记：某台设备弹过一次提醒后，把“本轮提醒已由我负责”同步出去，
 * 其他设备触发同一轮提醒时核对标记后跳过，实现“一个提醒了，另一个不再提醒”。
 *
 * 标记放在 app_settings 里随同步数据一起走，按 updatedAt 最后写入优先。
 */
@Serializable
data class ReminderMark(
    /** 本轮提醒对应的计划触发时间（epoch 毫秒） */
    val slotKey: Long,
    val deviceId: String,
    val shownAtEpochMs: Long,
)

object ReminderMarkCodec {
    const val SETTING_KEY = "reminder_last_shown"

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(mark: ReminderMark): String = json.encodeToString(ReminderMark.serializer(), mark)

    fun decode(raw: String?): ReminderMark? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString(ReminderMark.serializer(), raw) }.getOrNull()
    }
}

object ReminderDedup {
    /**
     * 两台设备按同一计划算出的触发时间可能相差几分钟（数据同步进度不同），
     * 落在这个窗口内视为同一轮提醒。
     */
    const val SLOT_TOLERANCE_MS = 10 * 60_000L

    /** 标记超过这个时长就不再参与判断，避免旧标记影响后续提醒 */
    const val MARK_MAX_AGE_MS = 30 * 60_000L

    fun shouldSuppress(
        myDeviceId: String,
        slotKey: Long,
        mark: ReminderMark?,
        nowEpochMs: Long,
    ): Boolean {
        if (mark == null) return false
        if (mark.deviceId == myDeviceId) return false
        if (nowEpochMs - mark.shownAtEpochMs > MARK_MAX_AGE_MS) return false
        return abs(mark.slotKey - slotKey) <= SLOT_TOLERANCE_MS
    }
}
