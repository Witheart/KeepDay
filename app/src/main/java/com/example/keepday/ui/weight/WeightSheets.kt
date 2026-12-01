package com.example.keepday.ui.weight

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.keepday.data.weight.WeightSetting
import com.example.keepday.data.weight.WeightUnits
import java.time.LocalDate

private const val MIN_KG = 20
private const val MAX_KG = 300
private const val DEFAULT_KG = 70f

/** 记录 / 补录体重：整数与小数各一个滚轮，输入单位 kg，页面按斤展示。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightInputSheet(
    date: LocalDate,
    today: LocalDate,
    existingKg: Float?,
    lastKg: Float?,
    onDismiss: () -> Unit,
    onSave: (Float) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val base = existingKg ?: lastKg ?: DEFAULT_KG
    val (baseInt, baseDecimal) = WeightUnits.splitKgTenths(base, MIN_KG, MAX_KG)

    var intPart by remember(date, existingKg) { mutableStateOf(baseInt) }
    var decimalPart by remember(date, existingKg) { mutableStateOf(baseDecimal) }
    val isBackfill = date != today
    val value = intPart + decimalPart / 10f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = when {
                    isBackfill -> "补录 ${date.monthValue} 月 ${date.dayOfMonth} 日"
                    existingKg != null -> "修改今天的体重"
                    else -> "记录今天的体重"
                },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (existingKg != null) {
                    "输入单位 kg，保存会覆盖原数值"
                } else {
                    "输入单位 kg，页面按斤展示（1 kg = 2 斤）"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WheelPicker(
                    count = MAX_KG - MIN_KG + 1,
                    initialIndex = baseInt - MIN_KG,
                    onSelected = { intPart = it + MIN_KG },
                    modifier = Modifier.width(120.dp),
                    label = { (it + MIN_KG).toString() }
                )
                Text(
                    text = ".",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                WheelPicker(
                    count = 10,
                    initialIndex = baseDecimal,
                    onSelected = { decimalPart = it },
                    modifier = Modifier.width(64.dp),
                    label = { it.toString() }
                )
                Text(
                    text = "kg",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp)
                )
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "当前选择：${WeightUnits.format(value)} kg ≈ ${WeightUnits.format(WeightUnits.kgToJin(value))} 斤",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { onSave(value) },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = if (existingKg != null) "更新" else "保存",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (existingKg != null && onDelete != null) {
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "删除这条记录",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

/** 体重规则设置：严格模式、补录、目标体重。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightSettingsSheet(
    setting: WeightSetting,
    onToggleStrict: (Boolean) -> Unit,
    onDisableBackfill: () -> Unit,
    onUpdateGoal: (Float?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var goalText by remember(setting.goalKg) {
        mutableStateOf(setting.goalKg?.let { WeightUnits.format(it) } ?: "")
    }
    var goalError by remember { mutableStateOf<String?>(null) }
    var goalSavedNotice by remember { mutableStateOf<String?>(null) }
    var confirmDisableBackfill by remember { mutableStateOf(false) }

    fun saveGoal() {
        val trimmed = goalText.trim()
        if (trimmed.isEmpty()) {
            goalError = null
            onUpdateGoal(null)
            goalSavedNotice = "已取消目标体重"
            return
        }
        val kg = trimmed.toFloatOrNull()
        if (kg == null || kg < MIN_KG || kg > MAX_KG) {
            goalSavedNotice = null
            goalError = "请输入 $MIN_KG ~ $MAX_KG kg 之间的数值"
            return
        }
        goalError = null
        onUpdateGoal(kg)
        goalSavedNotice = "已保存目标：${WeightUnits.format(WeightUnits.kgToJin(kg))} 斤"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "体重设置",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(16.dp))

            SettingRow(
                title = "必须每天记录",
                subtitle = "漏记一天会清零连续记录天数，历史数据保留"
            ) {
                Switch(
                    checked = setting.strict,
                    onCheckedChange = onToggleStrict,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            Spacer(Modifier.height(12.dp))
            SettingRow(
                title = "允许补录",
                subtitle = if (setting.allowBackfill) "关闭后只能记录当天，且不可恢复"
                else "已关闭，只能记录当天"
            ) {
                Switch(
                    checked = setting.allowBackfill,
                    onCheckedChange = { enable -> if (!enable) confirmDisableBackfill = true },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "目标体重（kg）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = goalText,
                    onValueChange = { input ->
                        goalText = input.filter { it.isDigit() || it == '.' }.take(5)
                        goalError = null
                        goalSavedNotice = null
                    },
                    singleLine = true,
                    isError = goalError != null,
                    placeholder = { Text("例如 60") },
                    suffix = { Text("kg", style = MaterialTheme.typography.labelMedium) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { saveGoal() }),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                TextButton(onClick = { saveGoal() }) {
                    Text(
                        text = "保存",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (goalError != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = goalError.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (goalSavedNotice != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = goalSavedNotice.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (setting.goalKg != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "当前目标：${WeightUnits.format(WeightUnits.kgToJin(setting.goalKg))} 斤，清空输入框可取消目标",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (confirmDisableBackfill) {
        AlertDialog(
            onDismissRequest = { confirmDisableBackfill = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "关闭体重补录",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "关闭后只能记录当天的体重，无法再补录或修改过去的日期，并且无法重新开启。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDisableBackfill = false
                        onDisableBackfill()
                    }
                ) {
                    Text(
                        text = "确认关闭",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisableBackfill = false }) {
                    Text(text = "取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    action: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            action()
        }
    }
}
