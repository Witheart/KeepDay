package com.example.keepday.data

import com.example.keepday.data.weight.WeightStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * 备份文件格式（JSON）：
 * {
 *   "app": "KeepDay", "schema": 1, "exportedAt": 时间戳,
 *   "pendingFirst": true,
 *   "calendarReminder": { "hour": 20, "minute": 0, "created": true },
 *   "habits": [ ... ]
 * }
 */
object BackupManager {

    private const val APP_TAG = "KeepDay"
    private const val SCHEMA_VERSION = 1

    data class ImportResult(
        val success: Boolean,
        val habitCount: Int = 0,
        val message: String? = null,
        val weightCount: Int = 0
    )

    data class BackupPreview(
        val valid: Boolean,
        val habitCount: Int = 0,
        val weightCount: Int = 0,
        val errorMessage: String? = null
    )

    fun exportJson(): String {
        val root = JSONObject()
        root.put("app", APP_TAG)
        root.put("schema", SCHEMA_VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("pendingFirst", SettingsStore.pendingFirst.value)
        root.put("themeMode", SettingsStore.themeMode.value.name)
        val calendar = SettingsStore.calendarReminder.value
        root.put(
            "calendarReminder",
            JSONObject().apply {
                put("hour", calendar.hour)
                put("minute", calendar.minute)
                put("created", calendar.created)
            }
        )
        root.put("habits", JSONArray(HabitStore.exportHabitsJson()))
        root.put("weight", JSONObject(WeightStore.exportJson()))
        return root.toString(2)
    }

    /** 预校验备份文件合法性并统计数据量，用于恢复前的确认提示。 */
    fun inspect(raw: String): BackupPreview {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return BackupPreview(valid = false, errorMessage = "备份内容不是有效的 JSON")
        if (root.optString("app") != APP_TAG) {
            return BackupPreview(valid = false, errorMessage = "这不是 KeepDay 的备份文件")
        }
        val habitsJson = root.optJSONArray("habits")
            ?: return BackupPreview(valid = false, errorMessage = "备份里没有习惯数据")
        val parsedHabits = HabitStore.parseHabitsJson(habitsJson.toString())
            ?: return BackupPreview(valid = false, errorMessage = "习惯数据格式有误，无法恢复")
        val weightObj = root.optJSONObject("weight")
        val parsedWeight = if (weightObj != null) {
            WeightStore.parseJson(weightObj.toString())
                ?: return BackupPreview(valid = false, errorMessage = "体重数据格式有误，无法恢复")
        } else if (root.has("weight") && !root.isNull("weight")) {
            return BackupPreview(valid = false, errorMessage = "体重数据格式有误，无法恢复")
        } else {
            null
        }
        return BackupPreview(
            valid = true,
            habitCount = parsedHabits.size,
            weightCount = parsedWeight?.entries?.size ?: 0
        )
    }

    fun importJson(raw: String): ImportResult {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return ImportResult(false, message = "备份内容不是有效的 JSON")
        if (root.optString("app") != APP_TAG) {
            return ImportResult(false, message = "这不是 KeepDay 的备份文件")
        }
        val habits = root.optJSONArray("habits")
            ?: return ImportResult(false, message = "备份里没有习惯数据")
        val parsedHabits = HabitStore.parseHabitsJson(habits.toString())
            ?: return ImportResult(false, message = "习惯数据解析失败")
        val weightObj = root.optJSONObject("weight")
        val parsedWeight = if (weightObj != null) {
            WeightStore.parseJson(weightObj.toString())
                ?: return ImportResult(false, message = "体重数据解析失败")
        } else if (root.has("weight") && !root.isNull("weight")) {
            return ImportResult(false, message = "体重数据解析失败")
        } else {
            null
        }

        // 所有解析校验通过后再原子写入，避免半途失败污染或清空现有数据
        HabitStore.replaceAll(parsedHabits)
        parsedWeight?.let { WeightStore.applyParsed(it) }

        if (root.has("pendingFirst")) {
            SettingsStore.updatePendingFirst(root.optBoolean("pendingFirst", true))
        }
        if (root.has("themeMode")) {
            SettingsStore.updateThemeMode(ThemeMode.fromName(root.optString("themeMode")))
        }
        root.optJSONObject("calendarReminder")?.let { calendar ->
            // 仅恢复提醒时间；是否已写入系统日历需由当前设备上的日历状态决定
            SettingsStore.updateCalendarReminder(
                hour = calendar.optInt("hour", 20),
                minute = calendar.optInt("minute", 0),
                created = false
            )
        }
        return ImportResult(
            success = true,
            habitCount = parsedHabits.size,
            weightCount = parsedWeight?.entries?.size ?: 0
        )
    }

    /** 预览备份内容里的习惯数量，用于恢复前的确认提示。 */
    fun peekHabitCount(raw: String): Int =
        runCatching { JSONObject(raw).optJSONArray("habits")?.length() ?: 0 }.getOrDefault(0)
}
