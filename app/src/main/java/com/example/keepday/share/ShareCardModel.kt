package com.example.keepday.share

import com.example.keepday.data.Habit
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ShareLayoutDensity {
    SINGLE_COLUMN,
    TWO_COLUMN,
    COMPACT_TWO_COLUMN
}

enum class ShareCardTheme(val label: String) {
    LIGHT("清新浅色"),
    BRAND("品牌夜紫")
}

data class ShareHabitItem(
    val name: String,
    val emoji: String,
    val accentIndex: Int,
    val done: Boolean,
    val streak: Int,
    val checkTimeLabel: String?,
    val weekProgressLabel: String,
    val pinned: Boolean
)

data class ShareCardSnapshot(
    val today: LocalDate,
    val weekdayLabel: String,
    val doneItems: List<ShareHabitItem>,
    val pendingItems: List<ShareHabitItem>,
    val totalCount: Int,
    val doneCount: Int,
    val completionPercent: Int,
    val bestStreak: Int,
    val totalCheckIns: Int,
    val todayWeightJinLabel: String?,
    val density: ShareLayoutDensity,
    val maxVisiblePerSection: Int
)

object ShareCardBuilder {

    private val weekdayNames = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun build(
        habits: List<Habit>,
        today: LocalDate,
        todayWeightKg: Float? = null,
        includeWeight: Boolean = false
    ): ShareCardSnapshot {
        val ordered = habits.sortedByDescending { it.pinned }
        val items = ordered.map { habit ->
            val done = habit.isDone(today)
            val timeLabel = if (done) {
                habit.checkedAt(today)
                    ?.atZone(ZoneId.systemDefault())
                    ?.format(timeFormatter)
            } else {
                null
            }
            ShareHabitItem(
                name = habit.name,
                emoji = habit.emoji,
                accentIndex = habit.accentIndex,
                done = done,
                streak = habit.streakAt(today),
                checkTimeLabel = timeLabel,
                weekProgressLabel = "本周 ${habit.weekDoneCount(today)}/${habit.effectiveWeekGoal}",
                pinned = habit.pinned
            )
        }

        val doneItems = items.filter { it.done }
        val pendingItems = items.filterNot { it.done }
        val total = items.size
        val doneCount = doneItems.size
        val percent = if (total == 0) 0 else (doneCount * 100f / total).toInt().coerceIn(0, 100)

        val density = when {
            total <= 6 -> ShareLayoutDensity.SINGLE_COLUMN
            total <= 14 -> ShareLayoutDensity.TWO_COLUMN
            else -> ShareLayoutDensity.COMPACT_TWO_COLUMN
        }
        val maxVisible = when (density) {
            ShareLayoutDensity.SINGLE_COLUMN -> 6
            ShareLayoutDensity.TWO_COLUMN -> 14
            ShareLayoutDensity.COMPACT_TWO_COLUMN -> 24
        }

        val weightLabel = if (includeWeight && todayWeightKg != null && todayWeightKg > 0f) {
            String.format(Locale.US, "%.1f 斤", todayWeightKg * 2f)
        } else {
            null
        }

        val weekday = weekdayNames[(today.dayOfWeek.value - 1).coerceIn(0, 6)]

        return ShareCardSnapshot(
            today = today,
            weekdayLabel = weekday,
            doneItems = doneItems,
            pendingItems = pendingItems,
            totalCount = total,
            doneCount = doneCount,
            completionPercent = percent,
            bestStreak = habits.maxOfOrNull { it.bestStreak } ?: 0,
            totalCheckIns = habits.sumOf { it.totalDays },
            todayWeightJinLabel = weightLabel,
            density = density,
            maxVisiblePerSection = maxVisible
        )
    }
}
