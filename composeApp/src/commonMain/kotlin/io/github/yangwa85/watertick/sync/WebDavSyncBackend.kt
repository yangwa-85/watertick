package io.github.yangwa85.watertick.sync

import kotlinx.datetime.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 坚果云 / 任意 WebDAV 后端的文件操作实现。
 * 只做 GET / PUT / MKCOL / MOVE / DELETE / PROPFIND，目录由用户提前在云端建好根目录。
 */
class WebDavSyncBackend(private val config: SyncConfig) : SyncBackend {

    private val baseUrl: String = config.serverUrl.trim().let { if (it.endsWith("/")) it else "$it/" }
    private val folderSegments: List<String> = config.folder.trim().trim('/')
        .ifBlank { SyncConfig.DEFAULT_FOLDER }
        .split('/')
        .filter { it.isNotBlank() }

    fun urlFor(path: String): String {
        val segments = folderSegments + path.split('/').filter { it.isNotBlank() }
        return baseUrl + segments.joinToString("/") { encodeSegment(it) }
    }

    override fun ensureDeviceDirs(deviceId: String) {
        // 先确认用户预先建好的根文件夹存在：旧版同步只读写根目录下的单文件，
        // 新版会在这里面创建 sync/v1 子目录，不能把“根目录存在”和“子目录已存在”混为一谈
        ensureRootFolderExists()

        val deviceDir = SyncLayout.deviceDir(deviceId)
        val dirs = listOf(
            SyncLayout.SYNC_DIR,
            "${SyncLayout.SYNC_DIR}/${SyncLayout.VERSION_DIR}",
            SyncLayout.devicesRoot(),
            deviceDir,
            SyncLayout.changesDir(deviceId),
            SyncLayout.snapshotsDir(deviceId),
        )
        dirs.forEach { dir ->
            val response = try {
                rawRequest(
                    method = "MKCOL",
                    url = collectionUrlFor(dir),
                    headers = emptyMap(),
                    body = null,
                )
            } catch (error: Throwable) {
                throw SyncException(networkMessage(error))
            }
            when (response.code) {
                // 201 创建成功；405 已存在；坚果云等部分服务对已存在目录会返回 301/302 或 409，
                // 此时再用 PROPFIND 确认目录确实存在，避免把“已建好”误报成“文件夹不存在”
                in 200..299, 405, 301, 302 -> Unit
                401, 403 -> throw SyncException("账号或应用密码不正确", response.code)
                409 -> if (!collectionExists(dir)) throw SyncException(folderMissingMessage(), response.code)
                else -> throw SyncException("创建云端目录失败（HTTP ${response.code}）", response.code)
            }
        }
    }

    private fun ensureRootFolderExists() {
        val response = try {
            rawRequest(
                method = "PROPFIND",
                url = rootFolderUrl(),
                headers = mapOf(
                    "Depth" to "0",
                    "Content-Type" to "application/xml; charset=utf-8",
                ),
                body = PROPFIND_BODY.encodeToByteArray(),
            )
        } catch (error: Throwable) {
            throw SyncException(networkMessage(error))
        }
        when (response.code) {
            207, 200 -> Unit
            401, 403 -> throw SyncException("账号或应用密码不正确", response.code)
            404 -> throw SyncException(folderMissingMessage(), response.code)
            // 极少数服务不允许 PROPFIND 根目录，交给后续 MKCOL 的结果判断
            405, 501 -> Unit
            else -> throw SyncException(httpErrorMessage("检查云端文件夹失败", response.code), response.code)
        }
    }

    private fun collectionExists(path: String): Boolean {
        val response = try {
            rawRequest(
                method = "PROPFIND",
                url = collectionUrlFor(path),
                headers = mapOf("Depth" to "0"),
                body = PROPFIND_BODY.encodeToByteArray(),
            )
        } catch (_: Throwable) {
            return false
        }
        return response.code == 207 || response.code == 200
    }

    /** 目录 URL 统一带结尾斜杠，避免 WebDAV 服务返回 301 重定向到带斜杠地址 */
    private fun collectionUrlFor(path: String): String = urlFor(path).trimEnd('/') + "/"

    private fun rootFolderUrl(): String {
        val root = baseUrl + folderSegments.joinToString("/") { encodeSegment(it) }
        return root.trimEnd('/') + "/"
    }

    override fun listDeviceIds(): List<String> {
        val response = try {
            rawRequest(
                method = "PROPFIND",
                url = collectionUrlFor(SyncLayout.devicesRoot()),
                headers = mapOf(
                    "Depth" to "1",
                    "Content-Type" to "application/xml; charset=utf-8",
                ),
                body = PROPFIND_BODY.encodeToByteArray(),
            )
        } catch (error: Throwable) {
            throw SyncException(networkMessage(error))
        }
        return when (response.code) {
            207, 200 -> parseDeviceIds(response.body.decodeToString())
            404 -> emptyList()
            401, 403 -> throw SyncException("账号或应用密码不正确", response.code)
            else -> throw SyncException("读取云端设备列表失败（HTTP ${response.code}）", response.code)
        }
    }

    override fun get(path: String, etag: String?, timeoutMs: Int): RemoteGet {
        val headers = buildMap {
            if (!etag.isNullOrBlank()) put("If-None-Match", etag)
        }
        val response = try {
            rawRequest(
                method = "GET",
                url = urlFor(path),
                headers = headers,
                body = null,
                timeoutMs = timeoutMs,
            )
        } catch (error: Throwable) {
            throw SyncException(networkMessage(error))
        }
        recordClockOffset(response.serverDateEpochMs)
        return when (response.code) {
            200 -> RemoteGet.Ok(response.body, response.etag, response.serverDateEpochMs)
            304 -> RemoteGet.NotModified(response.etag ?: etag, response.serverDateEpochMs)
            404 -> RemoteGet.Missing
            401, 403 -> throw SyncException("账号或应用密码不正确", response.code)
            else -> throw SyncException(httpErrorMessage("读取云端失败", response.code), response.code)
        }
    }

    override fun put(
        path: String,
        bytes: ByteArray,
        ifMatch: String?,
        contentType: String,
        timeoutMs: Int,
    ): String? {
        val headers = buildMap {
            put("Content-Type", contentType)
            if (!ifMatch.isNullOrBlank()) put("If-Match", ifMatch)
        }
        var response = try {
            rawRequest(
                method = "PUT",
                url = urlFor(path),
                headers = headers,
                body = bytes,
                timeoutMs = timeoutMs,
            )
        } catch (error: Throwable) {
            throw SyncException(networkMessage(error))
        }
        // 云端目录被手动清空、或本机目录缓存过期时，按需补建父目录后重试一次
        if (response.code == 409) {
            ensureParentDirsForFile(path)
            response = try {
                rawRequest(
                    method = "PUT",
                    url = urlFor(path),
                    headers = headers,
                    body = bytes,
                    timeoutMs = timeoutMs,
                )
            } catch (error: Throwable) {
                throw SyncException(networkMessage(error))
            }
        }
        recordClockOffset(response.serverDateEpochMs)
        return when (response.code) {
            in 200..299 -> response.etag
            412 -> throw SyncException("云端文件已被其他设备修改", 412)
            401, 403 -> throw SyncException("账号或应用密码不正确", response.code)
            409 -> throw SyncException(folderMissingMessage(), response.code)
            429 -> throw SyncException("云端请求过于频繁，请稍后再试", response.code)
            else -> throw SyncException(httpErrorMessage("写入云端失败", response.code), response.code)
        }
    }

    /** 为相对路径补建所有父级集合（幂等，已存在返回 405/409/3xx 都忽略） */
    private fun ensureParentDirsForFile(path: String) {
        val parentSegments = path.split('/').filter { it.isNotBlank() }.dropLast(1)
        if (parentSegments.isEmpty()) return
        var current = ""
        parentSegments.forEach { segment ->
            current = if (current.isEmpty()) segment else "$current/$segment"
            runCatching {
                rawRequest(
                    method = "MKCOL",
                    url = collectionUrlFor(current),
                    headers = emptyMap(),
                    body = null,
                )
            }
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    override fun putAtomic(path: String, bytes: ByteArray, overwrite: Boolean): Boolean {
        val tmpPath = "$path.tmp-${Uuid.random()}"
        put(tmpPath, bytes)
        try {
            val response = rawRequest(
                method = "MOVE",
                url = urlFor(tmpPath),
                headers = mapOf(
                    "Destination" to urlFor(path),
                    "Overwrite" to if (overwrite) "T" else "F",
                ),
                body = null,
            )
            when (response.code) {
                in 200..299 -> return true
                // 目标已存在（RFC 要求 412；部分 WebDAV 服务用 409 表示）
                412 -> {
                    deleteQuietly(tmpPath)
                    if (!overwrite) return false
                    // 覆盖发布被服务端拒绝时退化为直接 PUT，保证清单能更新
                    put(path, bytes)
                    return true
                }
                409 -> {
                    // 临时文件已经 PUT 成功，说明所在目录一定存在；这里的 409 不是“文件夹不存在”。
                    // 坚果云等部分服务不支持用 MOVE 覆盖已存在文件，或对已存在目标返回 409，
                    // 因此改为直接 PUT 到目标路径，兼容覆盖与幂等重传。
                    deleteQuietly(tmpPath)
                    if (!overwrite && remoteResourceExists(path)) return false
                    put(path, bytes)
                    return true
                }
                405, 501 -> {
                    // 少数服务不实现 MOVE：退化为直接 PUT
                    deleteQuietly(tmpPath)
                    if (!overwrite && remoteResourceExists(path)) return false
                    put(path, bytes)
                    return true
                }
                401, 403 -> throw SyncException("账号或应用密码不正确", response.code)
                else -> throw SyncException(httpErrorMessage("发布云端文件失败", response.code), response.code)
            }
        } catch (error: Throwable) {
            deleteQuietly(tmpPath)
            if (error is SyncException) throw error
            throw SyncException(networkMessage(error))
        }
    }

    private fun remoteResourceExists(path: String): Boolean {
        val response = try {
            rawRequest(
                method = "PROPFIND",
                url = urlFor(path),
                headers = mapOf("Depth" to "0"),
                body = PROPFIND_BODY.encodeToByteArray(),
            )
        } catch (_: Throwable) {
            return false
        }
        return response.code == 207 || response.code == 200
    }

    override fun delete(path: String) {
        val response = try {
            rawRequest(
                method = "DELETE",
                url = urlFor(path),
                headers = emptyMap(),
                body = null,
            )
        } catch (error: Throwable) {
            throw SyncException(networkMessage(error))
        }
        when (response.code) {
            in 200..299, 404 -> Unit
            401, 403 -> throw SyncException("账号或应用密码不正确", response.code)
            else -> throw SyncException(httpErrorMessage("删除云端旧文件失败", response.code), response.code)
        }
    }

    private fun deleteQuietly(path: String) {
        runCatching { delete(path) }
    }

    private fun rawRequest(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        timeoutMs: Int = 20_000,
    ): SyncHttpResponse = SyncHttp.request(
        method = method,
        url = url,
        username = config.username,
        password = config.password,
        headers = headers,
        body = body,
        timeoutMs = timeoutMs,
    )

    private fun recordClockOffset(serverDateEpochMs: Long?) {
        if (serverDateEpochMs == null) return
        SyncPreferences.writeClockOffsetMs(serverDateEpochMs - Clock.System.now().toEpochMilliseconds())
    }

    private fun folderMissingMessage(): String =
        "云端文件夹不存在：请先在云盘里新建「${config.folder.trim().trim('/').ifBlank { SyncConfig.DEFAULT_FOLDER }}」文件夹"

    private fun httpErrorMessage(prefix: String, code: Int): String = when (code) {
        429 -> "云端请求过于频繁，请稍后再试"
        507 -> "云端空间不足"
        503 -> "云端服务暂时不可用，请稍后再试"
        else -> "$prefix（HTTP $code）"
    }

    private fun networkMessage(error: Throwable): String {
        val name = error::class.simpleName.orEmpty()
        val message = error.message.orEmpty()
        val lower = message.lowercase()
        return when {
            name.contains("UnknownHost") -> "找不到服务器地址，请检查网络或地址"
            name.contains("ConnectException") -> "连接被拒绝，请检查服务器地址"
            name.contains("Timeout") || lower.contains("timeout") || lower.contains("timed out") ->
                "连接超时，请检查网络"
            name.contains("SSL") || name.contains("Cert") || name.contains("Handshake") ->
                "HTTPS 证书校验失败"
            else -> {
                val reason = message.takeIf { it.isNotBlank() } ?: name.takeIf { it.isNotBlank() } ?: "未知错误"
                "无法连接同步服务器（$reason）"
            }
        }
    }

    private fun parseDeviceIds(xml: String): List<String> {
        val results = mutableListOf<String>()
        HREF_REGEX.findAll(xml).forEach { match ->
            val href = unescapeXml(match.groupValues[1])
            val rest = when {
                href.contains("/devices/") -> href.substringAfter("/devices/")
                href.contains("devices/") -> href.substringAfter("devices/")
                else -> return@forEach
            }
            val segment = rest.substringBefore('/').substringBefore('?')
            if (segment.isNotBlank() && segment != "." && segment != "..") {
                results += segment
            }
        }
        return results.distinct()
    }

    private fun unescapeXml(value: String): String = value
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")

    private fun encodeSegment(segment: String): String {
        val bytes = segment.encodeToByteArray()
        val out = StringBuilder(bytes.size)
        bytes.forEach { byte ->
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            if (char.isLetterOrDigit() && value < 0x80 || char == '-' || char == '_' || char == '.' || char == '~') {
                out.append(char)
            } else {
                out.append('%')
                out.append(HEX[value shr 4])
                out.append(HEX[value and 0x0F])
            }
        }
        return out.toString()
    }

    private companion object {
        val HREF_REGEX = Regex(
            """(?is)<(?:[A-Za-z0-9_-]+:)?href[^>]*>\s*([^<]+?)\s*</(?:[A-Za-z0-9_-]+:)?href>""",
        )
        const val HEX = "0123456789ABCDEF"
        const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
    }
}
