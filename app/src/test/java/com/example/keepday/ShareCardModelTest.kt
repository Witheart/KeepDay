package com.example.keepday

import com.example.keepday.data.Habit
import com.example.keepday.share.ShareCardBuilder
import com.example.keepday.share.ShareLayoutDensity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ShareCardModelTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 1)

    private fun habit(
        index: Int,
        done: Boolean = false,
        pinned: Boolean = false
    ): Habit {
        val epoch = today.toEpochDay()
        val time = today.atTime(9, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return Habit(
            id = "h$index",
            name = "习惯 $index",
            emoji = "💧",
            accentIndex = index % 6,
            pinned = pinned,
            days = if (done) setOf(epoch) else emptySet(),
            dayTimes = if (done) mapOf(epoch to time) else emptyMap()
        )
    }

    @Test
    fun `已打卡和未打卡分组清晰且保留置顶顺序`() {
        val habits = listOf(
            habit(1, done = true, pinned = false),
            habit(2, done = false, pinned = true),
            habit(3, done = true, pinned = true),
            habit(4, done = false, pinned = false)
        )
        val snapshot = ShareCardBuilder.build(habits, today)
        assertEquals(4, snapshot.totalCount)
        assertEquals(2, snapshot.doneCount)
        assertEquals(50, snapshot.completionPercent)
        assertEquals(listOf("习惯 3", "习惯 1"), snapshot.doneItems.map { it.name })
        assertEquals(listOf("习惯 2", "习惯 4"), snapshot.pendingItems.map { it.name })
        assertEquals("09:15", snapshot.doneItems.first().checkTimeLabel)
        assertEquals(ShareLayoutDensity.SINGLE_COLUMN, snapshot.density)
    }

    @Test
    fun `根据习惯总数自动切换一屏排版密度`() {
        val seven = (1..7).map { habit(it, done = it % 2 == 0) }
        assertEquals(ShareLayoutDensity.TWO_COLUMN, ShareCardBuilder.build(seven, today).density)

        val fifteen = (1..15).map { habit(it, done = it <= 8) }
        assertEquals(
            ShareLayoutDensity.COMPACT_TWO_COLUMN,
            ShareCardBuilder.build(fifteen, today).density
        )
    }

    @Test
    fun `可选体重仅在开启且今日有记录时展示`() {
        val habits = listOf(habit(1, done = true))
        assertNull(ShareCardBuilder.build(habits, today, todayWeightKg = 63.4f, includeWeight = false).todayWeightJinLabel)
        val withWeight = ShareCardBuilder.build(habits, today, todayWeightKg = 63.4f, includeWeight = true)
        assertTrue(withWeight.todayWeightJinLabel == "126.8 斤")
    }
}
