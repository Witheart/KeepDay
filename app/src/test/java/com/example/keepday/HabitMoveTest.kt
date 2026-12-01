package com.example.keepday

import com.example.keepday.data.HabitStore
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class HabitMoveTest {

    @Before
    fun setUp() {
        HabitStore.clearAll()
    }

    @Test
    fun `开启未完成优先时上移会跳过夹在中间的已完成习惯`() {
        val today = LocalDate.of(2026, 12, 1)
        HabitStore.add("A未完成", "💧", 0)
        HabitStore.add("B已完成", "📚", 1)
        HabitStore.add("C未完成", "🏃", 2)

        val bId = HabitStore.habits.value.first { it.name == "B已完成" }.id
        val cId = HabitStore.habits.value.first { it.name == "C未完成" }.id
        HabitStore.toggle(bId, today)

        HabitStore.move(cId, offset = -1, pendingFirst = true, today = today)

        val names = HabitStore.habits.value.map { it.name }
        assertEquals(listOf("C未完成", "B已完成", "A未完成"), names)
    }
}
