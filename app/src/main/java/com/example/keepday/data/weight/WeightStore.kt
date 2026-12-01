package com.example.keepday.data.weight

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * 体重记录的仓库。每天最多一条，规则与习惯打卡一致：
 * 关闭补录后只能记今天；严格模式下漏记一天会清零"连续记录天数"，但历史数据保留。
 */
object WeightStore {

    private const val PREFS_NAME = "keepday_weight"
    private const val KEY_DATA = "weight_data"

    private var prefs: SharedPreferences? = null

    private val _entries = MutableStateFlow<List<WeightEntry>>(emptyList())
    val entries: StateFlow<List<WeightEntry>> = _entries.asStateFlow()

    private val _setting = MutableStateFlow(WeightSetting())
    val setting: StateFlow<WeightSetting> = _setting.asStateFlow()

    /** 严格模式断签清零提示，界面消费后清除。 */
    private val _resetNotice = MutableStateFlow(false)
    val resetNotice: StateFlow<Boolean> = _resetNotice.asStateFlow()

    data class ParsedWeight(
        val setting: WeightSetting,
        val entries: List<WeightEntry>
    )

    fun init(context: Context) {
        if (prefs != null) return
        val storage = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = storage
        parseJson(storage.getString(KEY_DATA, null))?.let { parsed ->
            _setting.value = parsed.setting
            _entries.value = parsed.entries
        }
        refreshStrict()
    }

    fun entryAt(date: LocalDate): WeightEntry? = WeightMath.entryAt(_entries.value, date)

    fun streak(today: LocalDate = LocalDate.now()): Int =
        WeightMath.streakAt(_entries.value, _setting.value, today)

    /**
     * 记录某天体重。已有记录会被覆盖。
     * @return false 表示日期不合法（未来日期，或已关闭补录时的历史日期）。
     */
    fun record(date: LocalDate, kg: Float, today: LocalDate = LocalDate.now()): Boolean {
        if (kg <= 0f) return false
        if (!WeightMath.canRecord(date, _setting.value, today)) return false
        val day = date.toEpochDay()
        val updated = _entries.value.filterNot { it.epochDay == day } +
            WeightEntry(epochDay = day, kg = kg, recordedAt = System.currentTimeMillis())
        persistEntries(updated.sortedBy { it.epochDay })
        return true
    }

    fun remove(date: LocalDate, today: LocalDate = LocalDate.now()): Boolean =
        removeEntry(date, today) != null

    /** 删除指定日期的体重记录，返回被删除项以便撤销；受补录限制保护。 */
    fun removeEntry(date: LocalDate, today: LocalDate = LocalDate.now()): WeightEntry? {
        if (!WeightMath.canRecord(date, _setting.value, today)) return null
        val day = date.toEpochDay()
        val removed = _entries.value.firstOrNull { it.epochDay == day } ?: return null
        persistEntries(_entries.value.filterNot { it.epochDay == day })
        return removed
    }

    /** 撤销删除。 */
    fun restore(entry: WeightEntry) {
        if (_entries.value.any { it.epochDay == entry.epochDay }) return
        persistEntries((_entries.value + entry).sortedBy { it.epochDay })
    }

    fun updateStrict(strict: Boolean, today: LocalDate = LocalDate.now()) {
        val current = _setting.value
        val newStrictSince = when {
            strict && !current.strict -> today.toEpochDay()
            strict && current.strict -> current.strictSinceDay
            else -> null
        }
        persistSetting(
            current.copy(
                strict = strict,
                // 关闭严格模式时清掉断签起点；重新开启时从今天起算，保留已有连续记录
                streakResetDay = if (strict && current.strict) current.streakResetDay else null,
                strictSinceDay = newStrictSince
            )
        )
    }

    /** 关闭补录（单向，不可再开启）。 */
    fun disableBackfill() {
        val current = _setting.value
        if (!current.allowBackfill) return
        persistSetting(current.copy(allowBackfill = false))
    }

    fun updateGoal(kg: Float?) {
        persistSetting(_setting.value.copy(goalKg = kg))
    }

    /** 漏记清算：严格模式下断签只清零连续天数。 */
    fun refreshStrict(today: LocalDate = LocalDate.now()) {
        if (WeightMath.strictResetDue(_entries.value, _setting.value, today)) {
            persistSetting(_setting.value.copy(streakResetDay = today.toEpochDay()))
            _resetNotice.value = true
        }
    }

    fun consumeResetNotice() {
        _resetNotice.value = false
    }

    fun clearAll() {
        _entries.value = emptyList()
        _setting.value = WeightSetting()
        _resetNotice.value = false
        save()
    }

    fun exportJson(): String = encode()

    /** 严格解析体重 JSON；格式不合法或关键字段缺失时返回 null，不修改当前内存状态。 */
    fun parseJson(raw: String?): ParsedWeight? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            if (!root.has("entries")) return null
            val settingJson = root.optJSONObject("setting")
            val setting = if (settingJson != null) {
                val goal = if (settingJson.has("goalKg") && !settingJson.isNull("goalKg")) {
                    settingJson.getDouble("goalKg").toFloat().takeIf { it > 0f }
                } else {
                    null
                }
                val resetDay = if (settingJson.has("streakResetDay") && !settingJson.isNull("streakResetDay")) {
                    settingJson.getLong("streakResetDay")
                } else {
                    null
                }
                val strictSince = if (settingJson.has("strictSinceDay") && !settingJson.isNull("strictSinceDay")) {
                    settingJson.getLong("strictSinceDay")
                } else {
                    null
                }
                WeightSetting(
                    strict = settingJson.optBoolean("strict", false),
                    allowBackfill = settingJson.optBoolean("allowBackfill", true),
                    goalKg = goal,
                    streakResetDay = resetDay,
                    strictSinceDay = strictSince,
                    createdDay = settingJson.optLong("createdDay", LocalDate.now().toEpochDay())
                )
            } else {
                WeightSetting()
            }
            val array = root.getJSONArray("entries")
            val entries = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                val day = item.getLong("day")
                val kg = item.getDouble("kg").toFloat()
                require(kg > 0f) { "invalid weight kg" }
                WeightEntry(
                    epochDay = day,
                    kg = kg,
                    recordedAt = item.optLong("at", 0L)
                )
            }.sortedBy { it.epochDay }
            ParsedWeight(setting = setting, entries = entries)
        }.getOrNull()
    }

    fun applyParsed(parsed: ParsedWeight) {
        _setting.value = parsed.setting
        _entries.value = parsed.entries
        _resetNotice.value = false
        save()
    }

    fun importJson(raw: String): Boolean {
        val parsed = parseJson(raw) ?: return false
        applyParsed(parsed)
        return true
    }

    /* ----------------------------- 持久化 ----------------------------- */

    private fun persistEntries(entries: List<WeightEntry>) {
        _entries.value = entries
        save()
    }

    private fun persistSetting(setting: WeightSetting) {
        _setting.value = setting
        save()
    }

    private fun save() {
        prefs?.edit()?.putString(KEY_DATA, encode())?.apply()
    }

    private fun encode(): String {
        val root = JSONObject()
        val setting = _setting.value
        root.put(
            "setting",
            JSONObject().apply {
                put("strict", setting.strict)
                put("allowBackfill", setting.allowBackfill)
                setting.goalKg?.let { put("goalKg", it.toDouble()) }
                setting.streakResetDay?.let { put("streakResetDay", it) }
                setting.strictSinceDay?.let { put("strictSinceDay", it) }
                put("createdDay", setting.createdDay)
            }
        )
        val array = JSONArray()
        _entries.value.sortedBy { it.epochDay }.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("day", entry.epochDay)
                    put("kg", entry.kg.toDouble())
                    put("at", entry.recordedAt)
                }
            )
        }
        root.put("entries", array)
        return root.toString()
    }
}
