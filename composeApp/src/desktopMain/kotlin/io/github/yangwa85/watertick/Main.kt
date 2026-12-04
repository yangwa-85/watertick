package io.github.yangwa85.watertick

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.yangwa85.watertick.reminder.DesktopReminderTray
import kotlinx.coroutines.delay
import java.awt.Desktop
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Frame
import java.awt.desktop.AppReopenedListener
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    preferSoftwareRenderingOnWindows()
    // 开机自启动时静默进托盘，不弹窗口打断用户
    val startInTray = args.any { it.equals("--autostart", ignoreCase = true) }

    // 单实例：已有实例在跑就请它把窗口顶到前面，本进程直接退出。
    // 静默启动时不抢焦点，避免开机瞬间凭空弹出窗口。
    if (!SingleInstance.acquire(requestForeground = !startInTray)) {
        exitProcess(0)
    }
    // 便携版可能被挪过目录，启动项里存的绝对路径会失效，这里按当前位置重写
    runCatching { AutoStart.reconcile() }

    launchApp(startInTray)
}

/**
 * Windows 上默认改用 Skia 软件渲染。
 *
 * Skiko 默认走 Direct3D，纹理和交换链的显存都算在进程私有内存里且不归还：
 * 实测首页水面动画可见时私有内存从 195MB 涨到 430MB，驻留 6 小时后到 1.1GB
 * （其中 768MB 是 D3D 的写合并内存），托盘里闲置也不会回落。
 * 换软件渲染后同样的动画只占 ~140MB，CPU 约 5%（10fps 小面积重绘），完全够用。
 *
 * 显式传了 skiko.renderApi 时一律尊重，方便排查问题或在高配机器上换回 D3D。
 */
private fun preferSoftwareRenderingOnWindows() {
    if (System.getProperty("skiko.renderApi") != null) return
    if (!System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)) return
    System.setProperty("skiko.renderApi", "SOFTWARE")
}

private fun launchApp(startInTray: Boolean) = application {
    val previewDestination = System.getenv("HESHUI_PREVIEW_TAB")
        ?.uppercase()
        ?.let { name -> Destination.entries.firstOrNull { it.name == name } }
        ?: Destination.TODAY

    DesktopReminderTray.ensure()
    // 部分 Linux 桌面没有系统托盘；此时隐藏窗口会让用户再也找不到入口。
    // 没有托盘时关闭窗口直接退出，--autostart 启动也强制把窗口显示出来。
    val trayActive = remember { DesktopReminderTray.isActive() }
    var windowVisible by remember { mutableStateOf(!startInTray || !trayActive) }
    // 同步给主页：收进托盘后停掉水面动画，避免后台空转累积内存
    LaunchedEffect(windowVisible) { WindowVisibility.setVisible(windowVisible) }
    // 托盘请求计数：每次点托盘 +1，触发窗口置前/取焦点
    var restoreRequest by remember { mutableIntStateOf(0) }
    // 托盘「记录喝水…」计数：+1 时让主界面打开录入弹窗
    var openRecordRequest by remember { mutableIntStateOf(0) }
    // 提醒：桌面端一律走独立置顶窗口（应用内弹框意义不大，切到前台才发现已经错过提醒）
    var showReminderOverlay by remember { mutableStateOf(false) }
    // 全屏提醒窗口首次需要时再创建，之后复用，避免反复创建 Skiko 表面
    var reminderOverlayCreated by remember { mutableStateOf(false) }
    var reminderMessage by remember { mutableStateOf("") }

    // 到点/预览共用的分发入口
    fun fireReminder(message: String) {
        reminderMessage = message
        showReminderOverlay = true
        reminderOverlayCreated = true
    }

    // 供设置页「预览提醒效果」调用，走和真实提醒完全相同的链路
    val previewReminder = { fireReminder("这是一条预览提醒 · 点水量即可记一笔") }

    LaunchedEffect(Unit) {
        DesktopReminderTray.setHandlers(
            openWindow = {
                windowVisible = true
                restoreRequest++
            },
            openRecord = {
                // 和打开窗口一样先置前，再让主界面弹出录入页
                windowVisible = true
                restoreRequest++
                openRecordRequest++
            },
            onReminder = { message ->
                // 调度器在后台线程触发，切回 EDT 再改 Compose 状态
                SwingUtilities.invokeLater { fireReminder(message) }
            },
            exitApp = {
                DesktopReminderTray.shutdown()
                exitApplication()
            },
        )
        // 重复双击时，后来的实例会请求这里把窗口顶到前面
        SingleInstance.onShowRequested = {
            SwingUtilities.invokeLater {
                windowVisible = true
                restoreRequest++
            }
        }
        // macOS：窗口收进托盘后，点 Dock 图标只会激活应用（左上角出现应用名），
        // Compose 不会自动把隐藏的窗口叫回来；接住系统的 reopen 事件手动恢复。
        if (System.getProperty("os.name").orEmpty().startsWith("Mac", ignoreCase = true)) {
            runCatching {
                Desktop.getDesktop().addAppEventListener(
                    AppReopenedListener {
                        SwingUtilities.invokeLater {
                            windowVisible = true
                            restoreRequest++
                        }
                    },
                )
            }
        }
    }

    // 首次打开的窗口尺寸：宽屏默认更容易放下侧边导航和弹窗，但要按屏幕大小收敛
    val initialWindowSize = remember {
        val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val scale = runCatching {
            GraphicsEnvironment.getLocalGraphicsEnvironment()
                .defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX
        }.getOrDefault(1.0)
        val width = (minOf(1024, bounds.width - 80).coerceAtLeast(680) / scale).dp
        val height = (minOf(680, bounds.height - 80).coerceAtLeast(460) / scale).dp
        width to height
    }

    Window(
        // 有托盘时关掉窗口也不退出，收进托盘继续按计划提醒；
        // 没有托盘（少数 Linux 桌面）则直接退出，避免窗口藏起来后无法找回
        onCloseRequest = {
            if (trayActive) {
                windowVisible = false
            } else {
                DesktopReminderTray.shutdown()
                exitApplication()
            }
        },
        visible = windowVisible,
        title = "喝水时刻 · WaterTick",
        // 标题栏 / 任务栏图标与安装包图标保持一致（安装包图标由 build.gradle.kts 指定）
        icon = painterResource("watertick.png"),
        state = rememberWindowState(width = initialWindowSize.first, height = initialWindowSize.second),
    ) {
        // WindowScope 里的 window 就是底层 ComposeWindow（java.awt.Frame）
        val awtWindow = window
        LaunchedEffect(Unit) {
            // 窗口被拖得过小时，弹窗和表单会挤到不可用；给一个下限
            awtWindow.minimumSize = Dimension(680, 460)
        }
        LaunchedEffect(restoreRequest) {
            if (restoreRequest == 0) return@LaunchedEffect
            // LaunchedEffect 已运行在 EDT，直接操作原生窗口。
            // 等 visible=true 的重组真正应用后再置前。
            delay(60)
            awtWindow.isVisible = true
            if (awtWindow.state == Frame.ICONIFIED) {
                awtWindow.state = Frame.NORMAL
            }
            // Windows 的 foreground lock 会拦截单纯的 toFront()：
            // 临时置顶强制窗口上浮，拿到焦点后再取消。
            // finally 兜底：连续点击导致协程取消时也必须恢复，否则窗口会一直悬在最上层。
            try {
                awtWindow.isAlwaysOnTop = true
                awtWindow.toFront()
                awtWindow.requestFocus()
                delay(120)
            } finally {
                awtWindow.isAlwaysOnTop = false
            }
        }
        App(
            initialDestination = previewDestination,
            openRecordRequest = openRecordRequest,
            reminderRequest = 0,
            reminderMessage = reminderMessage,
            reminderOverlayVisible = showReminderOverlay,
            onPreviewReminder = previewReminder,
        )
    }

    // 独立全屏窗口：首次显示时创建，关闭后隐藏并复用
    if (reminderOverlayCreated) {
        ReminderOverlayWindow(
            visible = showReminderOverlay,
            message = reminderMessage,
            onDismiss = { showReminderOverlay = false },
        )
    }
}
