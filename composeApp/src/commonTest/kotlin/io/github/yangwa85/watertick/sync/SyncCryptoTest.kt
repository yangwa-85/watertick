package io.github.yangwa85.watertick.sync

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SyncCryptoTest {
    private val key = SyncCrypto.deriveKey("test-passphrase")

    @Test
    fun roundTripsUnicodePayloadWithGzipEnvelope() {
        val plain = "喝水记录：250ml 白水，提醒计划正常。".repeat(20).encodeToByteArray()
        val encrypted = SyncCrypto.encrypt(key, plain)
        assertEquals(2.toByte(), encrypted[0])
        assertContentEquals(plain, SyncCrypto.decrypt(key, encrypted))
    }

    @Test
    fun legacyEnvelopeKeepsVersionOneForOldClients() {
        val plain = "legacy-marker".encodeToByteArray()
        val encrypted = SyncCrypto.encryptLegacy(key, plain)
        assertEquals(1.toByte(), encrypted[0])
        assertContentEquals(plain, SyncCrypto.decrypt(key, encrypted))
    }

    @Test
    fun wrongPassphraseReturnsNull() {
        val encrypted = SyncCrypto.encrypt(key, "secret".encodeToByteArray())
        assertNull(SyncCrypto.decrypt(SyncCrypto.deriveKey("another-pass"), encrypted))
    }

    @Test
    fun sha256MatchesForStringAndBytes() {
        val hash = SyncCrypto.sha256Hex("watertick")
        assertEquals(64, hash.length)
        assertEquals(hash, SyncCrypto.sha256Hex("watertick".encodeToByteArray()))
    }
}
