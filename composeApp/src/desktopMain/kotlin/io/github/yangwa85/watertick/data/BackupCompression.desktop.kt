package io.github.yangwa85.watertick.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

actual object BackupCompression {
    actual fun gzip(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(input) }
        return out.toByteArray()
    }

    actual fun gunzip(input: ByteArray): ByteArray? = runCatching {
        GZIPInputStream(ByteArrayInputStream(input)).use { it.readBytes() }
    }.getOrNull()
}
