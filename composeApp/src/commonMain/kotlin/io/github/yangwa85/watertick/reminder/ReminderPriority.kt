package io.github.yangwa85.watertick.reminder

import io.github.yangwa85.watertick.sync.syncPlatformName

/** 跨设备提醒的主设备策略，各设备需要选择同一个值 */
enum class ReminderPriority(val storageValue: String, val label: String) {
    AUTO("auto", "自动"),
    DESKTOP("desktop", "电脑"),
    ANDROID("android", "手机"),
    ;

    companion object {
        fun fromStorage(value: String?): ReminderPriority =
            entries.firstOrNull { it.storageValue == value } ?: AUTO
    }
}

object ReminderPriorityPolicy {
    /** 从设备比主设备晚多久核对云端标记 */
    const val SECONDARY_DELAY_MS = 25_000L

    fun isPrimary(priority: ReminderPriority): Boolean {
        val desktop = syncPlatformName().contains("Windows", ignoreCase = true)
        return when (priority) {
            ReminderPriority.AUTO, ReminderPriority.DESKTOP -> desktop
            ReminderPriority.ANDROID -> !desktop
        }
    }
}
