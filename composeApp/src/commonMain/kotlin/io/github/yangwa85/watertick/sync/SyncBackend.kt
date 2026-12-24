package io.github.yangwa85.watertick.sync

/** 云端读取结果；NotModified 表示条件请求命中 304 */
sealed interface RemoteGet {
    data class Ok(
        val bytes: ByteArray,
        val etag: String?,
        val serverDateEpochMs: Long? = null,
    ) : RemoteGet

    data class NotModified(
        val etag: String?,
        val serverDateEpochMs: Long? = null,
    ) : RemoteGet

    data object Missing : RemoteGet
}

/** 云端请求失败，message 直接面向用户 */
class SyncException(message: String, val code: Int? = null) : Exception(message)

/**
 * 同步后端抽象：只做文件级操作，不包含坚果云专用业务逻辑。
 * 路径均相对于用户配置的云端文件夹，例如 sync/v1/devices/<id>/manifest.json。
 */
interface SyncBackend {
    /** 创建本机设备目录（幂等）；根文件夹不存在时抛出可读错误 */
    fun ensureDeviceDirs(deviceId: String)

    /** 列出 devices/ 下所有设备 ID（不含本机） */
    fun listDeviceIds(): List<String>

    fun get(path: String, etag: String? = null, timeoutMs: Int = 20_000): RemoteGet

    /** 直接覆盖写；返回 ETag。412 时抛出 code=412 的 SyncException */
    fun put(
        path: String,
        bytes: ByteArray,
        ifMatch: String? = null,
        contentType: String = "application/octet-stream",
        timeoutMs: Int = 20_000,
    ): String?

    /**
     * 先写临时文件再原子重命名。
     * overwrite=false 且目标已存在时返回 false，不覆盖已有文件。
     */
    fun putAtomic(path: String, bytes: ByteArray, overwrite: Boolean): Boolean

    fun delete(path: String)
}
