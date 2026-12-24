package io.github.yangwa85.watertick.sync

import io.github.yangwa85.watertick.data.AppSettingEntity
import io.github.yangwa85.watertick.data.SettingKeys
import io.github.yangwa85.watertick.data.WaterEntryEntity
import io.github.yangwa85.watertick.reminder.ReminderMarkCodec
import io.github.yangwa85.watertick.reminder.ReminderSettings
import io.github.yangwa85.watertick.reminder.ReminderSettingsCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncMergerTest {
    private fun entry(
        id: String,
        updatedAt: Long,
        hlc: String,
        deleted: Boolean = false,
        amount: Int = 200,
    ) = WaterEntryEntity(
        id = id,
        amountMl = amount,
        drinkType = "白水",
        occurredAt = updatedAt,
        createdAt = updatedAt,
        updatedAt = updatedAt,
        source = "本机",
        deleted = deleted,
        hlc = hlc,
    )

    private fun setting(key: String, value: String, updatedAt: Long, hlc: String) =
        AppSettingEntity(key = key, value = value, updatedAt = updatedAt, hlc = hlc)

    @Test
    fun newerHlcWinsAndOlderIsIgnored() {
        val local = entry("e1", 1000, Hlc(1000, 0, "a").encode())
        val newerRemote = entry("e1", 2000, Hlc(2000, 0, "b").encode(), amount = 300)
        val olderRemote = entry("e1", 500, Hlc(500, 0, "b").encode(), amount = 50)

        val appliedNewer = SyncMerger.apply(
            listOf(SyncOp("op1", SyncEntityTypes.ENTRY, "e1", SyncOpTypes.UPSERT, newerRemote.hlc, entry = newerRemote)),
            mapOf("e1" to local),
            emptyMap(),
        )
        assertEquals(1, appliedNewer.appliedCount)
        assertEquals(300, appliedNewer.entriesToWrite.single().amountMl)

        val appliedOlder = SyncMerger.apply(
            listOf(SyncOp("op2", SyncEntityTypes.ENTRY, "e1", SyncOpTypes.UPSERT, olderRemote.hlc, entry = olderRemote)),
            mapOf("e1" to local),
            emptyMap(),
        )
        assertEquals(0, appliedOlder.appliedCount)
        assertTrue(appliedOlder.entriesToWrite.isEmpty())
    }

    @Test
    fun equalTimestampTieBreaksByDeviceId() {
        val local = entry("e1", 1000, Hlc(1000, 0, "a").encode())
        val remote = entry("e1", 1000, Hlc(1000, 0, "b").encode(), amount = 400)
        val result = SyncMerger.apply(
            listOf(SyncOp("op", SyncEntityTypes.ENTRY, "e1", SyncOpTypes.UPSERT, remote.hlc, entry = remote)),
            mapOf("e1" to local),
            emptyMap(),
        )
        assertEquals(1, result.appliedCount)
        assertEquals(400, result.entriesToWrite.single().amountMl)
    }

    @Test
    fun tombstoneWinsWhenNewerAndIsKept() {
        val local = entry("e1", 1000, Hlc(1000, 0, "a").encode())
        val remote = entry("e1", 2000, Hlc(2000, 0, "b").encode(), deleted = true)
        val result = SyncMerger.apply(
            listOf(SyncOp("op", SyncEntityTypes.ENTRY, "e1", SyncOpTypes.DELETE, remote.hlc, entry = remote)),
            mapOf("e1" to local),
            emptyMap(),
        )
        assertTrue(result.entriesToWrite.single().deleted)
    }

    @Test
    fun reminderSettingsPreserveLocalFlags() {
        val localSettings = ReminderSettings(
            enabled = false,
            localEnabled = false,
            pausedOnEpochDay = 123L,
        )
        val remoteSettings = ReminderSettings(
            enabled = true,
            localEnabled = true,
            pausedOnEpochDay = null,
        )
        val localRow = setting(
            SettingKeys.REMINDER_PLAN,
            ReminderSettingsCodec.encode(localSettings),
            1000,
            Hlc(1000, 0, "a").encode(),
        )
        val remoteRow = setting(
            SettingKeys.REMINDER_PLAN,
            ReminderSettingsCodec.encode(remoteSettings),
            2000,
            Hlc(2000, 0, "b").encode(),
        )
        val result = SyncMerger.apply(
            listOf(SyncOp("op", SyncEntityTypes.SETTING, SettingKeys.REMINDER_PLAN, SyncOpTypes.UPSERT, remoteRow.hlc, setting = remoteRow)),
            emptyMap(),
            mapOf(SettingKeys.REMINDER_PLAN to localRow),
        )
        val merged = ReminderSettingsCodec.decode(result.settingsToWrite.single().value)!!
        assertTrue(merged.enabled)
        assertFalse(merged.localEnabled)
        assertEquals(123L, merged.pausedOnEpochDay)
    }

    @Test
    fun reminderMarkSettingIsIgnoredByMerger() {
        val remoteRow = setting(
            ReminderMarkCodec.SETTING_KEY,
            "{}",
            2000,
            Hlc(2000, 0, "b").encode(),
        )
        val result = SyncMerger.apply(
            listOf(
                SyncOp(
                    "op",
                    SyncEntityTypes.SETTING,
                    ReminderMarkCodec.SETTING_KEY,
                    SyncOpTypes.UPSERT,
                    remoteRow.hlc,
                    setting = remoteRow,
                ),
            ),
            emptyMap(),
            emptyMap(),
        )
        assertEquals(0, result.appliedCount)
        assertTrue(result.settingsToWrite.isEmpty())
    }
}
