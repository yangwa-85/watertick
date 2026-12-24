package io.github.yangwa85.watertick.sync

import android.os.Build
import android.util.Base64
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

actual object SyncHttp {
    private val baseClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    actual fun request(
        method: String,
        url: String,
        username: String?,
        password: String?,
        headers: Map<String, String>,
        body: ByteArray?,
        timeoutMs: Int,
    ): SyncHttpResponse {
        val client = baseClient.newBuilder()
            .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .build()
        val builder = Request.Builder().url(url)
        if (!username.isNullOrBlank()) {
            val token = Base64.encodeToString(
                "$username:${password.orEmpty()}".encodeToByteArray(),
                Base64.NO_WRAP,
            )
            builder.header("Authorization", "Basic $token")
        }
        headers.forEach { (name, value) -> builder.header(name, value) }
        val upper = method.uppercase()
        val requestBody = when {
            body != null -> {
                val contentType = headers.entries
                    .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                    ?.value
                    ?: "application/octet-stream"
                body.toRequestBody(contentType.toMediaType())
            }

            upper == "GET" || upper == "HEAD" -> null
            else -> ByteArray(0).toRequestBody(null)
        }
        builder.method(method, requestBody)
        client.newCall(builder.build()).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            return SyncHttpResponse(
                code = response.code,
                body = bytes,
                etag = response.header("ETag"),
                serverDateEpochMs = response.header("Date")?.let(::parseServerDate),
            )
        }
    }

    private fun parseServerDate(raw: String): Long? = runCatching {
        ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    }.getOrNull()
}

actual fun syncPlatformName(): String = "Android ${Build.VERSION.RELEASE}"
