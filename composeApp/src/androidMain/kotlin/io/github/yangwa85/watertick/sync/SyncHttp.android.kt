package io.github.yangwa85.watertick.sync

import android.os.Build
import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL

actual object SyncHttp {
    actual fun request(
        method: String,
        url: String,
        username: String?,
        password: String?,
        headers: Map<String, String>,
        body: ByteArray?,
        timeoutMs: Int,
    ): SyncHttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = false
            useCaches = false
        }
        try {
            if (!username.isNullOrBlank()) {
                val token = Base64.encodeToString(
                    "$username:${password.orEmpty()}".encodeToByteArray(),
                    Base64.NO_WRAP,
                )
                connection.setRequestProperty("Authorization", "Basic $token")
            }
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val serverDate = connection.getHeaderFieldDate("Date", -1L).takeIf { it > 0 }
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            return SyncHttpResponse(
                code = code,
                body = bytes,
                etag = connection.getHeaderField("ETag"),
                serverDateEpochMs = serverDate,
            )
        } finally {
            connection.disconnect()
        }
    }
}

actual fun syncPlatformName(): String = "Android ${Build.VERSION.RELEASE}"
