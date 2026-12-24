package io.github.yangwa85.watertick.sync

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64

actual object SyncHttp {
    private val client = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(20))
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
        val builder = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMillis(timeoutMs.toLong()))
        if (!username.isNullOrBlank()) {
            val token = Base64.getEncoder()
                .encodeToString("$username:${password.orEmpty()}".toByteArray())
            builder.header("Authorization", "Basic $token")
        }
        headers.forEach { (name, value) -> builder.header(name, value) }
        val publisher = if (body != null) {
            HttpRequest.BodyPublishers.ofByteArray(body)
        } else {
            HttpRequest.BodyPublishers.noBody()
        }
        builder.method(method, publisher)
        val response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray())
        val serverDate = response.headers().firstValue("Date").orElse(null)?.let(::parseServerDate)
        return SyncHttpResponse(
            code = response.statusCode(),
            body = response.body() ?: ByteArray(0),
            etag = response.headers().firstValue("ETag").orElse(null),
            serverDateEpochMs = serverDate,
        )
    }

    private fun parseServerDate(raw: String): Long? = runCatching {
        ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    }.getOrNull()
}

actual fun syncPlatformName(): String =
    System.getProperty("os.name").orEmpty().ifBlank { "Windows" }
