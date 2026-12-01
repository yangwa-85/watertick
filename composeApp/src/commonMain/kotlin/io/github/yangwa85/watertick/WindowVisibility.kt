package io.github.yangwa85.watertick

/**
 * 窗口是否可见。桌面端收进托盘后主页动画会持续重绘，
 * 用这个状态让动画在不可见时彻底暂停；Android 端始终可见。
 */
expect object WindowVisibility {
    val isVisible: Boolean
}
