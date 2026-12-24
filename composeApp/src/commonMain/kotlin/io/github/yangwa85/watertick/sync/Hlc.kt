package io.github.yangwa85.watertick.sync

/**
 * 混合逻辑时钟：物理毫秒 + 同毫秒计数器 + 设备 ID，形成全序。
 * 云端协议用它对同一实体的并发修改做确定性合并。
 */
data class Hlc(
    val physicalMs: Long,
    val counter: Long,
    val deviceId: String,
) : Comparable<Hlc> {
    override fun compareTo(other: Hlc): Int {
        if (physicalMs != other.physicalMs) return physicalMs.compareTo(other.physicalMs)
        if (counter != other.counter) return counter.compareTo(other.counter)
        return deviceId.compareTo(other.deviceId)
    }

    fun encode(): String = "$physicalMs:$counter:$deviceId"

    companion object {
        fun parse(raw: String?): Hlc? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(':', limit = 3)
            if (parts.size < 2) return null
            val physical = parts[0].toLongOrNull() ?: return null
            val counter = parts[1].toLongOrNull() ?: return null
            return Hlc(physical, counter, parts.getOrElse(2) { "" })
        }

        /** 旧数据 hlc 为空时按 updatedAt 推导，保证与旧同步结果兼容 */
        fun effective(raw: String?, updatedAt: Long): Hlc =
            parse(raw) ?: Hlc(updatedAt, 0L, "")
    }
}

class HlcClock(
    private val deviceId: String,
    private val now: () -> Long,
) {
    fun next(): Hlc {
        val last = Hlc.parse(SyncPreferences.readLastHlc())
        val physical = maxOf(now(), last?.physicalMs ?: Long.MIN_VALUE)
        val counter = if (last != null && physical == last.physicalMs) last.counter + 1 else 0L
        val hlc = Hlc(physical, counter, deviceId)
        SyncPreferences.writeLastHlc(hlc.encode())
        return hlc
    }

    fun observe(remote: Hlc) {
        val last = Hlc.parse(SyncPreferences.readLastHlc())
        val candidate = Hlc(remote.physicalMs, remote.counter, deviceId)
        if (last == null || candidate > last) {
            SyncPreferences.writeLastHlc(candidate.encode())
        }
    }
}
