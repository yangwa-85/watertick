package io.github.yangwa85.watertick

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.yangwa85.watertick.reminder.ReminderNotificationHelper

class MainActivity : ComponentActivity() {
    private var openRecordRequest by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 沉浸式：系统栏透明，内容画到系统栏后面
        enableEdgeToEdge(statusBarStyle = barStyle(), navigationBarStyle = barStyle())
        if (intent?.getBooleanExtra(EXTRA_OPEN_RECORD, false) == true) {
            openRecordRequest = 1
        }
        setContent {
            App(openRecordRequest = openRecordRequest)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_RECORD, false)) {
            openRecordRequest += 1
        }
    }

    override fun onResume() {
        super.onResume()
        ReminderNotificationHelper.cancel(this)
    }

    /**
     * 深色界面用浅色图标、浅色界面用深色图标，两种系统栏都透明。
     * 取的是启动时保存的深浅模式，在应用内切换深浅后要重新打开应用才会更新图标颜色。
     */
    private fun barStyle(): SystemBarStyle {
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = when (ThemePreferences.readDarkMode()) {
            AppDarkMode.DARK.id -> true
            AppDarkMode.LIGHT.id -> false
            else -> systemDark
        }
        return if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
    }

    companion object {
        const val EXTRA_OPEN_RECORD = "io.github.yangwa85.watertick.extra.OPEN_RECORD"
    }
}
