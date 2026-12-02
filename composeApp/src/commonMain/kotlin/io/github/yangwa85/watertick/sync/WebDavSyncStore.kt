package io.github.yangwa85.watertick.sync

/**
 * 坚果云 / 任意 WebDAV 上的同步文件。
 * 只对一个固定文件做 GET / PUT，目录由用户提前在云端建好。
 */
class WebDavSyncStore(private val config: SyncConfig) {

    fun fileUrl(): String {
        val base = config.serverUrl.trim().let { if (it.endsWith("/")) it else "$it/" }
        val folder = config.folder.trim().trim('/').ifBlank { SyncConfig.DEFAULT_FOLDER }
        return "$base$folder/${SyncConfig.FILE_NAME}"
    }

    sealed interface Fetch {
        data class Ok(
            val bytes: ByteArray,
            val etag: String?,
            val serverDateEpochMs: Long? = null,
        ) : Fetch

        data class Missing(val serverDateEpochMs: Long? = null) : Fetch

        data class Failure(val message: String) : Fetch
    }

    sealed interface Upload {
        data object Ok : Upload

        data object Conflict : Upload

        data class Failure(val message: String) : Upload
    }

    fun fetch(): Fetch = runCatching {
        val response = SyncHttp.request(
            method = "GET",
            url = fileUrl(),
            username = config.username,
            password = config.password,
            headers = emptyMap(),
            body = null,
        )
        when (response.code) {
            200 -> Fetch.Ok(response.body, response.etag, response.serverDateEpochMs)
            404 -> Fetch.Missing(response.serverDateEpochMs)
            401, 403 -> Fetch.Failure("账号或应用密码不正确")
            else -> Fetch.Failure("读取云端失败（HTTP ${response.code}）")
        }
    }.getOrElse { Fetch.Failure(networkMessage(it)) }

    /** 提醒触发时的去重查询：短超时，失败立刻回退到本地提醒 */
    fun fetchQuick(): Fetch = runCatching {
        val response = SyncHttp.request(
            method = "GET",
            url = fileUrl(),
            username = config.username,
            password = config.password,
            headers = emptyMap(),
            body = null,
            timeoutMs = 5_000,
        )
        when (response.code) {
            200 -> Fetch.Ok(response.body, response.etag, response.serverDateEpochMs)
            404 -> Fetch.Missing(response.serverDateEpochMs)
            401, 403 -> Fetch.Failure("账号或应用密码不正确")
            else -> Fetch.Failure("读取云端失败（HTTP ${response.code}）")
        }
    }.getOrElse { Fetch.Failure(networkMessage(it)) }

    fun upload(bytes: ByteArray, etag: String?): Upload = runCatching {
        val headers = buildMap {
            put("Content-Type", "application/octet-stream")
            if (!etag.isNullOrBlank()) put("If-Match", etag)
        }
        val response = SyncHttp.request(
            method = "PUT",
            url = fileUrl(),
            username = config.username,
            password = config.password,
            headers = headers,
            body = bytes,
        )
        when (response.code) {
            in 200..299 -> Upload.Ok
            412 -> Upload.Conflict
            401, 403 -> Upload.Failure("账号或应用密码不正确")
            409 -> Upload.Failure(
                "云端文件夹不存在：请先在坚果云里新建「${config.folder.trim().trim('/')}」文件夹",
            )
            else -> Upload.Failure("写入云端失败（HTTP ${response.code}）")
        }
    }.getOrElse { Upload.Failure(networkMessage(it)) }

    private fun networkMessage(error: Throwable): String {
        val name = error::class.simpleName.orEmpty()
        when {
            name.contains("UnknownHost") -> return "找不到服务器地址，请检查网络或地址"
            name.contains("ConnectException") -> return "连接被拒绝，请检查服务器地址"
            name.contains("Timeout") || name.contains("SocketTimeout") -> return "连接超时，请检查网络"
            name.contains("SSL") || name.contains("Cert") -> return "HTTPS 证书校验失败"
        }
        val reason = error.message?.takeIf { it.isNotBlank() }
            ?: name.takeIf { it.isNotBlank() }
            ?: "未知错误"
        return "无法连接同步服务器（$reason）"
    }
}
