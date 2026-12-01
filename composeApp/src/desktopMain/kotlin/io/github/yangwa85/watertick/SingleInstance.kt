package io.github.yangwa85.watertick

import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileLock
import kotlin.concurrent.thread

/**
 * 单实例保护。
 *
 * 两个文件分工，别合并：
 * - `.instance.lock` 用 FileLock 独占，只负责判定「谁才是主实例」。
 *   Windows 上文件锁是强制的，被锁住的区域连读都会失败，所以里面不能存数据。
 * - `.instance.port` 存主实例的本地回环端口，无锁，供后来的实例读取。
 *
 * 后来的实例拿不到锁时，连上主实例的端口发一条请求，让主实例把窗口顶到前面，然后自己退出。
 *
 * 没有这层保护时，重复双击会出现多个实例各自跑提醒调度器：
 * 同一时刻弹多次提醒，还会并发写同一个 SQLite 库。
 */
object SingleInstance {
    private const val CONNECT_TIMEOUT_MS = 600
    private const val PORT_READ_RETRY = 8
    private const val PORT_READ_INTERVAL_MS = 150L

    /** 收到其它实例的置前请求。由界面层设置，回调在非 UI 线程触发。 */
    @Volatile
    var onShowRequested: (() -> Unit)? = null

    // 全程持有引用：锁被回收就等于放弃单实例保护
    private var lockRaf: RandomAccessFile? = null
    private var lock: FileLock? = null
    private var server: ServerSocket? = null

    private fun dataDir(): File {
        val dir = File(System.getProperty("user.home"), ".heshui")
        dir.mkdirs()
        return dir
    }

    private fun lockFile(): File = File(dataDir(), ".instance.lock")

    private fun portFile(): File = File(dataDir(), ".instance.port")

    /**
     * 尝试成为唯一实例。
     *
     * @param requestForeground 已有实例在跑时，是否请求它把窗口顶到前面。
     *   开机自启传 false，避免登录瞬间凭空弹出一个窗口。
     * @return true 表示本进程是主实例，可以继续启动界面；false 表示应立即退出。
     */
    @Synchronized
    fun acquire(requestForeground: Boolean = true): Boolean {
        val raf = try {
            RandomAccessFile(lockFile(), "rw")
        } catch (_: Throwable) {
            // 锁文件不可用时不阻断启动：宁可多开，也别开不起来
            return true
        }
        val acquired = try {
            raf.channel.tryLock()
        } catch (_: Throwable) {
            null
        }
        if (acquired == null) {
            runCatching { raf.close() }
            if (requestForeground) notifyExisting()
            return false
        }
        lockRaf = raf
        lock = acquired
        startListener()
        return true
    }

    private fun startListener() {
        val socket = try {
            ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        } catch (_: Throwable) {
            // 监听失败不影响单实例语义，只是后来的实例没法把窗口顶起来
            return
        }
        server = socket
        runCatching { portFile().writeText(socket.localPort.toString()) }
        thread(isDaemon = true, name = "heshui-single-instance") {
            while (!socket.isClosed) {
                try {
                    socket.accept().use { connection ->
                        runCatching { connection.getInputStream().readBytes() }
                        onShowRequested?.invoke()
                    }
                } catch (_: Throwable) {
                    if (socket.isClosed) return@thread
                }
            }
        }
    }

    private fun notifyExisting() {
        val port = awaitPort() ?: return
        repeat(2) { attempt ->
            try {
                Socket().use { socket ->
                    socket.connect(
                        InetSocketAddress(InetAddress.getLoopbackAddress(), port),
                        CONNECT_TIMEOUT_MS,
                    )
                    socket.getOutputStream().apply {
                        write("show\n".toByteArray(Charsets.US_ASCII))
                        flush()
                    }
                }
                return
            } catch (_: Throwable) {
                // 主实例可能正处在启动过程中，稍等再试一次
                if (attempt == 1) return
                Thread.sleep(150)
            }
        }
    }

    /** 主实例写完端口前，后到的实例可能读到空文件，所以这里短暂重试 */
    private fun awaitPort(): Int? {
        repeat(PORT_READ_RETRY) {
            val port = runCatching { portFile().readText().trim().toIntOrNull() }.getOrNull()
            if (port != null && port > 0) return port
            Thread.sleep(PORT_READ_INTERVAL_MS)
        }
        return null
    }
}
