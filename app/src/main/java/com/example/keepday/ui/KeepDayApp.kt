package com.example.keepday.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.keepday.calendar.CalendarReminder
import com.example.keepday.data.BackupManager
import com.example.keepday.data.Habit
import com.example.keepday.data.HabitStore
import com.example.keepday.data.SettingsStore
import com.example.keepday.data.ThemeMode
import com.example.keepday.data.TodayClock
import com.example.keepday.data.weight.WeightMath
import com.example.keepday.data.weight.WeightStore
import com.example.keepday.ui.components.CelebrationOverlay
import com.example.keepday.ui.detail.HabitDetailScreen
import com.example.keepday.ui.editor.HabitEditorDialog
import com.example.keepday.ui.egg.BirthdayCelebration
import com.example.keepday.ui.egg.BirthdayEgg
import com.example.keepday.ui.settings.SettingsSheet
import com.example.keepday.ui.share.DailyShareSheet
import com.example.keepday.ui.stats.StatsScreen
import com.example.keepday.ui.today.TodayScreen
import com.example.keepday.ui.weight.WeightInputSheet
import com.example.keepday.ui.weight.WeightScreen
import com.example.keepday.ui.weight.WeightSettingsSheet
import com.example.keepday.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate

private const val MAX_BACKUP_BYTES = 5 * 1024 * 1024

private enum class AppTab(val label: String, val glyph: String) {
    Today(label = "今日", glyph = "☀"),
    Weight(label = "体重", glyph = "⚖"),
    Stats(label = "统计", glyph = "◎")
}

@Composable
fun KeepDayApp() {
    val habits by HabitStore.habits.collectAsState()
    val habitResetNotices by HabitStore.resetNotices.collectAsState()
    val weightEntries by WeightStore.entries.collectAsState()
    val weightSetting by WeightStore.setting.collectAsState()
    val weightResetNotice by WeightStore.resetNotice.collectAsState()
    val pendingFirst by SettingsStore.pendingFirst.collectAsState()
    val themeMode by SettingsStore.themeMode.collectAsState()
    val calendarReminder by SettingsStore.calendarReminder.collectAsState()
    val today by TodayClock.today.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var tabName by rememberSaveable { mutableStateOf(AppTab.Today.name) }
    val tab = AppTab.entries.firstOrNull { it.name == tabName } ?: AppTab.Today
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var backfillTargetId by remember { mutableStateOf<String?>(null) }
    var weightInputEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var showWeightSettings by rememberSaveable { mutableStateOf(false) }
    var showShareSheet by rememberSaveable { mutableStateOf(false) }
    var showBirthdayEgg by remember { mutableStateOf(false) }
    var lastBirthdayEpochDay by rememberSaveable { mutableLongStateOf(Long.MIN_VALUE) }

    var calendarPermissionGranted by remember {
        mutableStateOf(CalendarReminder.hasPermission(context))
    }

    // 生日彩蛋：国历 11-27 / 农历十月二十六；跨天到生日或冷启动当天播放，旋转不重复触发
    LaunchedEffect(today) {
        val epoch = today.toEpochDay()
        if (lastBirthdayEpochDay != epoch && BirthdayEgg.isBirthday(today)) {
            lastBirthdayEpochDay = epoch
            showBirthdayEgg = true
        }
    }

    // 消费严格模式断签通知，给用户明确反馈
    LaunchedEffect(habitResetNotices) {
        if (habitResetNotices.isNotEmpty()) {
            val names = habitResetNotices.distinct().joinToString("、")
            HabitStore.consumeResetNotices()
            snackbarHostState.showSnackbar(
                message = "严格模式断签：$names 连续天数已清零",
                duration = SnackbarDuration.Long
            )
        }
    }
    LaunchedEffect(weightResetNotice) {
        if (weightResetNotice) {
            WeightStore.consumeResetNotice()
            snackbarHostState.showSnackbar(
                message = "体重严格模式断签，连续记录天数已清零",
                duration = SnackbarDuration.Long
            )
        }
    }

    suspend fun syncCalendarWithSystem() {
        val granted = CalendarReminder.hasPermission(context)
        calendarPermissionGranted = granted
        if (granted) {
            val exists = withContext(Dispatchers.IO) {
                CalendarReminder.existingEventId(context) != null
            }
            val current = SettingsStore.calendarReminder.value
            if (exists != current.created) {
                SettingsStore.updateCalendarReminder(current.hour, current.minute, exists)
            }
        }
    }

    // 每次回到前台对齐日历权限和系统日历里的真实事件状态
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch { syncCalendarWithSystem() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun applyCalendarReminder(hour: Int, minute: Int) {
        scope.launch {
            val created = withContext(Dispatchers.IO) {
                CalendarReminder.createOrUpdate(context, hour, minute)
            }
            if (created) {
                SettingsStore.updateCalendarReminder(hour, minute, true)
                snackbarHostState.showSnackbar(
                    "已在系统日历创建每天 $hour:${minute.toString().padStart(2, '0')} 的提醒"
                )
            } else {
                // 没有可写日历或权限异常：退回到系统日历的新建事件界面，由用户确认
                val opened = CalendarReminder.openInsertIntent(context, hour, minute)
                snackbarHostState.showSnackbar(
                    if (opened) "请在日历页面确认保存这条每日提醒"
                    else "没有可用的日历应用"
                )
            }
        }
    }

    var pendingCalendarTime by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.all { it }
        calendarPermissionGranted = CalendarReminder.hasPermission(context)
        val time = pendingCalendarTime
        pendingCalendarTime = null
        when {
            granted && time != null -> applyCalendarReminder(time.first, time.second)
            !granted -> scope.launch {
                snackbarHostState.showSnackbar("未授予日历权限，无法创建提醒")
            }
        }
    }

    fun setCalendarReminder(hour: Int, minute: Int) {
        if (CalendarReminder.hasPermission(context)) {
            applyCalendarReminder(hour, minute)
        } else {
            pendingCalendarTime = hour to minute
            calendarPermissionLauncher.launch(CalendarReminder.permissions())
        }
    }

    fun removeCalendarReminder() {
        if (!CalendarReminder.hasPermission(context)) {
            scope.launch {
                snackbarHostState.showSnackbar("未授予日历权限，请在系统日历中手动删除或先授权")
            }
            return
        }
        scope.launch {
            val removed = withContext(Dispatchers.IO) {
                CalendarReminder.deleteExisting(context)
            }
            SettingsStore.updateCalendarReminder(calendarReminder.hour, calendarReminder.minute, false)
            snackbarHostState.showSnackbar(if (removed) "已删除日历提醒" else "日历里没有找到提醒")
        }
    }

    var pendingImport by remember { mutableStateOf<Pair<String, BackupManager.BackupPreview>?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val payload = BackupManager.exportJson()
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("openOutputStream failed")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(
                    if (ok) "备份已导出" else "导出失败，换个位置再试"
                )
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val readOutcome = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val buffer = ByteArray(8192)
                            val out = ByteArrayOutputStream()
                            var total = 0
                            while (true) {
                                val count = input.read(buffer)
                                if (count <= 0) break
                                total += count
                                if (total > MAX_BACKUP_BYTES) {
                                    return@runCatching "TOO_LARGE" to null
                                }
                                out.write(buffer, 0, count)
                            }
                            "OK" to out.toString(Charsets.UTF_8.name())
                        } ?: ("FAIL" to null)
                    }.getOrElse { "FAIL" to null }
                }
                when (readOutcome.first) {
                    "TOO_LARGE" -> snackbarHostState.showSnackbar("备份文件过大，无法读取")
                    "FAIL" -> snackbarHostState.showSnackbar("读取备份失败")
                    else -> {
                        val text = readOutcome.second
                        if (text.isNullOrBlank()) {
                            snackbarHostState.showSnackbar("备份文件内容为空")
                        } else {
                            val preview = BackupManager.inspect(text)
                            if (!preview.valid) {
                                snackbarHostState.showSnackbar(
                                    preview.errorMessage ?: "备份文件格式无效"
                                )
                            } else {
                                pendingImport = text to preview
                            }
                        }
                    }
                }
            }
        }
    }

    fun deleteHabit(habit: Habit) {
        val index = habits.indexOfFirst { it.id == habit.id }
        HabitStore.delete(habit.id)
        if (detailId == habit.id) detailId = null
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "已删除「${habit.name}」",
                actionLabel = "撤销",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                HabitStore.restore(habit, index)
            }
        }
    }

    // 当天全部完成时播放庆祝动画：只在已完成数实际增加且变为全部完成时触发，删除未完成习惯不触发
    val doneToday = habits.count { it.isDone(today) }
    var celebrating by remember { mutableStateOf(false) }
    var celebrated by remember {
        mutableStateOf(habits.isNotEmpty() && doneToday == habits.size)
    }
    var prevDoneToday by remember { mutableIntStateOf(doneToday) }
    LaunchedEffect(doneToday, habits.size) {
        val allDone = habits.isNotEmpty() && doneToday == habits.size
        if (allDone && !celebrated && doneToday > prevDoneToday) {
            celebrated = true
            celebrating = true
        } else if (!allDone) {
            celebrated = false
        }
        prevDoneToday = doneToday
    }

    // 数据或日期变化后刷新桌面小组件
    LaunchedEffect(habits, today) {
        WidgetUpdater.updateAll(context)
    }

    val detailHabit = habits.firstOrNull { it.id == detailId }
    val editorTarget = editorTargetId?.let { id -> habits.firstOrNull { it.id == id } }
    val backfillTarget = backfillTargetId?.let { id -> habits.firstOrNull { it.id == id } }
    val weightInputDate = weightInputEpochDay?.let { LocalDate.ofEpochDay(it) }

    // 返回键逐级回退：详情页 → 列表，其它 Tab → 今日，最后才退出应用
    BackHandler(enabled = detailHabit != null) {
        detailId = null
    }
    BackHandler(enabled = detailHabit == null && tab != AppTab.Today) {
        tabName = AppTab.Today.name
    }

    val isDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (detailHabit == null) {
                KeepDayBottomBar(current = tab, onSelect = { tabName = it.name })
            }
        },
        floatingActionButton = {
            if (detailHabit == null && tab == AppTab.Today) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editorTargetId = null
                        showEditor = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(22.dp),
                    icon = { Text("＋", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                    text = { Text("添加习惯", fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Crossfade(targetState = Pair(detailHabit?.id, tab), label = "screen") { state ->
                val currentDetail = habits.firstOrNull { it.id == state.first }
                when {
                    currentDetail != null -> HabitDetailScreen(
                        habit = currentDetail,
                        today = today,
                        onBack = { detailId = null },
                        onToggleDate = { date ->
                            val isBackfill = date.isBefore(today) && !currentDetail.isDone(date)
                            val changed = HabitStore.toggle(currentDetail.id, date)
                            if (changed && isBackfill) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        message = "补卡干嘛？是不是又忘了打卡？小心揍你屁屁",
                                        duration = SnackbarDuration.Short
                                    )
                                }
                            }
                        },
                        onEdit = {
                            editorTargetId = currentDetail.id
                            showEditor = true
                        },
                        onDelete = { deleteHabit(currentDetail) }
                    )

                    state.second == AppTab.Weight -> WeightScreen(
                        entries = weightEntries,
                        setting = weightSetting,
                        today = today,
                        onRecord = { date -> weightInputEpochDay = date.toEpochDay() },
                        onOpenSettings = { showWeightSettings = true }
                    )

                    state.second == AppTab.Stats -> StatsScreen(
                        habits = habits,
                        today = today,
                        onAdd = {
                            editorTargetId = null
                            showEditor = true
                        }
                    )

                    else -> TodayScreen(
                        habits = habits,
                        today = today,
                        onToggle = { habit -> HabitStore.toggle(habit.id, today) },
                        onOpenDetail = { habit -> detailId = habit.id },
                        onEdit = { habit ->
                            editorTargetId = habit.id
                            showEditor = true
                        },
                        onDelete = { habit -> deleteHabit(habit) },
                        onAdd = {
                            editorTargetId = null
                            showEditor = true
                        },
                        onOpenShare = { showShareSheet = true },
                        onOpenSettings = { showSettings = true },
                        onTogglePin = { habit -> HabitStore.togglePin(habit.id) },
                        onMove = { habit, offset ->
                            HabitStore.move(
                                id = habit.id,
                                offset = offset,
                                pendingFirst = pendingFirst,
                                today = today
                            )
                        },
                        onToggleBackfill = { habit -> backfillTargetId = habit.id },
                        onCompleteAll = {
                            val completed = HabitStore.completeAllToday(today)
                            if (completed > 0) {
                                scope.launch {
                                    snackbarHostState.showSnackbar("已一键完成 $completed 个习惯")
                                }
                            }
                        },
                        pendingFirst = pendingFirst
                    )
                }
            }

            if (celebrating) {
                CelebrationOverlay(onFinished = { celebrating = false })
            }
        }
    }

    if (showEditor) {
        HabitEditorDialog(
            initial = editorTarget,
            onDismiss = { showEditor = false },
            onSubmit = { name, emoji, accentIndex, weekGoal, strict, allowBackfill ->
                val target = editorTarget
                val success = if (target == null) {
                    HabitStore.add(name, emoji, accentIndex, weekGoal, strict, allowBackfill)
                } else {
                    HabitStore.edit(target.id, name, emoji, accentIndex, weekGoal, strict, today)
                }
                if (success) showEditor = false
                success
            }
        )
    }

    pendingImport?.let { (raw, preview) ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "恢复备份",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "这份备份包含 ${preview.habitCount} 个习惯、${preview.weightCount} 条体重记录。" +
                        "恢复会覆盖当前所有数据，且无法撤销。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val result = BackupManager.importJson(raw)
                        pendingImport = null
                        detailId = null
                        scope.launch {
                            if (result.success) {
                                syncCalendarWithSystem()
                                snackbarHostState.showSnackbar(
                                    "已恢复 ${result.habitCount} 个习惯、${result.weightCount} 条体重记录"
                                )
                            } else {
                                snackbarHostState.showSnackbar(result.message ?: "恢复失败")
                            }
                        }
                    }
                ) {
                    Text(
                        text = "覆盖并恢复",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) {
                    Text(text = "取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    backfillTarget?.let { habit ->
        AlertDialog(
            onDismissRequest = { backfillTargetId = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "关闭补卡",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "关闭后「${habit.name}」只能打当天的卡，漏掉的日期再也补不回来，" +
                        "并且无法重新开启。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        HabitStore.toggleBackfill(habit.id)
                        backfillTargetId = null
                        scope.launch { snackbarHostState.showSnackbar("已关闭「${habit.name}」的补卡") }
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
                TextButton(onClick = { backfillTargetId = null }) {
                    Text(text = "取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showBirthdayEgg) {
        BirthdayCelebration(onFinished = { showBirthdayEgg = false })
    }

    weightInputDate?.let { date ->
        WeightInputSheet(
            date = date,
            today = today,
            existingKg = WeightMath.entryAt(weightEntries, date)?.kg,
            lastKg = weightEntries.maxByOrNull { it.epochDay }?.kg,
            onDismiss = { weightInputEpochDay = null },
            onSave = { kg ->
                val saved = WeightStore.record(date, kg, today)
                weightInputEpochDay = null
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (saved) {
                            "已记录 ${date.monthValue} 月 ${date.dayOfMonth} 日的体重"
                        } else {
                            "该日期不允许补录"
                        }
                    )
                }
            },
            onDelete = {
                val removed = WeightStore.removeEntry(date, today)
                weightInputEpochDay = null
                scope.launch {
                    if (removed == null) {
                        snackbarHostState.showSnackbar("该日期的记录不允许删除")
                    } else {
                        val res = snackbarHostState.showSnackbar(
                            message = "已删除 ${date.monthValue} 月 ${date.dayOfMonth} 日体重记录",
                            actionLabel = "撤销",
                            duration = SnackbarDuration.Short
                        )
                        if (res == SnackbarResult.ActionPerformed) {
                            WeightStore.restore(removed)
                        }
                    }
                }
            }
        )
    }

    if (showWeightSettings) {
        WeightSettingsSheet(
            setting = weightSetting,
            onToggleStrict = { WeightStore.updateStrict(it, today) },
            onDisableBackfill = { WeightStore.disableBackfill() },
            onUpdateGoal = { kg -> WeightStore.updateGoal(kg) },
            onDismiss = { showWeightSettings = false }
        )
    }

    if (showShareSheet) {
        val todayWeightKg = WeightMath.entryAt(weightEntries, today)?.kg
        DailyShareSheet(
            habits = habits,
            today = today,
            todayWeightKg = todayWeightKg,
            initialDarkTheme = isDarkTheme,
            onFeedback = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showShareSheet = false }
        )
    }

    if (showSettings) {
        SettingsSheet(
            pendingFirst = pendingFirst,
            habitsCount = habits.size,
            weightEntriesCount = weightEntries.size,
            themeMode = themeMode,
            onThemeModeChange = { SettingsStore.updateThemeMode(it) },
            calendarReminder = calendarReminder,
            calendarPermissionGranted = calendarPermissionGranted,
            onSetCalendarReminder = { hour, minute -> setCalendarReminder(hour, minute) },
            onRemoveCalendarReminder = { removeCalendarReminder() },
            onPendingFirstChange = { SettingsStore.updatePendingFirst(it) },
            onExportBackup = {
                exportLauncher.launch("keepday-backup-${TodayClock.refresh()}.json")
            },
            onImportBackup = {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onClearAll = {
                HabitStore.clearAll()
                WeightStore.clearAll()
                detailId = null
            },
            onDismiss = { showSettings = false }
        )
    }
}

@Composable
private fun KeepDayBottomBar(current: AppTab, onSelect: (AppTab) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppTab.entries.forEach { item ->
                BottomBarItem(
                    item = item,
                    selected = item == current,
                    onClick = { onSelect(item) }
                )
            }
        }
    }
}

@Composable
private fun BottomBarItem(item: AppTab, selected: Boolean, onClick: () -> Unit) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(220),
        label = "tabColor"
    )
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surface
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(text = item.glyph, color = contentColor, fontSize = 15.sp)
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor
        )
    }
}
