package io.github.yangwa85.watertick

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

actual object WindowVisibility {
    private var visibleState by mutableStateOf(true)

    actual val isVisible: Boolean get() = visibleState

    /** 由主窗口 onCloseRequest / 托盘打开时更新 */
    fun setVisible(visible: Boolean) {
        visibleState = visible
    }
}
