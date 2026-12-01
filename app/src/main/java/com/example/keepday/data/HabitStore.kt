package com.example.keepday.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/**
 * 习惯数据的唯一入口：内存中维护一个 [StateFlow]，写入时同步落盘到 SharedPreferences。
 * 数据量很小（几十条习惯、几千条日期），JSON 足以胜任，无需引入数据库依赖。
 */
object HabitStore {

    private const val PREFS_NAME = "keepday_store"
    private const val KEY_HABITS = "habits"
    private const val KEY_VERSION = "schema_version"
    private const val SCHEMA_VERSION = 3

    private var prefs: SharedPreferences? = null

    private val _habits = MutableStateFlow<List<Habit>>(emptyList())
    val habits: StateFlow<List<Habit>> = _habits.asStateFlow()

    /** 严格模式断签清零的提示队列，界面消费后清除。 */
    private val _resetNotices = MutableStateFlow<List<String>>(emptyList())
    val resetNotices: StateFlow<List<String>> = _resetNotices.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val storage = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = storage
        _habits.value = decode(storage.getString(KEY_HABITS, null))
        refreshStrict()
    }

    fun find(id: String): Habit? = _habits.value.firstOrNull { it.id == id }

    /** @return 是否添加成功（名称为空或重名时返回 false）。 */
    fun add(
        name: String,
        emoji: String,
        accentIndex: Int,
        weekGoal: Int = 7,
        strict: Boolean = false,
        allowBackfill: Boolean = true
    ): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        if (_habits.value.any { it.name.equals(trimmed, ignoreCase = true) }) return false
        val habit = Habit(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            emoji = emoji,
            accentIndex = accentIndex,
            weekGoal = weekGoal.coerceIn(1, 7),
            strict = strict,
            // 刚开启严格模式不算断签，只有真的漏打才会写入清零点
            streakResetDay = null,
            strictSinceDay = if (strict) LocalDate.now().toEpochDay() else null,
            allowBackfill = allowBackfill
        )
        persist(_habits.value + habit)
        return true
    }

    /** 编辑已有习惯，名称重复时返回 false。 */
    fun edit(
        id: String,
        name: String,
        emoji: String,
        accentIndex: Int,
        weekGoal: Int,
        strict: Boolean,
        today: LocalDate = LocalDate.now()
    ): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        if (_habits.value.any { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) return false
        persist(
            _habits.value.map { habit ->
                if (habit.id != id) {
                    habit
                } else {
                    val newStrictSince = when {
                        strict && !habit.strict -> today.toEpochDay()
                        strict && habit.strict -> habit.strictSinceDay
                        else -> null
                    }
                    habit.copy(
                        name = trimmed,
                        emoji = emoji,
                        accentIndex = accentIndex,
                        weekGoal = weekGoal.coerceIn(1, 7),
                        strict = strict,
                        // 关闭时清除断签点；新开启时保持"未断签"，已有的连续天数不受影响，并从今天起算严格检查
                        streakResetDay = if (strict && habit.strict) habit.streakResetDay else null,
                        strictSinceDay = newStrictSince
                    )
                }
            }
        )
        return true
    }

    /** @return 被删除的习惯，便于界面做"撤销"。 */
    fun delete(id: String): Habit? {
        val removed = _habits.value.firstOrNull { it.id == id } ?: return null
        persist(_habits.value.filterNot { it.id == id })
        return removed
    }

    /** 撤销删除，尽量插回原来的位置。 */
    fun restore(habit: Habit, index: Int = Int.MAX_VALUE) {
        if (_habits.value.any { it.id == habit.id }) return
        val target = _habits.value.toMutableList()
        target.add(index.coerceIn(0, target.size), habit)
        persist(target)
    }

    /** 置顶 / 取消置顶。 */
    fun togglePin(id: String) {
        persist(
            _habits.value.map { habit ->
                if (habit.id == id) habit.copy(pinned = !habit.pinned) else habit
            }
        )
    }

    /**
     * 在同组内上下移动一格（当开启未完成优先时，只与同完成状态的相邻项交换，保证界面上立刻可见）。
     * @param offset -1 上移，+1 下移。
     */
    fun move(
        id: String,
        offset: Int,
        pendingFirst: Boolean = false,
        today: LocalDate = LocalDate.now()
    ) {
        if (offset == 0) return
        val list = _habits.value.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from < 0) return
        val target = list[from]
        val targetDone = target.isDone(today)
        var to = from + offset
        // 只与同组（置顶状态相同，且开启未完成优先时完成状态也相同）的相邻项交换
        while (to in list.indices &&
            (list[to].pinned != target.pinned || (pendingFirst && list[to].isDone(today) != targetDone))
        ) {
            to += offset
        }
        if (to !in list.indices) return
        java.util.Collections.swap(list, from, to)
        persist(list)
    }

    /**
     * 切换某天的打卡状态。
     * @return 是否成功；未来日期、或该习惯不允许补卡时的历史日期会被拒绝。
     */
    fun toggle(id: String, date: LocalDate = LocalDate.now()): Boolean {
        val habit = find(id) ?: return false
        if (date.isAfter(LocalDate.now())) return false
        if (!habit.canCheckIn(date)) return false

        val epochDay = date.toEpochDay()
        val removing = habit.days.contains(epochDay)
        persist(
            _habits.value.map { item ->
                if (item.id != id) {
                    item
                } else if (removing) {
                    item.copy(
                        days = item.days - epochDay,
                        dayTimes = item.dayTimes - epochDay
                    )
                } else {
                    item.copy(
                        days = item.days + epochDay,
                        dayTimes = item.dayTimes + (epochDay to System.currentTimeMillis())
                    )
                }
            }
        )
        return true
    }

    /** 一键完成今天所有还没打卡的习惯，返回实际完成的数量。 */
    fun completeAllToday(today: LocalDate = LocalDate.now()): Int {
        val epochDay = today.toEpochDay()
        val now = System.currentTimeMillis()
        var completed = 0
        val updated = _habits.value.map { habit ->
            if (habit.isDone(today)) {
                habit
            } else {
                completed++
                habit.copy(
                    days = habit.days + epochDay,
                    dayTimes = habit.dayTimes + (epochDay to now)
                )
            }
        }
        if (completed > 0) persist(updated)
        return completed
    }

    /**
     * 关闭补卡能力（单向操作，之后不可再开启）。
     * @return 是否发生了变化。
     */
    fun toggleBackfill(id: String): Boolean {
        val habit = find(id) ?: return false
        if (!habit.allowBackfill) return false
        persist(
            _habits.value.map { item ->
                if (item.id == id) item.copy(allowBackfill = false) else item
            }
        )
        return true
    }

    fun clearAll() {
        persist(emptyList())
        _resetNotices.value = emptyList()
    }

    /**
     * 检查严格模式的习惯是否漏打：只要从计数起点到今天之前有一天没打卡，
     * 就把"连续天数"清零（把计数起点重置为今天），历史打卡记录保持不变。
     * 应用启动、回到前台、桌面组件刷新时都会调用，保证离开应用期间漏打也能被处理。
     */
    fun refreshStrict(today: LocalDate = LocalDate.now()) {
        val todayEpoch = today.toEpochDay()
        val resetNames = mutableListOf<String>()

        val updated = _habits.value.map { habit ->
            if (!habit.strictResetDue(today)) return@map habit
            resetNames += habit.name
            habit.copy(streakResetDay = todayEpoch)
        }

        if (resetNames.isNotEmpty()) {
            persist(updated)
            _resetNotices.value = _resetNotices.value + resetNames
        }
    }

    fun consumeResetNotices() {
        _resetNotices.value = emptyList()
    }

    /** 导出全部习惯（JSON 数组字符串），供备份使用。 */
    fun exportHabitsJson(): String = encode(_habits.value)

    /** 严格解析备份里的习惯数组，任一项缺失关键字段或格式错误时返回 null。 */
    fun parseHabitsJson(json: String): List<Habit>? {
        val trimmed = json.trim()
        if (!trimmed.startsWith("[")) return null
        return decodeStrict(trimmed)
    }

    /** 替换全部习惯并持久化。 */
    fun replaceAll(habits: List<Habit>) {
        persist(habits)
        _resetNotices.value = emptyList()
    }

    /** 从备份恢复；格式非法时返回 false 且不改动现有数据。 */
    fun importHabitsJson(json: String): Boolean {
        val parsed = parseHabitsJson(json) ?: return false
        replaceAll(parsed)
        return true
    }

    private fun persist(habits: List<Habit>) {
        _habits.value = habits
        prefs?.edit()
            ?.putString(KEY_HABITS, encode(habits))
            ?.putInt(KEY_VERSION, SCHEMA_VERSION)
            ?.apply()
    }

    private fun encode(habits: List<Habit>): String {
        val array = JSONArray()
        habits.forEach { habit ->
            val item = JSONObject()
            item.put("id", habit.id)
            item.put("name", habit.name)
            item.put("emoji", habit.emoji)
            item.put("accentIndex", habit.accentIndex)
            item.put("weekGoal", habit.weekGoal)
            item.put("pinned", habit.pinned)
            item.put("strict", habit.strict)
            habit.streakResetDay?.let { item.put("streakResetDay", it) }
            habit.strictSinceDay?.let { item.put("strictSinceDay", it) }
            item.put("allowBackfill", habit.allowBackfill)
            item.put("createdAt", habit.createdAt)
            val days = JSONArray()
            habit.days.sorted().forEach(days::put)
            item.put("days", days)
            val times = JSONObject()
            habit.dayTimes.forEach { (day, at) -> times.put(day.toString(), at) }
            item.put("dayTimes", times)
            array.put(item)
        }
        return array.toString()
    }

    private fun decode(raw: String?): List<Habit> {
        if (raw.isNullOrBlank()) return emptyList()
        return decodeStrict(raw).orEmpty()
    }

    private fun decodeStrict(raw: String): List<Habit>? = runCatching {
        val array = JSONArray(raw)
        val now = System.currentTimeMillis()
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val id = item.getString("id").trim()
            val name = item.getString("name").trim()
            require(id.isNotEmpty() && name.isNotEmpty()) { "invalid habit id or name" }

            val daysJson = item.optJSONArray("days") ?: JSONArray()
            val days = buildSet {
                for (dayIndex in 0 until daysJson.length()) {
                    add(daysJson.getLong(dayIndex))
                }
            }
            val timesJson = item.optJSONObject("dayTimes")
            val dayTimes = buildMap {
                timesJson?.keys()?.forEach { key ->
                    key.toLongOrNull()?.let { day -> put(day, timesJson.getLong(key)) }
                }
            }
            val rawCreatedAt = item.optLong("createdAt", 0L)
            Habit(
                id = id,
                name = name,
                emoji = item.optString("emoji", "✅"),
                accentIndex = item.optInt("accentIndex", 0),
                weekGoal = item.optInt("weekGoal", 7).coerceIn(1, 7),
                pinned = item.optBoolean("pinned", false),
                strict = item.optBoolean("strict", false),
                // 旧版本的 strictSince 是"生效日"而非"断签日"，升级时丢弃，
                // 避免历史数据被误判成断签
                streakResetDay = if (item.has("streakResetDay") && !item.isNull("streakResetDay")) {
                    item.getLong("streakResetDay")
                } else {
                    null
                },
                strictSinceDay = if (item.has("strictSinceDay") && !item.isNull("strictSinceDay")) {
                    item.getLong("strictSinceDay")
                } else {
                    null
                },
                allowBackfill = item.optBoolean("allowBackfill", true),
                createdAt = if (rawCreatedAt > 0L) rawCreatedAt else now,
                days = days,
                dayTimes = dayTimes
            )
        }
    }.getOrNull()
}
