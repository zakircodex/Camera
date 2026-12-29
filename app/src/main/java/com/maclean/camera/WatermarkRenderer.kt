package com.maclean.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the watermark for the live preview, saved photos and videos, so all
 * three always look the same. Sizes are designed for a 1080 px wide picture.
 */
object WatermarkRenderer {

    private const val DESIGN_WIDTH = 1080f

    /** A layout never covers more of the picture than this. */
    private const val MAX_HEIGHT_FRACTION = 0.70f

    private val condensed: Typeface =
        Typeface.create("sans-serif-condensed", Typeface.NORMAL)

    private val condensedBold: Typeface =
        Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private val INK = Color.rgb(16, 32, 46)
    private val LABEL = Color.rgb(82, 98, 111)

    /** Returns the rectangle that was covered. */
    fun draw(
        canvas: Canvas,
        outputWidth: Float,
        outputHeight: Float,
        logo: Bitmap,
        data: WatermarkData,
        settings: WatermarkSettings,
        backgroundBitmap: Bitmap? = null,
        maxHeightFraction: Float = MAX_HEIGHT_FRACTION
    ): RectF {
        if (outputWidth <= 0f || outputHeight <= 0f) {
            return RectF()
        }

        val template = data.profile.template
        val base = outputWidth / DESIGN_WIDTH
        val margin =
            if (template == WatermarkTemplate.STRIP) 0f else 28f * base
        val maxWidth = outputWidth - margin * 2f

        val content = Content(data)
        var unit = base * settings.scale.coerceIn(
            WatermarkSettings.MIN_SCALE,
            WatermarkSettings.maxScale(template)
        )
        var block = createBlock(template, content, logo, unit, maxWidth)

        while (
            block.height > outputHeight * maxHeightFraction &&
            unit > base * 0.3f
        ) {
            unit *= 0.92f
            block = createBlock(template, content, logo, unit, maxWidth)
        }

        val left = place(
            settings.centerX * outputWidth, block.width, outputWidth, margin
        )
        val top = place(
            settings.centerY * outputHeight, block.height, outputHeight, margin
        )
        val panel = RectF(left, top, left + block.width, top + block.height)

        block.draw(canvas, panel, backgroundBitmap)
        return panel
    }

    private fun place(
        center: Float,
        size: Float,
        available: Float,
        margin: Float
    ): Float {
        val highest = available - margin - size
        return if (highest <= margin) {
            (available - size) / 2f
        } else {
            (center - size / 2f).coerceIn(margin, highest)
        }
    }

    private fun createBlock(
        template: WatermarkTemplate,
        content: Content,
        logo: Bitmap,
        unit: Float,
        maxWidth: Float
    ): Block =
        when (template) {
            WatermarkTemplate.CARD -> CardBlock(content, logo, unit, maxWidth)
            WatermarkTemplate.STRIP -> StripBlock(content, logo, unit, maxWidth)
            WatermarkTemplate.CLASSIC ->
                ClassicBlock(content, logo, unit, maxWidth)
        }

    // ---------------------------------------------------------------- content

    private class Content(data: WatermarkData) {
        val profile = data.profile
        private val date = Date(data.capturedAtMillis)

        val company = profile.company.trim()
        val purpose = profile.purpose.trim()
        val note = if (profile.showNote) profile.note.trim() else ""

        val person = joined(
            profile.person,
            if (profile.showRole) profile.role else "",
            if (profile.staffId.isBlank()) "" else "ID ${profile.staffId.trim()}"
        )

        val site = joined(
            profile.site,
            if (profile.job.isBlank()) "" else "Job ${profile.job.trim()}"
        )

        val address =
            if (profile.showAddress) {
                joined(
                    data.location.area,
                    data.location.city,
                    data.location.state,
                    data.location.country
                ).ifBlank { "Location unavailable" }
            } else {
                ""
            }

        val gps =
            if (
                profile.showGps &&
                data.location.latitude != null &&
                data.location.longitude != null
            ) {
                String.format(
                    Locale.US,
                    "%.5f, %.5f",
                    data.location.latitude,
                    data.location.longitude
                )
            } else {
                ""
            }

        val time: String =
            if (profile.showTime) {
                SimpleDateFormat(
                    if (data.showSeconds) "hh:mm:ss a" else "hh:mm a",
                    Locale.ENGLISH
                ).format(date)
            } else {
                ""
            }

        val day: String =
            if (profile.showTime) {
                SimpleDateFormat("EEE, dd-MM-yyyy", Locale.ENGLISH).format(date)
            } else {
                ""
            }
    }

    private fun joined(vararg values: String): String =
        values.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(", ")

    // ----------------------------------------------------------------- layouts

    private abstract class Block(
        protected val content: Content,
        protected val logo: Bitmap,
        protected val unit: Float
    ) {
        abstract val width: Float
        abstract val height: Float

        abstract fun draw(
            canvas: Canvas,
            panel: RectF,
            background: Bitmap?
        )

        /** Wide logos get a wide box; very wide ones are limited. */
        protected fun logoWidth(boxHeight: Float): Float =
            if (content.profile.showLogo) {
                boxHeight *
                    (logo.width.toFloat() / logo.height).coerceIn(0.6f, 2.2f)
            } else {
                0f
            }

        protected fun drawLogo(canvas: Canvas, box: RectF, radius: Float) {
            var target = box

            if (content.profile.logoPlate) {
                canvas.drawRoundRect(box, radius, radius, fill(Color.WHITE))
                val inset = if (logo.hasAlpha()) box.height() * 0.06f else 0f
                target = RectF(box).apply { inset(inset, inset) }
            }

            val clip = Path().apply {
                addRoundRect(box, radius, radius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clip)
            canvas.drawBitmap(
                logo,
                null,
                centerInside(logo, target),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            canvas.restore()
        }
    }

    /** Company colour on top, clear label/value rows below. */
    private class CardBlock(
        content: Content,
        logo: Bitmap,
        unit: Float,
        maxWidth: Float
    ) : Block(content, logo, unit) {

        override val width = min(1000f * unit, maxWidth)

        private val pad = 24f * unit
        private val onAccent = readableOn(content.profile.accent)

        private val companyPaint = text(44f * unit, onAccent, true)
        private val purposePaint = text(32f * unit, onAccent, false)
        private val timePaint = text(46f * unit, onAccent, true)
        private val dayPaint = text(29f * unit, onAccent, false)
        private val labelPaint = text(31f * unit, LABEL, false)
        private val valuePaint = text(32f * unit, INK, true)

        private val logoHeight = 88f * unit
        private val logoBoxWidth = logoWidth(logoHeight)
        private val textStart =
            pad + if (logoBoxWidth > 0f) logoBoxWidth + 20f * unit else 0f

        private val timeWidth =
            if (content.time.isEmpty()) {
                0f
            } else {
                max(
                    timePaint.measureText(content.time),
                    dayPaint.measureText(content.day)
                )
            }

        private val titleWidth =
            (
                width - textStart - pad - timeWidth -
                    if (timeWidth > 0f) 20f * unit else 0f
                ).coerceAtLeast(1f)

        private val title = companyLines(
            content.company, companyPaint, titleWidth
        ) + (content.purpose to purposePaint)

        private val headerHeight = run {
            val left = stack(*title.toTypedArray())
            val right = stack(
                content.time to timePaint,
                content.day to dayPaint
            )
            val inner = maxOf(
                left, right, if (logoBoxWidth > 0f) logoHeight else 0f
            )
            if (inner > 0f) inner + 32f * unit else 0f
        }

        private val rows = listOf(
            "Taken by" to content.person,
            "Site" to content.site,
            "Note" to content.note,
            "Location" to content.address,
            "GPS" to content.gps
        ).filter { it.second.isNotEmpty() }

        private val labelWidth =
            (rows.maxOfOrNull { labelPaint.measureText(it.first) } ?: 0f) +
                24f * unit

        private val wrapped = rows.map {
            it.first to wrap(
                it.second, valuePaint, width - pad * 2f - labelWidth, 2
            )
        }

        private val lineHeight = valuePaint.lineHeight()
        private val rowGap = 5f * unit

        private val bodyHeight =
            if (wrapped.isEmpty()) {
                0f
            } else {
                wrapped.sumOf { it.second.size } * lineHeight +
                    (wrapped.size - 1) * rowGap + 34f * unit
            }

        override val height = max(headerHeight + bodyHeight, 1f)

        override fun draw(
            canvas: Canvas,
            panel: RectF,
            background: Bitmap?
        ) {
            val radius = 18f * unit
            val shape = Path().apply {
                addRoundRect(panel, radius, radius, Path.Direction.CW)
            }

            // White first, colour on top: no white edge around the header.
            val split = panel.top + headerHeight
            if (bodyHeight > 0f) {
                canvas.drawRoundRect(
                    panel, radius, radius, fill(Color.argb(246, 255, 255, 255))
                )
            }
            canvas.save()
            canvas.clipPath(shape)
            canvas.drawRect(
                panel.left, panel.top, panel.right, split,
                fill(content.profile.accent)
            )
            canvas.restore()

            val middle = panel.top + headerHeight / 2f

            if (logoBoxWidth > 0f) {
                drawLogo(
                    canvas,
                    RectF(
                        panel.left + pad,
                        middle - logoHeight / 2f,
                        panel.left + pad + logoBoxWidth,
                        middle + logoHeight / 2f
                    ),
                    10f * unit
                )
            }

            drawStack(
                canvas, panel.left + textStart, middle, titleWidth, false,
                *title.toTypedArray()
            )
            drawStack(
                canvas, panel.right - pad, middle, timeWidth + 1f, true,
                content.time to timePaint,
                content.day to dayPaint
            )

            var top = split + 17f * unit
            wrapped.forEach { (label, lines) ->
                canvas.drawText(
                    label,
                    panel.left + pad,
                    top - valuePaint.fontMetrics.ascent,
                    labelPaint
                )
                lines.forEach { line ->
                    canvas.drawText(
                        line,
                        panel.left + pad + labelWidth,
                        top - valuePaint.fontMetrics.ascent,
                        valuePaint
                    )
                    top += lineHeight
                }
                top += rowGap
            }
        }
    }

    /** Full-width band in the company colour. */
    private class StripBlock(
        content: Content,
        logo: Bitmap,
        unit: Float,
        maxWidth: Float
    ) : Block(content, logo, unit) {

        override val width = maxWidth

        private val pad = 26f * unit
        private val onAccent = readableOn(content.profile.accent)

        private val companyPaint = text(44f * unit, onAccent, true)
        private val strongPaint = text(33f * unit, onAccent, true)
        private val plainPaint = text(31f * unit, onAccent, false)
        private val timePaint = text(48f * unit, onAccent, true)
        private val dayPaint = text(29f * unit, onAccent, false)

        private val logoHeight = 150f * unit
        private val logoBoxWidth = min(logoWidth(logoHeight), width * 0.28f)
        private val plateWidth =
            if (logoBoxWidth > 0f) logoBoxWidth + 32f * unit else 0f

        private val timeWidth =
            if (content.time.isEmpty()) {
                0f
            } else {
                max(
                    timePaint.measureText(content.time),
                    dayPaint.measureText(content.day)
                )
            }

        private val textWidth =
            (width - plateWidth - pad * 2f).coerceAtLeast(1f)
        private val besideTime =
            (
                textWidth - timeWidth - if (timeWidth > 0f) pad else 0f
                ).coerceAtLeast(1f)

        /** The first lines sit beside the clock; later ones use full width. */
        private val lines: List<Pair<String, Paint>> = buildList {
            var used = 0f
            val clockHeight =
                stack(content.time to timePaint, content.day to dayPaint)

            fun put(value: String, paint: Paint, maxLines: Int) {
                if (value.isEmpty()) return
                val room = if (used < clockHeight) besideTime else textWidth
                wrap(value, paint, room, maxLines).forEach {
                    add(it to paint)
                    used += paint.lineHeight()
                }
            }

            companyLines(content.company, companyPaint, besideTime).forEach {
                add(it)
                used += it.second.lineHeight()
            }
            put(content.person, strongPaint, 2)
            put(joined(content.site, content.purpose), strongPaint, 2)
            put(content.note, plainPaint, 2)
            put(content.address, plainPaint, 2)
            put(
                if (content.gps.isEmpty()) "" else "GPS ${content.gps}",
                plainPaint,
                1
            )
        }

        private val textHeight =
            lines.sumOf { it.second.lineHeight().toDouble() }.toFloat()

        override val height = maxOf(
            textHeight,
            if (plateWidth > 0f) logoHeight else 0f,
            stack(content.time to timePaint, content.day to dayPaint)
        ) + 40f * unit

        override fun draw(
            canvas: Canvas,
            panel: RectF,
            background: Bitmap?
        ) {
            canvas.drawRect(panel, fill(content.profile.accent))

            if (plateWidth > 0f) {
                if (content.profile.logoPlate) {
                    canvas.drawRect(
                        panel.left, panel.top,
                        panel.left + plateWidth, panel.bottom,
                        fill(Color.WHITE)
                    )
                }
                drawLogo(
                    canvas,
                    RectF(
                        panel.left + 16f * unit,
                        panel.centerY() - logoHeight / 2f,
                        panel.left + 16f * unit + logoBoxWidth,
                        panel.centerY() + logoHeight / 2f
                    ),
                    8f * unit
                )
            }

            var top = panel.centerY() - textHeight / 2f
            lines.forEach { (line, paint) ->
                canvas.drawText(
                    line,
                    panel.left + plateWidth + pad,
                    top - paint.fontMetrics.ascent,
                    paint
                )
                top += paint.lineHeight()
            }

            val clockHeight =
                stack(content.time to timePaint, content.day to dayPaint)
            drawStack(
                canvas,
                panel.right - pad,
                panel.top + 20f * unit + clockHeight / 2f,
                timeWidth + 1f,
                true,
                content.time to timePaint,
                content.day to dayPaint
            )
        }
    }

    /** The original Maclean look: white text straight on the picture. */
    private class ClassicBlock(
        content: Content,
        logo: Bitmap,
        unit: Float,
        maxWidth: Float
    ) : Block(content, logo, unit) {

        private val glass = content.profile.glassBackground
        private val pad = 24f * unit

        private val companyPaint = text(42f * unit, Color.WHITE, true, true)
        private val strongPaint = text(33f * unit, Color.WHITE, true, true)
        private val plainPaint = text(31f * unit, Color.WHITE, false, true)
        private val timePaint = text(68f * unit, Color.WHITE, true, true)

        private val logoHeight = 92f * unit
        private val logoBoxWidth = logoWidth(logoHeight)
        private val textStart =
            if (logoBoxWidth > 0f) logoBoxWidth + 18f * unit else 0f

        private val room = maxWidth - pad * 2f
        private val pinSpace = 34f * unit

        private val header: List<Pair<String, Paint>> = buildList {
            val width = room - textStart
            addAll(companyLines(content.company, companyPaint, width))
            wrapInto(this, content.person, strongPaint, width, 2)
        }

        private val middle: List<Pair<String, Paint>> = buildList {
            wrapInto(this, content.time, timePaint, room, 1)
            wrapInto(this, content.day, strongPaint, room, 1)
            wrapInto(
                this, joined(content.site, content.purpose), strongPaint, room, 2
            )
            wrapInto(this, content.note, plainPaint, room, 2)
        }

        private val place: List<Pair<String, Paint>> = buildList {
            wrapInto(this, content.address, plainPaint, room - pinSpace, 2)
            wrapInto(this, content.gps, plainPaint, room - pinSpace, 1)
        }

        private val headerHeight =
            max(linesHeight(header), if (logoBoxWidth > 0f) logoHeight else 0f)
        private val gap = 12f * unit

        override val width = min(
            maxWidth,
            maxOf(
                textStart + linesWidth(header),
                linesWidth(middle),
                if (place.isEmpty()) 0f else pinSpace + linesWidth(place)
            ) + pad * 2f
        )

        override val height =
            headerHeight + linesHeight(middle) + linesHeight(place) +
                (if (headerHeight > 0f && middle.isNotEmpty()) gap else 0f) +
                (if (place.isNotEmpty()) gap else 0f) +
                pad * 2f

        override fun draw(
            canvas: Canvas,
            panel: RectF,
            background: Bitmap?
        ) {
            if (glass) {
                drawGlass(canvas, panel, 22f * unit, unit, background)
            }

            val left = panel.left + pad
            var top = panel.top + pad

            if (logoBoxWidth > 0f) {
                drawLogo(
                    canvas,
                    RectF(
                        left,
                        top + (headerHeight - logoHeight) / 2f,
                        left + logoBoxWidth,
                        top + (headerHeight + logoHeight) / 2f
                    ),
                    8f * unit
                )
            }

            drawLines(
                canvas, header, left + textStart,
                top + (headerHeight - linesHeight(header)) / 2f
            )

            top += headerHeight
            if (headerHeight > 0f && middle.isNotEmpty()) top += gap
            top = drawLines(canvas, middle, left, top)

            if (place.isNotEmpty()) {
                top += gap
                drawPin(
                    canvas,
                    left + 11f * unit,
                    top + 7f * unit,
                    unit
                )
                drawLines(canvas, place, left + pinSpace, top)
            }
        }

        private fun wrapInto(
            target: MutableList<Pair<String, Paint>>,
            value: String,
            paint: Paint,
            width: Float,
            maxLines: Int
        ) {
            if (value.isEmpty()) return
            wrap(value, paint, width, maxLines).forEach { target.add(it to paint) }
        }

        private fun linesHeight(lines: List<Pair<String, Paint>>): Float =
            lines.sumOf { it.second.lineHeight().toDouble() }.toFloat()

        private fun linesWidth(lines: List<Pair<String, Paint>>): Float =
            lines.maxOfOrNull { it.second.measureText(it.first) } ?: 0f

        private fun drawLines(
            canvas: Canvas,
            lines: List<Pair<String, Paint>>,
            left: Float,
            start: Float
        ): Float {
            var top = start
            lines.forEach { (line, paint) ->
                canvas.drawText(line, left, top - paint.fontMetrics.ascent, paint)
                top += paint.lineHeight()
            }
            return top
        }
    }

    // ------------------------------------------------------------------- tools

    private fun fill(color: Int) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun text(
        size: Float,
        color: Int,
        bold: Boolean,
        shadow: Boolean = false
    ): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) condensedBold else condensed
            // Digits of equal width keep the running clock from shaking.
            fontFeatureSettings = "tnum"

            if (shadow) {
                setShadowLayer(
                    size * 0.10f, 0f, size * 0.04f, Color.argb(170, 0, 0, 0)
                )
            }
        }

    /** White or dark text, whichever is easier to read on [background]. */
    fun readableOn(background: Int): Int {
        fun channel(value: Int): Double {
            val part = value / 255.0
            return if (part <= 0.03928) {
                part / 12.92
            } else {
                Math.pow((part + 0.055) / 1.055, 2.4)
            }
        }

        val luminance =
            0.2126 * channel(Color.red(background)) +
                0.7152 * channel(Color.green(background)) +
                0.0722 * channel(Color.blue(background))

        return if (luminance > 0.22) INK else Color.WHITE
    }

    private fun Paint.lineHeight(): Float =
        fontMetrics.run { descent - ascent }

    private fun stack(vararg lines: Pair<String, Paint>): Float =
        lines.filter { it.first.isNotEmpty() }
            .sumOf { it.second.lineHeight().toDouble() }
            .toFloat()

    private fun drawStack(
        canvas: Canvas,
        x: Float,
        middle: Float,
        maxWidth: Float,
        alignEnd: Boolean,
        vararg lines: Pair<String, Paint>
    ) {
        var top = middle - stack(*lines) / 2f

        lines.filter { it.first.isNotEmpty() }.forEach { (value, paint) ->
            val line = ellipsize(value, paint, maxWidth)
            val start = if (alignEnd) x - paint.measureText(line) else x
            canvas.drawText(line, start, top - paint.fontMetrics.ascent, paint)
            top += paint.lineHeight()
        }
    }

    private fun wrap(
        text: String,
        paint: Paint,
        maxWidth: Float,
        maxLines: Int
    ): List<String> {
        val lines = mutableListOf<String>()
        var rest = text.replace('\n', ' ').trim()

        while (rest.isNotEmpty()) {
            if (lines.size == maxLines - 1) {
                lines.add(ellipsize(rest, paint, maxWidth))
                break
            }

            val fits = paint.breakText(rest, true, maxWidth, null)
            if (fits >= rest.length) {
                lines.add(rest)
                break
            }

            val space = rest.lastIndexOf(' ', fits)
            val end = if (space > 0) space else fits.coerceAtLeast(1)
            lines.add(rest.substring(0, end).trim())
            rest = rest.substring(end).trim()
        }

        return lines
    }

    /** A long company name becomes two smaller lines instead of being cut. */
    private fun companyLines(
        company: String,
        paint: Paint,
        maxWidth: Float
    ): List<Pair<String, Paint>> {
        if (company.isEmpty()) return emptyList()
        if (paint.measureText(company) <= maxWidth) return listOf(company to paint)

        val smaller = Paint(paint).apply { textSize = paint.textSize * 0.76f }
        return wrap(company, smaller, maxWidth, 2).map { it to smaller }
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text

        val fits = paint.breakText(
            text, true, max(0f, maxWidth - paint.measureText("…")), null
        )
        return text.substring(0, fits).trimEnd(' ', ',') + "…"
    }

    private fun drawGlass(
        canvas: Canvas,
        panel: RectF,
        radius: Float,
        unit: Float,
        background: Bitmap?
    ) {
        if (background != null) {
            val left = panel.left.toInt().coerceIn(0, background.width - 1)
            val top = panel.top.toInt().coerceIn(0, background.height - 1)
            val width = panel.width().toInt()
                .coerceIn(1, background.width - left)
            val height = panel.height().toInt()
                .coerceIn(1, background.height - top)

            val region =
                Bitmap.createBitmap(background, left, top, width, height)
            val tiny = Bitmap.createScaledBitmap(
                region, max(1, width / 24), max(1, height / 24), true
            )

            canvas.save()
            canvas.clipPath(
                Path().apply {
                    addRoundRect(panel, radius, radius, Path.Direction.CW)
                }
            )
            canvas.drawBitmap(
                tiny,
                null,
                panel,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            canvas.restore()

            if (tiny !== region) tiny.recycle()
            if (region !== background) region.recycle()
        }

        canvas.drawRoundRect(
            panel, radius, radius, fill(Color.argb(118, 6, 24, 38))
        )
        canvas.drawRoundRect(
            panel,
            radius,
            radius,
            fill(Color.argb(96, 255, 255, 255)).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f * unit
            }
        )
    }

    private fun drawPin(
        canvas: Canvas,
        centerX: Float,
        top: Float,
        unit: Float
    ) {
        val radius = 9.5f * unit
        val centerY = top + radius
        val pin = Path().apply {
            addCircle(centerX, centerY, radius, Path.Direction.CW)
            moveTo(centerX - 8f * unit, centerY + 5f * unit)
            lineTo(centerX, centerY + 19f * unit)
            lineTo(centerX + 8f * unit, centerY + 5f * unit)
            close()
        }

        canvas.drawPath(pin, fill(Color.WHITE))
        canvas.drawCircle(
            centerX, centerY, 3.6f * unit, fill(Color.argb(200, 6, 24, 38))
        )
    }

    private fun centerInside(bitmap: Bitmap, box: RectF): RectF {
        val scale = min(
            box.width() / bitmap.width,
            box.height() / bitmap.height
        )
        val width = bitmap.width * scale
        val height = bitmap.height * scale
        val left = box.centerX() - width / 2f
        val top = box.centerY() - height / 2f

        return RectF(left, top, left + width, top + height)
    }
}
