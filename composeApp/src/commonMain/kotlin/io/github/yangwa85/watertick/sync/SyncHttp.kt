package io.github.yangwa85.watertick.sync

/**
 * 只做同步需要的两个 HTTP 请求。
 * WebDAV 的 MKCOL / PROPFIND 是自定义方法，HttpURLConnection 不支持，
 * 所以首版约定：目录由用户在坚果云里建好，App 只对一个固定文件做 GET / PUT。
 */
expect object SyncHttp {
    fun request(
        method: String,
        url: String,
        username: String?,
        password: String?,
        headers: Map<String, String>,
        body: ByteArray?,
        /** 连接与读取超时；提醒触发时的去重查询会用短超时快速失败 */
        timeoutMs: Int = 20_000,
    ): SyncHttpResponse
}

/** 设备列表里展示的平台名称 */
expect fun syncPlatformName(): String
