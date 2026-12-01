package com.example.keepday.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import com.example.keepday.ui.theme.HabitAccents
import kotlin.math.ceil

/**
 * 把每日打卡快照渲染成 1080px 宽的一屏式高清分享海报（所见即所得，预览与导出共用）。
 */
object DailyShareCardRenderer {

    private const val WIDTH = 1080f
    private const val OUTER_PAD = 56f
    private const val CARD_WIDTH = WIDTH - OUTER_PAD * 2f
    private const val MAX_TOTAL_ITEMS_COMPACT = 24

    private data class Palette(
        val bgStart: Int,
        val bgEnd: Int,
        val titleText: Int,
        val bodyText: Int,
        val mutedText: Int,
        val pendingCardBg: Int,
        val pendingBorder: Int,
        val badgeBg: Int,
        val placeholderBg: Int,
        val doneHeaderColor: Int,
        val pendingHeaderColor: Int
    )

    private fun paletteOf(theme: ShareCardTheme): Palette = when (theme) {
        ShareCardTheme.LIGHT -> Palette(
            bgStart = 0xFFF6F5FB.toInt(),
            bgEnd = 0xFFEDEAF9.toInt(),
            titleText = 0xFF1B1931.toInt(),
            bodyText = 0xFF2E2B48.toInt(),
            mutedText = 0xFF6F6B8A.toInt(),
            pendingCardBg = 0xFFFFFFFF.toInt(),
            pendingBorder = 0xFFE3DFF2.toInt(),
            badgeBg = 0xFFEDEAF9.toInt(),
            placeholderBg = 0xFFFFFFFF.toInt(),
            doneHeaderColor = 0xFF00A892.toInt(),
            pendingHeaderColor = 0xFF6F6B8A.toInt()
        )

        ShareCardTheme.BRAND -> Palette(
            bgStart = 0xFF1B1633.toInt(),
            bgEnd = 0xFF100D1E.toInt(),
            titleText = 0xFFF2F0FC.toInt(),
            bodyText = 0xFFE2DFF5.toInt(),
            mutedText = 0xFFA5A1C0.toInt(),
            pendingCardBg = 0xFF211E35.toInt(),
            pendingBorder = 0xFF332F4F.toInt(),
            badgeBg = 0xFF2C2847.toInt(),
            placeholderBg = 0xFF1D1A30.toInt(),
            doneHeaderColor = 0xFF4EDBCE.toInt(),
            pendingHeaderColor = 0xFFA5A1C0.toInt()
        )
    }

    private data class VisibleAllocation(
        val visibleDone: List<ShareHabitItem>,
        val hiddenDone: Int,
        val visiblePending: List<ShareHabitItem>,
        val hiddenPending: Int
    )

    private fun allocateVisibleItems(snapshot: ShareCardSnapshot): VisibleAllocation {
        if (snapshot.density != ShareLayoutDensity.COMPACT_TWO_COLUMN) {
            val doneCap = snapshot.maxVisiblePerSection
            val pendingCap = snapshot.maxVisiblePerSection
            val vDone = snapshot.doneItems.take(doneCap)
            val vPending = snapshot.pendingItems.take(pendingCap)
            return VisibleAllocation(
                visibleDone = vDone,
                hiddenDone = (snapshot.doneItems.size - vDone.size).coerceAtLeast(0),
                visiblePending = vPending,
                hiddenPending = (snapshot.pendingItems.size - vPending.size).coerceAtLeast(0)
            )
        }
        // 超多习惯时总条目不超过 24，保证一屏内同时展示「已打卡」与「未打卡」
        val totalDone = snapshot.doneItems.size
        val totalPending = snapshot.pendingItems.size
        if (totalDone + totalPending <= MAX_TOTAL_ITEMS_COMPACT) {
            return VisibleAllocation(snapshot.doneItems, 0, snapshot.pendingItems, 0)
        }
        var doneQuota = minOf(totalDone, MAX_TOTAL_ITEMS_COMPACT / 2)
        var pendingQuota = minOf(totalPending, MAX_TOTAL_ITEMS_COMPACT - doneQuota)
        if (doneQuota + pendingQuota < MAX_TOTAL_ITEMS_COMPACT) {
            doneQuota = minOf(totalDone, MAX_TOTAL_ITEMS_COMPACT - pendingQuota)
        }
        val vDone = snapshot.doneItems.take(doneQuota)
        val vPending = snapshot.pendingItems.take(pendingQuota)
        return VisibleAllocation(
            visibleDone = vDone,
            hiddenDone = (totalDone - vDone.size).coerceAtLeast(0),
            visiblePending = vPending,
            hiddenPending = (totalPending - vPending.size).coerceAtLeast(0)
        )
    }

    fun render(snapshot: ShareCardSnapshot, theme: ShareCardTheme): Bitmap {
        val palette = paletteOf(theme)
        val alloc = allocateVisibleItems(snapshot)

        val heroHeight = if (snapshot.todayWeightJinLabel != null) 416f else 356f
        val sectionHeaderH = 54f
        val placeholderH = 92f
        val rowHeight = when (snapshot.density) {
            ShareLayoutDensity.SINGLE_COLUMN -> 108f
            ShareLayoutDensity.TWO_COLUMN -> 104f
            ShareLayoutDensity.COMPACT_TWO_COLUMN -> 82f
        }
        val rowGap = when (snapshot.density) {
            ShareLayoutDensity.SINGLE_COLUMN -> 16f
            ShareLayoutDensity.TWO_COLUMN -> 16f
            ShareLayoutDensity.COMPACT_TWO_COLUMN -> 12f
        }
        val columns = if (snapshot.density == ShareLayoutDensity.SINGLE_COLUMN) 1 else 2

        fun sectionContentHeight(visibleCount: Int): Float {
            if (visibleCount == 0) return placeholderH
            val rows = ceil(visibleCount.toFloat() / columns).toInt().coerceAtLeast(1)
            return rows * rowHeight + (rows - 1) * rowGap
        }

        val doneContentH = sectionContentHeight(alloc.visibleDone.size)
        val pendingContentH = sectionContentHeight(alloc.visiblePending.size)
        val footerH = 74f

        val contentHeight = OUTER_PAD +
            heroHeight + 36f +
            sectionHeaderH + 12f + doneContentH + 34f +
            sectionHeaderH + 12f + pendingContentH + 36f +
            footerH + OUTER_PAD * 0.7f

        val height = contentHeight.toInt().coerceIn(1120, 1960)
        val bitmap = Bitmap.createBitmap(WIDTH.toInt(), height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. 海报背景
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH, height.toFloat(),
                palette.bgStart, palette.bgEnd, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH, height.toFloat(), bgPaint)

        var y = OUTER_PAD

        // 2. Hero 顶卡
        drawHeroCard(canvas, snapshot, y, heroHeight)
        y += heroHeight + 36f

        // 3. 已打卡区
        drawSectionHeader(
            canvas = canvas,
            y = y,
            title = "✓ 已打卡",
            countText = "${snapshot.doneCount} 项",
            overflowCount = alloc.hiddenDone,
            accentColor = palette.doneHeaderColor,
            palette = palette
        )
        y += sectionHeaderH + 12f
        if (alloc.visibleDone.isEmpty()) {
            drawPlaceholderCard(
                canvas = canvas,
                y = y,
                height = placeholderH,
                text = "今天还没开始打卡，现在就是最好的起点",
                palette = palette
            )
        } else {
            drawHabitGrid(
                canvas = canvas,
                items = alloc.visibleDone,
                startY = y,
                columns = columns,
                rowHeight = rowHeight,
                rowGap = rowGap,
                density = snapshot.density,
                theme = theme,
                palette = palette
            )
        }
        y += doneContentH + 34f

        // 4. 未打卡区
        drawSectionHeader(
            canvas = canvas,
            y = y,
            title = "○ 未打卡",
            countText = "${snapshot.pendingItems.size} 项",
            overflowCount = alloc.hiddenPending,
            accentColor = palette.pendingHeaderColor,
            palette = palette
        )
        y += sectionHeaderH + 12f
        if (alloc.visiblePending.isEmpty()) {
            drawPlaceholderCard(
                canvas = canvas,
                y = y,
                height = placeholderH,
                text = if (snapshot.totalCount == 0) "还没有添加习惯" else "今日目标已全部达成 ✨",
                palette = palette
            )
        } else {
            drawHabitGrid(
                canvas = canvas,
                items = alloc.visiblePending,
                startY = y,
                columns = columns,
                rowHeight = rowHeight,
                rowGap = rowGap,
                density = snapshot.density,
                theme = theme,
                palette = palette
            )
        }

        // 5. 底部汇总
        val footerY = (height - OUTER_PAD * 0.7f - 28f).coerceAtLeast(y + pendingContentH + 40f)
        drawFooter(canvas, snapshot, footerY, palette)

        return bitmap
    }

    private fun drawHeroCard(
        canvas: Canvas,
        snapshot: ShareCardSnapshot,
        top: Float,
        height: Float
    ) {
        val rect = RectF(OUTER_PAD, top, WIDTH - OUTER_PAD, top + height)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(0xFF7C6BFF.toInt(), 0xFF5B4BE0.toInt(), 0xFF3F2FB8.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, 44f, 44f, cardPaint)

        val innerLeft = rect.left + 44f
        val innerRight = rect.right - 44f

        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt()
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("KeepDay · 每日打卡", innerLeft, rect.top + 66f, brandPaint)

        val dateText = "${snapshot.today.monthValue}月${snapshot.today.dayOfMonth}日 · ${snapshot.weekdayLabel}"
        val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt()
            textSize = 26f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(dateText, innerRight, rect.top + 66f, datePaint)

        // 右侧圆环进度
        val ringRadius = 64f
        val ringCx = innerRight - ringRadius
        val ringCy = rect.top + 178f
        val ringRect = RectF(
            ringCx - ringRadius,
            ringCy - ringRadius,
            ringCx + ringRadius,
            ringCy + ringRadius
        )
        val trackRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            color = 0x38FFFFFF
        }
        canvas.drawArc(ringRect, 0f, 360f, false, trackRing)

        if (snapshot.completionPercent > 0) {
            val fillRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 14f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    ringRect.left, ringRect.top, ringRect.right, ringRect.bottom,
                    0xFFFFE0A8.toInt(), Color.WHITE, Shader.TileMode.CLAMP
                )
            }
            canvas.drawArc(
                ringRect,
                -90f,
                360f * (snapshot.completionPercent / 100f),
                false,
                fillRing
            )
        }

        val pctPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pctY = ringCy - (pctPaint.descent() + pctPaint.ascent()) / 2f
        canvas.drawText("${snapshot.completionPercent}%", ringCx, pctY, pctPaint)

        // 主标题
        val allDone = snapshot.totalCount > 0 && snapshot.doneCount == snapshot.totalCount
        val headline = when {
            snapshot.totalCount == 0 -> "今天还没建习惯"
            allDone -> "今日全部完成 🎉"
            else -> "今日完成 ${snapshot.doneCount} / ${snapshot.totalCount}"
        }
        val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(headline, innerLeft, rect.top + 172f, headlinePaint)

        val subText = when {
            snapshot.totalCount == 0 -> "添加一个小目标，开始记录每一天"
            allDone -> "节奏稳稳拿捏，明天继续保持"
            else -> "已完成 ${snapshot.doneCount} 项，还剩 ${snapshot.pendingItems.size} 项待完成"
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xBAFFFFFF.toInt()
            textSize = 27f
        }
        canvas.drawText(subText, innerLeft, rect.top + 224f, subPaint)

        // 横向进度条
        val barTop = rect.top + 276f
        val barH = 14f
        val barRect = RectF(innerLeft, barTop, innerRight, barTop + barH)
        val barTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x38FFFFFF
        }
        canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, barTrackPaint)

        val ratio = if (snapshot.totalCount == 0) 0f
        else (snapshot.doneCount.toFloat() / snapshot.totalCount).coerceIn(0f, 1f)
        if (ratio > 0f) {
            val fillRect = RectF(
                innerLeft,
                barTop,
                innerLeft + (innerRight - innerLeft) * ratio,
                barTop + barH
            )
            val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    fillRect.left, fillRect.top, fillRect.right, fillRect.top,
                    0xFFFFE0A8.toInt(), 0xFFFFF7E6.toInt(), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(fillRect, barH / 2f, barH / 2f, barFillPaint)
        }

        // 可选体重胶囊
        snapshot.todayWeightJinLabel?.let { weightLabel ->
            val pillTop = barTop + 34f
            val pillText = "⚖️ 今日体重 $weightLabel"
            val pillTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 25f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val textW = pillTextPaint.measureText(pillText)
            val pillRect = RectF(innerLeft, pillTop, innerLeft + textW + 44f, pillTop + 52f)
            val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x2EFFFFFF
            }
            canvas.drawRoundRect(pillRect, 26f, 26f, pillBgPaint)
            val ty = pillRect.centerY() - (pillTextPaint.descent() + pillTextPaint.ascent()) / 2f
            canvas.drawText(pillText, innerLeft + 22f, ty, pillTextPaint)
        }
    }

    private fun drawSectionHeader(
        canvas: Canvas,
        y: Float,
        title: String,
        countText: String,
        overflowCount: Int,
        accentColor: Int,
        palette: Palette
    ) {
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.titleText
            textSize = 33f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleBaseline = y + 36f
        canvas.drawText(title, OUTER_PAD, titleBaseline, titlePaint)

        val badgeLabel = if (overflowCount > 0) "$countText · 另余 $overflowCount 项" else countText
        val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleWidth = titlePaint.measureText(title)
        val badgeWidth = badgePaint.measureText(badgeLabel) + 28f
        val badgeLeft = OUTER_PAD + titleWidth + 16f
        val badgeRect = RectF(badgeLeft, y + 6f, badgeLeft + badgeWidth, y + 44f)
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.badgeBg
        }
        canvas.drawRoundRect(badgeRect, 19f, 19f, badgeBgPaint)
        val badgeTextY = badgeRect.centerY() - (badgePaint.descent() + badgePaint.ascent()) / 2f
        canvas.drawText(badgeLabel, badgeLeft + 14f, badgeTextY, badgePaint)
    }

    private fun drawPlaceholderCard(
        canvas: Canvas,
        y: Float,
        height: Float,
        text: String,
        palette: Palette
    ) {
        val rect = RectF(OUTER_PAD, y, WIDTH - OUTER_PAD, y + height)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.placeholderBg
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = palette.pendingBorder
        }
        canvas.drawRoundRect(rect, 26f, 26f, bgPaint)
        canvas.drawRoundRect(rect, 26f, 26f, borderPaint)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.mutedText
            textSize = 26f
            textAlign = Paint.Align.CENTER
        }
        val ty = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(text, rect.centerX(), ty, textPaint)
    }

    private fun drawHabitGrid(
        canvas: Canvas,
        items: List<ShareHabitItem>,
        startY: Float,
        columns: Int,
        rowHeight: Float,
        rowGap: Float,
        density: ShareLayoutDensity,
        theme: ShareCardTheme,
        palette: Palette
    ) {
        val colGap = 16f
        val itemWidth = if (columns == 1) CARD_WIDTH else (CARD_WIDTH - colGap) / 2f
        items.forEachIndexed { index, item ->
            val row = index / columns
            val col = index % columns
            val left = OUTER_PAD + col * (itemWidth + colGap)
            val top = startY + row * (rowHeight + rowGap)
            val rect = RectF(left, top, left + itemWidth, top + rowHeight)
            drawHabitItemCard(canvas, rect, item, density, theme, palette)
        }
    }

    private fun drawHabitItemCard(
        canvas: Canvas,
        rect: RectF,
        item: ShareHabitItem,
        density: ShareLayoutDensity,
        theme: ShareCardTheme,
        palette: Palette
    ) {
        val accent = HabitAccents[item.accentIndex.mod(HabitAccents.size)]
        val accentStart = accent.start.toArgb()
        val accentEnd = accent.end.toArgb()
        val compact = density == ShareLayoutDensity.COMPACT_TWO_COLUMN
        val radius = if (compact) 22f else 26f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (item.done) {
                if (theme == ShareCardTheme.LIGHT) blendAlpha(accentStart, 0xFFFFFFFF.toInt(), 0.11f)
                else blendAlpha(accentStart, 0xFF1F1C33.toInt(), 0.22f)
            } else {
                palette.pendingCardBg
            }
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = if (item.done) {
                blendAlpha(accentStart, palette.pendingBorder, 0.55f)
            } else {
                palette.pendingBorder
            }
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        val hPad = if (compact) 16f else 22f
        val emojiSize = if (compact) 46f else 56f
        val emojiRect = RectF(
            rect.left + hPad,
            rect.centerY() - emojiSize / 2f,
            rect.left + hPad + emojiSize,
            rect.centerY() + emojiSize / 2f
        )
        val emojiBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = blendAlpha(
                accentStart,
                if (theme == ShareCardTheme.LIGHT) 0xFFFFFFFF.toInt() else 0xFF28243E.toInt(),
                0.20f
            )
        }
        canvas.drawRoundRect(emojiRect, emojiSize / 3f, emojiSize / 3f, emojiBgPaint)

        val emojiTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = if (compact) 24f else 28f
            textAlign = Paint.Align.CENTER
        }
        val emojiY = emojiRect.centerY() - (emojiTextPaint.descent() + emojiTextPaint.ascent()) / 2f
        canvas.drawText(item.emoji, emojiRect.centerX(), emojiY, emojiTextPaint)

        // 右侧状态徽标
        val statusSize = if (compact) 34f else 42f
        val statusRight = rect.right - hPad
        val statusCx = statusRight - statusSize / 2f
        val statusCy = rect.centerY()
        if (item.done) {
            val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    statusCx - statusSize / 2f,
                    statusCy - statusSize / 2f,
                    statusCx + statusSize / 2f,
                    statusCy + statusSize / 2f,
                    accentStart,
                    accentEnd,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(statusCx, statusCy, statusSize / 2f, statusPaint)
            val checkPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = if (compact) 20f else 24f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val checkY = statusCy - (checkPaint.descent() + checkPaint.ascent()) / 2f
            canvas.drawText("✓", statusCx, checkY, checkPaint)
        } else {
            val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = palette.mutedText
            }
            canvas.drawCircle(statusCx, statusCy, statusSize / 2f - 2f, circlePaint)
        }

        val textLeft = emojiRect.right + (if (compact) 12f else 16f)
        val textMaxWidth = (statusRight - statusSize - 14f - textLeft).coerceAtLeast(60f)

        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.titleText
            textSize = if (compact) 25f else 29f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleDisplay = if (item.pinned) "📌 ${item.name}" else item.name
        val ellipsizedName = TextUtils.ellipsize(
            titleDisplay,
            namePaint,
            textMaxWidth,
            TextUtils.TruncateAt.END
        ).toString()

        if (compact) {
            // 紧凑两列模式只展示习惯名 + 关键短标签（连续天数或本周目标）
            val nameY = rect.centerY() - 8f
            canvas.drawText(ellipsizedName, textLeft, nameY, namePaint)
            val metaText = if (item.done && item.streak > 0) "🔥 ${item.streak}天" else item.weekProgressLabel
            val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (item.done) accentStart else palette.mutedText
                textSize = 20f
            }
            val ellipsizedMeta = TextUtils.ellipsize(
                metaText,
                metaPaint,
                textMaxWidth,
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(ellipsizedMeta, textLeft, rect.centerY() + 22f, metaPaint)
        } else {
            val nameY = rect.centerY() - 10f
            canvas.drawText(ellipsizedName, textLeft, nameY, namePaint)

            val subLabel = if (item.done) {
                val timePart = item.checkTimeLabel?.let { " · $it" }.orEmpty()
                val streakPart = if (item.streak > 0) "🔥 连续 ${item.streak} 天" else "已完成"
                if (density == ShareLayoutDensity.SINGLE_COLUMN) "$streakPart$timePart" else streakPart
            } else {
                item.weekProgressLabel
            }
            val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (item.done) accentStart else palette.mutedText
                textSize = 22f
            }
            val ellipsizedSub = TextUtils.ellipsize(
                subLabel,
                metaPaint,
                textMaxWidth,
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(ellipsizedSub, textLeft, rect.centerY() + 26f, metaPaint)
        }
    }

    private fun drawFooter(
        canvas: Canvas,
        snapshot: ShareCardSnapshot,
        baselineY: Float,
        palette: Palette
    ) {
        val leftPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.mutedText
            textSize = 24f
        }
        canvas.drawText(
            "最长连续 🔥 ${snapshot.bestStreak} 天 · 累计打卡 ${snapshot.totalCheckIns} 次",
            OUTER_PAD,
            baselineY,
            leftPaint
        )
        val rightPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.mutedText
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("KeepDay", WIDTH - OUTER_PAD, baselineY, rightPaint)
    }

    private fun blendAlpha(fg: Int, bg: Int, alpha: Float): Int {
        val a = alpha.coerceIn(0f, 1f)
        val r = (Color.red(fg) * a + Color.red(bg) * (1f - a)).toInt()
        val g = (Color.green(fg) * a + Color.green(bg) * (1f - a)).toInt()
        val b = (Color.blue(fg) * a + Color.blue(bg) * (1f - a)).toInt()
        return Color.rgb(r, g, b)
    }
}
