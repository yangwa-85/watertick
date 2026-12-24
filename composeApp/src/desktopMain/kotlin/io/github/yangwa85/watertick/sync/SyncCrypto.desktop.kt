package io.github.yangwa85.watertick.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

actual object SyncCrypto {
    private val salt = "heshui-sync-v1-salt".encodeToByteArray()
    private const val iterations = 60_000
    private const val ivSize = 12
    private const val versionLegacy: Byte = 1
    private const val versionGzip: Byte = 2

    actual fun deriveKey(passphrase: String): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec)
            .encoded
    }

    actual fun encrypt(key: ByteArray, plain: ByteArray): ByteArray {
        val compressed = gzip(plain)
        val iv = ByteArray(ivSize).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val body = cipher.doFinal(compressed)
        return ByteArray(1 + ivSize + body.size).also { output ->
            output[0] = versionGzip
            iv.copyInto(output, 1)
            body.copyInto(output, 1 + ivSize)
        }
    }

    actual fun encryptLegacy(key: ByteArray, plain: ByteArray): ByteArray = encryptEnvelope(
        key = key,
        plain = plain,
        version = versionLegacy,
    )

    private fun encryptEnvelope(key: ByteArray, plain: ByteArray, version: Byte): ByteArray {
        val iv = ByteArray(ivSize).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val body = cipher.doFinal(plain)
        return ByteArray(1 + ivSize + body.size).also { output ->
            output[0] = version
            iv.copyInto(output, 1)
            body.copyInto(output, 1 + ivSize)
        }
    }

    actual fun decrypt(key: ByteArray, encrypted: ByteArray): ByteArray? = runCatching {
        require(encrypted.size > 1 + ivSize + 16)
        val version = encrypted[0]
        require(version == versionLegacy || version == versionGzip)
        val iv = encrypted.copyOfRange(1, 1 + ivSize)
        val body = encrypted.copyOfRange(1 + ivSize, encrypted.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(body)
        if (version == versionGzip) gunzip(plain) else plain
    }.getOrNull()

    actual fun sha256Hex(input: String): String = sha256Hex(input.encodeToByteArray())

    actual fun sha256Hex(input: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun gzip(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(input) }
        return out.toByteArray()
    }

    private fun gunzip(input: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(input)).use { it.readBytes() }
}
