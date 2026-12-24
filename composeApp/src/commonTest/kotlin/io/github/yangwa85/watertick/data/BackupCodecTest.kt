package io.github.yangwa85.watertick.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class BackupCodecTest {
    private fun entry(index: Int) = WaterEntryEntity(
        id = "entry-$index",
        amountMl = 250,
        drinkType = "白水",
        occurredAt = 1_700_000_000_000L + index * 1000L,
        createdAt = 1_700_000_000_000L + index * 1000L,
        updatedAt = 1_700_000_000_000L + index * 1000L,
        source = "本机",
        hlc = "1700000000000:0:device-a",
    )

    @Test
    fun roundTripsCompressedBackup() {
        val entries = (1..500).map(::entry)
        val settings = listOf(
            AppSettingEntity(SettingKeys.DAILY_GOAL, "2000", 1_700_000_000_000L, "1700000000000:0:a"),
        )
        val encoded = BackupCodec.encode(entries, settings, BackupPreferences(darkMode = "true"))
        val decoded = BackupCodec.decode(encoded)
        assertEquals(500, decoded.entries.size)
        assertEquals("entry-1", decoded.entries.first().id)
        assertEquals(settings, decoded.settings)
        assertEquals("true", decoded.preferences?.darkMode)
    }

    @Test
    fun compressedBackupIsMuchSmallerThanPlainJson() {
        val entries = (1..2000).map(::entry)
        val plain = Json { encodeDefaults = true }.encodeToString(
            BackupPayload.serializer(),
            BackupPayload(
                exportedAt = 1_700_000_000_000L,
                entries = entries,
                settings = emptyList(),
            ),
        )
        val encoded = BackupCodec.encode(entries, emptyList())
        assertTrue(encoded.length < plain.length / 3, "压缩效果不足：${encoded.length} vs ${plain.length}")
    }

    @Test
    fun decodesLegacyPlainJsonBackup() {
        val entries = listOf(entry(1), entry(2))
        val plain = Json { encodeDefaults = true }.encodeToString(
            BackupPayload.serializer(),
            BackupPayload(
                exportedAt = 1_700_000_000_000L,
                entries = entries,
                settings = emptyList(),
            ),
        )
        val decoded = BackupCodec.decode(plain)
        assertNotNull(decoded.entries.firstOrNull())
        assertEquals(2, decoded.entries.size)
    }
}
