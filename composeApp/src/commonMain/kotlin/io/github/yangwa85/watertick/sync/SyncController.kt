package io.github.yangwa85.watertick.sync

import io.github.yangwa85.watertick.data.HeShuiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * 同步的调度与状态。
 * - App 启动时如果已开启就同步一次；
 * - 本地写入后延迟 2.5 秒合并，避免连续记录触发多次上传；
 * - 手动同步、保存配置后立即同步。
 */
class SyncController(
    private val repository: HeShuiRepository,
    private val scope: CoroutineScope,
) {
    private val engine = SyncEngine(repository)
    private val mutex = Mutex()
    private val _status = MutableStateFlow(loadStatus())
    val status: StateFlow<SyncUiState> = _status.asStateFlow()
    private var debounceJob: Job? = null

    fun config(): SyncConfig = SyncPreferences.readConfig()

    fun refreshStatus() {
        _status.value = loadStatus()
    }

    fun syncOnStart() {
        val config = SyncPreferences.readConfig()
        if (config.enabled && config.isConfigured) {
            scope.launch { runSync(config) }
        }
    }

    fun onLocalChange() {
        val config = SyncPreferences.readConfig()
        if (!config.enabled || !config.isConfigured) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(AUTO_SYNC_DELAY_MS)
            runSync(config)
        }
    }

    fun saveConfig(config: SyncConfig) {
        val previous = SyncPreferences.readConfig()
        SyncPreferences.writeConfig(config)
        debounceJob?.cancel()
        val targetChanged = previous.serverUrl.trim() != config.serverUrl.trim() ||
            previous.username.trim() != config.username.trim() ||
            previous.folder.trim() != config.folder.trim()
        _status.value = loadStatus()
        if (config.enabled && config.isConfigured) {
            scope.launch {
                if (targetChanged) {
                    // 换了云端目标：旧目录的游标与清单不再适用，保留本地数据与待同步操作
                    repository.resetSyncState()
                }
                runSync(config)
            }
        }
    }

    suspend fun syncNow(): SyncOutcome = runSync(SyncPreferences.readConfig())

    private suspend fun runSync(config: SyncConfig): SyncOutcome {
        if (!config.enabled) {
            _status.value = SyncUiState(
                phase = SyncPhase.DISABLED,
                lastSyncAtEpochMs = lastSyncAt(),
                conflictNotice = conflictNotice(),
                devices = SyncPreferences.readDevices(),
                clockOffsetMs = SyncPreferences.readClockOffsetMs(),
            )
            return SyncOutcome.Failure("同步未开启")
        }
        if (!config.isConfigured) {
            val message = "请先填写${config.missingField ?: "同步信息"}"
            SyncPreferences.writeLastError(message)
            _status.value = SyncUiState(
                phase = SyncPhase.FAILED,
                lastSyncAtEpochMs = lastSyncAt(),
                message = message,
                conflictNotice = conflictNotice(),
                devices = SyncPreferences.readDevices(),
                clockOffsetMs = SyncPreferences.readClockOffsetMs(),
            )
            return SyncOutcome.Failure(message)
        }
        if (!mutex.tryLock()) {
            return SyncOutcome.Failure("正在同步，请稍候")
        }
        return try {
            _status.value = _status.value.copy(phase = SyncPhase.SYNCING, message = null)
            // HTTP 是阻塞调用，必须离开主线程，否则 Android 会抛 NetworkOnMainThreadException
            when (val outcome = withContext(Dispatchers.Default) { engine.sync(config) }) {
                is SyncOutcome.Success -> {
                    val at = Clock.System.now().toEpochMilliseconds()
                    SyncPreferences.writeLastSyncAt(at)
                    SyncPreferences.writeLastError(null)
                    val notice = outcome.conflicts.takeIf { it.isNotEmpty() }?.let { names ->
                        conflictNotice(names, at)
                    }
                    SyncPreferences.writeConflictNotice(notice)
                    _status.value = SyncUiState(
                        phase = SyncPhase.IDLE,
                        lastSyncAtEpochMs = at,
                        conflictNotice = notice,
                        devices = SyncPreferences.readDevices(),
                        clockOffsetMs = SyncPreferences.readClockOffsetMs(),
                    )
                    outcome
                }

                is SyncOutcome.Failure -> {
                    val message = sanitizeSyncErrorMessage(outcome.message)
                    SyncPreferences.writeLastError(message)
                    _status.value = SyncUiState(
                        phase = SyncPhase.FAILED,
                        lastSyncAtEpochMs = lastSyncAt(),
                        message = message,
                        conflictNotice = conflictNotice(),
                        devices = SyncPreferences.readDevices(),
                        clockOffsetMs = SyncPreferences.readClockOffsetMs(),
                    )
                    outcome
                }
            }
        } catch (error: CancellationException) {
            // 页面/作用域取消时不能把状态永久留在“同步中”
            _status.value = loadStatus()
            throw error
        } catch (error: Throwable) {
            val message = sanitizeSyncErrorMessage(error.message ?: "同步失败")
            runCatching { SyncPreferences.writeLastError(message) }
            _status.value = SyncUiState(
                phase = SyncPhase.FAILED,
                lastSyncAtEpochMs = lastSyncAt(),
                message = message,
                conflictNotice = conflictNotice(),
                devices = SyncPreferences.readDevices(),
                clockOffsetMs = SyncPreferences.readClockOffsetMs(),
            )
            SyncOutcome.Failure(message)
        } finally {
            mutex.unlock()
        }
    }

    private fun lastSyncAt(): Long? = SyncPreferences.readLastSyncAt().takeIf { it > 0 }

    private fun conflictNotice(): String? = SyncPreferences.readConflictNotice()

    private fun conflictNotice(names: List<String>, at: Long): String =
        "同步冲突（${formatTime(at)}）：你在本机修改过的${names.joinToString("、")}已被其他设备的修改覆盖"

    private fun formatTime(epochMs: Long): String {
        val time = Instant.fromEpochMilliseconds(epochMs)
            .toLocalDateTime(TimeZone.currentSystemDefault())
        val hour = time.hour.toString().padStart(2, '0')
        val minute = time.minute.toString().padStart(2, '0')
        return "$hour:$minute"
    }

    private fun loadStatus(): SyncUiState {
        val config = SyncPreferences.readConfig()
        val devices = SyncPreferences.readDevices()
        val clockOffsetMs = SyncPreferences.readClockOffsetMs()
        if (!config.enabled) {
            return SyncUiState(
                phase = SyncPhase.DISABLED,
                lastSyncAtEpochMs = lastSyncAt(),
                conflictNotice = conflictNotice(),
                devices = devices,
                clockOffsetMs = clockOffsetMs,
            )
        }
        val error = SyncPreferences.readLastError()
        return if (error != null) {
            SyncUiState(
                phase = SyncPhase.FAILED,
                lastSyncAtEpochMs = lastSyncAt(),
                message = error,
                conflictNotice = conflictNotice(),
                devices = devices,
                clockOffsetMs = clockOffsetMs,
            )
        } else {
            SyncUiState(
                phase = SyncPhase.IDLE,
                lastSyncAtEpochMs = lastSyncAt(),
                conflictNotice = conflictNotice(),
                devices = devices,
                clockOffsetMs = clockOffsetMs,
            )
        }
    }

    private companion object {
        const val AUTO_SYNC_DELAY_MS = 2500L
    }
}
