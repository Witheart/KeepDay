package com.example.keepday.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/**
 * 响应式的“今天”日期源，防止应用挂后台跨天或系统改时间后界面停留在旧日期。
 */
object TodayClock {
    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    fun refresh(now: LocalDate = LocalDate.now()): LocalDate {
        if (_today.value != now) {
            _today.value = now
        }
        return now
    }
}
