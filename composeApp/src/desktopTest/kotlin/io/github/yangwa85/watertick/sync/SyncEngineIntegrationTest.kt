package io.github.yangwa85.watertick.sync

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.yangwa85.watertick.data.HeShuiDatabase
import io.github.yangwa85.watertick.data.HeShuiRepository
import io.github.yangwa85.watertick.data.SettingKeys
import io.github.yangwa85.watertick.data.WaterEntryEntity
import io.github.yangwa85.watertick.reminder.ReminderMark
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString

class SyncEngineIntegrationTest {
    private class FakeBackend : SyncBackend {
        val files = mutableMapOf<String, ByteArray>()
        val etags = mutableMapOf<String, String>()
        var requestCount = 0
        var failAtomic: ((String) -> Boolean)? = null
        private var counter = 0

        override fun ensureDeviceDirs(deviceId: String) {
            requestCount++
        }

        override fun listDeviceIds(): List<String> {
            requestCount++
            return files.keys
                .filter { it.startsWith("sync/v1/devices/") && it.endsWith("/manifest.json") }
                .map { it.removePrefix("sync/v1/devices/").substringBefore('/') }
                .distinct()
        }

        override fun get(path: String, etag: String?, timeoutMs: Int): RemoteGet {
            requestCount++
            val bytes = files[path] ?: return RemoteGet.Missing
            val currentEtag = etags[path]
            if (etag != null && etag == currentEtag) return RemoteGet.NotModified(currentEtag)
            return RemoteGet.Ok(bytes.copyOf(), currentEtag)
        }

        override fun put(
            path: String,
            bytes: ByteArray,
            ifMatch: String?,
            contentType: String,
            timeoutMs: Int,
        ): String? {
            requestCount++
            if (failAtomic?.invoke(path) == true) throw SyncException("模拟网络失败")
            if (ifMatch != null && ifMatch != etags[path]) {
                throw SyncException("云端文件已被其他设备修改", 412)
            }
            files[path] = bytes.copyOf()
            val newEtag = "\"${++counter}\""
            etags[path] = newEtag
            return newEtag
        }

        override fun putAtomic(path: String, bytes: ByteArray, overwrite: Boolean): Boolean {
            requestCount++
            if (failAtomic?.invoke(path) == true) throw SyncException("模拟网络失败")
            if (!overwrite && files.containsKey(path)) return false
            files[path] = bytes.copyOf()
            etags[path] = "\"${++counter}\""
            return true
        }

        override fun delete(path: String) {
            requestCount++
            files.remove(path)
            etags.remove(path)
        }
    }

    private companion object {
        val nodePath = "io/github/yangwa85/watertick/sync-test-${System.nanoTime()}"

        init {
            System.setProperty("watertick.sync.prefs.node", nodePath)
            Runtime.getRuntime().addShutdownHook(Thread {
                runCatching { Preferences.userRoot().node(nodePath).removeNode() }
            })
        }
    }

    private val prefs: Preferences get() = Preferences.userRoot().node(nodePath)
    private val config = SyncConfig(
        enabled = true,
        serverUrl = "https://example.test/dav/",
        username = "user",
        password = "app-password",
        passphrase = "secret-pass",
        folder = "HeShui",
    )
    private val backend = FakeBackend()
    private val databases = mutableListOf<HeShuiDatabase>()

    @BeforeTest
    fun setUp() {
        prefs.clear()
    }

    @AfterTest
    fun tearDown() {
        databases.forEach { runCatching { it.close() } }
        databases.clear()
    }

    private fun newRepository(deviceId: String): HeShuiRepository {
        prefs.clear()
        prefs.put("device_id", deviceId)
        val db = Room.inMemoryDatabaseBuilder<HeShuiDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()
        databases += db
        return HeShuiRepository(db)
    }

    private fun snapshotPrefs(): Map<String, String> =
        prefs.keys().associateWith { prefs.get(it, "") }

    private fun restorePrefs(values: Map<String, String>) {
        prefs.clear()
        values.forEach { (key, value) -> prefs.put(key, value) }
    }

    private fun engineFor(repository: HeShuiRepository, now: () -> Long): SyncEngine =
        SyncEngine(repository, now, backendFactory = { backend })

    @Test
    fun twoDevicesConvergeAndDoNotReuploadUnchangedData() = runBlocking {
        var now = 1_000_000L
        val repoA = newRepository("device-a")
        val engineA = engineFor(repoA) { now }
        val entryA = repoA.addEntry(250, "白水", occurredAt = now)
        val first = engineA.sync(config)
        assertTrue(first is SyncOutcome.Success && first.uploaded)
        val prefsA = snapshotPrefs()

        now += 10_000
        val repoB = newRepository("device-b")
        val engineB = engineFor(repoB) { now }
        val entryB = repoB.addEntry(300, "白水", occurredAt = now)
        val syncB = engineB.sync(config) as SyncOutcome.Success
        assertEquals(1, syncB.applied)
        val prefsB = snapshotPrefs()

        // A 再次同步应拉到 B 的记录，且不重复上传
        restorePrefs(prefsA)
        now += 10_000
        val syncA2 = engineA.sync(config) as SyncOutcome.Success
        assertEquals(1, syncA2.applied)
        assertTrue(!syncA2.uploaded)
        val entriesA = repoA.syncSnapshot().first
        assertTrue(entriesA.any { it.id == entryA.id })
        assertTrue(entriesA.any { it.id == entryB.id })

        // 无变化同步请求数有界（本机清单 + PROPFIND + 远端清单 304）
        val before = backend.requestCount
        val idle = engineA.sync(config) as SyncOutcome.Success
        assertEquals(0, idle.applied)
        assertTrue(!idle.uploaded)
        val delta = backend.requestCount - before
        assertTrue(delta <= 5, "无变化同步请求数过多：$delta")

        // B 也能拿到 A 的后续记录，且提醒标记只走小文件
        restorePrefs(prefsB)
        val mark = ReminderMark(slotKey = now, deviceId = "device-b", shownAtEpochMs = now)
        assertTrue(engineB.publishReminderMark(config, mark))
        assertEquals(mark, engineFor(repoB) { now }.fetchRemoteMark(config))

        // 离线并发编辑同一记录：两端最终一致
        restorePrefs(prefsA)
        now += 10_000
        repoA.updateEntry(entryA.id, 400, "白水", occurredAt = entryA.occurredAt)
        engineA.sync(config)
        restorePrefs(prefsB)
        now += 20_000
        repoB.updateEntry(entryA.id, 500, "白水", occurredAt = entryA.occurredAt)
        engineB.sync(config)
        restorePrefs(prefsA)
        now += 30_000
        engineA.sync(config)
        val finalA = repoA.syncSnapshot().first.first { it.id == entryA.id }
        restorePrefs(prefsB)
        engineB.sync(config)
        val finalB = repoB.syncSnapshot().first.first { it.id == entryA.id }
        assertEquals(finalA.amountMl, finalB.amountMl)
        assertEquals(500, finalA.amountMl)
    }

    @Test
    fun legacySingleFileIsImportedAndMarkedWithoutUserAction() = runBlocking {
        var now = 2_000_000L
        val repo = newRepository("device-legacy")
        val engine = engineFor(repo) { now }
        val key = SyncCrypto.deriveKey(config.passphrase)
        val legacyEntry = WaterEntryEntity(
            id = "legacy-1",
            amountMl = 200,
            drinkType = "白水",
            occurredAt = 1_500_000L,
            createdAt = 1_500_000L,
            updatedAt = 1_500_000L,
            source = "本机",
        )
        val legacyPayload = SyncPayload(
            deviceId = "old-device",
            producedAtEpochMs = 1_600_000L,
            entries = listOf(legacyEntry),
            settings = emptyList(),
        )
        val legacyBytes = SyncCrypto.encryptLegacy(
            key,
            SyncJson.encodeToString(SyncPayload.serializer(), legacyPayload).encodeToByteArray(),
        )
        backend.files["heshui-sync-v1.bin"] = legacyBytes
        backend.etags["heshui-sync-v1.bin"] = "\"legacy-1\""

        val outcome = engine.sync(config)
        assertTrue(outcome is SyncOutcome.Success, "迁移同步失败：$outcome")
        val entries = repo.syncSnapshot().first
        assertTrue(entries.any { it.id == "legacy-1" })

        // 旧文件位置已写入升级标记，旧客户端解密后无法解析为业务数据，不会覆盖
        val markerPlain = SyncCrypto.decrypt(key, backend.files["heshui-sync-v1.bin"]!!)
        assertNotNull(markerPlain)
        val marker = SyncJson.decodeFromString(LegacyUpgradeMarker.serializer(), markerPlain.decodeToString())
        assertTrue(marker.upgradeRequired)

        // 再次同步不应重复导入或报错
        now += 10_000
        val second = engine.sync(config) as SyncOutcome.Success
        assertEquals(0, second.applied)
    }

    @Test
    fun crashDuringManifestPublishRecoversWithoutLosingData() = runBlocking {
        var now = 3_000_000L
        val repo = newRepository("device-crash")
        val engine = engineFor(repo) { now }
        val entry = repo.addEntry(150, "白水", occurredAt = now)
        backend.failAtomic = { it.endsWith("/manifest.json") }
        val failed = engine.sync(config)
        assertTrue(failed is SyncOutcome.Failure)

        backend.failAtomic = null
        now += 10_000
        val retried = engine.sync(config)
        assertTrue(retried is SyncOutcome.Success, "恢复同步失败：$retried")
        val manifestPath = SyncLayout.manifestPath("device-crash")
        assertNotNull(backend.files[manifestPath])
        val manifest = SyncJson.decodeFromString(
            DeviceManifest.serializer(),
            backend.files[manifestPath]!!.decodeToString(),
        )
        assertTrue(manifest.latestSequence >= 1)
        assertTrue(repo.syncSnapshot().first.any { it.id == entry.id })

        // 恢复后再次同步不重复上传
        now += 10_000
        val idle = engine.sync(config) as SyncOutcome.Success
        assertTrue(!idle.uploaded)
    }

    @Test
    fun settingsConflictIsDetectedAndReminderMarkStaysLocal() = runBlocking {
        var now = 4_000_000L
        val repoA = newRepository("device-a")
        val engineA = engineFor(repoA) { now }
        repoA.setDailyGoal(2000)
        engineA.sync(config)
        val prefsA = snapshotPrefs()

        val repoB = newRepository("device-b")
        val engineB = engineFor(repoB) { now }
        engineB.sync(config)
        val prefsB = snapshotPrefs()

        // 两端离线修改同一设置：B 后改，A 先改；A 同步时会被 B 覆盖并提示冲突
        restorePrefs(prefsA)
        now += 1_000
        repoA.setDailyGoal(1800)
        restorePrefs(prefsB)
        now += 2_000
        repoB.setDailyGoal(2500)
        engineB.sync(config)
        restorePrefs(prefsA)
        now += 3_000
        val outcome = engineA.sync(config) as SyncOutcome.Success
        assertTrue(outcome.conflicts.any { it.contains("每日目标") }, "未检测到设置冲突：${outcome.conflicts}")
        assertEquals(2500, repoA.dailyGoal.first())

        // 提醒标记不进入设置同步，只通过独立小文件传播
        val mark = ReminderMark(slotKey = now, deviceId = "device-a", shownAtEpochMs = now)
        repoA.saveReminderMark(mark)
        assertTrue(engineA.sync(config) is SyncOutcome.Success)
        restorePrefs(prefsB)
        engineB.sync(config)
        val remoteMark = repoB.syncSnapshot().second.none { it.key == io.github.yangwa85.watertick.reminder.ReminderMarkCodec.SETTING_KEY }
        assertTrue(remoteMark)
    }

    @Test
    fun sanitizeSyncErrorMessageHidesLongPreferenceValue() {
        val raw = "Value too long: " + "{\"packs\":[]}".repeat(1000)
        assertEquals("本地同步缓存异常，已自动清理，请重新点击同步", sanitizeSyncErrorMessage(raw))
        assertEquals("同步失败", sanitizeSyncErrorMessage("   "))
        val long = "x".repeat(400)
        assertEquals(241, sanitizeSyncErrorMessage(long).length)
    }
}
