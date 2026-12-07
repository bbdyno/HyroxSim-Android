package com.bbdyno.hyroxsim.feature.summary

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.bbdyno.hyroxsim.core.design.AthleticCondensedFontFamily
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.domain.share.ShareCardData
import com.bbdyno.hyroxsim.core.domain.share.ShareTemplate
import com.bbdyno.hyroxsim.core.domain.share.ShareTone
import com.bbdyno.hyroxsim.core.domain.share.SummaryShareCardContent
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** 이미지 안에 찍히는, 화면 언어에 따라 달라지는 글자. */
data class ShareCardStrings(
    /** "Finish". */
    val finish: String,
    /** "vs goal". */
    val vsGoal: String,
    /** "Simulated with HYROX SIM". */
    val tagline: String,
)

/**
 * 공유 이미지를 그린다 (iOS `SummaryShareCardRenderer` + `ShareTemplateRenderer`).
 *
 * 화면 스냅샷이 아니라 값으로, 화면 밖 비트맵에 직접 그려서 기기 크기·글자 크기 설정과 상관없이
 * 항상 같은 구도가 나온다. 좌표는 모두 결과 이미지의 픽셀이다. 글자는 정해진 폭을 넘으면
 * 먼저 크기를 줄이고, 그래도 넘으면 말줄임한다.
 */
class ShareCardRenderer(
    private val data: ShareCardData,
    private val classic: SummaryShareCardContent,
    private val strings: ShareCardStrings,
) {

    fun render(template: ShareTemplate): Bitmap {
        val bitmap = Bitmap.createBitmap(template.width, template.height, Bitmap.Config.ARGB_8888)
        // 밀도에 따라 늘어나지 않게: 한 픽셀이 그대로 한 픽셀이다.
        bitmap.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(bitmap)
        canvas.drawColor(HyroxColors.Background.toArgb())
        val width = template.width.toFloat()
        val height = template.height.toFloat()
        when (template) {
            ShareTemplate.Classic -> drawClassic(canvas, width, height)
            ShareTemplate.BigNumber -> drawBigNumber(canvas, width, height)
            ShareTemplate.Splits -> drawSplits(canvas, width, height)
        }
        return bitmap
    }

    // region 요약 (9:16)

    private fun drawClassic(canvas: Canvas, canvasWidth: Float, canvasHeight: Float) {
        val margin = 96f
        val width = canvasWidth - margin * 2
        var y = 120f

        // 브랜드 + 골드 줄.
        y = canvas.line("HYROX SIM", margin, y, width, HyroxType.body(44, FontWeight.Bold).paint(HyroxColors.Accent, kern = 3f)) + 28
        canvas.fill(margin, y, width, 4f, HyroxColors.Accent)
        y += 4 + 56

        classic.division?.let {
            canvas.line(it.uppercase(), margin, y, width, HyroxType.body(34, FontWeight.Bold).paint(HyroxColors.TextSecondary, kern = 2f))
            y += 54
        }
        y = canvas.block(classic.title, margin, y, width, HyroxType.body(56, FontWeight.Bold).paint(HyroxColors.TextPrimary), maxLines = 2) + 40

        // "1:23:45" 는 190 으로도 들어가지만 두 자리 시간대는 넘친다. 그래도 넘치면 line 이 줄인다.
        val totalSize = if (classic.totalTimeText.length > 7) 150 else 190
        y = canvas.line(classic.totalTimeText, margin, y, width, HyroxType.number(totalSize, FontWeight.Bold).paint(HyroxColors.TextPrimary), minScale = 0.3f) + 16

        // 목표와 차이를 한 줄에. 둘을 합쳐 폭을 넘으면 같이 줄인다.
        val goalPaint = HyroxType.number(38, FontWeight.SemiBold).paint(HyroxColors.TextSecondary)
        val deltaPaint = HyroxType.number(38, FontWeight.Bold).paint(
            when (classic.deltaTone) {
                ShareTone.Ahead -> HyroxColors.Accent
                ShareTone.Behind -> HyroxColors.OverGoal
                ShareTone.Neutral -> HyroxColors.TextSecondary
            },
        )
        val notes = listOfNotNull(classic.goalText?.let { it to goalPaint }, classic.deltaText?.let { it to deltaPaint })
        if (notes.isNotEmpty()) {
            val gaps = 32f * (notes.size - 1)
            val natural = notes.sumOf { (text, paint) -> paint.measureText(text).toDouble() }.toFloat()
            if (natural + gaps > width) {
                val scale = ((width - gaps) / natural).coerceAtLeast(0.4f)
                notes.forEach { (_, paint) -> paint.scaled(scale) }
            }
            var x = margin
            var bottom = y
            for ((text, paint) in notes) {
                val room = margin + width - x
                bottom = max(bottom, canvas.line(text, x, y, room, paint, minScale = 1f))
                x += paint.measureText(text) + 32f
            }
            y = bottom
        }

        if (classic.highlights.isNotEmpty()) {
            y += 72
            val rowHeight = 132f
            val cardHeight = classic.highlights.size * rowHeight + 48
            canvas.fillRounded(margin, y, width, cardHeight, 36f, HyroxColors.Surface)
            var rowY = y + 24
            for (highlight in classic.highlights) {
                drawHighlightRow(canvas, highlight, margin + 40, rowY, width - 80)
                rowY += rowHeight
            }
        }

        val footer = HyroxType.body(30, FontWeight.Medium).paint(HyroxColors.TextTertiary)
        val footerText = "${classic.dateText}  ·  ${strings.tagline}"
        fitToWidth(footerText, footer, width, 0.5f)
        canvas.line(footerText, margin, canvasHeight - margin - footer.lineHeight(), width, footer, minScale = 1f)
    }

    private fun drawHighlightRow(canvas: Canvas, highlight: SummaryShareCardContent.Highlight, x: Float, y: Float, width: Float) {
        val valuePaint = HyroxType.number(44, FontWeight.Bold).paint(HyroxColors.Accent)
        val valueWidth = min(ceil(valuePaint.measureText(highlight.valueText)) + 4, width * 0.45f)
        canvas.line(highlight.valueText, x + width - valueWidth, y, valueWidth, valuePaint, align = Layout.Alignment.ALIGN_OPPOSITE)
        canvas.line(highlight.title, x, y + 2, width - valueWidth - 24, HyroxType.body(40, FontWeight.SemiBold).paint(HyroxColors.TextPrimary))

        val barY = y + 74
        canvas.fillRounded(x, barY, width, 10f, 5f, HyroxColors.SurfaceElevated)
        val ratio = if (highlight.ratio.isFinite()) highlight.ratio.coerceIn(0.0, 1.0).toFloat() else 0f
        if (ratio > 0) canvas.fillRounded(x, barY, width * ratio, 10f, 5f, HyroxColors.Accent)
    }

    // endregion

    // region 큰 숫자 (9:16)

    private fun drawBigNumber(canvas: Canvas, canvasWidth: Float, canvasHeight: Float) {
        val margin = 90f
        val width = canvasWidth - margin * 2
        var y = 420f

        y = canvas.line(BRAND, margin, y, width, HyroxType.wide(30, FontWeight.Bold).paint(HyroxColors.TextSecondary, kern = 3f)) + 60
        y = canvas.block(data.eventTitle.uppercase(), margin, y, width, HyroxType.wide(64, FontWeight.Bold).paint(HyroxColors.TextPrimary), maxLines = 3) + 14
        y = canvas.block(data.metaLine, margin, y, width, HyroxType.body(34, FontWeight.Medium).paint(HyroxColors.TextSecondary), maxLines = 2) + 150

        y = canvas.line(strings.finish.uppercase(), margin, y, width, HyroxType.wide(30, FontWeight.Bold).paint(HyroxColors.Accent, kern = 2f)) + 8
        // 한 줄에 들어가는 가장 큰 크기로.
        y = canvas.line(data.totalTime, margin, y, width, HyroxType.bigNumber(300).paint(HyroxColors.Accent), minScale = 0.2f) + 30

        y = drawStrip(canvas, margin, y, width, 26f) + 54

        data.delta?.let { delta ->
            val color = if (data.deltaIsAhead) HyroxColors.Accent else HyroxColors.OverGoal
            val labelBottom = canvas.line(
                strings.vsGoal.uppercase(), margin, y + 44, width / 2 - 20,
                HyroxType.wide(28, FontWeight.Bold).paint(HyroxColors.TextSecondary, kern = 2f),
            )
            canvas.line(delta, margin + width / 2, y, width / 2, HyroxType.bigNumber(110).paint(color), align = Layout.Alignment.ALIGN_OPPOSITE)
            y = max(labelBottom, y + 130) + 30
        }
        data.topPercentText?.let { top ->
            canvas.fill(margin, y, width, HAIRLINE, HyroxColors.StripUpcoming)
            canvas.line(top, margin, y + 34, width, HyroxType.wide(54, FontWeight.Bold).paint(HyroxColors.TextPrimary))
        }
        drawFooter(canvas, margin, canvasWidth, canvasHeight)
    }

    // endregion

    // region 구간 표 (4:5)

    private fun drawSplits(canvas: Canvas, canvasWidth: Float, canvasHeight: Float) {
        val margin = 80f
        val width = canvasWidth - margin * 2
        var y = 80f

        y = canvas.line(BRAND, margin, y, width, HyroxType.wide(26, FontWeight.Bold).paint(HyroxColors.TextSecondary, kern = 3f)) + 26

        // 제목과 완주 시간을 한 줄에. 시간이 길어도 제목 자리를 남긴다.
        val timePaint = HyroxType.bigNumber(120).paint(HyroxColors.Accent)
        fitToWidth(data.totalTime, timePaint, width * 0.6f, 0.4f)
        val timeWidth = min(ceil(timePaint.measureText(data.totalTime)) + 8, width * 0.62f)
        canvas.line(data.totalTime, canvasWidth - margin - timeWidth, y - 10, timeWidth, timePaint, align = Layout.Alignment.ALIGN_OPPOSITE, minScale = 1f)
        val titleWidth = width - timeWidth - 30
        val titleBottom = canvas.block(data.eventTitle.uppercase(), margin, y, titleWidth, HyroxType.wide(44, FontWeight.Bold).paint(HyroxColors.TextPrimary), maxLines = 2)
        val metaBottom = canvas.block(data.metaLine, margin, titleBottom + 8, titleWidth, HyroxType.body(28, FontWeight.Medium).paint(HyroxColors.TextSecondary), maxLines = 2)
        y = max(metaBottom, y + 130) + 30
        y = drawStrip(canvas, margin, y, width, 20f) + 34

        val footerTop = canvasHeight - 120
        val rowHeight = min(96f, (footerTop - y) / max(data.splits.size, 1))
        // 커스텀 코스로 줄이 많아지면 줄 높이에 맞춰 글자도 줄인다.
        val scale = min(1f, rowHeight / 64f)
        for (split in data.splits) {
            canvas.fill(margin, y, width, HAIRLINE, HyroxColors.StripUpcoming)
            val titlePaint = HyroxType.wide(34, FontWeight.Bold).paint(HyroxColors.TextPrimary).scaled(scale)
            val timeColor = when (split.tone) {
                ShareTone.Ahead -> HyroxColors.Accent
                ShareTone.Behind -> HyroxColors.OverGoal
                ShareTone.Neutral -> HyroxColors.TextPrimary
            }
            val splitPaint = HyroxType.number(44).paint(timeColor).scaled(scale)
            val timeColumn = width * 0.34f
            fitToWidth(split.title, titlePaint, width - timeColumn - 20, 0.5f)
            fitToWidth(split.time, splitPaint, timeColumn, 0.5f)
            canvas.line(split.title, margin, y + (rowHeight - titlePaint.lineHeight()) / 2, width - timeColumn - 20, titlePaint, minScale = 1f)
            canvas.line(
                split.time, margin + width - timeColumn, y + (rowHeight - splitPaint.lineHeight()) / 2, timeColumn, splitPaint,
                align = Layout.Alignment.ALIGN_OPPOSITE, minScale = 1f,
            )
            y += rowHeight
        }
        canvas.fill(margin, y, width, HAIRLINE, HyroxColors.StripUpcoming)
        drawFooter(canvas, margin, canvasWidth, canvasHeight)
    }

    // endregion

    // region 공통

    private fun drawFooter(canvas: Canvas, margin: Float, canvasWidth: Float, canvasHeight: Float) {
        canvas.line(
            "HYROXSIM", margin, canvasHeight - 96, canvasWidth - margin * 2,
            HyroxType.wide(24, FontWeight.Bold).paint(HyroxColors.TextTertiary, kern = 3f),
        )
    }

    /** 구간 띠. 아래 끝 y 를 돌려준다. */
    private fun drawStrip(canvas: Canvas, x: Float, y: Float, width: Float, height: Float): Float {
        if (data.cells.isEmpty()) return y
        val count = data.cells.size
        // 칸이 아주 많은 커스텀 코스에서도 칸이 사라지지 않게 간격을 줄인다.
        val gap = min(6f, width / count / 3)
        val cellWidth = (width - gap * (count - 1)) / count
        val radius = height / 2f
        data.cells.forEachIndexed { index, tone ->
            val color = when (tone) {
                ShareTone.Ahead -> HyroxColors.Accent
                ShareTone.Behind -> HyroxColors.OverGoal
                ShareTone.Neutral -> HyroxColors.StripNeutral
            }
            canvas.fillRounded(x + index * (cellWidth + gap), y, cellWidth, height, radius, color)
        }
        return y + height
    }

    // endregion

    private companion object {
        const val BRAND = "HYROX SIM"

        /** 1080 폭 이미지에서 화면의 1dp 헤어라인에 해당하는 두께. */
        const val HAIRLINE = 2f
    }
}

// region 그리기 도구

private fun Canvas.fill(x: Float, y: Float, width: Float, height: Float, color: Color) {
    val paint = Paint().apply {
        this.color = color.toArgb()
        style = Paint.Style.FILL
    }
    drawRect(x, y, x + width, y + height, paint)
}

private fun Canvas.fillRounded(x: Float, y: Float, width: Float, height: Float, radius: Float, color: Color) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        style = Paint.Style.FILL
    }
    drawRoundRect(x, y, x + width, y + height, radius, radius, paint)
}

/** 굵기와 축약 여부로 시스템 서체를 고른다. 굵기 지정은 API 28 부터라 그 아래는 이름으로 고른다. */
private fun typeface(weight: Int, condensed: Boolean): Typeface {
    if (condensed) {
        return Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return Typeface.create(Typeface.SANS_SERIF, weight, false)
    val family = when {
        weight >= 850 -> "sans-serif-black"
        weight in 450..599 -> "sans-serif-medium"
        else -> "sans-serif"
    }
    val bold = weight >= 600
    return Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
}

/**
 * `HyroxType` 의 글자 모양(굵기·축약·가로 배율·고정폭 숫자·자간)을 그대로 옮긴 붓.
 * 글자 크기의 숫자를 이미지 픽셀로 읽는다.
 *
 * @param kern 글자 사이 간격(픽셀). 없으면 토큰의 자간을 쓴다.
 */
private fun TextStyle.paint(color: Color, kern: Float? = null): TextPaint {
    val style = this
    val size = style.fontSize.value
    val condensed = style.fontFamily == AthleticCondensedFontFamily
    return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = size
        this.color = color.toArgb()
        typeface = typeface(style.fontWeight?.weight ?: 400, condensed)
        textScaleX = style.textGeometricTransform?.scaleX ?: 1f
        fontFeatureSettings = style.fontFeatureSettings
        // 자간은 글자 크기에 대한 비율이라 글자를 줄이면 같이 줄어든다.
        letterSpacing = (kern ?: if (style.letterSpacing.isSp) style.letterSpacing.value else 0f) / size
    }
}

private fun TextPaint.scaled(scale: Float): TextPaint = apply { textSize *= scale }

private fun TextPaint.lineHeight(): Float = fontMetrics.let { it.descent - it.ascent }

/** 한 줄 폭이 `width` 에 들어갈 때까지 붓의 글자 크기를 줄인다 (처음 크기의 `minScale` 배까지). */
private fun fitToWidth(text: String, paint: TextPaint, width: Float, minScale: Float) {
    val measured = paint.measureText(text)
    if (measured <= width || measured <= 0f) return
    val floor = paint.textSize * minScale
    // 폭은 글자 크기에 비례한다. 반올림 오차만큼 조금 더 줄인다.
    paint.textSize = max(floor, paint.textSize * width / measured)
    while (paint.textSize > floor && paint.measureText(text) > width) paint.textSize = max(floor, paint.textSize - 1f)
}

private fun layout(text: String, paint: TextPaint, width: Float, align: Layout.Alignment, maxLines: Int?): StaticLayout {
    val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, ceil(width).toInt()))
        .setAlignment(align)
        .setIncludePad(false)
    if (maxLines != null) builder.setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END)
    return builder.build()
}

private fun Canvas.draw(layout: StaticLayout, x: Float, y: Float): Float {
    save()
    translate(x, y)
    layout.draw(this)
    restore()
    return y + layout.height
}

/**
 * 한 줄 글자. 폭을 넘으면 `minScale` 배까지 줄이고, 그래도 넘으면 말줄임한다.
 * @return 글자 아래 끝 y.
 */
private fun Canvas.line(
    text: String,
    x: Float,
    y: Float,
    width: Float,
    paint: TextPaint,
    align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
    minScale: Float = 0.5f,
): Float {
    if (minScale < 1f) fitToWidth(text, paint, width, minScale)
    return draw(layout(text, paint, width, align, maxLines = 1), x, y)
}

/**
 * 여러 줄 글자. `maxLines` 를 넘으면 `minScale` 배까지 줄이고, 그래도 넘으면 마지막 줄을 말줄임한다.
 * @return 글자 아래 끝 y.
 */
private fun Canvas.block(
    text: String,
    x: Float,
    y: Float,
    width: Float,
    paint: TextPaint,
    maxLines: Int,
    minScale: Float = 0.6f,
): Float {
    val floor = paint.textSize * minScale
    while (paint.textSize > floor && layout(text, paint, width, Layout.Alignment.ALIGN_NORMAL, null).lineCount > maxLines) {
        paint.textSize = max(floor, paint.textSize * 0.94f)
    }
    return draw(layout(text, paint, width, Layout.Alignment.ALIGN_NORMAL, maxLines), x, y)
}

// endregion
