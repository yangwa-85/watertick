package io.github.yangwa85.watertick

import io.github.yangwa85.watertick.sync.SyncHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class AppUpdateInfo(
    val version: String,
    val url: String,
    val name: String?,
)

/** 通过 GitHub Releases 检查是否有新版本；公开接口，无需登录 */
object AppUpdateChecker {
    private const val LATEST_API = "https://api.github.com/repos/yangwa-85/watertick/releases/latest"

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class ReleaseResponse(
        val tag_name: String = "",
        val name: String? = null,
        val html_url: String = PROJECT_URL,
    )

    /** 返回 null 表示网络失败或还没有发布过版本 */
    suspend fun checkLatest(): AppUpdateInfo? {
        // SyncHttp.request 是阻塞式网络 IO，必须切到 IO 线程，
        // 否则会卡住 Compose 的 UI 线程（设置页点击后整个窗口无响应）
        val response = withContext(Dispatchers.IO) {
            SyncHttp.request(
                method = "GET",
                url = LATEST_API,
                username = null,
                password = null,
                headers = mapOf("Accept" to "application/vnd.github+json"),
                body = null,
                timeoutMs = 10_000,
            )
        }
        if (response.code != 200) return null
        return runCatching {
            val release = json.decodeFromString<ReleaseResponse>(response.body.decodeToString())
            AppUpdateInfo(
                version = extractVersion(release.tag_name),
                url = release.html_url,
                name = release.name,
            )
        }.getOrNull()
    }

    /** 只比较 0.3.1 这样的数字三段，preview 后缀和 build 号不参与判断 */
    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = numericTriple(remoteVersion) ?: return false
        val current = numericTriple(currentVersion) ?: return false
        for (i in remote.indices) {
            if (i >= current.size) return true
            if (remote[i] != current[i]) return remote[i] > current[i]
        }
        return false
    }

    private fun extractVersion(tag: String): String =
        tag.trim().removePrefix("v").substringBefore("-build.")

    private fun numericTriple(version: String): List<Int>? {
        val match = Regex("(\\d+)\\.(\\d+)\\.(\\d+)").find(version) ?: return null
        return match.groupValues.drop(1).map { it.toInt() }
    }
}
