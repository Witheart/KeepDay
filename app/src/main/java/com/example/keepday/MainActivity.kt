package com.example.keepday

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.example.keepday.data.HabitStore
import com.example.keepday.data.SettingsStore
import com.example.keepday.data.ThemeMode
import com.example.keepday.data.TodayClock
import com.example.keepday.data.weight.WeightStore
import com.example.keepday.ui.KeepDayApp
import com.example.keepday.ui.theme.KeepDayTheme
import com.example.keepday.widget.WidgetUpdater

class MainActivity : ComponentActivity() {

    private var dateReceiverRegistered = false

    private val dateChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_DATE_CHANGED ||
                action == Intent.ACTION_TIME_CHANGED ||
                action == Intent.ACTION_TIMEZONE_CHANGED
            ) {
                syncDayRollover()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        HabitStore.init(this)
        SettingsStore.init(this)
        WeightStore.init(this)
        TodayClock.refresh()
        setContent {
            val mode by SettingsStore.themeMode.collectAsState()
            val darkTheme = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // 手动切换明暗时，状态栏/导航栏图标颜色也要跟着反转
            LaunchedEffect(darkTheme) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }

            KeepDayTheme(darkTheme = darkTheme) {
                KeepDayApp()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!dateReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            ContextCompat.registerReceiver(
                this,
                dateChangeReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            dateReceiverRegistered = true
        }
    }

    override fun onStop() {
        if (dateReceiverRegistered) {
            runCatching { unregisterReceiver(dateChangeReceiver) }
            dateReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        syncDayRollover()
    }

    private fun syncDayRollover() {
        val current = TodayClock.refresh()
        HabitStore.refreshStrict(current)
        WeightStore.refreshStrict(current)
        WidgetUpdater.updateAll(this)
    }
}
