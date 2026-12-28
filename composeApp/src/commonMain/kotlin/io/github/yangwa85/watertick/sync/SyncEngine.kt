package io.github.yangwa85.watertick.sync

import io.github.yangwa85.watertick.data.AppSettingEntity
import io.github.yangwa85.watertick.data.HeShuiRepository
import io.github.yangwa85.watertick.data.SettingKeys
import io.github.yangwa85.watertick.data.SettingOverwrite
import io.github.yangwa85.watertick.data.SyncCursorEntity
import io.github.yangwa85.watertick.data.SyncOutboxEntity
import io.github.yangwa85.watertick.data.WaterEntryEntity
import io.github.yangwa85.watertick.reminder.ReminderMark
import io.github.yangwa85.watertick.reminder.ReminderMarkCodec
import kotlinx.coroutines.sync.Mutex
import kotlinx.datetime.Clock
import kotlinx.serialization.encodeToString
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 同步引擎：每台设备只写自己的目录，上传不可变变更包与清单；
 * 其他设备按游标增量拉取，定期把变更包压缩成快照，控制流量与云端文件数。
 * 旧版单文件会在首次同步时自动导入并写入升级标记，用户无需手动操作。
 */
class SyncEngine(
    private val repository: HeShuiRepository,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val backendFactory: (SyncConfig) -> SyncBackend = { WebDavSyncBackend(it) },
) {
    suspend fun sync(config: SyncConfig): SyncOutcome {
        config.missingField?.let { return SyncOutcome.Failure("请先填写$it") }
        if (!GLOBAL_SYNC_MUTEX.tryLock()) return SyncOutcome.Failure("正在同步，请稍候")
        return try {
            syncLocked(config)
        } catch (error: SyncException) {
            SyncOutcome.Failure(sanitizeSyncErrorMessage(error.message ?: "同步失败"))
        } catch (error: Throwable) {
            SyncOutcome.Failure(sanitizeSyncErrorMessage(error.message ?: "同步失败"))
        } finally {
            GLOBAL_SYNC_MUTEX.unlock()
        }
    }

    /** 后台写入后尽力同步一次，未开启同步时直接跳过 */
    suspend fun syncIfEnabled(): SyncOutcome? {
        val config = SyncPreferences.readConfig()
        if (!config.enabled || !config.isConfigured) return null
        return runCatching { sync(config) }.getOrNull()
    }

    private suspend fun syncLocked(config: SyncConfig): SyncOutcome {
        val backend = backendFactory(config)
        val key = SyncCrypto.deriveKey(config.passphrase)
        val deviceId = SyncPreferences.readDeviceId()
        val clock = HlcClock(deviceId, now)

        ensureDirectories(backend, config, deviceId)

        // 旧版单文件自动迁移：先导入旧数据，再在新协议里发布基线快照
        migrateLegacyFile(backend, key)

        val ownState = loadOwnManifest(backend, deviceId)

        val pull = pullRemote(backend, key, deviceId, clock)

        val push = pushLocal(backend, key, deviceId, clock, ownState)

        mergeDeviceCache(pull.devices, deviceId)

        val conflicts = detectConflicts(pull.overwrittenSettings)
        updateSyncedHashes()

        return SyncOutcome.Success(
            uploaded = push.uploadedContent,
            applied = pull.appliedCount,
            conflicts = conflicts,
        )
    }

    private fun ensureDirectories(backend: SyncBackend, config: SyncConfig, deviceId: String) {
        val marker = "$deviceId|${config.serverUrl.trim()}|${config.folder.trim()}"
        if (SyncPreferences.readMeta(SyncMetaKeys.DIRS_ENSURED) == marker) return
        backend.ensureDeviceDirs(deviceId)
        SyncPreferences.writeMeta(SyncMetaKeys.DIRS_ENSURED, marker)
    }

    // ---- 旧版单文件迁移 ----

    private suspend fun migrateLegacyFile(backend: SyncBackend, key: ByteArray) {
        repeat(MAX_MIGRATION_ATTEMPTS) {
            val knownEtag = SyncPreferences.readMeta(SyncMetaKeys.LEGACY_IMPORTED_ETAG)?.takeIf { it.isNotBlank() }
            val result = backend.get(SyncLayout.legacyFilePath(), etag = knownEtag)
            when (result) {
                is RemoteGet.NotModified, is RemoteGet.Missing -> return
                is RemoteGet.Ok -> {
                    val plain = SyncCrypto.decrypt(key, result.bytes)
                        ?: throw SyncException("同步密码不正确，或云端文件已损坏")
                    val text = plain.decodeToString()
                    val marker = runCatching {
                        SyncJson.decodeFromString(LegacyUpgradeMarker.serializer(), text)
                    }.getOrNull()
                    if (marker != null) {
                        SyncPreferences.writeMeta(SyncMetaKeys.LEGACY_IMPORTED_ETAG, result.etag.orEmpty())
                        return
                    }
                    val payload = runCatching {
                        SyncJson.decodeFromString(SyncPayload.serializer(), text)
                    }.getOrNull() ?: throw SyncException("云端数据格式无法识别，请确认各设备版本一致")
                    repository.importLegacyPayload(payload)
                    mergeDeviceCache(payload.devices, SyncPreferences.readDeviceId())
                    val markerBytes = SyncCrypto.encryptLegacy(
                        key,
                        SyncJson.encodeToString(
                            LegacyUpgradeMarker.serializer(),
                            LegacyUpgradeMarker(upgradeRequired = true, protocolVersion = 2),
                        ).encodeToByteArray(),
                    )
                    try {
                        val newEtag = backend.put(SyncLayout.legacyFilePath(), markerBytes, ifMatch = result.etag)
                        SyncPreferences.writeMeta(SyncMetaKeys.LEGACY_IMPORTED_ETAG, newEtag.orEmpty())
                        return
                    } catch (error: SyncException) {
                        if (error.code == 412) return@repeat
                        throw error
                    }
                }
            }
        }
    }

    // ---- 本机清单 ----

    private class OwnState(
        var manifest: DeviceManifest?,
        var etag: String?,
        var epoch: String,
    )

    private suspend fun loadOwnManifest(backend: SyncBackend, deviceId: String): OwnState {
        // 清单缓存只放在本机偏好里；桌面 Java Preferences 单值上限 8192 字符，
        // 包列表变长后会超过限制并抛 "Value too long"，因此缓存过长时直接放弃缓存，改用完整 GET。
        val rawCachedJson = SyncPreferences.readMeta(SyncMetaKeys.OWN_MANIFEST_JSON)
        val cachedJson = rawCachedJson
            ?.takeIf { it.length <= MAX_PREF_CACHE_CHARS }
            ?.takeIf { decodeManifest(it) != null }
        if (rawCachedJson != null && cachedJson == null) {
            SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_JSON, null)
            SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_ETAG, null)
        }
        val cachedEtag = cachedJson?.let {
            SyncPreferences.readMeta(SyncMetaKeys.OWN_MANIFEST_ETAG)?.takeIf { tag -> tag.isNotBlank() }
        }
        val result = backend.get(SyncLayout.manifestPath(deviceId), etag = cachedEtag)
        return when (result) {
            is RemoteGet.NotModified -> {
                val cached = cachedJson?.let(::decodeManifest)
                if (cached != null) {
                    OwnState(
                        manifest = cached,
                        etag = result.etag ?: cachedEtag,
                        epoch = SyncPreferences.readMeta(SyncMetaKeys.OWN_EPOCH)?.takeIf { it.isNotBlank() } ?: newUuid(),
                    )
                } else {
                    // 理论上不会走到：没有可用缓存时不带 If-None-Match，兜底再完整拉一次
                    when (val fallback = backend.get(SyncLayout.manifestPath(deviceId))) {
                        is RemoteGet.Ok -> {
                            val parsed = decodeManifest(fallback.bytes)
                                ?: throw SyncException("云端数据格式无法识别，请确认各设备版本一致")
                            cacheOwnManifest(fallback.bytes, fallback.etag, parsed.epoch)
                            OwnState(manifest = parsed, etag = fallback.etag, epoch = parsed.epoch)
                        }
                        else -> OwnState(
                            manifest = null,
                            etag = null,
                            epoch = SyncPreferences.readMeta(SyncMetaKeys.OWN_EPOCH)?.takeIf { it.isNotBlank() } ?: newUuid(),
                        )
                    }
                }
            }

            is RemoteGet.Missing -> {
                SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_JSON, null)
                SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_ETAG, null)
                // 首次同步或云端被清空：生成新的 epoch，让其他设备识别并重新从基线快照追平
                val epoch = newUuid().also { SyncPreferences.writeMeta(SyncMetaKeys.OWN_EPOCH, it) }
                OwnState(manifest = null, etag = null, epoch = epoch)
            }

            is RemoteGet.Ok -> {
                val parsed = decodeManifest(result.bytes)
                    ?: throw SyncException("云端数据格式无法识别，请确认各设备版本一致")
                cacheOwnManifest(result.bytes, result.etag, parsed.epoch)
                OwnState(manifest = parsed, etag = result.etag, epoch = parsed.epoch)
            }
        }
    }

    private fun cacheOwnManifest(bytes: ByteArray, etag: String?, epoch: String) {
        val text = bytes.decodeToString()
        if (text.length <= MAX_PREF_CACHE_CHARS) {
            SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_JSON, text)
            SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_ETAG, etag.orEmpty())
        } else {
            SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_JSON, null)
            SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_ETAG, null)
        }
        SyncPreferences.writeMeta(SyncMetaKeys.OWN_EPOCH, epoch)
    }

    // ---- 拉取 ----

    private class PullResult(
        val appliedCount: Int,
        val overwrittenSettings: List<SettingOverwrite>,
        val devices: List<SyncDevice>,
    )

    private suspend fun pullRemote(
        backend: SyncBackend,
        key: ByteArray,
        myDeviceId: String,
        clock: HlcClock,
    ): PullResult {
        val deviceIds = backend.listDeviceIds().filter { it != myDeviceId }
        var applied = 0
        val overwritten = mutableListOf<SettingOverwrite>()
        val devices = mutableListOf<SyncDevice>()
        deviceIds.forEach { deviceId ->
            val result = pullDevice(backend, key, deviceId, clock, forceManifestRefresh = false, attempt = 0)
            applied += result.appliedCount
            overwritten += result.overwrittenSettings
            result.device?.let { devices += it }
        }
        return PullResult(applied, overwritten, devices)
    }

    private class DevicePullResult(
        val appliedCount: Int,
        val overwrittenSettings: List<SettingOverwrite>,
        val device: SyncDevice?,
    )

    private suspend fun pullDevice(
        backend: SyncBackend,
        key: ByteArray,
        deviceId: String,
        clock: HlcClock,
        forceManifestRefresh: Boolean,
        attempt: Int,
    ): DevicePullResult {
        val cursor = repository.cursor(deviceId)
        val manifest: DeviceManifest
        val etag: String?
        if (!forceManifestRefresh) {
            val cachedEtag = cursor?.manifestEtag?.takeIf { it.isNotBlank() }
            when (val result = backend.get(SyncLayout.manifestPath(deviceId), etag = cachedEtag)) {
                is RemoteGet.NotModified -> {
                    val cached = cursor?.manifestJson?.let(::decodeManifest)
                        ?: return DevicePullResult(0, emptyList(), cursor?.let { cachedDevice(it) })
                    return applyDeviceManifest(backend, key, deviceId, cursor, cached, result.etag ?: cachedEtag, clock, attempt)
                }

                is RemoteGet.Missing -> return DevicePullResult(0, emptyList(), cursor?.let { cachedDevice(it) })

                is RemoteGet.Ok -> {
                    manifest = decodeManifest(result.bytes)
                        ?: throw SyncException("云端数据格式无法识别，请确认各设备版本一致")
                    etag = result.etag
                }
            }
        } else {
            val result = backend.get(SyncLayout.manifestPath(deviceId))
            if (result !is RemoteGet.Ok) return DevicePullResult(0, emptyList(), cursor?.let { cachedDevice(it) })
            manifest = decodeManifest(result.bytes)
                ?: throw SyncException("云端数据格式无法识别，请确认各设备版本一致")
            etag = result.etag
        }
        return applyDeviceManifest(backend, key, deviceId, cursor, manifest, etag, clock, attempt)
    }

    private suspend fun applyDeviceManifest(
        backend: SyncBackend,
        key: ByteArray,
        deviceId: String,
        cursor: SyncCursorEntity?,
        manifest: DeviceManifest,
        etag: String?,
        clock: HlcClock,
        attempt: Int,
    ): DevicePullResult {
        var applied = 0
        val overwritten = mutableListOf<SettingOverwrite>()
        var currentSeq = cursor?.lastAppliedSequence ?: 0L
        var epoch = cursor?.epoch
        if (epoch != manifest.epoch || manifest.latestSequence < currentSeq) {
            // 云端目录被清空重建，重新从头应用该设备的数据
            currentSeq = 0L
            epoch = manifest.epoch
        }
        val manifestJson = SyncJson.encodeToString(DeviceManifest.serializer(), manifest)
        val snapshot = manifest.snapshot
        if (snapshot != null && currentSeq < snapshot.sequence) {
            val file = backend.get(SyncLayout.snapshotPath(deviceId, snapshot.fileName))
            if (file !is RemoteGet.Ok) {
                if (attempt == 0) {
                    return pullDevice(backend, key, deviceId, clock, forceManifestRefresh = true, attempt = 1)
                }
                throw SyncException("云端同步数据不完整，请稍后重试")
            }
            if (SyncCrypto.sha256Hex(file.bytes) != snapshot.cipherSha256) {
                throw SyncException("云端文件校验失败，请稍后重试")
            }
            val pack = decryptPack(key, file.bytes)
            validatePack(pack, deviceId, snapshot.sequence)
            observePackHlc(pack, clock)
            val newCursor = SyncCursorEntity(
                deviceId = deviceId,
                lastAppliedSequence = snapshot.sequence,
                manifestEtag = etag,
                epoch = manifest.epoch,
                manifestJson = manifestJson,
                updatedAtEpochMs = now(),
            )
            val result = repository.applyRemoteBatch(pack.ops, newCursor)
            applied += result.appliedCount
            overwritten += result.overwrittenSettings
            currentSeq = snapshot.sequence
        }
        manifest.packs.sortedBy { it.sequence }.forEach { packInfo ->
            if (packInfo.sequence <= currentSeq) return@forEach
            if (packInfo.sequence != currentSeq + 1) return@forEach
            val file = backend.get(SyncLayout.packPath(deviceId, packInfo.fileName))
            if (file !is RemoteGet.Ok) {
                if (attempt == 0) {
                    return pullDevice(backend, key, deviceId, clock, forceManifestRefresh = true, attempt = 1)
                }
                throw SyncException("云端同步数据不完整，请稍后重试")
            }
            if (SyncCrypto.sha256Hex(file.bytes) != packInfo.cipherSha256) {
                throw SyncException("云端文件校验失败，请稍后重试")
            }
            val pack = decryptPack(key, file.bytes)
            validatePack(pack, deviceId, packInfo.sequence)
            observePackHlc(pack, clock)
            val newCursor = SyncCursorEntity(
                deviceId = deviceId,
                lastAppliedSequence = packInfo.sequence,
                manifestEtag = etag,
                epoch = manifest.epoch,
                manifestJson = manifestJson,
                updatedAtEpochMs = now(),
            )
            val result = repository.applyRemoteBatch(pack.ops, newCursor)
            applied += result.appliedCount
            overwritten += result.overwrittenSettings
            currentSeq = packInfo.sequence
        }
        val finalCursor = repository.cursor(deviceId)
        if (finalCursor == null ||
            finalCursor.lastAppliedSequence != currentSeq ||
            finalCursor.manifestEtag != etag ||
            finalCursor.epoch != manifest.epoch
        ) {
            repository.upsertCursor(
                SyncCursorEntity(
                    deviceId = deviceId,
                    lastAppliedSequence = currentSeq,
                    manifestEtag = etag,
                    epoch = manifest.epoch,
                    manifestJson = manifestJson,
                    updatedAtEpochMs = now(),
                ),
            )
        }
        return DevicePullResult(applied, overwritten, manifest.device)
    }

    private fun observePackHlc(pack: ChangePack, clock: HlcClock) {
        pack.ops.forEach { op ->
            Hlc.parse(op.hlc)?.let(clock::observe)
        }
    }

    private fun validatePack(pack: ChangePack, deviceId: String, sequence: Long) {
        if (pack.formatVersion > PROTOCOL_FORMAT_VERSION) {
            throw SyncException("云端数据来自更新版本的 App，请先升级后再同步")
        }
        if (pack.deviceId != deviceId || pack.sequence != sequence) {
            throw SyncException("云端文件校验失败，请稍后重试")
        }
    }

    // ---- 推送 ----

    private class PushResult(val uploadedContent: Boolean)

    private suspend fun pushLocal(
        backend: SyncBackend,
        key: ByteArray,
        deviceId: String,
        clock: HlcClock,
        ownState: OwnState,
    ): PushResult {
        var uploadedContent = false
        var manifest = ownState.manifest
        val myDevice = SyncDevice(deviceId, syncPlatformName(), now())

        // 首次同步或云端被清空：把本地现有数据作为基线快照发布
        if (manifest == null) {
            repository.backfillMissingHlc(deviceId)
            val ops = repository.buildSnapshotOps(deviceId)
            val snapshotId = newUuid()
            val sequence = 1L
            val fileName = SyncLayout.snapshotFileName(sequence, snapshotId)
            val pack = ChangePack(
                formatVersion = PROTOCOL_FORMAT_VERSION,
                packId = snapshotId,
                deviceId = deviceId,
                sequence = sequence,
                createdAtEpochMs = now(),
                ops = ops,
            )
            val (bytes, hash) = encryptPack(key, pack)
            backend.putAtomic(SyncLayout.snapshotPath(deviceId, fileName), bytes, overwrite = false)
            manifest = DeviceManifest(
                formatVersion = PROTOCOL_FORMAT_VERSION,
                device = myDevice,
                epoch = ownState.epoch,
                latestSequence = sequence,
                snapshot = ManifestSnapshot(sequence, snapshotId, fileName, hash, now()),
                packs = emptyList(),
                updatedAtEpochMs = now(),
            )
            try {
                publishManifest(backend, deviceId, manifest)
            } catch (error: Throwable) {
                // 清单没发布成功，快照对任何设备都不可见，清掉避免遗留孤儿文件
                runCatching { backend.delete(SyncLayout.snapshotPath(deviceId, fileName)) }
                throw error
            }
            ownState.etag = null
            uploadedContent = true
        }

        val pendingPackIds = mutableListOf<String>()

        // 崩溃恢复：上次已封存但清单尚未确认发布的包，用同一 packId/sequence 重传
        val sealed = repository.sealedOps()
        if (sealed.isNotEmpty()) {
            sealed.groupBy { it.packId.orEmpty() to (it.sequence ?: 0L) }.forEach { (keyPair, rows) ->
                val packId = keyPair.first
                val sequence = keyPair.second
                if (packId.isBlank() || sequence <= 0L) return@forEach
                val existing = manifest!!.packs.firstOrNull { it.packId == packId }
                if (existing != null) {
                    pendingPackIds += packId
                    return@forEach
                }
                val pack = buildPackFromOutbox(deviceId, packId, sequence, rows)
                val info = uploadPack(backend, key, deviceId, pack)
                manifest = manifest!!.copy(
                    latestSequence = maxOf(manifest.latestSequence, sequence),
                    packs = manifest.packs.filterNot { it.sequence == sequence } + info,
                )
                pendingPackIds += packId
            }
        }

        // 新的本地变更封存上传
        val pending = repository.pendingOps()
        if (pending.isNotEmpty()) {
            var latest = manifest!!.latestSequence
            splitBatches(pending).forEach { batch ->
                val sequence = latest + 1
                val packId = newUuid()
                repository.sealOps(batch.map { it.opId }, packId, sequence)
                val pack = buildPackFromOutbox(deviceId, packId, sequence, batch)
                val info = uploadPack(backend, key, deviceId, pack)
                manifest = manifest!!.copy(
                    latestSequence = sequence,
                    packs = manifest.packs + info,
                )
                latest = sequence
                pendingPackIds += packId
            }
        }

        val currentManifest = manifest!!
        val packsChanged = pendingPackIds.isNotEmpty()
        val heartbeatDue = now() - currentManifest.updatedAtEpochMs >= DEVICE_HEARTBEAT_MS
        if (packsChanged || heartbeatDue) {
            val published = currentManifest.copy(
                device = myDevice,
                updatedAtEpochMs = now(),
            )
            publishManifest(backend, deviceId, published)
            manifest = published
            ownState.etag = null
            if (packsChanged) {
                uploadedContent = true
                pendingPackIds.forEach { repository.markPackUploaded(it) }
                repository.clearUploadedOps()
            }
        }

        // 变更包达到阈值后压缩成快照并清理旧文件
        val compactResult = compactIfNeeded(backend, key, deviceId, myDevice, manifest!!)
        if (compactResult != null) {
            manifest = compactResult
            uploadedContent = true
            ownState.etag = null
        }

        return PushResult(uploadedContent)
    }

    private suspend fun uploadPack(
        backend: SyncBackend,
        key: ByteArray,
        deviceId: String,
        pack: ChangePack,
    ): ManifestPack {
        val (bytes, hash) = encryptPack(key, pack)
        val fileName = SyncLayout.packFileName(pack.sequence, pack.packId)
        val path = SyncLayout.packPath(deviceId, fileName)
        val created = backend.putAtomic(path, bytes, overwrite = false)
        val finalHash = if (created) {
            hash
        } else {
            // 上次崩溃前已上传同一包，校验远端内容后沿用其哈希
            val existing = backend.get(path)
            if (existing !is RemoteGet.Ok) throw SyncException("云端文件校验失败，请稍后重试")
            val remotePack = decryptPack(key, existing.bytes)
            validatePack(remotePack, deviceId, pack.sequence)
            if (remotePack.packId != pack.packId) throw SyncException("云端文件校验失败，请稍后重试")
            SyncCrypto.sha256Hex(existing.bytes)
        }
        return ManifestPack(
            sequence = pack.sequence,
            packId = pack.packId,
            fileName = fileName,
            cipherSha256 = finalHash,
            createdAtEpochMs = pack.createdAtEpochMs,
        )
    }

    private suspend fun publishManifest(
        backend: SyncBackend,
        deviceId: String,
        manifest: DeviceManifest,
    ) {
        val bytes = SyncJson.encodeToString(DeviceManifest.serializer(), manifest).encodeToByteArray()
        backend.putAtomic(SyncLayout.manifestPath(deviceId), bytes, overwrite = true)
        val text = bytes.decodeToString()
        if (text.length <= MAX_PREF_CACHE_CHARS) {
            SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_JSON, text)
        } else {
            SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_JSON, null)
        }
        SyncPreferences.writeMeta(SyncMetaKeys.OWN_MANIFEST_ETAG, null)
        SyncPreferences.writeMeta(SyncMetaKeys.OWN_EPOCH, manifest.epoch)
    }

    private suspend fun compactIfNeeded(
        backend: SyncBackend,
        key: ByteArray,
        deviceId: String,
        myDevice: SyncDevice,
        manifest: DeviceManifest,
    ): DeviceManifest? {
        if (manifest.packs.size < COMPACT_PACK_THRESHOLD) return null
        val sequence = manifest.latestSequence
        if (sequence <= 0L) return null
        if (manifest.snapshot?.sequence == sequence) return null

        val ops = repository.buildSnapshotOps(deviceId)
        val snapshotId = newUuid()
        val fileName = SyncLayout.snapshotFileName(sequence, snapshotId)
        val pack = ChangePack(
            formatVersion = PROTOCOL_FORMAT_VERSION,
            packId = snapshotId,
            deviceId = deviceId,
            sequence = sequence,
            createdAtEpochMs = now(),
            ops = ops,
        )
        val (bytes, hash) = encryptPack(key, pack)
        backend.putAtomic(SyncLayout.snapshotPath(deviceId, fileName), bytes, overwrite = false)
        val oldManifest = manifest
        val next = manifest.copy(
            device = myDevice,
            snapshot = ManifestSnapshot(sequence, snapshotId, fileName, hash, now()),
            packs = emptyList(),
            updatedAtEpochMs = now(),
        )
        try {
            publishManifest(backend, deviceId, next)
        } catch (error: Throwable) {
            runCatching { backend.delete(SyncLayout.snapshotPath(deviceId, fileName)) }
            throw error
        }
        // 新快照已覆盖全部历史，旧包与旧快照可以回收
        oldManifest.packs.forEach { packInfo ->
            runCatching { backend.delete(SyncLayout.packPath(deviceId, packInfo.fileName)) }
        }
        oldManifest.snapshot?.let { oldSnapshot ->
            if (oldSnapshot.fileName != fileName) {
                runCatching { backend.delete(SyncLayout.snapshotPath(deviceId, oldSnapshot.fileName)) }
            }
        }
        return next
    }

    private fun buildPackFromOutbox(
        deviceId: String,
        packId: String,
        sequence: Long,
        rows: List<SyncOutboxEntity>,
    ): ChangePack {
        val ops = rows.sortedWith(compareBy({ it.createdAtEpochMs }, { it.opId })).mapNotNull { row ->
            when (row.entityType) {
                SyncEntityTypes.ENTRY -> {
                    val entry = runCatching {
                        SyncJson.decodeFromString(WaterEntryEntity.serializer(), row.payloadJson)
                    }.getOrNull() ?: return@mapNotNull null
                    SyncOp(row.opId, row.entityType, row.entityId, row.opType, row.hlc, entry = entry)
                }

                SyncEntityTypes.SETTING -> {
                    val setting = runCatching {
                        SyncJson.decodeFromString(AppSettingEntity.serializer(), row.payloadJson)
                    }.getOrNull() ?: return@mapNotNull null
                    SyncOp(row.opId, row.entityType, row.entityId, row.opType, row.hlc, setting = setting)
                }

                else -> null
            }
        }
        return ChangePack(
            formatVersion = PROTOCOL_FORMAT_VERSION,
            packId = packId,
            deviceId = deviceId,
            sequence = sequence,
            createdAtEpochMs = rows.minOfOrNull { it.createdAtEpochMs } ?: now(),
            ops = ops,
        )
    }

    private fun splitBatches(rows: List<SyncOutboxEntity>): List<List<SyncOutboxEntity>> {
        val batches = mutableListOf<List<SyncOutboxEntity>>()
        var current = mutableListOf<SyncOutboxEntity>()
        var size = 0
        rows.forEach { row ->
            val rowSize = row.payloadJson.length + 120
            if (current.isNotEmpty() && (current.size >= MAX_OPS_PER_PACK || size + rowSize > MAX_PACK_BYTES)) {
                batches += current
                current = mutableListOf()
                size = 0
            }
            current += row
            size += rowSize
        }
        if (current.isNotEmpty()) batches += current
        return batches
    }

    // ---- 提醒标记小文件 ----

    /**
     * 提醒触发时的去重查询：只读取几百字节的标记文件。
     * 任何失败都返回 null，由调用方回退为正常提醒，保证离线时功能不受影响。
     */
    suspend fun fetchRemoteMark(config: SyncConfig): ReminderMark? {
        if (!config.isConfigured) return null
        return runCatching {
            val backend = backendFactory(config)
            val key = SyncCrypto.deriveKey(config.passphrase)
            val result = backend.get(SyncLayout.REMINDER_MARK_PATH, timeoutMs = 5_000)
            if (result !is RemoteGet.Ok) return null
            val plain = SyncCrypto.decrypt(key, result.bytes) ?: return null
            runCatching {
                SyncJson.decodeFromString(ReminderMark.serializer(), plain.decodeToString())
            }.getOrNull()
        }.getOrNull()
    }

    /** 弹出提醒后只上传标记小文件，不触发全量同步 */
    suspend fun publishReminderMark(config: SyncConfig, mark: ReminderMark): Boolean {
        if (!config.isConfigured) return false
        return runCatching {
            val backend = backendFactory(config)
            val key = SyncCrypto.deriveKey(config.passphrase)
            val bytes = SyncCrypto.encrypt(
                key,
                SyncJson.encodeToString(ReminderMark.serializer(), mark).encodeToByteArray(),
            )
            backend.put(SyncLayout.REMINDER_MARK_PATH, bytes, timeoutMs = 5_000)
            true
        }.getOrDefault(false)
    }

    // ---- 设备列表与冲突 ----

    private fun cachedDevice(cursor: SyncCursorEntity): SyncDevice? =
        cursor.manifestJson?.let(::decodeManifest)?.device

    private fun mergeDeviceCache(remoteDevices: List<SyncDevice>, myDeviceId: String) {
        val existing = SyncPreferences.readDevices()
        val all = existing + remoteDevices + SyncDevice(myDeviceId, syncPlatformName(), now())
        val cutoff = now() - DEVICE_RETENTION_MS
        val merged = all.asSequence()
            .filter { it.deviceId.isNotBlank() && it.lastSeenAtEpochMs >= cutoff }
            .groupBy { it.deviceId }
            .map { (_, list) -> list.maxBy { it.lastSeenAtEpochMs } }
            .sortedByDescending { it.lastSeenAtEpochMs }
            .take(MAX_DEVICES)
        SyncPreferences.writeDevices(merged)
    }

    private fun detectConflicts(overwritten: List<SettingOverwrite>): List<String> =
        overwritten.mapNotNull { overwrite ->
            val syncedHash = SyncPreferences.readSyncedHash(overwrite.key) ?: return@mapNotNull null
            val oldValue = if (overwrite.key == SettingKeys.REMINDER_PLAN) {
                normalizeReminderValue(overwrite.oldValue.orEmpty()) ?: return@mapNotNull null
            } else {
                overwrite.oldValue.orEmpty()
            }
            if (SyncCrypto.sha256Hex(oldValue) != syncedHash) {
                friendlySettingName(overwrite.key)
            } else {
                null
            }
        }

    private suspend fun updateSyncedHashes() {
        val settings = repository.syncSnapshot().second
        normalizeForCloud(settings).forEach { row ->
            if (row.key == SettingKeys.DAILY_GOAL || row.key == SettingKeys.REMINDER_PLAN) {
                SyncPreferences.writeSyncedHash(row.key, SyncCrypto.sha256Hex(row.value))
            }
        }
    }

    private fun friendlySettingName(key: String): String = when (key) {
        SettingKeys.REMINDER_PLAN -> "提醒计划"
        SettingKeys.DAILY_GOAL -> "每日目标"
        else -> "设置"
    }

    // ---- 编解码 ----

    private fun encryptPack(key: ByteArray, pack: ChangePack): Pair<ByteArray, String> {
        val plain = SyncJson.encodeToString(ChangePack.serializer(), pack).encodeToByteArray()
        val bytes = SyncCrypto.encrypt(key, plain)
        return bytes to SyncCrypto.sha256Hex(bytes)
    }

    private fun decryptPack(key: ByteArray, bytes: ByteArray): ChangePack {
        val plain = SyncCrypto.decrypt(key, bytes)
            ?: throw SyncException("同步密码不正确，或云端文件已损坏")
        return runCatching {
            SyncJson.decodeFromString(ChangePack.serializer(), plain.decodeToString())
        }.getOrNull() ?: throw SyncException("云端数据格式无法识别，请确认各设备版本一致")
    }

    private fun decodeManifest(bytes: ByteArray): DeviceManifest? = runCatching {
        SyncJson.decodeFromString(DeviceManifest.serializer(), bytes.decodeToString())
    }.getOrNull()?.takeIf { it.formatVersion <= PROTOCOL_FORMAT_VERSION }

    private fun decodeManifest(raw: String): DeviceManifest? = runCatching {
        SyncJson.decodeFromString(DeviceManifest.serializer(), raw)
    }.getOrNull()?.takeIf { it.formatVersion <= PROTOCOL_FORMAT_VERSION }

    @OptIn(ExperimentalUuidApi::class)
    private fun newUuid(): String = Uuid.random().toString()

    private companion object {
        val GLOBAL_SYNC_MUTEX = Mutex()
        const val PROTOCOL_FORMAT_VERSION = 1
        const val MAX_MIGRATION_ATTEMPTS = 3
        const val MAX_OPS_PER_PACK = 200
        const val MAX_PACK_BYTES = 200_000
        const val COMPACT_PACK_THRESHOLD = 24
        const val MAX_DEVICES = 20
        const val DEVICE_HEARTBEAT_MS = 30L * 60 * 1000
        const val DEVICE_RETENTION_MS = 90L * 24 * 60 * 60 * 1000
        const val MAX_PREF_CACHE_CHARS = 6_000
    }
}

private const val MAX_ERROR_CHARS = 240

/** 避免把超长异常（例如 Preferences 的 "Value too long" 整段值）直接显示到界面导致卡死 */
internal fun sanitizeSyncErrorMessage(raw: String): String {
    val trimmed = raw.trim()
    return when {
        trimmed.isEmpty() -> "同步失败"
        trimmed.contains("Value too long", ignoreCase = true) ||
            (trimmed.contains("文件名") && trimmed.contains("太长")) ->
            "本地同步缓存异常，已自动清理，请重新点击同步"
        trimmed.length > MAX_ERROR_CHARS -> trimmed.take(MAX_ERROR_CHARS) + "…"
        else -> trimmed
    }
}
