package io.github.yangwa85.watertick.sync

/**
 * 同步文件加密：AES-256-GCM，密钥由同步密码经 PBKDF2 派生。
 * 云端只保存密文，服务商看不到喝水和提醒内容。
 */
expect object SyncCrypto {
    fun deriveKey(passphrase: String): ByteArray

    /** 输出格式：[版本 1 字节][随机 IV 12 字节][密文 + GCM tag] */
    fun encrypt(key: ByteArray, plain: ByteArray): ByteArray

    /** 密码错误或文件损坏时返回 null，调用方不得覆盖云端文件 */
    fun decrypt(key: ByteArray, encrypted: ByteArray): ByteArray?

    /** 设置冲突检测用的内容指纹（SHA-256 十六进制） */
    fun sha256Hex(input: String): String
}
