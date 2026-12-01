package io.github.yangwa85.watertick

actual fun isHomeWidgetPinSupported(): Boolean = false

actual fun requestHomeWidgetPin(kind: HomeWidgetKind): Boolean = false
