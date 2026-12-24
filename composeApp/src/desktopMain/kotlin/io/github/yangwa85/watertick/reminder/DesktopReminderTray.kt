package io.github.yangwa85.watertick.reminder

import io.github.yangwa85.watertick.data.AppContainer
import java.awt.AWTEvent
import java.awt.AlphaComposite
import java.awt.Color
import java.awt.Font
import java.awt.FontMetrics
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.Window
import java.awt.event.AWTEventListener
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.swing.JComponent
import javax.swing.JWindow
import javax.swing.SwingUtilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

object DesktopReminderTray {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trayIcon: TrayIcon? = null
    private var menu: TrayMenu? = null
    private var lastDismissAt = 0L
    private var onOpenWindow: (() -> Unit)? = null
    private var onOpenRecord: (() -> Unit)? = null
    private var onExitApp: (() -> Unit)? = null
    private var onReminder: ((String) -> Unit)? = null

    /** 由窗口层注入：托盘菜单打开窗口 / 打开录入弹窗 / 真正退出 / 到点弹出录入页 */
    fun setHandlers(
        openWindow: () -> Unit,
        exitApp: () -> Unit,
        onReminder: (String) -> Unit = {},
        openRecord: () -> Unit = {},
    ) {
        this.onOpenWindow = openWindow
        this.onOpenRecord = openRecord
        this.onExitApp = exitApp
        this.onReminder = onReminder
    }

    /** 到点提醒：直接把录入页推到前台，不走系统通知 */
    fun requestReminder(message: String) {
        onReminder?.invoke(message)
    }

    fun ensure() {
        if (trayIcon != null) return
        if (!SystemTray.isSupported()) return

        try {
            val systemTray = SystemTray.getSystemTray()
            val icon = TrayIcon(createWaterIcon(), "喝水时刻 WaterTick").apply {                isImageAutoSize = true
                setToolTip("喝水时刻 WaterTick · 关闭窗口后仍在托盘提醒")
                // 左键单击直接开窗，右键弹菜单
                addActionListener { onOpenWindow?.invoke() }
                // 只在 released 判定右键：pressed 与 released 都处理会让一次点击算两次
                addMouseListener(object : MouseAdapter() {
                    override fun mouseReleased(event: MouseEvent) = maybeShowMenu(event)
                })
            }
            systemTray.add(icon)
            trayIcon = icon
        } catch (_: Throwable) {
            trayIcon = null
        }
    }

    /**
     * 托盘是否真的添加成功。
     * 部分 Linux 桌面默认没有系统托盘；此时如果把窗口藏起来，用户就再也找不到入口，
     * 所以界面层要根据这个值决定「关闭窗口」是收进托盘还是直接退出。
     */
    fun isActive(): Boolean = trayIcon != null

    private fun maybeShowMenu(event: MouseEvent) {
        if (!event.isPopupTrigger && event.button != MouseEvent.BUTTON3) return
        showMenu()
    }

    private fun buildEntries(): List<TrayEntry> = buildList {
        add(TrayEntry("打开喝水时刻窗口") { onOpenWindow?.invoke() })
        // 托盘里的快捷水量是固定档位，想记自定义量时直接打开录入弹窗
        add(TrayEntry("记录喝水…") { onOpenRecord?.invoke() })
        add(TrayEntry(null))
        DefaultNotificationAmounts.forEach { amount ->
            add(TrayEntry("记录 $amount ml") { quickRecord(amount) })
        }
        add(TrayEntry(null))
        add(TrayEntry("退出") { onExitApp?.invoke() })
    }

    private fun showMenu() {
        SwingUtilities.invokeLater {
            // 已经开着 → 这次点击就是"收起"
            if (menu != null) {
                hideMenu()
                return@invokeLater
            }
            // 菜单刚因为"点了托盘导致失焦"被关掉的，同一次点击不再重新弹出，
            // 否则表现为"点了也不消失"
            if (System.currentTimeMillis() - lastDismissAt < 400) return@invokeLater
            val window = TrayMenu(buildEntries()) { closed ->
                if (menu === closed) menu = null
                lastDismissAt = System.currentTimeMillis()
            }
            menu = window
            val anchor = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                ?: defaultAnchor()
            runCatching { window.popupAt(anchor) }
                .onFailure {
                    if (menu === window) menu = null
                    runCatching { window.dismiss() }
                }
        }
    }

    private fun defaultAnchor(): Point {
        val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
            .defaultScreenDevice.defaultConfiguration.bounds
        return Point(bounds.x + bounds.width - 40, bounds.y + bounds.height - 40)
    }

    private fun hideMenu() {
        val current = menu ?: return
        menu = null
        lastDismissAt = System.currentTimeMillis()
        current.dismiss()
    }

    fun shutdown() {
        val icon = trayIcon
        trayIcon = null
        if (SwingUtilities.isEventDispatchThread()) {
            hideMenu()
        } else {
            runCatching { SwingUtilities.invokeAndWait { hideMenu() } }
        }
        if (SystemTray.isSupported() && icon != null) {
            runCatching { SystemTray.getSystemTray().remove(icon) }
        }
    }

    fun notify(title: String, message: String) {
        ensure()
        val icon = trayIcon ?: return
        try {
            icon.displayMessage(title, message, TrayIcon.MessageType.INFO)
        } catch (_: Throwable) {
        }
    }

    private fun quickRecord(amountMl: Int) {
        scope.launch {
            try {
                val repository = AppContainer.repository
                val now = Clock.System.now().toEpochMilliseconds()
                repository.addEntry(
                    amountMl = amountMl,
                    drinkType = "白水",
                    occurredAt = now,
                )
                runCatching { io.github.yangwa85.watertick.sync.SyncEngine(repository).syncIfEnabled() }
                val settings = repository.reminderSettings.first()
                val entries = repository.entries.first()
                val goal = repository.dailyGoal.first()
                ReminderAlarmScheduler.scheduleNext(
                    ReminderPlanner.nextTrigger(
                        settings = settings,
                        now = Clock.System.now(),
                        entries = entries,
                        dailyGoalMl = goal,
                    ),
                )
                notify("已记录 $amountMl ml", "下一次提醒已按新记录重新计算")
            } catch (_: Throwable) {
            }
        }
    }

    private fun createWaterIcon(): Image {
        val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics() as Graphics2D
        graphics.setRenderingHint(
            RenderingHints.KEY_ANTIALIASING,
            RenderingHints.VALUE_ANTIALIAS_ON,
        )
        graphics.color = Color(11, 127, 168)
        graphics.fillOval(1, 1, 30, 30)
        graphics.color = Color.WHITE
        graphics.fillOval(13, 8, 6, 10)
        graphics.fillArc(10, 16, 12, 11, 0, 180)
        graphics.dispose()
        return image
    }
}

/** label 为 null 表示分隔线 */
private data class TrayEntry(val label: String?, val action: (() -> Unit)? = null) {
    val separator: Boolean get() = label == null
}

/**
 * 托盘菜单。核心是**全屏透明遮罩**：跟着菜单一起显示、一起销毁，点屏幕任何地方
 * 都先落在这层遮罩上，遮罩只做一件事——关菜单。原生弹出菜单就是这个行为。
 *
 * 为什么不能只靠"失焦自动关闭"：菜单窗口从托盘弹出时通常抢不到键盘焦点
 * （系统不把新窗口判为前台），抢不到焦点就永远不会有 windowLostFocus，
 * 于是点别处毫无反应。遮罩不依赖焦点，点哪都收得到点击。
 *
 * 遮罩不可用时（极少见，系统不支持逐像素透明）退回「失焦关闭 + 全局鼠标监听」。
 */
private class TrayMenu(
    private val entries: List<TrayEntry>,
    private val onClosed: (TrayMenu) -> Unit,
) {
    private val canBeTranslucent: Boolean = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment()
            .defaultScreenDevice
            .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
    }.getOrDefault(false)

    private var shade: JWindow? = null
    private var surface: MenuSurface? = null
    private var globalListener: AWTEventListener? = null
    private var shownAt = 0L
    private var closed = false

    fun popupAt(anchor: Point) {
        if (closed) return
        val area = screenBounds(anchor)

        // 遮罩先建好，菜单窗口以它为 owner，保证菜单一定压在遮罩上面
        val shadeWindow = if (canBeTranslucent) createShade() else null
        shade = shadeWindow

        val menuWindow = MenuSurface(shadeWindow, entries, ::selected, ::dismiss).also { surface = it }
        val width = menuWindow.width
        val height = menuWindow.height
        val x = (anchor.x - width / 2).coerceIn(area.x + 4, area.x + area.width - width - 4)
        // 托盘在屏幕底部，默认向上弹；上面放不下才往下
        val above = anchor.y - height - 8
        val y = if (above >= area.y + 4) above else anchor.y + 8
        menuWindow.setLocation(x, y)

        shadeWindow?.isVisible = true
        menuWindow.isVisible = true
        menuWindow.beginInteraction()

        shownAt = System.currentTimeMillis()
        installGlobalClickListener()
    }

    fun dismiss() {
        if (closed) return
        closed = true
        globalListener?.let { runCatching { Toolkit.getDefaultToolkit().removeAWTEventListener(it) } }
        globalListener = null
        runCatching { surface?.isVisible = false }
        runCatching { shade?.isVisible = false }
        runCatching { surface?.dispose() }
        runCatching { shade?.dispose() }
        surface = null
        shade = null
        onClosed(this)
    }

    private fun selected(entry: TrayEntry) {
        val action = entry.action ?: return
        dismiss()
        action()
    }

    private fun createShade(): JWindow = JWindow().apply {
        // alpha 必须 > 0：完全透明的窗口在 Windows 上会鼠标穿透，收不到点击。
        // 1/255 的黑色肉眼不可见。
        background = Color(0, 0, 0, 1)
        isAlwaysOnTop = true
        setFocusableWindowState(false)
        setBounds(virtualBounds())
        // 点击落在 contentPane 上（不会冒泡回 window），监听必须挂在 contentPane
        contentPane.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(event: MouseEvent) = dismiss()
        })
    }

    /**
     * 遮罩缺失或失效时的兜底：点本应用的其他窗口不会让菜单失焦，靠全局事件补一刀。
     * 点桌面 / 别的进程这条路盖不住，那种情况只能依赖 windowLostFocus。
     */
    private fun installGlobalClickListener() {
        val listener = AWTEventListener { event ->
            if (event is MouseEvent && event.id == MouseEvent.MOUSE_PRESSED) {
                if (System.currentTimeMillis() - shownAt < 200) return@AWTEventListener
                val menuBounds = surface?.bounds ?: return@AWTEventListener
                if (!menuBounds.contains(Point(event.xOnScreen, event.yOnScreen))) dismiss()
            }
        }
        globalListener = listener
        runCatching {
            Toolkit.getDefaultToolkit()
                .addAWTEventListener(listener, AWTEvent.MOUSE_EVENT_MASK)
        }
    }

    private fun screenBounds(anchor: Point): Rectangle {
        val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
        environment.screenDevices.forEach { device ->
            val bounds = device.defaultConfiguration.bounds
            if (bounds.contains(anchor)) return bounds
        }
        return environment.defaultScreenDevice.defaultConfiguration.bounds
    }

    private fun virtualBounds(): Rectangle {
        val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
        var union: Rectangle? = null
        environment.screenDevices.forEach { device ->
            val bounds = device.defaultConfiguration.bounds
            union = union?.union(bounds) ?: bounds
        }
        return union ?: Rectangle(0, 0, 1024, 768)
    }
}

/**
 * 菜单本体。不用 AWT 的 PopupMenu（远程桌面 / 虚拟显示器下菜单项会整片空白），
 * 也不用 JPopupMenu（宽度被 LAF 的 margin 撑开，出现"菜单很宽、文字很窄"的空档）。
 * 自己画：宽度按 FontMetrics 精确算。
 */
private class MenuSurface(
    owner: Window?,
    private val entries: List<TrayEntry>,
    private val onSelect: (TrayEntry) -> Unit,
    private val onDismissRequest: () -> Unit,
) : JWindow(owner) {

    private val menuFont = resolveMenuFont()
    private val metrics: FontMetrics = getFontMetrics(menuFont)
    private val padX = 16
    private val padY = 6
    private val rowHeight = metrics.height + 10
    private val separatorHeight = 11
    private val corner = 8
    private val canBeTranslucent: Boolean = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment()
            .defaultScreenDevice
            .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
    }.getOrDefault(false)

    private var hoverIndex = -1

    init {
        runCatching { type = Window.Type.UTILITY }
        isAlwaysOnTop = true
        val textWidth = entries.filter { !it.separator }
            .maxOfOrNull { metrics.stringWidth(it.label!!) } ?: 80
        // 宽度 = 最长文本 + 左右内边距，不留 LAF 那种额外空档
        setSize((textWidth + padX * 2).coerceAtLeast(132), padY * 2 + totalHeight())
        background = if (canBeTranslucent) Color(0, 0, 0, 0) else Color(255, 255, 255)

        // 鼠标事件派发到 contentPane，不会冒泡回 window，所以监听挂在 contentPane
        contentPane.apply {
            (this as? JComponent)?.isOpaque = false
            addMouseMotionListener(object : MouseAdapter() {
                override fun mouseMoved(event: MouseEvent) = updateHover(event.y)
                override fun mouseDragged(event: MouseEvent) = updateHover(event.y)
            })
            addMouseListener(object : MouseAdapter() {
                override fun mouseExited(event: MouseEvent) {
                    updateHover(-1)
                }

                override fun mouseReleased(event: MouseEvent) {
                    if (event.button != MouseEvent.BUTTON1) return
                    val entry = entries.getOrNull(hitTest(event.y)) ?: return
                    if (entry.separator) return
                    onSelect(entry)
                }
            })
            addKeyListener(object : KeyAdapter() {
                override fun keyPressed(event: KeyEvent) {
                    if (event.keyCode == KeyEvent.VK_ESCAPE) onDismissRequest()
                }
            })
            isFocusable = true
        }
    }

    fun beginInteraction() {
        toFront()
        requestFocus()
        contentPane.requestFocusInWindow()
        // 系统可能拒绝首次抢焦点（托盘弹出的窗口不算前台窗口），稍后再试一次
        javax.swing.Timer(160) {
            if (isVisible && !isFocused) {
                runCatching {
                    toFront()
                    requestFocus()
                    contentPane.requestFocusInWindow()
                }
            }
        }.apply {
            isRepeats = false
            start()
        }
    }

    private fun totalHeight(): Int =
        entries.sumOf { if (it.separator) separatorHeight else rowHeight }

    private fun updateHover(y: Int) {
        val index = hitTest(y)
        if (index != hoverIndex) {
            hoverIndex = index
            repaint()
        }
    }

    private fun hitTest(y: Int): Int {
        var cursor = padY
        for ((index, entry) in entries.withIndex()) {
            val height = if (entry.separator) separatorHeight else rowHeight
            if (y >= cursor && y < cursor + height) {
                return if (entry.separator) -1 else index
            }
            cursor += height
        }
        return -1
    }

    override fun paint(g: Graphics) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

            if (canBeTranslucent) {
                // 用 Src 清成全透明，否则圆角外侧会残留上一次的像素
                g2.composite = AlphaComposite.Src
                g2.color = Color(0, 0, 0, 0)
                g2.fillRect(0, 0, width, height)
                g2.composite = AlphaComposite.SrcOver
                g2.color = Color(255, 255, 255)
                g2.fillRoundRect(0, 0, width - 1, height - 1, corner, corner)
                g2.color = Color(0, 0, 0, 32)
                g2.drawRoundRect(0, 0, width - 1, height - 1, corner, corner)
            } else {
                g2.color = Color(255, 255, 255)
                g2.fillRect(0, 0, width, height)
                g2.color = Color(190, 190, 190)
                g2.drawRect(0, 0, width - 1, height - 1)
            }

            g2.font = menuFont
            var y = padY
            for ((index, entry) in entries.withIndex()) {
                if (entry.separator) {
                    g2.color = Color(0, 0, 0, 26)
                    val lineY = y + separatorHeight / 2
                    g2.drawLine(padX, lineY, width - padX, lineY)
                    y += separatorHeight
                    continue
                }
                if (index == hoverIndex) {
                    g2.color = Color(11, 127, 168, 28)
                    g2.fillRoundRect(4, y + 1, width - 8, rowHeight - 2, 6, 6)
                }
                g2.color = Color(32, 33, 36)
                val baseline = y + (rowHeight + metrics.ascent - metrics.descent) / 2
                g2.drawString(entry.label, padX, baseline)
                y += rowHeight
            }
        } finally {
            g2.dispose()
        }
    }

    private companion object {
        /**
         * 显式挑一个含中文字形的字体。逻辑字体（Dialog / SansSerif）在裁剪过的
         * JRE 里偶尔映射不到中文字体。字号不再自己乘 DPI：AWT 已经按系统缩放
         * 绘制，手乘一次会变成双重放大，菜单被撑得很宽。
         */
        fun resolveMenuFont(): Font {
            val available = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .availableFontFamilyNames
                .toSet()
            val family = listOf("Microsoft YaHei UI", "Microsoft YaHei", "SimHei", "SimSun")
                .firstOrNull { it in available }
                ?: Font.SANS_SERIF
            return Font(family, Font.PLAIN, 12)
        }
    }
}
