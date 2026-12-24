package io.github.yangwa85.watertick.data

/** 备份压缩：gzip 往返；Android 与桌面端都用 JVM 自带实现 */
expect object BackupCompression {
    fun gzip(input: ByteArray): ByteArray
    fun gunzip(input: ByteArray): ByteArray?
}
